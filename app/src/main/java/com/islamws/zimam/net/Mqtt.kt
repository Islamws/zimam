package com.islamws.zimam.net

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.SocketTimeoutException

class MqttException(message: String) : Exception(message)

/**
 * Minimal MQTT 3.1.1 client: CONNECT, SUBSCRIBE, PUBLISH at QoS 0 and PINGREQ.
 * That is the whole surface the Vidaa broker exposes, so nothing else is implemented.
 */
class MqttClient(private val socket: Socket) {

    private val input: InputStream = socket.getInputStream()
    private val output: OutputStream = socket.getOutputStream()
    private var nextPacketId = 1

    @Volatile private var alive = true

    var onMessage: ((String, ByteArray) -> Unit)? = null
    var onLost: ((String) -> Unit)? = null

    /** Returns the CONNACK return code: 0 accepted, 4 bad user name or password, 5 not authorised. */
    fun connect(clientId: String, user: String, pass: String, keepAlive: Int = 60): Int {
        val body = ByteArrayOutputStream()
        writeUtf8(body, "MQTT")
        body.write(4)
        body.write(0xC2)
        body.write((keepAlive shr 8) and 0xFF)
        body.write(keepAlive and 0xFF)
        writeUtf8(body, clientId)
        writeUtf8(body, user)
        writeUtf8(body, pass)
        writePacket(0x10, body.toByteArray())

        socket.soTimeout = 10000
        val packet = readPacket()
        socket.soTimeout = 0
        if ((packet.first and 0xF0) != 0x20 || packet.second.size < 2) {
            throw MqttException("unexpected reply to CONNECT")
        }
        return packet.second[1].toInt() and 0xFF
    }

    fun subscribe(topic: String) {
        val id = nextPacketId
        nextPacketId = if (nextPacketId == 0xFFFF) 1 else nextPacketId + 1
        val body = ByteArrayOutputStream()
        body.write((id shr 8) and 0xFF)
        body.write(id and 0xFF)
        writeUtf8(body, topic)
        body.write(0)
        writePacket(0x82, body.toByteArray())
    }

    fun publish(topic: String, payload: String) = publish(topic, payload.toByteArray(Charsets.UTF_8))

    fun publish(topic: String, payload: ByteArray) {
        val body = ByteArrayOutputStream()
        writeUtf8(body, topic)
        body.write(payload, 0, payload.size)
        writePacket(0x30, body.toByteArray())
    }

    /** Blocks until the socket dies. Call it on its own thread. */
    fun loop() {
        try {
            while (alive) {
                try {
                    socket.soTimeout = 20000
                    val (header, body) = readPacket()
                    when (header and 0xF0) {
                        0x30 -> deliver(header, body)
                        else -> Unit
                    }
                } catch (timeout: SocketTimeoutException) {
                    writePacket(0xC0, ByteArray(0))
                }
            }
        } catch (t: Throwable) {
            if (alive) onLost?.invoke(t.message ?: t.javaClass.simpleName)
        }
    }

    fun close() {
        alive = false
        try {
            writePacket(0xE0, ByteArray(0))
        } catch (_: Throwable) {
        }
        try {
            socket.close()
        } catch (_: Throwable) {
        }
    }

    private fun deliver(header: Int, body: ByteArray) {
        if (body.size < 2) return
        val topicLength = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
        if (body.size < 2 + topicLength) return
        val topic = String(body, 2, topicLength, Charsets.UTF_8)
        val qos = (header shr 1) and 0x03
        var offset = 2 + topicLength
        if (qos > 0) offset += 2
        if (offset > body.size) return
        onMessage?.invoke(topic, body.copyOfRange(offset, body.size))
    }

    private fun writeUtf8(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.write((bytes.size shr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes, 0, bytes.size)
    }

    private fun writePacket(header: Int, body: ByteArray) {
        synchronized(output) {
            output.write(header)
            output.write(remainingLength(body.size))
            output.write(body)
            output.flush()
        }
    }

    private fun readPacket(): Pair<Int, ByteArray> {
        val header = readByte()
        var multiplier = 1
        var length = 0
        var count = 0
        while (true) {
            val b = readByte()
            length += (b and 0x7F) * multiplier
            multiplier *= 128
            count++
            if (b and 0x80 == 0 || count >= 4) break
        }
        return header to readExactly(length)
    }

    private fun readByte(): Int {
        val b = input.read()
        if (b < 0) throw EOFException("connection closed by the TV")
        return b
    }

    private fun readExactly(size: Int): ByteArray {
        val buffer = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val read = input.read(buffer, offset, size - offset)
            if (read < 0) throw EOFException("connection closed by the TV")
            offset += read
        }
        return buffer
    }

    companion object {
        fun remainingLength(length: Int): ByteArray {
            var value = length
            val out = ByteArrayOutputStream()
            do {
                var digit = value % 128
                value /= 128
                if (value > 0) digit = digit or 0x80
                out.write(digit)
            } while (value > 0)
            return out.toByteArray()
        }
    }
}
