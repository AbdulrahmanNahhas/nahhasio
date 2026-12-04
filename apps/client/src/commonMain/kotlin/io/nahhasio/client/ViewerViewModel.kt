package io.nahhasio.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.FacetCatalog
import io.nahhasio.client.api.model.HomeFeed
import io.nahhasio.client.api.model.HomeViewingItem
import io.nahhasio.client.api.model.ReleaseEntry
import io.nahhasio.client.api.model.TorrentPlaybackLease
import io.nahhasio.client.api.model.TorrentSources
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val homeReleaseOptions = BrowseOptions(
    sort = BrowseSort.LatestAvailable, view = BrowseView.Installments, releasedOnly = true,
)
private val homePicksOptions = BrowseOptions(
    sort = BrowseSort.TopRated, watch = BrowseWatch.Unwatched, releasedOnly = true, publicOnly = true,
)

internal data class WorkRoute(
    val id: String, val detail: WorkDetail? = null, val episode: Episode? = null,
    val installmentId: String? = null, val showReleases: Boolean = false, val releasesFromOverview: Boolean = false,
    val viewing: io.nahhasio.client.api.model.WorkViewerState? = null,
    val pendingEpisodeId: String? = null,
    val backFromEpisodeTo: ViewerDestination? = null,
)

internal data class TorrentPicker(
    val target: LinkedTarget,
    val choices: TorrentSources? = null,
    val selectedId: String? = null,
    val visible: Boolean = true,
)

internal data class ViewerState(
    val library: SavedLibrary? = null,
    val viewerName: String? = null,
    val viewerIsAdmin: Boolean = false,
    val viewerAccountId: String? = null,
    val browse: BrowseState = BrowseState(),
    val route: ViewerRoute = ViewerRoute.Page(ViewerDestination.Browse),
    val history: List<ViewerLocation> = emptyList(),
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
    val busy: Boolean = false,
    val error: ViewerError? = null,
    val workInfo: WorkInfoSheet? = null,
) {
    val destination get() = route.destination
    val canGoBack get() = workInfo != null || work != null || history.isNotEmpty()
    val location get() = ViewerLocation(route, work)
    fun rememberLocation() = (history + location).takeLast(16)
    fun directory(directory: EntityDirectory) = directoryOptions[directory] ?: directory.options()
    fun entities(directory: EntityDirectory, includeHidden: Boolean) =
        entityFacets[includeHidden]?.groups?.firstOrNull { it.key == directory.facet }?.options.orEmpty()
}

