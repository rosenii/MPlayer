import AVFoundation
import AVKit
import Libmpv
import UIKit

/// System picture in picture over mpv. The system only floats an AVFoundation layer, so for as long as it is up mpv
/// renders with its software renderer into pixel buffers (CPU only, which also works in background) instead of Metal.
///
/// Everything runs on the main thread except `render()`, which stays on `queue` and calls nothing but the render API
/// (other libmpv calls there can deadlock).
final class PictureInPictureSession: NSObject, AVPictureInPictureControllerDelegate, AVPictureInPictureSampleBufferPlaybackDelegate {
    /// True when the window never appeared.
    var onEnd: ((Bool) -> Void)?

    private let mpv: OpaquePointer
    private let host: UIView
    private let width: Int
    private let height: Int
    private let display = AVSampleBufferDisplayLayer()
    private let queue = DispatchQueue(label: "MPlayer.pip.render", qos: .userInteractive)
    private var context: OpaquePointer?           // read on `queue`, changed through queue.sync
    private var pool: CVPixelBufferPool?
    private var controller: AVPictureInPictureController?
    private var timer: Timer?
    private var waited = 0
    private var shown = false
    private var ended = false

    init(mpv: OpaquePointer, host: UIView, videoWidth: Int, videoHeight: Int) {
        self.mpv = mpv
        self.host = host
        // The window is small: at most 960 wide keeps software rendering affordable. Multiples of 16 keep rows aligned.
        let scale = min(1.0, 960.0 / Double(max(videoWidth, videoHeight)))
        width = max(16, Int(Double(videoWidth) * scale) / 16 * 16)
        height = max(16, Int(Double(videoHeight) * scale) / 2 * 2)
        super.init()
    }

    func start() -> Bool {
        let attributes: [String: Any] = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: width,
            kCVPixelBufferHeightKey as String: height,
            kCVPixelBufferBytesPerRowAlignmentKey as String: 64,
            kCVPixelBufferIOSurfacePropertiesKey as String: [String: Any](),
        ]
        CVPixelBufferPoolCreate(nil, nil, attributes as CFDictionary, &pool)
        guard pool != nil else { return false }

        set("vid", "no")
        var created: OpaquePointer?
        let result: Int32 = MPV_RENDER_API_TYPE_SW.withCString { api in
            var params = [
                mpv_render_param(type: MPV_RENDER_PARAM_API_TYPE, data: UnsafeMutableRawPointer(mutating: api)),
                mpv_render_param(type: MPV_RENDER_PARAM_INVALID, data: nil),
            ]
            return mpv_render_context_create(&created, mpv, &params)
        }
        guard result >= 0, let created else {
            set("vid", "auto")
            return false
        }
        context = created
        mpv_render_context_set_update_callback(created, { pointer in
            let session = Unmanaged<PictureInPictureSession>.fromOpaque(pointer!).takeUnretainedValue()
            session.queue.async { session.render() }
        }, Unmanaged.passUnretained(self).toOpaque())
        set("hwdec", "videotoolbox-copy")
        set("vo", "libmpv")
        set("vid", "auto")
        refreshFrame()

        display.frame = host.bounds
        display.videoGravity = .resizeAspect
        display.backgroundColor = UIColor.black.cgColor
        var timebase: CMTimebase?
        CMTimebaseCreateWithSourceClock(allocator: nil, sourceClock: CMClockGetHostTimeClock(), timebaseOut: &timebase)
        display.controlTimebase = timebase
        syncTimebase()
        host.layer.addSublayer(display)

