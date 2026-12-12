# Viewer and shared UI plan

[0.2.x delivery plan](0.2x-plan.md) · [Current client behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md) ·
[Design rules](../desktop/design-rules.md) · [Client architecture](../desktop/architecture.md)

The examples from Nuvio suggest three changes worth testing in Nahhasio's own visual language.
Navigation can change density, browsing can lead straight into a named shelf, and poster actions
can appear when a person pauses on a card. Keep the Arabic type, semantic colors, artwork emphasis,
and useful hierarchy of the current app.

## Shared UI

The [Compose migration](compose-migration.md) owns new client UI work. The current React UI SDK
components remain references for reviewed behavior and support work in the existing Linux client.
Build the new navigation, posters and responsive layouts as Nahhasio Compose components.

For fixes in the active GTK client, use the installed UI SDK reference and [existing wrappers](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/components/ui-sdk). In Compose, carry over
reviewed gesture and focus behavior, Arabic typography, artwork layout and visual tokens.

Start with the repeated patterns that make changes expensive today.

| Pattern                                     | Reuse across screens                                                                                                                                                 |
| ------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Layout choices, active states, and overflow | App navigation, display settings, admin tabs and action menus.                                                                                                       |
| Section heading, shelf, and poster card     | Home, Browse, My Library, expanded shelves, Work recommendations. Share artwork, title and metadata slots without requiring every page to show the same information. |
| Responsive overlay and action list          | Preview actions, filters, episode details, provider matching, and review. Keep dialog and drawer focus behavior consistent.                                          |
| Page header, results and status             | Viewer directories and admin workspaces. Include empty, pending, partial, unavailable, and recovery states where meaningful.                                         |

Use the existing [components](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/components),
[Home shelves](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/home), and [catalog views](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/catalog)
as behavior references when porting features.
Use one interaction implementation per pattern after its callers agree on semantics. Keep route
data, permission checks, and business actions with the feature that owns them.

## Navigation and Work

- Use one destination model for the top bar, right-hand RTL sidebar, and narrow navigation. The
  [existing sidebar](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/shell/library-navigation.tsx) and
  [bottom navigation](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/shell/bottom-navigation.tsx) are the baseline.
  Main destinations are Home, Browse and My Library, with quick search and account/device actions in
  reach. Keep existing directory and admin routes reachable through their owning areas.
- Offer **Top bar** and **Sidebar** in Appearance. Give users visual options for **Adaptive**,
  **Always expanded**, and **Always compact**. In the sidebar, reveal labels without moving the icons
  or reflowing the page during a temporary expansion. Provide keyboard and explicit touch equivalents.
  Prototype the top pill resizing and fading labels while its center and active item stay clear.
  Test width-driven and scroll-driven compaction before choosing the adaptive trigger. Use the
  current navigation as the upgrade default until a changed default is reviewed.
- Nuvio hides both global navigation styles on its Work page. Prototype a focused mode with a clear
  Back action and compare it with the current shell on wide and narrow windows. Restore the source
  shelf, selected tab, scroll, and focused card. Provide a useful fallback destination for direct
  links. Preserve the Work page's own hierarchy and evaluate its internal details sidebar separately.
- Keep Play/Resume, progress, and the next target high on the page. Test a single film, film
  collection, and series with upcoming, in-progress and completed states. On narrow windows put the
  release selector before episodes, shorten the hero, and use one usable scroll region in overlays.
  A later increment can add episode list versus horizontal cards and optional spoiler blur for
  unwatched thumbnails. Place parental guidance where the family can find it on all layouts.

## Home, Browse, and My Library

| Destination                       | Responsibility                                                                                                                           |
| --------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| **Home · الرئيسية**               | Continue Watching, chosen catalog sections and personal shelves. Keep useful defaults for a new account.                                 |
| **Browse · تصفّح**                 | Discover the full authorized catalog with the existing advanced filters, layouts, sort, and work/installment modes.                      |
| **My Library · مكتبتي**           | Watchlist, progress, completed works, favorites and personal lists. Reuse existing tracking and collection data where its semantics fit. |
| **Device Library · مكتبة الجهاز** | Offline work snapshots, downloaded video and transfers on the current device.                                                            |

