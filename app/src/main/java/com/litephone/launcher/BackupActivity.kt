package com.litephone.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves Lite Phone's settings to a file (Drive, Downloads...) and loads them back,
 * e.g. after a reinstall or on a new phone. The passcode, tokens and locked state
 * are never saved. Allowed apps and web pass rules are only restored from the
 * passcode menu.
 */
class BackupActivity : Activity() {

    companion object {
        private const val REQ_SAVE = 1
        private const val REQ_LOAD = 2
        private const val EXTRA_ADMIN = "admin"

        fun open(ctx: Context, admin: Boolean = false) =
            ctx.startActivity(Intent(ctx, BackupActivity::class.java).putExtra(EXTRA_ADMIN, admin))

        // Look, arrangement, dock, weather and agenda: anyone can restore these.
        private val SAFE_PREFIXES = listOf(
            "look_", "category:", "category_order", "custom_categories", "dock_mode", "dock_fixed",
            "wx_on", "wx_mode", "wx_unit", "wx_city", "canvas_domain",
        )
        // What apps are allowed: passcode only.
        private val ADMIN_KEYS = setOf(
            "allowed", "defaults_version", "settings_added_v2", "more_apps",
            "webpass_enabled", "webpass_minutes", "webpass_per_day", "webpass_store",
        )

        fun isSafe(key: String) = SAFE_PREFIXES.any { key.startsWith(it) }
        fun isAdmin(key: String) = key in ADMIN_KEYS

        fun export(ctx: Context): String {
            val prefs = JSONObject()
            for ((k, v) in Prefs.get(ctx).all) {
                if (!isSafe(k) && !isAdmin(k)) continue
                val (t, value) = when (v) {
                    is String -> "s" to v
                    is Boolean -> "b" to v
                    is Int -> "i" to v
                    is Long -> "l" to v
                    is Float -> "f" to v.toDouble()
                    is Set<*> -> "S" to org.json.JSONArray(v.map { it.toString() })
                    else -> continue
                }
                prefs.put(k, JSONObject().put("t", t).put("v", value))
            }
            return JSONObject()
                .put("app", "litephone")
                .put("format", 1)
                .put("saved", System.currentTimeMillis())
                .put("prefs", prefs)
                .toString(2)
        }

        /** Returns (restored, skipped-for-passcode) counts. */
        fun import(ctx: Context, text: String, admin: Boolean): Pair<Int, Int> {
            val json = JSONObject(text)
            require(json.optString("app") == "litephone") { "Not a Lite Phone backup" }
            val prefs = json.getJSONObject("prefs")
            val ed = Prefs.get(ctx).edit()
            var done = 0
            var skipped = 0
            for (k in prefs.keys()) {
                when {
                    isSafe(k) -> {}
                    isAdmin(k) -> if (!admin) { skipped++; continue }
                    else -> continue
                }
                val o = prefs.getJSONObject(k)
                when (o.getString("t")) {
                    "s" -> ed.putString(k, o.getString("v"))
                    "b" -> ed.putBoolean(k, o.getBoolean("v"))
                    "i" -> ed.putInt(k, o.getInt("v"))
                    "l" -> ed.putLong(k, o.getLong("v"))
                    "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                    "S" -> o.getJSONArray("v").let { a -> ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    else -> continue
                }
                done++
            }
            ed.commit()
            Ui.ACCENT = Look.accent(ctx)
            Theme.invalidate()
            return done to skipped
        }
    }

    private val admin get() = intent.getBooleanExtra(EXTRA_ADMIN, false) && (AdminSession.valid() || !Prefs.isArmed(this))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val c = Ui.column(this).apply {
            val p = Ui.dp(this@BackupActivity, 24)
            setPadding(p, p, p, p)
        }
        c.addView(Ui.text(this, "Back up settings", 28f, bold = true))
        c.addView(Ui.text(
            this,
            "Saves your look, categories, app order, dock, weather city and allowed apps to a file " +
                "(choose Drive to keep it off the phone). The passcode, saved tokens and photo wallpaper aren't included.",
            15f, Ui.MUTED
        ), Ui.lp(this, 8))
        c.addView(Ui.button(this, "Save a backup", Ui.SURFACE, Ui.ACCENT) { save() }, Ui.lp(this, 24))
        c.addView(Ui.button(this, "Restore from a backup", Ui.SURFACE, Ui.ACCENT) { load() }, Ui.lp(this, 12))
        c.addView(Ui.text(
            this,
            if (admin) "Restoring here also brings back the allowed apps and web pass rules."
            else "Restoring here brings back the look and arrangement. Allowed apps and web pass rules are " +
                "restored only from the passcode menu.",
            13f, Ui.MUTED
        ), Ui.lp(this, 10))
        c.addView(Ui.button(this, "Done", Ui.BG, Ui.MUTED) { finish() }, Ui.lp(this, 24))
        Ui.showScrolling(this, c)
    }

    private fun save() {
        val name = "lite-phone-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"
        startPicker(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), REQ_SAVE)
    }

    private fun load() = startPicker(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_LOAD
    )

    private fun startPicker(i: Intent, req: Int) {
        try {
            startActivityForResult(i, req)
        } catch (e: Exception) {
            toast("Couldn't open the file picker")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            when (requestCode) {
                REQ_SAVE -> {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(export(this).toByteArray()) }
                    toast("Backup saved")
                }
                REQ_LOAD -> {
                    val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    val (done, skipped) = import(this, text, admin)
                    toast(if (skipped > 0) "Restored $done settings. Allowed apps need the passcode menu."
                        else "Restored $done settings")
                }
            }
        } catch (e: Exception) {
            toast(if (requestCode == REQ_LOAD) "That file isn't a Lite Phone backup" else "Couldn't save the backup")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
