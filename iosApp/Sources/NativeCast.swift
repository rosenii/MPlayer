import AVKit
import Foundation
import Network
import UIKit
import shared

/// The native half of DLNA casting: SSDP search, a small HTTP server the renderer fetches from, and the share sheet.
///
/// Multicast needs an entitlement Apple grants case by case (a sideloaded build does not have it), so the search is
/// also sent to every address of the phone's own /24 one by one. Renderers that only answer multicast are missed.
final class NativeCast: NSObject, CastBridge {
    static let shared = NativeCast()

    private var generation = 0                    // main thread only
    private let server = CastHTTPServer()

    // MARK: - Search

    func search(listener: CastSearchListener) {
        generation += 1
        let mine = generation
        let lock = NSLock()
        var cancelled = false
        let isCancelled: () -> Bool = { lock.lock(); defer { lock.unlock() }; return cancelled }
        cancelCurrent = { lock.lock(); cancelled = true; lock.unlock() }
        DispatchQueue.global(qos: .userInitiated).async {
            Self.sweep(isCancelled) { location in
                DispatchQueue.main.async { if mine == self.generation { listener.onLocation(location: location) } }
            }
            DispatchQueue.main.async { listener.onDone() }
        }
    }

    private var cancelCurrent: (() -> Void)?

    func cancelSearch() {
        cancelCurrent?()
        cancelCurrent = nil
    }

    private static func sweep(_ cancelled: () -> Bool, found: (String) -> Void) {
        guard let own = lanAddress() else { return }
        let fd = socket(AF_INET, SOCK_DGRAM, 0)
        if fd < 0 { return }
        defer { close(fd) }
        var timeout = timeval(tv_sec: 0, tv_usec: 200_000)
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, socklen_t(MemoryLayout<timeval>.size))

        let prefix = own.split(separator: ".").prefix(3).joined(separator: ".")
        let targets = ["239.255.255.250"] + (1...254).map { "\(prefix).\($0)" }.filter { $0 != own }
        func send() {
            for target in targets {
                let message = "M-SEARCH * HTTP/1.1\r\nHOST: \(target):1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n"
                    + "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
                var address = sockaddr_in()
                address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
                address.sin_family = sa_family_t(AF_INET)
                address.sin_port = in_port_t(1900).bigEndian
                address.sin_addr.s_addr = inet_addr(target)
                message.withCString { bytes in
                    withUnsafePointer(to: &address) {
                        $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                            _ = sendto(fd, bytes, strlen(bytes), 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
                        }
                    }
                }
            }
        }

