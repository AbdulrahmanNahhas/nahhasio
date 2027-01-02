# Nahhas workspace and Watch migration

Compose remains the installed Watch client and the regression reference. The Rune preview on
Linux supports one saved server, private CA enrollment, temporary sessions, basic Home/Browse/Search,
work/season/episode details, and Settings for appearance, connection checks, password changes
and sign-out. It also has favorites, watched state, basic Browse filters, explicit progress saving,
and an integrated native player.
The current screens are a functional preview. Release requires verified parity with the
supported Compose workflows and a desktop review of the Rune experience.

## Ownership

| Location                                                                               | Role                                                                                                                                                                   |
| -------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `apps/watch/client`                                                                    | Watch workflows and Rune presentation. Start with separate pure/networking modules inside the app; extract typed Rust operations when a second entry point needs them. |
| `apps/watch/compose`                                                                   | Existing Gradle client, player and Android preview; keep its build and package identity available.                                                                     |
| `apps/watch/server`                                                                    | Existing Rust API, auth and media worker. Keep package and binary names, server/account/catalog IDs, API version and the Drizzle history.                              |
| `crates/ui`                                                                            | Nahhas tokens, typography, shared components and one ecosystem gallery; depends on Rune and rune-kit.                                                                  |
| `crates/catalog-core`, `crates/media-transfer`, `crates/torrent-sources`, `crates/cli` | Reuse current catalog, transfer and operator libraries. Split reusable service contracts from their implementations only when Watch, Books or MCP prove a shared need. |
| `apps/watch/api`, `crates/catalog-core/migrations`                                           | Canonical wire schemas and the single Watch migration history. Extend generation to Rust client types as the wire surface grows.                                       |

Give Books its own client/server and domain when it starts. Storage, sync, search and auth
crates should earn their boundaries through real consumers, not be empty packages. Apps should
not depend on each other's schemas or UI. CLI and MCP are adapters to application operations.
Device-specific trust, secure storage and media presentation stay in platform adapters.

## Screen-by-screen delivery

First review sign-in, server enrollment and switching, the right-side Arabic navigation and
its compact menu, and Settings. Watch uses Rune Kit's `Sidebar`, `SplitView`, `Toolbar`, `Page`,
and form controls with `rune-theme-opencode`. Settings includes administrator-only status views
for server health, maintenance, accounts, restrictions, devices, providers and torrent add-ons.
The signed-in shell shows navigation controls only when needed and uses Rune Kit's bottom
`Sheet` for its compact menu. Page headings and Settings own the page title and appearance.
On desktop, hovering the right edge reveals the full-height sidebar over the page. `Ctrl+B`
docks or hides it. The compact menu has its own button. The sidebar groups viewing,
discovery and personal routes, with administration above Settings for administrators.
`Ctrl+=`, `Ctrl+-`, and `Ctrl+0` zoom and reset the UI; Rune also
handles touchpad magnification.
Saved-library selection, remembered accounts, and administrative editing and maintenance actions
still need Compose parity. Browse, Search, work/episode details and playback stay reachable.

The first content slice adds reusable Watch cards for works, people, studios and episodes.
Right-click, hold or use the keyboard context menu to preview a card; ordinary activation
opens the work, filters to an entity's works, or opens the episode page. Compare the cards
with the Kotlin client against the same local catalog before refining individual screens.

Home starts with a manual Continue Watching carousel. It shows the selected episode or film,
its artwork and viewing progress, with arrows and a work picker to switch without opening a page.
The next shelves show recently released movies and latest episodes. Family activity and upcoming
dates sit side by side when space allows, followed by library picks and recently added works.
Each shelf chooses its own card presentation. Episode thumbnails show duration when known and
place actions beside the title. Work artwork gets a viewing-status outline on hover. Movie,
recently added, and upcoming requests start alongside the main feed.
Artwork previews fly above shelf clips. The desktop preview presents artwork,
title and actions with arrow-key focus; compact windows use a bottom sheet.

Browse uses live in-place search, server-side library presets, sorting, grouping, and
work/release views. Compact desktop dialogs and mobile sheets cover searchable catalog facets,
selected filters, years, ratings and live result counts, plus poster, banner, logo and table
presentations. Browse also links to planets, studios, creators, and winners.

Work uses an edge-to-edge banner with a logo or title, play actions and viewing progress.
The desktop overview pairs the synopsis and releases with the parental guide; the episode grid
adapts to the available width. Credits and related works use the shared shelves. Work information,
rating breakdown, and parental guide use desktop dialogs and mobile sheets. Family discussion
expands inline on the Work page.
The episode page keeps source and watched-state
controls with previous/next episode navigation and a return to the selected release.
Review compact and wide Arabic RTL with keyboard and pointer. Use the disposable viewer
for writes and the local catalog for visual review.

