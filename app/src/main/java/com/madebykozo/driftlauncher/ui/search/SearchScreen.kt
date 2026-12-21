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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.madebykozo.driftlauncher.domain.SearchWavyMotion
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.HomePinResult
import com.madebykozo.driftlauncher.ui.components.ShapeProgressRing
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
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
private const val CLUSTER_COLUMNS = 3
private const val MAX_HOME_APPS = 6
private const val ENTRY_GLIDE_DURATION_MS = 620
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
    allApps: List<AppInfo>,
    homePackages: List<String>,
    homeAppPositions: Map<String, Offset>,
    searchQuery: String,
    monochromeIcons: Boolean,
    isSearchRiseSettled: Boolean,
    getAppIcon: (String) -> ImageBitmap?,
    onAppTap: (AppInfo) -> Unit,
    onToggleHomeApp: (AppInfo) -> HomePinResult,
    onTouchWarpChanged: (position: Offset?, intensity: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { SearchWavyMotion.MAX_RADIUS_DP.dp.toPx() }
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)

    // Snapshot live Home app coordinates when SearchScreen enters composition for smooth entry glide.
    val capturedHomePositions = remember { homeAppPositions.toMap() }
    val entryProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        entryProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = ENTRY_GLIDE_DURATION_MS,
                easing = FastOutSlowInEasing
            )
        )
    }

    val wavyActivation by animateFloatAsState(
        targetValue = if (isSearchRiseSettled) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "search_wavy_activation"
    )

    val trimmedQuery = searchQuery.trim()
    val homePackageSet = remember(homePackages) { homePackages.toSet() }
    val homeIndexByPackage = remember(homePackages) {
        homePackages.take(MAX_HOME_APPS).withIndex().associate { (idx, pkg) -> pkg to idx }
    }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }

    // Empty query shows Main screen apps (up to 6).
    // Non-empty query matches across both installed apps and Home apps (deduplicated, Home-pinned first, never auto-opening).
    val displayedEntries = remember(allApps, appsByPackage, homePackages, homePackageSet, homeIndexByPackage, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            homePackages
                .mapNotNull { pkg -> appsByPackage[pkg] }
                .take(MAX_HOME_APPS)
                .mapIndexed { index, app ->
                    SearchDisplayEntry(
                        app = app,
                        shapeIndex = index,
                        isPinnedToHome = true
                    )
                }
        } else {
            val seen = LinkedHashSet<String>()
            val pinnedMatches = ArrayList<AppInfo>()
            val otherMatches = ArrayList<AppInfo>()

            for (pkg in homePackages) {
                val app = appsByPackage[pkg] ?: continue
                if (matchesQuery(app, trimmedQuery) && seen.add(app.packageName)) {
                    pinnedMatches.add(app)
                }
            }
            for (app in allApps) {
                if (matchesQuery(app, trimmedQuery) && seen.add(app.packageName)) {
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
    LaunchedEffect(trimmedQuery) {
        if (trimmedQuery.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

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

    DisposableEffect(Unit) {
        onDispose {
            latestOnTouchWarpChanged(null, 0f)
        }
    }

    val topSafeInsets = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val bottomClearanceInsets = WindowInsets.navigationBars
        .union(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
    ) {
        // Content anchored directly above the narrower search bar (and keyboard once risen),
        // while respecting top cutout + TopLeftMorphPill clearance.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(topSafeInsets)
                .windowInsetsPadding(bottomClearanceInsets)
                .padding(
                    top = TOP_PILL_CLEARANCE,
                    bottom = SEARCH_BAR_CLEARANCE,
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
                    visible = feedbackMessage != null,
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
                    // Centered 3-column cluster of Home apps gliding from their exact Home coordinates.
                    // Kept unclipped during entry glide so icons travel smoothly across the entire screen.
                    if (displayedRows.isNotEmpty()) {
                        val needsCompactScroll =
                            availableHeight < 252.dp && entryProgress.value >= 0.999f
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
                                            SearchAppItem(
                                                app = entry.app,
                                                shapeIndex = entry.shapeIndex,
                                                isPinnedToHome = entry.isPinnedToHome,
                                                showPinnedDot = false,
                                                monochromeIcons = monochromeIcons,
                                                icon = getAppIcon(entry.app.packageName),
                                                itemWidth = itemWidth,
                                                shapeSize = shapeSize,
                                                iconBoxSize = iconBoxSize,
                                                maxRadiusPx = maxRadiusPx,
                                                startHomeCenter = capturedHomePositions[entry.app.packageName],
                                                entryProgressProvider = { entryProgress.value },
                                                wavyActivationProvider = { wavyActivation },
                                                timeSecondsProvider = { timeSeconds },
                                                onTouchWarpChanged = latestOnTouchWarpChanged,
                                                onTap = { onAppTap(entry.app) },
                                                onHoldToggleComplete = {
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
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (displayedRows.isEmpty()) {
                    Text(
                        text = "No matches",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 16.dp)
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
                                        SearchAppItem(
                                            app = entry.app,
                                            shapeIndex = entry.shapeIndex,
                                            isPinnedToHome = entry.isPinnedToHome,
                                            showPinnedDot = entry.isPinnedToHome,
                                            monochromeIcons = monochromeIcons,
                                            icon = getAppIcon(entry.app.packageName),
                                            itemWidth = itemWidth,
                                            shapeSize = shapeSize,
                                            iconBoxSize = iconBoxSize,
                                            maxRadiusPx = maxRadiusPx,
                                            startHomeCenter = null,
                                            entryProgressProvider = { 1f },
                                            wavyActivationProvider = { wavyActivation },
                                            timeSecondsProvider = { timeSeconds },
                                            onTouchWarpChanged = latestOnTouchWarpChanged,
                                            onTap = { onAppTap(entry.app) },
                                            onHoldToggleComplete = {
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
    monochromeIcons: Boolean,
    icon: ImageBitmap?,
    itemWidth: Dp,
    shapeSize: Dp,
    iconBoxSize: Dp,
    maxRadiusPx: Float,
    startHomeCenter: Offset?,
    entryProgressProvider: () -> Float,
    wavyActivationProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onTap: () -> Unit,
    onHoldToggleComplete: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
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

    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnHoldToggleComplete by rememberUpdatedState(onHoldToggleComplete)

    DisposableEffect(app.packageName) {
        onDispose {
            if (isHeld || holdProgress > 0f) {
                isHeld = false
                holdProgress = 0f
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
                    val progress = entryProgressProvider().coerceIn(0f, 1f)
                    val remaining = 1f - progress
                    val target = targetIconCenterInRoot
                    if (startHomeCenter != null && remaining > 0.0001f) {
                        if (target != null) {
                            translationX = (startHomeCenter.x - target.x) * remaining
                            translationY = (startHomeCenter.y - target.y) * remaining
                            alpha = 1f
                        } else {
                            alpha = 0f
                        }
                    } else if (startHomeCenter == null && remaining > 0.0001f) {
                        translationX = 0f
                        translationY = 18.dp.toPx() * remaining
                        alpha = progress
                    } else {
                        translationX = 0f
                        translationY = 0f
                        alpha = 1f
                    }
                }
                .pointerInput(app.packageName) {
                    val maxDragPx = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downUptimeMs = down.uptimeMillis
                        var completed = false
                        var releasedOrCancelled = false
                        var cancelledByDrag = false

                        val rampJob = scope.launch {
                            delay(HOLD_START_DELAY_MS)
                            if (releasedOrCancelled) return@launch

                            isHeld = true
                            holdProgress = 0f
                            targetIconCenterInRoot?.let { center ->
                                latestOnTouchWarpChanged(center, 0.35f)
                            }

                            val startNanos = withFrameNanos { it }
                            val rampDurationNanos =
                                (HOLD_TOGGLE_MS - HOLD_START_DELAY_MS).coerceAtLeast(1L) * 1_000_000L

                            while (isActive && !releasedOrCancelled) {
                                val progress = withFrameNanos { frameNanos ->
                                    ((frameNanos - startNanos).toFloat() / rampDurationNanos.toFloat())
                                        .coerceIn(0f, 1f)
                                }
                                if (releasedOrCancelled) break
                                holdProgress = progress
                                targetIconCenterInRoot?.let { center ->
                                    latestOnTouchWarpChanged(center, 0.35f + 0.65f * progress)
                                }
                                if (progress >= 1f) {
                                    completed = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnTouchWarpChanged(null, 0f)
                                    isHeld = false
                                    holdProgress = 0f
                                    latestOnHoldToggleComplete()
                                    break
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
                                    latestOnTouchWarpChanged(null, 0f)
                                }
                                val pressDurationMs = (releaseUptimeMs - downUptimeMs).coerceAtLeast(0L)
                                if (!cancelledByDrag && pressDurationMs <= TAP_MAX_DURATION_MS) {
                                    latestOnTap()
                                }
                            }
                        }
                    }
                }
                .padding(vertical = SEARCH_ITEM_VERTICAL_PADDING)
                .semantics {
                    contentDescription = if (isPinnedToHome) {
                        "${app.label}, on Main screen, hold to remove"
                    } else {
                        "${app.label}, hold to add to Main screen"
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
                        val motionScale = entryProgressProvider().coerceIn(0f, 1f) *
                            wavyActivationProvider().coerceIn(0f, 1f) *
                            (1f - holdProgress)
                        translationX = wavy.dx * motionScale
                        translationY = wavy.dy * motionScale
                        scaleX = holdScale
                        scaleY = holdScale
                    }
            ) {
                SearchRotatingShapeContent(
                    icon = icon,
                    label = app.label,
                    shapeIndex = shapeIndex,
                    shapeSize = shapeSize,
                    monochromeIcons = monochromeIcons,
                    isHeld = isHeld,
                    holdProgress = holdProgress,
                    timeSecondsProvider = timeSecondsProvider
                )

                if (showPinnedDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(10.dp)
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
            )
        }
    }
}

@Composable
private fun BoxScope.SearchRotatingShapeContent(
    icon: ImageBitmap?,
    label: String,
    shapeIndex: Int,
    shapeSize: Dp,
    monochromeIcons: Boolean,
    isHeld: Boolean,
    holdProgress: Float,
    timeSecondsProvider: () -> Float
) {
    val rotationDeg = computeSearchShapeRotationDegrees(shapeIndex, timeSecondsProvider())
    ExpressiveAppIcon(
        icon = icon,
        label = label,
        shapeIndex = shapeIndex,
        size = shapeSize,
        iconSize = SEARCH_INNER_ICON_SIZE,
        shapeRotationDegrees = rotationDeg,
        monochrome = monochromeIcons
    )
    if (isHeld || holdProgress > 0f) {
        ShapeProgressRing(
            shapeIndex = shapeIndex,
            progress = holdProgress,
            strokeWidth = 4.dp,
            rotationDegrees = rotationDeg,
            modifier = Modifier.matchParentSize()
        )
    }
}

private fun computeSearchShapeRotationDegrees(shapeIndex: Int, elapsedSeconds: Float): Float {
    val direction = if (shapeIndex % 2 == 0) 1f else -1f
    val speedDegPerSec = 7.2f + (Math.floorMod(shapeIndex, 4) * 0.85f)
    val initialPhase = (shapeIndex * 37f) % 360f
    val raw = initialPhase + elapsedSeconds * direction * speedDegPerSec
    return ((raw % 360f) + 360f) % 360f
}
