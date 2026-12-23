package com.madebykozo.driftlauncher.ui.search

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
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

@Immutable
private data class SearchDisplayEntry(
    val app: AppInfo,
    val shapeIndex: Int,
    val isPinnedToHome: Boolean
)

@Immutable
private data class SearchDisplayRow(
    val key: String,
    val entries: List<SearchDisplayEntry>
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
    sharedRotationDegreesProvider: () -> Float,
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
    val layoutDirection = LocalLayoutDirection.current
    val maxRadiusPx = with(density) { SearchWavyMotion.MAX_RADIUS_DP.dp.toPx() }
    val latestHaptics by rememberUpdatedState(haptics)
    val latestIsAppUninstallable by rememberUpdatedState(isAppUninstallable)
    val latestOnAppTap by rememberUpdatedState(onAppTap)
    val latestOnUninstallApp by rememberUpdatedState(onUninstallApp)
    val latestOnToggleHomeApp by rememberUpdatedState(onToggleHomeApp)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnSearchCloseAnimationFinished by rememberUpdatedState(onSearchCloseAnimationFinished)

    val isUninstallMode = searchMode == SearchMode.UNINSTALL
    val scrimColor = MaterialTheme.colorScheme.background
    val isDarkSurface = scrimColor.luminance() < 0.5f
    // Use discrete container colors (never per-frame color interpolation) so ExpressiveIconShapes'
    // bounded hardware silhouette bitmap cache hits 100% with zero intermediate rasterization churn.
    val iconContainerColor = if (isUninstallMode) {
        if (isDarkSurface) UNINSTALL_CONTAINER_DARK else UNINSTALL_CONTAINER_LIGHT
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    // Snapshot frozen pre-open Home coordinates on mount and absorb exact pause-freeze positions
    // reported by HomeScreen at open start (<5% glide); never read in composition.
    val capturedHomePositionsState = remember { mutableStateOf(homeAppPositions) }
    val latestHomeAppPositions by rememberUpdatedState(homeAppPositions)
    val transitionProgress = remember { Animatable(0f) }
    val transitionProgressProvider = remember(transitionProgress) { { transitionProgress.value } }
    var isOpenSettled by remember { mutableStateOf(false) }

    LaunchedEffect(homeAppPositions, isSearchOpen) {
        if (isSearchOpen && transitionProgress.value < 0.05f && homeAppPositions.isNotEmpty()) {
            capturedHomePositionsState.value = homeAppPositions
        }
    }

    // Never read wavyActivationState.value in composition; read strictly in SearchAppItem graphicsLayer.
    val wavyActivationState = animateFloatAsState(
        targetValue = if (isSearchOpen && isSearchRiseSettled) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "search_wavy_activation"
    )
    val wavyActivationProvider = remember(wavyActivationState) { { wavyActivationState.value } }

    val trimmedQuery = searchQuery.trim()
    val homePackageSet = remember(homePackages) { homePackages.toSet() }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }
    val homeIndexByPackage = remember(homePackages, appsByPackage) {
        homePackages
            .asSequence()
            .mapNotNull { pkg -> appsByPackage[pkg] }
            .take(MAX_HOME_APPS)
            .withIndex()
            .associate { (idx, app) -> app.packageName to idx }
    }

    // Normal mode: empty query shows Main screen apps (up to 6); non-empty query searches all installed + Home apps.
    // Uninstall mode: excludes launcher's own package and filters strictly to uninstallable apps (O(1) cached lookup).
    val displayedEntries = remember(
        allApps,
        homePackages,
        trimmedQuery,
        searchMode
    ) {
        val isEligible: (AppInfo) -> Boolean = if (searchMode == SearchMode.UNINSTALL) {
            { app -> app.packageName != ownPackageName && latestIsAppUninstallable(app.packageName) }
        } else {
            { true }
        }

        if (trimmedQuery.isEmpty()) {
            val homeMatches = homePackages
                .asSequence()
                .mapNotNull { pkg -> appsByPackage[pkg] }
                .filter(isEligible)
                .take(MAX_HOME_APPS)
                .toList()

            if (searchMode == SearchMode.UNINSTALL && homeMatches.isEmpty()) {
                allApps
                    .asSequence()
                    .filter(isEligible)
                    .take(MAX_HOME_APPS)
                    .mapIndexed { index, app ->
                        SearchDisplayEntry(
                            app = app,
                            shapeIndex = homeIndexByPackage[app.packageName] ?: index,
                            isPinnedToHome = app.packageName in homePackageSet
                        )
                    }
                    .toList()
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

            val combined = ArrayList<AppInfo>(pinnedMatches.size + otherMatches.size).apply {
                addAll(pinnedMatches)
                addAll(otherMatches)
            }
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
        displayedEntries.chunked(CLUSTER_COLUMNS).map { rowEntries ->
            SearchDisplayRow(
                key = rowEntries.joinToString("|") { it.app.packageName },
                entries = rowEntries
            )
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(trimmedQuery, searchMode) {
        if (trimmedQuery.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    // Continuous local clock used strictly for SearchWavyMotion (never read in composition, never for outer shape rotation).
    // Pauses cleanly during the open glide before wavy activates so zero extra frame callbacks run while idle.
    val timeSecondsState = remember { mutableFloatStateOf(0f) }
    val timeSecondsProvider = remember(timeSecondsState) { { timeSecondsState.floatValue } }
    val isWavyClockActive by remember(isSearchOpen, isSearchRiseSettled) {
        derivedStateOf {
            (isSearchOpen && isSearchRiseSettled) || wavyActivationState.value > 0.001f
        }
    }
    LaunchedEffect(isWavyClockActive) {
        if (!isWavyClockActive) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSeconds = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                        .coerceIn(0f, 0.1f)
                    timeSecondsState.floatValue += dtSeconds
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackTriggerId by remember { mutableLongStateOf(0L) }

    val showFeedback = remember {
        { message: String ->
            feedbackMessage = message
            feedbackTriggerId = System.nanoTime()
        }
    }

    val handleAppTap = remember(isUninstallMode) {
        { app: AppInfo ->
            if (isUninstallMode) {
                latestOnUninstallApp(app)
            } else {
                latestOnAppTap(app)
            }
        }
    }

    val handleHoldToggleComplete = remember(isUninstallMode, showFeedback) {
        { app: AppInfo ->
            if (!isUninstallMode) {
                when (latestOnToggleHomeApp(app)) {
                    HomePinResult.ADDED -> showFeedback("Added ${app.label}")
                    HomePinResult.REMOVED -> showFeedback("Removed ${app.label}")
                    HomePinResult.FULL -> showFeedback("Main screen full ($MAX_HOME_APPS max)")
                }
            }
        }
    }

    val resolveHomeCenter = remember(capturedHomePositionsState) {
        { packageName: String, isPinnedToHome: Boolean ->
            if (isPinnedToHome) {
                capturedHomePositionsState.value[packageName]
                    ?: latestHomeAppPositions[packageName]
            } else {
                null
            }
        }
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
    val imeInsets = WindowInsets.ime

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val imeOpenThresholdPx = navBarBottomPx + with(density) { 80.dp.toPx() }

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

        val latestDensity by rememberUpdatedState(density)
        val latestNavBarBottomPx by rememberUpdatedState(navBarBottomPx)
        val latestImeOpenThresholdPx by rememberUpdatedState(imeOpenThresholdPx)
        val latestMaxImeHeightPx by rememberUpdatedState(maxImeHeightPx)
        val latestPredictedImePx by rememberUpdatedState(predictedImePx)

        // Observe WindowInsets.ime strictly off-composition via snapshotFlow so IME animation frames
        // never recompose SearchScreen.
        LaunchedEffect(isSearchOpen) {
            if (!isSearchOpen) return@LaunchedEffect

            var hasRealImeShownDuringSession = false
            var hasRealImeSettled = false
            var lastLiveImeBottomPx = -1
            var activeTargetImePx = if (transitionProgress.value <= 0.001f) {
                latestPredictedImePx
            } else {
                reconciledImeAnim.value
            }
            var settleJob: Job? = null
            var animateJob: Job? = null

            fun reconcileTarget(liveImeBottomPx: Int) {
                val currentNavBarBottomPx = latestNavBarBottomPx
                val currentMaxImeHeightPx = latestMaxImeHeightPx
                val currentPredictedImePx = latestPredictedImePx
                val isRealImeVisible = liveImeBottomPx > latestImeOpenThresholdPx
                val clampedLiveImePx = liveImeBottomPx.toFloat()
                    .coerceIn(currentNavBarBottomPx, currentMaxImeHeightPx)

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
                    hasRealImeShownDuringSession -> currentNavBarBottomPx
                    else -> currentPredictedImePx
                }

                if (abs(candidateTargetPx - activeTargetImePx) > IME_DEADBAND_PX) {
                    activeTargetImePx = candidateTargetPx
                    if (abs(reconciledImeAnim.value - activeTargetImePx) > 0.5f) {
                        animateJob?.cancel()
                        animateJob = launch {
                            reconciledImeAnim.animateTo(
                                targetValue = activeTargetImePx,
                                animationSpec = tween(
                                    durationMillis = IME_RECONCILE_DURATION_MS,
                                    easing = FastOutSlowInEasing
                                )
                            )
                        }
                    }
                }
            }

            snapshotFlow { imeInsets.getBottom(latestDensity) }
                .distinctUntilChanged()
                .collect { liveImeBottomPx ->
                    val liveHeightChanged = liveImeBottomPx != lastLiveImeBottomPx
                    lastLiveImeBottomPx = liveImeBottomPx
                    val isRealImeVisible = liveImeBottomPx > latestImeOpenThresholdPx
                    if (isRealImeVisible) {
                        hasRealImeShownDuringSession = true
                        if (liveHeightChanged) {
                            hasRealImeSettled = false
                            settleJob?.cancel()
                            reconcileTarget(liveImeBottomPx)
                            settleJob = launch {
                                delay(IME_SETTLE_DEBOUNCE_MS)
                                hasRealImeSettled = true
                                reconcileTarget(liveImeBottomPx)
                            }
                        } else {
                            reconcileTarget(liveImeBottomPx)
                        }
                    } else {
                        settleJob?.cancel()
                        hasRealImeSettled = false
                        reconcileTarget(liveImeBottomPx)
                    }
                }
        }

        LaunchedEffect(isSearchOpen) {
            if (isSearchOpen) {
                isOpenSettled = false
                if (transitionProgress.value <= 0.001f) {
                    reconciledImeAnim.snapTo(latestPredictedImePx)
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
        val topClearancePx = topSafeInsets.getTop(density).toFloat() +
            with(density) { TOP_PILL_CLEARANCE.toPx() }
        val compactThresholdPx = with(density) { 252.dp.toPx() }
        val horizontalSafeInsetDp = with(density) {
            (topSafeInsets.getLeft(density, layoutDirection) +
                topSafeInsets.getRight(density, layoutDirection)).toDp()
        }
        val contentMaxWidth = (maxWidth - horizontalSafeInsetDp - 24.dp).coerceAtLeast(0.dp)
        val itemWidth = ((contentMaxWidth - 20.dp) / CLUSTER_COLUMNS).coerceIn(88.dp, SEARCH_ITEM_WIDTH)
        val shapeSize = (itemWidth - 8.dp).coerceIn(84.dp, SEARCH_ICON_SIZE)
        val iconBoxSize = (shapeSize + 6.dp).coerceAtMost(itemWidth)

        // Boolean derivedStateOf ensures IME animation frames only notify if crossing compact height threshold.
        val isCompactHeight by remember(
            maxHeightPx,
            topClearancePx,
            navBarBottomPx,
            searchBarClearancePx,
            compactThresholdPx
        ) {
            derivedStateOf {
                val effectiveBottomPx = maxOf(reconciledImeAnim.value, navBarBottomPx) + searchBarClearancePx
                (maxHeightPx - topClearancePx - effectiveBottomPx) < compactThresholdPx
            }
        }

        // Smoothly fading dim scrim synchronized with open/close glide progress strictly in the draw phase.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = 0.65f * transitionProgress.value.coerceIn(0f, 1f)
                    if (alpha > 0.0001f) {
                        drawRect(scrimColor.copy(alpha = alpha))
                    }
                }
        )

        // Content anchored directly above the narrower search bar (using predicted/reconciled IME height),
        // while respecting top cutout + TopLeftMorphPill clearance. reconciledImeAnim.value is deferred
        // into the layout phase so IME animation frames trigger zero recompositions.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(topSafeInsets)
                .padding(
                    top = TOP_PILL_CLEARANCE,
                    start = 12.dp,
                    end = 12.dp
                )
                .layout { measurable, constraints ->
                    val bottomPadPx = (
                        maxOf(reconciledImeAnim.value, navBarBottomPx) + searchBarClearancePx
                    ).roundToInt().coerceIn(0, constraints.maxHeight)
                    val childMaxHeight = (constraints.maxHeight - bottomPadPx).coerceAtLeast(0)
                    val childMinHeight = constraints.minHeight.coerceAtMost(childMaxHeight)
                    val childConstraints = constraints.copy(
                        minHeight = childMinHeight,
                        maxHeight = childMaxHeight
                    )
                    val placeable = measurable.measure(childConstraints)
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelative(0, 0)
                    }
                },
            contentAlignment = Alignment.BottomCenter
        ) {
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
                        val needsCompactScroll = isOpenSettled && isCompactHeight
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
                            displayedRows.forEach { row ->
                                key(row.key) {
                                    SearchResultsRow(
                                        row = row,
                                        showPinnedDotForPinned = false,
                                        isSearchOpen = isSearchOpen,
                                        searchMode = searchMode,
                                        containerColor = iconContainerColor,
                                        monochromeIcons = monochromeIcons,
                                        sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                                        haptics = haptics,
                                        getAppIcon = getAppIcon,
                                        itemWidth = itemWidth,
                                        shapeSize = shapeSize,
                                        iconBoxSize = iconBoxSize,
                                        maxRadiusPx = maxRadiusPx,
                                        resolveHomeCenter = resolveHomeCenter,
                                        transitionProgressProvider = transitionProgressProvider,
                                        wavyActivationProvider = wavyActivationProvider,
                                        timeSecondsProvider = timeSecondsProvider,
                                        onTouchWarpChanged = latestOnTouchWarpChanged,
                                        onTap = handleAppTap,
                                        onHoldToggleComplete = handleHoldToggleComplete
                                    )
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
                            key = { _, row -> row.key }
                        ) { _, row ->
                            SearchResultsRow(
                                row = row,
                                showPinnedDotForPinned = !isUninstallMode,
                                isSearchOpen = isSearchOpen,
                                searchMode = searchMode,
                                containerColor = iconContainerColor,
                                monochromeIcons = monochromeIcons,
                                sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                                haptics = haptics,
                                getAppIcon = getAppIcon,
                                itemWidth = itemWidth,
                                shapeSize = shapeSize,
                                iconBoxSize = iconBoxSize,
                                maxRadiusPx = maxRadiusPx,
                                resolveHomeCenter = resolveHomeCenter,
                                transitionProgressProvider = transitionProgressProvider,
                                wavyActivationProvider = wavyActivationProvider,
                                timeSecondsProvider = timeSecondsProvider,
                                onTouchWarpChanged = latestOnTouchWarpChanged,
                                onTap = handleAppTap,
                                onHoldToggleComplete = handleHoldToggleComplete
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultsRow(
    row: SearchDisplayRow,
    showPinnedDotForPinned: Boolean,
    isSearchOpen: Boolean,
    searchMode: SearchMode,
    containerColor: Color,
    monochromeIcons: Boolean,
    sharedRotationDegreesProvider: () -> Float,
    haptics: HapticFeedbackController,
    getAppIcon: (String) -> ImageBitmap?,
    itemWidth: Dp,
    shapeSize: Dp,
    iconBoxSize: Dp,
    maxRadiusPx: Float,
    resolveHomeCenter: (String, Boolean) -> Offset?,
    transitionProgressProvider: () -> Float,
    wavyActivationProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onTap: (AppInfo) -> Unit,
    onHoldToggleComplete: (AppInfo) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            space = 10.dp,
            alignment = Alignment.CenterHorizontally
        ),
        verticalAlignment = Alignment.Top
    ) {
        row.entries.forEach { entry ->
            key(entry.app.packageName) {
                SearchAppItem(
                    app = entry.app,
                    shapeIndex = entry.shapeIndex,
                    isPinnedToHome = entry.isPinnedToHome,
                    showPinnedDot = showPinnedDotForPinned && entry.isPinnedToHome,
                    isSearchOpen = isSearchOpen,
                    searchMode = searchMode,
                    containerColor = containerColor,
                    monochromeIcons = monochromeIcons,
                    sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                    haptics = haptics,
                    icon = getAppIcon(entry.app.packageName),
                    itemWidth = itemWidth,
                    shapeSize = shapeSize,
                    iconBoxSize = iconBoxSize,
                    maxRadiusPx = maxRadiusPx,
                    resolveHomeCenter = resolveHomeCenter,
                    transitionProgressProvider = transitionProgressProvider,
                    wavyActivationProvider = wavyActivationProvider,
                    timeSecondsProvider = timeSecondsProvider,
                    onTouchWarpChanged = onTouchWarpChanged,
                    onTap = onTap,
                    onHoldToggleComplete = onHoldToggleComplete
                )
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
    sharedRotationDegreesProvider: () -> Float,
    haptics: HapticFeedbackController,
    icon: ImageBitmap?,
    itemWidth: Dp,
    shapeSize: Dp,
    iconBoxSize: Dp,
    maxRadiusPx: Float,
    resolveHomeCenter: (String, Boolean) -> Offset?,
    transitionProgressProvider: () -> Float,
    wavyActivationProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onTap: (AppInfo) -> Unit,
    onHoldToggleComplete: (AppInfo) -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val seed = remember(app.packageName) { app.packageName.hashCode() }

    val iconBoxSizePx = with(density) { iconBoxSize.toPx() }
    val topPaddingPx = with(density) { SEARCH_ITEM_VERTICAL_PADDING.toPx() }

    // Measured on the outer non-translating Box so graphicsLayer glide never creates a layout feedback loop.
    // Stored as unboxed floats and never read in composition.
    val targetCenterXState = remember(app.packageName) { mutableFloatStateOf(Float.NaN) }
    val targetCenterYState = remember(app.packageName) { mutableFloatStateOf(Float.NaN) }
    var isHeld by remember { mutableStateOf(false) }
    // Never read holdProgressState.floatValue in composition; read strictly in graphicsLayer/ShapeProgressRing.
    val holdProgressState = remember { mutableFloatStateOf(0f) }
    val holdProgressProvider = remember(holdProgressState) { { holdProgressState.floatValue } }

    val pressScaleAnim = remember { Animatable(1f) }
    LaunchedEffect(isHeld) {
        pressScaleAnim.animateTo(
            targetValue = if (isHeld) HOLD_EXPAND_SCALE else 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 165f)
        )
    }

    val latestApp by rememberUpdatedState(app)
    val latestIsSearchOpen by rememberUpdatedState(isSearchOpen)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnHoldToggleComplete by rememberUpdatedState(onHoldToggleComplete)

    LaunchedEffect(searchMode) {
        if (searchMode == SearchMode.UNINSTALL && (isHeld || holdProgressState.floatValue > 0f)) {
            isHeld = false
            holdProgressState.floatValue = 0f
            latestHaptics.cancelHold()
            latestOnTouchWarpChanged(null, 0f)
        }
    }

    DisposableEffect(app.packageName) {
        onDispose {
            if (isHeld || holdProgressState.floatValue > 0f) {
                isHeld = false
                holdProgressState.floatValue = 0f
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
                val cx = bounds.left + bounds.width * 0.5f
                val cy = bounds.top + topPaddingPx + iconBoxSizePx * 0.5f
                if (targetCenterXState.floatValue != cx) {
                    targetCenterXState.floatValue = cx
                }
                if (targetCenterYState.floatValue != cy) {
                    targetCenterYState.floatValue = cy
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = transitionProgressProvider().coerceIn(0f, 1f)
                    val remaining = 1f - progress
                    val homeCenter = resolveHomeCenter(app.packageName, isPinnedToHome)
                    if (homeCenter != null && remaining > 0.0001f) {
                        val targetX = targetCenterXState.floatValue
                        val targetY = targetCenterYState.floatValue
                        if (!targetX.isNaN() && !targetY.isNaN()) {
                            translationX = (homeCenter.x - targetX) * remaining
                            translationY = (homeCenter.y - targetY) * remaining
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
                                latestOnTap(latestApp)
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
                            holdProgressState.floatValue = 0f
                            val startX = targetCenterXState.floatValue
                            val startY = targetCenterYState.floatValue
                            if (!startX.isNaN() && !startY.isNaN()) {
                                latestOnTouchWarpChanged(Offset(startX, startY), 0.35f)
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
                                holdProgressState.floatValue = progress
                                val cx = targetCenterXState.floatValue
                                val cy = targetCenterYState.floatValue
                                if (!cx.isNaN() && !cy.isNaN()) {
                                    latestOnTouchWarpChanged(Offset(cx, cy), 0.35f + 0.65f * progress)
                                }
                                if (progress >= 1f) {
                                    completed = true
                                    latestHaptics.onHoldComplete()
                                    latestOnTouchWarpChanged(null, 0f)
                                    isHeld = false
                                    holdProgressState.floatValue = 0f
                                    latestOnHoldToggleComplete(latestApp)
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
                                val wasEngagedHold = isHeld || holdProgressState.floatValue > 0f
                                isHeld = false
                                holdProgressState.floatValue = 0f
                                if (wasEngagedHold) {
                                    latestHaptics.cancelHold()
                                    latestOnTouchWarpChanged(null, 0f)
                                }
                                val pressDurationMs = (releaseUptimeMs - downUptimeMs).coerceAtLeast(0L)
                                // Zero vibration when tapping an app in Search to open it.
                                if (!cancelledByDrag && latestIsSearchOpen && pressDurationMs <= TAP_MAX_DURATION_MS) {
                                    latestOnTap(latestApp)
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
                        val holdProg = holdProgressState.floatValue
                        val motionScale = transitionProgressProvider().coerceIn(0f, 1f) *
                            wavyActivationProvider().coerceIn(0f, 1f) *
                            (1f - holdProg)
                        if (motionScale > 0.0001f) {
                            val wavy = SearchWavyMotion.computeOffset(
                                index = shapeIndex,
                                timeSeconds = timeSecondsProvider(),
                                maxRadiusPx = maxRadiusPx,
                                seed = seed
                            )
                            translationX = wavy.dx * motionScale
                            translationY = wavy.dy * motionScale
                        } else {
                            translationX = 0f
                            translationY = 0f
                        }
                        val scale = pressScaleAnim.value
                        scaleX = scale
                        scaleY = scale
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
                    holdProgressProvider = holdProgressProvider,
                    sharedRotationDegreesProvider = sharedRotationDegreesProvider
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
    holdProgressProvider: () -> Float,
    sharedRotationDegreesProvider: () -> Float
) {
    val packagePhaseOffset = remember(packageName) {
        Math.floorMod(packageName.hashCode(), 360).toFloat()
    }
    val rotationDegreesProvider = remember(packagePhaseOffset, sharedRotationDegreesProvider) {
        {
            val raw = (sharedRotationDegreesProvider() + packagePhaseOffset) % 360f
            if (raw < 0f) raw + 360f else raw
        }
    }
    ExpressiveAppIcon(
        icon = icon,
        label = label,
        shapeIndex = shapeIndex,
        size = shapeSize,
        containerColor = containerColor,
        iconSize = SEARCH_INNER_ICON_SIZE,
        shapeRotationDegreesProvider = rotationDegreesProvider,
        monochrome = monochromeIcons
    )
    if (searchMode == SearchMode.NORMAL) {
        ShapeProgressRing(
            shapeIndex = shapeIndex,
            progressProvider = holdProgressProvider,
            strokeWidth = 4.dp,
            rotationDegreesProvider = rotationDegreesProvider,
            modifier = Modifier.matchParentSize()
        )
    }
}
