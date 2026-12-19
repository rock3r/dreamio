# Dreamine

Dreamine is a local-first native Android control app for supported **Dreame robot vacuums and docks** — **L20 Ultra** (`dreame.vacuum.r2394a`, measured HA entity profile on `dreame_vacuum` v2.0.3) and **X50 Ultra Complete** (`dreame.vacuum.r2538z`, original target; live profile covered by a synthetic fixture) — built with Jetpack Compose and Material 3 Expressive.

It is designed to run without the vendor app in day-to-day use: interactive maps, cleaning setup, schedules, dock controls, consumables, cleaning history, firmware metadata, Wi-Fi/signal views, Matter status, find-robot and device information. Camera, live video, microphone and remote-photo features are intentionally excluded.

The current build ships with a rich **Demo** state and an optional **live Home Assistant REST backend** for testing against a real robot before migrating to a local broker such as [MOVA Local](https://github.com/JustAnotherPU/mova-local-ha).

## Features

- **Home** — glanceable robot status, battery, active dock cycle, Start/Pause/Resume, map preview, quick scope, consumables and dock glance, firmware check.
- **Map** — interactive floorplan canvas with pan/zoom, room selection, robot/dock/heading, zones, walls, carpets, no-mop areas, furniture, accessible edit tools, per-room order, map management, backups and undo.
- **Clean** — cleaning type (vacuum, mop, vacuum & mop, sweep then mop), whole home / rooms / zone / spot scopes, suction, water, mop humidity, passes, route, CleanGenius, edge/carpet/obstacle settings and a persistent Start/Pause bar.
- **Schedules & preferences** — schedule add/edit/delete/toggle, DND hours, child lock, voice assistant, volume, auto-resume and carpet policy.
- **Device hub** — Dock & station, Consumables, Firmware & OTA, Wi-Fi management + signal map, Matter, Find robot, Cleaning history, Robot preferences and Device info/connection.
- **Adaptive** — phone bottom bar, tablet/foldable navigation rail, Navigation 3 list-detail, edge-to-edge safe-drawing insets, dark/light themes, reduced-motion support and font-scale tolerance.

## Project structure

```text
android/                         Android app (AGP, Kotlin, Compose, Material 3)
  app/src/main/kotlin/dev/rock3r/dreamine/
    data/                        Backend contract + Home Assistant REST client
    model/                       Demo data and domain models
    navigation/                  Navigation 3 routes and per-tab back stacks
    theme/                       Material 3 Expressive theme and motion tokens
    ui/                          Map canvas, reusable components and screens
  docs/                          Product, design, motion, backend and UX notes
ha/                              Example MOVA Local options (placeholders)
.github/workflows/ci.yml         CI: unit tests and debug build
```

## Build & test

Requirements: JDK 21 and Android SDK 35+ (compileSdk 37). Gradle wrapper is included.

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Debug APK output: `android/app/build/outputs/apk/debug/app-debug.apk`.

The app has no analytics, telemetry, camera, microphone or media permissions. Demo mode uses fictional placeholder data.

## Optional: test against a real vacuum via Home Assistant

The app can talk to a local Home Assistant instance over its REST API so you can evaluate it against a real robot before switching the robot to a local broker. No vendor cloud credentials are stored in the app.

1. Create a long-lived access token in Home Assistant (**Profile → Security → Long-lived access tokens**).
2. Open **Device → Device info & connection** in Dreamine.
3. Enter your own values:
   - Home Assistant URL, e.g. `http://homeassistant.local:8123`
   - Long-lived access token
   - Your vacuum entity, e.g. `vacuum.robot_vacuum`
   - Your map camera entity, e.g. `camera.robot_map`
4. Tap **Connect & test**.

The URL, token and entity IDs are stored only in the app's private SharedPreferences and sent only to the URL you enter. LAN HTTP is enabled for local testing; HTTPS URLs are also supported. See [android/docs/LIVE_BACKEND.md](android/docs/LIVE_BACKEND.md) for what works in live mode and what is intentionally local-only.

## Architecture notes

- `DreamineBackend` is the boundary between UI state and live APIs. The current live implementation is `HomeAssistantBackend` (backed by pure `HaStates`, `RobotProfileParser`, `HaSnapshotParser` and `HaCommandPlanner` components); the Demo state is local and deterministic.
- `DreamineViewModel` owns the UI state machine, optimistic commands, polling/connection state (`Demo`, `Connecting`, `Connected`, `Reconnecting`, `AuthFailed`, `Error`) and local simulation for Demo mode.
- `DreamineMapCanvas` renders the local vector floorplan (from Home Assistant raw map geometry when available, or a calibrated camera bitmap fallback) with a bespoke robot marker, room-coloured labels, faint carpet washes and exact room-cell hit testing.
- A future MOVA Local backend can implement the same `DreamineBackend` contract for fully local operation; see [android/docs/ROADMAP.md](android/docs/ROADMAP.md).

## Documentation

- [android/PRODUCT.md](android/PRODUCT.md) — product scope and principles
- [android/DESIGN.md](android/DESIGN.md) — visual system and components
- [android/MOTION.md](android/MOTION.md) — motion tokens, fallbacks and reduced motion
- [android/docs/LIVE_BACKEND.md](android/docs/LIVE_BACKEND.md) — Home Assistant live backend setup and limits
- [android/docs/UX_REVIEW_SUMMARY.md](android/docs/UX_REVIEW_SUMMARY.md) — synthetic UX research sweep and fixes
- [android/docs/ROADMAP.md](android/docs/ROADMAP.md) — completed work and next milestones

## Known limitations

- The current live backend is the Home Assistant REST bridge. A dedicated MOVA Local HTTPS/MQTT client, map upload/download codec and local OTA install trigger are future milestones.
- Home Assistant's `/api/states` REST API does not expose device-registry `model_id` or serial numbers; live mode derives supported controls, dock options, routes, carpet policies and consumables dynamically from the entities and `select` options exposed by the `dreame_vacuum` integration.
- Live map edits (zones, walls, carpets, furniture, room/map names, room order, backups, deletion), Zone/Spot cleaning, and DND-hour write-back (when `time.*_dnd_*` entities exist) are wired through `dreame_vacuum` services. Schedule editing, Wi-Fi scanning/provisioning, Matter pairing and OTA checking need a local broker/sidecar; live mode keeps them read-only or disabled with explicit notes.
- Room and furniture kind inference uses MDI room icons plus English and Italian keywords; Home Assistant instances localized to other languages fall back to generic room/furniture kinds.
- Live mode polls `/api/states` every 2 seconds (~1 MB on a ~2,100-entity Home Assistant instance) while caching the map camera PNG by `updated_at`; WebSocket push is planned.
- Real-device runtime states (mid-clean, pause/cancel, faults, offline recovery, low supplies), full TalkBack traversal and 2.0× font-scale verification need further device testing.
- Older UI copy is not yet fully extracted into `strings.xml`; key plurals are localized.

## Non-affiliation

Dreamine is an independent community project and is not affiliated with or endorsed by Dreame. Dreame and DreameHome are trademarks of their respective owner. MOVA Local is a separate community project.

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
