package com.orewatokyo.freespawn.data

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.URLEncoder

/** Steam review score for an exact name match, or "" when there is none. */
fun score(p: SharedPreferences, title: String): String {
    val saved = "score_" + key(title)
    p.getString(saved, null)?.let { return it }
    val term = URLEncoder.encode(title, "UTF-8")
    val items = JSONObject(get("https://store.steampowered.com/api/storesearch/?term=$term&l=english&cc=US")).getJSONArray("items")
    val id = (0 until items.length()).map { items.getJSONObject(it) }.firstOrNull { key(it.optString("name")) == key(title) }?.optInt("id")
    var result = ""
    if (id != null) {
        val sum = JSONObject(get("https://store.steampowered.com/appreviews/$id?json=1&language=all&purchase_type=all&num_per_page=0")).getJSONObject("query_summary")
        val n = sum.optInt("total_reviews")
        if (n > 0) result = "${sum.optInt("total_positive") * 100L / n}% positive on Steam ($n)"
    }
    p.edit().putString(saved, result).apply()
    return result
}
