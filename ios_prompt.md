ultracode:



\# Port All Completed FreeStride Android Features (Including Phase 2.5) to iOS



Port all completed \*\*Android\*\* features in \*\*FreeStride\*\*—including the finalized \*\*Phase 2.5 Route Planner\*\* and upgraded \*\*Freehand Drawing\*\*—to the \*\*iOS\*\* target in this repository so both platforms reach full feature parity.



\## First Step: Inspect \& Plan Before Editing

Before modifying any files, inspect:

1\. The finalized \*\*Android\*\* implementation (glass/contrast heuristics, accent palettes, Valhalla/Photon clients, smart Freehand snapping, loop generator \& `D+` ranking, 4-category surface classifier, elevation tile sampler, GPX serializer, persistence schema, and tests).

2\. The existing \*\*iOS\*\* target (Swift/SwiftUI architecture, deployment target, Swift concurrency mode, map stack, persistence layer, `.xcstrings` catalog, and Xcode project / manifest setup).

3\. `shared/fixtures` (including Phase 2.5 surface sorting, loop geometry, Freehand/routing, and saved-preferences fixtures) and our \*\*`macos-15` GitHub Actions workflow\*\* (`def411c`, targeting \*\*Xcode 26.3 / iOS 26.2 simulator\*\*).



Briefly present your modular architecture plan and any genuine iOS vs. Android trade-offs before writing code.



\---



\## Guardrails \& Parity Contract

\- \*\*Android is the behavioral source of truth:\*\* Match Android's routing payloads, costing/preference mappings, Freehand snapping, loop \& `D+` ranking logic, 4-category surface classification rules, GPX schema, metrics formulas, and glass/accent colors—verify directly from Android code rather than guessing.

\- \*\*Keep `shared/fixtures` \& localization in sync:\*\* Validate routing, elevation, surface breakdown, loop geometry, and saved-preferences round-trips against `shared/fixtures` in iOS unit tests. Keep the iOS string catalog aligned with Android's 51-language strings (verifying `.xcstrings` JSON integrity).

\- \*\*Native iOS craftsmanship:\*\* Use idiomatic Swift Concurrency (`async/await`, structured `Task` cancellation), native materials/safe areas, Swift Charts (or a smooth custom chart if scrubbing performs better), and native iOS document picker / share sheet for GPX—never translate Android idioms literally.

\- \*\*CI-first Xcode 26.3 compile hygiene:\*\* Register every new or moved Swift file properly in the Xcode project / manifest (both app and test targets). Verify imports, `@MainActor` / `Sendable` strict-concurrency safety, availability guards, and real iOS 26 / SDK APIs so the `macos-15` CI build passes cleanly.

\- \*\*Scope boundary:\*\* Do not modify Android code or `.idea/` files.



\---



\## Complete Feature Set to Port to iOS



\### 1. Liquid Glass UI, Edge-to-Edge Layout \& Accent Colors

\- \*\*Dual Glass Style Toggle (`Settings → Appearance`):\*\* Persist \*\*Clear Liquid Glass\*\* \*(default)\* vs. \*\*Frosted Glass\*\*, overriding iOS 26 system defaults where necessary so FreeStride's custom glass modes remain consistent and predictable.

\- \*\*Adaptive Foreground Contrast:\*\* Maintain per-pill/background luminance sampling with light/dark ink and subtle glyph shadows over bright street maps and dark satellite tiles—without flattening Clear Liquid Glass with heavy opaque tints.

\- \*\*Edge-to-Edge Map:\*\* Extend the map cleanly behind the status bar with no dark strip or unwanted gradient scrim. Apply top safe-area padding only to overlaid chrome (GPS pill, sport chips, top-right map buttons) while keeping status bar content legible over light and dark tiles.

\- \*\*Accent Color Picker (`Settings → Appearance`):\*\* Persist \*\*Lime\*\* \*(default)\*, \*\*Orange\*\*, \*\*Electric Blue\*\*, \*\*Coral\*\*, \*\*Purple\*\*, and \*\*Dynamic / System\*\* (idiomatic iOS behavior). Apply consistently across active tabs, primary CTAs, selected sport chips, \*\*Stats\*\* charts, and map route lines.



\### 2. In-App Route Planner (Full Phase 2.5 Parity)

\- \*\*Entry \& Search:\*\* \*\*Plan Route\*\* mode from the \*\*Record\*\* screen with a compact glass \*\*Photon\*\* search bar (debounced/cancellable) to jump to a place or insert it as start, stop, or destination, plus one-tap \*\*Start from my location\*\*.

\- \*\*Direct Map Editing \& Smart Freehand Drawing:\*\*

&#x20; - Tap to add/extend waypoints, tap a waypoint to delete it, plus \*\*Undo\*\*, \*\*Clear\*\*, \*\*Loop back to start\*\*, \*\*Reverse\*\*, and \*\*Out-and-back\*\*.

&#x20; - \*\*Smart Freehand / Draw\*\* matching finalized Android behavior (approximate corridor simplification \& snapping for both open and loop strokes, relaxing unroutable off-trail points, 2–3 snapped alternatives with real `D+` / `D−`, straight lines only as last resort, and ignoring accidental tiny taps).

\- \*\*Routing Engine, Alternatives \& Offline Fallback:\*\*

&#x20; - \*\*Valhalla (FOSSGIS)\*\* routing with Android's app identifier header, paired with existing \*\*terrain/elevation tiles\*\*.

