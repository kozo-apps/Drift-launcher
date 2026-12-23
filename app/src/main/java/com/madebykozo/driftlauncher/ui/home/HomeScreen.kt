package com.madebykozo.driftlauncher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.madebykozo.driftlauncher.domain.ArenaBounds
import com.madebykozo.driftlauncher.domain.FloatingPhysicsEngine
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.GRID_SPACING_DP
import com.madebykozo.driftlauncher.model.GridAppState
import com.madebykozo.driftlauncher.model.ImmutableListHolder
import com.madebykozo.driftlauncher.model.NavBarDriftState
import com.madebykozo.driftlauncher.ui.components.ShapeProgressRing
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
import com.madebykozo.driftlauncher.ui.theme.MonochromeColorFilter
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val FLOATING_ICON_SIZE = 92.dp
private val FLOATING_ITEM_WIDTH = 98.dp
private val FLOATING_INNER_ICON_SIZE = 36.dp
private val TOP_PILL_EXCLUSION = 72.dp
private val ESSENTIAL_BAR_HEIGHT = 72.dp
private val ESSENTIAL_TOUCH_TARGET_SIZE = 56.dp
private val ESSENTIAL_ICON_SIZE = 38.dp
private val SEARCH_CIRCLE_WIDTH = 70.dp
private const val MAX_FLOATING_APPS = 6
private const val MAX_ESSENTIAL_APPS = 3
private const val HINT_DURATION_MS = 2000L
private const val TITLE_REVEAL_DURATION_MS = 1500L
private const val HOLD_TO_OPEN_MS = 620L
private const val HOLD_EXPAND_SCALE = 1.18f
private const val EVADE_WARP_PULSE_MS = 240L
private const val POSITION_REPORT_EPSILON_PX = 0.5f

private class HomePositionTracker {
    var lastReported: Map<String, Offset> = emptyMap()
}

private class HomeJobHolder {
    var job: Job? = null
}

/**
 * Per-package snapshot state slot read strictly inside a single FloatingAppNode's
 * Modifier.graphicsLayer and shake snapshotFlow. Updating one moving icon never
 * invalidates sibling icons' graphics layers or recomposes HomeScreen.
 */
@Stable
private class FloatingAppSlot {
    val xState = mutableFloatStateOf(-1000f)
    val yState = mutableFloatStateOf(-1000f)
    val visibleState = mutableStateOf(false)
    val shakeTriggerState = mutableLongStateOf(0L)
    var lastX: Float = -1000f
    var lastY: Float = -1000f
    var isMoving: Boolean = false
    var isHeld: Boolean = false
}

@Stable
private class HomePhysicsStateHolder {
    private val slots = HashMap<String, FloatingAppSlot>(MAX_FLOATING_APPS * 2)

    fun slotFor(packageName: String): FloatingAppSlot {
        return slots.getOrPut(packageName) { FloatingAppSlot() }
    }

    /**
     * Applies engine states in place with zero per-frame Map allocations.
     * Returns true when an icon settles at rest (moving -> stationary) or the
     * active set changes, signaling that resting coordinates should be reported.
     */
    fun applyStates(states: List<GridAppState>): Boolean {
        var settledOrStructureChanged = false
        for (i in states.indices) {
            val state = states[i]
            val slot = slots.getOrPut(state.packageName) {
                settledOrStructureChanged = true
                FloatingAppSlot()
            }
            if (!slot.visibleState.value) {
                slot.visibleState.value = true
                settledOrStructureChanged = true
            }
            if (slot.xState.floatValue != state.currentX) {
                slot.xState.floatValue = state.currentX
            }
            if (slot.yState.floatValue != state.currentY) {
                slot.yState.floatValue = state.currentY
            }
            if (slot.shakeTriggerState.longValue != state.shakeTrigger) {
                slot.shakeTriggerState.longValue = state.shakeTrigger
            }
            if (slot.isMoving && !state.isMoving) {
                settledOrStructureChanged = true
            }
            slot.lastX = state.currentX
            slot.lastY = state.currentY
            slot.isMoving = state.isMoving
            slot.isHeld = state.isHeld
        }

        if (slots.size > states.size) {
            val iter = slots.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                var present = false
                for (i in states.indices) {
                    if (states[i].packageName == entry.key) {
                        present = true
                        break
                    }
                }
                if (!present) {
                    entry.value.visibleState.value = false
                    iter.remove()
                    settledOrStructureChanged = true
                }
            }
        }
        return settledOrStructureChanged
    }
}

