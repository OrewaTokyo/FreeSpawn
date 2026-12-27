package com.orewatokyo.freespawn.data

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.work.*
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

val STORES = listOf("Steam", "Epic Games", "GOG", "IndieGala", "Itch.io", "DRM-Free", "Android", "iOS", "Playstation", "Xbox", "Switch", "Other")
val TYPES = listOf("Games", "DLC and loot", "Early access and beta")

data class Offer(val id: String, val title: String, val type: String, val stores: List<String>, val end: Long?, val url: String, val worth: String, val image: String) {
    fun wanted(p: SharedPreferences): Boolean {
        val kind = when (type) { "Game" -> 0; "Early Access" -> 2; else -> 1 }
        return p.on(TYPES[kind]) && stores.any { p.on(it) }
    }
}

fun Context.prefs(): SharedPreferences = getSharedPreferences("app", Context.MODE_PRIVATE)
fun SharedPreferences.on(k: String) = getBoolean(k, true)
fun SharedPreferences.ids(k: String): Set<String> = getStringSet(k, emptySet())!!.toSet()

fun fetch(p: SharedPreferences): List<Offer> {
    val c = URL("https://www.gamerpower.com/api/giveaways").openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    val text = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    p.edit().putString("raw", text).apply()
    return parse(text)
}

fun parse(text: String): List<Offer> {
    if (!text.trimStart().startsWith("[")) return emptyList()
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val a = JSONArray(text)
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val extra = listOf("title", "description", "instructions").joinToString(" ") { o.optString(it) }
        val stores = if (extra.contains("indiegala", true)) listOf("IndieGala")
            else STORES.filter { o.optString("platforms").contains(it, true) }
        Offer(o.optString("id"), o.optString("title"), o.optString("type"), stores.ifEmpty { listOf("Other") },
            runCatching { date.parse(o.optString("end_date"))?.time }.getOrNull(), o.optString("open_giveaway_url"), o.optString("worth"), o.optString("thumbnail"))
    }
}

