# Desktop design and composition

[Documentation index](../README.md) · [Client behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md) · [Agent playbook](../development/getting-started.md#agent-workflow)

[Compose components](compose-ui.md) own the current UI. Use the published GTK client only as a
reference for reviewed behavior and visual identity.

## Compose design rules

Preserve Arabic RTL, adaptive layouts, and the reviewed Compose surfaces for the viewer and
contextual Artwork Studio.

- **Adapt the composition, not just the width.** On wide windows use available space to surface
  useful content together; on narrow windows reflow in task order instead of stretching or shrinking
  the desktop layout. Bound text and image widths where useful. Avoid horizontal overflow, nested
  vertical scroll regions, tall empty wrappers, repeated labels and repeated card actions.
- **Reuse shared controls.** Use semantic colors, typography, spacing, shapes, icons and motion.
  Use the neutral Nahhasio action styles; do not use purple as the default primary or selected
  treatment. Keep emphasis, selection, focus, disabled, busy and destructive states distinct.
  Give icon-only actions accessible names, and preserve keyboard focus and usable touch targets.
- **Choose the right surface.** Prefer inline controls for simple actions, a compact action bar
  for pending work, and a Nahhasio-styled panel or dialog when the task needs a separate surface.
  For confirmations, show what will change and keep the affected context visible; do not use
  an unstyled Material alert as the default. Keep native OS pickers native.
- **Check editor inputs in every mode.** Use the shared Nahhasio field styles for typed inputs,
  dates and selectors, including an Arabic label and a neutral focus state. A selector should be
  one clipped control with a pointer cursor, rather than a clickable layer over a text field.
  Keep footer actions compact and the same height; group them at the RTL end (left), or center
  the pair on a full-screen review.
- **Reuse accepted patterns.** Use the Episode page for how to group image-first content and
  secondary actions. Use Artwork Studio for source pickers, visible draft consequences,
  side-by-side review and compact confirmation. In bulk actions, show what will actually
  change before applying; keep focus visible for keyboard users without a persistent ring on
  pointer interactions.
- **Audit before consolidating.** Inventory the pages, sections, shared components and interactions
  in scope. Mark them accepted, changed and needing recheck, or unfinished. Compare representative
  callers before changing a shared primitive; do not redesign accepted flows as a side effect.
  Check wide and narrow Arabic RTL, keyboard and Escape/Back, focus return, long text, missing
  artwork, and loading, empty and error states. Use Shadow's real local catalog for visual review.
  Report actual visual evidence separately from compile, automated tests and installed acceptance.

## Design the journey before styling

Identify the primary task and order sections by what the viewer needs next. Review the whole
page at wide and phone widths. Preserve established patterns and solve concrete problems such as
duplicate actions, long blank gaps, or information available only after a long scroll.
Use Arabic RTL reading order, Western digits, and bidirectional isolation for dates and mixed
script. Check long Arabic and Latin titles, missing artwork, and missing optional metadata.

### Home and discovery

Keep the featured artwork and main action dominant. Use the shared shelf for keyboard navigation,
edge fades, and horizontal scrolling. Use portrait posters for titles, landscape episode stills,
square studio marks, and people portraits. Keep linked section headings useful as entrances to a
directory or filtered Browse view. Show shelves when they have content and retain visible focus
without clipping cards and actions at the edges.

### Work and episodes

Keep the hero action row, watch status, and details in predictable places. A work in progress
shows its next target and progress. A completed work collapses to the small watched control beside
Details and Score. Ratings, age, and release details should appear where they inform a decision.
Group metadata, avoid repeating it across adjacent cards, and use artwork with translucent
surfaces. Reserve blur for controls over sharp hero artwork.

Use the single-film overview for story and useful facts. Collections and series need a release
selector and installment context. Keep playback first, surface watched state in the episode
thumbnail, and keep secondary actions in episode details. On phones, put the release controls
between the release card and episode list. Keep the expanded episode view focused on filtering
and playback. The [Work page behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#work-page-details) records the released GTK baseline.

## Current work-editor language

Use contained readable widths, the compact work header, draft-driven title/badges/score, sticky
icon tabs, responsive primary/secondary cards and the sticky review/discard/JSON action bar.
Privacy is an explained editorial switch. Dense catalog tables/poster browsing remain appropriate.
Use clear loading/error/empty states and retain drafts on failures. Apply this composition to
new approved admin pages without forcing every view into an identical card grid.

## Composition and boundaries

Browse, Episodes, Music and Trailers, Studios, People, and Planets share the catalog page layout.
Use the same page gutters, title and count, search placement, and spacing before filters and
results. Search sits opposite the heading in wide RTL layouts and directly below it in narrow
windows. Keep filters and secondary actions on the next row. Let longer lists of filter choices
wrap or use dropdowns. Keep page-specific result layouts independent of the shared header.

Use the shared Compose controls and tokens for interaction states, labels, focus, and reduced
motion. Feature code owns state and actions; the Rust API owns access and credentials. Use the
[verification guide](../development/testing.md) for visual and automated checks.

## Design references

- [Nuvio](https://nuvio.tv/) is the reference for player interactions. Its profile chooser also
  gives a useful ordering: wordmark, remembered accounts and add-account action, then library
  status and recovery. Keep the primary action visible when no profiles are remembered or when
  the library is unavailable.
- [Muvy](https://muvyapp.com/ar) is a reference for Arabic-first browsing and tracking.
- [Movie Paradise](https://movieparadise.app/) is a reference for catalog presentation and discovery.

See the [tooling research](../project/media-tooling-research.md#nuvio-and-stremio-ideas-to-adapt)
for source badges, setup and shelves. The future admin dashboard's UI SDK decision lives in the
[release roadmap](../project/roadmap.md).
