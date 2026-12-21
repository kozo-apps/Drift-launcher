package com.madebykozo.driftlauncher.ui.morph

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.model.StatusSnapshot
import com.madebykozo.driftlauncher.model.TopPillMode

private const val TopPillAnimDurationMs = 520
private val TopPillHeight = 40.dp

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
            durationMillis = TopPillAnimDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillAlpha"
    )
    val pillScale by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0.86f,
        animationSpec = tween(
            durationMillis = TopPillAnimDurationMs,
            easing = FastOutSlowInEasing
        ),
        label = "topLeftPillScale"
    )

    val colorScheme = MaterialTheme.colorScheme
    val isEditHighlighted = lastVisibleMode == TopPillMode.PANEL_EDIT && isPanelEditMode

    val containerColor by animateColorAsState(
        targetValue = when {
            isEditHighlighted -> colorScheme.primaryContainer
            lastVisibleMode == TopPillMode.STATUS -> colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            else -> colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
        },
        animationSpec = tween(
            durationMillis = TopPillAnimDurationMs,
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
            durationMillis = TopPillAnimDurationMs,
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
            durationMillis = TopPillAnimDurationMs,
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
            "${statusSnapshot.timeText}, battery ${statusSnapshot.batteryPercent} percent, " +
                "${statusSnapshot.notificationCount} notifications"
        }
        TopPillMode.HIDDEN -> ""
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
                alpha = pillAlpha
                scaleX = pillScale
                scaleY = pillScale
            },
        contentAlignment = Alignment.TopStart
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 1.dp,
            shadowElevation = if (isVisible) 2.dp else 0.dp,
            modifier = Modifier
                .height(TopPillHeight)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = 150f
                    )
                )
        ) {
            val contentModifier = if (isClickable) {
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
                modifier = contentModifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = Pair(lastVisibleMode, isPanelEditMode),
                    transitionSpec = {
                        fadeIn(
                            animationSpec = tween(
                                durationMillis = 320,
                                delayMillis = 120,
                                easing = FastOutSlowInEasing
                            )
                        ) togetherWith fadeOut(
                            animationSpec = tween(
                                durationMillis = 200,
                                easing = FastOutSlowInEasing
                            )
                        ) using SizeTransform(clip = false)
                    },
                    label = "topLeftPillContent"
                ) { (displayMode, editActive) ->
                    when (displayMode) {
                        TopPillMode.STATUS -> {
                            val clampedBattery = statusSnapshot.batteryPercent.coerceIn(0, 100)
                            val clampedNotifs = statusSnapshot.notificationCount.coerceAtLeast(0)
                            val mutedTint = contentColor.copy(alpha = 0.65f)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = statusSnapshot.timeText,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mutedTint,
                                    maxLines = 1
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
                                        text = "$clampedBattery%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = contentColor.copy(alpha = 0.9f),
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mutedTint,
                                    maxLines = 1
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Notifications,
                                        contentDescription = null,
                                        tint = if (clampedNotifs > 0) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            mutedTint
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = clampedNotifs.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = contentColor.copy(alpha = 0.9f),
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        TopPillMode.PANEL_EDIT -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (editActive) {
                                        Icons.Rounded.Check
                                    } else {
                                        Icons.Rounded.Edit
                                    },
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = if (editActive) "Done" else "Edit",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1
                                )
                            }
                        }

                        TopPillMode.SETTINGS -> {
                            Row(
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
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1
                                )
                            }
                        }

                        TopPillMode.HIDDEN -> Unit
                    }
                }
            }
        }
    }
}
