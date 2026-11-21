package app.xiaoweiba.ui

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.collect.has

/** Permission checks + where to send the user for each one. */
object Perms {
    fun a11y(c: Context) = A11yState.isEnabledInSettings(c)
    fun location(c: Context) = c.has(Manifest.permission.ACCESS_FINE_LOCATION) || c.has(Manifest.permission.ACCESS_COARSE_LOCATION)
    fun calendar(c: Context) = c.has(Manifest.permission.READ_CALENDAR)
    fun notificationAccess(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    fun usage(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }
    fun postNotifications(c: Context) = Build.VERSION.SDK_INT < 33 || c.has(Manifest.permission.POST_NOTIFICATIONS)
    fun batteryUnrestricted(c: Context) = c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) ?: true

    private fun open(c: Context, i: Intent) {
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { c.startActivity(appDetails(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    fun appDetails(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))
    fun openA11y(c: Context) = open(c, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    fun openAppDetails(c: Context) = open(c, appDetails(c))
    fun openNotificationAccess(c: Context) = open(c, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    fun openUsage(c: Context) = open(c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    fun openBattery(c: Context) = open(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.packageName)))
}
