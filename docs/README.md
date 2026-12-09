# Nahhasio documentation

| Need                                                  | Start here                                                                                                                          |
| ----------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| Build and run locally                                 | [Development](development/getting-started.md)                                                                                       |
| Track work, decisions or migration                    | [Private Beads tracker](development/tracker.md) · [Migration boundaries](project/compose-migration.md)                              |
| Verify a change                                       | [Test commands](development/testing.md)                                                                                             |
| Change Compose UI or inspect the app                  | [Component map](desktop/compose-ui.md) · [Hot Reload](development/compose-hot-reload.md)                                            |
| Understand playback or legacy compatibility           | [Compose player](desktop/player-production.md) · [GTK behavior](desktop/behavior.md) · [0.2.0 baseline](project/current-product.md) |
| Change schema, review catalog records or recover data | [Database](catalog/database.md) · [Migration baseline](catalog/migration-baseline.md) · [Runbook](operations/runbook.md)            |
| Build a release or operate an installed host          | [Deployment](operations/deployment.md) · [Installed evidence](operations/family-server.md) · [Release history](releases/README.md)  |
| Clarify product rules                                 | [Product ownership](project/overview.md) · [Android](project/android.md)                                                            |

Keep stable commands and technical contracts in their owning guide; keep active tasks and
handoffs in Beads. Historical verification is evidence for its recorded build and environment.
Run `devenv shell -- python3 tools/docs/check_docs.py` and `git diff --check` after Markdown edits.
