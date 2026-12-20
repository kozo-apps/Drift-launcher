package com.madebykozo.driftlauncher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.madebykozo.driftlauncher.data.AppRepository
import com.madebykozo.driftlauncher.data.LauncherPreferences
import com.madebykozo.driftlauncher.data.UsageStatsRepository
import com.madebykozo.driftlauncher.domain.ChallengeGenerator
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.ChallengeQuestion
import com.madebykozo.driftlauncher.model.LauncherSettings
import com.madebykozo.driftlauncher.model.MorphBarMode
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAGE_HOME = 0
private const val PAGE_WIDGETS = 1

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
    val pagerState = rememberPagerState(initialPage = PAGE_HOME, pageCount = { 2 })

    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var showWidgetPicker by rememberSaveable { mutableStateOf(false) }
    var pendingChallenge by remember { mutableStateOf<PendingChallenge?>(null) }

    LaunchedEffect(homePressTick) {
        if (homePressTick > 0) {
            pendingChallenge = null
            showWidgetPicker = false
            isSettingsOpen = false
            isSearchOpen = false
            searchQuery = ""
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

    // Intercept Back across all launcher surfaces and suppress exiting Main screen.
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
                // Already on Main home screen: suppress back exit for launcher stability.
            }
        }
    }

    val darkTheme = isDarkThemeActive(settings.themeMode)
    LaunchedEffect(darkTheme) {
        onDarkThemeChanged(darkTheme)
    }

    DriftLauncherTheme(themeMode = settings.themeMode) {
        val pagerOffsetFraction =
            (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
        val hasWidgets = settings.savedWidgets.isNotEmpty()
        val morphBarMode = when {
            isSearchOpen -> MorphBarMode.SEARCH_INPUT
            pagerState.currentPage == PAGE_WIDGETS && hasWidgets -> MorphBarMode.ADD_WIDGET_CIRCLE
            pagerState.currentPage == PAGE_WIDGETS -> MorphBarMode.ADD_WIDGET_PILL
            else -> MorphBarMode.SEARCH_ICON
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isSearchOpen && !isSettingsOpen && !showWidgetPicker,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    PAGE_HOME -> HomeScreen(
                        homeApps = homeApps,
                        essentialApps = essentialApps,
                        aggressiveness = settings.aggressiveness,
                        usageMillisByPackage = usageMillisByPackage,
                        getAppIcon = appRepository::getAppIcon,
                        onLaunchFloatingApp = ::launchWithFriction,
                        onLaunchEssentialApp = { app -> appRepository.launchApp(app) },
                        onOpenSettings = { isSettingsOpen = true },
                        modifier = Modifier.fillMaxSize()
                    )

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
                    onAppLongPressAddToHome = { app ->
                        when {
                            app.packageName in settings.homePackages -> true
                            settings.homePackages.size >= LauncherPreferences.MAX_HOME_APPS -> false
                            else -> {
                                scope.launch { preferences.addHomePackage(app.packageName) }
                                true
                            }
                        }
                    },
                    onOpenSettings = { isSettingsOpen = true },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isSettingsOpen) {
                MorphingActionBar(
                    mode = morphBarMode,
                    pagerOffsetFraction = pagerOffsetFraction,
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
