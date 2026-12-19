# Dreamine

## Platform & Form Factors
Android (Jetpack Compose). Phone first; foldables, tablets and windowed/resizable windows supported. Material 3 Expressive.

## Users
Owners of supported Dreame robot vacuums (such as Dreame X50 Ultra Complete `dreame.vacuum.r2538z` and Dreame L20 Ultra `dreame.vacuum.r2394a` via the `dreame_vacuum` Home Assistant integration) who want to run the robot from a local control surface without depending on the vendor cloud or the official app. Primary use is at home on the LAN, on a phone or tablet, with occasional dock-side checks.

## Product Purpose
Dreamine is the local-first control surface for the vacuum: live status, interactive maps and map management, cleaning type/scope setup, cleaning settings, consumables, dock/station settings, OTA management, Wi-Fi management with a Wi-Fi map, Matter integration status/pairing, Find Robot and device information. It succeeds when the owner can detach from the vendor app entirely except for fetching OTA images.

## Positioning
Unlike the vendor app, Dreamine is designed to talk to a local broker/sidecar, expose the robot's control surface without a cloud account, and treat the map as the primary interactive surface. The robot's camera feed is intentionally not part of the product.

## Operating Context
Home Wi-Fi LAN; robot on its dock or cleaning; local broker (MOVA Local compatible API) reachable on the LAN, or—during the pre-cutover pilot—a Home Assistant vacuum integration over LAN REST. Camera/video is out of scope by explicit user choice. By default the app runs with rich, clearly labelled demo state; the Device info screen can connect live to Home Assistant without changing the robot's cloud setup.

## Capabilities and Constraints
- Interactive map: pan/zoom, room selection, live robot marker/path, saved maps and floors, rename, backup/restore, map edit modes (no-go zones, walls, carpets, furniture), undo.
- Cleaning: type (vacuum, mop, sweep+mop, mop after sweep), scope (whole home, selected rooms, zone, spot), room selection, suction/water/mop humidity, passes, route/order, CleanGenius, start/pause/dock.
- Status & consumables: battery, task progress, dock state, consumable wear percentages and resets.
- Dock/station settings, cleaning settings and schedules; in live Home Assistant mode, controls, options and consumables are capability-driven from the entities and options actually exposed by the robot, leaving unreported telemetry explicitly marked as not reported rather than inventing defaults.
- OTA: local-sidecar status, current/latest firmware, check-for-update metadata, cache state; no update install is triggered from this milestone.
- Wi-Fi management: connected AP, IP/MAC/RSSI, saved networks, Wi-Fi signal map.
- Matter: status and pairing-code surface when available through the local bridge; clearly labelled if unavailable.
- Find robot: locate/ring robot with visual confirmation.
- Device info: model, serial, firmware, hardware, network and local-broker connection details.
- Adaptive layout: NavigationSuiteScaffold (bottom bar/rail), Navigation 3, list-detail on wide windows, 48dp touch targets, font-scale tolerance, unlocked orientation.
- Motion: Material 3 Expressive motion scheme, reduced-motion fallback, purposeful transitions only.

## Brand Commitments
Material 3 Expressive. Adaptive, smooth, with deliberate motion. Use the `rock3r/android-ux-skills` rules for motion and adaptive quality.

## Evidence on Hand
- Measured HA entity profile (`dreame_vacuum` v2.0.3) for Dreame L20 Ultra (`dreame.vacuum.r2394a`), Dreame X50 Ultra Complete (`dreame.vacuum.r2538z`, original target; live profile covered by a synthetic fixture), and the MOVA Local add-on protocol.
- The visual identity is Material 3 Expressive with dynamic colour and a custom map illustration system.

## Product Principles
1. Local-first and transparent about connectivity.
2. Glanceable robot state in under two seconds.
3. The map is the primary control surface; every room/zone action stays close to the map.
4. Destructive actions (map edits, resets, cleaning stops) confirm or undo.
5. Motion explains spatial/state change and disappears when the user reduces motion.

## Accessibility & Inclusion
48dp minimum targets, font-scale tolerance, TalkBack labels on map/canvas controls, colour does not carry meaning alone, reduced-motion support through the system setting.

## Explicit Non-Goals
- Camera / live video / microphone features.
- Vendor cloud account login or vendor telemetry.
- iOS app in this milestone.

## Screens & Flows in Mind
- **Home**: robot hero/status, start/pause/dock, quick scope, map preview, consumables and dock glances.
- **Map**: interactive floor plan, room/zone selection, robot tracking, map management and edit tools.
- **Clean**: clean type, scope, rooms, suction/water/mop settings and start.
- **Device**: hub for Dock, Consumables, OTA, Wi-Fi, Matter, Find Robot, Device Info and local connection.
- **Dock / Consumables / OTA / Wi-Fi / Matter / Find Robot / Device Info**: detail screens, list-detail on wide windows.
