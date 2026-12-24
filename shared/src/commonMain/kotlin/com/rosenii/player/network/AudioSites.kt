package com.rosenii.player.network

/** The site key a song of a music source (plugin) is favorited / stored under. */
const val AUDIO_SITE_PREFIX = "audio:"

fun audioSiteKeyOf(source: AudioSource): String = AUDIO_SITE_PREFIX + source.key

/** True for the site key of a music source's song (see [audioSiteKeyOf]). */
fun isMusicAudioSiteKey(siteKey: String): Boolean = siteKey.startsWith(AUDIO_SITE_PREFIX)

/** The source a [audioSiteKeyOf] key points at, among the enabled ones; null when removed or switched off. */
fun musicAudioSourceOf(siteKey: String, sources: List<AudioSource>): AudioSource? =
    sources.firstOrNull { audioSiteKeyOf(it) == siteKey }