        var seen = Set<String>()
        var buffer = [UInt8](repeating: 0, count: 4096)
        let start = Date()
        var rounds = 0
        while !cancelled() {
            let elapsed = Date().timeIntervalSince(start)
            if elapsed > 5 { break }
            // Repeated: UDP is lossy, and the first datagram to an unresolved address may be dropped.
            if rounds < 3 && elapsed >= Double(rounds) * 1.2 { send(); rounds += 1 }
            let count = recv(fd, &buffer, buffer.count, 0)
            if count <= 0 { continue }
            let text = String(decoding: buffer[0..<count], as: UTF8.self)
            for line in text.components(separatedBy: "\r\n") where line.lowercased().hasPrefix("location:") {
                let location = line.dropFirst("location:".count).trimmingCharacters(in: .whitespaces)
                if !location.isEmpty && seen.insert(location).inserted { found(location) }
            }
        }
    }

    /// The Wi-Fi IPv4 address.
    static func lanAddress() -> String? {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return nil }
        defer { freeifaddrs(list) }
        var cursor = list
        while let item = cursor {
            defer { cursor = item.pointee.ifa_next }
            guard let address = item.pointee.ifa_addr, address.pointee.sa_family == sa_family_t(AF_INET),
                  String(cString: item.pointee.ifa_name) == "en0" else { continue }
            var name = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(address, socklen_t(address.pointee.sa_len), &name, socklen_t(name.count), nil, 0, NI_NUMERICHOST) == 0 {
                return String(cString: name)
            }
        }
        return nil
    }

    // MARK: - Serving

    func publishFile(path: String, mime: String) -> String? {
        publish(.file(URL(fileURLWithPath: path)), mime: mime, name: (path as NSString).pathExtension)
    }

    func publishRemote(url: String, headers: [String], mime: String) -> String? {
        guard let target = URL(string: url)
                ?? url.addingPercentEncoding(withAllowedCharacters: .urlFragmentAllowed).flatMap(URL.init(string:)) else { return nil }
        return publish(.remote(target, headers), mime: mime, name: target.pathExtension)
    }

    private func publish(_ item: CastHTTPServer.Item, mime: String, name: String) -> String? {
        guard let host = Self.lanAddress(), let port = server.start() else { return nil }
        let token = UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(16)
        let ext = name.isEmpty || name.count > 5 || !name.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber) }) ? "mp4" : name
        let path = "/\(token)/media.\(ext)"
        server.serve(item, mime: mime, at: path)
        // A locked phone suspends the app and the renderer loses its source.
        UIApplication.shared.isIdleTimerDisabled = true
        return "http://\(host):\(port)\(path)"
    }

    func stopServing() {
        server.stop()
        UIApplication.shared.isIdleTimerDisabled = false
    }

    // MARK: - Share

    func share(address: String) {
        let item: Any
        if address.hasPrefix("/") { item = URL(fileURLWithPath: address) } else if let url = URL(string: address) { item = url } else { item = address }
        guard let top = Self.topController() else { return }
        let sheet = UIActivityViewController(activityItems: [item], applicationActivities: nil)
        // Required on iPad.
        sheet.popoverPresentationController?.sourceView = top.view
        sheet.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 1, height: 1)
        top.present(sheet, animated: true)
    }

    private static func topController() -> UIViewController? {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        guard var top = scene?.windows.first(where: { $0.isKeyWindow })?.rootViewController else { return nil }
        // A sheet that is on its way out cannot present anything.
        while let presented = top.presentedViewController, !presented.isBeingDismissed { top = presented }
        return top
    }

    // MARK: - AirPlay

    func airPlay(address: String, positionMs: Int64, listener: AirPlayListener) {
        let link = address.hasPrefix("/")
            ? URL(fileURLWithPath: address)
            : URL(string: address) ?? address.addingPercentEncoding(withAllowedCharacters: .urlFragmentAllowed).flatMap(URL.init(string:))
        guard let link else { listener.onUnsupported(); return }
        let asset = AVURLAsset(url: link)
        Task { @MainActor in
            guard (try? await asset.load(.isPlayable)) == true, let top = Self.topController() else {
                listener.onUnsupported()
                return
            }
            let player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
            player.allowsExternalPlayback = true
            player.usesExternalPlaybackWhileExternalScreenIsActive = true
            if positionMs > 0 { await player.seek(to: CMTime(value: positionMs, timescale: 1000)) }
            let controller = SystemPlayerController()
            controller.player = player
            controller.allowsPictureInPicturePlayback = false   // the app has its own
            controller.onClosed = {
                let seconds = player.currentTime().seconds
                player.pause()
                listener.onClosed(positionMs: seconds.isFinite ? Int64(seconds * 1000) : 0)
            }
            top.present(controller, animated: true) { player.play() }
        }
    }
}

private final class SystemPlayerController: AVPlayerViewController {
    var onClosed: (() -> Void)?

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        // Also called when something covers the player; only closing it counts.
        guard isBeingDismissed else { return }
        onClosed?()
        onClosed = nil
    }
}

/// Serves ONE item (a file with ranges, or a relayed link) under a random path.
private final class CastHTTPServer {
    enum Item {
        case file(URL)
        case remote(URL, [String])
    }

