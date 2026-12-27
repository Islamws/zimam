package com.islamws.zimam.net

import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Haier modules answer nothing on broadcast, so the only way to find one is to knock on
 * 56800 across the local /24. A module that answers sends its own MAC in the envelope header,
 * which is exactly the id its commands need.
 */
object LanScan {

    fun localPrefix(): String? {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (network in Collections.list(interfaces)) {
            if (!network.isUp || network.isLoopback) continue
            for (address in Collections.list(network.inetAddresses)) {
                if (address is Inet4Address && address.isSiteLocalAddress) {
                    val parts = (address.hostAddress ?: continue).split(".")
                    if (parts.size == 4) return parts[0] + "." + parts[1] + "." + parts[2] + "."
                }
            }
        }
        return null
    }

    /** One address, asked directly: used when the address was typed instead of found. */
    fun probeAc(ip: String): String? {
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(ip, HaierProtocol.PORT), 800)
            socket.soTimeout = 1800
            val header = ByteArray(80)
            val input = socket.getInputStream()
            var read = 0
            while (read < 80) {
                val got = input.read(header, read, 80 - read)
                if (got < 0) break
                read += got
            }
            if (read == 80 && (header[2].toInt() and 0xFF) == 0x27 && (header[3].toInt() and 0xFF) == 0x15) {
                val mac = String(header, 40, 12, Charsets.US_ASCII).trim()
                if (mac.length == 12 && mac.all { it.isLetterOrDigit() }) mac.uppercase() else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    fun scanAc(prefix: String?): List<Pair<String, String>> {
        val base = prefix ?: localPrefix() ?: return emptyList()
        val found = Collections.synchronizedList(ArrayList<Pair<String, String>>())
        val pool = Executors.newFixedThreadPool(48)
        for (host in 1..254) {
            val ip = base + host
            pool.submit {
                val socket = Socket()
                try {
                    socket.connect(InetSocketAddress(ip, HaierProtocol.PORT), 350)
                    socket.soTimeout = 1800
                    val header = ByteArray(80)
                    val input = socket.getInputStream()
                    var read = 0
                    while (read < 80) {
                        val got = input.read(header, read, 80 - read)
                        if (got < 0) break
                        read += got
                    }
                    if (read == 80 &&
                        (header[2].toInt() and 0xFF) == 0x27 &&
                        (header[3].toInt() and 0xFF) == 0x15
                    ) {
                        val mac = String(header, 40, 12, Charsets.US_ASCII).trim()
                        if (mac.length == 12 && mac.all { it.isLetterOrDigit() }) {
                            found.add(ip to mac.uppercase())
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    try {
                        socket.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
        pool.shutdown()
        try {
            pool.awaitTermination(45, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
        }
        return found.toList().sortedBy { it.first }
    }
}
