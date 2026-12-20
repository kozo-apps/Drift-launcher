package com.madebykozo.driftlauncher.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.domain.SearchWavyMotion
import com.madebykozo.driftlauncher.model.AppInfo
import com.madebykozo.driftlauncher.ui.theme.ExpressiveAppIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val SEARCH_ICON_SIZE = 56.dp
private const val FEEDBACK_DURATION_MS = 2000L

@Composable
fun SearchScreen(
    allApps: List<AppInfo>,
    homePackages: List<String>,
    searchQuery: String,
    getAppIcon: (String) -> ImageBitmap?,
    onAppTap: (AppInfo) -> Unit,
    onAppLongPressAddToHome: (AppInfo) -> Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { SearchWavyMotion.MAX_RADIUS_DP.dp.toPx() }

    val trimmedQuery = searchQuery.trim()
    val filteredApps = remember(allApps, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            allApps
        } else {
            allApps.filter { app ->
                app.label.contains(trimmedQuery, ignoreCase = true) ||
                    app.packageName.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }
    val homePackageSet = remember(homePackages) { homePackages.toSet() }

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

    val bottomClearanceInsets = WindowInsets.navigationBars
        .union(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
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
                        text = if (trimmedQuery.isEmpty()) "All Apps" else "Search Results",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    val countText = if (trimmedQuery.isEmpty()) {
                        "${filteredApps.size} installed · hold to pin"
                    } else {
                        val noun = if (filteredApps.size == 1) "match" else "matches"
                        "${filteredApps.size} $noun"
                    }
                    Text(
                        text = countText,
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

            if (filteredApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(bottomClearanceInsets)
                        .padding(start = 32.dp, end = 32.dp, bottom = 88.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (trimmedQuery.isEmpty()) {
                            "No launchable apps found"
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
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(
                        items = filteredApps,
                        key = { _, app -> app.packageName }
                    ) { index, app ->
                        val isPinnedToHome = app.packageName in homePackageSet
                        SearchAppGridItem(
                            app = app,
                            index = index,
                            isPinnedToHome = isPinnedToHome,
                            icon = getAppIcon(app.packageName),
                            maxRadiusPx = maxRadiusPx,
                            timeSecondsProvider = { timeSeconds },
                            onClick = { onAppTap(app) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (isPinnedToHome) {
                                    showFeedback("${app.label} is already on Home")
                                } else {
                                    val added = onAppLongPressAddToHome(app)
                                    if (added) {
                                        showFeedback("Added ${app.label} to Home")
                                    } else {
                                        showFeedback("Home is full (max 6 apps)")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Floating feedback pill positioned above the persistent white MorphingActionBar
        AnimatedVisibility(
            visible = feedbackMessage != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(bottomClearanceInsets)
                .padding(bottom = 84.dp, start = 24.dp, end = 24.dp)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchAppGridItem(
    app: AppInfo,
    index: Int,
    isPinnedToHome: Boolean,
    icon: ImageBitmap?,
    maxRadiusPx: Float,
    timeSecondsProvider: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val itemShape = RoundedCornerShape(18.dp)
    val seed = remember(app.packageName) { app.packageName.hashCode() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .semantics {
                contentDescription = if (isPinnedToHome) {
                    "${app.label}, pinned to Home"
                } else {
                    app.label
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(SEARCH_ICON_SIZE + 8.dp)
                .graphicsLayer {
                    val offset = SearchWavyMotion.computeOffset(
                        index = index,
                        timeSeconds = timeSecondsProvider(),
                        maxRadiusPx = maxRadiusPx,
                        seed = seed
                    )
                    translationX = offset.dx
                    translationY = offset.dy
                }
        ) {
            ExpressiveAppIcon(
                icon = icon,
                label = app.label,
                shapeIndex = index,
                size = SEARCH_ICON_SIZE
            )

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
    }
}
