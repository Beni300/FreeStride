# FreeStride Final Feature Set — Research & Architecture Decisions

This document records the bounded research pass and concrete design decisions for FreeStride's final feature set while keeping the app 100% local-first, zero-paid-API, and free of hardcoded secrets.

## 1. Liquid Glass in Jetpack Compose
- **Options Evaluated:**
  1. Third-party blur libraries (e.g., Haze): adds extra runtime dependencies and version-coupling risk against Compose BOM `2026.11.01` + Material 3 `1.5.0`.
  2. Platform `RenderEffect.createBlurEffect` (API 31+) via `Modifier.graphicsLayer`: zero extra dependency, hardware-accelerated GPU pass on Compose-rendered layers, graceful degradation below API 31.
  3. AGSL `RuntimeShader` (API 33+) for subtle specular refraction highlight on glass chrome rims: fast, lightweight, zero allocation when cached inside `remember`.
  4. `AndroidView` (`osmdroid` `MapView`) compositing: platform `View` surfaces rendered inside `AndroidView` cannot be reliably sampled by Compose `RenderEffect` across every GPU driver/emulator without expensive per-frame `PixelCopy`.
- **Decision:**
  - Implement a native, zero-dependency **`LiquidGlass`** theme system (`AppearanceStyle.STANDARD` default, `AppearanceStyle.LIQUID_GLASS` selectable):
    - `SHADED_BLUR` (API 31+ normal mode): subtle translucent glass backing + API 31+ blur on decorative backdrop layers (never blurring foreground text/numerals!) + API 33+ AGSL subtle diagonal sheen / specular rim + `#0E1013` obsidian & `#C6FF00` volt lime accents.
    - `TRANSLUCENT_FALLBACK` (API < 31, Battery Saver active, or high-contrast accessibility enabled): deterministic translucent vertical gradient + crisp rim stroke, zero blur passes.
    - `STANDARD_SOLID`: normal Material 3 Expressive surface styling.
  - **Outdoor & 120 Hz Rules:** Never stack nested blur passes, never allocate shaders/brushes per frame, never apply blur behind critical live numerals (`displayLarge` pace/distance/time), and never blur Satellite map imagery tiles.

## 2. Offline Maps & OpenStreetMap Tile Usage Policy
- **Policy Findings:** OpenStreetMap's volunteer-run tile servers (`tile.openstreetmap.org`) explicitly prohibit bulk downloading/scraping and require a valid non-generic `User-Agent`.
- **Decision:**
  - **Never** bulk-download from `tile.openstreetmap.org`. Keep our working `FreeStrideOSM` `TileSourcePolicy(2, FLAG_NO_BULK or FLAG_NO_PREVENTIVE or FLAG_USER_AGENT_MEANINGFUL)` and `OSM_USER_AGENT` + `cache/osmdroid/tiles_v2`.
  - For the **Offline Maps** manager:
    1. Primary compliant path: **Local archive import** (`.zip` / `.mbtiles` tile archives selected via Android SAF `OpenDocument`), completely offline and zero tile-server load.
    2. Secondary bounded region caching: small bounding-box preview cache (hard-capped at `<= 200` tiles, zoom `12–15`, `200 ms` rate limit, explicit user confirmation + attribution) **only** for CartoDB/OpenTopoMap sources whose terms allow limited caching, never OSM's main server.
  - For **Simple** (`MapLayer.STANDARD`) styling: use CartoDB Dark Matter (`dark_all`) in dark mode and Positron (`light_all`) in light mode (both verified HTTP 200 with our meaningful User-Agent, `© OpenStreetMap contributors © CARTO`), keeping Terrain (`OpenTopoMap`) and Satellite (Esri World Imagery `{z}/{y}/{x}`, natural un-filtered colors) intact.

## 3. Battery-Efficient Ski Lift Detection & Auto-Pause
- **Sensors Used:** `FusedLocationProviderClient` + optional hardware barometer (`Sensor.TYPE_PRESSURE`) when present + rolling GPS kinematics (`speed`, `bearing`, `altitude`).
- **Lift / Gondola Heuristic (`SkiLiftDetector`):**
  - Rolling `15–20 s` window: sustained positive elevation trend (`>= +6 m`), steady speed (`1.8–8.5 m/s`) with low speed variance (`stddev <= 1.8 m/s`), and stable bearing (`maxDelta <= 35°`).
  - Enters `ON_LIFT` (paused measurement state): lift distance, time, vertical, and max speed are **excluded** from ski downhill stats; notification displays localized `On Lift (Paused)`.
  - Exits `ON_LIFT` and increments `Runs` count on sustained downhill movement (`<= -5 m` vertical drop with downhill speed `>= 1.5 m/s`).
  - Works 100% offline; optional cached GeoJSON `aerialway` / `piste` data improves run auto-naming on explicit user import.
