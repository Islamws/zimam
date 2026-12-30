package com.islamws.zimam

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.islamws.zimam.net.LanScan
import com.islamws.zimam.net.VidaaDiscovery
import java.util.Locale
import java.util.concurrent.Executors

interface Screen {
    val view: View
    fun close()
}

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var content: FrameLayout
    private var active: Screen? = null

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        useArabic()
        store = Store(this)
        content = FrameLayout(this)
        content.setBackgroundColor(Ui.bg(this))
        setContentView(content)
        showHome()
    }

    /**
     * The app is Arabic whatever the phone is set to: he reads Arabic, and a phone in English
     * used to switch the whole interface, including the failure text, into English.
     */
    private fun useArabic() {
        val locale = Locale.forLanguageTag("ar")
        Locale.setDefault(locale)
        val config = Configuration(resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
    }

    override fun onBackPressed() {
        val screen = active
        if (screen != null) {
            closeActive()
            showHome()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        closeActive()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun closeActive() {
        try {
            active?.close()
        } catch (_: Exception) {
        }
        active = null
    }

    private fun show(view: View) {
        content.removeAllViews()
        content.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    // ---------------------------------------------------------------- home

    fun showHome() {
        closeActive()
        val column = Ui.column(this, 20)
        column.setBackgroundColor(Ui.bg(this))

        val title = Ui.label(this, getString(R.string.app_name), 28f, Ui.accent(this))
        column.addView(title)
        column.addView(Ui.label(this, getString(R.string.home_hint), 13f, Ui.dim(this)))

        column.addView(Ui.spacer(this, 18))
        column.addView(
            card(
                getString(R.string.tv),
                store.tvHost?.let { host -> (store.tvName ?: getString(R.string.tv_sub)) + " · " + host }
                    ?: getString(R.string.not_set),
                getString(R.string.tv_sub),
                onClick = { if (store.tvHost != null) openTv() else openSearch() },
                onLong = { confirmForget(true) }
            )
        )
        column.addView(
            card(
                getString(R.string.ac),
                store.acHost ?: getString(R.string.not_set),
                getString(R.string.ac_sub),
                onClick = { if (store.acHost != null) openAc() else openSearch() },
                onLong = { confirmForget(false) }
            )
        )

        column.addView(Ui.spacer(this, 12))
        val search = Ui.key(this, getString(R.string.search), 16f, Ui.accent(this), Ui.bg(this), 16)
        search.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)
        )
        search.setOnClickListener { openSearch() }
        column.addView(search)

        val scroll = ScrollView(this)
        scroll.addView(column)
        show(scroll)
    }

    private fun card(
        title: String,
        subtitle: String,
        note: String,
        onClick: () -> Unit,
        onLong: () -> Unit
    ): LinearLayout {
        val box = Ui.column(this, 16)
        box.background = Ui.round(this, Ui.surface(this), 18)
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = Ui.dp(this, 10)
        box.layoutParams = params

        val head = Ui.row(this)
        head.addView(Ui.label(this, title, 19f, Ui.text(this)))
        val gap = View(this)
        gap.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        head.addView(gap)
        head.addView(Ui.label(this, note, 12f, Ui.dim(this)))
        box.addView(head)

        box.addView(Ui.spacer(this, 6))
        box.addView(Ui.label(this, subtitle, 13f, Ui.dim(this)))
        box.isClickable = true
        box.setOnClickListener { onClick() }
        box.setOnLongClickListener {
            onLong()
            true
        }
        return box
    }

    private fun confirmForget(tv: Boolean) {
        if (tv && store.tvHost == null) return
        if (!tv && store.acHost == null) return
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.forget_q))
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.delete)) { _, _ ->
                if (tv) store.forgetTv() else store.forgetAc()
                showHome()
            }
            .show()
    }

    // -------------------------------------------------------------- search

    private var searchStatus: TextView? = null
    private var results: LinearLayout? = null

    fun openSearch() {
        closeActive()
        val column = Ui.column(this, 20)
        column.setBackgroundColor(Ui.bg(this))

        val head = Ui.row(this)
        val back = Ui.key(this, "‹", 22f, Ui.surface(this), Ui.text(this), 12)
        back.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44))
        back.setOnClickListener { showHome() }
        head.addView(back)
        val title = Ui.label(this, getString(R.string.search), 20f, Ui.text(this))
        title.setPadding(Ui.dp(this, 10), 0, 0, 0)
        head.addView(title)
        column.addView(head)

        column.addView(Ui.spacer(this, 12))
        val status = Ui.label(this, getString(R.string.searching), 13f, Ui.dim(this))
        searchStatus = status
        column.addView(status)

        column.addView(Ui.spacer(this, 10))
        val list = Ui.column(this)
        results = list
        column.addView(list)

        column.addView(Ui.spacer(this, 16))
        val manual = Ui.row(this)
        val field = EditText(this)
        field.hint = getString(R.string.manual_ip)
        field.inputType = InputType.TYPE_CLASS_TEXT
        field.setTextColor(Ui.text(this))
        field.setHintTextColor(Ui.dim(this))
        field.textSize = 15f
        field.setSingleLine(true)
        field.background = Ui.round(this, Ui.surface(this), 14)
        field.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        field.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        manual.addView(field)

        val add = Ui.key(this, getString(R.string.add), 15f, Ui.surface(this), Ui.text(this), 14)
        add.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 46)).apply {
            leftMargin = Ui.dp(this@MainActivity, 8)
        }
        add.setOnClickListener {
            val ip = field.text.toString().trim()
            if (ip.isNotEmpty()) addByIp(ip)
        }
        manual.addView(add)
        column.addView(manual)

        val scroll = ScrollView(this)
        scroll.addView(column)
        show(scroll)
        startSearch()
    }

    private fun startSearch() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("zimam")
        lock?.setReferenceCounted(false)
        try {
            lock?.acquire()
        } catch (_: Exception) {
        }
        worker.execute {
            val tvs = try {
                VidaaDiscovery.search()
            } catch (e: Exception) {
                emptyList()
            }
            val acs = try {
                LanScan.scanAc(null)
            } catch (e: Exception) {
                emptyList()
            }
            try {
                lock?.release()
            } catch (_: Exception) {
            }
            ui.post {
                val list = results ?: return@post
                list.removeAllViews()
                searchStatus?.text = getString(R.string.home_hint)
                for (tv in tvs) {
                    list.addView(
                        resultRow(
                            getString(R.string.tv),
                            (tv.name.ifBlank { getString(R.string.tv_sub) }) + " · " + tv.ip
                        ) {
                            store.tvHost = tv.ip
                            store.tvName = tv.name.ifBlank { null }
                            store.tvMac = tv.mac
                            store.tvClientId = null
                            store.tvUser = null
                            store.tvPass = null
                            store.tvPaired = false
                            openTv()
                        }
                    )
                }
                for (ac in acs) {
                    list.addView(
                        resultRow(getString(R.string.ac), ac.first + " · " + ac.second) {
                            store.acHost = ac.first
                            store.acMac = ac.second
                            openAc()
                        }
                    )
                }
                if (tvs.isEmpty() && acs.isEmpty()) {
                    list.addView(Ui.label(this@MainActivity, getString(R.string.search_none), 13f, Ui.bad(this@MainActivity)))
                }
            }
        }
    }

    private fun addByIp(ip: String) {
        searchStatus?.text = getString(R.string.connecting)
        worker.execute {
            val tv = try {
                VidaaDiscovery.describe(ip)
            } catch (e: Exception) {
                null
            }
            val acMac = if (tv == null) try {
                LanScan.probeAc(ip)
            } catch (e: Exception) {
                null
            } else null
            ui.post {
                when {
                    tv != null -> {
                        store.tvHost = tv.ip
                        store.tvName = tv.name.ifBlank { null }
                        store.tvMac = tv.mac
                        store.tvClientId = null
                        store.tvUser = null
                        store.tvPass = null
                        store.tvPaired = false
                        openTv()
                    }
                    acMac != null -> {
                        store.acHost = ip
                        store.acMac = acMac
                        openAc()
                    }
                    else -> searchStatus?.text = getString(R.string.search_none)
                }
            }
        }
    }

    private fun resultRow(title: String, subtitle: String, onClick: () -> Unit): LinearLayout {
        val box = Ui.column(this, 14)
        box.background = Ui.round(this, Ui.surface(this), 16)
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = Ui.dp(this, 8)
        box.layoutParams = params
        box.addView(Ui.label(this, title, 16f, Ui.text(this)))
        box.addView(Ui.spacer(this, 4))
        box.addView(Ui.label(this, subtitle, 12f, Ui.dim(this)))
        box.isClickable = true
        box.setOnClickListener { onClick() }
        return box
    }

    // ------------------------------------------------------------- screens

    fun openTv() {
        closeActive()
        val screen = TvScreen(this, store)
        active = screen
        show(screen.view)
        screen.start()
    }

    fun openAc() {
        closeActive()
        val screen = AcScreen(this, store)
        active = screen
        show(screen.view)
        screen.start()
    }
}
