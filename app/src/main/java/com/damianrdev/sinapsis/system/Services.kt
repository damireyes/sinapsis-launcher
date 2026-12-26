package com.damianrdev.sinapsis.system

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateMapOf

/** Sólo cuenta notificaciones por app para dibujar el punto; no lee ni guarda su contenido. */
class NotificationDots : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onListenerDisconnected() { counts.clear() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val r = Ranking()
        val fresh = active.filter { n ->
            !n.isOngoing && !n.notification.flags.hasFlag(android.app.Notification.FLAG_GROUP_SUMMARY) &&
                (!currentRanking.getRanking(n.key, r) || r.canShowBadge())
        }.groupingBy { it.packageName }.eachCount()
        counts.keys.retainAll(fresh.keys)
        counts.putAll(fresh)
    }

    private fun Int.hasFlag(f: Int) = this and f != 0

    companion object {
        val counts = mutableStateMapOf<String, Int>()
        fun enabled(ctx: Context) = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?.contains(ComponentName(ctx, NotificationDots::class.java).flattenToString()) == true
    }
}
