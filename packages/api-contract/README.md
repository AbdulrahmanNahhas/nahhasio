# Nahhasio API contract

`openapi.json` is the single versioned OpenAPI 3.1 contract. The generated TypeScript
schemas and client live in `src/generated.ts`. Kotlin models are generated into the
[Compose client](../../apps/client/README.md) build. Regenerate both from the same document.

```sh
devenv shell -- pnpm --filter @nahhasio/api-contract generate
devenv shell -- python3 packages/api-contract/scripts/check_compose_compatibility.py
devenv --profile compose shell -- gradle -p apps/client desktopTest
```

Native Rust owns bounded HTTP transport and session secrets. Desktop UI validates native
replies using generated schemas and feature-owned boundary schemas. No private local-admin
credential belongs in the client. The server enforces current account/admin access per operation.

The Compose compatibility check compares the current viewer endpoints and their referenced
schemas with the numbered 0.2.0 candidate baseline. It normalizes OpenAPI nullability and explicit
login alternatives and accounts for opt-in installment banners. Review any new difference before
expanding the migration. Rolling upgrade and rollback remain separate installed checks.

## Contract rules

- Use parsed, typed input/output; update OpenAPI and its generator together for new model shapes.
- Current generator supports objects, refs, arrays, unions, nullable values, records and JSON.
- Keep stable catalog IDs, bounded pagination, deterministic sorting and cancellation.
- Separate viewer data, private editorial/admin fields, file identity and actual playback access.
- Asset URLs/IDs do not expose server filesystem paths; fetch registered artwork with native auth.
- Work media keeps the older viewer response shape for GTK compatibility, but returns null filesystem
  paths and empty probe metadata. Full inventory metadata remains on the administrator route. Keep
  the checksum on the viewer response: existing managed-device downloads use it for verification.
- Release-date state and registered-file availability are independent of watched/completed state.
- `hasMediaFile` is a recorded mapping, not proof that a file exists or is currently playable.
- Work/part/episode ancestry and account ownership remain server-enforced.
- Viewing progress, manually watched state and offline/job state are distinct records.
- Full-document editor operations use authenticated Rust services shared with the local operator
  CLI; no private Node worker is installed.

Detailed current models and endpoints are in OpenAPI/source rather than repeated field tables.
Read [PROJECT](../../docs/project/overview.md), [DEVELOPMENT](../../docs/development/getting-started.md) and
[TESTING](../../docs/development/testing.md) for product scope, transport and acceptance limits.
