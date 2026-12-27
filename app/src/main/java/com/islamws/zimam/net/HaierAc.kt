package com.islamws.zimam.net

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

class AcResult(val state: AcState, val confirmed: Boolean)

class HaierException(message: String) : Exception(message)

/**
 * One short connection per operation: the module serves a single client at a time.
 * After a change the unit is polled again, so the screen never shows a value the unit
 * did not confirm.
 */
class HaierAc(val host: String, mac: String) {

    private val mac: String = HaierProtocol.normaliseMac(mac)

    fun read(): AcState {
        val socket = connect()
        try {
            return poll(socket, 1) ?: throw HaierException("no status frame from $host")
        } finally {
            close(socket)
        }
    }

    fun apply(
        power: Boolean? = null,
        mode: Int? = null,
        fan: Int? = null,
        target: Int? = null,
        swing: Boolean? = null
    ): AcResult {
        val socket = connect()
        try {
            val before = poll(socket, 1) ?: throw HaierException("no status frame from $host")
            val frame = HaierProtocol.setFrame(before, power, mode, fan, target, swing)
            socket.getOutputStream().write(HaierProtocol.envelope(frame, mac, 2))
            socket.getOutputStream().flush()
            Thread.sleep(700)
            val after = poll(socket, 3)
            if (after != null) return AcResult(after, true)
            val optimistic = AcState(
                power = power ?: before.power,
                mode = mode ?: before.mode,
                fan = fan ?: before.fan,
                swing = swing ?: before.swing,
                target = target ?: before.target,
                current = before.current,
                raw = before.raw
            )
            return AcResult(optimistic, false)
        } finally {
            close(socket)
        }
    }

    private fun connect(): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, HaierProtocol.PORT), 5000)
            socket.soTimeout = 3000
            return socket
        } catch (e: Exception) {
            close(socket)
            throw HaierException("cannot open $host:${HaierProtocol.PORT} (${e.message})")
        }
    }

    private fun poll(socket: Socket, seq: Int): AcState? {
        socket.getOutputStream().write(HaierProtocol.envelope(HaierProtocol.pollFrame(), mac, seq))
        socket.getOutputStream().flush()
        var last: ByteArray? = null
        val deadline = System.currentTimeMillis() + 6000
        val input: InputStream = socket.getInputStream()
        while (System.currentTimeMillis() < deadline) {
            socket.soTimeout = if (last == null) 3000 else 700
            val header = readExactly(input, 80) ?: break
            if ((header[2].toInt() and 0xFF) != 0x27 || (header[3].toInt() and 0xFF) != 0x15) continue
            val size = header[79].toInt() and 0xFF
            val payload = if (size > 0) readExactly(input, size) ?: break else ByteArray(0)
            if (payload.size >= 12 &&
                ((payload[9].toInt() and 0xFF) == 0x02 || (payload[9].toInt() and 0xFF) == 0x06) &&
                payload[10] == 0x6D.toByte() && payload[11] == 0x01.toByte()
            ) {
                last = payload
            }
        }
        return last?.let { HaierProtocol.parseStatus(it) }
    }

    private fun readExactly(input: InputStream, size: Int): ByteArray? {
        val buffer = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val read = try {
                input.read(buffer, offset, size - offset)
            } catch (_: SocketTimeoutException) {
                return null
            }
            if (read < 0) return null
            offset += read
        }
        return buffer
    }

    private fun close(socket: Socket) {
        try {
            socket.close()
        } catch (_: Exception) {
        }
    }
}
