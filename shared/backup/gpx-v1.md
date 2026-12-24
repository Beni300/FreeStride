# FreeStride GPX v1

The format of backups and exports on both platforms. Android: `GpxExporter.kt`, `GpxImporter.kt`, `LocalBackupManager.kt`. iOS: `GpxWriter.swift`, `GpxReader.swift`.

**File:** one GPX 1.1 file in UTF-8. Backups are named `freestride_backup_<yyyy-MM-dd>.gpx`. Backups contain full routes; files meant for others are clipped at privacy zones first.

**Written**

- `<metadata>`: `<name>` is the title of the workout, or `FreeStride Export (N activities)`; `<time>` is the start of the first workout.
- One `<trk>` per workout with `<name>`, `<type>` (`running`, `cycling`, `walking`, `hiking`, `skiing`, `snowboarding`) and one `<trkseg>`.
- `<trkpt lat lon>` with 7 decimals, `<ele>` in meters with 2, `<time>` in UTC (`2026-01-01T00:00:00Z`). Milliseconds are written only when they are not zero.
- A workout without points is written from its stored route line, without `<ele>` and with evenly spread times.

**Read**

- Points are sorted by time. Points without a time get the current time plus one second each.
- A missing `<ele>` is 0. All zeros mean that the altitude is unknown.
- The first `<name>` and `<type>` of a track count. The sport is matched loosely; unknown ones are runs.
- iOS skips points without a usable position. Android reads a missing or unreadable `lat` or `lon` as 0.
- A workout already exists if a stored workout that started within 7 days has a point with the same time in milliseconds and a position within 0.000001 degrees of the first imported point. An import adds all new workouts or none.

**Not in the file:** gear, privacy zones, goals, settings, lift flags, run count, vertical drop and downhill figures, piste names, speed and accuracy of points, and the active duration. A restored duration is the last time minus the first, so pauses and lifts are included.
