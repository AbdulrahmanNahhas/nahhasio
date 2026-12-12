# Nahhasio 0.2.0 feature and technology inventory

This records the released GTK baseline. For the active app and host direction see [project ownership](overview.md#product-ownership).

[Documentation index](../README.md) · [Current behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md) ·
[Feature checklist](features.md) · [Release policy](0.2x-plan.md) ·
[Private tracker](../development/tracker.md)

Source inventory reviewed on 2026-11-29 against the 0.2.0 checkout at `feb334b` and its
working tree. This is a product-level inventory. For specific controls and known limitations use
the linked behavior, API and operations guides. Planned features and installed acceptance are
recorded separately below. For current Compose development evidence and cutover gaps, use the
[Compose migration checkpoint](compose-migration.md#progress-checkpoint).

## Implemented viewer and account features

| Area                           | Implemented in source                                                                                                                                                                                                                                                                                                                          |
| ------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **App shell and settings**     | Arabic RTL navigation with desktop rail, narrow dock, native header and quick-search entry points. Account, Appearance, Playback, Storage, Connection and Support settings. Dark/light/system choice, interface size, device preferences and capability-aware update controls.                                                                 |
| **Server and sign-in**         | Add, test, select and switch saved servers. Trusted HTTPS enrollment, known-server address changes, identity/version checks, email/password login, remembered account picker, optional encrypted native session storage, session renewal, sign-out and account switching.                                                                      |
| **Home**                       | Featured hero, film and episode Continue Watching, recent releases/episodes, next episodes from tracked works, upcoming items, catalog recommendations, planet shelves, awards, studios and contributors. Keyboard navigation and section links. Built-in shelf order is currently fixed.                                                      |
| **Search and Browse**          | Arabic/English title and alias search, scoped quick search with entity results and previews, paginated works/installments, advanced facets, sort and grouping, poster/banner/logo/table views and device-local display and filter preferences by server/account.                                                                               |
| **Directories and discovery**  | Episodes directory, release calendar and timeline with upcoming and undated views, people and studios with linked works, Planets directory and member works, awards directory and year archives, music themes and trailers.                                                                                                                    |
| **Work details**               | Film, series and collection views with synopsis, credits, relations, awards, release and language information, installment and episode navigation, editorial scores, recommendations, a parental guide with three stored risks, and contextual playback and save actions.                                                                      |
| **Tracking and profile**       | Account-specific progress, resume, next targets, manual watched/unwatched, favorites, profile and avatar editing, password changes and profile activity. Personal activity reads and actions depend on ownership.                                                                                                                              |
| **Family discussion**          | Work-level comments, replies, edits and hide/delete controls, a personal review per work with a score, spoiler concealment and shared discussion between Work and Watch.                                                                                                                                                                       |
| **Watch and playback**         | Native mpv for local and authorized managed server/device files, seeking, speed, audio/subtitle tracks, manual subtitle files, timing/style settings and fullscreen. Contextual episode and source selection, provider embeds, configured native torrent discovery and a separate direct English-dub anime flow. Provider availability varies. |
| **Subtitles**                  | Configured OpenSubtitles search and explicit download, with server-owned credentials and native application. Retained episode/movie subtitle choice is scoped by server/account and catalog identity.                                                                                                                                          |
| **Device and offline library** | Saved work snapshots with artwork/metadata, offline search and browse, device-video playback, download queue, status and storage, retry and recovery actions, explicit file deletion and torrent-cache cleanup. Queue authorized progress/watched changes for synchronization. Save work and video transfer are separate actions.              |

Use the [desktop behavior guide](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md) for page-level controls, the
[streaming guide](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/streaming.md) for source policy and native limits, and the
[API schema](../../packages/api-contract/openapi.json) for the supported HTTP boundary. The
localhost browser adapter supports development and selected browser playback paths. GTK,
native file operations, and bundled playback require their own verification.

## Implemented catalog, admin, and server features

| Area                             | Implemented in source                                                                                                                                                                                                                                                                                                              |
| -------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Catalog model**                | Works, installments, episodes, aliases, trivia, credits, languages, vocabulary, external IDs, relationships, awards, editorial scores, warnings and classification. Stable UUIDs and separate public/private and workflow states.                                                                                                  |
| **Work editing**                 | Admin Works search and paginated table/poster selection, create and full edit, multi-record field/structure selection, CodeMirror JSON import/export and reference help, transaction-backed review/save with actor and revision checks, draft protection and audit/revision snapshots.                                             |
| **People, studios, and credits** | Identity and alias editing, portraits/logos, contribution language, roles, ordering and primary status, work linkage, JSON review, guarded deletion and audit records.                                                                                                                                                             |
| **Planets and awards**           | Planets definitions, artwork/presentation and reviewed bulk membership moves. Awards definitions and nomination/winner records, with public archives grouped by year, ceremony or category where exposed.                                                                                                                          |
| **Images**                       | Image library with bounded list/search, type and file health filters, upload/hash deduplication, assignment and primary selection, replace/unlink and guarded deletion. Work/part image selection, TMDB/Fanart/AniList lookup where configured/applicable, episode image batches, registered stills, thumbnails and caching.       |
| **Managed media**                | Linked stored files delivered through authenticated byte ranges, file/track and coverage inventory, staged resumable uploads, reviewed existing-folder and YouTube imports, worker jobs, matching/probe and sidecars, reassignment, trash/restore and guarded purge. Explicit server acquisition and client playback are separate. |
| **Admin operations**             | Overview with catalog counts/gaps and activity, account/devices/access inspection, bounded data inspection where exposed, provider settings and status, media actions, backup/restore and update controls. Some accounts, invitation, policy and advanced revision actions are inspection or disabled controls only.               |
| **Catalog operator**             | Direct PostgreSQL Rust CLI for typed reads, reports, work documents, reference and artwork commands and explicit migrations. The authenticated HTTPS editor already supports routine allowed work operations. A dedicated scoped HTTPS CLI remains planned.                                                                        |
| **Deployment and recovery**      | Rootless Fedora Atomic/Podman Quadlets, signed server and Flatpak release flow, coordinated host-tool updates, compatible backup/update flow, reviewed schema activation/restore, readiness and rollback, scheduled backups and host-managed update policy, explicit Flatpak portal updates and Software fallback.                 |
| **Website**                      | Independent static product site with guides, gallery, and release highlights. The former web catalog dashboard is retired (historical). This 0.2.0 baseline predates the [new admin-only website decision](overview.md#product-ownership). The delivered server and clients run independently of the website.                      |

Use [admin coverage](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#administration-coverage),
[database service ownership](../catalog/service-ownership.md),
[verification](../development/testing.md#direct-server-media), and
[deployment](../operations/deployment.md) to distinguish available routes, generic
inspection, supported actions and tested recovery.

## Technology

| Layer                  | Current stack                                                                                                                                                                            |
| ---------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Linux shell            | Rust 2024, GTK4, libadwaita, WebKitGTK 6, native resource/IPC bridge, authenticated reqwest/rustls transport and desktop portals.                                                        |
| Shared UI              | React 19, TypeScript, Vite, TanStack Router and Query, Tailwind CSS 4, shadcn/Base UI Maia/Mist and UI SDK React/Core. Zod contracts, CodeMirror for JSON and Recharts for insights.     |
| Server and catalog     | Rust, Axum, Tokio, SQLx, PostgreSQL 17 or newer with `pg_trgm`, shared catalog/editor services, generated OpenAPI client types, one Drizzle migration journal.                           |
| Playback and transfers | libmpv, WebKit/GStreamer for supported web playback, libtorrent via Rust/C++ bindings, SQLite-backed transfer bookkeeping, and server FFmpeg/ffprobe and yt-dlp for enabled media tasks. |
| Website                | React rendered during a Node build with Marked, esbuild and Tailwind. Static assets and a small client script.                                                                           |
| Tooling and delivery   | Cargo, Node 24 and pnpm 12, Nix/devenv, Playwright/Chromium, Vitest, Rust and PostgreSQL integration tests, GitHub Actions, Flatpak, Fedora Atomic and rootless Podman.                  |
| Planned Android        | Shared Kotlin Multiplatform and Compose, generated Kotlin OpenAPI and Media3 ExoPlayer. Phone first, with TV separately accepted.                                                        |

The [Compose project](../../apps/client/README.md) is a Linux development preview, not the
installed replacement. It includes verified library connections, inline email sign-in,
server-backed Home and Browse, Work and episode navigation, watched marking, and local,
linked and catalog torrent playback through libmpv. See the
[migration checkpoint](compose-migration.md#progress-checkpoint) for tested scope and cutover gaps.

See [Rust workspace](../../Cargo.toml), [UI dependencies](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/package.json),
[development environment](../../devenv.nix), [architecture](../desktop/architecture.md), and
[Android plan](android.md). Version ranges in manifests describe source requirements.

## Migration history and next changes

| Active migration                                                                         | What it does                                                                                                                                                                       |
| ---------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [0000 current catalog](../../packages/database/drizzle/0000_current_catalog.sql)         | Consolidated PostgreSQL baseline. New empty installs apply it. The existing catalog adopted its ledger entry after comparison, preserving data and identities.                     |
| [0001 remembered sessions](../../packages/database/drizzle/0001_remembered_sessions.sql) | Adds renewal credential hashes, installation linkage, timestamps and validity constraints to existing sessions.                                                                    |
| [0002 editorial languages](../../packages/database/drizzle/0002_editorial_languages.sql) | Adds work-level defaults, nullable installment language overrides and work-level language lookup. Seeds editorial defaults from existing evidence while retaining legacy dub data. |

[The journal](../../packages/database/drizzle/meta/_journal.json) is authoritative. The last
recorded family server preflight and post-update check showed all three applied and zero pending.
The [migration baseline](../catalog/migration-baseline.md) describes the retired history and
verified adoption.

| Planned checkpoint | Data or contract work                                                                                                                                                                                                              |
| ------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **0.2.1**          | Add the fourth risk dimension with legacy unknown/unassessed handling and installment override semantics. Reuse existing release dates and status until verified gaps require a schema change.                                     |
| **0.2.2**          | Reuse the work document and audit model for provider provenance and schedule proposals. Add credential or job state only for the operator and refresh workflows that require it.                                                   |
| **0.2.3**          | Persist account Home sections and saved queries. Reuse existing collection/tracking models where they fit and introduce an external account identity only where catalog IDs cannot represent it.                                   |
| **0.2.4**          | Implement enforceable account grants and classification filters. Backfill and reconcile legacy dubbing, update active readers and writers, and review other retirement candidates. Rehearse the upgrade and mixed-version clients. |
| **0.2.5**          | Target the verified server schema and capability contract for Android. No separate Android catalog engine or second migration ledger is planned.                                                                                   |

Use the [pre-Android migration plan](../catalog/pre-android-migration.md) for dispositions and
the [delivery plan](0.2x-plan.md) for sequence. PostgreSQL remains the catalog engine for these
phases. Every migration is explicit and uses the same journal.

## Recorded acceptance and outstanding scope

The [2026-11-28 installed checkpoint](../operations/family-server.md#numbered-020-upgrade--2026-11-28)
records the signed 0.2.0 update, preserved identity, trusted HTTPS readiness, backup/rehearsal
evidence, and a native bridge smoke check. Graphical sign-in, playback and the installed Flatpak
update portal remained pending in that record. Reboot, independent recovery, live providers,
and per-platform behavior need their own evidence.

The reported torrent black video and Fedora fullscreen-only playback are tracked in the
[Linux playback plan](viewer-plan.md#linux-playback-stability) with separate reproduction and
acceptance steps.

Major planned items are navigation placement and compact modes, the fourth stored risk,
provider-assisted initial catalog drafts and schedule refresh, scoped operator CLI, separate
account-synced My Library/Home, external tracking and Direct Watch, server-enforced restricted
catalogs, private remote browsing, and Android. See the
[release policy](0.2x-plan.md) and [active roadmap](roadmap.md) for scope.
