package com.rosenii.player.player

import kotlin.concurrent.Volatile
import kotlin.math.cbrt

private val CommonOptions = mapOf(
    "idle" to "yes",
    "keep-open" to "yes", // the finished file stays seekable, so repeat works
    "audio-display" to "no", // the app draws cover art itself
    "sub-auto" to "fuzzy",
    "subs-fallback" to "yes",
    "cache" to "yes",
    "demuxer-max-bytes" to "64MiB",
    "demuxer-max-back-bytes" to "16MiB",
    "tls-verify" to "yes",
)

private val ApiKey = Regex("api_key=[^&\\s]+")

/**
 * The one place that says how the app uses mpv, for every platform. A platform supplies an [MpvBackend] and an
 * [MpvPlatform], and reports mpv's events through [onStartFile], [onFileLoaded], [onEndFile] and the
 * property callbacks, always from one and the same thread.
 */
class MpvEngineCore(
    private val backend: MpvBackend,
    private val platform: MpvPlatform,
) : PlayerEngine {
    @Volatile
    override var listener: PlayerEngineListener? = null
    override val capabilities: PlayerCapabilities get() = platform.capabilities
    /** For platform settings pages: which effects to offer. */
    val audioFilters: Set<String> get() = platform.audioFilters

    var isStarted = false
        private set
    private var defaultUserAgent = ""

    // The user's settings, kept so that they can be applied when mpv starts.
    private var speed = 1f
    private var volume = 1f
    private var audioDelayMs = 0L
    private var subtitleDelayMs = 0L
    private var channelMode = ChannelMode.AUTO
    private var decoderMode = DecoderChoice.HARDWARE
    private var aspectMode = 0
    private var videoColor = VideoColor()
    private var subtitleStyle = SubtitleStyle()
    private var subtitleLift = 0f
    private var effects = DspParams()
    private var replayGain = false
    private var sampleRate = 0
    private var shaderPath: String? = null
    /** Options replaced by the user's advanced mpv settings, with the value each had before. */
    private val overridden = LinkedHashMap<String, String?>()

    /** Index + 1 is the shared trackId; the pair is mpv's (type, id). */
    @Volatile
    private var trackIds: List<Pair<String, String>> = emptyList() // written on the main thread
    @Volatile
    private var currentEntry = -1L // written by the calling thread, read on the main thread
    // The calling thread need not be the main thread: these drop results of a load the app has already left.
    @Volatile
    private var epoch = 0
    @Volatile
    private var loadedEpoch = 0
    private var eventEntry = -1L // event thread only
    private var fileLoaded = false // event thread only
    private var lastPositionMs = -1000L // event thread only
    private var lastBufferedMs = -1L // event thread only

    private fun start(): Boolean {
        if (isStarted) return true
        if (!backend.create()) return false
        (CommonOptions + platform.options).forEach { (name, value) -> backend.setOption(name, value) }
        if (!backend.launch()) return false
        isStarted = true
        defaultUserAgent = platform.userAgent ?: backend.getProperty("user-agent").orEmpty()
        listOf("time-pos", "duration", "demuxer-cache-time").forEach { backend.observe(it, MpvFormat.NUMBER) }
        listOf("pause", "paused-for-cache", "seeking", "eof-reached").forEach { backend.observe(it, MpvFormat.FLAG) }
        listOf("track-list", "video-params", "audio-params").forEach { backend.observe(it, MpvFormat.NONE) }
        applySettings()
        return true
    }

    // region PlayerEngine

    /** Call on the main thread before queueing a [load] or stop on another thread; returns the load's ticket. */
    fun invalidate(): Int = ++epoch

    override fun load(media: PlayerMedia) {
        load(media, invalidate())
    }

    fun load(media: PlayerMedia, ticket: Int) {
        if (ticket != epoch) return // replaced while waiting in the queue
        loadedEpoch = ticket
        currentEntry = -1
        backend.cancelVideoReady()
        if (!start()) {
            fail(ticket, PlayerError(PlayerErrorKind.EngineUnavailable, "mpv init failed"))
            return
        }
        val source = backend.resolve(media)
        val url = source.url
        if (url == null) {
            fail(ticket, source.error ?: PlayerError(PlayerErrorKind.Source, "无法打开文件"))
            return
        }
        restoreUserOptions() // before the headers: a custom User-Agent must not bring back an older file's
        setHeaders(source.headers)
        set("start", if (media.startMs > 0) (media.startMs / 1000.0).toString() else "none")
        set("aid", "auto")
        set("sid", "auto")
        set("secondary-sid", "no")
        applySettings()
        setPaused(media.paused)
        backend.runWhenVideoReady {
            val result = backend.command(listOf("loadfile", url, "replace"))
            if (result < 0) {
                fail(ticket, PlayerError(PlayerErrorKind.Source, backend.errorText(result)))
            } else {
                currentEntry = entryId()
            }
        }
    }

    /** Headers are "Name: value" lines; a later line replaces an earlier one of the same name. */
    private fun setHeaders(lines: List<String>) {
        val headers = LinkedHashMap<String, Pair<String, String>>()
        lines.forEach { line ->
            val name = line.substringBefore(':').trim()
            headers[name.lowercase()] = name to line.substringAfter(':').trim()
        }
        set("user-agent", headers.remove("user-agent")?.second ?: defaultUserAgent)
        // Appended one by one: a list set as one string would split values that contain commas.
        backend.command(listOf("change-list", "http-header-fields", "clr", ""))
        headers.values.forEach { (name, value) ->
            backend.command(listOf("change-list", "http-header-fields", "append", "$name: $value"))
        }
    }

    override fun stop() {
        currentEntry = -1
        backend.cancelVideoReady()
        if (isStarted) backend.command(listOf("stop"))
        backend.onStop()
    }

    override fun setPaused(paused: Boolean) {
        if (!paused) backend.onPlayRequested()
        set("pause", if (paused) "yes" else "no")
    }

    override fun seek(ms: Long) {
        if (isStarted) backend.command(
            listOf("seek", (ms / 1000.0).toString(), if (exactSeek()) "absolute+exact" else "absolute+keyframes"),
        )
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        set("speed", speed.toString())
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        applyVolume()
    }

    override fun setAudioDelay(ms: Long) {
        audioDelayMs = ms
        applyAudio()
    }

    override fun setChannelMode(mode: Int) {
        channelMode = mode
        applyAudio()
    }

    override fun setSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms
        set("sub-delay", (ms / 1000.0).toString())
    }

    override fun setDecoderMode(mode: Int) {
        decoderMode = mode
        applyDecoder()
    }

    override fun setVideoColor(color: VideoColor) {
        if (color == videoColor) return
        videoColor = color
        applyVideoColor()
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        subtitleStyle = style
        applySubtitleStyle()
    }

    override fun selectTrack(trackId: Int, subtitle: Boolean) = set(if (subtitle) "sid" else "aid", mpvId(trackId))

    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) {
        set("sid", mpvId(primaryTrackId))
        set("secondary-sid", mpvId(secondaryTrackId))
    }

    override fun addExternalSubtitle(url: String, language: String?) {
        if (!isStarted) return
        val source = backend.resolveSubtitle(url) ?: return
        val flag = if (platform.selectAddedSubtitle) "select" else "auto"
        val args = listOf("sub-add", source, flag)
        // The argument before the language is the track title.
        backend.command(if (language == null) args else args + listOf("", language))
    }

    // endregion

    // region Controls outside PlayerEngine

    /** Fraction of the screen height the subtitles move up by while the control bar is shown. */
    fun setSubtitleLift(fraction: Float) {
        subtitleLift = fraction
        applySubtitleStyle()
    }

    /** 0 original aspect, 1 stretched fill, 2 cropped fill. */
    fun setAspect(mode: Int) {
        aspectMode = mode
        applyAspect()
    }

    /** The music effects; [replayGain] lets mpv apply the file's own ReplayGain tags. */
    fun setAudioEffects(params: DspParams, replayGain: Boolean) {
        effects = params
        this.replayGain = replayGain
        applyEffects()
    }

    /** Output sample rate in Hz; 0 keeps the file's own. */
    fun setAudioSampleRate(hz: Int) {
        sampleRate = hz
        set("audio-samplerate", hz.toString())
    }

    /** Starts mpv ahead of the first file, so that opening it does not pay for the initialisation. */
    fun prepare() {
        start()
    }

    /** Raw properties from platform UI; starts mpv if needed. */
    fun setProperties(properties: Map<String, String>) {
        if (start()) properties.forEach { (name, value) -> set(name, value) }
    }

    // endregion

    // region Applying settings

    private fun applySettings() {
        set("speed", speed.toString())
        applyVolume()
        applyAudio()
        applyEffects()
        set("audio-samplerate", sampleRate.toString())
        set("sub-delay", (subtitleDelayMs / 1000.0).toString())
        applyDecoder()
        applyAspect()
        applyVideoColor()
        applySubtitleStyle()
        applyUserOptions() // last, so that the user's advanced settings win
    }

    private fun applyUserOptions() {
        if (!isStarted) return
        MpvUserConfig.active.forEach { (name, value) ->
            if (name !in overridden) overridden[name] = backend.getProperty("options/$name")
            set(name, value)
        }
    }

    private fun restoreUserOptions() {
        overridden.forEach { (name, value) -> if (value != null) set(name, value) }
        overridden.clear()
    }

    private fun exactSeek(): Boolean = when (MpvUserConfig.active["hr-seek"]) {
        "yes" -> true
        "no" -> false
        else -> platform.exactSeek
    }

    private fun set(name: String, value: String) {
        if (isStarted) backend.setProperty(name, value)
    }

    // mpv's volume curve is cubic; the cube root keeps the app's slider linear in amplitude.
    private fun applyVolume() = set("volume", (cbrt(volume.toDouble()) * 100).toString())

    private fun applyAudio() {
        audioTweakOptions(channelMode, audioDelayMs).forEach { (name, value) -> set(name, value) }
    }

    private fun applyEffects() {
        set("replaygain", if (replayGain) "track" else "no")
        set("af", effects.mpvAudioFilter(platform.audioFilters))
    }

    private fun applyDecoder() {
        if (!capabilities.decoderChoice) return
        set("hwdec", if (decoderMode == DecoderChoice.HARDWARE) platform.hardwareDecoder else platform.softwareDecoder)
    }

    private fun applyAspect() {
        set("keepaspect", if (aspectMode == 1) "no" else "yes")
        set("panscan", if (aspectMode == 2) "1.0" else "0.0")
    }

    private fun applySubtitleStyle() {
        subtitleStyle.mpvOptions(subtitleLift).forEach { (name, value) -> set(name, value) }
    }

    private fun applyVideoColor() {
        if (!isStarted) return
        val previous = shaderPath
        // A new name per content, so mpv never reuses the previous shader.
        shaderPath = videoColor.mpvShader()?.let { backend.writeShader("mpv-color-${it.hashCode()}.glsl", it) }
        val path = shaderPath
        backend.command(
            if (path == null) listOf("change-list", "glsl-shaders", "clr", "")
            else listOf("change-list", "glsl-shaders", "set", path),
        )
        if (previous != null && previous != path) backend.deleteShader(previous)
    }

    // endregion

    // region Events, on the backend's event thread

    fun onStartFile() {
        eventEntry = entryId()
        fileLoaded = false
        lastPositionMs = -1000
        lastBufferedMs = -1
    }

    /** For backends that are told the entry id with the event. */
    fun onStartFile(entry: Long) {
        onStartFile()
        eventEntry = entry
    }

    fun onFileLoaded() {
        fileLoaded = true
        val paused = flag("pause")
        val duration = backend.getProperty("duration")?.toDoubleOrNull()
        post(eventEntry) { if (duration != null) it.onDuration((duration * 1000).toLong()) }
        postTracks()
        postSongTags()
        post(eventEntry) {
            it.onLoaded()
            it.onState(paused, false)
        }
    }

    /**
     * A file ended. A backend that knows why passes [failed]; one whose binding gives no reason passes null,
     * and ending before the file ever loaded then counts as a failure. [detail] is mpv's error text, if any.
     */
    fun onEndFile(entry: Long?, failed: Boolean?, detail: String?) {
        if (!(failed ?: !fileLoaded)) return
        fileLoaded = true // report once
        // Never keep the token in a message that is shown or logged.
        val reason = detail?.replace(ApiKey, "api_key=***")
        val message = "mpv 无法播放该文件" + reason?.let { "（$it）" }.orEmpty()
        post(entry ?: eventEntry) { it.onError(PlayerError(PlayerErrorKind.Source, message)) }
    }

    fun onDoubleProperty(name: String, value: Double) {
        val ms = (value * 1000).toLong()
        when (name) {
            "time-pos" -> {
                val position = ms.coerceAtLeast(0)
                if (kotlin.math.abs(position - lastPositionMs) < 200) return
                lastPositionMs = position
                post(eventEntry) { it.onPosition(position) }
            }
            "duration" -> post(eventEntry) { it.onDuration(ms) }
            "demuxer-cache-time" -> {
                // Arrives for every packet read; whole seconds are enough for the bar.
                val buffered = ms / 1000 * 1000
                if (buffered == lastBufferedMs) return
                lastBufferedMs = buffered
                post(eventEntry) { it.onBuffered(buffered) }
            }
        }
    }

    fun onFlagProperty(name: String, value: Boolean) {
        if (name == "eof-reached") {
            if (value) post(eventEntry) { it.onEnded() }
            return
        }
        val paused = flag("pause")
        val buffering = flag("paused-for-cache") || flag("seeking")
        post(eventEntry) { it.onState(paused, buffering) }
    }

    fun onPropertyChanged(name: String) {
        if (name == "track-list" || name == "audio-params") postTracks()
        if (name == "track-list" || name == "video-params") postVideoInfo()
    }

    // endregion

    private fun flag(name: String) = backend.getProperty(name) == "yes"

    private fun entryId(): Long = backend.getProperty("playlist/0/id")?.toLongOrNull() ?: -1

    private fun mpvId(trackId: Int): String = trackIds.getOrNull(trackId - 1)?.second ?: "no"

    private fun post(entry: Long, deliver: (PlayerEngineListener) -> Unit) {
        backend.runOnMain {
            val target = listener
            if (loadedEpoch == epoch && entry == currentEntry && target != null) deliver(target)
        }
    }

    private fun fail(ticket: Int, error: PlayerError) {
        backend.runOnMain { if (ticket == epoch) listener?.onError(error) }
    }

    // mpv keeps the tag names of the container; FFmpeg has already unified the common ones.
    private fun postSongTags() {
        fun tag(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
            backend.getProperty("metadata/by-key/$key")?.trim()?.takeIf { it.isNotEmpty() }
        }
        val tags = SongTags(
            artist = tag("artist"),
            album = tag("album"),
            albumArtist = tag("album_artist", "albumartist"),
            releaseDate = tag("date", "year"),
            lyricist = tag("lyricist", "TEXT"),
            composer = tag("composer"),
            genre = tag("genre"),
        )
        if (tags != SongTags()) post(eventEntry) { it.onSongTags(tags) }
    }

    private fun postTracks() {
        val entry = eventEntry
        val count = backend.getProperty("track-list/count")?.toIntOrNull() ?: return
        val ids = ArrayList<Pair<String, String>>()
        val tracks = ArrayList<PlayerTrack>()
        for (i in 0 until count) {
            fun read(key: String) = backend.getProperty("track-list/$i/$key")
            val type = read("type")
            if (type != "audio" && type != "sub") continue
            val id = read("id") ?: continue
            val language = read("lang")
            val codec = read("codec")
            val selected = read("selected") == "yes"
            val audio = selected && type == "audio"
            ids += type to id
            tracks += PlayerTrack(
                trackId = ids.size,
                label = listOfNotNull("#${ids.size}", read("title"), language, codec).joinToString(" · "),
                kind = if (type == "sub") TrackKind.Subtitle else TrackKind.Audio,
                selected = selected,
                language = language,
                codec = codec,
                sampleRate = if (audio) number(read("demux-samplerate"), "audio-params/samplerate") else 0,
                channels = if (audio) number(read("demux-channel-count"), "audio-params/channel-count") else 0,
                bitrate = if (audio) number(read("demux-bitrate"), "audio-bitrate") else 0,
                bitDepth = if (audio) bitDepth() else 0,
            )
        }
        backend.runOnMain {
            if (loadedEpoch == epoch && entry == currentEntry) {
                trackIds = ids
                listener?.onTracks(tracks)
            }
        }
    }

    private fun number(value: String?, fallback: String): Int =
        (value ?: backend.getProperty(fallback))?.toDoubleOrNull()?.toInt() ?: 0

    // From the decoder's sample format: 24-bit audio comes out as s32. Float says nothing about the source.
    private fun bitDepth(): Int = when (backend.getProperty("audio-params/format")?.removeSuffix("p")) {
        "s16" -> 16
        "s32" -> 24
        else -> 0
    }

    private fun postVideoInfo() {
        // Display size, so that anamorphic video reports the shape it is shown in.
        val width = backend.getProperty("video-params/dw")?.toIntOrNull() ?: return
        val height = backend.getProperty("video-params/dh")?.toIntOrNull() ?: return
        // dw/dh are the coded orientation; a phone's portrait recording is stored sideways and turned by mpv when drawn.
        val rotate = backend.getProperty("video-params/rotate")?.toIntOrNull() ?: 0
        val sideways = rotate % 180 != 0
        val codec = backend.getProperty("video-format")
        val dolbyVision = backend.getProperty("current-tracks/video/dolby-vision-profile") != null
        val atmos = backend.getProperty("current-tracks/audio/codec-profile")?.contains("Atmos") == true
        post(eventEntry) {
            it.onVideoInfo(if (sideways) height else width, if (sideways) width else height, codec, dolbyVision, atmos)
        }
    }
}