    private var listener: NWListener?
    private var port: UInt16 = 0
    private let queue = DispatchQueue(label: "MPlayer.cast.http", attributes: .concurrent)
    private let lock = NSLock()
    private var current: (path: String, item: Item, mime: String)?
    private var connections: [ObjectIdentifier: NWConnection] = [:]

    func start() -> UInt16? {
        if listener != nil && port != 0 { return port }
        guard let created = try? NWListener(using: .tcp) else { return nil }
        let ready = DispatchSemaphore(value: 0)
        created.stateUpdateHandler = { state in
            switch state {
            case .ready, .failed, .cancelled: ready.signal()
            default: break
            }
        }
        created.newConnectionHandler = { [weak self] connection in self?.accept(connection) }
        created.start(queue: queue)
        guard ready.wait(timeout: .now() + 2) == .success, let number = created.port?.rawValue, number != 0 else {
            created.cancel()
            return nil
        }
        listener = created
        port = number
        return number
    }

    func serve(_ item: Item, mime: String, at path: String) {
        lock.lock(); current = (path, item, mime); lock.unlock()
    }

    func stop() {
        listener?.cancel()
        listener = nil
        port = 0
        lock.lock()
        current = nil
        let open = Array(connections.values)
        connections = [:]
        lock.unlock()
        open.forEach { $0.cancel() }
    }

    private func accept(_ connection: NWConnection) {
        let id = ObjectIdentifier(connection)
        lock.lock(); connections[id] = connection; lock.unlock()
        connection.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed, .cancelled:
                self?.lock.lock(); self?.connections[id] = nil; self?.lock.unlock()
            default: break
            }
        }
        connection.start(queue: queue)
        read(connection, Data())
    }

    private func read(_ connection: NWConnection, _ received: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 8192) { [weak self] data, _, done, error in
            var all = received
            if let data { all.append(data) }
            if all.range(of: Data("\r\n\r\n".utf8)) != nil {
                self?.answer(connection, String(decoding: all, as: UTF8.self))
            } else if done || error != nil || all.count > 65_536 {
                connection.cancel()
            } else {
                self?.read(connection, all)
            }
        }
    }

    private func answer(_ connection: NWConnection, _ request: String) {
        let lines = request.components(separatedBy: "\r\n")
        let parts = lines[0].split(separator: " ")
        lock.lock(); let served = current; lock.unlock()
        guard parts.count >= 2, parts[0] == "GET" || parts[0] == "HEAD", let served, String(parts[1]) == served.path else {
            reply(connection, "404 Not Found", ["Content-Length": "0"], close: true)
            return
        }
        let head = parts[0] == "HEAD"
        let range = lines.first { $0.lowercased().hasPrefix("range:") }?.dropFirst(6).trimmingCharacters(in: .whitespaces)
        switch served.item {
        case .file(let url): sendFile(connection, url, served.mime, range, head)
        case .remote(let url, let headers): relay(connection, url, headers, served.mime, range, head)
        }
    }

    private func reply(_ connection: NWConnection, _ status: String, _ headers: [String: String], close: Bool) {
        var text = "HTTP/1.1 \(status)\r\n"
        for (name, value) in headers { text += "\(name): \(value)\r\n" }
        text += "Connection: close\r\n\r\n"
        connection.send(content: Data(text.utf8), completion: .contentProcessed { _ in
            if close { connection.cancel() }
        })
    }

    private func sendFile(_ connection: NWConnection, _ url: URL, _ mime: String, _ range: String?, _ head: Bool) {
        guard let handle = try? FileHandle(forReadingFrom: url), let size = try? handle.seekToEnd(), size > 0 else {
            reply(connection, "404 Not Found", ["Content-Length": "0"], close: true)
            return
        }
        var first: UInt64 = 0
        var last = size - 1
        var partial = false
        if let range, range.hasPrefix("bytes=") {
            let ends = range.dropFirst(6).split(separator: "-", maxSplits: 1, omittingEmptySubsequences: false)
            if ends.count == 2 {
                if let from = UInt64(ends[0]) {
                    first = from
                    if let to = UInt64(ends[1]) { last = min(to, size - 1) }
                    partial = true
                } else if let suffix = UInt64(ends[1]) {
                    first = size - min(suffix, size)
                    partial = true
                }
            }
        }
        guard first <= last else {
            reply(connection, "416 Range Not Satisfiable", ["Content-Range": "bytes */\(size)", "Content-Length": "0"], close: true)
            return
        }
        var headers = ["Content-Type": mime, "Content-Length": String(last - first + 1), "Accept-Ranges": "bytes",
                       "transferMode.dlna.org": "Streaming"]
        if partial { headers["Content-Range"] = "bytes \(first)-\(last)/\(size)" }
        reply(connection, partial ? "206 Partial Content" : "200 OK", headers, close: head)
        if head { return }
        try? handle.seek(toOffset: first)
        pump(connection, handle, last - first + 1)
    }

    private func pump(_ connection: NWConnection, _ handle: FileHandle, _ remaining: UInt64) {
        guard remaining > 0, let chunk = try? handle.read(upToCount: Int(min(remaining, 262_144))), !chunk.isEmpty else {
            connection.cancel()
            return
        }
        connection.send(content: chunk, completion: .contentProcessed { [weak self] error in
            if error != nil { connection.cancel() } else { self?.pump(connection, handle, remaining - UInt64(chunk.count)) }
        })
    }

    private func relay(_ connection: NWConnection, _ url: URL, _ headers: [String], _ mime: String, _ range: String?, _ head: Bool) {
        var request = URLRequest(url: url)
        request.httpMethod = head ? "HEAD" : "GET"
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        for line in headers {
            guard let colon = line.firstIndex(of: ":") else { continue }
            request.setValue(line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces),
                             forHTTPHeaderField: String(line[..<colon]))
        }
        if let range { request.setValue(range, forHTTPHeaderField: "Range") }
        let delegate = RelayDelegate(connection: connection, mime: mime)
        // One serial delegate queue per request, so waiting for the socket only slows this download.
        let serial = OperationQueue()
        serial.maxConcurrentOperationCount = 1
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: serial)
        session.dataTask(with: request).resume()
        session.finishTasksAndInvalidate()
    }
}

