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
    private val writer = Executors.newSingleThreadExecutor()

    /** Blocking: returns when the connection ends. Run on a background thread. */
    fun run(host: String) {
        closedByUs = false
        onState(LinkState.CONNECTING, null)
        var gotConfigure = false
        try {
            val s = store.sslContext().socketFactory.createSocket() as SSLSocket
            s.connect(InetSocketAddress(host, 6466), 6000)
            s.soTimeout = 30000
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
                        onState(LinkState.READY, null)
                    }
                    m.has(8) -> {
                        val v = m.msg(8)?.varint(1)?.toInt() ?: 0
                        send(PbWriter().msg(9) { int(1, v) }.toByteArray())
                    }
                    m.has(40) -> onState(LinkState.READY, null)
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
            try { socket?.close() } catch (_: Exception) {}
            socket = null
            output = null
        }
    }

    private fun send(payload: ByteArray) {
        try {
            writer.execute {
                try {
                    val out = output ?: return@execute
                    synchronized(this) { Frames.write(out, payload) }
                } catch (_: IOException) {
                }
            }
        } catch (_: Exception) {
            // executor already shut down
        }
    }

    fun sendKey(keyCode: Int) {
        // direction 3 = SHORT press
        send(PbWriter().msg(10) { int(1, keyCode); int(2, 3) }.toByteArray())
    }

    fun openLink(url: String) {
        send(PbWriter().msg(90) { string(1, url) }.toByteArray())
    }

    fun close() {
        closedByUs = true
        try { socket?.close() } catch (_: Exception) {}
        writer.shutdown()
    }
}
