# Nahhasio

- Inspect the owning source and Git status. Preserve unrelated work and reviewed Arabic RTL UI.
- Use `devenv shell -- <command>` (`--profile compose` for Kotlin). Use disposable fixtures for writes.
- `devenv shell -- nahhasio-tasks ready` finds ready work; `show <id>` gives scope and acceptance.
  Record migration progress, blockers and handoffs there. [Private tracker](docs/development/tracker.md).
- Pick a guide only when relevant: [development](docs/development/getting-started.md),
  [checks](docs/development/testing.md), [Compose components](docs/desktop/compose-ui.md),
  [catalog](docs/catalog/database.md), [recovery](docs/operations/runbook.md).
- Compose owns the app and contextual Artwork Studio. Use the Rust API and operator CLI for
  current administration. Native NixOS hosting and scoped AI operator tools come before a new
  UI SDK dashboard. Keep authorization, credentials and native torrent transfers on the Rust server.
- PostgreSQL is canonical. Preserve IDs and the single Drizzle history. Startup never migrates,
  seeds or purges. Use Cargo for the Rust server and CLI. Generate Compose models from [OpenAPI](apps/watch/api/openapi.json).
- Review Compose on Shadow's real local catalog, read-only. Coordinate one Hot Reload window owner.
  No live changes, publication, pushes or destructive data operations without explicit authorization.
- Keep secrets, catalog exports, captures and tracker data out of Git. Report checks performed
  and distinguish source, fixtures, desktop review and installed acceptance.
