package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.model.MorphBarMode
import com.madebykozo.driftlauncher.model.SearchMode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val MorphBarSurfaceColor = Color(0xFFFFFFFF)
private val MorphBarInkColor = Color(0xFF1C1B1F)
private val MorphBarPlaceholderColor = Color(0x991C1B1F)
private val MorphBarLightBorderColor = Color(0x1F1C1B1F)

private val UninstallBarSurfaceColor = Color(0xFFFCE8E6)
private val UninstallBarInkColor = Color(0xFF7D2420)
private val UninstallBarPlaceholderColor = Color(0x997D2420)
private val UninstallBarBorderColor = Color(0x33B3261E)

private val MorphBarActionHeight = 70.dp
private val MorphBarSearchInputHeight = 64.dp
private val MorphBarCircleWidth = 70.dp
private val MorphBarAddPanelPillWidth = 188.dp
private val MorphBarHorizontalMargin = 16.dp
private val MorphBarBottomMargin = 16.dp
private val MorphBarAddLabelRevealWidth = 132.dp
private val MorphBarSearchContentRevealWidth = 156.dp

private const val MorphSearchOpenDurationMs = 560
private const val MorphSearchCloseDurationMs = 440
private const val MorphWidgetPillDurationMs = 520
private const val MorphUninstallTintDurationMs = 420
private const val MorphHoldTrackDurationMs = 48
private const val MorphElevationDurationMs = 480
private const val PopulatedAddPanelHoldMs = 1200L
private const val SearchHoldTapGraceMs = 80L
private const val SearchHoldRampDurationMs = 480L
private const val ImeReconcileDurationMs = 220
private const val ImeSettleDebounceMs = 180L
private const val ImeMinCachedDp = 180
private const val ImeMaxCachedDp = 480
private const val ImeDeadbandPx = 2f

