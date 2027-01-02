# Post-0.5.0 desktop follow-up

Develop and test on Shadow. The published baseline is [0.5.0](../releases/0.5.0.md).
Verify the family installation separately before proposing a rollout. Track tasks and review results
in [Beads](../development/tracker.md).

## Changes in this pass

- **Adaptive viewing:** work and episode backgrounds use the full content viewport. The episode
  stage scales with available width and height; text and controls stay grouped. The desktop
  automatic scale follows the compositor; the manual scale remains an app-level override.
- **Wayland:** recognize Niri from either its compositor socket or the desktop name for the
  XWayland resize workaround. The pinned Compose/Skiko window cannot lock its drawing surface
  with native Wayland on Shadow. Keep XWayland until a supported native window path passes review.
- **Saved accounts:** a centered Arabic chooser, account switching and removal from the device.
  With one saved account, renew it on entry; with several, let the viewer choose. Keep passwords
  out of storage and retain session credentials in Secret Service. Existing single-account
  credentials are read in place. Avatars use local initials or a generic icon.
- **Linked video:** enable dav1d in the
  Flatpak's bundled FFmpeg and report a missing first frame when playback advances without video.
  Avoid recording audio-only progress for a video that never appeared.
- **Artwork Studio:** use the proper movie identifier when available. Resolve equivalent TMDB
  episode groups for the requested season; still reject genuinely different mappings.
- **Catalog management:** searchable Works list and poster grid with the library presets, visibility,
  editorial state, and catalog-wide missing-data, artwork, and media filters. Accounts, providers,
  devices, and server health are in Settings; download jobs are in Downloads.
- **Configure Work:** the catalog, Work page, and Episode page share a reviewed draft for metadata,
  artwork, and the work's playback-source policy. Poster, banner, and logo have separate actions
  on one screen; episode stills are in Episodes. Video lists the server registrations for the work,
  release, or episode. Verification and reassignment queue existing server jobs in Downloads.
- **Editorial and releases:** edit dubbing, dates, family ratings, credits, relations, and clips in
  the work editor. Releases and episodes can be appended through server review. The advanced
  document uses the same revision-checked review for supported fields without a dedicated form.
- **Add Work:** start a private editorial draft manually or from a TMDB, IMDb, AniList, or
  MyAnimeList identifier. Review the proposed record after the server checks for duplicates.
- **Video import:** choose a desktop file or an incoming server file, or preview a YouTube video
  or playlist and review its episode mappings. Use Downloads for the job result. Replacement
  requires an available second file on the same episode or release.
- **Awards and shelves:** compact award-program and category cards, a ceremony-year picker, and
  primary-button grab scrolling on desktop horizontal shelves.

## Review checklist

- [ ] **Candidate and server compatibility:** build the side-by-side Flatpak. Exercise the new
      catalog filters and provider imports with the supported server versions. The published 0.5.0
      server does not accept the new editor filters. Verify capability handling or the coordinated
      upgrade and rollback sequence before promoting the build.
- [ ] **Design:** Home and work art reach the window edges. Review crop, contrast and logo/actions
      on the TV at 200%, a wide desktop, and the narrowest supported app window.
- [ ] **Episode page:** preview, adjacent episode, action grouping and filmstrip remain readable.
      Try Arabic arrow navigation, Tab, Enter, Escape and focus return.
- [ ] **Accounts:** zero saved accounts opens sign-in; one resumes; two show the chooser. Review
      add/switch/remove, expiry and offline reconnect, and confirm the member cannot open admin pages.
- [ ] **Wayland:** resize, maximize and fullscreen on Niri and GNOME; move a window between
      monitors with different scales. Test menu focus and the artwork file chooser.
- [ ] **Playback:** replay the reported AV1/Opus fixture using the updated Flatpak. Confirm
      picture, audio, seek/resume and first-frame timing; compare a known H.264 file and a permitted
      torrent. Confirm failure recovery returns to the current episode.
- [ ] **Artwork:** try single-episode and batch lookups, a known movie, no results
      and a genuinely ambiguous mapping. Check the saved slots after returning to the work.
- [ ] **Catalog UX:** combine a library type, visibility and a missing-data filter. Open Configure Work
      from a result and from an episode. Verify the draft, before/after review, and focus/scroll on return
      at wide and compact widths. Combine **Announced, not started** with a missing-artwork filter and
      check the release label in both list and poster views. In Add Work, review an undated announced
      release and discard the draft on the persistent catalog.
- [ ] **Work editing:** check poster, banner, and logo together; open release details without moving
      the episode grid. Review a playback-policy draft and discard it on the persistent catalog. Use a
      disposable fixture to run a file check or reassignment through Downloads.
- [ ] **Awards and shelves:** open an archive, change year, and open a winning or nominated entry.
      Grab-drag the Home shelf with a mouse, then verify clicks, wheel and keyboard navigation.

## Follow-up after desktop acceptance

1. **Catalog and artwork:** add provider suggestions for complete season structures and additional
   Arabic metadata, explicit TMDB group selection for real conflicts, and resumable batch review.
   Keep writes scoped to reviewed records through the existing Rust editor.
2. **Media and downloads:** link job results directly back to the affected file or episode, and add
   source/peer/decoder timing to playback diagnostics.
3. **Playback and Wayland:** qualify native Wayland before making it the default; assess integrated
   GPU rendering while retaining the bounded software path. Verify keyboard/remote navigation,
   track selection and subtitles on actual TV hardware.
4. **Account chooser:** cache selected profile artwork locally for the selector if the account
   owner wants it stored on the device. Review a manual profile-picker preference for shared TVs.
5. **Operations and access:** surface audit history, account lifecycle, and backup/recovery status
   with the existing server authorization. Leave deployment and destructive maintenance behind
   explicit review. Keep Fedora recovery independently restorable and test a private off-disk copy.

Include the existing Browse batches/grouping, Calendar, Search, Watch, My Library, Downloads,
queue badge, and Play Next/Back to Series in the installed wide/narrow regression pass.
