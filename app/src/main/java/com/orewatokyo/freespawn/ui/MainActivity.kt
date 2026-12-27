package com.orewatokyo.freespawn.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.work.*
import com.orewatokyo.freespawn.data.*
import com.orewatokyo.freespawn.notify.*
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private var offers = listOf<Offer>()
    private var tab = 0
    private var message = "Checking…"
    private val pool = Executors.newFixedThreadPool(3)
    private val images = HashMap<String, Bitmap>()
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var nav: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        tab = state?.getInt("tab") ?: 0
        window.statusBarColor = BG
        window.navigationBarColor = BG
        val root = column().apply { setBackgroundColor(BG); setPadding(dp(16), dp(12), dp(16), dp(8)) }
        status = label("", 14f, MUTED)
        content = column()
        nav = LinearLayout(this)
        root.addView(label("FreeSpawn", 28f, ACCENT, true))
        root.addView(status)
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav)
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val manager = WorkManager.getInstance(this)
        manager.cancelUniqueWork("check")
        manager.enqueueUniquePeriodicWork("giveaways", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build())
        refresh()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    private fun refresh() {
        message = "Checking…"
        show()
        pool.execute {
            val result = runCatching { check(applicationContext) }
            runOnUiThread {
                result.onSuccess { offers = it; message = "Updated just now" }
                    .onFailure { message = "Couldn't load. Check your internet and try again." }
                show()
            }
        }
    }

    private fun show() {
        status.text = message
        nav.removeAllViews()
        listOf("Free now", "Claimed", "Settings").forEachIndexed { i, name ->
            nav.addView(button(name, if (i == tab) CARD else BG, if (i == tab) ACCENT else MUTED) { tab = i; show() },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.removeAllViews()
        if (tab == 2) return settings()
        val claimed = prefs().ids("claimed")
        val items = offers.filter { if (tab == 1) it.id in claimed else it.id !in claimed && it.wanted(prefs()) }
            .sortedBy { it.end ?: Long.MAX_VALUE }
        if (items.isEmpty()) content.addView(label(
            if (tab == 1) "Games you mark as claimed show up here." else "Nothing to show. Try turning on more stores in Settings.", 16f, MUTED))
        items.forEach { card(it, it.id in claimed) }
        content.addView(button("Data from GamerPower.com", BG, MUTED) { open("https://www.gamerpower.com") })
    }

    private fun card(o: Offer, claimed: Boolean) {
        val box = column().apply { background = round(CARD); setPadding(dp(14), dp(14), dp(14), dp(14)) }
        val picture = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        box.addView(picture, LinearLayout.LayoutParams(-1, dp(150)))
        load(o.image, picture)
        box.addView(label(o.title, 18f, TEXT, true))
        val worth = if (o.worth.startsWith("$")) ", worth ${o.worth}" else ""
        box.addView(label(o.stores.joinToString() + worth, 14f, MUTED))
        o.end?.let {
            val hours = maxOf(0L, (it - System.currentTimeMillis()) / 3_600_000)
            box.addView(label(if (hours < 48) "Ends in $hours hours" else "Ends in ${hours / 24} days", 14f, if (hours < 24) URGENT else MUTED))
        }
        box.addView(button("Claim", ACCENT, BG) { open(o.url) })
        box.addView(button(if (claimed) "Undo claimed" else "Mark as claimed", CARD, TEXT) {
            val now = prefs().ids("claimed")
            prefs().edit().putStringSet("claimed", if (claimed) now - o.id else now + o.id).apply()
            show()
        })
        content.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun settings() {
        (STORES + TYPES).forEachIndexed { i, name ->
            if (i == 0) content.addView(label("Notify me from", 18f, ACCENT, true))
            if (i == STORES.size) content.addView(label("Giveaway types", 18f, ACCENT, true))
            content.addView(Switch(this).apply {
                text = name; textSize = 16f; setTextColor(TEXT); minHeight = dp(48)
                isChecked = prefs().on(name)
                setOnCheckedChangeListener { _, v -> prefs().edit().putBoolean(name, v).apply() }
            })
        }
        content.addView(button("Check for giveaways now", ACCENT, BG) { tab = 0; refresh() })
    }

    private fun load(url: String, view: ImageView) {
        images[url]?.let { view.setImageBitmap(it); return }
        pool.execute {
            runCatching { URL(url).openStream().use { BitmapFactory.decodeStream(it) } }.getOrNull()?.let { b ->
                runOnUiThread { images[url] = b; view.setImageBitmap(b) }
            }
        }
    }

    private fun open(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}
