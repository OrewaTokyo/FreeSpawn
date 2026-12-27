package com.orewatokyo.freespawn.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*

val BG = 0xFF14122B.toInt()
val CARD = 0xFF221F45.toInt()
val ACCENT = 0xFFFFC93C.toInt()
val TEXT = 0xFFF4F2FF.toInt()
val MUTED = 0xFFA9A4CC.toInt()
val URGENT = 0xFFFF6B6B.toInt()

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
fun Context.label(s: String, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
    text = s; textSize = size; setTextColor(color)
    if (bold) typeface = Typeface.DEFAULT_BOLD
    setPadding(0, dp(3), 0, dp(3))
}
fun Context.button(s: String, fill: Int, color: Int, action: () -> Unit) = label(s, 15f, color, true).apply {
    gravity = Gravity.CENTER; minHeight = dp(48); background = round(fill)
    setOnClickListener { action() }
}
