package com.madebykozo.driftlauncher.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.madebykozo.driftlauncher.domain.SearchWavyMotion
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.HomePinResult
import com.madebykozo.driftlauncher.model.SearchMode
import com.madebykozo.driftlauncher.ui.components.ShapeProgressRing
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val SEARCH_ICON_SIZE = 90.dp
private val SEARCH_ITEM_WIDTH = 98.dp
private val SEARCH_INNER_ICON_SIZE = 36.dp
private val SEARCH_ITEM_VERTICAL_PADDING = 4.dp
private val TOP_PILL_CLEARANCE = 68.dp

// 64.dp narrower search bar + 16.dp bottom margin + 16.dp breathing gap above the bar
private val SEARCH_BAR_CLEARANCE = 96.dp
private val UNINSTALL_CONTAINER_DARK = Color(0xFF2D1C1D)
private val UNINSTALL_CONTAINER_LIGHT = Color(0xFFFCE8E6)
private const val CLUSTER_COLUMNS = 3
private const val MAX_HOME_APPS = 6
private const val OPEN_GLIDE_DURATION_MS = 560
private const val CLOSE_GLIDE_DURATION_MS = 440
private const val IME_RECONCILE_DURATION_MS = 220
private const val IME_SETTLE_DEBOUNCE_MS = 180L
private const val IME_MIN_CACHED_DP = 180
private const val IME_MAX_CACHED_DP = 480
private const val IME_DEADBAND_PX = 2f
private const val FEEDBACK_DURATION_MS = 2000L
private const val HOLD_START_DELAY_MS = 80L
private const val HOLD_TOGGLE_MS = 580L
private const val TAP_MAX_DURATION_MS = 240L
private const val HOLD_EXPAND_SCALE = 1.18f

private data class SearchDisplayEntry(
    val app: AppInfo,
    val shapeIndex: Int,
    val isPinnedToHome: Boolean
)