internal class ViewerViewModel(
    private val openClient: suspend (String, HomeCertificate?) -> HttpClient,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ViewerState())
    val state = mutableState.asStateFlow()
    private var api: ViewerApi? = null
    private var request: Job? = null
    private val planetCoverRequests = Semaphore(3)
    private val planetCovers = mutableMapOf<String, String?>()
    private var playbackLifetime: Job? = null
    private var playbackUnit: String? = null
    private var progressWriter: PlaybackProgressWriter? = null
    private val positions = mutableMapOf<String, Double>()

    fun openLibrary(library: SavedLibrary) {
        cancelRequest()
        clearSession()
        mutableState.value = ViewerState(library = library)
    }

    fun changeLibrary() {
        if (state.value.viewerName != null) return
        cancelRequest()
        clearSession()
        mutableState.value = ViewerState()
    }

    fun login(email: String, password: String) {
        val library = state.value.library ?: return
        if (state.value.busy || api != null) return
        val user = email.trim()
        if (user.isEmpty() || user.encodeToByteArray().size > 254 || password.isEmpty() ||
            password.encodeToByteArray().size > 512
        ) {
            mutableState.update { it.copy(error = ViewerError.InvalidInput) }
            return
        }
        runRequest {
            val transport = ViewerApi(library, openClient(library.origin, library.trust))
            val identity = try {
                transport.login(user, password)
            } catch (error: Exception) {
                transport.close()
                throw error
            }
            api = transport
            mutableState.update { it.copy(viewerName = identity.name, viewerAccountId = identity.accountId, viewerIsAdmin = identity.isAdmin) }
            val page = transport.browse("", 1)
            mutableState.update { it.copy(browse = BrowseState(page = page)) }
        }
    }

    fun navigate(destination: ViewerDestination) = navigate(ViewerRoute.Page(destination))

    fun navigate(route: ViewerRoute) {
        val transport = api ?: return
        val current = state.value
        if (current.work == null && current.route == route) return
        cancelRequest()
        endPlayback()
        mutableState.update {
            val directory = EntityDirectory.forPage(route.destination)
            val selected = if (route is ViewerRoute.Detail && (directory != null || route.kind == ViewerDetail.Planet)) {
                EntityWorksState(route.id, route.kind, directory?.let { current.directory(it).includeHidden } ?: false)
            } else it.entityWorks
            it.copy(route = route, history = current.rememberLocation(), work = null, torrent = null, workInfo = null,
                entityWorks = selected,
                playback = null, preparingTorrent = false, error = null)
        }
        loadDestination(transport)
    }

    private fun loadDestination(transport: ViewerApi) {
        val current = state.value
        when (current.destination) {
            ViewerDestination.Home -> if (current.home == null) runRequest {
                loadHome(transport)
            }
            ViewerDestination.Browse -> if (current.browse.page == null) browse(current.browse.query)
            ViewerDestination.Episodes -> if (current.episodes.results == null) loadEpisodes(transport)
            ViewerDestination.Calendar -> {
                if (current.calendar.feed == null || current.calendar.selection.view == CalendarView.Upcoming &&
                    current.calendar.undated == null) loadCalendar(transport)
            }
            ViewerDestination.Studios, ViewerDestination.People, ViewerDestination.Planets -> {
                val directory = EntityDirectory.forPage(current.destination)
                val route = current.route as? ViewerRoute.Detail
                if (route == null) {
                    if (directory == null) {
                        if (current.planets == null) runRequest { loadPlanets(transport) }
                    } else {
                        val hidden = current.directory(directory).includeHidden
                        if (hidden !in current.entityFacets) runRequest { loadEntityFacets(transport, hidden) }
                    }
                } else {
                    val works = current.entityWorks?.takeIf { it.id == route.id && it.kind == route.kind }
                        ?: EntityWorksState(route.id, route.kind, directory?.let { current.directory(it).includeHidden } ?: false)
                    if (works.results == null) loadEntityWorks(transport, works)
                }
            }
            else -> Unit
        }
    }

    fun retryDiscovery() {
        if (state.value.work == null) api?.let(::loadDestination)
    }

    fun openUpcomingCalendar() {
        navigate(ViewerDestination.Calendar)
        changeCalendar(state.value.calendar.selection.copy(view = CalendarView.Upcoming))
    }

    fun changeCalendar(selection: CalendarSelection) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Calendar || current.work != null) return
        val previous = current.calendar
        if (selection == previous.selection) return
        val sameQuery = selection.query() == previous.selection.query() && selection.view == previous.selection.view
        val sameFeed = sameQuery && (selection.view != CalendarView.Month || selection.day == previous.selection.day)
        cancelRequest()
        mutableState.update {
            it.copy(calendar = previous.copy(selection = selection, overview = previous.overview.takeIf { sameQuery },
                feed = previous.feed.takeIf { sameFeed }), error = null)
        }
        loadCalendar(transport)
    }

    fun refreshCalendar() {
        if (state.value.destination == ViewerDestination.Calendar && state.value.work == null) api?.let { loadCalendar(it) }
    }

    fun moreCalendar(undated: Boolean = false) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Calendar || current.work != null) return
        val results = if (undated) current.calendar.undated else current.calendar.feed
        val next = results?.nextPage ?: return
        loadCalendar(transport, next, undated)
    }

    private fun loadCalendar(transport: ViewerApi, page: Int = 1, undatedOnly: Boolean = false) = runRequest {
        var calendar = state.value.calendar
        if (calendar.asOf == null) {
            val bootstrap = transport.calendar(CalendarQuery(kind = CalendarKind.Installments), pageSize = 1)
            val today = requireNotNull(calendarDate(bootstrap.asOf))
            calendar = calendar.copy(asOf = today, years = bootstrap.years, selection = calendar.selection.withDate(today).copy(day = null))
            mutableState.update { it.copy(calendar = calendar) }
        }
        val selection = calendar.selection
        val query = selection.query()
        if (!undatedOnly && (calendar.feed == null || page > 1)) {
            if (selection.view == CalendarView.Month && calendar.overview == null) {
                calendar = calendar.copy(overview = transport.calendar(query, pageSize = calendarOverviewSize))
                mutableState.update { it.copy(calendar = calendar) }
            }
            val day = calendar.detailDay
            val result = if (selection.view == CalendarView.Month && day == null) null else
                transport.calendar(if (selection.view == CalendarView.Month) query.copy(day = day) else query, page)
            val feed = result?.let {
                DiscoveryResults.page(it.items, it.total, page, it.pageSize, ReleaseEntry::calendarKey, calendar.feed?.items.orEmpty())
            } ?: DiscoveryResults(emptyList(), 0, null)
            calendar = calendar.copy(feed = feed, years = result?.years ?: calendar.years)
            mutableState.update { it.copy(calendar = calendar) }
        }
        if (selection.view == CalendarView.Upcoming && (calendar.undated == null || undatedOnly)) {
            val undated = try {
                val result = transport.calendar(calendarUndatedQuery, if (undatedOnly) page else 1)
                val results = DiscoveryResults.page(result.items, result.total, result.page, result.pageSize,
                    ReleaseEntry::calendarKey, calendar.undated?.items.orEmpty())
                calendar.copy(undated = results, undatedError = null)
            } catch (error: ViewerException) {
                if (error.reason == ViewerError.Expired) throw error
                calendar.copy(undatedError = error.reason)
            }
            mutableState.update { it.copy(calendar = undated) }
        }
    }

    fun searchPlanets(query: String) {
        if (state.value.route == ViewerRoute.Page(ViewerDestination.Planets) && state.value.work == null) {
            mutableState.update { it.copy(planetQuery = query.take(200)) }
        }
    }

    private suspend fun loadPlanets(transport: ViewerApi): List<CatalogPlanet> {
        state.value.planets?.let { return it }
        return transport.planets().also { planets -> mutableState.update { it.copy(planets = planets) } }
    }

    suspend fun planetCover(planet: CatalogPlanet): String? {
        val transport = api ?: return null
        if (planet.count == 0) return null
        return planetCoverRequests.withPermit {
            if (api !== transport) return@withPermit null
            if (planet.slug in planetCovers) return@withPermit planetCovers[planet.slug]
            val entry = try {
                transport.browse("", 1, BrowseOptions(view = BrowseView.Installments, publicOnly = true,
                    releasedOnly = true, sort = BrowseSort.LatestAvailable,
                    filters = BrowseFilters(facets = listOf(BrowseFacet("planets", listOf(planet.slug))))),
                    pageSize = 1, includeInstallmentBanner = true).items.firstOrNull()
            } catch (_: ViewerException) {
                return@withPermit null // A decorative cover must not block opening the world.
            }
            val id = (entry?.installment?.banner ?: entry?.work?.banner ?: entry?.work?.poster)?.id
            if (api === transport) planetCovers[planet.slug] = id
            id
        }
    }

    fun updateDirectory(directory: EntityDirectory, options: DirectoryOptions) {
        val transport = api ?: return
        val current = state.value
        if (current.work != null || current.route != ViewerRoute.Page(directory.destination)) return
        val next = options.copy(query = options.query.take(200), includeHidden = options.includeHidden && current.viewerIsAdmin)
        val changedPrivacy = next.includeHidden != current.directory(directory).includeHidden
        if (changedPrivacy) cancelRequest()
        mutableState.update {
            it.copy(directoryOptions = it.directoryOptions + (directory to next),
                error = if (changedPrivacy) null else it.error)
        }
        if (next.includeHidden !in current.entityFacets && changedPrivacy) loadDestination(transport)
    }

    private suspend fun loadEntityFacets(transport: ViewerApi, includeHidden: Boolean) {
        if (includeHidden in state.value.entityFacets) return
        val result = transport.facets(BrowseOptions(publicOnly = !includeHidden), includeHidden = includeHidden)
        mutableState.update { it.copy(entityFacets = it.entityFacets + (includeHidden to result)) }
    }

    fun updateEntityWorks(sort: BrowseSort, includeHidden: Boolean) {
        val transport = api ?: return
        val current = currentEntityWorks() ?: return
        val hidden = includeHidden && state.value.viewerIsAdmin
        if (current.sort == sort && current.includeHidden == hidden) return
        cancelRequest()
        loadEntityWorks(transport, current.copy(sort = sort, includeHidden = hidden, results = null))
    }

    fun loadMoreEntityWorks() {
        val transport = api ?: return
        val current = currentEntityWorks() ?: return
        val page = current.results?.nextPage ?: return
        loadEntityWorks(transport, current, page)
    }

    private fun currentEntityWorks(): EntityWorksState? {
        val current = state.value
        val route = current.route as? ViewerRoute.Detail ?: return null
        return current.entityWorks?.takeIf { current.work == null && it.id == route.id && it.kind == route.kind }
    }

    private fun loadEntityWorks(transport: ViewerApi, works: EntityWorksState, page: Int = 1) {
        if (state.value.busy) return
        if (page == 1) mutableState.update { it.copy(entityWorks = works) }
        runRequest {
            val planet = if (works.kind == ViewerDetail.Planet) {
                loadPlanets(transport).firstOrNull { it.id == works.id } ?: throw ViewerException(ViewerError.PlanetNotFound)
            } else {
                loadEntityFacets(transport, works.includeHidden)
                null
            }
            val result = transport.browse("", page, works.browseOptions(planet), includeHidden = works.includeHidden)
            val results = DiscoveryResults.page(result.items, result.total, page, browsePageSize, { it.work.id },
                works.results?.items.orEmpty())
            mutableState.update { it.copy(entityWorks = works.copy(results = results)) }
        }
    }

    fun updateEpisodes(query: EpisodeQuery) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Episodes || current.work != null) return
        val next = query.copy(text = query.text.take(200),
            visibility = query.visibility.takeIf { current.viewerIsAdmin } ?: EpisodeVisibility.Public,
            watch = query.watch.takeIf { it in episodeWatchOptions } ?: BrowseWatch.All)
        if (next == current.episodes.query) return
        cancelRequest()
        mutableState.update { it.copy(episodes = EpisodeDirectoryState(next)) }
        loadEpisodes(transport, debounce = next.text != current.episodes.query.text)
    }

    fun loadMoreEpisodes() {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Episodes || current.work != null) return
        val page = current.episodes.results?.nextPage ?: return
        loadEpisodes(transport, page)
    }

    fun refreshEpisodes() {
        if (state.value.destination == ViewerDestination.Episodes && state.value.work == null) {
            api?.let { loadEpisodes(it) }
        }
    }

    fun setEpisodeDirectoryWatched(item: HomeViewingItem) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Episodes || current.work != null ||
            current.episodes.results?.items?.contains(item) != true) return
        runRequest {
            transport.setWatched(item.work.id, item.installmentId, !item.isPlayed, item.episodeId)
            val directory = current.episodes.copy(results = null)
            mutableState.update { it.copy(episodes = directory, home = null, browse = it.browse.copy(page = null)) }
            readEpisodes(transport, directory)
        }
    }

    private fun loadEpisodes(transport: ViewerApi, page: Int = 1, debounce: Boolean = false) {
        val directory = state.value.episodes
        runRequest {
            if (debounce) delay(250)
            readEpisodes(transport, directory, page)
        }
    }

    private suspend fun readEpisodes(transport: ViewerApi, directory: EpisodeDirectoryState, page: Int = 1) {
        val result = transport.episodes(directory.query, page)
        val results = DiscoveryResults.page(result.items, result.total, page, episodesPageSize, HomeViewingItem::unitId,
            directory.results?.items.orEmpty().takeIf { page > 1 }.orEmpty())
        mutableState.update { it.copy(episodes = directory.copy(results = results)) }
    }

    fun reloadHome() {
        val transport = api ?: return
        if (state.value.destination == ViewerDestination.Home && state.value.work == null) {
            runRequest { loadHome(transport) }
        }
    }

    private suspend fun loadHome(transport: ViewerApi) {
        val feed = transport.home()
        mutableState.update { it.copy(home = feed) }
        val releases = transport.browse("", 1, homeReleaseOptions).items.take(12)
        mutableState.update { it.copy(homeReleases = releases) }
    }

    fun browseHomeReleases() = openBrowsePreset(homeReleaseOptions)

    fun browseHomePicks() = openBrowsePreset(homePicksOptions)

    fun browseWorkFacet(facet: WorkFacet, value: String) {
        val current = state.value
        if (api == null || current.busy || current.work == null || value.isBlank()) return
        val options = BrowseOptions(filters = BrowseFilters(facets = listOf(BrowseFacet(facet.key, include = listOf(value)))))
        mutableState.update {
            it.copy(route = ViewerRoute.Page(ViewerDestination.Browse), history = current.rememberLocation(),
                work = null, workInfo = null, torrent = null, error = null, browse = BrowseState(options = options))
        }
        browse("", options = options)
    }

    private fun openBrowsePreset(options: BrowseOptions) {
        if (api == null || state.value.busy || state.value.work != null) return
        mutableState.update {
            val route = ViewerRoute.Page(ViewerDestination.Browse)
            it.copy(route = route, history = if (it.route == route) it.history else it.rememberLocation(),
                browse = BrowseState(options = options))
        }
        browse("")
    }

    fun setHomeWatched(item: HomeViewingItem) {
        val transport = api ?: return
        if (state.value.destination != ViewerDestination.Home || state.value.work != null) return
        if (!isServerId(item.work.id) || !isServerId(item.installmentId) ||
            (item.episodeId != null && !isServerId(item.episodeId))) return
        runRequest {
            transport.setWatched(item.work.id, item.installmentId, !item.isPlayed, item.episodeId)
            mutableState.update { it.copy(browse = it.browse.copy(page = null), episodes = it.episodes.copy(results = null)) }
            loadHome(transport)
        }
    }

    fun browse(query: String, page: Int = 1, options: BrowseOptions = state.value.browse.options) {
        val transport = api ?: return
        if (page < 1 || state.value.work != null) return
        val boundedQuery = query.trim().take(100)
        runRequest {
            val result = transport.browse(boundedQuery, page, options)
            mutableState.update { it.copy(browse = BrowseState(boundedQuery, result, options)) }
        }
    }

    suspend fun browseFacets(options: BrowseOptions) = api?.facets(options)

    fun openWork(id: String, installmentId: String? = null, showReleases: Boolean = false) =
        openCatalogTarget(id, installmentId, showReleases = showReleases)

    fun watchFeatured(id: String, canPlay: Boolean) =
        openCatalogTarget(id, null, playFeatured = canPlay)

    fun openViewingItem(item: HomeViewingItem, resume: Boolean) =
        openCatalogTarget(item.work.id, item.installmentId, item.episodeId,
            startAt = if (resume) item.positionSeconds.coerceAtLeast(0) else 0,
            backFromEpisodeTo = ViewerDestination.Episodes.takeIf { state.value.destination == it && state.value.work == null })

    fun openCalendarEntry(item: ReleaseEntry) {
        if (state.value.destination != ViewerDestination.Calendar || state.value.work != null) return
        openCatalogTarget(item.workId, item.installmentId, episodeId = item.id.takeIf { item.isEpisode },
            startAt = item.viewing?.takeUnless { it.isPlayed }?.positionSeconds?.coerceAtLeast(0) ?: 0,
            backFromEpisodeTo = ViewerDestination.Calendar, requireInstallment = true)
    }

    fun retryWork() {
        val work = state.value.work ?: return
        openCatalogTarget(work.id, work.installmentId, work.pendingEpisodeId, showReleases = work.showReleases,
            backFromEpisodeTo = work.backFromEpisodeTo, requireInstallment = work.backFromEpisodeTo == ViewerDestination.Calendar)
    }

    private fun openCatalogTarget(
        id: String, installmentId: String?, episodeId: String? = null,
        showReleases: Boolean = false, startAt: Int = 0, playFeatured: Boolean = false,
        backFromEpisodeTo: ViewerDestination? = null, requireInstallment: Boolean = false,
    ) {
        val transport = api ?: return
        if (!isServerId(id) || (installmentId != null && !isServerId(installmentId)) ||
            (episodeId != null && (installmentId == null || !isServerId(episodeId))) || state.value.busy
        ) return
        positions.clear()
        mutableState.update {
            it.copy(work = WorkRoute(id, installmentId = installmentId, showReleases = showReleases,
                pendingEpisodeId = episodeId, backFromEpisodeTo = backFromEpisodeTo),
                history = if (it.work?.id == id) it.history else it.rememberLocation(), torrent = null)
        }
        runRequest {
            val detail = transport.work(id)
            val part = detail.installments.find { it.id == installmentId }
            val episode = part?.episodes?.find { it.id == episodeId }
            if ((installmentId != null && part == null) || (episodeId != null && episode == null)) {
                if (episodeId != null || requireInstallment) throw ViewerException(ViewerError.InvalidResponse)
            } else if (startAt > 0 && part != null) {
                positions[episode?.id ?: part.id] = startAt.toDouble()
            }
            mutableState.update {
                it.copy(work = WorkRoute(id, detail, episode = episode, installmentId = part?.id, showReleases = showReleases,
                    backFromEpisodeTo = backFromEpisodeTo))
            }
            if (playFeatured) {
                val target = detail.installments.firstNotNullOfOrNull { candidate ->
                    val firstEpisode = candidate.episodes.firstOrNull { it.hasMediaFile }
                    when {
                        firstEpisode != null -> LinkedTarget.from(detail, candidate.id, firstEpisode.id)
                        candidate.episodes.isEmpty() && candidate.hasMediaFile -> LinkedTarget.from(detail, candidate.id, null)
                        else -> null
                    }
                }
                val playback = target?.let { transport.firstLinkedPlayback(it) }
                if (target != null && playback != null) {
                    val selectedEpisode = detail.installments.firstOrNull { it.id == target.installmentId }
                        ?.episodes?.firstOrNull { it.id == target.episodeId }
                    mutableState.update {
                        it.copy(work = WorkRoute(id, detail, episode = selectedEpisode, installmentId = target.installmentId))
                    }
                    showPlayback(target, playback)
                }
            }
        }
    }

    fun setBrowseWatched(entry: CatalogEntry) {
        val transport = api ?: return
        val current = state.value.browse
        if (state.value.work != null || !isServerId(entry.work.id)) return
        if (state.value.destination == ViewerDestination.Home) {
            if (state.value.homeReleases.none { it.browseKey == entry.browseKey }) return
            runRequest {
                transport.setWatched(entry.work.id, entry.installment?.id, entry.watchState != "watched")
                mutableState.update { it.copy(browse = it.browse.copy(page = null)) }
                loadHome(transport)
            }
            return
        }
        val currentPage = current.page ?: return
        if (currentPage.items.none { it.browseKey == entry.browseKey }) return
        runRequest {
            transport.setWatched(entry.work.id, entry.installment?.id, entry.watchState != "watched")
            val page = currentPage.page
            val result = transport.browse(current.query, page, current.options)
            val refreshed = if (result.items.isEmpty() && page > 1) {
                val lastPage = ((result.total.toLong() + browsePageSize - 1) / browsePageSize).toInt().coerceAtLeast(1)
                transport.browse(current.query, minOf(lastPage, page - 1), current.options)
            } else result
            mutableState.update { it.copy(browse = current.copy(page = refreshed), home = null) }
        }
    }

    fun openEpisode(id: String) {
        val current = state.value.work ?: return
        val part = current.detail?.installments?.firstOrNull { part -> part.episodes.any { it.id == id } } ?: return
        val episode = part.episodes.first { it.id == id }
        if (state.value.busy || state.value.playback != null) return
        mutableState.update { it.copy(work = current.copy(episode = episode, installmentId = part.id), torrent = null, error = null) }
    }

    fun showWorkInfo(sheet: WorkInfoSheet?) {
        mutableState.update { if (sheet == null || it.work?.detail != null) it.copy(workInfo = sheet) else it }
    }

    fun selectWorkRelease(id: String) {
        val current = state.value.work ?: return
        if (state.value.busy || current.episode != null || current.detail?.installments?.none { it.id == id } != false) return
        mutableState.update { it.copy(work = current.copy(installmentId = id), torrent = null, error = null) }
    }

    fun showWorkReleases() {
        val current = state.value.work ?: return
        if (current.episode != null || current.showReleases || current.detail?.installments.isNullOrEmpty()) return
        mutableState.update { it.copy(work = current.copy(showReleases = true, releasesFromOverview = true)) }
    }

    suspend fun loadWorkViewing(id: String) {
        val transport = api ?: return
        val viewing = try {
            transport.workViewerState(id)
        } catch (_: ViewerException) {
            return // Optional account data must not prevent opening the work.
        }
        if (api === transport) mutableState.update { state ->
            val work = state.work?.takeIf { it.id == id } ?: return@update state
            state.copy(work = work.copy(viewing = viewing))
        }
    }

    fun toggleWorkWatched() {
        val route = state.value.work ?: return
        val summary = route.viewing?.summary ?: return
        if (summary.releasedUnits == 0) return
        setWorkUnitWatched(null, null, summary.watchedReleasedUnits < summary.releasedUnits)
    }

    fun setWorkUnitWatched(installmentId: String?, episodeId: String?, watched: Boolean) {
        val transport = api ?: return
        val route = state.value.work ?: return
        if (route.viewing == null) return
        if (installmentId != null && route.viewing.units.none {
            it.installmentId == installmentId && (episodeId == null || it.episodeId == episodeId) && it.isReleased
        }) return
        runRequest {
            val viewing = transport.setWatched(route.id, installmentId, watched, episodeId)
            mutableState.update { it.copy(work = it.work?.copy(viewing = viewing), home = null,
                episodes = it.episodes.copy(results = null)) }
            val browse = state.value.browse
            browse.page?.let { page ->
                val refreshed = transport.browse(browse.query, page.page, browse.options)
                mutableState.update { it.copy(browse = browse.copy(page = refreshed)) }
            }
        }
    }

    suspend fun workRecommendations(id: String) = api?.recommendations(id)

    fun playWork(installmentId: String, episodeId: String?, restart: Boolean = false) {
        startWorkPlayback(installmentId, episodeId, forceSources = false, restart = restart)
    }

    fun selectWorkPlaybackSources(installmentId: String, episodeId: String?) {
        startWorkPlayback(installmentId, episodeId, forceSources = true)
    }

    private fun startWorkPlayback(installmentId: String, episodeId: String?, forceSources: Boolean, restart: Boolean = false) {
        val current = state.value
        val work = current.work ?: return
        val detail = work.detail ?: return
        if (api == null || current.busy || current.playback != null) return
        if (forceSources && detail.playbackPolicy?.value == "files-only") return
        val choice = detail.playbackChoice(installmentId, episodeId) ?: return
        val targetId = episodeId ?: installmentId
        if (restart) positions.remove(targetId)
        else work.viewing?.units?.firstOrNull {
            it.installmentId == installmentId && it.episodeId == episodeId && !it.isPlayed && it.positionSeconds > 0
        }?.let { saved -> positions.getOrPut(targetId) { saved.positionSeconds.toDouble() } }
        mutableState.update {
            it.copy(work = work.copy(installmentId = installmentId, episode = choice.episode),
                torrent = it.torrent?.takeIf { picker ->
                    picker.target.installmentId == installmentId && picker.target.episodeId == episodeId
                }, error = null)
        }
        if (choice.linked && !forceSources) playLinked(installmentId) else openTorrentSources(installmentId)
    }

    fun back() {
        val current = state.value
        if (current.workInfo != null) {
            showWorkInfo(null)
            return
        }
        if (!current.canGoBack) return
        val work = current.work
        cancelRequest()
        if (state.value.playback != null) {
            endPlayback()
            mutableState.update { it.copy(playback = null, error = null) }
            return
        }
        if (state.value.torrent?.visible == true) {
            finishProgress()
            mutableState.update { it.copy(torrent = it.torrent?.copy(visible = false), preparingTorrent = false, error = null) }
            return
        }
        if (work?.episode != null && work.backFromEpisodeTo == null) {
            mutableState.update { it.copy(work = work.copy(episode = null), torrent = null, error = null) }
            return
        }
        if (work?.releasesFromOverview == true) {
            mutableState.update { it.copy(work = work.copy(showReleases = false, releasesFromOverview = false), torrent = null, error = null) }
            return
        }
        val previous = current.history.lastOrNull()
        mutableState.update {
            it.copy(route = previous?.route ?: it.route, work = previous?.work, history = it.history.dropLast(1),
                torrent = null, preparingTorrent = false, error = null)
        }
        if (previous?.work == null) api?.let(::loadDestination)
    }

    fun playLinked(installmentId: String) {
        val transport = api ?: return
        val route = state.value.work ?: return
        val detail = route.detail ?: return
        val target = LinkedTarget.from(detail, installmentId, route.episode?.id) ?: return
        runRequest {
            val playback = transport.firstLinkedPlayback(target) ?: throw ViewerException(ViewerError.NoLinkedFile)
            showPlayback(target, playback)
        }
    }

    private suspend fun ViewerApi.firstLinkedPlayback(target: LinkedTarget): LinkedPlayback? =
        linkedFiles(target).firstOrNull()?.let { file ->
            LinkedPlayback(file) { offset, length -> readLinkedRange(file, offset, length) }
        }

    fun openTorrentSources(installmentId: String, refresh: Boolean = false, inPlayer: Boolean = false) {
        val transport = api ?: return
        val route = state.value.work ?: return
        val detail = route.detail ?: return
        if (state.value.busy || detail.playbackPolicy?.value == "files-only") return
        val target = LinkedTarget.from(detail, installmentId, route.episode?.id) ?: return
        val previous = state.value.torrent?.takeIf {
            it.target.installmentId == target.installmentId && it.target.episodeId == target.episodeId
        }
        if (previous?.choices != null && !refresh) {
            mutableState.update { it.copy(torrent = previous.copy(visible = !inPlayer), error = null) }
            return
        }
        val picker = TorrentPicker(target, selectedId = previous?.selectedId, visible = !inPlayer)
        mutableState.update { it.copy(torrent = picker) }
        runRequest {
            val choices = transport.torrentSources(target)
            mutableState.update { it.copy(torrent = picker.copy(choices = choices)) }
        }
    }

    fun playTorrent(sourceId: String) = playTorrent(sourceId, release = null)

    private fun playTorrent(sourceId: String, release: Job?) {
        val transport = api ?: return
        val picker = state.value.torrent?.takeIf { it.visible } ?: return
        if (state.value.busy || picker.choices?.sources?.none { it.id == sourceId } != false) return
        mutableState.update { it.copy(torrent = picker.copy(selectedId = sourceId), preparingTorrent = true) }
        runRequest {
            var id: String? = null
            try {
                release?.join()
                var lease = transport.startTorrent(picker.target, sourceId)
                id = lease.id
                withTimeoutOrNull(30_000) {
                    while (lease.stage == TorrentPlaybackLease.Stage.preparing) {
                        delay(400)
                        lease = transport.torrentStatus(lease.id)
                    }
                    true
                } ?: throw ViewerException(ViewerError.TorrentPreparationTimedOut)
                if (lease.stage != TorrentPlaybackLease.Stage.ready) {
                    throw ViewerException(when (lease.error) {
                        "peers_unavailable" -> ViewerError.PeersUnavailable
                        "video_not_available", "file_selection_required" -> ViewerError.TorrentFileUnavailable
                        "temporary_storage_unavailable", "temporary_storage_limit" -> ViewerError.TorrentStorageUnavailable
                        else -> ViewerError.TransferUnavailable
                    })
                }
                val playback = transport.torrentPlayback(lease)
                val provider = picker.choices.sources.firstOrNull { it.id == sourceId }?.provider
                showPlayback(picker.target, playback, provider)
                playbackLifetime = viewModelScope.launch {
                    try {
                        while (true) {
                            delay(10_000)
                            playback.keepAlive()
                        }
                    } catch (failure: ViewerException) {
                        finishProgress()
                        playbackUnit = null
                        mutableState.update { it.copy(playback = null, error = failure.reason) }
                    } finally {
                        closeTorrent { playback.close() }
                    }
                }
                id = null // The playback lifetime now owns release.
            } finally {
                id?.let { active -> closeTorrent { transport.closeTorrent(active) } }
                mutableState.update { it.copy(preparingTorrent = false) }
            }
        }
    }

    private suspend fun closeTorrent(close: suspend () -> Unit) = withContext(NonCancellable) {
        withTimeoutOrNull(3_000) {
            try {
                close()
            } catch (_: ViewerException) {
                // The server expires abandoned leases if the network is unavailable.
            }
        }
    }

    private fun showPlayback(target: LinkedTarget, playback: ServerPlayback, provider: String? = null) {
        val unit = target.episodeId ?: target.installmentId
        playbackUnit = unit
        val transport = api
        val existing = progressWriter?.target
        val sameUnit = existing != null && existing.workId == target.workId &&
            existing.installmentId == target.installmentId && existing.episodeId == target.episodeId
        if (transport != null && !sameUnit) {
            finishProgress()
            progressWriter = PlaybackProgressWriter(transport, target, state.value.work?.viewing?.unit(target), viewModelScope,
                publish = { viewing ->
                    if (api === transport) mutableState.update { current ->
                        val work = current.work?.takeIf { it.id == target.workId }?.copy(viewing = viewing) ?: current.work
                        current.copy(work = work, home = null, browse = current.browse.copy(page = null))
                    }
                },
                error = { notice ->
                    if (api === transport && state.value.work?.id == target.workId) {
                        mutableState.update { it.copy(progressNotice = notice) }
                    }
                })
        }
        mutableState.update {
            it.copy(playback = playback, playbackProvider = provider, playbackStart = positions[unit] ?: 0.0,
                progressNotice = it.progressNotice.takeIf { sameUnit },
                torrent = it.torrent?.copy(visible = false))
        }
    }

    fun reportPosition(position: Double) {
        playbackUnit?.let {
            if (position.isFinite() && position >= 0) positions[it] = position
        }
    }

    fun reportPlayback(playback: ServerPlayback, position: Double, duration: Double) {
        if (state.value.playback !== playback) return
        reportPosition(position)
        PlaybackProgress.from(position, duration)?.let { progressWriter?.report(it) }
    }

    fun loadPlayerSources(refresh: Boolean = false) {
        val state = state.value
        if (state.playback == null) return
        val route = state.work ?: return
        val detail = route.detail ?: return
        val part = detail.installments.find { part ->
            if (route.episode == null) part.id == playbackUnit else part.episodes.any { it.id == playbackUnit }
        } ?: return
        if (detail.playbackPolicy?.value == "files-only") return
        openTorrentSources(part.id, refresh, inPlayer = true)
    }

    fun selectPlayerSource(sourceId: String) {
        val current = state.value
        val playback = current.playback ?: return
        val picker = current.torrent ?: return
        if (current.busy || picker.choices?.sources?.none { it.id == sourceId } != false) return
        if (playback.isTorrent && picker.selectedId == sourceId) return
        val release = playbackLifetime
        endPlayback(keepProgress = true)
        mutableState.update { it.copy(playback = null, torrent = picker.copy(visible = true), error = null) }
        playTorrent(sourceId, release)
    }

    fun selectLinkedPlayerSource() {
        val transport = api ?: return
        val current = state.value
        val playback = current.playback?.takeIf { it.isTorrent } ?: return
        val route = current.work ?: return
        val work = route.detail ?: return
        val installmentId = route.installmentId ?: return
        val target = LinkedTarget.from(work, installmentId, route.episode?.id) ?: return
        runRequest {
            val linked = transport.firstLinkedPlayback(target) ?: throw ViewerException(ViewerError.NoLinkedFile)
            if (api !== transport || state.value.playback !== playback) return@runRequest
            endPlayback(keepProgress = true)
            showPlayback(target, linked)
        }
    }

    fun nextEpisode() {
        val playback = state.value.playback ?: return
        val route = state.value.work ?: return
        val (part, next) = route.nextPlaybackEpisode(playback.isTorrent) ?: return
        cancelRequest()
        endPlayback()
        mutableState.update { it.copy(playback = null) }
        startWorkPlayback(part, next.id, forceSources = playback.isTorrent)
    }

    fun switchWatchEpisode(id: String) {
        val current = state.value
        val work = current.work ?: return
        val detail = work.detail ?: return
        if (current.playback == null || current.busy || work.episode?.id == id) return
        val part = detail.installments.firstOrNull { it.episodes.any { episode -> episode.id == id } } ?: return
        if (detail.playbackChoice(part.id, id) == null) return
        cancelRequest()
        endPlayback()
        mutableState.update { it.copy(playback = null) }
        playWork(part.id, id)
    }

    private fun finishProgress(flush: Boolean = true) {
        progressWriter?.close(flush)
        progressWriter = null
    }

    private fun endPlayback(keepProgress: Boolean = false) {
        if (!keepProgress) finishProgress()
        playbackUnit = null
        playbackLifetime?.cancel()
        playbackLifetime = null
    }

    suspend fun artwork(id: String, width: Int): ByteArray? = api?.artwork(id, width)

    fun logout() {
        if (api == null) return
        cancelRequest()
        val transport = checkNotNull(detachSession())
        val library = state.value.library
        mutableState.value = ViewerState(library = library)
        runRequest {
            val error = try {
                transport.logout()
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ViewerException) {
                ViewerError.LogoutFailed
            } finally {
                transport.close()
            }
            mutableState.value = ViewerState(library = library, error = error)
        }
    }

    private fun runRequest(operation: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        request = viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = (error as? ViewerException)?.reason ?: ViewerError.Connection
                if (reason == ViewerError.Expired) {
                    clearSession()
                    mutableState.value = ViewerState(library = state.value.library, error = reason)
                } else {
                    mutableState.update { it.copy(error = reason) }
                }
            }
            // Cancelled requests never publish into a later route or session.
            mutableState.update { it.copy(busy = false) }
        }
    }

    private fun cancelRequest() {
        request?.cancel()
        request = null
        mutableState.update { it.copy(busy = false) }
    }

    private fun clearSession() {
        detachSession()?.close()
    }

    private fun detachSession(): ViewerApi? {
        finishProgress(flush = false)
        endPlayback()
        positions.clear()
        planetCovers.clear()
        return api.also { api = null }
    }

    override fun onCleared() {
        clearSession()
    }
}

internal fun WorkRoute.nextPlaybackEpisode(torrent: Boolean): Pair<String, Episode>? {
    val selected = episode ?: return null
    val work = detail ?: return null
    val part = work.installments.find { section -> section.episodes.any { it.id == selected.id } } ?: return null
    val index = part.episodes.indexOfFirst { it.id == selected.id }
    val next = part.episodes.getOrNull(index + 1) ?: return null
    if (LinkedTarget.from(work, part.id, next.id) == null) return null
    if (!torrent && !next.hasMediaFile) return null
    return part.id to next
}
