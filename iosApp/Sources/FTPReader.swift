import Foundation
import Network

// FTP transfers use passive data connections to the configured host only. Implicit FTPS uses
// Apple's normal certificate and host-name validation for both control and data connections.
private final class FTPWire {
    private let connection: NWConnection
    private var buffer = Data()
    private let queue = DispatchQueue(label: "MPlayer.FTP.Wire")
    init(host: String, port: UInt16, tls: Bool) throws {
        guard let endpoint = NWEndpoint.Port(rawValue: port), port > 0 else { throw URLError(.badURL) }
        connection = NWConnection(host: NWEndpoint.Host(host), port: endpoint, using: tls ? .tls : .tcp)
        connection.start(queue: queue)
    }
    deinit { connection.cancel() }
    func close() { connection.cancel() }
    // Called on a dedicated background worker, never on the NWConnection callback queue or main.
    private func wait<T>(_ register: (@escaping (Result<T, Error>) -> Void) -> Void) throws -> T {
        let signal = DispatchSemaphore(value: 0)
        var output: Result<T, Error>?
        register { result in output = result; signal.signal() }
        guard signal.wait(timeout: .now() + 20) == .success, let result = output else {
            connection.cancel(); throw URLError(.timedOut)
        }
        return try result.get()
    }
    func send(_ text: String) throws {
        guard !text.contains("\r"), !text.contains("\n"), !text.contains("\0") else { throw URLError(.badURL) }
        let _: Void = try wait { done in
            connection.send(content: Data((text + "\r\n").utf8), completion: .contentProcessed { error in
                if let error { done(.failure(error)) } else { done(.success(())) }
            })
        }
    }
    func receive(_ limit: Int) throws -> Data {
        try wait { done in
            connection.receive(minimumIncompleteLength: 1, maximumLength: min(limit, 65536)) { data, _, _, error in
                if let error { done(.failure(error)) } else { done(.success(data ?? Data())) }
            }
        }
    }
    private func line() throws -> String {
        while buffer.count <= 65536 {
            if let end = buffer.firstIndex(of: 10) {
                let text = String(decoding: buffer[..<end], as: UTF8.self)
                buffer.removeSubrange(...end)
                return text.trimmingCharacters(in: .newlines)
            }
            let data = try receive(4096)
            guard !data.isEmpty else { throw URLError(.networkConnectionLost) }
            buffer.append(data)
        }
        throw URLError(.badServerResponse)
    }
    func reply(_ command: String? = nil) throws -> (Int, String) {
        if let command { try send(command) }
        let first = try line()
        guard let code = Int(first.prefix(3)) else { throw URLError(.badServerResponse) }
        if first.dropFirst(3).first == "-" {
            for _ in 0..<128 {
                let next = try line()
                if next.hasPrefix("\(code) ") { return (code, next) }
            }
            throw URLError(.badServerResponse)
        }
        return (code, first)
    }
}

