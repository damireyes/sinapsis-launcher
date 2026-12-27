package com.damianrdev.sinapsis.ui

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.Toast
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.system.GOOGLE
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val REQ_BIND = 71
private const val REQ_CONFIG = 72

class Widgets(private val activity: LauncherActivity) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(activity)
    private val host = Host(activity)
    private val views = HashMap<Int, AppWidgetHostView>()
    private var pending: Pending? = null

    private class Pending(val id: Int, val info: AppWidgetProviderInfo, val glance: Boolean)
    private class Host(ctx: Context) : AppWidgetHost(ctx, 1024) {
        override fun onCreateView(c: Context, id: Int, info: AppWidgetProviderInfo?) = AppWidgetHostView(c)
    }

    fun start() { runCatching { host.startListening() } }
    fun stop() { runCatching { host.stopListening() } }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    fun view(id: Int): AppWidgetHostView? {
        views[id]?.let { return it }
        val info = info(id) ?: return null
        return runCatching { host.createView(activity, id, info) }.getOrNull()?.also { it.setPadding(0, 0, 0, 0); views[id] = it }
    }

    fun delete(id: Int) { views.remove(id); host.deleteAppWidgetId(id) }

    fun resize(id: Int, wDp: Float, hDp: Float) {
        val v = views[id] ?: return
        v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp)))
    }

    fun spans(info: AppWidgetProviderInfo): Pair<Int, Int> {
        val g = activity.state.geo
        // Android 12+: los proveedores pueden declarar su tamaño directamente en celdas.
        if (info.targetCellWidth > 0 && info.targetCellHeight > 0) return info.targetCellWidth.coerceAtMost(g.cols) to info.targetCellHeight.coerceAtMost(g.rows - 1)
        val w = ceil((info.minWidth + g.gapX) / (g.cellW + g.gapX) - 0.15f).toInt().coerceIn(1, g.cols)
        val h = ceil((info.minHeight + g.gapY) / (g.cellH + g.gapY) - 0.15f).toInt().coerceIn(1, g.rows - 1)
        return w to h
    }

    fun minSpans(info: AppWidgetProviderInfo): Pair<Int, Int> {
        val g = activity.state.geo
        val mw = if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth
        val mh = if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight
        return ((mw + g.gapX) / (g.cellW + g.gapX)).roundToInt().coerceIn(1, g.cols) to ((mh + g.gapY) / (g.cellH + g.gapY)).roundToInt().coerceIn(1, g.rows)
    }

    fun add(info: AppWidgetProviderInfo, glance: Boolean = false) {
        val id = host.allocateAppWidgetId()
        pending = Pending(id, info, glance)
        if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configure()
        else activity.startActivityForResult(
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile), REQ_BIND
        )
    }

    private fun configure() {
        val p = pending ?: return
        val optional = p.info.widgetFeatures.let { it and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0 && it and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0 }
        if (p.info.configure == null || optional || p.glance) return finish()
        launchConfig(p.id).onFailure { cancel(); Toast.makeText(activity, "No se pudo configurar el widget", Toast.LENGTH_SHORT).show() }
    }

    private fun launchConfig(id: Int) = runCatching {
        // Desde Android 14 hay que decir que la pantalla del widget puede abrirse; antes ya venía permitido.
        val o = if (Build.VERSION.SDK_INT < 34) null else ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
            if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
            else @Suppress("DEPRECATION") ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, o?.toBundle())
    }

    fun reconfigure(id: Int) { pending = null; launchConfig(id) }

    private fun finish() {
        val p = pending ?: return
        pending = null
        if (p.glance) { if (Prefs.glanceWidget != -1) delete(Prefs.glanceWidget); Prefs.glanceWidget = p.id; return }
        val s = activity.state
        val (w, h) = spans(p.info)
        val item = s.store.addWidget(p.id, p.info.provider.flattenToString(), s.current, w, h)
        s.showSheet(null); s.closeDrawer()
        if (item.page != s.current) s.goTo(item.page)
        s.resizing = item.id
    }

    private fun cancel() { pending?.let { host.deleteAppWidgetId(it.id) }; pending = null }

    fun onResult(req: Int, res: Int) {
        when (req) {
            REQ_BIND -> if (res == Activity.RESULT_OK) configure() else cancel()
            REQ_CONFIG -> if (pending != null) { if (res == Activity.RESULT_OK) finish() else cancel() }
        }
    }

    /** "De un vistazo" real de Google (fecha, clima y eventos), alojado como widget. */
    fun useGoogleGlance() {
        val p = ComponentName(GOOGLE, "com.google.android.apps.gsa.staticplugins.smartspace.widget.SmartspaceWidgetProvider")
        val info = manager.installedProviders.firstOrNull { it.provider == p }
        if (info == null) Toast.makeText(activity, "La app de Google no ofrece este widget", Toast.LENGTH_SHORT).show() else add(info, glance = true)
    }

    fun dropGoogleGlance() { if (Prefs.glanceWidget != -1) { delete(Prefs.glanceWidget); Prefs.glanceWidget = -1 } }
}
