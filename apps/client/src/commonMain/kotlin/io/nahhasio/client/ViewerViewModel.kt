package io.nahhasio.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.HomeFeed
import io.nahhasio.client.api.model.HomeViewingItem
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ViewerDestination { Home, Browse }

private val homeReleaseOptions = BrowseOptions(
    sort = BrowseSort.LatestAvailable, view = BrowseView.Installments, releasedOnly = true,
)

internal data class WorkRoute(val id: String, val detail: WorkDetail? = null, val episode: Episode? = null, val installmentId: String? = null, val showReleases: Boolean = false)

internal data class TorrentPicker(
    val target: LinkedTarget,
    val choices: TorrentSources? = null,
    val selectedId: String? = null,
    val visible: Boolean = true,
)

internal data class ViewerState(
    val library: SavedLibrary? = null,
    val viewerName: String? = null,
    val browse: BrowseState = BrowseState(),
    val destination: ViewerDestination = ViewerDestination.Browse,
    val home: HomeFeed? = null,
    val homeReleases: List<CatalogEntry> = emptyList(),
    val work: WorkRoute? = null,
    val playback: ServerPlayback? = null,
    val playbackProvider: String? = null,
    val playbackStart: Double = 0.0,
    val torrent: TorrentPicker? = null,
    val preparingTorrent: Boolean = false,
    val busy: Boolean = false,
    val error: ViewerError? = null,
)

internal class ViewerViewModel(
    private val openClient: suspend (String, HomeCertificate?) -> HttpClient,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ViewerState())
    val state = mutableState.asStateFlow()
    private var api: ViewerApi? = null
    private var request: Job? = null
    private var playbackLifetime: Job? = null
    private var playbackUnit: String? = null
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
            val name = try {
                transport.login(user, password)
            } catch (error: Exception) {
                transport.close()
                throw error
            }
            api = transport
            mutableState.update { it.copy(viewerName = name) }
            val page = transport.browse("", 1)
            mutableState.update { it.copy(browse = BrowseState(page = page)) }
        }
    }

    fun navigate(destination: ViewerDestination) {
        val transport = api ?: return
        val current = state.value
        if (current.work == null && current.destination == destination && current.busy) return
        cancelRequest()
        endPlayback()
        mutableState.update { it.copy(destination = destination, work = null, torrent = null, playback = null, preparingTorrent = false, error = null) }
        when (destination) {
            ViewerDestination.Home -> if (current.home == null) runRequest {
                loadHome(transport)
            }
            ViewerDestination.Browse -> if (current.browse.page == null) browse(current.browse.query)
        }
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

    fun browseHomeReleases() {
        if (state.value.busy) return
        mutableState.update {
            it.copy(destination = ViewerDestination.Browse, browse = BrowseState(options = homeReleaseOptions))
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
            mutableState.update { it.copy(browse = it.browse.copy(page = null)) }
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

    fun openWork(id: String, installmentId: String? = null, showReleases: Boolean = false) =
        openCatalogTarget(id, installmentId, showReleases = showReleases)

    fun watchFeatured(id: String, canPlay: Boolean) =
        openCatalogTarget(id, null, playFeatured = canPlay)

    fun openViewingItem(item: HomeViewingItem, resume: Boolean) =
        openCatalogTarget(item.work.id, item.installmentId, item.episodeId,
            startAt = if (resume) item.positionSeconds.coerceAtLeast(0) else 0)

    private fun openCatalogTarget(
        id: String, installmentId: String?, episodeId: String? = null,
        showReleases: Boolean = false, startAt: Int = 0, playFeatured: Boolean = false,
    ) {
        val transport = api ?: return
        if (!isServerId(id) || (installmentId != null && !isServerId(installmentId)) ||
            (episodeId != null && (installmentId == null || !isServerId(episodeId))) || state.value.busy
        ) return
        positions.clear()
        mutableState.update { it.copy(work = WorkRoute(id, installmentId = installmentId, showReleases = showReleases), torrent = null) }
        runRequest {
            val detail = transport.work(id)
            val part = detail.installments.find { it.id == installmentId }
            val episode = part?.episodes?.find { it.id == episodeId }
            if ((installmentId != null && part == null) || (episodeId != null && episode == null)) {
                if (episodeId != null) throw ViewerException(ViewerError.InvalidResponse)
            } else if (startAt > 0 && part != null) {
                positions[episode?.id ?: part.id] = startAt.toDouble()
            }
            mutableState.update {
                it.copy(work = WorkRoute(id, detail, episode = episode, installmentId = part?.id, showReleases = showReleases))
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
        val episode = current.detail?.installments?.firstNotNullOfOrNull { part ->
            part.episodes.find { it.id == id }
        } ?: return
        mutableState.update { it.copy(work = current.copy(episode = episode), torrent = null) }
    }

    fun back() {
        val work = state.value.work ?: return
        cancelRequest()
        if (state.value.playback != null) {
            endPlayback()
            mutableState.update { it.copy(playback = null, error = null) }
            return
        }
        if (state.value.torrent?.visible == true) {
            mutableState.update { it.copy(torrent = it.torrent?.copy(visible = false), preparingTorrent = false, error = null) }
            return
        }
        mutableState.update {
            it.copy(work = if (work.episode == null) null else work.copy(episode = null), torrent = null, error = null)
        }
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
                } ?: throw ViewerException(ViewerError.PeersUnavailable)
                if (lease.stage != TorrentPlaybackLease.Stage.ready) {
                    throw ViewerException(if (lease.error == "peers_unavailable") ViewerError.PeersUnavailable else ViewerError.TransferUnavailable)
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
        mutableState.update {
            it.copy(playback = playback, playbackProvider = provider, playbackStart = positions[unit] ?: 0.0,
                torrent = it.torrent?.copy(visible = false))
        }
    }

    fun reportPosition(position: Double) {
        playbackUnit?.let {
            if (position.isFinite() && position >= 0) positions[it] = position
        }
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
        endPlayback()
        mutableState.update { it.copy(playback = null, torrent = picker.copy(visible = true), error = null) }
        playTorrent(sourceId, release)
    }

    fun nextEpisode() {
        val playback = state.value.playback ?: return
        val route = state.value.work ?: return
        val (part, next) = route.nextPlaybackEpisode(playback.isTorrent) ?: return
        cancelRequest()
        endPlayback()
        mutableState.update { it.copy(playback = null) }
        openEpisode(next.id)
        if (playback.isTorrent) openTorrentSources(part) else playLinked(part)
    }

    private fun endPlayback() {
        playbackUnit = null
        playbackLifetime?.cancel()
        playbackLifetime = null
    }

    suspend fun artwork(id: String, width: Int): ByteArray? = api?.artwork(id, width)

    fun logout() {
        val transport = api ?: return
        cancelRequest()
        endPlayback()
        api = null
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
        endPlayback()
        positions.clear()
        api?.close()
        api = null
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
