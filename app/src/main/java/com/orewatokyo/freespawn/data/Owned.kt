package com.orewatokyo.freespawn.data

import android.content.SharedPreferences

private val SHOPS = setOf("steam", "epic", "epic games", "gog", "indiegala", "itch.io")

private fun cells(line: String): List<String> {
    val out = mutableListOf(StringBuilder())
    var quoted = false
    for (c in line) if (c == '"') quoted = !quoted else if (c == ',' && !quoted) out.add(StringBuilder()) else out.last().append(c)
    return out.map { it.toString().trim() }
}

private fun quote(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

/** Adds the games in a title,store CSV and returns how many are new. */
fun importCsv(p: SharedPreferences, text: String): Int {
    val old = p.ids("imported")
    val rows = old.toMutableSet()
    for (line in text.removePrefix("\uFEFF").lines()) {
        val c = cells(line)
        val hasShop = c.size > 1 && (c.last().isEmpty() || c.last().lowercase() in SHOPS)
        val title = (if (hasShop) c.dropLast(1) else c).joinToString(", ").trim()
        if (title.isEmpty() || title.equals("title", true)) continue
        rows.add(title + "\t" + if (hasShop) c.last() else "")
    }
    p.edit().putStringSet("imported", rows)
        .putStringSet("importedKeys", rows.map { key(it.substringBefore('\t')) }.toSet()).apply()
    return rows.size - old.size
}

fun exportCsv(p: SharedPreferences): String {
    val rows = p.ids("imported") + p.ids("owned").map { "$it\t" }
    return "title,store\n" + rows.sorted().joinToString("\n") { quote(it.substringBefore('\t')) + "," + it.substringAfter('\t') }
}
