package com.madebykozo.driftlauncher.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LauncherNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshNotificationCount()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshNotificationCount()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshNotificationCount()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _activeNotificationCount.value = 0
    }

    private fun refreshNotificationCount() {
        val count = runCatching {
            activeNotifications?.count { sbn ->
                val flags = sbn.notification?.flags ?: 0
                !sbn.isOngoing &&
                    (flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                    (flags and Notification.FLAG_FOREGROUND_SERVICE) == 0
            } ?: 0
        }.getOrDefault(0)
        _activeNotificationCount.value = count
    }

    companion object {
        private const val ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners"

        private val _activeNotificationCount = MutableStateFlow(0)
        val activeNotificationCount: StateFlow<Int> = _activeNotificationCount.asStateFlow()

        fun hasNotificationAccess(context: Context): Boolean {
            return runCatching {
                val enabledListeners = Settings.Secure.getString(
                    context.contentResolver,
                    ENABLED_NOTIFICATION_LISTENERS
                )
                if (enabledListeners.isNullOrBlank()) return@runCatching false
                val expectedComponent = ComponentName(
                    context,
                    LauncherNotificationListener::class.java
                )
                enabledListeners
                    .split(':')
                    .mapNotNull { entry -> ComponentName.unflattenFromString(entry.trim()) }
                    .any { it == expectedComponent }
            }.getOrDefault(false)
        }

        fun createNotificationAccessSettingsIntent(): Intent {
            return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