- **Auto-Pause (`AutoPauseController`):**
  - Sport-specific moving thresholds (`WALK/HIKE: 0.55 m/s`, `RUN: 0.9 m/s`, `RIDE: 1.5 m/s`, `SKI/SNOWBOARD: 1.2 m/s`).
  - Adaptive `LocationRequest`: `2 s` `PRIORITY_HIGH_ACCURACY` when actively moving; `7 s` `PRIORITY_BALANCED_POWER_ACCURACY` when `AUTO_PAUSED` or `ON_LIFT`.
  - Resumes after 2–3 consecutive readings above threshold. **Manual Pause always overrides Auto-Resume** until the user explicitly taps Resume.

## 4. Ecosystem Integrations
- **Health Connect (`androidx.health.connect:connect-client:1.1.0`):** Optional toggle in Profile with runtime SDK check (`getSdkStatus`). Writes `ExerciseSessionRecord` (with `ExerciseRoute` where supported), `DistanceRecord`, `SpeedRecord`, and `ElevationGainedRecord`. Graceful no-op if unavailable or denied.
- **Offline Audio Cues:** Android `TextToSpeech` + `AudioFocusRequest` (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`), initialized with the active app locale and falling back to English cleanly.
- **Quick Settings Tile & Glance Widget:** `TileService` (`FreeStrideTileService`) and Jetpack Glance `1.1.1` widget (`FreeStrideGlanceWidget`) displaying weekly distance/vertical + quick-start Run/Ski actions.
- **Privacy Zones:** Start/end trimming of GPS points inside user-configured home/work radii during GPX export, route sharing, and story card rendering. Raw Room DB rows stay intact.
- **Shareable Story Card:** Offscreen `1080×1920` Android `Canvas` Bitmap with obsidian/liquid-glass styling, privacy-clipped glowing route polyline, Kinetic F-Wing logo, key stats, shared via `FileProvider`.
- **SOS Share:** Confirmation/long-press opens `Intent.ACTION_SENDTO` (`smsto:`) pre-filled with localized lat/lon, altitude, timestamp, and battery percentage, plus Copy-to-Clipboard fallback. Never auto-sends.

## 5. Google Sign-In & Drive Backup
- **Auth:** Credential Manager (`androidx.credentials:1.5.0` + `googleid:1.1.1`) reads optional `GOOGLE_WEB_CLIENT_ID` from `local.properties` via `BuildConfig.GOOGLE_WEB_CLIENT_ID` (defaults to `""`). If blank, keeps graceful offline fallback with zero crash.
- **Drive Backup:** Uses `Identity.getAuthorizationClient` (Play Services Auth `21.4.0`) to request `https://www.googleapis.com/auth/drive.appdata` **only** on explicit user action or explicit opt-in scheduled backup confirmation. Never silently uploads; never stores OAuth tokens in plaintext. Offline queue (`pendingDriveBackup`) flushes via `WorkManager` (`NetworkType.CONNECTED`) only while consent remains valid.
- **Local Backup:** Weekly `.gpx` archive exported to a user-selected SAF folder (`ACTION_OPEN_DOCUMENT_TREE` via `DocumentFile`).

## 6. Pinned Dependencies Added
| Library | Version | Rationale |
| :--- | :--- | :--- |
| `androidx.appcompat:appcompat` | `1.7.1` | Per-app locales backport to `minSdk 26` |
| `androidx.health.connect:connect-client` | `1.1.0` | Optional workout export to Health Connect |
| `androidx.glance:glance-appwidget` | `1.1.1` | Home-screen weekly progress widget |
| `androidx.work:work-runtime-ktx` | `2.11.2` | Scheduled/offline-queued local & Drive backup |
| `androidx.documentfile:documentfile` | `1.1.0` | SAF folder backup (`ACTION_OPEN_DOCUMENT_TREE`) |
| `com.google.android.gms:play-services-auth` | `21.4.0` | Explicit-consent OAuth Drive scope via `AuthorizationClient` |
