package io.nahhasio.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.Episode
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

internal data class BrowseState(val query: String = "", val page: CatalogPage? = null)

internal data class WorkRoute(val id: String, val detail: WorkDetail? = null, val episode: Episode? = null)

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
    val work: WorkRoute? = null,
    val playback: ServerPlayback? = null,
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

    fun browse(query: String, page: Int = 1) {
        val transport = api ?: return
        if (page < 1 || state.value.work != null) return
        val boundedQuery = query.trim().take(100)
        runRequest {
            val result = transport.browse(boundedQuery, page)
            mutableState.update { it.copy(browse = BrowseState(boundedQuery, result)) }
        }
    }

    fun openWork(id: String) {
        val transport = api ?: return
        if (!isServerId(id) || state.value.busy) return
        positions.clear()
        mutableState.update { it.copy(work = WorkRoute(id), torrent = null) }
        runRequest {
            val detail = transport.work(id)
            mutableState.update { it.copy(work = WorkRoute(id, detail)) }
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
            val file = transport.linkedFiles(target).firstOrNull() ?: throw ViewerException(ViewerError.NoLinkedFile)
            showPlayback(target, LinkedPlayback(file) { offset, length -> transport.readLinkedRange(file, offset, length) })
        }
    }

    fun openTorrentSources(installmentId: String, refresh: Boolean = false) {
        val transport = api ?: return
        val route = state.value.work ?: return
        val detail = route.detail ?: return
        if (state.value.busy || detail.playbackPolicy?.value == "files-only") return
        val target = LinkedTarget.from(detail, installmentId, route.episode?.id) ?: return
        val previous = state.value.torrent?.takeIf {
            it.target.installmentId == target.installmentId && it.target.episodeId == target.episodeId
        }
        if (previous?.choices != null && !refresh) {
            mutableState.update { it.copy(torrent = previous.copy(visible = true), error = null) }
            return
        }
        mutableState.update { it.copy(torrent = TorrentPicker(target)) }
        runRequest {
            val choices = transport.torrentSources(target)
            mutableState.update { it.copy(torrent = TorrentPicker(target, choices = choices)) }
        }
    }

    fun playTorrent(sourceId: String) {
        val transport = api ?: return
        val picker = state.value.torrent?.takeIf { it.visible } ?: return
        if (state.value.busy || picker.choices?.sources?.none { it.id == sourceId } != false) return
        mutableState.update { it.copy(torrent = picker.copy(selectedId = sourceId), preparingTorrent = true) }
        runRequest {
            var id: String? = null
            try {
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
                showPlayback(picker.target, playback)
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

    private fun showPlayback(target: LinkedTarget, playback: ServerPlayback) {
        val unit = target.episodeId ?: target.installmentId
        playbackUnit = unit
        mutableState.update {
            it.copy(playback = playback, playbackStart = positions[unit] ?: 0.0,
                torrent = it.torrent?.copy(visible = false))
        }
    }

    fun reportPosition(position: Double) {
        playbackUnit?.let {
            if (position.isFinite() && position >= 0) positions[it] = position
        }
    }

    fun openPlayerSources() {
        val state = state.value
        if (state.playback == null) return
        val route = state.work ?: return
        val detail = route.detail ?: return
        val part = detail.installments.find { part ->
            if (route.episode == null) part.id == playbackUnit else part.episodes.any { it.id == playbackUnit }
        } ?: return
        if (detail.playbackPolicy?.value == "files-only") return
        endPlayback()
        mutableState.update { it.copy(playback = null, error = null) }
        openTorrentSources(part.id)
    }

    fun nextEpisode() {
        val playback = state.value.playback ?: return
        val route = state.value.work ?: return
        val (part, next) = route.nextPlaybackEpisode(playback.isTorrent) ?: return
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
