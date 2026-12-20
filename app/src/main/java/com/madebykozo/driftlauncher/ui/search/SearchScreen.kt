package com.madebykozo.driftlauncher.ui.search

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

private val SEARCH_ICON_SIZE = 56.dp
private val SEARCH_ICON_BOX_SIZE = 64.dp
private const val MAX_HOME_APPS = 6
private const val FEEDBACK_DURATION_MS = 2000L
private const val HOLD_START_DELAY_MS = 70L
private const val HOLD_TOGGLE_MS = 500L
private const val TAP_MAX_DURATION_MS = 240L
private const val HOLD_EXPAND_SCALE = 1.2f

@Composable
fun SearchScreen(
    allApps: List<AppInfo>,
    homePackages: List<String>,
    searchQuery: String,
    getAppIcon: (String) -> ImageBitmap?,
    onAppTap: (AppInfo) -> Unit,
    onToggleHomeApp: (AppInfo) -> HomePinResult,
    onTouchWarpChanged: (position: Offset?, intensity: Float) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { SearchWavyMotion.MAX_RADIUS_DP.dp.toPx() }
    val latestOnTouchWarpChanged by rememberUpdatedState(onTouchWarpChanged)

    val trimmedQuery = searchQuery.trim()
    val homePackageSet = remember(homePackages) { homePackages.toSet() }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }

    // Empty query shows only apps currently on the Main screen (up to 6).
    // Non-empty query filters across all installed apps (never auto-opening on 1 match).
    val displayedApps = remember(allApps, appsByPackage, homePackages, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            homePackages
                .mapNotNull { pkg -> appsByPackage[pkg] }
                .take(MAX_HOME_APPS)
        } else {
            allApps.filter { app ->
                app.label.contains(trimmedQuery, ignoreCase = true) ||
                    app.packageName.contains(trimmedQuery, ignoreCase = true)
            }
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

    val bottomClearanceInsets = WindowInsets.navigationBars
        .union(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar respecting status bar and display cutout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (trimmedQuery.isEmpty()) {
                            "On Main screen (${displayedApps.size}/$MAX_HOME_APPS)"
                        } else {
                            "Results (${displayedApps.size})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (trimmedQuery.isEmpty()) {
                            "Type to search all apps • Hold to remove"
                        } else {
                            "Tap to open • Hold to pin or remove"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Open Drift Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (displayedApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(bottomClearanceInsets)
                        .padding(start = 32.dp, end = 32.dp, bottom = 116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (trimmedQuery.isEmpty()) {
                            "No apps on Main screen yet\nType below to search all apps"
                        } else {
                            "No apps match \"$trimmedQuery\""
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(bottomClearanceInsets),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = 116.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(
                        items = displayedApps,
                        key = { _, app -> app.packageName }
                    ) { index, app ->
                        val isPinnedToHome = app.packageName in homePackageSet
                        SearchAppGridItem(
                            app = app,
                            shapeIndex = index,
                            isPinnedToHome = isPinnedToHome,
                            showHomeBadge = isPinnedToHome && trimmedQuery.isNotEmpty(),
                            icon = getAppIcon(app.packageName),
                            maxRadiusPx = maxRadiusPx,
                            timeSecondsProvider = { timeSeconds },
                            onTouchWarpChanged = latestOnTouchWarpChanged,
                            onTap = { onAppTap(app) },
                            onHoldToggleComplete = {
                                when (onToggleHomeApp(app)) {
                                    HomePinResult.ADDED -> {
                                        showFeedback("Added ${app.label} to Main screen")
                                    }

                                    HomePinResult.REMOVED -> {
                                        showFeedback("Removed ${app.label} from Main screen")
                                    }

                                    HomePinResult.FULL -> {
                                        showFeedback("Main screen is full (max $MAX_HOME_APPS apps)")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Floating confirmation pill positioned cleanly above the enlarged white MorphingActionBar
        AnimatedVisibility(
            visible = feedbackMessage != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(bottomClearanceInsets)
                .padding(bottom = 104.dp, start = 24.dp, end = 24.dp)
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
    }
}

@Composable
private fun SearchAppGridItem(
    app: AppInfo,
    shapeIndex: Int,
    isPinnedToHome: Boolean,
    showHomeBadge: Boolean,
    icon: ImageBitmap?,
    maxRadiusPx: Float,
    timeSecondsProvider: () -> Float,
    onTouchWarpChanged: (Offset?, Float) -> Unit,
    onTap: () -> Unit,
    onHoldToggleComplete: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val seed = remember(app.packageName) { app.packageName.hashCode() }

    var itemCenterInRoot by remember { mutableStateOf<Offset?>(null) }
    var isHeld by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    val holdScale by animateFloatAsState(
        targetValue = if (isHeld) HOLD_EXPAND_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .zIndex(if (isHeld) 10f else 0f)
            .fillMaxWidth()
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
                        itemCenterInRoot?.let { center ->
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
                            itemCenterInRoot?.let { center ->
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
            .padding(horizontal = 4.dp, vertical = 8.dp)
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
                .size(SEARCH_ICON_BOX_SIZE)
                .onGloballyPositioned { coords ->
                    itemCenterInRoot = coords.boundsInRoot().center
                }
                .graphicsLayer {
                    val offset = SearchWavyMotion.computeOffset(
                        index = shapeIndex,
                        timeSeconds = timeSecondsProvider(),
                        maxRadiusPx = maxRadiusPx,
                        seed = seed
                    )
                    val motionScale = 1f - holdProgress
                    translationX = offset.dx * motionScale
                    translationY = offset.dy * motionScale
                    scaleX = holdScale
                    scaleY = holdScale
                }
        ) {
            ExpressiveAppIcon(
                icon = icon,
                label = app.label,
                shapeIndex = shapeIndex,
                size = SEARCH_ICON_SIZE
            )

            if (isHeld || holdProgress > 0f) {
                ShapeProgressRing(
                    shapeIndex = shapeIndex,
                    progress = holdProgress,
                    strokeWidth = 4.dp,
                    modifier = Modifier.matchParentSize()
                )
            }

            if (isPinnedToHome) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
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

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        if (showHomeBadge) {
            Spacer(modifier = Modifier.height(3.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "On Home",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}
