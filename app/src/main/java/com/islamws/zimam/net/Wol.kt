package com.islamws.zimam.net

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Wake-on-LAN: the only way to bring a TV up from standby when its broker is gone. */
object Wol {

    fun magicPacket(mac: String): ByteArray {
        val clean = mac.filter { it.isLetterOrDigit() }
        require(clean.length == 12) { "MAC must have 12 hex digits" }
        val address = ByteArray(6) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val out = ByteArrayOutputStream()
        repeat(6) { out.write(0xFF) }
        repeat(16) { out.write(address) }
        return out.toByteArray()
    }

    fun wake(mac: String) {
        val packet = magicPacket(mac)
        val socket = DatagramSocket()
        try {
            socket.broadcast = true
            for (port in intArrayOf(9, 7)) {
                socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName("255.255.255.255"), port))
            }
        } finally {
            socket.close()
        }
    }
}
