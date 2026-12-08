package com.litephone.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/**
 * Watches which app comes to the front. If it isn't allowed, sends the phone
 * straight back to the Lite Phone home screen. This catches every way of
 * opening an app: notifications, links, voice assistants, edge panels, etc.
 */
class GuardService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { enforceCurrentApp() }
    private val scanSettings = Runnable { scanPending = false; checkSettingsPage() }
    private var scanPending = false
    private val checkWeb = Runnable { webPending = false; checkBrowserPage() }
    private var webPending = false
    private var siteBacks = 0
    private var lastSiteBlockAt = 0L
    // YouTube time: counted every few seconds while it's on screen.
    private var ytSince = 0L
    private val ytTick = object : Runnable {
        override fun run() { countYoutube() }
    }
    private var lastToastAt = 0L
    private var settingsBacks = 0
    private var lastSettingsBlockAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this)
        scheduleRecheck()
    }

    override fun onDestroy() {
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    /** Settings changed (locked, unlocked, allow list edited): re-check right away. */
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        scheduleRecheck()
    }

    private fun scheduleRecheck() {
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, 300)
        // When a temporary unlock or web pass runs out, close whatever is open.
        for (remaining in listOf(Policy.pauseRemainingMs(this), WebPass.remainingMs(this))) {
            if (remaining > 0) handler.postDelayed(recheck, remaining + 500)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString()
        if (!Policy.isEnforcing(this)) return

        // Settings is allowed, but the pages that could switch Lite Phone off are not.
        if (pkg == Policy.SETTINGS && Policy.isAllowed(this, pkg, cls)) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                // A new page: look at it soon.
                handler.removeCallbacks(scanSettings)
                scanPending = true
                handler.postDelayed(scanSettings, 150)
            } else if (!scanPending) {
                // Content changes fire constantly while scrolling: scan at most
                // every half second instead of after every one.
                scanPending = true
                handler.postDelayed(scanSettings, 500)
            }
            return
        }
        // Browsers: check which site is open (blocked sites, YouTube time).
        if (WebRules.browsersOpen(this) && pkg in WebPass.browsers(this)) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                handler.removeCallbacks(checkWeb)
                webPending = true
                handler.postDelayed(checkWeb, 250)
            } else if (!webPending) {
                webPending = true
                handler.postDelayed(checkWeb, 700)
            }
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (pkg == WebRules.YOUTUBE_APP && Policy.isAllowed(this, pkg, cls)) startYoutube()
        if (Policy.isAllowed(this, pkg, cls)) return
        // Only act on real app screens, not small overlays or pop-ups.
        if (isActivity(pkg, cls) || activeAppPackage() == pkg) block(pkg)
    }

    private fun enforceCurrentApp() {
        if (!Policy.isEnforcing(this)) return
        val pkg = activeAppPackage() ?: return
        if (!Policy.isAllowed(this, pkg, null)) block(pkg)
    }

    /**
     * Any Settings page showing Lite Phone (app info, accessibility, Home app,
     * device admin, battery sleeping lists, search results...) or the developer
     * options gets backed out of.
     */
    private fun checkSettingsPage() {
        if (!Policy.isEnforcing(this)) return
        // An update's confirmation can open "Install unknown apps" in Settings; don't back out of it.
        if (Policy.installerWindowActive(this)) return
        val list = try {
            windows
        } catch (e: Exception) {
            return
        }
        val locked = list.any { w ->
            val root = w.root
            w.type == AccessibilityWindowInfo.TYPE_APPLICATION && root != null &&
                root.packageName?.toString() == Policy.SETTINGS &&
                Policy.LOCKED_SETTINGS_TEXT.any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }
        }
        if (!locked) {
            settingsBacks = 0
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSettingsBlockAt > 5000) settingsBacks = 0
        lastSettingsBlockAt = now
        settingsBacks++
        if (settingsBacks <= 3) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } else {
            settingsBacks = 0
            goHome()
        }
        toast("That part of Settings is locked")
        handler.removeCallbacks(scanSettings)
        scanPending = true
        handler.postDelayed(scanSettings, 600)
    }

    // ---- Sites in the browser ----

    private fun activeWindowRoot(): android.view.accessibility.AccessibilityNodeInfo? {
        val list = try { windows } catch (e: Exception) { return null }
        for (w in list) {
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive || w.isFocused)) return w.root
        }
        return null
    }

    /** Host of the site in the browser on screen, or null if no browser is in front. */
    private fun browserHost(): String? {
        val root = activeWindowRoot() ?: return null
        val pkg = root.packageName?.toString() ?: return null
        if (pkg !in WebPass.browsers(this)) return null
        return WebRules.currentHost(root, pkg)
    }

    private fun checkBrowserPage() {
        if (!Policy.isEnforcing(this) || !WebRules.browsersOpen(this)) return
        val host = browserHost() ?: return
        when {
            WebRules.isBlockedHost(this, host) -> blockSite("${siteName(host)} is blocked on Lite Phone")
            WebRules.isYoutubeHost(host) ->
                if (WebRules.youtubeLeftMs(this) <= 0) blockSite(WebRules.youtubeLeftText(this)) else startYoutube()
        }
    }

    private fun siteName(host: String) =
        host.removePrefix("m.").substringBeforeLast('.').substringAfterLast('.').replaceFirstChar { it.uppercase() }

    /** Back out of the page; if the site keeps coming back, go home. */
    private fun blockSite(msg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSiteBlockAt > 5000) siteBacks = 0
        lastSiteBlockAt = now
        siteBacks++
        if (siteBacks <= 2) performGlobalAction(GLOBAL_ACTION_BACK) else { siteBacks = 0; goHome() }
        toast(msg)
        handler.removeCallbacks(checkWeb)
        webPending = true
        handler.postDelayed(checkWeb, 800)
    }

    // ---- YouTube allowance ----

    private fun onYoutubeNow(): Boolean {
        val screenOn = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        if (!screenOn) return false
        if (activeAppPackage() == WebRules.YOUTUBE_APP) return true
        return browserHost()?.let { WebRules.isYoutubeHost(it) } == true
    }

    private fun startYoutube() {
        if (WebRules.youtubeLimitMinutes(this) < 0) return
        if (ytSince != 0L) return
        ytSince = SystemClock.elapsedRealtime()
        toast(WebRules.youtubeLeftText(this))
        handler.removeCallbacks(ytTick)
        handler.postDelayed(ytTick, 10_000)
    }

    private fun countYoutube() {
        if (ytSince == 0L) return
        val now = SystemClock.elapsedRealtime()
        WebRules.addYoutubeMs(this, now - ytSince)
        if (!Policy.isEnforcing(this) || !onYoutubeNow()) { ytSince = 0L; return }
        ytSince = now
        if (WebRules.youtubeLeftMs(this) <= 0) {
            ytSince = 0L
            if (activeAppPackage() == WebRules.YOUTUBE_APP) block(WebRules.YOUTUBE_APP)
            else blockSite(WebRules.youtubeLeftText(this))
            return
        }
        handler.postDelayed(ytTick, 10_000)
    }

    @Suppress("DEPRECATION")
    private fun isActivity(pkg: String, cls: String?): Boolean {
        if (cls.isNullOrEmpty()) return false
        return try {
            packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Package of the full app window the user is looking at, if any. */
    private fun activeAppPackage(): String? {
        val list = try {
            windows
        } catch (e: Exception) {
            return null
        }
        for (w in list) {
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive || w.isFocused)) {
                return w.root?.packageName?.toString()
            }
        }
        return null
    }

    private fun block(pkg: String) {
        BlockLog.record(this, pkg)
        goHome()
        toast(if (pkg == WebRules.YOUTUBE_APP) WebRules.youtubeLeftText(this) else "${labelOf(pkg)} isn't allowed on Lite Phone")
        // Some apps open a second screen right after the first; catch that too.
        handler.postDelayed(recheck, 800)
    }

    private fun goHome() {
        if (Policy.isDefaultHome(this)) performGlobalAction(GLOBAL_ACTION_HOME)
        try {
            startActivity(
                Intent(this, LauncherActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        } catch (e: Exception) { }
    }

    private fun toast(msg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToastAt > 3000) {
            lastToastAt = now
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun labelOf(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        "That app"
    }
}
