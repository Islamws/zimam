package com.islamws.zimam

import com.islamws.zimam.net.AcState
import com.islamws.zimam.net.HaierProtocol
import com.islamws.zimam.net.MqttClient
import com.islamws.zimam.net.VidaaCredentials
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VidaaCredentialsTest {

    /** The worked example published in vidaa-control's PROTOCOL.md, character for character. */
    @Test
    fun matchesThePublishedTestVector() {
        val creds = VidaaCredentials.dynamic("56:b8:88:4e:f7:19", modern = true, timestamp = 1766974704L)
        assertEquals("56:b8:88:4e:f7:19\$his\$256DBF_vidaacommon_001", creds.clientId)
        assertEquals("his\$6239759786168176024", creds.username)
        assertEquals("C3BA44782E18ABF4892AC44D79A622D2", creds.password)
    }

    @Test
    fun flatMacGetsColonsAndKeepsItsCase() {
        assertEquals("56:b8:88:4e:f7:19", VidaaCredentials.normalise("56b8884ef719"))
        assertEquals("AA:BB:CC:DD:EE:FF", VidaaCredentials.normalise("AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun legacyModeDropsTheXorAndUsesTheOtherSuffix() {
        val creds = VidaaCredentials.dynamic("56:b8:88:4e:f7:19", modern = false, timestamp = 1766974704L)
        assertEquals("his\$1766974704", creds.username)
        assertEquals(VidaaCredentials.md5("1766974704\$" + VidaaCredentials.md5("his1h*i&s%e!r^v0i1c9").substring(0, 6)), creds.password)
    }
}

class MqttTest {

    @Test
    fun remainingLengthMatchesTheSpec() {
        assertArrayEquals(byteArrayOf(0), MqttClient.remainingLength(0))
        assertArrayEquals(byteArrayOf(127), MqttClient.remainingLength(127))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 1), MqttClient.remainingLength(128))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x7F), MqttClient.remainingLength(16383))
        assertArrayEquals(
            byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F),
            MqttClient.remainingLength(2097151)
        )
    }
}

class HaierProtocolTest {

    private fun block(
        mode: Int = 1,
        fan: Int = 0,
        swing: Boolean = false,
        power: Boolean = true,
        target: Int = 24,
        current: Int = 27
    ): ByteArray {
        val raw = ByteArray(24)
        HaierProtocol.putWord(raw, 0, current)
        HaierProtocol.putWord(raw, 10, mode)
        HaierProtocol.putWord(raw, 12, fan)
        HaierProtocol.putWord(raw, 14, if (swing) 1 else 0)
        HaierProtocol.putWord(raw, 16, if (power) 1 else 0)
        HaierProtocol.putWord(raw, 22, target - 16)
        return raw
    }

    @Test
    fun aStatusFrameDecodesToTheValuesItCarries() {
        val frame = HaierProtocol.eppFrame(byteArrayOf(0x4D, 0x01) + block(), 0x02)
        assertEquals(37, frame.size)
        val state = HaierProtocol.parseStatus(frame)!!
        assertTrue(state.power)
        assertEquals(1, state.mode)
        assertEquals(0, state.fan)
        assertEquals(false, state.swing)
        assertEquals(24, state.target)
        assertEquals(27, state.current)
    }

    @Test
    fun aSetFrameCarriesTheNewValuesAndAValidChecksum() {
        val state = AcState(true, 1, 0, false, 22, 26, block(target = 22, current = 26))
        val frame = HaierProtocol.setFrame(state, target = 25, mode = 2, fan = 3, swing = true)

        assertEquals(0xFF, frame[0].toInt() and 0xFF)
        assertEquals(0xFF, frame[1].toInt() and 0xFF)
        val length = frame[2].toInt() and 0xFF
        assertEquals(frame.size, 3 + length)

        var sum = 0
        for (i in 2 until frame.size - 1) sum += frame[i].toInt() and 0xFF
        assertEquals(sum and 0xFF, frame[frame.size - 1].toInt() and 0xFF)

        val data = frame.copyOfRange(12, frame.size - 1)
        assertEquals(24, data.size)
        assertEquals(2, HaierProtocol.word(data, 10))
        assertEquals(3, HaierProtocol.word(data, 12))
        assertEquals(1, HaierProtocol.word(data, 14))
        assertEquals(1, HaierProtocol.word(data, 16))
        assertEquals(9, HaierProtocol.word(data, 22))
    }

    @Test
    fun theEnvelopeCarriesTheMacAndTheRequestMarker() {
        val envelope = HaierProtocol.envelope(byteArrayOf(1, 2, 3), "AABBCCDDEEFF", 7)
        assertEquals(83, envelope.size)
        assertEquals(0x27, envelope[2].toInt() and 0xFF)
        assertEquals(0x14, envelope[3].toInt() and 0xFF)
        assertEquals("AABBCCDDEEFF", String(envelope, 40, 12, Charsets.US_ASCII))
        assertEquals(7, envelope[75].toInt() and 0xFF)
        assertEquals(3, envelope[79].toInt() and 0xFF)
    }

    @Test
    fun thePollFrameIsTheStatusCommand() {
        val poll = HaierProtocol.pollFrame()
        assertEquals(0xFF, poll[0].toInt() and 0xFF)
        assertEquals(0x4D, poll[10].toInt() and 0xFF)
        assertEquals(0x01, poll[11].toInt() and 0xFF)
        assertEquals(13, poll.size)
    }
}
