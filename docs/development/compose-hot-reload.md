# Compose Hot Reload in Rune

Use the official [JetBrains Compose Hot Reload MCP](https://kotlinlang.org/docs/multiplatform/compose-hot-reload.html#mcp-server-for-ai-agents)
for desktop UI iteration. The project pins Hot Reload 1.3.0 with Kotlin and Compose compiler
2.4.21, Compose Multiplatform 1.12.2, and the Gradle 9.8.0 wrapper. The pinned nixpkgs input supplies
JBR 25 to Hot Reload; Gradle and the app's compilation toolchain stay on JDK 21. Normal Android,
desktop tests, and packaged runs do not apply the Hot Reload plugin.

1. Reuse Shadow's running persistent development API at `http://127.0.0.1:23103`. If it is
   not running, follow the [persistent catalog setup](../../apps/watch/compose/README.md#manual-review-with-shadows-persistent-catalog).
   Never start a second stack over an occupied port or use the family server as a substitute.
2. Agree on one controller for the checkout. In a separate terminal, launch the normal
   `io.nahhasio.client.Nahhasio` desktop entry point in local-catalog mode:

   ```sh
   devenv --profile compose shell -- nahhasio-compose-hot
   ```

   The launcher uses the existing native player builder. Sign in by hand with the local account
   if needed; don't pass credentials through MCP or include them in captures or logs.

3. Enable `compose-hot-reload` in Rune's MCP menu for the UI session, or override `disabled`
   to `false` in local OpenCode configuration. The [project config](../../opencode.json)
   keeps it disabled by default so regular sessions do not start Gradle. Check Rune's MCP
   status or `opencode mcp list`; use `/reload` if the config did not appear.
   No service restart is normally needed. In Code Mode, discover the tools by searching for
   `compose-hot-reload`. Check `status` and `list_windows`, then pass the returned window ID
   to window tools. An MCP connection alone does not mean the app is connected.
   If `status` returns `connected: false`, verify that the owned `nahhasio-compose-hot` launcher
   is running. A regular `nahhasio-compose-local` window does not register with the MCP.
4. Use `get_semantic_tree`, `take_screenshot`, `resize_window`, and supported semantic input
   actions such as `click`, `type_text`, and `scroll`. Reacquire node IDs after changes.
   After an edit, call `reload` and confirm the visible result and state. Use `status`,
   `get_ui_error`, and bounded `get_logs` for diagnosis. Keep user-specific captures out of Git.
   For a visible change, let Ash watch the relevant walkthrough in Rune: go through the real
   entry point, exercise the change, and leave the useful result visible. Use read-only actions
   or discard drafts on the real catalog; verify saves on disposable data.
5. Close only your own hot window when finished. Do not restart, reset, or steer a window
   another session owns. For a manual non-hot fallback, use `nahhasio-compose-local`.

The app and MCP share ignored `.devenv/state/compose-hot` state, not the normal desktop build
directory. The launcher, recompiler, and MCP use separate Gradle project caches; Gradle's shared
dependency cache is unchanged. Locks reject a duplicate launcher or stdio server. Do not run
a second hot build manually against the same state. Keep the headless MCP tools disabled:
they are not the application entry point and can generate a different view.

MCP is experimental. Screenshots cover Compose content, not system decorations or native video
surfaces. Input works only for nodes exposing the relevant semantic actions; it does not prove
physical keyboard, pointer, or native dialog behavior. Restart the owned hot window for native
code, resource or startup changes that do not reload. This workflow does not establish Android,
installed Flatpak, or release acceptance.

A successful compile/reload can still leave a stale Compose callback in an open dialog. If
the app reports a linkage error or the window disappears after reload, check logs and windows.
When the window is yours and there is no draft to preserve, restart the owned app and verify
its replacement window against the same local API. Report the restart as such, not as a
state-preserving reload.

On Shadow's Niri/XWayland session, MCP saved PNGs but both captures were black. Do not count
those as visual evidence; use a compositor capture of the owned window when you need visual
evidence. Niri can also retile the window after an MCP resize. Check the actual bounds after
the operation; float your own window if the compositor keeps overriding the requested size.

The Shadow check on 2026-12-06 used the canonical API and normal desktop entry point. Rune
inspected Browse, navigated via semantic clicks, entered an Arabic search query, observed layout
geometry change on resize, and read runtime and Gradle logs. An explicit reload changed the
Browse heading in the same window and preserved the query. The test edit was removed.
