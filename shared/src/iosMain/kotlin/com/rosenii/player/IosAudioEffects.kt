package com.rosenii.player

import com.rosenii.player.platform.KeyValueStore
import com.rosenii.player.player.AudioEffectSettings
import com.rosenii.player.player.MpvEngineCore

/** Hands the saved effects to the shared mpv engine; it keeps them until mpv starts. */
fun applyIosAudioEffects(store: KeyValueStore) {
    val settings = AudioEffectSettings.read(store)
    (PlayerEngineBridge.engine as? MpvEngineCore)?.setAudioEffects(settings.dsp(), settings.replayGain)
}
