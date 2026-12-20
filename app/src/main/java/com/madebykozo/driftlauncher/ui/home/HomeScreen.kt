package com.madebykozo.driftlauncher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.domain.ArenaBounds
import com.madebykozo.driftlauncher.domain.FloatingIconState
import com.madebykozo.driftlauncher.domain.FloatingPhysicsEngine
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val FLOATING_ICON_SIZE = 68.dp
private val FLOATING_ITEM_WIDTH = 76.dp
private val ESSENTIAL_BAR_HEIGHT = 56.dp
private val ESSENTIAL_ICON_SIZE = 40.dp
private const val MAX_FLOATING_APPS = 6
private const val MAX_ESSENTIAL_APPS = 3
private const val HINT_DURATION_MS = 1800L

@Composable
fun HomeScreen(
    homeApps: List<AppInfo>,
    essentialApps: List<AppInfo>,
    aggressiveness: Float,
    usageMillisByPackage: Map<String, Long>,
    getAppIcon: (String) -> ImageBitmap?,
    onLaunchFloatingApp: (AppInfo) -> Unit,
    onLaunchEssentialApp: (AppInfo) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val visibleHomeApps = remember(homeApps) { homeApps.take(MAX_FLOATING_APPS) }
    val visibleEssentialApps = remember(essentialApps) { essentialApps.take(MAX_ESSENTIAL_APPS) }
    val appPackages = remember(visibleHomeApps) { visibleHomeApps.map { it.packageName } }

    val physicsEngine = remember { FloatingPhysicsEngine() }
    var statesByPackage by remember { mutableStateOf<Map<String, FloatingIconState>>(emptyMap()) }

    var hintMessage by remember { mutableStateOf<String?>(null) }
    var hintTriggerId by remember { mutableLongStateOf(0L) }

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
    val latestOnOpenSettings by rememberUpdatedState(onOpenSettings)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
        val cutoutTopPx = WindowInsets.displayCutout.getTop(density).toFloat()
        val topExclusionPx = maxOf(statusTopPx, cutoutTopPx) + with(density) { 24.dp.toPx() }

        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val bottomExclusionPx = navBarBottomPx + with(density) { 112.dp.toPx() }

        val iconSizePx = with(density) { FLOATING_ICON_SIZE.toPx() }
        val paddingPx = with(density) { 16.dp.toPx() }
        val labelOverflowPx = with(density) { ((FLOATING_ITEM_WIDTH - FLOATING_ICON_SIZE) / 2).toPx() }

        val bounds = remember(
            widthPx,
            heightPx,
            topExclusionPx,
            bottomExclusionPx,
            iconSizePx,
            paddingPx
        ) {
            ArenaBounds(
                widthPx = widthPx,
                heightPx = heightPx,
                topExclusionPx = topExclusionPx,
                bottomExclusionPx = bottomExclusionPx,
                iconSizePx = iconSizePx,
                paddingPx = paddingPx
            )
        }
        val latestBounds by rememberUpdatedState(bounds)

        LaunchedEffect(appPackages, bounds) {
            if (bounds.widthPx > 0f && bounds.heightPx > 0f) {
                val synced = physicsEngine.syncApps(appPackages, bounds)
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
                            nowMs = System.currentTimeMillis()
                        )
                        statesByPackage = stepped.associateBy { it.packageName }
                    }
                }
            }
        }

        // Blank canvas long-press layer to open Settings
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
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
                        labelOverflowPx = labelOverflowPx,
                        stateProvider = { statesByPackage[app.packageName] },
                        onPointerTouch = { pointerX, pointerY ->
                            val nowMs = System.currentTimeMillis()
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
                                // Reflect the evasive jump immediately on the current frame.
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
                        onEvaded = {
                            showHint("${app.label} drifted away")
                        },
                        onTapBlocked = {
                            showHint("Hold to open ${app.label}")
                        },
                        onLongPressLaunch = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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

        // Bottom-right M3 Expressive pill nav bar for up to 3 essential direct-launch apps
        if (visibleEssentialApps.isNotEmpty()) {
            EssentialPillNavBar(
                essentialApps = visibleEssentialApps,
                getAppIcon = getAppIcon,
                onLaunchEssentialApp = onLaunchEssentialApp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun FloatingAppNode(
    app: AppInfo,
    shapeIndex: Int,
    icon: ImageBitmap?,
    labelOverflowPx: Float,
    stateProvider: () -> FloatingIconState?,
    onPointerTouch: (Float, Float) -> Boolean,
    onEvaded: () -> Unit,
    onTapBlocked: () -> Unit,
    onLongPressLaunch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shakeOffsetPx = remember { Animatable(0f) }
    val shakeAmplitudePx = with(density) { 7.dp.toPx() }

    var isHeld by remember { mutableStateOf(false) }
    var caughtX by remember { mutableStateOf<Float?>(null) }
    var caughtY by remember { mutableStateOf<Float?>(null) }
    var evadedOnCurrentPress by remember { mutableStateOf(false) }

    val pressScale by animateFloatAsState(
        targetValue = if (isHeld) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "floating_press_scale"
    )

    val latestStateProvider by rememberUpdatedState(stateProvider)
    val latestOnPointerTouch by rememberUpdatedState(onPointerTouch)
    val latestOnEvaded by rememberUpdatedState(onEvaded)
    val latestOnTapBlocked by rememberUpdatedState(onTapBlocked)
    val latestOnLongPressLaunch by rememberUpdatedState(onLongPressLaunch)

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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(FLOATING_ITEM_WIDTH)
            .graphicsLayer {
                val state = stateProvider()
                val baseX = caughtX ?: state?.x ?: -1000f
                val baseY = caughtY ?: state?.y ?: -1000f
                translationX = baseX - labelOverflowPx + shakeOffsetPx.value
                translationY = baseY
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (state == null && caughtX == null) 0f else 1f
            }
            .pointerInput(app.packageName) {
                detectTapGestures(
                    onPress = { localOffset ->
                        evadedOnCurrentPress = false
                        val state = latestStateProvider()
                        val baseX = state?.x ?: 0f
                        val baseY = state?.y ?: 0f
                        val globalX = baseX - labelOverflowPx + localOffset.x
                        val globalY = baseY + localOffset.y

                        val evaded = latestOnPointerTouch(globalX, globalY)
                        if (evaded) {
                            evadedOnCurrentPress = true
                            caughtX = null
                            caughtY = null
                            isHeld = false
                            latestOnEvaded()
                            tryAwaitRelease()
                        } else {
                            // Hold the caught icon visually steady while pressed so long-press stays reliable.
                            caughtX = baseX
                            caughtY = baseY
                            isHeld = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                isHeld = false
                                caughtX = null
                                caughtY = null
                            }
                        }
                    },
                    onTap = {
                        if (!evadedOnCurrentPress) {
                            triggerShake()
                            latestOnTapBlocked()
                        }
                    },
                    onLongPress = {
                        if (!evadedOnCurrentPress) {
                            latestOnLongPressLaunch()
                        }
                    }
                )
            }
            .semantics {
                contentDescription = "${app.label}, hold to open"
            }
    ) {
        ExpressiveAppIcon(
            icon = icon,
            label = app.label,
            shapeIndex = shapeIndex,
            size = FLOATING_ICON_SIZE
        )
        Spacer(modifier = Modifier.height(5.dp))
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
    getAppIcon: (String) -> ImageBitmap?,
    onLaunchEssentialApp: (AppInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = modifier.height(ESSENTIAL_BAR_HEIGHT)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            essentialApps.forEachIndexed { index, app ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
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
