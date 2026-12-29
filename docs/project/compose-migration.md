# Compose migration

Compose replaced GTK on Linux in [0.5.0](../releases/0.5.0.md). Use the
[desktop follow-up](desktop-follow-up.md) for what changed after release and the
[roadmap](roadmap.md) for delivery order. Android phone and physical TV have separate gates.
Use [Beads](../development/tracker.md) for what is ready, blocked, or awaiting a product
decision. See the [released GTK feature baseline](current-product.md) for parity.

## Linux feature baseline

Compose has sign-in, Home, Browse and facets, Global Search, Work and episodes, Calendar, Planets,
Studios, People and Awards. The online personal workspace includes favorites, collection summaries,
viewing history, saved markers, profile and settings. The owner profile shows a UTC activity chart
from completed viewing records. Downloads separates account records from verified Linux device videos
and recent server jobs. Linux can save catalog snapshots, queue viewing changes, play verified downloaded
files, and preview and enqueue an administrator-reviewed YouTube import. Themes/trailers, film resume,
and Work/Watch discussion are wired. See Beads for installed and real-catalog acceptance.

Linux has a software libmpv path and Rust-owned torrent leases, with online revisioned progress.
The signed production Flatpak and the side-by-side test package have separate app IDs. Installed
playback, upgrade, and rollback need evidence on the target device. Android has an opt-in host
without Media3 playback.
See [viewer commands](../../apps/watch/compose/README.md) and [verification](../development/testing.md).

## Contextual desktop editors

Artwork Studio is approved for contextual artwork. The post-release desktop editor adds reviewed
work editing, media import and catalog queues. People, Studio and Planet metadata/membership
operations are also in source. The scope decision is tracked in `nah-scope`. The Rust transaction
checks authorization and revision. See the [0.5.0 upgrade requirements](../releases/0.5.0.md) for
migrations 0003 and 0004 and how they affect existing assignments.

## Progress checkpoint

The former dated checkpoint log remains at
`git show 70eaaae:docs/project/compose-migration.md`. See [verification](../development/testing.md)
for the difference between development checks and installed acceptance.

### Adaptive navigation direction

Reuse [the shared UI components](../desktop/compose-ui.md). Preserve the wide RTL rail, compact
glass navigation, logical Back, and keyboard focus restoration when porting destinations.

## Playback ownership

