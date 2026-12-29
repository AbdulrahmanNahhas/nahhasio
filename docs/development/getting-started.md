# Development guide

[Documentation index](../README.md) · [Verification](testing.md)

## Repository map

| Path                                                                          | Responsibility                                                        |
| ----------------------------------------------------------------------------- | --------------------------------------------------------------------- |
| [apps/watch/client](../project/rune-migration.md#rune-development), crates/ui | Rune Watch client and shared Nahhas design system/gallery             |
| [apps/watch/compose](../../apps/watch/compose/README.md)                      | Compose reference on Linux and opt-in Android                         |
| apps/watch/server                                                             | Watch Rust API, authorization, HTTP media and media worker            |
| crates/catalog-core, crates/cli                                               | Shared operations and direct-database operator binary                 |
| crates/media-transfer, crates/torrent-sources                                 | Server-owned torrent playback and provider requests                   |
| apps/watch/api                                                         | Versioned OpenAPI contract and compatibility check                   |
| crates/catalog-core/migrations                                                     | Versioned PostgreSQL migrations and historical ledger metadata       |
| packaging                                                                     | Compose test Flatpak, server packaging and installed-release recovery |

## Run/build

```sh
devenv up
# In a separate terminal:
devenv shell -- nahhas-rune watch
# Compose regression reference:
devenv --profile compose shell -- nahhasio-compose-local
```

PostgreSQL listens on 23102, the Rust API on 23103, and the media worker follows the API.
Only the guarded development launcher bootstraps the local catalog. New catalogs start without
works; `admin@demo.local` and `friend@demo.local` initially use `demo12345`. Passwords and catalog
data persist. The database is in `.devenv/state/development-postgres` and server files live under
`data/development-local/demo/`. With development PostgreSQL already running and the API stopped,
`devenv shell -- bash bin/nahhasio-dev-server --existing` requires the development identity and
skips migrations and seeding. Use `http://127.0.0.1:23103` in Watch. For UI iteration see
[Rune development](../project/rune-migration.md#rune-development) and [Compose Hot Reload](compose-hot-reload.md).

## Environment configuration

See [`.env.example`](../../.env.example) for private local overrides and the
[operations runbook](../operations/runbook.md) for server configuration. Cargo builds Watch,
the server and the operator CLI. Gradle generates the Compose reference models from OpenAPI.

## Direct-database operator CLI

Build with `devenv shell -- cargo build --locked -p nahhasio-cli`; the executable is
`target/debug/nahhasio`. It runs outside the checkout. To install a
release binary on the operator's PATH, use `cargo install --locked --path crates/cli` in the
development environment. `DATABASE_URL` is required; no database is implicitly selected.

Implemented: health, live schema/enums, generic resource list/get/create/update/delete,
name/alias/foreign-key resolution, typed filters, bounded pages, row-count statistics, single
result-producing SQL statements and explicit migration manifest/status/apply. Outputs include
compact tables, JSON, NDJSON and CSV. Writes require `--write` or `--dry-run`; multiple matching
rows additionally require `--yes` to commit. Dry runs execute constraints/audits and roll back.
Mutations use serializable transactions; audit failure prevents commit. Authentication/audit
tables and secret fields require dedicated operations rather than generic edits. Schema/table output masks
known secret fields; database errors expose SQLSTATE rather than sensitive record diagnostics.
The CLI remains a trusted local operator tool with direct database credentials, not a client API.

`sql` accepts one SELECT or a data-modifying statement with RETURNING. The result CTE prevents
transaction-control/multiple statements from escaping rollback; DDL belongs to explicit migration
execution. SQL results and generic pages are capped at 500 rows. `stats` supports the ten catalog report presets and typed group-by/metrics using the same
filters as ordinary reads. Reports are bounded; JSON aggregate values are numbers. The native CLI also supports `work schema`,
`work template`, `work export <reference>` and `work apply --file document.json --mode merge|replace`
with `--dry-run` or `--write`; `--create-only` refuses an existing work. Merge preserves omitted
list members; replace reconciles supplied lists. Neither mode silently creates missing vocabulary or people; the explicit operator-only
`--create-missing` flag may create those references inside the same transaction. Installment
removal remains blocked pending a separate dependency review. Inputs also accept a positional
file or `--input-json`; the older inline `--json <document>` form is normalized to input JSON.
`editor <operation> --file input.json` shares People/Studios, work, artwork/provider and reference
contracts with the server. Editor audit identity requires `NAHHASIO_CLI_ACTOR`; ticket-based editor
review/save additionally needs the same private 32-byte hex `NAHHASIO_EDITOR_SECRET` across commands.
Server tickets instead use a process-local random key and expire after 15 minutes. Do not print
these environment values. The public `bin/nahhasio` and workspace scripts invoke the
compiled Rust tool with an explicitly selected database. Build the debug binary first;
`NAHHASIO_CLI_BIN` selects another installed/release binary. `help --json` describes commands and
flags; `schema --resources` lists resource aliases. `work template/schema` and help need no database.
`media ingest <file-or-approved-provider-url>`, `media assign <asset>` and `media purge` share server
artwork guards. Media commands require `--write`/`--dry-run`; purge commits additionally need
`--yes` and retain physical files for recovery. Dry runs roll back database changes but may leave
recoverable orphan image bytes. Actor references resolve by UUID, slug or display name.
The [verification suite](testing.md#rust-cli-and-migration-acceptance) checks work exports and
reports against expected results captured from the previous reference implementation.

Migrations embed the sole `crates/catalog-core/migrations/` history in the binary, compare applied
hashes/timestamps, refuse gaps/unknown/newer histories and unjournalled nonempty databases, and
use the existing `(23103,1000)` PostgreSQL maintenance lock. No `_sqlx_migrations` ledger is added.
They run only through `nahhasio migrate apply --dry-run` or `--write`, never application startup.
The server shares database connection setup, schema discovery and redaction with this library.
All six Planets operations now use `crates/catalog-core/src/planets.rs` through the existing
authenticated editor endpoint. Definitions and membership edits retain stale-revision checks,
dependency/deletion guards, deterministic locks and atomic audit/revision writes. Read operations
use repeatable-read transactions; writes revalidate/lock the admin session inside serializable
transactions. Revisions are opaque fingerprints; forms loaded before this backend transition
must reload/review if their old fingerprint is rejected. The old web dashboard and Hono API are retired. People/Studios and work
reviews rehearse in savepoints and roll back; saves recheck revisions and authorizations. Work
saves also compare the persisted document against the reviewed result. Foreign-key checks include
composite keys before deleting episodes. Artwork registration uses bounded signature/dimension
checks, exclusive files and content hashes; renames retain hard links and old-path resolution.
Database rollback does not undo file creation: failed imports may leave recoverable orphan files,
never overwrite or remove catalog artwork.

Rust provider operations use TMDB, Fanart and AniList. See
[private provider configuration](../operations/runbook.md#private-provider-configuration) for key
precedence and storage. Provider HTTPS requests have fixed endpoints, no redirects, time and size
limits, and a shared connection pool. Uploads need `NAHHASIO_MEDIA_ROOT` and optional
`NAHHASIO_PUBLIC_MEDIA_ROOT` in deployment; checkout-relative defaults are development convenience.
The editor validates against the checked-in [input schemas](../../crates/catalog-core/src/editor/contracts.json)
and applies semantic guards in Rust. When changing a public editor operation, update its
input schema and the [OpenAPI contract](../../apps/watch/api/README.md) together.

## Build and verification

```sh
devenv shell -- cargo build --locked -p nahhasio-server -p nahhasio-cli
devenv shell -- cargo fmt --all -- --check
devenv shell -- cargo clippy --workspace --all-targets --locked -- -D warnings
devenv --profile compose shell -- apps/watch/compose/gradlew -p apps/watch/compose desktopTest
```

See the [verification guide](testing.md) for isolated server and Compose integration suites.

## Agent workflow

Start with [AGENTS.md](../../AGENTS.md), the relevant [Beads issue](tracker.md), and its owning
source and verification command. Use the catalog skills for record and editorial changes.
Use [nahhas-ui](../../.agents/skills/nahhas-ui/SKILL.md) for shared controls and Watch UI review.
