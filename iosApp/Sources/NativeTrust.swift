import CryptoKit
import Foundation
import Security
import shared

/// Certificates the user chose to trust, one SHA-256 fingerprint set per "https://host:port". The system check comes
/// first; a pinned certificate is accepted only when it fails. Everything else is handled as usual.
final class NativeTrust: NSObject, TlsBridge, URLSessionDelegate {
    static let shared = NativeTrust()

    private let lock = NSLock()
    private var pins: [String: Set<String>] = [:]
    private var current: URLSession?

    var session: URLSession {
        lock.lock()
        defer { lock.unlock() }
        if let current { return current }
        let created = URLSession(configuration: .default, delegate: self, delegateQueue: nil)
        current = created
        return created
    }

    func isPinned(_ origin: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return pins[origin] != nil
    }

    func setPins(pins next: [String: String]) {
        let parsed = next.mapValues { Set($0.split(separator: " ").map(String.init)) }
        lock.lock()
        defer { lock.unlock() }
        guard parsed != pins else { return }
        pins = parsed
        // Open connections keep the trust they were made with: start over.
        current?.finishTasksAndInvalidate()
        current = nil
    }

    func inspect(url: String, result: CertificateResult) {
        guard let target = URL(string: url) else {
            result.complete(derBase64: nil, sha256: nil)
            return
        }
        let delegate = InspectDelegate(result: result)
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        var request = URLRequest(url: target, timeoutInterval: 10)
        request.httpMethod = "HEAD"
        session.dataTask(with: request).resume()
        session.finishTasksAndInvalidate()
    }

    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        let space = challenge.protectionSpace
        guard space.authenticationMethod == NSURLAuthenticationMethodServerTrust, let trust = space.serverTrust else {
            completionHandler(.performDefaultHandling, nil)
            return
        }
        let host = space.host.lowercased()
        let key = "https://\(host.contains(":") ? "[\(host)]" : host):\(space.port)"
        lock.lock()
        let pinned = pins[key]
        lock.unlock()
        guard let pinned, !SecTrustEvaluateWithError(trust, nil),
              let leaf = Self.leaf(trust), pinned.contains(Self.fingerprint(leaf)) else {
            completionHandler(.performDefaultHandling, nil)
            return
        }
        completionHandler(.useCredential, URLCredential(trust: trust))
    }

    fileprivate static func leaf(_ trust: SecTrust) -> Data? {
        guard let chain = SecTrustCopyCertificateChain(trust) as? [SecCertificate], let first = chain.first else { return nil }
        return SecCertificateCopyData(first) as Data
    }

    fileprivate static func fingerprint(_ der: Data) -> String {
        SHA256.hash(data: der).map { String(format: "%02X", $0) }.joined()
    }
}

/// Reads the certificate during the handshake and stops there, so nothing is sent to a server not yet trusted.
private final class InspectDelegate: NSObject, URLSessionTaskDelegate {
    private let result: CertificateResult
    private var der: Data?

    init(result: CertificateResult) {
        self.result = result
    }

    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
                    completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              let trust = challenge.protectionSpace.serverTrust else {
            completionHandler(.performDefaultHandling, nil)
            return
        }
        der = NativeTrust.leaf(trust)
        completionHandler(.cancelAuthenticationChallenge, nil)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        result.complete(derBase64: der?.base64EncodedString(), sha256: der.map(NativeTrust.fingerprint))
    }
}
