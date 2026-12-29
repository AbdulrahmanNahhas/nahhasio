# Linux client: Flatpak

## Build and runtime

Build a side-by-side Compose test package with the Freedesktop SDK 26.08 and OpenJDK 21 extension:

```sh
devenv --profile compose shell -- bash bin/nahhasio-compose-flatpak .tmp/compose-flatpak-test
```

Use a fresh build directory. This produces an unsigned `io.nahhasio.ComposeTest` bundle without
installing or publishing it. Decoder modules are pinned in [media/](media/).

The release workflow uses the same builder with `--release` to export the unsigned
`io.nahhasio.Linux//alpha` repository. The signing job signs the repository separately and creates
a draft. Only the publication workflow promotes it and the matching server manifest.

## Permissions and persistent data

Published GTK clients use `~/.var/app/io.nahhasio.Linux` and the separate Videos/nahhasio
media root. Preserve them during rollback or device migration. The Compose connection importer
copies only verified server enrollment; see the [client guide](../../apps/watch/compose/README.md).

### Torrent addon configuration

Compose discovers sources with server configuration. See the
[server provider guide](../server/README.md#provider-credentials).

## Signed release repository

Keep the independently trusted Ed25519 release key and verify the signed manifest during
installation and recovery.

## Install and update

After the approved release is published, run as the **desktop user**, without sudo:

```sh
./bin/nahhasio-client-install --public-key /trusted/release-key.pem
flatpak run io.nahhasio.Linux
```

The host installer verifies the Ed25519 manifest before importing the bound Flatpak public key.
Flatpak presents its normal installation/permission review and installs dependencies from Flathub.
The `.flatpakref` is also available for Software-based installation when its origin is trusted.
No custom host updater or background Python helper is installed.

In **Server maintenance → Updates**, select the application update action. The native process
asks Flatpak's update portal to update only its own app ref. Keep Nahhasio open during the job and
relaunch when prompted. The portal cannot change branches or grant new permissions. **Open Software
for updates** remains the fallback, opening only Nahhasio's fixed AppStream identity. No host-command
or arbitrary URI permission is granted.

System-wide/runtime maintenance otherwise uses Software or:

```sh
flatpak update --user
```

GNOME Software's automatic-update policy remains host-owned. The app shows the running version
and the explicit update attempt's outcome; a staged update does not change the displayed running
version until relaunch.
An operator can choose a retained commit with `flatpak update --user --commit=COMMIT
io.nahhasio.Linux`; binary rollback does not undo newer device-state format changes.

## Verification boundary

Building a test bundle does not verify installed sign-in, playback, update or rollback.
