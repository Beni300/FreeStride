# Getting Started

FreeStride is built to run **100% locally** on Android 8.0+ (API 26+) with zero required accounts or API keys.

## 1. Install the APK

1. Download the latest APK from [GitHub Releases](https://github.com/Beni300/FreeStride/releases/latest).
2. Open the APK on your Android device and allow installation from your browser or file manager if prompted.
3. Launch FreeStride and watch the quick stick-figure launch intro (tap anywhere to skip).

## 2. Grant Permissions

FreeStride only asks for permissions needed to record your workouts reliably:

- **Location (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`):** Required to record GPS routes, pace, elevation (MSL), and ski runs.
- **Foreground Location Service:** Keeps tracking accurately with the screen locked.
- **Notifications (`POST_NOTIFICATIONS`):** Displays live distance, time, `On Lift`, and `Auto-Paused` controls on the lock screen.

## 3. Choose Your Visual Style

Open **Profile → Appearance** to switch instantly between:

- **Liquid Glass (API 33+ full AGSL refraction):** Crystal-clear translucent controls that bend and refract the map beneath them, also on Battery Saver. Android 11 and older get a clean, nearly opaque fallback.
- **Frosted Glass:** The same controls with a stronger blur and a denser tint, for easier reading over busy maps. Battery Saver keeps the blur without the refraction.
- **Standard (Material 3 Expressive):** High-contrast Material 3 Expressive containers and spring motion.

Pick an **accent color** in the same place; *Wallpaper* follows your Material You colors on Android 12 and newer.

You can also pick from **3 launcher icons** (*Obsidian*, *Liquid Glass*, and *Alpine Blue*) and **50+ languages** right inside Appearance.

## 4. Optional Google Sign-In & Drive Backup

FreeStride records and stores workouts completely offline out of the box. If you build from source and want optional Google Sign-In + private `appDataFolder` Drive backups:

1. Create a **Web application** OAuth 2.0 Client ID in Google Cloud Console (and register your package name `com.example.freestride` + SHA-1 fingerprint on an Android OAuth client).
2. Add your Web Client ID to `local.properties` (gitignored):

```properties
GOOGLE_WEB_CLIENT_ID=your-web-client-id.apps.googleusercontent.com
```

3. Rebuild with `./gradlew assembleDebug`. Backups only ever run after explicit user approval.
