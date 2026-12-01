# Airing works, dates, and status refresh

[Delivery phases](0.2x-plan.md) · [Provider plan](provider-plan.md) ·
[Viewer plan](viewer-plan.md#discovery-and-library-ideas)

## 0.2.1 consistent release behavior

The [calendar](../../apps/server/src/catalog/releases.rs) reads catalog dates and installment
status. [Tracking](../../apps/server/src/catalog/tracking.rs) already treats a dated installment
or episode on or before the database date as released and uses completed status for some
undated records. [Home](../../apps/server/src/catalog/home.rs) has both shared tracking lookups
and its own release predicates. Establish which surfaces disagree using the same fixtures
before changing those rules.

- Keep separate facts for an installment's lifecycle, a unit's release date, and an available
  playback source. An elapsed date can make a unit eligible under the release rule. It cannot
  establish a playable file, change source permissions, or publish editorial work.
- Decide what **Today**, **Upcoming**, **Airing**, **On hiatus**, **Completed**, and unknown dates
  should mean. The [stored release statuses](../../packages/database/src/schema.ts) are
  announced, airing, completed, and unknown. Add a stored state only when a real workflow
  needs one. Choose a shared server date boundary and preserve the source's
  date precision and market when they affect interpretation.
- Bring Home, Work, Watch, Browse, the calendar and tracking counts through the same release
  evaluation where the semantics agree. A series can grow after a viewer caught up. Keep prior
  episode marks and progress, show the next released unwatched episode, and distinguish caught
  up from the whole series being complete. A standalone film should have a clear upcoming,
  released with no source, or available state.
- Test date rollover, postponed or cancelled releases, missing dates, split seasons, specials,
  long-running shows, films with multiple market dates, and an episode whose date passes before
  any source works. Verify that edits do not change episode IDs or invalidate stored progress.

## 0.2.2 provider-assisted schedule refresh

Use the [Add Work review path](catalog-admin-plan.md#022-provider-assisted-add-work) for schedule
changes. Start with a manual refresh on a matched airing work. Compare provider dates and
status with the current record, showing changes such as rescheduling, a new episode, or a
finale claim. Open the exact season and show ambiguous unit mappings and locally edited fields.
Refresh only matched provider identities. Keep new, ambiguous, or conflicting installment and
episode mappings as proposals.

Then trial periodic server refresh of recently announced and airing works with confirmed IDs.
Run outside viewer requests and startup. Use bounded jobs or a worker with shared quota,
retry/backoff, stale-result detection, and idempotent results. Show last checked, last successful,
provider source, and a useful error in the admin queue. Start with provider suggestions and
reviewed apply. Consider automatic application for explicitly enrolled, unambiguous date-only
updates after validating the policy on restored data. Preserve manual overrides, record changes
through the editor/audit service, and send early completion, reversal, and restructure proposals
to review. Reaching the last known episode date alone is insufficient evidence of completion.

Measure throughput and requests per refreshed work. Reuse the recorded result in Home and the
calendar instead of triggering upstream lookup for each visitor. During an outage continue
displaying reviewed dates with stale or uncertain status where appropriate. Do not let a provider
failure hold up playback, Home, or Browse.

## 0.2.3 viewer follow-up

Add a **Following** calendar view once follow state and permissions are accepted. Highlight
recent schedule changes, the next confirmed date, and a playable source only when verified.
Consider opt-in in-app release reminders after the schedule is stable. Deduplicate reminders
per account and episode, and define what happens if a date changes or the user unfollows.
