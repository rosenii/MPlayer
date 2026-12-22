package com.rosenii.player.network

class RemoteException(
    val reason: Reason,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Reason {
        InvalidAddress, Unauthorized, Forbidden, NotFound, Network, Server, InvalidResponse, Certificate,

        /** A VOD site of a kind this app cannot run (script spiders, jars that do not load, sites that need parsing). */
        Unsupported,

        /** The account has two-factor authentication and needs a current code: see [RemoteProvider.submitSecret]. */
        OtpRequired,

        /** The directory is protected by its own password: see [RemoteProvider.submitSecret]. */
        PasswordRequired,
    }
}
