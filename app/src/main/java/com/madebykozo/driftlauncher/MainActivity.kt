package com.madebykozo.driftlauncher

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.madebykozo.driftlauncher.data.AppRepository
import com.madebykozo.driftlauncher.data.LauncherPreferences
import com.madebykozo.driftlauncher.data.UsageStatsRepository
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.service.LauncherNotificationListener
import com.madebykozo.driftlauncher.ui.widgets.WidgetHostController
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var preferences: LauncherPreferences
    private lateinit var appRepository: AppRepository
    private lateinit var usageStatsRepository: UsageStatsRepository
    private lateinit var widgetHostController: WidgetHostController
    private lateinit var hapticFeedbackController: HapticFeedbackController

    private var resumeTick by mutableIntStateOf(0)
    private var homePressTick by mutableIntStateOf(0)
    private var currentFullScreen: Boolean = true

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // Role result handled by system; nothing additional required.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPreferredHighRefreshRate()
        applySystemBarStyle(darkTheme = true)
        applyFullScreenMode(isFullScreen = currentFullScreen)

        preferences = LauncherPreferences(applicationContext)
        appRepository = AppRepository(applicationContext) { removedPackage ->
            lifecycleScope.launch {
                preferences.pruneRemovedPackage(removedPackage)
            }
        }
        usageStatsRepository = UsageStatsRepository(applicationContext)
        widgetHostController = WidgetHostController(this)
        hapticFeedbackController = HapticFeedbackController(applicationContext)

        setContent {
            LauncherRoot(
                preferences = preferences,
                appRepository = appRepository,
                usageStatsRepository = usageStatsRepository,
                widgetHostController = widgetHostController,
                haptics = hapticFeedbackController,
                resumeTick = resumeTick,
                homePressTick = homePressTick,
                onOpenUsageAccessSettings = ::openUsageAccessSettings,
                onOpenNotificationAccessSettings = ::openNotificationAccessSettings,
                onRequestDefaultHomeLauncher = ::requestDefaultHomeLauncher,
                onDarkThemeChanged = ::applySystemBarStyle,
                onFullScreenChanged = ::applyFullScreenMode
            )
        }
    }

    override fun onStart() {
        super.onStart()
        widgetHostController.startListening()
    }

    override fun onResume() {
        super.onResume()
        applyPreferredHighRefreshRate()
        applyFullScreenMode(currentFullScreen)
        appRepository.refreshApps()
        resumeTick++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyPreferredHighRefreshRate()
            applyFullScreenMode(currentFullScreen)
        }
    }

    override fun onStop() {
        super.onStop()
        hapticFeedbackController.cancelHold()
        widgetHostController.stopListening()
    }

    override fun onDestroy() {
        appRepository.dispose()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            homePressTick++
        }
    }

    private fun applyPreferredHighRefreshRate() {
        runCatching {
            val activeDisplay: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: return
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay ?: return
            }
            val currentMode = activeDisplay.mode ?: return
            val supportedModes = activeDisplay.supportedModes
            if (supportedModes.isNullOrEmpty()) return

            val bestMode = supportedModes
                .asSequence()
                .filter { mode ->
                    mode.physicalWidth == currentMode.physicalWidth &&
                        mode.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            val params = window.attributes
            if (params.preferredDisplayModeId != bestMode.modeId ||
                params.preferredRefreshRate != bestMode.refreshRate
            ) {
                params.preferredDisplayModeId = bestMode.modeId
                params.preferredRefreshRate = bestMode.refreshRate
                window.attributes = params
            }
        }
    }

    private fun applySystemBarStyle(darkTheme: Boolean) {
        val barStyle = if (darkTheme) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
        applyFullScreenMode(currentFullScreen)
    }

    private fun applyFullScreenMode(isFullScreen: Boolean) {
        currentFullScreen = isFullScreen
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isFullScreen) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun openUsageAccessSettings() {
        val intent = usageStatsRepository.createUsageAccessSettingsIntent()
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                // Ignore if device has no settings handler.
            }
        }
    }

    private fun openNotificationAccessSettings() {
        val intent = LauncherNotificationListener.createNotificationAccessSettingsIntent()
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                // Ignore if device has no settings handler.
            }
        }
    }

    private fun requestDefaultHomeLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                try {
                    homeRoleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    return
                } catch (_: ActivityNotFoundException) {
                    // Fall through to ACTION_HOME_SETTINGS.
                } catch (_: SecurityException) {
                    // Fall through to ACTION_HOME_SETTINGS.
                }
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                // Ignore if device has no home settings activity.
            }
        }
    }
}