        let source = AVPictureInPictureController.ContentSource(sampleBufferDisplayLayer: display, playbackDelegate: self)
        let pictureInPicture = AVPictureInPictureController(contentSource: source)
        pictureInPicture.delegate = self
        controller = pictureInPicture
        // It becomes possible a moment after the first frame.
        timer = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in self?.tick() }
        return true
    }

    /// Gives mpv its Metal output back. Safe to call more than once.
    func end() {
        if ended { return }
        ended = true
        timer?.invalidate()
        timer = nil
        controller?.delegate = nil
        if controller?.isPictureInPictureActive == true { controller?.stopPictureInPicture() }
        controller = nil
        set("vid", "no")
        queue.sync {
            if let context {
                mpv_render_context_set_update_callback(context, nil, nil)
                mpv_render_context_free(context)
            }
            context = nil
        }
        set("vo", "gpu-next")
        set("hwdec", "videotoolbox")
        set("vid", "auto")
        refreshFrame()
        display.removeFromSuperlayer()
        onEnd?(!shown)
    }

    private func tick() {
        syncTimebase()
        controller?.invalidatePlaybackState()
        if shown { return }
        waited += 1
        if controller?.isPictureInPicturePossible == true, controller?.isPictureInPictureActive == false {
            controller?.startPictureInPicture()
        }
        if waited > 16 { end() }
    }

    private func render() {
        guard let context, let pool else { return }
        if mpv_render_context_update(context) & UInt64(MPV_RENDER_UPDATE_FRAME.rawValue) == 0 { return }
        var created: CVPixelBuffer?
        CVPixelBufferPoolCreatePixelBuffer(nil, pool, &created)
        guard let buffer = created else { return }
        CVPixelBufferLockBaseAddress(buffer, [])
        guard let base = CVPixelBufferGetBaseAddress(buffer) else { CVPixelBufferUnlockBaseAddress(buffer, []); return }
        var size: [Int32] = [Int32(width), Int32(height)]
        var stride = CVPixelBufferGetBytesPerRow(buffer)
        let result: Int32 = "bgr0".withCString { format in
            size.withUnsafeMutableBytes { sizePointer in
                withUnsafeMutablePointer(to: &stride) { stridePointer in
                    var params = [
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_SIZE, data: sizePointer.baseAddress),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_FORMAT, data: UnsafeMutableRawPointer(mutating: format)),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_STRIDE, data: UnsafeMutableRawPointer(stridePointer)),
                        mpv_render_param(type: MPV_RENDER_PARAM_SW_POINTER, data: base),
                        mpv_render_param(type: MPV_RENDER_PARAM_INVALID, data: nil),
                    ]
                    return mpv_render_context_render(context, &params)
                }
            }
        }
        // "bgr0" leaves the fourth byte zero, which a BGRA layer would read as transparent.
        let pixels = base.assumingMemoryBound(to: UInt8.self)
        for row in 0..<height {
            var offset = row * stride + 3
            for _ in 0..<width {
                pixels[offset] = 255
                offset += 4
            }
        }
        CVPixelBufferUnlockBaseAddress(buffer, [])
        if result >= 0 { enqueue(buffer) }
    }

    private func enqueue(_ buffer: CVPixelBuffer) {
        var format: CMVideoFormatDescription?
        CMVideoFormatDescriptionCreateForImageBuffer(allocator: nil, imageBuffer: buffer, formatDescriptionOut: &format)
        guard let format else { return }
        var timing = CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: CMTimebaseGetTime(display.controlTimebase!), decodeTimeStamp: .invalid)
        var sample: CMSampleBuffer?
        CMSampleBufferCreateReadyWithImageBuffer(allocator: nil, imageBuffer: buffer, formatDescription: format, sampleTiming: &timing, sampleBufferOut: &sample)
        guard let sample else { return }
        if let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true), CFArrayGetCount(attachments) > 0 {
            let first = unsafeBitCast(CFArrayGetValueAtIndex(attachments, 0), to: CFMutableDictionary.self)
            CFDictionarySetValue(first, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(),
                                 Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
        }
        if display.status == .failed { display.flush() }
        display.enqueue(sample)
    }

    // MARK: - mpv

    private func set(_ name: String, _ value: String) { mpv_set_property_string(mpv, name, value) }

    private func number(_ name: String) -> Double {
        var value: Double = 0
        mpv_get_property(mpv, name, MPV_FORMAT_DOUBLE, &value)
        return value
    }

    private var paused: Bool {
        var value: Int32 = 0
        mpv_get_property(mpv, "pause", MPV_FORMAT_FLAG, &value)
        return value != 0
    }

    private func seek(_ seconds: Double) {
        let words: [String] = ["seek", String(seconds), "relative+exact"]
        var args: [UnsafePointer<CChar>?] = words.map { UnsafePointer(strdup($0)) }
        args.append(nil)
        args.withUnsafeMutableBufferPointer { _ = mpv_command(mpv, $0.baseAddress) }
        args.forEach { free(UnsafeMutablePointer(mutating: $0)) }
    }

    /// A paused picture is only drawn into a new output after a seek.
    private func refreshFrame() { if paused { seek(0) } }

    private func syncTimebase() {
        guard let timebase = display.controlTimebase else { return }
        CMTimebaseSetTime(timebase, time: CMTime(seconds: number("time-pos"), preferredTimescale: 1000))
        CMTimebaseSetRate(timebase, rate: paused ? 0 : 1)
    }

    // MARK: - AVKit

    func pictureInPictureControllerDidStartPictureInPicture(_ controller: AVPictureInPictureController) { shown = true }

    func pictureInPictureControllerDidStopPictureInPicture(_ controller: AVPictureInPictureController) { end() }

    func pictureInPictureController(_ controller: AVPictureInPictureController, failedToStartPictureInPictureWithError error: Error) { end() }

    func pictureInPictureController(_ controller: AVPictureInPictureController,
                                    restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void) {
        completionHandler(true)
    }

    func pictureInPictureController(_ controller: AVPictureInPictureController, setPlaying playing: Bool) {
        set("pause", playing ? "no" : "yes")
        syncTimebase()
        controller.invalidatePlaybackState()
    }

    func pictureInPictureControllerTimeRangeForPlayback(_ controller: AVPictureInPictureController) -> CMTimeRange {
        let duration = number("duration")
        // An unbounded range is how a live stream is shown.
        if duration <= 0 { return CMTimeRange(start: .negativeInfinity, duration: .positiveInfinity) }
        return CMTimeRange(start: .zero, duration: CMTime(seconds: duration, preferredTimescale: 1000))
    }

    func pictureInPictureControllerIsPlaybackPaused(_ controller: AVPictureInPictureController) -> Bool { paused }

    func pictureInPictureController(_ controller: AVPictureInPictureController, didTransitionToRenderSize newRenderSize: CMVideoDimensions) {}

    func pictureInPictureController(_ controller: AVPictureInPictureController, skipByInterval skipInterval: CMTime,
                                    completion completionHandler: @escaping () -> Void) {
        seek(skipInterval.seconds)
        completionHandler()
    }
}
