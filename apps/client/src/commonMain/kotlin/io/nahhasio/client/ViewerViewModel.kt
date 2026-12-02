package io.nahhasio.client

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class BrowseState(val query: String = "", val page: CatalogPage? = null)

internal data class WorkRoute(val id: String, val detail: WorkDetail? = null, val episode: Episode? = null)

internal data class ViewerState(
    val library: SavedLibrary? = null,
    val viewerName: String? = null,
    val browse: BrowseState = BrowseState(),
    val work: WorkRoute? = null,
    val playback: LinkedPlayback? = null,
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
        mutableState.update { it.copy(work = WorkRoute(id)) }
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
        mutableState.update { it.copy(work = current.copy(episode = episode)) }
    }

    fun back() {
        val work = state.value.work ?: return
        cancelRequest()
        if (state.value.playback != null) {
            mutableState.update { it.copy(playback = null, error = null) }
            return
        }
        mutableState.update { it.copy(work = if (work.episode == null) null else work.copy(episode = null), error = null) }
    }

    fun playLinked(installmentId: String) {
        val transport = api ?: return
        val route = state.value.work ?: return
        val detail = route.detail ?: return
        val target = LinkedTarget.from(detail, installmentId, route.episode?.id) ?: return
        runRequest {
            val file = transport.linkedFiles(target).firstOrNull() ?: throw ViewerException(ViewerError.NoLinkedFile)
            mutableState.update {
                it.copy(playback = LinkedPlayback(file) { offset, length ->
                    transport.readLinkedRange(file, offset, length)
                })
            }
        }
    }

    suspend fun artwork(id: String, width: Int): ByteArray? = api?.artwork(id, width)

    fun logout() {
        val transport = api ?: return
        cancelRequest()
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
        api?.close()
        api = null
    }

    override fun onCleared() {
        clearSession()
    }
}
