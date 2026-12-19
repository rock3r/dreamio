# Live Home Assistant backend

Dreamine can optionally connect to a local Home Assistant REST API to test against a real robot before switching it to a local broker. This is a bridge for evaluation; the default and private mode is Demo.

## Setup

1. In Home Assistant, create a long-lived access token (**Profile → Security**).
2. Open Dreamine → **Device → Device info & connection**.
3. Enter your own values:
   - **Home Assistant URL** — e.g. `http://homeassistant.local:8123`
   - **Long-lived access token**
   - **Vacuum entity** — e.g. `vacuum.robot_vacuum`
   - **Map camera entity** — e.g. `camera.robot_map`
4. Tap **Connect & test**. Configuration is saved in the app's private SharedPreferences and polled every 2 seconds.
5. **Use demo** returns to fictional local state at any time.

LAN cleartext HTTP is permitted (`usesCleartextTraffic`) for local testing; HTTPS URLs also work. Do not share your access token.

## What works live

- Robot state, battery, activity, progress, current room, stations status, fault state, firmware version and history.
- Real map image from the map camera entity (if available), room bounds, robot/dock position, and room/grid metadata exposed in camera attributes.
- Commands through standard Home Assistant services:
  - Whole-home/room start, pause, resume, dock and locate.
  - Cleaning mode, suction, mop humidity, CleanGenius, carpet boost, obstacle avoidance and route.
  - DND, child lock, voice assistant, volume, auto-resume and carpet policy.
  - Dock automation switches, wash temperature, drying time, station mode and frequencies.
  - Consumable resets and station wash/empty/dry/self-clean actions.
- Consumables, cleaning history, firmware metadata and capability states when reported by the Home Assistant integration.
- Map editing writes back through `dreame_vacuum` services: no-go zones, no-mop zones and virtual walls via `vacuum_set_restricted_zone`; carpets via `vacuum_set_carpet_area`; furniture via `vacuum_set_furniture`; room names via `vacuum_rename_segment`; room order via `vacuum_set_cleaning_sequence`; map names via `vacuum_rename_map`; map deletion via `vacuum_delete_map`.
- Map edits are queued, applied optimistically while the HA service call is in flight, and reconciled from the next Home Assistant map snapshot. Failed writes surface an error and reload the HA map instead of silently keeping local-only changes.

## Local vector map

- When the `dreame_vacuum` integration exposes `/api/camera_map_data_proxy/<map camera>`, Dreamine fetches that raw map payload (grid runs, walls, rooms, robot/charger pose) and draws the floor plan itself in Compose. The camera PNG is only fetched as a fallback for integrations without raw map data.
- The vector map uses a calm muted room palette, faint carpet washes, room-coloured labels with a white outline, selection accents and a bespoke robot marker, so it follows the theme and stays crisp while zooming. Room hit testing uses the real floor cells instead of bounding boxes when geometry is present.
- Raw map geometry contains personal floor-plan data; it is only fetched from the user's local Home Assistant and never logged or committed.

## Read-only / unavailable entities

- Home Assistant can expose some entities as `unavailable` (on the test X50, `select.*_cleaning_mode`, suction, humidity and route selectors are unavailable even though their attributes are readable). Dreamine shows cleaning type as read-only with a clear subtitle when its select entity is unavailable and refuses to send a no-op command.
- Commands to unavailable entities return a visible failure message instead of optimistically appearing to succeed and then reverting on the next poll.

## Known differences in live mode

- Zone/Spot clean still needs the future local-broker coordinate flow.
- Map backups and restore remain local snapshots; edits made after a restore are written back to Home Assistant like any other map edit.
- Schedule add/edit/delete is local until a local broker is connected.
- Wi-Fi scanning/signal map and Matter pairing are not exposed by Home Assistant REST; the app shows an explicit unavailable state instead of demo values.
- OTA checking is informational only; installing updates is not triggered.
- `Stop cycle` on the dock screen is a local/optimistic control in Home Assistant mode where no stop service exists.
- The integration must expose compatible entity IDs and attributes; unavailable entities are gracefully skipped.

## Future local broker

The `DreamineBackend` interface is intended to accept a future MOVA Local HTTPS/MQTT implementation for full local control: token/device APIs, MQTT status pushes, map upload/download codecs and local OTA install with battery/dock guards.
