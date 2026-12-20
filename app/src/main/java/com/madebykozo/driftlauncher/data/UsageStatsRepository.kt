package com.madebykozo.driftlauncher.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar

class UsageStatsRepository(private val context: Context) {

    private val appContext: Context = context.applicationContext

    fun hasUsageAccessPermission(): Boolean {
        val appOps = appContext.getSystemService(AppOpsManager::class.java) ?: return false
        val uid = Process.myUid()
        val packageName = appContext.packageName
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, packageName)
        }
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> {
                appContext.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            }
            else -> false
        }
    }

    fun createUsageAccessSettingsIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun getTodayUsageMillis(): Map<String, Long> {
        if (!hasUsageAccessPermission()) return emptyMap()

        val usageStatsManager = appContext.getSystemService(UsageStatsManager::class.java)
            ?: return emptyMap()

        val now = System.currentTimeMillis()
        val startOfDay = computeLocalMidnightMillis(now)
        if (now <= startOfDay) return emptyMap()

        return try {
            val fromEvents = queryTodayUsageFromEvents(usageStatsManager, startOfDay, now)
            if (fromEvents.isNotEmpty()) {
                fromEvents
            } else {
                queryTodayUsageFallback(usageStatsManager, startOfDay, now)
            }
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    fun getTodayUsageForPackage(packageName: String): Long {
        if (packageName.isBlank()) return 0L
        return getTodayUsageMillis()[packageName] ?: 0L
    }

    private fun queryTodayUsageFromEvents(
        usageStatsManager: UsageStatsManager,
        startOfDay: Long,
        now: Long
    ): Map<String, Long> {
        val usageEvents = usageStatsManager.queryEvents(startOfDay, now) ?: return emptyMap()
        val usageByPackage = HashMap<String, Long>()
        val foregroundStartByPackage = HashMap<String, Long>()
        val event = UsageEvents.Event()

        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val timestamp = event.timeStamp.coerceIn(startOfDay, now)
            val eventType = event.eventType

            if (isScreenOffOrShutdownEvent(eventType)) {
                for ((pkg, startTs) in foregroundStartByPackage) {
                    if (timestamp > startTs) {
                        usageByPackage[pkg] = (usageByPackage[pkg] ?: 0L) + (timestamp - startTs)
                    }
                }
                foregroundStartByPackage.clear()
                continue
            }

            val pkg = event.packageName
            if (pkg.isNullOrBlank()) continue

            when {
                isForegroundEvent(eventType) -> {
                    foregroundStartByPackage.putIfAbsent(pkg, timestamp)
                }

                isBackgroundEvent(eventType) -> {
                    val startTs = foregroundStartByPackage.remove(pkg)
                    if (startTs != null && timestamp > startTs) {
                        usageByPackage[pkg] = (usageByPackage[pkg] ?: 0L) + (timestamp - startTs)
                    }
                }
            }
        }

        for ((pkg, startTs) in foregroundStartByPackage) {
            if (now > startTs) {
                usageByPackage[pkg] = (usageByPackage[pkg] ?: 0L) + (now - startTs)
            }
        }

        return usageByPackage
    }

    private fun queryTodayUsageFallback(
        usageStatsManager: UsageStatsManager,
        startOfDay: Long,
        now: Long
    ): Map<String, Long> {
        val stats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            startOfDay,
            now
        ) ?: return emptyMap()

        val usageByPackage = HashMap<String, Long>()
        for (stat in stats) {
            val pkg = stat.packageName
            val foregroundMs = stat.totalTimeInForeground
            if (pkg.isNullOrBlank() || foregroundMs <= 0L) continue
            if (stat.lastTimeStamp < startOfDay) continue
            usageByPackage[pkg] = (usageByPackage[pkg] ?: 0L) + foregroundMs
        }
        return usageByPackage
    }

    private fun computeLocalMidnightMillis(nowMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun isForegroundEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        }
    }

    private fun isBackgroundEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                eventType == UsageEvents.Event.ACTIVITY_STOPPED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        }
    }

    private fun isScreenOffOrShutdownEvent(eventType: Int): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            eventType == UsageEvents.Event.DEVICE_SHUTDOWN
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE
        ) {
            return true
        }
        return false
    }
}