&#x20; - Sport-aware routing (\*\*Run\*\*, \*\*Ride\*\*, \*\*Walk\*\*, \*\*Hike\*\*), up to \*\*3 A→B route alternatives\*\* displaying real distance and `D+` / `D−`, and seamless \*\*straight-line offline fallback\*\* (with subtle status indicator) when truly offline or unreachable.

\- \*\*Roundtrip / Loop Generator:\*\*

&#x20; - Compact glass loop panel with start by \*\*GPS, search, or map tap\*\*, distance by \*\*slider or numeric input\*\* (respecting km/miles; limits matching Android: \*\*60 km on foot\*\*, \*\*120 km by bike\*\*).

&#x20; - Multi-bearing \*\*4-point circle strategy\*\* with one distance correction pass, generating \*\*up to 6 loops\*\* (cancellable at any time), trimming dead-end detours, and regenerating on sport/surface changes.

&#x20; - Loops remain normal editable, undoable, savable routes.

\- \*\*Elevation Gain Target (`D+`):\*\*

&#x20; - Optional climb target in the loop panel; use terrain tiles to prioritize promising directions, then rank loops by measured climb.

&#x20; - Show honest feedback when terrain doesn't match (e.g., \*"Closest: 120 m, target 500 m"\*).

\- \*\*4-Category Surface Breakdown \& Honest Routing Steering:\*\*

&#x20; - \*\*Breakdown bar (all sports):\*\* `Paved road`, `Paved path`, `Gravel / compacted`, and `Natural trail` (plus `Unknown` for ferries / drawn segments), with the short honesty note under the bar that some surfaces are estimated by the server.

&#x20; - \*\*Surface choices matching real Valhalla limits:\*\*

&#x20;   - \*Loops:\* all 4 types, selected by measuring finished loops.

&#x20;   - \*Other routes:\* \*\*Ride\*\* gets `Mixed`, `Paved roads`, `Paved paths`, and `Unpaved`; \*\*on foot\*\* (`Run` / `Walk` / `Hike`) gets `Mixed`, `Paved roads`, and `Paths \& trails`.

&#x20;   - Hide \*\*Avoid busy roads\*\* for \*\*Ride + Paved roads\*\* (contradictory), with the short warning matching Android.

\- \*\*Collapsible Metrics Card \& Interactive Elevation Chart:\*\* Collapsed shows distance, climb, and estimated time; expanded adds descent, the 4-category surface breakdown bar, and an interactive elevation chart scrubbed to highlight the corresponding point on the map.

\- \*\*Persistence, GPX \& Live Recording Guide:\*\*

&#x20; - Save and manage routes locally \*\*alongside route preferences\*\* (surface, avoid busy roads, loop distance/climb targets) using one new optional field/property so older saved routes decode cleanly without re-routing and default to `Mixed`.

&#x20; - Native iOS \*\*GPX import \& export\*\*, round-trip compatible with Android.

&#x20; - Load any saved route onto the \*\*Record\*\* map as a visually distinct live guide overlay with \*\*start, finish, and direction markers\*\* without interfering with active GPS tracking.



\---



\## Open to Your Judgment (iOS Engineering Decisions)

\- \*\*iOS 26 glass \& luminance architecture:\*\* Choose the cleanest way to override or blend with iOS 26 system glass defaults so Clear Liquid Glass and Frosted Glass both stay crisp and readable.

\- \*\*Gesture coexistence:\*\* Keep map pan/zoom, tap-to-add/delete waypoints, Freehand drawing, collapsible sheet drag, and elevation chart scrubbing completely conflict-free.

\- \*\*Map overlays, charting \& async polish:\*\* Use the existing iOS map stack idiomatically, pick Swift Charts vs. a custom chart view for smooth scrubbing, cancel superseded Photon/Valhalla/loop tasks cleanly, and ensure offline flows (saved routes, GPX, straight-line fallback, live guide) work reliably without network access.



\---



\## Execution \& Verification

1\. \*\*Plan first\*\*, then implement in clean, reviewable modules:

&#x20;  - Theme, Liquid Glass, edge-to-edge layout \& accent customization

&#x20;  - Routing, Freehand snapping, loop/`D+` generator, 4-category surface classifier, elevation \& GPX domain + `shared/fixtures` unit tests

&#x20;  - Route Planner UI, saved routes with preferences \& live Record guide overlay

2\. \*\*Pre-CI self-audit:\*\* Double-check all Xcode project/manifest references, Swift concurrency safety, `shared/fixtures` alignment, and `.xcstrings` validity for `macos-15` (Xcode 26.3 / iOS 26.2 simulator).

3\. \*\*Summary:\*\* Report everything implemented, any checks run locally, and the exact build/test/visual checks remaining for the GitHub Actions `macos-15` runner and simulator.

## Unattended Overnight Mode

I am going to sleep and won't be available to approve plans or answer questions. Run end-to-end autonomously without pausing:

\- Do NOT stop to present a plan for approval—inspect the repo, choose the cleanest native iOS architecture, and immediately implement everything.

\- When finished, run all local verification checks (`shared/fixtures` alignment, `.xcstrings` JSON check, Xcode project/manifest audit, Swift concurrency audit).

\- Verify we are on the `ios-foundation` branch (switch to it if not, without touching `main` or Android branches), commit all changes with a clear message, and push to `origin ios-foundation`.

\- If you hit an ambiguous edge case, choose the safest option matching Android behavior and note it in your final summary for me to review in the morning.

