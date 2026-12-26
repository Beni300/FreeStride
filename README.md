# FreeStride

A free, local-first Android GPS fitness tracker built with **Kotlin** and **Jetpack Compose**—designed as a privacy-focused, zero-API-key outdoor tracker with a selectable real-time **Liquid Glass** AGSL UI, **Material 3 Expressive**, and **3D route flyovers**.

Documentation and screenshots also live in [`docs/`](docs/) (VitePress site deployed via GitHub Pages).

---

## Features

### Tracking & Multi-Sport
- **6 Sports:** Run, Ride, Walk, Hike, Ski, and Snowboard.
- **Foreground GPS Service:** Reliable background recording (`LocationTrackingService`) with a persistent live notification (distance, time, pause/resume/lift status) and intact session restoration when resuming from the save sheet.
- **Auto-Pause & Auto-Resume:** Sport-specific speed thresholds with displacement-derived speed fallback (`resolveEffectiveSpeedMps`) and strict manual-pause override; uses high-accuracy GPS at a lower polling interval during auto-pause and chairlifts so state transitions stay accurate.
- **Ski & Snowboard Mode:** Offline rolling-window chairlift/gondola detection (`ON_LIFT` paused state), run counting, vertical drop, downhill distance/time, max downhill speed, optional resort GeoJSON piste matching (`PisteMatcher`), and glove-friendly slide-to-pause controls.
- **Elevation & Metrics:** Mean Sea Level (MSL) altitude conversion (`core-location-altitude` + barometer fallback), hysteresis-filtered elevation gain/loss, outlier-filtered max speed, moving vs. total time, per-km/mi splits, and interactive scrubbing Elevation & Speed charts.

### Maps, 3D Flyovers & Safety
- **Zero-Key Map Layers (`osmdroid`):** Live switching between **Simple** (OpenStreetMap with a hue-preserving dark-mode filter and compliant `User-Agent`/`TileSourcePolicy`), **Terrain** (`OpenTopoMap`), and **Satellite** (Esri World Imagery), with a two-layer glowing active route and distinct lift segments.
- **3D Route Flyovers:** Embedded **MapLibre GL JS 5.2** WebView draped over **AWS Terrarium 3D DEM** (`exaggeration: 1.5`) with Satellite/Terrain basemaps, toggleable extruded **3D OpenFreeMap buildings**, 7-point smoothed damped follow/orbit camera, single-scrubber playback, and a live WebGL backdrop frame pump for Liquid Glass overlays.
- **Offline Maps & Breadcrumbs:** Bounded, rate-limited OpenTopoMap region caching (≤ 200 tiles, 200 ms delay), local `.mbtiles`/`.zip` archive import via SAF, and GPX target route breadcrumbs with off-course haptic alerts.
- **Route Planner:** Search for a place or address, start from your location, tap points on the map (drag to move, tap to delete), or draw freehand; loop back, go out and back, or reverse, with undo throughout. Routes snap to paths for the chosen sport through the keyless FOSSGIS Valhalla server, with only those surface preferences and the *Avoid busy roads* switch that change the path for the sport. *Create a loop* looks for up to six round trips of a chosen distance, optionally close to a climb target, and ranks them by measured distance, climb and surface. The card shows distance, climb, descent and estimated time, a draggable elevation profile, the shares of paved roads, paved paths, gravel, natural trails and busy roads, and alternatives between two points. Paths without surface data count as gravel, because the server does not tell its guesses from mapped surfaces. Routes never use ferries, boats or car trains. *Unpaved* measures the alternatives between two points and takes the one with the most unpaved ground for a reasonable detour. Where there is no path, the points are too far apart or the server does not answer, the route has a gap and a message, never a line across the map; it can be saved and followed once the gap is closed. Only without a connection, or with *Snap to paths* off, are there straight lines, drawn as dots. Routes are saved locally with their preferences, import/export as GPX, and can be followed while recording.
- **SOS Share:** One-tap `ACTION_SENDTO` SMS composer (and clipboard copy) with GPS coordinates, elevation, timestamp, and battery level—never auto-sends.

### Design, Branding & Localization
- **Material 3 Expressive + Liquid Glass:** Switch live between **Standard** (`MaterialExpressiveTheme`), clear **Liquid Glass** and the denser, easier-to-read **Frosted Glass** (4-stage optical pipeline on API 33+: downscaled non-recursive backdrop capture, sparse dirty-hash skipping, GPU blur, and process-cached AGSL lens refraction with motion/touch-driven 7-band chromatic dispersion and gravity/accelerometer specular highlights). Degrades automatically: `FULL_AGSL_LENS` (API 33+) → `BLUR_ONLY` (API 31–32) → `FROSTED_FALLBACK` (API < 31); Frosted Glass also steps down on Battery Saver and High Contrast.
- **Personalization:** System / Light / Dark themes, an **accent color** (*Lime*, *Strava Orange*, *Electric Blue*, *Coral*, *Purple*, or *Wallpaper* via Material You on Android 12+) used for tabs, buttons, chips, charts and route lines, an animated Canvas multi-sport launch intro (tap to skip), and **3 launcher icons** (*Obsidian*, *Liquid Glass*, *Alpine Blue*) switched via `activity-alias`.
- **51 Locales & RTL:** Per-app language picker (`en` + 50 locales, plus System default) with full RTL layout mirroring (`ar`, `he`, `fa`, `ur`), km/mi units, and offline TTS split and ski-run voice cues.