`crates/ui` owns theme tokens and reusable primitives such as buttons, fields, tabs, menus,
dialogs, focus states and feedback. Build on rune-kit and add gallery examples as the two screens
need them. Watch owns the navigation shell, work and episode cards, shelves, artwork treatments,
playback overlays and associated effects. Keep complete application screens out of the gallery.

After the reference screens pass review, ship one working journey at a time: Browse/Search and
My Library; the rest of the viewing and discovery routes; then remaining settings, downloads and
catalog administration. Track each Compose screen against the parity gates below. Live torrent
playback has worked on the user's desktop and the controlled fixture; release still requires
track, subtitle, progress and playback session checks. Keep the installed Compose client available
until parity and rollback are accepted.

## Parity gates

1. **Connection and account.** Verify anonymous discovery, pinned server identity, home CA
   enrollment, sign-in, account/device selection, renewal and authorization against both supported
   server generations. Keep credentials and user data outside the gallery.
2. **Viewer.** Verify complete Home, Browse and Search, filters, details, directories, Planets, awards,
   releases, activity, favorites, progress, reviews and discussion. Share disposable fixtures
   with Compose. Verify incremental pages, virtualized collections and back/focus restoration.
3. **Media and offline.** Keep the existing native media engine. Qualify its Rune surface early:
   linked file and torrent ranges, device files, subtitles, dub/alternate tracks, seek, settings,
   fullscreen, downloads and recovery. Verify saved works, offline permissions and progress across
   a restart. A headless frame does not verify GPU playback or native accessibility.
4. **Administration.** Cover reviewed Add/Configure Work, releases, metadata and art edits,
   references, artwork providers, downloads/imports, account/access controls, server settings and
   audit/conflict behavior. Keep server-side review/save and authorization in one implementation.
5. **Release.** Compare every supported Compose workflow. Check Arabic RTL, mixed-direction text,
   text scaling, keyboard, assistive technology, dark/light, compact/wide, startup,
   memory and real playback. Verify side-by-side installation, upgrade and rollback on existing
   user data; keep the Compose artifacts until parity and rollback are accepted.

