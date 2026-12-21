package com.madebykozo.driftlauncher.ui.widgets

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.madebykozo.driftlauncher.model.SavedWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MIN_PANEL_HEIGHT_DP = 120
private const val MAX_PANEL_HEIGHT_DP = 520
private const val PANEL_HEIGHT_STEP_DP = 40
private const val SPAN_HALF = 1
private const val SPAN_FULL = 2
private val TOP_PILL_CLEARANCE = 68.dp
private val BOTTOM_MORPH_BAR_CLEARANCE = 128.dp
private val HORIZONTAL_RESIZE_THRESHOLD = 40.dp
private val SWAP_HYSTERESIS_DISTANCE = 36.dp
private val PANEL_CARD_CORNER_RADIUS = 24.dp
private val PANEL_CARD_SHAPE = RoundedCornerShape(PANEL_CARD_CORNER_RADIUS)
private val PANEL_CONTENT_PADDING = 8.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPage(
    savedWidgets: List<SavedWidget>,
    widgetHostController: WidgetHostController,
    isEditMode: Boolean,
    showWidgetPicker: Boolean,
    onDismissWidgetPicker: () -> Unit,
    onWidgetAdded: (Int) -> Unit,
    onWidgetRemoved: (Int) -> Unit,
    onWidgetHeightChanged: (Int, Int) -> Unit,
    onWidgetSpanChanged: (Int, Int) -> Unit,
    onWidgetsReordered: (List<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingWidgetId by rememberSaveable {
        mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    val configureWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = pendingWidgetId
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return@rememberLauncherForActivityResult
        }
        if (result.resultCode == Activity.RESULT_OK) {
            onWidgetAdded(widgetId)
        } else {
            widgetHostController.deleteAppWidgetId(widgetId)
        }
    }

    fun launchConfigureOrFinish(widgetId: Int) {
        val configureIntent = widgetHostController.createConfigureIntent(widgetId)
        if (configureIntent != null) {
            pendingWidgetId = widgetId
            try {
                configureWidgetLauncher.launch(configureIntent)
            } catch (_: ActivityNotFoundException) {
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                widgetHostController.deleteAppWidgetId(widgetId)
            } catch (_: SecurityException) {
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                widgetHostController.deleteAppWidgetId(widgetId)
            }
        } else {
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            onWidgetAdded(widgetId)
        }
    }

    val bindWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val widgetId = pendingWidgetId
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return@rememberLauncherForActivityResult
        }
        if (result.resultCode == Activity.RESULT_OK) {
            launchConfigureOrFinish(widgetId)
        } else {
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            widgetHostController.deleteAppWidgetId(widgetId)
        }
    }

    fun handleProviderSelected(provider: AppWidgetProviderInfo) {
        onDismissWidgetPicker()
        if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetHostController.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        }

        val allocatedId = widgetHostController.allocateAppWidgetId()
        if (allocatedId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val providerComponent = provider.provider
        if (providerComponent == null) {
            widgetHostController.deleteAppWidgetId(allocatedId)
            return
        }

        val bound = widgetHostController.tryBindAppWidget(allocatedId, providerComponent)
        if (bound) {
            launchConfigureOrFinish(allocatedId)
        } else {
            pendingWidgetId = allocatedId
            val bindIntent = widgetHostController.createBindIntent(allocatedId, providerComponent)
            try {
                bindWidgetLauncher.launch(bindIntent)
            } catch (_: ActivityNotFoundException) {
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                widgetHostController.deleteAppWidgetId(allocatedId)
            } catch (_: SecurityException) {
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                widgetHostController.deleteAppWidgetId(allocatedId)
            }
        }
    }

    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val swapHysteresisPx = with(density) { SWAP_HYSTERESIS_DISTANCE.toPx() }

    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    val topClearance = topInsets.calculateTopPadding() + TOP_PILL_CLEARANCE
    val bottomNavPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Optimistic local ordering keeps drag-to-reorder responsive while DataStore persists.
    var localOrderIds by remember { mutableStateOf<List<Int>?>(null) }
    val boundsById = remember { mutableStateMapOf<Int, Rect>() }
    var draggingWidgetId by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var draggedSlotOrigin by remember { mutableStateOf<Offset?>(null) }
    var lastSwappedTargetId by remember { mutableStateOf<Int?>(null) }
    var lastSwapCenter by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(savedWidgets) {
        val upstreamIds = savedWidgets.sortedBy { it.orderIndex }.map { it.appWidgetId }
        if (draggingWidgetId == null || upstreamIds == localOrderIds) {
            localOrderIds = null
        }
    }

    val orderedWidgets = remember(savedWidgets, localOrderIds) {
        val baseSorted = savedWidgets.sortedBy { it.orderIndex }
        val overrideIds = localOrderIds ?: return@remember baseSorted
        val byId = baseSorted.associateBy { it.appWidgetId }
        val overrideSet = overrideIds.toHashSet()
        val reordered = overrideIds.mapNotNull { byId[it] }
        val remaining = baseSorted.filter { it.appWidgetId !in overrideSet }
        reordered + remaining
    }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            draggingWidgetId = null
            dragOffset = Offset.Zero
            draggedSlotOrigin = null
            lastSwappedTargetId = null
            lastSwapCenter = null
        }
    }

    LaunchedEffect(orderedWidgets) {
        val activeIds = orderedWidgets.mapTo(HashSet()) { it.appWidgetId }
        boundsById.keys.retainAll(activeIds)
        if (draggingWidgetId != null && draggingWidgetId !in activeIds) {
            draggingWidgetId = null
            dragOffset = Offset.Zero
            draggedSlotOrigin = null
            lastSwappedTargetId = null
            lastSwapCenter = null
        }
    }

    val currentOrderedWidgets by rememberUpdatedState(orderedWidgets)
    val currentOnWidgetsReordered by rememberUpdatedState(onWidgetsReordered)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        if (orderedWidgets.isEmpty()) {
            EmptyPanelCanvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = topClearance,
                        bottom = bottomNavPadding + BOTTOM_MORPH_BAR_CLEARANCE,
                        start = 32.dp,
                        end = 32.dp
                    )
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topClearance,
                    bottom = bottomNavPadding + BOTTOM_MORPH_BAR_CLEARANCE
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = orderedWidgets,
                    key = { it.appWidgetId },
                    span = { widget -> GridItemSpan(widget.spanColumns.coerceIn(SPAN_HALF, SPAN_FULL)) }
                ) { widget ->
                    val isDragging = draggingWidgetId == widget.appWidgetId

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 10f else 0f)
                            .onGloballyPositioned { coordinates ->
                                val rect = coordinates.boundsInParent()
                                boundsById[widget.appWidgetId] = rect
                                if (draggingWidgetId == widget.appWidgetId) {
                                    val prevOrigin = draggedSlotOrigin
                                    if (prevOrigin != null && prevOrigin != rect.topLeft) {
                                        dragOffset -= (rect.topLeft - prevOrigin)
                                    }
                                    draggedSlotOrigin = rect.topLeft
                                }
                            }
                            .graphicsLayer {
                                if (isDragging) {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            }
                    ) {
                        PanelCard(
                            widget = widget,
                            widgetHostController = widgetHostController,
                            isEditMode = isEditMode,
                            isDragging = isDragging,
                            onDragStart = {
                                draggingWidgetId = widget.appWidgetId
                                dragOffset = Offset.Zero
                                draggedSlotOrigin = boundsById[widget.appWidgetId]?.topLeft
                                lastSwappedTargetId = null
                                lastSwapCenter = null
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragDelta = { dragAmount ->
                                if (draggingWidgetId != widget.appWidgetId) return@PanelCard
                                dragOffset += dragAmount

                                val currentBounds = boundsById[widget.appWidgetId] ?: return@PanelCard
                                val draggedCenter = currentBounds.center + dragOffset

                                val hoveredEntry = boundsById.entries.firstOrNull { (id, rect) ->
                                    id != widget.appWidgetId && rect.contains(draggedCenter)
                                }

                                if (hoveredEntry == null) {
                                    lastSwappedTargetId = null
                                    lastSwapCenter = null
                                    return@PanelCard
                                }

                                val targetId = hoveredEntry.key
                                if (targetId == lastSwappedTargetId) {
                                    val prevCenter = lastSwapCenter
                                    if (prevCenter != null &&
                                        (draggedCenter - prevCenter).getDistance() < swapHysteresisPx
                                    ) {
                                        return@PanelCard
                                    }
                                }

                                val currentList = currentOrderedWidgets
                                val fromIndex = currentList.indexOfFirst { it.appWidgetId == widget.appWidgetId }
                                val toIndex = currentList.indexOfFirst { it.appWidgetId == targetId }
                                if (fromIndex != -1 && toIndex != -1 && fromIndex != toIndex) {
                                    val updatedIds = currentList.map { it.appWidgetId }.toMutableList()
                                    val movedId = updatedIds.removeAt(fromIndex)
                                    updatedIds.add(toIndex, movedId)
                                    localOrderIds = updatedIds
                                    lastSwappedTargetId = targetId
                                    lastSwapCenter = draggedCenter
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnWidgetsReordered(updatedIds)
                                }
                            },
                            onDragFinish = {
                                if (draggingWidgetId == widget.appWidgetId) {
                                    draggingWidgetId = null
                                    dragOffset = Offset.Zero
                                    draggedSlotOrigin = null
                                    lastSwappedTargetId = null
                                    lastSwapCenter = null
                                }
                            },
                            onShrink = {
                                val nextHeight = (widget.heightDp - PANEL_HEIGHT_STEP_DP)
                                    .coerceIn(MIN_PANEL_HEIGHT_DP, MAX_PANEL_HEIGHT_DP)
                                if (nextHeight != widget.heightDp) {
                                    onWidgetHeightChanged(widget.appWidgetId, nextHeight)
                                }
                            },
                            onGrow = {
                                val nextHeight = (widget.heightDp + PANEL_HEIGHT_STEP_DP)
                                    .coerceIn(MIN_PANEL_HEIGHT_DP, MAX_PANEL_HEIGHT_DP)
                                if (nextHeight != widget.heightDp) {
                                    onWidgetHeightChanged(widget.appWidgetId, nextHeight)
                                }
                            },
                            onSpanChanged = { newSpan ->
                                val clampedSpan = newSpan.coerceIn(SPAN_HALF, SPAN_FULL)
                                if (clampedSpan != widget.spanColumns) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onWidgetSpanChanged(widget.appWidgetId, clampedSpan)
                                }
                            },
                            onRemove = {
                                widgetHostController.deleteAppWidgetId(widget.appWidgetId)
                                onWidgetRemoved(widget.appWidgetId)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showWidgetPicker) {
        PanelPickerBottomSheet(
            widgetHostController = widgetHostController,
            onDismiss = onDismissWidgetPicker,
            onProviderSelected = ::handleProviderSelected
        )
    }
}

@Composable
private fun EmptyPanelCanvas(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = "A calm space for panels",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Text(
                text = "Tap Add Panel below to place what matters here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        }
    }
}

private class AppliedWidgetSizeHolder {
    var widthDp: Int = -1
    var heightDp: Int = -1
}

@Composable
private fun PanelCard(
    widget: SavedWidget,
    widgetHostController: WidgetHostController,
    isEditMode: Boolean,
    isDragging: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragFinish: () -> Unit,
    onShrink: () -> Unit,
    onGrow: () -> Unit,
    onSpanChanged: (Int) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val providerInfo = remember(widget.appWidgetId) {
        widgetHostController.getProviderInfo(widget.appWidgetId)
    }
    val panelLabel = remember(providerInfo) {
        try {
            providerInfo?.loadLabel(context.packageManager)?.toString()
        } catch (_: Exception) {
            null
        } ?: "Panel"
    }
    val appliedSize = remember(widget.appWidgetId) { AppliedWidgetSizeHolder() }
    val clampedSpan = widget.spanColumns.coerceIn(SPAN_HALF, SPAN_FULL)
    var isHorizontalResizing by remember(widget.appWidgetId) { mutableStateOf(false) }

    LaunchedEffect(isEditMode) {
        if (!isEditMode) {
            isHorizontalResizing = false
        }
    }

    val currentSpan by rememberUpdatedState(clampedSpan)
    val currentOnSpanChanged by rememberUpdatedState(onSpanChanged)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragFinish by rememberUpdatedState(onDragFinish)

    val resizeThresholdPx = with(density) { HORIZONTAL_RESIZE_THRESHOLD.toPx() }
    val borderStrokeWidth = when {
        isDragging || isHorizontalResizing -> 1.5.dp
        isEditMode -> 1.dp
        else -> 0.dp
    }
    val borderColor = when {
        isDragging || isHorizontalResizing -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
        isEditMode -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        else -> Color.Transparent
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                if (borderStrokeWidth > 0.dp && borderColor.alpha > 0f) {
                    val strokeWidthPx = borderStrokeWidth.toPx()
                    val halfStroke = strokeWidthPx / 2f
                    val cornerRadiusPx = (PANEL_CARD_CORNER_RADIUS.toPx() - halfStroke)
                        .coerceAtLeast(0f)
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(halfStroke, halfStroke),
                        size = Size(
                            width = (size.width - strokeWidthPx).coerceAtLeast(0f),
                            height = (size.height - strokeWidthPx).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                        style = Stroke(width = strokeWidthPx)
                    )
                }
            },
        shape = PANEL_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (isDragging) 6.dp else 1.dp,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        border = null
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = isEditMode,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 0.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Row 1: Drag handle, panel label, and tappable Half/Full span badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isDragging) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                )
                                .semantics { contentDescription = "Drag to reorder panel" }
                                .pointerInput(widget.appWidgetId, isEditMode) {
                                    if (!isEditMode) return@pointerInput
                                    detectDragGestures(
                                        onDragStart = { currentOnDragStart() },
                                        onDragEnd = { currentOnDragFinish() },
                                        onDragCancel = { currentOnDragFinish() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            currentOnDragDelta(dragAmount)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = null,
                                tint = if (isDragging) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Text(
                            text = panelLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isHorizontalResizing) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val nextSpan = if (clampedSpan == SPAN_FULL) SPAN_HALF else SPAN_FULL
                                    onSpanChanged(nextSpan)
                                }
                                .semantics {
                                    contentDescription = if (clampedSpan == SPAN_FULL) {
                                        "Panel width Full, tap to switch to Half"
                                    } else {
                                        "Panel width Half, tap to switch to Full"
                                    }
                                }
                        ) {
                            Text(
                                text = if (clampedSpan == SPAN_FULL) "Full" else "Half",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (isHorizontalResizing) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Row 2: Height readout and height/remove controls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${widget.heightDp} dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = onShrink,
                                enabled = widget.heightDp > MIN_PANEL_HEIGHT_DP,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = "Decrease panel height",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = onGrow,
                                enabled = widget.heightDp < MAX_PANEL_HEIGHT_DP,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Increase panel height",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = onRemove,
                                colors = IconButtonDefaults.iconButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove panel",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (providerInfo == null) {
                UnavailablePanelPlaceholder(
                    onRemove = onRemove,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                )
            } else {
                val targetHeightDp = widget.heightDp.coerceIn(
                    MIN_PANEL_HEIGHT_DP,
                    MAX_PANEL_HEIGHT_DP
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(PANEL_CONTENT_PADDING)
                            .clip(RoundedCornerShape(18.dp))
                    ) {
                        val widthDp = maxWidth.value.toInt().coerceAtLeast(80)

                        AndroidView(
                            factory = { ctx ->
                                val hostView = widgetHostController.createHostView(widget.appWidgetId)
                                if (hostView != null) {
                                    hostView.layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    applyWidgetSize(hostView, widthDp, targetHeightDp)
                                    appliedSize.widthDp = widthDp
                                    appliedSize.heightDp = targetHeightDp
                                    hostView
                                } else {
                                    FrameLayout(ctx)
                                }
                            },
                            update = { view ->
                                if (view is AppWidgetHostView &&
                                    (appliedSize.widthDp != widthDp || appliedSize.heightDp != targetHeightDp)
                                ) {
                                    applyWidgetSize(view, widthDp, targetHeightDp)
                                    appliedSize.widthDp = widthDp
                                    appliedSize.heightDp = targetHeightDp
                                    view.requestLayout()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(targetHeightDp.dp)
                        )
                    }

                    if (isEditMode) {
                        HorizontalResizeHandle(
                            widgetId = widget.appWidgetId,
                            isResizing = isHorizontalResizing,
                            heightDp = targetHeightDp,
                            resizeThresholdPx = resizeThresholdPx,
                            onResizingChanged = { isHorizontalResizing = it },
                            getCurrentSpan = { currentSpan },
                            onSpanChanged = { newSpan -> currentOnSpanChanged(newSpan) },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalResizeHandle(
    widgetId: Int,
    isResizing: Boolean,
    heightDp: Int,
    resizeThresholdPx: Float,
    onResizingChanged: (Boolean) -> Unit,
    getCurrentSpan: () -> Int,
    onSpanChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var accumulatedDragX by remember(widgetId) { mutableFloatStateOf(0f) }
    var toggledDuringGesture by remember(widgetId) { mutableStateOf(false) }
    val latestOnResizingChanged by rememberUpdatedState(onResizingChanged)
    val latestGetCurrentSpan by rememberUpdatedState(getCurrentSpan)
    val latestOnSpanChanged by rememberUpdatedState(onSpanChanged)

    Box(
        modifier = modifier
            .width(24.dp)
            .height(heightDp.dp)
            .semantics {
                contentDescription = "Drag horizontally to resize panel width"
            }
            .pointerInput(widgetId, resizeThresholdPx) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumulatedDragX = 0f
                        toggledDuringGesture = false
                        latestOnResizingChanged(true)
                    },
                    onDragEnd = {
                        accumulatedDragX = 0f
                        toggledDuringGesture = false
                        latestOnResizingChanged(false)
                    },
                    onDragCancel = {
                        accumulatedDragX = 0f
                        toggledDuringGesture = false
                        latestOnResizingChanged(false)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedDragX += dragAmount
                        if (!toggledDuringGesture) {
                            val span = latestGetCurrentSpan()
                            if (span == SPAN_FULL && accumulatedDragX <= -resizeThresholdPx) {
                                toggledDuringGesture = true
                                latestOnSpanChanged(SPAN_HALF)
                            } else if (span == SPAN_HALF && accumulatedDragX >= resizeThresholdPx) {
                                toggledDuringGesture = true
                                latestOnSpanChanged(SPAN_FULL)
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .padding(end = 2.dp)
                .width(if (isResizing) 12.dp else 10.dp)
                .height(44.dp)
                .clip(CircleShape)
                .background(
                    if (isResizing) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.78f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(if (isResizing) 4.dp else 3.dp)
                    .height(26.dp)
                    .clip(CircleShape)
                    .background(
                        if (isResizing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        }
                    )
            )
        }
    }
}

@Composable
private fun UnavailablePanelPlaceholder(
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.BrokenImage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Panel unavailable",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        TextButton(onClick = onRemove) {
            Text(text = "Remove")
        }
    }
}

private data class PanelProviderUiItem(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appName: String,
    val icon: ImageBitmap?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelPickerBottomSheet(
    widgetHostController: WidgetHostController,
    onDismiss: () -> Unit,
    onProviderSelected: (AppWidgetProviderInfo) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }

    val providersState by produceState<List<PanelProviderUiItem>?>(
        initialValue = null,
        key1 = widgetHostController
    ) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val densityDpi = context.resources.displayMetrics.densityDpi
            widgetHostController.getInstalledProviders().map { provider ->
                val panelLabel = try {
                    provider.loadLabel(pm)?.toString().orEmpty()
                } catch (_: Exception) {
                    ""
                }.ifBlank { provider.provider?.shortClassName ?: "Panel" }

                val appName = try {
                    val pkg = provider.provider?.packageName
                    if (pkg != null) {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    } else {
                        ""
                    }
                } catch (_: Exception) {
                    provider.provider?.packageName.orEmpty()
                }

                val icon = try {
                    provider.loadIcon(context, densityDpi)
                        ?.toBitmap(width = 96, height = 96)
                        ?.asImageBitmap()
                } catch (_: Exception) {
                    null
                }

                PanelProviderUiItem(
                    info = provider,
                    label = panelLabel,
                    appName = appName,
                    icon = icon
                )
            }
        }
    }

    val filteredProviders = remember(providersState, searchQuery) {
        val list = providersState.orEmpty()
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            list
        } else {
            list.filter { item ->
                item.label.contains(query, ignoreCase = true) ||
                    item.appName.contains(query, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 580.dp)
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "Add Panel",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search panels...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            when {
                providersState == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                filteredProviders.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "No panels available on this device."
                            } else {
                                "No matching panels found."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = filteredProviders,
                            key = { index, item ->
                                "${item.info.provider?.flattenToShortString() ?: "panel"}#$index"
                            }
                        ) { _, item ->
                            PanelPickerRow(
                                item = item,
                                onClick = { onProviderSelected(item.info) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelPickerRow(
    item: PanelProviderUiItem,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (item.icon != null) {
                    Image(
                        bitmap = item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(34.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.appName.isNotBlank() && !item.appName.equals(item.label, ignoreCase = true)) {
                    Text(
                        text = item.appName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add panel",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun applyWidgetSize(
    hostView: AppWidgetHostView,
    widthDp: Int,
    heightDp: Int
) {
    val safeWidth = widthDp.coerceAtLeast(80)
    val safeHeight = heightDp.coerceAtLeast(MIN_PANEL_HEIGHT_DP)
    val options = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, safeWidth)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, safeWidth)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, safeHeight)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, safeHeight)
    }
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hostView.updateAppWidgetSize(
                options,
                listOf(SizeF(safeWidth.toFloat(), safeHeight.toFloat()))
            )
        } else {
            hostView.updateAppWidgetOptions(options)
        }
    } catch (_: Exception) {
        // Guard against IPC errors from unresponsive panel providers.
    }
}
