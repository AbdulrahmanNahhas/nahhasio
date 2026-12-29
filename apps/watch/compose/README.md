# Nahhasio Compose client

This Gradle project contains the shared Kotlin Multiplatform client, the Linux desktop entry
point, and an opt-in [Android app host](../../../docs/project/android.md#assemble-the-phone-host).
Install the published Linux app using the [Flatpak guide](../../../packaging/flatpak/README.md#install-and-update).
The [desktop follow-up](../../../docs/project/desktop-follow-up.md) lists changes after 0.5.0.
The library picker can test, save, reopen, switch and remove connections. It uses the generated
[OpenAPI](../api/openapi.json) model, Ktor, kotlinx.serialization, and an
Arabic RTL Compose screen backed by ViewModel and StateFlow.
The screen follows the React Add Library dialog's panel and connection-test controls. Continue
from a verified library to sign in by email, then search Browse, open a work and inspect an episode.
The preview uses the existing Nahhasio logo, Arabic typography, poster imagery and RTL reading order.
The signed-in view adapts to the available window: narrow Browse stacks search below the heading,
wide Browse keeps them on one row, and short Work windows reduce the hero height. Browse controls
and results share one scroll region so the toolbar cannot crowd out posters in a short window.
On desktop, hovering over or using the keyboard to focus the RTL rail reveals destination labels
without moving the grid. F6 moves focus between navigation and page content. The sidebar links to
the viewer destinations, and the account menu opens the full page directory on compact screens. Search groups work, people, studio, planet,
and page results. Ctrl+K focuses Search on desktop, and Back returns to the previous result list.
Unmigrated pages are explicitly labeled as coming soon.
At compact widths the [floating glass bar](../../../docs/project/compose-migration.md#adaptive-navigation-direction)
supports tapping or dragging between Home, Browse, and Search.
Browse can show works or seasons and releases, in cards or a table. Its toolbar includes library
categories, watch state, sorting and grouping. The filters dialog adds server-provided facets
with inclusion and exclusion and an overall rating range. The dialog has separate include and exclude modes and a removable
selection summary. Applied chips above the results can be removed individually without clearing the
search, sort, or display. Global Search normalizes Arabic letter variants, diacritics and digits,
ranks exact titles and aliases first, and displays the matching alternate title when the server provides it.
**العرض** saves independent settings for posters, banners, logos, and table rows by server and
account. Posters default to artwork, score and a bottom watch-progress bar. Rest the
pointer on a card briefly to see its artwork and a short summary. Use the arrow keys to move between cards without
triggering hover. Right-click, long-press, or use Shift+F10 to lift the card from its grid position
and open its actions. Use **الحلقات والإصدارات** to jump to the release list when available.
Browse can also mark the card's work or selected release watched or unwatched. Tap the backdrop
or press Escape to return the card to its original position.

From the repository root, use the declared Compose development profile:

```sh
devenv --profile compose shell -- gradle -p apps/watch/compose desktopTest
devenv --profile compose shell -- gradle -p apps/watch/compose run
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
UI run, set `XDG_CONFIG_HOME` to a new absolute scratch directory. The Compose desktop launcher
accepts `--import-legacy-connections PATH_TO_CONNECTIONS_JSON` to copy verified server enrollments
from an explicitly selected GTK settings file. Existing origins retain their enrollment. Compose
revalidates the server and its TLS trust before sign-in. Credentials, saved work, device media and
pending progress are outside this import; the GTK profile stays intact.

`desktopTest` verifies saved selection, stale-write rejection, and HTTPS with a generated CA,
including rejection of a wrong fingerprint or hostname. On Shadow, the desktop entry point opened
and rechecked a saved library against a disposable loopback HTTP server. LAN and installed-client
acceptance are separate.

## Source layout

Handwritten Kotlin starts at `src/<sourceSet>/kotlin/`; the shared `io.nahhasio.client` path
prefix is omitted from disk. Kotlin `package` declarations stay fully qualified, and shared
controls remain in `kotlin/ui/`. Gradle still separates common, JVM-shared, desktop, Android,
and test sources. Generated contract files keep the generator's own package layout.

## Linux accounts and viewer

Sign-in verifies the saved library UUID again before sending credentials. Linux uses Secret
Service through `secret-tool` to remember opted-in accounts; it stores session credentials
rather than passwords. The development build can resume the only saved account or show a chooser
for several accounts. If secure storage is unavailable, sign in without remembering the session.
Verify the chooser and legacy credential handling in the packaged build before release.

Administrators can use the development build's Catalog workspace and Configure Work for reviewed
work edits, artwork, and media imports against a matching server. Settings owns accounts,
providers, devices and server health; Downloads shows server jobs. The Rust API and operator
CLI provide the underlying operations. See [product ownership](../../../docs/project/overview.md#product-ownership).

Home shows featured works, recent releases, personalized viewing and episode shelves,
recommendations and upcoming releases. Continue Watching includes films and episodes.
Swipe or scroll horizontally over a shelf; Shift-wheel also works on desktop.
Episode cards use the same hold, right-click and
Shift+F10 action overlay as posters. Opening a resume item selects the exact episode or release
and supplies its saved position when you choose Play. Online catalog playback periodically
saves its position to the account and submits the latest sample on leaving playback. Concurrent
server edits are not overwritten. Standalone local files have no catalog target. Planets, Studios,
People, Awards, and the themes/trailers directory are available online. Work and Watch use the
same account-backed family discussion and reviews.

On Linux, **حفظ بيانات العمل على هذا الجهاز** saves a local copy of metadata, cover artwork, and
viewing state. Open it under **مكتبتي → المحفوظ على هذا الجهاز**. A remembered session can open
the device library if the enrolled server is unreachable and the last authorization for the item
is less than 24 hours old. Mark viewing changes locally, then use **مزامنة** after reconnecting.
Conflicts preserve the queued change for review or discard.

**تنزيل إلى هذا الجهاز** retains video independently of the saved catalog. Choose a linked
home file or a torrent. Downloads verify the linked file against the server SHA-256 or use the
server’s verified torrent ranges, then store a local SHA-256 for future checks. The device saves
partial downloads under the enrolled server and account. Use **استئناف التنزيل** in
**التنزيلات** after a pause or app restart. The client checks the on-disk prefix and requests
only the remaining bytes. Abrupt termination can lose the current checkpoint (up to 4 MiB);
corrupt ranges are fetched again from the first bad chunk. A torrent resume needs the same
source to remain discoverable for the episode. Only complete files appear as watchable.

Use **خطّة تنزيل الموسم** on a season to see installed episodes, partial downloads, available
space and the missing episodes selected by default. Search for season packs to find add-on
results that map multiple episodes to distinct files in one torrent. Pick a pack or use the
available sources per episode. Linked-file sizes are exact; a provider may omit its size or
report the size of the whole pack. The download fetches the selected episode files; torrent
pieces that straddle a file boundary can include neighboring data. The server has one download
slot alongside its one playback slot. It retains a private cache for the most recent download
swarm (up to 8 GiB of selected files); the device keeps its partials even if that cache changes.

Work and My Library show saved catalog details, ready videos, and pending progress separately.
Downloaded videos resume locally; when their catalog snapshot is also saved, progress can sync
from it. An admin can preview and queue a YouTube import through **استيراد إلى خادم المنزل**.
Existing server job controls support cancellation and retry.

To try linked-file playback in the Linux development client, launch with the libmpv adapter:

```sh
devenv --profile compose shell -- bash bin/nahhasio-compose-playback-proof
```

The playback launcher stages a private desktop JAR for each running preview, so a later
Gradle build does not replace classes underneath the open window.

Open a film or episode with a registered server file and choose **المشاهدة**. The Work page
shows a preview of the selected release and has a full episode grid. Choose an episode first to
open its exact playback target. Watch gives the whole viewport to the video. Open **الحلقات**
for the current release, with the current episode and watched markers. Back returns to the
selected episode when opened through Details; playback started from an episode card returns
directly to the same Work release list.
To play a local file without signing in, choose **فتح فيديو** on the library picker. Both
sources use the same libmpv player and Compose controls. The local-file picker hands the
player a read-only file source; it does not send the file to the server.
The player consumes authenticated ranges through a private byte callback. It has an RTL
title header, centered transport controls, and a left-to-right chronological timeline over the
video. Volume, mute, and speed work on desktop; in a compact window, volume and mute live in the
audio panel. The opening screen uses the work's logo over its artwork, or the title when no logo
is available. A paused video switches to a separate work and episode overlay after inactivity.
Tap the picture to toggle controls or double-tap its physical left or right half to skip ten
seconds. Keyboard focus, scrubbing and interruptions keep controls available. Drawers open
over the video; choosing another torrent source releases the old server lease before starting
one for the selection. Space pauses or resumes, the arrow keys seek when the controls aren't
focused, F11 toggles fullscreen, and Escape dismisses an open drawer before leaving fullscreen.
Plain Gradle `run` does not stage the native player. Use the playback launcher or Flatpak. The
[renderer guide](../../../docs/desktop/player-production.md) tracks integrated GPU and hardware checks.

The main Watch action uses the episode or film’s saved position, next unwatched episode, or
first episode of a new season. It plays an available device or home file, or opens
**اختر مصدر المشاهدة**. The player’s source drawer also lets you switch sources while keeping
the current episode and position. Choose **تشغيل المصدر** to
play through a server built with `--features torrent-playback`, a private
`NAHHASIO_TORRENT_CACHE_ROOT` and at least one configured add-on.
The Home Server settings can override the host add-on list (`NAHHASIO_SERVER_TORRENT_ADDONS`)
if the server has a private
`NAHHASIO_CONFIG_ROOT`. New HTTPS endpoints require operator-approved hostnames in
`NAHHASIO_TORRENT_ADDON_HOSTS`; existing environment endpoints can be retained. Saving an
empty list disables add-on discovery. Stored URLs, private add-on segments and provider keys
are never returned to Compose. TMDB and Fanart keys from the environment take precedence
and are read-only in Settings.
The server must remain available. The player decodes verified bytes without saving a managed
download. The source's reported seed count is not a live connected-peer count. The current
playback API exposes preparation status and failure, not live peer or transfer-rate telemetry.
Search and filter the source page or player drawer by provider, resolution, language and
reported dub or dual audio. The default listing groups choices by provider; sorting by size or
reported seed count crosses providers. The source page keeps available filters visible and wraps
them on narrow windows. Initially it selects the best reported resolution among Arabic sources
when available, otherwise the best reported resolution across sources. The compact in-player
drawer still has its own filters. Language symbols are labels,
not dub origins; inferred English is marked separately. The actual track picker remains the
authority for audio and subtitles available on the selected file.
Source listings come from the configured add-on, but playback discovers peers independently
on the server using public DHT. Upstream tracker URLs are not used. If a listing appears but
playback times out, the server did not obtain torrent metadata within the preparation window;
this is not a decoder error. DHT lookups retry within that same bounded window.
Once the server has metadata, the player can still be waiting for verified pieces. Small
decoder reads return a complete range or a retryable timeout; the player retries that range
once and reports a piece timeout separately from a provider outage, lost server connection,
or a failure to decode the video.
Choose embedded audio and subtitles in the player's **الصوت والترجمة** drawer. The drawer
groups tracks by language and offers session-local subtitle delay and text appearance;
ASS/SSA and image subtitle styling stay intact. With the drawers closed, **Space** pauses or
resumes and **Left/Right** seek back or forward ten seconds. Lock hides the transport
except for the unlock control. Back returns to the episode.
The preview remembers the last position and selected source within the open Work, not across
client restarts or devices.

In the subtitle drawer, open a local SRT, ASS, SSA, or VTT file, or explicitly download a matching
SRT from OpenSubtitles or the optional per-account SubDL integration. The selected file is retained
for its catalog film or episode. See [server provider configuration](../../../packaging/server/README.md#provider-credentials).

### Manual review with Shadow's persistent catalog

Use the existing local catalog for hands-on UI review. Stop the disposable preview first if it
is running. Start the stack and client in separate terminals:

```sh
devenv --profile compose up
devenv --profile compose shell -- nahhasio-compose-local
```

The Compose profile starts PostgreSQL, the Rust API and the media worker. Compose opens the API at
`http://127.0.0.1:23103`; sign in with your existing local account. This is the persistent
development catalog, not the family server. The Compose launcher enables linked-file playback
but does not register media or configure providers. New local catalogs start without fabricated
works; the disposable test runner still creates its own fixtures.
On Niri, the Gradle launch configures AWT for the non-reparenting XWayland bridge so the
Compose surface follows window resizes and fullscreen. This does not change the desktop session.
The current Compose/Skiko window uses XWayland. On Shadow, JetBrains Runtime's native Wayland
toolkit initialized, but Skiko failed to lock the window drawing surface, so it is not enabled.

### Visual review

For Compose UI implementation and agent-driven inspection in Rune, use the
[JetBrains Hot Reload MCP workflow](../../../docs/development/compose-hot-reload.md).

All application previews, agent-driven visual reviews and screenshots use Shadow's persistent
local catalog via the [manual review launch](#manual-review-with-shadows-persistent-catalog).
The component-only and disposable visual preview modes were removed; they must not recreate
synthetic works or generated artwork. Use synthetic data only in isolated automated tests.

Run the read-only journey and restricted-account check against a fresh synthetic catalog:

```sh
devenv --profile compose shell -- bash bin/test-compose-viewer
```

The test uses the real Rust server and a disposable socket-only PostgreSQL database. It covers
sign-in, Browse and search, authorized artwork, Work → episode → Back, sign-out, and denial for a
restricted account. Discovery checks cover directory filters and credited works, episode
pagination and search, opening an episode or a film, planet links and empty planets, and
administrator-only hidden results.
It does not use a configured family server.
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

The [migration checkpoint](../../../docs/project/compose-migration.md#progress-checkpoint) records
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

On Shadow's persistent development API, discovery and playback are separate. If the source
list fills but Play fails, check whether the running API has playback enabled:

```sh
curl -fsS -H 'Prefer: include=torrent-playback' http://127.0.0.1:23103/api/v1/server/info
```

`capabilities.torrentPlayback: false` means the current API cannot open a native playback
lease. The current development launcher enables the Cargo feature and provisions a dedicated
private cache when `NAHHASIO_SERVER_TORRENT_ADDONS` or `NAHHASIO_TORRENT_ADDON_HOSTS` is set
at launch. Exporting either in a
different terminal or reloading Compose does not change the running API. Coordinate any
restart with the owner of the development stack. A `true` capability does not prove that
peers are reachable. For installed servers use the [server packaging guide](../../../packaging/server/README.md#provider-credentials).
