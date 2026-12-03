# Nahhasio Compose client

This Gradle project contains the shared Kotlin Multiplatform client, the Linux desktop entry
point, and an opt-in [Android app host](../../docs/project/android.md#start-in-021).
The library picker can test, save, reopen, switch and remove connections. It uses the generated
[OpenAPI](../../packages/api-contract/openapi.json) model, Ktor, kotlinx.serialization, and an
Arabic RTL Compose screen backed by ViewModel and StateFlow.
The screen follows the React Add Library dialog's panel and connection-test controls. Continue
from a verified library to sign in by email, then search Browse, open a work and inspect an episode.
The preview uses the existing Nahhasio logo, Arabic typography, poster imagery and RTL reading order.
The signed-in view adapts to the available window: narrow Browse stacks search below the heading,
wide Browse keeps them on one row, and short Work windows reduce the hero height. Browse controls
and results share one scroll region so the toolbar cannot crowd out posters in a short window.
On desktop, hovering over or using the keyboard to focus the RTL rail reveals destination labels
without moving the grid. Search and library destinations not yet migrated are shown disabled.
At compact widths the [floating glass bar](../../docs/project/compose-migration.md#adaptive-navigation-direction)
supports tapping or dragging between Home and Browse.
Browse can show works or seasons and releases, in cards or a table. Its toolbar includes library
categories, watch state, sorting and grouping; advanced filters are not yet available. Clearing
the watch-state filter does not reset the library category, search, or sorting.
**العرض** keeps independent settings for posters, banners, logos, and table rows during the
current session. Posters default to artwork, score and a bottom watch-progress bar. Rest the
pointer on a card briefly to see its artwork and a short summary. Use the arrow keys to move between cards without
triggering hover. Right-click, long-press, or use Shift+F10 to lift the card from its grid position
and open its actions. Use **الحلقات والإصدارات** to jump to the release list when available.
Browse can also mark the card's work or selected release watched or unwatched. Tap the backdrop
or press Escape to return the card to its original position. Saving to the device library is not
wired in Compose.

From the repository root, use the declared Compose development profile:

```sh
devenv --profile compose shell -- gradle -p apps/client desktopTest
devenv --profile compose shell -- gradle -p apps/client run
```

In the desktop window, choose **أضف مكتبة**, enter the address of a disposable development
server, and test the connection before saving. For loopback, use `http://127.0.0.1:23103` after
the demo server is running. Other addresses require HTTPS with standard JVM trust or an explicitly
enrolled root. For a home CA, copy the public PEM and its SHA-256 fingerprint directly from the
server machine and enter them under **شهادة خادم منزلي**. Trust applies only to that saved HTTPS
origin and hostname verification stays enabled. To replace the enrolled CA in this preview,
remove the connection and add it again.

The test and recheck use the anonymous server-info endpoint. A library with a known UUID fails
the check if the server replies with a different or missing UUID. Android, accounts and device
files still have their own acceptance requirements. Connections are saved under
`${XDG_CONFIG_HOME:-$HOME/.config}/nahhasio-compose/libraries-v1.json` on Linux. For a disposable
UI run, set `XDG_CONFIG_HOME` to a new absolute scratch directory. The GTK client's settings
and credentials are separate.

`desktopTest` verifies saved selection, stale-write rejection, and HTTPS with a generated CA,
including rejection of a wrong fingerprint or hostname. On Shadow, the desktop entry point opened
and rechecked a saved library against a disposable loopback HTTP server. LAN and installed-client
acceptance are separate.

## Linux viewer preview

Sign-in verifies the saved library UUID again before sending credentials. The access token lives in
memory for the open session. Sign-out clears catalog data and revokes that session on the server
when reachable. Restarting requires sign-in again. Remembered profiles, progress synchronization
and admin are later slices; use the GTK app for the complete workflows.

Home shows featured works, recent releases, personalized viewing and episode shelves,
recommendations and upcoming releases. Its continuation shelf shows episodes only for now.
Swipe or scroll horizontally over a shelf; Shift-wheel also works on desktop.
Episode cards use the same hold, right-click and
Shift+F10 action overlay as posters. Opening a resume item selects the exact episode or release
and supplies its saved position when you choose Play. Compose does not yet write new playback
positions back to the server. Planets, awards, studios and people are labeled as coming soon.

To try linked-file playback in the Linux development client, launch with the libmpv adapter:

```sh
devenv --profile compose shell -- bash bin/nahhasio-compose-playback-proof
```

Open a film or episode with a registered server file and choose **تشغيل من المنزل**.
To play a local file without signing in, choose **فتح فيديو** on the library picker. Both
sources use the same libmpv player and Compose controls. The local-file picker hands the
player a read-only file source; it does not send the file to the server.
The player consumes authenticated ranges through a private byte callback. Its overlay
shows elapsed time, verified engine buffering, 10-second skips, source and track selection,
and the next eligible episode. Controls fade during uninterrupted playback and remain visible
during focus, scrubbing, pause, or an interruption. Source, audio, and subtitle drawers open
over the video; choosing another torrent source releases the old server lease before starting
one for the selection. Space pauses or resumes, the arrow keys
seek when the controls aren't focused, F11 toggles fullscreen, and Escape leaves fullscreen first.
The Compose preview does not install a native player when
started with plain Gradle `run`. Hardware decoding, provider embeds and release packaging remain
separate work.

On an eligible film or episode, choose **مصادر التورنت** and then **تشغيل المصدر** to
play through a server built with `--features torrent-playback` and configured with
`NAHHASIO_SERVER_TORRENT_ADDONS` plus a private `NAHHASIO_TORRENT_CACHE_ROOT`.
The server must remain available. The player decodes verified bytes without saving a managed
download. Choose audio or subtitles from the player's track menus; Back returns to the episode.
The preview remembers the last position and selected source within the open Work, not across
client restarts or devices.

### Manual review with Shadow's persistent catalog

Use the existing local catalog for hands-on UI review. Stop the disposable preview first if it
is running. Start the stack and client in separate terminals:

```sh
devenv --profile browser up
devenv --profile compose shell -- nahhasio-compose-local
```

React is at `http://127.0.0.1:23110/`. Compose opens the same local server at
`http://127.0.0.1:23103`; sign in with your existing local account. This is the persistent
development catalog, not the family server. The Compose launcher enables linked-file playback
but does not register media or configure providers. New local catalogs start without fabricated
works; the disposable test runner still creates its own fixtures.
On Niri, the Gradle launch configures AWT for the non-reparenting XWayland bridge so the
Compose surface follows window resizes and fullscreen. This does not change the desktop session.

### Disposable visual fixture

```sh
devenv --profile compose shell -- bash bin/test-compose-viewer --preview
```

The runner starts Compose and prints a React preview URL backed by the same disposable catalog
and synthetic landscape artwork. The review clip is generated from that artwork.
Sign in to either window with `admin@demo.local` / `demo12345`. For the player, open **رحلة القمر**,
episode 2, then choose **تشغيل من المنزل** or **مصادر التورنت**. This mode binds the React
development ports 23103 and 23110, which must be free, and never opens a family catalog.
Closing Compose stops the temporary React, server and fixture processes.

Run the read-only journey and restricted-account check against a fresh synthetic catalog:

```sh
devenv --profile compose shell -- bash bin/test-compose-viewer
```

The test uses the real Rust server and a disposable socket-only PostgreSQL database. It covers
sign-in, Browse and search, authorized artwork, Work → episode → Back, sign-out, and denial for a
restricted account. It does not use a configured family server.
The same runner verifies the linked-media transport: exact episode matching, bounded authenticated
byte ranges, response size checks, and denial after sign-out or under a restricted account.
The same runner starts the Rust server's torrent route against a private loopback add-on and seeder.
It checks access, stale choices, files-only policy, outages, no-peer timeouts and cleanup. The
Compose integration selects a catalog source, reads verified ranges through libmpv, selects
Arabic tracks, seeks, returns to the same episode and checks the retained position on reopening.
It also passes moving fixture bytes through libmpv, checks duration, pause, absolute seek and
resume, and verifies return to the selected episode in the viewer state.
The desktop window showed moving video for the same linked episode at 360×680 on an isolated
X11 display. Escape returned to the episode. This is development evidence, not Flatpak acceptance.
The normal Compose application also passed sign-in, Browse → Work → episode, Escape back to
Browse, and sign-out at 820×560 and 520×440 on a disposable X11 display with the same catalog fixtures.
The adaptive layout was checked on the same fixtures while resizing between 360×680, 900×440,
and 1366×800. The sign-in draft and navigation continued to work across those changes. That
check does not establish installed Flatpak behavior or full visual parity with GTK.

Gradle validates the canonical OpenAPI 3.1 document and generates the connection, sign-in and
catalog models used by the preview. Add models to the generator selection as new API flows land.
The pinned Kotlin generator still reports its upstream OpenAPI 3.1 beta warning.

The [migration checkpoint](../../docs/project/compose-migration.md#progress-checkpoint) records
what works and what still blocks cutover.

## Linux playback proof

Run the automated, software-rendered libmpv proof with a generated local video that has visible
motion. Use **فتح فيديو** in the regular desktop preview for manual playback. The smoke mode checks that
the window reports each mode and Compose draws distinct RGB frames in windowed mode,
fullscreen, and after returning.

```sh
devenv shell -- ffmpeg -f lavfi -i testsrc2=size=480x270:rate=30 -t 10 -pix_fmt yuv420p /tmp/fixture.mp4
devenv --profile compose shell -- bash bin/nahhasio-compose-playback-proof --playback-proof-smoke /tmp/fixture.mp4
```

The script builds a temporary JNI adapter against the environment's libmpv and sets its required
numeric locale before launching Java. It uses no catalog, account, or network source. This is the
software frame baseline for the early Linux proof.
Record the actual window backend and verify visible pixels, audio, GPU playback and Flatpak
packaging separately before choosing the production adapter.

### Loopback torrent playback

Use `bin/test-compose-viewer` above. It replaces the standalone desktop torrent proof with
the catalog, authenticated playback lease, server range gateway and shared libmpv path.
The fixture build uses temporary loopback-only peers and never contacts the family server
or public peers. The local-file fullscreen regression remains a separate smoke check.
