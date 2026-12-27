package com.orewatokyo.lootlantern

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var offers = listOf<Offer>()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 60) }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        status = text("", 14f)
        root.addView(text("LootLantern", 28f))
        (STORES + TYPES).forEachIndexed { i, name ->
            if (i == 0) root.addView(text("Stores", 18f))
            if (i == STORES.size) root.addView(text("Types", 18f))
            root.addView(CheckBox(this).apply {
                text = name
                isChecked = prefs().on(name)
                setOnCheckedChangeListener { _, v -> prefs().edit().putBoolean(name, v).apply(); show() }
            })
        }
        root.addView(button("Refresh") { refresh() })
        root.addView(status)
        root.addView(list)
        root.addView(button("Data from GamerPower.com") { open("https://www.gamerpower.com") })
        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val work = PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP, work)
        refresh()
    }

    private fun refresh() {
        status.text = "Checking…"
        thread {
            val result = runCatching { check(applicationContext) }
            runOnUiThread {
                result.onSuccess { offers = it; show() }
                    .onFailure { status.text = "Couldn't load. Check your internet and tap Refresh." }
            }
        }
    }

    private fun show() {
        list.removeAllViews()
        val claimed = prefs().ids("claimed")
        val wanted = offers.filter { it.wanted(prefs()) }
        status.text = "${wanted.size} giveaways"
        for (o in wanted) {
            val left = o.end?.let { " · ${maxOf(0L, (it - System.currentTimeMillis()) / 3_600_000)} hours left" } ?: ""
            list.addView(text("\n${o.title}", 18f))
            list.addView(text(o.stores.joinToString() + left, 14f))
            list.addView(button("Claim") { open(o.url) })
            list.addView(button(if (o.id in claimed) "Claimed ✓" else "Mark as claimed") {
                val now = prefs().ids("claimed")
                prefs().edit().putStringSet("claimed", if (o.id in now) now - o.id else now + o.id).apply()
                show()
            })
        }
    }

    private fun text(s: String, size: Float) = TextView(this).apply { text = s; textSize = size }
    private fun button(s: String, action: () -> Unit) = Button(this).apply { text = s; setOnClickListener { action() } }
    private fun open(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}
