package com.orewatokyo.freespawn.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*

val BG = 0xFF161210.toInt()
val CARD = 0xFF241C19.toInt()
val CRIMSON = 0xFF8E1F2A.toInt()
val GOLD = 0xFFD4AF6A.toInt()
val IVORY = 0xFFEFE8DA.toInt()
val MUTED = 0xFFB3A592.toInt()
val URGENT = 0xFFFF7B6B.toInt()

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.frame(fill: Int, line: Int = GOLD) = GradientDrawable().apply {
    setColor(fill); setStroke(dp(1), line); cornerRadius = dp(6).toFloat()
}
fun Context.label(s: String, size: Float, color: Int = IVORY, serif: Boolean = false) = TextView(this).apply {
    text = s; textSize = size; setTextColor(color)
    if (serif) typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    setPadding(0, dp(3), 0, dp(3))
}
fun Context.button(s: String, fill: Int, action: () -> Unit) = label(s, 15f, IVORY, true).apply {
    gravity = Gravity.CENTER; minHeight = dp(48); background = frame(fill)
    setOnClickListener { action() }
}
fun Context.art(res: Int) = ImageView(this).apply { setImageResource(res); adjustViewBounds = true }
