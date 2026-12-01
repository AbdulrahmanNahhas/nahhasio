# Nahhasio Compose client

This Gradle project starts the shared Kotlin Multiplatform client with a Linux desktop target.
The first flow checks the public server identity and protocol. It uses the generated
[OpenAPI](../../packages/api-contract/openapi.json) model, Ktor, kotlinx.serialization, and an
Arabic RTL Compose screen backed by ViewModel and StateFlow.
The screen follows the React Add Library dialog's panel and connection-test controls. The
surrounding sign-in, library picker, per-server trust, and saved connections belong to the full
connection port. Compare that flow with the reviewed React app before treating it as equivalent.

From the repository root, use the declared Compose development profile:

```sh
devenv --profile compose shell -- gradle -p apps/client desktopTest
devenv --profile compose shell -- gradle -p apps/client run
```

In the desktop window, use the address of a disposable development server, such as
`http://127.0.0.1:23103` after the demo server is running. Other addresses require HTTPS
and the JVM's standard trust validation. The first slice sends no login data and writes
no connection or server records. Private CA enrollment and authenticated calls are the next
connection work.

Gradle validates the canonical OpenAPI 3.1 document and generates the server-info models used
by the current slice. Add models to the generator selection as the next shared API flows land.
The pinned Kotlin generator still reports its upstream OpenAPI 3.1 beta warning.

The [migration plan](../../docs/project/compose-migration.md) owns sequencing, client and native
boundaries, legacy state and acceptance before cutover.

## Linux playback proof

Run the isolated, software-rendered libmpv proof with a generated local video that has visible
motion. Use F11 to toggle fullscreen and Escape to return or exit. The smoke form checks that
the window reports each mode and Compose draws distinct RGB frames in windowed mode,
fullscreen, and after returning.

```sh
devenv shell -- ffmpeg -f lavfi -i testsrc2=size=480x270:rate=30 -t 10 -pix_fmt yuv420p /tmp/fixture.mp4
devenv --profile compose shell -- bash bin/nahhasio-compose-playback-proof --playback-proof-smoke /tmp/fixture.mp4
```

The script builds a temporary JNI adapter against the environment's libmpv. It uses no catalog,
account, or network source. This is the software frame baseline for the early Linux proof.
Record the actual window backend and verify visible pixels, audio, GPU playback and Flatpak
packaging separately before choosing the production adapter.
