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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.madebykozo.driftlauncher.model.SavedWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MIN_WIDGET_HEIGHT_DP = 120
private const val MAX_WIDGET_HEIGHT_DP = 520
private const val WIDGET_HEIGHT_STEP_DP = 40
private val BOTTOM_MORPH_BAR_CLEARANCE = 128.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPage(
    savedWidgets: List<SavedWidget>,
    widgetHostController: WidgetHostController,
    showWidgetPicker: Boolean,
    onDismissWidgetPicker: () -> Unit,
    onWidgetAdded: (Int) -> Unit,
    onWidgetRemoved: (Int) -> Unit,
    onWidgetHeightChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingWidgetId by rememberSaveable {
        mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
    }
    var isEditing by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(savedWidgets.isEmpty()) {
        if (savedWidgets.isEmpty()) {
            isEditing = false
        }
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

    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    val bottomNavPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val orderedWidgets = remember(savedWidgets) {
        savedWidgets.sortedBy { it.orderIndex }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        if (orderedWidgets.isEmpty()) {
            EmptyWidgetCanvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = topInsets.calculateTopPadding() + 24.dp,
                        bottom = bottomNavPadding + BOTTOM_MORPH_BAR_CLEARANCE,
                        start = 32.dp,
                        end = 32.dp
                    )
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInsets.calculateTopPadding())
            ) {
                WidgetPageHeader(
                    isEditing = isEditing,
                    onToggleEditing = { isEditing = !isEditing },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = bottomNavPadding + BOTTOM_MORPH_BAR_CLEARANCE
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(
                        items = orderedWidgets,
                        key = { it.appWidgetId }
                    ) { widget ->
                        WidgetCard(
                            widget = widget,
                            widgetHostController = widgetHostController,
                            isEditing = isEditing,
                            onShrink = {
                                val nextHeight = (widget.heightDp - WIDGET_HEIGHT_STEP_DP)
                                    .coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
                                if (nextHeight != widget.heightDp) {
                                    onWidgetHeightChanged(widget.appWidgetId, nextHeight)
                                }
                            },
                            onGrow = {
                                val nextHeight = (widget.heightDp + WIDGET_HEIGHT_STEP_DP)
                                    .coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
                                if (nextHeight != widget.heightDp) {
                                    onWidgetHeightChanged(widget.appWidgetId, nextHeight)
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
        WidgetPickerBottomSheet(
            widgetHostController = widgetHostController,
            onDismiss = onDismissWidgetPicker,
            onProviderSelected = ::handleProviderSelected
        )
    }
}

@Composable
private fun EmptyWidgetCanvas(modifier: Modifier = Modifier) {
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
                text = "A calm space for widgets",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Text(
                text = "Tap Add Widget below to place what matters here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WidgetPageHeader(
    isEditing: Boolean,
    onToggleEditing: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Widgets",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground
        )

        FilledTonalButton(
            onClick = onToggleEditing,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Edit,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isEditing) "Done" else "Edit",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

private class AppliedWidgetSizeHolder {
    var widthDp: Int = -1
    var heightDp: Int = -1
}

@Composable
private fun WidgetCard(
    widget: SavedWidget,
    widgetHostController: WidgetHostController,
    isEditing: Boolean,
    onShrink: () -> Unit,
    onGrow: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val providerInfo = remember(widget.appWidgetId) {
        widgetHostController.getProviderInfo(widget.appWidgetId)
    }
    val widgetLabel = remember(providerInfo) {
        try {
            providerInfo?.loadLabel(context.packageManager)?.toString()
        } catch (_: Exception) {
            null
        } ?: "Widget"
    }
    val appliedSize = remember(widget.appWidgetId) { AppliedWidgetSizeHolder() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = isEditing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = widgetLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${widget.heightDp} dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onShrink,
                            enabled = widget.heightDp > MIN_WIDGET_HEIGHT_DP,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = "Decrease widget height",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onGrow,
                            enabled = widget.heightDp < MAX_WIDGET_HEIGHT_DP,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Increase widget height",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onRemove,
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove widget",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (providerInfo == null) {
                UnavailableWidgetPlaceholder(
                    onRemove = onRemove,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .clip(RoundedCornerShape(18.dp))
                ) {
                    val widthDp = maxWidth.value.toInt().coerceAtLeast(120)
                    val targetHeightDp = widget.heightDp.coerceIn(
                        MIN_WIDGET_HEIGHT_DP,
                        MAX_WIDGET_HEIGHT_DP
                    )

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
            }
        }
    }
}

@Composable
private fun UnavailableWidgetPlaceholder(
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Widget unavailable",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onRemove) {
            Text(text = "Remove")
        }
    }
}

private data class WidgetProviderUiItem(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appName: String,
    val icon: ImageBitmap?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetPickerBottomSheet(
    widgetHostController: WidgetHostController,
    onDismiss: () -> Unit,
    onProviderSelected: (AppWidgetProviderInfo) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }

    val providersState by produceState<List<WidgetProviderUiItem>?>(
        initialValue = null,
        key1 = widgetHostController
    ) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val densityDpi = context.resources.displayMetrics.densityDpi
            widgetHostController.getInstalledProviders().map { provider ->
                val widgetLabel = try {
                    provider.loadLabel(pm)?.toString().orEmpty()
                } catch (_: Exception) {
                    ""
                }.ifBlank { provider.provider?.shortClassName ?: "Widget" }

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

                WidgetProviderUiItem(
                    info = provider,
                    label = widgetLabel,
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
                text = "Add Widget",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search widgets or apps") },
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
                                "No widgets available on this device."
                            } else {
                                "No matching widgets found."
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
                                "${item.info.provider?.flattenToShortString() ?: "widget"}#$index"
                            }
                        ) { _, item ->
                            WidgetPickerRow(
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
private fun WidgetPickerRow(
    item: WidgetProviderUiItem,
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
                contentDescription = "Add widget",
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
    val safeWidth = widthDp.coerceAtLeast(100)
    val safeHeight = heightDp.coerceAtLeast(MIN_WIDGET_HEIGHT_DP)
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
            @Suppress("DEPRECATION")
            hostView.updateAppWidgetSize(
                options,
                safeWidth,
                safeHeight,
                safeWidth,
                safeHeight
            )
        }
    } catch (_: Exception) {
        // Guard against IPC errors from unresponsive widget providers.
    }
}
