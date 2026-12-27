package com.islamws.zimam.net

import org.json.JSONObject
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL

data class FoundTv(val ip: String, val name: String, val mac: String?)

/**
 * Two ways to find the TV, the way the Vidaa app itself does it: a JSON broadcast on UDP 36671
 * first, then SSDP with a look at the set's own device description for the name and the MAC.
 */
object VidaaDiscovery {

    private const val DISCOVERY_PORT = 36671
    private const val UPNP_PORT = 38400

    fun search(timeoutMs: Int = 4000): List<FoundTv> {
        val found = LinkedHashMap<String, FoundTv>()
        broadcast(found, timeoutMs)
        if (found.isEmpty()) ssdp(found)
        return found.values.toList()
    }

    private fun broadcast(found: MutableMap<String, FoundTv>, timeoutMs: Int) {
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 500
                val messages = listOf(
                    "{\"request\":\"discover\"}",
                    "{\"request\":\"discover\",\"device\":\"phone\",\"version\":\"1.0\"}"
                )
                val deadline = System.currentTimeMillis() + timeoutMs
                var lastSend = 0L
                while (System.currentTimeMillis() < deadline) {
                    if (System.currentTimeMillis() - lastSend > 800) {
                        for (message in messages) {
                            val bytes = message.toByteArray(Charsets.UTF_8)
                            try {
                                socket.send(
                                    DatagramPacket(
                                        bytes,
                                        bytes.size,
                                        InetAddress.getByName("255.255.255.255"),
                                        DISCOVERY_PORT
                                    )
                                )
                            } catch (_: Exception) {
                            }
                        }
                        lastSend = System.currentTimeMillis()
                    }
                    val buffer = ByteArray(4096)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val ip = packet.address.hostAddress ?: continue
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val json = try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        null
                    }
                    if (json != null) {
                        val name = json.optString("devicename", json.optString("name", ""))
                        val mac = json.optString("mac", json.optString("macaddress", ""))
                        found[ip] = FoundTv(ip, name, mac.ifBlank { null }?.let { VidaaCredentials.normalise(it) })
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun ssdp(found: MutableMap<String, FoundTv>) {
        try {
            val group = InetAddress.getByName("239.255.255.250")
            val socket = MulticastSocket()
            socket.soTimeout = 700
            val request = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 2\r\n" +
                    "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)
            socket.send(DatagramPacket(request, request.size, group, 1900))
            val deadline = System.currentTimeMillis() + 2500
            while (System.currentTimeMillis() < deadline) {
                val buffer = ByteArray(4096)
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val ip = packet.address.hostAddress ?: continue
                if (!found.containsKey(ip)) found[ip] = FoundTv(ip, "", null)
            }
            socket.close()
        } catch (_: Exception) {
        }
        for (ip in found.keys.toList()) {
            val described = describe(ip) ?: continue
            found[ip] = described
        }
    }

    /** Reads the set's own device description: friendly name, MAC and the protocol it speaks. */
    fun describe(ip: String): FoundTv? {
        val xml = fetch("http://$ip:$UPNP_PORT/MediaServer/rendererdevicedesc.xml") ?: return null
        val name = Regex("<friendlyName>([^<]*)</friendlyName>").find(xml)?.groupValues?.get(1)?.trim() ?: ""
        val mac = listOf(
            "macWifi=([0-9A-Fa-f]{12,17})",
            "macEthernet=([0-9A-Fa-f]{12,17})",
            "mac=([0-9A-Fa-f]{12,17})"
        ).firstNotNullOfOrNull { pattern ->
            Regex(pattern).find(xml)?.groupValues?.get(1)
        }
        return FoundTv(ip, name, mac?.let { VidaaCredentials.normalise(it) })
    }

    fun probe(ip: String): FoundTv = describe(ip) ?: FoundTv(ip, "", null)

    private fun fetch(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 1500
            connection.readTimeout = 1500
            connection.requestMethod = "GET"
            val stream: InputStream = connection.inputStream
            val text = stream.bufferedReader().use { it.readText() }
            text
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
