package com.orewatokyo.lootlantern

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

val STORES = listOf("Steam", "Epic Games", "GOG", "IndieGala", "Itch.io", "DRM-Free", "Android", "Other")
val TYPES = listOf("Games", "DLC and loot", "Early access and beta")

data class Offer(val id: String, val title: String, val type: String, val stores: List<String>, val end: Long?, val url: String) {
    fun wanted(p: SharedPreferences): Boolean {
        val kind = when (type) { "Game" -> 0; "Early Access" -> 2; else -> 1 }
        return p.on(TYPES[kind]) && stores.any { p.on(it) }
    }
}

fun Context.prefs(): SharedPreferences = getSharedPreferences("app", Context.MODE_PRIVATE)
fun SharedPreferences.on(k: String) = getBoolean(k, true)
fun SharedPreferences.ids(k: String): Set<String> = getStringSet(k, emptySet())!!.toSet()

private fun fetch(): List<Offer> {
    val c = URL("https://www.gamerpower.com/api/giveaways").openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    val text = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    if (!text.trimStart().startsWith("[")) return emptyList()
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val a = JSONArray(text)
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val extra = listOf("title", "description", "instructions").joinToString(" ") { o.optString(it) }
        val stores = if (extra.contains("indiegala", true)) listOf("IndieGala")
            else STORES.filter { o.optString("platforms").contains(it, true) }
        Offer(o.optString("id"), o.optString("title"), o.optString("type"), stores.ifEmpty { listOf("Other") },
            runCatching { date.parse(o.optString("end_date"))?.time }.getOrNull(), o.optString("open_giveaway_url"))
    }
}

private val lock = Any()

fun check(ctx: Context): List<Offer> = synchronized(lock) {
    val offers = fetch()
    if (offers.isNotEmpty()) {
        val p = ctx.prefs()
        val seen = p.ids("seen")
        val claimed = p.ids("claimed")
        val reminded = p.ids("reminded").toMutableSet()
        var sent = 0
        for (o in offers) {
            if (sent >= 8 || !o.wanted(p) || o.id in claimed) continue
            val soon = o.end != null && o.end - System.currentTimeMillis() in 1L..86_400_000L
            val fresh = seen.isNotEmpty() && o.id !in seen
            if ((fresh || (soon && o.id !in reminded)) && notify(ctx, o, soon)) {
                sent++
                if (soon) reminded.add(o.id)
            }
        }
        p.edit().putStringSet("seen", seen + offers.map { it.id }).putStringSet("reminded", reminded).apply()
    }
    offers
}

private fun notify(ctx: Context, o: Offer, soon: Boolean): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false
    val m = ctx.getSystemService(NotificationManager::class.java)
    m.createNotificationChannel(NotificationChannel("offers", "Giveaways", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(ctx, o.id.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(o.url)), PendingIntent.FLAG_IMMUTABLE)
    m.notify(o.id.hashCode(), Notification.Builder(ctx, "offers")
        .setSmallIcon(R.drawable.icon)
        .setContentTitle((if (soon) "Ends soon: " else "Free: ") + o.title)
        .setContentText(o.stores.joinToString())
        .setContentIntent(open)
        .setAutoCancel(true)
        .build())
    return true
}

class CheckWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result = try { check(applicationContext); Result.success() } catch (e: Exception) { Result.retry() }
}
