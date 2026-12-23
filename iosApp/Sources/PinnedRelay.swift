import Foundation
import Network

/// mpv checks certificates itself and cannot accept one by fingerprint. A link to a server with a pinned certificate is
/// therefore played through this loopback relay: URLSession makes the TLS connection and NativeTrust checks the pin.
/// The path and query are kept, so relative links inside a playlist come through the relay as well.
final class PinnedRelay {
    static let shared = PinnedRelay()

    private let queue = DispatchQueue(label: "MPlayer.pinned.relay")
    private let lock = NSLock()
    private var listener: NWListener?
    private var port: UInt16 = 0
    /// Random token to origin: other apps can reach the loopback port, but cannot guess a token.
    private var origins: [String: String] = [:]

    /// The local address for [url], or nil when its server has no pinned certificate (play it directly).
    func localURL(for url: String) -> String? {
        guard let parts = URLComponents(string: url)
                ?? url.addingPercentEncoding(withAllowedCharacters: .urlFragmentAllowed).flatMap(URLComponents.init(string:)),
              parts.scheme?.lowercased() == "https", let host = parts.host else { return nil }
        let bare = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]")).lowercased()
        let origin = "https://\(bare.contains(":") ? "[\(bare)]" : bare):\(parts.port ?? 443)"
        guard NativeTrust.shared.isPinned(origin), let port = start() else { return nil }
        lock.lock()
        let token = origins.first { $0.value == origin }?.key ?? UUID().uuidString.replacingOccurrences(of: "-", with: "")
        origins[token] = origin
        lock.unlock()
        let path = parts.percentEncodedPath.isEmpty ? "/" : parts.percentEncodedPath
        let query = parts.percentEncodedQuery.map { "?\($0)" } ?? ""
        return "http://127.0.0.1:\(port)/\(token)\(path)\(query)"
    }

    private func start() -> UInt16? {
        lock.lock()
        let running = listener != nil ? port : 0
        lock.unlock()
        if running != 0 { return running }
        let parameters = NWParameters.tcp
        parameters.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        guard let created = try? NWListener(using: parameters) else { return nil }
        let ready = DispatchSemaphore(value: 0)
        created.stateUpdateHandler = { [weak self, weak created] state in
            switch state {
            case .ready: ready.signal()
            case .failed, .cancelled:
                // The system may drop it while the app is suspended: the next load starts a new one.
                self?.lock.lock()
                if self?.listener === created { self?.listener = nil }
                self?.lock.unlock()
                ready.signal()
            default: break
            }
        }
        created.newConnectionHandler = { [weak self] connection in
            guard let self else { return }
            connection.start(queue: self.queue)
            self.read(connection, Data())
        }
        created.start(queue: queue)
        guard ready.wait(timeout: .now() + 2) == .success, let number = created.port?.rawValue, number != 0 else {
            created.cancel()
            return nil
        }
        lock.lock()
        listener = created
        port = number
        lock.unlock()
        return number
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

    private func answer(_ connection: NWConnection, _ text: String) {
        let lines = text.components(separatedBy: "\r\n")
        let first = lines[0].split(separator: " ")
        guard first.count >= 2, first[0] == "GET" || first[0] == "HEAD" else { return refuse(connection) }
        let target = first[1].dropFirst()
        guard let slash = target.firstIndex(of: "/") else { return refuse(connection) }
        lock.lock()
        let origin = origins[String(target[..<slash])]
        lock.unlock()
        guard let origin, let url = URL(string: origin + String(target[slash...])) else { return refuse(connection) }

        // Long timeout: a paused player stops reading and the download waits with it.
        var request = URLRequest(url: url, timeoutInterval: 3600)
        request.httpMethod = String(first[0])
        // mpv's own headers (Authorization, Range, User-Agent, Referer, ...) go on to the server.
        for line in lines.dropFirst() {
            guard let colon = line.firstIndex(of: ":") else { continue }
            let name = String(line[..<colon])
            if ["host", "connection", "accept-encoding"].contains(name.lowercased()) { continue }
            request.setValue(line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces), forHTTPHeaderField: name)
        }
        request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")

        let delegate = PinnedDownload(connection: connection)
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        let task = session.dataTask(with: request)
        // A seek makes mpv close this connection: stop downloading for it.
        connection.stateUpdateHandler = { state in
            switch state {
            case .failed, .cancelled: task.cancel()
            default: break
            }
        }
        connection.receive(minimumIncompleteLength: 1, maximumLength: 1) { _, _, done, error in
            if done || error != nil { connection.cancel() }
        }
        task.resume()
        session.finishTasksAndInvalidate()
    }

    private func refuse(_ connection: NWConnection) {
        let reply = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        connection.send(content: Data(reply.utf8), completion: .contentProcessed { _ in connection.cancel() })
    }
}

/// One response passed on to mpv. The download is suspended while too much is waiting to be sent, so a paused player
/// does not make the whole file pile up in memory.
private final class PinnedDownload: NSObject, URLSessionDataDelegate {
    private let connection: NWConnection
    private let lock = NSLock()
    private var pending = 0
    private var suspended = false
    private var answered = false

    init(connection: NWConnection) {
        self.connection = connection
    }

    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        NativeTrust.shared.urlSession(session, didReceive: challenge, completionHandler: completionHandler)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let http = response as? HTTPURLResponse
        let status = http?.statusCode ?? 502
        var text = "HTTP/1.1 \(status) \(HTTPURLResponse.localizedString(forStatusCode: status))\r\nConnection: close\r\n"
        for name in ["Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"] {
            if let value = http?.value(forHTTPHeaderField: name) { text += "\(name): \(value)\r\n" }
        }
        answered = true
        send(Data((text + "\r\n").utf8), dataTask)
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        send(data, dataTask)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let connection = self.connection
        let last = answered ? nil : Data("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".utf8)
        // Queued after everything sent before, so nothing is cut off.
        connection.send(content: last, contentContext: .finalMessage, isComplete: true,
                        completion: .contentProcessed { _ in connection.cancel() })
    }

    private func send(_ data: Data, _ task: URLSessionDataTask) {
        lock.lock()
        pending += data.count
        if pending > 4_194_304, !suspended {
            suspended = true
            task.suspend()
        }
        lock.unlock()
        connection.send(content: data, completion: .contentProcessed { error in
            if error != nil {
                task.cancel()
                return
            }
            self.lock.lock()
            self.pending -= data.count
            if self.suspended, self.pending < 1_048_576 {
                self.suspended = false
                task.resume()
            }
            self.lock.unlock()
        })
    }
}