@Composable
fun SearchScreen(
    isSearchOpen: Boolean,
    searchMode: SearchMode,
    allApps: List<AppInfo>,
    homePackages: List<String>,
    homeAppPositions: Map<String, Offset>,
    searchQuery: String,
    cachedImeHeightDp: Int,
    cachedImeHeightPx: Int,
    monochromeIcons: Boolean,
    isSearchRiseSettled: Boolean,
    sharedRotationDegrees: Float,
    haptics: HapticFeedbackController,
    getAppIcon: (String) -> ImageBitmap?,
    isAppUninstallable: (String) -> Boolean,
    onAppTap: (AppInfo) -> Unit,
    onUninstallApp: (AppInfo) -> Unit,
    onToggleHomeApp: (AppInfo) -> HomePinResult,
    onTouchWarpChanged: (position: Offset?, intensity: Float) -> Unit,
    onSearchCloseAnimationFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ownPackageName = context.packageName
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { SearchWavyMotion.MAX_RADIUS_DP.dp.toPx() }
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnSearchCloseAnimationFinished by rememberUpdatedState(onSearchCloseAnimationFinished)

    val isUninstallMode = searchMode == SearchMode.UNINSTALL
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val iconContainerColor by animateColorAsState(
        targetValue = if (isUninstallMode) {
            if (isDarkSurface) UNINSTALL_CONTAINER_DARK else UNINSTALL_CONTAINER_LIGHT
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "search_icon_container_color"
    )

    // Snapshot frozen pre-open Home coordinates on mount; fall back to latestHomeAppPositions for newly pinned apps.
    val capturedHomePositions = remember { homeAppPositions.toMap() }
    val latestHomeAppPositions by rememberUpdatedState(homeAppPositions)
    val transitionProgress = remember { Animatable(0f) }
    var isOpenSettled by remember { mutableStateOf(false) }

    val wavyActivation by animateFloatAsState(
        targetValue = if (isSearchOpen && isSearchRiseSettled) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "search_wavy_activation"
    )

    val trimmedQuery = searchQuery.trim()
    val homePackageSet = remember(homePackages) { homePackages.toSet() }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }
    val homeIndexByPackage = remember(homePackages, appsByPackage) {
        homePackages
            .mapNotNull { pkg -> appsByPackage[pkg] }
            .take(MAX_HOME_APPS)
            .withIndex()
            .associate { (idx, app) -> app.packageName to idx }
    }

    // Normal mode: empty query shows Main screen apps (up to 6); non-empty query searches all installed + Home apps.
    // Uninstall mode: excludes launcher's own package and filters strictly to uninstallable apps.
    val displayedEntries = remember(
        allApps,
        appsByPackage,
        homePackages,
        homePackageSet,
        homeIndexByPackage,
        trimmedQuery,
        searchMode,
        ownPackageName,
        isAppUninstallable
    ) {
        val isEligible: (AppInfo) -> Boolean = if (searchMode == SearchMode.UNINSTALL) {
            { app -> app.packageName != ownPackageName && isAppUninstallable(app.packageName) }
        } else {
            { true }
        }

        if (trimmedQuery.isEmpty()) {
            val homeMatches = homePackages
                .mapNotNull { pkg -> appsByPackage[pkg] }
                .filter(isEligible)
                .take(MAX_HOME_APPS)

            if (searchMode == SearchMode.UNINSTALL && homeMatches.isEmpty()) {
                allApps
                    .filter(isEligible)
                    .take(MAX_HOME_APPS)
                    .mapIndexed { index, app ->
                        SearchDisplayEntry(
                            app = app,
                            shapeIndex = homeIndexByPackage[app.packageName] ?: index,
                            isPinnedToHome = app.packageName in homePackageSet
                        )
                    }
            } else {
                homeMatches.mapIndexed { index, app ->
                    SearchDisplayEntry(
                        app = app,
                        shapeIndex = homeIndexByPackage[app.packageName] ?: index,
                        isPinnedToHome = true
                    )
                }
            }
        } else {
            val seen = LinkedHashSet<String>()
            val pinnedMatches = ArrayList<AppInfo>()
            val otherMatches = ArrayList<AppInfo>()

            for (pkg in homePackages) {
                val app = appsByPackage[pkg] ?: continue
                if (isEligible(app) && matchesQuery(app, trimmedQuery) && seen.add(app.packageName)) {
                    pinnedMatches.add(app)
                }
            }
            for (app in allApps) {
                if (isEligible(app) && matchesQuery(app, trimmedQuery) && seen.add(app.packageName)) {
                    if (app.packageName in homePackageSet) {
                        pinnedMatches.add(app)
                    } else {
                        otherMatches.add(app)
                    }
                }
            }

            val combined = pinnedMatches + otherMatches
            combined.mapIndexed { index, app ->
                val pinned = app.packageName in homePackageSet
                val resolvedShapeIndex = homeIndexByPackage[app.packageName] ?: index
                SearchDisplayEntry(
                    app = app,
                    shapeIndex = resolvedShapeIndex,
                    isPinnedToHome = pinned
                )
            }
        }
    }

    val displayedRows = remember(displayedEntries) {
        displayedEntries.chunked(CLUSTER_COLUMNS)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(trimmedQuery, searchMode) {
        if (trimmedQuery.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    // Continuous local clock used strictly for SearchWavyMotion (never for outer shape rotation).
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var startNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                timeSeconds = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackTriggerId by remember { mutableLongStateOf(0L) }

    fun showFeedback(message: String) {
        feedbackMessage = message
        feedbackTriggerId = System.nanoTime()
    }

    LaunchedEffect(feedbackTriggerId) {
        if (feedbackMessage != null) {
            delay(FEEDBACK_DURATION_MS)
            feedbackMessage = null
        }
    }

    LaunchedEffect(searchMode) {
        if (searchMode == SearchMode.UNINSTALL) {
            feedbackMessage = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            latestOnTouchWarpChanged(null, 0f)
            latestHaptics.cancelHold()
        }
    }

    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val liveImeBottomPx = WindowInsets.ime.getBottom(density)
        val imeOpenThresholdPx = navBarBottomPx + with(density) { 80.dp.toPx() }
        val isRealImeVisible = liveImeBottomPx > imeOpenThresholdPx

        var hasRealImeShownDuringSession by remember { mutableStateOf(false) }
        var hasRealImeSettled by remember { mutableStateOf(false) }

        LaunchedEffect(isSearchOpen, isRealImeVisible) {
            if (!isSearchOpen) {
                hasRealImeShownDuringSession = false
                hasRealImeSettled = false
            } else if (isRealImeVisible) {
                hasRealImeShownDuringSession = true
            } else {
                hasRealImeSettled = false
            }
        }

        LaunchedEffect(isSearchOpen, isRealImeVisible, liveImeBottomPx) {
            if (isSearchOpen && isRealImeVisible) {
                hasRealImeSettled = false
                delay(IME_SETTLE_DEBOUNCE_MS)
                hasRealImeSettled = true
            }
        }

        // Pixel-accurate bottom clearance matching MorphingActionBar (same 0.62f clamp & <= 2px deadband)
        // so the centered cluster targets its exact final Y on frame 1 with zero post-keyboard micro-nudge.
        val maxImeHeightPx = (maxHeightPx * 0.62f).coerceAtLeast(navBarBottomPx)
        val fallbackImePx = with(density) {
            cachedImeHeightDp.coerceIn(IME_MIN_CACHED_DP, IME_MAX_CACHED_DP).dp.toPx()
        }
        val predictedImePx = (
            if (cachedImeHeightPx > 0) cachedImeHeightPx.toFloat() else fallbackImePx
        ).coerceIn(navBarBottomPx, maxImeHeightPx)

        val reconciledImeAnim = remember { Animatable(predictedImePx) }
        var activeTargetImePx by remember { mutableFloatStateOf(predictedImePx) }

        val clampedLiveImePx = liveImeBottomPx.toFloat().coerceIn(navBarBottomPx, maxImeHeightPx)

        LaunchedEffect(
            isSearchOpen,
            isRealImeVisible,
            hasRealImeShownDuringSession,
            hasRealImeSettled,
            clampedLiveImePx,
            predictedImePx,
            navBarBottomPx
        ) {
            if (!isSearchOpen) return@LaunchedEffect

            val candidateTargetPx = when {
                isRealImeVisible -> {
                    if (hasRealImeSettled) {
                        clampedLiveImePx
                    } else if (clampedLiveImePx > activeTargetImePx + IME_DEADBAND_PX) {
                        clampedLiveImePx
                    } else {
                        activeTargetImePx
                    }
                }
                hasRealImeShownDuringSession -> navBarBottomPx
                else -> predictedImePx
            }

            if (abs(candidateTargetPx - activeTargetImePx) > IME_DEADBAND_PX) {
                activeTargetImePx = candidateTargetPx
            }
        }

        LaunchedEffect(isSearchOpen, activeTargetImePx) {
            if (isSearchOpen && abs(reconciledImeAnim.value - activeTargetImePx) > 0.5f) {
                reconciledImeAnim.animateTo(
                    targetValue = activeTargetImePx,
                    animationSpec = tween(
                        durationMillis = IME_RECONCILE_DURATION_MS,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }

        LaunchedEffect(isSearchOpen) {
            if (isSearchOpen) {
                isOpenSettled = false
                if (transitionProgress.value <= 0.001f) {
                    activeTargetImePx = predictedImePx
                    reconciledImeAnim.snapTo(predictedImePx)
                }
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = OPEN_GLIDE_DURATION_MS,
                        easing = FastOutSlowInEasing
                    )
                )
                isOpenSettled = true
            } else {
                isOpenSettled = false
                feedbackMessage = null
                latestOnTouchWarpChanged(null, 0f)
                latestHaptics.cancelHold()
                transitionProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = CLOSE_GLIDE_DURATION_MS,
                        easing = FastOutSlowInEasing
                    )
                )
                latestOnSearchCloseAnimationFinished()
            }
        }

        val searchBarClearancePx = with(density) { SEARCH_BAR_CLEARANCE.toPx() }
        val effectiveSearchBottomPx = maxOf(reconciledImeAnim.value, navBarBottomPx) + searchBarClearancePx
        val effectiveSearchBottomDp = with(density) { effectiveSearchBottomPx.toDp() }

        // Smoothly fading dim scrim synchronized with open/close glide progress.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = transitionProgress.value.coerceIn(0f, 1f) }
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
        )

        // Content anchored directly above the narrower search bar (using predicted/reconciled IME height),
        // while respecting top cutout + TopLeftMorphPill clearance.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(topSafeInsets)
                .padding(
                    top = TOP_PILL_CLEARANCE,
                    bottom = effectiveSearchBottomDp,
                    start = 12.dp,
                    end = 12.dp
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val availableHeight = maxHeight
            val itemWidth = ((maxWidth - 20.dp) / CLUSTER_COLUMNS).coerceIn(88.dp, SEARCH_ITEM_WIDTH)
            val shapeSize = (itemWidth - 8.dp).coerceIn(84.dp, SEARCH_ICON_SIZE)
            val iconBoxSize = (shapeSize + 6.dp).coerceAtMost(itemWidth)

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                // Floating confirmation pill (Added / Removed / Full) positioned cleanly above results
                AnimatedVisibility(
                    visible = feedbackMessage != null && isSearchOpen && !isUninstallMode,
                    enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 2 },
                    exit = fadeOut(tween(220)) + slideOutVertically(tween(240)) { it / 2 },
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    feedbackMessage?.let { text ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                            shadowElevation = 6.dp
                        ) {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                if (trimmedQuery.isEmpty()) {
                    // Centered 3-column cluster gliding from & back to exact Home coordinates when pinned.
                    // Kept unclipped during open/close glide so icons travel smoothly across the entire screen.
                    if (displayedRows.isNotEmpty()) {
                        val needsCompactScroll = availableHeight < 252.dp && isOpenSettled
                        val clusterModifier = if (needsCompactScroll) {
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        } else {
                            Modifier.fillMaxWidth()
                        }

                        Column(
                            modifier = clusterModifier,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            displayedRows.forEach { rowEntries ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(
                                        space = 10.dp,
                                        alignment = Alignment.CenterHorizontally
                                    ),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowEntries.forEach { entry ->
                                        key(entry.app.packageName) {
                                            val homeCenter = if (entry.isPinnedToHome) {
                                                capturedHomePositions[entry.app.packageName]
                                                    ?: latestHomeAppPositions[entry.app.packageName]
                                            } else {
                                                null
                                            }
                                            SearchAppItem(
                                                app = entry.app,
                                                shapeIndex = entry.shapeIndex,
                                                isPinnedToHome = entry.isPinnedToHome,
                                                showPinnedDot = false,
                                                isSearchOpen = isSearchOpen,
                                                searchMode = searchMode,
                                                containerColor = iconContainerColor,
                                                monochromeIcons = monochromeIcons,
                                                sharedRotationDegrees = sharedRotationDegrees,
                                                haptics = haptics,
                                                icon = getAppIcon(entry.app.packageName),
                                                itemWidth = itemWidth,
                                                shapeSize = shapeSize,
                                                iconBoxSize = iconBoxSize,
                                                maxRadiusPx = maxRadiusPx,
                                                homeCenter = homeCenter,
                                                transitionProgressProvider = { transitionProgress.value },
                                                wavyActivationProvider = { wavyActivation },
                                                timeSecondsProvider = { timeSeconds },
                                                onTouchWarpChanged = latestOnTouchWarpChanged,
                                                onTap = {
                                                    if (isUninstallMode) {
                                                        onUninstallApp(entry.app)
                                                    } else {
                                                        onAppTap(entry.app)
                                                    }
                                                },
                                                onHoldToggleComplete = {
                                                    if (!isUninstallMode) {
                                                        when (onToggleHomeApp(entry.app)) {
                                                            HomePinResult.ADDED -> {
                                                                showFeedback("Added ${entry.app.label}")
                                                            }

                                                            HomePinResult.REMOVED -> {
                                                                showFeedback("Removed ${entry.app.label}")
                                                            }

                                                            HomePinResult.FULL -> {
                                                                showFeedback("Main screen full ($MAX_HOME_APPS max)")
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (isUninstallMode) {
                        Text(
                            text = "No uninstallable apps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(bottom = 16.dp)
                                .graphicsLayer { alpha = transitionProgress.value.coerceIn(0f, 1f) }
                        )
                    }
                } else if (displayedRows.isEmpty()) {
                    Text(
                        text = "No matches",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(bottom = 16.dp)
                            .graphicsLayer { alpha = transitionProgress.value.coerceIn(0f, 1f) }
                    )
                } else {
                    // Centered results directly above the search bar; shrinks to fit 1-6 items and
                    // scrolls lazily when more results exceed available height above the search bar.
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(
                            items = displayedRows,
                            key = { _, row -> row.joinToString("|") { it.app.packageName } }
                        ) { _, rowEntries ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(
                                    space = 10.dp,
                                    alignment = Alignment.CenterHorizontally
                                ),
                                verticalAlignment = Alignment.Top
                            ) {
                                rowEntries.forEach { entry ->
                                    key(entry.app.packageName) {
                                        val homeCenter = if (entry.isPinnedToHome) {
                                            capturedHomePositions[entry.app.packageName]
                                                ?: latestHomeAppPositions[entry.app.packageName]
                                        } else {
                                            null
                                        }
                                        SearchAppItem(
                                            app = entry.app,
                                            shapeIndex = entry.shapeIndex,
                                            isPinnedToHome = entry.isPinnedToHome,
                                            showPinnedDot = !isUninstallMode && entry.isPinnedToHome,
                                            isSearchOpen = isSearchOpen,
                                            searchMode = searchMode,
                                            containerColor = iconContainerColor,
                                            monochromeIcons = monochromeIcons,
                                            sharedRotationDegrees = sharedRotationDegrees,
                                            haptics = haptics,
                                            icon = getAppIcon(entry.app.packageName),
                                            itemWidth = itemWidth,
                                            shapeSize = shapeSize,
                                            iconBoxSize = iconBoxSize,
                                            maxRadiusPx = maxRadiusPx,
                                            homeCenter = homeCenter,
                                            transitionProgressProvider = { transitionProgress.value },
                                            wavyActivationProvider = { wavyActivation },
                                            timeSecondsProvider = { timeSeconds },
                                            onTouchWarpChanged = latestOnTouchWarpChanged,
                                            onTap = {
                                                if (isUninstallMode) {
                                                    onUninstallApp(entry.app)
                                                } else {
                                                    onAppTap(entry.app)
                                                }
                                            },
                                            onHoldToggleComplete = {
                                                if (!isUninstallMode) {
                                                    when (onToggleHomeApp(entry.app)) {
                                                        HomePinResult.ADDED -> {
                                                            showFeedback("Added ${entry.app.label}")
                                                        }

                                                        HomePinResult.REMOVED -> {
                                                            showFeedback("Removed ${entry.app.label}")
                                                        }

                                                        HomePinResult.FULL -> {
                                                            showFeedback("Main screen full ($MAX_HOME_APPS max)")
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun matchesQuery(app: AppInfo, query: String): Boolean {
    return app.label.contains(query, ignoreCase = true) ||
        app.packageName.contains(query, ignoreCase = true)
}

@Composable
private fun SearchAppItem(
    app: AppInfo,
    shapeIndex: Int,
    isPinnedToHome: Boolean,
    showPinnedDot: Boolean,
    isSearchOpen: Boolean,
    searchMode: SearchMode,
    containerColor: Color,
    monochromeIcons: Boolean,
    sharedRotationDegrees: Float,
    haptics: HapticFeedbackController,
    icon: ImageBitmap?,
    itemWidth: Dp,
    shapeSize: Dp,
    iconBoxSize: Dp,
    maxRadiusPx: Float,
    homeCenter: Offset?,
    transitionProgressProvider: () -> Float,
    wavyActivationProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onTap: () -> Unit,
    onHoldToggleComplete: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val seed = remember(app.packageName) { app.packageName.hashCode() }

    val iconBoxSizePx = with(density) { iconBoxSize.toPx() }
    val topPaddingPx = with(density) { SEARCH_ITEM_VERTICAL_PADDING.toPx() }

    // Measured on the outer non-translating Box so graphicsLayer glide never creates a layout feedback loop.
    var targetIconCenterInRoot by remember(app.packageName) { mutableStateOf<Offset?>(null) }
    var isHeld by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    val holdScale by animateFloatAsState(
        targetValue = if (isHeld) HOLD_EXPAND_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 165f),
        label = "search_hold_scale"
    )

    val latestIsSearchOpen by rememberUpdatedState(isSearchOpen)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnHoldToggleComplete by rememberUpdatedState(onHoldToggleComplete)

    LaunchedEffect(searchMode) {
        if (searchMode == SearchMode.UNINSTALL && (isHeld || holdProgress > 0f)) {
            isHeld = false
            holdProgress = 0f
            latestHaptics.cancelHold()
            latestOnTouchWarpChanged(null, 0f)
        }
    }

    DisposableEffect(app.packageName) {
        onDispose {
            if (isHeld || holdProgress > 0f) {
                isHeld = false
                holdProgress = 0f
                latestHaptics.cancelHold()
                latestOnTouchWarpChanged(null, 0f)
            }
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .zIndex(if (isHeld) 10f else 0f)
            .width(itemWidth)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                targetIconCenterInRoot = Offset(
                    x = bounds.left + bounds.width * 0.5f,
                    y = bounds.top + topPaddingPx + iconBoxSizePx * 0.5f
                )
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = transitionProgressProvider().coerceIn(0f, 1f)
                    val remaining = 1f - progress
                    val target = targetIconCenterInRoot
                    if (homeCenter != null && remaining > 0.0001f) {
                        if (target != null) {
                            translationX = (homeCenter.x - target.x) * remaining
                            translationY = (homeCenter.y - target.y) * remaining
                            alpha = 1f
                        } else {
                            alpha = 0f
                        }
                    } else if (homeCenter == null && remaining > 0.0001f) {
                        translationX = 0f
                        translationY = 18.dp.toPx() * remaining
                        alpha = progress
                    } else {
                        translationX = 0f
                        translationY = 0f
                        alpha = 1f
                    }
                }
                .pointerInput(app.packageName, isSearchOpen, searchMode) {
                    if (!isSearchOpen) return@pointerInput
                    val maxDragPx = viewConfiguration.touchSlop

                    if (searchMode == SearchMode.UNINSTALL) {
                        // In Uninstall mode, hold-to-add/remove is disabled; tapping directly initiates uninstall.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var cancelledByDrag = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val activeChange = event.changes.firstOrNull { it.id == down.id }
                                if (activeChange == null) {
                                    cancelledByDrag = true
                                    break
                                }
                                if (!activeChange.pressed) {
                                    if (activeChange.isConsumed) {
                                        cancelledByDrag = true
                                    }
                                    break
                                }
                                val dragDistance = (activeChange.position - down.position).getDistance()
                                if (activeChange.isConsumed || dragDistance > maxDragPx) {
                                    cancelledByDrag = true
                                    break
                                }
                            }
                            if (!cancelledByDrag && latestIsSearchOpen) {
                                latestOnTap()
                            }
                        }
                        return@pointerInput
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downUptimeMs = down.uptimeMillis
                        var completed = false
                        var releasedOrCancelled = false
                        var cancelledByDrag = false

                        val rampJob = scope.launch {
                            delay(HOLD_START_DELAY_MS)
                            if (releasedOrCancelled || !latestIsSearchOpen) return@launch

                            isHeld = true
                            holdProgress = 0f
                            targetIconCenterInRoot?.let { center ->
                                latestOnTouchWarpChanged(center, 0.35f)
                            }

                            val startNanos = withFrameNanos { it }
                            val rampDurationNanos =
                                (HOLD_TOGGLE_MS - HOLD_START_DELAY_MS).coerceAtLeast(1L) * 1_000_000L

                            while (isActive && !releasedOrCancelled && latestIsSearchOpen) {
                                val progress = withFrameNanos { frameNanos ->
                                    ((frameNanos - startNanos).toFloat() / rampDurationNanos.toFloat())
                                        .coerceIn(0f, 1f)
                                }
                                if (releasedOrCancelled || !latestIsSearchOpen) break
                                holdProgress = progress
                                targetIconCenterInRoot?.let { center ->
                                    latestOnTouchWarpChanged(center, 0.35f + 0.65f * progress)
                                }
                                if (progress >= 1f) {
                                    completed = true
                                    latestHaptics.onHoldComplete()
                                    latestOnTouchWarpChanged(null, 0f)
                                    isHeld = false
                                    holdProgress = 0f
                                    latestOnHoldToggleComplete()
                                    break
                                } else {
                                    latestHaptics.onHoldProgress(progress)
                                }
                            }
                        }

                        var releaseUptimeMs = downUptimeMs
                        try {
                            while (!completed) {
                                val event = awaitPointerEvent()
                                val activeChange = event.changes.firstOrNull { it.id == down.id }
                                if (activeChange == null) {
                                    cancelledByDrag = true
                                    break
                                }
                                if (!activeChange.pressed) {
                                    releaseUptimeMs = activeChange.uptimeMillis
                                    if (activeChange.isConsumed) {
                                        cancelledByDrag = true
                                    }
                                    break
                                }
                                val dragDistance = (activeChange.position - down.position).getDistance()
                                if (activeChange.isConsumed || dragDistance > maxDragPx) {
                                    cancelledByDrag = true
                                    break
                                }
                            }
                        } finally {
                            releasedOrCancelled = true
                            rampJob.cancel()
                            if (!completed) {
                                val wasEngagedHold = isHeld || holdProgress > 0f
                                isHeld = false
                                holdProgress = 0f
                                if (wasEngagedHold) {
                                    latestHaptics.cancelHold()
                                    latestOnTouchWarpChanged(null, 0f)
                                }
                                val pressDurationMs = (releaseUptimeMs - downUptimeMs).coerceAtLeast(0L)
                                // Zero vibration when tapping an app in Search to open it.
                                if (!cancelledByDrag && latestIsSearchOpen && pressDurationMs <= TAP_MAX_DURATION_MS) {
                                    latestOnTap()
                                }
                            }
                        }
                    }
                }
                .padding(vertical = SEARCH_ITEM_VERTICAL_PADDING)
                .semantics {
                    contentDescription = when {
                        searchMode == SearchMode.UNINSTALL -> "${app.label}, tap to uninstall"
                        isPinnedToHome -> "${app.label}, on Main screen, hold to remove"
                        else -> "${app.label}, hold to add to Main screen"
                    }
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(iconBoxSize)
                    .graphicsLayer {
                        val wavy = SearchWavyMotion.computeOffset(
                            index = shapeIndex,
                            timeSeconds = timeSecondsProvider(),
                            maxRadiusPx = maxRadiusPx,
                            seed = seed
                        )
                        val motionScale = transitionProgressProvider().coerceIn(0f, 1f) *
                            wavyActivationProvider().coerceIn(0f, 1f) *
                            (1f - holdProgress)
                        translationX = wavy.dx * motionScale
                        translationY = wavy.dy * motionScale
                        scaleX = holdScale
                        scaleY = holdScale
                    }
            ) {
                SearchRotatingShapeContent(
                    packageName = app.packageName,
                    icon = icon,
                    label = app.label,
                    shapeIndex = shapeIndex,
                    shapeSize = shapeSize,
                    containerColor = containerColor,
                    monochromeIcons = monochromeIcons,
                    searchMode = searchMode,
                    isHeld = isHeld,
                    holdProgress = holdProgress,
                    sharedRotationDegrees = sharedRotationDegrees
                )

                if (showPinnedDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(10.dp)
                            .graphicsLayer {
                                alpha = transitionProgressProvider().coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.background,
                                shape = CircleShape
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = app.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .graphicsLayer {
                        alpha = transitionProgressProvider().coerceIn(0f, 1f)
                    }
            )
        }
    }
}

@Composable
private fun BoxScope.SearchRotatingShapeContent(
    packageName: String,
    icon: ImageBitmap?,
    label: String,
    shapeIndex: Int,
    shapeSize: Dp,
    containerColor: Color,
    monochromeIcons: Boolean,
    searchMode: SearchMode,
    isHeld: Boolean,
    holdProgress: Float,
    sharedRotationDegrees: Float
) {
    val rotationDeg = computeSharedPackageRotationDegrees(
        packageName = packageName,
        sharedRotationDegrees = sharedRotationDegrees
    )
    ExpressiveAppIcon(
        icon = icon,
        label = label,
        shapeIndex = shapeIndex,
        size = shapeSize,
        containerColor = containerColor,
        iconSize = SEARCH_INNER_ICON_SIZE,
        shapeRotationDegrees = rotationDeg,
        monochrome = monochromeIcons
    )
    if (searchMode == SearchMode.NORMAL && (isHeld || holdProgress > 0f)) {
        ShapeProgressRing(
            shapeIndex = shapeIndex,
            progress = holdProgress,
            strokeWidth = 4.dp,
            rotationDegrees = rotationDeg,
            modifier = Modifier.matchParentSize()
        )
    }
}

private fun computeSharedPackageRotationDegrees(
    packageName: String,
    sharedRotationDegrees: Float
): Float {
    val packagePhaseOffset = Math.floorMod(packageName.hashCode(), 360).toFloat()
    val raw = (sharedRotationDegrees + packagePhaseOffset) % 360f
    return if (raw < 0f) raw + 360f else raw
}
