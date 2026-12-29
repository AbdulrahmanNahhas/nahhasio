# Catalog migration and compatibility before Android

[Release policy](../project/roadmap.md) · [Migration baseline](migration-baseline.md) ·
[Service ownership](service-ownership.md) · [Database guide](database.md)

Complete a catalog cleanup and compatibility checkpoint before the first supported Android release. It decides
what to migrate, implement, retain or retire. Evidence comes from source consumers, dependency
inspection and a disposable restored database. No change to the live catalog is implied.

## Legacy dubbing and languages

The schema still stores `titles.dub_languages` and `titles.dubbing_notes`. They are carried
by work projections and editor documents. The Work UI still shows dubbing detail and legacy
filter links, and the editor reads old dub data as a fallback when editorial languages are absent.
The newer [editorial language migration](../../crates/catalog-core/migrations/0002_editorial_languages.sql)
adds work languages, installment overrides and contribution languages. These have distinct
semantics from actual audio/video tracks and playback policy. Trace the current
[work editor](../../crates/catalog-core/src/editor/work.rs),
[viewer projection](../../apps/watch/server/src/catalog/queries.rs), and
[Browse filter](../../apps/watch/server/src/catalog/browse.rs) through their contracts and clients.

1. Produce a coverage report with work and installment IDs for empty, duplicated, conflicting
   and legacy-only evidence. Compare the old dub values and notes with work and installment
   language settings, credited dub organizations, provider IDs, and actual registered tracks
   where relevant. Keep private evidence and counts with the authorized target.
2. Choose the canonical destination for each kind of data. Work/part badges describe editorial
   languages, contributions describe credited roles and languages, track rows describe a real
   video, and free-text dubbing notes can contain unique history worth preserving. Preserve
   scope and provenance. A title-level legacy language is insufficient to infer every season,
   a specific dub studio, an audio track, or a files-only rule.
3. Backfill the unambiguous rows first in a reviewed, repeatable operation. Keep uncertain
   works in a review report and preserve notes, existing overrides, and edited values.
   Transition Work, Watch, Browse chips/filters, JSON imports/exports, CLI, and saved snapshots.
   Where old saved filters cannot map without changing meaning, retain a compatibility reader
   or prompt to review the filter. Rehearse upgrade and rerun behavior on a disposable restore.
4. Switch read and write paths after comparison, then retire duplicate fields only after
   checking supported clients, import/restore paths, and recovery. Keep compatibility that
   still has a named consumer and an exit condition. Preserve UUIDs, artwork assignments,
   media links, source policy, editorial decisions and watch history.

## Review remaining schema ownership

| Candidate                                       | Evidence and next disposition                                                                                                                                                                                                           |
| ----------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Historical Jellyfin records                     | Current stored media uses the Nahhasio inventory. Check any referenced IDs, media fields, recovery workflows, admin inspection and exports. Archive or retire confirmed historical records through an explicit change.                  |
| Access, invitations and account rules           | Several tables have inspection without full enforcement. Reuse the tables with planned owners in [family access](../project/account-access-plan.md), or record why a specific unused alternative should be retired.                     |
| Lists, follows, saved views and notifications   | Compare actual read/write routes with the requirements for My Library, account Home, and airing. Reuse supported records where semantics and scope match. Give remaining placeholders a decision and owner before expanding the schema. |
| Family events, recommendations and reactions    | Check account activity, visibility and authorized write paths before deciding whether to keep, implement a focused feature, or retire. An inspection row alone is insufficient evidence either way.                                     |
| Old compatibility fields and dev/recovery paths | Check OpenAPI, generated Compose models, Rust operator tools, importer fixtures, Nix/package workflows and existing backups. A recovery-only consumer is a documented reason to retain a reader even after UI migration.         |

For each candidate record the owner, runtime reader/writer, relationship constraints, row coverage,
decision, replacement and verification. Keep actionable tasks with the [private tracker](../development/tracker.md).
Inspect media and artwork on the correct target. Table emptiness or absence from the UI alone
is insufficient to justify removal.

## Catalog readiness checks

- Exercise a restored pre-change copy with the sole Drizzle ledger and supported old/new
  clients. Validate IDs, row/relationship coverage, artwork paths and hash inventories,
  tracking, notes, settings, and release/show matching before and after the approved migration.
- Keep the protected source backup and a tested recovery path. Report unresolved data and any
  retained compatibility explicitly. Never rewrite applied migration files. Keep startup
  independent of migration, import and cleanup.
- Prioritize work needed by Android's supported catalog and tracking contract. A schema item
  kept for a specific owner or recovery need can pass this checkpoint with a recorded
  disposition. Complete verified migration for legacy paths that the first Android app would
  otherwise have to carry.
