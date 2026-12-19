# DESIGN.md — Dreamine

Material 3 Expressive local-first control surface for supported Dreame robot vacuums and docks.

## Colour
- Dynamic colour on Android 12+; fallback brand palette: teal primary (`#006A66`), mint container (`#9CF2ED`), coral tertiary (`#B3543A`).
- Semantic colours: primary for action/selection, tertiary for carpets/fair signal, error for no-go/weak signal/low consumables. Colour is always paired with text/icon.

## Typography
- Material 3 Expressive type scale with bold display/headline for status; body/label styles for dense metadata. All numerals that change are rendered with tabular-friendly system fonts.

## Shape & spacing
- Large rounded cards (18–34 dp) from `DreamineShapes`. 16 dp compact page gutter, 28 dp expanded gutter, 12–16 dp stack spacing.

## Components
- `DreamineCard`, `SectionHeader`, `StatusPill`, `OptionChips`, `ToggleRow`, `ValueSliderRow`, `ProgressRing`, `LinearValueBar`, `ActionTile`, `InfoBanner`.
- Interactive map uses a paper/grid surface, tinted room polygons, primary stroke for selected rooms, dashed path, dock and robot markers with heading.

## Layout
- NavigationSuiteScaffold: bottom bar below 600 dp, rail/other suite types on wider windows.
- Device list-detail via Navigation 3 ListDetailSceneStrategy; Home/Clean/Map use responsive two-pane or single-column layouts.
