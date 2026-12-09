# Shared Compose UI

The component owners below are in
[`apps/client/src/commonMain/kotlin/io/nahhasio/client`](../../apps/client/src/commonMain/kotlin/io/nahhasio/client).
Search for the name and a caller before making a new control.

| Need                             | Use                                                                         | Example                                   |
| -------------------------------- | --------------------------------------------------------------------------- | ----------------------------------------- |
| Theme, Arabic direction and type | `NahhasioTheme`; `ViewerSurfaceTokens` for shared dimensions                | `ViewerScreen`                            |
| Compact control or picker        | `BrowseToolbarButton`, `ViewerChoice`, `ViewerMenu` in `ViewerControls.kt`  | `BrowseDisplaySettings`, `WorkActionMenu` |
| Bordered dialog                  | `ViewerPanelDialog`; use `ViewerConfirmation` for confirm/cancel            | `ContextDialog`, `WorkWatchConfirmation`  |
| Button with an accessible label  | `WorkButton` / `WorkIconButton` in `WorkControls.kt`                        | `BrowseFiltersDialog`                     |
| Result cards and card actions    | `CatalogCard`, `EpisodeCard`, `EntityCard`, `PlanetCard` with `CardOverlay` | `BrowseScreen`, `DiscoveryPages`          |
| Layout, rail and dock            | `ViewerLayout`, `ViewerNavigation`, `FloatingViewerBar`                     | `ViewerScreen`                            |
| Playback controls                | `PlayerChrome`, `PlayerControls`, `PlayerEpisodes`                          | Linux desktop playback                    |

Use theme colors and existing token dimensions. Keep feature-specific layout in the feature.
Use logical start/end for Arabic UI; keep the playback timeline chronological. Preserve semantic
names, selected/disabled state and focus return. Menu shells have one owner; the Kotlin source
check catches new raw `DropdownMenu` shells in shared code.

Review with [Hot Reload](../development/compose-hot-reload.md) on the real local catalog.
Good examples for a focused review are Browse display choices, Work actions, and the contextual
editor's read-only controls. Check pointer, keyboard, Escape and wide/narrow widths.
