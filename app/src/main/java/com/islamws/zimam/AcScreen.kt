package com.islamws.zimam

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.islamws.zimam.net.AcState
import com.islamws.zimam.net.HaierAc
import com.islamws.zimam.net.HaierException
import com.islamws.zimam.net.HaierProtocol
import java.util.concurrent.Executors

class AcScreen(private val activity: MainActivity, private val store: Store) : Screen {

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var ac: HaierAc? = null

    private lateinit var status: TextView
    private lateinit var copyKey: TextView
    private var diagnostic: String = ""
    private lateinit var temperature: TextView
    private lateinit var room: TextView
    private lateinit var powerKey: TextView
    private lateinit var swingKey: TextView
    private val modeKeys = LinkedHashMap<Int, TextView>()
    private val fanKeys = LinkedHashMap<Int, TextView>()

    override val view: View = build()

    fun start() = load()

    override fun close() {
        ac = null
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

        val title = Ui.label(activity, activity.getString(R.string.ac), 20f, Ui.text(activity))
        title.setPadding(Ui.dp(activity, 12), 0, 0, 0)
        head.addView(title)

        val stretch = View(activity)
        stretch.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        head.addView(stretch)

        powerKey = Ui.key(activity, activity.getString(R.string.on), 14f, Ui.surface(activity), Ui.text(activity), 12)
        powerKey.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 84), Ui.dp(activity, 44))
        powerKey.setOnClickListener {
            val state = lastState
            if (state != null) act(power = !state.power) else act(power = true)
        }
        head.addView(powerKey)
        column.addView(head)

        status = Ui.label(activity, activity.getString(R.string.connecting), 12f, Ui.dim(activity))
        status.setPadding(0, Ui.dp(activity, 10), 0, 0)
        status.isClickable = true
        status.setOnClickListener { load() }
        column.addView(status)

        copyKey = Ui.key(activity, activity.getString(R.string.copy_details), 12f, Ui.surface(activity), Ui.dim(activity), 10)
        copyKey.layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 130), Ui.dp(activity, 36)).apply {
            topMargin = Ui.dp(activity, 8)
        }
        copyKey.visibility = View.GONE
        copyKey.setOnClickListener { Ui.copy(activity, "Zimam", diagnostic) }
        column.addView(copyKey)

        column.addView(Ui.spacer(activity, 18))

        temperature = Ui.label(activity, "—", 64f, Ui.text(activity))
        temperature.gravity = Gravity.CENTER
        column.addView(temperature)

        room = Ui.label(activity, "", 13f, Ui.dim(activity))
        room.gravity = Gravity.CENTER
        column.addView(room)

        column.addView(Ui.spacer(activity, 12))

        val step = Ui.row(activity)
        val minus = Ui.key(activity, "−", 26f, Ui.surface(activity), Ui.text(activity), 16)
        minus.layoutParams = Ui.wide(activity, minus, 60)
        minus.setOnClickListener {
            val state = lastState ?: return@setOnClickListener
            act(target = (state.target - 1).coerceAtLeast(16))
        }
        step.addView(minus)
        val plus = Ui.key(activity, "+", 26f, Ui.surface(activity), Ui.text(activity), 16)
        plus.layoutParams = Ui.wide(activity, plus, 60)
        plus.setOnClickListener {
            val state = lastState ?: return@setOnClickListener
            act(target = (state.target + 1).coerceAtMost(30))
        }
        step.addView(plus)
        column.addView(step)

        column.addView(Ui.spacer(activity, 14))
        column.addView(Ui.label(activity, activity.getString(R.string.mode), 12f, Ui.dim(activity)))
        column.addView(Ui.spacer(activity, 6))
        val modes = Ui.row(activity)
        addChip(modes, modeKeys, HaierProtocol.MODE_COOL, activity.getString(R.string.m_cool))
        addChip(modes, modeKeys, HaierProtocol.MODE_HEAT, activity.getString(R.string.m_heat))
        addChip(modes, modeKeys, HaierProtocol.MODE_FAN, activity.getString(R.string.m_fan))
        addChip(modes, modeKeys, HaierProtocol.MODE_DRY, activity.getString(R.string.m_dry))
        addChip(modes, modeKeys, HaierProtocol.MODE_AUTO, activity.getString(R.string.m_auto))
        column.addView(modes)

        column.addView(Ui.spacer(activity, 12))
        column.addView(Ui.label(activity, activity.getString(R.string.fan), 12f, Ui.dim(activity)))
        column.addView(Ui.spacer(activity, 6))
        val fans = Ui.row(activity)
        addChip(fans, fanKeys, HaierProtocol.FAN_HIGH, activity.getString(R.string.f_high))
        addChip(fans, fanKeys, HaierProtocol.FAN_MID, activity.getString(R.string.f_mid))
        addChip(fans, fanKeys, HaierProtocol.FAN_LOW, activity.getString(R.string.f_low))
        addChip(fans, fanKeys, HaierProtocol.FAN_AUTO, activity.getString(R.string.f_auto))
        column.addView(fans)

        column.addView(Ui.spacer(activity, 12))
        swingKey = Ui.key(activity, activity.getString(R.string.swing), 14f, Ui.surface(activity), Ui.text(activity), 14)
        swingKey.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 50)
        )
        swingKey.setOnClickListener {
            val state = lastState ?: return@setOnClickListener
            act(swing = !state.swing)
        }
        column.addView(swingKey)

        val scroll = ScrollView(activity)
        scroll.addView(column)
        return scroll
    }

    private fun addChip(row: LinearLayout, bucket: MutableMap<Int, TextView>, value: Int, label: String) {
        val chip = Ui.key(activity, label, 13f, Ui.surface(activity), Ui.dim(activity), 12)
        chip.layoutParams = Ui.wide(activity, chip, 44)
        chip.setOnClickListener { act(mode = if (bucket === modeKeys) value else null, fan = if (bucket === fanKeys) value else null) }
        bucket[value] = chip
        row.addView(chip)
    }

    // ------------------------------------------------------------ behaviour

    private var lastState: AcState? = null

    private fun load() {
        val host = store.acHost ?: return
        val mac = store.acMac ?: return
        setStatus(activity.getString(R.string.connecting), false)
        worker.execute {
            try {
                val client = HaierAc(host, mac)
                val state = client.read()
                ac = client
                ui.post {
                    render(state)
                    setStatus(activity.getString(R.string.connected), false)
                }
            } catch (e: Exception) {
                ui.post { fail(explain(e)) }
            }
        }
    }

    private fun act(
        power: Boolean? = null,
        mode: Int? = null,
        fan: Int? = null,
        target: Int? = null,
        swing: Boolean? = null
    ) {
        val client = ac
        if (client == null) {
            load()
            return
        }
        worker.execute {
            try {
                val result = client.apply(power, mode, fan, target, swing)
                ui.post {
                    render(result.state)
                    if (result.confirmed) {
                        setStatus(activity.getString(R.string.connected), false)
                    } else {
                        fail("command sent, but the unit did not report back")
                    }
                }
            } catch (e: Exception) {
                ui.post { fail(explain(e)) }
            }
        }
    }

    private fun render(state: AcState) {
        lastState = state
        temperature.text = state.target.toString() + "°"
        room.text = activity.getString(R.string.ac_now) + " " + state.current + "°"
        powerKey.text = if (state.power) activity.getString(R.string.off) else activity.getString(R.string.on)
        powerKey.setTextColor(if (state.power) Ui.accent(activity) else Ui.dim(activity))
        for ((value, chip) in modeKeys) paint(chip, value == state.mode)
        for ((value, chip) in fanKeys) paint(chip, value == state.fan)
        swingKey.setTextColor(if (state.swing) Ui.accent(activity) else Ui.dim(activity))
    }

    private fun paint(chip: TextView, selected: Boolean) {
        chip.background = Ui.round(activity, if (selected) Ui.accent(activity) else Ui.surface(activity), 12)
        chip.setTextColor(if (selected) Ui.bg(activity) else Ui.dim(activity))
    }

    private fun explain(error: Exception): String {
        val host = store.acHost ?: "?"
        val message = error.message ?: "no answer"
        val encrypted = " If this unit's Wi-Fi module speaks the newer encrypted protocol " +
            "(port 12334, key taken once from a Haier account), this build cannot control it."
        return if (message.startsWith("no status frame")) message + encrypted else message
    }

    private fun setStatus(message: String, isError: Boolean) {
        status.text = message
        status.setTextColor(if (isError) Ui.bad(activity) else Ui.dim(activity))
        copyKey.visibility = if (isError) View.VISIBLE else View.GONE
    }

    /** A plain sentence, with the raw text kept behind the copy button. */
    private fun fail(raw: String) {
        setStatus(activity.getString(R.string.err_ac) + "\n" + raw, true)
        diagnostic = buildString {
            appendLine("Zimam " + BuildConfig.VERSION_NAME)
            appendLine("ac host=" + (store.acHost ?: "-") + " mac=" + (store.acMac ?: "-"))
            appendLine(raw)
            append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date()))
        }
    }
}
