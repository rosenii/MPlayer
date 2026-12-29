package com.rosenii.player.desktop

import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/**
 * One MPlayer per Windows account: two would overwrite each other's settings. The first holds a file lock and listens
 * on the loopback interface; a later one asks it to come to the front and exits.
 */
internal class SingleInstance(private val dir: File) {
    // Both live as long as the process; closing either would give the lock up.
    private var lockFile: RandomAccessFile? = null
    private var server: ServerSocket? = null
    private var listener: (() -> Unit)? = null
    private var missed = false

    /** False when another instance runs (it has been told to show itself). */
    fun acquire(): Boolean {
        val portFile = File(dir, "instance.port")
        val file = runCatching {
            dir.mkdirs()
            RandomAccessFile(File(dir, "instance.lock"), "rw")
        }.getOrNull() ?: return true // Better two windows than none.
        if (runCatching { file.channel.tryLock() }.getOrNull() == null) {
            file.close()
            signal(portFile)
            return false
        }
        lockFile = file
        runCatching {
            val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
            server = socket
            val token = UUID.randomUUID().toString()
            portFile.writeText("${socket.localPort}\n$token")
            thread(name = "single-instance", isDaemon = true) {
                while (!socket.isClosed) {
                    runCatching {
                        socket.accept().use { client ->
                            client.soTimeout = 2_000
                            if (client.getInputStream().bufferedReader().readLine() == token) activate()
                        }
                    }
                }
            }
        }
        return true
    }

    private fun signal(portFile: File) {
        // The first instance may still be starting up.
        repeat(10) {
            val sent = runCatching {
                val (port, token) = portFile.readLines()
                Socket().use {
                    it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), 500)
                    it.getOutputStream().write("$token\n".toByteArray())
                }
            }.isSuccess
            if (sent) return
            Thread.sleep(200)
        }
    }

    @Synchronized
    private fun activate() {
        listener?.invoke() ?: run { missed = true }
    }

    @Synchronized
    fun onActivate(action: () -> Unit) {
        listener = action
        if (missed) action()
        missed = false
    }
}
