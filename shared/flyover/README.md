# Flyover page

Both apps use the same page: [`app/src/main/assets/flyover.html`](../../app/src/main/assets/flyover.html). It stays there so that the Android build does not change. iOS will bundle it from there when the flyover is ported.

The page gets one JSON object: `{ points: [{ lat, lng, alt, spd, distM, tMs }], layer, isDark }` with at most 600 points. Android builds it in `FlyoverPayloadBuilder.kt`, iOS in `Flyover.swift`.
