package com.rosenii.player.network

/**
 * The address a song can be downloaded from, or null: only a web stream, not a file of this device and not one
 * relayed through the phone from the local network.
 */
fun downloadableAddress(url: String?, localFile: Boolean, viaLan: Boolean): String? = url?.takeIf {
    !localFile && !viaLan && (it.startsWith("http://", true) || it.startsWith("https://", true))
}