[Home](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/home/home-page.tsx) currently composes built-in shelves in
source. [Browse preferences](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/catalog/browse-preferences.ts) are
device-local and scoped by server/account. Save Home configuration, private list definitions, and
the poster logo preference to the signed-in account on its server. This includes stable section
identity, name, order, visibility, and query settings. Scope any offline copy to the same account and
server, and show the last loaded layout if available. Define conflict behavior before adding offline
edits. Keep actual card count, viewport layout and device assets responsive or device-owned.

1. Let people reorder and hide built-in Home sections, restore defaults, pin a personal list, or
   choose **Pin to Home** from a filtered Browse result. Reuse the Browse filter controls and server
   query semantics. Keep saved rules validated and paginated with a bounded preview per shelf.
2. Give a shelf its own page with a name, poster grid, **See all** entry point and **Edit shelf**.
   For example, an **Anime backlog** shelf should open with its filters already applied. Preserve
   the account's shelf ID in the route so back navigation and direct links work.
3. Extend shelves to named groups with tabs such as **All**, **Series**, **Films**, and **Paused**.
   Each tab can represent a manual list or saved query. Define stable ordering and deduplication for
   **All**, including pagination and the distinction between a work and an installment. Keep lists
   private by default and enforce their scope in server queries.

## Poster and preview behavior

