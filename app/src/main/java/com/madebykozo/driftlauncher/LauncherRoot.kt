package com.madebykozo.driftlauncher

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.madebykozo.driftlauncher.data.AppRepository
import com.madebykozo.driftlauncher.data.LauncherPreferences
import com.madebykozo.driftlauncher.data.UsageStatsRepository
import com.madebykozo.driftlauncher.domain.ChallengeGenerator
import com.madebykozo.driftlauncher.domain.NavBarBounds
import com.madebykozo.driftlauncher.domain.NavBarDriftController
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.ChallengeQuestion
import com.madebykozo.driftlauncher.model.HomePinResult
import com.madebykozo.driftlauncher.model.LauncherSettings
import com.madebykozo.driftlauncher.model.MorphBarMode
import com.madebykozo.driftlauncher.model.NavBarDriftState
import com.madebykozo.driftlauncher.ui.components.DotGridBackground
import com.madebykozo.driftlauncher.ui.home.ChallengeDialog
import com.madebykozo.driftlauncher.ui.home.HomeScreen
import com.madebykozo.driftlauncher.ui.morph.MorphingActionBar
import com.madebykozo.driftlauncher.ui.search.SearchScreen
import com.madebykozo.driftlauncher.ui.settings.SettingsScreen
import com.madebykozo.driftlauncher.ui.theme.DriftLauncherTheme
import com.madebykozo.driftlauncher.ui.theme.isDarkThemeActive
import com.madebykozo.driftlauncher.ui.widgets.WidgetHostController
import com.madebykozo.driftlauncher.ui.widgets.WidgetPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Reversed pager direction: Page 0 = Widgets (left), Page 1 = Home (default landing page).
private const val PAGE_WIDGETS = 0
private const val PAGE_HOME = 1

private data class PendingChallenge(
    val app: AppInfo,
    val question: ChallengeQuestion
)

