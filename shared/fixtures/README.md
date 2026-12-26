# Golden fixtures

Synthetic tracks with the results both apps must produce. Android checks them in `GoldenFixturesTest.kt`, iOS in `GoldenFixturesTests.swift`. All expected values come from the Android code; never edit them by hand.

| File | Written by |
|---|---|
| `<name>/track.csv`, `<name>/input.json` | `python shared/fixtures/generate_tracks.py` |
| `<name>/expected.json`, `records.json` | `GoldenFixturesTest`, run once with the environment variable `FREESTRIDE_WRITE_FIXTURES=1` |
| `planner.json` | `PlannerFixtureTest`, the same way. Surface types, stored route settings, routing options per choice, loop geometry, the kinds of legs and the order of unpaved ways |
| `android-location.json` | Recorded once on an Android emulator: `Location.distanceBetween` and `ActivityRepository.computeSplits`, which need a device. No Android test checks it, so a change to `computeSplits` needs a new recording |

An altitude of `NaN` in `track.csv` means unknown. `records.json` holds the personal records over all tracks.
