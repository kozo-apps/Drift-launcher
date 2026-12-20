package com.madebykozo.driftlauncher.ui.home

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.model.GRID_SPACING_DP
import com.madebykozo.driftlauncher.model.GridAppState
import com.madebykozo.driftlauncher.model.NavBarDriftState
import com.madebykozo.driftlauncher.ui.components.ShapeProgressRing
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val FLOATING_ICON_SIZE = 80.dp
private val FLOATING_ITEM_WIDTH = 88.dp
private val ESSENTIAL_BAR_HEIGHT = 72.dp
private val ESSENTIAL_TOUCH_TARGET_SIZE = 56.dp
private val ESSENTIAL_ICON_SIZE = 46.dp
private val SEARCH_CIRCLE_WIDTH = 70.dp
private const val MAX_FLOATING_APPS = 6
private const val MAX_ESSENTIAL_APPS = 3
private const val HINT_DURATION_MS = 1800L
private const val HOLD_TO_OPEN_MS = 520L
private const val HOLD_EXPAND_SCALE = 1.2f
private const val EVADE_WARP_PULSE_MS = 180L

@Composable
fun HomeScreen(
    homeApps: List<AppInfo>,
    essentialApps: List<AppInfo>,
    aggressiveness: Float,
    usageMillisByPackage: Map<String, Long>,
    navBarState: NavBarDriftState,
    onNavBarMetricsChanged: (containerWidthPx: Float, searchWidthPx: Float, pillWidthPx: Float) -> Unit,
    onNavBarPressChanged: (Boolean) -> Unit,
    onTouchWarpChanged: (position: Offset?, intensity: Float) -> Unit,
    getAppIcon: (String) -> ImageBitmap?,
    onLaunchFloatingApp: (AppInfo) -> Unit,
    onLaunchEssentialApp: (AppInfo) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val visibleHomeApps = remember(homeApps) { homeApps.take(MAX_FLOATING_APPS) }
    val visibleEssentialApps = remember(essentialApps) { essentialApps.take(MAX_ESSENTIAL_APPS) }
    val appPackages = remember(visibleHomeApps) { visibleHomeApps.map { it.packageName } }

    val physicsEngine = remember { FloatingPhysicsEngine() }
    var statesByPackage by remember { mutableStateOf<Map<String, GridAppState>>(emptyMap()) }

    var hintMessage by remember { mutableStateOf<String?>(null) }
    var hintTriggerId by remember { mutableLongStateOf(0L) }
    var evadePulseJob by remember { mutableStateOf<Job?>(null) }

    fun showHint(message: String) {
        hintMessage = message
        hintTriggerId = System.nanoTime()
    }

    LaunchedEffect(hintTriggerId) {
        if (hintMessage != null) {
            delay(HINT_DURATION_MS)
            hintMessage = null
        }
    }

    val latestAggressiveness by rememberUpdatedState(aggressiveness)
    val latestUsageMap by rememberUpdatedState(usageMillisByPackage)
    val latestOnNavBarMetricsChanged by rememberUpdatedState(onNavBarMetricsChanged)
    val latestOnNavBarPressChanged by rememberUpdatedState(onNavBarPressChanged)
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)
    val latestOnOpenSettings by rememberUpdatedState(onOpenSettings)

    fun updateTouchWarp(position: Offset?, intensity: Float) {
        evadePulseJob?.cancel()
        evadePulseJob = null
        latestOnTouchWarpChanged(position, intensity)
    }

    fun pulseEvadeWarp(position: Offset) {
        evadePulseJob?.cancel()
        evadePulseJob = scope.launch {
            latestOnTouchWarpChanged(position, 0.35f)
            delay(EVADE_WARP_PULSE_MS)
            latestOnTouchWarpChanged(null, 0f)
            evadePulseJob = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            evadePulseJob?.cancel()
            evadePulseJob = null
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
        val topExclusionPx = maxOf(statusTopPx, cutoutTopPx) + with(density) { 24.dp.toPx() }

        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val bottomExclusionPx = navBarBottomPx + with(density) { 128.dp.toPx() }

        val iconSizePx = with(density) { FLOATING_ICON_SIZE.toPx() }
        val gridSpacingPx = with(density) { GRID_SPACING_DP.dp.toPx() }
        val paddingPx = with(density) { 16.dp.toPx() }
        val ringPaddingPx = with(density) { ((FLOATING_ITEM_WIDTH - FLOATING_ICON_SIZE) / 2).toPx() }

        val pillWidthDp = (visibleEssentialApps.size.coerceAtLeast(1) * 60 + 28).dp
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

        LaunchedEffect(appPackages, bounds) {
            if (bounds.widthPx > 0f && bounds.heightPx > 0f) {
                val synced = physicsEngine.syncApps(
                    packageNames = appPackages,
                    bounds = bounds,
                    nowMs = SystemClock.uptimeMillis()
                )
                statesByPackage = synced.associateBy { it.packageName }
            }
        }

        LaunchedEffect(appPackages.isNotEmpty()) {
            if (appPackages.isEmpty()) return@LaunchedEffect
            var lastFrameNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    val currentBounds = latestBounds
                    if (currentBounds.widthPx > 0f && currentBounds.heightPx > 0f) {
                        val dtSeconds = if (lastFrameNanos == 0L) {
                            0f
                        } else {
                            ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        }
                        lastFrameNanos = frameNanos
                        val stepped = physicsEngine.step(
                            dtSeconds = dtSeconds,
                            bounds = currentBounds,
                            aggressiveness = latestAggressiveness,
                            usageMillisByPackage = latestUsageMap,
                            nowMs = SystemClock.uptimeMillis()
                        )
                        statesByPackage = stepped.associateBy { it.packageName }
                    }
                }
            }
        }

        // Blank canvas layer: gentle dot-grid touch warp on press & long-press to Settings.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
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
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnOpenSettings()
                        }
                    )
                }
        )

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
                    FloatingAppNode(
                        app = app,
                        shapeIndex = index,
                        icon = getAppIcon(app.packageName),
                        iconSizePx = iconSizePx,
                        ringPaddingPx = ringPaddingPx,
                        stateProvider = { statesByPackage[app.packageName] },
                        onPointerTouch = { pointerX, pointerY, nowMs ->
                            val usageMs = latestUsageMap[app.packageName] ?: 0L
                            val evaded = physicsEngine.onPointerTouch(
                                packageName = app.packageName,
                                pointerX = pointerX,
                                pointerY = pointerY,
                                bounds = latestBounds,
                                aggressiveness = latestAggressiveness,
                                usageMillis = usageMs,
                                nowMs = nowMs
                            )
                            if (evaded) {
                                val updated = physicsEngine.step(
                                    dtSeconds = 0f,
                                    bounds = latestBounds,
                                    aggressiveness = latestAggressiveness,
                                    usageMillisByPackage = latestUsageMap,
                                    nowMs = nowMs
                                )
                                statesByPackage = updated.associateBy { it.packageName }
                            }
                            evaded
                        },
                        onSetHeld = { held, nowMs ->
                            val updated = physicsEngine.setHeld(
                                packageName = app.packageName,
                                held = held,
                                nowMs = nowMs
                            )
                            statesByPackage = updated.associateBy { it.packageName }
                        },
                        onTouchWarpChanged = ::updateTouchWarp,
                        onEvaded = { pointerGlobalOffset ->
                            pulseEvadeWarp(pointerGlobalOffset)
                            showHint("${app.label} jumped away")
                        },
                        onTapBlocked = {
                            showHint("Hold to open ${app.label}")
                        },
                        onHoldLaunch = {
                            onLaunchFloatingApp(app)
                        }
                    )
                }
            }
        }

        // Calm transient hint pill near the top safe area
        AnimatedVisibility(
            visible = hintMessage != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(top = 14.dp, start = 24.dp, end = 24.dp)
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
        if (visibleEssentialApps.isNotEmpty()) {
            EssentialPillNavBar(
                essentialApps = visibleEssentialApps,
                pillWidthDp = pillWidthDp,
                getAppIcon = getAppIcon,
                onLaunchEssentialApp = onLaunchEssentialApp,
                onNavBarPressChanged = latestOnNavBarPressChanged,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
                    .graphicsLayer {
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
    iconSizePx: Float,
    ringPaddingPx: Float,
    stateProvider: () -> GridAppState?,
    onPointerTouch: (Float, Float, Long) -> Boolean,
    onSetHeld: (Boolean, Long) -> Unit,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onEvaded: (Offset) -> Unit,
    onTapBlocked: () -> Unit,
    onHoldLaunch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val shakeOffsetPx = remember { Animatable(0f) }
    val shakeAmplitudePx = with(density) { 7.dp.toPx() }

    var isHeld by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var lastObservedShakeTrigger by remember { mutableLongStateOf(0L) }

    val holdScale by animateFloatAsState(
        targetValue = if (isHeld) HOLD_EXPAND_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "floating_hold_scale"
    )

    val latestStateProvider by rememberUpdatedState(stateProvider)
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
                shakeAmplitudePx,
                -shakeAmplitudePx * 0.7f,
                shakeAmplitudePx * 0.7f,
                -shakeAmplitudePx * 0.35f,
                shakeAmplitudePx * 0.35f,
                0f
            )
            for (target in offsets) {
                shakeOffsetPx.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 36)
                )
            }
        }
    }

    val currentShakeTrigger = stateProvider()?.shakeTrigger ?: 0L
    LaunchedEffect(currentShakeTrigger) {
        if (currentShakeTrigger > lastObservedShakeTrigger && lastObservedShakeTrigger > 0L) {
            triggerShake()
        }
        lastObservedShakeTrigger = currentShakeTrigger
    }

    DisposableEffect(app.packageName) {
        onDispose {
            if (isHeld || holdProgress > 0f) {
                isHeld = false
                holdProgress = 0f
                latestOnSetHeld(false, SystemClock.uptimeMillis())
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
                val state = stateProvider()
                val baseX = state?.currentX ?: -1000f
                val baseY = state?.currentY ?: -1000f
                translationX = baseX - ringPaddingPx + shakeOffsetPx.value
                translationY = baseY - ringPaddingPx
                alpha = if (state == null) 0f else 1f
            }
            .pointerInput(app.packageName) {
                val maxDragPx = viewConfiguration.touchSlop * 2f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downState = latestStateProvider() ?: return@awaitEachGesture
                    val baseX = downState.currentX
                    val baseY = downState.currentY
                    val pointerGlobalX = baseX - ringPaddingPx + down.position.x
                    val pointerGlobalY = baseY - ringPaddingPx + down.position.y
                    val pointerGlobalOffset = Offset(pointerGlobalX, pointerGlobalY)
                    val iconCenterOffset = Offset(
                        x = baseX + iconSizePx / 2f,
                        y = baseY + iconSizePx / 2f
                    )

                    val nowMs = SystemClock.uptimeMillis()
                    val evaded = latestOnPointerTouch(pointerGlobalX, pointerGlobalY, nowMs)
                    if (evaded) {
                        down.consume()
                        latestOnEvaded(pointerGlobalOffset)
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                        }
                        return@awaitEachGesture
                    }

                    // Did not evade: hold stationary, expand to 1.2x, fill ShapeProgressRing & warp grid.
                    latestOnSetHeld(true, nowMs)
                    isHeld = true
                    holdProgress = 0f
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
                            holdProgress = progress
                            latestOnTouchWarpChanged(
                                iconCenterOffset,
                                0.35f + 0.65f * progress
                            )
                            if (progress >= 1f) {
                                completed = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnTouchWarpChanged(null, 0f)
                                isHeld = false
                                holdProgress = 0f
                                latestOnSetHeld(false, SystemClock.uptimeMillis())
                                latestOnHoldLaunch()
                                break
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
                            holdProgress = 0f
                            latestOnTouchWarpChanged(null, 0f)
                            latestOnSetHeld(false, SystemClock.uptimeMillis())
                            if (!cancelledByDrag) {
                                triggerShake()
                                latestOnTapBlocked()
                            }
                        }
                    }
                }
            }
            .semantics {
                contentDescription = "${app.label}, hold to open"
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FLOATING_ITEM_WIDTH)
                .graphicsLayer {
                    scaleX = holdScale
                    scaleY = holdScale
                }
        ) {
            ExpressiveAppIcon(
                icon = icon,
                label = app.label,
                shapeIndex = shapeIndex,
                size = FLOATING_ICON_SIZE
            )
            if (isHeld || holdProgress > 0f) {
                ShapeProgressRing(
                    shapeIndex = shapeIndex,
                    progress = holdProgress,
                    strokeWidth = 4.dp,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EssentialPillNavBar(
    essentialApps: List<AppInfo>,
    pillWidthDp: Dp,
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
            essentialApps.forEachIndexed { index, app ->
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
                    ExpressiveAppIcon(
                        icon = getAppIcon(app.packageName),
                        label = app.label,
                        shapeIndex = index,
                        size = ESSENTIAL_ICON_SIZE,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }
            }
        }
    }
}