The [Compose desktop checklist](desktop-follow-up.md#review-checklist) is the existing acceptance
baseline. Phone and TV still have [separate gates](android.md).

## Rune development

The workspace pins `rune`, `rune-kit`, and `rune-theme-opencode` to
[`92441e307d74ddaff757e115fd5c47d59cd5cce2`](https://github.com/anomalyco/rune/commit/92441e307d74ddaff757e115fd5c47d59cd5cce2).
`setup` installs the official CLI into the project's ignored `target/nahhas-rune` directory
and links `.agents/skills/rune` to the Cargo checkout of the exact pinned revision. Load the
`rune` skill in OpenCode and resolve relative links from `realpath .agents/skills/rune`; the
[upstream skill](https://github.com/anomalyco/rune/blob/92441e307d74ddaff757e115fd5c47d59cd5cce2/skills/rune/SKILL.md)
is used directly. Verify new APIs against pinned source and runnable examples. Run setup again
after a Rune pin update. The gallery uses upstream Rune Kit controls and the OpenCode theme with
Nahhas's Arabic typography.

```sh
nahhas-watch setup
nahhas-watch
nahhas-watch gallery
nahhas-watch dev
nahhas-watch inspect a11y-audit --contrast
nahhas-watch watch --scene arabic-dark --size 360x520 --tree /tmp/opencode/watch-rtl.json --snap /tmp/opencode/watch-rtl.png --settle
nahhas-watch watch --script apps/watch/client/tests/ui/reject-insecure-origin.json --tree /tmp/opencode/watch-input.json --settle
```

`dev` uses `rune dev --mode restart` and a separate development client profile in
`target/nahhas-rune/dev`. The Inspector listens on one private Unix socket per checkout under
`$XDG_RUNTIME_DIR`; `watch-inspector` in `opencode.json` starts the official local stdio adapter
without running Cargo or loading the development `.env`. Run `opencode mcp list`, then call
`rune_windows`, `rune_tree`, or `rune_a11y_audit` under `watch-inspector` to verify it reaches the
running window. Use a disposable catalog with the Inspector. The ordinary application and
gallery commands do not enable inspection.

The Rune crates use Rust 1.99.1; the existing production server/CLI toolchain remains a separate
compatibility gate. Slow I/O uses a worker and wakes Rune on completion. Start with semantic
trees, scripted input and screenshots; test native desktop integration separately. Keep captures
outside Git.

Renovate can propose one grouped update of all Rune declarations after the private dashboard
approves it. Before merging, regenerate `Cargo.lock` with `cargo check -p nahhas-watch`, run
`rune check --pins-only --a11y` using `rune-cli` built from the candidate revision, and verify
the Rune, backend and Compose CI jobs. Review the toolkit changelog and repeat headless and
native smoke tests after each bump. Use upstream `rune pins sync` when the upstream patch
requirements change.

## Shadow feasibility checkpoint

- Native Wayland and XWayland opened Watch; the gallery also opened natively. Devenv resolves
  Vulkan, Wayland, XCB and xkbcommon. OpenCode loaded the upstream skill and invoked the local
  Inspector against Watch. Structural/contrast audits reported no issues for the tested initial
  Watch and gallery screens. This is separate from assistive-technology testing.
- The [disposable viewer fixture](../development/testing.md#rune-watch-gates) passed trusted
  HTTPS, rejection of an unknown root and a wrong hostname, enrollment and server UUID checking,
  sign-in, Home, Browse, Arabic Search, work/season/episode navigation, account and sign-out.
- On the same generated 480×270 H.264 clip, a separate native Rune probe rendered changing
  frames from libmpv for a local file, an authorized linked HTTPS file and an authorized HTTPS
  lease backed by the loopback torrent seeder. It sought to 8 seconds, switched to audio track 2,
  and displayed the Arabic subtitle. Audio output was muted in the probe. libmpv seek-to-frame
  took 32–36 ms; those times exclude compositor presentation and are not full player benchmarks.
  The three continuous cases used software decoding and CPU uploads to Rune.
- A separate hardware probe imported a libmpv-rendered frame into Rune through an explicitly
  linear GBM DMA-BUF on the AMD render node (`Direct` import), using `vulkan-copy` hardware decode.
  A normal EGL texture export advertised an implicit modifier, which Rune correctly rejected.
  The successful import is evidence for GPU presentation; it does not qualify continuous
  hardware playback or zero-copy decoding. The Compose native playback smoke drew motion before,
  during and after fullscreen with the same clip.

For a rough launch baseline, three fresh-profile XWayland runs per build on Shadow measured
median time from process launch to a mapped window: 164 ms for Rune's debug preview and 2.17 s
for the Compose development distribution. After three seconds, median RSS was 328 MiB / 325 MiB
and PSS was 269 MiB / 286 MiB (Rune / Compose). These are initial-window figures with unequal
feature sets and do not measure first usable frame, responsiveness during real work, or release
performance.

Rune Watch now integrates libmpv with a bounded DMA-BUF pool and a CPU-upload fallback. A native
Weston device-file run on Shadow observed the first unique GPU completion at 537 ms, 86 unique
completions by 3.392 s and a maximum gap of 43 ms before pause. These measure GPU completion,
not display presentation. That run stopped at the paused-subtitle pixel assertion, before the
linked-file and torrent cases. Local JSON reports, including failures, are saved under
`target/nahhas-rune/benchmarks/`. Compare first presented frame, input latency, sustained pacing,
CPU/RSS, subtitles, audible track changes, recovery and fullscreen with Compose before accepting
media parity.

The focused torrent smoke passed through the live Rune window on Shadow: the loopback provider
returned a source, playback opened an HTTPS lease, the video pixels changed, and closing returned
to the episode. The first unique GPU completion was 2.079 s after starting the playback worker,
including lease preparation. The native pointer attempt timed out before a source appeared; the
passing run selected it through Rune's accessibility action. Real provider, peer and pointer
behavior remain separate acceptance checks.

The OpenCode-theme review build repeated the disposable viewer and native torrent smoke on
Shadow. It opened the HTTPS lease, rendered moving pixels via AMD direct DMA-BUF import, and
closed cleanly. First unique GPU completion was 2.085 s; the report is
`target/nahhas-rune/benchmarks/playback-1798632938417096614.json`.

## Unified MCP and follow-up

Create the Nahhas MCP adapter with the [official Rust SDK](https://github.com/modelcontextprotocol/rust-sdk)
over local stdio. Start with scoped Watch reads and structured errors. Reuse the server's
catalog services for validation, review, revisions and audit. When the offline replica exists,
allow MCP and Rune to share durable local proposals. Upload or apply only an explicitly reviewed
proposal, rechecking actor, scope, server identity and revision; retain conflicts for review.
Do not expose database credentials, arbitrary SQL or host maintenance through it. See the
[catalog operator plan](../operations/catalog-operator.md#proposed-scoped-mcp-for-ai).

The private tracker records Add Work/review queues and catalog protection, the authorized
offline catalog/artwork replica, offline MCP proposals, and playback without a home server via
a local Rust service. These follow-ups extend Watch rather than gating the parity of workflows it
already has.
