package com.orewatokyo.freespawn.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.work.*
import com.orewatokyo.freespawn.R
import com.orewatokyo.freespawn.data.*
import com.orewatokyo.freespawn.notify.*
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private var offers = listOf<Offer>()
    private var tab = 0
    private var loading = false
    private var message = ""
    private val net = Executors.newSingleThreadExecutor()
    private val pictures = Executors.newFixedThreadPool(3)
    private val images = HashMap<String, Bitmap>()
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var nav: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        tab = state?.getInt("tab") ?: 0
        window.statusBarColor = BG
        window.navigationBarColor = BG
        val root = column().apply { setBackgroundColor(BG); setPadding(dp(14), dp(8), dp(14), dp(8)) }
        content = column()
        scroll = ScrollView(this).apply { addView(content) }
        nav = LinearLayout(this)
        var taps = 0
        root.addView(label("FreeSpawn", 30f, GOLD, true).apply {
            letterSpacing = 0.08f
            setOnClickListener {
                if (++taps < 7) return@setOnClickListener
                taps = 0
                val on = !prefs().getBoolean("dev", false)
                prefs().edit().putBoolean("dev", on).apply()
                toast(if (on) "Developer settings are now in Settings" else "Developer settings hidden")
                if (on) tab = 2
                show()
                scroll.scrollTo(0, 0)
            }
        })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav)
        setContentView(root)

        offers = cached(prefs())
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val manager = WorkManager.getInstance(this)
        manager.cancelUniqueWork("check")
        manager.enqueueUniquePeriodicWork("giveaways", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build())
        refresh()
    }

    override fun onResume() {
        super.onResume()
        show()
        val id = prefs().getString("pending", null) ?: return
        prefs().edit().remove("pending").apply()
        AlertDialog.Builder(this).setTitle("Did you get it?").setMessage(prefs().getString("title_$id", ""))
            .setPositiveButton("Yes") { _, _ -> put("claimed", prefs().ids("claimed") + id) }
            .setNegativeButton("Not yet", null).show()
    }

    private fun put(k: String, v: Set<String>) { prefs().edit().putStringSet(k, v).apply(); show() }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    private fun refresh() {
        if (loading) return
        loading = true
        message = "Looking for new giveaways…"
        show()
        net.execute {
            val result = runCatching { check(applicationContext) }
            runOnUiThread {
                loading = false
                result.onSuccess { offers = it; message = "Up to date" }
                    .onFailure { message = "You're offline or the service is down. Showing the last list." }
                show()
            }
        }
    }

    private fun add(v: View, top: Int = 12) =
        content.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun show() {
        nav.removeAllViews()
        listOf("Free now", "Claimed", "Settings").forEachIndexed { i, name ->
            nav.addView(button(name, if (i == tab) CRIMSON else BG) { tab = i; show(); scroll.scrollTo(0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.removeAllViews()
        when (tab) { 0 -> free(); 1 -> claimed(); else -> settings() }
    }

    private fun free() {
        add(art(R.drawable.art_hero), 4)
        val items = offers.filter { it.wanted(prefs()) }.sortedBy { it.end ?: Long.MAX_VALUE }
        add(label("${items.size} free right now. $message", 14f, MUTED))
        add(button(if (loading) "Checking…" else "Refresh", CARD) { refresh() }, 4)
        items.forEach { card(it, false) }
        if (items.isEmpty() && !loading) add(label("Nothing here yet. Check your connection or turn on more stores.", 16f, MUTED))
        credit()
    }

    private fun claimed() {
        val done = prefs().ids("claimed")
        val live = offers.filter { it.id in done }
        add(label("Your collection (${done.size})", 20f, GOLD, true), 4)
        live.forEach { card(it, true) }
        (done - live.map { it.id }.toSet()).forEach { id ->
            prefs().getString("title_$id", null)?.let { add(label("✓ $it (ended)", 15f, MUTED), 6) }
        }
        add(art(R.drawable.art_claimed))
        add(label("Art by WLOP", 12f, MUTED), 2)
    }

    private fun card(o: Offer, done: Boolean) {
        val box = column().apply { background = frame(CARD); setPadding(dp(10), dp(10), dp(10), dp(10)) }
        val picture = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        box.addView(picture, LinearLayout.LayoutParams(-1, dp(150)))
        load(o.image, picture)
        box.addView(label(o.title, 18f, IVORY, true))
        val worth = if (o.worth.startsWith("$")) "  •  was ${o.worth}" else ""
        box.addView(label(o.stores.joinToString() + worth, 14f, GOLD))
        o.end?.let {
            val hours = maxOf(0L, (it - System.currentTimeMillis()) / 3_600_000)
            box.addView(label(if (hours < 48) "Ends in $hours hours" else "Ends in ${hours / 24} days", 14f, if (hours < 24) URGENT else MUTED))
        }
        box.addView(label(if (o.verified) "✓ Confirmed free by Epic" else "Listed by GamerPower", 13f, if (o.verified) GOLD else MUTED))
        if (o.keys) box.addView(label("Keys are limited and can run out", 13f, URGENT))
        val row = LinearLayout(this)
        row.addView(button("Claim", CRIMSON) {
            prefs().edit().putString("pending", o.id).putString("title_${o.id}", o.title).apply()
            open(o.url)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(if (done) "Undo" else "Got it ✓", CARD) {
            val now = prefs().ids("claimed")
            prefs().edit().putStringSet("claimed", if (done) now - o.id else now + o.id)
                .putString("title_${o.id}", o.title).apply()
            show()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) })
        box.addView(row)
        if (!done) box.addView(button("I own this (hide it)", BG) { put("owned", prefs().ids("owned") + o.title) })
        if (o.how.isNotBlank()) box.addView(button("How to claim", BG) {
            AlertDialog.Builder(this).setTitle(o.title).setMessage(o.how).setPositiveButton("OK", null).show()
        })
        add(box)
    }

    private fun settings() {
        if (prefs().getBoolean("dev", false)) developer()
        add(label("Version 6.0", 13f, MUTED), 4)
        add(art(R.drawable.art_banner), 4)
        if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            add(label("Notifications are off, so you won't get alerts.", 15f, URGENT))
            add(button("Turn on notifications", CRIMSON) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }, 4)
        }
        val tint = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(GOLD, MUTED))
        (STORES + TYPES).forEachIndexed { i, name ->
            if (i == 0) add(label("Notify me from", 20f, GOLD, true))
            if (i == STORES.size) add(label("Giveaway types", 20f, GOLD, true))
            add(Switch(this).apply {
                text = name; textSize = 16f; setTextColor(IVORY); minHeight = dp(48)
                thumbTintList = tint; trackTintList = tint
                isChecked = prefs().on(name)
                setOnCheckedChangeListener { _, v -> prefs().edit().putBoolean(name, v).apply() }
            }, 0)
        }
        val hidden = prefs().ids("owned").sorted()
        if (hidden.isNotEmpty()) add(label("Hidden games", 20f, GOLD, true))
        hidden.forEach { game -> add(button("Unhide $game", CARD) { put("owned", prefs().ids("owned") - game) }, 6) }
        add(art(R.drawable.art_about))
        credit()
    }

    private fun developer() {
        add(label("Developer: owned games", 20f, GOLD, true))
        add(label("${prefs().ids("imported").size} games imported", 14f, MUTED))
        add(button("Import CSV", CRIMSON) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        }, 4)
        add(button("Export CSV", CARD) {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv").putExtra(Intent.EXTRA_TITLE, "owned-games.csv"), 2)
        }, 4)
        add(button("Clear imported list", BG) {
            AlertDialog.Builder(this).setTitle("Clear imported games?")
                .setPositiveButton("Clear") { _, _ -> prefs().edit().remove("imported").remove("importedKeys").apply(); show() }
                .setNegativeButton("Cancel", null).show()
        }, 4)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        runCatching {
            if (request == 1) {
                val text = contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                toast("${importCsv(prefs(), text)} new games imported")
            } else {
                contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(exportCsv(prefs())) }
                toast("Exported")
            }
        }.onFailure { toast("Couldn't use that file") }
        show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun credit() = add(button("Data from GamerPower.com", BG) { open("https://www.gamerpower.com") })

    private fun load(url: String, view: ImageView) {
        images[url]?.let { view.setImageBitmap(it); return }
        pictures.execute {
            runCatching {
                val c = URL(url).openConnection().apply { connectTimeout = 10000; readTimeout = 10000 }
                c.getInputStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.let { b -> runOnUiThread { images[url] = b; view.setImageBitmap(b) } }
        }
    }

    private fun open(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}
