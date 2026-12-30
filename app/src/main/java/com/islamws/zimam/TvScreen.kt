package com.islamws.zimam

import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.islamws.zimam.net.StepException
import com.islamws.zimam.net.VidaaTv
import com.islamws.zimam.net.Wol
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class TvScreen(private val activity: MainActivity, private val store: Store) : Screen {

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var tv: VidaaTv? = null

    private lateinit var status: TextView
    private lateinit var copyKey: TextView
    private lateinit var blockNote: TextView
    private val keys = ArrayList<View>()
    private lateinit var pairBox: LinearLayout
    private lateinit var pinField: EditText
    private var diagnostic: String = ""

    override val view: View = build()

    fun start() = connect()

    override fun close() {
        try {
            tv?.close()
        } catch (_: Exception) {
        }
        tv = null
        worker.shutdownNow()
    }

    // --------------------------------------------------------------- layout

    private fun build(): View {
        val column = Ui.column(activity, 18)
        column.setBackgroundColor(Ui.bg(activity))

        val head = Ui.row(activity)
        val back = Ui.key(activity, "‹", 22f, Ui.surface(activity), Ui.text(activity), 12)
        back.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44))
        back.setOnClickListener { activity.showHome() }
        head.addView(back)

        val title = Ui.label(activity, activity.getString(R.string.tv), 20f, Ui.text(activity))
        title.setPadding(Ui.dp(activity, 12), 0, 0, 0)
        head.addView(title)

        val stretch = View(activity)
        stretch.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        head.addView(stretch)

        val power = Ui.key(activity, "⏻", 20f, Ui.surface(activity), Ui.text(activity), 12)
        power.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44))
        power.setOnClickListener { send("KEY_POWER") }
        head.addView(power)
        column.addView(head)

        status = Ui.label(activity, activity.getString(R.string.connecting), 12f, Ui.dim(activity))
        status.setPadding(0, Ui.dp(activity, 10), 0, 0)
        status.isClickable = true
        status.setOnClickListener { connect() }
        column.addView(status)

        copyKey = Ui.key(activity, activity.getString(R.string.copy_details), 12f, Ui.surface(activity), Ui.dim(activity), 10)
        copyKey.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 130), Ui.dp(activity, 36)).apply {
            topMargin = Ui.dp(activity, 8)
        }
        copyKey.visibility = View.GONE
        copyKey.setOnClickListener { Ui.copy(activity, "Zimam", diagnostic) }
        column.addView(copyKey)

        blockNote = Ui.label(activity, activity.getString(R.string.keys_blocked), 12f, Ui.dim(activity))
        blockNote.setPadding(0, Ui.dp(activity, 10), 0, 0)
        blockNote.visibility = View.GONE
        column.addView(blockNote)

        column.addView(Ui.spacer(activity, 14))

        column.addView(padRow(null, "▲" to "KEY_UP", null))
        column.addView(padRow("◀" to "KEY_LEFT", "OK" to "KEY_OK", "▶" to "KEY_RIGHT"))
        column.addView(padRow(null, "▼" to "KEY_DOWN", null))

        column.addView(Ui.spacer(activity, 8))

        val nav = Ui.row(activity)
        nav.addView(wideKey(activity.getString(R.string.back), "KEY_RETURNS"))
        nav.addView(wideKey(activity.getString(R.string.home), "KEY_HOME"))
        nav.addView(wideKey(activity.getString(R.string.menu), "KEY_MENU"))
        column.addView(nav)

        column.addView(Ui.spacer(activity, 6))

        val sound = Ui.row(activity)
        sound.addView(wideKey("−", "KEY_VOLUMEDOWN"))
        sound.addView(wideKey(activity.getString(R.string.mute), "KEY_MUTE"))
        sound.addView(wideKey("+", "KEY_VOLUMEUP"))
        column.addView(sound)

        column.addView(Ui.spacer(activity, 6))

        val inputs = Ui.row(activity)
        inputs.addView(wideKey("HDMI 1", null, 3))
        inputs.addView(wideKey("HDMI 2", null, 4))
        inputs.addView(wideKey("HDMI 3", null, 5))
        inputs.addView(wideKey(activity.getString(R.string.tv), null, 0))
        column.addView(inputs)

        pairBox = Ui.column(activity, 14)
        pairBox.background = Ui.round(activity, Ui.surface(activity), 16)
        val boxParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        boxParams.topMargin = Ui.dp(activity, 14)
        pairBox.layoutParams = boxParams
        pairBox.addView(Ui.label(activity, activity.getString(R.string.pair_title), 13f, Ui.dim(activity)))
        val pairRow = Ui.row(activity)
        pinField = EditText(activity)
        pinField.inputType = InputType.TYPE_CLASS_NUMBER
        pinField.textSize = 18f
        pinField.gravity = Gravity.CENTER
        pinField.setTextColor(Ui.text(activity))
        pinField.setHintTextColor(Ui.dim(activity))
        pinField.setSingleLine(true)
        pinField.background = Ui.round(activity, Ui.bg(activity), 12)
        pinField.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(activity, 48), 1f)
        pairRow.addView(pinField)
        val confirm = Ui.key(activity, activity.getString(R.string.pair_send), 15f, Ui.accent(activity), Ui.bg(activity), 12)
        confirm.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 96), Ui.dp(activity, 48)).apply {
            leftMargin = Ui.dp(activity, 8)
        }
        confirm.setOnClickListener { submitPin() }
        pairRow.addView(confirm)
        pairBox.addView(pairRow)

        val again = Ui.key(activity, activity.getString(R.string.pair_again), 13f, Ui.bg(activity), Ui.dim(activity), 12)
        again.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44)
        ).apply { topMargin = Ui.dp(activity, 8) }
        again.setOnClickListener { requestPin() }
        pairBox.addView(again)
        pairBox.visibility = View.GONE
        column.addView(pairBox)

        val scroll = ScrollView(activity)
        scroll.addView(column)
        setKeys(false, activity.getString(R.string.keys_blocked))
        return scroll
    }

    private fun padRow(
        left: Pair<String, String>?,
        middle: Pair<String, String>?,
        right: Pair<String, String>?
    ): LinearLayout {
        val row = Ui.row(activity)
        row.addView(padCell(left?.first, left?.second))
        row.addView(padCell(middle?.first, middle?.second))
        row.addView(padCell(right?.first, right?.second))
        return row
    }

    private fun padCell(text: String?, key: String?): View {
        val params = LinearLayout.LayoutParams(0, Ui.dp(activity, 66), 1f)
        val gap = Ui.dp(activity, 4)
        params.setMargins(gap, gap, gap, gap)
        if (text == null || key == null) {
            val empty = View(activity)
            empty.layoutParams = params
            return empty
        }
        val cell = Ui.key(activity, text, 18f, Ui.surface(activity), Ui.text(activity), 16)
        cell.layoutParams = params
        cell.setOnClickListener { send(key) }
        keys.add(cell)
        return cell
    }

    private fun wideKey(label: String, key: String?, sourceId: Int? = null): TextView {
        val cell = Ui.key(activity, label, 14f, Ui.surface(activity), Ui.text(activity), 14)
        cell.layoutParams = Ui.wide(activity, cell, 50)
        cell.setOnClickListener {
            if (sourceId != null) setSource(sourceId.toString()) else if (key != null) send(key)
        }
        keys.add(cell)
        return cell
    }

    // ------------------------------------------------------------ behaviour

    private fun connect() {
        val host = store.tvHost ?: return
        setStatus(activity.getString(R.string.connecting), false)
        worker.execute {
            val client = VidaaTv(host, store.tvMac, store.tvClientId, store.tvUser, store.tvPass)
            client.onMessage = { topic, payload -> handleMessage(topic, payload) }
            client.onLost = { reason ->
                ui.post { fail(reason, 0, "", "lost") }
            }
            try {
                client.open()
                tv = client
                store.tvClientId = client.clientId
                store.tvUser = client.username
                store.tvPass = client.password
                ui.post {
                    setStatus(activity.getString(R.string.connected), false)
                    setKeys(true, "")
                    if (!store.tvPaired) showPairing() else client.requestVolume()
                }
            } catch (e: StepException) {
                ui.post { fail(e.message ?: "", e.step, e.label, e.kind) }
            } catch (e: Exception) {
                ui.post { fail(e.message ?: e.javaClass.simpleName, 0, "", "other") }
            }
        }
    }

    private fun send(key: String) {
        val client = tv
        if (client == null) {
            if (key == "KEY_POWER") wake() else fail("not connected", 5, "COMMAND", "command")
            return
        }
        worker.execute {
            try {
                client.sendKey(key)
            } catch (e: Exception) {
                ui.post { fail(e.message ?: "", 5, "COMMAND", "command") }
            }
        }
    }

    private fun setSource(id: String) {
        val client = tv ?: return
        worker.execute {
            try {
                client.setSource(id)
            } catch (e: Exception) {
                ui.post { fail(e.message ?: "", 5, "COMMAND", "command") }
            }
        }
    }

    private fun wake() {
        val mac = store.tvMac
        if (mac.isNullOrBlank()) {
            fail("no MAC saved for Wake-on-LAN", 0, "", "other")
            return
        }
        worker.execute {
            try {
                Wol.wake(mac)
                ui.post { setStatus("wake-on-LAN sent — give it a few seconds, then tap here to reconnect", false) }
            } catch (e: Exception) {
                ui.post { fail(e.message ?: "", 0, "", "other") }
            }
        }
    }

    private fun showPairing() {
        pairBox.visibility = View.VISIBLE
        setStatus(activity.getString(R.string.pair_title), false)
        requestPin()
    }

    private fun requestPin() {
        val client = tv ?: return
        worker.execute {
            try {
                client.startPairing()
            } catch (e: Exception) {
                ui.post { fail(e.message ?: "", 5, "PAIR", "pair") }
            }
        }
    }

    private fun submitPin() {
        val client = tv ?: return
        val pin = pinField.text.toString().trim()
        if (pin.isEmpty()) {
            setStatus(activity.getString(R.string.pair_title), true)
            return
        }
        setStatus("checking the PIN…", false)
        worker.execute {
            try {
                client.sendPin(pin)
            } catch (e: StepException) {
                ui.post { fail(e.message ?: "", e.step, e.label, e.kind) }
            } catch (e: Exception) {
                ui.post { fail(e.message ?: "", 5, "PAIR", "pair") }
            }
        }
    }

    private fun handleMessage(topic: String, payload: String) {
        val client = tv ?: return
        if (topic.contains("tokenissuance")) {
            if (client.acceptToken(payload)) {
                store.tvPass = client.password
                store.tvClientId = client.clientId
                store.tvUser = client.username
                store.tvPaired = true
                ui.post {
                    pairBox.visibility = View.GONE
                    setStatus(activity.getString(R.string.pair_ok), false)
                }
            }
            return
        }
        if (topic.contains("authentication")) {
            val accepted = try {
                JSONObject(payload).optInt("result", 0) == 1
            } catch (_: Exception) {
                false
            }
            if (accepted) {
                store.tvPaired = true
                ui.post {
                    pairBox.visibility = View.GONE
                    setStatus(activity.getString(R.string.pair_ok), false)
                }
                worker.execute {
                    try {
                        client.requestToken()
                    } catch (_: Exception) {
                    }
                }
            }
            return
        }
        if (topic.contains("state") && !store.tvPaired && payload.contains("authentication")) {
            ui.post { showPairing() }
        }
    }

    // ------------------------------------------------------------- failures

    /**
     * One plain sentence the user can act on, the step it failed at underneath, and the raw
     * text kept behind the copy button for when the details are needed.
     */
    private fun fail(raw: String, step: Int, label: String, kind: String) {
        val message = when (kind) {
            "cert" -> activity.getString(R.string.err_cert)
            "tls" -> activity.getString(R.string.err_tls)
            "tcp" -> activity.getString(R.string.err_tcp)
            "auth" -> activity.getString(R.string.err_auth)
            "mqtt" -> activity.getString(R.string.err_mqtt)
            "subscribe" -> activity.getString(R.string.err_sub)
            "command" -> activity.getString(R.string.err_command)
            "pair" -> activity.getString(R.string.err_pair)
            "lost" -> activity.getString(R.string.err_lost)
            else -> activity.getString(R.string.err_other)
        }
        val line = if (step > 0) activity.getString(R.string.step_line, step, label) else label
        setStatus(if (line.isBlank()) message else message + "\n" + line, true)
        val note = when (kind) {
            "cert" -> activity.getString(R.string.keys_blocked_cert) + "\n" + activity.getString(R.string.keys_blocked_wol)
            else -> activity.getString(R.string.keys_blocked)
        }
        setKeys(false, note)
        diagnostic = buildString {
            appendLine("Zimam " + BuildConfig.VERSION_NAME)
            appendLine("step $step $label kind=$kind")
            appendLine("host=" + (store.tvHost ?: "-") + " mac=" + (store.tvMac ?: "-") +
                " client=" + (store.tvClientId ?: "-"))
            appendLine(raw)
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        }
    }

    /** Keys that cannot work look like they cannot work, and say why, instead of doing nothing. */
    private fun setKeys(enabled: Boolean, note: String) {
        for (key in keys) {
            key.isEnabled = enabled
            key.isClickable = enabled
            key.alpha = if (enabled) 1f else 0.32f
        }
        blockNote.text = note
        blockNote.visibility = if (enabled || note.isBlank()) View.GONE else View.VISIBLE
    }

    private fun setStatus(message: String, isError: Boolean) {
        status.text = message
        status.setTextColor(if (isError) Ui.bad(activity) else Ui.dim(activity))
        copyKey.visibility = if (isError) View.VISIBLE else View.GONE
    }
}
