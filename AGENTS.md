# Nahhasio

- Inspect the owning source and Git status. Preserve unrelated work and reviewed Arabic RTL UI.
- Use `devenv shell -- <command>` (`--profile compose` for Kotlin). Use disposable fixtures for writes.
- `devenv shell -- nahhasio-tasks ready` finds ready work; `show <id>` gives scope and acceptance.
  Record migration progress, blockers and handoffs there. [Private tracker](docs/development/tracker.md).
- Pick a guide only when relevant: [development](docs/development/getting-started.md),
  [checks](docs/development/testing.md), [Compose components](docs/desktop/compose-ui.md),
  [catalog](docs/catalog/database.md), [recovery](docs/operations/runbook.md).
- Compose owns the viewer and contextual Artwork Studio. Keep comprehensive GTK/React administration
  until its replacement is accepted; start the admin website only after Compose viewer acceptance.
  Keep authorization, provider credentials and native torrent transfers on the Rust server.
- PostgreSQL is canonical. Preserve IDs and the single Drizzle history. Startup never migrates,
  seeds or purges. Keep contracts generated and enforce authorization in server operations.
- Review Compose on Shadow's real local catalog, read-only. Coordinate one Hot Reload window owner.
  No live changes, publication, pushes or destructive data operations without explicit authorization.
- Keep secrets, catalog exports, captures and tracker data out of Git. Report checks performed
  and distinguish source, fixtures, desktop review and installed acceptance.
