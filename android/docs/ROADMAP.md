# Roadmap

## Completed

- Material 3 Expressive Android app with adaptive navigation (bottom bar / rail), Navigation 3 list-detail and edge-to-edge safe-drawing insets.
- Demo mode with fictional data covering home, map, clean, schedules, robot preferences, dock, consumables, OTA metadata, Wi-Fi, Matter, find robot, history and device info.
- Optional live Home Assistant REST bridge with polling, optimistic commands, connection states and a persisted configuration screen.
- Interactive map with rooms, robot/dock, path, no-go/no-mop, carpets, walls, furniture, zone/spot, undo, backups, map management and accessible placement actions.
- Full cleaning setup, sticky run bar, schedules CRUD (local), household preferences, dock controls, consumables and history.
- UX sweep and polish wave: clearer status truth, live/demo separation, readable maps and labels, safety confirmations, adaptive wide layouts and accessibility semantics.
- Unit test suite covering state invariants, calculations, live snapshot/command handling and reset behavior.

## Next: local broker

- Implement the `DreamineBackend` client for MOVA Local HTTPS/MQTT (token login, device list/info, command RPC, status pushes, map upload/download codec).
- Write back schedules, map edits and Zone/Spot cleans; enable live Wi-Fi and Matter where the local foundation exposes them.
- Add local OTA cache/install trigger with dock and battery preconditions.

## Next: validation & accessibility

- Real-device runs for active cleaning, pause/resume, faults/jams, offline/auth retry, low tank/battery and first-run empty map.
- Full TalkBack and switch-access pass, including a non-spatial room checklist for the live map.
- 2.0× font-scale verification for all new controls; complete `strings.xml` extraction.

## Fast-follow polish

- Schedule time picker and weekday chips.
- Matter QR code and primary Copy CTA.
- Hero battery ring placement refinement.
- Wi-Fi/BSSID labeling and non-color signal cues.
- Exact calibration of live room hitboxes to map camera crops.
