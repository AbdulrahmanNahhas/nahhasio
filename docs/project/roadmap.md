# Roadmap and release policy

**[0.5.0](../releases/0.5.0.md)** shipped on December 18, 2026 on the Linux `alpha` channel.
It replaced the [GTK 0.2.0 viewer](current-product.md) with Compose. The old 0.2.1–0.2.5
labels in historical references were internal checkpoints. Phone and TV have separate release gates.

## Next Linux release

Use the [desktop follow-up checklist](desktop-follow-up.md#review-checklist) to qualify the next
Compose build. The viewer baseline has shipped; remaining work includes real-catalog UI review,
installed playback and offline/device state, and supported upgrade and rollback.

- Build a side-by-side Flatpak and test on Shadow before approving an installed update.
- Verify new catalog tools against the supported server versions and settle the desktop editor scope.
- Record the artwork disposition and independently restorable backup before any affected schema rollout.

## Delivery order

| Phase                      | Outcome                                                                                                                                                                             |
| -------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Linux desktop              | Verify the Compose viewer, editor, playback, and installed upgrade/rollback. Preserve the published GTK artifacts for recovery.                                                     |
| Watch on Rune              | Build [Rune parity](rune-migration.md) beside Compose; replace the installed client after parity and rollback are verified.                                                         |
| Native NixOS hosting       | Package the Rust API, operator CLI, media worker, and PostgreSQL services. Rehearse restore and rollback before any host change.                                                    |
| Scoped operator interface  | Start with [read-only MCP](../operations/catalog-operator.md#proposed-scoped-mcp-for-ai) over the Rust API; add reviewed writes later. Keep the local CLI for recovery and scripts. |
| Standalone admin dashboard | Reuse the same Rust operations. Svelte is a candidate; dashboard work follows desktop acceptance, hosting, and operator tools.                                                      |

[Android phone and TV](android.md) proceed on their own gates. Phone assembly and device sign-in
come before Media3 playback. TV needs a separate remote-control and legibility review.

## Longer-term plans

| Area                                            | Owning plan                                                            |
| ----------------------------------------------- | ---------------------------------------------------------------------- |
| Viewer, offline and library behavior            | [Viewer](viewer-plan.md) · [External titles](external-library-plan.md) |
| Catalog editing and artwork                     | [Catalog and administration](catalog-admin-plan.md)                    |
| Provider enrichment and release schedules       | [Providers](provider-plan.md) · [Airing](airing-plan.md)               |
| Restricted accounts and private remote browsing | [Account access](account-access-plan.md)                               |

## Work and verification

The [private Beads tracker](../development/tracker.md) records task status, blockers and acceptance
evidence. Run `devenv shell -- nahhasio-tasks ready` for ready work or
`devenv shell -- nahhasio-tasks graph nah-linux-release` for the desktop acceptance dependencies.
Keep publication, automated checks, and installed acceptance separate. See
[Compose migration](compose-migration.md) for technical boundaries.

The previous roadmap and feature checklist remain in Git at `70eaaae:docs/project/roadmap.md`
and `70eaaae:docs/project/features.md`; the internal checkpoint schedule is at
`70eaaae:docs/project/0.2x-plan.md`.
