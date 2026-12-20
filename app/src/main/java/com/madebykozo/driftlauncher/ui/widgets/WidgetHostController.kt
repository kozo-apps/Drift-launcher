package com.madebykozo.driftlauncher.ui.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Manages the launcher's [AppWidgetHost] and [AppWidgetManager] interactions.
 *
 * Uses [AppWidgetManager.bindAppWidgetIdIfAllowed] paired with the standard
 * [AppWidgetManager.ACTION_APPWIDGET_BIND] consent flow rather than requesting
 * the privileged `BIND_APPWIDGET` permission at runtime.
 */
class WidgetHostController(
    private val context: Context,
    hostId: Int = DEFAULT_HOST_ID
) {
    companion object {
        const val DEFAULT_HOST_ID = 0x44524946 // "DRIF"
    }

    private val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private val appWidgetHost: AppWidgetHost = AppWidgetHost(context, hostId)

    fun startListening() {
        try {
            appWidgetHost.startListening()
        } catch (_: Exception) {
            // Guard against transient IPC / binder failures when resuming host updates.
        }
    }

    fun stopListening() {
        try {
            appWidgetHost.stopListening()
        } catch (_: Exception) {
            // Guard against DeadObjectException or uninitialized host teardown.
        }
    }

    fun allocateAppWidgetId(): Int {
        return try {
            appWidgetHost.allocateAppWidgetId()
        } catch (_: Exception) {
            AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }

    fun deleteAppWidgetId(appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        try {
            appWidgetHost.deleteAppWidgetId(appWidgetId)
        } catch (_: Exception) {
            // Ignore cleanup errors for already-removed widget IDs.
        }
    }

    fun getInstalledProviders(): List<AppWidgetProviderInfo> {
        val pm = context.packageManager
        return try {
            appWidgetManager.installedProviders.sortedBy { provider ->
                try {
                    provider.loadLabel(pm)?.toString()?.lowercase().orEmpty()
                } catch (_: Exception) {
                    provider.provider?.className?.lowercase().orEmpty()
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun tryBindAppWidget(appWidgetId: Int, provider: ComponentName): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        return try {
            appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider)
        } catch (_: Exception) {
            false
        }
    }

    fun createBindIntent(appWidgetId: Int, provider: ComponentName): Intent {
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }
    }

    fun createConfigureIntent(appWidgetId: Int): Intent? {
        val configureComponent = getProviderInfo(appWidgetId)?.configure ?: return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = configureComponent
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
    }

    fun getProviderInfo(appWidgetId: Int): AppWidgetProviderInfo? {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        return try {
            appWidgetManager.getAppWidgetInfo(appWidgetId)
        } catch (_: Exception) {
            null
        }
    }

    fun createHostView(appWidgetId: Int): AppWidgetHostView? {
        val providerInfo = getProviderInfo(appWidgetId) ?: return null
        return try {
            appWidgetHost.createView(context, appWidgetId, providerInfo)?.apply {
                setAppWidget(appWidgetId, providerInfo)
            }
        } catch (_: Exception) {
            null
        }
    }
}
