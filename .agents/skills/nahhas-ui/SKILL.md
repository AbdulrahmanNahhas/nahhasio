---
name: nahhas-ui
description: Build or verify Nahhas Rune screens, Arabic RTL interactions, shared components, themes and the gallery. Use for Watch desktop UI and Compose visual parity checks. Excludes backend-only, catalog editing and decoder-only tasks.
---

# Nahhas UI

1. Read the affected view and [shared controls](../../../crates/ui/src/lib.rs). Use the `rune`
   skill for framework APIs and the [pinned checkout](../../../docs/project/rune-migration.md#rune-development).
   Compare the same interaction with the [Compose reference](../../../docs/desktop/compose-ui.md).
2. Use `kit`, `FONTS`, `FAMILIES` and the existing rune-kit controls. Keep Watch data and
   commands in the client. Put reusable styling and interaction in `crates/ui`, with synthetic
   examples in the [gallery](../../../crates/ui/examples/gallery.rs). Keep I/O off the UI thread.
3. Apply Arabic RTL at the root. Check mixed titles, LTR addresses and timecodes, wrapping,
   stable element keys, focus order, accessible names, and busy, error and empty states.
4. Render both `arabic-dark` and `arabic-light` at compact and wide sizes. Inspect the PNG and
   tree, then exercise the interaction with keyboard and pointer. For example:

   ```sh
   devenv shell -- nahhas-rune gallery --scene arabic-light --size 360x800 --snap /tmp/opencode/gallery.png --tree /tmp/opencode/gallery.json --settle
   ```

5. Run the relevant [Watch checks](../../../docs/development/testing.md#rune-watch-gates).
   Use disposable profiles and fixtures for Inspector, screenshots and writes. For Compose
   comparisons use [Hot Reload](../../../docs/development/compose-hot-reload.md) with a single
   window owner. Keep local catalog review read-only and captures private. Report native playback,
   assistive technology and installed-app results separately from headless checks.
