import AVFoundation
import AVKit
import Libmpv
import UIKit
import shared

/// MoltenVK briefly sets a 1x1 drawable to finish a presentation, and EDR can only be switched on the main thread.
/// Both workarounds come from MPVKit's demo player.
private final class MPVMetalLayer: CAMetalLayer {
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set { if newValue.width > 1 && newValue.height > 1 { super.drawableSize = newValue } }
    }
    override var wantsExtendedDynamicRangeContent: Bool {
        get { super.wantsExtendedDynamicRangeContent }
        set {
            if Thread.isMainThread { super.wantsExtendedDynamicRangeContent = newValue }
            else { DispatchQueue.main.sync { super.wantsExtendedDynamicRangeContent = newValue } }
        }
    }
}

private final class MPVVideoView: UIView {
    let metalLayer = MPVMetalLayer()
    init() {
        super.init(frame: UIScreen.main.bounds)
        backgroundColor = .black
        isUserInteractionEnabled = false
        metalLayer.framebufferOnly = true
        metalLayer.backgroundColor = UIColor.black.cgColor
        metalLayer.contentsScale = UIScreen.main.nativeScale
        metalLayer.frame = bounds
        layer.addSublayer(metalLayer)
    }
    required init?(coder: NSCoder) { fatalError("not used") }
    override func layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        // Bounds and position rather than frame: the layer may carry a zoom transform.
        metalLayer.bounds = CGRect(origin: .zero, size: bounds.size)
        metalLayer.position = CGPoint(x: bounds.midX, y: bounds.midY)
        layer.sublayers?.filter { $0 is AVSampleBufferDisplayLayer }.forEach { $0.frame = bounds }
        CATransaction.commit()
    }
}

/// iOS's side of the shared MpvEngineCore (which holds all the mpv behaviour): the C binding, the Metal view,
/// picture in picture and system events. mpv events are read on `events`, and the core is driven from there.
final class MPVPlayerEngine: NSObject, MpvBackend, PlayerVideoOutput {
    static let sharedInstance = MPVPlayerEngine()

    /// What the app plays through.
    private(set) lazy var controller = MpvEngineCore(backend: self, platform: makePlatform())

    private let view = MPVVideoView()
    private var mpv: OpaquePointer?
    private var initialized = false
    private let events = DispatchQueue(label: "MPlayer.mpv.events", qos: .userInitiated)
    private var videoSuspended = false
    private var pip: PictureInPictureSession?

    private override init() {
        super.init()
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(interrupted(_:)), name: AVAudioSession.interruptionNotification, object: nil)
        center.addObserver(self, selector: #selector(routeChanged(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
        center.addObserver(self, selector: #selector(enteredBackground), name: UIApplication.didEnterBackgroundNotification, object: nil)
        center.addObserver(self, selector: #selector(enteringForeground), name: UIApplication.willEnterForegroundNotification, object: nil)
    }

    func videoView() -> UIView { view }

    private func makePlatform() -> MpvPlatform {
        var options = [
            "vo": "gpu-next", "gpu-api": "vulkan", "gpu-context": "moltenvk", "hwdec": "videotoolbox",
            "target-colorspace-hint": "yes",
            // Without this mpv's audiounit output makes the session "mix with others", and iOS then shows no
            // now-playing card on the lock screen / Control Center and sends no remote commands.
            "audio-exclusive": "yes",
        ]
        // MPVKit turns certificate checks off by default; the core turns them on, with the bundled Mozilla roots.
        if let roots = Bundle.main.path(forResource: "cacert", ofType: "pem") { options["tls-ca-file"] = roots }
        return MpvPlatform(
            options: options,
            hardwareDecoder: "videotoolbox",
            softwareDecoder: "no",
            userAgent: nil,
            capabilities: PlayerCapabilities(
                audioDelay: true,
                audioChannels: true,
                videoColor: true,
                subtitleStyle: true,
                subtitleDelay: true,
                secondarySubtitles: true,
                secondaryStylable: false,
                externalSubtitles: true,
                decoderChoice: false
            ),
            selectAddedSubtitle: false,
            exactSeek: true,
            // MPVKit 1.1.1 is built with --disable-filters and re-enables a list without aecho and acompressor;
            // the reverb is built from firequalizer instead.
            audioFilters: ["equalizer", "volume", "firequalizer", "aresample"]
        )
    }

    // MARK: - PlayerVideoOutput

    func setLandscape(landscape: Bool) {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive }
            ?? scenes.first { $0.activationState == .foregroundInactive }
            ?? scenes.first
        guard let scene = scene else { return }
        // Both landscape directions, matching Android's sensor orientation (the old value forced landscapeRight only).
        let mask: UIInterfaceOrientationMask = landscape ? .landscape : .portrait
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
    }

    func setTransform(scale: Float, offsetX: Float, offsetY: Float) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        view.metalLayer.setAffineTransform(
            CGAffineTransform(a: CGFloat(scale), b: 0, c: 0, d: CGFloat(scale), tx: CGFloat(offsetX), ty: CGFloat(offsetY)))
        CATransaction.commit()
    }

