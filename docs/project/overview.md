# Nahhasio project guide

[Documentation index](../README.md) · [Architecture](../desktop/architecture.md) · [Roadmap](roadmap.md)

This guide owns product decisions. See [Deployment](../operations/deployment.md) for delivery procedure and
[Operations](../operations/runbook.md) for the latest recorded checkpoint, not live status.

## Product ownership

Compose is the Arabic-first Nahhasio app on Linux, with separate Android and TV acceptance.
It owns viewer journeys and contextual Artwork Studio. The [desktop follow-up](desktop-follow-up.md)
records broader catalog tools and their pending acceptance. The previous GTK/React app and static
site are retired from active source. Published versions remain available for recovery.

Native NixOS hosting is the next deployment target: run the Rust API and media worker as native
services against PostgreSQL. Preserve the existing identities and Drizzle ledger. Keep secrets
outside the Nix store and rehearse backup, restore and rollback before moving the installed host.

Use the authenticated HTTP API and local Rust operator CLI for administration today. Build a scoped
operator MCP or equivalent over those operations: bounded reads, reviewed and audited writes, and
separate approval for destructive catalog or host actions. Database and provider credentials
stay with the trusted operator/server. Local SQL access does not imply a remote SQL console.

The future dashboard will be a new lightweight UI SDK application. Svelte is a candidate.
There is no separate web viewer. See the [admin plan](catalog-admin-plan.md#admin-website-cutover).

## Family use and ownership

- Initial access is on the home network, often on the server PC connected to the TV. Public
  access/VPN, advanced family profiles and [private remote browsing](account-access-plan.md) are
  future work.
- Initial accounts are administrator and family user. Keep account, viewing profile, device,
  server identity and library policy distinct.
- PostgreSQL owns catalog records, identities, links, editorial notes/scores, permissions and
  personal tracking. The server owns artwork and private provider configuration.
- The native client owns sessions, server trust, device storage, saved snapshots and queued
  personal updates.
- Preserve the reviewed Arabic/RTL design. New features use existing tokens and components.
- English audio with Arabic subtitles is the usual preference; Arabic dub and other available
  tracks remain selectable. Approximately 70 works have supplied Arabic-dubbed files.

## Separate media workflows

**Save work** retains authorized metadata/artwork and source identities on a device. It never
starts a video download. **Download to device** retains device-owned video. **Download to server**
is an explicit acquisition job that retains server media. **Play** selects an available source.
These actions have distinct state, ownership and recovery rules.

Compose uses a short-lived, authorized transfer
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

The [HTTPS operator guide](../operations/catalog-operator.md) documents authorized catalog editing.
The [direct-database operator CLI](../development/getting-started.md#direct-database-operator-cli)
provides explicit host-side access. Provider credentials remain server-owned. Startup never
migrates or seeds; schema and PostgreSQL major upgrades are explicit maintenance.

## Working guides

- [Development](../development/getting-started.md): commands, architecture and storage boundaries.
- [Client architecture](../desktop/architecture.md): Compose, device state, server and playback boundaries.
- [Client behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md): historical GTK administration/viewer baseline.
- [Testing](../development/testing.md): isolated checks and acceptance limits.
- [Operations](../operations/runbook.md): runtime configuration, trust and recovery.
- [Deployment](../operations/deployment.md): hosting sequence and remaining acceptance.
- [Historical GTK inventory](current-product.md): features in the published 0.2.0 baseline.
- [Roadmap and release policy](roadmap.md): delivery order and tracker entry points.
