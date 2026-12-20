package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.madebykozo.driftlauncher.model.MorphBarMode
import kotlin.math.roundToInt

private val MorphBarSurfaceColor = Color(0xFFFFFFFF)
private val MorphBarInkColor = Color(0xFF1C1B1F)
private val MorphBarPlaceholderColor = Color(0x991C1B1F)
private val MorphBarLightBorderColor = Color(0x1F1C1B1F)

private val MorphBarActionHeight = 70.dp
private val MorphBarSearchInputHeight = 64.dp
private val MorphBarCircleWidth = 70.dp
private val MorphBarAddWidgetPillWidth = 196.dp
private val MorphBarHorizontalMargin = 16.dp
private val MorphBarBottomMargin = 16.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingActionBar(
    mode: MorphBarMode,
    widgetPageFraction: Float,
    searchCenterXPx: Float?,
    hasWidgets: Boolean,
    isSearchOpen: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchIconClick: () -> Unit,
    onAddWidgetClick: () -> Unit,
    onClearOrCloseSearch: () -> Unit,
    onPressStateChanged: (Boolean) -> Unit,
    isLightTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val isSearchActive = isSearchOpen || mode == MorphBarMode.SEARCH_INPUT
    val clampedWidgetFraction = widgetPageFraction.coerceIn(0f, 1f)

    val spatialFloatSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsDpSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Dp>()

    val searchProgress by animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = spatialFloatSpec,
        label = "morphBarSearchProgress"
    )

    val widgetPillFactor by animateFloatAsState(
        targetValue = if (hasWidgets) 0f else 1f,
        animationSpec = spatialFloatSpec,
        label = "morphBarWidgetPillFactor"
    )

    val shadowElevation by animateDpAsState(
        targetValue = if (isLightTheme) 8.dp else 6.dp,
        animationSpec = effectsDpSpec,
        label = "morphBarElevation"
    )

    val borderStroke = remember(isLightTheme) {
        if (isLightTheme) BorderStroke(1.dp, MorphBarLightBorderColor) else null
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val latestOnPressStateChanged by rememberUpdatedState(onPressStateChanged)

    LaunchedEffect(isPressed, isSearchActive) {
        latestOnPressStateChanged(isPressed && !isSearchActive)
    }

    DisposableEffect(Unit) {
        onDispose {
            latestOnPressStateChanged(false)
        }
    }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isSearchActive) {
        if (!isSearchActive) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = MorphBarBottomMargin),
        contentAlignment = Alignment.BottomStart
    ) {
        val density = LocalDensity.current
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val horizontalMarginPx = with(density) { MorphBarHorizontalMargin.toPx() }
        val circleWidthPx = with(density) { MorphBarCircleWidth.toPx() }

        val expandedSearchWidth = (maxWidth - MorphBarHorizontalMargin * 2)
            .coerceAtLeast(MorphBarCircleWidth)
        val maxOvershootWidth = (maxWidth - 20.dp).coerceAtLeast(expandedSearchWidth)

        // Direct continuous lerp from widgetPageFraction combined with springed hasWidgets factor
        val effectiveAddLabelExpansion = (clampedWidgetFraction * widgetPillFactor).coerceIn(0f, 1f)
        val pagerMorphedWidth = lerp(
            start = MorphBarCircleWidth,
            stop = MorphBarAddWidgetPillWidth,
            fraction = effectiveAddLabelExpansion
        )
        val currentWidth = lerp(
            start = pagerMorphedWidth,
            stop = expandedSearchWidth,
            fraction = searchProgress
        ).coerceIn(MorphBarCircleWidth, maxOvershootWidth)

        val clampedSearchProgress = searchProgress.coerceIn(0f, 1f)
        val currentHeight = lerp(
            start = MorphBarActionHeight,
            stop = MorphBarSearchInputHeight,
            fraction = clampedSearchProgress
        )
        val currentCornerRadius = currentHeight / 2f

        // Dynamic horizontal anchor: follows NavBarDriftController on Main, smoothly centers on Widget page or Search input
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

        val actionLabel = if (isWidgetActionTarget) "Add Widget" else "Search apps"

        val surfaceModifier = Modifier
            .offset { IntOffset(x = xOffsetPx.roundToInt(), y = 0) }
            .width(currentWidth)
            .height(currentHeight)

        Surface(
            modifier = surfaceModifier,
            shape = RoundedCornerShape(currentCornerRadius),
            color = MorphBarSurfaceColor,
            contentColor = MorphBarInkColor,
            border = borderStroke,
            shadowElevation = shadowElevation
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val actionContentAlpha = (1f - searchProgress * 2.4f).coerceIn(0f, 1f)
                if (!isSearchActive || actionContentAlpha > 0.01f) {
                    val searchIconAlpha = ((1f - clampedWidgetFraction * 2f).coerceIn(0f, 1f)) *
                        actionContentAlpha
                    val addIconAlpha = (((clampedWidgetFraction - 0.2f) / 0.8f).coerceIn(0f, 1f)) *
                        actionContentAlpha
                    val addLabelAlpha = (((effectiveAddLabelExpansion - 0.35f) / 0.65f)
                        .coerceIn(0f, 1f)) * actionContentAlpha

                    val clickableModifier = if (!isSearchActive) {
                        Modifier
                            .fillMaxSize()
                            .semantics {
                                contentDescription = actionLabel
                                role = Role.Button
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current
                            ) {
                                if (isWidgetActionTarget) {
                                    onAddWidgetClick()
                                } else {
                                    onSearchIconClick()
                                }
                            }
                    } else {
                        Modifier.fillMaxSize()
                    }

                    Box(
                        modifier = clickableModifier,
                        contentAlignment = Alignment.Center
                    ) {
                        if (searchIconAlpha > 0.01f) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MorphBarInkColor,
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
                            val addIconSize = lerp(30.dp, 24.dp, effectiveAddLabelExpansion)
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = lerp(0.dp, 18.dp, effectiveAddLabelExpansion)
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MorphBarInkColor,
                                    modifier = Modifier
                                        .size(addIconSize)
                                        .graphicsLayer {
                                            alpha = addIconAlpha
                                            val s = lerpFloat(0.68f, 1f, clampedWidgetFraction)
                                            scaleX = s
                                            scaleY = s
                                            rotationZ = lerpFloat(-45f, 0f, clampedWidgetFraction)
                                        }
                                )

                                val gapWidth = lerp(0.dp, 8.dp, effectiveAddLabelExpansion)
                                if (gapWidth > 0.dp) {
                                    Spacer(modifier = Modifier.width(gapWidth))
                                }

                                val maxLabelWidth = lerp(0.dp, 120.dp, effectiveAddLabelExpansion)
                                if (maxLabelWidth > 0.dp) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = maxLabelWidth)
                                            .clipToBounds(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = "Add Widget",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MorphBarInkColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = addLabelAlpha
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isSearchActive) {
                    LaunchedEffect(Unit) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }

                    val searchContentAlpha = ((searchProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 20.dp, end = 10.dp)
                            .graphicsLayer { alpha = searchContentAlpha },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MorphBarInkColor,
                            modifier = Modifier.size(24.dp)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search apps...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MorphBarPlaceholderColor,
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
                                    color = MorphBarInkColor
                                ),
                                cursorBrush = SolidColor(MorphBarInkColor),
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
                                tint = MorphBarInkColor,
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
