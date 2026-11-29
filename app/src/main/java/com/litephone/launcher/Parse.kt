package com.litephone.launcher

import java.util.Locale

/** Small text parsers with no Android parts, so they can be unit-tested on a computer. */
object Parse {
    /** "timer 10" / "timer 90s" / "timer 1h" → (seconds, label). */
    fun timer(lower: String): Pair<Int, String>? {
        val m = Regex("""^timer\s+(\d{1,4})\s*(s|sec|secs|m|min|mins|h|hr|hrs)?$""").find(lower) ?: return null
        val n = m.groupValues[1].toInt()
        if (n == 0) return null
        val unit = m.groupValues[2]
        return when {
            unit.startsWith("s") -> n to "$n sec"
            unit.startsWith("h") -> n * 3600 to "$n h"
            else -> n * 60 to "$n min"
        }
    }

    /** "alarm 7:30" / "alarm 7am" / "alarm 19:45" → (hour, minute, "7:30 AM"). */
    fun alarm(lower: String): Triple<Int, Int, String>? {
        val m = Regex("""^alarm\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""").find(lower) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ampm = m.groupValues[3]
        if (ampm.isNotEmpty() && hour !in 1..12) return null
        when (ampm) {
            "pm" -> if (hour < 12) hour += 12
            "am" -> if (hour == 12) hour = 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        val shown = String.format(Locale.US, "%d:%02d %s", if (hour % 12 == 0) 12 else hour % 12, minute, if (hour < 12) "AM" else "PM")
        return Triple(hour, minute, shown)
    }

    /** Release asset names can use * as a wildcard, e.g. "StatReview-*.apk". */
    fun assetMatches(name: String, pattern: String): Boolean =
        if ('*' !in pattern) name == pattern
        else Regex(pattern.split('*').joinToString(".*") { Regex.escape(it) }).matches(name)
}
