# Shared Compose UI

Shared controls live in
[`apps/client/src/commonMain/kotlin/io/nahhasio/client/ui`](../../apps/client/src/commonMain/kotlin/io/nahhasio/client/ui).
Media and navigation surfaces use those controls from the parent package.
Search for the name and a caller before making a new control.

| Need                             | Use                                                                            | Example                                   |
| -------------------------------- | ------------------------------------------------------------------------------ | ----------------------------------------- |
| Theme, Arabic direction and type | `NahhasioTheme`, `Design.current`, `ViewerSurfaceTokens`                       | `ViewerScreen`                            |
| Picker or anchored menu          | `ViewerChoice`, `DesignDropdown`, `DesignAnchored`                             | `BrowseDisplaySettings`, `WorkActionMenu` |
| Bordered dialog                  | `ViewerPanelDialog` or `ViewerDialogFrame`; `ViewerConfirmation` for decisions | `ContextDialog`, `WorkInfoDialog`         |
| Button with an accessible label  | `DesignAction`, `WorkButton`, `WorkIconButton`                                 | `SearchPage`, `BrowseFiltersDialog`       |
| Result cards and card actions    | `CatalogCard`, `EpisodeCard`, `EntityCard`, `PlanetCard` with `CardOverlay`    | `BrowseScreen`, `DiscoveryPages`          |
| Layout, rail and dock            | `ViewerLayout`, `ViewerNavigation`, `FloatingViewerBar`                        | `ViewerScreen`                            |
| Playback controls                | `PlayerChrome`, `PlayerControls`, `PlayerEpisodes`                             | Linux desktop playback                    |

Use theme colors and existing token dimensions. Keep feature-specific layout in the feature.
Use logical start/end for Arabic UI; keep the playback timeline chronological. Preserve semantic
names, selected/disabled state and focus return. Menu shells have one owner; the Kotlin source
check catches new raw `DropdownMenu` shells in shared code.

Review with [Hot Reload](../development/compose-hot-reload.md) on the real local catalog.
Good examples for a focused review are Browse display choices, Work actions, and the contextual
editor's read-only controls. Check pointer, keyboard, Escape and wide/narrow widths.
