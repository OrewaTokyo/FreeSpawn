package com.orewatokyo.freespawn.notify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.widget.RemoteViews
import com.orewatokyo.freespawn.R
import com.orewatokyo.freespawn.data.*

class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateWidgets(context)
}

fun updateWidgets(c: Context) {
    val m = AppWidgetManager.getInstance(c)
    val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java))
    if (ids.isEmpty()) return
    val p = c.prefs()
    val items = cached(p).filter { it.wanted(p) }.sortedBy { it.end ?: Long.MAX_VALUE }
    val v = RemoteViews(c.packageName, R.layout.widget)
    v.setTextViewText(R.id.text, "FreeSpawn: ${items.size} free\n" + items.take(3).joinToString("\n") { "• " + it.title })
    val open = Intent().setClassName(c, "com.orewatokyo.freespawn.ui.MainActivity")
    v.setOnClickPendingIntent(R.id.text, PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE))
    m.updateAppWidget(ids, v)
}
