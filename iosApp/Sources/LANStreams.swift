import Foundation
import Libmpv

/// Feeds mpv from the SMB / FTP range readers, so remote files are never loaded whole.
enum LANStreams {
    static let scheme = "mplayer-lan"
    private static let lock = NSLock()
    private static var requests: [String: LANRequest] = [:]

    static func register(_ json: String) -> String? {
        guard let config = try? JSONDecoder().decode(LANRequest.self, from: Data(json.utf8)), config.size > 0 else { return nil }
        let ext = (config.path as NSString).pathExtension
        let url = "\(scheme)://media/\(UUID().uuidString)" + (ext.isEmpty ? "" : "." + ext)
        lock.lock(); defer { lock.unlock() }
        requests = [url: config]
        return url
    }

    static func clear() {
        lock.lock(); defer { lock.unlock() }
        requests = [:]
    }

    fileprivate static func stream(for url: String) -> LANStream? {
        lock.lock()
        let config = requests[url]
        lock.unlock()
        guard let config, let reader = try? NativeLAN.sharedInstance.reader(config) else { return nil }
        return LANStream(reader, size: config.size)
    }
}

/// Used from mpv's demuxer thread, which may block; `cancel` comes from another thread.
private final class LANStream {
    private final class Box { var result: Result<Data, Error>? }
    let reader: LANReader
    let size: Int64
    var position: Int64 = 0
    private var chunk = Data()
    private var chunkStart: Int64 = 0
    private let lock = NSLock()
    private var cancelled = false
    private var waiting: DispatchSemaphore?
    private var task: Task<Void, Never>?

    init(_ reader: LANReader, size: Int64) { self.reader = reader; self.size = size }

    func read(_ buffer: UnsafeMutablePointer<CChar>, _ count: Int) -> Int64 {
        if position >= size { return 0 }
        if position < chunkStart || position >= chunkStart + Int64(chunk.count) {
            guard let data = fetch(position..<min(position + 512 * 1024, size)), !data.isEmpty else { return -1 }
            chunk = data
            chunkStart = position
        }
        let offset = Int(position - chunkStart)
        let length = min(count, chunk.count - offset)
        chunk.withUnsafeBytes { _ = memcpy(buffer, $0.baseAddress! + offset, length) }
        position += Int64(length)
        return Int64(length)
    }

    private func fetch(_ range: Range<Int64>) -> Data? {
        let done = DispatchSemaphore(value: 0)
        let box = Box()
        lock.lock()
        if cancelled { lock.unlock(); return nil }
        waiting = done
        let reader = self.reader
        task = Task.detached {
            do { box.result = .success(try await reader.read(range)) } catch { box.result = .failure(error) }
            done.signal()
        }
        lock.unlock()
        let finished = done.wait(timeout: .now() + 30) == .success
        lock.lock(); let stopped = cancelled; waiting = nil; lock.unlock()
        // `box` is only read when the task signalled and nobody cancelled.
        guard finished, !stopped, case .success(let data)? = box.result else { task?.cancel(); return nil }
        return data
    }

    func cancel() {
        lock.lock(); defer { lock.unlock() }
        cancelled = true
        task?.cancel()
        waiting?.signal()
    }
}

private func stream(_ cookie: UnsafeMutableRawPointer?) -> LANStream {
    Unmanaged<LANStream>.fromOpaque(cookie!).takeUnretainedValue()
}

func lanStreamOpen(_ userData: UnsafeMutableRawPointer?, _ uri: UnsafeMutablePointer<CChar>?,
                   _ info: UnsafeMutablePointer<mpv_stream_cb_info>?) -> Int32 {
    guard let uri, let info, let opened = LANStreams.stream(for: String(cString: uri)) else {
        return Int32(MPV_ERROR_LOADING_FAILED.rawValue)
    }
    info.pointee.cookie = Unmanaged.passRetained(opened).toOpaque()
    info.pointee.read_fn = { cookie, buffer, count in stream(cookie).read(buffer!, Int(count)) }
    info.pointee.seek_fn = { cookie, offset in
        let target = stream(cookie)
        guard offset >= 0, offset <= target.size else { return Int64(MPV_ERROR_GENERIC.rawValue) }
        target.position = offset
        return offset
    }
    info.pointee.size_fn = { cookie in stream(cookie).size }
    info.pointee.cancel_fn = { cookie in stream(cookie).cancel() }
    info.pointee.close_fn = { cookie in Unmanaged<LANStream>.fromOpaque(cookie!).release() }
    return 0
}
