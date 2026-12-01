# Compose client migration

[Delivery plan](0.2x-plan.md) · [Current client architecture](../desktop/architecture.md) ·
[Linux playback stability](viewer-plan.md#linux-playback-stability) · [Android](android.md)

The target is a full replacement of the GTK/WebKit and React viewer and admin clients with a
shared Kotlin Multiplatform and Compose Multiplatform application. Preserve Nahhasio's Arabic
RTL design and the existing journeys as each feature moves. The current React client is the
visual baseline for the port. Nuvio is a reference for platform architecture, native media
integration, and individually approved interaction ideas. Build and verify the replacement in
parallel with the numbered Linux client. The Rust/Axum backend, PostgreSQL, Rust torrent engine,
and static product website continue through the transition.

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

Port the reviewed React screens with their existing colors, typography, artwork, layout,
spacing, control sizes, icon placement, and Arabic RTL behavior. Keep the same information
order and available actions for viewer and admin. Translate the existing semantic tokens into
Compose and reuse the fonts and assets as their screens move. Use screenshots from the same
catalog fixtures and viewports in React and Compose to check empty, loading, error, and ready
states as well as the normal page. Compare keyboard focus, motion, and return paths on the
actual target. Start with server selection and login, then Home, Browse, Work, Watch, and admin.
Record product improvements such as new navigation options as separate, reviewable changes
after the affected source screen is matched.
[React design rules and references](../desktop/design-rules.md)

## Delivery order

| Target    | Client work and acceptance                                                                                                                                                                                                                                                                                         |
| --------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **0.2.1** | Bootstrap the Compose desktop target and validate the read-only server probe against a disposable server. Port server selection and trust next. Reproduce and address current Linux playback problems in parallel, so the existing release remains useful while the new client matures.                            |
| **0.2.2** | Compose preview for server sign-in and a full read-only Browse → Work → episode journey. Check Arabic RTL, role-filtered results, LAN trust, and return focus. Continue using the current Linux admin for the provider-assisted editor and operator flows while the Compose catalog surfaces come up.              |
| **0.2.3** | Complete everyday viewer and playback flows in the preview: Home, Browse, My Library, shelves, posters, top bar/sidebar, Watch, tracking, and linked-file playback. Add the libmpv surface and torrent work only as their controlled acceptance passes.                                                            |
| **0.2.4** | Target Linux cutover once viewer, admin, playback, transfer and update parity are established, and legacy device-state adoption is rehearsed. If a capability is still missing, extend the preview and keep the supported numbered Linux path available. The catalog migration stays a separate server checkpoint. |
| **0.2.5** | Ship the first Compose Android phone APK against the supported server. Ship TV in the same milestone only after physical D-pad and playback acceptance. The phone milestone depends on its own supported server/media flow and can proceed while remaining Linux-specific work is finished.                        |
| **Later** | iOS host and player, Android torrent/advanced format work, and additional desktop targets where packaging and device demand justify them. Retire the old native client at verified parity and after an upgrade/rollback rehearsal.                                                                                 |

Use the [product inventory](current-product.md) to check existing viewer and admin capabilities.
Avoid implementing the same new surface twice during migration. Keep user-visible defect fixes
and data-safety fixes available in the active app.

## Cutover and maintenance

Retire the old GTK/WebKit application, React viewer/admin workspace, bridge, build profiles and
tests from the active tree after the Compose replacement passes the relevant Linux viewer,
admin, playback and device-state scenarios. Move each still-relevant test or fixture to its
new owner before deleting the old build path. Preserve the old numbered release and installed
profile through the upgrade and rollback rehearsal. Keep server/website tooling and shared
Rust code that the product still uses.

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
