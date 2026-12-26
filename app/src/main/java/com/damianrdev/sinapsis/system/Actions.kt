package com.damianrdev.sinapsis.system

import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.damianrdev.sinapsis.data.GestureAction
import com.damianrdev.sinapsis.settings.SettingsActivity

const val GOOGLE = "com.google.android.googlequicksearchbox"

object Actions {
    fun start(ctx: Context, vararg candidates: Intent): Boolean {
        for (i in candidates) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
        return false
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun shade(ctx: Context, quick: Boolean) {
        runCatching {
            Class.forName("android.app.StatusBarManager").getMethod(if (quick) "expandSettingsPanel" else "expandNotificationsPanel")
                .invoke(ctx.getSystemService("statusbar"))
        }
    }

    fun googleSearch(ctx: Context) = start(ctx,
        Intent("android.search.action.GLOBAL_SEARCH").setPackage(GOOGLE),
        Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE), Intent(Intent.ACTION_WEB_SEARCH))

    fun voice(ctx: Context) = start(ctx, Intent("android.speech.action.WEB_SEARCH").setPackage(GOOGLE), Intent(Intent.ACTION_VOICE_COMMAND))
    fun lens(ctx: Context) = start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("google://lens")).setPackage(GOOGLE), Intent(Intent.ACTION_VIEW, Uri.parse("https://lens.google.com")))
    fun aiMode(ctx: Context) = start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?udm=50")).setPackage(GOOGLE), Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?udm=50")))
    fun webSearch(ctx: Context, q: String) = start(ctx, Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q), Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
    fun storeSearch(ctx: Context, q: String) = start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))))

    fun run(ctx: Context, a: GestureAction, openSearch: () -> Unit) {
        when (a) {
            GestureAction.NONE -> Unit
            GestureAction.NOTIFICATIONS -> shade(ctx, false)
            GestureAction.QUICK_SETTINGS -> shade(ctx, true)
            GestureAction.SEARCH -> openSearch()
            GestureAction.SETTINGS -> settings(ctx)
            GestureAction.ASSISTANT -> start(ctx, Intent(Intent.ACTION_VOICE_COMMAND))
        }
    }

    fun settings(ctx: Context) = start(ctx, Intent(ctx, SettingsActivity::class.java))
    fun wallpaperPicker(ctx: Context) = start(ctx, Intent(Intent.ACTION_SET_WALLPAPER).setPackage("com.google.android.apps.wallpaper"), Intent(Intent.ACTION_SET_WALLPAPER))
    fun notificationAccess(ctx: Context) = start(ctx,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotificationDots::class.java).flattenToString()),
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    fun isDefaultHome(ctx: Context) = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    fun requestHome(ctx: Context): Intent = ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)
}