- Default to a textless poster plus a separate title logo where both are available. An account
  toggle removes the overlay and leaves the Arabic card title and the existing metadata, rating,
  and badge options available. Use the existing poster without an additional logo when it has a
  baked-in title or its treatment is unknown. See the
  [artwork plan](catalog-admin-plan.md#poster-banner-and-logo-ownership) for asset selection.
- Open a delayed preview on intentional pointer hover. Cancel on scroll or exit and keep the grid
  still. Offer an explicit equivalent for touch, keyboard and D-pad, with focus return. Show a
  useful summary, the next episode or progress where available, and existing contextual actions.
  Start with artwork and text. Evaluate trailer previews separately.
- At phone and short-window sizes, shorten Home's hero, size grids by usable width, let long
  grouped-shelf tabs become a compact picker, and keep tap targets and text readable. Prefer one
  main scroll region per screen. Verify RTL arrows, browser Back, Escape, focus return, reduced
  motion, long Arabic and mixed-script titles, and asset fallbacks in Chromium and packaged WebKit.

## Discovery and library ideas

These are candidates for review alongside the 0.2.3 foundation. Start with the transitions people
make every day and keep optional controls close to the job they affect.

- **A useful Home with any amount of history.** The current
  [Continue Watching shelf](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/home/continue-watching.tsx) groups
  films and episodes, deduplicates by work, and disappears when empty. Give a new account a
  usable starting layout such as featured, recent releases, and a discovery shelf. Let a new
  empty custom shelf lead its owner to edit its rules. For a returning viewer, put the resume or
  next-episode target first and show its episode number or remaining time when known. Explore
  **Hide from Continue Watching** as a reversible account action distinct from clearing progress
  or marking something watched.
- **Choose a shelf by what it will show.** In Customize Home, offer examples such as
  **Short films for tonight**, **Available on the family server**, or **Series I paused**.
  Preview the rule, sort and several matching covers before pinning it. Offer a clear empty
  preview and a way to reset or duplicate a shelf. Keep richer include/exclude combinations in
  the existing Browse filter builder. Only offer rules whose data and scope the server can
  evaluate, and show when a saved filter references something that was removed.
- **Find a work, then do something with it.** The
  [shared search dialog](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/search/quick-search.tsx) already opens
  from multiple entry points. Explore rememberable recent searches with a clear-history action,
  direct entry into My Library or Saved Works searches, and a handoff into Browse with the query
  and compatible scope preserved. The
  [search model](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/search/use-library-search.ts) currently searches
  works through a paginated query and matches people, studios and planets from facets. Evaluate a
  bounded server entity query when coverage or latency requires it. Keep Arabic aliases,
  mixed-script queries, and exact matches in the acceptance examples.
- **Make personal collections worth revisiting.** Reuse the existing
  [collections and ordered items](../../packages/database/src/schema.ts) for manual lists if
  their permissions fit. Offer **Add to list** from a work and a useful list cover assembled from
  its posters. Put recent progress, completed works, and favorites in My Library, with history
  and optional personal notes and ratings one step deeper. Any family sharing should be an
  explicit action with a visible audience and an authorization check for every included item.
- **Make the calendar personal.** Start with a **Following** view over the
  [existing release model](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/releases/release-model.ts).
  Give each item its known date, installment or episode, and a deep link. Keep unknown dates,
  a work being released, and a playable source as distinct states. Consider in-app reminders
  later with account preferences and a clear way to dismiss or unfollow. The
  [airing plan](airing-plan.md) owns release rules and provider refresh.
- **Give recommendations readable reasons.** The
  [current Work recommendations](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#work-recommendations) use catalog
  similarity. Try short reasons such as a shared studio or genre on demand and use existing
  criteria before considering personalized ranking. A collection like **More from this studio**
  can link straight to a filtered result. Treat parental guidance as its own editorial information
  throughout discovery.

## Linux playback stability

Use the 0.2.0 artifact to establish the baseline and prioritize fixes in 0.2.1 before expanding
playback sources. Ash reported intermittent black video and uneven performance during torrent
playback, plus an embedded video on Fedora Atomic that played only in fullscreen. First confirm
which source and player each report used. The native torrent/mpv path and provider WebKit embed
have separate lifecycles and can fail independently.
[Current playback architecture](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/streaming.md)

### GTK top bar

Give the native header one clear purpose per context. In the catalog it provides window actions.
During playback it gives the user a clear return action, a readable work or episode title, and
relevant source actions. Keep transport controls with the player. Distinguish app-window
fullscreen from video fullscreen in the controls and accessible names. Preserve the reveal
shortcut and keyboard focus, and test the top-edge reveal while playback is active. Check whether
revealing the header resizes the video aperture and causes a visible jump. Compare the current
reserved-space layout with a stable playback layout before choosing an interaction. Review RTL
order, long Arabic titles, narrow windows, and focus return after closing playback.
[Current GTK header](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/src/playback_header.rs)

### Torrent startup, stalls, and black video

On December 1, 2026, the logged-out GTK/WebKit diagnostic served the player's initial and tail
ranges and detected a track. The WebKit UI then sent `player.close`, causing the diagnostic to
report a timeout on an already closed session. The [standalone GTK diagnostic](../development/testing.md#direct-server-media)
subsequently showed moving frames from the same MP4 locally, over loopback HTTP, and on a fresh
and reopened loopback torrent on Shadow. The H.264 4:2:0 fixture used `vulkan-copy`; a 10-bit H.264
4:4:4 fixture used software decoding. Both recovered from a seek on fresh and reopened playback.
This resolves the fixture failure; the installed reports with real peers and the WebKit playback
surface still need their own reproduction.

- Compare the same media as a local file and through the controlled torrent fixture. Record
  cold and warm time from Play to first visible frame, stall count and duration, seek recovery,
  CPU and memory. Exercise delayed metadata, an unavailable file, slow peers, and switching
  sources mid-load. Use repeat runs on the same artifact and under comparable conditions.
- Trace metadata resolution, file selection, startup buffering, decoder output, and presentation
  as separate stages. If time advances or audio plays while the surface stays black, check
  viewport bounds, GLArea rendering and the WebKit aperture before tuning torrent buffering.
  Pair safe diagnostics with a visible-frame check. Record phase and renderer details without
  logging source URLs, magnets, peer addresses, or tokens.
- Show a short, actionable status while waiting, buffering, or recovering. Let the viewer cancel,
  retry, or pick another permitted source while retaining episode and resume context. Ensure a
  cancelled session cannot reclaim the player. Keep Play independent of explicit downloads and
  preserve existing watched and resume rules across retries.
  [Native player](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/src/player.rs) · [Controlled torrent fixture](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/src/torrent_smoke.rs)

### Fedora Atomic windowed embedded playback

On the affected installed Flatpak, start playback in an ordinary window, resize it, enter video
fullscreen, exit fullscreen, and return to the source picker. Record which steps show moving
video, audio, working controls, and the correct window size. Repeat with a controlled WebKit
video embed and a native local or server file to isolate the failing surface. For a provider
embed, check WebKit video sizing and fullscreen enter/leave handling. If the reproduction uses
native playback, check the player viewport and visible aperture. Record the app and runtime
versions, compositor, display scale, renderer, and whether the app starts maximized. Confirm
windowed playback and the round trip on Fedora before marking the report resolved.
[WebKit embed](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/src/embed.rs) · [Renderer compatibility](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/development/testing.md#desktop-renderer-compatibility)

Use the local diagnostics for fast regressions and the installed client for visual acceptance.
The existing embed smoke checks page state, isolation and return to sources. Extend it with a
video fixture to cover windowed presentation. Keep the installed check for the actual fullscreen
round trip and first visible frame. [Acceptance guide](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/development/testing.md#current-acceptance-gaps)

## Playback, availability, and offline ideas

- **Show the next valid action.** Use the existing
  [watch intent](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/player/watch-request.ts) and
  [source controls](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/player/source-selection.tsx) to keep a
  common Play/Resume path from cards, Work and Watch. Where the client has verified an available
  local or server file, show the matching action. Use **Choose source** when a choice is needed.
  Provide episode or version context and keep detected audio/subtitle tracks distinct from
  catalog language badges. Preserve whole-work files-only rules on every entry point.
- **Make source recovery actionable.** Show a short reason and a relevant action when a source is
  missing, a server disconnects, permissions change, or a provider fails. Keep Work and episode
  context available while retrying or switching. Preserve the selected episode and resume position.
  Put detailed diagnostics behind an explicit action and reuse the current redaction rules.
  Accept this with a failed lookup, working fallback, disconnected server, and a resumed
  multi-episode title. [Current playback selection and diagnostics](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/streaming.md#selection-and-diagnostics)
- **Explain what works offline.** Extend the
  [offline library](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/player/offline-library.tsx) with a compact
  status and a useful way back to Saved Works or device video. Distinguish a saved metadata pack,
  playable downloaded video, and queued progress. A Home shelf may use cached results when
  available for the same server and account. Label stale content and preserve explicit sign-out
  behavior. Keep account-backed shelf definitions distinct from device-owned readiness.
- **Make task state findable.** Reuse existing transfer and activity state for a small status
  surface with pause, retry, or review where those actions already exist. Distinguish device
  transfers from server jobs. Announce meaningful changes for assistive technology and link back
  to the owning page. Avoid adding a second queue or duplicate state to every card.
- **Make spoiler preference apply consistently.** Evaluate an account setting for episode
  thumbnails and descriptions on Home, Work and Watch, with an explicit reveal action. Keep
  episode number, play, watched status and download actions usable. Prevent unwanted spoilers
  in accessibility labels and previews as well as in the visible text.

## Small and large screen review

Review by usable width and input method. Short Linux windows, portrait phones, landscape phones,
and TV each need a realistic first viewport. On small screens keep the primary action and first
result visible, collapse secondary filter controls, and compare a list with two-column posters
where Arabic titles need room. On TV give focus a strong visual state, allow remote users to
reach card actions, and keep focus away from transient hover previews. Keep layout density and
text scaling usable at both extremes. Use the [Android acceptance plan](android.md) for actual
hardware checks.

## Direct Watch

The [external library plan](external-library-plan.md#direct-watch) owns playback from external
results, the lightweight Work view, and the distinction between session-only viewing and saved
tracking.

## Add-ons to evaluate later

The [provider plan](provider-plan.md#shared-add-on-capabilities) owns server configuration and
add-on capability evaluation. See the [tooling research](media-tooling-research.md) for the
comparison with Nuvio and other tools.