@Composable
fun HomeScreen(
    physicsEngine: FloatingPhysicsEngine,
    isPhysicsPaused: Boolean,
    homeApps: List<AppInfo>,
    essentialApps: List<AppInfo>,
    aggressiveness: Float,
    usageMillisByPackage: Map<String, Long>,
    monochromeIcons: Boolean,
    isFullScreen: Boolean,
    hideFloatingAppsForSearch: Boolean,
    sharedRotationDegreesProvider: () -> Float,
    haptics: HapticFeedbackController,
    navBarStateProvider: () -> NavBarDriftState,
    onNavBarMetricsChanged: (containerWidthPx: Float, searchWidthPx: Float, pillWidthPx: Float) -> Unit,
    onNavBarPressChanged: (Boolean) -> Unit,
    onTouchWarpChanged: (position: Offset?, intensity: Float) -> Unit,
    onHomeAppPositionsChanged: (Map<String, Offset>) -> Unit,
    getAppIcon: (String) -> ImageBitmap?,
    onLaunchFloatingApp: (AppInfo) -> Unit,
    onLaunchEssentialApp: (AppInfo) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val visibleHomeApps = remember(homeApps) { homeApps.take(MAX_FLOATING_APPS) }
    val visibleEssentialAppsHolder = remember(essentialApps) {
        ImmutableListHolder(essentialApps.take(MAX_ESSENTIAL_APPS))
    }
    val appPackages = remember(visibleHomeApps) { visibleHomeApps.map { it.packageName } }

    // Per-package snapshot state slots: never read in composition; read strictly in each node's graphicsLayer.
    val physicsStateHolder = remember(physicsEngine) {
        HomePhysicsStateHolder().apply {
            applyStates(physicsEngine.currentStates())
        }
    }
    val positionTracker = remember { HomePositionTracker() }
    val evadePulseHolder = remember { HomeJobHolder() }

    LaunchedEffect(physicsEngine, isPhysicsPaused) {
        physicsEngine.setPaused(isPhysicsPaused)
    }

    var hintMessage by remember { mutableStateOf<String?>(null) }
    var hintTriggerId by remember { mutableLongStateOf(0L) }
    var revealedTitlePackage by remember { mutableStateOf<String?>(null) }
    var revealedTitleGeneration by remember { mutableLongStateOf(0L) }

    val latestAggressiveness by rememberUpdatedState(aggressiveness)
    val latestUsageMap by rememberUpdatedState(usageMillisByPackage)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnNavBarMetricsChanged by rememberUpdatedState(onNavBarMetricsChanged)
    val latestOnNavBarPressChanged by rememberUpdatedState(onNavBarPressChanged)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnHomeAppPositionsChanged by rememberUpdatedState(onHomeAppPositionsChanged)
    val latestOnLaunchFloatingApp by rememberUpdatedState(onLaunchFloatingApp)
    val latestOnOpenSettings by rememberUpdatedState(onOpenSettings)

    val showHint = remember {
        { message: String ->
            hintMessage = message
            hintTriggerId = System.nanoTime()
        }
    }

    val revealAppTitle = remember {
        { packageName: String ->
            revealedTitlePackage = packageName
            revealedTitleGeneration++
        }
    }

    LaunchedEffect(hintTriggerId) {
        if (hintMessage != null) {
            delay(HINT_DURATION_MS)
            hintMessage = null
        }
    }

    LaunchedEffect(revealedTitlePackage, revealedTitleGeneration) {
        if (revealedTitlePackage != null) {
            delay(TITLE_REVEAL_DURATION_MS)
            revealedTitlePackage = null
        }
    }

    LaunchedEffect(hideFloatingAppsForSearch) {
        if (hideFloatingAppsForSearch) {
            revealedTitlePackage = null
            hintMessage = null
            evadePulseHolder.job?.cancel()
            evadePulseHolder.job = null
        }
    }

    val reportPositionsIfChanged = remember(positionTracker) {
        { states: List<GridAppState>, iconHalfPx: Float ->
            val prevMap = positionTracker.lastReported
            var changed = states.size != prevMap.size
            if (!changed) {
                for (i in states.indices) {
                    val state = states[i]
                    val prev = prevMap[state.packageName]
                    if (prev == null ||
                        abs(prev.x - (state.currentX + iconHalfPx)) > POSITION_REPORT_EPSILON_PX ||
                        abs(prev.y - (state.currentY + iconHalfPx)) > POSITION_REPORT_EPSILON_PX
                    ) {
                        changed = true
                        break
                    }
                }
            }
            if (changed) {
                val next = LinkedHashMap<String, Offset>(states.size)
                for (i in states.indices) {
                    val state = states[i]
                    next[state.packageName] = Offset(
                        x = state.currentX + iconHalfPx,
                        y = state.currentY + iconHalfPx
                    )
                }
                positionTracker.lastReported = next
                latestOnHomeAppPositionsChanged(next)
            }
        }
    }

    val updateTouchWarp = remember(evadePulseHolder) {
        { position: Offset?, intensity: Float ->
            evadePulseHolder.job?.cancel()
            evadePulseHolder.job = null
            latestOnTouchWarpChanged(position, intensity)
        }
    }

    val pulseEvadeWarp = remember(evadePulseHolder, scope) {
        { position: Offset ->
            evadePulseHolder.job?.cancel()
            evadePulseHolder.job = scope.launch {
                latestOnTouchWarpChanged(position, 0.35f)
                delay(EVADE_WARP_PULSE_MS)
                latestOnTouchWarpChanged(null, 0f)
                evadePulseHolder.job = null
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            evadePulseHolder.job?.cancel()
            evadePulseHolder.job = null
            latestHaptics.cancelHold()
            latestOnTouchWarpChanged(null, 0f)
            latestOnNavBarPressChanged(false)
        }
    }

    // Transparent canvas: DotGridBackground sits behind HomeScreen in LauncherRoot.
    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
        val cutoutTopPx = WindowInsets.displayCutout.getTop(density).toFloat()
        // Reserve clean top clearance below status/cutout + TopLeftMorphPill in both Full Screen & Normal mode.
        val topExclusionPx = maxOf(statusTopPx, cutoutTopPx) + with(density) { TOP_PILL_EXCLUSION.toPx() }

        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val bottomExclusionPx = navBarBottomPx + with(density) { 128.dp.toPx() }

        val iconSizePx = with(density) { FLOATING_ICON_SIZE.toPx() }
        val gridSpacingPx = with(density) { GRID_SPACING_DP.dp.toPx() }
        val paddingPx = with(density) { 16.dp.toPx() }
        val ringPaddingPx = with(density) { ((FLOATING_ITEM_WIDTH - FLOATING_ICON_SIZE) / 2).toPx() }

        val pillWidthDp = (visibleEssentialAppsHolder.items.size.coerceAtLeast(1) * 60 + 28).dp
        val pillWidthPx = with(density) { pillWidthDp.toPx() }
        val searchWidthPx = with(density) { SEARCH_CIRCLE_WIDTH.toPx() }
        val fallbackEndPaddingPx = with(density) { 16.dp.toPx() }

        LaunchedEffect(widthPx, searchWidthPx, pillWidthPx) {
            if (widthPx > 0f) {
                latestOnNavBarMetricsChanged(widthPx, searchWidthPx, pillWidthPx)
            }
        }

        val bounds = remember(
            widthPx,
            heightPx,
            topExclusionPx,
            bottomExclusionPx,
            iconSizePx,
            gridSpacingPx,
            paddingPx
        ) {
            ArenaBounds(
                widthPx = widthPx,
                heightPx = heightPx,
                topExclusionPx = topExclusionPx,
                bottomExclusionPx = bottomExclusionPx,
                iconSizePx = iconSizePx,
                gridSpacingPx = gridSpacingPx,
                paddingPx = paddingPx
            )
        }
        val latestBounds by rememberUpdatedState(bounds)

        val handlePointerTouch = remember(physicsEngine, physicsStateHolder) {
            { packageName: String, pointerX: Float, pointerY: Float ->
                val usageMs = latestUsageMap[packageName] ?: 0L
                val evaded = physicsEngine.onPointerTouch(
                    packageName = packageName,
                    pointerX = pointerX,
                    pointerY = pointerY,
                    bounds = latestBounds,
                    aggressiveness = latestAggressiveness,
                    usageMillis = usageMs
                )
                if (evaded) {
                    val updated = physicsEngine.step(
                        deltaMs = 0L,
                        bounds = latestBounds,
                        aggressiveness = latestAggressiveness,
                        usageMillisByPackage = latestUsageMap,
                        isPaused = false
                    )
                    physicsStateHolder.applyStates(updated)
                }
                evaded
            }
        }

        val handleSetHeld = remember(physicsEngine, physicsStateHolder, reportPositionsIfChanged) {
            { packageName: String, held: Boolean ->
                val updated = physicsEngine.setHeld(
                    packageName = packageName,
                    held = held
                )
                physicsStateHolder.applyStates(updated)
                reportPositionsIfChanged(updated, latestBounds.iconSizePx * 0.5f)
            }
        }

        val handleEvaded = remember(pulseEvadeWarp, showHint) {
            { app: AppInfo, pointerGlobalOffset: Offset ->
                pulseEvadeWarp(pointerGlobalOffset)
                showHint("${app.label} drifted away")
            }
        }

        val handleTapBlocked = remember(revealAppTitle, showHint) {
            { app: AppInfo ->
                revealAppTitle(app.packageName)
                showHint("Hold to open ${app.label}")
            }
        }

        val handleHoldLaunch = remember {
            { app: AppInfo ->
                revealedTitlePackage = null
                latestOnLaunchFloatingApp(app)
            }
        }

        LaunchedEffect(physicsEngine, appPackages, bounds) {
            if (bounds.widthPx > 0f && bounds.heightPx > 0f) {
                val synced = physicsEngine.syncApps(
                    packageNames = appPackages,
                    bounds = bounds
                )
                physicsStateHolder.applyStates(synced)
                reportPositionsIfChanged(synced, bounds.iconSizePx * 0.5f)
            }
        }

        // Strict pause freeze: do not advance simulation timers while paused; sync exact frozen states cleanly.
        // During active glides, report Home positions only on hop settlement or pause (never per frame)
        // so gliding icons cause zero LauncherRoot or HomeScreen recompositions at 90+ FPS.
        LaunchedEffect(physicsEngine, appPackages.isNotEmpty(), isPhysicsPaused) {
            if (isPhysicsPaused || appPackages.isEmpty()) {
                val frozen = physicsEngine.currentStates()
                physicsStateHolder.applyStates(frozen)
                if (latestBounds.iconSizePx > 0f && frozen.isNotEmpty()) {
                    reportPositionsIfChanged(frozen, latestBounds.iconSizePx * 0.5f)
                }
                return@LaunchedEffect
            }
            var lastFrameNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    val currentBounds = latestBounds
                    val deltaMs = if (lastFrameNanos == 0L) {
                        0L
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000L).coerceIn(0L, 50L)
                    }
                    lastFrameNanos = frameNanos

                    if (currentBounds.widthPx > 0f && currentBounds.heightPx > 0f) {
                        val stepped = physicsEngine.step(
                            deltaMs = deltaMs,
                            bounds = currentBounds,
                            aggressiveness = latestAggressiveness,
                            usageMillisByPackage = latestUsageMap,
                            isPaused = false
                        )
                        val settledOrChanged = physicsStateHolder.applyStates(stepped)
                        if (settledOrChanged) {
                            reportPositionsIfChanged(stepped, currentBounds.iconSizePx * 0.5f)
                        }
                    }
                }
            }
        }

        // Blank canvas layer: gentle dot-grid touch warp on press & long-press to Settings.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(hideFloatingAppsForSearch) {
                    if (hideFloatingAppsForSearch) return@pointerInput
                    detectTapGestures(
                        onPress = { downOffset ->
                            updateTouchWarp(downOffset, 0.3f)
                            try {
                                tryAwaitRelease()
                            } finally {
                                updateTouchWarp(null, 0f)
                            }
                        },
                        onLongPress = {
                            updateTouchWarp(null, 0f)
                            latestHaptics.onHoldComplete()
                            latestOnOpenSettings()
                        }
                    )
                }
        )

        if (!hideFloatingAppsForSearch) {
            if (visibleHomeApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tap Search and hold an app to float it here",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                visibleHomeApps.forEachIndexed { index, app ->
                    key(app.packageName) {
                        val slot = remember(app.packageName, physicsStateHolder) {
                            physicsStateHolder.slotFor(app.packageName)
                        }
                        FloatingAppNode(
                            app = app,
                            shapeIndex = index,
                            icon = getAppIcon(app.packageName),
                            monochromeIcons = monochromeIcons,
                            isTitleVisible = revealedTitlePackage == app.packageName,
                            haptics = haptics,
                            iconSizePx = iconSizePx,
                            ringPaddingPx = ringPaddingPx,
                            slot = slot,
                            sharedRotationDegreesProvider = sharedRotationDegreesProvider,
                            onPointerTouch = handlePointerTouch,
                            onSetHeld = handleSetHeld,
                            onTouchWarpChanged = updateTouchWarp,
                            onEvaded = handleEvaded,
                            onTapBlocked = handleTapBlocked,
                            onHoldLaunch = handleHoldLaunch
                        )
                    }
                }
            }
        }

        // Calm transient hint pill positioned cleanly below TopLeftMorphPill when Full Screen is active
        AnimatedVisibility(
            visible = hintMessage != null && !hideFloatingAppsForSearch,
            enter = fadeIn(tween(260)) + slideInVertically(tween(300)) { -it / 2 },
            exit = fadeOut(tween(240)) + slideOutVertically(tween(260)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(
                    top = if (isFullScreen) 64.dp else 14.dp,
                    start = 24.dp,
                    end = 24.dp
                )
        ) {
            hintMessage?.let { text ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Drifting M3 Expressive pill nav bar for up to 3 essential direct-launch apps
        if (visibleEssentialAppsHolder.items.isNotEmpty()) {
            EssentialPillNavBar(
                essentialApps = visibleEssentialAppsHolder,
                pillWidthDp = pillWidthDp,
                monochromeIcons = monochromeIcons,
                getAppIcon = getAppIcon,
                onLaunchEssentialApp = onLaunchEssentialApp,
                onNavBarPressChanged = latestOnNavBarPressChanged,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
                    .graphicsLayer {
                        val navBarState = navBarStateProvider()
                        val targetX = if (navBarState.pillCenterX > 0f) {
                            navBarState.pillCenterX - pillWidthPx / 2f
                        } else {
                            (widthPx - pillWidthPx - fallbackEndPaddingPx).coerceAtLeast(0f)
                        }
                        translationX = targetX
                    }
            )
        }
    }
}

@Composable
private fun FloatingAppNode(
    app: AppInfo,
    shapeIndex: Int,
    icon: ImageBitmap?,
    monochromeIcons: Boolean,
    isTitleVisible: Boolean,
    haptics: HapticFeedbackController,
    iconSizePx: Float,
    ringPaddingPx: Float,
    slot: FloatingAppSlot,
    sharedRotationDegreesProvider: () -> Float,
    onPointerTouch: (String, Float, Float) -> Boolean,
    onSetHeld: (String, Boolean) -> Unit,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onEvaded: (AppInfo, Offset) -> Unit,
    onTapBlocked: (AppInfo) -> Unit,
    onHoldLaunch: (AppInfo) -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shakeOffsetPx = remember { Animatable(0f) }
    val shakeAmplitudePx = with(density) { 6.dp.toPx() }

    var isHeld by remember { mutableStateOf(false) }
    // Never read holdProgressState.floatValue in composition; read strictly in ShapeProgressRing draw phase.
    val holdProgressState = remember { mutableFloatStateOf(0f) }
    val holdProgressProvider = remember(holdProgressState) { { holdProgressState.floatValue } }

    val holdScaleAnim = remember { Animatable(1f) }
    LaunchedEffect(isHeld) {
        holdScaleAnim.animateTo(
            targetValue = if (isHeld) HOLD_EXPAND_SCALE else 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 165f)
        )
    }

    var showTitleNode by remember { mutableStateOf(isTitleVisible) }
    val titleAlphaAnim = remember { Animatable(if (isTitleVisible) 1f else 0f) }
    LaunchedEffect(isTitleVisible) {
        if (isTitleVisible) {
            showTitleNode = true
            titleAlphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            )
        } else {
            titleAlphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
            showTitleNode = false
        }
    }

    val latestApp by rememberUpdatedState(app)
    val latestIsHeld by rememberUpdatedState(isHeld)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnPointerTouch by rememberUpdatedState(onPointerTouch)
    val latestOnSetHeld by rememberUpdatedState(onSetHeld)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnEvaded by rememberUpdatedState(onEvaded)
    val latestOnTapBlocked by rememberUpdatedState(onTapBlocked)
    val latestOnHoldLaunch by rememberUpdatedState(onHoldLaunch)

    fun triggerShake() {
        scope.launch {
            shakeOffsetPx.snapTo(0f)
            val offsets = floatArrayOf(
                -shakeAmplitudePx,
                shakeAmplitudePx * 0.85f,
                -shakeAmplitudePx * 0.55f,
                shakeAmplitudePx * 0.35f,
                0f
            )
            for (target in offsets) {
                shakeOffsetPx.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 58)
                )
            }
        }
    }

    // Observe only this package's shakeTrigger off-composition via snapshotFlow so floating glide frames
    // never wake this collector or recompose FloatingAppNode.
    LaunchedEffect(app.packageName, slot) {
        var lastObservedShakeTrigger = slot.shakeTriggerState.longValue
        snapshotFlow { slot.shakeTriggerState.longValue }
            .distinctUntilChanged()
            .collect { currentShakeTrigger ->
                if (currentShakeTrigger > lastObservedShakeTrigger && !latestIsHeld) {
                    triggerShake()
                }
                lastObservedShakeTrigger = currentShakeTrigger
            }
    }

    DisposableEffect(app.packageName) {
        onDispose {
            if (isHeld || holdProgressState.floatValue > 0f) {
                isHeld = false
                holdProgressState.floatValue = 0f
                latestHaptics.cancelHold()
                latestOnSetHeld(app.packageName, false)
                latestOnTouchWarpChanged(null, 0f)
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .zIndex(if (isHeld) 10f else 0f)
            .width(FLOATING_ITEM_WIDTH)
            .graphicsLayer {
                val visible = slot.visibleState.value
                val baseX = slot.xState.floatValue
                val baseY = slot.yState.floatValue
                translationX = baseX - ringPaddingPx + shakeOffsetPx.value
                translationY = baseY - ringPaddingPx
                alpha = if (visible) 1f else 0f
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FLOATING_ITEM_WIDTH)
                .pointerInput(app.packageName, slot) {
                    val maxDragPx = viewConfiguration.touchSlop * 2f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!slot.visibleState.value) return@awaitEachGesture
                        val baseX = slot.lastX
                        val baseY = slot.lastY
                        val pointerGlobalX = baseX - ringPaddingPx + down.position.x
                        val pointerGlobalY = baseY - ringPaddingPx + down.position.y
                        val pointerGlobalOffset = Offset(pointerGlobalX, pointerGlobalY)
                        val iconCenterOffset = Offset(
                            x = baseX + iconSizePx / 2f,
                            y = baseY + iconSizePx / 2f
                        )

                        val evaded = latestOnPointerTouch(app.packageName, pointerGlobalX, pointerGlobalY)
                        if (evaded) {
                            latestHaptics.cancelHold()
                            down.consume()
                            latestOnEvaded(latestApp, pointerGlobalOffset)
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                            }
                            return@awaitEachGesture
                        }

                        // Did not evade: hold stationary, expand calmly, fill ShapeProgressRing & warp grid.
                        latestOnSetHeld(app.packageName, true)
                        isHeld = true
                        holdProgressState.floatValue = 0f
                        latestOnTouchWarpChanged(iconCenterOffset, 0.35f)

                        var completed = false
                        var releasedOrCancelled = false
                        var cancelledByDrag = false

                        val rampJob = scope.launch {
                            val startNanos = withFrameNanos { it }
                            val durationNanos = HOLD_TO_OPEN_MS * 1_000_000L
                            while (isActive && !releasedOrCancelled) {
                                val progress = withFrameNanos { frameNanos ->
                                    ((frameNanos - startNanos).toFloat() / durationNanos.toFloat())
                                        .coerceIn(0f, 1f)
                                }
                                if (releasedOrCancelled) break
                                holdProgressState.floatValue = progress
                                latestOnTouchWarpChanged(
                                    iconCenterOffset,
                                    0.35f + 0.65f * progress
                                )
                                if (progress >= 1f) {
                                    completed = true
                                    latestHaptics.onHoldComplete()
                                    latestOnTouchWarpChanged(null, 0f)
                                    isHeld = false
                                    holdProgressState.floatValue = 0f
                                    latestOnSetHeld(app.packageName, false)
                                    latestOnHoldLaunch(latestApp)
                                    break
                                } else {
                                    latestHaptics.onHoldProgress(progress)
                                }
                            }
                        }

                        try {
                            while (!completed) {
                                val event = awaitPointerEvent()
                                val activeChange = event.changes.firstOrNull { it.id == down.id }
                                if (activeChange == null || !activeChange.pressed) {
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
                                isHeld = false
                                holdProgressState.floatValue = 0f
                                latestHaptics.cancelHold()
                                latestOnTouchWarpChanged(null, 0f)
                                latestOnSetHeld(app.packageName, false)
                                if (!cancelledByDrag) {
                                    latestHaptics.tapWithCooldown()
                                    triggerShake()
                                    latestOnTapBlocked(latestApp)
                                }
                            }
                        }
                    }
                }
                .semantics {
                    contentDescription = "${app.label}, hold to open"
                }
                .graphicsLayer {
                    val scale = holdScaleAnim.value
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            FloatingRotatingShapeContent(
                packageName = app.packageName,
                icon = icon,
                label = app.label,
                shapeIndex = shapeIndex,
                monochromeIcons = monochromeIcons,
                holdProgressProvider = holdProgressProvider,
                sharedRotationDegreesProvider = sharedRotationDegreesProvider
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        if (showTitleNode) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = titleAlphaAnim.value }
            )
        }
    }
}

