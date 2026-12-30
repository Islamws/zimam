package com.islamws.zimam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

object Ui {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun bg(context: Context): Int = context.getColor(R.color.bg)
    fun surface(context: Context): Int = context.getColor(R.color.surface)
    fun accent(context: Context): Int = context.getColor(R.color.accent)
    fun text(context: Context): Int = context.getColor(R.color.text)
    fun dim(context: Context): Int = context.getColor(R.color.dim)
    fun bad(context: Context): Int = context.getColor(R.color.bad)

    fun round(context: Context, color: Int, radiusDp: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(color)
        }

    fun label(context: Context, text: String, size: Float = 15f, color: Int? = null): TextView =
        TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(color ?: Ui.text(context))
            includeFontPadding = false
        }

    fun column(context: Context, paddingDp: Int = 0): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            if (paddingDp > 0) setPadding(dp(context, paddingDp), dp(context, paddingDp), dp(context, paddingDp), dp(context, paddingDp))
        }

    fun row(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    /** A rounded, clickable key. Callers set its layout params. */
    fun key(
        context: Context,
        text: String,
        size: Float = 16f,
        fill: Int? = null,
        ink: Int? = null,
        radiusDp: Int = 14
    ): TextView =
        label(context, text, size, ink ?: text(context)).apply {
            gravity = Gravity.CENTER
            background = round(context, fill ?: surface(context), radiusDp)
            isClickable = true
            isFocusable = true
        }

    fun square(context: Context, view: View, sizeDp: Int, weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)).apply {
            this.weight = weight
            if (weight > 0f) {
                width = 0
                height = dp(context, sizeDp)
            }
            val gap = dp(context, 4)
            setMargins(gap, gap, gap, gap)
        }

    fun wide(context: Context, view: View, heightDp: Int, weight: Float = 1f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, dp(context, heightDp), weight).apply {
            val gap = dp(context, 4)
            setMargins(gap, gap, gap, gap)
        }

    fun copy(context: Context, label: String, text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    fun spacer(context: Context, heightDp: Int): View =
        View(context).apply { layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp)) }
}
