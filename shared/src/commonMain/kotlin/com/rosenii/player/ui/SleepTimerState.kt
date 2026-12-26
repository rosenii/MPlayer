package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rosenii.player.player.PlayerController
import com.rosenii.player.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** What is open: the timer button's menu and the custom-time dialog. */
@Stable
class SleepTimerUi {
    var showMenu by mutableStateOf(false)
    var showCustom by mutableStateOf(false)
    var buttonVisible by mutableStateOf(false)
}

/** The sleep timer as the player shows it; [menu] serves both the "More" submenu and the timer button. */
class SleepTimerState(val ui: SleepTimerUi, val menu: SleepMenu, val summary: String?)

@Composable
fun rememberSleepTimer(controller: PlayerController?, onCustom: () -> Unit = {}): SleepTimerState {
    val running = (controller?.sleepRemainingMs ?: 0L) > 0L
    val ui = remember { SleepTimerUi().apply { buttonVisible = running } }
    LaunchedEffect(running) {
        if (running) {
            ui.buttonVisible = true
        } else {
            // Turned off or run out: let the menu fold back into the button before the button goes.
            if (ui.showMenu) {
                ui.showMenu = false
                delay(400)
            }
            ui.buttonVisible = false
        }
    }
    val menu = SleepMenu(
        minuteLabels = SleepTimerMinutes.map { stringResource(Res.string.music_sleep_minutes, it) },
        selectedMinutes = controller?.sleepTimerMinutes?.takeIf { running },
        onStart = { controller?.startSleepTimer(it) },
        onCustom = {
            onCustom()
            ui.showCustom = true
        },
        onCancel = { controller?.cancelSleepTimer() },
    )
    val summary = if (running) {
        stringResource(Res.string.music_sleep_running, (controller?.sleepRemainingMinutes ?: 1).coerceAtLeast(1))
    } else {
        null
    }
    return SleepTimerState(ui, menu, summary)
}
