package com.buddy.reminder.overlay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** "Display over other apps" permission (SYSTEM_ALERT_WINDOW) helper. */
object OverlayPermissionHelper {

    private const val PREFS = "jarvis_overlay"
    private const val KEY_ASKED = "asked_once"

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun settingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    /** Opens the system settings page if the permission is missing. Returns true if already granted. */
    fun requestIfNeeded(context: Context): Boolean {
        if (canDrawOverlays(context)) return true
        val intent = settingsIntent(context)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return false
    }

    /** Asks only once automatically (first launch). Later, call [requestIfNeeded] from a Settings toggle. */
    fun requestOnFirstLaunch(context: Context): Boolean {
        if (canDrawOverlays(context)) return true
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED, false)) return false
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        return requestIfNeeded(context)
    }
}
