# Drift Launcher — Agent & Architecture Invariants

Drift Launcher is a minimalist, intentional Android home launcher built with Kotlin, Jetpack Compose, and Material 3.

## Hard Invariants (DO NOT BREAK)

### Identity & Versioning
- **`applicationId`**: `com.madebykozo.driftlauncher` — **never change** (breaking this breaks Android package identity and upgrades).
- **`namespace`**: `com.madebykozo.driftlauncher`
- **`versionCode`**: `8` for `v0.1.0-beta.1` (started at `1`; **strictly increment by `+1`** on every release).
- **`versionName`**: `"0.1.0-beta.1"` for this release (semantic versioning; `-alpha`, `-beta`, `-rc` suffixes are treated as prereleases by CI).

### SDK & Toolchain Targets
- **`minSdk = 26`** — do not lower or raise without an explicit user request.
- **`compileSdk = 36`**, **`targetSdk = 36`**
- **Java / Kotlin JVM target**: Java 17 (`JavaVersion.VERSION_17`, `JvmTarget.JVM_17`).
- **Gradle wrapper**: `8.13` (`./gradlew`).
- **Pinned versions** live exclusively in `gradle/libs.versions.toml` (AGP `8.13.2`, Kotlin `2.2.21`, Compose BOM `2026.06.01`, `material3:1.5.0-alpha18`, `graphics-shapes:1.1.0`, `datastore-preferences:1.3.0`, `activity-compose:1.13.1`, `core-ktx:1.18.0`, `lifecycle-runtime-{ktx,compose}:2.10.0`, `junit:4.13.2`).

### DataStore Preferences Schema (Pinned)
- **Preferences file name**: `drift_launcher_prefs`
- **Pinned key names** (do not rename without a migration):
  - `theme_mode`
  - `aggressiveness`
  - `home_packages`
  - `essential_packages`
  - `restricted_packages`
  - `challenge_type`
  - `saved_widgets` (backward-compatible format: decodes legacy 3-field `appWidgetId:orderIndex:heightDp` with default `spanColumns = 2` and 4-field `appWidgetId:orderIndex:heightDp:spanColumns` with `spanColumns` clamped to `1..2`; encodes with 4 fields)
  - `is_full_screen` (boolean, default `true`)
  - `monochrome_icons` (boolean, default `false`)
  - `cached_ime_height_dp` (int, default `300`, clamped to `180..480`; fallback when `cached_ime_height_px == 0`)
  - `cached_ime_height_px` (int, default `0`, clamped to `0..2400`; exact pixel IME bottom inset with `cached_ime_height_dp` fallback when `0`)
- **`ThemeMode.DARK` migration rule**: Legacy stored `"AMOLED_DARK"` values (as well as unknown or null values) in `theme_mode` MUST map safely to `ThemeMode.DARK` on read without crashing or resetting user preferences.

### CI Metadata Schema (`meta.json`) (Pinned)
CI generates `dist/meta.json` directly from Gradle's `output-metadata.json` and cross-checks it against the built APK via `aapt2 dump badging`. Exact pinned schema:
```json
{
  "packageName": "com.madebykozo.driftlauncher",
  "versionCode": 8,
  "versionName": "0.1.0-beta.1",
  "buildType": "release"
}
```
Required top-level keys: `packageName` (string), `versionCode` (integer), `versionName` (string), `buildType` (string, `"release"`).

### Required `AndroidManifest.xml` Declarations
- Permissions:
  - `android.permission.QUERY_ALL_PACKAGES` with `tools:ignore="QueryAllPackagesPermission"`
  - `android.permission.PACKAGE_USAGE_STATS` with `tools:ignore="ProtectedPermissions"`
  - `android.permission.VIBRATE`
  - `android.permission.REQUEST_DELETE_PACKAGES`
- `MainActivity`:
  - `android:exported="true"`
  - `android:launchMode="singleTask"`
  - `android:clearTaskOnLaunch="true"`
  - `android:stateNotNeeded="true"`
  - `android:windowSoftInputMode="adjustResize"`
  - `<intent-filter>` with `action.MAIN` and categories `HOME`, `DEFAULT`, and `LAUNCHER`.
- `LauncherNotificationListener` (`service/LauncherNotificationListener.kt`):
  - Declared as `<service android:name=".service.LauncherNotificationListener" android:exported="false" android:label="@string/app_name" android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">` with `<action android:name="android.service.notification.NotificationListenerService" />`.
  - Counts active non-ongoing notifications (excluding `FLAG_GROUP_SUMMARY` and `FLAG_FOREGROUND_SERVICE`) and falls back safely to `0` on error or listener disconnect.

