package com.litephone.launcher

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Browsers stay open all the time, but some sites are blocked and YouTube
 * (the app and the website together) has a daily allowance. The passcode
 * holder can change all of it in the passcode menu.
 */
object WebRules {
    private const val K_OPEN = "web_open"            // browsers always allowed
    private const val K_BLOCKED = "web_blocked"      // comma-separated domains
    private const val K_YT_LIMIT = "yt_limit_min"    // -1 = no limit, 0 = blocked
    private const val K_YT_DAY = "yt_day"
    private const val K_YT_MS = "yt_ms"

    const val YOUTUBE_APP = "com.google.android.youtube"
    val YOUTUBE_SITES = listOf("youtube.com", "youtu.be", "youtube-nocookie.com")
    val DEFAULT_BLOCKED = listOf("instagram.com", "facebook.com", "fb.com", "fb.watch", "messenger.com")

    // ---- Settings ----

    fun browsersOpen(ctx: Context) = Prefs.get(ctx).getBoolean(K_OPEN, true)
    fun setBrowsersOpen(ctx: Context, on: Boolean) = Prefs.get(ctx).edit().putBoolean(K_OPEN, on).apply()

    fun blockedSites(ctx: Context): List<String> =
        (Prefs.get(ctx).getString(K_BLOCKED, null) ?: DEFAULT_BLOCKED.joinToString(","))
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Takes what the passcode holder typed: one site per line or comma-separated, links are fine. */
    fun setBlockedSites(ctx: Context, text: String) {
        val sites = text.split(',', '\n', ' ').mapNotNull { hostOf(it) }.distinct()
        Prefs.get(ctx).edit().putString(K_BLOCKED, sites.joinToString(",")).apply()
    }

    fun youtubeLimitMinutes(ctx: Context) = Prefs.get(ctx).getInt(K_YT_LIMIT, 60)

    // Christmas break: an extra hour a day, Dec 22, 2026 to Jan 12, 2027 (classes start Jan 13). Ends on its own.
    private val BONUS_FROM = java.time.LocalDate.of(2026, 12, 22)
    private val BONUS_TO = java.time.LocalDate.of(2027, 1, 12)
    private const val BONUS_MINUTES = 60

    fun bonusMinutesToday(): Int {
        val today = java.time.LocalDate.now()
        return if (!today.isBefore(BONUS_FROM) && !today.isAfter(BONUS_TO)) BONUS_MINUTES else 0
    }

    /** Today's YouTube minutes: the passcode holder's limit plus any holiday bonus. */
    fun youtubeMinutesToday(ctx: Context): Int {
        val limit = youtubeLimitMinutes(ctx)
        return if (limit > 0) limit + bonusMinutesToday() else limit
    }
    fun setYoutubeLimitMinutes(ctx: Context, m: Int) = Prefs.get(ctx).edit().putInt(K_YT_LIMIT, m).apply()

    // ---- YouTube allowance ----

    private fun today() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    // Kept apart from the main settings: it's written every few seconds while YouTube is
    // on, and the main settings file wakes the blocker up on every change.
    private fun counters(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("lite_counters", Context.MODE_PRIVATE)

    fun youtubeUsedMs(ctx: Context): Long {
        val sp = counters(ctx)
        return if (sp.getString(K_YT_DAY, null) == today()) sp.getLong(K_YT_MS, 0L) else 0L
    }

    fun addYoutubeMs(ctx: Context, ms: Long) {
        if (ms <= 0) return
        counters(ctx).edit().putString(K_YT_DAY, today()).putLong(K_YT_MS, youtubeUsedMs(ctx) + ms).apply()
    }

    /** Milliseconds of YouTube left today; Long.MAX_VALUE when there's no limit. */
    fun youtubeLeftMs(ctx: Context): Long {
        val limit = youtubeMinutesToday(ctx)
        if (limit < 0) return Long.MAX_VALUE
        return (limit * 60_000L - youtubeUsedMs(ctx)).coerceAtLeast(0L)
    }

    fun youtubeLeftText(ctx: Context): String {
        val limit = youtubeLimitMinutes(ctx)
        return when {
            limit < 0 -> "No YouTube limit"
            limit == 0 -> "YouTube is blocked"
            else -> {
                val left = youtubeLeftMs(ctx)
                val bonus = if (bonusMinutesToday() > 0) " (with the Christmas-break hour)" else ""
                if (left <= 0) "YouTube is done for today" else "YouTube: ${Ui.formatDuration(left)} left today$bonus"
            }
        }
    }

    // ---- Sites ----

    /** "https://m.Facebook.com/x" → "m.facebook.com"; null if it doesn't look like a web address. */
    fun hostOf(text: String): String? {
        var t = text.trim().lowercase(Locale.US)
        if (t.isEmpty()) return null
        t = t.substringAfter("://")
        t = t.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        t = t.removePrefix("www.")
        if (!t.contains('.') || t.contains(' ') || t.endsWith('.')) return null
        return t
    }

    private fun matches(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    fun isBlockedHost(ctx: Context, host: String) = blockedSites(ctx).any { matches(host, it) }
    fun isYoutubeHost(host: String) = YOUTUBE_SITES.any { matches(host, it) }

    // ---- Reading the address bar ----

    private val URL_BAR_IDS = listOf(
        "url_bar",                              // Chrome, Brave, Edge, Vivaldi, Kiwi
        "location_bar_edit_text",               // Samsung Internet
        "mozac_browser_toolbar_url_view",       // Firefox
        "mozac_browser_toolbar_edit_url_view",
        "omnibarTextInput",                     // DuckDuckGo
        "url_field",                            // Opera
        "search_box", "address_bar_edit_text",
    )

    /**
     * The site shown in a browser's address bar, or null if it can't be read
     * (or the address bar is being typed in).
     */
    fun currentHost(root: AccessibilityNodeInfo, pkg: String): String? {
        for (id in URL_BAR_IDS) {
            val nodes = try { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") } catch (e: Exception) { null }
            nodes?.firstOrNull()?.let { node -> return hostFromBar(node) }
        }
        // Unknown browser: look for an address-bar-like field near the top.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < 400) {
            val n = queue.removeFirst()
            seen++
            val id = n.viewIdResourceName?.lowercase() ?: ""
            if (("url" in id || "address" in id || "location" in id || "omnibox" in id) && n.text != null) {
                return hostFromBar(n)
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return null
    }

    private fun hostFromBar(node: AccessibilityNodeInfo): String? {
        if (node.isFocused) return null // being typed in
        return hostOf(node.text?.toString() ?: return null)
    }
}
