# Database, catalog and media ownership

[Documentation index](../README.md) · [Development](../development/getting-started.md) · [Migration baseline](migration-baseline.md)

The database/catalog, images and tracking are Nahhasio's primary product. Playback, source
selection, server retention, device downloads and saved metadata build on stable catalog IDs.
Read [PROJECT](../project/overview.md) for intent and [ROADMAP](../project/roadmap.md) for current/future tasks.

## Schema and inspection

The active schema is defined in `packages/database` and the sole migration history in
`packages/database/drizzle`. The [current baseline](migration-baseline.md) preserves the catalog and its
ledger. Historical row counts are in Git; use explicit read-only CLI inspection for current counts.
[Schema service ownership](service-ownership.md) maps the tables to their consumers. A basic table
view does not imply implemented writes, jobs or stored-media delivery.

## Existing concepts to reuse

- Catalog: titles, aliases/trivia, installments/episodes, scores, vocabularies/labels, credits,
  people/studios, planets, relationships, awards, provider identities and source evidence.
- Tracking/social: account playback/title states, view history, preferences, follows, collections,
  reviews/comments/reactions, notifications and optional family activity records.
- Access: accounts, authentication/session records, capabilities and existing restriction/policy
  tables. Initial product use is an admin account and a family user, not new profile machinery.
- Administration: audit logs, editorial revisions, jobs and saved views.
- Media: artwork and assignments, managed files and tracks, and device-download records.
  Jellyfin link tables remain as historical data and are available to inspection.

Do not rebuild these concepts or remove populated tables because Alpha initially uses fewer
features. Inspect ownership/links and define migrations before adding duplicates or deleting data.

## Actual inspected definitions

`installments.status` records the release state of a season, film or special. Browse and Catalog
derive a work-level status from known installments. `titles.workflow_status` tracks editorial
workflow, while `titles.is_private` controls privacy. See
[release status and catalog readiness](../project/airing-plan.md#release-status-and-catalog-readiness).

`account_title_states` already has `is_favorite`, `personal_rating`, `notes` and `saved_offline`.
A saved flag is account-level intent, not a video download or a proof of per-device cached files.

`account_playback_states` already has work-part/episode ownership, position/duration, played state,
manual completion, timestamps and subtitle offset. Initial offline mutations are progress and watched/unwatched only; ratings/notes edits are not
offline mutations. Queued updates need an explicit conflict/idempotency policy; the current columns do not establish accepted synchronization.

`account_preferences` has preferred/allowed audio, subtitle mode, track switching and autoplay
alongside presentation settings. Use existing preferences where suitable; do not equate catalog
language, audio language and subtitle language.

`media_files` links files to installments/episodes and records path/duration/probe metadata.
`media_tracks` describes tracks. File paths/locations, variants and missing-file recovery need
source-aware ownership; record existence is not proof that bytes are available.

`account_downloads` records account, part/episode, device identity, path, size and state. Device
files and their actual readiness remain device-owned; this table is not a server-library job queue.

`media_assets` stores hash/path/MIME/size/dimensions/focal position and variant parent; assignments
link assets to owners/roles. Keep asset identities while moving artwork storage to the server.
Image variants are not a reason to create another independent artwork identity history.

Jellyfin mappings are historical records. `background_jobs` and `editorial_revisions` support
specific services. See [service ownership](service-ownership.md) for current consumers and
[pre-Android migration](pre-android-migration.md) for planned legacy dubbing and schema review.

## Three storage owners and an explicit source policy

1. PostgreSQL: canonical catalog/links/permissions/personal state and server records.
2. Home-server filesystem: durable library videos, artwork and server-side subtitles/staging.
3. Client storage: saved-work snapshots/artwork/source identities, downloaded video and queued
   offline tracking. Keep these scoped to server/account and independent of server availability.

A work can exist without video. The whole work can allow torrent playback or be intentionally
files-only; no part/episode overrides initially. No results/peers is a different temporary state. Download-to-server creates a verified library file;
Download-to-device creates a device copy; Save work creates a metadata/artwork snapshot.

Torrent streaming runs on the client only. The server acquires/retains a torrent file only after
an explicit Download to server request; it does not offer server-side torrent streaming.
Saved works can resolve/play permitted torrents with internet even when the server is unreachable. With no
internet, only local downloaded media plays. Cached provider URLs may expire; retain identities
and re-resolve sources. Do not expose credentials in snapshots or assume server-login availability
is required to browse data already saved on the device.

## Inspection, migration and cutover

```sh
./bin/nahhasio schema
./bin/nahhasio schema account_title_states
./bin/nahhasio schema media_assets
./bin/nahhasio stats
```

Use the nahhasio-db skill. Routine authorized family edits start with the
[HTTPS catalog editor](../operations/catalog-operator.md). Raw CLI SQL is read-only by default. Do not export session/password
rows or log secrets during inspection. PostgreSQL is canonical; the sole schema history is
`packages/database/drizzle/`.

Before moving the live database/artwork: independent backups, checksum/restore verification,
counts/content/constraint checks, artwork containment/link checks, then approved cutover.
Change configured storage roots rather than casually rewriting stable asset IDs and every path.
Preserve scores/notes/history/account links while implementing or reorganizing media services.

## Personalized catalog snapshots

After an authorized live catalog addition, edit or deletion, refresh the ignored
`catalog-lists/` snapshots with `devenv shell -- python3 bin/refresh-catalog-lists`. Use the
`family` viewing account for watch history. The local `catalog-lists/README.md` describes
the categories and columns. Family viewing changes also need an explicit refresh.

The generator prompts for admin credentials. An agent with an authorized session can supply
`--session-file <private temporary session file>`, then log out and remove its temporary file.
If the server or login is unavailable, retain the previous snapshots and report the pending
refresh. Keep these lists private unless the user explicitly authorizes sharing.
