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
import android.text.Editable
import android.text.TextWatcher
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
    private var claimMode = false
    private val skipped = mutableSetOf<String>()
    private var query = ""
    private var store = "All"
    private var sort = 0
    private val open = mutableSetOf<String>()
    private var mine = setOf<String>()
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
        root.addView(label("FreeSpawn", 26f, GOLD, true))
        prefs().edit().putStringSet("importedKeys", prefs().ids("imported").map { key(it.substringBefore('\t')) }.toSet()).apply()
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
        listOf("Free now", "Claimed", "Settings").forEachIndexed { i, n ->
            nav.addView(button(n, if (i == tab) CRIMSON else BG) { tab = i; claimMode = false; show(); scroll.scrollTo(0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        mine = prefs().ids("importedKeys") + prefs().ids("owned").map { key(it) }
        content.removeAllViews()
        when (tab) { 0 -> if (claimMode) claimMode() else free(); 1 -> claimed(); else -> settings() }
    }

    private fun header(res: Int) = content.addView(
        ImageView(this).apply { setImageResource(res); scaleType = ImageView.ScaleType.CENTER_CROP },
        LinearLayout.LayoutParams(-1, dp(110)))

    private fun row(vararg views: View) = LinearLayout(this).apply {
        views.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
    }

    private fun items(): List<Offer> {
        val list = offers.filter { it.wanted(prefs()) && (store == "All" || store in it.stores) && it.title.contains(query, true) }
        return when (sort) {
            1 -> list.sortedByDescending { it.worth.removePrefix("$").toDoubleOrNull() ?: 0.0 }
            2 -> list.sortedByDescending { prefs().getString("score_" + key(it.title), "")!!.substringBefore('%').toIntOrNull() ?: -1 }
            else -> list.sortedBy { it.end ?: Long.MAX_VALUE }
        }
    }

    private fun free() {
        header(R.drawable.art_hero)
        val list = column()
        add(EditText(this).apply {
            hint = "Search games"; setText(query); setTextColor(IVORY); setHintTextColor(MUTED); setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s.toString(); fill(list) }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            })
        }, 4)
        val chips = LinearLayout(this)
        (listOf("All") + STORES).forEach { n ->
            chips.addView(button(n, if (n == store) CRIMSON else CARD) { store = n; show() }.apply { setPadding(dp(12), 0, dp(12), 0) })
        }
        add(HorizontalScrollView(this).apply { addView(chips) }, 4)
        add(row(button(listOf("Ending soon", "Best value", "Best rated")[sort], CARD) { sort = (sort + 1) % 3; show() },
            button("Claim mode", CRIMSON) { claimMode = true; skipped.clear(); show() },
            button(if (loading) "Checking…" else "Refresh", CARD) { refresh() }), 6)
        add(label(message, 13f, MUTED), 4)
        add(list, 0)
        fill(list)
        credit()
    }

    private fun fill(list: LinearLayout) {
        list.removeAllViews()
        val found = items()
        found.forEach { list.addView(card(it, false), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
        if (found.isEmpty() && !loading) list.addView(label("No matching giveaways.", 16f, MUTED))
    }

    private fun claimMode() {
        add(button("Exit claim mode", CARD) { claimMode = false; show() }, 4)
        val next = items().firstOrNull { it.id !in skipped }
        if (next == null) {
            add(label("All done!", 22f, GOLD, true))
            add(art(R.drawable.art_about))
        } else {
            add(card(next, false))
            add(button("Skip", CARD) { skipped.add(next.id); show() })
        }
    }

    private fun claimed() {
        header(R.drawable.art_claimed)
        add(label("Art by WLOP", 11f, MUTED), 2)
        val done = prefs().ids("claimed")
        val saved = done.sumOf { id ->
            prefs().getString("worth_$id", "")!!.takeIf { it.startsWith("$") }?.drop(1)?.toDoubleOrNull() ?: 0.0
        }
        add(label("${done.size} claimed  •  $" + "%.2f".format(saved) + " saved", 20f, GOLD, true))
        val live = offers.filter { it.id in done }
        live.forEach { add(card(it, true), 8) }
        (done - live.map { it.id }.toSet()).forEach { id ->
            prefs().getString("title_$id", null)?.let { add(label("✓ $it (ended)", 15f, MUTED), 6) }
        }
    }

    private fun remember(o: Offer) = prefs().edit().putString("title_${o.id}", o.title).putString("worth_${o.id}", o.worth).apply()

    private fun card(o: Offer, done: Boolean): View {
        val box = column().apply { background = frame(CARD); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        val top = LinearLayout(this)
        val picture = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        top.addView(picture, LinearLayout.LayoutParams(dp(96), dp(72)))
        load(o.image, picture)
        val info = column().apply { setPadding(dp(10), 0, 0, 0) }
        info.addView(label(o.title, 16f, IVORY, true))
        info.addView(label(o.stores.joinToString() + if (o.worth.isNotEmpty() && o.worth != "N/A") "  •  was ${o.worth}" else "", 13f, GOLD))
        o.end?.let {
            val hours = maxOf(0L, (it - System.currentTimeMillis()) / 3_600_000)
            info.addView(label(if (hours < 48) "Ends in $hours hours" else "Ends in ${hours / 24} days", 13f, if (hours < 24) URGENT else MUTED))
        }
        if (o.type == "Game") {
            val rating = label(prefs().getString("score_" + key(o.title), "")!!, 13f, MUTED)
            info.addView(rating)
            if (!prefs().contains("score_" + key(o.title))) pictures.execute {
                val text = runCatching { score(prefs(), o.title) }.getOrDefault("")
                runOnUiThread { rating.text = text }
            }
        }
        if (o.verified) info.addView(label("✓ Confirmed free by Epic", 12f, GOLD))
        if (o.keys) info.addView(label("Limited keys", 12f, URGENT))
        val k = key(o.title)
        if (!done && mine.any { it.length > 5 && (k.startsWith(it) || it.startsWith(k)) }) info.addView(label("Maybe you own this?", 12f, URGENT))
        top.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(top)
        box.addView(row(
            button("Claim", CRIMSON) {
                remember(o)
                prefs().edit().putString("pending", o.id).apply()
                open(o.url)
            },
            button(if (done) "Undo" else "Got it ✓", CARD) {
                remember(o)
                val now = prefs().ids("claimed")
                put("claimed", if (done) now - o.id else now + o.id)
            },
            button("More", CARD) {
                val how = if (o.how.isBlank()) "" else "\n\nHow to claim:\n" + o.how
                AlertDialog.Builder(this).setTitle(o.title).setMessage(o.about + how)
                    .setPositiveButton("Close", null)
                    .setNeutralButton("I own this") { _, _ -> put("owned", prefs().ids("owned") + o.title) }.show()
            }))
        return box
    }

    private fun group(title: String, body: () -> Unit) {
        val shown = title in open
        add(button(title + if (shown) "  ▲" else "  ▼", CARD) { if (shown) open.remove(title) else open.add(title); show() }, 8)
        if (shown) body()
    }

    private fun toggle(pref: String, title: String, default: Boolean) {
        val tint = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(GOLD, MUTED))
        add(Switch(this).apply {
            text = title; textSize = 16f; setTextColor(IVORY); minHeight = dp(48)
            thumbTintList = tint; trackTintList = tint
            isChecked = prefs().getBoolean(pref, default)
            setOnCheckedChangeListener { _, v -> prefs().edit().putBoolean(pref, v).apply() }
        }, 0)
    }

    private fun settings() {
        header(R.drawable.art_banner)
        if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            add(button("Notifications are off. Turn on", CRIMSON) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
        }
        group("Stores") { STORES.forEach { toggle(it, it, true) } }
        group("Giveaway types") { TYPES.forEach { toggle(it, it, true) } }
        group("Alerts") {
            toggle("warn", "Warn before a game ends", true)
            toggle("quiet", "Quiet from 10pm to 8am", false)
            toggle("digest", "One summary a day", false)
            toggle("gamesOnly", "Full games only", false)
        }
        group("Hidden games") {
            prefs().ids("owned").sorted().forEach { g -> add(button("Unhide $g", BG) { put("owned", prefs().ids("owned") - g) }, 6) }
        }
        group("Developer settings") { developer() }
        add(label("Version 8.0", 13f, MUTED))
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
