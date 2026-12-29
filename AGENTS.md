# Nahhas

- Preserve unrelated changes, existing functionality, and user data.
- Use `devenv shell -- <command>`. See [development](docs/development/getting-started.md) and [validation](docs/development/testing.md).
- Use Cargo for Watch, shared services, and operator tooling. Keep Compose/Kotlin as the migration reference; both clients use the versioned OpenAPI contract.
- Track work, decisions, and blockers through `nahhasio-tasks` (Beads).
- Keep application logic independent of UI frameworks. Reuse shared services, contracts, and components.
- Keep the UI Arabic-first with correct RTL behavior. Use the shared design system in `crates/ui`.
- The Watch server owns authorization, credentials, and media operations. PostgreSQL is canonical; preserve IDs and migration history.
- Never migrate, seed, or purge databases on startup. Use disposable fixtures for write tests.
- Keep secrets and private data out of Git. No live-data mutations, commits, pushes, or deployments without explicit authorization.
- Run relevant checks and report actual results, limitations, and regressions.
