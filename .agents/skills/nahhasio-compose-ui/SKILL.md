---
name: nahhasio-compose-ui
description: Implement or verify Nahhasio Compose Multiplatform UI in apps/client using the real local catalog and JetBrains Compose Hot Reload MCP for desktop iteration.
---

# Develop the Compose UI

1. Read the [Compose design rules](../../../docs/desktop/design-rules.md#compose-design-rules).
   Inventory affected pages, sections, components and states; inspect accepted examples before
   changing shared controls. Check the [accepted UI checkpoint](../../../docs/project/compose-migration.md#accepted-desktop-ui-and-next-work)
   before reopening an accepted design. Use [frontend-design](../frontend-design/SKILL.md) for a new design.
   For editor work, check the date's typing and calendar modes, selector hover and cursor, and
   matching footer button heights against the shared field and action rules.
2. Follow the [Hot Reload MCP workflow](../../../docs/development/compose-hot-reload.md).
   Coordinate one owner for the window. Check MCP status, identify the window, and inspect its
   semantics before interacting. Use only Shadow's persistent local development catalog for
   screenshots and application reviews; let Ash sign in without exposing credentials to MCP.
3. Use explicit reload after an edit; verify the result, not just the reload response. For
   visible changes, show the useful path in the owned window: navigate to the real entry point,
   exercise the changed interaction, and leave the result visible for review. Skip clicks that
   add no evidence. Check wide and narrow RTL, semantic names, input, and logs as relevant.
   Reacquire node IDs after UI changes. Use manual checks for physical keyboard focus, native
   dialogs, and native playback. Do not apply catalog changes during a visual walkthrough.
4. Run the relevant [project checks](../../../docs/development/testing.md) independently.
   Report which evidence is desktop development, Android, or installed Flatpak acceptance.
