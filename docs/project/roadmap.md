# Roadmap and release policy

**0.2.0** is the previous numbered GTK baseline. **0.5.0** is the next public Linux target.
The old 0.2.1–0.2.5 labels identify internal checkpoints. Phone and TV have independent
verification and do not gate Linux.

## Phases

1. Keep the Compose app working and cover its viewer features, playback, device state and tested
   upgrade/rollback. The GTK/React source is already retired; keep compatibility with published artifacts.
2. Package and rehearse native NixOS hosting against a restored catalog. Keep the existing deployment intact until acceptance.
3. Add a scoped AI operator interface over the existing Rust API and CLI.
4. Build a new UI SDK admin dashboard later. Svelte is an option, not a dependency yet.

The [private dependency graph](../development/tracker.md) owns sequencing, tasks and evidence.
[Migration notes](compose-migration.md) own technical boundaries. The previous internal
checkpoint schedule remains at `git show 70eaaae:docs/project/0.2x-plan.md`.

## Work and verification

[Beads](../development/tracker.md) tracks active work, dependencies and acceptance evidence.
Use `devenv shell -- nahhasio-tasks ready` for next work, or `nahhasio-tasks graph nah-linux-release`
from the development shell for the release dependencies. Compare viewer parity against the
[released feature inventory](current-product.md) and use the [Compose migration](compose-migration.md)
for technical boundaries.

The previous roadmap and feature checklist remain in Git at `70eaaae:docs/project/roadmap.md`
and `70eaaae:docs/project/features.md`.
