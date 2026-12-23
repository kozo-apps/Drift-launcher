package com.madebykozo.driftlauncher.model

import androidx.compose.runtime.Immutable

const val GRID_SPACING_DP: Int = 48

enum class ThemeMode { DARK, LIGHT, SYSTEM }

enum class ChallengeType { MATH, CODING_MCQ, RANDOM }

enum class MorphBarMode { SEARCH_ICON, ADD_WIDGET_PILL, ADD_WIDGET_CIRCLE, SEARCH_INPUT }

enum class TopPillMode { STATUS, PANEL_EDIT, SETTINGS, HIDDEN }

enum class HomePinResult { ADDED, REMOVED, FULL }

enum class SearchMode { NORMAL, UNINSTALL }

@Immutable
data class StatusSnapshot(
    val timeText: String,
    val batteryPercent: Int,
    val notificationCount: Int
)

@Immutable
data class AppInfo(
    val packageName: String,
    val label: String,
    val activityName: String
)

@Immutable
data class SavedWidget(
    val appWidgetId: Int,
    val orderIndex: Int,
    val heightDp: Int = 180,
    val spanColumns: Int = 2
)

@Immutable
data class LauncherSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val aggressiveness: Float = 0.5f,
    val homePackages: List<String> = emptyList(),
    val essentialPackages: List<String> = emptyList(),
    val restrictedPackages: Set<String> = emptySet(),
    val challengeType: ChallengeType = ChallengeType.RANDOM,
    val savedWidgets: List<SavedWidget> = emptyList(),
    val isFullScreen: Boolean = true,
    val monochromeIcons: Boolean = false,
    val cachedImeHeightDp: Int = 300,
    val cachedImeHeightPx: Int = 0
)

@Immutable
data class GridAppState(
    val packageName: String,
    val gridCol: Int,
    val gridRow: Int,
    val currentX: Float,
    val currentY: Float,
    val isMoving: Boolean = false,
    val isHeld: Boolean = false,
    val evasionCooldownMs: Long = 0L,
    val shakeTrigger: Long = 0L
)

@Immutable
data class NavBarDriftState(
    val searchCenterX: Float,
    val pillCenterX: Float,
    val searchWidth: Float,
    val pillWidth: Float,
    val isMoving: Boolean = false,
    val searchOnLeft: Boolean = true
)

@Immutable
sealed interface ChallengeQuestion

@Immutable
data class MathQuestion(
    val prompt: String,
    val answer: Int
) : ChallengeQuestion

@Immutable
data class CodingMcqQuestion(
    val snippet: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int
) : ChallengeQuestion

@Immutable
data class ImmutableListHolder<T>(
    val items: List<T> = emptyList()
)

@Immutable
data class ImmutableMapHolder<K, V>(
    val entries: Map<K, V> = emptyMap()
)
