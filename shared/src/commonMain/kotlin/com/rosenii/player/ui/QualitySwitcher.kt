package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.rosenii.player.platform.SettingsKeys
import com.rosenii.player.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem

/**
 * The quality menu of one online song. A row switches the level; the menu stays open until that has succeeded, and
 * one switch runs at a time.
 */
@Stable
class QualitySwitcher(private val scope: CoroutineScope, initialLevel: String) {
    var level by mutableStateOf(initialLevel)
        private set
    var busy by mutableStateOf(false)
        private set
    var open by mutableStateOf(false)

    fun toggle() {
        if (!busy) open = !open
    }

    fun dismiss() {
        if (!busy) open = false
    }

    /** [switch] is true when the song now plays at the level, false when it failed, null when the song has changed. */
    fun select(target: String, switch: suspend (String) -> Boolean?, onFailed: suspend () -> Unit) {
        if (target == level) {
            open = false
            return
        }
        if (busy) return
        busy = true
        scope.launch {
            val result = try {
                switch(target)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                busy = false
            }
            when (result) {
                true -> {
                    level = target
                    open = false
                }
                false -> onFailed()
                null -> Unit
            }
        }
    }

    /** The rows of the menu; [labels] follow [SettingsKeys.QUALITY_LEVELS]. */
    fun entries(
        labels: List<String>,
        switch: suspend (String) -> Boolean?,
        onFailed: suspend () -> Unit,
    ): List<DropdownEntry> = listOf(
        DropdownEntry(
            SettingsKeys.QUALITY_LEVELS.zip(labels).map { (target, label) ->
                DropdownItem(text = label, selected = target == level, onClick = { select(target, switch, onFailed) })
            },
        ),
    )
}

@Composable
fun rememberQualitySwitcher(songKey: Any?, initialLevel: () -> String): QualitySwitcher {
    val scope = rememberCoroutineScope()
    return remember(songKey) { QualitySwitcher(scope, initialLevel()) }
}

/** The names of [SettingsKeys.QUALITY_LEVELS], in that order. */
@Composable
fun qualityLevelLabels(): List<String> = listOf(
    Res.string.music_quality_low,
    Res.string.music_quality_standard,
    Res.string.music_quality_high,
    Res.string.music_quality_super,
    Res.string.music_quality_lossless,
).map { stringResource(it) }
