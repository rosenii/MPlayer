package com.rosenii.player.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi

/** Result of asking the user to verify before the private space opens. */
sealed interface PrivateAuthResult {
    data object Success : PrivateAuthResult

    /** The user dismissed the prompt; nothing to tell them. */
    data object Cancelled : PrivateAuthResult

    /** No biometrics and no screen lock are set up (or the hardware is missing). */
    data object Unavailable : PrivateAuthResult

    /** Any other failure, with the system's own message when there is one. */
    data class Failed(val message: CharSequence?) : PrivateAuthResult
}

/**
 * Verifies the user with the framework biometric prompt (no extra dependency, works from a plain
 * ComponentActivity). On Android 11+ the prompt accepts biometrics or the screen-lock PIN / pattern /
 * password; on 10 it allows the device credential too; on 9 it is biometrics only with a cancel button.
 * Android 7–8 has no biometric prompt: callers check the SDK level and use [legacyCredentialIntent] there.
 */
object PrivateAuth {
    private const val ERROR_CANCELED = 5
    private const val ERROR_USER_CANCELED = 10
    private const val ERROR_NO_BIOMETRICS = 11
    private const val ERROR_HW_NOT_PRESENT = 12
    private const val ERROR_NEGATIVE_BUTTON = 13
    private const val ERROR_NO_DEVICE_CREDENTIAL = 14

    @RequiresApi(Build.VERSION_CODES.P)
    fun prompt(
        context: Context,
        title: String,
        subtitle: String,
        cancelLabel: String,
        onResult: (PrivateAuthResult) -> Unit,
    ) {
        val executor = context.mainExecutor
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }

            else -> builder.setNegativeButton(cancelLabel, executor) { _, _ ->
                onResult(PrivateAuthResult.Cancelled)
            }
        }
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onResult(PrivateAuthResult.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onResult(
                    when (errorCode) {
                        ERROR_CANCELED, ERROR_USER_CANCELED, ERROR_NEGATIVE_BUTTON -> PrivateAuthResult.Cancelled
                        ERROR_NO_BIOMETRICS, ERROR_HW_NOT_PRESENT, ERROR_NO_DEVICE_CREDENTIAL ->
                            PrivateAuthResult.Unavailable

                        else -> PrivateAuthResult.Failed(errString)
                    },
                )
            }
        }
        runCatching {
            builder.build().authenticate(CancellationSignal(), executor, callback)
        }.onFailure { onResult(PrivateAuthResult.Failed(it.message)) }
    }

    /**
     * Android 7–8: the system "confirm your PIN / pattern / password" screen. Null when the device has no
     * screen lock. Launch it for a result; RESULT_OK means the user verified.
     */
    fun legacyCredentialIntent(context: Context, title: String, subtitle: String): Intent? {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        @Suppress("DEPRECATION")
        return keyguard.createConfirmDeviceCredentialIntent(title, subtitle)
    }
}
