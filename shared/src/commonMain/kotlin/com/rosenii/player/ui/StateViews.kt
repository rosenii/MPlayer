package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.RemoteException
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.remote_error_certificate
import com.rosenii.player.resources.remote_error_forbidden
import com.rosenii.player.resources.remote_error_invalid_address
import com.rosenii.player.resources.remote_error_network
import com.rosenii.player.resources.remote_error_not_found
import com.rosenii.player.resources.remote_error_otp_required
import com.rosenii.player.resources.remote_error_password_required
import com.rosenii.player.resources.remote_error_response
import com.rosenii.player.resources.remote_error_server
import com.rosenii.player.resources.remote_error_unauthorized
import com.rosenii.player.resources.remote_error_unsupported
import com.rosenii.player.resources.remote_retry
import com.rosenii.player.resources.remote_trust_certificate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OverlayButton(
    onClick: () -> Unit,
    imageVector: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun LoadingView() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        InfiniteProgressIndicator()
    }
}

@Composable
fun FailureView(
    reason: RemoteException.Reason,
    detail: String?,
    onRetry: () -> Unit,
    onTrustCertificate: (() -> Unit)?,
    trustEnabled: Boolean,
    onBack: () -> Unit,
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        OverlayButton(
            onClick = onBack,
            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
            contentDescription = stringResource(Res.string.player_back),
            modifier = Modifier.padding(top = statusTop + 8.dp, start = 16.dp),
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = PageHorizontalPadding),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(remoteErrorText(reason)),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onTrustCertificate != null) {
                        TextButton(
                            text = stringResource(Res.string.remote_trust_certificate),
                            onClick = onTrustCertificate,
                            enabled = trustEnabled,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                    TextButton(
                        text = stringResource(Res.string.remote_retry),
                        onClick = onRetry,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

fun remoteErrorText(reason: RemoteException.Reason): StringResource = when (reason) {
    RemoteException.Reason.InvalidAddress -> Res.string.remote_error_invalid_address
    RemoteException.Reason.Unauthorized -> Res.string.remote_error_unauthorized
    RemoteException.Reason.Forbidden -> Res.string.remote_error_forbidden
    RemoteException.Reason.NotFound -> Res.string.remote_error_not_found
    RemoteException.Reason.Network -> Res.string.remote_error_network
    RemoteException.Reason.Server -> Res.string.remote_error_server
    RemoteException.Reason.InvalidResponse -> Res.string.remote_error_response
    RemoteException.Reason.Certificate -> Res.string.remote_error_certificate
    RemoteException.Reason.OtpRequired -> Res.string.remote_error_otp_required
    RemoteException.Reason.PasswordRequired -> Res.string.remote_error_password_required
    RemoteException.Reason.Unsupported -> Res.string.remote_error_unsupported
}
