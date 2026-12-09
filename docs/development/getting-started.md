# Development guide

[Documentation index](../README.md) · [Verification](testing.md) · [Agent playbook](agent-playbook.md)

**On this page:** [Repository map](#repository-map) · [Run/build](#runbuild) · [Environment configuration](#environment-configuration) · [Operator CLI](#direct-database-operator-cli) · [Native boundary](#native-and-interface-boundary) · [Verification](#build-and-verification)

Read [PROJECT](../project/overview.md) for scope and [DEPLOYMENT](../operations/deployment.md) for hosting. Use the
repository Nix/devenv environment on Shadow: Node 24, pnpm 12.9.0, Rust, GTK/libadwaita,
WebKitGTK6, mpv, libtorrent and Chromium. Nix is not required by installed clients or servers.
Do not inspect `/saved/nixos-config` without Aqua's permission.

## Editor and workspace diagnostics

Open the repository root in Zed so both workspaces resolve correctly. To declutter the sidebar,
run **project panel: toggle hide git ignore** in the command palette. It hides ignored build outputs
and local state from the panel without deleting anything or changing build paths. Toggle it again
when you need to inspect them. Not all of `data/` is disposable.

If both Oxlint and TypeScript suddenly report missing packages, run
`devenv shell -- pnpm install --frozen-lockfile` from the root, then use Zed's
**editor: restart language server** action or reopen the worktree. Confirm the CLI can start with
`pnpm exec oxlint --version`. An unresolved `vite/client` can make `import.meta.env` and CSS
imports appear untyped; restore the dependencies instead of adding ambient shims. If an editor
buffer reports errors for a file that Git already shows as deleted, close that tab; do not recreate
the retired file just to clear stale diagnostics.

The repository uses Zed's Tailwind-aware CSS server for `@theme`, `@utility`, and related syntax.
For a complete check, agents should read Zed diagnostics for the files they touch and also run
`pnpm lint`, `pnpm typecheck`, and (for Rust) `pnpm check:rust` from the root. Run these separately
when collecting diagnostics: `pnpm check` stops at the first failed step, and editor diagnostics
alone do not prove that unopened files or other workspace packages are clean.

### Update dependencies

Run these from the repository root in devenv. The routine updates respect the version ranges in
the manifests. Exact pins move only when you explicitly choose another version or use
`--latest`. Use the targeted UI SDK command to update its two packages together.

```sh
devenv shell -- pnpm --recursive --include-workspace-root update --no-changeset
devenv shell -- pnpm --filter @nahhasio/linux-ui update --latest --no-changeset @ui-sdk/core @ui-sdk/react
devenv shell -- cargo update
```

For a JavaScript major-version upgrade, use `update --latest` with explicit dependency names.
The UI SDK publishes separate `latest` and `beta` tags. To use a newer eligible preview, pass the
same explicit prerelease version for both UI SDK packages. pnpm's default release-age policy can
defer freshly published versions. Keep Node type
dependencies on the declared Node major and review Cargo major upgrades separately. Review and
commit the changed manifests and lockfiles together after running the relevant
[checks](testing.md). The [vendor skill refresh](agent-playbook.md#refresh-a-vendor-skill) is a
separate step. UI SDK's installed documentation follows the installed package version.

## Repository map

| Path                                       | Responsibility                                                                                                                        |
| ------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------- |
| apps/server                                | Rust/Axum/SQLx authentication, bounded catalog/viewer API and authorized administration                                               |
| apps/linux/src                             | GTK/WebKit lifecycle, contained assets, native network/session, player/device media                                                   |
| apps/linux/ui                              | Shared React/Vite viewing and admin UI for GTK and the local browser preview                                                          |
| [apps/client](../../apps/client/README.md) | Kotlin Multiplatform and Compose replacement client. Use the Compose development profile for the desktop target.                      |
| apps/website                               | Current static site (`build:site`); future admin-only dashboard after viewer acceptance                                               |
| crates/client-core                         | UI-independent client policies/models, shared errors, preferences, byte ranges and storage-layout rules                               |
| crates/native-player                       | Isolated GTK/libmpv adapter and diagnostic examples                                                                                   |
| crates/media-transfer                      | UI-independent torrent engine and durable device state                                                                                |
| crates/catalog-core                        | Shared Rust database pool, schema discovery, local operator operations, redaction and explicit Drizzle-compatible migration execution |
| crates/cli                                 | Compiled `nahhasio` operator binary; database/migrations, whole-work documents and shared editor operations                           |
| packages/api-contract                      | Single OpenAPI definition, generator and validated TypeScript contract                                                                |
| packages/contracts                         | Shared work/editor schemas and domain contracts                                                                                       |
| packages/database                          | PostgreSQL schema, sole Drizzle migration ledger, explicit recovery tools                                                             |
| packages/domain, packages/i18n             | Scoring/policy/taxonomy and labels                                                                                                    |
| packaging/                                 | Flatpak, server images, installers and release tooling                                                                                |
| docs/                                      | Development, architecture, operations and release guides                                                                              |
| tools/catalog-reference                    | Development-only TypeScript export/report oracle and acceptance scripts                                                               |
| tools/typescript/                          | Base TypeScript compiler options inherited explicitly by shared and reference packages                                                |

The installed Rust server executes all editor, provider and artwork operations through
`crates/catalog-core/src/editor`; it does not launch Node or load TypeScript source. The private
Node worker has been removed. Only isolated export/report comparison helpers remain under `tools/catalog-reference`. Node/pnpm are still development/build dependencies for React.
Schema ownership does not move from Drizzle to a second SQLx tree.

Cargo, pnpm and devenv entry points and lockfiles stay at the repository root. Generated Flatpak
inputs, build state and the optional checkout-local SDK share one ignored `.flatpak/` directory;
see the [Flatpak guide](../../packaging/flatpak/README.md#build-and-runtime) for setup and migration.
Persistent `.env`, `data/` and devenv state are not part of that layout.

## Run/build

```sh
devenv processes list
devenv up
devenv --profile dev up
devenv up client
```

`devenv up` starts the development PostgreSQL cluster, bootstraps the dedicated local
`nahhasio_development` database, starts the Rust API/media worker, and opens the built GTK client.
A newly initialized catalog starts empty and has two local accounts:
`admin@demo.local` and `friend@demo.local`, both initially using `demo12345`. These are public
local-development credentials, never production accounts. Subsequent starts apply pending schema
migrations only to this recognized demo database; they do not reseed or reset your edits, passwords,
tracking or saved accounts. Synthetic works and artwork are restricted to isolated automated
tests; visual review and screenshots use the real local catalog. The compiled server itself still
never migrates or seeds.

The explicit development launchers prepare managed video/import/trash/journal directories beneath
`data/development-local/demo/`. The media worker refuses any database without the fixed synthetic
server identity. Browser media administration calls the same authenticated API; native playback,
file selection, device transfers and offline storage remain Linux-client features.

The local server profiles share `.devenv/state/development-postgres` and the fixed development
server identity.
Artwork, settings, client sessions and videos live under ignored `data/development-local/demo/`.
The old `.devenv/state/postgres` directory is not adopted, deleted or overwritten. The bootstrap
rejects an existing database without the known demo identity. No family-server access is needed.

For live UI development use `devenv --profile dev up` (`devenv -P dev up`). It uses the same local
catalog and isolated native device state, adds Vite, and launches GTK against `http://127.0.0.1:23110/` after readiness.
React/CSS edits use Vite HMR; the normal profile uses the freshly built packaged UI.

If the local API and Vite are already running, open only the native window with
`devenv shell -- nahhasio-client-live`; do not start a second PostgreSQL/Vite stack.
`devenv shell -- nahhasio-ui-local` starts only Vite with explicit synthetic localhost settings.
The dev profile uses that same local UI command; browser-profile remote overrides remain separate.
The native development window has application ID `io.nahhasio.Linux.Development`, so it cannot
activate an installed production window. UI/CSS hot reload does not require closing GTK; changes
to Rust/native bridge code still require a rebuild and full development-client restart.

Development storage (all media paths below are ignored):

| Data                                  | Location relative to the project                                 |
| ------------------------------------- | ---------------------------------------------------------------- |
| Persistent development PostgreSQL     | `.devenv/state/development-postgres`                             |
| Server artwork/configuration          | `data/development-local/demo/artwork`, `public`, `server-config` |
| Imported server videos                | `data/development-local/demo/videos`                             |
| Explicit server-folder import inbox   | `data/development-local/demo/imports/incoming`                   |
| Trash/import journals                 | `data/development-local/demo/trash`, `media-operations`          |
| Native device state/config/cache/data | `data/development-local/demo/device/{state,config,cache,data}`   |
| Downloaded device videos              | `data/development-local/demo/device/videos`                      |
| Manual local MP4 samples              | `data/development-local/demo/samples`                            |

The old `demo/client-state` and `demo/client-cache` remain preserved; this isolated device profile
does not reset or migrate them. Server videos are not a native download root. The existing demo
catalog, passwords and watch history are reused, not reseeded. Use the same accounts as the browser.
A generated `samples/S01E001.mp4` contains synthetic video and audio. Open it through the native
file picker, upload it through admin, or copy it into the inbox and explicitly review its import.
Merely placing a file in a folder does not add a catalog episode or register a video.

Native local development supports manual mpv/seek/track, file selection, uploads, server imports,
device transfers, saved packs and offline-video checks. Actual provider access needs configured
providers/network and an explicit source choice. Host backup/update/restore controls need the
separate host-maintenance installation; the ordinary local API does not simulate those services.
Errors from the native client now exercise the real bridge; the browser cannot certify these paths.
The Vite-backed app itself still needs Vite running; final packaged offline acceptance uses a built
client bundle, not this live-UI mode.

Use `devenv shell -- nahhasio-storage` for a read-only disk report. Most checkout size is SDKs,
container/build caches and private backups, not application source. Some rootless-container paths
may be inaccessible to ordinary `du`. Do not delete retained backups or the development database.
`python3 bin/nahhasio-clean --cache-only` previews disposable development caches while preserving
Rust/UI builds, release outputs, Flatpak tooling, and test reports. Stop builds and tests, then add
`--apply` to remove those caches. Without `--cache-only`, the preview also lists build and packaging
outputs; review it before applying if you need to preserve artifacts or SDKs for the next release.

The same Vite development server also supports a local browser at `http://127.0.0.1:23110/`.
Use `devenv --profile browser up` for PostgreSQL, the local API and Vite without launching GTK.
With that stack running, `devenv --profile compose shell -- nahhasio-compose-local` opens Compose
against the same catalog.
Stop any previously running profile before switching, so fixed ports and the cluster are not
started twice. The local browser and desktop profiles share a persistent catalog with a synthetic
development server identity. An existing catalog can contain real works; a new one starts with
local accounts and no works. Agent-driven visual checks use the real local catalog; isolated
automated tests use disposable fixtures.
The browser adapter defaults to the fixed synthetic server identity on port 23103, through a
loopback-only Vite proxy with host/origin checks. For an explicitly selected real library, set
`env.NAHHASIO_BROWSER_SERVER_URL`, `env.NAHHASIO_BROWSER_SERVER_ID` (its verified UUID), and,
for a private CA, `env.NAHHASIO_BROWSER_CA_FILE` (an absolute PEM path) in ignored
`devenv.local.nix`. Stop and start the browser profile after changing these values so its process
environment is refreshed. Remote targets require
HTTPS with normal certificate/hostname verification; the server identity is checked before login
credentials are sent. The certificate is read by Vite, never installed into system/browser trust.
The preview remains on Shadow; no website is deployed on the selected server. Real-library
edits affect that server, as shown in the preview banner. Remove the local overrides and restart
the browser profile to return to the persistent local catalog. Authorization remains enforced by the Rust API.
Session tokens stay in memory: reloading requires signing in again, and browser remembering is
unavailable. Non-secret Browse and subtitle preferences are scoped to the verified server and account in this browser.
From Episodes, open a released title to use the Watch page and the shared source picker. The
browser shows Torrent as disabled. It opens the first mapped source in order: Vidora, VidRift,
Cinextream, VidSrc, VidNest, VidLink and VidZee. For anime, subtitled variants follow the dub
round. The source menu sits outside the video frame, opposite the episode arrows. It includes
manual source selection, a subtitled submenu for anime, direct links and available home-library
files. **المصدر التالي** sits beside the source menu. An initial frame load timeout or a recognized
terminal provider error advances the queue. A page
that fails silently inside a loaded frame can be skipped with **المصدر التالي**.
Only the seven fixed HTTPS provider origins are allowed as unsandboxed embeds. The frames
explicitly deny camera, microphone, geolocation and payment access. VidRift receives the
preview origin as a referrer as its documentation requires. Other providers receive no referrer.
Nahhasio requests control of episode navigation from VidRift and disables Vidora's Next button.
Vidora can still show its own episode grid. The browser stops a recognized mismatched episode
and offers to reopen the catalog selection. It records progress at 90% for matching Vidora and
VidRift episode events and for linked server files. The server applies automatic completion
while preserving manual watched decisions. Unidentified embed events and pasted links do not
change the catalog episode's viewing state.
Use **تشغيل من المنزل** to play a linked server file. The loopback preview uses
a short-lived, file-scoped HttpOnly cookie and forwards byte ranges to the authenticated media API.
**فتح رابط فيديو** plays a direct HTTPS media URL. Both paths use browser-supported formats and
codecs. Files-only works can use their linked files. Torrent discovery and playback, automatic
direct anime discovery, transfers, offline files, secure storage and native maintenance features
require the Linux client.
The adapter/proxy exist only in Vite development mode; production bundles keep the native bridge
and CSP. This does not add website hosting, assets or deployment services to Fedora.
Run the opt-in real-demo acceptance with
`NAHHASIO_BROWSER_DEVELOPMENT_TEST=1 pnpm --filter @nahhasio/linux-ui test:e2e browser-development.spec.ts`
inside devenv while Vite and the local demo API are running. Ordinary browser tests retain their
isolated fixture bridge and do not access the development database.

Rust changes still require a rebuild/restart: use `devenv --profile dev processes restart client`
for the shell or `devenv --profile dev processes restart server` for the API. Fully quit any
separately launched GTK instance first so single-instance activation cannot retain an old shell.
Use `devenv up client` for the backend plus the built UI, or
`devenv shell -- nahhasio-client` for the built desktop alone.

When switching modes or changing `devenv.nix`, stop the old manager first with `devenv down`
(use `devenv --profile dev down` if it was started with that profile), then run the new command.
An existing manager retains its original process definitions. Avoid running the two modes
simultaneously against the same PostgreSQL data directory and fixed ports. Only the guarded
development wrapper migrates/seeds its synthetic database; no website or Node API process starts.

| Service                          | Port  |
| -------------------------------- | ----- |
| PostgreSQL                       | 23102 |
| Rust API                         | 23103 |
| Desktop Vite                     | 23110 |
| Isolated player browser fixtures | 23112 |

```sh
devenv shell -- pnpm --filter @nahhasio/linux-ui dev
devenv shell -- pnpm --filter @nahhasio/linux-ui build
devenv shell -- cargo build --locked -p nahhasio-linux
devenv shell -- cargo build --locked -p nahhasio-server
devenv shell -- pnpm client:generate
```

Native production serves contained `nahhasio://app/` assets. Development origin is exactly
`http://127.0.0.1:23110/`. `NAHHASIO_UI_URL` selects development UI; `NAHHASIO_UI_DIR` selects
an explicit packaged bundle directory. A production build is not proof that a running GTK
instance loaded it: fully quit/relaunch after bridge changes. Restart only the affected server
with `devenv processes restart server` when an endpoint change needs activation.

## Environment configuration

Devenv reads the ignored root `.env` on Shadow. The synthetic stack runs with an empty file or
with no file. Use [`.env.example`](../../.env.example) as a commented list of optional overrides.
The demo launchers select the local database, synthetic server, and artwork and device roots.
Use the [operator CLI instructions](#direct-database-operator-cli) for explicit database access,
the [operations runbook](../operations/runbook.md) for installed or debug server configuration, and
the [migration baseline](../catalog/migration-baseline.md) before selecting recovery inputs.
Keep credentials out of browser build variables, Git and environment snapshots.
The demo server launcher drops the private torrent addon list. The demo native launcher drops
server provider credentials.

| Feature         | Configuration owner                                                                                                                                                                                                                                                                        |
| --------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| TMDB and Fanart | The connected Nahhasio server uses its environment first. One active credential per provider serves that server. Existing private stored keys remain fallbacks.                                                                                                                            |
| AniList         | The server's public GraphQL lookup uses no API key.                                                                                                                                                                                                                                        |
| OpenSubtitles   | The server uses `OPENSUBTITLES_API_KEY`, `OPENSUBTITLES_USERNAME` and `OPENSUBTITLES_PASSWORD`. An API key alone enables searches. Supply both account fields to enable downloads. The native app can still use an existing device connection when the server has no shared configuration. |
| Torrent addons  | The native client reads `NAHHASIO_TORRENT_ADDONS` from its own environment. With no entries, torrent discovery is unconfigured. See [torrent configuration](../desktop/streaming.md#torrent-addon-configuration).                                                                          |

For TMDB, enter the API Read Access Token as `TMDB_API_READ_ACCESS_KEY`. The server sends it
as a bearer token for metadata and artwork requests. The older `TMDB_API_KEY` variable has no
reader in Nahhasio. Links to TMDB in the editor and player work without credentials.

### Codex Cloud

Cloud uses a separate checkout. Shadow's ignored `.env` stays on Shadow. The synthetic stack and
ordinary browser and database fixtures require no credentials. With no provider keys, TMDB and
Fanart have no live results. The browser preview uses the Rust API for server-owned providers
and can display OpenSubtitles configuration status. Applying subtitles needs the native player.
A browser-only Cloud environment needs no torrent addon settings.

For an explicitly requested live provider check, expose the two optional provider credentials
under their current names to the Rust process through Cloud settings. TMDB uses a bearer token
at `api.themoviedb.org`; Fanart sends its key as a query parameter to `webservice.fanart.tv`.
Cloud HTTP secrets depend on proxy substitution, so verify each live lookup, especially
Fanart's query parameter. AniList uses `graphql.anilist.co`. Allow the image hosts
`image.tmdb.org`, `assets.fanart.tv`, and `s4.anilist.co` for the applicable artwork
preview or import. Native subtitle tests use the shared server connection when it is configured.
Keep live lookup separate from ordinary fixture checks.

## Direct-database operator CLI

Build with `devenv shell -- cargo build --locked -p nahhasio-cli`; the executable is
`target/debug/nahhasio`. It runs outside the checkout and needs no Node process. To install a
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
compiled Rust tool, without an implicit database or Node fallback. Build the debug binary first;
`NAHHASIO_CLI_BIN` selects another installed/release binary. `help --json` describes commands and
flags; `schema --resources` lists resource aliases. `work template/schema` and help need no database.
`media ingest <file-or-approved-provider-url>`, `media assign <asset>` and `media purge` share server
artwork guards. Media commands require `--write`/`--dry-run`; purge commits additionally need
`--yes` and retain physical files for recovery. Dry runs roll back database changes but may leave
recoverable orphan image bytes. Actor references resolve by UUID, slug or display name.
The former TypeScript CLI entry point and editors are removed. `tools/catalog-reference` retains
only the export/report oracle and acceptance helpers; it is never shipped or used by the server.

Migrations embed the sole `packages/database/drizzle/` history in the binary, compare applied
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

Rust provider operations use TMDB, Fanart and AniList. The administration UI shows masked TMDB and Fanart status for the connected server. See
[private provider configuration](../operations/runbook.md#private-provider-configuration) for key
precedence and storage. Provider HTTPS requests have fixed endpoints, no redirects, time and size
limits, and a shared connection pool. Uploads need `NAHHASIO_MEDIA_ROOT` and optional
`NAHHASIO_PUBLIC_MEDIA_ROOT` in deployment; checkout-relative defaults are development convenience.
Input schemas are checked-in generated data from the existing Zod contracts, with semantic guards
in Rust. `pnpm typecheck` checks schema drift; regenerate with
`pnpm --filter @arcadia/contracts generate:rust-editor`. Old open reviews must reload after this transition.

## Native and interface boundary

[Client architecture](../desktop/architecture.md) records the initial `nahhasio-client-core` extraction,
dependency guard and future repository/build boundaries. The core builds/tests without GTK,
WebKit, mpv or PostgreSQL; it does not yet contain the complete client runtime.

Rust owns HTTP/session secrets, server trust, player and storage. React calls typed, bounded
native operations; it never receives session tokens or arbitrary native command access. The
packaged origin is `nahhasio://app/`; development allows exactly `http://127.0.0.1:23110/`.
Hash routes preserve native packaging. Generate `routeTree.gen.ts` and API types through their
owning scripts; never edit them manually. The server enforces current permissions.

The remembered-session checkpoint adds `0001_remembered_sessions` to the sole Drizzle history.
Apply it explicitly through the operator after rehearsing on disposable data; startup never
migrates. Existing identity/session rows and catalog data are preserved. Renewal hashes share
session/device revocation. The new client/server capabilities advertise artwork variants and
remembered accounts. A client-only update does not upgrade the installed server or database.
Keep the Secret portal-derived vault key on the device, outside the credential files; failed
secure storage must not silently fall back to plaintext. Rollback to the previous server requires
clearing renewal fields and rolling back only this new migration through a reviewed operator
procedure; do not rewrite the existing baseline or its ledger.

Thumbnail derivatives now use a versioned validator/cache
namespace, JPEG for opaque artwork and WebP for transparency. Variant sizes are pixel widths,
never upscaled; original artwork is unchanged. Warm derivative reads bypass the bounded resize
queue. The server's disposable LRU cache is 32 MiB to fit the installed container's 64 MiB
`/tmp`; it is separate from the client's 512 MiB account-scoped cache and retained offline media.
Ordinary client artwork measures its slot before the first lazy request and selects 320 or
640 px with a bounded pixel ratio; larger heroes keep explicit variants. These source changes
require a new server release before Fedora can serve the improved derivatives.

A read-only local debug-build benchmark on
2026-11-04 used three existing image samples (520,397 original bytes total): the previous 640 px
lossless derivatives totalled 1,088,222 bytes, the new 640 px derivatives 181,000 bytes, and the
new 320 px derivatives 55,079 bytes. Warm filesystem hits measured 0.02–0.03 ms; first generation
measured 318–404 ms. These figures exclude network, database, decoding in WebKit and Home rendering;
they are not installed Fedora/native acceptance. Re-run the opt-in `local_thumbnail_benchmark`
Rust test with `NAHHASIO_ARTWORK_BENCH_ROOT` pointing to a private sample-only directory.

Private native state binds sessions to server/account identities. Saved server connections retain
trusted CA/fingerprint and normal HTTPS chain/hostname checks. Loopback HTTP is development-only.
Switching server/account scopes query caches, snapshots, downloads and queued tracking updates.
Stored state is not a proof that cached artwork or video bytes remain available.

The interface uses TanStack Router/Query and shadcn Base UI Maia/Mist. Preserve the reviewed design,
RTL, keyboard behavior, reduced motion, semantic tokens and typed boundaries. Follow the applicable
repository skills for interface work. [CLIENT](../desktop/behavior.md) owns current feature behavior;
[design-rules](../desktop/design-rules.md) owns composition rules.

## Catalog and authorization

Shared Rust editor/provider/artwork services live in `crates/catalog-core/src/editor`; the server
and compiled CLI do not spawn Node workers. Whole-work review/save validates ancestry, references,
dependencies and revision fingerprints. Saves revalidate authorization in their transaction and
write audit/revision records atomically. Reviews loaded before incompatible changes must reload.

`apps/server/src/auth/write.rs` owns consistent identity/account/session/device write locks.
Viewer visibility/policies and device revocation are checked under those locks. Login issuance
also locks identity/account so password rotation cannot race into a surviving stale session.
Read requests retain their middleware/snapshot model. Future writers must follow this lock order.

Artwork uses bounded signatures/dimensions, hashes and exclusive files. Rename preserves old
paths/hard links. PostgreSQL rollback cannot remove newly created bytes: failed imports or dry
runs can leave recoverable unassigned files. Purging unused records retains physical recovery files.
Never rewrite asset IDs or delete files merely to resolve root selection.

Input schemas are generated from shared Zod contracts. `pnpm typecheck` checks drift; regenerate
with `pnpm --filter @arcadia/contracts generate:rust-editor` and, for network contracts,
`pnpm client:generate`. `packages/api-contract/openapi.json` is the single network definition.

## Storage, accounts and offline use

`NAHHASIO_MEDIA_ROOT` and `NAHHASIO_PUBLIC_MEDIA_ROOT` configure server artwork. Client video uses
only `NAHHASIO_VIDEO_ROOT`, normally `~/Videos/nahhasio`; do not let server artwork variables change
it. Native durable state belongs to XDG storage. Root mismatches must stay recoverable errors,
not trigger automatic moves or transfer-state resets. Flatpak maps these locations to its sandbox;
see [packaging](../../packaging/flatpak/README.md) before importing old device state.

Saved Works retains server/account-scoped work snapshots/artwork and durable source identities.
Metadata readiness, downloaded-video readiness and account saved intent are distinct. Offline
mutations are progress and watched/unwatched only. Reconnection resolves current ownership and
conflicts; never silently overwrite newer tracking or claim an unrelated account's local files.

Profiles and avatars use authorized account services and native artwork transport. Preserve
account/identity links. Member activity projections must omit passwords, sessions, private paths,
invite secrets and raw settings. Broader account/device management remains a separate feature.

[Operations](../operations/runbook.md) owns private provider settings, LAN trust and preflight.
[Database](../catalog/database.md) and [baseline](../catalog/migration-baseline.md) own preservation and migration rules.

## Media runtime

Source selection is explicit; browsing a work does not initiate playback/download. Torrent,
anime-direct and provider embeds have separate native adapters. The media core is UI-independent.
Download must not attach mpv as a side effect. Device retained files, engine cache, saved metadata
and server library storage are distinct. Unknown mappings and failed transfers remain errors.

[Streaming](../desktop/streaming.md) documents provider isolation/diagnostics and [anime direct](../desktop/anime-direct.md)
documents the bounded Python helper. These client features do not imply server acquisition or
installed stored-file delivery. The media source checkpoint adds a separate Rust worker,
explicit import jobs and native original-file streaming; it needs independent packaged/native
acceptance after the hosting release. Do not relax protocol/CSP/TLS/auth restrictions for a provider failure.

## Build and verification

Keep generated storage under control with `python3 bin/nahhasio-clean` (preview) and
`python3 bin/nahhasio-clean --apply` (permanent cleanup after stopping builds and test runners).
This removes Rust/Flatpak output, downloaded project-local SDKs, old test captures and disposable
shell caches. Dependencies in `node_modules`, databases, backups, artwork, device state and Git
history are preserved. The next native/package build must regenerate output and download SDKs.
Devenv shell entry prunes old cached shell evaluations (keeping four) and warns when generated
directories exceed their budgets. Rust incremental snapshots are disabled to avoid their previous
multi-gigabyte growth. These warnings are not a hard disk quota; clean after packaging/testing.

```sh
devenv shell -- pnpm check
devenv shell -- pnpm build
devenv shell -- cargo test --workspace --locked
devenv --offline shell -- nahhasio-test-recovery
```

Build the [static product site](../../apps/website/README.md) separately with
`devenv shell -- pnpm --filter @nahhasio/website build:site`.

Use focused disposable checks for relevant risks and consolidated installation acceptance after
implementation. Documentation-only changes need format/link checks. [TESTING](testing.md) owns
commands and native/browser distinctions. No mutation test may use the family catalog.

The conventional release pipeline builds the client in the pinned GNOME Flatpak SDK and the server
as a Rust-only OCI image. Use `bin/nahhasio-flatpak` for a local client build; build/sign/publication
instructions are in [packaging/flatpak](../../packaging/flatpak/README.md). The Python utilities in
`packaging` are active build/install/recovery tools, not a second web runtime.

## Development after transfer and learning

Keep the checkout and a small independent local database/artwork sample on Shadow.
[Development packs](../../packaging/development/README.md) omit production passwords, sessions,
provider keys, devices and personal tracking. They never replace the current laptop catalog
automatically. Retain the original full private recovery copy through verified cutover.

Aqua owns selected Rust-learning exercises. Supply a stable ID, goal, allowed tools or crates,
constraints, docs links, interfaces, and acceptance criteria. Prefer isolated exercises and
progressive hints. Explain relevant ownership, lifetimes, errors and async behavior during review.
Keep the working app runnable and give full solutions when explicitly requested.

The [HTTPS catalog operator guide](../operations/catalog-operator.md) covers routine family
operations through the existing editor and the planned scoped remote CLI. The current
direct-database CLI and installed host wrapper remain distinct.