private final class RelayDelegate: NSObject, URLSessionDataDelegate {
    private let connection: NWConnection
    private let mime: String

    init(connection: NWConnection, mime: String) {
        self.connection = connection
        self.mime = mime
    }

    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        NativeTrust.shared.urlSession(session, didReceive: challenge, completionHandler: completionHandler)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let http = response as? HTTPURLResponse
        let status = http?.statusCode ?? 502
        var text = "HTTP/1.1 \(status) \(status == 206 ? "Partial Content" : status == 200 ? "OK" : "Error")\r\n"
        text += "Content-Type: \(mime)\r\ntransferMode.dlna.org: Streaming\r\nConnection: close\r\n"
        for name in ["Content-Length", "Content-Range", "Accept-Ranges"] {
            if let value = http?.value(forHTTPHeaderField: name) { text += "\(name): \(value)\r\n" }
        }
        text += "\r\n"
        completionHandler(write(Data(text.utf8)) ? .allow : .cancel)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        if !write(data) { dataTask.cancel() }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        connection.cancel()
    }

    private func write(_ data: Data) -> Bool {
        let sent = DispatchSemaphore(value: 0)
        var ok = false
        connection.send(content: data, completion: .contentProcessed { error in
            ok = error == nil
            sent.signal()
        })
        // A renderer that stops reading (paused) may block for a long time; it asks again with a range afterwards.
        return sent.wait(timeout: .now() + 600) == .success && ok
    }
}
