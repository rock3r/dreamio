# Live Home Assistant backend

Dreamine can optionally connect to a local Home Assistant REST API (behind the [`dreame_vacuum`](https://github.com/tasshack/dreame-vacuum) custom integration) to control and evaluate a real robot before switching it to a local broker. The default and private mode is Demo.

Target robot profiles:
- **Dreame L20 Ultra** (`dreame.vacuum.r2394a`) — measured HA entity profile (`dreame_vacuum` v2.0.3)
- **Dreame X50 Ultra Complete** (`dreame.vacuum.r2538z`) — original target; live profile covered by a synthetic fixture

## Setup

1. In Home Assistant, create a long-lived access token (**Profile → Security**).
2. Open Dreamine → **Device → Device info & connection**.
3. Enter your own values:
   - **Home Assistant URL** — e.g. `http://homeassistant.local:8123`
   - **Long-lived access token**
   - **Vacuum entity** — e.g. `vacuum.robot_vacuum`
   - **Map camera entity** — e.g. `camera.robot_map`
4. Tap **Connect & test**. Dreamine validates `/api/`, `GET /api/states/<vacuum_entity>`, and `GET /api/states/<camera_entity>` before entering live mode so mistyped entity IDs fail immediately with a clear error instead of silently connecting. Configuration is saved in private SharedPreferences and polled every 2 seconds.
5. **Use demo** returns to deterministic local demo state at any time.

LAN cleartext HTTP is permitted (`usesCleartextTraffic`) for local testing; HTTPS URLs also work. Do not share your access token.

## Capability-driven architecture & Home Assistant REST traps

The official vendor app does not bundle per-model capability tables in its client binary; it renders cloud `featureCode`/`property` metadata and per-model web bundles. Home Assistant's `/api/states` REST API does not expose those flags or the device-registry `model_id`, but `dreame_vacuum` creates only the entities supported by the connected robot and populates each `select.*` entity's `attributes.options` list.

Dreamine's live layer (`HaStates`, `RobotProfileParser`, `HaSnapshotParser`, `HaCommandPlanner`) enforces three rules measured against Home Assistant REST:

1. **HTTP 200 silent no-op trap**: calling `POST /api/services/<domain>/<service>` with a non-existent `entity_id` returns **HTTP 200 `[]`** in Home Assistant without changing anything. `HaCommandPlanner` checks entity existence in `HaStates` *before* every network call and fails explicitly (`BackendUnavailableException`) if the robot does not expose that entity.
2. **HTTP 400 invalid option trap**: calling `select.select_option` with an option absent from `attributes.options` returns **HTTP 400**. `HaCommandPlanner` canonicalizes options and validates them against the entity's live `attributes.options` before sending, without silent fallbacks (such as defaulting unknown carpet policies to `remove_mop`).
3. **Existence vs. availability**: entities that exist in `/api/states` with `state: "unavailable"` or `"unknown"` (for example `button.*_reset_filter` at 100% life or `button.*_water_tank_draining` while idle) still count as present capabilities, whereas `select.*` option lists are read only when the entity state is valid (falling back to normalized `vacuum` `*_list` attributes if needed).

## What works live

- Robot state, normalized friendly name, battery (from `sensor.*_battery_level`, falling back to vacuum `attributes.battery` / `attributes.battery_level`), charging status (`sensor.*_charging_status == charging`, treating `charging_completed` as docked and ready; falling back to `binary_sensor.*_charging_state` or raw `charging` state only when the status sensor is absent), activity, progress, current room, station cycle status, localized fault descriptions (when `sensor.*_error != no_error`), firmware version, and real cleaning history from `sensor.*_cleaning_history`.
- Local vector map from `/api/camera_map_data_proxy/<map camera>` (falling back to the map camera PNG cached by `camera.attributes.updated_at` + `entity_picture`, avoiding ~160 KB / ~2 s re-downloads on unchanged polls), saved map name resolution from `vacuum.attributes.maps` (`saved_map_id` / `map_id` / `frame_id`), room bounds, robot/dock position, and MDI icon + English/Italian room and furniture classification.
- Capability-gated commands through Home Assistant services:
  - Whole-home (`vacuum.start`), room-segment (`dreame_vacuum.vacuum_clean_segment`), zone (`dreame_vacuum.vacuum_clean_zone`) and spot (`dreame_vacuum.vacuum_clean_spot`) cleaning, pause, resume, dock, and locate. Zone/Spot reuse the live map geometry and support 1–3 passes.
  - Cleaning mode, suction, mop humidity, CleanGenius, carpet boost, obstacle avoidance, floor-direction/edge cleaning, and supported cleaning routes.
  - DND switch and quiet-hour times (`time.*_dnd_start` / `time.*_dnd_end` via `time.set_value` when both time entities are exposed; read-only otherwise), child lock, voice assistant, prompt volume, auto-resume, and model-supported carpet policies (including `vacuum_and_mop`).
  - Dock switches and parameters exposed by the model: auto-empty mode, drying time, mop wash level (`select.*_mop_wash_level`), self-clean area (`number.*_self_clean_area`), or X50-class hot-water temperature, washing mode, silent drying, and detergent mixing when present.
  - Consumable wear percentages and resets for all reported parts (`main_brush`, `side_brush`, `filter`, `sensor_dirty`, `mop_pad`, `silver_ion`, `detergent`, plus `wheel_dirty` and `scale_inhibitor` where exposed) and station actions (`self_clean`, `start_auto_empty`, `manual_drying`, `base_station_cleaning`, `empty_water_tank` / `water_tank_draining`).
- Map editing writes back through `dreame_vacuum` services: no-go zones, no-mop zones and virtual walls via `vacuum_set_restricted_zone`; carpets via `vacuum_set_carpet_area` (preserving ids/types); furniture via `vacuum_set_furniture`; room names via `vacuum_rename_segment`; room order via `vacuum_set_cleaning_sequence`; map names via `vacuum_rename_map`; map deletion via `vacuum_delete_map`; backups via `vacuum_backup_map`.
- Map edits are queued, applied optimistically while the HA service call is in flight, and reconciled from the next Home Assistant map snapshot. Failed writes surface an error and reload the HA map instead of silently keeping local-only changes.

## Local vector map

- When the `dreame_vacuum` integration exposes `/api/camera_map_data_proxy/<map camera>`, Dreamine fetches that raw map payload (grid runs, walls, rooms, robot/charger pose) and draws the floor plan itself in Compose. The camera PNG is only fetched as a fallback for integrations without raw map data.
- The vector map uses a calm muted room palette, faint carpet washes, room-coloured labels with a white outline, selection accents and a bespoke robot marker, so it follows the theme and stays crisp while zooming. Room hit testing uses the real floor cells instead of bounding boxes when geometry is present.
- Raw map geometry contains personal floor-plan data; it is only fetched from the user's local Home Assistant and never logged or committed.

## Read-only / unavailable entities

- Home Assistant can expose some entities as `unavailable` (on the test X50, `select.*_cleaning_mode`, suction, humidity and route selectors are unavailable even though their attributes are readable). Dreamine shows cleaning type as read-only with a clear subtitle when its select entity is unavailable and refuses to send a no-op command.
- Commands to unavailable entities return a visible failure message instead of optimistically appearing to succeed and then reverting on the next poll.

## Robot capability differences (L20 Ultra `dreame.vacuum.r2394a` example)

| Area | X50-style assumption | L20 Ultra (`dreame_vacuum` v2.0.3) reality | Dreamine live behavior |
|---|---|---|---|
| Hot water / station wash | `select.*_water_temperature`, `select.*_washing_mode` | Absent; exposes `select.*_mop_wash_level` (`deep`, `daily`, `water_saving`) | Hides hot-water toggle/temperature and station mode; shows **Mop wash level** chips |
| Wash frequency | `select.*_self_clean_frequency` | Absent; exposes `number.*_self_clean_area` (`10..35 m²`) | Hides frequency chips; shows **Self-clean area** stepper (`10..35 m²`) |
| Silent dry & detergent mix | `switch.*_silent_drying`, `switch.*_mop_washing_with_detergent` | Absent | Toggles hidden and rejected by planner |
| Tank & bag presence sensors | `sensor.*_{clean_water_tank,dirty_water_tank,dust_bag,detergent}_status` | Absent | Gates each supply row independently; unexposed sensors show **Not reported by integration** (never fabricated `Installed`) |
| Water tank drain action | `button.*_empty_water_tank` | Absent; exposes `button.*_water_tank_draining` | Maps `Empty water` to `button.*_water_tank_draining` |
| Consumables & resets | 6 parts including `wheel_dirty` and `scale_inhibitor` | Exposes 7 parts: `main_brush`, `side_brush`, `filter`, `sensor_dirty`, `mop_pad`, `silver_ion`, `detergent` (+ matching `button.*_reset_*`) | Displays only the 7 reported consumables and wires `MopPad`, `SilverIon`, and `Detergent` resets |
| Route order | `quick`, `standard`, `intensive` | `select.*_cleaning_route` options: `quick`, `standard` | Shows **Room by room** and **Efficient** only; hides/rejects **Edges first** |
| Carpet policy | `avoidance`, `adaptation`, `remove_mop`, `ignore`, `cross` | `select.*_carpet_cleaning` options: `avoidance`, `adaptation`, `remove_mop`, `vacuum_and_mop`, `ignore` | Dynamically renders **Vacuum and mop** and hides unsupported **Cross** |
| Cleaning history | `camera.attributes.cleaning_history_picture` | `sensor.*_cleaning_history` attributes keyed by run date | Parses timestamp-sorted runs (up to 12) with real duration, area (`m²`), mode, and interrupt reason |

## Known limitations in live mode

- **Model identity via REST**: Home Assistant `/api/states` omits WebSocket device-registry fields (`model_id`, serial, `sw_version`). `DeviceInfo.model` displays `"Not exposed by Home Assistant REST"` and firmware shows `sensor.*_firmware_version`.
- **Clean passes & water flow**: **Clean passes** is disabled with an explicit hint while **Whole home** is selected in Home Assistant mode (`vacuum.start` does not take `repeats`); in **Rooms** scope it updates local run setup without sending empty segment calls and applies as `repeats` on the next room clean. **Water flow** is disabled in Home Assistant mode with an explicit note because moisture is controlled via **Mop humidity**.
- **Schedules & extras**: cleaning schedules are displayed read-only in live mode because the integration exposes no schedule write service over REST; schedule editing, Wi-Fi discovery/connect and Matter pairing remain demo/local-broker features. Stop station cycle is also unavailable live because no stop service exists.
- **Multi-map / recovery restore**: the bridge shows the active map from the configured map camera; switching saved maps or restoring a Home Assistant recovery image is not wired yet. Local app snapshots restore and sync their differences back through the map-edit services.
- **Localization**: `camera.*` attributes report localized furniture labels (e.g. Italian `"Divano"`, `"Comodino"`) and user-named rooms. Dreamine matches MDI room icons and English/Italian keywords, falling back to generic `Room` / `Table` kinds for other Home Assistant languages.
- **Polling payload**: `/api/states` transfers the full Home Assistant state list (~1 MB every 2 s on ~2,100 entities). No extra per-poll fetches are performed when the map `updated_at` stamp is unchanged; WebSocket state subscriptions are planned.
- **Wi-Fi, Matter & OTA**: Wi-Fi scanning/heatmap and Matter pairing are not exposed over Home Assistant REST; OTA checking needs the local sidecar; live mode only shows the installed firmware version reported by Home Assistant.
- **Map backups & restore**: backups made from the app also request a Home Assistant map backup (`vacuum_backup_map`), while the in-app restore list remains local snapshots; restoring a snapshot writes its differences back to Home Assistant through the map-edit services.
- **Unavailable entities**: commands to entities reported `unavailable` fail with a visible message before any service call; instances without raw map geometry fall back to the camera bitmap, where map-edit and Zone/Spot writeback are unavailable.

## Future local broker

The `DreamineBackend` interface is intended to accept a future MOVA Local HTTPS/MQTT implementation for full local control: token/device APIs, MQTT status pushes, map upload/download codecs and local OTA install with battery/dock guards.
