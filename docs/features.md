# Features

FreeStride brings pro-grade outdoor GPS tracking to Android without subscriptions, ads, or mandatory cloud accounts.

## Multi-Sport Tracking
- Supports **Run**, **Ride**, **Walk**, **Hike**, **Ski**, and **Snowboard**.
- Accurate **Mean Sea Level (MSL)** elevation conversion via `androidx.core:core-location-altitude` to eliminate the ~49 m WGS84 ellipsoidal offset.
- Outlier-filtered **Max Speed**, hysteresis-filtered **Elevation Gain/Loss**, moving vs. total time, and interactive **Elevation & Speed** scrubbing charts.

## Optical Liquid Glass & Material 3 Expressive
- 4-stage AGSL `RuntimeShader` optical pipeline (`LiquidGlassView`) with downscaled shared backdrop capture, dirty-hash GPU skipping, light or frosted blur, SDF lens refraction, motion-only 7-band chromatic dispersion, and sensor/touch specular highlights.
- Full **Material 3 Expressive** `STANDARD` mode available anytime in Profile.
- **Accent color** presets (*Lime*, *Strava Orange*, *Electric Blue*, *Coral*, *Purple*, *Wallpaper* on Android 12+) recolor tabs, buttons, chips, charts and route lines in every style.

## 3D Route Flyovers (Zero API Keys)
- Powered by **MapLibre GL JS v5** draped over **AWS Terrarium 3D DEM** (`exaggeration: 1.5`) with **Esri World Imagery** Satellite and **OpenTopoMap** Terrain basemaps.
- Extruded **3D OpenFreeMap buildings** with soft directional lighting and a live toggle pill.
- Pre-smoothed 7-point camera path with exponentially damped `center`, `bearing`, `zoom`, and clamped `50–55°` pitch.
- Preparation overlay fades smoothly into playback only after the map hits `idle`.

## Ski Lift Detection & Auto-Pause
- Offline rolling-window **Ski Lift / Gondola detector** pauses stats while ascending lifts (`ON_LIFT`), then resumes and increments **Runs** on sustained downhill movement.
- **Auto-Pause / Auto-Resume** with displacement-derived speed fallback (`resolveEffectiveSpeedMps`) so zero-speed GPS glitches never trap a workout paused.
- **Glove-friendly Slide-to-Pause** controls for winter sports.

## Route Planner
- Open it with the route button on **Record**. Tap to add points, hold and drag to move them, and use undo, clear or loop back to start.
- Follows roads and trails for **Run**, **Ride**, **Walk** or **Hike**, with distance, elevation profile and estimated time.
- Without a connection it draws straight lines; tap the notice to retry once you are back online.
- Save routes, import or export them as **GPX**, and follow one on the map while recording. The planned route is a dashed white line; your recorded track is solid in the accent color.
- Waypoints are sent to the FOSSGIS routing server and terrain tiles are fetched from AWS. Turn off **Snap to paths** to skip the routing server.

## Local-First Privacy, Maps & Tools
- **Offline Maps**, GPX import/export, and breadcrumb off-course haptic navigation.
- **Privacy Zones** clip start/end points from exported GPX files and `1080×1920` **Share Cards** while keeping your raw Room history intact.
- **Offline TTS Voice Cues**, **Gear Mileage Tracker** with wear alerts, **Personal Records** (`1k`, `5k`, `10k`, longest ride, ski vertical, max downhill speed), **Weekly Streak Rings**, and **Jetpack Glance** home-screen widget.
- **50+ Languages & RTL** with instant per-app locale switching.
