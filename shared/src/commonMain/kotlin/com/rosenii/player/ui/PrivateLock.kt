package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.private_exit
import com.rosenii.player.resources.private_unlock
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

/** The cover over the whole app while the private space waits to be verified again. */
class PrivateLock(
    /** False where the content cannot be blurred (old Android, a video surface): the cover is then solid. */
    val canBlur: Boolean,
    val onUnlock: () -> Unit,
    /** Leaves the private space without verifying. */
    val onExit: () -> Unit,
    /** The platform's system-back handling while locked. */
    val backHandler: @Composable () -> Unit = {},
)

@Composable
internal fun PrivateLockCover(lock: PrivateLock) {
    lock.backHandler()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (lock.canBlur) 0.4f else 1f))
            // Nothing underneath may be touched; the buttons handle their taps first.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TextButton(
                text = stringResource(Res.string.private_unlock),
                onClick = lock.onUnlock,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.width(200.dp),
            )
            Spacer(Modifier.height(16.dp))
            TextButton(
                text = stringResource(Res.string.private_exit),
                onClick = lock.onExit,
                modifier = Modifier.width(200.dp),
            )
        }
    }
}