    func setAspect(mode: Int32) { controller.setAspect(mode: mode) }

    func setProperties(properties: [String: String]) { controller.setProperties(properties: properties) }

    // MARK: - Picture in picture

    func pictureInPictureSupported() -> Bool { AVPictureInPictureController.isPictureInPictureSupported() }

    func startPictureInPicture(listener: PictureInPictureListener) {
        guard pip == nil else { return }
        guard let mpv, let width = Int(getProperty(name: "video-params/dw") ?? ""),
              let height = Int(getProperty(name: "video-params/dh") ?? ""), width > 0, height > 0 else {
            listener.onFailed()
            return
        }
        let session = PictureInPictureSession(mpv: mpv, host: view, videoWidth: width, videoHeight: height)
        session.onEnd = { [weak self] failed in
            guard let self else { return }
            self.pip = nil
            if failed { listener.onFailed() }
            // Closed while the app was away: the GPU output must not render there.
            if UIApplication.shared.applicationState == .background { self.enteredBackground() }
        }
        pip = session
        if !session.start() {
            pip = nil
            listener.onFailed()
        }
    }

    // MARK: - MpvBackend

    func create() -> Bool {
        if mpv != nil { return true }
        guard let handle = mpv_create() else { return false }
        var layer = view.metalLayer
        mpv_set_option(handle, "wid", MPV_FORMAT_INT64, &layer)
        mpv = handle
        return true
    }

    func setOption(name: String, value: String) {
        if let mpv, !initialized { mpv_set_option_string(mpv, name, value) }
    }

    func launch() -> Bool {
        guard let handle = mpv else { return false }
        guard mpv_initialize(handle) >= 0 else {
            mpv_terminate_destroy(handle)
            mpv = nil
            return false
        }
        initialized = true
        mpv_stream_cb_add_ro(handle, LANStreams.scheme, nil, lanStreamOpen)
        mpv_set_wakeup_callback(handle, { context in
            Unmanaged<MPVPlayerEngine>.fromOpaque(context!).takeUnretainedValue().drain()
        }, Unmanaged.passUnretained(self).toOpaque())
        return true
    }

    func observe(name: String, format: MpvFormat) {
        guard let mpv else { return }
        let native = format == .number ? MPV_FORMAT_DOUBLE : format == .flag ? MPV_FORMAT_FLAG : MPV_FORMAT_NONE
        mpv_observe_property(mpv, 0, name, native)
    }

    func getProperty(name: String) -> String? {
        guard let mpv, let raw = mpv_get_property_string(mpv, name) else { return nil }
        defer { mpv_free(raw) }
        return String(cString: raw)
    }

    func setProperty(name: String, value: String) {
        if let mpv { mpv_set_property_string(mpv, name, value) }
    }

    func command(args: [String]) -> Int32 {
        guard let mpv else { return -1 }
        var pointers: [UnsafePointer<CChar>?] = args.map { UnsafePointer(strdup($0)) }
        pointers.append(nil)
        defer { pointers.forEach { free(UnsafeMutablePointer(mutating: $0)) } }
        return pointers.withUnsafeMutableBufferPointer { mpv_command(mpv, $0.baseAddress) }
    }

