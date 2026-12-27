# Shared catalog providers

[Catalog and administration](catalog-admin-plan.md) · [Release policy](roadmap.md) ·
[Current provider configuration](../development/getting-started.md#environment-configuration) ·
[API register](media-api-register.md)

This plan follows the [implemented Add Work identifier flow](catalog-admin-plan.md#provider-assisted-add-work).
Choose documented free or free-tier
providers whose terms fit the shared family catalog. The server operator configures one
project or eligible server credential per provider and deployment where required. Linux,
Android and other clients use the authenticated Nahhasio API. Family accounts need no
external provider accounts or keys. This plan covers catalog enrichment. Existing playback
and subtitle providers have their own delivery and configuration paths.

## Providers to evaluate

Use the [API register](media-api-register.md#catalog-discovery-images-and-schedules) for
capabilities, credentials, quotas and terms. Start with TMDB for matching and prefilled drafts.
Keep existing Fanart artwork as a supplement where permitted. Evaluate TVmaze for schedule
gaps and Wikidata for Arabic aliases or cross-provider IDs. Validate each new source against a
specific gap with controlled fixtures. See [the tooling research](media-tooling-research.md#what-other-media-apps-disclose)
for comparisons with other apps.

## Server reliability and maintainability

- **One fetch for shared facts.** Start with the existing Rust provider code and shared HTTP
  client. Key reuse by provider, matched entity ID, content type, locale or market, and requested data.
  Coalesce identical requests and respect permitted cache lifetimes and quotas across all clients.
  Keep personal progress, preferences, and private catalog state out of outbound lookups. Use
  approved title, year or external ID inputs when needed to find a candidate.
- **Use a second source for a specific gap.** Look at locally approved data first. Request
  secondary fields when TMDB leaves a gap or an editor asks for a comparison. Separate the
  provider claims from the accepted work document and record the source, retrieval date and
  entity scope where useful. Keep artwork permissions, caching, offline snapshots, and export
  or redistribution terms explicit for each provider. External IDs assist matching while local
  UUIDs retain ownership and tracking.
- **Distinguish failure cases.** Missing configuration, no match, rate limiting, temporary
  failure and conflicting data need different UI messages. Respect `Retry-After` alongside
  bounded retries and concurrency. Keep successful partial results and the current draft. An
  upstream failure should leave Home, Browse and already reviewed works available using stored
  catalog data.
- **Make refresh selective.** Prefer refreshing followed or upcoming works with confirmed
  external IDs. Propose new episode dates as a reviewable diff when a schedule changes.
  Keep historical facts and editorial fields stable. Trigger optional background refreshes only
  after checking coverage, terms, shared quotas, and job recovery. See the
  [airing plan](airing-plan.md#provider-assisted-schedule-refresh) for refresh behavior.
- **Expose useful provider health to admins.** Show enabled capability, last successful lookup,
  and available quota or retry timing where the provider exposes it. Give an explicit test
  action with a safe synthetic lookup during verification. Keep credentials and raw responses
  out of client payloads and routine logs.

## Implementation sequence

1. **Verify identifier imports:** Exercise the TMDB film path and the existing Add Work providers.
   Expand series matching and Fanart supplements where permitted. Keep manual Add Work available
   when no provider is configured.
2. **Evaluation:** Compare TVmaze for schedule gaps and Wikidata for Arabic aliases and ID matches.
   Use a fixture set spanning an Arabic alias, a standalone movie, a remake, a long multi-season
   series, an anime split season, and a special. Record useful prefills, missing data, incorrect
   matches, and request count. Try concurrent identical requests, missing keys, 429 responses,
   schema changes, and partial service failure.
3. **After evidence:** Enable a secondary source only where it improves the relevant field or
   workflow under the free shared-server constraint. Make one recorded comparison per new
   capability. Recheck terms and quotas at implementation before configuring live access.

## Admin provider discovery

Add **Discover** under Admin → Catalog alongside **Add Work**. Let an editor browse the upstream
catalog by provider, search, and open views such as **Upcoming**, **Airing**, and **By season**
where that source supports them. Use paginated queries with bounded filters. The provider name,
date precision, and existing Nahhasio match should be clear on each result. A result with an
unknown date stays unknown. A title appearing in a schedule does not establish playback.

- **First slice:** Use TMDB Discover and the shared Add Work machinery. Allow one click on
  **Add to family catalog** to open a prefilled, editable draft. Show **Open existing work**
  for a confirmed local match and **Review match** for ambiguous or conflicting IDs. Support a
  source link or external ID as a fast alternate entry point. [TMDB Discover TV](https://developer.themoviedb.org/reference/discover-tv)
- **Review in Arabic:** Prefer a source's Arabic title and synopsis where available and keep the
  canonical title and original text available for comparison. Offer a clearly marked suggested
  translation or allow a manual translation when source Arabic is missing. Review wording and
  factual changes before saving. Reuse the same draft and review step as manual Add Work. An
  administrator can choose artwork, translate, or correct structure without leaving the flow.
- **AniList and other catalogs:** The desired AniList experience is paginated browsing with
  anime discovery and upcoming releases, followed by the same Add Work flow. Confirm that the
  proposed use is permitted before enabling it. Admin-only access limits who can use the
  feature. AniList's provider terms still apply. Where upstream use is unclear, retain the
  option to open the provider's own catalog and use the provider link or ID as an editorial
  reference, with manual entry or supported enrichment. Treat TVmaze and other sources as
  candidates for views they can actually supply. [AniList terms](https://docs.anilist.co/guide/terms-of-use)
- **One discovery interface:** Use shared UI SDK controls for source selection, filter options,
  result paging, and match review. Name unsupported facets and unavailable sources clearly.
  Add a provider to the same flow when it can supply the required result fields and its
  free shared-server terms allow browsing, display, and the selected imports.

Browsing upstream should leave the family catalog intact. Shared provider caching follows the
rules above. Only an explicit reviewed save creates a catalog record or registers chosen
artwork. Keep **Add to family catalog**, personal list actions, and
[Direct Watch](external-library-plan.md#direct-watch) distinct. The
[external library plan](external-library-plan.md#three-actions-from-one-result) covers how
approved shared feeds can also supply personal external entries. Verify a film, a series with an upcoming
episode, an undated entry, an existing match, missing Arabic text, and an unavailable provider.

### Browse all works from a studio

Start from the existing [studio works page](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/catalog/entity-works-page.tsx).
It already shows the studio identity, roles and works linked in Nahhasio. An admin can choose
**Browse all works** to open the same Discover page used by Add Work, scoped to that studio.
Keep the studio name, selected source and return path visible. Use two clear views, **In
Nahhasio** and **From provider**, each with its own count and compatible filters. On narrow
screens, keep the main card action visible and put source links in the UI SDK actions menu.

| Result                             | Main action                                                                                                        |
| ---------------------------------- | ------------------------------------------------------------------------------------------------------------------ |
| Confirmed catalog match            | **Open work**. Keep stored tracking and editorial data with the existing record.                                   |
| External title with no known match | **Add to family catalog**. One click opens the prefilled, editable Add Work draft with source and credit evidence. |
| Conflicting ID or ambiguous match  | **Review match**. Show the possible existing records and the reason for uncertainty before starting a new draft.   |

Use an existing verified company reference when available. The entity editor already manages
[reference links](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/entities/entity-references.tsx). If there
is no recognized match, ask the admin to compare provider company candidates before browsing that
company's works. A matching name alone is insufficient. TMDB's movie and TV Discover filters
accept company IDs. Show the roles the provider actually supplies. A production-company match
does not establish an Arabic dubbing credit. [TMDB movie filters](https://developer.themoviedb.org/reference/discover-movie) · [TMDB TV filters](https://developer.themoviedb.org/reference/discover-tv)

Put **Open on TMDB**, **Open on IMDb**, or another provider in the result's secondary actions
when a verified ID or reviewed reference exists. Use validated destination links and keep
provider credentials server-side. Return from the draft or external page to the same studio,
scope, filters and selected result. Load upstream results only after the admin opens Discover.
Reuse paginated summary cards and fetch full metadata only for an opened result or draft.

Use the same path for anime studios and anime by season: keep film/series and airing filters
where the provider supports them. Use stable external identities and review differences in
season or special numbering before proposing structure or credits. Extend to people or linked
franchises if the source supplies a reliable filter or credit list. Unsupported or ambiguous
sources can offer a reference link and manual Add Work. Keep provider availability, scope and
partial failures visible while the local studio page stays available.

Start after the 0.2.2 film import slice. Verify a studio with local and upstream works, two
similarly named companies, an anime with a split season, a result already present under a
different title, a missing IMDb link, and a provider timeout. Check that opening Discover or
leaving a draft creates no work, artwork or credit.

## Shared add-on capabilities

Nahhasio already has [native Stremio-compatible torrent source discovery](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/streaming.md#torrent-addon-configuration)
for explicitly configured endpoints. Stremio documents separate manifest, catalog, metadata,
stream, and subtitle resources. Nuvio's TMDB-backed catalog add-on is an example of a discovery
source that can be considered independently of video sources. Compatibility depends on the
specific protocol features and results an add-on uses. See the
[tooling research](media-tooling-research.md#nuvio-and-stremio-ideas-to-adapt) and
[API register](media-api-register.md#add-ons-subtitles-segment-markers-and-account-data). [Stremio add-on SDK](https://github.com/Stremio/stremio-addon-sdk) · [Nuvio catalog add-on](https://catalog.nuvio.tv/)

- Start by measuring whether one supported add-on fills a clear gap in discovery or playable
  sources. Add capabilities individually and reuse the typed discovery or source contract.
  Use a controlled fixture for malformed results, cancellation, provider outage, and an
  unsupported result.
- Give the operator enabled catalogs and per-source capabilities in one place. Catalog requests and metadata credentials
  stay server-owned. Compose clients decode media locally; the home server owns native torrent
  transfers under the [playback lease design](compose-migration.md#playback-ownership).
  Disable a feed without deleting personal entries. Discovery and playback never create a
  durable server acquisition job.
- Surface per-add-on capabilities and enabled state to admins. Maintain a bounded set of reviewed
  endpoints and supported result types. Keep remote executable extensions outside the app, and
  restrict egress and returned URLs to the approved capability. Preserve authorization, whole-work
  files-only policy, and the existing separation of Play and explicit downloads.

Port the configured stream add-on path first and define a typed adapter for manifest, stream,
and subtitle results. A stream add-on can provide a direct permitted source or a torrent
identity. Nahhasio's native player and Rust torrent engine own actual playback. Subtitle
add-ons feed the existing track picker. Match by work, episode and language, and retain the
uploaded/linked and embedded-track paths. Evaluate catalog and metadata resources as discovery
needs them. Share the approved configuration through the family server across all clients.
[Stremio protocol](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md)

The server's torrent-source API uses the shared Rust adapter. Its opt-in
`NAHHASIO_SERVER_TORRENT_ADDONS` setting uses the existing add-on JSON shape; it is a
private server setting, not a Compose profile or a replacement for GTK's existing
configuration. With no configured provider, discovery is unavailable. The API returns
only bounded source summaries and opaque, short-lived IDs. It does not expose provider
URLs, credentials, raw provider labels, torrent identities, file indexes or trackers.
Selection rechecks access, the exact catalog mapping and whole-work playback policy.
A validated selection does not start a transfer.

Use Nuvio's documented protocol integration as a reference. Consider code or an engine
dependency only after checking its license, native packaging, supported formats and measured
benefit on the same fixtures. Nuvio Engine uses C++20 and libtorrent and is marked as under
active development. Its GPL-3.0-or-later license also requires a review before reuse in
Nahhasio's MIT-licensed build. Protocol-compatible add-ons let the family reuse
upstream catalog, stream and subtitle services with a small client integration.
[Nuvio Mobile](https://github.com/NuvioMedia/NuvioMobile) ·
[Nuvio engine](https://github.com/NuvioMedia/nuvio-engine)
