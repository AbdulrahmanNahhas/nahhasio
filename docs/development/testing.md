# Verification guide

For iterative Compose desktop UI checks, use [Hot Reload MCP](compose-hot-reload.md) against
Shadow's persistent local catalog. This is not a substitute for normal tests or installed acceptance.

[Documentation index](../README.md) · [Development](getting-started.md) · [Deployment](../operations/deployment.md)

**On this page:** [Browser fixtures](#1-browser-fixtures-and-ordinary-checks) · [Native build](#2-fresh-native-application) · [Native smoke](#3-isolated-native-smoke) · [Acceptance](#4-acceptance-and-reporting)

Read [Project overview](../project/overview.md) and [Roadmap](../project/roadmap.md) for scope. Use compile/static checks
for approved implementation checkpoints; Aqua requested the consolidated full regression after
implementation rather than repeated full suites for small changes. The commands below are
available verification procedures, not a requirement to run every suite on every edit.
Use disposable restored databases for mutations. Documentation-only changes need link/format
checks, not application tests. Preserve Aqua's Rust-learning ownership.

## UI-independent client core

```sh
devenv shell -- cargo test --locked -p nahhasio-client-core
devenv shell -- cargo build --locked -p nahhasio-client-core
devenv shell -- pnpm check:architecture
```

Core tests exercise existing preference serialization/validation, player configuration, server
origin restrictions, identifiers, byte ranges and explicit-input storage layout. They do not need
GTK, WebKit, mpv, PostgreSQL, credentials or network. The transitive dependency guard is included in
The architecture check uses Cargo metadata and Python guard fixtures. A dedicated CI job verifies
the core separately.
Account-scoped persistence and native bridge/player tests remain desktop checks. Extraction is not
proof of packaged input, playback or cross-platform acceptance. See [architecture](../desktop/architecture.md).

## Rust CLI and migration acceptance

```sh
devenv shell -- bash bin/test-rust-catalog
```

This starts and removes a private socket-only PostgreSQL cluster under `/tmp`; it never uses the
development/family `DATABASE_URL`. It exercises the bundled migration history, rollback, the shared
maintenance lock, guarded/audited mutations, reference/scoped lookup, redaction and the actual CLI
binary's JSON/exit behavior. Separate empty fixture databases prove Rust → Drizzle and Drizzle →
Rust continuation of the same ledger without replaying migrations. The ignored Rust integration
test requires `NAHHASIO_TEST_DATABASE_URL` and refuses databases outside its named socket fixture.
Do not set that variable to the family catalog. These checks are local runtime acceptance, not
production migration, Fedora installation, native desktop or independent-backup acceptance.

The same script runs `apps/server/tests/editor_postgres.rs` with private artwork storage and no
usable Node worker. It covers Planets, People/Studios, credits, JSON reviews, work create/review/save,
reference lookup, image upload/deduplication/assignment/rename/unlink/deletion, stale/tampered tickets,
retained files and old image paths, authorization, rollback and composite foreign-key deletion guards.
It compares Rust and legacy TypeScript exports of the same persisted fixture and exercises the
compiled CLI's whole-work merge import and rollback. It also compares all ten report presets,
checks typed aggregation/discovery, explicit missing-reference creation, native media commands
and guarded purge with retained files. All migrations use the single Drizzle ledger.
By default this script makes no live provider requests. For an explicit provider smoke check,
run `devenv shell -- env NAHHASIO_LIVE_PROVIDER_ACCEPTANCE=1 bash bin/test-rust-catalog`
with the optional credentials described in [Environment configuration](getting-started.md#environment-configuration).
The probe reports candidate counts and warnings. It fails when a provider enabled through the
environment returns no candidates. Real artwork downloads, broad catalog-shape parity,
Fedora/container/native UI and production transfer require separate acceptance. No live catalog
mutation is authorized by this script.

## 1. Browser fixtures and ordinary checks

```sh
devenv shell -- pnpm --filter @nahhasio/linux-ui test:e2e work-page.spec.ts
devenv shell -- pnpm --filter @nahhasio/linux-ui test:e2e
devenv shell -- pnpm --filter @nahhasio/linux-ui test:e2e:player
devenv shell -- pnpm check
devenv shell -- pnpm build
devenv shell -- cargo test --workspace --locked
devenv shell -- pnpm --filter @nahhasio/api-contract test
```

When runtime verification is required, start with the relevant spec and broaden for unresolved risks. Linux Playwright tests inject a
fixture bridge; they do not certify native HTTP, GTK input, WebKit rendering or playback.
The root `pnpm test:e2e` runs these same Linux UI browser fixtures.
Use Chromium supplied by devenv (`PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH`); do not download browsers.

The client Playwright config uses port **23110** and reuses an existing server outside CI.
Know whether that is Vite dev or a freshly built preview. Never count a stale preview as
verification of current source. CI disables reuse and needs the port free; stop only your own
server, or obtain permission before stopping a shared development process.
While someone reviews the live development UI, set `NAHHASIO_UI_TEST_PORT=23113` for fixture
tests to build and use an independent preview. Browser development/remote-adapter tests still
require their exact approved origin on port 23110.
`tests/episode-media.spec.ts` covers the canonical work/episode workspace at desktop and narrow
widths: file states, multiple copies, restore, mixed-season availability, movies, draft attachment
guards and focus restoration. `bin/test-server-media` checks these summaries against disposable
PostgreSQL, including completed items in an active job and a real file removed before verification.

Report failures accurately. If an unrelated formatter or test blocks an aggregate command,
run remaining relevant checks independently; do not silently skip failures or change unrelated
source to make the report green. Historical checkpoint results are recoverable in Git; they are not permanent exemptions or evidence for a newer artifact.

### Browser performance and static site

Build the shared UI with a Vite manifest and compare the static import closure of the entry,
bootstrap and target routes. Record raw and compressed JavaScript separately from CSS, fonts and
artwork. Automatic route splitting is already enabled. Verify which chunks the browser actually
loads and when before making claims about startup or route latency.

For Browse, Home and Work, record the query shape, fixture size, payload bytes and request count.
Compare cold and warm runs on the same environment. Inspect representative query plans on
disposable PostgreSQL and keep HTTP, rendering and database timing distinct. Work measurements
should include a multi-season title and the cost of opening a single episode or installment.

The current [static product site](../../apps/website/README.md) has a separate build and smoke surface.
The [admin website acceptance](../project/catalog-admin-plan.md#admin-website-cutover) will be separate
from both this static build and the GTK/React preview.
Open its generated output and exercise navigation, guide deep links, search and screenshot
controls. Measure the public HTML, CSS, script and images independently of the shared app bundle.

### Compose and server contract gates

Run the [Compose desktop suite and disposable viewer runner](../../apps/client/README.md).
The runner exercises the Kotlin transport with a synthetic Rust/PostgreSQL server and a loopback
seeder; it does not prove public-peer availability or installed playback. Use
`devenv shell -- bash bin/test-compose-viewer --server-only` for HTTP and torrent cases without
Gradle. The desktop fixture run isolates its test outputs and project cache from the normal
Compose build. The server image recipe enables `torrent-playback`; separately verify the built
image, private cache setup and add-on configuration. Request `Prefer: include=torrent-playback` on
`GET /api/v1/server/info` for the configured capability without changing the legacy response.

TypeScript regeneration and the Compose compatibility comparison test the declared contract,
not all Rust response behavior. The disposable viewer runner validates login, viewer state,
media redaction and range delivery against the real Rust server with generated TypeScript schemas.
It covers shared and private-only artwork, authorized 304s and denied conditional requests.
It also checks that a member cannot access admin inventory and that merged media routes emit
template-based traces. Keep Android assembly, Android playback and physical TV input as separate
verification results.

For an isolated libmpv OpenGL check, run
`devenv --profile compose shell -- bash bin/test-compose-opengl --require-hwdec`. This renders a
generated clip to a headless EGL framebuffer and checks changing pixels, resizing the framebuffer,
seeking and reopening with a new context. `--software-decode` disables mpv hardware decoding
without choosing the OpenGL driver. This probe does not exercise Compose overlays, a window
compositor, audio output, zero-copy decoding or an installed artifact.
On Shadow on 2026-12-05, the probe passed both NVIDIA RTX 5060 Laptop GPU rendering with mpv
`vulkan-copy` decoding and Mesa llvmpipe with software decoding. Both paths showed changing
pixels at both framebuffer sizes and after seek and reopen. Keep the software-frame Compose
player path until the actual player surface and overlays pass on the target window backends.

The Compose CI job runs the desktop tests and a lightweight Kotlin whitespace check. Run it
locally with JDK 21:

```sh
devenv --profile compose shell -- apps/client/gradlew -p apps/client desktopTest
devenv shell -- python3 apps/client/gradle/check-kotlin-format.py
```

Declared versions live in `apps/client/gradle/libs.versions.toml`. The wrapper verifies its
distribution checksum; desktop compile/test runtime configurations use `gradle.lockfile`.
Refresh it intentionally with `desktopTest --write-locks` on Linux. Android transitives and
Gradle plugin artifacts are not covered by this desktop lock. Kotlin 2.5.0 passed desktop
compilation and non-server desktop tests in a scratch copy with Gradle 9.8.0 and Compose 1.12.2;
the main build remains on 2.4.21 until the Android toolchain is also verified.

## 2. Fresh native application

```sh
devenv shell -- pnpm --filter @nahhasio/linux-ui build
devenv shell -- cargo build --locked -p nahhasio-linux
```

After fully closing the existing GTK window, `devenv shell -- nahhasio-client` rebuilds the
UI and launches Rust. Prefer packaged `ui/dist` for final verification; `NAHHASIO_UI_URL`
selects the separately running development UI and is not proof of the packaged result.
Do not run this persistent application as an unbounded agent terminal command. Use a user-run
launcher or the bounded native smoke described below.

**Single-instance trap:** launching a rebuilt binary can merely present an older running
process. Fully quit/relaunch after bridge changes. `Unknown desktop command` can mean new UI
assets are talking to an old shell. Check process start/executable identity and the bundle
actually loaded before changing command guards. `/proc` access may be denied; report that
limit instead of asserting the running binary matches. API endpoint changes also need a
fresh API process; `devenv processes restart server` is the targeted managed restart when
necessary and authorized. Do not restart PostgreSQL or the whole stack for a UI change.

## 3. Isolated native smoke

The actual shell supports these explicit modes:

| Mode / setting             | Purpose                                                                                                                                                      |
| -------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `--bridge-smoke`           | Newline-delimited JSON bridge requests on stdin; no GTK.                                                                                                     |
| `--ui-smoke`               | Real GTK/WebKit, synthetic login → home → work → back → logout; 90-second bound and failure exit. Uses `NON_UNIQUE`, so it does not activate the normal app. |
| `NAHHASIO_SERVER_URL`      | Explicit isolated loopback mock API address, never the live server for mutation tests.                                                                       |
| `NAHHASIO_UI_DIR`          | Absolute path to a prepared private copy of the freshly built production bundle.                                                                             |
| `NAHHASIO_SMOKE_OUTPUT`    | Private ignored directory for login/home/work PNGs.                                                                                                          |
| `NAHHASIO_SMOKE_WIDTH`     | Requested window width, 520–2560; measure actual CSS viewport and DPR separately.                                                                            |
| `NAHHASIO_SMOKE_HOME_ONLY` | Stops after home rendering; cannot certify the work page or logout.                                                                                          |

For UI smoke, stdin is one bounded JSON line with `email` and `password`. Use synthetic
credentials against a mock with synthetic sessions, fixture catalog/artwork and **no SQL or
production forwarding**. Remove database credentials from the child environment. The mock
must reject unexpected routes and mutations except its synthetic login/logout. Real favorite/
watched mutation behavior belongs in the guarded disposable PostgreSQL suite documented in
[`apps/server/tests/README.md`](../../apps/server/tests/README.md), never the family catalog.

A historical private controller may exist in `data/previews/work-review/native-harness.mjs`,
with preparation details in its `NATIVE-README.md`. These ignored files are **not shipped in
Git**: check they exist and read their setup before using them. If absent, prepare an equivalent
isolated fixture controller; do not substitute live credentials/API. Its scenarios run serially
because they share configuration, and the controller bounds its child at 105 seconds.
Freeze/hash the copied binary and bundle together; refresh them after source changes. Do not
restore a private test binary over `target/debug/nahhasio-linux` or resize/kill the normal app.

Never relax CSP, native origin restrictions, bridge validation or auth to make smoke pass.
Any private driver scripts must remain external same-origin assets in the private bundle.
Record blocked CSP events, failed artwork and graphics warnings instead of hiding them.
Credentials/tokens must not enter command arguments, logs, screenshots or committed fixtures.
Private captures belong under the existing ignored `data/previews/` tree.

The settings/artwork checkpoint also supports `NAHHASIO_SMOKE_SETTINGS=1` with
`NAHHASIO_SMOKE_ARTWORK_ID=<synthetic UUID>` under `--ui-smoke`. Prepare the private bundle to
start on `#/settings?section=help` using an external same-origin script; do not relax CSP.
The mode checks the actual settings view, absence of alerts/overflow and decoding of one image
through the authenticated native resource handler, records viewport/DPR and captures settings.
It does not exercise real catalog images, remembering via the desktop Secret portal or playback.
Use a synthetic localhost API that rejects unknown routes, never a production forwarding proxy.
`NAHHASIO_SMOKE_ADMIN_SETTINGS=1` selects the admin settings variant: use a synthetic admin
account and start at `#/admin/settings`. It additionally checks that both provider inputs are
present and no tabs remain. It renders the page without submitting server or credential changes.
`NAHHASIO_SMOKE_ADMIN_SECTION=settings|accounts|maintenance|activity` selects a workspace rendering
check with its expected heading and loaded controls/records. The Activity mode opens the audit log;
its isolated fixture must implement authenticated timestamp ordering. All four modes also verify
an authenticated artwork resource. These checks submit only synthetic login, not admin mutations.

## 4. Acceptance and reporting

- Inspect native screenshots, not just exit codes. Test desktop and narrow layouts (native
  minimum window width is 520; browser coverage can be narrower).
- Verify physical RTL arrow directions, Tab/Shift+Tab, Enter, Escape, dialogs/popovers, focus
  restoration, tab/season scroll preservation and episode links; no nested interactive controls.
- Check reduced motion, missing data/artwork, pending/error recovery, disabled future actions,
  no horizontal overflow and native F11/title-bar behavior where affected.
- Separate scripted handler checks from real physical input. Synthetic `isTrusted=false`
  events/DOM clicks do not certify GTK key delivery, held keys, modifier clicks or native defaults.
- Performance reports identify the tested binary/bundle, actual viewport/DPR, GPU/render mode,
  input method, measurement and remaining warnings. rAF intervals/programmatic scroll are not
  compositor FPS, physical input latency or proof of smooth playback. EGL failure/software
  rendering must be reported; compare like-for-like before claiming improvement.
- Handoff: exact commands/results, screenshots inspected, fixture isolation, tested artifact
  identity, known failures and unverified behavior. Stop for Aqua's checkpoint review.

## Current acceptance gaps

The complete work editor is committed, but its current transactional saves/uploads, all admin
permission paths and native UX still need consolidated acceptance. Older native/browser checks
cover particular artifacts only. Historical transfer fixtures encountered a peer/seed timeout;
public torrent-transfer success is not established. Report current facts instead of repeating old
pass/fail statements as current results. Flatpak/cross-machine deployment and server-file playback
need dedicated acceptance on the relevant packaged and installed artifacts.

For the reported Fedora windowed embed and intermittent torrent black video, use the
[playback stability plan](../project/viewer-plan.md#linux-playback-stability). Record the source
path, rendered video in windowed mode, first visible frame, and fullscreen return separately
from GTK/WebKit page-load or player-state checks.

## Desktop renderer compatibility

CPU rendering and shared-memory presentation default only on NixOS outside Flatpak, where the
WebKit compatibility issue was observed. Fedora/Flatpak uses normal rendering. Explicit renderer
overrides are respected; `NAHHASIO_WEBKIT_COMPAT_SHM=1` requests the compatibility path. Fully
quit/relaunch before comparing settings. Record actual GPU/software rendering and do not equate
synthetic scroll timing with physical input or compositor smoothness.

### Focused device-root regression

`devenv shell -- cargo test --locked -p nahhasio-linux media_storage::tests` runs directory
validation and a subprocess check proving server artwork configuration cannot override the
client video root. It performs no live catalog or retained-video mutations. Native UI inspection,
physical input and playback remain separate acceptance.

For an explicitly requested live read-only provider search, run the isolated catalog fixture with
`NAHHASIO_LIVE_PROVIDER_ACCEPTANCE=1`. It uses existing environment keys and reports only candidate
counts and warnings; it neither ingests images nor changes the live catalog. A successful
provider search does not establish playback, other endpoints or production connectivity.

### Retired runtime boundaries

The web dashboard and Hono API suites are retired with their applications. `pnpm test:e2e`
now runs the Linux UI browser fixtures. This remains distinct from GTK/native acceptance.
`bin/test-rust-catalog` retains its socket-only PostgreSQL comparison oracle in
`tools/catalog-reference`; it must never target the live catalog.
Contract schema drift is checked by `pnpm --filter @arcadia/contracts check:rust-editor`.
Recovery imports require explicit `ARCADIA_V1_DB_PATH` and `ARCADIA_V1_ARTWORK_ROOT` selections;
artwork paths are resolved under that recovery root, never under a deleted website directory.
`pnpm --filter @arcadia/database schema:graph /absolute/path/schema.json` exports the
schema graph without a frontend dependency.

### Current baseline acceptance — 2026-10-20

The active history begins with `0000_current_catalog` and includes subsequent additive migrations.
`bin/test-rust-catalog` continues to test empty bootstrap, rollback, shared locking and both
Drizzle/Rust continuation directions, plus catalog/editor/media/report preservation. The current
baseline snapshot also produced no changes through Drizzle generation. The real restored-data
and artwork rehearsal, 23 constraint assertions and live adoption receipt are documented in
[BASELINE](../catalog/migration-baseline.md). These results do not establish independent recovery or Fedora deployment.

## Server administration services

`devenv shell -- bash bin/test-account-profile` now also exercises real Overview/Settings handlers
in the same synthetic socket-only database and a temporary `NAHHASIO_CONFIG_ROOT`. It checks
admin/member/revoked-device access, server rename and provider revision conflicts, persisted masked
key status, shared-provider reload/disable, and readiness rejection of an incompatible migration
ledger. The fixture deletes its database and credential directory afterward. It never uses the
family database or calls real providers.

`devenv shell -- pnpm --filter @nahhasio/linux-ui exec playwright test admin-server.spec.ts`
checks the typed native-gateway fixture, name/key controls, secret input clearing, failure/retry,
disabled unconfigured storage and 1440/520-pixel layouts. Build the bundle before starting preview;
do not rebuild the same output while browser tests run. Browser captures remain separate from GTK,
physical keyboard, real credentials, Flatpak installation and Fedora acceptance.

## Home-server HTTPS trust acceptance

```sh
devenv shell -- cargo build --locked -p nahhasio-linux
devenv shell -- python3 apps/linux/tests/server_trust.py
devenv shell -- pnpm --filter @nahhasio/linux-ui test:e2e server-connections.spec.ts admin-server.spec.ts
devenv shell -- cargo test --locked -p nahhasio-catalog --lib deployment
```

The Python fixture creates ephemeral certificates with OpenSSL and an HTTPS server on loopback,
then exercises the actual native `--bridge-smoke` process with isolated HOME/XDG state. It checks
untrusted CA, incorrect fingerprint, bundles/private keys, hostname mismatch, forbidden LAN HTTP,
successful enrollment, restart persistence, origin isolation, replacement refusal and private state
permissions. No GTK, database, real provider or real session is involved. Browser fixtures cover the
connection form and saved fingerprint at desktop/narrow sizes; their captures are private under
`data/previews/server-trust`. Neither proves a deployed HTTPS server or physical GTK behavior.
The existing disposable profile suite also verifies shared diagnostics against owner/runtime roles.

## Hosting and release acceptance

For hosting acceptance, use isolated data to verify rootless Fedora mounts/SELinux, localhost/LAN
TLS/login, reboot persistence, backup/restore equality and interruption recovery, failed updates,
schema compatibility and signed-artifact rejection. Then accept the installed Flatpak and host
update path. Playback and provider checks have their own acceptance above. Static/source checks
do not prove the complete SDK build.

```sh
devenv shell -- python3 -m unittest discover -s packaging/release -p test_release.py -v
```

These offline tests cover signature integrity, source-private exclusions, archive tampering/path
containment and retained repository objects. They do not install a client or contact the family PC.
Release build, publication and installation details are in [deployment](../operations/deployment.md).
For the numbered-channel cutover, rehearse [the transition](../releases/0.2.0.md) on an isolated
installation. Use two signed Flatpak builds on the same branch to verify in-app installation,
unchanged running version before relaunch, and the new version after relaunch. Test the Software
fallback separately. Browser fixture replies and signed OSTree pulls do not exercise the portal.
Compare cold and warm GitHub build timings for source preparation, Flatpak compilation, and
signing; a local build cannot demonstrate a hosted cache hit.

## Push and pull-request CI

`.github/workflows/ci.yml` runs independent jobs on Ubuntu 24.04 for interface/contracts/database
fixtures, server/operator Rust, native Linux/media-core Rust, and release trust/metadata. Rust is pinned to 1.94.0; actions
are pinned to commits. Native libtorrent uses the same SHA-256-verified source as the Flatpak
manifest, cached separately from Cargo. Ubuntu's packaged 2.0.10 is too old for the bridge.

Only the interface job receives the disposable PostgreSQL service URL. It migrates/seeds that
empty CI database, runs TypeScript/contract tests and fixture-backed browser journeys. Backend
and native Rust jobs run ordinary unit tests without production database credentials. Explicit
disposable operator/API integration suites remain separate acceptance commands above.

The standalone player journey suite and live provider tests are outside default push CI for this
hosting release. Native unit tests do not launch GTK or establish physical playback acceptance.
CI does not rebuild/publish the Flatpak or server image; the release workflow owns those artifacts.

The release job uses a real disposable Flatpak/OSTree repository and OpenPGP key to verify signed
application, AppStream and AppStream2 pulls. The original signer reproduces the unsigned-commit
failure; the corrected signer passes. Offline Python regressions also cover literal Quadlet mount
quotes, generated service dependencies and explicit libpq connection fields without argv secrets.

Host-tool update regressions use disposable directories and mocked services, plus a real local
bootstrap with a fake systemctl. They verify signed-bundle hash/path bounds, immutable versions,
legacy preservation, installed entrypoints without a release cache, image/tool rollback, crash
recovery before/after metadata commit, and worker reload only after durable job/claim completion.
Run `devenv shell -- python3 -m unittest discover -s packaging/release -p 'test_*.py' -v`.

## Direct server media

`devenv shell -- bash bin/test-server-media` owns a fresh socket-only PostgreSQL cluster and
synthetic video bytes. It never reads ambient DATABASE_URL or uses family data. Video fixtures
live in ignored project storage so the unchanged 5 GiB server reserve can be tested; `/tmp`
on Shadow is only a 4 GiB tmpfs. The runner removes its fixture directories and cluster.

It covers authenticated byte ranges/HEAD, paginated library-root selection and path guards,
import request replay/conflict, real FFmpeg probing/import, source removal after registration,
interrupted restore, trash/purge accounting, resumable upload offsets/hash verification,
expired-job cleanup with no runnable work, and administrator revocation. It also checks subtitle HEAD/ranges, companion lifecycle and external
track registration, plus reviewed replacement of a current file with a verified alternative.
Browser media cases live in `admin-server.spec.ts`; explicit batch-device confirmation is in
`work-page.spec.ts`. Use the independent fixture port during interactive UI review.

`cargo test --locked -p nahhasio-linux home_downloads::tests` uses a synthetic localhost origin
and private device state. It checks byte-range restart, a transfer exceeding the ordinary API
request deadline, account/server file isolation, offline pack/video/subtitle access, native subtitle
gateway origin checks and failed-image refresh.
`cargo test --locked -p nahhasio-server --lib media::` checks path safety, copy recovery and tool
process-group cancellation without live acquisition.

Build with `cargo build --locked -p nahhasio-linux --features native-diagnostics` to enable
`--home-smoke`. Use the same authenticated isolated UI setup as `--player-smoke`, a generated local
`NAHHASIO_PLAY_FILE` under 32 MiB containing Arabic audio/subtitles, a fresh production UI bundle
and private HOME/XDG/video state. The diagnostic hosts these bytes on an authenticated loopback
origin and plays through the real native relay; no public media, family data or installed application
is used. It includes HEAD/range/origin checks and the existing player transport/track/seek/fullscreen
assertions. The November 5 fresh binary/bundle run passed; inspect the retained private captures.
Physical input, actual YouTube availability, OCI/Flatpak builds and installed worker/update/restore
acceptance remain separate from these fixtures.

The same build enables the standalone `--torrent-smoke` on a graphical Linux session. It uses
the production GTK/libmpv player and torrent gateway without WebKit, sign-in or a catalog server.
Generate a moving MP4 with audio and leave its index at the end so libmpv must request the tail
during startup. The generated clip must be 1 byte to 32 MiB and long enough for a forward seek.

```sh
devenv shell -- cargo build --locked -p nahhasio-linux --features native-diagnostics
devenv shell -- bash -eu <<'SH'
fixture=$(mktemp -d)
trap 'rm -f -- "$fixture/fixture.mp4"; rmdir -- "$fixture"' EXIT
ffmpeg -v error -f lavfi -i testsrc2=size=480x270:rate=30 \
  -f lavfi -i sine=frequency=440:sample_rate=48000 -t 25 \
  -c:v libx264 -pix_fmt yuv420p -c:a aac "$fixture/fixture.mp4"
NAHHASIO_PLAY_FILE="$fixture/fixture.mp4" timeout 120s target/debug/nahhasio-linux --torrent-smoke
SH
```

The diagnostic compares the same clip on disk, over ordinary loopback HTTP, and through two
loopback torrent peers. The first torrent playback starts from a fresh leecher without a range
probe; the second reopens from the same cache. The log reports magnet metadata, libmpv's request
offsets and lengths, verified read completion, track discovery, file-loaded, render calls and the
playback clock. Each source must draw three distinct non-black samples in the window. Both
torrent runs must recover after a forward seek. These are startup checks; GTK readback and polling
affect timings. Use the packaged client separately for the WebKit controls, real peers, audio and
subtitles, resize and fullscreen.

The November 6 review adds `episode-media.spec.ts` (six file states, focus restoration, mixed
seasons, unsaved-episode guards and language inheritance) and `media-tour.spec.ts` (folder/upload/
YouTube mapping, jobs, saved works, videos and storage). Set `NAHHASIO_UI_TEST_PORT=23113` while
reviewing the interactive local UI. Visual screenshots use the real local catalog, not test
fixtures. The disposable media runner also restarts the worker with an expired
verification lease after upload publication and verifies redundant staging cleanup. Permanent
purge retains history while leaving active inventory, coverage and missing-file counts. The catalog
runner rehearses the additive editorial language migration and API union/inheritance behavior.

Missing-file cleanup regression: the disposable media suite checks missing video plus present/
missing companions, interrupted companion retirement, restore/purge accounting, post-commit
restore replay, foreign-root and changed-video rejection, and unchanged catalog/watch state.
The storage unit fixture distinguishes genuine absence from symlink/ancestor errors. Browser
episode fixtures check the contextual confirmation and cancel behavior at 360/520/1440 pixels.

### Disposable host recovery rehearsal

Run `devenv --offline shell -- bash bin/test-server-recovery`. The script owns a fresh socket-only
PostgreSQL cluster beneath `/tmp/nahhasio-recovery.*` and private temporary media/backup roots under
ignored `data/development-local/recovery-test.*`. It never uses ambient DATABASE_URL or the live
catalog. It builds the actual operator CLI and tests canonical migration from the preceding schema,
verified dump/artwork restoration, preserved identities/data, rejected candidate readiness,
interruption at both database renames and immediate database shutdown with committed/uncommitted
writes. Container/systemd transport is substituted; PostgreSQL, CLI, migrations, hashes, archives
and restore/rollback code execute for real. This is not installed Podman/Fedora acceptance.

`python3 -m unittest discover -s packaging/release -p 'test_*.py'` covers signed host-tool selection,
fixed backup policy validation, interrupted timer reconciliation, migration confirmation and recovery
journal decisions; PostgreSQL cases skip unless the dedicated runner supplies its isolated root.
`cargo test --locked -p nahhasio-linux subtitle_attachments` checks retained subtitle reload and
replacement, original-file preservation, missing bytes, interrupted unpublished files and unsafe
selection rejection without changing real client state.

Production browser fixtures now build into `apps/linux/ui/.playwright-build/<port>/`, independently
of `ui/dist` used by Flatpak packaging. Parallel package builds cannot delete the preview's assets.
Fixture screenshot switches are disabled; review and capture the real local catalog instead.
Runtime assertions remain enabled without images.
The signing CI runs real GPG-verified application/AppStream pulls for both Alpha and RC branches.
