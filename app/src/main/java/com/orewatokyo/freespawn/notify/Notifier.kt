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
    val offers = fetch(ctx.prefs())
    if (offers.isNotEmpty()) {
        val p = ctx.prefs()
        val seen = p.ids("seen")
        val claimed = p.ids("claimed")
        val reminded = p.ids("reminded").toMutableSet()
        var sent = 0
        val later = mutableSetOf<String>()
        for (o in offers) {
            if (!o.wanted(p) || o.id in claimed) continue
            val soon = o.end != null && o.end - System.currentTimeMillis() in 1L..86_400_000L
            val fresh = seen.isNotEmpty() && o.id !in seen
            if (!fresh && !(soon && o.id !in reminded)) continue
            if (sent >= 8) { if (fresh) later.add(o.id) } else if (notify(ctx, o, soon)) {
                sent++
                if (soon) reminded.add(o.id)
            }
        }
        p.edit().putStringSet("seen", seen + offers.map { it.id }.filter { it !in later }).putStringSet("reminded", reminded).apply()
    }
    offers
}

private fun notify(ctx: Context, o: Offer, soon: Boolean): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false
    val m = ctx.getSystemService(NotificationManager::class.java)
    m.createNotificationChannel(NotificationChannel("offers", "Giveaways", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(ctx, o.id.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(o.url)), PendingIntent.FLAG_IMMUTABLE)
    m.notify(o.id.hashCode(), Notification.Builder(ctx, "offers")
        .setSmallIcon(R.drawable.ic_stat)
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
