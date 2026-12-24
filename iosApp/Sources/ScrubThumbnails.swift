import AVFoundation
import CoreMedia
import UIKit
import shared

/// Frames for the shared drag preview: AVFoundation reads a frame of a local file or plain HTTP(S) link off the
/// main thread and hands the shared Kotlin side Base64-encoded JPEG data (SMB / FTP / authenticated sources return nil).
final class NativeScrubThumbnails: NSObject, ScrubThumbnailBridge {
    static let shared = NativeScrubThumbnails()

    private let queue = DispatchQueue(label: "MPlayer.scrub", qos: .userInitiated)

    func frame(url: String, positionMs: Int64, widthPx: Int32, heightPx: Int32, onFrame: @escaping (String?) -> Void) {
        queue.async {
            let data = Self.render(url: url, positionMs: positionMs, widthPx: widthPx, heightPx: heightPx)
            DispatchQueue.main.async { onFrame(data) }
        }
    }

    private static func render(url: String, positionMs: Int64, widthPx: Int32, heightPx: Int32) -> String? {
        let target = URL(string: url)
            ?? url.addingPercentEncoding(withAllowedCharacters: .urlFragmentAllowed).flatMap(URL.init(string:))
        guard let target, widthPx > 0, heightPx > 0 else { return nil }
        let asset = AVURLAsset(url: target)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: CGFloat(widthPx), height: CGFloat(heightPx))
        // Android uses the closest sync frame; half a second of tolerance keeps remote files fast too.
        generator.requestedTimeToleranceBefore = CMTime(value: 1, timescale: 2)
        generator.requestedTimeToleranceAfter = CMTime(value: 1, timescale: 2)
        let time = CMTime(value: positionMs, timescale: 1000)
        guard let image = try? generator.copyCGImage(at: time, actualTime: nil),
              let data = UIImage(cgImage: image).jpegData(compressionQuality: 0.75) else { return nil }
        return data.base64EncodedString()
    }
}
