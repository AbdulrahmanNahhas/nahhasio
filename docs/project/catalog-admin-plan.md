# Catalog and administration plan

[0.2.x delivery plan](0.2x-plan.md) · [Service ownership](../catalog/service-ownership.md) ·
[Database guide](../catalog/database.md) · [Editorial rubric](../../.agents/skills/nahhasio-cataloging/references/editorial-rubric.md)

Make **Add Work** quick enough for everyday cataloging. An administrator should be able to confirm one
match, check the handful of fields that need judgment, and save one coherent draft. Give advanced
editing and operational tools predictable homes, with the same UI SDK interactions as the viewer.

## Admin website cutover

The future dashboard will be a new lightweight UI SDK app; Svelte is a candidate. The GTK/React
client and static site are retired. Current administration uses the Rust API, local operator CLI,
and contextual tools in Compose. Native NixOS hosting, the working Compose app and a scoped
operator MCP take priority over building the dashboard.

Reuse the Rust operation and generated-contract boundaries. Accept the future dashboard on a
disposable catalog, including admin authorization and revocation, conflicts, artwork/uploads,
media jobs, and enabled maintenance operations. Browser routing is not authorization.

## 0.2.1 fourth risk dimension

The [Work parental guide](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/work/parental-guide.tsx) renders
**الألفاظ النابية والكحول** as **غير مقيّم** in its full view. Its compact view omits that row.
[PostgreSQL](../../packages/database/src/schema.ts) and the
[domain classification](../../packages/domain/src/classification.ts) store three dimensions.
Each has four severity values. The missing piece is the **fourth dimension**, currently represented
by the profanity and alcohol row.

1. Confirm the scope and Arabic labels of all four dimensions against the rubric before migration.
   The existing behavioral rubric includes foul language and drugs. Define how that scope changes
   and what remains under violence and behavior. Document examples and the treatment of mixed cases.
2. Introduce an additive PostgreSQL column and a nullable installment override in the existing
   Drizzle ledger. Existing work values start **unassessed**. A null override inherits the work
   value, while an explicit **none** means reviewed with no concern. Preserve the three old
   values. Use existing notes only as evidence for an explicit reviewed backfill.
3. Trace the field through title and installment read/write, Rust validation and CLI documents,
   OpenAPI and generated client types, legacy exports/imports, saved-work snapshots, the editor,
   Browse filters, Work and Watch, and reporting. Review recommendation scoring and policy
   comparisons where all dimensions are consumed. Preserve existing ranking behavior for
   unassessed records until the new scoring behavior is reviewed.
4. Rehearse on a disposable restored catalog. Cover old/new document compatibility, unrelated-field
   edits preserving a stored fourth value, override inheritance, explicit none, unassessed filters
   and the round trip through save, reload, and export. Verify viewer and editor presentation in
   Arabic RTL at both widths before any approved catalog reclassification.

## 0.2.2 provider-assisted Add Work

