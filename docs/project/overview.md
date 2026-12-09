# Nahhasio project guide

[Documentation index](../README.md) · [Architecture](../desktop/architecture.md) · [Roadmap](roadmap.md)

This guide owns product decisions. See [Deployment](../operations/deployment.md) for delivery procedure and
[Operations](../operations/runbook.md) for the latest recorded checkpoint, not live status.

## Product ownership

**Decision (2026-12-04):** Compose owns all regular user-facing workflows on Linux, Android,
and Android TV. `apps/website` will become the authenticated, admin-only dashboard. The Rust
server and PostgreSQL are shared by both. There will be no separate web viewer.

**Artwork Studio exception (2026-12-06):** Compose owns contextual artwork editing for authorized
administrators, including an artwork gallery entered from the Studio. The server continues to own
provider integrations, imports, authorization, and reviewed writes. Comprehensive administration
remains in the admin website. This exception does not move metadata, account, or server
administration into Compose.

Complete and accept the Compose viewer migration **before implementing the admin website**.
Until the website is accepted, keep the current GTK/React administration workflows, dependencies,
authenticated API, fixtures and operating path available. Retire only workflows with an accepted
replacement; preserve catalog identities, account data, tracking, artwork and device state.
[Delivery gates](0.2x-plan.md) · [Administration plan](catalog-admin-plan.md#admin-website-cutover)

## Product and current release

Nahhasio is an Arabic-first private family catalog, artwork and tracking system with a Linux
viewing and administration client. The current source milestone is [0.2.0](../releases/0.2.0.md). Catalog identities and
editorial data are the foundation; a work can exist without any available video.

The home server targets Fedora Atomic/Silverblue with rootless Podman Quadlets and PostgreSQL.
The GTK4/libadwaita/WebKitGTK/libmpv client ships as Flatpak. React/Vite/TypeScript provides its
interface, with TanStack Router/Query and official shadcn Base UI Maia/Mist components. The
installed server and operator CLI are Rust-only. Node/pnpm and Nix/devenv are development/build
tools. The [website checkout](../../apps/website/README.md) still contains the static product site;
it is not an admin deployment. The 0.2.0 Linux Flatpak includes both viewing and administration.
The [0.2.x delivery plan](0.2x-plan.md) covers viewer and admin improvements.
The [Compose migration](compose-migration.md) defines the replacement client for Linux and mobile.
The [Android phone app](android.md) targets 0.2.5 as a signed APK on GitHub Releases. Android TV
is an optional target for the same milestone.

The current release covers rootless hosting, coordinated backup/restore, catalog transfer,
independent laptop development, signed server/Flatpak delivery and app maintenance controls.
The direct-media checkpoint replaces the former Jellyfin integration. Publishing a build or
updating an installation is not the same as verifying recovery, reboot or playback. See the
[family-server handoff](../operations/family-server.md) for dated installed evidence and [Testing](../development/testing.md)
for the acceptance procedure.

## Family use and ownership

- Initial access is on the home network, often on the server PC connected to the TV. Public
  access/VPN, advanced family profiles and [private remote browsing](account-access-plan.md) are
  future work.
- Initial accounts are administrator and family user. Keep account, viewing profile, device,
  server identity and library policy distinct.
- PostgreSQL owns catalog records, identities, links, editorial notes/scores, permissions and
  personal tracking. The server owns artwork and private provider configuration.
- The native client owns sessions, server trust, device storage, saved snapshots and queued
  personal updates. The React interface uses the typed native bridge and contains no credentials.
- Preserve the reviewed Arabic/RTL design. New features use existing tokens and components.
- English audio with Arabic subtitles is the usual preference; Arabic dub and other available
  tracks remain selectable. Approximately 70 works have supplied Arabic-dubbed files.

## Separate media workflows

**Save work** retains authorized metadata/artwork and source identities on a device. It never
starts a video download. **Download to device** retains device-owned video. **Download to server**
is an explicit acquisition job that retains server media. **Play** selects an available source.
These actions have distinct state, ownership and recovery rules.

Legacy GTK torrent playback runs on the device. Compose uses a short-lived, authorized transfer
on the server and decodes the original bytes on the device. Play does not retain server media
or create a download job. Whole-work files-only policy suppresses torrent actions; there are
no per-part/episode overrides initially. Existing files enter an explicit reviewed import. Same-filesystem moves avoid copying video;
copy is optional, and uploads always preserve the device original. Imported files use managed
roots under `~/Nahhasio`; source names are normalized only after episode identity is reviewed.

Stored media is delivered by Nahhasio with authenticated byte-range requests, through a
native-only relay to mpv. Jellyfin is retired. Server copies are allowed for any work; files-only
is a separate whole-work restriction on internet sources. No transcoding, remote-home access
or generic URL downloader ships in this media workflow. Durable server acquisition remains an
explicit admin operation, separate from a playback lease.

Admin imports support existing server folders, resumable native-picked uploads, and reviewed
YouTube videos/playlists. A separate rootless worker owns acquisition, probing and publication.
Only existing works are targets; missing parts/episodes use the existing review/save editor.
Deleting video preserves catalog/tracking and uses seven-day trash, with explicit purge.

Saved browsing and downloaded files work without the home server. Online source resolution
still needs internet. Server/account-scoped offline mutations are progress and watched/unwatched
only; reconnect synchronization must preserve ownership and resolve conflicts. Cached metadata
is not permission to expose secrets or infer that a device has complete files.

## Catalog rules

Draft and published works are visible to family accounts when public. Draft marks editorial
revision work for administrators; it is not a privacy setting. Private works remain restricted,
and archived/in-review/approved records retain their existing visibility rules.

Editorial language badges have a work default and nullable installment overrides. Each installment
shows its effective languages; the work page shows the union. They do not set viewing/audio/source
preferences. Legacy dub languages and notes remain whole-work records pending the
[pre-Android migration](../catalog/pre-android-migration.md); contributions can identify
dubbing studios and credit languages. Each work has at most one planet. Trailers use validated YouTube IDs. Episode
stills are registered server artwork attached to episode UUIDs. Do not introduce edition systems,
alternate episode listings or extra availability labels.

Keep Save work, favorites, source selection and download state distinct. Existing schema concepts
must be inspected before adding replacements. See [DATABASE](../catalog/database.md) and [BASELINE](../catalog/migration-baseline.md).

## Administration and delivery

Administration lives in the Linux client. Permissions are enforced by server services; a table
inspector or placeholder page does not establish mutation/job support. Provider keys stay
server-owned, write-only through settings, with masked status responses.

Server updates use verified artifacts, compatibility checks, recovery checkpoints and health
rollback. The app requests self-updates through Flatpak; Software handles fallback and the host
still owns automatic-update policy. Startup never
migrates or seeds; schema and PostgreSQL major upgrades are explicit maintenance.

The [HTTPS operator guide](../operations/catalog-operator.md) routes routine authorized
catalog editing through the existing server editor. The scoped remote CLI is planned for 0.2.2.
The direct-database Rust CLI remains available for local development and explicit host maintenance.

## Working guides

- [Development](../development/getting-started.md): commands, architecture and storage boundaries.
- [Client architecture](../desktop/architecture.md): reusable core, adapters and future repository/build boundaries.
- [Client behavior](../desktop/behavior.md): reviewed administration/viewer behavior.
- [Testing](../development/testing.md): isolated checks and acceptance limits.
- [Operations](../operations/runbook.md): runtime configuration, trust and recovery.
- [Deployment](../operations/deployment.md): hosting sequence and remaining acceptance.
- [Current product inventory](current-product.md): implemented features, technology and migrations.
- [Feature checklist](features.md) and [roadmap](roadmap.md): release candidates and unassigned work.
