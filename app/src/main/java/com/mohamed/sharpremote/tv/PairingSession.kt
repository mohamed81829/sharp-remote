package com.mohamed.sharpremote.tv

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

enum class PairResult { OK, WRONG_CODE, ERROR }

/** Android TV pairing (port 6467). start() makes the TV show a 6-char code, finish(code) completes it. */
class PairingSession(private val store: CertStore, private val host: String) {
    private var socket: SSLSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    private fun pm(build: PbWriter.() -> Unit): ByteArray =
        PbWriter().int(1, 2).int(2, 200).apply(build).toByteArray()

    private fun send(payload: ByteArray) {
        Frames.write(output ?: throw IOException("not connected"), payload)
    }

    private fun receive(): PbMessage {
        val frame = Frames.read(input ?: throw IOException("not connected"))
            ?: throw IOException("closed by TV")
        val m = PbMessage.parse(frame)
        val status = m.varint(2)
        if (status != null && status != 200L) throw IOException("TV status $status")
        return m
    }

    /** Blocking. Run on a background thread. */
    fun start() {
        val s = store.sslContext().socketFactory.createSocket() as SSLSocket
        s.connect(InetSocketAddress(host, 6467), 6000)
        s.soTimeout = 60000
        s.startHandshake()
        socket = s
        input = s.inputStream
        output = s.outputStream

        send(pm { msg(10) { string(1, "androidtvremote2"); string(2, "Sharp Remote") } })
        receive() // pairing_request_ack

        send(pm { msg(20) { msg(1) { int(1, 3); int(2, 6) }; int(3, 1) } })
        receive() // TV's pairing_option

        send(pm { msg(30) { msg(1) { int(1, 3); int(2, 6) }; int(2, 1) } })
        receive() // pairing_configuration_ack -> TV now shows the code
    }

    /** Blocking. Run on a background thread. */
    fun finish(code: String): PairResult {
        val s = socket ?: return PairResult.ERROR
        val clean = code.trim().uppercase()
        if (!Regex("[0-9A-F]{6}").matches(clean)) return PairResult.WRONG_CODE
        val codeBytes = ByteArray(3) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        val serverKey = s.session.peerCertificates[0].publicKey as RSAPublicKey
        val clientKey = store.certificate.publicKey as RSAPublicKey

        val md = MessageDigest.getInstance("SHA-256")
        md.update(unsigned(clientKey.modulus))
        md.update(unsigned(clientKey.publicExponent))
        md.update(unsigned(serverKey.modulus))
        md.update(unsigned(serverKey.publicExponent))
        md.update(codeBytes, 1, 2)
        val hash = md.digest()

        if (hash[0] != codeBytes[0]) return PairResult.WRONG_CODE

        return try {
            send(pm { msg(40) { bytes(1, hash) } })
            receive() // pairing_secret_ack
            close()
            PairResult.OK
        } catch (e: Exception) {
            PairResult.ERROR
        }
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    private fun unsigned(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return if (b.size > 1 && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
    }
}
