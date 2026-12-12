# External titles in My Library

[Viewer plan](viewer-plan.md) · [Shared catalog providers](provider-plan.md) ·
[Family account access](account-access-plan.md) · [Delivery phases](0.2x-plan.md)

Let an administrator or family member, as their access allows, keep an external film or
series in **My Library** and track it without preparing a curated work. The home server
supplies the approved discovery catalogs once for the family. Each account owns its own
list, progress, and visibility. **Browse** remains the curated family catalog and
**Discover** is where people explore enabled upstream catalogs.

## Three actions from one result

| Action                    | Result                                                                                                                                                                                               |
| ------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Watch now**             | Open a lightweight page and resolve permitted sources on request. When the external title has no personal entry, the initial Direct Watch trial can keep progress in the current session.            |
| **Add to My Library**     | Create an account-owned external entry in one action. Favorites, watchlist status and progress can follow the account across authorized clients.                                                     |
| **Add to family catalog** | Open the administrator's editable, prefilled work draft for matching, Arabic translation, structure, artwork and classification. Create a shared catalog record only after explicit review and save. |

Use these actions on the same cards and in quick search according to server capabilities. Show
**Already in My Library** or **Open work** when a confirmed match already exists. When saving a
title with a known authorized local match, use the established catalog tracking path. Show clear
wording for existing records, ambiguous matches, and actions that need approval. Let the
administrator optionally pin an approved external discovery feed as a server-provided Home shelf
after source and account policies are implemented. A shelf is a view of a feed. It does not enroll
titles into anyone's library.

## Direct Watch

The account menu has a disabled **مشاهدة مباشرة** entry. The current
[watch request](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/player/watch-request.ts) requires a catalog UUID,
and [playback](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/player/playback.ts) uses it to resolve owned files
and progress. Add a separate typed external target for Direct Watch and reuse the existing watch
screen, player and source picker. Preserve the existing catalog playback path for matched works.

1. **Find a title.** Offer **Direct Watch** as an explicit search scope or entry point. Start
   with title or a supported provider link or ID. Show the title, year and media type, with
   optional minimal metadata for disambiguation. Prefer a confirmed local match and its
   configured sources when authorized. For a new film, resolve permitted sources after
   selection. For a series, add season and episode selection once the provider mapping is
   reliable.
2. **Choose a source.** A remote target identifies the provider, external identity, media type,
   and optional episode. Use an explicit target kind instead of inventing local UUIDs. Start with
   one supported native playback source. Resolve availability when requested and explain an
   upcoming release, missing source, or ambiguous episode. Use the normal catalog path and its
   permissions and source policy for matched records. Ensure a known catalog identity cannot
   use an external alias to bypass those checks.
3. **Watch with minimal data.** No artwork registration, media download, or family catalog record
   is needed. Use the lightweight title view and keep first-pass progress session-local for
   unsaved external titles. The [tracking plan](#identity-and-tracking) owns persistence and
   transfer into a curated record.
4. **Continue or add.** Play again, change source, or go back to the same search result.
   Administrators can open a prefilled Add Work draft from the result or after playback.
   Treat adding, saving artwork, and downloads as separate actions. For the first trial,
   enable Direct Watch for administrators. Evaluate allowing other family accounts through a
   server setting with clear source and audience rules once the flow is verified. Follow the
   [family access plan](account-access-plan.md#server-and-offline-behavior) for matched-work
   restrictions and external titles with unknown classification.

Start on Linux with a permitted playback fixture. Verify an external work with no artwork or
catalog record, an existing catalog match with source restrictions, no playable result, and
account switching. Check that Watch creates no catalog rows, registered images, or download jobs.
Add series after the movie path works. Android linked-file playback remains its first milestone.

## Lightweight title view and artwork

Reuse the current React styles, UI SDK interactions, card, and action row. The lightweight page
shows title, year, optional synopsis and artwork, a Play or Resume action, and the account's
watched or list state. Add a season/episode selector only where the provider can identify
episodes reliably. Keep extended credits, editorial scores, curated parental guidance, custom
artwork, downloads, and family discussion tied to the workflows and data that support them.
Use a clear missing-information state, especially for unassessed content and upcoming titles.

Read provider posters, banners, and logos through the approved delivery path for that source.
Display a neutral poster when art is missing, broken, unavailable, or disallowed. Apply the same
logo toggle where the source provides a separate logo and verified textless artwork. Use an
existing complete poster as supplied otherwise. Respect attribution and retention rules. An
account save should not copy originals or create image assignments. Where terms allow it, share
small cached renditions across eligible requests while checking authorization before serving
them. Use the [provider plan](provider-plan.md) for source and cache policies.

## Identity and tracking

The current [title and playback state schema](../../packages/database/src/schema.ts) is keyed
to local catalog titles, installments, and episodes. Design an additive account-owned
reference and tracking path through the existing review and migration process. Keep a stable
provider namespace, external ID, media kind, and optional confirmed episode identity. Store only
the minimum permitted display data and an accepted cross-provider link where needed. Keep list
and progress ownership explicit. Authenticated library queries should combine authorized local
and external entries with stable ordering and pagination.

- Make repeated saves and playback updates safe to retry. Reuse existing watched/progress
  semantics where they apply. Handle concurrent updates and account switching without sharing
  personal entries or rewinding newer progress.
- Treat titles, translated names, and episode positions as matching evidence. A reviewed exact ID
  mapping is needed before merging entries or copying progress for an episode. When a work enters
  the family catalog, offer to link or transfer personal state without duplicating the card or
  losing progress. Leave ambiguous episode progress in the external entry until resolved.
- Show when a provider is disabled, an item is removed upstream, or a match is no longer certain.
  Keep the user's owned entry and progress available where allowed, with a way to remove or
  relink it. Separate removal from My Library from deletion of viewing history.
- Apply the same account action grants and content policy to discovery, artwork, listing, and
  playback. Restricted accounts need a clear rule for external titles with unknown risk or age.
  Known catalog matches must pass the local policy even through a second provider ID. Personal
  external entries stay private initially. See [family access enforcement](account-access-plan.md#server-and-offline-behavior).

## Configure shared discovery once

Use the [shared provider configuration](provider-plan.md#shared-add-on-capabilities).
The operator manages available feeds. Per-account shelves and progress remain owned by the
account, including when a feed is turned off.

## Performance and delivery order

1. After the **0.2.2** provider-assisted draft exists, use one approved film catalog and a small
   fixture set to prove result → lightweight title → Watch. Reuse the same catalog result and
   normalized identity to open the admin draft.
2. Evaluate **0.2.3** personal external films after the My Library foundation. Measure the result
   list and saved entry with cold and warm caches. Fetch the first page of visible catalogs,
   load small poster renditions on demand, and fetch details or sources when a user opens
   a title or presses Play. Coalesce identical allowed metadata requests. Keep upstream
   failures outside the curated Home and Browse request path.
3. In **0.2.4**, extend account grants and evaluate member rollout through the family-access
   acceptance checks. Test one standalone external work, an existing local match, an
   ambiguous match, two accounts keeping the same work, provider interruption, rejected
   content, and linking after cataloging. For series, add a fixture with specials and
   differing numbering before enabling progress across sources.
4. In **0.2.5**, evaluate reuse on Android after linked-file playback is accepted. Test
   lightweight details and personal lists separately from each new playback path.

Compare request count, response bytes, image bytes, first useful result, and time to start
playback on the same data. Use server logs and client timings to distinguish provider wait,
database time, artwork decoding, and native playback. Keep deeper catalogs and extra sources
conditional on coverage gains and measured performance.