### Privacy, Backups & Ecosystem
- **Local-First Storage:** Room SQLite (`freestride.db`, schema v5) and DataStore Preferences as the single source of truth; zero required backend and `android:allowBackup="false"`.
- **GPX & Privacy Zones:** SAF-based single and multi-activity GPX import/export with atomic duplicate-safe restore; configurable **Privacy Zones** trim start/end points from shared GPX exports and `1080×1920` **Story Cards** without altering local Room history.
- **Scheduled & Cloud Backups:** Offline-capable weekly local SAF folder backup (`WorkManager`) plus optional opt-in **Google Drive** `appDataFolder` backup via Credential Manager and Play Services Auth (ephemeral tokens only). Backups preserve full, unclipped routes for complete recovery—do not share backup files publicly; use GPX export instead. Planned routes and the accent color are not part of these backups; export planned routes as GPX.
- **Planner Requests:** Planning is the one feature that sends chosen points off the device: route points go to `valhalla1.openstreetmap.de` (FOSSGIS), search text plus the map position rounded to about 1 km goes to `photon.komoot.io`, and the terrain tiles covering the route are fetched from AWS. Turn off *Snap to paths* to keep points away from the routing server. All are free public services without an uptime guarantee. Before distributing the app, check their usage policies: the Valhalla operators ask published apps to announce themselves in their GitHub Discussions (the app already sends the `X-Client-Id` header they ask for).
- **Progress & Integrations:** Weekly distance/vertical goals & day streaks, automatic **Personal Records** (`1k`, `5k`, `10k`, longest run/ride, fastest pace, biggest climb, ski vertical, max downhill speed), **Gear** wear tracking, **Health Connect** workout/route sync, **Jetpack Glance** home-screen widget (weekly stats + Run/Ride/Ski quick-launch), and an Android **Quick Settings Tile**.

---

## Architecture

- **Dependency Wiring (`FreeStrideApp` / `AppContainer`):** Manual application-scoped container providing `FreeStrideDatabase`, `ActivityRepository`, `UserPreferencesRepository`, `TrackingStateHolder`, and `targetBreadcrumbRoute` to Compose MVVM `ViewModel`s (`StateFlow` + `collectAsStateWithLifecycle`).
- **Navigation (`FreeStrideNavHost` + `MainTabs`):**
  - Top-level `NavHost` defines 4 destinations: `onboarding`, `main`, `activity_detail/{activityId}?justSaved={justSaved}`, and `flyover/{activityId}`.
  - All 4 primary tabs (**Feed**, **Record**, **Stats**, **Profile**) live inside `Screen.Main` as pages of a swipeable Compose `HorizontalPager` driven by `MainTabsState`—the single source of truth for pager position, spring-animated `TabJump` tap transitions (skipping intermediate tabs cleanly with parallax and crossfade), and indicator pill stretch.
  - `beyondViewportPageCount` keeps visited tabs composed so `Record`'s `OsmMapView` is never torn down across tab switches, while lazy first-visit composition keeps cold starts fast.
  - Each `TabPage` scopes `LocalLifecycleOwner` (`RESUMED` when visible, `CREATED` when hidden) and downgrades hidden tabs' glass mode to `FROSTED_FALLBACK`, pausing off-screen state collection, map rendering, preview GPS (`LifecycleStartEffect`), and backdrop captures while clearing focus.
  - `OsmMapView(claimTouches = true)` and `KeepHorizontalScrollInPage` prevent map panning and nested horizontal rows from accidentally swiping tabs.
  - Renders either the floating optical `FloatingLiquidGlassBottomBar` (with a 1:1 pager-tracking stretchy pill) or Material 3 `NavigationBar` (`StandardBottomBar`), throttles software glass captures during transitions, and routes deep links (`freestride://record?sport=...`) and quick-start extras (`EXTRA_START_SPORT`) directly to `Record`.
