# FreeStride iOS porting plan (Phase 0)

Status: Phase 2 is finished and **Phase 3 is in progress** since 2026-12-24, one batch per green CI build. Decisions given: MapLibre Native (3), native `TabView` (13), placeholder bundle ID and no local Mac, with every build and test on GitHub Actions macOS runners (9, 12). The other open questions follow their defaults.
Written against commit `f5e1fc1` on `main`, 2026-12-24.

**Goal:** a native iOS app (Swift/SwiftUI) in this repo with FreeStride's features, UX, navigation and visual feel, without changing Android behaviour.

**Constraints that shape every choice below**

- The development machine is Windows: no Xcode, no Simulator, no Swift toolchain. The first compiler to see the Swift code will be a macOS CI runner or a Mac.
- Third-party libraries: at most the map library. Anything else is an open question.
- Commits follow `.agent/rules/git-workflow.md`, except that nothing is pushed (the owner's instruction; the rule file says to always push).

**Conventions**

- `SRC` = `app/src/main/java/com/example/freestride`. Paths such as `location/ElevationTracker.kt` are relative to `SRC`; paths that start with `app/`, `docs/` or `.` are relative to the repo root.
- Effort: S = up to a day, M = a few days, L = a week or more, for one developer who has a Mac.
- `UNVERIFIED` = not confirmed from a primary source or by running it. Treat it as a question, not a fact.

---

## 1. Baseline

Later phases must reproduce these numbers.

| Check | Command | Result |
|---|---|---|
| Build | `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --rerun-tasks --console=plain` | `BUILD SUCCESSFUL`, 54 tasks executed (debug APK about 30 MB, for information only) |
| Unit tests | same run, summed from `app/build/test-results/testDebugUnitTest/*.xml` | **52 tests, 0 failures, 0 errors, 0 skipped**, 13 classes |
| Lint | same run, counted from `app/build/reports/lint-results-debug.xml` | **25 errors, 149 warnings** (`abortOnError = false`, so the build passes) |
| Instrumented tests | `am instrument`, see below | **9 tests, 0 failures**, Android emulator |
| Docs | `npm run docs:build` in `docs/`, existing `node_modules` | passes, VitePress 1.6.4 |

**How the run differed from the plain commands**

- `--rerun-tasks` forces a real run instead of cached results.
- On this machine Gradle needs `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=<short writable folder>`. This is a local environment workaround, not a project setting.
- `connectedDebugAndroidTest` was **not** used. It is expected to uninstall the app after the run, and the attached emulator held saved workouts. The same 9 tests were run with `assembleDebug assembleDebugAndroidTest`, `adb install -r` for both APKs, then `adb shell am instrument -w com.example.freestride.test/androidx.test.runner.AndroidJUnitRunner`. Only the test package was removed afterwards. Checksums of the app's database and preferences were identical before and after.

**Unit tests per class:** SkiLiftAndAutoPause 9, WorkoutMetricsCalculator 8, GoalsGearBackup 5, MainTabs 5, LiquidGlassPolicy 4, PrivacyZoneAndNavigation 4, RecordingSafety 4, FreeStrideUtils 3, LocalizationCompleteness 3, FlyoverPayloadBuilder 2, GoogleSignInHelper 2, PersonalRecordsCalculator 2, Example 1.
**Instrumented:** BackupRestore 4, MainTabsUi 4, Example 1.

**Lint by issue**

- Errors: `StringFormatInvalid` 24, `StringFormatMatches` 1.
- Warnings: `MissingQuantity` 30, `StringFormatCount` 29, `UseKtx` 27, `UnusedResources` 18, `GradleDependency` 17, `UnusedQuantity` 10, `UnusedAttribute` 3, `NewerVersionAvailable` 3, `AndroidGradlePluginVersion` 2, `PluralsCandidate` 2, `UnusedTranslation` 2, and one each of `LocaleFolder`, `OldTargetApi`, `Typos`, `ObsoleteSdkInt`, `UseOfNonLambdaOffsetOverload`, `UseTomlInstead`.
- **Expected drift:** `GradleDependency`, `NewerVersionAvailable` and `AndroidGradlePluginVersion` (22 warnings) change whenever a library publishes a release, with no code change here. Compare the total **without** those three: **25 errors, 127 warnings**.

---

## 2. Feature parity matrix

### 2.1 Recording and location

| Android feature | Source | iOS equivalent | Effort | Status | Notes / risks |
|---|---|---|---|---|---|
| Foreground location service (start, pause, resume, stop, discard, set sport) | `location/LocationTrackingService.kt`, `app/src/main/AndroidManifest.xml` | `WorkoutRecorder` (`@MainActor`) over `CLLocationManager` with `allowsBackgroundLocationUpdates`, plus `CLBackgroundActivitySession`; `location` background mode | L | MVP | When-in-use permission is enough if recording starts in the foreground (section 7). `CLServiceSession` is iOS 18 only and not needed for this design. |
| Fix filtering: accuracy ≤ 20 m, reject > 100 m in < 2 s, skip < 1.5 m unless on a lift | `location/LocationTrackingService.kt` | Pure `FixFilter` in `FreeStrideCore` | S | MVP | The logic sits inside the Android service, so it has no JVM test today (section 5.4). |
| Sampling: requests every 2 s (min 1 s, min 2 m); 7 s (min 4 s) while auto-paused or on a lift | `location/LocationTrackingService.kt` | `SampleThrottle` in core, driven by fix timestamps | S | MVP | **Main tuning risk.** Core Location has no update-interval setting. Auto-pause counts samples (3 slow, 2 fast) and the lift detector needs ≥ 4 samples in 20 s, so an unthrottled feed would react faster than Android. |
| Live distance, elapsed time, rolling 15 s pace, average pace | `location/LocationTrackingService.kt`, `data/model/TrackingState.kt` | `LiveMetrics` in core | M | MVP | Android uses `Location.distanceTo` (WGS84 ellipsoid) here and haversine elsewhere. Keep both (section 5.4). Elapsed time excludes manual pause, auto-pause and lifts. |
| Workout held only in memory while recording | `location/TrackingStateHolder.kt`, `location/TrackPointLog.kt` | Same in-memory state **plus an append-only journal file**, offered for recovery at next launch | M | MVP | Android loses the workout if its process dies. iOS can terminate a background app at any time, so copying that behaviour would lose data. Open question 15. |
| Auto-pause | `location/AutoPauseController.kt` | 1:1 in core | S | MVP | Thresholds in m/s: walk/hike 0.55, run 0.9, ride 1.5, ski/snowboard 1.2. |
| Ski lift detection and run counting | `location/SkiLiftDetector.kt` | 1:1 in core | S | MVP | Uses a monotonic clock; pass time in as a parameter. |
| Elevation tracking (2 m hysteresis, confirmed descents only) | `location/ElevationTracker.kt` | 1:1 in core | S | MVP | |
| Sea-level altitude (native MSL → converter → raw → barometer) | `location/MslAltitudeResolver.kt` | `CLLocation.altitude`, which is already height above mean sea level; `ellipsoidalAltitude` is the raw value | S | MVP | No geoid converter needed. Treat `verticalAccuracy <= 0` as unknown. |
| Barometer smoothing (EMA 0.8/0.2) | `location/LocationTrackingService.kt` | `CMAltimeter` relative altitude, same EMA | S | port later | Needs `NSMotionUsageDescription`. Without it iOS falls back to GPS altitude, as Android does on phones without a barometer. |
| Ongoing notification with pause/resume | `location/LocationTrackingService.kt` | Live Activity with `LiveActivityIntent` buttons | M | port later | A Live Activity ends after 8 h, which a ski day can exceed. Recording must not depend on it. In the MVP iOS shows its own location indicator. |
| Spoken split and ski-run cues | `util/AudioCueManager.kt` | `AVSpeechSynthesizer` with `.duckOthers` | S | port later | Whether speech works in the background with only the `location` mode is UNVERIFIED; it may need the `audio` mode. |
| Follow a GPX route, off-course vibration (off 40 m, reset 22 m, 15 s cooldown) | `util/RouteNavigator.kt`, `util/GpxImporter.kt` | Core 1:1, haptic plus notification sound | M | port later | Custom haptics do not play in the background as far as known (UNVERIFIED); a local notification is the fallback. |
| Stop for review, then save, discard or resume | `ui/record/SaveWorkoutSheet.kt`, `ui/record/RecordViewModel.kt` | `.sheet` with the same three outcomes | M | MVP | Dismissing the sheet resumes the workout. A failed save must keep the workout and allow a retry. |

### 2.2 Calculations

| Android feature | Source | iOS equivalent | Effort | Status | Notes / risks |
|---|---|---|---|---|---|
| Workout metrics, chart series, per-sport speed caps | `util/WorkoutMetricsCalculator.kt` | 1:1 in core | M | MVP | Haversine R = 6,371,000 m; charts ≤ 80 points. |
| Splits | `data/ActivityRepository.kt`, `data/model/SplitItem.kt` | Core, ellipsoidal distance | S | MVP | Final partial split only if ≥ 50 m. |
| Personal records (9) | `util/PersonalRecordsCalculator.kt` | 1:1 in core | S | MVP | 1k/5k/10k are estimates (average pace × distance), not best segments. Keep. |
| Goals, streak, gear wear warning | `util/GoalsCalculator.kt` | 1:1 in core, `Calendar` injected | S | port later | Rolling 7 days including today; streak from today or yesterday; warning at 85%. |
| Privacy-zone clipping | `util/PrivacyZoneClipper.kt` | 1:1 in core | S | port later | **Must ship in the same release as sharing** (GPX, story card). Trims leading and trailing points only. |
| Polyline encoding | `util/PolylineEncoder.kt` | 1:1 in core | S | MVP | Precision 5, decimated to 500 points. |
| Piste matching from GeoJSON | `util/PisteMatcher.kt` | 1:1 in core | S | port later | |
| Distance, duration, pace formatting | `util/FormatUtils.kt` | Core, explicit locale | S | MVP | Duration and pace use fixed `Locale.US` digits. Default titles are English only on Android. |

### 2.3 Data

| Android feature | Source | iOS equivalent | Effort | Status | Notes / risks |
|---|---|---|---|---|---|
| `activities`, `track_points` tables | `data/local/ActivityEntity.kt`, `data/local/TrackPointEntity.kt`, `data/local/ActivityDao.kt`, `app/schemas/com.example.freestride.data.local.FreeStrideDatabase/4.json` | SwiftData `ActivityRecord` with one encoded track blob | M | MVP | Section 4.2. Points are only ever read whole per activity. |
| `gear` table, mileage | `data/local/GearEntity.kt`, `data/local/GearDao.kt` | SwiftData `GearRecord` | S | port later | Android keeps gear mileage when an activity is deleted and leaves a dangling `gearId` when gear is deleted. Match the first; use a nullified relationship for the second. |
| `privacy_zones` table | `data/local/PrivacyZoneEntity.kt`, `data/local/PrivacyZoneDao.kt` | SwiftData `PrivacyZoneRecord` | S | port later | |
| `offline_regions` table | `data/local/OfflineRegionEntity.kt`, `data/local/OfflineRegionDao.kt` | MapLibre's own offline storage | S | port later | No table needed on iOS. |
| Migrations 1→4 | `data/local/FreeStrideDatabase.kt` | None. iOS starts at schema v1 with a `SchemaMigrationPlan` in place | S | MVP | |
| 22 preference keys (`freestride_prefs`) | `data/local/UserPreferencesRepository.kt` | `UserDefaults` behind one `Preferences` type, same key names | S | MVP | Every key with its default and fate is in section 12.2. |
| Backup of all workouts to a file | `util/GpxExporter.kt`, `backup/LocalBackupManager.kt` | Core writer plus `fileExporter(item:)` | S | MVP | The only way to keep workouts if the phone is lost, because device backup is off. Contains full routes, as on Android; the screen must say so. |
| GPX sharing of a workout | `util/GpxExporter.kt`, `ui/detail/ActivityDetailScreen.kt` | `ShareLink` | S | port later | Clipped by privacy zones, so it ships together with them. |
| GPX import and restore | `util/GpxImporter.kt` | Core `XMLParser` reader plus `fileImporter` | M | MVP | Restores a backup from iOS or Android. All-or-nothing, skips duplicates. |
| Automatic weekly backup to a folder | `backup/LocalBackupManager.kt`, `backup/ScheduledBackupWorker.kt` | Folder chosen by the user, security-scoped bookmark, `BGProcessingTask` | M | port later | iOS decides when background tasks run, so "weekly" is best effort. |
| Google Drive backup | `backup/DriveBackupManager.kt` | none | – | Android-only | It lives in Drive's hidden app folder. The weekly job on Android only sets a "pending" flag and never uploads by itself. |

### 2.4 Screens and navigation

| Android feature | Source | iOS equivalent | Effort | Status | Notes / risks |
|---|---|---|---|---|---|
| Routes: onboarding, main, detail, flyover | `ui/navigation/Screen.kt`, `ui/navigation/FreeStrideNavHost.kt` | Root switch on onboarding; one `NavigationStack` per tab with typed destinations | S | MVP | |
| Four tabs in a swipeable pager, morphing pill, crossfade | `ui/navigation/MainTabs.kt` | Native `TabView` | M | MVP | **Deliberate parity gap:** a native `TabView` with a stack per tab does not swipe between pages and draws its own selection. Open question 13. |
| Launch intro (2.75 s, tap to skip, reduced motion) | `ui/components/LaunchIntroOverlay.kt` | `Canvas` + `TimelineView` overlay | M | port later | Shown once per process. |
| Onboarding (name, units, theme, language, style, sport) | `ui/onboarding/OnboardingScreen.kt`, `ui/onboarding/OnboardingViewModel.kt` | One `Form` without the account step and, until Liquid Glass exists, the style | M | MVP | Android does not ask for location here. The iOS MVP adds an explanation and asks when Record is first used. |
| Feed (filters, expandable cards, delete, thumbnails, empty states) | `ui/feed/FeedScreen.kt`, `ui/feed/FeedViewModel.kt`, `ui/components/RoutePreviewThumbnail.kt` | `List`/`LazyVStack`, `Canvas` thumbnail | M | MVP | Thumbnails draw the polyline; no map tiles. Done as a list that opens the detail, without expandable cards. |
| Record screen (GPS pill, metrics, sport chips, toggles, map) | `ui/record/RecordScreen.kt`, `ui/record/RecordViewModel.kt` | SwiftUI screen over `RouteMapView` | L | MVP | Do not copy the landscape overlap bug (section 10.4). Done without the expandable figures, audio cues, SOS and target route. |
| Record controls with press and morph motion | `ui/components/ExpressiveRecordControls.kt` | `ButtonStyle`, springs from section 5.2, `sensoryFeedback` | M | MVP | Simple version in the MVP. |
| Ski glove controls (slide to pause at 78%) | `ui/components/SkiGloveControls.kt` | `DragGesture` slider with an accessibility action | M | port later | |
| Status banner | `ui/components/TopStatusBanner.kt` | `safeAreaInset` banner | S | MVP | |
| Activity detail (map, metrics, splits, delete) | `ui/detail/ActivityDetailScreen.kt`, `ui/detail/ActivityDetailViewModel.kt` | `ScrollView` with sections | L | MVP | Done. Piste, gear, Health and sharing sections come later. |
| Elevation and speed charts with scrubbing | `ui/components/ActivityCharts.kt` | Swift Charts with a drag overlay | M | port later | |
| Stats (7-day bars, totals, records, goal rings) | `ui/stats/StatsScreen.kt`, `ui/stats/StatsViewModel.kt`, `data/model/StatsModels.kt` | Swift Charts, custom rings | M | MVP | Done with six weeks or months instead of the last 7 days. Rings arrive with goals. App Review 5.2.5: rings must not look like Apple's Activity rings. |
| Profile and settings | `ui/profile/ProfileScreen.kt`, `ui/profile/ProfileViewModel.kt` | `Form` | M | MVP | Done: name, units, theme, sport, auto-pause, language, licence of the map library. The style comes with Liquid Glass. |
| Language picker (System + 51) | `ui/components/LanguagePickerDialog.kt`, `util/LanguageManager.kt` | Row that opens the app's page in iOS Settings, where per-app language lives | S | MVP | No in-app switching. `UIPrefersShowingLanguageSettings` is meant to keep the language row visible there; UNVERIFIED until tried on a device. |
| Theme mode and appearance style | `ui/theme/Theme.kt`, `data/model/ThemeMode.kt`, `data/model/AppearanceStyle.kt` | `preferredColorScheme`, token sets | S | MVP | The theme is in the MVP. The style is stored but has no control until Liquid Glass exists. |
| Material You dynamic colour | `ui/theme/Theme.kt` | none | – | Android-only | iOS always uses the brand palette. |
| Three app icons | `util/AppIconManager.kt`, `data/model/AppIconVariant.kt`, `app/src/main/AndroidManifest.xml` | `setAlternateIconName` | S | port later | iOS shows its own confirmation alert. |
| Liquid Glass | `ui/theme/LiquidGlass.kt`, `ui/theme/LiquidGlassView.kt` | `glassEffect` / `GlassEffectContainer` on iOS 26+, `.ultraThinMaterial` below, solid when Reduce Transparency is on | M | port later | Chrome and controls only. The AGSL shader is not ported. |
| Sport icons and colours | `ui/components/SportUiHelpers.kt`, `data/model/SportType.kt` | SF Symbols, same colours | S | MVP | Same six raw names, because backups and links depend on them. |
| Segmented pill | `ui/components/SymmetricalSegmentedPill.kt` | Native segmented `Picker` | S | MVP | |

### 2.5 Maps, flyover, integrations

| Android feature | Source | iOS equivalent | Effort | Status | Notes / risks |
|---|---|---|---|---|---|
| Map with route, lift segments, start/finish, live dot | `ui/components/OsmMapView.kt` | `RouteMapView` over MapLibre Native | L | MVP | Section 4.3. The route has a solid blue edge, because the faint one of Android is hard to see on light tiles. |
| Layers: standard, topo, satellite; dark filter | `ui/components/OsmMapView.kt`, `data/model/MapLayer.kt` | Raster sources in a style JSON; dark filter with raster paint properties | M | MVP | The exact match of the Android dark matrix is UNVERIFIED. |
| Offline maps | `ui/components/OfflineMapsSheet.kt`, `util/OfflineMapsManager.kt` | MapLibre offline pack on OpenFreeMap | M | port later | **On Android the downloaded tiles and imported archives are never drawn**: `archivePath` is only read to delete the file. iOS should implement what the UI promises. |
| 3D flyover | `ui/flyover/FlyoverScreen.kt`, `ui/flyover/FlyoverViewModel.kt`, `ui/flyover/FlyoverPayloadBuilder.kt`, `app/src/main/assets/flyover.html` | `FlyoverMapView` over MapLibre Native | M | MVP | Done, natively, as the owner asked. **Parity gap:** hills are flat, because MapLibre Native has no 3D terrain. Section 4.4. |
| Health Connect write | `integration/HealthConnectManager.kt` | HealthKit: `HKWorkoutBuilder`, route from `seriesBuilder(for:)` | M | port later | Write-only, started by the button on the detail screen, as on Android. Do not write tracks whose times were interpolated from a polyline (App Review 5.1.3(ii)). |
| Google Sign-In | `auth/GoogleSignInHelper.kt` | none | – | Android-only | Section 4.6. |
| Home-screen widget | `widget/FreeStrideGlanceWidget.kt`, `app/src/main/res/xml/freestride_widget_info.xml` | WidgetKit, small and medium, App Group snapshot | M | port later | The small widget uses one link (`widgetURL`), so the three sport buttons appear only on the medium one. |
| Quick Settings tile | `widget/FreeStrideTileService.kt` | Control Center control (`ControlWidget`) | S | port later | iOS 18+. No equivalent on iOS 17. |
| Deep link `freestride://record?sport=` | `MainActivity.kt`, `app/src/main/AndroidManifest.xml` | URL scheme with `onOpenURL` | S | MVP | Selects tab and sport, does not start recording. Do not copy the cold-start bug (section 10.4). |
| Story card (1080×1920) | `util/StoryCardRenderer.kt` | `ImageRenderer` | M | port later | Must use the clipped route. |
| SOS message with position and battery | `util/SosHelper.kt` | `MFMessageComposeViewController`, clipboard fallback | S | port later | App Review 5.1.5 says location APIs should not be used to provide emergency services. Present it as "Share my location". Open question 14. |
| Android system plumbing: FileProvider, backup rules, health permission alias | `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/file_paths.xml`, `app/src/main/res/xml/backup_rules.xml` | none needed; mark the store as excluded from device backup to match `allowBackup=false` | S | MVP | Device backups can go to iCloud (App Review 5.1.3(ii)). Consequence: without a backup file, a lost phone or reinstall loses all workouts. Open question 21. |
| App container, start-up | `FreeStrideApp.kt`, `MainActivity.kt` | `AppDependencies` created in the `App` struct | S | MVP | |
| 202 translatable strings, 5 plurals, 51 languages | `app/src/main/res/values/strings.xml`, `app/src/main/res/xml/locales_config.xml` | `Localizable.xcstrings` generated by a script | M | MVP | Section 8. |

No row is marked `stub`: controls for later features are hidden in the MVP rather than shown disabled.

### 2.6 Android tests as acceptance criteria

| Android test file (under `app/src/test/java/com/example/freestride/`) | What iOS must prove |
|---|---|
| `SkiLiftAndAutoPauseTest.kt` | Lift entry and exit, two-run ski day, no lift on flat or noisy data, auto-pause for ski sports, manual pause wins, derived speed is capped, clock rollback and north-crossing bearings |
| `WorkoutMetricsCalculatorTest.kt` | Elevation hysteresis, all-zero altitude is invalid, spike-free max speed, moving time gaps, chart size, satellite URL uses z/y/x, defaults, MSL preferred |
| `RecordingSafetyTest.kt` | Failed save keeps the workout and succeeds on retry; confirmed descents only; stable point views; unknown altitudes use the nearest known one |
| `PrivacyZoneAndNavigationTest.kt` | Clipping does not mutate its input, exports never contain points inside a zone, off-route hysteresis and cooldown, aerialways skipped |
| `GoalsGearBackupTest.kt` | Weekly goals and streak, 85% gear warning, map-layer fallback, tile cap (replaced by the OpenFreeMap limits). The Drive consent case is Android-only |
| `PersonalRecordsCalculatorTest.kt` | Records values, empty input |
| `FreeStrideUtilsTest.kt` | Polyline round trip, formatting, escaped titles in valid GPX |
| `FlyoverPayloadBuilderTest.kt` | Empty route, downsampling keeps endpoints and distance |
| `LocalizationCompletenessTest.kt` | Every language has every key with matching placeholders |
| `MainTabsTest.kt` | Tab ↔ route mapping only; the pager maths does not apply to a native `TabView` |
| `LiquidGlassPolicyTest.kt` | Standard style is always solid; the iOS 26 / 17–25 / Reduce Transparency choice |
| `GoogleSignInHelperTest.kt`, `ExampleUnitTest.kt` | Not applicable |

| Instrumented (under `app/src/androidTest/java/com/example/freestride/`) | What iOS must prove |
|---|---|
| `BackupRestoreTest.kt` | Restoring twice adds nothing, even from a clipped file; a route inside a zone is restored whole; another runner at the same moment is not a duplicate; a failed import adds nothing |
| `MainTabsUiTest.kt` | Quick start opens Record; tab bar correct in right-to-left |
| `ExampleInstrumentedTest.kt` | Not applicable |

---

## 3. MVP

**Onboarding → permission → record (background GPS, auto-pause, lift detection) → save → Feed → Activity detail with map and splits → Stats**, plus **backup to a file and restore**, basic Profile settings and all 51 languages.

Lift detection is in the MVP because it shares the recording loop; leaving it out would record wrong distances for ski workouts. File backup is in the MVP because nothing else protects the workouts.

**The MVP can be written and unit-tested without an Apple team, but it cannot be accepted without a signing team and an iPhone**: background recording is its core and has to be proven on a device (section 10.4). Signed builds can come from CI, so no local Mac is needed.

**After the MVP, in this order**

1. Privacy zones and GPX sharing (one release), automatic weekly backup
2. Live Activity
3. HealthKit
4. Charts, goals, gear, barometer
5. Widget, Control Center control
6. Flyover
7. Liquid Glass pass, launch intro, alternate icons, ski glove controls
8. Audio cues, route following, piste matching, story card, share my location
9. Offline maps

---

## 4. Decisions

### 4.1 Repo layout

| Option | For | Against |
|---|---|---|
| (a) `android/` + `ios/` | Symmetric | Moves every Android file. `git log --follow` works per file, but blame links, open branches and Android Studio's project root all change |
| **(b) Android at the root + `ios/` + `shared/`** | No Android path changes | Root looks Android-centric |
| (c) Kotlin Multiplatform core | One implementation of the logic | Changes the Android build and adds Kotlin/Native to iOS. Future note only |

What (a) would touch: Gradle wrapper and `settings.gradle.kts`; `rootProject.file("local.properties")` in `app/build.gradle.kts` (the ignored file must be moved by hand); `.gitignore` entries anchored at the root (`/local.properties`, `/.idea/...`, `/build`); tracked `.idea` files; README links and its `app/src/...` tree. `room.schemaLocation` uses `$projectDir/schemas` and would survive. There is no signing config to fix. `.github/workflows/deploy-docs.yml` uses `working-directory: docs` and is unaffected as long as `docs/` stays at the root.

**Recommendation: (b).** The user-visible benefit of (a) is nil and Android stays provably unchanged. Phase 1 then disappears. **Reversal cost: low** — moving to (a) later is the same rename commit.

### 4.2 Persistence

Criteria: track volume, migrations, testability, dependency rule.

- **Volume.** At one fix every 2 s an hour is at most 1,800 points; a nine-hour ski day about 16,000. One database object per point is what makes SwiftData slow at this scale.
- **Access pattern.** Android reads points only as "all points of one activity" (`data/local/ActivityDao.kt`), plus the duplicate check on import.

| Option | For | Against |
|---|---|---|
| **SwiftData, one encoded track per activity** | No dependency, works with Observation, in-memory store for tests | No SQL over points; `#Index` and `#Unique` need iOS 18 |
| SwiftData, one row per point | Mirrors Room | Slow inserts and reads at this volume |
| GRDB 7 (MIT, iOS 13+) | Closest to Room, explicit SQL migrations, fast | Second third-party dependency, which the brief does not allow by default |

**Recommendation: SwiftData with a track blob.** The model has the `activities` columns, a `uuid`, and `trackData` with `.externalStorage`.

Blob format v1, little-endian: magic `FST1`, `UInt32` count, then per point `latitude f64, longitude f64, altitude f64 (NaN = unknown), timestampMillis i64, speedMps f32, accuracyMeters f32, isLift u8` = 41 bytes. That is about 74 KB per recorded hour. Encoder and decoder live in core with a round-trip and a truncated-input test.

**Duplicate check:** Android matches the imported first point against *any* point of a stored workout, so that a clipped file is still recognised. On iOS: select activities whose start is within ±7 days, decode their tracks, compare time exactly and position within 1e-6. Storing only the first point would break this.

**Reversal cost: medium.** All access goes through one `ActivityStore` protocol; the blob format can be stored in GRDB unchanged.

### 4.3 Maps

| Criterion | MapKit | **MapLibre Native** |
|---|---|---|
| Same three tile layers | Yes, through `MKTileOverlay` | Yes, raster sources |
| Dark style like Android | Filter every tile image in code | Raster paint properties and a blue tint: close to Android, not identical |
| Halo and dashed lines | Several overlays and renderers | Line layers |
| Offline regions | Own tile store and loader; needs a raster provider that allows it | Built in; OpenFreeMap allows it |
| Dependency | None | One, BSD-2-Clause, Swift package |
| Size | None | Release archive 166.5 MB for all platforms and architectures; the size added to the app is UNVERIFIED |
| Code written without a Mac | Safer | More API surface to get wrong |

**Tile terms (checked 2026-12-24)**

- **OpenStreetMap** ([policy](https://operations.osmfoundation.org/policies/tiles/)): interactive use is fine with an identifying User-Agent, visible attribution and caching. **Bulk download and any offline feature are prohibited.** Native apps must not send a `Referer`.
- **OpenTopoMap** ([about](https://opentopomap.org/about)): use in apps is welcome as long as servers are not strained by mass downloads; no availability guarantee; CC-BY-SA attribution.
- **Esri World Imagery** ([item](https://www.arcgis.com/home/item.html?id=10df2279f9684e4a9f6a7f08febac2a9)): under the Esri Master License Agreement; not intended for offline export. Whether an app without an ArcGIS account may use this endpoint is UNVERIFIED and must be settled before a store release. Android has the same question.
- **OpenFreeMap** ([terms](https://openfreemap.org/tos/)): free, no key. Offline downloads allowed per user-started download of ≤ 3,000 tiles and ≤ 50 MB, ≤ 4 parallel requests or MapLibre Native's default, with an identifying User-Agent.

**Does Android's offline feature have the same problem?** Partly. It never bulk-downloads from OpenStreetMap; it fetches up to 200 OpenTopoMap tiles with a 200 ms delay (`util/OfflineMapsManager.kt`). That stays small, but it is a prefetch from a volunteer server that asks people to avoid mass downloads. The bigger problem is that the result is never displayed (section 2.5).

**Offline areas will look different.** Packs use OpenFreeMap's own vector style, which matches none of the three online layers. When a saved area is viewed without a network, the map must switch to that style and say so.

**Recommendation: MapLibre Native**, wrapped in a single `RouteMapView` so no screen imports it. Offline support with a permitted free source and the styling fit decide it. **Reversal cost: medium** — replace the inside of one view and drop offline maps.

### 4.4 Flyover

| Option | For | Against |
|---|---|---|
| **Reuse `flyover.html` in `WKWebView`** | Same look and camera path, one file for both apps | Web view; online tiles |
| MapKit 3D camera | Native, no web view | Rebuild camera path, layers and look; no terrain-exaggeration control known |

Remote parts today: MapLibre GL JS 5.2.0 script and CSS from unpkg, Esri imagery, OpenTopoMap, AWS terrain tiles, OpenFreeMap buildings. Without a network the page reports `onOfflineError` and both apps should show the existing offline state.

**Decided later: native, over MapLibre Native.** It has the same camera path, layers, buildings and look, but flat hills, and it needs no second library. The recommendation below stays the way to real relief.

**Recommendation: reuse the file, unedited, with two adaptations at load time:**

1. **Bridge.** A `WKUserScript` at document start defines `window.AndroidFlyover` with `onMapReady`, `onProgress`, `onOfflineError` and `onBackdropFrame`, each forwarding to a `webkit.messageHandlers` handler. Calls into the page use the existing `window.flyoverApi`.
2. **Library.** The app replaces the two unpkg tags in the loaded HTML string with the bundled MapLibre GL JS 5.2.0 script (911 KB) and CSS, inline. App Review 2.5.2 restricts downloading code, and it removes a third-party CDN from start-up. `WKURLSchemeHandler` cannot do this, because it only handles schemes WebKit does not. This bundles a third-party library beyond the map library, so it needs approval (open question 5) and its licence notice must ship in the app. The page is loaded with the same base URL as on Android, `https://freestride.local/`, so its origin does not change. A test asserts that each tag occurs exactly once in `flyover.html`, so a future edit cannot silently bypass the replacement.

The page turns off MapLibre's own attribution, so iOS must show the existing `attribution_flyover` text over it, as Android does. Payload stays as built by `ui/flyover/FlyoverPayloadBuilder.kt`: `{points:[{lat,lng,alt,spd,distM,tMs}], layer, isDark}`, at most 600 points. **Reversal cost: low.**

### 4.5 Backup

**The format Android really writes** (`util/GpxExporter.kt`, `backup/LocalBackupManager.kt`), to be documented as **FreeStride GPX v1** in `shared/backup/gpx-v1.md`:

- One GPX 1.1 file, creator `FreeStride`, named `freestride_backup_<yyyy-MM-dd>.gpx`.
- `<metadata>` with `<name>` and `<time>`; one `<trk>` per activity with `<name>`, `<type>` (`running`, `cycling`, `walking`, `hiking`, `skiing`, `snowboarding`) and one `<trkseg>`.
- `<trkpt lat lon>` with 7 decimals, `<ele>` with 2, `<time>` in ISO 8601 UTC. Fractional seconds are **absent when zero**, so a reader must accept both forms.
- Activities without points are written from the polyline, without `<ele>` and with interpolated times.
- Routes are full in backups and clipped in exports.

**What v1 loses:** gear and its assignment, privacy zones, goals and settings, lift flags, run count, vertical drop and downhill figures, piste summary, per-point speed and accuracy, and active duration (a restored duration is last minus first timestamp, so pauses and lifts are counted).

| Option | For | Against |
|---|---|---|
| **Read and write v1 through Files** | Works with Android today, no account, no server | Loses the fields above |
| v1 plus a namespaced `<extensions>` block | Lossless between iOS devices; Android's importer ignores unknown tags | Android needs a change to read or write it. Child tags must avoid `ele`, `time`, `name`, `type`, `trk` and `trkpt`, which its reader matches without namespaces |
| iCloud container or CloudKit | Automatic | App Review 5.1.3(ii): apps may not store personal health information in iCloud. Whether GPS workouts count is a judgement for review |

**Recommendation: v1 through a user-chosen file or folder**, no iCloud entitlement. If the user picks a folder in iCloud Drive, that is their choice in the system picker. The v2 extension is a separate later proposal, because it needs an Android change. Files are interoperable both ways, so the "backup cannot stay interoperable" stop condition does not apply. Android's Drive copy cannot be read by iOS; people switching phones use the exported file. **Reversal cost: low.**

### 4.6 Sign-in

On Android an account is optional and supplies only a name and an email (`auth/GoogleSignInHelper.kt`) plus access to Drive backup. iOS has neither need: the name is typed in onboarding.

**Recommendation: no account on iOS.** This also avoids App Review 4.8, under which an app that uses Google Sign-In for the primary account must offer an equivalent privacy-preserving login. **Reversal cost: low** — adding sign-in later is additive.

### 4.7 Project generation

| Option | For | Against |
|---|---|---|
| **XcodeGen** (MIT) | One readable `project.yml` that can be written and reviewed on Windows | Must be installed on the Mac and in CI |
| Tuist | Swift manifests, caching | Heavier; manifests cannot be checked on this machine |
| Hand-written `.xcodeproj` | No tool | Practically impossible to write correctly without Xcode |

**Recommendation: XcodeGen, `.xcodeproj` git-ignored.** It is a build tool and ships nothing in the app. The project file cannot be generated here, so committing it would mean committing something unseen. **Reversal cost: low** — generate once, commit the result, delete `project.yml`.

### 4.8 Bundle ID, name, team

`com.example.freestride` is a placeholder and cannot be used for a store app. The skeleton can use it for simulator builds without a team. HealthKit, App Groups and the widget extension need a real ID and team for device builds. **This needs information only the owner has: open question 9.** Changing the ID later is cheap before the first release and very expensive after it.

---

## 5. Shared assets

```text
shared/
  flyover/README.md        # points to app/src/main/assets/flyover.html, which stays put
  design/tokens.json       # colours, radii, spacing, springs
  backup/gpx-v1.md
  fixtures/<name>/track.csv + expected.json
  strings/                 # converter and its report, no copies of the translations
```

### 5.1 One copy of each file

- **`flyover.html` stays in `app/src/main/assets/`.** Moving it would change the Android build. `project.yml` lists it as an iOS resource by relative path.
- **Translations** stay in `app/src/main/res/values*`. The iOS catalog is generated, committed, and CI checks that regenerating it gives no diff.
- **Fixtures:** The Android test reads `shared/fixtures` by path, and Gradle lists it as a test input. SwiftPM resources cannot sit outside the package, and symlinks are fragile on Windows, so Swift tests open the folder through a path relative to `#filePath`.

### 5.2 Design tokens

- **Radii:** 8, 14, 20, 28, 36; squircle 24; pill (`ui/theme/Shape.kt`).
- **Brand:** Obsidian `#0E1013`, Volt Lime `#C6FF00`, Dark Slate `#1F2228`. Full light and dark palettes come from `ui/theme/Color.kt`.
- **Main colours, light / dark:** primary `#FF4D1C` / `#FF7A4D`, secondary `#00796B` / `#2CE6C5`, tertiary `#9C6500` / `#FFD54F`, background `#F5F7FA` / `#0D1117`. Glass-dark uses Volt Lime as primary on Obsidian.
- **Map:** start `#00C853`, finish `#FF3D00`, live dot `#3B9EFF`; route core `#E8F4FF` over a blue halo.
- **Type:** 52/40/32/28/24/20 and tabular digits (`ui/theme/Type.kt`), mapped to Dynamic Type styles instead of fixed sizes.
- **Springs:** Compose gives damping ratio and stiffness; SwiftUI takes `response = 2π / √stiffness` (mass 1) and the same damping fraction.

| Motion | Compose (damping / stiffness) | SwiftUI response / damping |
|---|---|---|
| Tab change | 0.75 / 400 | 0.314 / 0.75 |
| Icon bounce | 0.5 / 500 | 0.281 / 0.5 |
| Detail opens | 0.86 / 300 | 0.363 / 0.86 |
| Detail closes | 0.88 / 320 | 0.351 / 0.88 |

Android keeps its Kotlin theme files. `tokens.json` is used by iOS only; a test comparing it with the Kotlin values is possible later.

### 5.3 Golden fixtures

`track.csv`: `timestampMillis, latitude, longitude, altitude, speedMps, accuracyMeters, bearing, isLift`. `expected.json` holds distance, moving time, pace, splits, elevation gain and loss, auto-pause segments, lift segments, runs, and records. **Expected values are produced by running the Android code and reviewed once; they are not written by hand.** All tracks are synthetic.

Tracks: flat run with a stop; hilly hike; ride with a GPS spike; ski day with two runs and a lift; unknown altitudes; a route through a privacy zone; a crossing of the 180° meridian; the same run sampled at 1 s and 2 s for the throttle.

### 5.4 What can run where

| Logic | Android JVM test | Swift test |
|---|---|---|
| Auto-pause, lift detector, elevation tracker, metrics, records, clipper, navigator, polyline, goals, flyover payload | Yes | Yes |
| Splits, `util/GpxImporter.kt`, live distance and pace | **No.** `android.location.Location` is stubbed in JVM tests and returns 0, and the live logic is inside the service | Yes |

For the second row the Android side can use instrumented tests for splits and the importer. The live loop can only be covered by extracting it from the service, which is an Android change. **Default: no Android refactor**; port that part from the code and test it in Swift against hand-checked cases (open question 11).

**Distance.** Core is Foundation-only, so it implements the WGS84 inverse formula itself. Proposed tolerance against Android: 0.01 m per segment and 0.1% per track, to be confirmed by the instrumented fixtures. `CLLocation.distance(from:)` is not assumed to match Android. Haversine results must match to 1e-6 relative; counts and timestamps exactly.

---

## 6. iOS architecture

- **Deployment target: iOS 17.** That gives Observation, SwiftData and `CLBackgroundActivitySession`. iOS 18 and 26 APIs sit behind `#available`.
- **Language mode: Swift 6**, strict concurrency.

```text
ios/
  project.yml
  FreeStrideCore/          # Swift package, Foundation only, no UI, no Core Location
    Sources/FreeStrideCore/{Model,Recording,Metrics,Geo,Gpx,Format}
    Tests/FreeStrideCoreTests/
  App/                     # app target
    AppDependencies.swift  Recording/  Storage/  Map/  Features/<Screen>/  Theme/  Resources/
  Widgets/                 # extension: widget, control, Live Activity
  AppTests/
```

- **Core types are `Sendable` structs.** Detectors are structs with `mutating` methods, so they need no isolation. Time is always a parameter.
- **`WorkoutRecorder`** is `@MainActor @Observable`. The location manager is created on the main thread, so its delegate callbacks arrive there. It converts each `CLLocation` to a core `Fix`, then calls core. Every event goes through the `RecordingJournal` in core first.
- **View models:** `@MainActor @Observable`, one per screen, mirroring the Android ones.
- **Storage:** `ActivityStore` protocol, implemented by a `@ModelActor`. Only `Sendable` values cross it, never model objects.
- **Navigation:** `RootView` shows onboarding or a `TabView` with Feed, Record, Stats and Profile. Each tab owns a `NavigationStack` and path. Detail and flyover are typed destinations; saving a workout switches to Feed and pushes detail with `justSaved`.
- **Hidden tabs:** Android pauses the map on hidden tabs; `RouteMapView` stops rendering when its tab is not selected.
- **Widgets** read a small JSON snapshot from the App Group. They do not open the SwiftData store.

**Recording details**

- `desiredAccuracy = kCLLocationAccuracyBest`, `activityType = .fitness`, `pausesLocationUpdatesAutomatically = false`, no distance filter.
- `CLLocationManager` is preferred over `CLLocationUpdate.liveUpdates`, whose stationary handling could stop the samples that auto-pause needs. That interplay is UNVERIFIED.
- `SampleThrottle` passes a fix when ≥ 2 s (7 s while auto-paused or on a lift) have passed since the last accepted one, judged by fix timestamps, with 0.2 s of slack for jitter.
- **Standing still:** Android asks for a minimum movement of 2 m, so it may deliver no fix at a standstill. iOS will keep delivering them, so auto-pause can trigger earlier than on Android. This is an intended difference; check it on a device.
- **Journal:** the start, every GPS reading, pause and resume are appended to `Application Support/recording.journal`, one JSON line each, and the file is deleted after save or discard. Recovery replays them through `LiveWorkout`. Each line is written at once and survives the end of the app, so no flush is needed; only a crash of the whole phone can lose the last seconds. At launch an existing journal offers save, resume or discard.

---

## 7. Platform requirements

### 7.1 Info.plist

| Key | Purpose | When |
|---|---|---|
| `NSLocationWhenInUseUsageDescription` | Record the route, including with the screen off | MVP |
| `NSLocationTemporaryUsageDescriptionDictionary` | Ask for precise location when the user granted approximate only | MVP |
| `UIBackgroundModes`: `location` | Recording | MVP |
| `NSMotionUsageDescription` | Barometer | with barometer |
| `NSHealthUpdateUsageDescription` | Save workouts to Health | with HealthKit |
| `NSSupportsLiveActivities` | Live Activity | with it |
| `UIBackgroundModes`: `processing`, `BGTaskSchedulerPermittedIdentifiers` | Weekly folder backup | with backup |
| `CFBundleURLTypes`: `freestride` | Deep link | MVP |
| `CFBundleLocalizations` | 51 languages | MVP |

**Notifications:** permission is requested only when route following is first used, for the off-course alert (`UNUserNotificationCenter`). Nothing in the MVP needs it.

**"Always" location is not requested.** Apple documents `CLBackgroundActivitySession` as letting an app with when-in-use permission receive updates in the background. Android does not request background location either. `NSLocationAlwaysAndWhenInUseUsageDescription` is therefore left out, as is `NSHealthShareUsageDescription`, because nothing is read from Health.

**Approximate location:** with reduced accuracy every fix fails the 20 m filter. From the code, Android would then record a workout that never gets any distance. iOS must detect `accuracyAuthorization == .reducedAccuracy` before recording and ask for precise location.

### 7.2 Entitlements

HealthKit and App Groups, each added with its feature. **No iCloud entitlement** (section 4.5). None are needed for the MVP.

### 7.3 `PrivacyInfo.xcprivacy`

Reason codes were read from Apple's documentation. Declare each only if the code uses that API.

| API category | Reason | Use |
|---|---|---|
| User defaults | `CA92.1` | App settings |
| User defaults | `1C8F.1` | Shared with the widget through the App Group, only if defaults are used for it |
| File timestamp | `C617.1` | Files inside the app container |
| System boot time | `35F9.1` | Monotonic time between recording events |

Tracking: none. Collected data: none leaves the device through FreeStride. Map tile requests do reveal the viewed area to the tile servers; the App Store privacy answers and the in-app privacy text must say so. MapLibre brings its own manifest.

### 7.4 App Review notes

- **2.5.4:** background location is used only during a workout the user started and stops when it ends.
- **5.1.5:** explain the purpose before the system prompt. No emergency-service claims.
- **5.1.3:** no health data in iCloud, none for advertising, nothing invented written to Health.
- **5.2.5:** goal rings must not imitate Activity rings.
- Include a demo GPX file for the reviewer, who will not go for a run.

Guideline source: [App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/), read 2026-12-24.

---

## 8. Localization

**Counts from the files:** 210 `<string>` keys, 8 of them marked non-translatable, so **202 translatable**, plus **5 plurals** (`workouts_count`, `runs_count`, `splits_count`, `days_streak`, `tiles_count`). Every language has all 202.

**There are 52 `values*` folders, not 53:** `values` plus 51 language folders. `values-iw` duplicates `values-he`, which leaves **51 languages including English**.

| Android folder | iOS |
|---|---|
| `values` | `en` (source language) |
| `values-he`, `values-iw` | `he` (identical content; `iw` dropped) |
| `values-in` | `id` |
| `values-pt-rBR` | `pt-BR` |
| `values-pt-rPT` | `pt-PT` |
| `values-zh-rCN` | `zh-Hans` |
| `values-zh-rTW` | `zh-Hant` |
| af ar bg bn ca cs cy da de el es eu fa fi fil fr gu hi hr hu is it ja ko mr ms nb nl pa pl ro ru sk sl sr sv sw ta te th tr uk ur vi | same code (44) |

**Converter** (`shared/strings/`, a Python script using only the standard library):

- Keeps the Android key names.
- `%1$s` → `%1$@`, `%1$d` → `%1$lld`, order kept. Only 9 keys have placeholders: `notif_format_pair`, `notif_status_recording`, `tts_split_cue`, `tts_ski_run_cue`, `sos_sms_body`, `sos_sms_body_no_fix`, `privacy_zone_radius_fmt`, `label_last_backup_fmt`, `delete_workout_confirm_fmt`.
- **Literal percent signs:** `onboarding_sso_desc` and `profile_privacy_banner` contain a plain `%`. Escape to `%%` only in strings that are used as formats.
- Undoes Android escapes (`\'`, `\"`, `\n`, `\@`, XML entities, quoted whitespace).
- Plurals become catalog plural variations with the same categories. Lint reports 30 `MissingQuantity` and 10 `UnusedQuantity` cases; copy what exists, always require `other`, and print the gaps instead of inventing translations.
- Fails if a language misses a key or its placeholders differ from English.

**Gap:** about 71 English texts are hard-coded in Android's Kotlin UI (regex count, approximate) and have no key. On iOS the English sentence itself is the key, so that it shows without a catalog entry. The ones used so far are in `shared/strings/ios.json` with their Hungarian text, and `convert.py` adds them to the catalog; the usage texts are in `InfoPlist.xcstrings`. The other 49 languages show them in English. Open question 16.

**Right-to-left** (ar, fa, he, ur): SwiftUI mirrors layouts; keep the map and route drawing left-to-right, as Android does.

---

## 9. API verification

Read from Apple's documentation data on 2026-12-24. "Minimum" is the iOS version shown there. Nothing has been compiled.

### 9.1 Newer than iOS 16.0

| API | Minimum | Used for | Status |
|---|---|---|---|
| ActivityKit | 16.1 | Live Activity | [verified](https://developer.apple.com/documentation/activitykit) |
| `Activity.request(attributes:content:pushType:)` | 16.2 | Live Activity | [verified](https://developer.apple.com/documentation/activitykit/activity/request(attributes:content:pushtype:)) |
| `NSSupportsLiveActivities` | 16.1 | Live Activity | [verified](https://developer.apple.com/documentation/bundleresources/information-property-list/nssupportsliveactivities) |
| `LiveActivityIntent` | 17.0 | Pause/resume buttons | [verified](https://developer.apple.com/documentation/appintents/liveactivityintent) |
| `Button(intent:label:)` | 17.0 | Widget and Live Activity buttons | [verified](https://developer.apple.com/documentation/swiftui/button/init(intent:label:)) |
| `CLBackgroundActivitySession` | 17.0 | Background recording | [verified](https://developer.apple.com/documentation/corelocation/clbackgroundactivitysession-3mzv3) |
| `CLLocationUpdate.liveUpdates(_:)` | 17.0 | Considered, not used | [verified](https://developer.apple.com/documentation/corelocation/cllocationupdate/liveupdates(_:)) |
| `CLServiceSession` | 18.0 | Considered, not used | [verified](https://developer.apple.com/documentation/corelocation/clservicesession-pt7n) |
| Observation (`@Observable`) | 17.0 | View models | [verified](https://developer.apple.com/documentation/observation) |
| SwiftData | 17.0 | Storage | [verified](https://developer.apple.com/documentation/swiftdata) |
| `ModelActor` | 17.0 | Storage off the main thread | [verified](https://developer.apple.com/documentation/swiftdata/modelactor) |
| `SchemaMigrationPlan` | 17.0 | Migrations | [verified](https://developer.apple.com/documentation/swiftdata/schemamigrationplan) |
| `.externalStorage` | 17.0 | Track blob | [verified](https://developer.apple.com/documentation/swiftdata/schema/attribute/option/externalstorage) |
| SwiftData `#Index` | 18.0 | Not used | [verified](https://developer.apple.com/documentation/swiftdata/index(_:)-74ia2) |
| SwiftData `#Unique` | 18.0 | Not used | [verified](https://developer.apple.com/documentation/swiftdata/unique(_:)) |
| `sensoryFeedback(_:trigger:)` | 17.0 | Haptics | [verified](https://developer.apple.com/documentation/swiftui/view/sensoryfeedback(_:trigger:)) |
| `fileExporter(…item:…)` | 17.0 | GPX export | [verified](https://developer.apple.com/documentation/swiftui/view/fileexporter(ispresented:item:contenttypes:defaultfilename:oncompletion:oncancellation:)). The older `document:` form is marked deprecated in 27.3 |
| `containerBackground(_:for:)` | 17.0 | Widgets | [verified](https://developer.apple.com/documentation/swiftui/view/containerbackground(_:for:)) |
| `HKQuantityTypeIdentifier.cyclingSpeed` | 17.0 | HealthKit | [verified](https://developer.apple.com/documentation/healthkit/hkquantitytypeidentifier/cyclingspeed) |
| `HKWorkoutSession` on iPhone | class 17.0, `init(healthStore:configuration:)` 26.0 | **Not used**: cannot be created by apps below iOS 26 | [verified](https://developer.apple.com/documentation/healthkit/hkworkoutsession/init(healthstore:configuration:)) |
| `ControlWidget` | 18.0 | Control Center | [verified](https://developer.apple.com/documentation/swiftui/controlwidget) |
| `StaticControlConfiguration` | 18.0 | Control Center | [verified](https://developer.apple.com/documentation/widgetkit/staticcontrolconfiguration) |
| `ControlWidgetButton` | 18.0 | Control Center | [verified](https://developer.apple.com/documentation/widgetkit/controlwidgetbutton) |
| `glassEffect(_:in:)` | 26.0 | Liquid Glass | [verified](https://developer.apple.com/documentation/swiftui/view/glasseffect(_:in:)) |
| `GlassEffectContainer` | 26.0 | Liquid Glass | [verified](https://developer.apple.com/documentation/swiftui/glasseffectcontainer) |
| `GlassButtonStyle` | 26.0 | Liquid Glass buttons | [verified](https://developer.apple.com/documentation/swiftui/glassbuttonstyle) |

### 9.2 iOS 16.0 or older, checked for behaviour or version

`CLLocation.altitude` is documented as [height above mean sea level](https://developer.apple.com/documentation/corelocation/cllocation/altitude); [`ellipsoidalAltitude`](https://developer.apple.com/documentation/corelocation/cllocation/ellipsoidalaltitude) 15.0; [`CMAltimeter`](https://developer.apple.com/documentation/coremotion/cmaltimeter) 8.0; [`HKWorkoutBuilder`](https://developer.apple.com/documentation/healthkit/hkworkoutbuilder) 12.0; [`seriesBuilder(for:)`](https://developer.apple.com/documentation/healthkit/hkworkoutbuilder/seriesbuilder(for:)) 12.0, because Apple [discourages creating `HKWorkoutRouteBuilder` directly](https://developer.apple.com/documentation/healthkit/hkworkoutroutebuilder); [`runningSpeed`](https://developer.apple.com/documentation/healthkit/hkquantitytypeidentifier/runningspeed) 16.0; [`BGProcessingTask`](https://developer.apple.com/documentation/backgroundtasks/bgprocessingtask) 13.0; [`NavigationStack`](https://developer.apple.com/documentation/swiftui/navigationstack) 16.0; [`ImageRenderer`](https://developer.apple.com/documentation/swiftui/imagerenderer) 16.0; [Swift Charts](https://developer.apple.com/documentation/charts) 16.0; [`setAlternateIconName`](https://developer.apple.com/documentation/uikit/uiapplication/setalternateiconname(_:completionhandler:)) 10.3; [`ultraThinMaterial`](https://developer.apple.com/documentation/swiftui/shapestyle/ultrathinmaterial) 15.0; [`WKURLSchemeHandler`](https://developer.apple.com/documentation/webkit/wkurlschemehandler) 11.0.

### 9.3 UNVERIFIED

- Speech in the background with only the `location` mode.
- Haptics while the app is in the background.
- Relaunch after termination with when-in-use permission: Apple says the session must be recreated at launch, but the full sequence needs a device.
- MapLibre Native 7.1.0: the size it adds to the app. Read in its source: it names the app in the User-Agent by itself, has a privacy manifest and needs iOS 15.5.
- MapLibre GL JS 5.2.0 in `WKWebView`: WebGL performance and memory with terrain.
- Accuracy and rate of `CLLocationManager` updates compared with Android's 2 s requests.

---

## 10. Commit plan, risks, first build

### 10.1 Phase 1 — restructure

**Skipped with layout (b).** If (a) is chosen: one pure-rename commit, one path-fix commit (list in 4.1), the full baseline again, and `git log --follow` on a few files.

### 10.2 Phase 2 — foundation

| # | Commit | Check |
|---|---|---|
| 1 | `build(ios): add project skeleton and CI` — `project.yml`, empty app, `FreeStrideCore` with one test, `.gitignore`, `.github/workflows/ios.yml` | YAML parses; Android baseline unchanged |
| – | **Checkpoint: the owner pushes; CI must be green before the port continues.** Repeated after every later commit or small batch | first real compile |
| 2 | `test: add shared golden fixtures` — `shared/fixtures`, Gradle test input, Android fixture test | Unit tests 52 → 52 + new ones |
| 3 | `feat(ios): port geo and formatting` | Swift tests |
| 4 | `feat(ios): port metrics and records` | fixtures |
| 5 | `feat(ios): port auto-pause, lift and elevation tracking` | fixtures, cadence case |
| 6 | `feat(ios): port GPX, goals, clipper, navigator, pistes` | fixtures |
| 7 | `feat(ios): generate string catalog` | converter checks |
| 8 | `feat(ios): add design tokens` | |
| 9 | `feat(ios): add storage and preferences` — workouts only; gear and privacy zones get their tables with their features | in-memory store, blob round trip, duplicate check |

CI: runner pinned to `macos-15`; the workflow picks the newest installed Xcode 26 and an iPhone 17 simulator. XcodeGen is not part of the image, so the workflow installs a pinned version. The workflow is limited to changes under `ios/**`, `shared/**`, `app/src/main/assets/**` and `app/src/main/res/values*/**`. It runs `swift test` for core and `xcodebuild test` for the app, and uploads screenshots and an unsigned `.ipa` for sideloading.

CI is the only compiler available without a Mac, and it runs only on pushed commits. Each push is made by the owner. Pushing to `main` also triggers the docs deployment, as it does today.

### 10.3 Phase 3 — features

One commit per row, MVP first: recorder and journal → permission flow and onboarding → map view → Record screen → save sheet → Feed → Detail → Stats → Profile → file backup and restore → device acceptance test → `ios/README.md` and root README. Then the ranked list in section 3. Anything postponed is marked `// TODO(ios-port): …` and updated in the matrix.

Each UI commit covers Dynamic Type, VoiceOver labels, Reduce Motion, dark mode and right-to-left.

### 10.4 Risks

| Risk | Effect | Answer |
|---|---|---|
| Code is written long before it is compiled | Errors pile up | CI after commit 1 **and after each later commit or small batch**; no new layer on a red build; core first |
| iOS sampling differs from Android | Auto-pause and lift detection behave differently | Throttle by timestamp, 1 s and 2 s fixtures, a real run and a real lift ride |
| Background recording cannot be tested in CI or fully in the Simulator | Lost or thinned tracks | Device test: 1 h with the screen locked, a phone call, low-power mode |
| App terminated while recording | Lost workout | Journal and recovery |
| Tile services change terms or block the app | Blank maps | Style URLs in one place; identifying User-Agent; settle Esri before release |
| Ellipsoidal distance differs from Android | Different splits | Section 5.4 tolerance and instrumented fixtures |
| Two implementations drift apart | Different numbers per platform | Shared fixtures run on both sides |

**Android defects found, not to be copied to iOS and not fixed here**

1. Offline regions and imported archives are never drawn (`util/OfflineMapsManager.kt`).
2. The weekly Drive job never uploads (`backup/ScheduledBackupWorker.kt`).
3. On a cold start `freestride://record?sport=RIDE` opens the preferred sport instead (`ui/record/RecordViewModel.kt`).
4. Record panels overlap the top buttons in landscape (`ui/record/RecordScreen.kt`).
5. The "no piste" text can never appear, because `pisteSummary` is an empty string and never null (`ui/detail/ActivityDetailScreen.kt`, line 683).

### 10.5 Most likely to fail on the first Mac build

1. `project.yml`: target dependencies, extension embedding, resource paths that leave `ios/`.
2. Strict concurrency around `CLLocationManagerDelegate`, `WKScriptMessageHandler` and ActivityKit types.
3. SwiftData macros and `Sendable` errors where model objects cross actors.
4. MapLibre: Objective-C style API names in Swift and `UIViewRepresentable` lifecycle.
5. `if #available` around view modifiers for glass, tabs and controls.
6. `#filePath`-relative fixtures in the app test target.
7. The generated string catalog: plural and format-specifier validation.
8. Signing, once HealthKit or App Groups are enabled.

---

## 11. Open questions

Reply "approve all defaults" or override by number. Defaults 9 and 12 need something from you even if you approve them.

| # | Question | Default |
|---|---|---|
| 1 | Repo layout? | (b): Android stays at the root, new `ios/` and `shared/`; no Phase 1 |
| 2 | Storage: SwiftData, or GRDB as a second dependency? | SwiftData with one track blob per activity |
| 3 | Map library: MapLibre Native, or MapKit without a dependency? | MapLibre Native |
| 4 | Tile providers and budget? | The same three layers as Android, OpenFreeMap for offline (a visibly different style), no paid provider; settle Esri's licence before a store release |
| 5 | Flyover: reuse the web page and bundle MapLibre GL JS 5.2.0 in the iOS app? **This is a second third-party library, so an exception to the dependency rule** (Android loads the same file from a CDN) | Yes, with its licence notice in the app |
| 6 | Backup: today's GPX format through Files, with its losses? | Yes; the lossless extension is a later proposal that needs an Android change |
| 7 | Any account on iOS? | None |
| 8 | XcodeGen, with `.xcodeproj` not committed? | Yes |
| 9 | Bundle ID, app name, Apple team? | `com.example.freestride`, "FreeStride", no team: enough for the skeleton, core and simulator builds. **Decided: keep the placeholder.** The real values and an iPhone are needed before the MVP can be accepted |
| 10 | Minimum iOS version? | 17 |
| 11 | May Android's test setup change? | Yes for a shared fixture folder and one new test class; no refactor of the recording service |
| 12 | How does the Swift code reach CI, given "never push"? | You push after Phase 2 commit 1 and again after each layer or small batch; work continues only on a green build |
| 13 | Tabs: native `TabView`, or rebuild the swipeable pager and morphing pill? | Native |
| 14 | SOS: keep, rename or drop on iOS? | "Share my location", after the MVP |
| 15 | Recording journal and recovery, which Android lacks? | Yes, in the MVP |
| 16 | About 71 hard-coded English texts: translate now? | English first, listed as a gap. **Decided for iOS: English and Hungarian** |
| 17 | Location permission: when-in-use only? | Yes |
| 18 | The five Android defects in 10.4? | Leave Android alone; handle them separately |
| 19 | Publish this plan on the docs site? | No, `plans/` only |
| 20 | `.agent/rules/git-workflow.md` says always push; you said never push. | Never push |
| 21 | Device backup of the workout store? | Off, as on Android; the MVP offers a backup file instead |

---

## 12. Appendix: permissions and settings

### 12.1 Android permissions

Source: `app/src/main/AndroidManifest.xml`.

| Permission | iOS |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | None needed |
| `ACCESS_FINE_LOCATION` | When-in-use location with precise accuracy |
| `ACCESS_COARSE_LOCATION` | Approximate accuracy; detected and refused for recording (section 7.1) |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | `location` background mode |
| `POST_NOTIFICATIONS` | Notification permission, only for route following. Live Activities have their own switch in iOS Settings |
| `VIBRATE` | None needed |
| `health.WRITE_EXERCISE`, `health.WRITE_EXERCISE_ROUTE` | HealthKit write access to workouts and workout routes |
| `health.WRITE_DISTANCE`, `health.WRITE_SPEED` | HealthKit write access to the distance and speed type of the sport. No speed type was looked up for skiing or walking (UNVERIFIED) |
| `health.WRITE_ELEVATION_GAINED` | No separate permission: written as workout metadata (`HKMetadataKeyElevationAscended`) |

### 12.2 Android settings

Source: `data/local/UserPreferencesRepository.kt`.

| Key | Default | iOS |
|---|---|---|
| `athlete_name` | "Athlete" | kept |
| `use_miles` | false | kept |
| `theme_mode` | system | kept |
| `appearance_style` | standard | kept |
| `preferred_sport` | run | kept |
| `map_layer` | standard | kept |
| `has_completed_onboarding` | false | kept |
| `auto_pause_enabled` | true | kept |
| `audio_cues_enabled` | false | kept, with audio cues |
| `weekly_distance_goal_meters` | 25,000 | kept, with goals |
| `weekly_vertical_goal_meters` | 500 | kept, with goals |
| `health_connect_enabled` | false | becomes `health_enabled`, with HealthKit |
| `last_backup_millis` | 0 | kept |
| `local_backup_tree_uri` | none | becomes a security-scoped bookmark |
| `app_icon_variant` | Obsidian | dropped: iOS remembers the chosen icon |
| `app_language` | none (system) | dropped: iOS Settings holds it |
| `account_display_name`, `account_email`, `auth_provider` | none | dropped: no account |
| `drive_backup_enabled`, `drive_backup_consented`, `pending_drive_backup` | false | dropped: no Drive |