struct FTPReader: LANReader {
    private let host, user, password, path: String
    private let port: UInt16
    private let tls: Bool
    init(_ config: LANRequest) throws {
        guard let url = URLComponents(string: config.address), let host = url.host,
              let scheme = url.scheme?.lowercased(), ["ftp", "ftps"].contains(scheme),
              let port = UInt16(exactly: url.port ?? (scheme == "ftps" ? 990 : 21)), port > 0 else { throw URLError(.badURL) }
        let parts = (url.path + "/" + config.path).split(separator: "/")
        guard !parts.contains("..") else { throw URLError(.badURL) }
        path = "/" + parts.joined(separator: "/")
        self.host = host; self.port = port; tls = scheme == "ftps"
        let username = config.username.isEmpty ? (url.user ?? "") : config.username
        user = username.isEmpty ? "anonymous" : username
        password = username.isEmpty ? "anonymous@" : (config.password.isEmpty ? url.password ?? "" : config.password)
    }
    private func transfer(_ operation: String, offset: Int64, limit: Int) throws -> Data {
        let control = try FTPWire(host: host, port: port, tls: tls)
        defer { control.close() }
        guard try control.reply().0 == 220 else { throw URLError(.badServerResponse) }
        var login = try control.reply("USER " + user).0
        if login == 331 { login = try control.reply("PASS " + password).0 }
        guard login == 230 else { throw URLError(.userAuthenticationRequired) }
        if tls {
            guard try control.reply("PBSZ 0").0 == 200, try control.reply("PROT P").0 == 200 else { throw URLError(.secureConnectionFailed) }
        }
        guard try control.reply("TYPE I").0 == 200 else { throw URLError(.badServerResponse) }
        let epsv = try control.reply("EPSV")
        let dataPort: UInt16
        if epsv.0 == 229 {
            guard let part = epsv.1.split(separator: "(").last?.split(separator: ")").first,
                  let delimiter = part.first, let port = UInt16(part.dropFirst(3).prefix { $0 != delimiter }) else { throw URLError(.badServerResponse) }
            dataPort = port
        } else {
            let pasv = try control.reply("PASV")
            guard pasv.0 == 227, let part = pasv.1.split(separator: "(").last?.split(separator: ")").first else { throw URLError(.badServerResponse) }
            let octets = part.split(separator: ",").compactMap { UInt8($0) }
            guard octets.count == 6 else { throw URLError(.badServerResponse) }
            dataPort = UInt16(octets[4]) * 256 + UInt16(octets[5])
        }
        if offset > 0 {
            guard try control.reply("REST \(offset)").0 == 350 else { throw URLError(.cannotOpenFile) }
        }
        let data = try FTPWire(host: host, port: dataPort, tls: tls)
        defer { data.close() }
        let status = try control.reply(operation + " " + path).0
        if operation == "MLSD" && [500, 501, 502, 504].contains(status) { throw URLError(.unsupportedURL) }
        guard status == 150 || status == 125 else { throw URLError(.badServerResponse) }
        var output = Data()
        while output.count < limit {
            let chunk = try data.receive(limit - output.count)
            if chunk.isEmpty { break }
            output.append(chunk)
        }
        if operation != "RETR" {
            guard output.count < limit, [226, 250].contains(try control.reply().0) else { throw URLError(.badServerResponse) }
        }
        return output
    }
    private func work<T>(_ body: @escaping () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { continuation in
            DispatchQueue.global(qos: .utility).async { continuation.resume(with: Result { try body() }) }
        }
    }
    func read(_ range: Range<Int64>) async throws -> Data {
        try await work { try transfer("RETR", offset: range.lowerBound, limit: range.count) }
    }
    func list() async throws -> [LANEntry] {
        try await work {
            var machine = true
            let bytes: Data
            do { bytes = try transfer("MLSD", offset: 0, limit: 8_388_608) }
            catch let error as URLError where error.code == .unsupportedURL {
                machine = false
                bytes = try transfer("LIST", offset: 0, limit: 8_388_608)
            }
            return String(decoding: bytes, as: UTF8.self).split(whereSeparator: { $0.isNewline }).compactMap { line in
                if machine {
                    guard let split = line.firstIndex(of: " ") else { return nil }
                    var facts: [String: String] = [:]
                    for fact in line[..<split].split(separator: ";") {
                        let parts = fact.split(separator: "=", maxSplits: 1)
                        if parts.count == 2 { facts[parts[0].lowercased()] = parts[1].lowercased() }
                    }
                    guard let type = facts["type"], type == "dir" || type == "file" else { return nil }
                    return LANEntry(name: String(line[line.index(after: split)...]), directory: type == "dir", size: Int64(facts["size"] ?? "0") ?? 0)
                }
                let fields = line.split(separator: " ", maxSplits: 8, omittingEmptySubsequences: true)
                guard fields.count == 9, line.first == "d" || line.first == "-" else { return nil }
                return LANEntry(name: String(fields[8]), directory: line.first == "d", size: Int64(fields[4]) ?? 0)
            }
        }
    }
}
