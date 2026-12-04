package com.rosenii.player.network

/** The remote protocols the add menu offers. Icons live in the UI layer. */
enum class NetworkSourceType(val label: String) {
    OpenList("OpenList"),
    WebDav("WebDAV"),
    Smb("SMB"),
    Ftp("FTP"),
    Emby("Emby"),
    ;

    /** True once a [RemoteProvider] exists for this type, i.e. tapping the source opens its files. */
    val isBrowsable: Boolean get() = this == WebDav
}

data class NetworkSource(
    val id: Long,
    val type: NetworkSourceType,
    val name: String,
    val address: String,
    val username: String = "",
    val password: String = "",
    /** SHA-256 fingerprint (hex) of the server certificate the user chose to trust; blank when none. */
    val trustedCertSha256: String = "",
    /** Directory of the server that browsing starts in, relative to the address. WebDAV only; "/" is the address itself. */
    val rootPath: String = "/",
)
