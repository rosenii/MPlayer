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

/// One mpv core for the life of the app. Public methods run on the main thread; events are read on `events`
/// and posted back to main, dropped when they belong to a file that has been replaced since.
final class MPVPlayerEngine: NSObject, PlayerEngine, PlayerVideoOutput {
    static let sharedInstance = MPVPlayerEngine()

    var listener: PlayerEngineListener?

    var capabilities: PlayerCapabilities {
        PlayerCapabilities(
            audioDelay: true,
            audioChannels: true,
            videoColor: true,
            subtitleStyle: true,
            subtitleDelay: true,
            secondarySubtitles: true,
            externalSubtitles: true,
            decoderChoice: false
        )
    }

    private let view = MPVVideoView()
    private var mpv: OpaquePointer?
    private let events = DispatchQueue(label: "MPlayer.mpv.events", qos: .userInitiated)
    private var currentEntry: Int64 = -1          // main thread only
    private var eventEntry: Int64 = -1            // events queue only
    private var lastPositionMs: Int64 = -1000     // events queue only
    private var lastBufferedMs: Int64 = -1        // events queue only
    private var videoSuspended = false
    private var pip: PictureInPictureSession?
    private var audioDelayMs: Int64 = 0
    private var channelMode: Int32 = 0

    private override init() {
        super.init()
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(interrupted(_:)), name: AVAudioSession.interruptionNotification, object: nil)
        center.addObserver(self, selector: #selector(routeChanged(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
        center.addObserver(self, selector: #selector(enteredBackground), name: UIApplication.didEnterBackgroundNotification, object: nil)
        center.addObserver(self, selector: #selector(enteringForeground), name: UIApplication.willEnterForegroundNotification, object: nil)
    }

    func videoView() -> UIView { view }

    // MARK: - Setup

    private func core() -> OpaquePointer? {
        if let mpv { return mpv }
        guard let handle = mpv_create() else { return nil }
        var layer = view.metalLayer
        mpv_set_option(handle, "wid", MPV_FORMAT_INT64, &layer)
        var options = [
            "vo": "gpu-next", "gpu-api": "vulkan", "gpu-context": "moltenvk", "hwdec": "videotoolbox",
            "target-colorspace-hint": "yes",
            "keep-open": "yes",            // the finished file stays seekable, so repeat works
            "audio-display": "no",         // the app draws cover art itself
            "sub-auto": "fuzzy",
            "subs-fallback": "yes",
            "cache": "yes", "demuxer-max-bytes": "64MiB", "demuxer-max-back-bytes": "16MiB",
        ]
        // MPVKit turns certificate checks off by default; turn them back on with the bundled Mozilla roots.
        options["tls-verify"] = "yes"
        if let roots = Bundle.main.path(forResource: "cacert", ofType: "pem") { options["tls-ca-file"] = roots }
        for (name, value) in options { mpv_set_option_string(handle, name, value) }
        guard mpv_initialize(handle) >= 0 else { mpv_terminate_destroy(handle); return nil }
        mpv_stream_cb_add_ro(handle, LANStreams.scheme, nil, lanStreamOpen)
        for name in ["time-pos", "duration", "demuxer-cache-time"] { mpv_observe_property(handle, 0, name, MPV_FORMAT_DOUBLE) }
        for name in ["pause", "paused-for-cache", "seeking", "eof-reached"] { mpv_observe_property(handle, 0, name, MPV_FORMAT_FLAG) }
        for name in ["track-list", "video-params"] { mpv_observe_property(handle, 0, name, MPV_FORMAT_NONE) }
        mpv = handle
        mpv_set_wakeup_callback(handle, { context in
            Unmanaged<MPVPlayerEngine>.fromOpaque(context!).takeUnretainedValue().drain()
        }, Unmanaged.passUnretained(self).toOpaque())
        return handle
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

    func setProperties(properties: [String: String]) {
        guard core() != nil else { return }
        for (name, value) in properties { set(name, value) }
    }

    private var shaderFile: URL?

    func setShader(source: String?) {
        guard core() != nil else { return }
        let previous = shaderFile
        shaderFile = nil
        if let source {
            // A new name each time: mpv does not reload a file it has already read.
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("color-\(UUID().uuidString).glsl")
            if (try? source.write(to: file, atomically: true, encoding: .utf8)) != nil { shaderFile = file }
        }
        set("glsl-shaders", shaderFile?.path ?? "")
        if let previous { try? FileManager.default.removeItem(at: previous) }
    }

    // MARK: - Picture in picture

    func pictureInPictureSupported() -> Bool { AVPictureInPictureController.isPictureInPictureSupported() }

    func startPictureInPicture(listener: PictureInPictureListener) {
        guard pip == nil else { return }
        guard let mpv, let width = int("video-params/dw"), let height = int("video-params/dh"), width > 0, height > 0 else {
            listener.onFailed()
            return
        }
        let session = PictureInPictureSession(mpv: mpv, host: view, videoWidth: Int(width), videoHeight: Int(height))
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

    // MARK: - PlayerEngine

    func load(media: PlayerMedia) {
        currentEntry = -1
        guard core() != nil else { listener?.onError(error: PlayerError(kind: .engineunavailable, message: "mpv could not be started")); return }
        var url = media.url
        if let request = media.lanRequest {
            guard let lan = LANStreams.register(request) else { listener?.onError(error: PlayerError(kind: .network, message: "Network media unavailable")); return }
            url = lan
        }
        // A certificate the user accepted: mpv cannot check it, the relay does (tls-verify stays on for all else).
        if media.lanRequest == nil, let relayed = PinnedRelay.shared.localURL(for: url) { url = relayed }
        // Appended one by one: setting the list as a single string would split values that contain commas
        // (browser User-Agents do).
        command(["change-list", "http-header-fields", "clr", ""])
        for header in media.headers { command(["change-list", "http-header-fields", "append", header]) }
        set("start", media.startMs > 0 ? String(Double(media.startMs) / 1000) : "none")
        set("pause", media.paused ? "yes" : "no")
        set("sub-delay", "0")
        set("aid", "auto")
        set("sid", "auto")
        set("secondary-sid", "no")
        let result = command(["loadfile", url, "replace"])
        guard result >= 0 else { listener?.onError(error: PlayerError(kind: .source, message: String(cString: mpv_error_string(result)))); return }
        currentEntry = int("playlist/0/id") ?? -1
    }

    func stop() {
        currentEntry = -1
        pip?.end()
        LANStreams.clear()
        if mpv != nil { command(["stop"]) }
    }

    func setPaused(paused: Bool) { set("pause", paused ? "yes" : "no") }

    func seek(ms: Int64) { if mpv != nil { command(["seek", String(Double(ms) / 1000), "absolute+exact"]) } }

    func setSpeed(speed: Float) { _ = core(); set("speed", String(speed)) }

    // mpv's volume curve is cubic; the cube root keeps the app's slider linear in amplitude, as it was.
    func setVolume(volume: Float) { _ = core(); set("volume", String(cbrt(Double(volume)) * 100)) }

    func selectTrack(trackId: Int32, subtitle: Bool) { set(subtitle ? "sid" : "aid", trackId > 0 ? String(trackId) : "no") }

    func setSubtitleDelay(ms: Int64) { set("sub-delay", String(Double(ms) / 1000)) }

    func setAudioDelay(ms: Int64) {
        audioDelayMs = ms
        applyAudioTweak()
    }

    func setChannelMode(mode: Int32) {
        channelMode = mode
        applyAudioTweak()
    }

    private func applyAudioTweak() {
        _ = core()
        setProperties(properties: MpvPlayerBridge.shared.audioTweak(channelMode: channelMode, delayMs: audioDelayMs))
    }

    func setVideoColor(color: VideoColor) {
        _ = core()
        setShader(source: MpvPlayerBridge.shared.videoShader(color: color))
    }

    func setSubtitleStyle(style: SubtitleStyle) {
        _ = core()
        setProperties(properties: MpvPlayerBridge.shared.subtitleStyle(style: style, lift: 0))
    }

    func selectSubtitles(primaryTrackId: Int32, secondaryTrackId: Int32) {
        set("sid", primaryTrackId > 0 ? String(primaryTrackId) : "no")
        set("secondary-sid", secondaryTrackId > 0 ? String(secondaryTrackId) : "no")
    }

    func setDecoderMode(mode: Int32) {
        // mpv chooses its decoder itself (hwdec); the app does not switch it per file.
    }

    func addExternalSubtitle(url: String, language: String?) {
        guard core() != nil else { return }
        command(["sub-add", url, "auto", language ?? "auto"])
    }

    func setAspect(mode: Int32) {
        _ = core()
        set("keepaspect", mode == 1 ? "no" : "yes")
        set("panscan", mode == 2 ? "1.0" : "0.0")
    }

    // MARK: - mpv helpers

    private func set(_ name: String, _ value: String) {
        if let mpv { mpv_set_property_string(mpv, name, value) }
    }

    @discardableResult
    private func command(_ args: [String]) -> Int32 {
        guard let mpv else { return -1 }
        var pointers: [UnsafePointer<CChar>?] = args.map { UnsafePointer(strdup($0)) }
        pointers.append(nil)
        defer { pointers.forEach { free(UnsafeMutablePointer(mutating: $0)) } }
        return pointers.withUnsafeMutableBufferPointer { mpv_command(mpv, $0.baseAddress) }
    }

    private func int(_ name: String) -> Int64? {
        guard let mpv else { return nil }
        var value: Int64 = 0
        return mpv_get_property(mpv, name, MPV_FORMAT_INT64, &value) >= 0 ? value : nil
    }

    private func flag(_ name: String) -> Bool {
        guard let mpv else { return false }
        var value: Int32 = 0
        return mpv_get_property(mpv, name, MPV_FORMAT_FLAG, &value) >= 0 && value != 0
    }

    private func string(_ name: String) -> String? {
        guard let mpv, let raw = mpv_get_property_string(mpv, name) else { return nil }
        defer { mpv_free(raw) }
        return String(cString: raw)
    }

    // MARK: - Events

    private func drain() {
        events.async { [self] in
            while let mpv, let pointer = mpv_wait_event(mpv, 0), pointer.pointee.event_id != MPV_EVENT_NONE {
                handle(pointer.pointee)
            }
        }
    }

    private func post(_ entry: Int64, _ deliver: @escaping (PlayerEngineListener) -> Void) {
        DispatchQueue.main.async { [self] in
            if entry == currentEntry, let listener { deliver(listener) }
        }
    }

    private func handle(_ event: mpv_event) {
        switch event.event_id {
        case MPV_EVENT_START_FILE:
            eventEntry = event.data.assumingMemoryBound(to: mpv_event_start_file.self).pointee.playlist_entry_id
            lastPositionMs = -1000
            lastBufferedMs = -1
        case MPV_EVENT_FILE_LOADED:
            let paused = flag("pause"), tracks = readTracks()
            var duration: Double = 0
            if let mpv { mpv_get_property(mpv, "duration", MPV_FORMAT_DOUBLE, &duration) }
            post(eventEntry) {
                $0.onDuration(ms: Int64(duration * 1000))
                $0.onTracks(tracks: tracks)
                $0.onLoaded()
                $0.onState(paused: paused, buffering: false)
            }
        case MPV_EVENT_END_FILE:
            let end = event.data.assumingMemoryBound(to: mpv_event_end_file.self).pointee
            if end.reason == MPV_END_FILE_REASON_ERROR {
                let message = String(cString: mpv_error_string(end.error))
                post(end.playlist_entry_id) { $0.onError(error: PlayerError(kind: .source, message: message)) }
            }
        case MPV_EVENT_PROPERTY_CHANGE:
            propertyChanged(event.data.assumingMemoryBound(to: mpv_event_property.self).pointee)
        default:
            break
        }
    }

    private func propertyChanged(_ property: mpv_event_property) {
        let name = String(cString: property.name)
        if name == "track-list" {
            let tracks = readTracks()
            post(eventEntry) { $0.onTracks(tracks: tracks) }
            postVideoInfo()
            return
        }
        if name == "video-params" {
            postVideoInfo()
            return
        }
        guard let data = property.data else { return }
        switch name {
        case "time-pos":
            let ms = Int64(max(0, data.assumingMemoryBound(to: Double.self).pointee) * 1000)
            if abs(ms - lastPositionMs) < 200 { return }
            lastPositionMs = ms
            post(eventEntry) { $0.onPosition(ms: ms) }
        case "duration":
            let ms = Int64(data.assumingMemoryBound(to: Double.self).pointee * 1000)
            post(eventEntry) { $0.onDuration(ms: ms) }
        case "demuxer-cache-time":
            // Arrives for every packet read; whole seconds are enough for the bar.
            let ms = Int64(data.assumingMemoryBound(to: Double.self).pointee) * 1000
            if ms == lastBufferedMs { return }
            lastBufferedMs = ms
            post(eventEntry) { $0.onBuffered(ms: ms) }
        case "eof-reached":
            if data.assumingMemoryBound(to: Int32.self).pointee != 0 { post(eventEntry) { $0.onEnded() } }
        default:
            let paused = flag("pause"), buffering = flag("paused-for-cache") || flag("seeking")
            post(eventEntry) { $0.onState(paused: paused, buffering: buffering) }
        }
    }

    private func postVideoInfo() {
        guard let width = int("video-params/w"), let height = int("video-params/h") else { return }
        let codec = string("video-format")
        let dolbyVision = int("current-tracks/video/dolby-vision-profile") != nil
        let atmos = string("current-tracks/audio/codec-profile")?.contains("Atmos") == true
        post(eventEntry) {
            $0.onVideoInfo(width: Int32(width), height: Int32(height), codec: codec, dolbyVision: dolbyVision, atmos: atmos)
        }
    }

    private func readTracks() -> [PlayerTrack] {
        (0..<(int("track-list/count") ?? 0)).compactMap { index in
            let prefix = "track-list/\(index)/"
            guard let type = string(prefix + "type"), type == "audio" || type == "sub",
                  let id = int(prefix + "id") else { return nil }
            let parts = [string(prefix + "title"), string(prefix + "lang"), string(prefix + "codec")].compactMap { $0 }
            let label = "#\(id) " + parts.joined(separator: " · ")
            return PlayerTrack(trackId: Int32(id), label: label, kind: type == "sub" ? .subtitle : .audio,
                               selected: flag(prefix + "selected"),
                               language: string(prefix + "lang"), codec: string(prefix + "codec"))
        }
    }

    // MARK: - System events

    @objc private func interrupted(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        let options = AVAudioSession.InterruptionOptions(rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
        DispatchQueue.main.async { [self] in
            listener?.onInterruption(began: type == .began, shouldResume: options.contains(.shouldResume))
        }
    }

    @objc private func routeChanged(_ note: Notification) {
        guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
              AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
        DispatchQueue.main.async { [self] in listener?.onOutputLost() }
    }

    // Metal must not render in the background: drop the video track there and keep the audio.
    @objc private func enteredBackground() {
        // Picture in picture renders on the CPU and keeps its video track.
        guard mpv != nil, pip == nil, string("vid") != "no" else { return }
        videoSuspended = true
        set("vid", "no")
    }

    @objc private func enteringForeground() {
        if videoSuspended { set("vid", "auto") }
        videoSuspended = false
    }
}
