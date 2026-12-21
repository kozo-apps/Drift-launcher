package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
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
    val pillAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillAlpha"
    )
    val pillScale by animateFloatAsState(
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

    val animatedWidth by animateDpAsState(
        targetValue = targetWidthDp,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillWidth"
    )
    val animatedHeight by animateDpAsState(
        targetValue = TopPillHeight,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillHeight"
    )
    val animatedCornerRadius by animateDpAsState(
        targetValue = TopPillCornerRadius,
        animationSpec = tween(
            durationMillis = TopPillMorphDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillCornerRadius"
    )

    val statusBaseAlpha by animateFloatAsState(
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
    val panelEditBaseAlpha by animateFloatAsState(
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
    val settingsBaseAlpha by animateFloatAsState(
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

    val editStateAlpha by animateFloatAsState(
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
    val doneStateAlpha by animateFloatAsState(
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

    // Gate incoming content visibility on container width readiness so expanding never reveals clipped text.
    val statusAlpha = statusBaseAlpha * computeWidthReadiness(animatedWidth, statusWidthDp)
    val panelEditAlpha = panelEditBaseAlpha * computeWidthReadiness(animatedWidth, panelEditWidthDp)
    val settingsAlpha = settingsBaseAlpha * computeWidthReadiness(animatedWidth, settingsWidthDp)

    val colorScheme = MaterialTheme.colorScheme
    val isEditHighlighted = lastVisibleMode == TopPillMode.PANEL_EDIT && isPanelEditMode

    val containerColor by animateColorAsState(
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

    val contentColor by animateColorAsState(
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

    val borderColor by animateColorAsState(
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

    val pillShape = RoundedCornerShape(animatedCornerRadius)

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Start)
            )
            .padding(start = 16.dp, top = 12.dp)
            .graphicsLayer {
                alpha = pillAlpha
                scaleX = pillScale
                scaleY = pillScale
            },
        contentAlignment = Alignment.TopStart
    ) {
        Surface(
            shape = pillShape,
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 1.dp,
            shadowElevation = if (isVisible) 2.dp else 0.dp,
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight)
        ) {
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
                modifier = Modifier
                    .fillMaxSize()
                    .clip(pillShape)
                    .then(interactionModifier),
                contentAlignment = Alignment.Center
            ) {
                if (statusAlpha > 0.01f) {
                    val mutedTint = contentColor.copy(alpha = 0.65f)
                    Row(
                        modifier = Modifier
                            .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                            .padding(horizontal = 14.dp)
                            .graphicsLayer { alpha = statusAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = statusSnapshot.timeText,
                            style = timeTextStyle,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                        Text(
                            text = "·",
                            style = separatorTextStyle,
                            color = mutedTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryStd,
                                contentDescription = null,
                                tint = mutedTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = batteryText,
                                style = metaTextStyle,
                                color = contentColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                        Text(
                            text = "·",
                            style = separatorTextStyle,
                            color = mutedTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = if (clampedNotifs > 0) {
                                    colorScheme.primary
                                } else {
                                    mutedTint
                                },
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = notifText,
                                style = metaTextStyle,
                                color = contentColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }

                if (panelEditAlpha > 0.01f) {
                    val editCombinedAlpha = panelEditAlpha * editStateAlpha
                    if (editCombinedAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                                .padding(horizontal = 14.dp)
                                .graphicsLayer { alpha = editCombinedAlpha },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Edit",
                                style = timeTextStyle,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }

                    val doneCombinedAlpha = panelEditAlpha * doneStateAlpha
                    if (doneCombinedAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                                .padding(horizontal = 14.dp)
                                .graphicsLayer { alpha = doneCombinedAlpha },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Done",
                                style = timeTextStyle,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }

                if (settingsAlpha > 0.01f) {
                    Row(
                        modifier = Modifier
                            .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally)
                            .padding(horizontal = 14.dp)
                            .graphicsLayer { alpha = settingsAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Settings",
                            style = timeTextStyle,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

private fun computeWidthReadiness(currentWidthDp: Dp, targetWidthDp: Dp): Float {
    val startDp = targetWidthDp.value * 0.68f
    val spanDp = (targetWidthDp.value * 0.22f).coerceAtLeast(1f)
    return ((currentWidthDp.value - startDp) / spanDp).coerceIn(0f, 1f)
}
