package com.orewatokyo.freespawn.notify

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
import com.orewatokyo.freespawn.R
import com.orewatokyo.freespawn.data.*

private val lock = Any()

fun check(ctx: Context): List<Offer> = synchronized(lock) {
    val p = ctx.prefs()
    val offers = fetch(p)
    updateWidgets(ctx)
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    if (offers.isEmpty() || (p.getBoolean("quiet", false) && (hour >= 22 || hour < 8))) return@synchronized offers
    val seen = p.ids("seen")
    val reminded = p.ids("reminded").toMutableSet()
    val later = mutableSetOf<String>()
    val list = offers.filter { it.wanted(p) && (!p.getBoolean("gamesOnly", false) || it.type == "Game") }
    val now = System.currentTimeMillis()
    val fresh = if (seen.isEmpty()) emptyList() else list.filter { it.id !in seen }
    if (p.getBoolean("digest", false)) {
        if (fresh.isNotEmpty()) {
            if (now - p.getLong("digestAt", 0L) >= 72_000_000L && post(ctx, 1, "${fresh.size} new free games", fresh.joinToString { it.title }, null))
                p.edit().putLong("digestAt", now).apply()
            else later.addAll(fresh.map { it.id })
        }
    } else fresh.forEachIndexed { i, o ->
        if (i >= 8) later.add(o.id) else post(ctx, o.id.hashCode(), "Free: " + o.title, o.stores.joinToString(), o.url)
    }
    if (p.getBoolean("warn", true)) list.filter { it.end != null && it.end - now in 1L..86_400_000L && it.id !in reminded }.take(4).forEach {
        if (post(ctx, it.id.hashCode(), "Ends soon: " + it.title, it.stores.joinToString(), it.url)) reminded.add(it.id)
    }
    p.edit().putStringSet("seen", seen + offers.map { it.id }.filter { it !in later }).putStringSet("reminded", reminded).apply()
    offers
}

private fun post(ctx: Context, id: Int, title: String, text: String, url: String?): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false
    val m = ctx.getSystemService(NotificationManager::class.java)
    m.createNotificationChannel(NotificationChannel("offers", "Giveaways", NotificationManager.IMPORTANCE_DEFAULT))
    val intent = if (url == null) Intent().setClassName(ctx, "com.orewatokyo.freespawn.ui.MainActivity") else Intent(Intent.ACTION_VIEW, Uri.parse(url))
    m.notify(id, Notification.Builder(ctx, "offers").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
        .setContentIntent(PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build())
    return true
}

class CheckWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result = try { check(applicationContext); Result.success() } catch (e: Exception) { Result.retry() }
}
