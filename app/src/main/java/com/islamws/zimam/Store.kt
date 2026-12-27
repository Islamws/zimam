package com.islamws.zimam

import android.content.Context

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("zimam", Context.MODE_PRIVATE)

    var tvHost: String?
        get() = prefs.getString("tv_host", null)
        set(value) = prefs.edit().putString("tv_host", value).apply()

    var tvName: String?
        get() = prefs.getString("tv_name", null)
        set(value) = prefs.edit().putString("tv_name", value).apply()

    var tvMac: String?
        get() = prefs.getString("tv_mac", null)
        set(value) = prefs.edit().putString("tv_mac", value).apply()

    var tvClientId: String?
        get() = prefs.getString("tv_client", null)
        set(value) = prefs.edit().putString("tv_client", value).apply()

    var tvUser: String?
        get() = prefs.getString("tv_user", null)
        set(value) = prefs.edit().putString("tv_user", value).apply()

    var tvPass: String?
        get() = prefs.getString("tv_pass", null)
        set(value) = prefs.edit().putString("tv_pass", value).apply()

    var tvPaired: Boolean
        get() = prefs.getBoolean("tv_paired", false)
        set(value) = prefs.edit().putBoolean("tv_paired", value).apply()

    var acHost: String?
        get() = prefs.getString("ac_host", null)
        set(value) = prefs.edit().putString("ac_host", value).apply()

    var acMac: String?
        get() = prefs.getString("ac_mac", null)
        set(value) = prefs.edit().putString("ac_mac", value).apply()

    fun forgetTv() {
        prefs.edit()
            .remove("tv_host").remove("tv_name").remove("tv_mac")
            .remove("tv_client").remove("tv_user").remove("tv_pass").remove("tv_paired")
            .apply()
    }

    fun forgetAc() {
        prefs.edit().remove("ac_host").remove("ac_mac").apply()
    }
}
