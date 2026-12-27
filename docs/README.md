# Nahhasio documentation

## Project and releases

- [Roadmap](project/roadmap.md): current release, immediate work, and delivery order.
- [Desktop follow-up](project/desktop-follow-up.md): changes since 0.5.0 and the Linux review checklist.
- [Project guide](project/overview.md): product decisions, architecture boundaries, and catalog rules.
- [Release history](releases/README.md): versioned changes, upgrade requirements, and links to artifacts.
- [Private tracker](development/tracker.md): tasks, dependencies, decisions, and verification records.

## Development

- [Get started](development/getting-started.md) · [Test commands](development/testing.md)
- [Compose components](desktop/compose-ui.md) · [Hot Reload](development/compose-hot-reload.md)
- [Desktop player](desktop/player-production.md) · [Compose migration](project/compose-migration.md)
- [Android and TV](project/android.md) · [Historical GTK 0.2.0 baseline](project/current-product.md)

## Catalog and operations

- [Catalog schema](catalog/database.md) · [Migration baseline](catalog/migration-baseline.md) · [Catalog operator](operations/catalog-operator.md)
- [Deployment](operations/deployment.md) · [Recovery runbook](operations/runbook.md) · [Dated family-host handoff](operations/family-server.md)

Keep commands and enduring technical decisions in their owning guide. Use Beads for task status
and new evidence. For Markdown changes, run `devenv shell -- python3 tools/docs/check_docs.py` and
`git diff --check`.
