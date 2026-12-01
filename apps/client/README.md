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

Gradle validates the server-info slice projected from the canonical OpenAPI document and
generates the Kotlin model into the build directory. The full contract contains 3.1 schema
keywords in some unrelated 3.0 operations. Expand the generated slice with each ported workflow
and resolve those schema-version gaps before adopting full-document generation.

The [migration plan](../../docs/project/compose-migration.md) owns sequencing, client and native
boundaries, legacy state and acceptance before cutover.