@Composable
fun MorphingActionBar(
    mode: MorphBarMode,
    widgetPageFraction: Float,
    searchCenterXPx: Float?,
    hasWidgets: Boolean,
    isOnPanelPage: Boolean,
    panelEntryTick: Int,
    isSearchOpen: Boolean,
    searchMode: SearchMode,
    searchQuery: String,
    cachedImeHeightDp: Int,
    cachedImeHeightPx: Int,
    haptics: HapticFeedbackController,
    onSearchQueryChange: (String) -> Unit,
    onSearchIconClick: () -> Unit,
    onSearchLongPress: () -> Unit,
    onAddWidgetClick: () -> Unit,
    onClearOrCloseSearch: () -> Unit,
    onPressStateChanged: (Boolean) -> Unit,
    onSearchRiseFinished: () -> Unit,
    onImeHeightMeasuredPx: (Int) -> Unit,
    isLightTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val isSearchActive = isSearchOpen || mode == MorphBarMode.SEARCH_INPUT
    val isUninstallSearch = isSearchActive && searchMode == SearchMode.UNINSTALL
    val clampedWidgetFraction = widgetPageFraction.coerceIn(0f, 1f)

    val searchProgressState = animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isSearchActive) MorphSearchOpenDurationMs else MorphSearchCloseDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarSearchProgress"
    )
    val searchProgress by searchProgressState

    // On a populated Panel page, show the full "Add Panel" pill briefly on entry before shrinking to "+".
    var showPopulatedAddPanelPill by remember { mutableStateOf(false) }
    var hasCrossedPanelThreshold by remember { mutableStateOf(false) }

    LaunchedEffect(clampedWidgetFraction, hasWidgets) {
        if (!hasWidgets) {
            hasCrossedPanelThreshold = false
            showPopulatedAddPanelPill = false
        } else if (clampedWidgetFraction >= 0.5f && !hasCrossedPanelThreshold) {
            hasCrossedPanelThreshold = true
            showPopulatedAddPanelPill = true
        } else if (clampedWidgetFraction < 0.2f && hasCrossedPanelThreshold) {
            hasCrossedPanelThreshold = false
            showPopulatedAddPanelPill = false
        }
    }

    LaunchedEffect(isOnPanelPage, panelEntryTick, hasWidgets) {
        if (isOnPanelPage && hasWidgets) {
            hasCrossedPanelThreshold = true
            showPopulatedAddPanelPill = true
            delay(PopulatedAddPanelHoldMs)
            showPopulatedAddPanelPill = false
        } else if (!isOnPanelPage && clampedWidgetFraction < 0.2f) {
            hasCrossedPanelThreshold = false
            showPopulatedAddPanelPill = false
        }
    }

    val widgetPillFactor by animateFloatAsState(
        targetValue = if (!hasWidgets || showPopulatedAddPanelPill) 1f else 0f,
        animationSpec = tween(
            durationMillis = MorphWidgetPillDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarWidgetPillFactor"
    )

    val shadowElevation by animateDpAsState(
        targetValue = if (isLightTheme) 8.dp else 6.dp,
        animationSpec = tween(
            durationMillis = MorphElevationDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarElevation"
    )

    var searchHoldProgress by remember { mutableFloatStateOf(0f) }
    var isSearchCirclePressed by remember { mutableStateOf(false) }

    val colorAnimDurationMs = if (searchHoldProgress > 0f && !isUninstallSearch) {
        MorphHoldTrackDurationMs
    } else {
        MorphUninstallTintDurationMs
    }

    val surfaceColor by animateColorAsState(
        targetValue = when {
            isUninstallSearch -> UninstallBarSurfaceColor
            searchHoldProgress > 0f -> lerpColor(
                MorphBarSurfaceColor,
                UninstallBarSurfaceColor,
                searchHoldProgress
            )
            else -> MorphBarSurfaceColor
        },
        animationSpec = tween(
            durationMillis = colorAnimDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarSurfaceColor"
    )

    val inkColor by animateColorAsState(
        targetValue = when {
            isUninstallSearch -> UninstallBarInkColor
            searchHoldProgress > 0f -> lerpColor(
                MorphBarInkColor,
                UninstallBarInkColor,
                searchHoldProgress
            )
            else -> MorphBarInkColor
        },
        animationSpec = tween(
            durationMillis = colorAnimDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarInkColor"
    )

    val placeholderColor by animateColorAsState(
        targetValue = if (isUninstallSearch) {
            UninstallBarPlaceholderColor
        } else {
            MorphBarPlaceholderColor
        },
        animationSpec = tween(
            durationMillis = MorphUninstallTintDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarPlaceholderColor"
    )

    val baseBorderColor = if (isLightTheme) MorphBarLightBorderColor else Color.Transparent
    val borderColor by animateColorAsState(
        targetValue = when {
            isUninstallSearch -> UninstallBarBorderColor
            searchHoldProgress > 0f -> lerpColor(
                baseBorderColor,
                UninstallBarBorderColor,
                searchHoldProgress
            )
            else -> baseBorderColor
        },
        animationSpec = tween(
            durationMillis = colorAnimDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarBorderColor"
    )
    val borderStroke = if (borderColor.alpha > 0.005f) {
        BorderStroke(1.dp, borderColor)
    } else {
        null
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isClickablePressed by interactionSource.collectIsPressedAsState()
    val latestHaptics by rememberUpdatedState(haptics)
    val latestCachedImeHeightPx by rememberUpdatedState(cachedImeHeightPx)
    val latestOnSearchIconClick by rememberUpdatedState(onSearchIconClick)
    val latestOnSearchLongPress by rememberUpdatedState(onSearchLongPress)
    val latestOnAddWidgetClick by rememberUpdatedState(onAddWidgetClick)
    val latestOnPressStateChanged by rememberUpdatedState(onPressStateChanged)
    val latestOnSearchRiseFinished by rememberUpdatedState(onSearchRiseFinished)
    val latestOnImeHeightMeasuredPx by rememberUpdatedState(onImeHeightMeasuredPx)

    LaunchedEffect(isClickablePressed, isSearchCirclePressed, isSearchActive) {
        latestOnPressStateChanged((isClickablePressed || isSearchCirclePressed) && !isSearchActive)
    }

    DisposableEffect(Unit) {
        onDispose {
            latestHaptics.cancelHold()
            latestOnPressStateChanged(false)
        }
    }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Strict keyboard gating: only request focus & open IME once the single calm rise has finished.
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            snapshotFlow { searchProgressState.value }.first { it >= 0.99f }
            latestOnSearchRiseFinished()
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    // No pointer/clickable modifiers on outer BoxWithConstraints so touches outside the Surface pass through cleanly.
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomStart
    ) {
        val density = LocalDensity.current
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val horizontalMarginPx = with(density) { MorphBarHorizontalMargin.toPx() }
        val bottomMarginPx = with(density) { MorphBarBottomMargin.toPx() }
        val circleWidthPx = with(density) { MorphBarCircleWidth.toPx() }

        // Single pixel-accurate bottom-inset coordinate space (zero .imePadding() or .navigationBarsPadding()).
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val liveImeBottomPx = WindowInsets.ime.getBottom(density)
        val maxImeHeightPx = (maxHeightPx * 0.62f).coerceAtLeast(navBarBottomPx)
        val fallbackImePx = with(density) {
            cachedImeHeightDp.coerceIn(ImeMinCachedDp, ImeMaxCachedDp).dp.toPx()
        }
        val predictedImePx = (if (cachedImeHeightPx > 0) cachedImeHeightPx.toFloat() else fallbackImePx)
            .coerceIn(navBarBottomPx, maxImeHeightPx)

        val imeOpenThresholdPx = navBarBottomPx + with(density) { 80.dp.toPx() }
        val isImeOpenNow = liveImeBottomPx > imeOpenThresholdPx

        val restingBottomPx = navBarBottomPx + bottomMarginPx
        val clampedSearchProgress = searchProgress.coerceIn(0f, 1f)
        val isClosedAtRest = !isSearchActive && clampedSearchProgress <= 0.001f

        val latestNavBarBottomPx by rememberUpdatedState(navBarBottomPx)
        val latestMaxImeHeightPx by rememberUpdatedState(maxImeHeightPx)
        val latestPredictedImePx by rememberUpdatedState(predictedImePx)
        val latestIsImeOpenNow by rememberUpdatedState(isImeOpenNow)

        var hasRealImeShownDuringSession by remember { mutableStateOf(false) }
        var activeTargetImePx by remember { mutableFloatStateOf(predictedImePx) }
        var closingAnchorImePx by remember { mutableFloatStateOf(predictedImePx) }
        val reconciledImeAnim = remember { Animatable(predictedImePx) }

        // Keep anchor snapped to predictedImePx while closed at rest so Search opens in one smooth trajectory.
        LaunchedEffect(isClosedAtRest, predictedImePx) {
            if (isClosedAtRest) {
                activeTargetImePx = predictedImePx
                closingAnchorImePx = predictedImePx
                reconciledImeAnim.snapTo(predictedImePx)
            }
        }

        // Start each Search session at predictedImePx; freeze closingAnchorImePx while closing so descent never nudges upward.
        LaunchedEffect(isSearchActive) {
            if (isSearchActive) {
                hasRealImeShownDuringSession = latestIsImeOpenNow
                activeTargetImePx = latestPredictedImePx
                if (searchProgressState.value <= 0.001f) {
                    reconciledImeAnim.snapTo(latestPredictedImePx)
                }
            } else {
                hasRealImeShownDuringSession = false
                closingAnchorImePx = reconciledImeAnim.value
                reconciledImeAnim.snapTo(closingAnchorImePx)
            }
        }

        // Settle smoothly down to navBarBottomPx if the user explicitly dismisses the keyboard while Search stays open.
        LaunchedEffect(isSearchActive, isImeOpenNow) {
            if (isSearchActive) {
                if (isImeOpenNow) {
                    hasRealImeShownDuringSession = true
                } else if (hasRealImeShownDuringSession) {
                    activeTargetImePx = latestNavBarBottomPx
                }
            }
        }

        // Wait until liveImeBottomPx stays unchanged across the settle debounce so the IME animation has finished
        // before persisting exact pixels and checking the 2px deadband.
        LaunchedEffect(isSearchActive, isImeOpenNow, liveImeBottomPx) {
            if (isSearchActive && isImeOpenNow && liveImeBottomPx > 0) {
                delay(ImeSettleDebounceMs)
                if (liveImeBottomPx != latestCachedImeHeightPx) {
                    latestOnImeHeightMeasuredPx(liveImeBottomPx)
                }
                val clampedLivePx = liveImeBottomPx.toFloat()
                    .coerceIn(latestNavBarBottomPx, latestMaxImeHeightPx)
                if (abs(clampedLivePx - activeTargetImePx) > ImeDeadbandPx) {
                    activeTargetImePx = clampedLivePx
                }
            }
        }

        LaunchedEffect(isSearchActive, activeTargetImePx) {
            if (isSearchActive && abs(reconciledImeAnim.value - activeTargetImePx) > 0.5f) {
                reconciledImeAnim.animateTo(
                    targetValue = activeTargetImePx,
                    animationSpec = tween(
                        durationMillis = ImeReconcileDurationMs,
                        easing = FastOutSlowInEasing
                    )
                )
            }
        }

        val searchTargetBottomPx = maxOf(reconciledImeAnim.value, navBarBottomPx) + bottomMarginPx
        val currentBottomPx = lerpFloat(restingBottomPx, searchTargetBottomPx, clampedSearchProgress)

        val availableWidth = (maxWidth - MorphBarHorizontalMargin * 2)
            .coerceAtLeast(MorphBarCircleWidth)
        val minSearchWidth = 240.dp.coerceAtMost(availableWidth)
        val maxSearchWidth = 360.dp.coerceIn(minSearchWidth, availableWidth)
        val expandedSearchWidth = (maxWidth * 0.78f).coerceIn(minSearchWidth, maxSearchWidth)

        // Direct continuous lerp from widgetPageFraction combined with calm widgetPillFactor
        val effectiveAddLabelExpansion = (clampedWidgetFraction * widgetPillFactor).coerceIn(0f, 1f)
        val pagerMorphedWidth = lerp(
            start = MorphBarCircleWidth,
            stop = MorphBarAddPanelPillWidth,
            fraction = effectiveAddLabelExpansion
        )
        val currentWidth = lerp(
            start = pagerMorphedWidth,
            stop = expandedSearchWidth,
            fraction = clampedSearchProgress
        ).coerceIn(MorphBarCircleWidth, availableWidth)

        val currentHeight = lerp(
            start = MorphBarActionHeight,
            stop = MorphBarSearchInputHeight,
            fraction = clampedSearchProgress
        )
        val currentCornerRadius = currentHeight / 2f
        val barShape = RoundedCornerShape(currentCornerRadius)

        // Dynamic horizontal anchor: follows NavBarDriftController on Main, smoothly centers on Panel page or Search input
        val defaultSearchCenterXPx = horizontalMarginPx + circleWidthPx / 2f
        val minSearchCenterXPx = defaultSearchCenterXPx.coerceAtMost(containerWidthPx / 2f)
        val maxSearchCenterXPx = (containerWidthPx - horizontalMarginPx - circleWidthPx / 2f)
            .coerceAtLeast(minSearchCenterXPx)
        val clampedSearchCenterXPx = (searchCenterXPx ?: defaultSearchCenterXPx)
            .coerceIn(minSearchCenterXPx, maxSearchCenterXPx)

        val pagerCenterXPx = lerpFloat(
            start = clampedSearchCenterXPx,
            stop = containerWidthPx / 2f,
            fraction = clampedWidgetFraction
        )
        val targetCenterXPx = lerpFloat(
            start = pagerCenterXPx,
            stop = containerWidthPx / 2f,
            fraction = clampedSearchProgress
        )

        val currentWidthPx = with(density) { currentWidth.toPx() }
        val maxLeftPx = (containerWidthPx - currentWidthPx).coerceAtLeast(0f)
        val edgeInsetPx = with(density) { 10.dp.toPx() }.coerceAtMost(maxLeftPx / 2f)
        val xOffsetPx = (targetCenterXPx - currentWidthPx / 2f)
            .coerceIn(edgeInsetPx, (maxLeftPx - edgeInsetPx).coerceAtLeast(edgeInsetPx))

        val isWidgetActionTarget = clampedWidgetFraction >= 0.5f ||
            (!isSearchActive && clampedWidgetFraction > 0.45f &&
                (mode == MorphBarMode.ADD_WIDGET_PILL || mode == MorphBarMode.ADD_WIDGET_CIRCLE))

        LaunchedEffect(isSearchActive, isWidgetActionTarget) {
            if (isSearchActive || isWidgetActionTarget) {
                if (searchHoldProgress > 0f || isSearchCirclePressed) {
                    searchHoldProgress = 0f
                    isSearchCirclePressed = false
                    latestHaptics.cancelHold()
                }
            }
        }

        val holdScale by animateFloatAsState(
            targetValue = if (!isSearchActive && !isWidgetActionTarget && searchHoldProgress > 0f) {
                1f + 0.08f * searchHoldProgress
            } else {
                1f
            },
            animationSpec = tween(
                durationMillis = if (searchHoldProgress > 0f) MorphHoldTrackDurationMs else 220,
                easing = FastOutSlowInEasing
            ),
            label = "morphBarHoldScale"
        )

        val surfaceModifier = Modifier
            .offset {
                IntOffset(
                    x = xOffsetPx.roundToInt(),
                    y = -currentBottomPx.roundToInt()
                )
            }
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
            }
            .width(currentWidth)
            .height(currentHeight)

        Surface(
            modifier = surfaceModifier,
            shape = barShape,
            color = surfaceColor,
            contentColor = inkColor,
            border = borderStroke,
            shadowElevation = shadowElevation
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(barShape),
                contentAlignment = Alignment.Center
            ) {
                val actionContentAlpha = (1f - clampedSearchProgress * 2.4f).coerceIn(0f, 1f)
                if (!isSearchActive || actionContentAlpha > 0.01f) {
                    val searchIconAlpha = ((1f - clampedWidgetFraction * 2f).coerceIn(0f, 1f)) *
                        actionContentAlpha
                    val addIconAlpha = (((clampedWidgetFraction - 0.2f) / 0.8f).coerceIn(0f, 1f)) *
                        actionContentAlpha
                    val addLabelWidthProgress = (
                        (currentWidth.value - MorphBarAddLabelRevealWidth.value) /
                            (MorphBarAddPanelPillWidth.value - MorphBarAddLabelRevealWidth.value)
                                .coerceAtLeast(1f)
                        ).coerceIn(0f, 1f)
                    val addLabelAlpha = addLabelWidthProgress *
                        ((effectiveAddLabelExpansion - 0.35f) / 0.65f).coerceIn(0f, 1f) *
                        actionContentAlpha

                    val actionModifier = when {
                        isSearchActive -> Modifier.fillMaxSize()
                        isWidgetActionTarget -> Modifier
                            .fillMaxSize()
                            .semantics {
                                contentDescription = "Add Panel"
                                role = Role.Button
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current
                            ) {
                                latestOnAddWidgetClick()
                            }
                        else -> Modifier
                            .fillMaxSize()
                            .semantics {
                                contentDescription = "Search apps"
                                role = Role.Button
                                onClick {
                                    latestHaptics.tapShort()
                                    latestOnSearchIconClick()
                                    true
                                }
                                onLongClick {
                                    latestHaptics.onHoldComplete()
                                    latestOnSearchLongPress()
                                    true
                                }
                            }
                            .indication(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current
                            )
                            .pointerInput(isSearchActive, isWidgetActionTarget) {
                                val maxDragPx = viewConfiguration.touchSlop * 2f
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val press = PressInteraction.Press(down.position)
                                    interactionSource.tryEmit(press)
                                    isSearchCirclePressed = true
                                    latestOnPressStateChanged(true)
                                    searchHoldProgress = 0f

                                    var completed = false
                                    var releasedOrCancelled = false
                                    var cancelledByDrag = false
                                    var releasedNormally = false

                                    val rampJob = scope.launch {
                                        delay(SearchHoldTapGraceMs)
                                        if (releasedOrCancelled) return@launch
                                        val startNanos = withFrameNanos { it }
                                        val durationNanos = SearchHoldRampDurationMs * 1_000_000L
                                        while (isActive && !releasedOrCancelled) {
                                            val progress = withFrameNanos { frameNanos ->
                                                ((frameNanos - startNanos).toFloat() / durationNanos.toFloat())
                                                    .coerceIn(0f, 1f)
                                            }
                                            if (releasedOrCancelled) break
                                            searchHoldProgress = progress
                                            if (progress >= 1f) {
                                                completed = true
                                                latestHaptics.onHoldComplete()
                                                isSearchCirclePressed = false
                                                latestOnPressStateChanged(false)
                                                searchHoldProgress = 0f
                                                latestOnSearchLongPress()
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
                                            if (activeChange == null) {
                                                break
                                            }
                                            if (!activeChange.pressed) {
                                                if (!activeChange.isConsumed && !cancelledByDrag) {
                                                    activeChange.consume()
                                                    releasedNormally = true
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
                                            isSearchCirclePressed = false
                                            latestOnPressStateChanged(false)
                                            searchHoldProgress = 0f
                                            latestHaptics.cancelHold()
                                            if (releasedNormally && !cancelledByDrag) {
                                                interactionSource.tryEmit(PressInteraction.Release(press))
                                                latestHaptics.tapShort()
                                                latestOnSearchIconClick()
                                            } else {
                                                interactionSource.tryEmit(PressInteraction.Cancel(press))
                                            }
                                        } else {
                                            interactionSource.tryEmit(PressInteraction.Release(press))
                                        }
                                    }
                                }
                            }
                    }

                    Box(
                        modifier = actionModifier,
                        contentAlignment = Alignment.Center
                    ) {
                        if (searchIconAlpha > 0.01f) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = inkColor,
                                modifier = Modifier
                                    .size(30.dp)
                                    .graphicsLayer {
                                        alpha = searchIconAlpha
                                        val s = lerpFloat(1f, 0.68f, clampedWidgetFraction)
                                        scaleX = s
                                        scaleY = s
                                        rotationZ = lerpFloat(0f, -35f, clampedWidgetFraction)
                                    }
                            )
                        }

                        if (addIconAlpha > 0.01f) {
                            val addIconTranslateXPx = with(density) {
                                lerp(0.dp, (-44).dp, effectiveAddLabelExpansion).toPx()
                            }
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = inkColor,
                                modifier = Modifier
                                    .size(30.dp)
                                    .graphicsLayer {
                                        alpha = addIconAlpha
                                        translationX = addIconTranslateXPx
                                        val sizeScale = lerpFloat(1f, 24f / 30f, effectiveAddLabelExpansion)
                                        val entryScale = lerpFloat(0.68f, 1f, clampedWidgetFraction)
                                        val combinedScale = sizeScale * entryScale
                                        scaleX = combinedScale
                                        scaleY = combinedScale
                                        rotationZ = lerpFloat(-45f, 0f, clampedWidgetFraction)
                                    }
                            )
                        }

                        if (addLabelAlpha > 0.01f) {
                            val addLabelTranslateXPx = with(density) {
                                lerp(10.dp, 16.dp, addLabelWidthProgress).toPx()
                            }
                            Text(
                                text = "Add Panel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = inkColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                                    .graphicsLayer {
                                        alpha = addLabelAlpha
                                        translationX = addLabelTranslateXPx
                                    }
                            )
                        }
                    }
                }

                if (isSearchActive) {
                    val searchWidthProgress = (
                        (currentWidth.value - MorphBarSearchContentRevealWidth.value) /
                            (expandedSearchWidth.value - MorphBarSearchContentRevealWidth.value)
                                .coerceAtLeast(1f)
                        ).coerceIn(0f, 1f)
                    val searchContentAlpha = searchWidthProgress *
                        ((clampedSearchProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 18.dp, end = 8.dp)
                            .graphicsLayer { alpha = searchContentAlpha },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = inkColor,
                            modifier = Modifier.size(22.dp)
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (searchMode == SearchMode.UNINSTALL) {
                                        "Uninstall app..."
                                    } else {
                                        "Search apps..."
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = placeholderColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip
                                )
                            }

                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = inkColor
                                ),
                                cursorBrush = SolidColor(inkColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { keyboardController?.hide() }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }

                        IconButton(
                            onClick = onClearOrCloseSearch,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (searchQuery.isNotEmpty()) {
                                    "Clear search"
                                } else {
                                    "Close search"
                                },
                                tint = inkColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
    return start + (stop - start) * fraction
}
