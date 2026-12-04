# Page feature backlog

[Documentation index](../README.md) · [Product scope](overview.md) · [Roadmap](roadmap.md)

**On this page:** [Viewer](#shared-ui-and-navigation) · [Playback](#player-page) · [Administration](#admin-overview-page) · [Acceptance](#consolidated-acceptance)

This is a planning inventory started on 2026-10-25. Checked items describe source or
checkpoint implementation. Open items may still need a narrower implementation or acceptance
review. Use [Client behavior](../desktop/behavior.md) for present-day flows and
[Testing](../development/testing.md) for the applicable checks. The [0.2.x delivery plan](0.2x-plan.md)
links the detailed viewer and administration proposals. See the [0.2.0 inventory](current-product.md)
for implemented features and technologies.

## Shared UI and Navigation

- [x] Arabic and RTL interface
- [x] Sidebar navigation
- [x] Viewing and admin areas
- [x] Account menu
- [x] Keyboard focus and accessible controls
- [ ] Remember page layouts and filters
- [x] Selected server and login connection status
- [ ] Offline mode indicator
- [ ] Background task notifications
- [ ] Consistent empty, loading and error states
- [ ] Review narrow-window layouts
- [ ] Review keyboard navigation across all pages

## Server Selection and Login Page

- [x] Email and password login
- [x] Show/hide password
- [x] Login validation and pending state
- [x] Add server
- [x] Test server connection
- [x] Show server name and version
- [x] Remember selected server
- [x] Rename/remove saved servers; add a new connection to change its address
- [x] Switch server
- [x] Remember session in private, server-bound native storage
- [x] Explain connection and certificate errors
- [x] Explain client/server version mismatch
- [x] Open saved library without the server
- [ ] First server owner setup
- [x] Improve login layout

## Home Page

- [x] Featured works
- [x] Catalog shelves
- [x] Planet shelves
- [x] Continue Watching shelf in source
- [ ] Recently watched
- [ ] Saved works
- [ ] Available on this device
- [ ] Available on the server
- [ ] Recently added server files
- [ ] Customize shelves
- [ ] Offline home using saved works

## Awards Directory and Archive

- [x] Open the Awards directory and individual award archives from Home
- [x] Show up to five recent winning works per award
- [x] Browse recorded years and distinguish winners and nominees by category
- [x] Open the associated work or installment

## Search Page

- [x] Search works
- [x] Search Arabic and original names
- [x] Search/filter catalog results
- [ ] Search people and studios together
- [ ] Search episodes and parts
- [ ] Search saved works offline
- [ ] Search history
- [ ] Clear search history
- [ ] Show media availability in results
- [ ] Save searches

## Browse Page

- [x] Browse all works
- [x] Views
  - [x] Poster
  - [x] Banner
  - [x] Logo
  - [x] Table
- [x] Card size controls
- [x] Display details controls
- [x] Group by
  - [x] Year
  - [x] Format
  - [x] Audience
  - [x] Release status
  - [x] Watched state
  - [x] Planet
  - [x] Genre
  - [x] Country
  - [x] Studio
  - [ ] Media availability
- [x] Sort by
  - [x] Latest released part
  - [x] Release year
  - [x] Score
  - [x] Title
  - [x] Last updated
  - [x] Recently added
  - [ ] Personal rating
  - [ ] Last watched
- [x] Include/exclude filters
- [x] Combined filters
- [x] Active filter chips
- [x] Reset filters
- [x] Pagination
- [ ] Filter by server files
- [ ] Filter by device downloads
- [ ] Filter by saved works
- [ ] Filter by audio/subtitle availability
- [x] Remember Browse filters, year range, sorting, grouping and display on this device (per server/account)
- [x] Save up to eight named Browse presets and restore defaults
- [ ] Select works and save locally
- [ ] Offline browsing of saved works

## Work Page

- [x] Poster, banner and identity
- [x] Synopsis and classifications
- [x] Parts and episodes
- [x] Contributors
- [x] Scores
- [x] Detailed catalog data
- [x] Favorites
- [x] Mark watched/unwatched
- [ ] Resume playback
- [ ] Save work data and artwork locally
- [ ] Show saved-work status
- [ ] Refresh saved data
- [ ] Remove saved data separately from video
- [ ] Show available media versions
- [ ] Show audio/subtitle languages
- [ ] Show server/device/torrent availability
- [ ] Explain files-only works
- [ ] Choose playback source
- [ ] Download to server
- [ ] Download to device
- [ ] Personal rating and notes
- [ ] Related works navigation
- [x] Account-scoped reviews, ratings and discussion
- [ ] Complete offline work page

## Parts and Episodes on Work Page

- [x] Part selection
- [x] Episode list/grid
- [x] Release dates and status
- [x] Episode watched/unwatched
- [x] Play/download actions
- [ ] Episode resume progress
- [ ] Server file availability
- [ ] Device file availability
- [ ] Multiple video versions
- [ ] Audio/subtitle information
- [ ] Download selected episodes to server
- [ ] Download selected episodes to device
- [ ] Download a whole part
- [ ] Next episode
- [ ] Preserve browsing position after playback
- [ ] Offline episode lists

## Episodes Page

- [x] Browse episodes
- [x] Search and filters
- [x] Release ordering
- [ ] Watched/progress actions
- [ ] Media availability filters
- [ ] Server/device download actions
- [ ] Multi-episode selection
- [ ] Saved episodes offline

## Releases and Calendar Page

- [x] Season view
- [x] Episode calendar
- [x] Timeline
- [x] Upcoming releases
- [x] Year/month/season selection
- [x] Works/parts/episodes filters
- [ ] Unified release eligibility and schedule refresh — [Airing plan](airing-plan.md)
- [ ] Personal follow list
- [ ] Release reminders
- [ ] Available-on-server badges
- [ ] Download actions
- [ ] Saved release information offline

## Planets Page

- [x] Planet directory
- [x] Planet artwork
- [x] Open planet works
- [ ] Planet descriptions and related information
- [ ] Save planet selections locally
- [ ] Offline saved planet view

## People Page

- [x] People directory
- [x] Search and filters
- [x] Portrait/card layouts
- [x] Open person details
- [ ] Saved people offline
- [ ] Favorites/follows

## Person Page

- [x] Linked works
- [ ] Full biography and aliases
- [ ] Artwork gallery
- [ ] Roles and contribution history
- [ ] Awards
- [ ] External references
- [ ] Save related data offline

## Studios Page

- [x] Studio directory
- [x] Search and filters
- [x] Open studio details
- [ ] Saved studios offline
- [ ] Favorites/follows

## Studio Page

- [x] Linked works
- [ ] Full identity and description
- [ ] Logos and artwork
- [ ] Organization relationships
- [ ] Credits and awards
- [ ] External references
- [ ] Save related data offline

## Favorites and Collections Page

- [ ] Favorites list
- [ ] Create/edit collections
- [ ] Add/remove works
- [ ] Reorder collection works
- [ ] Collection poster/banner
- [ ] Search and filter collections
- [ ] Shared family collections
- [ ] Save collections locally

## Tracking and History Page

- [ ] Continue watching
- [ ] Watched works/parts/episodes
- [ ] Progress by work
- [ ] Viewing history
- [ ] Mark watched/unwatched
- [ ] Clear/reset selected progress
- [ ] Personal ratings and notes
- [ ] Offline progress/watched queue
- [ ] Synchronization status
- [ ] Resolve tracking conflicts

## Saved Works Page

- [x] Browse saved works without the server
- [ ] Poster/banner/table views
- [x] Search saved works
- [ ] Filter/group saved works
- [x] Full saved work data
- [x] Save referenced artwork before publishing a ready snapshot
- [ ] Detailed cache health/repair tools
- [ ] Available device videos
- [ ] Saved work size
- [x] Refresh metadata when connected
- [x] Show last refresh
- [x] Play permitted torrents with internet
- [x] Play local video without internet
- [ ] Explain unavailable sources
- [x] Remove metadata/artwork separately from video
- [ ] Save/unsave multiple works

## Player Page

- [x] Play local device files
- [x] Client-side torrent source flow
- [x] Pause/resume
- [x] Seek
- [x] Volume/mute
- [x] Playback speed
- [x] Fullscreen
- [x] Audio track selection
- [x] Subtitle track selection
- [x] Manual subtitle file
- [x] Subtitle timing/style controls
- [ ] Play authorized server files
- [x] Resume from stored progress
- [x] Save progress automatically
- [ ] Update watched state on completion
- [x] Queue offline tracking changes
- [ ] Choose another media version
- [ ] Next/previous episode
- [ ] Autoplay next episode
- [ ] Retry/recover interrupted playback
- [ ] Subtitle search/download
- [ ] Download current source to server
- [ ] Download current source to device
- [ ] Review Arabic subtitle rendering

## Torrent Source Picker

- [x] Search client torrent sources
- [x] Explicit source selection
- [x] Pack/file selection
- [x] Separate playback and device-download intent
- [ ] Clear audio/subtitle confidence labels
- [ ] Filter by quality/size/language
- [ ] Prefer selected release groups
- [ ] Remember source preferences
- [ ] Re-resolve saved source identities without the server
- [ ] Explain peers/metadata/network failures
- [ ] Hide torrent actions for files-only works
- [ ] Send selected source to an explicit server download job

## Subtitle Search Dialog

- [ ] Search OpenSubtitles
- [ ] Arabic language preference
- [ ] Other language selection
- [ ] Release/version matching
- [ ] Forced/hearing-impaired labels
- [ ] Preview/select a result
- [ ] Download and attach subtitle
- [ ] Save subtitle with device video
- [ ] Save subtitle with server video
- [ ] Remember subtitle choice and offset
- [ ] Manual import fallback
- [ ] Show provider quota/authentication errors
- [ ] Additional providers when needed

## Downloads Page — This Device

- [x] Device download queue
- [x] Progress/speed/peers
- [x] Pause/resume/retry
- [x] Saved-file status
- [x] Redesigned transfer queue and device-video library grouped by work
- [ ] Download completed server files
- [x] Active/completed/attention filters with counts
- [x] Search downloads and saved videos by work/episode/file name
- [ ] Multi-episode downloads
- [ ] Destination folder selection
- [x] Actual save folder, registered video size and available filesystem space
- [x] Confirm cancellation/removal of individual queue entries while retaining saved videos
- [x] Separate removal of a saved-video record from confirmed physical file deletion
- [ ] Batch cancellation/removal
- [ ] Keep metadata/artwork/subtitles with video
- [x] Play completed downloads offline
- [x] Open available saved videos directly from Downloads without a catalog request
- [x] Show available saved videos in their folder
- [x] Missing/size/link problem states and retry/reselect-source recovery actions
- [ ] Relink moved files
- [x] Guarded temporary torrent-cache cleanup from the storage section
- [ ] Separate device removal from server deletion

## Downloads Page — Home Server

- [ ] Explicit download-to-server action
- [ ] Server queue and history
- [ ] Progress/speed/status
- [ ] Continue jobs after closing the client
- [ ] Pause/resume/cancel/retry
- [ ] Selected parts/episodes
- [ ] Destination and storage availability
- [ ] Verify completed files
- [ ] Attach files to catalog episodes
- [ ] Show ready-to-play state
- [ ] Explain and recover failed imports
- [ ] Open the resulting library file

## Profile Page

- [x] View/edit own profile
- [x] Avatar
- [x] Change password
- [ ] Audio/subtitle preferences
- [ ] Playback preferences
- [ ] Download destination preferences
- [ ] Saved-work/cache preferences
- [ ] Device/session list
- [ ] Sign out other sessions
- [ ] Improve profile layout

## Client Settings Page

- [ ] Server connections
- [ ] Selected server/account
- [ ] Language and appearance
- [ ] Default browse layout
- [ ] Audio/subtitle defaults
- [ ] Playback/autoplay settings
- [ ] Device download folders
- [ ] Cache usage and cleanup
- [ ] Offline synchronization status
- [ ] Client version and update checks
- [ ] Safe diagnostic export

## Admin Overview Page

- [ ] Catalog counts
- [ ] Missing metadata/artwork
- [ ] Validation issues
- [ ] Recent editorial changes
- [ ] Unmatched library files
- [ ] Server queue summary
- [ ] Storage/backup/update status
- [ ] Useful shortcuts

## Admin Works Page

- [x] Work list
- [x] Search and filters
- [x] Table/poster views
- [x] Pagination
- [x] Select works across search, filters and pages
- [x] Select all matching works without the former 30-work cap
- [x] Compact selection bar, searchable review and full-selection editor handoff
- [x] Open full work editor
- [x] Open bulk/JSON editor
- [x] New-work entry
- [ ] Missing-data/artwork filters
- [ ] Media availability/source-policy filters
- [ ] Duplicate work review
- [ ] Protected deletion/restoration
- [ ] Export selected works

## Admin Work Editor Page

- [x] Header with title/artwork/status/score
- [x] Tabs
  - [x] Identity
  - [x] Structure
  - [x] Indexing and credits
  - [x] Editorial and classifications
  - [x] Images and references
  - [x] Awards
- [x] Alternative names and trivia
- [x] Parts/episodes and scores
- [x] Privacy and publication status
- [x] Registered image selection/upload/search controls
- [x] Installment banner controls in the work editor
- [x] Draft JSON dialog
- [x] Change-review/save flow
- [x] Unsaved navigation protection
- [x] Whole-work files-only setting
- [ ] Linked library files and media versions
- [ ] Provider import preview
- [ ] Missing/invalid field guidance
- [ ] Protected part/work deletion
- [ ] Revision history/restoration
- [ ] Complete save/upload/conflict acceptance

## Admin Bulk Editor Page

- [x] Selected-work scope
- [x] Field selection
- [x] Part/episode field scopes
- [x] Structured record editing
- [x] Before/after review
- [ ] Apply one value to selected works
- [ ] Mixed-value indicators
- [ ] Bulk source-policy changes
- [ ] Bulk artwork/reference changes
- [ ] Clear skipped/failed-record feedback
- [ ] Complete atomic-save acceptance

## Admin Works Selection

- [x] Floating bottom selection actions
- [x] Selected count and current-page select/clear
- [x] Open JSON or bulk editing from selection
- [x] Reserve space around pagination while selection actions are visible

## Admin JSON Editor Page

- [x] CodeMirror editor
- [x] Syntax validation
- [x] Completion/folding/search
- [x] Structured tree/cards
- [x] Format JSON
- [x] Import/export/copy
- [x] Field/structure scopes
- [x] Optional expandable vocabulary/reference guidance
- [x] Selected-work identity chips
- [x] Sticky change-review action
- [x] Readable schema-load errors
- [x] Guard unsaved changes when selected work IDs change
- [x] Change review
- [x] Typed entity adapters with People/Studios selection
- [x] English work/role names, reference completion and readable entity previews
- [x] Searchable reference cards, value/group/full-reference copy
- [x] Account-bound signed review and atomic entity save
- [ ] Planet/Award JSON adapters
- [ ] Clear field-level contract errors
- [ ] Import mapping preview
- [ ] Compare draft with latest server version
- [ ] Complete save/conflict acceptance

## Admin Parts Page

- [ ] Browse all parts
- [ ] Filter by work/type/release status
- [ ] Edit part metadata
- [ ] Reorder parts
- [ ] Artwork and provider IDs
- [ ] Classification overrides
- [ ] Scores
- [ ] Linked episodes/files
- [ ] Protected deletion

## Admin Episodes Page

- [ ] Browse/search episodes
- [ ] Filter by work/part/date/availability
- [ ] Edit numbering/order/title/date
- [ ] Add episodes
- [ ] Bulk episode edits
- [ ] Import season/episode metadata
- [ ] Link supplied/downloaded files
- [ ] Inspect tracks and subtitles
- [ ] Protected deletion

## Admin People Page

- [x] Paginated grid/table, search and image/linked-work/exactly-one-work filters
- [x] Cross-search/page/route selection, select/deselect all matching records and compact review/JSON actions
- [x] Single editing Drawer without tabs
- [x] Create/edit name, sort name, description and aliases/languages
- [x] Portrait upload/selection with reviewed primary-image changes
- [x] Direct work/role additions, changes and removal with work-editor links
- [x] Create roles, set contribution order and primary state
- [x] Most-works default sort and up/down contribution-card ordering
- [x] Selected-person JSON editing with English work and role names
- [x] Before/after review and stale-record protection
- [x] Individual/batch deletion with dependency review, typed count and credit-removal consent
- [x] Retain works/image files and block protected references during deletion
- [x] Audit/revision snapshots and unsaved-navigation protection
- [ ] Desktop UI/keyboard and isolated mutation acceptance
- [ ] External references (requires entity-owned model decision)
- [ ] Duplicate/merge review

## Admin Studios Page

- [ ] Browse provider works from a studio, open reviewed references and prefill a work draft — [Discovery plan](provider-plan.md#browse-all-works-from-a-studio)

- [x] Paginated grid/table, search, filters and most-works default sort
- [x] Create/edit identity and aliases in a single Drawer
- [x] Logo upload/selection and square artwork cards
- [x] Cross-search/page/route selection, select/deselect all matching records and compact review/JSON actions
- [ ] Parent/related organizations
- [x] Direct credits, linked works and organization-role creation
- [x] Contribution order, up/down controls and primary state
- [x] JSON editing with English work/role references and change review
- [ ] External references
- [ ] Duplicate/merge review
- [x] Confirmed individual/batch deletion with protected references and retained files
- [x] Audit snapshots, stale-record and unsaved-navigation protection
- [ ] Desktop UI/keyboard and isolated mutation acceptance

## Admin Planets Page

- [x] Definition list and create/edit Drawer with change review
- [x] Arabic/English names, slug and description
- [x] Emoji icon and primary/secondary colors (existing planet model)
- [x] Source/destination movement view with poster cards and planet counts
- [x] Assign works with no planet and move existing memberships between planets
- [x] Source search, server pagination and cross-page selection (50 works per batch)
- [x] Review current/result memberships before confirming a batch
- [x] Remove source membership while preserving other planets, works and artwork
- [x] Transactional moves, stale-record protection and audit/revision snapshots
- [ ] Native UI and isolated mutation acceptance
- [ ] Membership ordering
- [x] Planet display order and active/inactive presentation settings
- [x] Protected empty-planet deletion with typed slug confirmation
- [x] Definition revision/audit snapshots and unsaved-draft protection

## Admin Relationships Page

- [ ] Work relationships
- [ ] Organization relationships
- [ ] Relationship types/notes
- [ ] Search linked records
- [ ] Detect duplicate/broken links
- [ ] Review add/remove changes

## Admin Scores and Analysis Page

- [ ] Browse scores across parts
- [ ] Edit six score criteria
- [ ] Compare work/part scores
- [ ] Missing-score filters
- [ ] Editorial analysis and warnings
- [ ] Classification consistency guidance
- [ ] Bulk review/export

## Admin Awards Page

- [ ] Award organizations
- [ ] Categories
- [ ] Ceremonies/years
- [ ] Work/part recognitions
- [ ] Winner/nominee and featured state
- [ ] Evidence/source links
- [ ] Search/filter and protected deletion

## Admin Vocabularies Page

- [ ] Genres
- [ ] Tags
- [ ] Tones
- [ ] Countries
- [ ] Roles
- [ ] Classification labels
- [ ] Arabic/English translations
- [ ] Slugs/order/presentation
- [ ] Usage counts and linked works
- [ ] Duplicate/merge review
- [ ] Protected deletion

## Admin Credits Page

- [ ] Browse work contributions
- [ ] Link person/studio and role
- [ ] Primary credit and ordering
- [ ] Missing/invalid credit filters
- [ ] Bulk contribution edits
- [ ] Inspect affected works

## Admin Evidence Page

- [ ] Browse editorial sources/notes
- [ ] Link evidence to record/field
- [ ] Source URL and explanation
- [ ] Verification/review status
- [ ] Search/filter evidence
- [ ] Inspect related revisions

## Admin Navigation

- [x] Enable working Works, Image Library and JSON destinations
- [x] Disable unfinished destinations in the sidebar and More page
- [x] Keep create/edit/bulk work flows inside Works
- [x] Admin landing links to available tools
- [ ] Complete remaining admin pages before enabling their links

## Admin Image Library Page

- [x] Image grid/table
- [x] Search/filter/sort/paginate images
- [x] Upload images (content hash deduplication)
- [x] Show dimensions/size/format/date and registered file identity
- [x] Owner/role assignments and primary image selection
- [x] Replace primary image and unlink assignments
- [x] Unlinked-image filter
- [x] File problem filters: missing, unreadable, size mismatch, previous deletion error
- [x] Protected deletion of unused records (files retained for recovery)
- [x] Compact responsive details Drawer with assignment inspection and hover/focus prefetch
- [x] Bottom-left success toasts for image upload and filename cleanup
- [x] Batch filename review and canonical file naming from linked owners/roles
- [x] SHA verification, collision protection and old-path compatibility links
- [ ] Native acceptance of shared overlay motion changes
- [ ] Desktop UI/keyboard and isolated mutation acceptance
- [ ] Duplicate review/merge beyond upload deduplication
- [ ] Focal point/crop previews
- [ ] Thumbnail/variant previews
- [ ] Image decode/hash corruption reports
- [ ] Permanent file cleanup/restoration workflow
- [ ] Storage usage

## Admin Metadata and Artwork Import Dialog

- [ ] TMDB search
- [ ] Fanart search
- [ ] Other supported provider search
- [ ] External identity matching
- [ ] Select metadata/artwork fields
- [ ] Preview changes
- [ ] Preserve curated Arabic/editorial fields
- [ ] Import parts/episodes
- [ ] Show provider failures and quotas

## Admin Validation and Maintenance Page

- [ ] Missing titles/descriptions/artwork
- [ ] Invalid dates/numbering/order
- [ ] Broken references
- [ ] Duplicate records/assets
- [ ] Classification/score inconsistencies
- [ ] Missing/unmatched media files
- [ ] Filter issues by severity/type
- [ ] Open affected records
- [ ] Preview repair actions
- [ ] Review repair results

## Admin Revisions and Recovery Page

- [ ] Revision list
- [ ] Filter by record/actor/date
- [ ] Before/after comparison
- [ ] Full work-document revisions
- [ ] Restore preview
- [ ] Restore selected revision
- [ ] Deleted-record recovery
- [ ] Explain conflicts and affected links

## Admin Relationship Graph Page — Future

- [ ] Work/part relationships
- [ ] People/studio connections
- [ ] Planet membership
- [ ] Search/focus a record
- [ ] Filter relationship types
- [ ] Open related editors

## Admin Tables Page

- [ ] Browse all database tables
- [ ] Column/type/reference information
- [ ] Search/filter/sort/page rows
- [ ] Inspect related records
- [ ] Export selected data
- [ ] Permission-aware editing
- [ ] Before/after review
- [ ] Protected deletion
- [ ] Clear errors without exposing secrets

## Admin File Library Page

- [ ] Configured library roots
- [ ] Scan existing files
- [ ] Import preview
- [ ] Work/part/episode matching
- [ ] Manual matching corrections
- [ ] Arabic-dubbed collection import
- [ ] Unmatched/duplicate/missing files
- [ ] File versions and quality
- [ ] Audio/subtitle tracks
- [ ] Link/unlink catalog records
- [ ] Rename/move/copy preview
- [ ] Playback preview
- [ ] Protected removal
- [ ] Rescan and storage usage

## Admin Media File Page

- [ ] Linked work/part/episode
- [ ] File/version details
- [ ] Audio track information
- [ ] Subtitle track information
- [ ] Default audio/subtitle selection
- [ ] Add/replace external subtitles
- [ ] Subtitle search/download
- [ ] Timing offset
- [ ] Preserve original media
- [ ] Preview remux/track removal when requested
- [ ] Verify missing/corrupt file

## Admin Users Page

- [ ] User list
- [ ] Create/edit account
- [ ] Admin/user role
- [ ] Avatar/profile information
- [ ] Activate/disable account
- [ ] Reset password
- [ ] Session/device access
- [ ] Relevant audit history
- [ ] Protected account deletion

## Admin Profiles Page — Future

- [ ] Multiple viewing profiles
- [ ] Profile selection
- [ ] Profile artwork/preferences
- [ ] Separate tracking
- [ ] Profile access rules

## Admin Permissions Page

- [ ] View admin/user permissions
- [ ] Server download/import/delete permissions
- [ ] Device/offline access permissions
- [ ] Explain denied operations
- [ ] Enforced family content restrictions — [Family access](account-access-plan.md)
- [ ] Review permission changes

## Admin Devices and Sessions Page

- [ ] Connected/known devices
- [ ] Device name and last activity
- [ ] Active sessions
- [ ] Sign out/revoke session
- [ ] Device download status
- [ ] Offline sync status

## Admin Jobs Page

- [ ] Active/queued/completed/failed jobs
- [ ] Progress and safe status details
- [ ] Download/import/scan/artwork/subtitle jobs
- [ ] Pause/cancel/retry
- [ ] Job history
- [ ] Open affected media/records

## Admin Logs Page

- [ ] Server logs
- [ ] Editorial audit history
- [ ] Filter by time/type/severity
- [ ] Job-related errors
- [ ] Safe diagnostic export
- [ ] Copy useful error details

## Admin Backups Page

- [ ] Database backup
- [ ] Artwork/configuration backup
- [ ] Backup destination and retention
- [ ] Last successful backup
- [ ] Backup verification
- [ ] Restore preview
- [ ] Restore status and errors
- [ ] Independent backup reminder

## Admin Updates Page

- [ ] Current server version
- [ ] Check stable releases
- [ ] Release notes
- [ ] Client/server compatibility
- [ ] Pre-update backup/readiness status
- [ ] Confirm server update
- [ ] Migration/maintenance progress
- [ ] Update result and recovery guidance
- [ ] Scheduled updates — future

## Admin Integrations Page

- [ ] Provider connection settings
- [ ] Test credentials/connections
- [ ] Subtitle provider settings
- [ ] Shared discovery providers and catalog add-ons — [Provider plan](provider-plan.md)
- [ ] Library/item matching status
- [ ] Rescan/reconnect actions
- [ ] Explain unavailable services
- [ ] Protect stored secrets

## Admin Statistics Page — Future

- [ ] Catalog counts/coverage
- [ ] Viewing activity
- [ ] Ratings/classifications
- [ ] Media/storage statistics
- [ ] Download/job statistics
- [ ] Useful filters and exports

## Admin Server Settings Page

- [ ] Server name
- [ ] Library/artwork/storage roots
- [ ] Storage availability and limits
- [ ] Language/default playback preferences
- [ ] Provider settings
- [ ] Job/download defaults
- [ ] Backup/update settings
- [ ] Health/version/capabilities
- [ ] Safe configuration export

## Client About and Updates Page

- [ ] Client version
- [ ] Connected server version
- [ ] Show Flatpak update-manager guidance
- [ ] Release notes
- [ ] Download/verify update
- [ ] Confirm restart/update
- [ ] Preserve settings/saved works/downloads
- [ ] Installation/runtime help

## Server Setup and Delivery

- [ ] Fedora Silverblue installation guide
- [ ] Podman service setup
- [ ] Persistent database/artwork/library storage
- [ ] Home-network connection setup
- [ ] Initial admin/user setup
- [ ] Backup and restore procedure
- [ ] Explicit server update procedure
- [ ] Startup/restart recovery
- [x] No website needed by the delivered server/client

## Future Clients

- [ ] Android phone client — [0.2.5 plan](android.md)
- [ ] Android TV, pending physical-device acceptance — [Android plan](android.md)

- [ ] Windows
- [ ] macOS

## Consolidated Acceptance

- [ ] Review source-marked completed features in the running client
- [ ] Review remaining catalog/admin workflows
- [ ] Review admin/user access
- [ ] Review artwork/database preservation
- [ ] Review client torrent playback
- [ ] Review files-only works
- [ ] Review server/device downloads
- [ ] Review saved browsing without the server
- [ ] Review local playback without internet
- [ ] Review progress/watched synchronization
- [ ] Review subtitles/audio selection
- [ ] Review Fedora installation/update/restore
- [ ] Review fresh Flatpak installation/update
- [x] Retire the former catalog web dashboard (historical). The current static site remains until the separately planned [admin dashboard](catalog-admin-plan.md#admin-website-cutover).