- **Tracking Pipeline:** `LocationTrackingService` (`LifecycleService`, `foregroundServiceType="location"`) consumes Fused Location updates off the main thread via a bounded `Channel`, runs `MslAltitudeResolver`, `AutoPauseController`, `SkiLiftDetector`, `ElevationTracker`, `RouteNavigator`, and `AudioCueManager`, and publishes `LiveTrackingState` snapshots to `TrackingStateHolder`.
- **Persistence:** Room v5 with explicit migrations (`1 → 2 → 3 → 4 → 5`, exported schemas in `app/schemas/`) across 6 tables (`activities`, `track_points`, `gear`, `privacy_zones`, `offline_regions`, `planned_routes`), paired with Preferences DataStore (`freestride_prefs`).

### Repository Layout
```text
app/src/main/
├── assets/flyover.html                   # MapLibre GL JS 3D terrain & buildings flyover
└── java/com/example/freestride/
    ├── auth/                             # Optional Google Sign-In (Credential Manager)
    ├── backup/                           # Local SAF, Google Drive appDataFolder, WorkManager
    ├── data/                             # ActivityRepository, Room DB/DAOs/entities, models, DataStore
    ├── integration/                      # Health Connect sync
    ├── location/                         # Foreground service, auto-pause, ski lift, MSL, elevation
    ├── ui/                               # Navigation (NavHost + MainTabs pager), screens, components, Liquid Glass theme
    ├── util/                             # GPX, privacy clipping, PRs, goals, piste matcher, SOS, story cards, i18n, TTS
    └── widget/                           # Jetpack Glance widget & Quick Settings Tile
app/src/test/                             # JVM unit tests
app/src/androidTest/                      # Compose UI & Room instrumented tests
docs/                                     # VitePress documentation site & screenshots
```

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin `2.2.20` |
| **UI & Navigation** | Jetpack Compose (BOM `2026.11.01`), Material 3 `1.5.0` (Expressive), Navigation Compose `2.10.2` |
| **Shaders** | Custom AGSL `RuntimeShader` + `RenderEffect` (API 33+) |
| **Maps & 3D** | `osmdroid` `6.1.20` (OSM / OpenTopoMap / Esri), MapLibre GL JS `5.2.0` (Terrarium DEM / OpenFreeMap) |
| **Location & Sensors** | Play Services Location `21.4.0`, `core-location-altitude` `1.0.1` (MSL), Barometer / Gravity |
| **Storage & Background** | Room `2.8.5` (KSP `2.3.6`, schema v5), DataStore `1.3.0`, WorkManager `2.11.2`, DocumentFile `1.1.0` |
| **Integrations** | Health Connect `1.1.0`, Jetpack Glance `1.1.1`, Credential Manager `1.5.0` + Google ID `1.1.1` + Play Services Auth `21.4.0` |
| **Build & SDK** | AGP `9.1.0`, Gradle `9.3.1`, `compileSdk = 37.0`, `targetSdk = 36`, `minSdk = 26`, Java `11` |
| **Docs** | VitePress `1.6.3` (Node.js 20+) |

---

## Getting Started

### Prerequisites
- **Android Studio** (with bundled JBR / JDK 17+)
- **Android SDK `37.0`**
- An Android device or emulator (**API 26+** required; **API 31+** for GPU blur; **API 33+** for full AGSL Liquid Glass)
- **Node.js 20+** (only needed to run or build the `docs/` site)

### Optional: Google Sign-In & Drive Backup
FreeStride builds and runs fully offline without any keys. To enable optional Google Sign-In and private Drive `appDataFolder` backups:
1. In Google Cloud Console, register an **Android** OAuth client for `com.example.freestride` with your signing SHA-1 fingerprint, and create a **Web application** OAuth 2.0 Client ID.
2. Add the Web Client ID to `local.properties` (gitignored):
   ```properties
   GOOGLE_WEB_CLIENT_ID=your-web-client-id.apps.googleusercontent.com
   ```
3. Rebuild the app; Drive backup only uploads after explicit user consent.

---

## Build, Test & Docs Commands

On **Windows (PowerShell)**, set `JAVA_HOME` first if it is not already configured (use `./gradlew` on macOS/Linux):

```powershell
# Optional on Windows if JAVA_HOME is not set
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# Build debug APK
.\gradlew.bat assembleDebug

# Install debug APK to a connected device/emulator
.\gradlew.bat installDebug

# Run local JVM unit tests (metrics, auto-pause, ski lift, recording safety,
# privacy/navigation, PRs, goals/backup, Liquid Glass policy, MainTabs pager,
# flyover payload, accent contrast, route planner, Google Sign-In, 50-locale completeness)
.\gradlew.bat testDebugUnitTest

# Run instrumented tests on a connected device/emulator
# (MainTabsUiTest pager/RTL/quick-start UI tests, BackupRestoreTest and RouteGpxDeviceTest Room/GPX tests)
.\gradlew.bat connectedDebugAndroidTest

# Run Android Lint
.\gradlew.bat lintDebug
```

### Documentation Site (`docs/`)
```powershell
cd docs
npm ci
npm run docs:dev    # local dev server
npm run docs:build  # production build (enforces dead-link checks)
```