    func errorText(code: Int32) -> String { String(cString: mpv_error_string(code)) }

    func resolve(media: PlayerMedia) -> MpvSource {
        var url = media.url
        if let request = media.lanRequest {
            guard let lan = LANStreams.register(request) else {
                return MpvSource(url: nil, headers: [], error: PlayerError(kind: .network, message: "Network media unavailable"))
            }
            url = lan
        } else if let relayed = PinnedRelay.shared.localURL(for: url) {
            // A certificate the user accepted: mpv cannot check it, the relay does (tls-verify stays on for all else).
            url = relayed
        }
        return MpvSource(url: url, headers: media.headers, error: nil)
    }

    func resolveSubtitle(url: String) -> String? { url }

    func runWhenVideoReady(block: @escaping () -> Void) { block() }

    func cancelVideoReady() {}

    func writeShader(fileName: String, source: String) -> String? {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
        return (try? source.write(to: file, atomically: true, encoding: .utf8)) != nil ? file.path : nil
    }

    func deleteShader(path: String) { try? FileManager.default.removeItem(atPath: path) }

    func runOnMain(block: @escaping () -> Void) { DispatchQueue.main.async(execute: block) }

    func onPlayRequested() {}

    func onStop() {
        pip?.end()
        LANStreams.clear()
    }

    // MARK: - Events

    private func drain() {
        events.async { [self] in
            while let mpv, let pointer = mpv_wait_event(mpv, 0), pointer.pointee.event_id != MPV_EVENT_NONE {
                handle(pointer.pointee)
            }
        }
    }

    private func handle(_ event: mpv_event) {
        switch event.event_id {
        case MPV_EVENT_START_FILE:
            controller.onStartFile(entry: event.data.assumingMemoryBound(to: mpv_event_start_file.self).pointee.playlist_entry_id)
        case MPV_EVENT_FILE_LOADED:
            controller.onFileLoaded()
        case MPV_EVENT_END_FILE:
            let end = event.data.assumingMemoryBound(to: mpv_event_end_file.self).pointee
            let failed = end.reason == MPV_END_FILE_REASON_ERROR
            controller.onEndFile(entry: KotlinLong(value: end.playlist_entry_id), failed: KotlinBoolean(value: failed),
                                 detail: failed ? String(cString: mpv_error_string(end.error)) : nil)
        case MPV_EVENT_PROPERTY_CHANGE:
            let property = event.data.assumingMemoryBound(to: mpv_event_property.self).pointee
            let name = String(cString: property.name)
            if property.format == MPV_FORMAT_DOUBLE, let data = property.data {
                controller.onDoubleProperty(name: name, value: data.assumingMemoryBound(to: Double.self).pointee)
            } else if property.format == MPV_FORMAT_FLAG, let data = property.data {
                controller.onFlagProperty(name: name, value: data.assumingMemoryBound(to: Int32.self).pointee != 0)
            } else {
                controller.onPropertyChanged(name: name)
            }
        default:
            break
        }
    }

    // MARK: - System events

    @objc private func interrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        let options = AVAudioSession.InterruptionOptions(rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
        DispatchQueue.main.async { [self] in
            controller.listener?.onInterruption(began: type == .began, shouldResume: options.contains(.shouldResume))
        }
    }

    @objc private func routeChanged(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
              AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
        DispatchQueue.main.async { [self] in controller.listener?.onOutputLost() }
    }

    // Metal must not render in the background: drop the video track there and keep the audio.
    @objc private func enteredBackground() {
        // Picture in picture renders on the CPU and keeps its video track.
        guard mpv != nil, pip == nil, getProperty(name: "vid") != "no" else { return }
        videoSuspended = true
        setProperty(name: "vid", value: "no")
    }

    @objc private func enteringForeground() {
        if videoSuspended { setProperty(name: "vid", value: "auto") }
        videoSuspended = false
    }
}