### Release APK Build, R8 Minification & Signing Policy
- CI (`.github/workflows/release-apk.yml`) runs `./gradlew testDebugUnitTest testReleaseUnitTest assembleRelease --stacktrace` using the `release` build type with R8 code minification (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`).
- **Release signing env var policy**: `app/build.gradle.kts` defines `signingConfigs.create("release")` reading `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` strictly from `System.getenv(...)` (never hardcoded or logged). `buildTypes.release` attaches `signingConfig = signingConfigs.getByName("release")` only when all four env vars are non-blank and `KEYSTORE_PATH` points to an existing file, keeping local unsigned builds/tests and PR checks without secrets working cleanly.
- **CI release signing enforcement**: Release triggers (`refs/tags/v*`, `workflow_dispatch`, and `push` to `main`) require GitHub Actions secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`; CI fails loudly if missing so unsigned releases are never published, verifies signed APKs via `apksigner verify --verbose`, and removes `$RUNNER_TEMP/release.keystore` in an `if: always()` step. Using a persistent release keystore enables in-place APK upgrades across releases.
- **R8 keep rules (`app/proguard-rules.pro`)**: Must preserve `MainActivity`, `LauncherNotificationListener`, `com.madebykozo.driftlauncher.model.**` (including enum `values()`, `valueOf(String)`, and `getEntries()` used for DataStore string serialization), `com.madebykozo.driftlauncher.haptics.**`, `androidx.datastore.**` / `androidx.datastore.preferences.**`, `android.appwidget.**` (`AppWidgetHost`, `AppWidgetProviderInfo`, `AppWidgetHostView`), `androidx.graphics.shapes.**`, Kotlin Coroutines service-loaded dispatchers, and `Parcelable`/`Serializable` contracts.
- **Compose compiler metrics (on-demand)**: Kotlin 2.2.21 enables Compose Strong Skipping by default; passing `-PcomposeCompilerReports=true` emits stability metrics and reports to `app/build/compose_compiler` without affecting standard builds.

### High-Refresh-Rate Display Mode Invariant
- `MainActivity` must request the highest supported display refresh rate matching the current physical display resolution (`Display.Mode` via `window.attributes.preferredDisplayModeId` and `preferredRefreshRate`) on high-refresh-rate devices (90Hz/120Hz+), guarded safely across API 26–36 so animations, physics glides, and touch gestures run natively at peak refresh rate rather than throttling to 60Hz.

### App Widget Binding Rule
- **NEVER** declare or request `android.permission.BIND_APPWIDGET` as a normal runtime permission. `BIND_APPWIDGET` is a signature/privileged permission unavailable to third-party launchers.
- Always allocate and bind widgets through `AppWidgetHost.allocateAppWidgetId()`, `AppWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, provider)`, and—when not yet allowed—launching the system consent intent `AppWidgetManager.ACTION_APPWIDGET_BIND` via Activity Result APIs.

---

## Shared Contracts

Core domain models live in `app/src/main/java/com/madebykozo/driftlauncher/model/Models.kt`:
- Constants: `GRID_SPACING_DP = 48` (single source of truth for sparse dot grid drawing and physics anchor snapping)
- Enums: `ThemeMode` (`DARK`, `LIGHT`, `SYSTEM`), `ChallengeType` (`MATH`, `CODING_MCQ`, `RANDOM`), `MorphBarMode` (`SEARCH_ICON`, `ADD_WIDGET_PILL`, `ADD_WIDGET_CIRCLE`, `SEARCH_INPUT`), `TopPillMode` (`STATUS`, `PANEL_EDIT`, `SETTINGS`, `HIDDEN`), `HomePinResult` (`ADDED`, `REMOVED`, `FULL`), `SearchMode` (`NORMAL`, `UNINSTALL`)
- Data classes: `StatusSnapshot`, `AppInfo`, `SavedWidget` (with `spanColumns: Int = 2`, `1` = half width, `2` = full width), `LauncherSettings` (with `isFullScreen: Boolean = true`, `monochromeIcons: Boolean = false`, `cachedImeHeightDp: Int = 300`, `cachedImeHeightPx: Int = 0`), `GridAppState`, `NavBarDriftState`
- Challenge hierarchy: `sealed interface ChallengeQuestion`, `MathQuestion`, `CodingMcqQuestion`

Hoisted pause-safe simulation-clock contract (`domain/FloatingPhysicsEngine.kt` & `domain/NavBarDriftController.kt`):
- Both controllers remain 100% pure Kotlin/JVM (zero `android.*` imports) and own an internal monotonic `simTimeMs: Long` clock plus a `paused: Boolean` flag (`setPaused(paused: Boolean)` / `isPaused(): Boolean`) instead of wall-clock `nowMs` timestamps.
- `step(deltaMs, ..., isPaused = this.paused)` advances `simTimeMs` by `0L` whenever `isPaused == true`, completely freezing live coordinates, in-flight transition progress, dwell countdowns, and evasion cooldowns so resuming after a long pause (Search open, Panel swipe, Settings, or backgrounding) never produces a wall-clock catch-up jump.
- Re-syncing `FloatingPhysicsEngine.syncApps(packageNames, bounds)` or re-initializing `NavBarDriftController.initialize(bounds)` with compatible bounds preserves exact positions, in-flight transitions, cooldowns, and remaining dwell timers across pager recompositions.

Haptic feedback contract lives in `app/src/main/java/com/madebykozo/driftlauncher/haptics/HapticFeedbackController.kt` (`com.madebykozo.driftlauncher.haptics`):
- Public constructor `HapticFeedbackController(context: Context)` backed by Android `VibratorManager` (API 31+) / `Vibrator` (API 26–30) and `VibrationEffect`, guarded by `hasVibrator()` and `runCatching`; internal constructor accepts `HapticDriver` + `clockMs: () -> Long` for pure-JVM testing.
- Public API:
  - `tapShort()`: crisp short tick (`12ms`, amplitude `75` when amplitude control is supported; `EFFECT_TICK` on API 29+ or `12ms` `DEFAULT_AMPLITUDE` on API 26–28).
  - `tapWithCooldown(cooldownMs: Long = 450L)`: same short tick, suppressed if called within `cooldownMs` of the previous triggered tap.
  - `onHoldProgress(progress: Float)`: stepped monotonically escalating micro-pulses across `0f..1f` (`0.12f..0.94f`, amplitude `40..185` / `8ms..16ms`, or `7ms..18ms` `DEFAULT_AMPLITUDE` fallback), never re-firing already-crossed steps and resetting when `progress <= 0f`.
  - `onHoldComplete()`: distinct strong completion pulse (`24ms`, amplitude `225`, or `EFFECT_HEAVY_CLICK` on API 29+ / `24ms` `DEFAULT_AMPLITUDE` on API 26–28) and resets hold-step state.
  - `cancelHold()`: cancels active vibration and resets hold-step state.

Shared shape rotation contract:
- **`sharedRotationDegrees: Float`**: Root-level monotonically advancing continuous angle in degrees owned by `LauncherRoot` and passed into both `HomeScreen` and `SearchScreen`. Every app's outer shape angle is computed deterministically using the same per-package phase offset formula (`Math.floorMod(packageName.hashCode(), 360)` added to `sharedRotationDegrees`, normalized to `[0f, 360f)`) keyed strictly on `packageName` (never list or shape index) and passed to both `ExpressiveAppIcon` and `ShapeProgressRing` so Home ↔ Search transitions have zero rotation jump.

Navigation pager direction (reversed):
- **`Page 0` = Widget** (`WidgetPage`)
- **`Page 1` = Home** (`HomeScreen`, default landing page)

---

## Module Ownership Table (Tracks 1–6 + Integration)

| Track | Agent / Focus | Owned Files / Packages |
| --- | --- | --- |
| **Track 1** | `@foundation` — Build, Manifest, Models, CI | `AGENTS.md`, `.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle wrapper (`gradlew*`, `gradle/wrapper/*`), `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/**`, `model/Models.kt`, `haptics/HapticFeedbackController.kt`, `app/src/test/java/com/madebykozo/driftlauncher/haptics/`, `.github/workflows/release-apk.yml` |
| **Track 2** | `@data-usage` — Data & Usage Services | `data/LauncherPreferences.kt` (`drift_launcher_prefs`), `data/AppRepository.kt`, `data/UsageStatsRepository.kt` |
| **Track 3** | `@physics-challenges` — Pure-Kotlin Domain & Tests | `domain/FloatingPhysicsEngine.kt`, `domain/SearchWavyMotion.kt`, `domain/ChallengeGenerator.kt`, plus JVM JUnit 4 tests in `app/src/test/java/com/madebykozo/driftlauncher/domain/` |
| **Track 4** | `@theme-morph` — M3 Expressive Theme & Morph Bar | `ui/theme/Theme.kt`, `ui/theme/ExpressiveIconShapes.kt`, `ui/morph/MorphingActionBar.kt` |
| **Track 5** | `@home-search` — Home, Search & Challenge UI | `ui/home/HomeScreen.kt`, `ui/home/ChallengeDialog.kt`, `ui/search/SearchScreen.kt` |
| **Track 6** | `@widgets-settings` — Widgets Host & Settings UI | `ui/widgets/WidgetHostController.kt`, `ui/widgets/WidgetPage.kt`, `ui/settings/SettingsScreen.kt` |
| **Integration** | App Entry & Verification | `MainActivity.kt` & root orchestration integrating Tracks 1–6, full `./gradlew testDebugUnitTest testReleaseUnitTest assembleRelease` verification |
