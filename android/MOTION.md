# MOTION.md — Dreamine

> Direction: Material 3 Expressive, adaptive, smooth, with deliberate motion. Entries below are `DECIDED` where they derive from that direction or from the Android UX quality rules.

## Design system
- Material 3 Expressive via `MaterialExpressiveTheme` (`DreamineTheme`), dynamic colour on Android 12+ with a teal fallback palette.
- One motion token object: `DreamineMotion` (`theme/Motion.kt`). No raw `tween()`/`spring()` outside token definitions.
- Expressive spatial scheme for container/state movement; Standard scheme (`dataSpatial`) for values read as data (progress, map coordinates, battery, signal). Reduced motion (system scale 0 or in-app flag) collapses spatial specs to snap while colour fades remain.

## Fallback
Unlisted motion → `DreamineTheme.motion.containerSpatial()` for movement and `colour()` for colour/alpha; navigation uses `navigationSpatial()` plus sequenced fades.

## Specs
| Intent | Binding | Tag |
|---|---|---|
| Top-level destination switch | fade-through: fade-out 90 ms, then fade-in 210 ms with 0.92→1 scale only when motion is enabled | DECIDED |
| Push/pop detail and predictive back | shared-axis X (24 dp) on `navigationSpatial()` + sequenced fades; predictive back scales to 0.94 and drifts toward the forward edge | DECIDED |
| Map / list-detail pane enter and exit | Navigation 3 `ListDetailSceneStrategy` on wide windows; panes animate with navigation tokens | DECIDED |
| Snackbar and inline status messages | fade on `fade()` + slide from bottom on `containerSpatial()` (no raw tween) | DECIDED |
| Robot progress, battery, signal, consumption bars | `dataSpatial()` (no expressive overshoot on data) | DECIDED |
| Robot pose on the map (live updates) | `dataSpatial()` interpolation of x/y/heading; no bounce, snaps under reduced motion | DECIDED |
| Status pill colour and label swaps | `colour()` for container/content, `contentSwap()` for label text | DECIDED |
| In-place state/content swaps (hero status/title, CleanGenius auto/manual, OTA check state) | `contentSwap()` = fade + 1/4-height vertical movement on `fastSpatial()`; reduced motion keeps cross-fade only | DECIDED |
| Selection feedback (Clean type cards, Find Robot card/icon) | `colour()` and `fastSpatial()` scale; check icon enters/exits with fade + scale, static check/border remains | DECIDED |
| Find Robot locator pulse | `ambientLoop(1600)` while active only; auto-stops after 12 s and has an explicit Stop button; skipped under reduced motion where the static rings convey state | DECIDED |
| Map pan/zoom and edit drawing | direct gesture tracking; no animated bounce; map edits undoable | DECIDED |
| Selectable chips, switches, cards | Material 3 platform state layer; 48 dp touch targets | DECIDED |
| Reduced motion | spatial snaps; colour and opacity cross-fades remain; static carrier communicates every state | DECIDED |

## Frequency map
- Home, Map, Clean, Device are daily high-frequency surfaces: no ambient loops, only state-layer feedback and navigation transitions.
- Find Robot is an occasional explicit tool: bounded ambient pulse with stop.
- Map edit confirms via undo + snackbar, not celebration.

## Reduced motion
- Enabled from Android "Remove animations" (`ANIMATOR_DURATION_SCALE == 0`) through `rememberSystemAnimationsEnabled` and `LocalReduceMotion`.
- `DreamineMapCanvas` pulse is not composed under reduce motion; static locator rings remain.
- All new `contentSwap()` transitions collapse to an opacity crossfade under reduce motion; map robot updates snap instead of interpolating.
