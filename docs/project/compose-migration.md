# Compose client migration

[Delivery plan](0.2x-plan.md) · [Current client architecture](../desktop/architecture.md) ·
[Linux playback stability](viewer-plan.md#linux-playback-stability) · [Android](android.md)

The target is a full replacement of the GTK/WebKit and React viewer and admin clients with a
shared Kotlin Multiplatform and Compose Multiplatform application. Preserve Nahhasio's Arabic
RTL identity and the existing journeys as each feature moves. React is a functional and visual
reference, not a pixel-copy requirement. Use Nuvio as a reference for platform architecture,
native media and useful interactions. Improve and review the Compose UI as features move.
Build and verify the replacement in
parallel with the numbered Linux client. The Rust/Axum backend, PostgreSQL, Rust torrent engine,
and static product website continue through the transition.

## Progress checkpoint

**2026-12-02 — Linux development preview, not a cutover.** The current GTK/React client is still
the complete Linux application. The next public Linux release target is **0.5.0**; the 0.2.x labels
below are internal checkpoints. The evidence here is from development fixtures, not a new
installed or published artifact.

| Area                        | Verified so far                                                                                                                                                                                    | Still needed                                                                                                                                                                    |
| --------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Connection and accounts     | Save and switch libraries, verify server identity and per-origin CA trust. Email sign-in and sign-out work with an in-memory session.                                                              | LAN acceptance, remembered profiles, renewal, secure platform storage and legacy adoption or reauthentication.                                                                  |
| Viewer and design           | Read-only Browse, search, artwork, Work, episodes and Back against the real Rust server with disposable data. Arabic RTL preview tested in narrow, short and wide X11 windows.                     | Home, remaining viewer surfaces and controls, tracking, preferences, and side-by-side design, keyboard and accessibility acceptance against the reviewed Nahhasio client.       |
| Playback and device state   | Local, linked and catalog-selected torrent videos share the Compose/libmpv player. Disposable runs check moving frames, seek, track selection, return to the episode and authorized server ranges. | Verify actual public peers and installed playback. Port provider embeds, durable progress, downloads, transfers and offline recovery.                                           |
| API, access and admin       | Canonical OpenAPI generation and a 0.2.0 candidate compatibility check for nine preview endpoints. Restricted-account denials verified on the preview path.                                        | Port admin workflows; verify permissions across all migrated surfaces and rehearse rolling compatibility. The existing denial test is not a full family-policy implementation.  |
| Cutover and other platforms | Linux is the primary development target. The shared Android target and app host are configured; APK assembly still needs an Android SDK on Shadow.                                                 | Verify Android phone and TV independently. Native Wayland, GPU playback, installed Flatpak, signed upgrade and rollback, and device-state migration remain Linux cutover gates. |

**2026-12-03 — torrent source contract.** The authenticated Rust server discovers and validates
opaque torrent choices for an exact catalog target using the [shared Rust add-on adapter](../../crates/torrent-sources).
The disposable [viewer runner](../../apps/client/README.md) verified denied access before provider
lookup, session binding, stale mapping rejection, files-only policy, response redaction and
provider outage/retry. GTK retains its existing configuration. That first contract validated
a selection without opening a transfer.

**Server playback lease checkpoint.** The disposable viewer runner started a catalog-selected
torrent against a loopback seeder, fetched exact verified bytes at three offsets, renewed the
lease, and verified files-only revocation and payload cleanup. The local Rust build uses
`--features torrent-playback` and an opt-in private `NAHHASIO_TORRENT_CACHE_ROOT`. The current
profile permits one transfer, two range readers and an 8 GiB selected file, uses a 40-second
renewable lease, and does not send the server to upstream add-on tracker URLs. Public discovery
and peers, the production server image, and actual household performance are not verified.

**Compose catalog playback checkpoint.** The disposable viewer tests use a generated clip with
Arabic audio and subtitles. Episode → Select Source → Play → Seek → Back passed through the server
lease and libmpv, including track selection and retained position within the open Work.
The server test covers cancellation during metadata lookup and a bounded no-peer failure.
The old desktop-only torrent helper is retired; the test seeder remains loopback-only.

**Local visual checkpoint.** The player uses a shared Compose overlay with progress, buffering,
next-episode, source and track controls, plus desktop fullscreen and keyboard behavior. The
[side-by-side preview](../../apps/client/README.md#local-visual-review) runs both clients from
the same fixture. On Shadow, the disposable integration verified source switching and next-episode
routing for linked and torrent media. The normal Compose window on isolated X11 verified Space,
F11 and Escape, auto-hide and pointer reveal, and subtitle clearance above the timeline. This is
development evidence, not native Wayland or installed Flatpak acceptance. React remains the
reference for the viewer shell: its compact navigation rail, Browse filter row, card density and
richer Work details are not yet matched.

**Visual correction.** React remains the reference for the main application. Compose uses its
right-side navigation rail (bottom navigation in compact windows), layered sign-in, denser
poster grid, and full-width Work hierarchy. Home is a first, read-only featured slice; Browse
has server-backed sorting and watch-state filtering, not the full React refinements and views.
The player deliberately takes a different direction: lower-third identity and time, separate
transport and media controls, and an in-player drawer. Opening the source drawer does not end
playback; selecting a different source uses the existing authorization and lease path.
Shadow's disposable-server check exercised the Home feed, watch-state filtering and in-player
source switching. The 0.2.0 contract comparison now includes Home (10 paths and 44 schemas).
Side-by-side visual review used Chromium and the normal Compose window at 1100×720. The
compact Work layout was checked at 390×720 and the player at 1366×850 fullscreen on isolated X11.

**Browse foundation.** The window root and viewer shell paint the full viewport independently
of content width. The desktop rail expands over content on hover or keyboard focus; compact
windows retain bottom navigation. Browse and Home share catalog cards, with bounded hover
motion, a contextual Work preview, and optional server-derived status, score and watched progress.
Compose Browse offers session-local poster, banner and logo layouts and display controls.
React still owns the complete table, saved views, grouping and tracking actions.
Desktop tests and the disposable-server integration passed. Isolated X11 captures exercised
the 390×720 compact Browse, the 1100×720 rail, card and menu interactions, and a 1920×1040
resize of sign-in and Browse. This does not establish a fix for compositor-specific maximize
behavior on the user's session.

**Next implementation:** review Browse and window sizing on Shadow before proceeding to Work,
then close the remaining Home and navigation gaps. Account-synced progress and Android
build/playback verification remain separate. Production deployment, the OptiPlex benchmark and
final installed Flatpak acceptance resume once the local app is further along.
See the [Compose preview](../../apps/client/README.md) for the commands and fixture scope.
New features remain separate from migration parity.

## Playback ownership

Linux is the primary target; Android phone and Android TV are the other current targets.
The shared playback flow owns source selection, navigation, presentation and recovery. Each
source keeps its appropriate transport and player: authenticated server media, server-owned native
torrent, a platform embed surface, permitted direct HTTPS, or local/device video. Do not route
embeds through a native decoder, or local and authorized downloaded files through a server.

Native torrent playback requires an available home server. The existing Rust engine downloads
verified pieces for a short-lived, authenticated, renewable and revocable lease. Clients decode
the original bytes in libmpv or Media3; no transcoding. Provider credentials, torrent identities,
trackers and cache paths stay server-side. Recheck account/session, catalog mapping and source
policy on playback and renewal. Keep private temporary storage, connection counts, buffers and
background work bounded; clean up on close, cancellation and lease expiry. Play does not create
a managed download or save a work. Device playback remains independent when authorized for offline
use. Keep the transfer boundary replaceable, but do not maintain a second Compose torrent engine.

Separate discovery, authorization, resolution, transfer ownership and playback at those actual
boundaries. A future resolver may produce a sensitive, expiring direct HTTPS URL and allow the
client to play it without the torrent engine or a server relay where account rules, security and
provider terms permit. Debrid preparation may be asynchronous and support cached and uncached
sources. Do not add a Debrid integration or assume a shared household credential is permitted.

Benchmark on the actual 16 GB / 1 TB Dell OptiPlex Micro with one concurrent viewer, not just
against development fixtures. Record cold and warm latency, first visible frame, sustained
buffering, seek recovery, both ends' CPU/RAM, disk and temporary payload usage, throughput and
cleanup after close, cancellation and unexpected disconnection. Development measurements do not
establish installed Linux or Android TV acceptance.

## Monorepo layout

| Path                                                                                                  | Owns                                                                                                                                                                                                                            |
| ----------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [apps/client](../../apps/client/README.md)                                                            | One Gradle workspace for shared Kotlin and Compose code. Linux is the first development target. Add Android phone, Android TV and iOS hosts here as the workflows need them. Share the API, features, design system, and tests. |
| [apps/server](../../apps/server) and [crates](../../crates)                                           | Rust/Axum server, catalog and worker logic, libmpv and Rust torrent responsibilities. Give clients small platform bindings instead of duplicating the native media engine.                                                      |
| [packages/api-contract](../../packages/api-contract) and [packages/database](../../packages/database) | The canonical OpenAPI source and PostgreSQL migration history, respectively. All clients use the same server contracts.                                                                                                         |
| [apps/website](../../apps/website) and [packaging](../../packaging)                                   | Product website and platform-specific packaging. Keep platform install/update paths independent while keeping code, docs and fixtures in one repository.                                                                        |

The Nuvio repos show useful platform and engine boundaries. Android TV is a Compose target.
Samsung Tizen and LG webOS use different runtimes, as NuvioTVSmart's JavaScript implementation
illustrates. Evaluate a separate smart-TV host inside this repo only for hardware the family
uses. Prioritize Linux and Android phone first. [Nuvio Desktop](https://github.com/NuvioMedia/NuvioDesktop) ·
[Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile) ·
[Nuvio TV Smart](https://github.com/NuvioMedia/NuvioTVSmart) ·
[Nuvio engine](https://github.com/NuvioMedia/nuvio-engine)

## Architecture

| Area                    | Target                                                                                                                                                                                                                            |
| ----------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Application             | Kotlin Multiplatform with shared Compose screens and custom Nahhasio components. Keep screen layout, semantics and public interaction patterns in shared code where they fit.                                                     |
| Screen state and routes | Navigation 3, typed route keys, ViewModel and StateFlow. Keep durable tracking and settings outside navigation state. Share screen models and let phone/TV/desktop choose suitable layout and input.                              |
| API                     | Ktor Client, coroutines, kotlinx.serialization and Kotlin generated from the existing OpenAPI file. Network DTOs stay separate from screen state. Sessions, permissions and provider credentials retain their existing ownership. |
| Artwork and local state | Coil 3 with account/server-scoped caching where content is private. Start with SQLDelight when the first offline or pending-change feature needs SQLite. Keep Rust transfer bookkeeping in its existing store.                    |
| Linux                   | Compose Desktop/JVM, libmpv, system credential storage and a narrowly scoped native media adapter. Keep JNI types and native pointers out of shared screen code.                                                                  |
| Android                 | Compose and Media3 for linked files. Use Compose for TV components where D-pad focus and TV interaction benefit. Evaluate mpv only with a specific format or device gap.                                                          |
| iOS                     | Add a Compose/iOS host after the Android phone release. Start playback evaluation with AVPlayer, and evaluate MPVKit for format gaps and distribution constraints when supported fixtures justify it.                             |

[Navigation 3](https://kotlinlang.org/docs/multiplatform/compose-navigation-3.html) ·
[OpenAPI Kotlin generator](https://openapi-generator.tech/docs/generators/kotlin/) ·
[Media3 formats](https://developer.android.com/media/media3/exoplayer/supported-formats) ·
[AVPlayer](https://developer.apple.com/documentation/avfoundation/avplayer)

Start with one Gradle project under [apps/client](../../apps/client/README.md). Extract a module
when a real platform boundary or build dependency needs it. Keep the existing contract and
account identifiers across the transition. Add dependencies along with the first feature that
uses them.

## Visual parity

Preserve the reviewed user journeys, Arabic RTL behavior, and recognizably Nahhasio typography,
artwork and semantic colors. Refine hierarchy, layout and controls where the target benefits.
Translate the existing semantic tokens into Compose and reuse the fonts and assets that still
serve the design. Use screenshots from the same
catalog fixtures and viewports in React and Compose to check empty, loading, error, and ready
states as well as the normal page. Compare keyboard focus, motion, and return paths on the
actual target. Start with server selection and login, then Home, Browse, Work, Watch, and admin.
Review meaningful design changes during each migration slice, not only after cutover.
[React design rules](../desktop/design-rules.md) ·
[Sign-in and profile reference](../desktop/design-references.md#sign-in-and-device-profiles)

## 0.2.1 foundation and playback proof

1. **Contract gate.** Validate the canonical OpenAPI document, regenerate TypeScript and the
   Kotlin models in use, and run their observable contract tests. Add a comparison against the
   previous supported contract before expanding authenticated routes. Review removed fields,
   narrowed values, new required inputs and changed success or error responses. Rehearse a
   rolling upgrade with both clients against the supported server versions.
   The [viewer contract check](../../packages/api-contract/README.md) compares connection,
   session, catalog, artwork and linked-media endpoints against the 0.2.0 candidate baseline.
2. **Desktop playback before broad UI work.** Prove local libmpv frames from Compose first and
   reuse the Rust media engine through a small native adapter. Use a moving, generated fixture
   with known audio and subtitle tracks. Compare native Wayland and XWayland as distinct
   results. Verify software and GPU decoding, visible frame pacing, resize, fullscreen and
   surface recreation. Run the same case in a development build and a test Flatpak, including
   Fedora Atomic. A failed display backend stays an explicit support gap.
   The [local playback proof](../../apps/client/README.md#linux-playback-proof) covers the
   software frame path on Shadow. OpenJDK reported its X11 toolkit in the Wayland session,
   and Compose drew changing RGB frames before, during and after fullscreen. Native Wayland,
   GPU decoding, audio and subtitles, visible-pixel review and Flatpak remain separate checks.
   The former desktop-only proof drew changing frames on isolated X11 through fullscreen and
   after a seek. Both tested in-process libtorrent disk backends replaced JVM signal handlers
   and crashed Compose on seek. The [server-owned loopback test](../../apps/client/README.md#loopback-torrent-playback)
   now verifies catalog selection and the production range route instead of the retired pipe helper.
3. **Android alongside desktop.** The shared KMP Android library target and separate
   Android application host are early architectural requirements, not spare-capacity work.
   Build the same server probe and connection state on both
   targets, then start LAN trust and the local Media3 fixture. Android phone, Android TV,
   desktop and future iOS have independent build and acceptance records.
   [Official Android KMP module guidance](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html)
4. **Shared conventions.** Use a shared module for feature state, UI, navigation, design tokens
   and generated API DTOs. Keep credential stores, window and media surfaces, and client HTTP
   engines in platform adapters. Use ViewModel and StateFlow at screen lifetimes. Centralize
   dependency versions as hosts split. Verify common logic in tests, then Arabic RTL, keyboard
   or D-pad focus, text scaling, accessible names and reduced motion on the target.
   The [desktop library-picker preview](../../apps/client/README.md) saves and rechecks connections
   with per-origin trust. The email sign-in preview uses an in-memory session. Continue with LAN
   acceptance, shared host support, and secure remembered sessions.
5. **Server access before rollout.** Start access enforcement in 0.2.1 and verify essential
   authorization before onboarding an additional client, exposing external titles, or allowing
   remote access. Include direct media and artwork lookups in the verification. Keep admin
   permission UX and optional policy expansion separate. [Access plan](account-access-plan.md)
6. **Performance baseline.** On the same machine and fixtures, record cold and warm time to a
   usable window, idle RSS and CPU, scrolling frame pacing, cached and uncached artwork loads,
   and playback CPU, RAM, dropped frames and time to first visible frame. Record the runtime,
   graphics path, scale, fixture and repeat count. Start with the shared connection and native
   playback fixtures. Add shelf and image comparisons when Compose can render the same views.
7. **Development tooling.** Use the official AGP 9 migration skill as a reference for the Android
   module split. Keep project-specific guidance in AGENTS.md and these owning docs. Pilot Compose Hot
   Reload MCP on a disposable desktop profile to check screenshots, semantics and reload time.
   Its JetBrains Runtime and MCP setup belong in the development workflow. Keep ordinary Gradle
   tests and packaged acceptance independent of that pilot.
   [Kotlin AI skills](https://kotlinlang.org/docs/kotlin-ai-skills.html) ·
   [Compose Hot Reload MCP](https://kotlinlang.org/docs/multiplatform/compose-hot-reload.html#mcp-server-for-ai-agents)

## Delivery order

The next public Linux release target is [0.5.0](0.2x-plan.md#phases). The original 0.2.x labels
below identify internal checkpoints. They are not intervening public releases.

| Target    | Client work and acceptance                                                                                                                                                                                                         |
| --------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **0.2.1** | Prove Compose Desktop and libmpv, establish the Android target and app host, and validate the shared API, engineering foundations, server access and benchmarks. Keep critical GTK fixes in scope.                                 |
| **0.2.2** | Preview secure sign-in and an essential read-only Browse → Work → episode journey. Keep provider-assisted catalog features on their own delivery track.                                                                            |
| **0.2.3** | Port essential viewer, admin, playback, transfer and offline paths. Verify React design parity and entry-point behavior. Widen optional features after these flows are working.                                                    |
| **0.2.4** | Cut over Linux when essential workflows, target playback, signed update and rollback, credential and device-state adoption, and server compatibility pass. Optional catalog or provider changes ship independently.                |
| **0.2.5** | Target the signed Android phone APK. Accept and ship TV separately on working hardware, and keep the Linux release independent.                                                                                                    |
| **Later** | iOS host and player, Android torrent/advanced format work, and additional desktop targets where packaging and device demand justify them. Retire the old native client at verified parity and after an upgrade/rollback rehearsal. |

Use the [product inventory](current-product.md) to check existing viewer and admin capabilities.
Ship essential viewer and admin parity before widening product scope. External titles, additional
providers, advanced discovery, custom shelves and notifications have separate rollout decisions.
Limit legacy GTK work to critical playback, usability and data-safety fixes.

## Cutover and maintenance

Retire the old GTK/WebKit application, React viewer/admin workspace, bridge, build profiles,
obsolete tests and dependencies before publishing 0.5.0, after Compose passes the relevant Linux viewer,
admin, playback and device-state scenarios. Move each still-relevant test or fixture to its
new owner before deleting the old build path. Preserve the old numbered release and installed
profile through the upgrade and rollback rehearsal. Verify that the previous signed client
still connects, signs in and reads its supported catalog after the server upgrade. Verify
that returning to the previous client preserves account data, media and pending progress.
Adopt credentials only through a compatible secure platform store after checking server and
account identity. Require reauthentication when secure adoption is unavailable. Keep server and
website tooling and shared Rust code that the product still uses. Cutover depends on these
acceptance checks and essential workflows. Optional catalog or provider changes ship separately.

Maintain a small set of tested, pinned dependencies and one shared server configuration for
family clients. Update dependencies in batches after running connection, playback and
upgrade fixtures. Use [shared add-ons](provider-plan.md#shared-add-on-capabilities) to extend
source coverage without maintaining a large collection of scrapers or per-device settings.

## Playback and device migration

- **Reproduce current issues now.** Test the same fixture as a local file, linked HTTPS file and
  controlled torrent. Measure time to metadata, first bytes, file loaded and first visible
  frame separately. Compare stalls and seek recovery, a slow or unavailable source, switching
  mid-load, and exit/reentry. On Fedora Atomic verify the provider WebKit embed separately,
  including the windowed/fullscreen round trip.
- **Prove the new video surface early.** Bring up libmpv with the same local fixture before
  porting playback controls. Verify windowed rendering, resize, maximize and fullscreen,
  surface recreation and returning to the same Work. Test both a packaged Fedora client and
  the development platform. A player clock or a loaded event is insufficient evidence of
  visible video.
- **Reuse native media responsibilities.** Introduce the smallest Kotlin/native boundary for
  playback session, observable state, surface lifecycle, and a seekable transfer source.
  Keep the existing Rust libtorrent engine and gateway. Preserve source-specific errors and
  independent Play, Save work, Download to device and Download to server actions. Evaluate
  provider embeds as a contained platform capability with the existing security boundary.
- **Adopt device state explicitly.** Inventory server identities, private CA enrollment,
  remembered-account credentials, preferences, downloads, transfer jobs and pending progress
  separately. Reuse existing file and transfer identity where feasible. Make any importer
  repeatable, scoped to the same server and account, and safe across interruption. Test with
  disposable old profiles. Verify upgrade, downgrade and recovery before changing the default
  Linux artifact.

Use the [playback stability plan](viewer-plan.md#linux-playback-stability) for diagnostic fixtures.
Use the [pre-Android migration](../catalog/pre-android-migration.md) for server-side data decisions.
