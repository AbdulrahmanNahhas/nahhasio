# Android delivery for Nahhasio

[0.5.0 delivery plan](0.2x-plan.md) · [Viewer and shared UI](viewer-plan.md) ·
[Client architecture](../desktop/architecture.md)

The original 0.2.1 and 0.2.5 labels identify internal checkpoints. Phone and TV release only
after their own acceptance and do not block Linux cutover.

## Start in 0.2.1

Compile the shared KMP connection slice for Android in 0.2.1 with a separate application host.
Use the same generated contract and shared UI as Linux, then test Android trust and Media3 on
their own fixtures. Preserve separate phone, TV, and desktop acceptance.
[Compose foundations](compose-migration.md#021-foundation-and-playback-proof)

The Gradle workspace now includes `:androidApp` and the shared Android library target when
`-Pnahhasio.android=true` is set. Use JDK 21 and Gradle from the Compose profile, with an
already provisioned Android SDK containing platform 37.0 and Build Tools 36.0.0. The Compose
and Haze dependencies require compile API 37; the app still targets API 36 at runtime:

```sh
devenv --profile compose shell -- gradle -p apps/client -Pnahhasio.android=true :androidApp:assembleDebug
```

Set `ANDROID_HOME` to that SDK (or use the ignored `apps/client/local.properties`). Linux tasks
do not require the Android SDK. The host shares the generated contract, RTL styling, catalog
state and library trust validation. Connection metadata is app-private, and sign-in is in memory;
Media3, secure account renewal, device input and Android TV acceptance remain separate work.
The shared [compact navigation](compose-migration.md#adaptive-navigation-direction) has
been exercised in narrow Linux desktop windows only. Verify touch drag, system insets, glass
rendering and its fallback on actual Android devices before accepting that UI.

## First APK

Complete the [pre-Android catalog compatibility checkpoint](../catalog/pre-android-migration.md)
for the supported server contract before releasing the first APK.

Start with a phone client for the family server over LAN. Reuse the Arabic RTL Compose Multiplatform
viewer and the generated Kotlin OpenAPI contract for sign-in, browsing, search, work and episode details, and
watch progress. Reuse the account-backed Home and library experience where the supported API
provides it. Reuse the [family access rules](account-access-plan.md) through the shared API.
Keep administration out of Compose. GTK/React retains it until the [admin website](catalog-admin-plan.md#admin-website-cutover) is accepted. Verify private remote access separately from LAN acceptance.

- Use an Android Compose host with the shared screen models and navigation. Keep playback,
  credentials, file access and TLS trust in platform adapters. Verify LAN HTTPS trust and keep
  cache and tracking tied to the selected server and account.
  [Compose migration](compose-migration.md)
- Use native [Media3 ExoPlayer](https://developer.android.com/media/media3/exoplayer/supported-formats)
  for authenticated linked home-library video first. Verify seeking, resume, Arabic subtitles,
  alternate audio, and progress sync with representative family-library formats. Enable permitted
  direct HTTPS and HLS sources as they pass those checks. Evaluate trailer and other embeds
  separately because behavior depends on the provider and device.
- Treat Android TV as an optional target for 0.2.5. Use Compose for TV for surfaces that need
  TV-specific focus and interaction. Verify launcher entry, D-pad navigation,
  Center and Back, focus restoration after dialogs and playback, and legibility from a sofa.
  Test with a physical remote on TV hardware. Ship the phone APK first if TV acceptance still
  needs work. [Android TV quality guidelines](https://developer.android.com/docs/quality-guidelines/tv-app-quality)
- Publish a versioned, signed APK through GitHub Releases after testing a fresh install and an
  in-place update on supported hardware. Document installation, supported devices, minimum
  compatible server version, and playback limitations. Keep the Android package ID and signing
  identity stable. Google Play distribution is a later decision.
  [Android app signing](https://developer.android.com/studio/publish/app-signing) ·
  [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)

## Torrent and offline follow-up

Use Media3 against the [server-owned playback lease](compose-migration.md#playback-ownership)
for native torrent video. Verify authenticated ranges, seek, renewal, cancellation, recovery and
Android background behavior. Do not package a second torrent engine in the phone or TV app.

Preserve the three distinct actions. **Save work** caches catalog metadata and artwork.
**Download to device** retains video for disconnected playback. **Download to server** explicitly
queues a server job. Verify storage recovery and offline progress sync before shipping device
downloads. Keep whole-work files-only policy in force across all playback paths.

## Phone and TV interaction review

Use the same work and account fixtures on Linux and Android so differences in layout are easy to
evaluate. Review the existing [shared UI plan](viewer-plan.md#small-and-large-screen-review) before
introducing platform-specific components.

- **Phone:** Test adding a server, signing in, finding a title with the keyboard open, choosing an
  episode, rotating during playback, and returning to the same result. Include narrow portrait,
  short landscape, large text, Arabic mixed with Latin titles, and gesture navigation.
- **TV:** Test Home → Search or Library → Work → episode → playback → Back using only a physical
  remote. Keep the selected item visible after shelf scroll, drawers, and player exit. Make every
  card action reachable without hover. Check where focus lands after route transitions and whether
  a long Arabic label can be read from the viewing distance.
- **Interrupted session:** On both platforms test server disconnect, resume at the correct
  position, account switching, and incompatible server version messaging. Use the typed host
  adapter for lifecycle and playback state instead of pushing platform conditions into each screen.
