package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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

private val MorphBarSurfaceColor = Color(0xFFFFFFFF)
private val MorphBarInkColor = Color(0xFF1C1B1F)
private val MorphBarPlaceholderColor = Color(0x991C1B1F)
private val MorphBarLightBorderColor = Color(0x1F1C1B1F)

private val MorphBarHeight = 56.dp
private val MorphBarCornerRadius = 28.dp
private val MorphBarCircleWidth = 56.dp
private val MorphBarAddWidgetPillWidth = 164.dp
private val MorphBarHorizontalMargin = 16.dp
private val MorphBarBottomMargin = 16.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingActionBar(
    mode: MorphBarMode,
    pagerOffsetFraction: Float,
    hasWidgets: Boolean,
    isSearchOpen: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchIconClick: () -> Unit,
    onAddWidgetClick: () -> Unit,
    onClearOrCloseSearch: () -> Unit,
    isLightTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val isSearchActive = isSearchOpen || mode == MorphBarMode.SEARCH_INPUT
    val clampedPagerFraction = pagerOffsetFraction.coerceIn(0f, 1f)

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
        val expandedSearchWidth = (maxWidth - MorphBarHorizontalMargin * 2)
            .coerceAtLeast(MorphBarCircleWidth)
        val maxOvershootWidth = (maxWidth - 20.dp).coerceAtLeast(expandedSearchWidth)

        // Direct continuous lerp from pagerOffsetFraction combined with springed hasWidgets factor
        val effectiveAddLabelExpansion = (clampedPagerFraction * widgetPillFactor).coerceIn(0f, 1f)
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

        // Horizontal bias: -1f (bottom-left on Main) -> 0f (centered on Widget page or Search Input)
        val pagerBias = lerpFloat(start = -1f, stop = 0f, fraction = clampedPagerFraction)
        val currentBias = lerpFloat(start = pagerBias, stop = 0f, fraction = searchProgress)
            .coerceIn(-1f, 0f)

        val leftAlignedX = MorphBarHorizontalMargin
        val centeredX = ((maxWidth - currentWidth) / 2f).coerceAtLeast(10.dp)
        val xOffset = lerp(
            start = leftAlignedX,
            stop = centeredX,
            fraction = currentBias + 1f
        )

        val isWidgetActionTarget = clampedPagerFraction >= 0.5f ||
            (!isSearchActive && clampedPagerFraction > 0.45f &&
                (mode == MorphBarMode.ADD_WIDGET_PILL || mode == MorphBarMode.ADD_WIDGET_CIRCLE))

        val actionLabel = if (isWidgetActionTarget) "Add Widget" else "Search apps"

        val surfaceModifier = Modifier
            .offset { IntOffset(x = xOffset.roundToPx(), y = 0) }
            .width(currentWidth)
            .height(MorphBarHeight)

        Surface(
            modifier = surfaceModifier,
            shape = RoundedCornerShape(MorphBarCornerRadius),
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
                    val searchIconAlpha = ((1f - clampedPagerFraction * 2f).coerceIn(0f, 1f)) *
                        actionContentAlpha
                    val addIconAlpha = (((clampedPagerFraction - 0.2f) / 0.8f).coerceIn(0f, 1f)) *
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
                            .clickable {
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
                                    .size(24.dp)
                                    .graphicsLayer {
                                        alpha = searchIconAlpha
                                        val s = lerpFloat(1f, 0.68f, clampedPagerFraction)
                                        scaleX = s
                                        scaleY = s
                                        rotationZ = lerpFloat(0f, -35f, clampedPagerFraction)
                                    }
                            )
                        }

                        if (addIconAlpha > 0.01f) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = lerp(0.dp, 16.dp, effectiveAddLabelExpansion)
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MorphBarInkColor,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .graphicsLayer {
                                            alpha = addIconAlpha
                                            val s = lerpFloat(0.68f, 1f, clampedPagerFraction)
                                            scaleX = s
                                            scaleY = s
                                            rotationZ = lerpFloat(-45f, 0f, clampedPagerFraction)
                                        }
                                )

                                val gapWidth = lerp(0.dp, 8.dp, effectiveAddLabelExpansion)
                                if (gapWidth > 0.dp) {
                                    Spacer(modifier = Modifier.width(gapWidth))
                                }

                                val maxLabelWidth = lerp(0.dp, 112.dp, effectiveAddLabelExpansion)
                                if (maxLabelWidth > 0.dp) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = maxLabelWidth)
                                            .clipToBounds(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = "Add Widget",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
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
                            .padding(start = 16.dp, end = 8.dp)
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
                            modifier = Modifier.size(40.dp)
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
