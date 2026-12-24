@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.UIKit.UIDevice

/** iOS's log file in Application Support, with the shared settings store and the device header of the export. */
class IosLogStorage(private val store: KeyValueStore) : AppLogStorage {
    private val fm = NSFileManager.defaultManager
    private val directory: String by lazy {
        val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: ""
        val dir = "$base/Logs"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        dir
    }
    private val path: String get() = "$directory/app-log.jsonl"

    private fun readText(): String? = NSString.create(contentsOfFile = path, encoding = NSUTF8StringEncoding, error = null)?.toString()

    override fun read(): String? = readText()

    private fun write(line: String) {
        val old = readText().orEmpty()
        val next = old + line + "\n"
        val trimmed = if (next.length > MAX_FILE_BYTES) {
            val lines = next.lines()
            lines.drop(lines.size / 2).joinToString("\n", postfix = "\n")
        } else {
            next
        }
        (trimmed as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    override fun append(line: String, onDone: () -> Unit) {
        runCatching { write(line) }
        onDone()
    }

    override fun appendSync(line: String) {
        runCatching { write(line) }
    }

    override fun clear() {
        runCatching { fm.removeItemAtPath(path, error = null) }
    }

    override fun loadEnabled(): Boolean = store.getBoolean(AppLog.PREF_ENABLED, true)

    override fun saveEnabled(enabled: Boolean) {
        store.edit().putBoolean(AppLog.PREF_ENABLED, enabled).apply()
    }

    override fun now(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    override fun formatTime(time: Long): String {
        val formatter = NSDateFormatter().apply { dateFormat = "yyyy-MM-dd HH:mm:ss" }
        return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(time / 1000.0))
    }

    override fun exportHeader(count: Int): String {
        val info = platform.Foundation.NSBundle.mainBundle.infoDictionary
        val version = info?.get("CFBundleShortVersionString")?.toString() ?: "?"
        val device = UIDevice.currentDevice
        return buildString {
            appendLine("MPlayer $version")
            appendLine("iOS ${device.systemVersion}, ${device.model}")
            appendLine("Exported ${formatTime(now())}, $count records")
        }
    }

    private companion object {
        const val MAX_FILE_BYTES = 512 * 1024
    }
}
