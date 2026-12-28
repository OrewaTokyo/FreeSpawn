package com.orewatokyo.freespawn.data

import android.content.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

val STORES = listOf("Steam", "Epic Games", "GOG", "IndieGala", "Itch.io", "DRM-Free", "Android", "iOS", "Playstation", "Xbox", "Switch", "Other")
val TYPES = listOf("Games", "DLC and loot", "Early access and beta")

fun name(t: String) = t.replace(Regex("(?i)\\([^)]*\\)|\\bgiveaway\\b"), "").trim().ifEmpty { t }
private val EDITION = Regex("(?i)\\b(goty|game of the year( edition)?|(deluxe|definitive|complete|gold|ultimate|standard|enhanced|anniversary) edition)\\b")
fun key(t: String) = name(t).replace(EDITION, "").lowercase().filter { it.isLetterOrDigit() }

data class Offer(val id: String, val title: String, val type: String, val stores: List<String>, val end: Long?, val url: String,
                 val worth: String, val image: String, val how: String = "", val verified: Boolean = false, val keys: Boolean = false, val about: String = "") {
    fun wanted(p: SharedPreferences): Boolean {
        val kind = when (type) { "Game" -> 0; "Early Access" -> 2; else -> 1 }
        if (!p.on(TYPES[kind]) || stores.none { p.on(it) }) return false
        val claimed = p.ids("claimed")
        val mine = p.ids("owned") + claimed.mapNotNull { p.getString("title_$it", null) }
        return id !in claimed && p.getStringSet("importedKeys", emptySet())?.contains(key(title)) != true && mine.none { key(it) == key(title) }
    }
}

fun Context.prefs(): SharedPreferences = getSharedPreferences("app", Context.MODE_PRIVATE)
fun SharedPreferences.on(k: String) = getBoolean(k, true)
fun SharedPreferences.ids(k: String): Set<String> = getStringSet(k, emptySet())!!.toSet()

fun get(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    return try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
}

private fun time(s: String): Long? = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s.replace('T', ' '))?.time
}.getOrNull()

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

private fun parse(text: String): List<Offer> {
    if (!text.trimStart().startsWith("[")) return emptyList()
    return JSONArray(text).objects().filter { it.optString("status", "Active") == "Active" }.map { o ->
        val extra = listOf("title", "description", "instructions").joinToString(" ") { o.optString(it) }
        val stores = if (extra.contains("indiegala", true)) listOf("IndieGala")
            else STORES.filter { o.optString("platforms").contains(it, true) }
        Offer(o.optString("id"), name(o.optString("title")), o.optString("type"), stores.ifEmpty { listOf("Other") },
            time(o.optString("end_date")), o.optString("open_giveaway_url"), o.optString("worth"), o.optString("thumbnail"),
            o.optString("instructions"), keys = Regex("(?i)\\bkeys?\\b").containsMatchIn(extra), about = o.optString("description"))
    }
}

private fun parseEpic(text: String): List<Offer> {
    val all = JSONObject(text).getJSONObject("data").getJSONObject("Catalog").getJSONObject("searchStore").getJSONArray("elements")
    val now = System.currentTimeMillis()
    return all.objects().mapNotNull { o ->
        val price = o.optJSONObject("price")?.optJSONObject("totalPrice") ?: return@mapNotNull null
        if (price.optInt("discountPrice", -1) != 0 || price.optInt("originalPrice") <= 0) return@mapNotNull null
        val groups = o.optJSONObject("promotions")?.optJSONArray("promotionalOffers") ?: return@mapNotNull null
        val promo = groups.objects().flatMap { it.optJSONArray("promotionalOffers")?.objects().orEmpty() }.firstOrNull {
            it.optJSONObject("discountSetting")?.optInt("discountPercentage", -1) == 0 &&
                (time(it.optString("startDate")) ?: Long.MAX_VALUE) <= now && (time(it.optString("endDate")) ?: 0L) > now
        } ?: return@mapNotNull null
        val slug = listOf(o.optJSONArray("offerMappings"), o.optJSONObject("catalogNs")?.optJSONArray("mappings"))
            .firstNotNullOfOrNull { it?.optJSONObject(0)?.optString("pageSlug")?.ifEmpty { null } }
        val pictures = o.optJSONArray("keyImages")?.objects().orEmpty()
        val picture = pictures.firstOrNull { it.optString("type") == "OfferImageWide" } ?: pictures.firstOrNull()
        Offer("epic-" + o.optString("id"), o.optString("title"), if (o.optString("offerType") == "ADD_ON") "DLC" else "Game",
            listOf("Epic Games"), time(promo.optString("endDate")),
            "https://store.epicgames.com/" + (slug?.let { "p/$it" } ?: "free-games"),
            price.optJSONObject("fmtPrice")?.optString("originalPrice").orEmpty(), picture?.optString("url").orEmpty(), verified = true, about = o.optString("description"))
    }
}

/** Last saved lists, without anything that has already ended. */
fun cached(p: SharedPreferences): List<Offer> {
    val epic = runCatching { parseEpic(p.getString("epic", "")!!) }.getOrDefault(emptyList())
    val rest = runCatching { parse(p.getString("raw", "")!!) }.getOrDefault(emptyList())
    val now = System.currentTimeMillis()
    val known = epic.map { key(it.title) }.toSet()
    return (epic + rest.filterNot { "Epic Games" in it.stores && key(it.title) in known })
        .filter { it.end == null || it.end > now }
        .distinctBy { key(it.title) + it.type + it.stores }
}

fun fetch(p: SharedPreferences): List<Offer> {
    val raw = get("https://www.gamerpower.com/api/giveaways")
    p.edit().putString("raw", raw).apply()
    runCatching {
        val country = Locale.getDefault().country.ifEmpty { "US" }
        val epic = get("https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?country=$country&allowCountries=$country")
        parseEpic(epic)
        p.edit().putString("epic", epic).apply()
    }
    return cached(p)
}