@Composable
fun LauncherRoot(
    preferences: LauncherPreferences,
    appRepository: AppRepository,
    usageStatsRepository: UsageStatsRepository,
    widgetHostController: WidgetHostController,
    resumeTick: Int,
    homePressTick: Int,
    onOpenUsageAccessSettings: () -> Unit,
    onRequestDefaultHomeLauncher: () -> Unit,
    onDarkThemeChanged: (Boolean) -> Unit
) {
    val settings by preferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = LauncherSettings()
    )
    val allApps by appRepository.installedAppsFlow.collectAsStateWithLifecycle()

    var hasUsageAccess by remember { mutableStateOf(false) }
    var usageMillisByPackage by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    LaunchedEffect(resumeTick) {
        val (permissionGranted, usageMap) = withContext(Dispatchers.IO) {
            val granted = usageStatsRepository.hasUsageAccessPermission()
            val stats = if (granted) usageStatsRepository.getTodayUsageMillis() else emptyMap()
            granted to stats
        }
        hasUsageAccess = permissionGranted
        usageMillisByPackage = usageMap
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pagerState = rememberPagerState(initialPage = PAGE_HOME, pageCount = { 2 })

    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var showWidgetPicker by rememberSaveable { mutableStateOf(false) }
    var pendingChallenge by remember { mutableStateOf<PendingChallenge?>(null) }

    // Shared DotGridBackground touch-warp state driven by HomeScreen and SearchScreen.
    var touchWarpPosition by remember { mutableStateOf<Offset?>(null) }
    var touchWarpIntensity by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isSettingsOpen, pendingChallenge) {
        if (isSettingsOpen || pendingChallenge != null) {
            touchWarpPosition = null
            touchWarpIntensity = 0f
        }
    }

    // Shared horizontal nav-bar drift controller syncing HomeScreen pill + MorphingActionBar circle.
    val navBarDriftController = remember { NavBarDriftController() }
    var navBarBounds by remember { mutableStateOf<NavBarBounds?>(null) }
    var navBarState by remember {
        mutableStateOf(
            NavBarDriftState(
                searchCenterX = 0f,
                pillCenterX = 0f,
                searchWidth = 0f,
                pillWidth = 0f,
                isMoving = false,
                searchOnLeft = true
            )
        )
    }
    var isPillPressed by remember { mutableStateOf(false) }
    var isSearchBarPressed by remember { mutableStateOf(false) }

    val navSideMarginPx = with(density) { 16.dp.toPx() }
    val navMinGapPx = with(density) { 12.dp.toPx() }

    val widgetPageFraction =
        (1f - (pagerState.currentPage + pagerState.currentPageOffsetFraction)).coerceIn(0f, 1f)

    val latestAggressiveness by rememberUpdatedState(settings.aggressiveness)
    val isNavDriftPaused = isPillPressed ||
        isSearchBarPressed ||
        isSearchOpen ||
        isSettingsOpen ||
        showWidgetPicker ||
        pendingChallenge != null ||
        widgetPageFraction > 0.01f
    val latestIsNavDriftPaused by rememberUpdatedState(isNavDriftPaused)

    LaunchedEffect(navBarBounds) {
        val bounds = navBarBounds ?: return@LaunchedEffect
        navBarState = navBarDriftController.initialize(bounds, SystemClock.uptimeMillis())
        while (isActive) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                navBarState = navBarDriftController.step(
                    bounds = bounds,
                    aggressiveness = latestAggressiveness,
                    isPaused = latestIsNavDriftPaused,
                    nowMs = nowMs
                )
            }
        }
    }

    LaunchedEffect(homePressTick) {
        if (homePressTick > 0) {
            pendingChallenge = null
            showWidgetPicker = false
            isSettingsOpen = false
            isSearchOpen = false
            searchQuery = ""
            touchWarpPosition = null
            touchWarpIntensity = 0f
            if (pagerState.currentPage != PAGE_HOME) {
                pagerState.animateScrollToPage(PAGE_HOME)
            }
        }
    }

    val appsByPackage = remember(allApps) {
        allApps.associateBy { it.packageName }
    }

    val defaultEssentialPackages = remember(allApps) {
        appRepository.resolveDefaultEssentialPackages(allApps)
    }

    val resolvedEssentialPackages = remember(settings.essentialPackages, defaultEssentialPackages, appsByPackage) {
        val validConfigured = settings.essentialPackages.filter { it in appsByPackage }
        buildList {
            for (slot in 0 until LauncherPreferences.MAX_ESSENTIAL_APPS) {
                val chosen = validConfigured.getOrNull(slot)
                    ?: defaultEssentialPackages.firstOrNull { it !in this && it in appsByPackage }
                if (chosen != null && chosen !in this) {
                    add(chosen)
                }
            }
        }
    }

    val homeApps = remember(settings.homePackages, appsByPackage) {
        settings.homePackages
            .mapNotNull { pkg -> appsByPackage[pkg] }
            .take(LauncherPreferences.MAX_HOME_APPS)
    }

    val essentialApps = remember(resolvedEssentialPackages, appsByPackage) {
        resolvedEssentialPackages
            .mapNotNull { pkg -> appsByPackage[pkg] }
            .take(LauncherPreferences.MAX_ESSENTIAL_APPS)
    }

    fun launchWithFriction(app: AppInfo) {
        if (app.packageName in settings.restrictedPackages) {
            val question = ChallengeGenerator.generate(settings.challengeType)
            pendingChallenge = PendingChallenge(app = app, question = question)
        } else {
            isSearchOpen = false
            searchQuery = ""
            appRepository.launchApp(app)
        }
    }

    // Intercept Back across all launcher surfaces: Page 0 returns to Page 1; Page 1 stays on Home.
    BackHandler(enabled = true) {
        when {
            pendingChallenge != null -> pendingChallenge = null
            showWidgetPicker -> showWidgetPicker = false
            isSettingsOpen -> isSettingsOpen = false
            isSearchOpen -> {
                isSearchOpen = false
                searchQuery = ""
            }
            pagerState.currentPage != PAGE_HOME -> {
                scope.launch { pagerState.animateScrollToPage(PAGE_HOME) }
            }
            else -> {
                // Already on Main home screen (Page 1): suppress back exit for launcher stability.
            }
        }
    }

    val darkTheme = isDarkThemeActive(settings.themeMode)
    LaunchedEffect(darkTheme) {
        onDarkThemeChanged(darkTheme)
    }

    DriftLauncherTheme(themeMode = settings.themeMode) {
        val hasWidgets = settings.savedWidgets.isNotEmpty()
        val morphBarMode = when {
            isSearchOpen -> MorphBarMode.SEARCH_INPUT
            pagerState.currentPage == PAGE_WIDGETS && hasWidgets -> MorphBarMode.ADD_WIDGET_CIRCLE
            pagerState.currentPage == PAGE_WIDGETS -> MorphBarMode.ADD_WIDGET_PILL
            else -> MorphBarMode.SEARCH_ICON
        }

        Box(modifier = Modifier.fillMaxSize()) {
            // Shared full-screen matte dot-grid background behind Pager and Search overlay.
            DotGridBackground(
                isDarkTheme = darkTheme,
                touchPosition = touchWarpPosition,
                warpIntensity = touchWarpIntensity,
                modifier = Modifier.fillMaxSize()
            )

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isSearchOpen && !isSettingsOpen && !showWidgetPicker,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    PAGE_WIDGETS -> WidgetPage(
                        savedWidgets = settings.savedWidgets,
                        widgetHostController = widgetHostController,
                        showWidgetPicker = showWidgetPicker,
                        onDismissWidgetPicker = { showWidgetPicker = false },
                        onWidgetAdded = { widgetId ->
                            scope.launch { preferences.addSavedWidget(widgetId) }
                        },
                        onWidgetRemoved = { widgetId ->
                            scope.launch { preferences.removeSavedWidget(widgetId) }
                        },
                        onWidgetHeightChanged = { widgetId, newHeightDp ->
                            scope.launch { preferences.updateWidgetHeight(widgetId, newHeightDp) }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    PAGE_HOME -> HomeScreen(
                        homeApps = homeApps,
                        essentialApps = essentialApps,
                        aggressiveness = settings.aggressiveness,
                        usageMillisByPackage = usageMillisByPackage,
                        navBarState = navBarState,
                        onNavBarMetricsChanged = { containerWidthPx, searchWidthPx, pillWidthPx ->
                            if (containerWidthPx > 0f && searchWidthPx > 0f && pillWidthPx > 0f) {
                                val nextBounds = NavBarBounds(
                                    containerWidthPx = containerWidthPx,
                                    searchWidthPx = searchWidthPx,
                                    pillWidthPx = pillWidthPx,
                                    sideMarginPx = navSideMarginPx,
                                    minGapPx = navMinGapPx
                                )
                                if (navBarBounds != nextBounds) {
                                    navBarBounds = nextBounds
                                }
                            }
                        },
                        onNavBarPressChanged = { pressed -> isPillPressed = pressed },
                        onTouchWarpChanged = { position, intensity ->
                            touchWarpPosition = position
                            touchWarpIntensity = intensity
                        },
                        getAppIcon = appRepository::getAppIcon,
                        onLaunchFloatingApp = ::launchWithFriction,
                        onLaunchEssentialApp = { app -> appRepository.launchApp(app) },
                        onOpenSettings = { isSettingsOpen = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            AnimatedVisibility(
                visible = isSearchOpen && !isSettingsOpen,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 12 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 12 }),
                modifier = Modifier.fillMaxSize()
            ) {
                SearchScreen(
                    allApps = allApps,
                    homePackages = settings.homePackages,
                    searchQuery = searchQuery,
                    getAppIcon = appRepository::getAppIcon,
                    onAppTap = ::launchWithFriction,
                    onToggleHomeApp = { app ->
                        when {
                            app.packageName in settings.homePackages -> {
                                scope.launch { preferences.removeHomePackage(app.packageName) }
                                HomePinResult.REMOVED
                            }
                            settings.homePackages.size >= LauncherPreferences.MAX_HOME_APPS -> {
                                HomePinResult.FULL
                            }
                            else -> {
                                scope.launch { preferences.addHomePackage(app.packageName) }
                                HomePinResult.ADDED
                            }
                        }
                    },
                    onTouchWarpChanged = { position, intensity ->
                        touchWarpPosition = position
                        touchWarpIntensity = intensity
                    },
                    onOpenSettings = { isSettingsOpen = true },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isSettingsOpen) {
                MorphingActionBar(
                    mode = morphBarMode,
                    widgetPageFraction = widgetPageFraction,
                    searchCenterXPx = navBarState.searchCenterX.takeIf { it > 0f },
                    hasWidgets = hasWidgets,
                    isSearchOpen = isSearchOpen,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onSearchIconClick = { isSearchOpen = true },
                    onAddWidgetClick = { showWidgetPicker = true },
                    onClearOrCloseSearch = {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        } else {
                            isSearchOpen = false
                        }
                    },
                    onPressStateChanged = { pressed -> isSearchBarPressed = pressed },
                    isLightTheme = !darkTheme,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            AnimatedVisibility(
                visible = isSettingsOpen,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 10 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 10 }),
                modifier = Modifier.fillMaxSize()
            ) {
                SettingsScreen(
                    settings = settings,
                    allApps = allApps,
                    resolvedEssentialPackages = resolvedEssentialPackages,
                    hasUsageAccess = hasUsageAccess,
                    getAppIcon = appRepository::getAppIcon,
                    onBack = { isSettingsOpen = false },
                    onThemeModeChange = { mode ->
                        scope.launch { preferences.setThemeMode(mode) }
                    },
                    onAggressivenessChange = { value ->
                        scope.launch { preferences.setAggressiveness(value) }
                    },
                    onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                    onEssentialAppSelected = { slotIndex, packageName ->
                        scope.launch {
                            val seeded = resolvedEssentialPackages.toMutableList()
                            while (seeded.size <= slotIndex && seeded.size < LauncherPreferences.MAX_ESSENTIAL_APPS) {
                                seeded.add(packageName)
                            }
                            if (slotIndex in seeded.indices) {
                                val existingIdx = seeded.indexOf(packageName)
                                if (existingIdx >= 0 && existingIdx != slotIndex) {
                                    seeded[existingIdx] = seeded[slotIndex]
                                }
                                seeded[slotIndex] = packageName
                            }
                            preferences.setEssentialPackages(seeded.take(LauncherPreferences.MAX_ESSENTIAL_APPS))
                        }
                    },
                    onRemoveHomeApp = { pkg ->
                        scope.launch { preferences.removeHomePackage(pkg) }
                    },
                    onToggleRestrictedApp = { pkg ->
                        scope.launch { preferences.toggleRestrictedPackage(pkg) }
                    },
                    onChallengeTypeChange = { type ->
                        scope.launch { preferences.setChallengeType(type) }
                    },
                    onRequestDefaultHomeLauncher = onRequestDefaultHomeLauncher,
                    modifier = Modifier.fillMaxSize()
                )
            }

            pendingChallenge?.let { active ->
                ChallengeDialog(
                    appLabel = active.app.label,
                    question = active.question,
                    onDismiss = { pendingChallenge = null },
                    onSuccess = {
                        val target = active.app
                        pendingChallenge = null
                        isSearchOpen = false
                        searchQuery = ""
                        appRepository.launchApp(target)
                    }
                )
            }
        }
    }
}
