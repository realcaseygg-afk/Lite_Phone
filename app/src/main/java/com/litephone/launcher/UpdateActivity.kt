package com.litephone.launcher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** "Updates": checks Lite Phone and your own apps, or installs from a file. No passcode needed. */
class UpdateActivity : Activity() {

    private val PICK_APK = 3

    /** One line per app after a check. */
    private class Row(val name: String, val status: String, val candidate: Updater.Candidate?, val ok: Boolean)

    private var rows: List<Row> = emptyList()
    private var tab = 0 // 0 = Updates, 1 = Version history
    private var history: List<VersionHistory.Entry>? = null
    private var historyError: String? = null
    private var historyLoading = false
    private var checking = false
    private lateinit var note: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) // the token field
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val c = Ui.column(this).apply {
            val p = Ui.dp(this@UpdateActivity, 24)
            setPadding(p, p, p, p)
        }
        c.addView(Ui.text(this, "Updates", 28f, bold = true))
        c.addView(Ui.text(this, "Lite Phone ${BuildConfig.VERSION_NAME} and your own apps.", 16f, Ui.MUTED), Ui.lp(this, 8))

        // Tabs
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Updates", "Version history").forEachIndexed { i, label ->
            val on = i == tab
            tabs.addView(Ui.button(this, label, if (on) Ui.ACCENT else Ui.SURFACE, if (on) Ui.BG else Ui.FG) {
                if (tab != i) { tab = i; render() }
            }.apply { textSize = 15f }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i == 0) rightMargin = Ui.dp(this@UpdateActivity, 8)
            })
        }
        c.addView(tabs, Ui.lp(this, 16))

        if (tab == 1) {
            renderHistory(c)
            c.addView(Ui.button(this, "Back", Ui.BG, Ui.MUTED) { finish() }, Ui.lp(this, 24))
            Ui.showScrolling(this, c)
            return
        }

        if (!Updater.canInstall(this)) {
            c.addView(Ui.text(
                this,
                "Updates aren't allowed yet. The passcode holder turns this on once: " +
                    "🔒 Passcode menu → Protection checklist → Allow Lite Phone to update itself.",
                15f, Ui.WARN
            ), Ui.lp(this, 16))
        }

        c.addView(Ui.button(this, if (checking) "Checking…" else "Check for updates", Ui.ACCENT, Ui.BG) { checkAll() }, Ui.lp(this, 20))
        note = Ui.text(this, "", 14f, Ui.MUTED)
        c.addView(note, Ui.lp(this, 6))

        val waiting = Updater.readyNames(this)
        if (rows.isEmpty() && waiting.isNotEmpty() && !checking) {
            c.addView(Ui.text(this, "The daily check found: ${waiting.joinToString(", ")}. Tap Check to get them.", 15f, Ui.ACCENT), Ui.lp(this, 10))
        }
        for (r in rows) c.addView(rowView(r), Ui.lp(this, 10))
        val updates = rows.mapNotNull { it.candidate }.filter { !it.isNew }
        if (updates.size > 1) {
            c.addView(Ui.button(this, "Update all (${updates.size})", Ui.SURFACE, Ui.ACCENT) {
                if (!Updater.canInstall(this)) {
                    Toast.makeText(this, "Updates aren't allowed yet. See the note at the top.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Installing ${updates.size} updates, Lite Phone last…", Toast.LENGTH_SHORT).show()
                    Updater.installAll(this, updates)
                }
            }, Ui.lp(this, 12))
        } else if (rows.any { it.candidate != null } && rows.any { it.candidate?.pkg == packageName }) {
            c.addView(Ui.text(this, "Tip: install your other apps first. Lite Phone restarts when it updates.", 13f, Ui.MUTED), Ui.lp(this, 6))
        }

        val auto = Updater.autoCheck(this)
        c.addView(Ui.button(this, if (auto) "Daily check on Wi-Fi: on" else "Daily check on Wi-Fi: off", Ui.SURFACE, if (auto) Ui.FG else Ui.MUTED) {
            Updater.setAutoCheck(this, !auto); render()
        }, Ui.lp(this, 20))
        c.addView(Ui.text(this, "Once a day on Wi-Fi, looks for updates and puts a dot on \u2699 Settings. Nothing installs without you.", 13f, Ui.MUTED), Ui.lp(this, 6))

        c.addView(Ui.button(this, "Install from a file", Ui.SURFACE, Ui.FG) { pickFile() }, Ui.lp(this, 20))
        c.addView(Ui.text(
            this,
            "Takes an APK saved in Drive, OneDrive, email or Downloads. It must be an update to an app " +
                "you already have, signed with the same key.",
            13f, Ui.MUTED
        ), Ui.lp(this, 6))

        tokenSection(c)

        c.addView(Ui.button(this, "Back", Ui.BG, Ui.MUTED) { finish() }, Ui.lp(this, 24))
        Ui.showScrolling(this, c)
    }

    private fun renderHistory(c: LinearLayout) {
        val list = history ?: VersionHistory.cached(this)
        if (history == null && !historyLoading) loadHistory()
        if (list == null) {
            c.addView(Ui.text(this, historyError ?: "Loading the version history…", 15f, if (historyError != null) Ui.WARN else Ui.MUTED), Ui.lp(this, 20))
            if (historyError != null) c.addView(Ui.smallButton(this, "Try again") { historyError = null; loadHistory() }, Ui.lp(this, 8))
            return
        }
        val mine = VersionHistory.installedBuild()
        val newest = list.maxOfOrNull { it.build } ?: 0
        c.addView(Ui.text(
            this,
            when {
                mine == 0 -> "Every build of Lite Phone, newest first."
                mine >= newest -> "You have the newest build ($mine)."
                else -> "You have build $mine. Newer builds are marked \u2605 \u2014 get them on the Updates tab."
            },
            14f, Ui.MUTED
        ), Ui.lp(this, 16))
        for (e in list) {
            val title = "Build ${e.build}" + (if (e.date != null) "  \u00B7  ${e.date}" else "") +
                when {
                    e.build == mine -> "   (installed)"
                    mine in 1 until e.build -> "   \u2605 new"
                    else -> ""
                }
            val card = Ui.column(this).apply {
                val pad = Ui.dp(this@UpdateActivity, 14)
                setPadding(pad, pad - 2, pad, pad)
                background = Ui.rounded(if (e.build == mine) Ui.CHIP else Ui.SURFACE, Ui.dp(this@UpdateActivity, 14).toFloat())
                addView(Ui.text(this@UpdateActivity, title, 16f, if (e.build == mine) Ui.ACCENT else Ui.FG, bold = true))
                for (change in e.changes) {
                    addView(Ui.text(this@UpdateActivity, "\u2022  $change", 14.5f,
                        if (change.contains("crash", ignoreCase = true) && change.startsWith("Has")) Ui.WARN else Ui.MUTED),
                        Ui.lp(this@UpdateActivity, 4))
                }
            }
            c.addView(card, Ui.lp(this, 10))
        }
    }

    private fun loadHistory() {
        historyLoading = true
        Thread {
            val (list, err) = try {
                VersionHistory.load(this) to null
            } catch (e: Exception) {
                null to (e.message ?: "Couldn't load the version history.")
            }
            runOnUiThread {
                historyLoading = false
                if (list != null) history = list
                historyError = err
                if (!isDestroyed && tab == 1) render()
            }
        }.start()
    }

    private fun rowView(r: Row): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = Ui.column(this).apply {
            addView(Ui.text(this@UpdateActivity, r.name, 17f, bold = true))
            addView(Ui.text(this@UpdateActivity, r.status, 14f, if (r.ok) Ui.MUTED else Ui.WARN))
        }
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val cand = r.candidate
        if (cand != null) {
            row.addView(Ui.smallButton(this, if (cand.isNew) "Install" else "Update") { install(cand) })
        }
        return row
    }

    private fun tokenSection(c: LinearLayout) {
        c.addView(Ui.text(this, "GITHUB ACCESS FOR PRIVATE REPOS", 13f, Ui.MUTED, bold = true), Ui.lp(this, 32))
        val has = Updater.token(this) != null
        c.addView(Ui.text(
            this,
            if (has) "✓ A token is saved. It's only sent to GitHub."
            else "Needed only for apps in private repos. On GitHub: Settings → Developer settings → " +
                "Fine-grained tokens → Generate. Pick your app repos, give Contents \"Read-only\", and nothing else.",
            14f, if (has) Ui.GOOD else Ui.MUTED
        ), Ui.lp(this, 6))
        val field = Ui.input(this, "Paste token (github_pat_…)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        c.addView(field, Ui.lp(this, 8))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.smallButton(this, "Save token") {
            val t = field.text.toString().trim()
            if (t.isEmpty()) {
                Toast.makeText(this, "Paste a token first", Toast.LENGTH_SHORT).show()
            } else {
                Updater.setToken(this, t)
                Toast.makeText(this, "Token saved", Toast.LENGTH_SHORT).show()
                render()
            }
        })
        if (has) {
            buttons.addView(Ui.smallButton(this, "Remove token", Ui.MUTED) {
                Updater.setToken(this, null); render()
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = Ui.dp(this@UpdateActivity, 8)
            })
        }
        c.addView(buttons, Ui.lp(this, 8))
    }

    private fun checkAll() {
        if (checking) return
        checking = true
        rows = emptyList()
        render()
        note.text = "Checking Lite Phone and your apps…"
        Thread {
            // Lite Phone comes last, since installing it restarts this screen.
            val out = Updater.checkAll(this).map { Row(it.name, it.status, it.candidate, it.ok) }
            runOnUiThread {
                checking = false
                rows = out
                render()
                val n = out.count { it.candidate != null }
                note.text = if (n == 0) "Everything is up to date." else "$n ready to install."
            }
        }.start()
    }

    private fun install(c: Updater.Candidate) {
        if (!Updater.canInstall(this)) {
            Toast.makeText(this, "Updates aren't allowed yet. See the note at the top.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Installing ${c.label}…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                Updater.install(this, c)
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Install failed: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/vnd.android.package-archive")
        try {
            startActivityForResult(intent, PICK_APK)
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open your files", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (requestCode != PICK_APK || resultCode != RESULT_OK) return
        Thread {
            val row = try {
                val cand = Updater.check(this, Updater.copyFromUri(this, uri), null)
                if (cand == null) Row("That file", "It isn't newer than what you have.", null, true)
                else Row(cand.label, "Update ready: version ${cand.versionName}", cand, true)
            } catch (e: Exception) {
                Row("That file", e.message ?: "Couldn't use that file.", null, false)
            }
            runOnUiThread { rows = listOf(row); render() }
        }.start()
    }
}
