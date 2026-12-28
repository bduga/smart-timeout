package com.ljug.power_central.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.ljug.power_central.R
import com.ljug.power_central.service.ScreenTimeoutService.Companion.CHANNEL_ID

/**
 * Whether the service's notification is visible, read from Android rather than stored.
 *
 * Android always shows a foreground service's notification unless the user has blocked it, so
 * the app cannot hide it itself: it can only open the right settings page.
 */
class NotificationAccess(private val context: Context) {

    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun isVisible(): Boolean = hasPermission() &&
        notificationManager.areNotificationsEnabled() &&
        notificationManager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Safe to call repeatedly: Android keeps the user's own channel settings. */
    fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    /** The channel page if the app may post at all, since blocking there does not kill the app. */
    fun settingsIntent(): Intent =
        if (hasPermission() && notificationManager.areNotificationsEnabled()) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    companion object {
        /** Sent by Android (9+) when the user blocks or unblocks the app or one of its channels. */
        val CHANGE_ACTIONS = listOf(
            "android.app.action.APP_BLOCK_STATE_CHANGED",
            "android.app.action.NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED"
        )
    }
}
