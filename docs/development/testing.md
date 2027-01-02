# Verification guide

Use [Compose Hot Reload](compose-hot-reload.md) for read-only visual review against the local
catalog and disposable fixtures for writes. Report source, fixture and installed acceptance separately.

## Quick checks

```sh
devenv shell -- cargo fmt --all -- --check
devenv shell -- cargo clippy --workspace --all-targets --locked -- -D warnings
devenv shell -- cargo test --workspace --locked
devenv shell -- cargo test --locked -p media-transfer --features http
devenv shell -- python3 tools/docs/check_docs.py
```

The [server CI job](../../.github/workflows/ci.yml) applies the bundled migration history to
disposable PostgreSQL 17. Use the isolated runners below for server and editor writes.

## Rust CLI and migration acceptance

```sh
devenv shell -- bash bin/test-rust-catalog
```

This starts and removes a private socket-only PostgreSQL cluster under `/tmp`; it never uses the
development/family `DATABASE_URL`. It exercises the bundled migration history, rollback, the shared
maintenance lock, guarded/audited mutations, reference/scoped lookup, redaction and the actual CLI
binary's JSON/exit behavior. It compares applied hashes and timestamps to the historical journal,
checks that reapplication is a no-op, and rejects altered or missing ledgers. The ignored Rust integration
test requires `NAHHASIO_TEST_DATABASE_URL` and refuses databases outside its named socket fixture.
Do not set that variable to the family catalog. These checks are local runtime acceptance, not
production migration, Fedora installation, native desktop or independent-backup acceptance.

The same script runs `apps/watch/server/tests/editor_postgres.rs` with private artwork storage.
It covers Planets, People/Studios, credits, JSON reviews, work create/review/save,
reference lookup, image upload/deduplication/assignment/rename/unlink/deletion, stale/tampered tickets,
retained files and old image paths, authorization, rollback and composite foreign-key deletion guards.
It compares the work export and all ten report presets with captured synthetic reference results.
It also checks whole-work merge import and rollback, typed aggregation, explicit
missing-reference creation, and native media commands including guarded purge with retained files.
By default this script makes no live provider requests. For an explicit provider smoke check,
run `devenv shell -- env NAHHASIO_LIVE_PROVIDER_ACCEPTANCE=1 bash bin/test-rust-catalog`
with the optional credentials described in [Environment configuration](getting-started.md#environment-configuration).
The probe reports candidate counts and warnings. It fails when a provider enabled through the
environment returns no candidates. Real artwork downloads, broad catalog-shape parity,
Fedora/container/native UI and production transfer require separate acceptance. No live catalog
mutation is authorized by this script.

## Rune Watch gates

Run the [pinned Rune tools](../project/rune-migration.md#rune-development) to check native
windows, element trees, scripted input, screenshots and accessibility. Test trusted HTTPS and
the authenticated viewer against the same disposable catalog used by Compose:

```sh
devenv shell -- bash bin/test-compose-viewer --rune
devenv shell -- cargo test --locked -p nahhas-watch -p nahhas-ui --all-targets
```

The Rune journey uses a fresh socket-only PostgreSQL cluster and an explicitly trusted test CA.
It exercises the current Rust server, and rejects a wrong hostname, unknown CA and changed
server UUID. It also checks keyboard sign-in, Arabic RTL sidebar placement, compact member
navigation, administrator Settings visibility, password changes, appearance persistence and
server switching. Card coverage includes Home artwork, work previews by right-click, episode
previews by hold, person previews from the keyboard, and studio-filtered Browse. Set
`NAHHAS_RUNE_VIEWER_CAPTURES` to an existing private directory to retain
screenshots and trees. This test does not require a desktop session or the Compose profile.
The Home captures also cover the inset page frame, movie-only releases, the Continue Watching
carousel and work picker, responsive family and upcoming panels, the floating right-edge
sidebar, and synthetic keyboard and magnify events.
The Work details fixture checks banner and logo rendering. The episode preview test
checks Up/Down navigation through the action menu.
The discovery journeys check episode kind, live search and scroll-triggered loading, opening
Episodes from Home, Arabic names matched by a Latin alias, role selection, studio shape,
administrator visibility, and planet search.
Browse captures cover category counts, the poster fan, and hold-to-preview.
Global Search covers pointer and shortcut access, Arabic and Latin aliases, keyboard selection,
recent queries, and focus restoration. The HTTP fixture checks paginated groups and visibility
for ordinary members, restricted accounts, and administrators.

For native playback in a separate Weston session:

```sh
devenv --profile rune-test shell -- nahhas-watch test-player
devenv --profile rune-test shell -- nahhas-watch test-player --torrent-only
```

The torrent smoke check covers source discovery, lease startup, moving video and close with a
loopback seeder. It runs independently of device-file, subtitle and fullscreen checks. Real
providers and public peers require separate acceptance.

## Compose and server contract gates

Run the [Compose desktop suite and disposable viewer runner](../../apps/watch/compose/README.md).
The runner exercises the Kotlin transport with a synthetic Rust/PostgreSQL server and a loopback
seeder; it does not prove public-peer availability or installed playback. Use
`devenv shell -- bash bin/test-compose-viewer --server-only` for HTTP and torrent cases without
Gradle. The desktop fixture run isolates its test outputs and project cache from the normal
Compose build. The server image recipe enables `torrent-playback`; separately verify the built
image, private cache setup and add-on configuration. Request `Prefer: include=torrent-playback` on
`GET /api/v1/server/info` for the configured capability without changing the legacy response.

The Compose compatibility comparison checks OpenAPI against the numbered release baseline.
The disposable viewer runner validates login, viewer state, media redaction and range delivery
against the real Rust server. Rust tests validate JSON responses directly against OpenAPI.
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
devenv --profile compose shell -- apps/watch/compose/gradlew -p apps/watch/compose desktopTest
devenv shell -- python3 apps/watch/compose/gradle/check-kotlin-format.py
```

Declared versions live in `apps/watch/compose/gradle/libs.versions.toml`. The wrapper verifies its
distribution checksum; desktop compile/test runtime configurations use `gradle.lockfile`.
Refresh it intentionally with `desktopTest --write-locks` on Linux. Android transitives and
Gradle plugin artifacts are not covered by this desktop lock. Kotlin 2.5.0 passed desktop
compilation and non-server desktop tests in a scratch copy with Gradle 9.8.0 and Compose 1.12.2;
the main build remains on 2.4.21 until the Android toolchain is also verified.

## Server administration services

`devenv shell -- bash bin/test-account-profile` now also exercises real Overview/Settings handlers
in the same synthetic socket-only database and a temporary `NAHHASIO_CONFIG_ROOT`. It checks
admin/member/revoked-device access, server rename and provider revision conflicts, persisted masked
key status, shared-provider reload/disable, and readiness rejection of an incompatible migration
ledger. The fixture deletes its database and credential directory afterward. It never uses the
family database or calls real providers.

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
For interactive catalog and media checks, use the [desktop review checklist](../project/desktop-follow-up.md#review-checklist).

## Disposable host recovery rehearsal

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
The [release trust CI job](../../.github/workflows/ci.yml) tests real GPG-verified application and
AppStream pulls for both Alpha and RC. For installed-client verification, use the
[Flatpak guide](../../packaging/flatpak/README.md#verification-boundary).
