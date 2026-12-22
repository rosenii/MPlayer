@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.network.CredentialCipher
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlock
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Keeps each source's password in the Keychain; the stored JSON only says where it is. If the Keychain refuses the
 * write, the password stays in the JSON (as before this class) so it is not lost.
 */
internal object KeychainCipher : CredentialCipher {
    private const val SERVICE = "com.rosenii.player.network"
    private const val IN_KEYCHAIN = "keychain"
    private const val PLAIN = "plain:"

    override fun encrypt(sourceId: Long, plain: String): String {
        forget(sourceId)
        if (plain.isEmpty()) return ""
        @Suppress("CAST_NEVER_SUCCEEDS")
        val data = (plain as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return PLAIN + plain
        val status = withQuery(sourceId, kSecValueData to data, kSecAttrAccessible to null) { SecItemAdd(it, null) }
        return if (status == errSecSuccess) IN_KEYCHAIN else PLAIN + plain
    }

    override fun decrypt(sourceId: Long, stored: String): String {
        if (stored.startsWith(PLAIN)) return stored.removePrefix(PLAIN)
        if (stored != IN_KEYCHAIN) return ""
        return memScoped {
            val result = alloc<CFTypeRefVar>()
            val status = withQuery(sourceId, kSecReturnData to true) { SecItemCopyMatching(it, result.ptr) }
            if (status != errSecSuccess) return@memScoped ""
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped ""
            NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString().orEmpty()
        }
    }

    override fun forget(sourceId: Long) {
        withQuery(sourceId) { SecItemDelete(it) }
    }

    private fun <T> withQuery(
        sourceId: Long,
        vararg extra: Pair<kotlinx.cinterop.CPointer<*>?, Any?>,
        block: (CFDictionaryRef?) -> T,
    ): T {
        val query = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val retained = mutableListOf<kotlinx.cinterop.CPointer<*>?>()
        fun retain(value: Any) = CFBridgingRetain(value).also { retained.add(it) }
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(query, kSecAttrService, retain(SERVICE))
        CFDictionaryAddValue(query, kSecAttrAccount, retain(sourceId.toString()))
        for ((key, value) in extra) {
            when {
                key == kSecAttrAccessible -> CFDictionaryAddValue(query, key, kSecAttrAccessibleAfterFirstUnlock)
                value == true -> CFDictionaryAddValue(query, key, kCFBooleanTrue)
                value != null -> CFDictionaryAddValue(query, key, retain(value))
            }
        }
        return try {
            block(query)
        } finally {
            retained.forEach { CFRelease(it) }
            CFRelease(query)
        }
    }
}
