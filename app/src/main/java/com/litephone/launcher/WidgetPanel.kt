package com.litephone.launcher

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast

/** The app widgets (e.g. Canvas) under the Agenda: showing, adding, resizing and removing them. */
class WidgetPanel(
    private val activity: Activity,
    val box: LinearLayout,
    private val onChanged: () -> Unit,
) {
    companion object {
        const val REQ_BIND_WIDGET = 50
        const val REQ_CONFIGURE_WIDGET = 51
    }

    private val widgetManager = AppWidgetManager.getInstance(activity)
    private val widgetHost = AppWidgetHost(activity.applicationContext, AgendaWidgets.HOST_ID)
    private var pendingWidgetId = -1

    fun start() { try { widgetHost.startListening() } catch (e: Exception) { } }
    fun stop() { try { widgetHost.stopListening() } catch (e: Exception) { } }

    fun render() {
        widgetBox.removeAllViews()
        val widthDp = (activity.resources.displayMetrics.widthPixels / activity.resources.displayMetrics.density).toInt() - 48
        for (id in AgendaWidgets.ids(activity)) {
            val info = widgetManager.getAppWidgetInfo(id)
            if (info == null) {
                AgendaWidgets.remove(activity, id)
                continue
            }
            val hDp = AgendaWidgets.heightDp(activity, id)
            val view = try {
                widgetHost.createView(activity.applicationContext, id, info)
            } catch (e: Exception) {
                continue
            }
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp.toFloat(), hDp.toFloat())))
                } else {
                    @Suppress("DEPRECATION")
                    view.updateAppWidgetSize(null, widthDp, hDp, widthDp, hDp)
                }
            } catch (e: Exception) { }
            widgetBox.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, hDp)).apply {
                bottomMargin = Ui.dp(activity, 10)
            })
        }
    }

    /** Add a widget, or resize / remove one you already have. */
    fun menu() {
        val ids = AgendaWidgets.ids(activity)
        val names = ids.map { id -> widgetManager.getAppWidgetInfo(id)?.let { AgendaWidgets.label(activity, it) } ?: "Widget" }
        val options = listOf("Add a widget…") + names.map { "Change: $it" }
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Agenda widgets")
            .setItems(options.toTypedArray()) { _, which ->
                if (which == 0) pickWidget() else editWidget(ids[which - 1], names[which - 1])
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun editWidget(id: Int, name: String) {
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(name)
            .setItems(arrayOf("Taller", "Shorter", "Remove")) { _, which ->
                when (which) {
                    0 -> AgendaWidgets.resize(activity, id, bigger = true)
                    1 -> AgendaWidgets.resize(activity, id, bigger = false)
                    2 -> {
                        widgetHost.deleteAppWidgetId(id)
                        AgendaWidgets.remove(activity, id)
                    }
                }
                render()
                onChanged()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickWidget() {
        val choices = AgendaWidgets.available(activity)
        if (choices.isEmpty()) {
            Toast.makeText(activity, "None of your allowed apps have widgets.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Add a widget")
            .setItems(choices.map { AgendaWidgets.label(activity, it) }.toTypedArray()) { _, which -> addWidget(choices[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun addWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        if (widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureOrSave(id, info)
        } else {
            // Android asks once whether Lite Phone may show widgets. That screen mentions
            // Lite Phone, so the Settings lock stands down for it.
            pendingWidgetId = id
            Policy.allowInstallerBriefly(activity)
            try {
                activity.startActivityForResult(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider),
                    REQ_BIND_WIDGET
                )
            } catch (e: Exception) {
                widgetHost.deleteAppWidgetId(id)
                pendingWidgetId = -1
                Toast.makeText(activity, "Couldn't add that widget", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Some widgets have their own setup screen (pick a calendar, a course, etc.). */
    private fun configureOrSave(id: Int, info: AppWidgetProviderInfo?) {
        if (info?.configure != null) {
            pendingWidgetId = id
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIGURE_WIDGET, null)
                return
            } catch (e: Exception) { }
        }
        pendingWidgetId = -1
        saveWidget(id)
    }

    private fun saveWidget(id: Int) {
        AgendaWidgets.add(activity, id)
        render()
        onChanged()
    }

    /** Returns true when the result was for a widget. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean {
        if (requestCode != REQ_BIND_WIDGET && requestCode != REQ_CONFIGURE_WIDGET) return false
        val id = pendingWidgetId
        if (id == -1) return true
        pendingWidgetId = -1
        if (resultCode != Activity.RESULT_OK) {
            widgetHost.deleteAppWidgetId(id)
            return true
        }
        if (requestCode == REQ_BIND_WIDGET) configureOrSave(id, widgetManager.getAppWidgetInfo(id)) else saveWidget(id)
        return true
    }
}
