# Media tools and integration research

[API register](media-api-register.md) · [Release policy](roadmap.md) ·
[Provider plan](provider-plan.md) · [External library plan](external-library-plan.md)

Research reviewed on 2026-11-29. These are candidates and workflow references. Provider and tool
behavior was reviewed from documentation and source. No service was configured or tested live.

## Directory findings

| Directory                      | What is useful for Nahhasio                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| ------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **FMHY Movies / TV / Anime**   | The tracking and database lists surface TMDB, TVmaze, TheTVDB, anime databases and trackers. The streaming-app and Stremio/Nuvio sections show how a client can organize catalogs, search scopes, playback sources and source health independently. Streaming sites, mirrors and hosted embeds are volatile discovery leads and require their own evidence before integration. [FMHY Video](https://fmhy.net/video)                                                                                                              |
| **FMHY Torrenting**            | Client, remote control and transfer references are more useful than tracker lists here. qBittorrent and Transmission supply established automation APIs. rqbit is a later Rust-engine comparison. Use a controlled public-domain or owned-media fixture to test the existing libtorrent engine. Source coverage needs its own evaluation. [FMHY Torrenting](https://fmhy.net/torrenting)                                                                                                                                         |
| **NuvioHub Tools & Utilities** | Setup wizards, account/profile management, collection editors, formatters/badges, device tools and skip databases are all distinct categories. Use them as workflow references for server-managed presets, collection authoring, status display and device onboarding. The Markdown source supplied the listing when the hosted page was unavailable in the research tool. [NuvioHub tools source](https://github.com/jollran2005/NuvioHub/blob/main/docs/tools-utilities.md)                                                    |
| **Adjacent references**        | FMHY Video Tools, NuvioHub's add-ons/guides, the official Stremio protocol, Nuvio's import formats, Jellyfin's NFO docs and tool maintainers supplied candidate details. These identify formats and workflows. Individual API suitability is tracked in the [API register](media-api-register.md). [FMHY Video Tools](https://fmhy.net/video-tools) · [NuvioHub add-ons](https://github.com/jollran2005/NuvioHub/blob/main/docs/addons.md) · [NuvioHub guides](https://github.com/jollran2005/NuvioHub/blob/main/docs/guides.md) |

## Nuvio card interactions

[Nuvio Desktop `2d7f9d9`](https://github.com/NuvioMedia/NuvioDesktop/tree/2d7f9d981519112e770d02182b1de44d2cb80682)
separates the resting shelf card, delayed viewport-clamped hover popup, and full-screen
action overlay. `ShelfComponents.kt` keeps hover transforms in graphics layers.
`PosterLift.kt` and `PosterZoomActionOverlay.kt` separate the poster's travel from backdrop
and action timing; navigation transitions are a different concern. Nahhasio reuses its own
decoded bitmap and measured bounds rather than copying the upstream graphics capture,
navigation, trailer, or tracking implementations. React remains the reference for badges
and the Browse display drawer.

## Jelly navigation and glass rendering

The [pinned Nuvio Desktop study](https://github.com/NuvioMedia/NuvioDesktop/tree/4e513169e03d1080daf41f80c709a612d9f3cc06)
separates tab targets and accessibility, RTL drag mapping, spring motion and pill drawing
from platform materials. The desktop wrapper supports adaptive labels and a Haze backdrop;
Android combines Haze with a RuntimeShader on eligible devices and has a simpler fallback.
The settings preview compares compact, expanded, adaptive and classic treatments. No
GPLv3 Nuvio code or shader was copied.

- [Haze 2.2.0](https://github.com/chrisbanes/haze/releases/tag/2.2.0), Apache-2.0: the
  source-backed Glass module supports refraction and Android and desktop fallbacks. Its source
  pin uses the same Kotlin and Compose versions as Nahhasio. Use only its core and Glass
  modules for the compact bar. Keep navigation semantics and motion independent of the renderer.
- [AndroidLiquidGlass / Backdrop 2.0.2](https://github.com/Kyant0/AndroidLiquidGlass/tree/2.0.2),
  Apache-2.0: it targets desktop and Apple platforms as well as Android. Its sample composes
  lens, blur, vibrancy, lighting and drag; the library does not ship a ready-made tab bar.
  Keep it as an alternative if Haze fails device or performance acceptance; do not carry both.

Use the [Compose navigation direction](compose-migration.md#adaptive-navigation-direction) for
the placement, motion, and rollout decisions.

## Nuvio Desktop and Nahhasio technology

The refreshed player review used
[Nuvio Desktop `2d7f9d9`](https://github.com/NuvioMedia/NuvioDesktop/tree/2d7f9d981519112e770d02182b1de44d2cb80682)
and [Nuvio Mobile `228e1fa`](https://github.com/NuvioMedia/NuvioMobile/tree/228e1fab929194ae7f3df5273165d080ca9115ee).
The useful desktop patterns are gradient-backed overlay controls, distinct buffered and played
positions, adjacent episode/track actions, and player-specific focus. Adapt those interactions
without copying the app shell, switching engines, or introducing an overlay toolkit.

The upstream snapshots reviewed for the shared player were
[Nuvio Desktop `0beb0ed`](https://github.com/NuvioMedia/NuvioDesktop/tree/0beb0eda89de3a5ec1ab00ce0906fc11db3f6c32)
and [Nuvio Mobile `81e9cc6`](https://github.com/NuvioMedia/NuvioMobile/tree/81e9cc60de41d7b079fb1ce2144205d7ac9c4fc8).
Desktop embeds libmpv into an AWT/X11 host on Linux and uses a separate GTK/WebKit controls overlay.
Mobile's Android Compose host supports ExoPlayer and libmpv. Adapt the engine/surface boundary,
not the overlay or X11 requirement: Nahhasio keeps its Compose RTL controls and uses a single
desktop libmpv player for local and linked files. Feed verified torrent bytes from the existing
Rust engine into the same player when that source is ported. Provider embeds remain a separate
platform surface; do not send embed URLs to the native byte-stream player.

| Area                     | Nuvio Desktop                                                                                                   | Nahhasio                                                                                                                                                    |
| ------------------------ | --------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Desktop UI and packaging | Kotlin Multiplatform with Compose Multiplatform. Gradle builds a desktop JVM app for Linux, macOS, and Windows. | React, TypeScript, TanStack, and UI SDK in a Rust GTK4/libadwaita shell with WebKitGTK. The Linux release ships as a Flatpak.                               |
| Client services          | Gradle declares Coil for image loading, Ktor for networking, and Supabase SDK modules.                          | TanStack Query and the typed native bridge connect the viewer and admin UI to a family-run Rust/Axum service. PostgreSQL owns the catalog and account data. |
| Playback                 | Desktop releases use native libmpv.                                                                             | Native media and torrent paths use libmpv. Provider embeds run on a separate WebKit surface.                                                                |

[Nuvio Desktop source](https://github.com/NuvioMedia/NuvioDesktop) ·
[Gradle dependencies](https://github.com/NuvioMedia/NuvioDesktop/blob/Dev/gradle/libs.versions.toml) ·
[App build](https://github.com/NuvioMedia/NuvioDesktop/blob/Dev/composeApp/build.gradle.kts) ·
[Desktop releases](https://github.com/NuvioMedia/NuvioDesktop/releases) ·
[Nahhasio technology inventory](current-product.md#technology)

Use the navigation and collection interactions as design references for the
[shared UI plan](viewer-plan.md#navigation-and-work). Implement them in the existing viewer
components and review animation on the packaged WebKit client. The shared use of libmpv gives
us a reference for playback controls and diagnostics. Rendering and performance depend on the
host integration and need measurement in Nahhasio. [Linux playback plan](viewer-plan.md#linux-playback-stability)

## What other media apps disclose

- **Bingers** credits TMDB and TheTVDB for movie and show information and artwork. [Bingers catalog data policy](https://bingers.app/privacy#catalog-data)
- **Muvy** credits TMDB and TVDB for titles, cast and artwork. Its privacy policy also names
  Trakt, OMDb and MDBList as movie and TV data sources. Its product page names the rating brands
  it displays. These disclosures identify sources or displayed ratings. The provider contracts,
  field routing, and cache setup remain undisclosed. [Muvy privacy policy](https://muvyapp.com/privacy) · [Muvy product FAQ](https://muvyapp.com/)
- **Jellyfin** documents TMDB, OMDb and local NFO metadata by default, with more providers through
  plugins. Its provider ID workflow gives a useful pattern for matching ambiguous works and
  keeping local curation available. [Jellyfin metadata](https://jellyfin.org/docs/general/server/metadata/) · [Provider identifiers](https://jellyfin.org/docs/general/server/metadata/identifiers/)

## Nuvio and Stremio ideas to adapt

- **Setup wizard and presets.** Xperience, Numax, Duck Tools and NuvioInstant collect configuration
  choices into a guided flow. Give Nahhasio admins a small **Sources and catalogs** screen with
  enable, preview, test and disable. Keep approved sources, locale/region defaults and credentials
  server-owned. A family member may pin an enabled catalog or change their Home layout without
  installing a provider. [NuvioHub setup tools](https://github.com/jollran2005/NuvioHub/blob/main/docs/tools-utilities.md#custom-setup-wizards)
- **Collections and shelf builders.** Kaptain's tools, Nuvio Collections Editor and Arabic
  Stremio LabAR show why collection organization and presentation deserve their own editor.
  Consider a shelf preview with title, filters, cover treatment, and resulting items. A future
  export could include a sanitized layout and query definition with no private entries, manifest
  credentials or account identifiers. Import should preview what can be resolved and what is
  unavailable. Reuse the current plan for account-owned Home and grouped shelves.
  [NuvioHub collections tools](https://github.com/jollran2005/NuvioHub/blob/main/docs/tools-utilities.md#catalogs--collections)
- **Source badges with evidence.** Badger, BetterFormatter, and CrispyFormat show useful compact
  metadata such as resolution, audio, subtitles and release group. Classify normalized
  source facts once and render them in Nahhasio's current UI. Mark **reported**, **inferred**
  or **verified on this file** where the difference matters. Keep Arabic audio or subtitle
  evidence visible and use plain language for fallback choice. [Nuvio import formats](https://nuvio.tv/docs/import-formats)
- **Configuration and status.** AIOManager, NuvioSync and companion uptime dashboards demonstrate
  visibility into configuration. Build a safe catalog/media health view backed by actual
  Nahhasio responses. Show last success, partial coverage, quota or temporary failure, and
  a retry path. Use one bounded operator probe for each capability instead of probing every
  title on every client. [NuvioHub profile tools](https://github.com/jollran2005/NuvioHub/blob/main/docs/tools-utilities.md#profile--account-management) · [NuvioHub status guides](https://github.com/jollran2005/NuvioHub/blob/main/docs/guides.md#status--uptime-dashboards)
- **Device utilities.** NuvioHub lists AFTVnews Downloader, SendFilesToTV, and Android TV optimization
  scripts. Use release download links, a QR link to the official artifact if useful, and
  Android's standard platform tools for test installs. Keep signed APK verification and
  actual remote input in the Android acceptance path. Tizen and other launcher tools remain
  references for later platform decisions. [NuvioHub device tools](https://github.com/jollran2005/NuvioHub/blob/main/docs/tools-utilities.md#device-specific-tools) · [Android Debug Bridge](https://developer.android.com/tools/adb)

## Operator tools

| Tool or family                                   | How to use the idea                                                                                                                                                                                                                                                                                                                                                          |
| ------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **FFmpeg and ffprobe**                           | Already used by the media system. Improve a single probe report for tracks, chapters, codecs and duration. Evaluate preview still extraction and playback compatibility using retained sample media. Store probe evidence once and rerun only after a file identity or requested probe changes. [ffprobe](https://ffmpeg.org/ffprobe.html)                                   |
| **MediaInfo**                                    | Local cross-check for difficult multi-audio, HDR, codec and format metadata. Use as an operator diagnostic when ffprobe results are ambiguous. [MediaInfo](https://mediaarea.net/en/MediaInfo)                                                                                                                                                                               |
| **MKVToolNix**                                   | Local comparison for track labels/defaults, demux or remux and chapters. An app workflow would require an explicit reviewed output, preserved original and track/playback verification. [mkvmerge documentation](https://mkvtoolnix.download/doc/mkvmerge.html)                                                                                                              |
| **Subtitle Edit and ffsubsync**                  | Workstation tools for manual correction, conversion and timing comparisons. Consider a staged synchronize-and-preview action for known media after measuring Arabic, forced, hearing-impaired and styled ASS cases. [Subtitle Edit](https://github.com/SubtitleEdit/subtitleedit) · [ffsubsync](https://github.com/smacke/ffsubsync)                                         |
| **whisper.cpp**                                  | Optional local transcription experiment for media the family controls. Benchmark Arabic and mixed-language audio, output quality, CPU/memory and resource use before proposing a worker. Treat its output as an editable draft. [whisper.cpp](https://github.com/ggml-org/whisper.cpp)                                                                                       |
| **tinyMediaManager and Jellyfin/Kodi-style NFO** | Useful interchange and review references for existing media directories. Consider a bounded, read-only sidecar preview that suggests IDs, edition or episode match, titles and artwork. Reuse Nahhasio's reviewed matching and write flow. [tinyMediaManager](https://www.tinymediamanager.org/docs/) · [NFO format](https://jellyfin.org/docs/general/server/metadata/nfo/) |
| **Shoko and Anime Lists**                        | References for anime season mismatch, combined episodes and specials. Test mapping evidence against existing installment IDs. Keep ambiguous mappings visible instead of rewriting progress or episode order automatically. [Shoko](https://github.com/ShokoAnime/ShokoServer) · [Anime Lists](https://github.com/Anime-Lists/anime-lists/)                                  |
| **Bazarr and the Sonarr/Radarr ecosystem**       | Useful patterns for missing subtitle coverage, manual matching, backlogs and monitored works. Consider a targeted sidecar import before adding another managed service. Preserve Nahhasio's explicit import and acquisition boundaries. [Bazarr](https://github.com/morpheus65535/bazarr)                                                                                    |
| **FileBot and download organizers**              | FileBot's rename preview is a useful design reference, with paid ongoing use. Extend the current reviewed file matching with a filename-to-episode preview, duplicate checks and preserved originals. [FileBot licensing](https://www.filebot.net/purchase.html)                                                                                                             |
| **yt-dlp**                                       | Already part of reviewed YouTube media import. Keep it scoped to the supported operation and measure failures, restart behavior and matched identity. Use the [API register](media-api-register.md) for a possible official trailer/playlist metadata complement. [yt-dlp](https://github.com/yt-dlp/yt-dlp)                                                                 |
| **Transmission, qBittorrent, and rqbit**         | Transfer queue UX, state detail, and optional read-only import interoperability. Keep the current engine for the release path. Compare an alternate engine only after demonstrating a portability or reliability gap. [Transfer interfaces](media-api-register.md#transfer-and-local-automation-interfaces)                                                                  |

## What to try and when

This comparison was recorded against the old internal 0.2.x checkpoints. For current
sequencing and acceptance, use the [roadmap](roadmap.md) and each owning feature plan.

| Phase           | High-value addition or check                                                                                                                                                                                                                                                                                                                        |
| --------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **0.2.1**       | Improve how current source status and audio/subtitle facts are displayed. Reuse the source picker and add a controlled local/linked-file fixture with known tracks and an unavailable-source state.                                                                                                                                                 |
| **0.2.2**       | Expand the same server-owned TMDB integration for prefilled drafts and watchlist-worthy discovery. Compare TVmaze on a small set of airing catalog works, Wikidata on exact/ambiguous Arabic aliases, and use a consistent ffprobe report for file matching. A read-only NFO preview is a useful candidate if staged imports already have sidecars. |
| **0.2.3**       | Trial one controlled Stremio-compatible catalog with a paginated list, an external title, a no-source result, and an admin Add Work draft. Compare official Nuvio or AIOMetadata shapes without relying on public mirror uptime. Try a collection preset using fixtures.                                                                            |
| **0.2.4**       | Verify account restrictions on discovery, exception cases, artwork, and source resolution. Test explicit scope and provider disablement. Rehearse legacy dub and language migration using registered track evidence and recorded mappings.                                                                                                          |
| **0.2.5**       | Keep the phone on the accepted linked-file playback path. Use ADB and signed test artifacts for install, update, log and physical remote checks. Gate optional online sources separately.                                                                                                                                                           |
| **After 0.2.5** | Trial IntroDB with a manual skip button, optional subtitle matching/sync, file-based personal list imports, approved additional catalogs or stream capabilities, and only then time-intensive worker or transfer-engine comparisons.                                                                                                                |

For discovery and playback experiments, keep a film, remake, two-season series, split-season anime,
and special in the fixture set. Include long Arabic names, textless and baked-title posters, no art,
duplicate external IDs, a provider outage and one restricted account. Measure request count and
bytes, time to first visible items, duplicate image fetches and playback startup. Reuse permitted
responses between clients and fetch optional media or metadata when opened. A timeout on an external
catalog should leave the curated Browse and Home available.

For a later catalog or tool evaluation, keep the decision alongside the owning plan. Record the
source URL, shared free eligibility and terms, fixture outcomes, data a client needs, a measurable
gain, and a rollback or disable path.
