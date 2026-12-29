package com.rosenii.player.desktop

import com.rosenii.player.AppLog
import com.rosenii.player.AppLogStorage
import com.rosenii.player.KeyValueStore
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

private const val MAX_FILE_BYTES = 512 * 1024

/** The debug log in %APPDATA%\MPlayer\app-log.jsonl. */
internal class DesktopLogStorage(private val file: File, private val store: KeyValueStore) : AppLogStorage {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "mplayer-log").apply { isDaemon = true } }
    private val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    override fun read(): String? = synchronized(this) { runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull() }

    override fun append(line: String, onDone: () -> Unit) {
        executor.execute {
            appendSync(line)
            onDone()
        }
    }

    override fun appendSync(line: String) {
        synchronized(this) {
            runCatching {
                file.absoluteFile.parentFile.mkdirs()
                file.appendText(line + "\n")
                if (file.length() > MAX_FILE_BYTES) {
                    val lines = file.readLines()
                    writeAtomically(file, lines.drop(lines.size / 2).joinToString("\n", postfix = "\n").toByteArray())
                }
            }
        }
    }

    override fun clear() {
        synchronized(this) {
            file.delete()
            File(file.path + ".bak").delete()
        }
    }

    override fun loadEnabled(): Boolean = store.getBoolean(AppLog.PREF_ENABLED, true)

    override fun saveEnabled(enabled: Boolean) {
        store.edit().putBoolean(AppLog.PREF_ENABLED, enabled).apply()
    }

    override fun now(): Long = System.currentTimeMillis()

    override fun formatTime(time: Long): String = this.time.format(Instant.ofEpochMilli(time))

    override fun exportHeader(count: Int): String = buildString {
        appendLine("MPlayer ${System.getProperty("mplayer.version") ?: "dev"}")
        appendLine("${System.getProperty("os.name")} ${System.getProperty("os.version")}, ${System.getProperty("os.arch")}")
        appendLine("Exported ${formatTime(now())}, $count records")
    }
}
