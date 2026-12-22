package com.madebykozo.driftlauncher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.madebykozo.driftlauncher.model.ChallengeType
import com.madebykozo.driftlauncher.model.LauncherSettings
import com.madebykozo.driftlauncher.model.SavedWidget
import com.madebykozo.driftlauncher.model.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private const val DATASTORE_NAME = "drift_launcher_prefs"

private val Context.driftLauncherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DATASTORE_NAME
)

class LauncherPreferences(private val context: Context) {

    private val dataStore: DataStore<Preferences> = context.applicationContext.driftLauncherDataStore

    val settingsFlow: Flow<LauncherSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            LauncherSettings(
                themeMode = parseThemeMode(prefs[KEY_THEME_MODE]),
                aggressiveness = (prefs[KEY_AGGRESSIVENESS] ?: DEFAULT_AGGRESSIVENESS)
                    .coerceIn(0f, 1f),
                homePackages = decodePackageList(prefs[KEY_HOME_PACKAGES], MAX_HOME_APPS),
                essentialPackages = decodePackageList(
                    prefs[KEY_ESSENTIAL_PACKAGES],
                    MAX_ESSENTIAL_APPS
                ),
                restrictedPackages = (prefs[KEY_RESTRICTED_PACKAGES] ?: emptySet())
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toSet(),
                challengeType = parseChallengeType(prefs[KEY_CHALLENGE_TYPE]),
                savedWidgets = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS]),
                isFullScreen = prefs[KEY_IS_FULL_SCREEN] ?: DEFAULT_IS_FULL_SCREEN,
                monochromeIcons = prefs[KEY_MONOCHROME_ICONS] ?: DEFAULT_MONOCHROME_ICONS,
                cachedImeHeightDp = (prefs[KEY_CACHED_IME_HEIGHT_DP] ?: DEFAULT_CACHED_IME_HEIGHT_DP)
                    .coerceIn(MIN_CACHED_IME_HEIGHT_DP, MAX_CACHED_IME_HEIGHT_DP),
                cachedImeHeightPx = (prefs[KEY_CACHED_IME_HEIGHT_PX] ?: DEFAULT_CACHED_IME_HEIGHT_PX)
                    .coerceIn(MIN_CACHED_IME_HEIGHT_PX, MAX_CACHED_IME_HEIGHT_PX)
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setAggressiveness(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        dataStore.edit { prefs ->
            prefs[KEY_AGGRESSIVENESS] = clamped
        }
    }

    suspend fun setHomePackages(packages: List<String>) {
        val encoded = encodePackageList(packages, MAX_HOME_APPS)
        dataStore.edit { prefs ->
            prefs[KEY_HOME_PACKAGES] = encoded
        }
    }

    suspend fun addHomePackage(packageName: String): Boolean {
        val normalized = packageName.trim()
        if (normalized.isBlank()) return false

        var result = false
        dataStore.edit { prefs ->
            val current = decodePackageList(prefs[KEY_HOME_PACKAGES], MAX_HOME_APPS)
            if (normalized in current) {
                result = true
            } else if (current.size >= MAX_HOME_APPS) {
                result = false
            } else {
                prefs[KEY_HOME_PACKAGES] = encodePackageList(current + normalized, MAX_HOME_APPS)
                result = true
            }
        }
        return result
    }

    suspend fun removeHomePackage(packageName: String) {
        val normalized = packageName.trim()
        if (normalized.isBlank()) return

        dataStore.edit { prefs ->
            val updated = decodePackageList(prefs[KEY_HOME_PACKAGES], MAX_HOME_APPS)
                .filterNot { it == normalized }
            prefs[KEY_HOME_PACKAGES] = encodePackageList(updated, MAX_HOME_APPS)
        }
    }

    suspend fun setEssentialPackages(packages: List<String>) {
        val encoded = encodePackageList(packages, MAX_ESSENTIAL_APPS)
        dataStore.edit { prefs ->
            prefs[KEY_ESSENTIAL_PACKAGES] = encoded
        }
    }

    suspend fun setEssentialPackageAt(index: Int, packageName: String) {
        if (index !in 0 until MAX_ESSENTIAL_APPS) return
        val normalized = packageName.trim()
        if (normalized.isBlank()) return

        dataStore.edit { prefs ->
            val current = decodePackageList(
                prefs[KEY_ESSENTIAL_PACKAGES],
                MAX_ESSENTIAL_APPS
            ).toMutableList()
            val existingIndex = current.indexOf(normalized)

            if (existingIndex == index) {
                return@edit
            }

            if (existingIndex >= 0) {
                if (index < current.size) {
                    val displaced = current[index]
                    current[index] = normalized
                    current[existingIndex] = displaced
                } else {
                    current.removeAt(existingIndex)
                    current.add(normalized)
                }
            } else {
                if (index < current.size) {
                    current[index] = normalized
                } else {
                    current.add(normalized)
                }
            }

            prefs[KEY_ESSENTIAL_PACKAGES] = encodePackageList(current, MAX_ESSENTIAL_APPS)
        }
    }

    suspend fun toggleRestrictedPackage(packageName: String) {
        val normalized = packageName.trim()
        if (normalized.isBlank()) return

        dataStore.edit { prefs ->
            val updated = (prefs[KEY_RESTRICTED_PACKAGES] ?: emptySet())
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toMutableSet()
            if (!updated.add(normalized)) {
                updated.remove(normalized)
            }
            prefs[KEY_RESTRICTED_PACKAGES] = updated
        }
    }

    suspend fun setRestrictedPackages(packages: Set<String>) {
        val normalized = packages
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        dataStore.edit { prefs ->
            prefs[KEY_RESTRICTED_PACKAGES] = normalized
        }
    }

    suspend fun pruneRemovedPackage(packageName: String) {
        val normalized = packageName.trim()
        if (normalized.isBlank()) return

        dataStore.edit { prefs ->
            val currentHome = decodePackageList(prefs[KEY_HOME_PACKAGES], MAX_HOME_APPS)
            val prunedHome = prunePackageList(currentHome, normalized)
            if (prunedHome != currentHome) {
                prefs[KEY_HOME_PACKAGES] = encodePackageList(prunedHome, MAX_HOME_APPS)
            }

            val currentEssential = decodePackageList(
                prefs[KEY_ESSENTIAL_PACKAGES],
                MAX_ESSENTIAL_APPS
            )
            val prunedEssential = prunePackageList(currentEssential, normalized)
            if (prunedEssential != currentEssential) {
                prefs[KEY_ESSENTIAL_PACKAGES] = encodePackageList(
                    prunedEssential,
                    MAX_ESSENTIAL_APPS
                )
            }

            val currentRestricted = (prefs[KEY_RESTRICTED_PACKAGES] ?: emptySet())
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
            val prunedRestricted = prunePackageSet(currentRestricted, normalized)
            if (prunedRestricted != currentRestricted) {
                prefs[KEY_RESTRICTED_PACKAGES] = prunedRestricted
            }
        }
    }

    suspend fun pruneMissingPackages(installedPackages: Set<String>) {
        val normalizedInstalled = installedPackages
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        if (normalizedInstalled.isEmpty()) return

        dataStore.edit { prefs ->
            val currentHome = decodePackageList(prefs[KEY_HOME_PACKAGES], MAX_HOME_APPS)
            val prunedHome = pruneMissingFromList(currentHome, normalizedInstalled)
            if (prunedHome != currentHome) {
                prefs[KEY_HOME_PACKAGES] = encodePackageList(prunedHome, MAX_HOME_APPS)
            }

            val currentEssential = decodePackageList(
                prefs[KEY_ESSENTIAL_PACKAGES],
                MAX_ESSENTIAL_APPS
            )
            val prunedEssential = pruneMissingFromList(currentEssential, normalizedInstalled)
            if (prunedEssential != currentEssential) {
                prefs[KEY_ESSENTIAL_PACKAGES] = encodePackageList(
                    prunedEssential,
                    MAX_ESSENTIAL_APPS
                )
            }

            val currentRestricted = (prefs[KEY_RESTRICTED_PACKAGES] ?: emptySet())
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
            val prunedRestricted = pruneMissingFromSet(currentRestricted, normalizedInstalled)
            if (prunedRestricted != currentRestricted) {
                prefs[KEY_RESTRICTED_PACKAGES] = prunedRestricted
            }
        }
    }

    suspend fun setChallengeType(type: ChallengeType) {
        dataStore.edit { prefs ->
            prefs[KEY_CHALLENGE_TYPE] = type.name
        }
    }

    suspend fun setFullScreen(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_IS_FULL_SCREEN] = enabled
        }
    }

    suspend fun setMonochromeIcons(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MONOCHROME_ICONS] = enabled
        }
    }

    suspend fun setCachedImeHeightDp(heightDp: Int) {
        val clamped = heightDp.coerceIn(MIN_CACHED_IME_HEIGHT_DP, MAX_CACHED_IME_HEIGHT_DP)
        dataStore.edit { prefs ->
            prefs[KEY_CACHED_IME_HEIGHT_DP] = clamped
        }
    }

    suspend fun setCachedImeHeightPx(heightPx: Int) {
        val clamped = heightPx.coerceIn(MIN_CACHED_IME_HEIGHT_PX, MAX_CACHED_IME_HEIGHT_PX)
        dataStore.edit { prefs ->
            prefs[KEY_CACHED_IME_HEIGHT_PX] = clamped
        }
    }

    suspend fun setSavedWidgets(widgets: List<SavedWidget>) {
        val encoded = encodeSavedWidgets(widgets)
        dataStore.edit { prefs ->
            prefs[KEY_SAVED_WIDGETS] = encoded
        }
    }

    suspend fun addSavedWidget(
        appWidgetId: Int,
        heightDp: Int = DEFAULT_WIDGET_HEIGHT_DP,
        spanColumns: Int = DEFAULT_WIDGET_SPAN_COLUMNS
    ) {
        val clampedHeight = heightDp.coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
        val clampedSpan = spanColumns.coerceIn(MIN_WIDGET_SPAN_COLUMNS, MAX_WIDGET_SPAN_COLUMNS)
        dataStore.edit { prefs ->
            val current = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS]).toMutableList()
            val existingIndex = current.indexOfFirst { it.appWidgetId == appWidgetId }
            if (existingIndex >= 0) {
                current[existingIndex] = current[existingIndex].copy(
                    heightDp = clampedHeight,
                    spanColumns = clampedSpan
                )
            } else {
                val nextOrder = (current.maxOfOrNull { it.orderIndex } ?: -1) + 1
                current.add(
                    SavedWidget(
                        appWidgetId = appWidgetId,
                        orderIndex = nextOrder,
                        heightDp = clampedHeight,
                        spanColumns = clampedSpan
                    )
                )
            }
            prefs[KEY_SAVED_WIDGETS] = encodeSavedWidgets(current)
        }
    }

    suspend fun removeSavedWidget(appWidgetId: Int) {
        dataStore.edit { prefs ->
            val updated = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS])
                .filterNot { it.appWidgetId == appWidgetId }
                .mapIndexed { index, widget -> widget.copy(orderIndex = index) }
            prefs[KEY_SAVED_WIDGETS] = encodeSavedWidgets(updated)
        }
    }

    suspend fun updateWidgetHeight(appWidgetId: Int, heightDp: Int) {
        val clampedHeight = heightDp.coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
        dataStore.edit { prefs ->
            val updated = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS]).map { widget ->
                if (widget.appWidgetId == appWidgetId) {
                    widget.copy(heightDp = clampedHeight)
                } else {
                    widget
                }
            }
            prefs[KEY_SAVED_WIDGETS] = encodeSavedWidgets(updated)
        }
    }

    suspend fun updateWidgetSpan(appWidgetId: Int, spanColumns: Int) {
        val clampedSpan = spanColumns.coerceIn(MIN_WIDGET_SPAN_COLUMNS, MAX_WIDGET_SPAN_COLUMNS)
        dataStore.edit { prefs ->
            val updated = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS]).map { widget ->
                if (widget.appWidgetId == appWidgetId) {
                    widget.copy(spanColumns = clampedSpan)
                } else {
                    widget
                }
            }
            prefs[KEY_SAVED_WIDGETS] = encodeSavedWidgets(updated)
        }
    }

    suspend fun reorderWidgets(orderedIds: List<Int>) {
        dataStore.edit { prefs ->
            val current = decodeSavedWidgets(prefs[KEY_SAVED_WIDGETS])
            val byId = current.associateBy { it.appWidgetId }
            val seen = HashSet<Int>(current.size)
            val reordered = ArrayList<SavedWidget>(current.size)

            for (id in orderedIds) {
                val widget = byId[id]
                if (widget != null && seen.add(id)) {
                    reordered.add(widget)
                }
            }
            for (widget in current) {
                if (seen.add(widget.appWidgetId)) {
                    reordered.add(widget)
                }
            }

            val reindexed = reordered.mapIndexed { index, widget ->
                widget.copy(orderIndex = index)
            }
            prefs[KEY_SAVED_WIDGETS] = encodeSavedWidgets(reindexed)
        }
    }

    private fun parseChallengeType(raw: String?): ChallengeType {
        return ChallengeType.entries.firstOrNull { it.name == raw } ?: ChallengeType.RANDOM
    }

    private fun decodePackageList(raw: String?, maxCount: Int): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(maxCount)
            .toList()
    }

    private fun encodePackageList(packages: List<String>, maxCount: Int): String {
        return packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(maxCount)
            .joinToString(separator = "\n")
    }

    private fun decodeSavedWidgets(raw: String?): List<SavedWidget> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(';')
            .mapNotNull { entry ->
                val parts = entry.trim().split(':')
                if (parts.size < 2) return@mapNotNull null
                val appWidgetId = parts[0].toIntOrNull() ?: return@mapNotNull null
                val orderIndex = parts[1].toIntOrNull() ?: return@mapNotNull null
                val heightDp = (parts.getOrNull(2)?.toIntOrNull() ?: DEFAULT_WIDGET_HEIGHT_DP)
                    .coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
                val spanColumns = (parts.getOrNull(3)?.toIntOrNull() ?: DEFAULT_WIDGET_SPAN_COLUMNS)
                    .coerceIn(MIN_WIDGET_SPAN_COLUMNS, MAX_WIDGET_SPAN_COLUMNS)
                SavedWidget(
                    appWidgetId = appWidgetId,
                    orderIndex = orderIndex,
                    heightDp = heightDp,
                    spanColumns = spanColumns
                )
            }
            .distinctBy { it.appWidgetId }
            .sortedBy { it.orderIndex }
    }

    private fun encodeSavedWidgets(widgets: List<SavedWidget>): String {
        return widgets
            .distinctBy { it.appWidgetId }
            .sortedBy { it.orderIndex }
            .joinToString(separator = ";") { widget ->
                val height = widget.heightDp.coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)
                val span = widget.spanColumns.coerceIn(
                    MIN_WIDGET_SPAN_COLUMNS,
                    MAX_WIDGET_SPAN_COLUMNS
                )
                "${widget.appWidgetId}:${widget.orderIndex}:$height:$span"
            }
    }

    companion object {
        const val MAX_HOME_APPS = 6
        const val MAX_ESSENTIAL_APPS = 3

        private const val LEGACY_THEME_MODE_AMOLED_DARK = "AMOLED_DARK"
        private const val DEFAULT_AGGRESSIVENESS = 0.5f
        private const val DEFAULT_IS_FULL_SCREEN = true
        private const val DEFAULT_MONOCHROME_ICONS = false
        private const val DEFAULT_CACHED_IME_HEIGHT_DP = 300
        private const val MIN_CACHED_IME_HEIGHT_DP = 180
        private const val MAX_CACHED_IME_HEIGHT_DP = 480
        private const val DEFAULT_CACHED_IME_HEIGHT_PX = 0
        private const val MIN_CACHED_IME_HEIGHT_PX = 0
        private const val MAX_CACHED_IME_HEIGHT_PX = 2400
        private const val DEFAULT_WIDGET_HEIGHT_DP = 180
        private const val MIN_WIDGET_HEIGHT_DP = 100
        private const val MAX_WIDGET_HEIGHT_DP = 600
        private const val DEFAULT_WIDGET_SPAN_COLUMNS = 2
        private const val MIN_WIDGET_SPAN_COLUMNS = 1
        private const val MAX_WIDGET_SPAN_COLUMNS = 2

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_AGGRESSIVENESS = floatPreferencesKey("aggressiveness")
        private val KEY_HOME_PACKAGES = stringPreferencesKey("home_packages")
        private val KEY_ESSENTIAL_PACKAGES = stringPreferencesKey("essential_packages")
        private val KEY_RESTRICTED_PACKAGES = stringSetPreferencesKey("restricted_packages")
        private val KEY_CHALLENGE_TYPE = stringPreferencesKey("challenge_type")
        private val KEY_SAVED_WIDGETS = stringPreferencesKey("saved_widgets")
        private val KEY_IS_FULL_SCREEN = booleanPreferencesKey("is_full_screen")
        private val KEY_MONOCHROME_ICONS = booleanPreferencesKey("monochrome_icons")
        private val KEY_CACHED_IME_HEIGHT_DP = intPreferencesKey("cached_ime_height_dp")
        private val KEY_CACHED_IME_HEIGHT_PX = intPreferencesKey("cached_ime_height_px")

        internal fun parseThemeMode(raw: String?): ThemeMode {
            val normalized = raw?.trim()
            return when (normalized) {
                LEGACY_THEME_MODE_AMOLED_DARK -> ThemeMode.DARK
                else -> ThemeMode.entries.firstOrNull { it.name == normalized } ?: ThemeMode.DARK
            }
        }

        internal fun prunePackageList(list: List<String>, removedPackage: String): List<String> {
            val normalized = removedPackage.trim()
            if (normalized.isBlank()) return list
            return list.filterNot { it.trim() == normalized }
        }

        internal fun prunePackageSet(set: Set<String>, removedPackage: String): Set<String> {
            val normalized = removedPackage.trim()
            if (normalized.isBlank()) return set
            return set.filterNotTo(LinkedHashSet(set.size)) { it.trim() == normalized }
        }

        internal fun pruneMissingFromList(
            list: List<String>,
            installedPackages: Set<String>
        ): List<String> {
            if (installedPackages.isEmpty()) return list
            return list.filter { it.trim() in installedPackages }
        }

        internal fun pruneMissingFromSet(
            set: Set<String>,
            installedPackages: Set<String>
        ): Set<String> {
            if (installedPackages.isEmpty()) return set
            return set.filterTo(LinkedHashSet(set.size)) { it.trim() in installedPackages }
        }
    }
}
