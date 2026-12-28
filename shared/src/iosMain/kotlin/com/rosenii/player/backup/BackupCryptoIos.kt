@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player.backup

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

internal actual class HmacSha256 actual constructor(key: ByteArray) {
    private val key = key.copyOf()

    actual fun sign(data: ByteArray): ByteArray {
        val out = ByteArray(32)
        // An empty array has no element to take the address of.
        val input = if (data.isEmpty()) ByteArray(1) else data
        key.usePinned { k ->
            input.usePinned { d ->
                out.usePinned { o ->
                    CCHmac(kCCHmacAlgSHA256.convert(), k.addressOf(0), key.size.convert(), d.addressOf(0), data.size.convert(), o.addressOf(0))
                }
            }
        }
        return out
    }
}

internal actual fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = memScoped {
    require(key.size == 32 && iv.size == 16)
    val input = if (data.isEmpty()) ByteArray(1) else data
    val out = ByteArray(data.size + kCCBlockSizeAES128.toInt())
    val moved = alloc<size_tVar>()
    val status = key.usePinned { k ->
        iv.usePinned { v ->
            input.usePinned { d ->
                out.usePinned { o ->
                    CCCrypt(
                        (if (encrypt) kCCEncrypt else kCCDecrypt).convert(),
                        kCCAlgorithmAES.convert(),
                        kCCOptionPKCS7Padding.convert(),
                        k.addressOf(0), key.size.convert(),
                        v.addressOf(0),
                        d.addressOf(0), data.size.convert(),
                        o.addressOf(0), out.size.convert(),
                        moved.ptr,
                    )
                }
            }
        }
    }
    check(status == kCCSuccess) { "AES failed: $status" }
    out.copyOf(moved.value.toInt())
}

internal actual fun secureRandomBytes(size: Int): ByteArray {
    val out = ByteArray(size)
    val status = out.usePinned { SecRandomCopyBytes(kSecRandomDefault, size.convert(), it.addressOf(0)) }
    check(status == errSecSuccess) { "no random bytes: $status" }
    return out
}