@Composable
private fun BoxScope.FloatingRotatingShapeContent(
    packageName: String,
    icon: ImageBitmap?,
    label: String,
    shapeIndex: Int,
    monochromeIcons: Boolean,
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
        size = FLOATING_ICON_SIZE,
        iconSize = FLOATING_INNER_ICON_SIZE,
        shapeRotationDegreesProvider = rotationDegreesProvider,
        monochrome = monochromeIcons
    )
    ShapeProgressRing(
        shapeIndex = shapeIndex,
        progressProvider = holdProgressProvider,
        strokeWidth = 4.dp,
        rotationDegreesProvider = rotationDegreesProvider,
        modifier = Modifier.matchParentSize()
    )
}

@Composable
private fun EssentialPillNavBar(
    essentialApps: ImmutableListHolder<AppInfo>,
    pillWidthDp: Dp,
    monochromeIcons: Boolean,
    getAppIcon: (String) -> ImageBitmap?,
    onLaunchEssentialApp: (AppInfo) -> Unit,
    onNavBarPressChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnNavBarPressChanged by rememberUpdatedState(onNavBarPressChanged)

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = modifier
            .width(pillWidthDp)
            .height(ESSENTIAL_BAR_HEIGHT)
            .pointerInput(Unit) {
                var wasPressed = false
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val anyPressed = event.changes.any { it.pressed }
                            if (anyPressed != wasPressed) {
                                wasPressed = anyPressed
                                latestOnNavBarPressChanged(anyPressed)
                            }
                        }
                    }
                } finally {
                    if (wasPressed) {
                        latestOnNavBarPressChanged(false)
                    }
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            essentialApps.items.forEach { app ->
                key(app.packageName) {
                    EssentialAppButton(
                        app = app,
                        appIcon = getAppIcon(app.packageName),
                        monochromeIcons = monochromeIcons,
                        onLaunchEssentialApp = onLaunchEssentialApp
                    )
                }
            }
        }
    }
}

@Composable
private fun EssentialAppButton(
    app: AppInfo,
    appIcon: ImageBitmap?,
    monochromeIcons: Boolean,
    onLaunchEssentialApp: (AppInfo) -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ESSENTIAL_TOUCH_TARGET_SIZE)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClickLabel = "Open ${app.label}"
            ) {
                onLaunchEssentialApp(app)
            }
            .semantics {
                contentDescription = app.label
            }
    ) {
        if (appIcon != null) {
            Image(
                bitmap = appIcon,
                contentDescription = app.label,
                contentScale = ContentScale.Fit,
                colorFilter = if (monochromeIcons) MonochromeColorFilter else null,
                modifier = Modifier.size(ESSENTIAL_ICON_SIZE)
            )
        } else {
            val monogram = app.label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            Text(
                text = monogram,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
