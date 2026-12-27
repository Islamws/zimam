package com.islamws.zimam.net

import java.security.MessageDigest

/**
 * MQTT credentials for a Vidaa TV, derived the way Hisense's own app derives them
 * (reverse engineered in tombabolewski/vidaa-control, MIT). Nothing is sent anywhere:
 * the TV checks these values locally.
 */
object VidaaCredentials {

    private const val PATTERN = "38D65DC30F45109A369A86FCE866A85B"
    private const val SUFFIX_MODERN = "h!i@s#\$v%i^d&a*a"
    private const val SUFFIX_LEGACY = "h*i&s%e!r^v0i1c9"
    private const val XOR_TIME = 0x569814772b03a968L

    data class Creds(val clientId: String, val username: String, val password: String)

    fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        val builder = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            if (v < 16) builder.append('0')
            builder.append(Integer.toHexString(v))
        }
        return builder.toString().uppercase()
    }

    /** "aabbccddeeff" becomes "aa:bb:cc:dd:ee:ff"; anything else is left alone (case matters). */
    fun normalise(mac: String): String {
        val trimmed = mac.trim()
        val bare = trimmed.filter { it.isLetterOrDigit() }
        if (trimmed.contains(':') || trimmed.contains('-') || bare.length != 12) return trimmed
        return bare.chunked(2).joinToString(":")
    }

    fun dynamic(mac: String, modern: Boolean, timestamp: Long = System.currentTimeMillis() / 1000): Creds {
        val uuid = normalise(mac)
        val race = md5("$PATTERN\$$uuid").substring(0, 6)
        val clientId = uuid + "\$his\$" + race + "_vidaacommon_001"
        val username = if (modern) "his\$" + (timestamp xor XOR_TIME) else "his\$$timestamp"
        val suffix = if (modern) SUFFIX_MODERN else SUFFIX_LEGACY
        val remainder = timestamp.toString().sumOf { it - '0' } % 10
        val valueMd5 = md5("his$remainder$suffix").substring(0, 6)
        val password = md5("$timestamp\$$valueMd5")
        return Creds(clientId, username, password)
    }

    /** The credentials older Hisense sets accept without any pairing maths. */
    fun static(): Creds = Creds("Zimam", "hisenseservice", "multimqttservice")
}
