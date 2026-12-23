package com.madebykozo.driftlauncher.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Telephony
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.madebykozo.driftlauncher.model.AppInfo
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppRepository(
    private val context: Context,
    private val onPackageRemoved: ((String) -> Unit)? = null
) {

    private val appContext: Context = context.applicationContext
    private val launcherApps: LauncherApps? = appContext.getSystemService(LauncherApps::class.java)
    private val packageManager: PackageManager = appContext.packageManager
    private val iconSizePx: Int = computeIconSizePx(appContext.resources.displayMetrics.density)

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshLock = Any()
    private var activeRefreshJob: Job? = null

    private val _installedAppsFlow = MutableStateFlow<List<AppInfo>>(emptyList())
    val installedAppsFlow: StateFlow<List<AppInfo>> = _installedAppsFlow.asStateFlow()

    private val _iconCacheVersion = MutableStateFlow(0)
    val iconCacheVersion: StateFlow<Int> = _iconCacheVersion.asStateFlow()

    private val iconCache = ConcurrentHashMap<String, ImageBitmap>()
    private val uninstallableCache = ConcurrentHashMap<String, Boolean>()
    private val inFlightIcons = ConcurrentHashMap.newKeySet<String>()
    private val isDisposed = AtomicBoolean(false)
    private var callbackRegistered = false
    private var packageRemovedReceiverRegistered = false

    private val launcherAppsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            handlePackageRemoved(packageName)
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            iconCache.remove(packageName)
            uninstallableCache.remove(packageName)
            refreshApps()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            iconCache.remove(packageName)
            uninstallableCache.remove(packageName)
            refreshApps()
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach {
                iconCache.remove(it)
                uninstallableCache.remove(it)
            }
            refreshApps()
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach {
                iconCache.remove(it)
                uninstallableCache.remove(it)
            }
            refreshApps()
        }
    }

    private val packageRemovedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_PACKAGE_REMOVED) return
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val removedPackage = intent.data?.schemeSpecificPart?.trim().orEmpty()
            if (removedPackage.isBlank()) return
            handlePackageRemoved(removedPackage)
        }
    }

    init {
        registerLauncherCallback()
        registerPackageRemovedReceiver()
        refreshApps()
    }

    fun refreshApps() {
        if (isDisposed.get()) return
        synchronized(refreshLock) {
            if (isDisposed.get()) return
            activeRefreshJob?.cancel()
            activeRefreshJob = repoScope.launch(Dispatchers.IO) {
                val queryResult = queryLaunchableAppsWithActivities()
                val apps = queryResult.apps
                val activitiesByPackage = queryResult.activitiesByPackage
                if (!isActive || isDisposed.get()) return@launch

                val activePackages = apps.mapTo(HashSet(apps.size)) { it.packageName }
                iconCache.keys.removeAll { it !in activePackages }
                uninstallableCache.keys.removeAll { it !in activePackages }

                // Pre-populate uninstallable flags off the main thread BEFORE emitting apps
                // so Uninstall Search filtering is always O(1) with zero main-thread IPC.
                val selfPackage = appContext.packageName
                for (app in apps) {
                    if (!isActive || isDisposed.get()) return@launch
                    val pkg = app.packageName
                    if (!uninstallableCache.containsKey(pkg)) {
                        val uninstallable = if (pkg == selfPackage) {
                            false
                        } else {
                            val appInfo = activitiesByPackage[pkg]?.applicationInfo
                                ?: getApplicationInfoCompat(pkg)
                            appInfo != null && isUninstallableFlags(
                                isSelf = false,
                                applicationFlags = appInfo.flags
                            )
                        }
                        uninstallableCache[pkg] = uninstallable
                    }
                }

                _installedAppsFlow.value = apps

                // Pre-decode foreground-only exact-pixel ImageBitmaps and prime GPU upload
                // via prepareToDraw() strictly off the main thread on Dispatchers.Default.
                withContext(Dispatchers.Default) {
                    var newlyDecodedInBatch = 0
                    var firstBatchFlushed = false
                    for (app in apps) {
                        if (!isActive || isDisposed.get()) return@withContext
                        val pkg = app.packageName
                        if (iconCache.containsKey(pkg)) continue
                        if (!inFlightIcons.add(pkg)) continue
                        try {
                            val decoded = decodeAppIconBitmap(
                                packageName = pkg,
                                preloadedActivity = activitiesByPackage[pkg]
                            )
                            if (decoded != null) {
                                iconCache.putIfAbsent(pkg, decoded)
                                newlyDecodedInBatch++
                                val batchThreshold = if (firstBatchFlushed) {
                                    ICON_PRECACHE_BATCH_SIZE
                                } else {
                                    ICON_PRECACHE_FIRST_BATCH_SIZE
                                }
                                if (newlyDecodedInBatch >= batchThreshold) {
                                    newlyDecodedInBatch = 0
                                    firstBatchFlushed = true
                                    bumpIconCacheVersion()
                                }
                            }
                        } finally {
                            inFlightIcons.remove(pkg)
                        }
                    }
                    if (newlyDecodedInBatch > 0) {
                        bumpIconCacheVersion()
                    }
                }
            }
        }
    }

    fun dispose() {
        if (!isDisposed.compareAndSet(false, true)) return
        synchronized(refreshLock) {
            activeRefreshJob?.cancel()
            activeRefreshJob = null
        }
        repoScope.cancel()
        if (callbackRegistered) {
            runCatching { launcherApps?.unregisterCallback(launcherAppsCallback) }
            callbackRegistered = false
        }
        if (packageRemovedReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(packageRemovedReceiver) }
            packageRemovedReceiverRegistered = false
        }
    }

    fun isUninstallable(packageName: String): Boolean {
        val normalized = packageName.trim()
        if (normalized.isBlank() || normalized == appContext.packageName) return false
        uninstallableCache[normalized]?.let { return it }
        val info = getApplicationInfoCompat(normalized) ?: return false
        val uninstallable = isUninstallableFlags(isSelf = false, applicationFlags = info.flags)
        uninstallableCache[normalized] = uninstallable
        return uninstallable
    }

    fun requestUninstall(packageName: String): Boolean {
        val normalized = packageName.trim()
        if (normalized.isBlank() || normalized == appContext.packageName) return false
        return runCatching {
            val intent = Intent(
                Intent.ACTION_DELETE,
                Uri.fromParts("package", normalized, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun getAppIcon(packageName: String): ImageBitmap? {
        iconCache[packageName]?.let { return it }
        if (packageName.isBlank() || isDisposed.get()) return null
        enqueueAsyncIconDecode(packageName)
        return null
    }

    private fun enqueueAsyncIconDecode(packageName: String) {
        if (isDisposed.get()) return
        if (!inFlightIcons.add(packageName)) return
        repoScope.launch(Dispatchers.Default) {
            try {
                if (isDisposed.get() || iconCache.containsKey(packageName)) return@launch
                val decoded = decodeAppIconBitmap(packageName)
                if (decoded != null) {
                    iconCache.putIfAbsent(packageName, decoded)
                    bumpIconCacheVersion()
                }
            } finally {
                inFlightIcons.remove(packageName)
            }
        }
    }

    private fun decodeAppIconBitmap(
        packageName: String,
        preloadedActivity: LauncherActivityInfo? = null
    ): ImageBitmap? {
        val drawable = preloadedActivity?.let { activity ->
            runCatching { activity.getBadgedIcon(0) }.getOrNull()
        } ?: getAppIconDrawable(packageName) ?: return null
        return runCatching {
            val imageBitmap = renderAppIconBitmap(drawable).asImageBitmap()
            runCatching { imageBitmap.prepareToDraw() }
            imageBitmap
        }.getOrNull()
    }

    private fun bumpIconCacheVersion() {
        _iconCacheVersion.update { it + 1 }
    }

    private fun renderAppIconBitmap(drawable: Drawable): Bitmap {
        val targetSize = iconSizePx
        val foreground = (drawable as? AdaptiveIconDrawable)?.foreground
        if (foreground != null) {
            val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val inset = (targetSize * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
            val previousBounds = foreground.copyBounds()
            try {
                foreground.setBounds(
                    -inset,
                    -inset,
                    targetSize + inset,
                    targetSize + inset
                )
                foreground.draw(canvas)
            } finally {
                foreground.bounds = previousBounds
            }
            return bitmap
        }
        return drawable.toBitmap(
            width = targetSize,
            height = targetSize,
            config = Bitmap.Config.ARGB_8888
        )
    }

    fun getAppIconDrawable(packageName: String): Drawable? {
        val launcherDrawable = runCatching {
            launcherApps
                ?.getActivityList(packageName, Process.myUserHandle())
                ?.firstOrNull()
                ?.getBadgedIcon(0)
        }.getOrNull()
        if (launcherDrawable != null) return launcherDrawable

        return runCatching {
            packageManager.getApplicationIcon(packageName)
        }.getOrNull()
    }

    fun resolveDefaultEssentialPackages(installedApps: List<AppInfo>): List<String> {
        if (installedApps.isEmpty()) return emptyList()

        val installedPackageSet = installedApps.mapTo(LinkedHashSet(installedApps.size)) {
            it.packageName
        }

        val dialerPackage = resolveDefaultPackageForIntent(
            intent = Intent(Intent.ACTION_DIAL),
            installedPackages = installedPackageSet
        )

        val smsPackage = runCatching { Telephony.Sms.getDefaultSmsPackage(appContext) }
            .getOrNull()
            ?.takeIf { it in installedPackageSet }
            ?: resolveDefaultPackageForIntent(
                intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                installedPackages = installedPackageSet
            )

        val cameraPackage = resolveDefaultPackageForIntent(
            intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            installedPackages = installedPackageSet
        )

        val essentials = ArrayList<String>(LauncherPreferences.MAX_ESSENTIAL_APPS)
        listOfNotNull(dialerPackage, smsPackage, cameraPackage).forEach { pkg ->
            if (pkg !in essentials && essentials.size < LauncherPreferences.MAX_ESSENTIAL_APPS) {
                essentials.add(pkg)
            }
        }

        if (essentials.size < LauncherPreferences.MAX_ESSENTIAL_APPS) {
            for (app in installedApps) {
                if (app.packageName !in essentials) {
                    essentials.add(app.packageName)
                    if (essentials.size >= LauncherPreferences.MAX_ESSENTIAL_APPS) {
                        break
                    }
                }
            }
        }

        return essentials
    }

    fun launchApp(app: AppInfo): Boolean {
        if (app.packageName.isBlank()) return false

        val service = launcherApps
        if (service != null && app.activityName.isNotBlank()) {
            val launched = runCatching {
                service.startMainActivity(
                    ComponentName(app.packageName, app.activityName),
                    Process.myUserHandle(),
                    null,
                    null
                )
            }.isSuccess
            if (launched) return true
        }

        return launchViaPackageManager(app.packageName)
    }

    fun launchPackage(packageName: String): Boolean {
        if (packageName.isBlank()) return false

        val matchedApp = _installedAppsFlow.value.firstOrNull { it.packageName == packageName }
        if (matchedApp != null) {
            return launchApp(matchedApp)
        }
        return launchViaPackageManager(packageName)
    }

    private fun registerLauncherCallback() {
        val service = launcherApps ?: return
        callbackRegistered = runCatching {
            service.registerCallback(launcherAppsCallback, Handler(Looper.getMainLooper()))
        }.isSuccess
    }

    private fun registerPackageRemovedReceiver() {
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply {
            addDataScheme("package")
        }
        packageRemovedReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                packageRemovedReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.isSuccess
    }

    private fun handlePackageRemoved(packageName: String) {
        val normalized = packageName.trim()
        if (normalized.isBlank()) return
        iconCache.remove(normalized)
        uninstallableCache.remove(normalized)
        inFlightIcons.remove(normalized)
        refreshApps()
        runCatching { onPackageRemoved?.invoke(normalized) }
    }

    private class LaunchableAppsQueryResult(
        val apps: List<AppInfo>,
        val activitiesByPackage: Map<String, LauncherActivityInfo>
    )

    private fun queryLaunchableAppsWithActivities(): LaunchableAppsQueryResult {
        val selfPackage = appContext.packageName
        val launcherActivities = runCatching {
            launcherApps?.getActivityList(null, Process.myUserHandle())
        }.getOrNull()

        val activitiesByPackage = LinkedHashMap<String, LauncherActivityInfo>()
        val rawApps = if (!launcherActivities.isNullOrEmpty()) {
            extractFromLauncherActivities(launcherActivities, selfPackage, activitiesByPackage)
        } else {
            extractFromPackageManager(selfPackage)
        }

        val sorted = rawApps.sortedWith(
            compareBy<AppInfo> { it.label.lowercase(Locale.getDefault()) }
                .thenBy { it.packageName }
        )
        return LaunchableAppsQueryResult(
            apps = sorted,
            activitiesByPackage = activitiesByPackage
        )
    }

    private fun extractFromLauncherActivities(
        activities: List<LauncherActivityInfo>,
        selfPackage: String,
        activitiesByPackageOut: MutableMap<String, LauncherActivityInfo>
    ): List<AppInfo> {
        val groupedByPackage = LinkedHashMap<String, MutableList<LauncherActivityInfo>>()
        for (info in activities) {
            val pkg = info.componentName.packageName
            if (pkg.isBlank() || pkg == selfPackage) continue
            groupedByPackage.getOrPut(pkg) { mutableListOf() }.add(info)
        }

        val result = ArrayList<AppInfo>(groupedByPackage.size)
        for ((pkg, candidates) in groupedByPackage) {
            val primary = if (candidates.size == 1) {
                candidates[0]
            } else {
                val primaryClassName = runCatching {
                    packageManager.getLaunchIntentForPackage(pkg)?.component?.className
                }.getOrNull()
                candidates.firstOrNull { it.componentName.className == primaryClassName }
                    ?: candidates[0]
            }
            activitiesByPackageOut[pkg] = primary
            val label = primary.label?.toString()?.trim().orEmpty().ifBlank { pkg }
            result.add(
                AppInfo(
                    packageName = pkg,
                    label = label,
                    activityName = primary.componentName.className
                )
            )
        }
        return result
    }

    private fun extractFromPackageManager(selfPackage: String): List<AppInfo> {
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = queryIntentActivitiesCompat(mainIntent, 0)
        val groupedByPackage = LinkedHashMap<String, MutableList<ResolveInfo>>()

        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName
            if (pkg.isNullOrBlank() || pkg == selfPackage) continue
            groupedByPackage.getOrPut(pkg) { mutableListOf() }.add(info)
        }

        val result = ArrayList<AppInfo>(groupedByPackage.size)
        for ((pkg, candidates) in groupedByPackage) {
            val primary = if (candidates.size == 1) {
                candidates[0]
            } else {
                val primaryClassName = runCatching {
                    packageManager.getLaunchIntentForPackage(pkg)?.component?.className
                }.getOrNull()
                candidates.firstOrNull { it.activityInfo?.name == primaryClassName }
                    ?: candidates[0]
            }
            val activityName = primary.activityInfo?.name.orEmpty()
            val label = runCatching { primary.loadLabel(packageManager)?.toString()?.trim() }
                .getOrNull()
                .orEmpty()
                .ifBlank { pkg }
            result.add(
                AppInfo(
                    packageName = pkg,
                    label = label,
                    activityName = activityName
                )
            )
        }
        return result
    }

    private fun resolveDefaultPackageForIntent(
        intent: Intent,
        installedPackages: Set<String>
    ): String? {
        val defaultPkg = resolveActivityCompat(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo
            ?.packageName
        if (defaultPkg != null && defaultPkg != ANDROID_RESOLVER_PACKAGE && defaultPkg in installedPackages) {
            return defaultPkg
        }

        return queryIntentActivitiesCompat(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .asSequence()
            .mapNotNull { it.activityInfo?.packageName }
            .firstOrNull { it != ANDROID_RESOLVER_PACKAGE && it in installedPackages }
    }

    private fun resolveActivityCompat(intent: Intent, flags: Int): ResolveInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.resolveActivity(intent, flags)
            }
        }.getOrNull()
    }

    private fun queryIntentActivitiesCompat(intent: Intent, flags: Int): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, flags)
            }
        }.getOrDefault(emptyList())
    }

    private fun getApplicationInfoCompat(packageName: String): ApplicationInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()
    }

    private fun launchViaPackageManager(packageName: String): Boolean {
        return runCatching {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val ICON_TARGET_DP = 40f
        private const val MIN_ICON_SIZE_PX = 72
        private const val MAX_ICON_SIZE_PX = 160
        private const val ICON_PRECACHE_FIRST_BATCH_SIZE = 6
        private const val ICON_PRECACHE_BATCH_SIZE = 16
        private const val ANDROID_RESOLVER_PACKAGE = "android"

        internal fun computeIconSizePx(density: Float): Int {
            val safeDensity = if (density.isFinite() && density > 0f) density else 2f
            return (ICON_TARGET_DP * safeDensity)
                .roundToInt()
                .coerceIn(MIN_ICON_SIZE_PX, MAX_ICON_SIZE_PX)
        }

        internal fun isUninstallableFlags(isSelf: Boolean, applicationFlags: Int): Boolean {
            if (isSelf) return false
            val isSystemApp = (applicationFlags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystemApp =
                (applicationFlags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            return !isSystemApp || isUpdatedSystemApp
        }
    }
}