The shared Compose chrome uses a video-first viewport, an RTL title header, centered transport
controls, a chronological LTR timeline, and physical left/right double-tap skipping. Opening
and idle-pause overlays use the catalog work logo or title. The desktop binding implements
volume, mute and speed. The panels retain Nahhasio's episode
artwork and watched markers, registered home file, and separate audio and subtitle selection.
The [NuvioDesktop player](https://github.com/NuvioMedia/NuvioDesktop/tree/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/commonMain/kotlin/com/nuvio/app/features/player)
and [P2P overlays](https://github.com/NuvioMedia/NuvioDesktop/tree/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/commonMain/kotlin/com/nuvio/app/features/p2p)
were interaction references, not source or asset imports from the GPL-3.0 project. Linux wires
this chrome to libmpv. Android has the shared source but no player adapter wired yet. Server
lease status supports preparation and failure reporting; live torrent rates and peer counts
remain out of scope until the server can report them.

On Shadow, a cold public DHT metadata probe for the official Ubuntu 24.04.4 desktop torrent
timed out at 60 seconds before the bounded startup retry and completed in 5–7 seconds in
three fresh sessions after it. No payload files were selected. This verifies public DHT
metadata discovery on Shadow, not public video playback or connectivity from the family host.

The [Nuvio desktop torrent adapter](https://github.com/NuvioMedia/NuvioDesktop/blob/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/desktopMain/kotlin/com/nuvio/app/features/p2p/P2pStreamingEngine.desktop.kt)
uses a device-local engine and tracker-assisted discovery. Its
[native stream bridge](https://github.com/NuvioMedia/nuvio-engine/blob/371c9fa4f57cd8f025f3fec69d609fb44fee41c6/src/torrent/libtorrent_stream_bridge.cpp)
distinguishes a selected file from verified bytes and requests startup and seek ranges with
priority. Nahhasio keeps authorization, discovery and verified range delivery on the server.
Small decoder reads have a longer client deadline than the server's verification deadline and
retry a missing range once; metadata availability does not imply the first frame is ready.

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

See the [repository map](../development/getting-started.md#repository-map). Compose consumes the
shared OpenAPI contract. The Rust API and worker own catalog authorization and server-side media.

## Architecture

| Area                    | Target                                                                                                                                                                                                                                           |
| ----------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Application             | Kotlin Multiplatform with shared Compose screens and custom Nahhasio components. Keep screen layout, semantics and public interaction patterns in shared code where they fit.                                                                    |
| Screen state and routes | Typed in-memory routes, ViewModel and StateFlow. Evaluate Navigation 3 if it simplifies restoration. Keep durable tracking and settings outside navigation state. Share screen models and let phone/TV/desktop choose suitable layout and input. |
| API                     | Ktor Client, coroutines, kotlinx.serialization and Kotlin generated from the existing OpenAPI file. Network DTOs stay separate from screen state. Sessions, permissions and provider credentials retain their existing ownership.                |
| Artwork and local state | Artwork and local data must be scoped by server and account. Evaluate an image cache and persistent offline outbox when their workflows need them. Keep Rust transfer bookkeeping in its existing store.                                         |
| Linux                   | Compose Desktop/JVM, libmpv, system credential storage and a narrowly scoped native media adapter. Keep JNI types and native pointers out of shared screen code.                                                                                 |
| Android                 | Compose and Media3 for linked files. Use Compose for TV components where D-pad focus and TV interaction benefit. Evaluate mpv only with a specific format or device gap.                                                                         |
| iOS                     | Add a Compose/iOS host after the Android phone release. Start playback evaluation with AVPlayer, and evaluate MPVKit for format gaps and distribution constraints when supported fixtures justify it.                                            |

[Navigation 3](https://kotlinlang.org/docs/multiplatform/compose-navigation-3.html) ·
[OpenAPI Kotlin generator](https://openapi-generator.tech/docs/generators/kotlin/) ·
[Media3 formats](https://developer.android.com/media/media3/exoplayer/supported-formats) ·
[AVPlayer](https://developer.apple.com/documentation/avfoundation/avplayer)

Start with one Gradle project under [apps/watch/compose](../../apps/watch/compose/README.md). Extract a module
when a real platform boundary or build dependency needs it. Keep the existing contract and
account identifiers across the transition. Add dependencies along with the first feature that
uses them.

## Visual parity

Compare the same work and account at wide and narrow sizes on the real local development catalog.
Check Arabic and mixed-direction text, visible focus, back navigation and device input.
Use disposable data for mutation verification and distinguish this from installed acceptance.

## 0.2.1 foundation and playback proof

See [Compose checks](../development/testing.md#compose-and-server-contract-gates),
[the renderer guide](../desktop/player-production.md) and [Android assembly](android.md#assemble-the-phone-host).
Current acceptance and blockers are in Beads.

## Accepted desktop UI and next work

Preserve the accepted Home and Calendar direction, Work/Episode composition, card actions,
source presentation and Artwork Studio from the December 6 development review.
One window owner at a time; coordinate cross-feature files. Check Beads rather than this document
for active handoffs.

## Delivery order

The old GTK/React source is retired. Preserve compatible upgrades, rollback and device-state
continuity for already-installed clients. Native NixOS hosting and a scoped operator interface
precede a future UI SDK dashboard. See [product ownership](overview.md#product-ownership) and Beads.

## Playback and device migration

**Production desktop rendering direction.** Replace the software-frame preview with a thin
desktop adapter for the libmpv render API, targeting an OpenGL framebuffer on a host-owned native
surface. Reuse the legacy adapter's context, update and teardown discipline as reference, not its
GTK widget as a Compose dependency. Keep the existing authenticated byte transport and shared
player controls. This is a candidate, not an accepted implementation: first prove surface/overlay
composition, pointer and focus behavior, resize/fullscreen and context recreation on native
Wayland and XWayland. Compare first frame, CPU/RSS and dropped frames against the software preview
with hardware and software decode. GPU rendering does not itself prove hardware decoding or
zero-copy decode. Keep the current preview until an installed Flatpak proves the replacement;
do not make an external player window the regular viewing experience.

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
