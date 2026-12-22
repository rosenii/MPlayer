package com.rosenii.player.network

/** What the server presented during the TLS handshake, shown to the user before they trust it. */
data class ServerCertificate(
    /** SHA-256 fingerprint, upper-case hex without separators. */
    val sha256: String,
    val subject: String,
    val issuer: String,
    val notAfterMs: Long,
    val selfSigned: Boolean,
)
