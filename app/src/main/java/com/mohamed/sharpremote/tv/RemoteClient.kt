package com.mohamed.sharpremote.tv

import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import javax.net.ssl.SSLSocket

enum class LinkState { IDLE, CONNECTING, READY, NEEDS_PAIRING, FAILED, CLOSED }

/** Android TV Remote v2 channel (port 6466): sends key presses and app links. */
class RemoteClient(
    private val store: CertStore,
    private val onState: (LinkState, String?) -> Unit
) {
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var closedByUs = false
    @Volatile private var ready = false

    private val writer = Executors.newSingleThreadExecutor()

    /** True only while the TV has completed the configure handshake. */
    fun isReady(): Boolean = ready && output != null

    /** Blocking: returns when the connection ends. Run on a background thread. */
    fun run(host: String) {
        closedByUs = false
        ready = false
        onState(LinkState.CONNECTING, null)
        var gotConfigure = false
        try {
            val s = store.sslContext().socketFactory.createSocket() as SSLSocket
            s.connect(InetSocketAddress(host, 6466), 6000)
            // The TV pings periodically; 30s was tight enough that a quiet
            // stretch looked like a dead link. 120s still detects a truly
            // dead socket, and ConnectionManager reconnects automatically.
            s.soTimeout = 120_000
            s.startHandshake()
            socket = s
            output = s.outputStream
            val input = s.inputStream
            while (true) {
                val frame = Frames.read(input) ?: break
                val m = PbMessage.parse(frame)
                when {
                    m.has(1) -> {
                        gotConfigure = true
                        send(
                            PbWriter().msg(1) {
                                int(1, 622)
                                msg(2) {
                                    string(1, "Phone")
                                    string(2, "Google")
                                    int(3, 1)
                                    string(4, "1")
                                    string(5, "androidtv-remote")
                                    string(6, "1.0.0")
                                }
                            }.toByteArray()
                        )
                    }
                    m.has(2) -> {
                        send(PbWriter().msg(2) { int(1, 622) }.toByteArray())
                        ready = true
                        onState(LinkState.READY, null)
                    }
                    m.has(8) -> {
                        val v = m.msg(8)?.varint(1)?.toInt() ?: 0
                        send(PbWriter().msg(9) { int(1, v) }.toByteArray())
                    }
                    m.has(40) -> {
                        ready = true
                        onState(LinkState.READY, null)
                    }
                }
            }
            if (!closedByUs) {
                onState(if (gotConfigure) LinkState.CLOSED else LinkState.NEEDS_PAIRING, null)
            }
        } catch (e: SocketTimeoutException) {
            if (!closedByUs) onState(LinkState.CLOSED, null)
        } catch (e: Exception) {
            if (!closedByUs) {
                onState(
                    if (gotConfigure) LinkState.CLOSED else LinkState.FAILED,
                    "تعذّر الاتصال بالشاشة. اتأكد إنها شغّالة وعلى نفس الواي فاي."
                )
            }
        } finally {
            ready = false
            try { socket?.close() } catch (_: Exception) {}
            socket = null
            output = null
        }
    }

    private fun send(payload: ByteArray): Boolean {
        if (output == null) return false
        return try {
            writer.execute {
                try {
                    val out = output ?: return@execute
                    synchronized(this) { Frames.write(out, payload) }
                } catch (_: IOException) {
                    // Dead socket: close it so the read loop ends, state
                    // becomes CLOSED, and ConnectionManager reconnects
                    // instead of silently swallowing every later command.
                    ready = false
                    try { socket?.close() } catch (_: Exception) {}
                }
            }
            true
        } catch (_: Exception) {
            false // executor already shut down
        }
    }

    fun sendKey(keyCode: Int): Boolean {
        // direction 3 = SHORT press
        return send(PbWriter().msg(10) { int(1, keyCode); int(2, 3) }.toByteArray())
    }

    fun openLink(url: String): Boolean {
        return send(PbWriter().msg(90) { string(1, url) }.toByteArray())
    }

    fun close() {
        closedByUs = true
        ready = false
        try { socket?.close() } catch (_: Exception) {}
        writer.shutdown()
    }
}
