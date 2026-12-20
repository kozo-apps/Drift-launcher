package com.madebykozo.driftlauncher.model

enum class ThemeMode { AMOLED_DARK, LIGHT, SYSTEM }

enum class ChallengeType { MATH, CODING_MCQ, RANDOM }

enum class MorphBarMode { SEARCH_ICON, ADD_WIDGET_PILL, ADD_WIDGET_CIRCLE, SEARCH_INPUT }

data class AppInfo(
    val packageName: String,
    val label: String,
    val activityName: String
)

data class SavedWidget(
    val appWidgetId: Int,
    val orderIndex: Int,
    val heightDp: Int = 180
)

data class LauncherSettings(
    val themeMode: ThemeMode = ThemeMode.AMOLED_DARK,
    val aggressiveness: Float = 0.5f,
    val homePackages: List<String> = emptyList(),
    val essentialPackages: List<String> = emptyList(),
    val restrictedPackages: Set<String> = emptySet(),
    val challengeType: ChallengeType = ChallengeType.RANDOM,
    val savedWidgets: List<SavedWidget> = emptyList()
)

sealed interface ChallengeQuestion

data class MathQuestion(
    val prompt: String,
    val answer: Int
) : ChallengeQuestion

data class CodingMcqQuestion(
    val snippet: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int
) : ChallengeQuestion
