# Verification guide

Use [Compose Hot Reload](compose-hot-reload.md) for read-only visual review against the local
catalog and disposable fixtures for writes. Report source, fixture and installed acceptance separately.

## Ordinary checks

```sh
devenv shell -- pnpm check
devenv shell -- pnpm -r test
devenv shell -- cargo test --workspace --locked
devenv shell -- cargo test --locked -p media-transfer --features http
devenv shell -- python3 tools/docs/check_docs.py
```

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

## Compose and server contract gates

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
Browser media cases live in `admin-server.spec.ts`; explicit batch-device confirmation is in
`work-page.spec.ts`. Use the independent fixture port during interactive UI review.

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
`cargo test --locked -p nahhasio-linux subtitle_attachments` checks retained subtitle reload and
replacement, original-file preservation, missing bytes, interrupted unpublished files and unsafe
selection rejection without changing real client state.

Production browser fixtures now build into `apps/linux/ui/.playwright-build/<port>/`, independently
of `ui/dist` used by Flatpak packaging. Parallel package builds cannot delete the preview's assets.
Fixture screenshot switches are disabled; review and capture the real local catalog instead.
Runtime assertions remain enabled without images.
The signing CI runs real GPG-verified application/AppStream pulls for both Alpha and RC branches.
