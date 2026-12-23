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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.haptics.HapticFeedbackController
import com.madebykozo.driftlauncher.model.MorphBarMode
import com.madebykozo.driftlauncher.model.SearchMode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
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

private class ImeSessionHolder {
    var hasRealImeShownDuringSession: Boolean = false
    var activeTargetImePx: Float = 0f
    var closingAnchorImePx: Float = 0f
}

@Composable
fun MorphingActionBar(
    mode: MorphBarMode,
    widgetPageFractionProvider: () -> Float,
    searchCenterXPxProvider: () -> Float?,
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

    val latestWidgetPageFractionProvider by rememberUpdatedState(widgetPageFractionProvider)
    val latestSearchCenterXPxProvider by rememberUpdatedState(searchCenterXPxProvider)

    val searchProgressState = animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isSearchActive) MorphSearchOpenDurationMs else MorphSearchCloseDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "morphBarSearchProgress"
    )

    // On a populated Panel page, show the full "Add Panel" pill briefly on entry before shrinking to "+".
    var showPopulatedAddPanelPill by remember { mutableStateOf(false) }
    var hasCrossedPanelThreshold by remember { mutableStateOf(false) }

    LaunchedEffect(hasWidgets) {
        if (!hasWidgets) {
            hasCrossedPanelThreshold = false
            showPopulatedAddPanelPill = false
            return@LaunchedEffect
        }
        snapshotFlow { latestWidgetPageFractionProvider().coerceIn(0f, 1f) }
            .collect { fraction ->
                if (fraction >= 0.5f && !hasCrossedPanelThreshold) {
                    hasCrossedPanelThreshold = true
                    showPopulatedAddPanelPill = true
                } else if (fraction < 0.2f && hasCrossedPanelThreshold) {
                    hasCrossedPanelThreshold = false
                    showPopulatedAddPanelPill = false
                }
            }
    }

    LaunchedEffect(isOnPanelPage, panelEntryTick, hasWidgets) {
        if (isOnPanelPage && hasWidgets) {
            hasCrossedPanelThreshold = true
            showPopulatedAddPanelPill = true
            delay(PopulatedAddPanelHoldMs)
            showPopulatedAddPanelPill = false
        } else if (!isOnPanelPage && latestWidgetPageFractionProvider().coerceIn(0f, 1f) < 0.2f) {
            hasCrossedPanelThreshold = false
            showPopulatedAddPanelPill = false
        }
    }

    val widgetPillFactorState = animateFloatAsState(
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

    val isWidgetActionTarget by remember(isSearchActive, mode) {
        derivedStateOf {
            val fraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
            fraction >= 0.5f ||
                (!isSearchActive && fraction > 0.45f &&
                    (mode == MorphBarMode.ADD_WIDGET_PILL || mode == MorphBarMode.ADD_WIDGET_CIRCLE))
        }
    }

    LaunchedEffect(isSearchActive, isWidgetActionTarget) {
        if (isSearchActive || isWidgetActionTarget) {
            if (searchHoldProgress > 0f || isSearchCirclePressed) {
                searchHoldProgress = 0f
                isSearchCirclePressed = false
                latestHaptics.cancelHold()
            }
        }
    }

    val holdScaleState = animateFloatAsState(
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

    val isClosedAtRest by remember(isSearchActive) {
        derivedStateOf { !isSearchActive && searchProgressState.value <= 0.001f }
    }

    val showActionContent by remember(isSearchActive) {
        derivedStateOf {
            if (!isSearchActive) {
                true
            } else {
                val clamped = searchProgressState.value.coerceIn(0f, 1f)
                (1f - clamped * 2.4f).coerceIn(0f, 1f) > 0.01f
            }
        }
    }

    // Capture WindowInsets holders once; never read live inset pixels during composition.
    val imeInsets = WindowInsets.ime
    val navBarInsets = WindowInsets.navigationBars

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
        val addPanelPillWidthPx = with(density) { MorphBarAddPanelPillWidth.toPx() }
        val actionHeightPx = with(density) { MorphBarActionHeight.toPx() }
        val searchInputHeightPx = with(density) { MorphBarSearchInputHeight.toPx() }
        val edgeInsetBasePx = with(density) { 10.dp.toPx() }
        val imeThresholdOffsetPx = with(density) { 80.dp.toPx() }
        val addLabelRevealWidthPx = with(density) { MorphBarAddLabelRevealWidth.toPx() }
        val addLabelSpanPx = (addPanelPillWidthPx - addLabelRevealWidthPx).coerceAtLeast(1f)
        val addIconMaxTranslateXPx = with(density) { (-44).dp.toPx() }
        val addLabelStartTranslateXPx = with(density) { 10.dp.toPx() }
        val addLabelEndTranslateXPx = with(density) { 16.dp.toPx() }

        val availableWidth = (maxWidth - MorphBarHorizontalMargin * 2)
            .coerceAtLeast(MorphBarCircleWidth)
        val availableWidthPx = with(density) { availableWidth.toPx() }
        val minSearchWidth = 240.dp.coerceAtMost(availableWidth)
        val maxSearchWidth = 360.dp.coerceIn(minSearchWidth, availableWidth)
        val expandedSearchWidth = (maxWidth * 0.78f).coerceIn(minSearchWidth, maxSearchWidth)
        val expandedSearchWidthPx = with(density) { expandedSearchWidth.toPx() }
        val searchContentRevealWidthPx = with(density) { MorphBarSearchContentRevealWidth.toPx() }
        val searchContentSpanPx = (expandedSearchWidthPx - searchContentRevealWidthPx).coerceAtLeast(1f)

        val defaultSearchCenterXPx = horizontalMarginPx + circleWidthPx / 2f
        val minSearchCenterXPx = defaultSearchCenterXPx.coerceAtMost(containerWidthPx / 2f)
        val maxSearchCenterXPx = (containerWidthPx - horizontalMarginPx - circleWidthPx / 2f)
            .coerceAtLeast(minSearchCenterXPx)

        val fallbackImePx = with(density) {
            cachedImeHeightDp.coerceIn(ImeMinCachedDp, ImeMaxCachedDp).dp.toPx()
        }
        val latestMaxHeightPx by rememberUpdatedState(maxHeightPx)
        val latestFallbackImePx by rememberUpdatedState(fallbackImePx)

        fun computeMaxImeHeightPx(navBottomPx: Float): Float {
            return (latestMaxHeightPx * 0.62f).coerceAtLeast(navBottomPx)
        }

        fun computePredictedImePx(navBottomPx: Float): Float {
            val maxIme = computeMaxImeHeightPx(navBottomPx)
            val raw = if (latestCachedImeHeightPx > 0) {
                latestCachedImeHeightPx.toFloat()
            } else {
                latestFallbackImePx
            }
            return raw.coerceIn(navBottomPx, maxIme)
        }

        val imeSession = remember { ImeSessionHolder() }
        val reconciledImeAnim = remember {
            Animatable(
                if (cachedImeHeightPx > 0) cachedImeHeightPx.toFloat() else fallbackImePx
            )
        }

        // Keep anchor snapped to predictedImePx while closed at rest so Search opens in one smooth trajectory.
        LaunchedEffect(isClosedAtRest, cachedImeHeightPx, cachedImeHeightDp, maxHeightPx, density) {
            if (isClosedAtRest) {
                snapshotFlow { navBarInsets.getBottom(density).toFloat() }
                    .collect { navBottomPx ->
                        val predicted = computePredictedImePx(navBottomPx)
                        imeSession.activeTargetImePx = predicted
                        imeSession.closingAnchorImePx = predicted
                        reconciledImeAnim.snapTo(predicted)
                    }
            }
        }

        // Single pixel-accurate bottom-inset coordinate space (zero .imePadding() or .navigationBarsPadding()).
        // Observe WindowInsets.ime strictly inside LaunchedEffect via snapshotFlow so keyboard animation
        // frames never recompose MorphingActionBar.
        LaunchedEffect(isSearchActive, density) {
            if (isSearchActive) {
                val initialNavPx = navBarInsets.getBottom(density).toFloat()
                val initialLiveImePx = imeInsets.getBottom(density)
                val initialPredicted = computePredictedImePx(initialNavPx)
                imeSession.hasRealImeShownDuringSession =
                    initialLiveImePx > initialNavPx + imeThresholdOffsetPx
                imeSession.activeTargetImePx = initialPredicted

                var reconcileJob: Job? = null
                var settleJob: Job? = null

                fun animateReconcileTo(targetPx: Float) {
                    if (abs(reconciledImeAnim.value - targetPx) <= 0.5f) return
                    reconcileJob?.cancel()
                    reconcileJob = launch {
                        reconciledImeAnim.animateTo(
                            targetValue = targetPx,
                            animationSpec = tween(
                                durationMillis = ImeReconcileDurationMs,
                                easing = FastOutSlowInEasing
                            )
                        )
                    }
                }

                if (searchProgressState.value <= 0.001f) {
                    reconciledImeAnim.snapTo(initialPredicted)
                } else {
                    animateReconcileTo(initialPredicted)
                }

                snapshotFlow {
                    navBarInsets.getBottom(density).toFloat() to imeInsets.getBottom(density)
                }.collect { (navPx, liveImeBottomPx) ->
                    val isImeOpenNow = liveImeBottomPx > navPx + imeThresholdOffsetPx
                    if (isImeOpenNow) {
                        imeSession.hasRealImeShownDuringSession = true
                        // Wait until liveImeBottomPx stays unchanged across the 180ms settle debounce
                        // before persisting exact pixels and checking the 2px deadband.
                        settleJob?.cancel()
                        if (liveImeBottomPx > 0) {
                            settleJob = launch {
                                delay(ImeSettleDebounceMs)
                                if (liveImeBottomPx != latestCachedImeHeightPx) {
                                    latestOnImeHeightMeasuredPx(liveImeBottomPx)
                                }
                                val maxImePx = computeMaxImeHeightPx(navPx)
                                val clampedLivePx = liveImeBottomPx.toFloat()
                                    .coerceIn(navPx, maxImePx)
                                if (abs(clampedLivePx - imeSession.activeTargetImePx) > ImeDeadbandPx) {
                                    imeSession.activeTargetImePx = clampedLivePx
                                    animateReconcileTo(clampedLivePx)
                                }
                            }
                        }
                    } else {
                        settleJob?.cancel()
                        settleJob = null
                        // Settle smoothly down to navBarBottomPx if user dismisses keyboard while Search stays open.
                        if (imeSession.hasRealImeShownDuringSession) {
                            if (abs(navPx - imeSession.activeTargetImePx) > 0.5f) {
                                imeSession.activeTargetImePx = navPx
                                animateReconcileTo(navPx)
                            }
                        }
                    }
                }
            } else {
                // Freeze closingAnchorImePx while closing so descent never nudges upward.
                imeSession.hasRealImeShownDuringSession = false
                imeSession.closingAnchorImePx = reconciledImeAnim.value
                reconciledImeAnim.snapTo(imeSession.closingAnchorImePx)
            }
        }

        fun computeCurrentWidthPx(): Float {
            val widgetFraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
            val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
            val pillFactor = widgetPillFactorState.value.coerceIn(0f, 1f)
            val effectiveAddExpansion = (widgetFraction * pillFactor).coerceIn(0f, 1f)
            val pagerMorphedWidthPx = lerpFloat(
                start = circleWidthPx,
                stop = addPanelPillWidthPx,
                fraction = effectiveAddExpansion
            )
            return lerpFloat(
                start = pagerMorphedWidthPx,
                stop = expandedSearchWidthPx,
                fraction = searchProgress
            ).coerceIn(circleWidthPx, availableWidthPx)
        }

        fun computeCurrentHeightPx(): Float {
            val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
            return lerpFloat(actionHeightPx, searchInputHeightPx, searchProgress)
        }

        val surfaceModifier = Modifier
            .offset {
                val widgetFraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
                val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
                val currentWidthPx = computeCurrentWidthPx()

                // Dynamic horizontal anchor: follows NavBarDriftController on Main, smoothly centers on Panel or Search.
                val clampedSearchCenterXPx = (latestSearchCenterXPxProvider() ?: defaultSearchCenterXPx)
                    .coerceIn(minSearchCenterXPx, maxSearchCenterXPx)
                val pagerCenterXPx = lerpFloat(
                    start = clampedSearchCenterXPx,
                    stop = containerWidthPx / 2f,
                    fraction = widgetFraction
                )
                val targetCenterXPx = lerpFloat(
                    start = pagerCenterXPx,
                    stop = containerWidthPx / 2f,
                    fraction = searchProgress
                )
                val maxLeftPx = (containerWidthPx - currentWidthPx).coerceAtLeast(0f)
                val edgeInsetPx = edgeInsetBasePx.coerceAtMost(maxLeftPx / 2f)
                val xOffsetPx = (targetCenterXPx - currentWidthPx / 2f)
                    .coerceIn(edgeInsetPx, (maxLeftPx - edgeInsetPx).coerceAtLeast(edgeInsetPx))

                val navBarBottomPx = navBarInsets.getBottom(density).toFloat()
                val restingBottomPx = navBarBottomPx + bottomMarginPx
                val searchTargetBottomPx = maxOf(reconciledImeAnim.value, navBarBottomPx) + bottomMarginPx
                val currentBottomPx = lerpFloat(restingBottomPx, searchTargetBottomPx, searchProgress)

                IntOffset(
                    x = xOffsetPx.roundToInt(),
                    y = -currentBottomPx.roundToInt()
                )
            }
            .graphicsLayer {
                val scale = holdScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .layout { measurable, _ ->
                val widthPx = computeCurrentWidthPx().roundToInt().coerceAtLeast(0)
                val heightPx = computeCurrentHeightPx().roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                layout(widthPx, heightPx) {
                    placeable.placeRelative(0, 0)
                }
            }

        Surface(
            modifier = surfaceModifier,
            shape = CircleShape,
            color = surfaceColor,
            contentColor = inkColor,
            border = borderStroke,
            shadowElevation = shadowElevation
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (showActionContent) {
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
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = inkColor,
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    val widgetFraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
                                    val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
                                    val actionContentAlpha = (1f - searchProgress * 2.4f).coerceIn(0f, 1f)
                                    alpha = ((1f - widgetFraction * 2f).coerceIn(0f, 1f)) *
                                        actionContentAlpha
                                    val s = lerpFloat(1f, 0.68f, widgetFraction)
                                    scaleX = s
                                    scaleY = s
                                    rotationZ = lerpFloat(0f, -35f, widgetFraction)
                                }
                        )

                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = inkColor,
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    val widgetFraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
                                    val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
                                    val pillFactor = widgetPillFactorState.value.coerceIn(0f, 1f)
                                    val effectiveAddLabelExpansion = (widgetFraction * pillFactor).coerceIn(0f, 1f)
                                    val actionContentAlpha = (1f - searchProgress * 2.4f).coerceIn(0f, 1f)
                                    alpha = (((widgetFraction - 0.2f) / 0.8f).coerceIn(0f, 1f)) *
                                        actionContentAlpha
                                    translationX = lerpFloat(
                                        start = 0f,
                                        stop = addIconMaxTranslateXPx,
                                        fraction = effectiveAddLabelExpansion
                                    )
                                    val sizeScale = lerpFloat(1f, 24f / 30f, effectiveAddLabelExpansion)
                                    val entryScale = lerpFloat(0.68f, 1f, widgetFraction)
                                    val combinedScale = sizeScale * entryScale
                                    scaleX = combinedScale
                                    scaleY = combinedScale
                                    rotationZ = lerpFloat(-45f, 0f, widgetFraction)
                                }
                        )

                        Text(
                            text = "Add Panel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .clearAndSetSemantics {}
                                .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                                .graphicsLayer {
                                    val widgetFraction = latestWidgetPageFractionProvider().coerceIn(0f, 1f)
                                    val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
                                    val pillFactor = widgetPillFactorState.value.coerceIn(0f, 1f)
                                    val effectiveAddLabelExpansion = (widgetFraction * pillFactor).coerceIn(0f, 1f)
                                    val actionContentAlpha = (1f - searchProgress * 2.4f).coerceIn(0f, 1f)
                                    val currentWidthPx = computeCurrentWidthPx()
                                    val addLabelWidthProgress = (
                                        (currentWidthPx - addLabelRevealWidthPx) / addLabelSpanPx
                                        ).coerceIn(0f, 1f)
                                    alpha = addLabelWidthProgress *
                                        ((effectiveAddLabelExpansion - 0.35f) / 0.65f).coerceIn(0f, 1f) *
                                        actionContentAlpha
                                    translationX = lerpFloat(
                                        start = addLabelStartTranslateXPx,
                                        stop = addLabelEndTranslateXPx,
                                        fraction = addLabelWidthProgress
                                    )
                                }
                        )
                    }
                }

                if (isSearchActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 18.dp, end = 8.dp)
                            .graphicsLayer {
                                val searchProgress = searchProgressState.value.coerceIn(0f, 1f)
                                val currentWidthPx = computeCurrentWidthPx()
                                val searchWidthProgress = (
                                    (currentWidthPx - searchContentRevealWidthPx) / searchContentSpanPx
                                    ).coerceIn(0f, 1f)
                                alpha = searchWidthProgress *
                                    ((searchProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)
                            },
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
