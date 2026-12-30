package com.islamws.zimam.net

import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** A failure with the step it happened at, so the screen can name the step instead of going quiet. */
class StepException(
    val step: Int,
    val label: String,
    detail: String,
    val kind: String = "other"
) : Exception(detail)

private class RejectedException(val code: Int) : Exception("CONNACK $code")

/**
 * Hisense / Vidaa TV: MQTT 3.1.1 over TLS on 36669.
 *
 * The TV's certificate is self-signed and its broker is only reachable on the home network,
 * so the TLS layer trusts whatever the TV presents. No client certificate is used: the one
 * Hisense's own app presents belongs to them, and this app does not ship it.
 */
class VidaaTv(
    val host: String,
    val mac: String?,
    clientId: String?,
    username: String?,
    password: String?
) {

    var clientId: String? = clientId
        private set
    var username: String? = username
        private set
    var password: String? = password
        private set

    var onMessage: ((String, String) -> Unit)? = null
    var onLost: ((String) -> Unit)? = null

    private var client: MqttClient? = null

    companion object {
        const val PORT = 36669
    }

    fun open() {
        val attempts = ArrayList<VidaaCredentials.Creds>()
        val savedId = clientId
        val savedPass = password
        if (!savedId.isNullOrBlank() && !savedPass.isNullOrBlank()) {
            attempts.add(VidaaCredentials.Creds(savedId, username ?: "", savedPass))
        }
        attempts.add(VidaaCredentials.static())
        val address = mac
        if (!address.isNullOrBlank()) {
            attempts.add(VidaaCredentials.dynamic(address, modern = true))
            attempts.add(VidaaCredentials.dynamic(address, modern = false))
        }
        val unique = attempts.distinctBy { it.clientId + "|" + it.username }
        var lastCode = -1
        for (creds in unique) {
            try {
                connectOnce(creds)
                return
            } catch (rejected: RejectedException) {
                lastCode = rejected.code
            }
        }
        val reason = if (lastCode >= 0) {
            "the TV refused the credentials (CONNACK $lastCode)"
        } else {
            "the TV refused the credentials"
        }
        throw StepException(3, "MQTT", reason, "auth")
    }

    private fun connectOnce(creds: VidaaCredentials.Creds) {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, PORT), 6000)
        } catch (e: Exception) {
            try {
                raw.close()
            } catch (_: Exception) {
            }
            throw StepException(1, "TCP", "$host:$PORT did not answer (${e.message})", "tcp")
        }

        val tls: SSLSocket
        try {
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf<TrustManager>(TRUST_ANY), SecureRandom())
            tls = context.socketFactory.createSocket(raw, host, PORT, true) as SSLSocket
            tls.soTimeout = 8000
            tls.startHandshake()
        } catch (e: Exception) {
            try {
                raw.close()
            } catch (_: Exception) {
            }
            throw StepException(2, "TLS", handshakeDetail(e), tlsKind(e.message ?: ""))
        }

        val mqtt = MqttClient(tls)
        val code = try {
            mqtt.connect(creds.clientId, creds.username, creds.password)
        } catch (e: Exception) {
            try {
                tls.close()
            } catch (_: Exception) {
            }
            val detail = e.message ?: e.javaClass.simpleName
            // A firmware that wants the client certificate from Hisense's own app answers the
            // first MQTT write with a TLS alert, so it lands here rather than in the handshake.
            if (isCertificateRequired(detail)) {
                throw StepException(2, "TLS", detail, "cert")
            }
            throw StepException(3, "MQTT", "no reply to CONNECT ($detail)", "mqtt")
        }
        if (code != 0) {
            try {
                tls.close()
            } catch (_: Exception) {
            }
            throw RejectedException(code)
        }

        clientId = creds.clientId
        username = creds.username
        password = creds.password

        try {
            subscribeAll(mqtt, creds.clientId)
        } catch (e: Exception) {
            try {
                tls.close()
            } catch (_: Exception) {
            }
            throw StepException(4, "SUBSCRIBE", e.message ?: "subscribe failed", "subscribe")
        }

        mqtt.onMessage = { topic, payload -> onMessage?.invoke(topic, String(payload, Charsets.UTF_8)) }
        mqtt.onLost = { reason -> onLost?.invoke(reason) }
        client = mqtt
        val thread = Thread { mqtt.loop() }
        thread.isDaemon = true
        thread.start()
    }

    private fun subscribeAll(mqtt: MqttClient, id: String) {
        val base = "/remoteapp/mobile/$id"
        mqtt.subscribe("$base/ui_service/data/authentication")
        mqtt.subscribe("$base/ui_service/data/authenticationcode")
        mqtt.subscribe("$base/platform_service/data/tokenissuance")
        mqtt.subscribe("$base/ui_service/data/state")
        mqtt.subscribe("/remoteapp/mobile/broadcast/ui_service/state")
        mqtt.subscribe("/remoteapp/mobile/broadcast/ui_service/volume")
        mqtt.subscribe("/remoteapp/mobile/broadcast/platform_service/actions/volumechange")
    }

    fun requestState() {
        val id = clientId ?: return
        publish("/remoteapp/tv/ui_service/$id/actions/gettvstate", "")
    }

    fun sendKey(key: String) {
        val id = clientId ?: throw StepException(5, "COMMAND", "not connected")
        publish("/remoteapp/tv/remote_service/$id/actions/sendkey", key)
    }

    fun setVolume(level: Int) {
        val id = clientId ?: throw StepException(5, "COMMAND", "not connected")
        publish("/remoteapp/tv/platform_service/$id/actions/changevolume", level.coerceIn(0, 100).toString())
    }

    fun requestVolume() {
        val id = clientId ?: return
        publish("/remoteapp/tv/platform_service/$id/actions/getvolume", "")
    }

    fun setSource(sourceId: String) {
        val id = clientId ?: throw StepException(5, "COMMAND", "not connected")
        publish("/remoteapp/tv/ui_service/$id/actions/changesource", "{\"sourceid\":\"$sourceId\"}")
    }

    fun startPairing() {
        val id = clientId ?: throw StepException(5, "PAIR", "not connected")
        publish(
            "/remoteapp/tv/ui_service/$id/actions/vidaa_app_connect",
            "{\"app_version\":2,\"connect_result\":0,\"device_type\":\"Mobile App\"}"
        )
    }

    /** After the PIN is accepted the TV hands out the token that becomes the password. */
    fun requestToken() {
        val id = clientId ?: throw StepException(5, "PAIR", "not connected")
        publish("/remoteapp/tv/platform_service/$id/data/gettoken", "{\"refreshtoken\":\"\"}")
        publish("/remoteapp/tv/ui_service/$id/actions/authenticationcodeclose", "")
    }

    fun sendPin(pin: String) {
        val id = clientId ?: throw StepException(5, "PAIR", "not connected")
        val number = pin.trim().toIntOrNull() ?: throw StepException(5, "PAIR", "PIN must be digits")
        publish("/remoteapp/tv/ui_service/$id/actions/authenticationcode", "{\"authNum\":$number}")
    }

    /** Called with the token the TV issues after a PIN is accepted; it becomes the password. */
    fun acceptToken(payload: String): Boolean {
        return try {
            val token = JSONObject(payload).optString("accesstoken", "")
            if (token.isBlank()) false else {
                password = token
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun close() {
        client?.close()
        client = null
    }

    private fun publish(topic: String, payload: String) {
        val mqtt = client ?: throw StepException(5, "COMMAND", "not connected")
        mqtt.publish(topic, payload)
    }

    private fun isCertificateRequired(text: String): Boolean {
        val upper = text.uppercase()
        return upper.contains("CERTIFICATE_REQUIRED") ||
            upper.contains("CERTIFICATEREQUIRED") ||
            upper.contains("TLSV1_ALERT_CERTIFICATE")
    }

    private fun tlsKind(text: String): String =
        if (isCertificateRequired(text)) "cert" else "tls"

    private fun handshakeDetail(e: Exception): String {
        val text = e.message ?: e.javaClass.simpleName
        return "$text. If this TV's firmware wants the client certificate from Hisense's own " +
            "app, this app cannot connect to it, and it will say so here rather than pretend."
    }

    private val TRUST_ANY = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
