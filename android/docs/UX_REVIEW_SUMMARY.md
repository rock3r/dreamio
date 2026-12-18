# UX review summary

Dreamine underwent an evidence-based UX sweep using an isolated synthetic-research workflow and independent model reviews:

- **Persona study:** six contrasting user archetypes (local-first power user, busy parent, meticulous pet owner, design-systems lead, low-vision/screen-reader specialist, smart-home installer) reviewed 28 captures across phone/wide, light/dark, demo and live modes, followed by one peer cross-critique round.
- **Independent design review:** a principal-designer critique inspected source and captures to identify shared-kit root causes, interaction-model changes and per-surface craft scores.
- **Research synthesis & prioritization:** a separate reviewer verified every persona claim against the captures, rejected fixture misreads, merged duplicate findings and ranked opportunities.

## Outcomes implemented

- Map readability: live raster maps no longer draw duplicate vector rooms/carpets/furniture; room labels render last with opaque pill backdrops and paired container/content colors; live robot marker is a slim halo; demo furniture appears only while editing; edit tools sit directly under the canvas with compact wrapping labels; live tools are collapsed behind an optional Local markups toggle.
- Home-first hierarchy: repeated status banners were replaced by a tappable connection pill; the map preview sits above the fold on phones; the hero reports station activity accurately and hides redundant dock actions while docked; live mode shows the real backend host and filters unsupported Zone/Spot options.
- Clean flow: a persistent Start/Pause bar sits above the navigation bar; CleanGenius appears before the controls it affects and manual chips hide while automatic mode is on; household controls moved to **Device → Robot preferences**; destructive actions use error styling and confirmation.
- Live-mode honesty: demo Wi-Fi/Matter fixtures are not shown as live; unsupported features show explicit unavailable states; auto-connect no longer overlays a snackbar.
- Safety and adaptive polish: map layer removal confirms, schedule deletion moved into the edit dialog, wide Device opens Dock & station by default and hides the redundant back arrow, Wi-Fi metrics are deduplicated, History shows totals, Consumables share a consistent low-stock threshold, and progress controls expose descriptions.

## Still open

See [ROADMAP.md](ROADMAP.md). Real-device runtime states (active clean, fault recovery, offline/auth retry, low supplies), full TalkBack traversal, 2.0× font validation and the MOVA Local backend remain next.
