package com.litephone.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/**
 * Every Lite Phone build and what it added or changed. Hand-written notes come
 * from changelog.json in the repo; builds without them use the release's
 * automatic notes (its commit messages). The last good list is kept on the
 * phone so it still shows offline.
 */
object VersionHistory {
    class Entry(val build: Int, val date: String?, val changes: List<String>)

    private const val CACHE = "version-history.json"

    /** Network: call off the main thread. Falls back to the saved copy. */
    fun load(ctx: Context): List<Entry> = try {
        fetch(ctx).also { save(ctx, it) }
    } catch (e: Exception) {
        cached(ctx) ?: throw e
    }

    private fun fetch(ctx: Context): List<Entry> {
        val written = HashMap<Int, List<String>>()
        try {
            val arr = JSONObject(get(BuildConfig.CHANGELOG_URL)).getJSONArray("builds")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                written[o.getInt("build")] = strings(o.getJSONArray("changes"))
            }
        } catch (e: Exception) { }

        val dates = HashMap<Int, String>()
        val auto = HashMap<Int, List<String>>()
        try {
            val rels = JSONArray(get(BuildConfig.RELEASES_API))
            for (i in 0 until rels.length()) {
                val r = rels.getJSONObject(i)
                val n = r.optString("tag_name").removePrefix("build-").toIntOrNull() ?: continue
                r.optString("published_at").takeIf { it.isNotBlank() }?.let { dates[n] = formatDate(it) }
                val body = r.optString("body").lines().map { it.trim().removePrefix("- ").trim() }
                    .filter { it.isNotBlank() && !it.startsWith("Co-Authored-By") }
                if (body.isNotEmpty()) auto[n] = body
            }
        } catch (e: Exception) { }

        val builds = (written.keys + auto.keys).sortedDescending()
        if (builds.isEmpty()) throw Exception("Couldn't load the version history. Check your connection.")
        return builds.map { n -> Entry(n, dates[n], written[n] ?: auto[n] ?: listOf("Small fixes")) }
    }

    private fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }

    private fun formatDate(iso: String): String = try {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date.from(Instant.parse(iso)))
    } catch (e: Exception) {
        iso.take(10)
    }

    private fun get(url: String): String {
        val c = Updater.connect(url, null, null)
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun save(ctx: Context, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) arr.put(JSONObject().put("build", e.build).put("date", e.date ?: "").put("changes", JSONArray(e.changes)))
        try { File(ctx.filesDir, CACHE).writeText(arr.toString()) } catch (e: Exception) { }
    }

    fun cached(ctx: Context): List<Entry>? = try {
        val arr = JSONArray(File(ctx.filesDir, CACHE).readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Entry(o.getInt("build"), o.optString("date").ifBlank { null }, strings(o.getJSONArray("changes")))
        }
    } catch (e: Exception) {
        null
    }

    /** The build number of the installed Lite Phone (0 for a local build). */
    fun installedBuild(): Int = BuildConfig.VERSION_NAME.removePrefix("build ").toIntOrNull() ?: 0
}
