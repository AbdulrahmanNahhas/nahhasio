package io.nahhasio.client

import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.FacetCatalog
import io.nahhasio.client.api.model.HomeFeed
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.PublicProfile
import io.nahhasio.client.api.model.TorrentSources
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.User

internal data class WorkRoute(
    val id: String, val detail: WorkDetail? = null, val episode: Episode? = null,
    val installmentId: String? = null, val showReleases: Boolean = false, val releasesFromOverview: Boolean = false,
    val viewing: io.nahhasio.client.api.model.WorkViewerState? = null,
    val pendingEpisodeId: String? = null,
    val backFromEpisodeTo: ViewerDestination? = null,
    val inlineEpisode: Boolean = false,
)

internal data class TorrentPicker(
    val target: LinkedTarget,
    val choices: TorrentSources? = null,
    val selectedId: String? = null,
    val visible: Boolean = true,
    val downloading: Boolean = false,
)

internal data class ViewerState(
    val catalogEditVersion: Int = 0,
    val library: SavedLibrary? = null,
    val choosingLibrary: Boolean = false,
    val offlineOnly: Boolean = false,
    val deviceSaved: List<SavedWorkEntry>? = null,
    val savedDetail: SavedWork? = null,
    val deviceDownloads: List<DeviceDownload>? = null,
    val transfer: DeviceDownloadStatus? = null,
    val partialDownloads: List<PartialDeviceDownload> = emptyList(),
    val seasonDownload: SeasonDownloadPlan? = null,
    val activeDeviceDownload: DeviceDownload? = null,
    val offlineNotice: String? = null,
    val serverInfo: io.nahhasio.client.api.model.ServerInfo? = null,
    val viewerName: String? = null,
    val rememberedAccounts: List<RememberedAccount>? = null,
    val autoSignIn: Boolean = false,
    val viewerIsAdmin: Boolean = false,
    val viewerAccountId: String? = null,
    val browse: BrowseState = BrowseState(),
    val search: SearchState = SearchState(),
    val personalSelections: Map<ViewerDestination, PersonalSection> = emptyMap(),
    val personalResults: Map<PersonalSection, DiscoveryResults<ProfileEntry>> = emptyMap(),
    val awards: AwardsDirectoryState = AwardsDirectoryState(),
    val awardArchive: AwardArchiveState? = null,
    val ownProfile: User? = null,
    val publicProfile: PublicProfile? = null,
    val profileActivity: ViewingActivity? = null,
    val serverMediaJobs: List<MediaJob>? = null,
    val serverFileActionReceipt: ServerFileActionReceipt? = null,
    val serverDownloadPreview: ServerDownloadPreview? = null,
    val accountNotice: String? = null,
    val route: ViewerRoute = ViewerRoute.Page(ViewerDestination.Browse),
    val history: List<ViewerLocation> = emptyList(),
    val clips: ClipsState = ClipsState(),
    val discussion: DiscussionState? = null,
    val clipWork: io.nahhasio.client.api.model.WorkDetail? = null,
    val home: HomeFeed? = null,
    val homeReleases: List<CatalogEntry> = emptyList(),
    val episodes: EpisodeDirectoryState = EpisodeDirectoryState(),
    val calendar: CalendarState = CalendarState(),
    val planets: List<CatalogPlanet>? = null,
    val planetQuery: String = "",
    val directoryOptions: Map<EntityDirectory, DirectoryOptions> = emptyMap(),
    val entityFacets: Map<Boolean, FacetCatalog> = emptyMap(),
    val entityWorks: EntityWorksState? = null,
    val work: WorkRoute? = null,
    val playback: ServerPlayback? = null,
    val playbackProvider: String? = null,
    val playbackStart: Double = 0.0,
    val progressNotice: ViewerError? = null,
    val torrent: TorrentPicker? = null,
    val preparingTorrent: Boolean = false,
    val reading: Boolean = false,
    val mutating: Boolean = false,
    val error: ViewerError? = null,
    val workInfo: WorkInfoSheet? = null,
) {
    fun downloadFor(workId: String, installmentId: String, episodeId: String?) =
        deviceDownloads.orEmpty().filter {
            it.workId == workId && it.installmentId == installmentId && it.episodeId == episodeId
        }.maxByOrNull { it.authorizedUntil }

    val busy get() = reading || mutating
    val destination get() = route.destination
    val personalSection get() = personalSelections[destination] ?: PersonalSection.entries.firstOrNull { it.group == destination }
    val canGoBack get() = workInfo != null || work != null || savedDetail != null || playback != null || history.isNotEmpty()
    val location get() = ViewerLocation(route, work)
    fun rememberLocation() = (history + location).takeLast(16)
    fun directory(directory: EntityDirectory) = directoryOptions[directory] ?: directory.options()
    fun entities(directory: EntityDirectory, includeHidden: Boolean) =
        entityFacets[includeHidden]?.groups?.firstOrNull { it.key == directory.facet }?.options.orEmpty()
}
