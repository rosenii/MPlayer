import Foundation
import AVFoundation
import ObjectiveC
import UniformTypeIdentifiers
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
    private func reader(_ request: LANRequest) throws -> LANReader {
        switch URLComponents(string: request.address)?.scheme?.lowercased() {
        case "smb": return try SMBReader(request)
        case "ftp", "ftps": return try FTPReader(request)
        default: throw URLError(.unsupportedURL)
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
    func playerItem(request: String) -> AVPlayerItem? {
        guard let config = try? JSONDecoder().decode(LANRequest.self, from: Data(request.utf8)),
              config.size > 0, let reader = try? reader(config) else { return nil }
        let loader = LANResourceLoader(config, reader)
        var mediaURL = URL(string: "mplayer-lan://media/" + UUID().uuidString)!
        let ext = (config.path as NSString).pathExtension
        if !ext.isEmpty { mediaURL.appendPathExtension(ext) }
        let asset = AVURLAsset(url: mediaURL)
        asset.resourceLoader.setDelegate(loader, queue: .main)
        objc_setAssociatedObject(asset, &loaderKey, loader, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        return AVPlayerItem(asset: asset)
    }
}

private var loaderKey: UInt8 = 0
private final class LANResourceLoader: NSObject, AVAssetResourceLoaderDelegate {
    let size: Int64
    let contentType: String
    let reader: LANReader
    var tasks: [ObjectIdentifier: Task<Void, Never>] = [:]
    init(_ config: LANRequest, _ reader: LANReader) {
        self.reader = reader
        size = config.size
        contentType = UTType(filenameExtension: (config.path as NSString).pathExtension)?.identifier ?? UTType.data.identifier
    }
    func resourceLoader(_ loader: AVAssetResourceLoader, shouldWaitForLoadingOfRequestedResource request: AVAssetResourceLoadingRequest) -> Bool {
        if let info = request.contentInformationRequest {
            info.contentLength = size
            info.contentType = contentType
            info.isByteRangeAccessSupported = true
        }
        guard let data = request.dataRequest else { request.finishLoading(); return true }
        let key = ObjectIdentifier(request)
        tasks[key] = Task { @MainActor [weak self] in
            guard let self else { return }
            defer { self.tasks[key] = nil }
            do {
                var pos = max(data.requestedOffset, data.currentOffset)
                guard data.requestedOffset >= 0, data.requestedLength >= 0, pos >= 0, pos <= size else { throw URLError(.badServerResponse) }
                let end = data.requestsAllDataToEndOfResource ? size : data.requestedOffset + min(Int64(data.requestedLength), size - data.requestedOffset)
                while pos < end {
                    try Task.checkCancellation()
                    let count = min(end - pos, 512 * 1024)
                    let chunk = try await reader.read(pos..<(pos + count))
                    try Task.checkCancellation()
                    guard !chunk.isEmpty, chunk.count <= count else { throw URLError(.cannotDecodeContentData) }
                    data.respond(with: chunk)
                    pos += Int64(chunk.count)
                }
                request.finishLoading()
            } catch { if !request.isCancelled { request.finishLoading(with: error) } }
        }
        return true
    }
    func resourceLoader(_ loader: AVAssetResourceLoader, didCancel request: AVAssetResourceLoadingRequest) {
        tasks.removeValue(forKey: ObjectIdentifier(request))?.cancel()
    }
}
