---
name: nahhasio-compose-ui
description: Change or visually verify the Nahhasio Compose desktop UI.
---

# Compose UI

- Start from the [component map](../../../docs/desktop/compose-ui.md) and the affected page. Reuse shared controls; preserve approved Arabic RTL, keyboard focus and compact behavior.
- For visual iteration, use [Hot Reload](../../../docs/development/compose-hot-reload.md) with one window owner and Shadow's real local catalog. Use read-only actions or discard drafts. Keep screenshots private.
- After reload, check the affected interaction at wide and narrow sizes. Run the relevant [verification](../../../docs/development/testing.md) separately; a desktop check is not installed or Android acceptance.
