package com.islamws.zimam

import com.islamws.zimam.net.MqttClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket

/**
 * The MQTT layer against a socket that behaves like the TV's broker: it answers CONNECT,
 * then pushes a PUBLISH. This is as close to a Vidaa broker as a unit test can get.
 */
class MqttSocketTest {

    @Test
    fun connectsAndReceivesAPublish() {
        val server = ServerSocket(0)
        val port = server.localPort
        var seenProtocol = ""
        var seenLevel = -1
        var seenClientId = ""
        var seenUser = ""

        val broker = Thread {
            val socket = server.accept()
            val input = socket.getInputStream()
            val header = input.read()
            assertEquals(0x10, header)
            val length = readRemainingLength(input)
            val body = readFully(input, length)
            seenProtocol = String(body, 2, 4, Charsets.UTF_8)
            seenLevel = body[6].toInt()
            var offset = 10
            seenClientId = readString(body, offset).also { offset += 2 + it.length }
            seenUser = readString(body, offset)

            socket.getOutputStream().write(byteArrayOf(0x20, 0x02, 0x00, 0x00))
            socket.getOutputStream().flush()

            val topic = "/remoteapp/mobile/x/ui_service/data/state"
            val payload = "{\"statetype\":\"remote_launcher\"}".toByteArray(Charsets.UTF_8)
            val publish = ByteArrayOutputStream()
            val topicBytes = topic.toByteArray(Charsets.UTF_8)
            publish.write((topicBytes.size shr 8) and 0xFF)
            publish.write(topicBytes.size and 0xFF)
            publish.write(topicBytes)
            publish.write(payload)
            val bodyBytes = publish.toByteArray()
            socket.getOutputStream().write(0x30)
            socket.getOutputStream().write(MqttClient.remainingLength(bodyBytes.size))
            socket.getOutputStream().write(bodyBytes)
            socket.getOutputStream().flush()
            Thread.sleep(1500)
            socket.close()
        }
        broker.isDaemon = true
        broker.start()

        val client = MqttClient(Socket("127.0.0.1", port))
        val code = client.connect("Zimam", "hisenseservice", "multimqttservice")
        assertEquals(0, code)
        assertEquals("MQTT", seenProtocol)
        assertEquals(4, seenLevel)
        assertEquals("Zimam", seenClientId)
        assertEquals("hisenseservice", seenUser)

        var topic: String? = null
        var payload: String? = null
        client.onMessage = { t, p ->
            topic = t
            payload = String(p, Charsets.UTF_8)
        }
        val reader = Thread { client.loop() }
        reader.isDaemon = true
        reader.start()

        val deadline = System.currentTimeMillis() + 3000
        while (topic == null && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals("/remoteapp/mobile/x/ui_service/data/state", topic)
        assertTrue(payload!!.contains("remote_launcher"))
        client.close()
        server.close()
    }

    private fun readRemainingLength(input: InputStream): Int {
        var multiplier = 1
        var value = 0
        while (true) {
            val b = input.read()
            value += (b and 0x7F) * multiplier
            multiplier *= 128
            if (b and 0x80 == 0) break
        }
        return value
    }

    private fun readFully(input: InputStream, size: Int): ByteArray {
        val buffer = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val read = input.read(buffer, offset, size - offset)
            if (read < 0) break
            offset += read
        }
        return buffer
    }

    private fun readString(body: ByteArray, offset: Int): String {
        val size = ((body[offset].toInt() and 0xFF) shl 8) or (body[offset + 1].toInt() and 0xFF)
        return String(body, offset + 2, size, Charsets.UTF_8)
    }
}
