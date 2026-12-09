# Nahhasio agent instructions

Start with the [documentation index](docs/README.md). Use the [agent playbook](docs/development/agent-playbook.md)
to select the relevant workflow and guides.

## Work in this checkout

- Inspect Git status and the owning source before changing it. Preserve unrelated edits and reviewed
  UI. Work in the main chat without subagents. Commit, push, publish, install, or change live
  systems or data only within the user's explicit authorization.
- Use the declared [development environment](docs/development/getting-started.md) on Shadow.
  Run project commands inside devenv or through `devenv shell --`. Keep retained work in this
  checkout, disposable work in `/tmp`, and credentials out of Git and logs. Ask before accessing
  `/saved/nixos-config`.
- Keep code, identifiers, comments and commit messages in English. Reply in the user's language.
  Use Modern Standard Arabic for Arabic replies and the established Arabic RTL language in the app.
- Keep fixes scoped. Establish the failure with source or a focused check and verify through the
  normal entry point. Follow the [verification guide](docs/development/testing.md). Distinguish
  source, browser fixtures, GTK, packaged builds, and installed behavior.
- Keep build and validation commands reproducible and locally runnable without a Git host or CI
  service. Prefer existing owners and implementations; avoid temporary architectural paths,
  duplicated logic, unnecessary abstractions and dependencies without a demonstrated purpose.
- Update any guidance made stale by your change in its owning guide. For Markdown and skills,
  follow [maintenance](.agents/skills/nahhasio-maintenance/SKILL.md). Keep plans, historical evidence,
  and operational procedures in their owning docs. After meaningful milestones, update the
  applicable roadmap checkpoint with completed work, remaining gaps and actual verification.

## Parallel sessions and reporting

- For Compose desktop UI implementation and review, use the [Compose UI skill](.agents/skills/nahhasio-compose-ui/SKILL.md)
  and the [Hot Reload MCP workflow](docs/development/compose-hot-reload.md). Agree on one owner
  for the hot window; do not attach a second controller or take over another session's window.
  When useful, let Ash watch verification in the actual app: reload, navigate to the affected
  screen, and exercise the changed interaction. Do not drive unrelated pages for show.
- When separate OpenCode sessions work in parallel, the engineering session owns application logic,
  backend, architecture, playback internals, testing, roadmap, and project documentation. The UI/UX
  session owns visual design, interaction, and presentation. Read across that boundary for context;
  coordinate shared files, tests, and contract changes before editing them. Recheck Git status,
  preserve the other session's work, and do not stop or restart its processes.
- For the next Compose work, use the [accepted UI checkpoint and handoff](docs/project/compose-migration.md#accepted-desktop-ui-and-next-work).
  Keep contextual editors and viewer migration in separate sessions. Keep Browse Filters and
  Global Search together; Builder owns player and torrent work. Coordinate shared files and the
  hot window before making cross-lane changes.
- End every response in Rune with a concise Markdown summary covering task status, completed work,
  remaining work, verification performed, the next step, and whether Ash's review or approval is
  needed. Distinguish observed results from pending checks.

## Product boundaries

- For Compose UI, follow the [Compose design rules](docs/desktop/design-rules.md#compose-design-rules).
  Build adaptive Arabic RTL layouts with shared Nahhasio controls and surfaces. Do not introduce
  stock purple primary buttons, unstyled Material dialogs, or page-local copies of shared controls.
  Audit the affected page, sections, and components before changing them; preserve accepted designs
  and verify the result at wide and narrow sizes on Shadow's real catalog.
- `apps/client` is the Compose replacement. Follow the [0.2.1 foundation and playback proof](docs/project/compose-migration.md#021-foundation-and-playback-proof).
  Keep shared state, networking and UI in Kotlin and native media and server policy in Rust.
  Keep OS APIs in platform adapters. Establish the shared Android target and app host early;
  Linux remains the primary release target. Use React as a functional and visual reference, not
  a pixel-copy requirement. Improve Compose during migration, taking useful cues from Nuvio
  while preserving Nahhasio's Arabic RTL identity. All application previews, visual reviews,
  agent-driven UI tools and screenshots use Shadow's real local catalog. Synthetic data is
  permitted only in isolated automated tests, never as a visual-review catalog.
- Start installed Linux test Flatpak verification early; development proofs are not installed
  acceptance. Follow the [0.5.0 delivery plan](docs/project/0.2x-plan.md) for release and retirement.
- Follow the [product boundary](docs/project/overview.md#product-ownership): Compose owns regular
  user workflows and the contextual, administrator-only Artwork Studio. `apps/website` will own
  comprehensive administration, and the Rust server serves both. Do not build a web viewer or
  begin implementation of the admin website before Compose viewer acceptance. Keep existing
  GTK/React admin workflows and dependencies until their replacement is accepted.
- `apps/linux/ui` still contains the GTK/WebKit viewer and administration UI and a local
  browser preview. `apps/website` still builds the static product site. See the
  [development map](docs/development/getting-started.md#repository-map) and
  [desktop design rules](docs/desktop/design-rules.md).
- Keep the typed native bridge, generated OpenAPI boundary and bounded queries. Enforce
  authorization on the server in every new workflow, not in client controls alone. Keep runtime
  secrets and native operations behind their owning boundary.
  The browser preview owns its development adapter; it is not a production browser transport.
  Do not hand-edit `routeTree.gen.ts` or `packages/api-contract/src/generated.ts`.
- Keep GTK, mpv, database and server dependencies out of `crates/client-core`. Follow the
  [client architecture](docs/desktop/architecture.md) before changing build or runtime boundaries.
  Keep Rust learning exercises under [Aqua's ownership](docs/development/getting-started.md#development-after-transfer-and-learning).
- Keep provider credentials server-owned. Preserve the separate Save work, Play, server download
  and device download workflows. Whole-work files-only policy and offline watched/progress sync
  follow the [project guide](docs/project/overview.md).
  Use the [playback ownership design](docs/project/compose-migration.md#playback-ownership):
  native torrent transfers stay server-side, decoding stays client-side, and embeds and offline
  device media retain their own paths.

## Catalog and operations

- PostgreSQL is canonical. Preserve UUIDs, account ownership, tracking, editorial data, artwork
  paths and the single `packages/database/drizzle/` migration history. Startup never applies
  migrations, seeds, imports or cleans data. Rehearse additive changes on disposable restored data.
- Use the [database workflow](.agents/skills/nahhasio-db/SKILL.md) for catalog operations and the
  [cataloging rubric](.agents/skills/nahhasio-cataloging/SKILL.md) for editorial decisions. The local
  Rust operator requires an explicit database target. Keep authorized writes transactional and
  revalidate authorization within mutations. Preserve established identity/password compatibility.
- Read the [installed-host handoff](docs/operations/family-server.md) before authorized family
  operations and the [migration baseline](docs/catalog/migration-baseline.md) before recovery.
  Use the scoped HTTPS workflow where supported. Keep Shadow development separate and follow the
  [runbook](docs/operations/runbook.md) for backups and restores.
- After authorized family-catalog changes, refresh the private lists as described in the
  [catalog guide](docs/catalog/database.md#personalized-catalog-snapshots). Keep personalized
  exports, private captures, backups and provider credentials outside Git.
