package com.litephone.launcher

import android.app.Activity
import android.content.Intent
import android.widget.TextView
import android.widget.Toast

/** The weather by the clock: showing it, refreshing it, and what a tap does. */
class WeatherPanel(
    private val activity: Activity,
    val wxMain: TextView,
    val wxDetail: TextView,
    private val reqLocation: Int,
) {

    fun show() {
        if (!Weather.enabled(activity)) return
        val now = Weather.cached(activity)
        if (now == null) {
            wxMain.text = ""
            wxDetail.text = if (Weather.needsSetup(activity)) "Tap for weather" else ""
            return
        }
        val (icon, words) = Weather.describe(now.code, now.isDay)
        wxMain.text = "$icon ${now.temp}°"
        val place = if (now.place.isNotBlank()) "\n${now.place}" else ""
        wxDetail.text = "$words · H ${now.hi}° L ${now.lo}°$place"
    }

    fun load(force: Boolean = false) {
        Weather.refresh(activity, force) { _, err ->
            if (activity.isFinishing || activity.isDestroyed) return@refresh
            if (err != null && Weather.cached(activity) == null) {
                wxMain.text = ""
                wxDetail.text = if (err == "setup") "Tap for weather" else err
            } else {
                show()
            }
        }
    }

    /** Tap: set up weather if needed; otherwise refresh it and open a weather app. */
    fun onTap() {
        if (Weather.needsSetup(activity)) {
            if (Weather.usesCity(activity)) {
                activity.startActivity(Intent(activity, CustomizeActivity::class.java))
            } else {
                activity.requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), reqLocation)
            }
            return
        }
        load(force = true)
        val app = Weather.WEATHER_APPS.firstNotNullOfOrNull { activity.packageManager.getLaunchIntentForPackage(it) }
            ?: Policy.allowedEntries(activity).firstOrNull { it.label.contains("weather", ignoreCase = true) }?.intent
        if (app != null) {
            activity.startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            Toast.makeText(activity, "Updating weather… (install Samsung Weather for the full forecast)", Toast.LENGTH_SHORT).show()
        }
    }
}
