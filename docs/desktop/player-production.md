# Production Compose player

[Compose migration](../project/compose-migration.md#playback-and-device-migration) ·
[Verification](../development/testing.md#compose-and-server-contract-gates)

## Linux renderer policy

The current default is the **bounded software fallback**. Keep it supported after a GPU
cutover for systems where the GPU renderer cannot initialize or is not supported. It uses
software decoding and rendering, and copies each rendered RGB frame through JNI. Its target
follows the viewport aspect but is capped at 1920 pixels per edge and 2,073,600 pixels total;
it is not a native 4K or HiDPI path. Automatic fallback from the GPU host is not implemented.

The **production objective** is a GPU surface at the viewport's physical pixel dimensions.
libmpv renders video and subtitles there, and Compose draws over the result without a
per-frame JVM pixel copy. This does not imply zero-copy hardware decoding: the experiment
used copy-back where available. Hardware decoding is opportunistic, not a requirement for
GPU presentation. Validate software decoding on the GPU surface separately from the CPU
fallback, and do not require any one vendor, driver, or decode API.

Keep the GPU host opt-in until native Wayland and XWayland pass playback, recovery, pacing,
and image-quality checks across representative drivers. Use actual compositor presentation
feedback where available; host swaps are diagnostic only. SDR and HDR-to-SDR handling,
subtitle sharpness, and source aspect need independent checks. The experiment has not
established native HDR, cross-vendor window acceptance, or installed Flatpak behavior.

## What causes the current gap

- The desktop preview used to hard-code a 640×360 RGB frame and scale the raster into the
  viewport. That discarded video and subtitle detail before Compose drew either. The normal
  desktop entry point now asks libmpv to rasterize to the measured viewport aspect and size,
  capped at 1920 pixels per edge and 1080p worth of pixels. Resize also redraws a paused frame.
  The software path still copies RGB through JNI and does not own compositor presentation
  timestamps. This is a bounded improvement for the default player, not the 4K GPU cutover.
  See the [native preview](../../apps/client/src/desktopMain/native/playback_proof.c) and
  [Compose desktop adapter](../../apps/client/src/desktopMain/kotlin/io/nahhasio/client/DesktopPlayer.kt).
- NuvioDesktop **0.1.41-alpha** uses different hosts. Its [Linux bridge](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/native/linux/player_bridge.cpp#L1830-L1920)
  embeds mpv's own `vo=gpu` window into an AWT X11 child using `wid`. It tries X11 EGL, then
  X11 Vulkan with copy-back decoding. Its [WebKit controls](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/native/linux/player_bridge.cpp#L739-L767)
  are composited by mpv from alpha snapshots when active, not by resampling video through
  Compose. That is an X11/XWayland path, not native Wayland. Its
  [macOS bridge](https://github.com/NuvioMedia/NuvioDesktop/blob/61ffbf9fe212bd64c37b58e6b60d891076bd3d21/composeApp/src/desktopMain/native/macos/player_bridge.mm#L725)
  uses libmpv's OpenGL render API instead.
- Nuvio's [desktop CSS](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/resources/player-ui/controls.css#L3-L110),
  [controls markup](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/resources/player-ui/controls.html#L240-L321),
  and [interaction logic](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/resources/player-ui/controls.js#L2690-L2785)
  are the visual reference, not its shared mobile Compose controls. Its viewport breakpoints,
  large central transport, physically ordered action pill, fades, time labels, and per-panel
  focus and autohide behavior are a complete system. Designer owns one independent implementation
  of these behaviors in Compose. Keep transport, time and tool geometry LTR and Arabic text
  bidi-aware. Do not copy upstream GPL-3.0 source, icons, strings, or assets.
- Nuvio applies appearance settings separately for plain text and [authored ASS/SSA](https://github.com/NuvioMedia/NuvioDesktop/blob/ba5fa773593395ea17485427c656dfc0e2538ac2/composeApp/src/desktopMain/native/linux/player_bridge.cpp#L1694-L1743).
  Preserve authored styling and positioning by default in Nahhasio. Plain-text font, scale,
  outline, shadow and safe placement are a separate policy; test Arabic shaping and Latin
  fallback with libass, not with a Compose text overlay. Keep bitmap subtitles native.

## Integration order and acceptance

1. **Prove one composited surface before replacing the default.** Use a host-owned,
   viewport-sized OpenGL target with the [libmpv render API](https://github.com/mpv-player/mpv/blob/v0.41.0/include/mpv/render.h#L50-L112),
   a single context owner, asynchronous state delivery and presentation timing. Render video
   and libass at physical view resolution, preserve source display aspect and color metadata,
   and keep overlays in the same compositor path. The current headless EGL probe establishes
   rendering and decode only. Normal Compose AWT drawing
   [records a Skia picture](https://github.com/JetBrains/skiko/blob/v0.150.2/skiko/src/awtMain/kotlin/org/jetbrains/skiko/SkiaLayer.awt.kt#L601-L640)
   before GPU replay. A Compose draw callback is not a supported current-GL-context hook.
   First test the [documented Swing/Compose blending option](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-desktop-swing-interoperability.html)
   without forking Skiko. If input or stacking fails, evaluate co-rendering a Compose scene on
   the host's framebuffer before changing the desktop host. The Compose scene API is internal,
   so that alternative also needs a pin and an explicit maintenance decision. Do not make X11
   child-window embedding or per-frame CPU readback the production path.
2. **Prove quality before switching renderers.** Record actual renderer, hardware decoder,
   source and framebuffer dimensions, aspect/crop and scale, display refresh, first presented
   frame, frame pacing, dropped/delayed frames, CPU/RSS and color handling. Separate software
   decoding on the GPU surface from software rendering. Test hardware interop and software
   fallbacks; do not make NVIDIA-specific decode required. Compare windowed, fullscreen,
   resize, fractional scaling and surface recreation with 1080p/4K and non-16:9 sources.
   Review plain Arabic, English and mixed-direction captions plus positioned ASS and PGS.
3. **Measure torrent stages separately.** Keep Rust server-owned verified pieces, authorization
   and revocable leases, and client-side decoding. Lease readiness means file selection, not
   playable buffered bytes. Record discovery, metadata/lease, first verified reads, first
   presented frame, seek recovery, stalls, cancellation and cleanup. Change cache, request
   sizing or timeout policy only when the stage data shows which one is responsible. Compare
   the same known file locally, over linked HTTPS, under controlled loopback and with public peers.
4. **Compare the applications, not just test output.** Use the same permitted media, app build,
   measured viewport, display scale and timestamp. Record paused/playing, hidden/visible controls,
   scrubbing, audio/subtitle/source/episode panels, resize and fullscreen. Keep captures private
   and use the real local catalog for visual review. Designer reviews layout and behavior;
   engineering signs off on video, subtitles, media state and presentation metrics.

## Opt-in GLFW window candidate

The commands and measurements below describe the isolated GLFW snapshot. The current checkout
has a conflicting GTK window source alongside the GLFW build flags; reconcile the source,
build and launch entry point before using the commands from the main checkout.

`devenv --profile compose shell -- bash bin/nahhasio-compose-gl-review /absolute/path/to/video.mkv`
starts the local review host; it does not change the default viewer renderer or open a catalog.
Use a permitted local video with embedded subtitle tracks, or losslessly mux the reference
subtitles before comparing both apps. Set `NAHHASIO_RENDER_REVIEW_BACKEND=wayland` or `x11` to
choose an explicit backend, and `NAHHASIO_RENDER_REVIEW_HWDEC=no` to test software decoding.

The candidate uses GLFW/EGL on Linux rather than embedding another application's X11 child.
The host provides the current GL function table to libmpv and Skia; both render in order to the
same framebuffer at its physical dimensions. Compose reuses the viewer's chrome without its
opaque backing. Decoding can use driver-neutral copy-back or fall back to software. The video
does not pass through a JVM pixel array; readback occurs only in opt-in pixel tests. The
current review target is SDR sRGB, not native HDR output.

The GTK4 host trial was rejected because GTK3 symbols loaded in the JVM resolved GTK4 calls.
Skiko's default GL interface also did not attach to the native EGL context. Its explicit GL
interface resolved that failure, without a Skiko fork. Compose's scene API is pinned but
internal: check input, accessibility and lifecycle when updating it. The review host is a
local-file candidate; it is not the final viewer host or the installed Flatpak.

`devenv --profile compose shell -- bash bin/test-compose-gl-window wayland text` checks
1080p SDR and bilingual text subtitle pixels. Use `x11 ass` for the authored ASS case and
`wayland hdr` for the tagged 4K HDR-to-SDR case. These isolated automated assets are not
visual review material. The timed modes exercise fullscreen/restore and a seek, and log
host swap intervals and mpv's video-output and decoder drop counters. Swap return times
are not compositor presentation or scan-out timestamps.

### Shadow development checkpoint — 2026-12-06

- An isolated renderer-only checkout passed the 1080p bilingual SubRip test on native Wayland
  and the positioned ASS test on XWayland with AMD graphics and `vulkan-copy`. Both drew at
  physical framebuffer size, kept video visible under Compose, recovered after fullscreen and
  restore, and completed the local seek in about 103–106 ms. Median host swap intervals were
  about 42 ms for 24 fps video; the 95th percentiles were 57 ms and 54 ms, respectively.
- Software decoding on the AMD GL surface passed the XWayland pixel and recovery checks, but
  had 127 reported video-output drops in that run. A separate Wayland llvmpipe run rendered
  video and positioned ASS, but timed out after fullscreen restore. Neither is a pacing pass.
- The candidate was captured privately at 01:49 in the permitted Sintel comparison copy,
  with the embedded English caption visible. A matched Nuvio capture is still missing.
- The corrected 4K HEVC fixture verified PQ in the file, at the decoder, and at the render
  input. On native Wayland with AMD graphics and `vulkan-copy`, the neutral HDR-to-SDR patches
  remained distinct through the Compose overlay in windowed and fullscreen modes. Fullscreen,
  restore, and a 112 ms seek passed. This is a color smoke test, not calibrated output or
  native HDR acceptance. Pacing did not pass: the longest host swap interval was about 1 s,
  with 57 reported video-output drops and no decoder drops by the end of the run.
- The main-checkout regression run passed the torrent API and Rust HTTP contract checks, but
  stopped at Kotlin compilation on concurrent Artwork Studio changes. The isolated window
  results do not replace a clean main-checkout run or installed Flatpak acceptance.

### Shadow development API recovery — 2026-12-06

The real local catalog listed add-on sources while the running API reported
`torrentPlayback: false`. Its provider configuration was present, but its process did not
have a playback cache configured. The replacement API was built with the production torrent
feature and started with the dedicated development cache. Its readiness and catalog identity
were unchanged, and the capability became `true`. PostgreSQL, provider configuration,
and catalog data were not changed. Capability is not proof that a specific source will play.

The Compose client now distinguishes explicit playback disablement and transfer-start
failure from discovery failure. The main-checkout disposable Compose, Rust HTTP and loopback
torrent regression passed, including the disabled-capability and compatibility cases.

### Linux player controls — 2026-12-07

The Compose player has one LTR bottom transport and timeline, with an RTL right-aligned
paused overlay. Controls hide after pointer inactivity unless buffering, dragging, browsing
a panel, or actively navigating the controls by keyboard. Lock hides the chrome except for
the unlock action; Escape unlocks. Space toggles playback, and Left/Right seek by ten seconds
regardless of which control was clicked. Tab and Enter remain available for keyboard control.

Separate audio and subtitle controls show active languages and open lightweight track panels
that group embedded tracks by language and display known codecs. The desktop player requests
Arabic captions first and English next, with fallback to other eligible embedded subtitles.
That cannot show dialogue for a signs-only track, a missing cue, or a file without subtitles.
Subtitle delay, size, color and weight are in-session choices. Delay
applies independently of styling; ASS/SSA and bitmap subtitle styling remains authored.
External subtitle provider search is not part of this drawer.

Up/Down adjust volume by five percentage points when no panel is open. Seek and volume
feedback share the top-center position. The source drawer reuses the source selector cards
and marks the current source; the information panel separates the provider label from actual
decoded video dimensions, source frame rate when known, and active audio and subtitle tracks.

For real-catalog acceptance, restart the desktop development app to pick up the JNI change
before using Hot Reload for UI-only edits. With the same embedded Arabic and English tracks,
check wide and narrow windows, paused resize, autohide with the pointer left on a control,
lock/unlock, and Space/Left/Right after clicking the timeline, a button, and a track.
Inspect Tab/Enter focus separately from pointer focus. Capture actual native pixels privately;
a Hot Reload semantics result cannot establish subtitle sharpness or frame pacing.

## Public-peer baseline

`devenv --profile compose shell -- bash bin/test-compose-viewer --public-peer` runs the production
torrent feature against isolated PostgreSQL and a local test add-on for WebTorrent's published
[Big Buck Bunny](https://webtorrent.io/free-torrents) swarm. It has no local seeder or HTTP web
seed. It exercises authenticated range delivery, decodes changing frames, and seeks to 240 s.
It is a network-dependent diagnostic, not regular CI or a visual preview.

On Shadow, a 2026-12-06 run measured 45 ms for source lookup, 4.12 s for lease readiness,
10.34 s from selection to changing decoded frames, and 7.30 s to moving frames after the distant
seek. An instrumented run measured 4.12 s for lease readiness and 17.30 s for decoded motion;
the first verified range alone took 11.36 s. After seeking, five reads transferred 1.25 MiB
before the motion check passed at 5.69 s. These results establish that the range path can
dominate the wait; they do not prove that the graphics path has no other delays.

The test torrent uses 256 KiB pieces. The video starts after a caption file, so an unconditional
256 KiB file-offset-zero fetch spans two pieces. Serve only the decoder's stated demand on a
first read or non-sequential jump, retaining bounded read-ahead once reads are sequential.
Keep verified-range semantics intact. Public swarm timing varies; do not generalize one
connection to the family host.

After that change, one run measured 7.43 s for lease readiness, 2.62 s for the first verified
range, 12.82 s selection-to-motion and 9.25 s seek-to-motion. The first request demands fewer
bytes by construction; the observed times do not establish an overall speedup or seek regression
across different peer conditions. Repeat cold starts and distant seeks before tuning timers.

Three fresh production-feature runs on 2026-12-06 all played and recovered after a 240 s seek.
Source lookup took 37–52 ms, lease preparation 4.12–7.40 s, first verified reads 2.03–7.19 s,
selection to decoded motion 12.27–13.59 s, and seek to decoded motion 5.20–9.51 s. These
single-swarm ranges are reproducible observations, not a population-wide latency guarantee.

The post-recovery disposable production-feature run also passed: 4.13 s to a lease,
5.88 s for the first verified read, 14.14 s from selection to decoded motion, and
8.81 s from a 240 s seek to decoded motion. This did not use the running Shadow catalog
or verify a particular provider result there.

If a slow sequential read was expanded for read-ahead, a piece timeout makes Compose retry
only the decoder's required bytes and disable speculative reads for the rest of that lease.
An exact range can still time out if the required pieces are missing. The failed player can
retry the same source with a new lease without relaunching the app.

For controlled diagnostics, start the development API with
`NAHHASIO_TORRENT_TRACE_RANGES=1`. Its `torrent-decoder:` lines report the validated
file-relative offset, byte count, duration and outcome on startup reads, slow reads and
failures, plus a connection count on timeouts when available. They omit provider URLs,
torrent identifiers, filenames and peer addresses. Match season-pack comparisons by episode
and selected file, not just by torrent. A connected peer count alone does not establish
availability of the requested pieces.
