@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import platform.Foundation.NSData

/** Implemented in Swift (NativeHlsCrypto): AES-128-CBC with PKCS#5/7 padding via CommonCrypto. */
interface HlsCryptoBridge {
    /** Decrypts [data] with [key] and [iv]; null when it cannot be decrypted. */
    fun decryptAes128Cbc(data: NSData, key: NSData, iv: NSData): NSData?
}

object HlsCrypto {
    var bridge: HlsCryptoBridge? = null
}
