import Foundation
import AMSMB2
import shared

struct LANRequest: Decodable {
    let address, username, password, path: String
    let size: Int64
}
struct LANEntry: Encodable {
    let name: String
    let directory: Bool
    let size: Int64
}

protocol LANReader {
    func list() async throws -> [LANEntry]
    func read(_ range: Range<Int64>) async throws -> Data
}

private actor SMBReader: LANReader {
    private let client: SMB2Manager
    private let share, path: String
    private var connected = false

    init(_ request: LANRequest) throws {
        guard var url = URLComponents(string: request.address), url.scheme?.lowercased() == "smb",
              url.host != nil, url.user == nil, url.password == nil else { throw URLError(.badURL) }
        let parts = (url.path + "/" + request.path).split(separator: "/").map(String.init)
        guard !parts.contains(".."), !parts.contains(".") else { throw URLError(.badURL) }
        share = parts.first ?? ""
        path = "/" + parts.dropFirst().joined(separator: "/")
        url.path = ""; url.query = nil; url.fragment = nil
        let credential = URLCredential(user: request.username.isEmpty ? "guest" : request.username,
                                       password: request.password, persistence: .none)
        guard let server = url.url, let manager = SMB2Manager(url: server, credential: credential) else { throw URLError(.badURL) }
        client = manager
    }
    private func connect() async throws {
        if !connected { try await client.connectShare(name: share); connected = true }
    }
    func list() async throws -> [LANEntry] {
        if share.isEmpty {
            let shares = try await client.listShares(enumerateHidden: false)
            return shares.map { LANEntry(name: $0.name, directory: true, size: 0) }
        }
        try await connect()
        let files = try await client.contentsOfDirectory(atPath: path)
        return files.compactMap { info in
            guard let name = info[.nameKey] as? String, name != ".", name != ".." else { return nil }
            let directory = (info[.fileResourceTypeKey] as? URLFileResourceType) == .directory
            return LANEntry(name: name, directory: directory, size: (info[.fileSizeKey] as? NSNumber)?.int64Value ?? 0)
        }
    }
    func read(_ range: Range<Int64>) async throws -> Data {
        guard !share.isEmpty, path != "/" else { throw URLError(.badURL) }
        try await connect()
        return try await client.contents(atPath: path, range: range)
    }
}

final class NativeLAN: NSObject, LanProvider {
    static let sharedInstance = NativeLAN()
    func reader(_ request: LANRequest) throws -> LANReader {
        switch URLComponents(string: request.address)?.scheme?.lowercased() {
        case "smb": return try SMBReader(request)
        case "ftp", "ftps": return try FTPReader(request)
        default: throw URLError(.unsupportedURL)
        }
    }
    func download(request: String, destination: String, result: LanDownloadResult) {
        Task {
            var ok = false
            do {
                let config = try JSONDecoder().decode(LANRequest.self, from: Data(request.utf8))
                let source = try reader(config)
                guard FileManager.default.createFile(atPath: destination, contents: nil),
                      let handle = FileHandle(forWritingAtPath: destination) else { throw URLError(.cannotCreateFile) }
                defer { try? handle.close() }
                var offset: Int64 = 0
                while offset < config.size {
                    let data = try await source.read(offset..<min(offset + 4_194_304, config.size))
                    if data.isEmpty { throw URLError(.networkConnectionLost) }
                    try handle.write(contentsOf: data)
                    offset += Int64(data.count)
                    let written = offset
                    let proceed = await MainActor.run { result.progress(bytes: written) }
                    if !proceed { throw CancellationError() }
                }
                ok = true
            } catch {
                try? FileManager.default.removeItem(atPath: destination)
            }
            let done = ok
            await MainActor.run { result.complete(ok: done) }
        }
    }
    func directory(request: String, result: LanListingResult) {
        Task {
            let response: String?
            do {
                let config = try JSONDecoder().decode(LANRequest.self, from: Data(request.utf8))
                let entries = try await reader(config).list()
                response = String(data: try JSONEncoder().encode(entries), encoding: .utf8)
            } catch { response = nil }
            await MainActor.run { result.complete(json: response) }
        }
    }
}
