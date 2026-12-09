# Compose client migration

[Delivery plan](0.2x-plan.md) · [Current client architecture](../desktop/architecture.md) ·
[Linux playback stability](viewer-plan.md#linux-playback-stability) · [Android](android.md)

The target is a replacement of the GTK/WebKit and React **viewer** with a shared Kotlin
Multiplatform and Compose Multiplatform application. Contextual artwork editing is the
[Artwork Studio exception](overview.md#product-ownership). Comprehensive administration stays
in the existing React implementation until the [admin-only website](catalog-admin-plan.md#admin-website-cutover)
is accepted. Its implementation starts after Compose viewer acceptance. Preserve Nahhasio's Arabic
RTL identity and the existing journeys as each feature moves. React is a functional and visual
reference, not a pixel-copy requirement. Use Nuvio as a reference for platform architecture,
native media and useful interactions. Improve and review the Compose UI as features move.
Build and verify the replacement in
parallel with the numbered Linux client. The Rust/Axum backend, PostgreSQL, Rust torrent engine,
and existing admin UI continue through viewer acceptance.

## Current implementation and verification

Compose has session-local sign-in, Home, Browse with grouped and advanced facet filters, Work
and episode flows, Calendar, Planets, Studios and People. Some destinations are placeholders:
standalone Search is not Browse search, and profile, personal library and downloads are not at
parity. Online playback uses account-scoped, revision-checked progress; offline replay and
device-state migration are separate. The back stack uses typed in-memory routes, not Navigation 3.
Android has an opt-in host without Media3 playback. There is no accepted installed Compose Flatpak
or TV release recorded here. See [viewer verification](../../apps/client/README.md#linux-viewer-preview)
and the [delivery gates](0.2x-plan.md).

The ViewModel coordinates navigation and presents feature state. A signed-in session owns the
authenticated tracking repository; only a verified server UUID and account UUID form a personal
storage key. The server connection picker is not a personal store. Route reads can be cancelled by
navigation, but an online watched write stays with the session and invalidates affected views after
the server replies. Sign-out discards playback state and prevents late results from publishing into
another account. This is not a durable offline queue; define persistence, replay and conflict
handling with the first offline workflow rather than adding an unused database now.

## Contextual desktop editors

The native Studio, People and Planet workspaces combine drafts, review and guarded Rust saves.
Studio and People use compact localized date fields, country and language suggestions, and
Arabic work titles with a logo when available. Reviews show flags on translation and language
changes and poster thumbnails for changed work links or membership. Planet covers derive from the newest released work
or installment banner; its editor offers icon/color controls and bulk work moves with explicit
source, destination and revision checks. The user can filter unassigned works or a specific source
planet. The source picker uses planet icons and colors from the viewer catalog; selected posters
distinguish selection from a staged move. Migrations `0003_contextual_editors` and
`0004_derive_planet_artwork` are explicit;
the latter removes unused artwork references without deleting image files.

Desktop tests and isolated PostgreSQL editor, conflict and source-filter checks passed. The
running application uses Shadow's normal development catalog and server. Visual review, physical
keyboard, Android and installed Flatpak acceptance remain separate.

## Progress checkpoint

The dated notes below record what was known at each milestone, not the current implementation.

**2026-12-07 — Linux player readability and controls.** The normal desktop player uses a
viewport-sized software target up to a 1080p pixel budget instead of scaling a 360p raster.
Compose owns the auto-hiding transport, lock, right-aligned paused context, and grouped
audio/subtitle drawer. The disposable viewer regression passed on the updated playback path.
Real-catalog review, the full-resolution GPU host, and installed acceptance remain separate.
See the [player checkpoint](../desktop/player-production.md#linux-player-controls--2026-12-07).

**2026-12-04 — disposable playback and account isolation.** The Rust transfer suite verified
that a missing decoder range times out before a success response and that the same range succeeds
with a loopback seeder. The Compose viewer runner passed lease and playback checks and verified
that signing in as a different account does not reuse the previous account's resume position.
This does not establish public-peer playback or acceptance of a packaged client or server.

**2026-12-02 — Linux development preview, not a cutover.** The current GTK/React client is still
the complete Linux application. The next public Linux release target is **0.5.0**; the 0.2.x labels
below are internal checkpoints. The evidence here is from development fixtures, not a new
installed or published artifact.

| Area                        | Working or verified in development                                                                                                                                                | Still needed                                                                                                                                                                    |
| --------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Connection and accounts     | Verified library connections with per-origin CA trust. Inline email sign-in and sign-out use an in-memory session.                                                                | LAN acceptance, remembered profiles, renewal, secure platform storage and legacy adoption or reauthentication.                                                                  |
| Viewer and design           | Browse works and releases, card and table layouts, watch marking, Home shelves, Work and episodes. Desktop RTL rail and compact glass bar exercised in isolated X11.              | Home and Work review, remaining viewer and navigation surfaces, advanced filters, saved preferences, entity grouping and accessibility acceptance.                              |
| Playback and device state   | Local, linked and torrent videos share Compose/libmpv. Online playback uses revision-checked progress writes. Fixtures cover frames, seek, track selection and authorized ranges. | Verify public peers and installed playback. Port provider embeds, offline progress replay, Save Work, downloads, transfers and offline recovery.                                |
| API, access and admin       | The Compose viewer contract matches 0.2.0 across 17 paths and 57 schemas. Restricted-account denials were verified on the preview path.                                           | Verify viewer permissions and rehearse rolling compatibility; leave the admin UI in place. The existing denial test is not full family-policy acceptance.                       |
| Cutover and other platforms | Linux is the development target. The opt-in shared Android target and app host are configured; APK assembly still needs the SDK on Shadow.                                        | Verify Android phone and TV independently. Native Wayland, GPU playback, installed Flatpak, signed upgrade and rollback, and device-state migration remain Linux cutover gates. |

**2026-12-03 — torrent source contract.** The authenticated Rust server discovers and validates
opaque torrent choices for an exact catalog target using the [shared Rust add-on adapter](../../crates/torrent-sources).
The disposable [viewer runner](../../apps/client/README.md) verified denied access before provider
lookup, session binding, stale mapping rejection, files-only policy, response redaction and
provider outage/retry. GTK retains its existing configuration. That first contract validated
a selection without opening a transfer.

**Server playback lease checkpoint.** The disposable viewer runner started a catalog-selected
torrent against a loopback seeder, fetched exact verified bytes at three offsets, renewed the
lease, and verified files-only revocation and payload cleanup. The local Rust build uses
`--features torrent-playback` and an opt-in private `NAHHASIO_TORRENT_CACHE_ROOT`. The current
profile permits one transfer, two range readers and an 8 GiB selected file, uses a 40-second
renewable lease, and does not send the server to upstream add-on tracker URLs. Public discovery
and peers, the production server image, and actual household performance are not verified.

**Compose catalog playback checkpoint.** The disposable viewer tests use a generated clip with
Arabic audio and subtitles. Episode → Select Source → Play → Seek → Back passed through the server
lease and libmpv, including track selection and retained position within the open Work.
The server test covers cancellation during metadata lookup and a bounded no-peer failure.
The old desktop-only torrent helper is retired; the test seeder remains loopback-only.

**Local visual checkpoint.** The player uses a shared Compose overlay with progress, buffering,
next-episode, source and track controls, plus desktop fullscreen and keyboard behavior. The
disposable visual fixture used both clients with the same synthetic data before its retirement.
On Shadow, the disposable integration verified source switching and next-episode
routing for linked and torrent media. The normal Compose window on isolated X11 verified Space,
F11 and Escape, auto-hide and pointer reveal, and subtitle clearance above the timeline. This is
development evidence, not native Wayland or installed Flatpak acceptance. React remains the
reference for the viewer shell: its compact navigation rail, Browse filter row, card density and
richer Work details are not yet matched.

**Visual correction.** React remains the reference for the main application. Compose uses its
right-side navigation rail (bottom navigation in compact windows), layered sign-in, denser
poster grid, and full-width Work hierarchy. Home is a first, read-only featured slice; Browse
has server-backed sorting and watch-state filtering, not the full React refinements and views.
The player deliberately takes a different direction: lower-third identity and time, separate
transport and media controls, and an in-player drawer. Opening the source drawer does not end
playback; selecting a different source uses the existing authorization and lease path.
Shadow's disposable-server check exercised the Home feed, watch-state filtering and in-player
source switching. The 0.2.0 contract comparison now includes Home (10 paths and 44 schemas).
Side-by-side visual review used Chromium and the normal Compose window at 1100×720. The
compact Work layout was checked at 390×720 and the player at 1366×850 fullscreen on isolated X11.

**Browse foundation.** The window root and viewer shell paint the full viewport independently
of content width. The desktop rail expands over content on hover or keyboard focus; compact
windows retain bottom navigation. Browse and Home share catalog cards, with bounded hover
motion, a separate artwork preview with a short synopsis, and a centered artwork view for
contextual actions. Cards retain optional server-derived status, score and watched progress.
Compose Browse offers session-local poster, banner, logo and table layouts, and server-backed
work and installment views. The toolbar supports library categories, quick watch state, sorting
and year, format, audience, release-state and watch-state grouping. React still owns advanced
filters, entity grouping, saved preferences, configurable table columns and tracking actions.

The rail no longer stays expanded just because a clicked button retains focus. Search and the
remaining React library destinations appear as disabled entries while their pages are pending.
Browse mirrors the React drawer's layout tiles and grouped card fields.
The flat Browse toolbar follows React's header, search and select layout. Poster, banner, logo
and table settings are independent. Multi-column grids use equal gaps, and single-column cards
use a bounded width. Posters default to artwork, score and bottom watch status. Initial loading
uses layout-matched placeholders. The watch reset preserves the category and other refinements.
The lift overlay accepts artwork and actions without depending on catalog entries; the card can
open Work or jump to its releases.

The card revision takes the score and release badges from React's visual conventions and
uses the measured card position and decoded artwork for hold motion. Display controls use
a Material bottom sheet with two density choices. The 420 dp hover preview adapts Nuvio's artwork
and pill action treatment, with a 1.1-second dwell and a three-line synopsis. The preview
uses the installment or work banner; it does not stretch a poster when no banner exists.
Keyboard focus does not enlarge the card or request a pointer preview.
The [pinned Nuvio study](media-tooling-research.md#nuvio-card-interactions) informed the motion,
not the design tokens or implementation.
Desktop tests and the disposable-server integration passed. Isolated X11 captures exercised
the 390×720 compact Browse, the 1100×720 rail, card and menu interactions, and a 1920×1040
resize of sign-in and Browse. A follow-up reproduced the clipped sign-in on Shadow's actual
2× Niri/XWayland session. With non-reparenting AWT mode enabled only for the Niri desktop
launch, the sign-in surface filled the 1440×868 maximized and 1440×900 fullscreen window and
adapted back to 390 pixels wide. This is development-launch evidence, not Flatpak acceptance.

Use [Shadow's persistent catalog](../../apps/client/README.md#manual-review-with-shadows-persistent-catalog)
for all visual reviews, agent-driven UI tools and screenshots. Synthetic fixtures are restricted
to isolated automated tests.

**2026-12-06 — Visual data policy.** Ash approved the real local catalog as the only source for
application previews and visual review. The synthetic component preview, disposable visual
review entry points and generated review artwork have been retired. Automated contract and
playback tests retain their isolated synthetic fixtures; they are not visual-review environments.
The installed Flatpak and Android paths still require separate acceptance.

**Compact navigation and Home:** the small-window bar is a floating, translucent surface
with a moving selection indicator. The card lift uses a stacked action list, with dismissal
by backdrop or Escape. Browse can mark a work or selected release watched or unwatched.
Device-library saving remains unavailable. Home presents the available server feed in
shelves and opens the exact installment or episode. The resume shelf passes the saved
position into the existing player path when playback is started; Compose does not yet sync
new positions to the account.

**Home redesign:** React's section order is the reference. The Compose preview rotates server
featured work, combines resume and next-up into one shelf, uses a bounded released-installment
query for recent releases, switches the episode shelf between followed and recent results,
and shows recommendations and upcoming releases. The continuation shelf is episodic for now.
The release shelf links through its heading. Shelves accept horizontal scroll events and
Shift-wheel without relaying plain vertical wheel input. On X11, the desktop adapter also
handles horizontal wheel events that OpenJDK exposes as extra-button presses. Wider artwork, horizontal edge fades, and
episode cards with the shared hold overlay are inspired by Nuvio. The episode action menu
opens the actual release or episode, can discard the start offset for the next play, and uses
the server's exact-unit watched mutation. The planets, awards, studios and people sections
are labeled as coming soon, not populated with mock data.
Desktop tests and the disposable-server run passed, including the recent-release Browse
handoff and exact episode selection. Isolated X11 runs checked the Home hero at desktop width,
and the shelf fades, episode action overlay and synthetic horizontal wheel input at 390 px.
Physical touchpad behavior on Shadow and installed acceptance remain unverified.

The review pass distinguishes Watch from Details in the featured hero. Watch opens a linked
source if available and otherwise leaves the work open for source selection. Episode thumbnails
have separate captions, card action lists support Up/Down navigation, and the desktop rail shows
focus rings for keyboard navigation without leaving them behind after a pointer click.

**Viewer route checkpoint:** the sidebar, compact Search tab, account menu and compact page
directory open real destinations. Home and Work links use the same routes. The recent-release
and library-picks headings open filtered Browse. Upcoming releases now open the library calendar.
Unmigrated routes render labeled placeholders,
not mock catalog data. Work and episodes retain their existing reader and playback paths.
Back restores the previous page or exact work/episode, and sign-out discards navigation history.
Routes are in-app only; this does not add OS-level deep links, account switching or API reads
for the placeholders. Admin and the React-only Card Lab are outside this checkpoint.

**Discovery slice:** Episodes, Studios, and People now use the same RTL catalog structure as
the React reference: a heading and count, search, wrapping controls, and a responsive card grid.
Studios and People reuse Work's entity cards, search names and aliases, and filter by role,
contribution language, and artwork. Their detail pages use the existing facet-filtered Browse
endpoint to list credited works. Episodes uses the bounded, paginated catalog endpoint, with
episode/movie, watched, and administrator visibility filters. Its cards open the selected release
or episode without starting playback, and Back from an episode returns to the catalog.
The disposable desktop fixture checks entity artwork and credited works, episode pagination and
search, exact episode and film routes, and both administrator and restricted-account visibility.
Planets uses the same catalog grid and paginated works view. The directory includes active
planets without public works, and its cards use recent public release art when available.
The People directory keeps a fixed portrait shape instead of offering square cards.
The library calendar is now a single destination: Seasons, Month, List and Upcoming. It uses
public recorded dates from the releases API, with exact day counts and paginated day details.
Undated announcements stay separate. Calendar entries open their exact release or episode
without autoplay. The standalone Releases and Upcoming pages are gone; Browse still switches
between works and installments, and Home's Upcoming link opens the calendar's Upcoming view.
Disposable fixtures cover month counts, exact episode and installment links, returning to a
selected day, agenda pagination, and separate dated and undated announcements.
Calendar events share the viewer card lift and show individual episode actions. The compact
month view scrolls to the chosen day's agenda on selection and offers a return to the grid.
The Episodes directory uses a green watched marker and reveals its card outline on hover or
keyboard focus. The navigation rail and dock share the grouped account dialog.
Home's data-driven entity shelves are separate work.

**Work and Watch slice:** Browse uses server-provided facets with an overall rating range.
Work has an artwork-led overview, release selection, and a full episode grid with filters
separate from release actions. Episode images open the episode; the centered hover or
keyboard-focus action plays or replays it. The episode view puts the still above its synopsis
and playback actions, with angled neighbor previews on wide screens. Navigate via arrow
controls, physical Left/Right keys or a compact-screen swipe that snaps to the next card.
It shows a thumbnail while loading a bounded original
or a larger variant. A tall banner fades into a single blurred backdrop behind Work. A
standalone film uses one poster-led overview and a cast shelf; collections keep distinct
release cards, and series put episode previews by the parental guide
before the credits. Reusable person and studio cards retain portrait framing or place logos
on a sampled or neutral background, and use the same hold-to-lift interaction as episode
and catalog cards. Credits and recommendations share Home's horizontal scroll and edge fades.
The Work sidebar contains section links and the related catalog links. It stays in view while
scrolling the wide overview where space permits, and stacks on compact screens. Its planet
cards share the viewer's card-lift interaction. Changing watched status from Work asks for
confirmation for an episode, release or the entire work. Completed works use a compact
hero status panel without shortening the hero. Work detail facet chips open filtered Browse.
Download entry points explain that transfers still require GTK;
Compose does not start device or server downloads. Recommendations use the existing server endpoint.
Details, guide and score dialogs use catalog data; Back dismisses a dialog before
leaving Work. The score dialog shows the server's overall rating, six criterion averages,
and expandable scores by release. Wide layouts include a radar chart; compact layouts keep the
criterion rows. Editing, saving, downloads, favorites and discussion entry points are visible
where applicable but not yet supported in this viewer. Watch prefers a linked
file when available, or opens server-owned torrent source
selection where the work allows it. Wide windowed playback includes an episode companion;
theater mode and fullscreen keep the video clear. The development API must be explicitly
configured with server-side torrent providers; a catalog record alone is not a playable source.
Compose still needs per-criterion filters, entity grouping, saved preferences, broader Work
metadata and discussion parity, and offline actions. Search,
Home's directory and awards data and the remaining viewer pages still need migration.
Offline progress replay and Android build/playback verification remain separate. Production
deployment, OptiPlex benchmarks and installed Flatpak acceptance are not implied by this preview.
The reported desktop `RootNodeOwner is already disposed` exception is in the Compose/Skiko
render path; its trigger and packaged impact are not established.
See the [Compose review guide](../../apps/client/README.md#visual-review) for the local-catalog
review and isolated automated-test boundaries.

### Adaptive navigation direction

Compact windows use an icon-first RTL glass bar over top-level pages, with a direct Pages
shortcut to a grouped directory. Scroll content extends
behind it, but the last row can scroll clear above it. Taps and keyboard activation work without
drag. Horizontal drag previews Home, Browse or Search and navigates only when released; it
does not open the account menu. The bar uses shared Compose motion and
Haze Glass, with a tinted fallback when no captured backdrop is available or full Glass is unsupported.
Work, episode, release and entity detail views use the full viewport without a rail or dock;
their local Back actions return to the previous view. Compact Work and episode artwork also
provides a backdrop for the same glass treatment on Back.

Keep the desktop sidebar as the default on top-level pages. A future opt-in floating desktop top bar should share
destinations, selection, and drag behavior with the compact bottom bar, and use readable labels
where width allows. It should not remove the sidebar, duplicate page state, or cover keyboard
focus or native playback. Validate RTL, touch safe areas, reduced transparency and motion, D-pad,
GPU/software rendering and frame cost on real Linux and Android devices before broad rollout.
See the [Jelly navigation study](media-tooling-research.md#jelly-navigation-and-glass-rendering).

## Playback ownership

The shared Compose chrome uses a video-first viewport, an RTL title header, centered transport
controls, a chronological LTR timeline, and physical left/right double-tap skipping. Opening
and idle-pause overlays use the catalog work logo or title. The desktop binding implements
volume, mute and speed. The panels retain Nahhasio's episode
artwork and watched markers, registered home file, and separate audio and subtitle selection.
The [NuvioDesktop player](https://github.com/NuvioMedia/NuvioDesktop/tree/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/commonMain/kotlin/com/nuvio/app/features/player)
and [P2P overlays](https://github.com/NuvioMedia/NuvioDesktop/tree/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/commonMain/kotlin/com/nuvio/app/features/p2p)
were interaction references, not source or asset imports from the GPL-3.0 project. Linux wires
this chrome to libmpv. Android has the shared source but no player adapter wired yet. Server
lease status supports preparation and failure reporting; live torrent rates and peer counts
remain out of scope until the server can report them.

On Shadow, a cold public DHT metadata probe for the official Ubuntu 24.04.4 desktop torrent
timed out at 60 seconds before the bounded startup retry and completed in 5–7 seconds in
three fresh sessions after it. No payload files were selected. This verifies public DHT
metadata discovery on Shadow, not public video playback or connectivity from the family host.

The [Nuvio desktop torrent adapter](https://github.com/NuvioMedia/NuvioDesktop/blob/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/desktopMain/kotlin/com/nuvio/app/features/p2p/P2pStreamingEngine.desktop.kt)
uses a device-local engine and tracker-assisted discovery. Its
[native stream bridge](https://github.com/NuvioMedia/nuvio-engine/blob/371c9fa4f57cd8f025f3fec69d609fb44fee41c6/src/torrent/libtorrent_stream_bridge.cpp)
distinguishes a selected file from verified bytes and requests startup and seek ranges with
priority. Nahhasio keeps authorization, discovery and verified range delivery on the server.
Small decoder reads have a longer client deadline than the server's verification deadline and
retry a missing range once; metadata availability does not imply the first frame is ready.

Linux is the primary target; Android phone and Android TV are the other current targets.
The shared playback flow owns source selection, navigation, presentation and recovery. Each
source keeps its appropriate transport and player: authenticated server media, server-owned native
torrent, a platform embed surface, permitted direct HTTPS, or local/device video. Do not route
embeds through a native decoder, or local and authorized downloaded files through a server.

Native torrent playback requires an available home server. The existing Rust engine downloads
verified pieces for a short-lived, authenticated, renewable and revocable lease. Clients decode
the original bytes in libmpv or Media3; no transcoding. Provider credentials, torrent identities,
trackers and cache paths stay server-side. Recheck account/session, catalog mapping and source
policy on playback and renewal. Keep private temporary storage, connection counts, buffers and
background work bounded; clean up on close, cancellation and lease expiry. Play does not create
a managed download or save a work. Device playback remains independent when authorized for offline
use. Keep the transfer boundary replaceable, but do not maintain a second Compose torrent engine.

Separate discovery, authorization, resolution, transfer ownership and playback at those actual
boundaries. A future resolver may produce a sensitive, expiring direct HTTPS URL and allow the
client to play it without the torrent engine or a server relay where account rules, security and
provider terms permit. Debrid preparation may be asynchronous and support cached and uncached
sources. Do not add a Debrid integration or assume a shared household credential is permitted.

Benchmark on the actual 16 GB / 1 TB Dell OptiPlex Micro with one concurrent viewer, not just
against development fixtures. Record cold and warm latency, first visible frame, sustained
buffering, seek recovery, both ends' CPU/RAM, disk and temporary payload usage, throughput and
cleanup after close, cancellation and unexpected disconnection. Development measurements do not
establish installed Linux or Android TV acceptance.

## Monorepo layout

| Path                                                                                                  | Owns                                                                                                                                                                                                                            |
| ----------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [apps/client](../../apps/client/README.md)                                                            | One Gradle workspace for shared Kotlin and Compose code. Linux is the first development target. Add Android phone, Android TV and iOS hosts here as the workflows need them. Share the API, features, design system, and tests. |
| [apps/server](../../apps/server) and [crates](../../crates)                                           | Rust/Axum server, catalog and worker logic, libmpv and Rust torrent responsibilities. Give clients small platform bindings instead of duplicating the native media engine.                                                      |
| [packages/api-contract](../../packages/api-contract) and [packages/database](../../packages/database) | The canonical OpenAPI source and PostgreSQL migration history, respectively. All clients use the same server contracts.                                                                                                         |
| [apps/website](../../apps/website) and [packaging](../../packaging)                                   | Future admin-only dashboard and platform-specific packaging. Keep platform install/update paths independent while keeping code, docs and fixtures in one repository.                                                            |

The Nuvio repos show useful platform and engine boundaries. Android TV is a Compose target.
Samsung Tizen and LG webOS use different runtimes, as NuvioTVSmart's JavaScript implementation
illustrates. Evaluate a separate smart-TV host inside this repo only for hardware the family
uses. Prioritize Linux and Android phone first. [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) ·
[Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile) ·
[Nuvio TV Smart](https://github.com/NuvioMedia/NuvioTVSmart) ·
[Nuvio engine](https://github.com/NuvioMedia/nuvio-engine)

## Architecture

| Area                    | Target                                                                                                                                                                                                                                           |
| ----------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Application             | Kotlin Multiplatform with shared Compose screens and custom Nahhasio components. Keep screen layout, semantics and public interaction patterns in shared code where they fit.                                                                    |
| Screen state and routes | Typed in-memory routes, ViewModel and StateFlow. Evaluate Navigation 3 if it simplifies restoration. Keep durable tracking and settings outside navigation state. Share screen models and let phone/TV/desktop choose suitable layout and input. |
| API                     | Ktor Client, coroutines, kotlinx.serialization and Kotlin generated from the existing OpenAPI file. Network DTOs stay separate from screen state. Sessions, permissions and provider credentials retain their existing ownership.                |
| Artwork and local state | Artwork and local data must be scoped by server and account. Evaluate an image cache and persistent offline outbox when their workflows need them. Keep Rust transfer bookkeeping in its existing store.                                         |
| Linux                   | Compose Desktop/JVM, libmpv, system credential storage and a narrowly scoped native media adapter. Keep JNI types and native pointers out of shared screen code.                                                                                 |
| Android                 | Compose and Media3 for linked files. Use Compose for TV components where D-pad focus and TV interaction benefit. Evaluate mpv only with a specific format or device gap.                                                                         |
| iOS                     | Add a Compose/iOS host after the Android phone release. Start playback evaluation with AVPlayer, and evaluate MPVKit for format gaps and distribution constraints when supported fixtures justify it.                                            |

[Navigation 3](https://kotlinlang.org/docs/multiplatform/compose-navigation-3.html) ·
[OpenAPI Kotlin generator](https://openapi-generator.tech/docs/generators/kotlin/) ·
[Media3 formats](https://developer.android.com/media/media3/exoplayer/supported-formats) ·
[AVPlayer](https://developer.apple.com/documentation/avfoundation/avplayer)

Start with one Gradle project under [apps/client](../../apps/client/README.md). Extract a module
when a real platform boundary or build dependency needs it. Keep the existing contract and
account identifiers across the transition. Add dependencies along with the first feature that
uses them.

## Visual parity

Use the [local catalog review](../../apps/client/README.md#visual-review) for presentation
and transport. Keep the reviewed Home, cards, Work composition,
glass and motion. Reuse themed type, spacing, focus and press feedback and the shared source card
in both source surfaces. Keep detail links, watched controls and progress; a playable episode
card on Work now opens its linked file or source choices without a separate episode stop.
Back returns to the Work release list; explicit episode details and discovery links still
resolve the exact episode. Android does not yet have a playback surface.

The player interaction reference is the pinned [NuvioDesktop source](https://github.com/NuvioMedia/NuvioDesktop/tree/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/commonMain/kotlin/com/nuvio/app/features).
Use the structure and interaction as a reference, not its GPL-licensed code, assets or strings.
Nahhasio keeps an RTL title and panels, a chronological LTR scrubber, central transport controls
and device-appropriate panel sizing. Only show source facts the current contract provides.
Provider-reported seed counts and languages are not live peer counts or verified tracks.

**Primitive library decision:** Retain the existing Material 3 behavior primitives and Haze.
[Compose Unstyled](https://github.com/composablehorizons/compose-unstyled) is MIT-licensed and
has modular JVM and Android artifacts, but 2.10.2 dialog, menu, sheet, and slider Android
artifacts declare minimum compile SDK 37 (Nahhasio uses 36).
[Composables UI](https://github.com/composablehorizons/ui) is the same ecosystem's MIT
copy-in component collection, not an additional runtime design system. Revisit one primitive
at a time after the SDK baseline and Android accessibility are verified. No Expressive
dependency upgrade is needed for the current designs; use styled existing primitives.

**2026-12-05 — UI refinement review.** On isolated X11, the disposable Work fixture played the
linked episode directly, returned to the same Work list, and opened source selection for the
next episode without a linked file. The component preview was inspected at 1120×700, 400×720,
and 1600×1000 fullscreen, including source, audio, and subtitle panels. The review used software
rendering and synthetic data; the component preview was subsequently retired and this historical
evidence does not certify native Android, accessibility services,
installed Linux playback, or visual parity with a running Nuvio build.

Preserve the reviewed user journeys, Arabic RTL behavior, and recognizably Nahhasio typography,
artwork and semantic colors. Refine hierarchy, layout and controls where the target benefits.
Translate the existing semantic tokens into Compose and reuse the fonts and assets that still
serve the design. Use screenshots from Shadow's real local catalog and matching viewports in
React and Compose to check empty, loading, error, and ready
states as well as the normal page. Compare keyboard focus, motion, and return paths on the
actual target. Start with server selection and login, then Home, Browse, Work and Watch.
Review meaningful design changes during each migration slice, not only after cutover.
[React design rules](../desktop/design-rules.md) ·
[Sign-in and profile reference](../desktop/design-references.md#sign-in-and-device-profiles)

## 0.2.1 foundation and playback proof

1. **Contract gate.** Validate the canonical OpenAPI document, regenerate TypeScript and the
   Kotlin models in use, and run their observable contract tests. Add a comparison against the
   previous supported contract before expanding authenticated routes. Review removed fields,
   narrowed values, new required inputs and changed success or error responses. Rehearse a
   rolling upgrade with both clients against the supported server versions.
   The [viewer contract check](../../packages/api-contract/README.md) compares connection,
   session, catalog, artwork and linked-media endpoints against the 0.2.0 candidate baseline.
2. **Desktop playback before broad UI work.** Prove local libmpv frames from Compose first and
   reuse the Rust media engine through a small native adapter. Use a moving, generated fixture
   with known audio and subtitle tracks. Compare native Wayland and XWayland as distinct
   results. Verify software and GPU decoding, visible frame pacing, resize, fullscreen and
   surface recreation. Run the same case in a development build and a test Flatpak, including
   Fedora Atomic. A failed display backend stays an explicit support gap.
   The [local playback proof](../../apps/client/README.md#linux-playback-proof) covers the
   software frame path on Shadow. OpenJDK reported its X11 toolkit in the Wayland session,
   and Compose drew changing RGB frames before, during and after fullscreen. Native Wayland,
   GPU decoding, audio and subtitles, visible-pixel review and Flatpak remain separate checks.
   The former desktop-only proof drew changing frames on isolated X11 through fullscreen and
   after a seek. Both tested in-process libtorrent disk backends replaced JVM signal handlers
   and crashed Compose on seek. The [server-owned loopback test](../../apps/client/README.md#loopback-torrent-playback)
   now verifies catalog selection and the production range route instead of the retired pipe helper.
3. **Android alongside desktop.** The shared KMP Android library target and separate
   Android application host are early architectural requirements, not spare-capacity work.
   Build the same server probe and connection state on both
   targets, then start LAN trust and the local Media3 fixture. Android phone, Android TV,
   desktop and future iOS have independent build and acceptance records.
   [Official Android KMP module guidance](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html)
4. **Shared conventions.** Use a shared module for feature state, UI, navigation, design tokens
   and generated API DTOs. Keep credential stores, window and media surfaces, and client HTTP
   engines in platform adapters. Use ViewModel and StateFlow at screen lifetimes. Centralize
   dependency versions as hosts split. Verify common logic in tests, then Arabic RTL, keyboard
   or D-pad focus, text scaling, accessible names and reduced motion on the target.
   The [desktop library-picker preview](../../apps/client/README.md) saves and rechecks connections
   with per-origin trust. The email sign-in preview uses an in-memory session. Continue with LAN
   acceptance, shared host support, and secure remembered sessions.
5. **Server access before rollout.** Start access enforcement in 0.2.1 and verify essential
   authorization before onboarding an additional client, exposing external titles, or allowing
   remote access. Include direct media and artwork lookups in the verification. Keep admin
   permission UX and optional policy expansion separate. [Access plan](account-access-plan.md)
6. **Performance baseline.** On the same machine and fixtures, record cold and warm time to a
   usable window, idle RSS and CPU, scrolling frame pacing, cached and uncached artwork loads,
   and playback CPU, RAM, dropped frames and time to first visible frame. Record the runtime,
   graphics path, scale, fixture and repeat count. Start with the shared connection and native
   playback fixtures. Add shelf and image comparisons when Compose can render the same views.
7. **Development tooling.** Use the official AGP 9 migration skill as a reference for the Android
   module split. Use the [Compose Hot Reload MCP workflow](../development/compose-hot-reload.md)
   for desktop UI iteration on Shadow's canonical local catalog. Keep ordinary Gradle tests and
   packaged acceptance independent of this development tooling.
   [Kotlin AI skills](https://kotlinlang.org/docs/kotlin-ai-skills.html) ·
   [Compose Hot Reload MCP](https://kotlinlang.org/docs/multiplatform/compose-hot-reload.html#mcp-server-for-ai-agents)

## Accepted desktop UI and next work

Ash accepted the updated development UI on Shadow on 2026-12-06. Preserve the reviewed Home
and Calendar direction, Work/Episode cards and Episode detail composition, the routes back
to Work, watched confirmations, awards, Downloads, account/library switching, the source
selection presentation, and Artwork Studio. Studio includes contextual admin entry, all three
image sources, staged previews, side-by-side review and safe discard. Previous artwork stays
recoverable in the library; assignment does not delete assets. Visual acceptance applies to
the Compose desktop development app, not Android, an installed Flatpak, or playback reliability.
The desktop suite passed; upload/save/restoration were separately exercised on a disposable
database earlier in the Studio work, not by writing to the visual-review catalog.

Use two independent UI sessions and keep the existing Builder lane:

| Lane               | Next work                                                                                                                                                                                                                             | Boundary                                                                                                                                                        |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Contextual editors | Preserve the accepted artwork workflow. Inventory the legacy Studio and Planet editors and their Rust operations. Define a scoped edit flow from each record, including Planet membership, icon, text/description and color controls. | Confirm any expansion from contextual artwork into metadata, creation, or membership before implementation. This is not a port of comprehensive administration. |
| Viewer migration   | Verify and finish Browse Filters, then implement Global Search. Audit the remaining destinations and port the next missing viewer journey against the legacy client.                                                                  | Own discovery, routes and viewer presentation; preserve accepted UI. Coordinate shared cards, navigation, state, and contracts with the editor session.         |
| Builder            | Player and torrent behavior, native/packaged playback and source reliability.                                                                                                                                                         | Keep player/torrent troubleshooting out of the UI lanes unless Builder agrees on a specific shared change.                                                      |

Do not split Filters and Search into a separate session yet: they share catalog query behavior,
navigation, and acceptance journeys. Use a single owner for the live hot window and hand it
off explicitly. Do not stage unrelated changes or use the real review catalog for mutation tests.

## Delivery order

The next public Linux release target is [0.5.0](0.2x-plan.md#phases). The original 0.2.x labels
below identify internal checkpoints. They are not intervening public releases.

See the [delivery plan](0.2x-plan.md#phases) for checkpoint scope, sequencing and acceptance.

Use the [product inventory](current-product.md) to check existing viewer and admin capabilities.
Accept essential Compose viewer parity before starting admin website implementation. External titles, additional
providers, advanced discovery, custom shelves and notifications have separate rollout decisions.
Limit legacy GTK work to critical playback, usability and data-safety fixes.

### From the viewer route checkpoint

This is the engineering order within the [0.5.0 delivery checkpoints](0.2x-plan.md), not a change
to release labels or acceptance. A linked placeholder proves reachability, not feature parity.
New features remain separate from migration parity.

1. **Start the artifact checks now.** Build a side-by-side Linux test Flatpak as soon as possible
   and establish repeatable install, launch, sign-in and linked playback checks. Record GTK
   behavior and performance before replacing it. Separately assemble the Android host with
   the declared SDK. Early packaging and compile checks should uncover host assumptions while
   changes are still small; neither establishes release acceptance. Use the same clip and
   catalog on both Linux clients, recording first-frame time, seek recovery, frame pacing and
   resource use. Distinguish XWayland from native Wayland and reproduce rendering lifecycle
   failures during resize, fullscreen and return from playback.
2. **Finish the core viewer journey.** Complete Work, installment and episode selection, sources
   and exact-target Back behavior first. Follow with Search and the missing Browse filters,
   preferences and entity grouping. Exercise the same Arabic RTL journey with a mouse,
   keyboard and touch, and verify results and authorization through the server. Make
   Browse → Work → episode → Play → Back the first complete, reviewable slice; avoid filling
   page shells in isolation. Port the existing Work overview, classification and credits
   alongside that journey; port discussion and reviews with their ownership and moderation checks.
3. **Finish playback and online tracking.** Verify linked and server-owned torrent playback
   end to end on installed Linux, then port supported embed paths. Add account-scoped playback
   progress and restart/resume using a tested server contract and explicit write/retry rules.
   In parallel, prove the shared Android player boundary with Media3 on linked video before
   adapting the torrent lease. Complete phone and remote-driven TV acceptance independently.
4. **Fill the discovery and account destinations.** Episodes, the library calendar, Planets,
   Studios, and People now use the verified work and episode links. Continue with Awards and
   trailers, then let Home reuse their real data and routes. Fill Profile, Settings and
   About with supported account and device preferences. Keep nonessential discovery and social
   improvements out of the parity gate.
5. **Finish the device and personal library.** Keep Save Work, device downloads and server
   downloads separate. Prove disconnected use, reconnect conflict handling, storage ownership,
   and account isolation before presenting Library, History and download queues as complete.
6. **Rehearse Linux viewer cutover.** Compare installed behavior, responsiveness, and
   hardware playback on real targets; prove a signed upgrade, state adoption or reauthentication,
   and rollback with representative restored data. Verify the supported old/new client and server
   combinations before removing the old viewer. Phone and TV have their own acceptance and do not
   hold Linux. After the viewer passes, follow the separate admin website plan.

## Cutover and maintenance

Keep the GTK/WebKit shell, React admin workspace, bridge, build profiles and any dependencies
required by administration until the admin website passes its own acceptance. Remove legacy
viewer code only when its Compose equivalent is accepted and the retained admin implementation
does not depend on it. Move relevant fixtures before deleting an old path. Preserve the old
numbered release and installed profile through the upgrade and rollback rehearsal. Verify that the previous signed client
still connects, signs in and reads its supported catalog after the server upgrade. Verify
that returning to the previous client preserves account data, media and pending progress.
Adopt credentials only through a compatible secure platform store after checking server and
account identity. Require reauthentication when secure adoption is unavailable. Keep server and
website tooling and shared Rust code that the product still uses. Cutover depends on these
acceptance checks and essential workflows. Optional catalog or provider changes ship separately.

Maintain a small set of tested, pinned dependencies and one shared server configuration for
family clients. Update dependencies in batches after running connection, playback and
upgrade fixtures. Use [shared add-ons](provider-plan.md#shared-add-on-capabilities) to extend
source coverage without maintaining a large collection of scrapers or per-device settings.

## Playback and device migration

**Production desktop rendering direction.** Replace the software-frame preview with a thin
desktop adapter for the libmpv render API, targeting an OpenGL framebuffer on a host-owned native
surface. Reuse the legacy adapter's context, update and teardown discipline as reference, not its
GTK widget as a Compose dependency. Keep the existing authenticated byte transport and shared
player controls. This is a candidate, not an accepted implementation: first prove surface/overlay
composition, pointer and focus behavior, resize/fullscreen and context recreation on native
Wayland and XWayland. Compare first frame, CPU/RSS and dropped frames against the software preview
with hardware and software decode. GPU rendering does not itself prove hardware decoding or
zero-copy decode. Keep the current preview until an installed Flatpak proves the replacement;
do not make an external player window the regular viewing experience.

- **Reproduce current issues now.** Test the same fixture as a local file, linked HTTPS file and
  controlled torrent. Measure time to metadata, first bytes, file loaded and first visible
  frame separately. Compare stalls and seek recovery, a slow or unavailable source, switching
  mid-load, and exit/reentry. On Fedora Atomic verify the provider WebKit embed separately,
  including the windowed/fullscreen round trip.
- **Prove the new video surface early.** Bring up libmpv with the same local fixture before
  porting playback controls. Verify windowed rendering, resize, maximize and fullscreen,
  surface recreation and returning to the same Work. Test both a packaged Fedora client and
  the development platform. A player clock or a loaded event is insufficient evidence of
  visible video.
- **Reuse native media responsibilities.** Introduce the smallest Kotlin/native boundary for
  playback session, observable state, surface lifecycle, and a seekable transfer source.
  Keep the existing Rust libtorrent engine and gateway. Preserve source-specific errors and
  independent Play, Save work, Download to device and Download to server actions. Evaluate
  provider embeds as a contained platform capability with the existing security boundary.
- **Adopt device state explicitly.** Inventory server identities, private CA enrollment,
  remembered-account credentials, preferences, downloads, transfer jobs and pending progress
  separately. Reuse existing file and transfer identity where feasible. Make any importer
  repeatable, scoped to the same server and account, and safe across interruption. Test with
  disposable old profiles. Verify upgrade, downgrade and recovery before changing the default
  Linux artifact.

Use the [playback stability plan](viewer-plan.md#linux-playback-stability) for diagnostic fixtures.
Use the [pre-Android migration](../catalog/pre-android-migration.md) for server-side data decisions.
