package com.islamws.zimam.net

/**
 * Haier Wi-Fi module, plaintext LAN protocol on TCP 56800.
 * An 80-byte envelope carries an EPP frame; the status block is 24 bytes / 12 big-endian words.
 * Layout from us3r/haier_local and zheng59/haier-esdk-local (both MIT).
 */
object HaierProtocol {

    const val PORT = 56800
    private const val MARKER_TX = 0x2714
    private const val MARKER_RX = 0x2715
    const val CMD_STATUS = 0x4D01
    const val CMD_SET = 0x4D5F

    const val MODE_AUTO = 0
    const val MODE_COOL = 1
    const val MODE_HEAT = 2
    const val MODE_FAN = 3
    const val MODE_DRY = 4

    const val FAN_HIGH = 0
    const val FAN_MID = 1
    const val FAN_LOW = 2
    const val FAN_AUTO = 3

    fun normaliseMac(mac: String): String {
        val clean = mac.filter { it.isLetterOrDigit() }.uppercase()
        require(clean.length == 12) { "MAC must have 12 hex digits" }
        return clean
    }

    fun eppFrame(data: ByteArray, type: Int = 0x01, address: ByteArray = ByteArray(6)): ByteArray {
        val length = 6 + 1 + data.size + 1
        val body = address + byteArrayOf(type.toByte()) + data
        var sum = length
        for (b in body) sum += b.toInt() and 0xFF
        val out = ByteArray(3 + body.size + 1)
        out[0] = 0xFF.toByte()
        out[1] = 0xFF.toByte()
        out[2] = length.toByte()
        System.arraycopy(body, 0, out, 3, body.size)
        out[out.size - 1] = (sum and 0xFF).toByte()
        return out
    }

    fun envelope(payload: ByteArray, mac: String, seq: Int): ByteArray {
        val head = ByteArray(80)
        head[2] = ((MARKER_TX shr 8) and 0xFF).toByte()
        head[3] = (MARKER_TX and 0xFF).toByte()
        val id = mac.toByteArray(Charsets.US_ASCII)
        System.arraycopy(id, 0, head, 40, minOf(12, id.size))
        head[75] = (seq and 0xFF).toByte()
        head[79] = payload.size.toByte()
        return head + payload
    }

    fun pollFrame(): ByteArray = eppFrame(byteArrayOf(0x4D, 0x01))

    fun parseStatus(payload: ByteArray): AcState? {
        if (payload.size < 12) return null
        val length = payload[2].toInt() and 0xFF
        val end = 2 + length
        if (end > payload.size || end - 12 < 24) return null
        val data = payload.copyOfRange(12, end)
        if (data.size < 24) return null
        val w = IntArray(12) { word(data, it * 2) }
        return AcState(
            power = (w[8] and 1) != 0,
            mode = w[5],
            fan = w[6],
            swing = (w[7] and 1) != 0,
            target = w[11] + 16,
            current = w[0],
            raw = data.copyOfRange(0, 24)
        )
    }

    fun setBlock(
        state: AcState,
        power: Boolean? = null,
        mode: Int? = null,
        fan: Int? = null,
        target: Int? = null,
        swing: Boolean? = null
    ): ByteArray {
        val block = ByteArray(24)
        val w7 = word(state.raw, 14)
        val w9 = word(state.raw, 18)
        val w10 = word(state.raw, 20)
        val newW7 = if (swing == null) w7 else if (swing) (w7 or 1) else (w7 and 1.inv())
        putWord(block, 10, mode ?: state.mode)
        putWord(block, 12, fan ?: state.fan)
        putWord(block, 14, newW7)
        putWord(block, 16, if (power ?: state.power) 1 else 0)
        putWord(block, 18, w9)
        putWord(block, 20, w10)
        putWord(block, 22, ((target ?: state.target) - 16).coerceIn(0, 14))
        return block
    }

    fun setFrame(
        state: AcState,
        power: Boolean? = null,
        mode: Int? = null,
        fan: Int? = null,
        target: Int? = null,
        swing: Boolean? = null
    ): ByteArray {
        val block = setBlock(state, power, mode, fan, target, swing)
        val data = byteArrayOf(0x4D, 0x5F) + block
        return eppFrame(data)
    }

    fun word(bytes: ByteArray, offset: Int): Int {
        if (offset + 1 >= bytes.size) return 0
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    fun putWord(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value shr 8) and 0xFF).toByte()
        bytes[offset + 1] = (value and 0xFF).toByte()
    }
}

class AcState(
    val power: Boolean,
    val mode: Int,
    val fan: Int,
    val swing: Boolean,
    val target: Int,
    val current: Int,
    val raw: ByteArray
)
