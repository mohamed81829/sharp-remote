package com.mohamed.sharpremote.tv

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Minimal protobuf writer (enough for the Android TV Remote v2 messages). */
class PbWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Int): PbWriter {
        writeVarint((field shl 3).toLong())
        writeVarint(value.toLong())
        return this
    }

    fun bytes(field: Int, data: ByteArray): PbWriter {
        writeVarint(((field shl 3) or 2).toLong())
        writeVarint(data.size.toLong())
        out.write(data)
        return this
    }

    fun string(field: Int, s: String): PbWriter = bytes(field, s.toByteArray(Charsets.UTF_8))

    fun msg(field: Int, build: PbWriter.() -> Unit): PbWriter =
        bytes(field, PbWriter().apply(build).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun writeVarint(value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }
}

/** Minimal protobuf reader: field number -> list of values (Long for varint, ByteArray for length-delimited). */
class PbMessage private constructor(private val fields: Map<Int, List<Any>>) {
    fun has(field: Int): Boolean = fields.containsKey(field)
    fun varint(field: Int): Long? = fields[field]?.firstOrNull { it is Long } as Long?
    fun bytes(field: Int): ByteArray? = fields[field]?.firstOrNull { it is ByteArray } as ByteArray?
    fun msg(field: Int): PbMessage? = bytes(field)?.let { parse(it) }

    companion object {
        fun parse(data: ByteArray): PbMessage {
            val map = HashMap<Int, MutableList<Any>>()
            var pos = 0

            fun readVarint(): Long {
                var result = 0L
                var shift = 0
                while (pos < data.size) {
                    val b = data[pos++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if ((b and 0x80) == 0) break
                    shift += 7
                }
                return result
            }

            while (pos < data.size) {
                val tag = readVarint().toInt()
                val field = tag ushr 3
                when (tag and 7) {
                    0 -> map.getOrPut(field) { mutableListOf() }.add(readVarint())
                    2 -> {
                        val len = readVarint().toInt()
                        val end = minOf(pos + len, data.size)
                        map.getOrPut(field) { mutableListOf() }.add(data.copyOfRange(pos, end))
                        pos = end
                    }
                    1 -> pos += 8
                    5 -> pos += 4
                    else -> return PbMessage(map)
                }
            }
            return PbMessage(map)
        }
    }
}

/** Length-prefixed (varint) message framing used by both pairing and remote channels. */
object Frames {
    fun write(out: OutputStream, payload: ByteArray) {
        val buf = ByteArrayOutputStream()
        var v = payload.size
        while ((v and 0x7F.inv()) != 0) {
            buf.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        buf.write(v)
        buf.write(payload)
        out.write(buf.toByteArray())
        out.flush()
    }

    fun read(input: InputStream): ByteArray? {
        var len = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            len = len or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n < 0) return null
            off += n
        }
        return buf
    }
}
