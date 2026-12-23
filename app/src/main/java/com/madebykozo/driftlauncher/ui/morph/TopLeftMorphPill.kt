package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.model.StatusSnapshot
import com.madebykozo.driftlauncher.model.TopPillMode

private const val TopPillMorphDurationMs = 480
private const val TopPillFadeOutDurationMs = 165
private const val TopPillFadeInDelayMs = 185
private const val TopPillFadeInDurationMs = 265
private const val TopPillEditToggleOutMs = 140
private const val TopPillEditToggleDelayMs = 80
private const val TopPillEditToggleInMs = 200

private val TopPillHeight = 40.dp
private val TopPillCornerRadius = 20.dp
private val TopPillShape = RoundedCornerShape(TopPillCornerRadius)
private val TopPillStatusMinWidth = 160.dp
private val TopPillPanelEditMinWidth = 92.dp
private val TopPillSettingsMinWidth = 114.dp

@Composable
fun TopLeftMorphPill(
    mode: TopPillMode,
    statusSnapshot: StatusSnapshot,
    isPanelEditMode: Boolean,
    onTogglePanelEdit: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var lastVisibleMode by remember {
        mutableStateOf(if (mode == TopPillMode.HIDDEN) TopPillMode.STATUS else mode)
    }
    if (mode != TopPillMode.HIDDEN) {
        lastVisibleMode = mode
    }

    val isVisible = mode != TopPillMode.HIDDEN
    val pillAlphaState = animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillAlpha"
    )
    val pillScaleState = animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.86f,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillScale"
    )

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val typography = MaterialTheme.typography
    val timeTextStyle = remember(typography) {
        typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    }
    val metaTextStyle = remember(typography) {
        typography.labelMedium.copy(fontWeight = FontWeight.Medium)
    }
    val separatorTextStyle = typography.labelMedium

    val clampedBattery = statusSnapshot.batteryPercent.coerceIn(0, 100)
    val clampedNotifs = statusSnapshot.notificationCount.coerceAtLeast(0)
    val batteryText = "$clampedBattery%"
    val notifText = clampedNotifs.toString()

    // Pre-measure explicit single-line target Dp widths so width expansion and shrinking
    // animate symmetrically with zero intrinsic re-measurement jumps or text reflow.
    val statusWidthDp = remember(
        statusSnapshot.timeText,
        batteryText,
        notifText,
        timeTextStyle,
        metaTextStyle,
        separatorTextStyle,
        density.density,
        density.fontScale
    ) {
        val timePx = textMeasurer.measure(
            text = statusSnapshot.timeText,
            style = timeTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val sepPx = textMeasurer.measure(
            text = "·",
            style = separatorTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val batteryPx = textMeasurer.measure(
            text = batteryText,
            style = metaTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val notifPx = textMeasurer.measure(
            text = notifText,
            style = metaTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val measuredTextDp = with(density) { (timePx + sepPx * 2 + batteryPx + notifPx).toDp() }
        // 28dp outer horizontal padding + 24dp (4x6dp) gaps + 28dp (2x14dp) icons + 5dp icon gaps + 8dp buffer
        (measuredTextDp + 93.dp).coerceAtLeast(TopPillStatusMinWidth)
    }

    val panelEditLabel = if (isPanelEditMode) "Done" else "Edit"
    val panelEditWidthDp = remember(
        panelEditLabel,
        timeTextStyle,
        density.density,
        density.fontScale
    ) {
        val labelPx = textMeasurer.measure(
            text = panelEditLabel,
            style = timeTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val measuredTextDp = with(density) { labelPx.toDp() }
        // 28dp horizontal padding + 17dp icon + 6dp gap + 8dp buffer
        (measuredTextDp + 59.dp).coerceAtLeast(TopPillPanelEditMinWidth)
    }

    val settingsWidthDp = remember(
        timeTextStyle,
        density.density,
        density.fontScale
    ) {
        val labelPx = textMeasurer.measure(
            text = "Settings",
            style = timeTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        val measuredTextDp = with(density) { labelPx.toDp() }
        // 28dp horizontal padding + 18dp icon + 6dp gap + 8dp buffer
        (measuredTextDp + 60.dp).coerceAtLeast(TopPillSettingsMinWidth)
    }

    val targetWidthDp = when (lastVisibleMode) {
        TopPillMode.STATUS -> statusWidthDp
        TopPillMode.PANEL_EDIT -> panelEditWidthDp
        TopPillMode.SETTINGS -> settingsWidthDp
        TopPillMode.HIDDEN -> statusWidthDp
    }

    val animatedWidthState = animateDpAsState(
        targetValue = targetWidthDp,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillWidth"
    )

    val statusModeAlphaState = animateFloatAsState(
        targetValue = if (lastVisibleMode == TopPillMode.STATUS) 1f else 0f,
        animationSpec = if (lastVisibleMode == TopPillMode.STATUS) {
            tween(
                durationMillis = TopPillFadeInDurationMs,
                delayMillis = TopPillFadeInDelayMs,
                easing = FastOutSlowInEasing
            )
        } else {
            tween(
                durationMillis = TopPillFadeOutDurationMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "topLeftPillStatusAlpha"
    )
    val panelEditModeAlphaState = animateFloatAsState(
        targetValue = if (lastVisibleMode == TopPillMode.PANEL_EDIT) 1f else 0f,
        animationSpec = if (lastVisibleMode == TopPillMode.PANEL_EDIT) {
            tween(
                durationMillis = TopPillFadeInDurationMs,
                delayMillis = TopPillFadeInDelayMs,
                easing = FastOutSlowInEasing
            )
        } else {
            tween(
                durationMillis = TopPillFadeOutDurationMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "topLeftPillPanelEditAlpha"
    )
    val settingsModeAlphaState = animateFloatAsState(
        targetValue = if (lastVisibleMode == TopPillMode.SETTINGS) 1f else 0f,
        animationSpec = if (lastVisibleMode == TopPillMode.SETTINGS) {
            tween(
                durationMillis = TopPillFadeInDurationMs,
                delayMillis = TopPillFadeInDelayMs,
                easing = FastOutSlowInEasing
            )
        } else {
            tween(
                durationMillis = TopPillFadeOutDurationMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "topLeftPillSettingsAlpha"
    )

    val editStateAlphaState = animateFloatAsState(
        targetValue = if (!isPanelEditMode) 1f else 0f,
        animationSpec = if (!isPanelEditMode) {
            tween(
                durationMillis = TopPillEditToggleInMs,
                delayMillis = TopPillEditToggleDelayMs,
                easing = FastOutSlowInEasing
            )
        } else {
            tween(
                durationMillis = TopPillEditToggleOutMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "topLeftPillEditLabelAlpha"
    )
    val doneStateAlphaState = animateFloatAsState(
        targetValue = if (isPanelEditMode) 1f else 0f,
        animationSpec = if (isPanelEditMode) {
            tween(
                durationMillis = TopPillEditToggleInMs,
                delayMillis = TopPillEditToggleDelayMs,
                easing = FastOutSlowInEasing
            )
        } else {
            tween(
                durationMillis = TopPillEditToggleOutMs,
                easing = FastOutSlowInEasing
            )
        },
        label = "topLeftPillDoneLabelAlpha"
    )

    val colorScheme = MaterialTheme.colorScheme
    val isEditHighlighted = lastVisibleMode == TopPillMode.PANEL_EDIT && isPanelEditMode

    // Never read containerColorState/contentColorState/borderColorState in composition;
    // all three are read strictly in drawWithContent, Canvas, and BasicText ColorProducers.
    val containerColorState = animateColorAsState(
        targetValue = when {
            isEditHighlighted -> colorScheme.primaryContainer
            lastVisibleMode == TopPillMode.STATUS -> colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            else -> colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
        },
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillContainerColor"
    )

    val contentColorState = animateColorAsState(
        targetValue = if (isEditHighlighted) {
            colorScheme.onPrimaryContainer
        } else {
            colorScheme.onSurface
        },
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillContentColor"
    )

    val borderColorState = animateColorAsState(
        targetValue = if (isEditHighlighted) {
            colorScheme.primary.copy(alpha = 0.28f)
        } else {
            colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillBorderColor"
    )

    val primaryTextColorProducer = remember(contentColorState) {
        ColorProducer { contentColorState.value }
    }
    val mutedTextColorProducer = remember(contentColorState) {
        ColorProducer { contentColorState.value.copy(alpha = 0.65f) }
    }
    val metaTextColorProducer = remember(contentColorState) {
        ColorProducer { contentColorState.value.copy(alpha = 0.9f) }
    }
    val primaryIconTintProvider = remember(contentColorState) {
        { contentColorState.value }
    }
    val mutedIconTintProvider = remember(contentColorState) {
        { contentColorState.value.copy(alpha = 0.65f) }
    }
    val primaryHighlightColor = colorScheme.primary
    val notifIconTintProvider = remember(clampedNotifs > 0, primaryHighlightColor, contentColorState) {
        {
            if (clampedNotifs > 0) {
                primaryHighlightColor
            } else {
                contentColorState.value.copy(alpha = 0.65f)
            }
        }
    }

    val staticRippleColor = if (isEditHighlighted) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurface
    }
    val shadowElevationPx = with(density) { 2.dp.toPx() }

    val interactionSource = remember { MutableInteractionSource() }
    val isClickable = mode == TopPillMode.PANEL_EDIT || mode == TopPillMode.SETTINGS

    val actionDescription = when (mode) {
        TopPillMode.PANEL_EDIT -> if (isPanelEditMode) "Done editing panels" else "Edit panels"
        TopPillMode.SETTINGS -> "Open settings"
        TopPillMode.STATUS -> {
            "${statusSnapshot.timeText}, battery $clampedBattery percent, " +
                "$clampedNotifs notifications"
        }
        TopPillMode.HIDDEN -> ""
    }

    val interactionModifier = if (isClickable) {
        Modifier
            .semantics {
                contentDescription = actionDescription
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) {
                when (mode) {
                    TopPillMode.PANEL_EDIT -> onTogglePanelEdit()
                    TopPillMode.SETTINGS -> onOpenSettings()
                    else -> Unit
                }
            }
    } else if (mode == TopPillMode.STATUS) {
        Modifier.semantics {
            contentDescription = actionDescription
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Start)
            )
            .padding(start = 16.dp, top = 12.dp)
            .graphicsLayer {
                alpha = pillAlphaState.value
                val s = pillScaleState.value
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.TopStart
    ) {
        CompositionLocalProvider(LocalContentColor provides staticRippleColor) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        shadowElevation = pillAlphaState.value * shadowElevationPx
                        shape = TopPillShape
                        clip = true
                    }
                    .layout { measurable, _ ->
                        val widthPx = animatedWidthState.value.roundToPx().coerceAtLeast(0)
                        val heightPx = TopPillHeight.roundToPx().coerceAtLeast(0)
                        val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                        layout(widthPx, heightPx) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .drawWithContent {
                        val corner = TopPillCornerRadius.toPx()
                        drawRoundRect(
                            color = containerColorState.value,
                            cornerRadius = CornerRadius(corner, corner)
                        )
                        drawContent()
                        val border = borderColorState.value
                        if (border.alpha > 0.005f) {
                            val strokeWidth = 1.dp.toPx()
                            val halfStroke = strokeWidth * 0.5f
                            val borderCorner = (corner - halfStroke).coerceAtLeast(0f)
                            drawRoundRect(
                                color = border,
                                topLeft = Offset(halfStroke, halfStroke),
                                size = Size(
                                    width = (size.width - strokeWidth).coerceAtLeast(0f),
                                    height = (size.height - strokeWidth).coerceAtLeast(0f)
                                ),
                                cornerRadius = CornerRadius(borderCorner, borderCorner),
                                style = Stroke(width = strokeWidth)
                            )
                        }
                    }
                    .then(interactionModifier),
                contentAlignment = Alignment.Center
            ) {
                // Gate incoming content visibility on container width readiness inside graphicsLayer
                // so expanding/shrinking never reveals clipped text and triggers zero recompositions.
                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            alpha = statusModeAlphaState.value *
                                computeWidthReadiness(animatedWidthState.value, statusWidthDp)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BasicText(
                        text = statusSnapshot.timeText,
                        style = timeTextStyle,
                        color = primaryTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                    BasicText(
                        text = "·",
                        style = separatorTextStyle,
                        color = mutedTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        DeferredPillIcon(
                            imageVector = Icons.Rounded.BatteryStd,
                            tintProvider = mutedIconTintProvider,
                            modifier = Modifier.size(14.dp)
                        )
                        BasicText(
                            text = batteryText,
                            style = metaTextStyle,
                            color = metaTextColorProducer,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                    BasicText(
                        text = "·",
                        style = separatorTextStyle,
                        color = mutedTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        DeferredPillIcon(
                            imageVector = Icons.Rounded.Notifications,
                            tintProvider = notifIconTintProvider,
                            modifier = Modifier.size(14.dp)
                        )
                        BasicText(
                            text = notifText,
                            style = metaTextStyle,
                            color = metaTextColorProducer,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            val panelEditAlpha = panelEditModeAlphaState.value *
                                computeWidthReadiness(animatedWidthState.value, panelEditWidthDp)
                            alpha = panelEditAlpha * editStateAlphaState.value
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeferredPillIcon(
                        imageVector = Icons.Rounded.Edit,
                        tintProvider = primaryIconTintProvider,
                        modifier = Modifier.size(17.dp)
                    )
                    BasicText(
                        text = "Edit",
                        style = timeTextStyle,
                        color = primaryTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }

                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            val panelEditAlpha = panelEditModeAlphaState.value *
                                computeWidthReadiness(animatedWidthState.value, panelEditWidthDp)
                            alpha = panelEditAlpha * doneStateAlphaState.value
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeferredPillIcon(
                        imageVector = Icons.Rounded.Check,
                        tintProvider = primaryIconTintProvider,
                        modifier = Modifier.size(17.dp)
                    )
                    BasicText(
                        text = "Done",
                        style = timeTextStyle,
                        color = primaryTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }

                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                        .padding(horizontal = 14.dp)
                        .graphicsLayer {
                            alpha = settingsModeAlphaState.value *
                                computeWidthReadiness(animatedWidthState.value, settingsWidthDp)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeferredPillIcon(
                        imageVector = Icons.Rounded.Settings,
                        tintProvider = primaryIconTintProvider,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicText(
                        text = "Settings",
                        style = timeTextStyle,
                        color = primaryTextColorProducer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

private class CachedTintFilter {
    var color: Color = Color.Unspecified
    var filter: ColorFilter? = null

    fun filterFor(nextColor: Color): ColorFilter {
        val existing = filter
        if (existing != null && color == nextColor) return existing
        val created = ColorFilter.tint(nextColor)
        color = nextColor
        filter = created
        return created
    }
}

@Composable
private fun DeferredPillIcon(
    imageVector: ImageVector,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    val painter = rememberVectorPainter(imageVector)
    val filterCache = remember { CachedTintFilter() }
    Canvas(modifier = modifier) {
        with(painter) {
            draw(
                size = size,
                colorFilter = filterCache.filterFor(tintProvider())
            )
        }
    }
}

private fun computeWidthReadiness(currentWidthDp: Dp, targetWidthDp: Dp): Float {
    val startDp = targetWidthDp.value * 0.68f
    val spanDp = (targetWidthDp.value * 0.22f).coerceAtLeast(1f)
    return ((currentWidthDp.value - startDp) / spanDp).coerceIn(0f, 1f)
}