The [current create route](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/editor/work/work-editor-page.tsx)
starts from an empty work draft. The
[shared review flow](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/editor/json/document/use-document-review.tsx)
already previews and saves that document, and
[Rust provider operations](../../crates/catalog-core/src/editor/providers.rs) already cover artwork
discovery and TMDB season/episode data. Build Add Work around those boundaries so the structured editor,
JSON editing, and CLI continue to agree on the work document. The same draft can open from
[Admin provider discovery](provider-plan.md#admin-provider-discovery), a
[studio's Browse all works action](provider-plan.md#browse-all-works-from-a-studio), or
[Direct Watch](external-library-plan.md#direct-watch) for an administrator.

### Default flow

1. **Find a match.** Accept title or a recognized provider ID/URL. Show local matches first,
   including aliases and external IDs. Show provider candidates with title, year, format and art.
   Offer **Open existing work**, **Use match**, and **Start manually**. Require confirmation for
   ambiguous matches such as remakes, film vs. series, alternate cuts, or mismatched seasons.
2. **Build a draft.** Normalize supported fields on the server. Prepare the canonical title, useful
   aliases, supplied Arabic metadata, dates, runtime, format, external IDs, credits, genres,
   structure and artwork candidates where available. Match people, studios and vocabulary to
   existing records. For series, show how provider seasons, episode groups and specials map to
   local installments. Keep ambiguous references and missing data visible for review.
3. **Review what needs attention.** Show grouped proposals with provenance and a short summary of
   missing or conflicting fields. Preselect unambiguous factual fields for a new work. Keep
   existing curated Arabic text, structure, IDs and artwork for updates unless the operator
   selects a replacement. Offer manual edits and source-by-source retry while retaining the draft.
4. **Save once.** Use the existing server-authorized work review and atomic save path. Recheck
   duplicates, permissions, and stale revisions at apply time. Handle repeats without duplicate
   works, references or assets. Show publication and privacy clearly at confirmation. Under the
   current rules, a public draft is visible to family members. Return to the saved editor with
   useful follow-up links for unresolved fields.

### Sources and editorial suggestions

Use the [provider plan](provider-plan.md#providers-to-evaluate) to choose a source and check its
capabilities in the [API register](media-api-register.md). Store useful certification, market and
content descriptors as source evidence. Attach the source, scope and reason to a proposed age,
risk value or Arabic warning. A provider's external rating alone is insufficient evidence for
Nahhasio's four risks, theology assessment or six editorial scores. Keep uncertain and
unassessed fields visible for review.

Start with one film, then add a multi-season series and a special. Verify missing Arabic metadata,
ambiguous credits, a curated-work refresh and a stale review. The
[provider plan](provider-plan.md#server-reliability-and-maintainability) owns upstream retries,
quotas and caching. Use controlled fixtures before recording live-provider acceptance.
See the [private tracker](../development/tracker.md) for the retained NH-06 and NH-08 inventory.

### Poster, banner, and logo ownership

Work-level poster, banner, and logo remain separate assignments. Make textless treatment explicit
for a poster asset or assignment so the viewer and editor can make the same overlay decision.
Prefer verified textless candidates during review and retain existing images as fallbacks.
A missed or uncertain match goes to review, with a preview of the resulting poster.

For a standalone film with one installment, default to the work's poster and banner. Show
**Using work artwork** in the editor and allow a deliberate installment override. For series,
collections and specials, display installment-specific artwork where relevant and inherit
the closest suitable work asset otherwise. Preserve existing overrides until reviewed.
Define the mapping once for viewer results and editor previews, with surface-specific crops and
episode stills handled explicitly. Preserve original assets, IDs, paths, and offline compatibility.
Start the catalog cleanup with a report and preview, then apply approved assignments in batches.
The [viewer plan](viewer-plan.md#poster-and-preview-behavior) owns poster presentation and the account toggle.

## 0.2.2 admin organization

The [admin navigation](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/navigation.ts) already groups
catalog/editorial, data tools and server pages. The
[overview](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/server/overview-page.tsx) already includes
readiness and insights. Organize around the tasks administrators repeat.

| Area                    | Primary jobs                                                                                             |
| ----------------------- | -------------------------------------------------------------------------------------------------------- |
| **Catalog**             | Add and edit works, review incomplete records, manage people, studios, dictionaries, awards and artwork. |
| **Media**               | Find unmatched or missing files, review imports, track active jobs and manage retained media.            |
| **Server and access**   | Accounts, connectivity, updates, backup and recovery, operational checks and activity.                   |
| **Advanced data tools** | JSON, revision history and table inspection as their actual capabilities allow.                          |

Open the dashboard on **Add Work**, **Needs review**, **Media activity**, and meaningful server
health or backup issues. Link each item to the relevant record or filtered queue. Keep summary
charts one step away from daily actions. Build initial queues from existing, queryable state such
as missing artwork or unmatched files. Add a persistent review state only where the underlying
workflow needs one.

Use existing routes and permission checks while updating navigation. Reuse shared page headers,
search and filter controls, review dialogs, status feedback, and contextual actions across admin
workspaces. Use the [family access plan](account-access-plan.md) for the Accounts and Access
workspace and staged permission controls. Keep common work edits in the same workspace whether entered from the viewer or
dashboard. Preserve bulk selection and advanced JSON access. For narrow screens, prioritize the
task, current record, and save/review actions. Move secondary actions into UI SDK menus and preserve
drafts, validation messages and focus when changing sections.

## Editorial and operational improvements to evaluate

These extend the Add Work and dashboard phases. Start with the highest-frequency tasks and use the
same review semantics in structured fields, JSON and bulk editing.

### Make editorial review faster

- **Review meaningful changes by default.** The
  [current review screen](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/editor/json/document/change-review.tsx)
  shows values before and after and already has search. Group routine changes into identity,
  structure, artwork, and classification. Show what will be added, inherited, cleared or
  replaced with field-specific previews. Keep raw paths and JSON available for advanced use.
  Put conflict, privacy change and dropped association near the Save action when relevant.
- **Jump to the next unresolved field.** Link validation and provider conflicts to the
  specific field or installment. In a long draft show a small summary of items needing
  attention, with a distinction between a required correction and missing optional metadata.
  Retain the draft and selected tab on failed review. Evaluate an account-scoped recovery draft
  for interrupted sessions before adding any server autosave.
- **Support clean provider refreshes.** Show saved value, proposed value, and source together.
  Prefer filling empty fields, attach evidence at field level for meaningful proposals, and
  let editors choose a whole safe group or an individual change. Mark unavailable or outdated
  sources. A newer provider response should never silently overwrite a curated Arabic synopsis,
  manual credit match, risk decision, or picked artwork. Reuse this review for newly announced
  dates and episodes where identities are known.
- **Treat series structure as a matching decision.** Show current and proposed installments and
  the matched, new, and ambiguous episodes. Handles for order and filters help a long series,
  but matching must preserve stable UUIDs. Include a fixture with specials, fractional episodes,
  and two similarly named works. Surface the proposed date and media implications before apply.
- **Give classification review its own queue.** Filter by unassessed fourth risk, provisional
  upcoming records, or an installment needing an override. Show the evidence next to the current
  rubric and a short explanation of inheritance. Decide whether an editor needs to represent an
  explicitly unassessed installment under an assessed work before finalizing the override contract.
  Only add a distinct state if an editorial case requires it.

### Turn the dashboard into a place to resume work

- **Work queues with a next action.** Extend the
  [existing overview](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/server/overview-page.tsx) so each
  count opens a matching list and the list explains why each item is there. Useful queues
  include metadata gaps, unassessed risks, missing or unreadable artwork, unresolved external
  identities, unmatched files, and failed jobs. Show **next item** after a save and restore
  filters, sort and scroll when the editor closes. Keep queues paginated.
- **Fast, inspectable image work.** In the image picker, compare poster or banner choices at the
  actual card/hero crop, show textless status and assignment scope, and distinguish inherited,
  explicitly assigned, and missing images. Keep a before-and-after preview for a batch.
  The [episode batch picker](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/editor/artwork/episode-images-batch.tsx)
  gives a starting point for selection and partial status. Reuse the existing Images service for
  assignments and deletion guards. Separate an unreadable or missing file from an unassigned asset.
- **Improve vocabulary maintenance.** The
  [current admin coverage](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#administration-coverage) records read-only
  vocabulary inspection. Explore per-vocabulary search, translation gaps and usage counts
  with work links before adding write flows. If a reviewed merge is introduced, preview changed
  references and preserve identity or alias resolution as appropriate. Apply the same pattern
  to possible duplicate people and studios.
- **Keep batch work understandable.** Show the exact selection scope, a preview count, and
  affected fields. Make visible-page selection and all matching results explicit. Use the
  existing atomic review path where supported. For operations that legitimately complete
  item by item, show succeeded, skipped, and failed records with a way to retry failed items only.
- **Read the history of one record.** Link recent changes from the work editor and activity
  page. Show actor, timestamp, fields and record links where authorized. A restore proposal
  should open a fresh revision review against the current value and record a new change on save.
  Keep restoration and provider retry controls tied to actual server capabilities.
- **Show jobs and provider status in context.** A failed import should identify the relevant
  work, stage, and retry or resolve action. Use the
  [existing media workspace](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/media/media-page.tsx) and
  [activity page](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/activity/activity-page.tsx) for the route
  targets. Surface whether a provider is configured, reachable or rate-limited only when the
  service can establish that state. Keep storage, backup and update calls to action grounded in
  the existing server checks.

For acceptance, exercise a complete manual film, a clean provider film import, and a long series
requiring review. Count duplicate typing and trips between pages on the same local catalog. Then try
a private record, a stale review, an interrupted job, an image with existing assignments, and
a narrow window. Use these journeys to choose which queue or editor improvements to promote.
