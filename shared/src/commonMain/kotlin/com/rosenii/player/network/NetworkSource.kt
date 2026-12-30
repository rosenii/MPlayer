package com.rosenii.player.network

/** The remote protocols the add menu offers. Icons live in the UI layer. */
enum class NetworkSourceType(val label: String) {
    OpenList("OpenList"),
    WebDav("WebDAV"),
    Smb("SMB"),
    Ftp("FTP"),
    Emby("Emby"),
    Synology("Synology"),
    ;

    /** True once a [RemoteProvider] exists for this type, i.e. tapping the source opens its files. */
    val isBrowsable: Boolean
        get() = this == WebDav || this == OpenList || this == Smb || this == Ftp || this == Emby || this == Synology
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
    /**
     * Directory that browsing starts in; "/" is the address itself. WebDAV: relative to the address path.
     * OpenList: a path inside OpenList. SMB: appended to the address path, whose first segment is the share.
     * FTP: appended to the address path.
     * Synology: a File Station path ("/video"); "/" lists the shared folders.
     */
    val rootPath: String = "/",
)
