# FreeStride

A free, local-first Android fitness tracker built with **Kotlin** and **Jetpack Compose**—designed as a privacy-focused, no-API-key alternative to Strava with a selectable **Liquid Glass** AGSL optical UI.

---

## Features

### Tracking & Multi-Sport
- **6 Sports:** Run, Ride, Walk, Hike, Ski, and Snowboard.
- **Foreground GPS Service:** Reliable background recording with persistent live notification (distance, time, pause/resume controls).
- **Battery-Efficient Auto-Pause:** Automatically pauses/resumes based on sport-specific speed thresholds; manual pause always overrides auto-resume.
- **Ski & Snowboard Mode:** Automatic chairlift/gondola detection (`ON_LIFT` paused state), run counting, vertical drop, downhill distance/time, max downhill speed, and glove-friendly slide-to-pause controls.
- **Accurate Elevation & Metrics:** Mean Sea Level (MSL) altitude conversion (avoiding WGS84 ellipsoidal offset), hysteresis-filtered elevation gain/loss, outlier-filtered max speed, moving time, and per-km/mi splits.

### Maps & Navigation
- **Zero-Key Map Layers:** Live switching between:
  - **Simple:** Dark muted `FreeStrideOSM` (OpenStreetMap with compliant `User-Agent` and `TileSourcePolicy`).
  - **Terrain:** Topographic contours (`OpenTopoMap`).
  - **Satellite:** Natural-color aerial imagery (Esri World Imagery).
- **Glowing Active Route:** Two-layer route polyline with soft halo and bright core.
- **Offline Maps:** Bounded, rate-limited region caching (compliant providers only) and local `.mbtiles`/`.zip` archive import.
- **Route Breadcrumbs & Piste Matching:** Import a GPX target route with off-course haptic alerts, plus optional GeoJSON piste auto-naming for ski runs.
- **SOS Share:** One-tap `ACTION_SENDTO` SMS composer with coordinates, elevation, timestamp, and battery level (never auto-sends).

### Design & Localization
- **Material 3 Expressive + Liquid Glass:** Switch between **Standard** and **Liquid Glass** (4-stage optical pipeline on Android 13+: downscaled non-recursive backdrop capture, dirty-hash short-circuit, light GPU blur, and single-pass AGSL lens refraction with motion-only 7-band chromatic dispersion and sensor/touch-driven specular highlights), with automatic fallbacks for older APIs, Battery Saver, and High Contrast.
- **Interactive Charts:** Smooth Compose `Canvas` Elevation Profile and Speed Profile graphs with touch scrubbing.
- **Kinetic F-Wing Brand:** Hand-coded SVG/Vector adaptive launcher icon with monochrome themed-icon support.
- **50+ Languages & RTL:** Per-app language switcher supporting English + 50 additional locales (including full RTL mirroring for Arabic, Hebrew, Persian, and Urdu).

### Privacy, Data & Ecosystem
- **Local-First Storage:** Room database (with KSP) as the single source of truth; zero required backend.
- **GPX Import/Export & Privacy Zones:** SAF-based GPX import/export and configurable privacy zones that trim start/end points from shared exports and story cards without altering local data.
- **Backups:** Local weekly SAF folder backup (`WorkManager`) and optional opt-in **Google Drive** backup via Credential Manager. Backups keep full routes, including privacy zones, so don't share the backup file; use GPX export instead.
- **Extras:** Offline TTS audio split/pace cues, Gear mileage tracker, Weekly Goals & streaks, shareable Story Cards, Health Connect sync, Glance home-screen widget, and Quick Settings Tile.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin `2.2.20` |
| **UI** | Jetpack Compose (BOM `2026.11.01`), Material 3 `1.5.0` (Expressive) |
| **Shaders** | Custom AGSL `RuntimeShader` + `RenderEffect` (API 33+) |
| **Maps** | `osmdroid` `6.1.20` (OpenStreetMap / OpenTopo / Esri) |
| **Location** | Play Services `FusedLocationProviderClient` `21.4.0` + MSL Altitude |
| **Database** | Room `2.8.5` (KSP `2.3.6`) + DataStore Preferences `1.3.0` |
| **Auth** | Android Credential Manager (`androidx.credentials:1.5.0`) |
| **Build** | AGP `9.1.0`, Gradle `9.3.1`, `compileSdk = 37.0` |

---

## Getting Started

### Prerequisites
- Android Studio (with JBR / JDK 17+)
- Android SDK `37.0`
- An Android device or emulator (API 26+ recommended; API 33+ for full AGSL Liquid Glass)

### Build & Run
```powershell
# Optional on Windows if JAVA_HOME is not set
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# Build, run unit tests, and install debug APK
.\gradlew.bat assembleDebug testDebugUnitTest installDebug