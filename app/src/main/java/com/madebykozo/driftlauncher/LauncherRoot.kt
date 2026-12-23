package com.madebykozo.driftlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.madebykozo.driftlauncher.data.AppRepository
import com.madebykozo.driftlauncher.data.LauncherPreferences
import com.madebykozo.driftlauncher.data.UsageStatsRepository
import com.madebykozo.driftlauncher.domain.ChallengeGenerator
import com.madebykozo.driftlauncher.domain.FloatingPhysicsEngine
import com.madebykozo.driftlauncher.domain.NavBarBounds
import com.madebykozo.driftlauncher.domain.NavBarDriftController
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.ChallengeQuestion
import com.madebykozo.driftlauncher.model.HomePinResult
import com.madebykozo.driftlauncher.model.LauncherSettings
import com.madebykozo.driftlauncher.model.MorphBarMode
import com.madebykozo.driftlauncher.model.NavBarDriftState
import com.madebykozo.driftlauncher.model.SearchMode
import com.madebykozo.driftlauncher.model.StatusSnapshot
import com.madebykozo.driftlauncher.model.TopPillMode
import com.madebykozo.driftlauncher.service.LauncherNotificationListener
import com.madebykozo.driftlauncher.ui.components.DotGridBackground
import com.madebykozo.driftlauncher.ui.home.ChallengeDialog
import com.madebykozo.driftlauncher.ui.home.HomeScreen
import com.madebykozo.driftlauncher.ui.morph.MorphingActionBar
import com.madebykozo.driftlauncher.ui.morph.TopLeftMorphPill
import com.madebykozo.driftlauncher.ui.search.SearchScreen
import com.madebykozo.driftlauncher.ui.settings.SettingsScreen
import com.madebykozo.driftlauncher.ui.theme.DriftLauncherTheme
import com.madebykozo.driftlauncher.ui.theme.isDarkThemeActive
import com.madebykozo.driftlauncher.ui.widgets.WidgetHostController
import com.madebykozo.driftlauncher.ui.widgets.WidgetPage
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Reversed pager direction: Page 0 = Panels (left), Page 1 = Home (default landing page).
private const val PAGE_PANELS = 0
private const val PAGE_HOME = 1
private const val SHARED_ROTATION_DEG_PER_SECOND = 8.5f
private const val MAX_PHYSICS_FRAME_DELTA_MS = 50L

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
    haptics: HapticFeedbackController,
    resumeTick: Int,
    homePressTick: Int,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit,
    onRequestDefaultHomeLauncher: () -> Unit,
    onDarkThemeChanged: (Boolean) -> Unit,
    onFullScreenChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by preferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = LauncherSettings()
    )
    val allApps by appRepository.installedAppsFlow.collectAsStateWithLifecycle()
    val iconCacheVersion by appRepository.iconCacheVersion.collectAsStateWithLifecycle()
    val rawNotificationCount by LauncherNotificationListener.activeNotificationCount.collectAsStateWithLifecycle()

    // Recreated only when background icon pre-caching finishes a batch so screens pick up ready ImageBitmaps cleanly.
    val getAppIcon = remember(appRepository, iconCacheVersion) {
        { packageName: String -> appRepository.getAppIcon(packageName) }
    }

    var isActivityResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isActivityResumed = true
                Lifecycle.Event.ON_PAUSE -> isActivityResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Single root-level continuous rotation clock held in a state object (never read in LauncherRoot composition)
    // and passed down as a lambda so LauncherRoot never recomposes at 60-90 FPS.
    val sharedRotationDegreesState = remember { mutableFloatStateOf(0f) }
    val sharedRotationDegreesProvider = remember { { sharedRotationDegreesState.floatValue } }

    // Prune uninstalled packages from saved preferences whenever installed app inventory refreshes.
    LaunchedEffect(allApps) {
        if (allApps.isNotEmpty()) {
            val installedSet = allApps.mapTo(HashSet(allApps.size)) { it.packageName }
            preferences.pruneMissingPackages(installedSet)
        }
    }

    var hasUsageAccess by remember { mutableStateOf(false) }
    var hasNotificationAccess by remember { mutableStateOf(false) }
    var usageMillisByPackage by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    LaunchedEffect(resumeTick) {
        val (usageGranted, notifGranted, usageMap) = withContext(Dispatchers.IO) {
            val uGranted = usageStatsRepository.hasUsageAccessPermission()
            val nGranted = LauncherNotificationListener.hasNotificationAccess(context)
            val stats = if (uGranted) usageStatsRepository.getTodayUsageMillis() else emptyMap()
            Triple(uGranted, nGranted, stats)
        }
        hasUsageAccess = usageGranted
        hasNotificationAccess = notifGranted
        usageMillisByPackage = usageMap
    }

    // Live clock time and battery level for TopLeftMorphPill STATUS mode.
    var timeText by remember {
        mutableStateOf(formatCurrentTime(context))
    }
    var batteryPercent by remember {
        mutableIntStateOf(readBatteryPercent(context))
    }

    LaunchedEffect(resumeTick) {
        timeText = formatCurrentTime(context)
        batteryPercent = readBatteryPercent(context)
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        timeText = formatCurrentTime(context)
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        batteryPercent = extractBatteryPercent(intent)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val statusSnapshot = remember(timeText, batteryPercent, hasNotificationAccess, rawNotificationCount) {
        StatusSnapshot(
            timeText = timeText,
            batteryPercent = batteryPercent,
            notificationCount = if (hasNotificationAccess) rawNotificationCount else 0
        )
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pagerState = rememberPagerState(initialPage = PAGE_HOME, pageCount = { 2 })

    // Track each arrival onto Page 0 (Panels) so MorphingActionBar briefly shows "Add Panel" before shrinking to +.
    var panelEntryTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage == PAGE_PANELS) {
            panelEntryTick++
        }
    }

    // Search open/close handoff: SearchScreen stays mounted during its close glide back to Home coordinates.
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var isSearchOverlayMounted by rememberSaveable { mutableStateOf(false) }
    var searchMode by rememberSaveable { mutableStateOf(SearchMode.NORMAL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchRiseSettled by remember { mutableStateOf(false) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var isPanelEditMode by rememberSaveable { mutableStateOf(false) }
    var showWidgetPicker by rememberSaveable { mutableStateOf(false) }
    var pendingChallenge by remember { mutableStateOf<PendingChallenge?>(null) }

    // Shared Home app centers reported by HomeScreen for smooth Search open/close glides.
    // Stored in a state holder (read only when SearchScreen is mounted) so updates never recompose LauncherRoot while idle.
    val homeAppPositionsState = remember { mutableStateOf<Map<String, Offset>>(emptyMap()) }
    val onHomeAppPositionsChanged = remember {
        { positions: Map<String, Offset> ->
            homeAppPositionsState.value = positions
        }
    }

    val isRotationActive by remember(pagerState) {
        derivedStateOf {
            isActivityResumed &&
                !isSettingsOpen &&
                (pagerState.currentPage == PAGE_HOME ||
                    pagerState.isScrollInProgress ||
                    isSearchOverlayMounted)
        }
    }
    LaunchedEffect(isRotationActive) {
        if (!isRotationActive) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSeconds = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                        .coerceIn(0f, 0.1f)
                    sharedRotationDegreesState.floatValue =
                        (sharedRotationDegreesState.floatValue + dtSeconds * SHARED_ROTATION_DEG_PER_SECOND) % 360f
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    fun openSearch(mode: SearchMode) {
        searchMode = mode
        isSearchRiseSettled = false
        isSearchOverlayMounted = true
        isSearchOpen = true
    }

    fun closeSearchSmoothly() {
        isSearchOpen = false
        isSearchRiseSettled = false
    }

    fun closeSearchImmediately() {
        isSearchOpen = false
        isSearchOverlayMounted = false
        isSearchRiseSettled = false
        searchMode = SearchMode.NORMAL
        searchQuery = ""
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            isSearchOverlayMounted = true
        } else {
            isSearchRiseSettled = false
        }
    }

    LaunchedEffect(pagerState.currentPage, settings.savedWidgets.isEmpty()) {
        if (pagerState.currentPage != PAGE_PANELS || settings.savedWidgets.isEmpty()) {
            isPanelEditMode = false
        }
    }

    // Shared DotGridBackground touch-warp state kept in state holders (never read in LauncherRoot composition).
    val touchWarpPositionState = remember { mutableStateOf<Offset?>(null) }
    val touchWarpIntensityState = remember { mutableFloatStateOf(0f) }
    val touchWarpPositionProvider = remember { { touchWarpPositionState.value } }
    val touchWarpIntensityProvider = remember { { touchWarpIntensityState.floatValue } }
    val onTouchWarpChanged = remember {
        { position: Offset?, intensity: Float ->
            touchWarpPositionState.value = position
            touchWarpIntensityState.floatValue = intensity
        }
    }

    LaunchedEffect(isSettingsOpen, pendingChallenge) {
        if (isSettingsOpen || pendingChallenge != null) {
            touchWarpPositionState.value = null
            touchWarpIntensityState.floatValue = 0f
        }
    }

    // Hoist BOTH physics controllers at root so positions and timers survive all HorizontalPager swipes.
    val floatingPhysicsEngine = remember { FloatingPhysicsEngine() }
    val navBarDriftController = remember { NavBarDriftController() }
    var navBarBounds by remember { mutableStateOf<NavBarBounds?>(null) }
    val navBarStateHolder = remember {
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
    val navBarStateProvider = remember { { navBarStateHolder.value } }
    val searchCenterXPxProvider = remember {
        { navBarStateHolder.value.searchCenterX.takeIf { it > 0f } }
    }
    var isPillPressed by remember { mutableStateOf(false) }
    var isSearchBarPressed by remember { mutableStateOf(false) }

    val navSideMarginPx = with(density) { 16.dp.toPx() }
    val navMinGapPx = with(density) { 12.dp.toPx() }

    // Defer pager offset fraction reads into a lambda + derivedStateOf so swiping never recomposes LauncherRoot per frame.
    val widgetPageFractionProvider = remember(pagerState) {
        {
            (1f - (pagerState.currentPage + pagerState.currentPageOffsetFraction)).coerceIn(0f, 1f)
        }
    }
    val isLeavingHomePage by remember(pagerState) {
        derivedStateOf {
            pagerState.currentPage != PAGE_HOME ||
                pagerState.isScrollInProgress ||
                widgetPageFractionProvider() > 0.01f
        }
    }

    val isSearchClosing = !isSearchOpen && isSearchOverlayMounted
    val isHomePhysicsPaused = isSearchOpen ||
        isSearchClosing ||
        isSettingsOpen ||
        showWidgetPicker ||
        pendingChallenge != null ||
        isLeavingHomePage ||
        !isActivityResumed

    val isNavDriftPaused = isHomePhysicsPaused || isPillPressed || isSearchBarPressed
    val latestAggressiveness by rememberUpdatedState(settings.aggressiveness)

    LaunchedEffect(navBarBounds) {
        val bounds = navBarBounds ?: return@LaunchedEffect
        navBarStateHolder.value = navBarDriftController.initialize(bounds)
    }

    LaunchedEffect(isNavDriftPaused) {
        navBarDriftController.setPaused(isNavDriftPaused)
    }

    LaunchedEffect(navBarBounds, isNavDriftPaused) {
        val bounds = navBarBounds ?: return@LaunchedEffect
        if (isNavDriftPaused) {
            navBarStateHolder.value = navBarDriftController.currentState()
            return@LaunchedEffect
        }
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                val deltaMs = if (lastFrameNanos == 0L) {
                    0L
                } else {
                    ((frameNanos - lastFrameNanos) / 1_000_000L).coerceIn(0L, MAX_PHYSICS_FRAME_DELTA_MS)
                }
                lastFrameNanos = frameNanos
                navBarStateHolder.value = navBarDriftController.step(
                    deltaMs = deltaMs,
                    bounds = bounds,
                    aggressiveness = latestAggressiveness,
                    isPaused = false
                )
            }
        }
    }

    LaunchedEffect(homePressTick) {
        if (homePressTick > 0) {
            haptics.cancelHold()
            pendingChallenge = null
            showWidgetPicker = false
            isPanelEditMode = false
            isSettingsOpen = false
            closeSearchImmediately()
            touchWarpPositionState.value = null
            touchWarpIntensityState.floatValue = 0f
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
            closeSearchImmediately()
            appRepository.launchApp(app)
        }
    }

    // Intercept Back across all launcher surfaces: Page 0 returns to Page 1; Page 1 stays on Home.
    BackHandler(enabled = true) {
        when {
            pendingChallenge != null -> pendingChallenge = null
            showWidgetPicker -> showWidgetPicker = false
            isSettingsOpen -> isSettingsOpen = false
            isSearchOpen -> closeSearchSmoothly()
            isSearchOverlayMounted -> {
                // Smooth close animation already in progress.
            }
            isPanelEditMode -> isPanelEditMode = false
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

    LaunchedEffect(settings.isFullScreen) {
        onFullScreenChanged(settings.isFullScreen)
    }

    DriftLauncherTheme(themeMode = settings.themeMode) {
        val hasWidgets = settings.savedWidgets.isNotEmpty()
        val isOnPanelPage = pagerState.currentPage == PAGE_PANELS
        val morphBarMode = when {
            isSearchOpen -> MorphBarMode.SEARCH_INPUT
            isOnPanelPage && hasWidgets -> MorphBarMode.ADD_WIDGET_CIRCLE
            isOnPanelPage -> MorphBarMode.ADD_WIDGET_PILL
            else -> MorphBarMode.SEARCH_ICON
        }

        val topPillMode = when {
            isSettingsOpen -> TopPillMode.HIDDEN
            isSearchOpen -> TopPillMode.SETTINGS
            isOnPanelPage -> TopPillMode.PANEL_EDIT
            settings.isFullScreen -> TopPillMode.STATUS
            else -> TopPillMode.HIDDEN
        }

        val hideFloatingAppsForSearch = (isSearchOpen || isSearchOverlayMounted) && !isSettingsOpen

        Box(modifier = Modifier.fillMaxSize()) {
            // Shared full-screen cached sparse dim dot-grid + zero-allocation wandering line background.
            DotGridBackground(
                isDarkTheme = darkTheme,
                touchPositionProvider = touchWarpPositionProvider,
                warpIntensityProvider = touchWarpIntensityProvider,
                isPaused = isSettingsOpen || !isActivityResumed,
                modifier = Modifier.fillMaxSize()
            )

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isSearchOpen &&
                    !isSearchOverlayMounted &&
                    !isSettingsOpen &&
                    !showWidgetPicker &&
                    !isPanelEditMode,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    PAGE_PANELS -> WidgetPage(
                        savedWidgets = settings.savedWidgets,
                        widgetHostController = widgetHostController,
                        isEditMode = isPanelEditMode,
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
                        onWidgetSpanChanged = { widgetId, newSpanColumns ->
                            scope.launch { preferences.updateWidgetSpan(widgetId, newSpanColumns) }
                        },
                        onWidgetsReordered = { orderedIds ->
                            scope.launch { preferences.reorderWidgets(orderedIds) }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    PAGE_HOME -> HomeScreen(
                        physicsEngine = floatingPhysicsEngine,
                        isPhysicsPaused = isHomePhysicsPaused,
                        homeApps = homeApps,
                        essentialApps = essentialApps,
                        aggressiveness = settings.aggressiveness,
                        usageMillisByPackage = usageMillisByPackage,
                        monochromeIcons = settings.monochromeIcons,
                        isFullScreen = settings.isFullScreen,
                        hideFloatingAppsForSearch = hideFloatingAppsForSearch,
                        sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                        haptics = haptics,
                        navBarStateProvider = navBarStateProvider,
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
                        onTouchWarpChanged = onTouchWarpChanged,
                        onHomeAppPositionsChanged = onHomeAppPositionsChanged,
                        getAppIcon = getAppIcon,
                        onLaunchFloatingApp = ::launchWithFriction,
                        onLaunchEssentialApp = { app -> appRepository.launchApp(app) },
                        onOpenSettings = { isSettingsOpen = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Mounted across open AND close glides so HomeScreen reveals & unpauses only once Search finishes returning.
            if (isSearchOverlayMounted && !isSettingsOpen) {
                SearchScreen(
                    isSearchOpen = isSearchOpen,
                    searchMode = searchMode,
                    allApps = allApps,
                    homePackages = settings.homePackages,
                    homeAppPositions = homeAppPositionsState.value,
                    searchQuery = searchQuery,
                    cachedImeHeightDp = settings.cachedImeHeightDp,
                    cachedImeHeightPx = settings.cachedImeHeightPx,
                    monochromeIcons = settings.monochromeIcons,
                    isSearchRiseSettled = isSearchRiseSettled,
                    sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                    haptics = haptics,
                    getAppIcon = getAppIcon,
                    isAppUninstallable = appRepository::isUninstallable,
                    onAppTap = ::launchWithFriction,
                    onUninstallApp = { app ->
                        appRepository.requestUninstall(app.packageName)
                    },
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
                    onTouchWarpChanged = onTouchWarpChanged,
                    onSearchCloseAnimationFinished = {
                        if (!isSearchOpen) {
                            isSearchOverlayMounted = false
                            searchMode = SearchMode.NORMAL
                            searchQuery = ""
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Persistent top-left morphing pill across Panel (Edit), Main (Status in Full Screen), and Search (Settings).
            TopLeftMorphPill(
                mode = topPillMode,
                statusSnapshot = statusSnapshot,
                isPanelEditMode = isPanelEditMode,
                onTogglePanelEdit = {
                    if (settings.savedWidgets.isNotEmpty()) {
                        isPanelEditMode = !isPanelEditMode
                    } else {
                        isPanelEditMode = false
                    }
                },
                onOpenSettings = { isSettingsOpen = true },
                modifier = Modifier.align(Alignment.TopStart)
            )

            if (!isSettingsOpen) {
                MorphingActionBar(
                    mode = morphBarMode,
                    widgetPageFractionProvider = widgetPageFractionProvider,
                    searchCenterXPxProvider = searchCenterXPxProvider,
                    hasWidgets = hasWidgets,
                    isOnPanelPage = isOnPanelPage,
                    panelEntryTick = panelEntryTick,
                    isSearchOpen = isSearchOpen,
                    searchMode = searchMode,
                    searchQuery = searchQuery,
                    cachedImeHeightDp = settings.cachedImeHeightDp,
                    cachedImeHeightPx = settings.cachedImeHeightPx,
                    haptics = haptics,
                    onSearchQueryChange = { searchQuery = it },
                    onSearchIconClick = { openSearch(SearchMode.NORMAL) },
                    onSearchLongPress = { openSearch(SearchMode.UNINSTALL) },
                    onAddWidgetClick = { showWidgetPicker = true },
                    onClearOrCloseSearch = {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        } else {
                            closeSearchSmoothly()
                        }
                    },
                    onPressStateChanged = { pressed -> isSearchBarPressed = pressed },
                    onSearchRiseFinished = { isSearchRiseSettled = true },
                    onImeHeightMeasuredPx = { measuredPx ->
                        scope.launch { preferences.setCachedImeHeightPx(measuredPx) }
                    },
                    isLightTheme = !darkTheme,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            AnimatedVisibility(
                visible = isSettingsOpen,
                enter = fadeIn(tween(durationMillis = 360, easing = FastOutSlowInEasing)) +
                    slideInVertically(
                        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                        initialOffsetY = { it / 12 }
                    ),
                exit = fadeOut(tween(durationMillis = 280, easing = FastOutSlowInEasing)) +
                    slideOutVertically(
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                        targetOffsetY = { it / 12 }
                    ),
                modifier = Modifier.fillMaxSize()
            ) {
                SettingsScreen(
                    settings = settings,
                    allApps = allApps,
                    resolvedEssentialPackages = resolvedEssentialPackages,
                    hasUsageAccess = hasUsageAccess,
                    hasNotificationAccess = hasNotificationAccess,
                    getAppIcon = getAppIcon,
                    onBack = { isSettingsOpen = false },
                    onThemeModeChange = { mode ->
                        scope.launch { preferences.setThemeMode(mode) }
                    },
                    onFullScreenChange = { enabled ->
                        scope.launch { preferences.setFullScreen(enabled) }
                    },
                    onMonochromeIconsChange = { enabled ->
                        scope.launch { preferences.setMonochromeIcons(enabled) }
                    },
                    onAggressivenessChange = { value ->
                        scope.launch { preferences.setAggressiveness(value) }
                    },
                    onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                    onOpenNotificationAccessSettings = onOpenNotificationAccessSettings,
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
                        closeSearchImmediately()
                        appRepository.launchApp(target)
                    }
                )
            }
        }
    }
}

private fun formatCurrentTime(context: Context): String {
    return DateFormat.getTimeFormat(context).format(Date())
}

private fun readBatteryPercent(context: Context): Int {
    val batteryIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    return extractBatteryPercent(batteryIntent)
}

private fun extractBatteryPercent(intent: Intent?): Int {
    if (intent == null) return 100
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return 100
    return ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
}
