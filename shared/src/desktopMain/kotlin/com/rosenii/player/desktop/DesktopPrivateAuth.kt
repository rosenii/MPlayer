package com.rosenii.player.desktop

import com.rosenii.player.DesktopStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The private space's password: only a salted PBKDF2 hash is stored. */
internal object DesktopPrivatePassword {
    private const val KEY = "private_password"

    fun isSet(): Boolean = DesktopStore.getString(KEY, null)?.contains(':') == true

    fun set(password: String) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val encoder = Base64.getEncoder()
        DesktopStore.edit()
            .putString(KEY, encoder.encodeToString(salt) + ":" + encoder.encodeToString(hash(password, salt)))
            .apply()
    }

    fun matches(password: String): Boolean {
        val (salt, expected) = DesktopStore.getString(KEY, null)?.split(':')?.takeIf { it.size == 2 } ?: return false
        val decoder = Base64.getDecoder()
        return MessageDigest.isEqual(decoder.decode(expected), hash(password, decoder.decode(salt)))
    }

    private fun hash(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256))
            .encoded
}

/** Windows Hello through WinRT's UserConsentVerifier, called from Windows PowerShell. Both calls block. */
internal object WindowsHello {
    private val PREAMBLE = """
        ${'$'}ErrorActionPreference = 'Stop'
        Add-Type -AssemblyName System.Runtime.WindowsRuntime
        ${'$'}null = [Windows.Security.Credentials.UI.UserConsentVerifier,Windows.Security.Credentials.UI,ContentType=WindowsRuntime]
        ${'$'}asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
            ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
        } | Select-Object -First 1
        function Await(${'$'}operation, ${'$'}type) {
            ${'$'}task = ${'$'}asTask.MakeGenericMethod(${'$'}type).Invoke(${'$'}null, @(${'$'}operation))
            ${'$'}task.Wait()
            ${'$'}task.Result
        }
    """.trimIndent()

    fun available(): Boolean = run(
        "Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()) " +
            "([Windows.Security.Credentials.UI.UserConsentVerifierAvailability])",
    ) == "Available"

    fun verify(message: String): Boolean = run(
        "Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('" +
            message.replace("'", "''") + "')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])",
    ) == "Verified"

    /** The script's last output line, or null when PowerShell is missing, fails or takes over two minutes. */
    private fun run(command: String): String? = runCatching {
        val encoded = Base64.getEncoder().encodeToString((PREAMBLE + "\n" + command).toByteArray(Charsets.UTF_16LE))
        val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        if (!process.waitFor(2, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            return null
        }
        process.inputStream.bufferedReader().readText().trim().lines().lastOrNull()?.trim()
    }.getOrNull()
}
