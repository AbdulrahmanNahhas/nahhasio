package io.nahhasio.client

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import kotlin.io.encoding.Base64
import kotlin.time.TimeSource
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.CatalogEntryWatchProgress
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.FacetCatalog
import io.nahhasio.client.api.model.HomeViewingItem
import io.nahhasio.client.api.model.PasswordUpdate
import io.nahhasio.client.api.model.ProfileUpdate
import io.nahhasio.client.api.model.ReleaseEntry
import io.nahhasio.client.api.model.TorrentPlaybackLease
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val homeReleaseOptions = BrowseOptions(
    sort = BrowseSort.LatestAvailable, view = BrowseView.Installments, releasedOnly = true,
)
private val homePicksOptions = BrowseOptions(
    sort = BrowseSort.TopRated, watch = BrowseWatch.Unwatched, releasedOnly = true, publicOnly = true,
)

internal class ViewerViewModel(
    private val openClient: suspend (String, HomeCertificate?) -> HttpClient,
    private val rememberedSessions: RememberedSessions?,
    private val installationId: (suspend () -> String)?,
    private val offlineLibrary: OfflineLibraryStore? = null,
    private val deviceDownloadStore: DeviceDownloadStore? = null,
) : ViewModel() {
    constructor(openClient: suspend (String, HomeCertificate?) -> HttpClient) : this(openClient, null, null)

    private val mutableState = MutableStateFlow(ViewerState())
    val state = mutableState.asStateFlow()
    private var session: ViewerSession? = null
    private val api get() = session?.api
    private var request: Job? = null
    private var mutation: Job? = null
    private var discussionRequest: Job? = null
    private var downloadRequest: Job? = null
    private var remainingDownloads = emptyList<DownloadRequest>()
    private var deviceSample: PlaybackProgress? = null
    private var deviceCheckpointAt = TimeSource.Monotonic.markNow()
    private val deviceCheckpoint = Mutex()
    private val player = ViewerPlaybackLifetime()

    fun openLibrary(library: SavedLibrary) = resetToLibrary(library, autoSignIn = canRememberSession)

    private fun resetToLibrary(library: SavedLibrary, autoSignIn: Boolean = false) {
        cancelRequest()
        clearSession()
        mutableState.value = ViewerState(library = library, autoSignIn = autoSignIn)
    }

    fun changeLibrary() {
        val current = state.value
        if (current.library == null || current.viewerName != null || current.busy) return
        mutableState.value = current.copy(choosingLibrary = true)
    }

    fun switchLibrary() {
        val current = state.value
        if (current.library == null || current.busy || session == null) return
        cancelRequest()
        clearSession()
        mutableState.value = ViewerState(library = current.library, choosingLibrary = true)
    }

    fun cancelLibraryChange() {
        mutableState.update { it.copy(choosingLibrary = false) }
    }

    val canRememberSession get() = rememberedSessions != null && installationId != null
    val canSaveOffline get() = offlineLibrary != null && session?.accountScope != null
    val canDownloadToDevice get() = deviceDownloadStore != null && session?.accountScope != null

    fun login(email: String, password: String, remember: Boolean = false) {
        val library = state.value.library ?: return
        if (state.value.busy || state.value.choosingLibrary || api != null) return
        val user = email.trim()
        if (user.isEmpty() || user.encodeToByteArray().size > 254 || password.isEmpty() ||
            password.encodeToByteArray().size > 512
        ) {
            mutableState.update { it.copy(error = ViewerError.InvalidInput) }
            return
        }
        authenticate(library) { transport ->
            val store = rememberedSessions
            val installation = installationId?.invoke()
            if (remember && store != null && installation != null) {
                transport.login(user, password, installation) { store.write(library, it) }
            } else transport.login(user, password, installation)
        }
    }

    suspend fun openRememberedLibrary(library: SavedLibrary): Boolean {
        val store = rememberedSessions ?: return false
        if (!canRememberSession || library.serverId == null || state.value.library != null) return false
        val accounts = try {
            readRememberedAccounts(library, store)
        } catch (_: ViewerException) {
            return false
        }
        if (accounts.isEmpty() || state.value.library != null) return false
        mutableState.value = ViewerState(library = library, rememberedAccounts = accounts, autoSignIn = true)
        return true
    }

    fun loadRememberedAccounts() {
        val library = state.value.library ?: return
        val store = rememberedSessions ?: return
        if (state.value.busy || state.value.rememberedAccounts != null) return
        val previousError = state.value.error
        runRequest {
            try {
                updateRememberedAccounts(library, store)
                if (previousError != null) mutableState.update { it.copy(error = previousError) }
            } catch (failure: ViewerException) {
                mutableState.update { it.copy(rememberedAccounts = emptyList(), autoSignIn = false) }
                throw failure
            }
        }
    }

    private suspend fun readRememberedAccounts(library: SavedLibrary, store: RememberedSessions) =
        store.list(library).map { RememberedAccount(it.accountId, it.displayName) }

    private suspend fun updateRememberedAccounts(library: SavedLibrary, store: RememberedSessions) {
        val accounts = readRememberedAccounts(library, store)
        mutableState.update { it.copy(rememberedAccounts = accounts) }
    }

    fun tryAutomaticSignIn() {
        val current = state.value
        val accounts = current.rememberedAccounts ?: return
        if (current.busy || !current.autoSignIn || current.choosingLibrary || current.viewerName != null) return
        mutableState.update { it.copy(autoSignIn = false) }
        accounts.singleOrNull()?.let { resumeRemembered(it.id) }
    }

    fun switchAccount() {
        val library = state.value.library ?: return
        if (state.value.busy || session == null || !canRememberSession) return
        resetToLibrary(library)
    }

    fun forgetRememberedAccount(accountId: String) {
        val library = state.value.library ?: return
        val store = rememberedSessions ?: return
        if (state.value.busy || state.value.viewerName != null) return
        runRequest {
            store.remove(library, accountId)
            updateRememberedAccounts(library, store)
        }
    }

    fun reconnectRemembered() {
        state.value.viewerAccountId?.let(::resumeRemembered)
    }

    fun resumeRemembered(accountId: String) {
        val library = state.value.library ?: return
        val store = rememberedSessions ?: return
        if (state.value.busy || state.value.choosingLibrary || api != null) return
        authenticate(library, onConnectionError = { openDisconnected(library, store, accountId) }) { transport ->
            val credential = store.list(library).firstOrNull { it.accountId == accountId }
                ?: throw ViewerException(ViewerError.RememberedExpired)
            try {
                transport.renew(credential) { store.write(library, it) }
            } catch (failure: ViewerException) {
                if (failure.reason == ViewerError.RememberedExpired) {
                    store.remove(library, accountId)
                    updateRememberedAccounts(library, store)
                }
                throw failure
            }
        }
    }

    private fun authenticate(
        library: SavedLibrary, onConnectionError: suspend () -> Boolean = { false },
        login: suspend (ViewerApi) -> ViewerIdentity,
    ) = runRequest {
        val transport = ViewerApi(library, openClient(library.origin, library.trust))
        val identity = try {
            login(transport)
        } catch (error: Exception) {
            transport.close()
            if ((error as? ViewerException)?.reason == ViewerError.Connection && onConnectionError()) return@runRequest
            throw error
        }
        session = ViewerSession(library, identity, transport)
        mutableState.update {
            it.copy(serverInfo = transport.serverInfo, viewerName = identity.name, viewerAccountId = identity.accountId, viewerIsAdmin = identity.isAdmin,
                offlineOnly = false, savedDetail = null, deviceSaved = null, offlineNotice = null,
                route = ViewerRoute.Page(ViewerDestination.Browse))
        }
        val page = transport.browse("", 1)
        mutableState.update { it.copy(browse = BrowseState(page = page)) }
        loadDeviceCatalog()
    }

    fun navigate(destination: ViewerDestination) = navigate(ViewerRoute.Page(destination))

    fun openSettings(page: ServerSettingsPage?) {
        if (page != null && !state.value.viewerIsAdmin) return
        navigate(page?.let { ViewerRoute.Settings(it) } ?: ViewerRoute.Page(ViewerDestination.Settings))
    }

    fun navigate(requested: ViewerRoute) {
        if (requested.destination == ViewerDestination.Admin && (state.value.offlineOnly || !state.value.viewerIsAdmin)) return
        if (requested is ViewerRoute.Page && requested.destination.upcoming) return
        val route = if (requested.destination == ViewerDestination.DeviceDownloads) ViewerRoute.Page(ViewerDestination.Downloads)
            else requested
        if (state.value.offlineOnly && route.destination in setOf(ViewerDestination.DeviceSaved, ViewerDestination.Downloads)) {
            val current = state.value
            if (current.busy || current.playback != null || current.route == route) return
            mutableState.update { it.copy(route = route, savedDetail = null, error = null) }
            if (route.destination == ViewerDestination.Downloads) refreshDeviceDownloads() else refreshDeviceSaved()
            return
        }
        val transport = api ?: return
        val current = state.value
        if (current.work == null && current.route == route) return
        cancelRequest()
        player.end()
        mutableState.update {
            val directory = EntityDirectory.forPage(route.destination)
            val selected = if (route is ViewerRoute.Detail && (directory != null || route.kind == ViewerDetail.Planet)) {
                val hidden = if (current.destination == ViewerDestination.Search && current.work == null) {
                    current.search.selection.includeHidden && current.viewerIsAdmin
                } else directory?.let { current.directory(it).includeHidden } ?: false
                EntityWorksState(route.id, route.kind, hidden)
            } else it.entityWorks
            it.copy(route = route, history = if (current.destination == ViewerDestination.Settings &&
                route.destination == ViewerDestination.Settings && current.work == null
            ) current.history else current.rememberLocation(), work = null, torrent = null, workInfo = null, seasonDownload = null,
                entityWorks = selected,
                playback = null, preparingTorrent = false, error = null, savedDetail = null, offlineNotice = null)
        }
        loadDestination(transport)
    }

    private fun loadDestination(transport: ViewerApi) {
        val current = state.value
        when (current.destination) {
            ViewerDestination.Admin -> Unit
            ViewerDestination.Home -> if (current.home == null || current.homeReleases.isEmpty()) runRequest { loadHome(transport) }
            ViewerDestination.Library -> if (current.home == null || PersonalSection.Favorites !in current.personalResults) {
                runRequest { loadLibraryOverview(transport) }
            }
            ViewerDestination.Watch -> if (current.home == null) runRequest { loadHomeFeed(transport) }
            ViewerDestination.Browse -> if (current.browse.page == null) browse(current.browse.query)
            ViewerDestination.Search -> if (!current.search.loaded && current.search.selection.query.isNotEmpty()) {
                loadSearch(transport)
            }
            ViewerDestination.Collections, ViewerDestination.History -> {
                val section = checkNotNull(current.personalSection)
                if (section !in current.personalResults) loadPersonal(section, 1)
            }
            ViewerDestination.ServerDownloads -> if (current.viewerIsAdmin) runRequest {
                val jobs = transport.serverMediaJobs()
                mutableState.update { it.copy(serverMediaJobs = jobs) }
            }
            ViewerDestination.DeviceSaved -> refreshDeviceSaved()
            ViewerDestination.Downloads, ViewerDestination.DeviceDownloads -> refreshDeviceDownloads()
            ViewerDestination.Settings -> if (current.route is ViewerRoute.Page && current.ownProfile == null) {
                runRequest { loadOwnProfile(transport) }
            }
            ViewerDestination.Profile -> {
                val target = (current.route as? ViewerRoute.Detail)?.id ?: current.viewerAccountId
                val own = target != null && target.equals(current.viewerAccountId, ignoreCase = true)
                val loadProfile = target != null && !current.publicProfile?.id.equals(target, ignoreCase = true)
                if (target != null && (loadProfile || (own && current.profileActivity == null))) runRequest {
                    if (own && state.value.ownProfile == null) loadOwnProfile(transport)
                    if (loadProfile) {
                        val profile = transport.publicProfile(target)
                        mutableState.update { it.copy(publicProfile = profile) }
                    }
                    if (own && current.profileActivity == null) {
                        val activity = transport.viewingActivity(target)
                        mutableState.update { it.copy(profileActivity = activity) }
                    }
                }
            }
            ViewerDestination.Awards -> {
                val archive = current.route as? ViewerRoute.Detail
                if (archive == null) {
                    if (current.awards.result == null) loadAwards(transport, current.awards.page)
                } else {
                    val previous = current.awardArchive?.takeIf { it.slug == archive.id } ?: AwardArchiveState(archive.id)
                    if (!previous.ready) loadAwardArchive(transport, previous)
                }
            }
            ViewerDestination.Trailers -> {
                val detail = current.route as? ViewerRoute.Detail
                if (detail == null) {
                    if (current.clips.result == null) loadClips(current.clips)
                } else if (current.clipWork?.id != detail.id) runRequest {
                    val work = transport.work(detail.id)
                    mutableState.update { it.copy(clipWork = work) }
                }
            }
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
        }
    }

    fun retryDiscovery() {
        if (state.value.work == null) api?.let(::loadDestination)
    }

    private fun localScope(): ViewerAccountScope? = session?.accountScope ?: state.value.takeIf { it.offlineOnly }?.let {
        val server = it.library?.serverId ?: return@let null
        val account = it.viewerAccountId ?: return@let null
        ViewerAccountScope(server.lowercase(), account.lowercase())
    }

    private suspend fun openDisconnected(library: SavedLibrary, credentialStore: RememberedSessions, accountId: String): Boolean {
        val store = offlineLibrary ?: return false
        val server = library.serverId?.takeIf(::isServerId) ?: return false
        val account = credentialStore.list(library).firstOrNull { it.accountId == accountId && it.isValid() }?.accountId ?: return false
        val scope = ViewerAccountScope(server.lowercase(), account.lowercase())
        val available = store.list(scope).filter { it.availableOffline }
        val downloads = deviceDownloadStore?.list(scope).orEmpty().filter { it.availableOffline }
        if (available.isEmpty() && downloads.isEmpty()) return false
        mutableState.value = ViewerState(library = library, viewerName = "مكتبة الجهاز", viewerAccountId = account,
            offlineOnly = true, deviceSaved = available, deviceDownloads = downloads,
            route = ViewerRoute.Page(if (available.isEmpty()) ViewerDestination.Downloads else ViewerDestination.DeviceSaved))
        return true
    }

    fun leaveOffline() {
        val current = state.value
        if (current.offlineOnly) resetToLibrary(checkNotNull(current.library))
    }

    fun refreshDeviceSaved() {
        val store = offlineLibrary ?: return
        val scope = localScope() ?: return
        runRequest {
            val entries = syncSavedIndex(store, scope).filter { !state.value.offlineOnly || it.availableOffline }
            mutableState.update { it.copy(deviceSaved = entries) }
        }
    }

    internal suspend fun loadDeviceCatalog() {
        val scope = localScope() ?: return
        val current = state.value
        if (current.deviceDownloads == null) {
            val files = readDeviceIndex { deviceDownloadStore?.list(scope) }
            val partials = readDeviceIndex { deviceDownloadStore?.partials(scope) }.orEmpty()
            if (localScope() == scope && files != null) mutableState.update {
                if (it.deviceDownloads == null) it.copy(deviceDownloads = files, partialDownloads = partials) else it
            }
        }
        if (current.deviceSaved == null) {
            val entries = readDeviceIndex { offlineLibrary?.let { syncSavedIndex(it, scope) } }
            if (localScope() == scope && entries != null) mutableState.update {
                if (it.deviceSaved == null) it.copy(deviceSaved = entries) else it
            }
        }
    }

    private suspend fun <T> readDeviceIndex(read: suspend () -> T?): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    suspend fun savedPoster(id: String): ByteArray? {
        val scope = localScope() ?: return null
        return readDeviceIndex { offlineLibrary?.load(scope, id)?.posterBase64?.let(Base64::decode) }
            .takeIf { localScope() == scope }
    }

    fun saveWorkToDevice(workId: String) {
        val store = offlineLibrary ?: return
        val owner = session ?: return
        val scope = owner.accountScope ?: return
        if (!isServerId(workId) || state.value.busy) return
        runRequest {
            val transport = owner.api
            val previous = store.load(scope, workId)
            val work = transport.work(workId)
            val viewing = transport.workViewerState(workId)
            val poster = work.poster?.let { transport.artwork(it.id, 480) }?.let(Base64::encode)
            val entry = SavedWorkEntry(work.id, work.displayTitle(), work.canonicalTitle, offlineTime() + offlineAuthorizationSeconds)
            val snapshot = SavedWork(work, viewing, entry, poster, previous?.pending.orEmpty())
            store.write(scope, previous, snapshot)
            mutableState.update { it.copy(deviceSaved = store.list(scope)) }
        }
    }

    fun openDeviceSaved(id: String) {
        val store = offlineLibrary ?: return
        val scope = localScope() ?: return
        val current = state.value
        if (!isServerId(id) || current.destination !in setOf(ViewerDestination.DeviceSaved, ViewerDestination.Library) || current.busy) return
        if (current.destination == ViewerDestination.Library) {
            mutableState.update { it.copy(route = ViewerRoute.Page(ViewerDestination.DeviceSaved), history = current.rememberLocation()) }
        }
        runRequest {
            deviceCheckpoint.withLock {
                val saved = store.load(scope, id) ?: throw ViewerException(ViewerError.NotFound)
                val transport = api
                val current = if (transport == null) {
                    if (!saved.entry.availableOffline) throw ViewerException(ViewerError.OfflineExpired)
                    saved
                } else {
                    try {
                        val work = transport.work(id)
                        val viewing = transport.workViewerState(id)
                        val renewed = saved.copy(work = work, viewing = viewing,
                            entry = saved.entry.copy(authorizedUntil = offlineTime() + offlineAuthorizationSeconds))
                        store.write(scope, saved, renewed)
                        renewed
                    } catch (failure: ViewerException) {
                        if (failure.reason != ViewerError.Connection) throw failure
                        if (!saved.entry.availableOffline) throw ViewerException(ViewerError.OfflineExpired)
                        saved
                    }
                }
                mutableState.update { it.copy(savedDetail = current, offlineNotice = null) }
                try {
                    syncWhenConnected(store, scope, current)
                } catch (failure: ViewerException) {
                    if (failure.reason != ViewerError.ProgressConflict) throw failure
                    mutableState.update { it.copy(error = failure.reason) }
                }
            }
        }
    }

    fun queueOfflineWatch(unit: io.nahhasio.client.api.model.ViewerUnitState, watched: Boolean) {
        val store = offlineLibrary ?: return
        val scope = localScope() ?: return
        val saved = state.value.savedDetail ?: return
        if (!saved.entry.availableOffline || state.value.busy || unit !in saved.viewing.units || !unit.isReleased) return
        runRequest {
            deviceCheckpoint.withLock {
                val current = store.load(scope, saved.entry.id) ?: return@withLock
                val next = current.withChange(OfflineWatchChange(unit, watched = watched))
                store.write(scope, current, next)
                publishSavedSnapshot(scope, next)
                val synced = syncWhenConnected(store, scope, next)
                mutableState.update { it.copy(offlineNotice = if (synced) null else "حُفظ تغيير المشاهدة على هذا الجهاز.") }
            }
        }
    }

    fun syncDeviceSaved() {
        val owner = session ?: return
        val scope = owner.accountScope ?: return
        val store = offlineLibrary ?: return
        val saved = state.value.savedDetail ?: return
        if (state.value.busy || saved.pending.isEmpty()) return
        runRequest {
            deviceCheckpoint.withLock {
                val current = store.load(scope, saved.entry.id) ?: return@withLock
                syncSavedSnapshot(store, scope, current, owner.api)
                mutableState.update { it.copy(offlineNotice = "تمّت مزامنة تغييرات المشاهدة.") }
            }
        }
    }

    private suspend fun syncWhenConnected(store: OfflineLibraryStore, scope: ViewerAccountScope, saved: SavedWork): Boolean {
        val transport = api?.takeIf { localScope() == scope } ?: return false
        return try {
            syncSavedSnapshot(store, scope, saved, transport)
            true
        } catch (failure: ViewerException) {
            if (failure.reason != ViewerError.Connection) throw failure
            false
        }
    }

    private suspend fun syncSavedSnapshot(
        store: OfflineLibraryStore, scope: ViewerAccountScope, saved: SavedWork, transport: ViewerApi,
    ) {
        if (saved.pending.isEmpty()) return
        val work = saved.work
        var fresh = transport.workViewerState(saved.entry.id)
        var current = saved
        for (change in saved.pending) {
            val target = LinkedTarget.from(work, change.baseline.installmentId, change.baseline.episodeId)
                ?: throw ViewerException(ViewerError.ProgressConflict)
            val baseline = fresh.unit(target) ?: throw ViewerException(ViewerError.ProgressConflict)
            if (!change.alreadyApplied(baseline)) {
                if (!change.sameRevision(baseline) || !baseline.isReleased) throw ViewerException(ViewerError.ProgressConflict)
                val sample = if (change.position != null && change.duration != null) {
                    PlaybackProgress.from(change.position.toDouble(), change.duration.toDouble())
                } else null
                fresh = transport.savePlaybackProgress(target, baseline, sample, watched = change.watched)
            }
            val next = current.copy(work = work, viewing = fresh,
                entry = current.entry.copy(authorizedUntil = offlineTime() + offlineAuthorizationSeconds),
                pending = current.pending.filterNot { it.matches(change.baseline) })
            store.write(scope, current, next)
            current = next
            publishSavedSnapshot(scope, next, synced = true)
        }
    }

    private fun publishSavedSnapshot(scope: ViewerAccountScope, saved: SavedWork, synced: Boolean = false) {
        if (localScope() != scope) return
        val entry = saved.entry.copy(pendingCount = saved.pending.size)
        mutableState.update { state ->
            state.copy(
                savedDetail = if (state.savedDetail?.entry?.id == entry.id) saved else state.savedDetail,
                work = if (synced && state.work?.id == entry.id) state.work.copy(viewing = saved.viewing) else state.work,
                deviceSaved = state.deviceSaved?.map { if (it.id == entry.id) entry else it },
                home = if (synced) null else state.home,
                personalResults = if (synced) emptyMap() else state.personalResults,
            )
        }
    }

    private suspend fun syncSavedIndex(store: OfflineLibraryStore, scope: ViewerAccountScope): List<SavedWorkEntry> {
        val transport = api ?: return store.list(scope)
        val entries = store.list(scope)
        val pending = entries.filter { (it.pendingCount ?: 0) > 0 }
        if (pending.isEmpty()) return entries
        deviceCheckpoint.withLock {
            for (entry in pending) {
                if (api !== transport || localScope() != scope) break
                val saved = store.load(scope, entry.id) ?: continue
                try {
                    syncSavedSnapshot(store, scope, saved, transport)
                } catch (failure: ViewerException) {
                    when (failure.reason) {
                        ViewerError.Connection, ViewerError.Expired -> break
                        ViewerError.ProgressConflict, ViewerError.Forbidden, ViewerError.NotFound -> continue
                        else -> throw failure
                    }
                }
            }
        }
        return store.list(scope)
    }

    fun discardOfflineWatch() {
        val store = offlineLibrary ?: return
        val scope = localScope() ?: return
        val saved = state.value.savedDetail ?: return
        if (state.value.busy || saved.pending.isEmpty()) return
        runRequest {
            val next = saved.copy(pending = emptyList())
            store.write(scope, saved, next)
            publishSavedSnapshot(scope, next)
            mutableState.update { it.copy(offlineNotice = null) }
        }
    }

    fun removeDeviceSaved(id: String = state.value.savedDetail?.entry?.id ?: "") {
        val store = offlineLibrary ?: return
        val scope = localScope() ?: return
        if (!isServerId(id) || state.value.busy) return
        runRequest {
            val saved = store.load(scope, id) ?: return@runRequest
            if (saved.pending.isNotEmpty()) throw ViewerException(ViewerError.OfflinePending)
            store.remove(scope, saved)
            val entries = store.list(scope).filter { !state.value.offlineOnly || it.availableOffline }
            mutableState.update { it.copy(savedDetail = it.savedDetail?.takeUnless { detail -> detail.entry.id == id },
                deviceSaved = entries, offlineNotice = null) }
        }
    }

    fun refreshDeviceDownloads() {
        val store = deviceDownloadStore ?: return
        val scope = localScope() ?: return
        runRequest {
            val records = store.list(scope).filter { !state.value.offlineOnly || it.availableOffline }
            val partials = store.partials(scope)
            mutableState.update { it.copy(deviceDownloads = records, partialDownloads = partials) }
        }
    }

    suspend fun inspectServerJobFiles(jobId: String): ServerFileLookup {
        val current = state.value
        val owner = session ?: throw ViewerException(ViewerError.Expired)
        val job = current.serverMediaJobs?.firstOrNull { it.id == jobId }
        if (!current.viewerIsAdmin || current.destination != ViewerDestination.ServerDownloads || job == null) {
            throw ViewerException(ViewerError.InvalidResponse)
        }
        val ids = job.fileResults().mapNotNull { it.id }.toSet()
        return if (ids.isEmpty()) ServerFileLookup(emptyMap(), complete = true) else owner.api.serverMediaFiles(ids)
    }

    fun openServerJobTarget(file: ServerFileRegistration) {
        openCatalogTarget(file.workId, file.installmentId, file.episodeId, requireInstallment = true)
    }

    fun manageServerJobFile(jobId: String, file: ServerFileRegistration, action: ServerFileAction) {
        val current = state.value
        val transport = api ?: return
        val job = current.serverMediaJobs?.firstOrNull { it.id == jobId }
        if (!current.viewerIsAdmin || current.busy || current.destination != ViewerDestination.ServerDownloads ||
            job?.fileResults()?.none { it.id == file.id } != false || !file.permits(action)
        ) return
        runRequest {
            val queuedId = transport.queueServerFileAction(file, action)
            mutableState.update { it.copy(serverFileActionReceipt = ServerFileActionReceipt(queuedId, action)) }
            val jobs = transport.serverMediaJobs()
            mutableState.update { it.copy(serverMediaJobs = jobs) }
        }
    }

    fun dismissServerFileActionReceipt() {
        mutableState.update { it.copy(serverFileActionReceipt = null) }
    }

    fun openQueuedServerFileJob(open: (String) -> Unit) {
        val current = state.value
        val transport = api ?: return
        val receipt = current.serverFileActionReceipt ?: return
        if (!current.viewerIsAdmin || current.busy || current.destination != ViewerDestination.ServerDownloads) return
        if (current.serverMediaJobs.orEmpty().any { it.id == receipt.jobId }) {
            open(receipt.jobId)
            dismissServerFileActionReceipt()
            return
        }
        runRequest {
            val job = transport.findServerMediaJob(receipt.jobId) ?: throw ViewerException(ViewerError.ServerJobNotFound)
            if (state.value.serverFileActionReceipt != receipt) return@runRequest
            mutableState.update { it.copy(serverMediaJobs = listOf(job) + it.serverMediaJobs.orEmpty(), serverFileActionReceipt = null) }
            open(job.id)
        }
    }

    fun controlServerJob(id: String, retry: Boolean) {
        val current = state.value
        val transport = api ?: return
        if (!current.viewerIsAdmin || current.busy || current.destination != ViewerDestination.ServerDownloads ||
            current.serverMediaJobs?.none { it.id == id } != false
        ) return
        runRequest {
            transport.controlMediaJob(id, retry)
            val jobs = transport.serverMediaJobs()
            mutableState.update { it.copy(serverMediaJobs = jobs) }
        }
    }

    fun previewServerDownload(installmentId: String, episodeId: String?, videoId: String) {
        val current = state.value
        val transport = api ?: return
        val work = current.work?.detail ?: return
        val target = LinkedTarget.from(work, installmentId, episodeId) ?: return
        if (!current.viewerIsAdmin || current.busy || !youtubeVideoId.matches(videoId)) return
        runRequest {
            val id = transport.previewServerDownload(videoId)
            mutableState.update { it.copy(serverDownloadPreview = ServerDownloadPreview(target, videoId, id), offlineNotice = null) }
            val jobs = transport.serverMediaJobs()
            mutableState.update { it.copy(serverMediaJobs = jobs) }
        }
    }

    fun refreshServerDownloadPreview() {
        val current = state.value
        val transport = api ?: return
        if (!current.viewerIsAdmin || current.busy || current.serverDownloadPreview == null) return
        runRequest {
            val jobs = transport.serverMediaJobs()
            mutableState.update { it.copy(serverMediaJobs = jobs) }
        }
    }

    fun queueServerDownload(preview: ServerDownloadPreview) {
        val current = state.value
        val transport = api ?: return
        if (!current.viewerIsAdmin || current.busy || current.work?.id != preview.target.workId ||
            current.serverDownloadPreview != preview || current.serverMediaJobs?.previewTitle(preview) == null
        ) return
        runRequest {
            val id = transport.queueServerDownload(preview.target, preview.videoId)
            mutableState.update { it.copy(serverDownloadPreview = null, offlineNotice = "أُضيف طلب التنزيل إلى عمليات الخادم.") }
            val jobs = transport.serverMediaJobs()
            if (jobs.any { it.id == id }) mutableState.update { it.copy(serverMediaJobs = jobs) }
        }
    }

    fun downloadVideo(workId: String, installmentId: String, episodeId: String?) {
        val current = state.value
        if (!canDownloadToDevice || current.busy || downloadRequest?.isActive == true ||
            current.downloadFor(workId, installmentId, episodeId) != null
        ) return
        val work = current.work?.detail?.takeIf { it.id == workId }
        if (work == null) {
            openCatalogTarget(workId, installmentId, episodeId, requireInstallment = true, download = true)
            return
        }
        val target = LinkedTarget.from(work, installmentId, episodeId) ?: return
        val choice = work.playbackChoice(installmentId, episodeId) ?: run {
            mutableState.update { it.copy(error = ViewerError.NoLinkedFile) }
            return
        }
        if (choice.linked) queueDeviceDownload(workId, installmentId, episodeId)
        else openTorrentDownloadSources(target)
    }

    val canRetryDeviceDownload get() = session != null && !state.value.busy && state.value.transfer?.running != true

    fun retryDeviceDownload() {
        val transfer = state.value.transfer?.takeUnless { it.running || it.error?.canRetryDownload == false } ?: return
        val retry = DownloadRequest(transfer.workId, transfer.installmentId, transfer.episodeId,
            linked = transfer.linked, downloadKey = transfer.downloadKey)
        startDeviceDownloads(listOf(retry) + remainingDownloads.drop(1))
    }

    fun cancelDeviceDownload() {
        downloadRequest?.cancel()
    }

    fun downloadTorrent(sourceId: String) {
        val picker = state.value.torrent?.takeIf { it.visible && it.downloading } ?: return
        val choice = picker.choices?.sources?.firstOrNull { it.id == sourceId } ?: return
        if (state.value.busy || downloadRequest?.isActive == true) return
        val key = choice.downloadKey ?: run {
            mutableState.update { it.copy(error = ViewerError.TorrentPlaybackDisabled) }
            return
        }
        mutableState.update { it.copy(torrent = picker.copy(selectedId = sourceId)) }
        queueDeviceDownload(picker.target.workId, picker.target.installmentId, picker.target.episodeId, sourceId, key)
    }

    fun reviewDeviceDownloadSource(transfer: DeviceDownloadStatus) {
        openCatalogTarget(transfer.workId, transfer.installmentId, transfer.episodeId, requireInstallment = true)
    }

    fun openSeasonDownload(work: WorkDetail, part: io.nahhasio.client.api.model.Installment) {
        val owner = session ?: return
        val scope = owner.accountScope ?: return
        val store = deviceDownloadStore ?: return
        if (!canDownloadToDevice || state.value.busy || state.value.work?.id != work.id) return
        val episodes = part.episodes.sortedBy { it.position }.map { SeasonDownloadEpisode(it) }
        if (episodes.isEmpty()) return
        val plan = SeasonDownloadPlan(work.id, part.id, part.displayTitle(), episodes, loading = true)
        mutableState.update { it.copy(seasonDownload = plan) }
        runRequest {
            try {
                val completed = store.list(scope)
                val partials = store.partials(scope)
                val media = owner.api.workMedia(work.id)
                val rows = episodes.map { row ->
                    val target = LinkedTarget.from(work, part.id, row.episode.id) ?: return@map row
                    val files = media.forTarget(target).filter { !it.sha256.isNullOrBlank() && it.size <= maximumDeviceVideo }
                    val onDevice = completed.firstOrNull { it.matches(target) }
                    val partial = partials.firstOrNull { it.record.matches(target) }
                    row.copy(
                        completed = onDevice, partial = partial,
                        linked = files.firstOrNull { it.id == partial?.record?.fileId } ?: files.firstOrNull(),
                        torrentAllowed = work.playbackPolicy?.value != "files-only",
                    )
                }
                val available = readDeviceIndex { store.availableBytes(scope) }
                updateSeason(plan) { it.copy(episodes = rows, availableBytes = available,
                    selected = rows.filter { row -> row.selectable }.map { row -> row.episode.id }.toSet()) }
            } catch (failure: ViewerException) {
                updateSeason(plan) { it.copy(error = failure.reason) }
            } finally {
                updateSeason(plan) { it.copy(loading = false) }
            }
        }
    }

    fun closeSeasonDownload() {
        if (state.value.seasonDownload?.loading == true) cancelRequest()
        mutableState.update { it.copy(seasonDownload = null) }
    }

    fun toggleSeasonEpisode(episodeId: String) {
        val plan = state.value.seasonDownload ?: return
        if (plan.loading || plan.episodes.none { it.episode.id == episodeId && it.selectable }) return
        updateSeason(plan) { it.copy(selected = if (episodeId in it.selected) it.selected - episodeId else it.selected + episodeId) }
    }

    fun chooseSeasonPack(key: String) {
        val plan = state.value.seasonDownload ?: return
        updateSeason(plan) { it.copy(packKey = key.ifEmpty { null }) }
    }

    fun findSeasonSources() {
        val transport = api ?: return
        val plan = state.value.seasonDownload ?: return
        val work = state.value.work?.detail?.takeIf { it.id == plan.workId } ?: return
        if (state.value.busy || plan.loading) return
        updateSeason(plan) { it.copy(loading = true, error = null) }
        runRequest {
            var error: ViewerError? = null
            try {
                val rows = plan.episodes.chunked(3).flatMap { batch ->
                    coroutineScope {
                        batch.map { row ->
                            async {
                                if (!row.torrentAllowed || row.completed != null) return@async row
                                val target = LinkedTarget.from(work, plan.installmentId, row.episode.id) ?: return@async row
                                try {
                                    row.copy(sources = transport.torrentSources(target, download = true).sources
                                        .filter { it.downloadKey != null })
                                } catch (failure: ViewerException) {
                                    if (failure.reason == ViewerError.Expired) throw failure
                                    error = failure.reason
                                    row
                                }
                            }
                        }.map { it.await() }
                    }
                }
                updateSeason(plan) { it.copy(episodes = rows, searched = true, error = error,
                    selected = it.selected.intersect(rows.filter { row -> row.hasSource }.map { row -> row.episode.id }.toSet()),
                    packKey = null) }
            } finally {
                updateSeason(plan) { it.copy(loading = false) }
            }
        }
    }

    fun startSeasonDownload() {
        val plan = state.value.seasonDownload ?: return
        if (plan.loading || state.value.busy || downloadRequest?.isActive == true || !plan.ready) return
        val requests = plan.selectedEpisodes.map { row ->
            val source = plan.sourceFor(row)
            DownloadRequest(plan.workId, plan.installmentId, row.episode.id,
                linked = source == null, sourceId = source?.id, downloadKey = source?.downloadKey ?: row.linked?.id)
        }
        closeSeasonDownload()
        startDeviceDownloads(requests)
    }

    private fun updateSeason(plan: SeasonDownloadPlan, change: (SeasonDownloadPlan) -> SeasonDownloadPlan) {
        mutableState.update { current ->
            val active = current.seasonDownload?.takeIf { it.workId == plan.workId && it.installmentId == plan.installmentId }
                ?: return@update current
            current.copy(seasonDownload = change(active))
        }
    }

    fun resumeDeviceDownload(partial: PartialDeviceDownload) {
        val record = partial.record
        queueDeviceDownload(record.workId, record.installmentId, record.episodeId,
            downloadKey = record.fileId, linked = !record.fromTorrent)
    }

    fun discardDevicePartial(partial: PartialDeviceDownload) {
        val store = deviceDownloadStore ?: return
        val scope = localScope() ?: return
        if (downloadRequest?.isActive == true || state.value.busy) return
        runRequest {
            store.discard(scope, partial.record)
            val remaining = store.partials(scope)
            mutableState.update { it.copy(partialDownloads = remaining,
                transfer = it.transfer?.takeUnless { status -> status.downloadKey == partial.record.fileId }) }
        }
    }

    private fun queueDeviceDownload(
        workId: String, installmentId: String, episodeId: String?, sourceId: String? = null,
        downloadKey: String? = null, linked: Boolean = sourceId == null && downloadKey == null,
    ) {
        if (!isServerId(workId)) return
        startDeviceDownloads(listOf(DownloadRequest(workId, installmentId, episodeId, linked, sourceId, downloadKey)))
    }

    private fun startDeviceDownloads(requests: List<DownloadRequest>) {
        val owner = session ?: return
        val scope = owner.accountScope ?: return
        val store = deviceDownloadStore ?: return
        if (downloadRequest?.isCompleted == false || requests.isEmpty()) return
        remainingDownloads = requests
        downloadRequest = viewModelScope.launch {
            val transport = owner.api
            var status = requests.first().status().copy(batchPosition = 1, batchSize = requests.size)
            val failures = mutableMapOf<ViewerError, Int>()
            mutableState.update { it.copy(transfer = status, offlineNotice = null) }
            try {
                val detail = transport.work(requests.first().workId)
                for ((index, request) in requests.withIndex()) {
                    remainingDownloads = requests.drop(index)
                    val target = LinkedTarget.from(detail, request.installmentId, request.episodeId)
                        ?: throw ViewerException(ViewerError.NoLinkedFile)
                    val part = detail.installments.first { it.id == target.installmentId }
                    val unit = part.episodes.firstOrNull { it.id == target.episodeId }
                    val title = listOfNotNull(detail.displayTitle(), unit?.displayTitle()).joinToString(" · ")
                    status = request.status().copy(title = title, batchPosition = index + 1, batchSize = requests.size)
                    mutableState.update { it.copy(transfer = status) }
                    if (store.list(scope).any { it.matches(target) }) continue
                    try {
                        val authorizedUntil = offlineTime() + offlineAuthorizationSeconds
                        if (request.linked) {
                            val files = transport.linkedFiles(target)
                            if (files.isEmpty()) throw ViewerException(ViewerError.NoLinkedFile)
                            val matching = files.filter { request.downloadKey == null || request.downloadKey == it.id }
                            if (matching.isEmpty()) throw ViewerException(ViewerError.SourceChanged)
                            val file = matching.firstOrNull { !it.sha256.isNullOrBlank() }
                                ?: throw ViewerException(ViewerError.DownloadUnverified)
                            val record = DeviceDownload(file.id, target.workId, target.installmentId, target.episodeId,
                                title, file.size, file.sha256?.lowercase(), authorizedUntil, workTitle = detail.displayTitle())
                            if (!record.isValid()) throw ViewerException(ViewerError.DownloadUnverified)
                            status = status.copy(downloadKey = file.id)
                            installDeviceDownload(owner, scope, store, record, status) { offset, receive ->
                                transport.transferLinkedFile(file, offset, receive)
                                if (transport.linkedFiles(target).none { it == file }) throw ViewerException(ViewerError.DownloadUnverified)
                            }
                        } else {
                            val key = request.downloadKey ?: throw ViewerException(ViewerError.SourceChanged)
                            suspend fun refreshSource(): String =
                                transport.torrentSources(target, download = true).sources
                                    .firstOrNull { it.downloadKey == key }?.id ?: throw ViewerException(ViewerError.SourceChanged)
                            val playback = try {
                                transport.prepareTorrent(target, request.sourceId ?: refreshSource(), download = true)
                            } catch (failure: ViewerException) {
                                if (failure.reason != ViewerError.SourceChanged || request.sourceId == null) throw failure
                                transport.prepareTorrent(target, refreshSource(), download = true)
                            }
                            try {
                                val record = DeviceDownload(key, target.workId, target.installmentId, target.episodeId,
                                    title, playback.size, null, authorizedUntil, fromTorrent = true, workTitle = detail.displayTitle())
                                if (!record.isValid(staging = true)) throw ViewerException(ViewerError.OfflineLimit)
                                installDeviceDownload(owner, scope, store, record, status) { offset, receive ->
                                    playback.transferTorrent(offset, receive)
                                }
                            } finally {
                                closeTorrent { playback.close() }
                            }
                        }
                    } catch (failure: ViewerException) {
                        if (requests.size == 1 || failure.reason in setOf(ViewerError.Expired, ViewerError.OfflineLimit,
                                ViewerError.DownloadBusy, ViewerError.Connection)) throw failure
                        failures[failure.reason] = (failures[failure.reason] ?: 0) + 1
                    }
                    val records = store.list(scope)
                    if (session === owner) mutableState.update { it.copy(deviceDownloads = records) }
                }
                if (session === owner) remainingDownloads = emptyList()
                if (session === owner) mutableState.update { it.copy(transfer = null,
                    offlineNotice = if (failures.isEmpty()) "التنزيل جاهز على هذا الجهاز."
                    else failures.entries.joinToString("\n") { (reason, count) -> "⁦$count⁩ — ${reason.downloadMessage()}" }) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = (state.value.transfer ?: status).copy(error = (error as? ViewerException)?.reason ?: ViewerError.DownloadFailed)
            } finally {
                withContext(NonCancellable) {
                    val partials = runCatching { store.partials(scope) }.getOrNull()
                    if (session === owner) mutableState.update {
                        it.copy(partialDownloads = partials ?: it.partialDownloads, transfer = it.transfer?.let { active ->
                            active.copy(running = false, error = status.error)
                        })
                    }
                }
            }
        }
    }

    private suspend fun installDeviceDownload(
        owner: ViewerSession, scope: ViewerAccountScope, store: DeviceDownloadStore,
        record: DeviceDownload, status: DeviceDownloadStatus, transfer: suspend (Long, (ByteArray) -> Unit) -> Unit,
    ) {
        mutableState.update { it.copy(transfer = status.copy(total = record.size)) }
        store.install(scope, record) { offset, receive ->
            var written = offset
            var lastPercent = written * 100 / record.size
            if (session === owner) mutableState.update { it.copy(transfer = status.copy(bytes = written, total = record.size)) }
            transfer(offset) { bytes ->
                receive(bytes)
                written += bytes.size
                val percent = written * 100 / record.size
                if (session === owner && percent != lastPercent) {
                    lastPercent = percent
                    mutableState.update { it.copy(transfer = status.copy(bytes = written, total = record.size)) }
                }
            }
        }
    }

    fun downloadStoragePath(record: DeviceDownload): String? {
        val scope = localScope() ?: return null
        if (record !in state.value.deviceDownloads.orEmpty()) return null
        return deviceDownloadStore?.storagePath(scope, record)
    }

    fun openDeviceDownload(record: DeviceDownload) {
        if (state.value.busy || state.value.playback != null || record !in state.value.deviceDownloads.orEmpty()) return
        runRequest { playDeviceFile(record) }
    }

    private suspend fun playDeviceFile(record: DeviceDownload, restart: Boolean = false) {
        val scope = localScope() ?: return
        val store = deviceDownloadStore ?: return
        val transport = api
        if (transport == null) {
            if (!record.availableOffline) throw ViewerException(ViewerError.OfflineExpired)
        } else {
            try {
                val work = transport.work(record.workId)
                val target = LinkedTarget.from(work, record.installmentId, record.episodeId)
                    ?: throw ViewerException(ViewerError.DownloadUnverified)
                if (record.fromTorrent) {
                    if (work.playbackPolicy?.value == "files-only") throw ViewerException(ViewerError.Forbidden)
                } else {
                    val file = transport.linkedFiles(target).find { it.id == record.fileId }
                    if (file?.sha256?.equals(record.sha256, ignoreCase = true) != true || file.size != record.size) {
                        throw ViewerException(ViewerError.DownloadUnverified)
                    }
                }
            } catch (failure: ViewerException) {
                if (failure.reason != ViewerError.Connection) throw failure
                if (!record.availableOffline) throw ViewerException(ViewerError.OfflineExpired)
            }
        }
        val playback = store.open(scope, record)
        val resume = if (restart) 0.0 else store.position(scope, record).takeIf { it > 0 }
            ?: player.positions[record.episodeId ?: record.installmentId] ?: 0.0
        if (localScope() != scope) return
        deviceSample = null
        deviceCheckpointAt = TimeSource.Monotonic.markNow()
        mutableState.update { it.copy(playback = playback, playbackStart = resume,
            playbackProvider = null, activeDeviceDownload = record, torrent = null) }
    }

    fun removeDeviceDownload(record: DeviceDownload) {
        val scope = localScope() ?: return
        val store = deviceDownloadStore ?: return
        if (state.value.destination !in setOf(ViewerDestination.Downloads, ViewerDestination.DeviceDownloads) || state.value.busy ||
            record !in state.value.deviceDownloads.orEmpty()
        ) return
        runRequest {
            store.remove(scope, record)
            mutableState.update { it.copy(deviceDownloads = it.deviceDownloads.orEmpty() - record) }
        }
    }

    private fun persistDevicePlayback(record: DeviceDownload, sample: PlaybackProgress) {
        val scope = localScope() ?: return
        val store = deviceDownloadStore ?: return
        viewModelScope.launch {
            try {
                deviceCheckpoint.withLock {
                    store.checkpoint(scope, record, sample)
                    val library = offlineLibrary ?: return@withLock
                    val saved = library.load(scope, record.workId) ?: return@withLock
                    val target = LinkedTarget.from(saved.work, record.installmentId, record.episodeId) ?: return@withLock
                    val unit = saved.viewing.unit(target) ?: return@withLock
                    val change = OfflineWatchChange(unit, position = sample.position, duration = sample.duration)
                    val next = saved.withChange(change)
                    library.write(scope, saved, next)
                    try {
                        if (!syncWhenConnected(library, scope, next)) publishSavedSnapshot(scope, next)
                    } catch (failure: ViewerException) {
                        publishSavedSnapshot(scope, library.load(scope, record.workId) ?: next)
                        throw failure
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (localScope() == scope) mutableState.update { it.copy(progressNotice = ViewerError.ProgressUnsaved) }
            }
        }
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


    fun cachedPlanetCover(slug: String, artworkId: String?): ImageBitmap? =
        session?.planetCovers?.get(slug to artworkId)

    suspend fun loadPlanetCover(
        slug: String, artworkId: String?, allowFallback: Boolean, decodeImage: (ByteArray) -> ImageBitmap?,
    ): ImageBitmap? {
        val owner = session ?: return null
        val key = slug to artworkId
        owner.planetCovers[key]?.let { return it }

        suspend fun decode(id: String): ImageBitmap? {
            val bytes = owner.api.artwork(id, 640) ?: return null
            return withContext(Dispatchers.Default) { decodeImage(bytes) }
        }

        var image = artworkId?.let { decode(it) }
        if (image == null && allowFallback) {
            val filter = BrowseFacet("planets", include = listOf(slug))
            val options = BrowseOptions(filters = BrowseFilters(facets = listOf(filter)))
            val works = try {
                owner.api.browse("", 1, options, pageSize = 6).items.map { it.work }
            } catch (_: ViewerException) {
                return null
            }
            val candidates = (works.mapNotNull { it.banner?.id } + works.mapNotNull { it.poster?.id }).distinct()
            for (id in candidates) {
                if (id == artworkId) continue
                image = decode(id)
                if (image != null) break
            }
        }
        if (session !== owner) return null
        if (image != null) {
            val cache = owner.planetCovers
            cache[key] = image
            if (cache.size > 24) cache.remove(cache.keys.first())
        }
        return image
    }

    suspend fun loadContextPlanets() {
        api?.let { loadPlanets(it) }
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
        val current = state.value
        if (current.destination != ViewerDestination.Episodes || current.work != null ||
            current.episodes.results?.items?.contains(item) != true) return
        setWatched(item.work.id, item.installmentId, !item.isPlayed, item.episodeId)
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
        val current = state.value
        if (current.work != null) return
        when (current.destination) {
            ViewerDestination.Home -> runRequest { loadHome(transport) }
            ViewerDestination.Library -> runRequest { loadLibraryOverview(transport) }
            ViewerDestination.Watch -> runRequest { loadHomeFeed(transport) }
            else -> Unit
        }
    }

    private suspend fun loadHomeFeed(transport: ViewerApi) {
        val feed = transport.home()
        mutableState.update { it.copy(home = feed) }
    }

    private suspend fun loadLibraryOverview(transport: ViewerApi) {
        if (state.value.home == null) loadHomeFeed(transport)
        val owner = session ?: return
        if (owner.api === transport && owner.accountScope != null && PersonalSection.Favorites !in state.value.personalResults) {
            readPersonal(owner, PersonalSection.Favorites, 1)
        }
    }

    private suspend fun loadHome(transport: ViewerApi) {
        loadHomeFeed(transport)
        val releases = transport.browse("", 1, homeReleaseOptions).items.take(12)
        mutableState.update { it.copy(homeReleases = releases) }
    }

    fun browseHomeReleases() = openBrowsePreset(homeReleaseOptions)

    suspend fun loadHomeDirectories() {
        val transport = api ?: return
        try {
            loadPlanets(transport)
        } catch (_: ViewerException) {
            // Directory previews are optional; the full destination retains its retry flow.
        }
        try {
            if (api === transport) loadEntityFacets(transport, includeHidden = false)
        } catch (_: ViewerException) {
            // Keep the Home feed usable when directory data is unavailable.
        }
        if (api === transport && state.value.awards.result == null) {
            try {
                val awards = transport.awards(null, null, 1)
                if (api === transport) mutableState.update {
                    if (it.destination == ViewerDestination.Home && it.awards.result == null) {
                        it.copy(awards = AwardsDirectoryState(1, awards))
                    } else it
                }
            } catch (_: ViewerException) {
                // A failed shelf does not block the rest of Home.
            }
        }
    }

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
        if (state.value.destination !in setOf(ViewerDestination.Home, ViewerDestination.Library) || state.value.work != null) return
        if (!isServerId(item.work.id) || !isServerId(item.installmentId) ||
            (item.episodeId != null && !isServerId(item.episodeId))) return
        setWatched(item.work.id, item.installmentId, !item.isPlayed, item.episodeId)
    }

    fun browse(query: String, page: Int = 1, options: BrowseOptions = state.value.browse.options) {
        val transport = api ?: return
        if (page < 1 || state.value.work != null) return
        val boundedQuery = query.trim().take(100)
        readBrowse(transport, boundedQuery, page, options)
    }

    fun loadMoreBrowse() {
        val current = state.value
        val transport = api ?: return
        val page = current.browse.page ?: return
        if (current.busy || current.work != null || page.page.toLong() * page.pageSize >= page.total) return
        runRequest {
            val next = transport.browse(current.browse.query, page.page + 1, current.browse.options)
            mutableState.update {
                if (it.browse != current.browse) it
                else it.copy(browse = it.browse.copy(page = next.copy(items = (page.items + next.items).distinctBy { row -> row.browseKey })))
            }
        }
    }

    private fun readBrowse(transport: ViewerApi, query: String, page: Int, options: BrowseOptions, refreshLoaded: Boolean = false) {
        runRequest {
            val first = transport.browse(query, if (refreshLoaded) 1 else page, options)
            var latest = first
            val entries = first.items.toMutableList()
            while (refreshLoaded && latest.page < page && latest.page.toLong() * latest.pageSize < latest.total) {
                latest = transport.browse(query, latest.page + 1, options)
                entries.addAll(latest.items)
            }
            val refreshed = latest.copy(items = entries.distinctBy { it.browseKey })
            mutableState.update { it.copy(browse = BrowseState(query, refreshed, options)) }
        }
    }

    suspend fun browseFacets(options: BrowseOptions) = api?.facets(options)

    suspend fun previewBrowse(query: String, options: BrowseOptions): Int? =
        api?.browse(query.trim().take(searchQueryLimit), page = 1, options = options, pageSize = 1)?.total

    fun changeClips(category: ClipCategory, query: String, page: Int = 1) {
        val current = state.value
        if (current.route != ViewerRoute.Page(ViewerDestination.Trailers) || current.work != null ||
            current.busy || page !in 1..discoveryPageLimit
        ) return
        loadClips(ClipsState(category, query.trim().take(200), page))
    }

    private fun loadClips(selection: ClipsState) {
        val transport = api ?: return
        mutableState.update { it.copy(clips = selection) }
        runRequest {
            val result = transport.clips(selection)
            mutableState.update { it.copy(clips = selection.copy(result = result)) }
        }
    }

    fun openWorkClips(work: WorkDetail) {
        val route = ViewerRoute.Detail.of(ViewerDetail.WorkClips, work.id, work.titleAr ?: work.canonicalTitle) ?: return
        mutableState.update { it.copy(clipWork = work) }
        navigate(route)
    }

    fun changeAwardsPage(page: Int) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Awards || current.work != null || current.busy || page !in 1..discoveryPageLimit) return
        val route = current.route as? ViewerRoute.Detail
        if (route == null) loadAwards(transport, page)
        else {
            val archive = current.awardArchive?.takeIf { it.slug == route.id } ?: AwardArchiveState(route.id)
            loadAwardArchive(transport, archive.copy(page = page))
        }
    }

    fun changeAwardYear(year: String) {
        val transport = api ?: return
        val current = state.value
        val route = current.route as? ViewerRoute.Detail ?: return
        val archive = current.awardArchive?.takeIf { it.slug == route.id } ?: return
        if (current.work != null || current.busy || year !in archive.program?.years.orEmpty()) return
        loadAwardArchive(transport, archive.copy(year = year, page = 1))
    }

    private fun loadAwards(transport: ViewerApi, page: Int) = runRequest {
        val result = transport.awards(null, null, page)
        mutableState.update { it.copy(awards = AwardsDirectoryState(page, result)) }
    }

    private fun loadAwardArchive(transport: ViewerApi, archive: AwardArchiveState) = runRequest {
        val program = transport.awards(archive.slug, archive.year, archive.page).programs.singleOrNull()
        val year = program?.selectedYear
        val columns = if (program == null || year == null) emptyList() else coroutineScope {
            val index = program.years.indexOf(year).coerceAtLeast(0)
            val olderYears = program.years.drop(index + 1).take(awardYearWindowSize - 1)
            val olderColumns = olderYears.map { olderYear ->
                async { loadAwardYearColumn(transport, archive.slug, AwardYearColumn(olderYear)) }
            }
            listOf(AwardYearColumn(year, program.propertyEntries, program.totalEntries, archive.page)) +
                olderColumns.map { it.await() }
        }
        mutableState.update { it.copy(awardArchive = archive.copy(year = year, program = program, ready = true, columns = columns)) }
    }

    fun moreAwardEntries(year: String) {
        val transport = api ?: return
        val current = state.value
        val route = current.route as? ViewerRoute.Detail ?: return
        val archive = current.awardArchive?.takeIf { it.slug == route.id } ?: return
        val column = archive.columns.firstOrNull { it.year == year } ?: return
        if (current.busy || current.work != null || (!column.hasMore && column.error == null)) return
        runRequest {
            val loaded = loadAwardYearColumn(transport, archive.slug, column)
            val columns = archive.columns.map { if (it.year == year) loaded else it }
            mutableState.update { it.copy(awardArchive = archive.copy(columns = columns)) }
        }
    }

    private suspend fun loadAwardYearColumn(transport: ViewerApi, slug: String, column: AwardYearColumn): AwardYearColumn = try {
        val page = column.page + 1
        val program = transport.awards(slug, column.year, page).programs.singleOrNull()?.takeIf { it.selectedYear == column.year }
            ?: throw ViewerException(ViewerError.InvalidResponse)
        column.copy(entries = (column.entries + program.propertyEntries).distinctBy { it.id },
            total = program.totalEntries, page = page, error = null)
    } catch (failure: ViewerException) {
        if (failure.reason == ViewerError.Expired) throw failure
        column.copy(error = failure.reason)
    }

    private suspend fun loadOwnProfile(transport: ViewerApi) {
        val profile = transport.ownProfile()
        if (!profile.accountId.equals(state.value.viewerAccountId, ignoreCase = true)) throw ViewerException(ViewerError.InvalidResponse)
        if (api === transport) mutableState.update { it.copy(ownProfile = profile) }
    }

    fun refreshOwnProfile() {
        val transport = api ?: return
        if (state.value.busy) return
        runRequest { loadOwnProfile(transport) }
    }

    fun beginAccountEdit() {
        if (!state.value.busy) mutableState.update { it.copy(error = null, accountNotice = null) }
    }

    fun saveOwnProfile(name: String, bio: String, avatar: ProfileUpdate.AvatarKey, revision: String) {
        val profile = state.value.ownProfile ?: return
        if (profile.updatedAt != revision || name.isBlank() || name.length > 80 || bio.length > 500) return
        writeAccount {
            val saved = updateProfile(ProfileUpdate(name.trim(), bio.trim(), avatar, revision))
            if (api !== this) return@writeAccount
            if (!saved.accountId.equals(profile.accountId, ignoreCase = true)) throw ViewerException(ViewerError.InvalidResponse)
            mutableState.update {
                val public = it.publicProfile
                val updated = public?.takeIf { item -> item.id.equals(saved.accountId, ignoreCase = true) }
                    ?.copy(name = saved.name, bio = saved.bio, avatarKey = saved.avatarKey) ?: public
                it.copy(ownProfile = saved, viewerName = saved.name, publicProfile = updated, accountNotice = profileSavedNotice)
            }
        }
    }

    fun changePassword(current: String, replacement: String) {
        if (current.isBlank() || current.length > 128 || replacement.length !in 6..128) return
        writeAccount {
            updatePassword(PasswordUpdate(current, replacement))
            if (api === this) mutableState.update { it.copy(accountNotice = passwordChangedNotice) }
        }
    }

    suspend fun avatar(key: String) = api?.avatar(key)

    private fun writeAccount(write: suspend ViewerApi.() -> Unit) {
        val owner = session ?: return
        if (state.value.busy) return
        mutableState.update { it.copy(mutating = true, error = null, accountNotice = null) }
        mutation = viewModelScope.launch {
            try {
                owner.api.write()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (session === owner) reportRequestError(error)
            } finally {
                if (session === owner) mutableState.update { it.copy(mutating = false) }
            }
        }
    }

    fun selectPersonalSection(section: PersonalSection) {
        val current = state.value
        if (current.work != null || current.destination != section.group || current.personalSection == section) return
        cancelRequest()
        mutableState.update { it.copy(personalSelections = it.personalSelections + (section.group to section), error = null) }
        if (section !in current.personalResults) loadPersonal(section, 1)
    }

    fun refreshPersonal() {
        val current = state.value
        val section = current.personalSection ?: return
        if (current.work != null || current.busy) return
        mutableState.update { it.copy(personalResults = it.personalResults - section) }
        loadPersonal(section, 1)
    }

    fun loadMorePersonal() {
        val current = state.value
        val section = current.personalSection ?: return
        if (current.work != null) return
        val results = current.personalResults[section]
        val page = if (results == null) 1 else results.nextPage ?: return
        loadPersonal(section, page)
    }

    private fun loadPersonal(section: PersonalSection, page: Int) {
        val owner = session ?: return
        runRequest { readPersonal(owner, section, page) }
    }

    private suspend fun readPersonal(owner: ViewerSession, section: PersonalSection, page: Int) {
        val account = owner.accountScope?.accountId ?: throw ViewerException(ViewerError.InvalidResponse)
        val result = owner.api.profileEntries(account, section.section, page)
        if (session !== owner) return
        mutableState.update {
            val previous = it.personalResults[section]?.items.orEmpty().takeIf { page > 1 }.orEmpty()
            val loaded = DiscoveryResults.page(result.items, result.total, page, result.pageSize, { it.id }, previous)
            it.copy(personalResults = it.personalResults + (section to loaded))
        }
    }

    fun changeSearch(selection: SearchSelection) {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Search || current.work != null) return
        val next = selection.copy(text = selection.text.take(searchQueryLimit),
            includeHidden = selection.includeHidden && current.viewerIsAdmin)
        if (current.search.selection == next) return
        cancelRequest()
        mutableState.update { it.copy(search = SearchState(selection = next), error = null) }
        if (next.query.isNotEmpty()) loadSearch(transport, debounce = true)
    }

    fun moreSearchLinks(section: SearchScope) {
        if (state.value.destination != ViewerDestination.Search || state.value.work != null) return
        mutableState.update {
            val search = it.search
            val limit = minOf(search.limit(section) + browsePageSize, search.links[section].orEmpty().size)
            it.copy(search = search.copy(limits = search.limits + (section to limit)))
        }
    }

    fun moreSearchWorks() {
        val transport = api ?: return
        val current = state.value
        if (current.destination != ViewerDestination.Search || current.work != null) return
        val search = current.search
        if (!search.loaded) {
            if (search.selection.query.isNotEmpty()) loadSearch(transport)
            return
        }
        val nextPage = search.works?.nextPage ?: return
        runRequest {
            val works = searchWorks(transport, search.selection, nextPage, search.works.items)
            mutableState.update { it.copy(search = it.search.copy(works = works)) }
        }
    }

    private fun loadSearch(transport: ViewerApi, debounce: Boolean = false) {
        val selection = state.value.search.selection
        runRequest {
            if (debounce) delay(220)
            val works = if (selection.scope.searchesWorks) searchWorks(transport, selection, 1) else null
            val links = buildMap {
                if (selection.scope.searchesEntities) putAll(searchEntities(transport, selection))
                if (selection.includes(SearchScope.Pages)) {
                    val tokens = selection.query.directoryTokens()
                    put(SearchScope.Pages, ViewerDestination.entries.filter { page ->
                        val words = page.label.directoryTokens()
                        val available = when (page) {
                            ViewerDestination.Search, ViewerDestination.DeviceDownloads -> false
                            ViewerDestination.DeviceSaved -> canSaveOffline
                            ViewerDestination.Downloads -> canDownloadToDevice || state.value.viewerIsAdmin
                            ViewerDestination.ServerDownloads, ViewerDestination.Admin -> state.value.viewerIsAdmin
                            else -> true
                        }
                        available && !page.upcoming && tokens.isNotEmpty() &&
                            tokens.all { token -> words.any { token in it } }
                    }.map { SearchLink(ViewerRoute.Page(it), it.label) })
                }
            }
            mutableState.update { it.copy(search = it.search.copy(works = works, links = links, loaded = true)) }
        }
    }

    private suspend fun searchWorks(
        transport: ViewerApi, selection: SearchSelection, page: Int, previous: List<CatalogEntry> = emptyList(),
    ): DiscoveryResults<CatalogEntry> {
        val options = BrowseOptions(sort = BrowseSort.Title, publicOnly = !selection.includeHidden,
            filters = selection.scope.workFilters())
        val result = transport.browse(selection.query, page, options, includeHidden = selection.includeHidden, includeMatchedAlias = true)
        return DiscoveryResults.page(result.items, result.total, page, result.pageSize, { it.work.id }, previous)
    }

    private suspend fun searchEntities(transport: ViewerApi, selection: SearchSelection): Map<SearchScope, List<SearchLink>> {
        loadEntityFacets(transport, selection.includeHidden)
        val current = state.value
        val options = DirectoryOptions(query = selection.query)
        return buildMap {
            for ((scope, directory) in listOf(SearchScope.People to EntityDirectory.People, SearchScope.Studios to EntityDirectory.Studios)) {
                if (!selection.includes(scope)) continue
                put(scope, current.entities(directory, selection.includeHidden).matchingEntities(options).distinctBy { it.value }.mapNotNull { item ->
                    ViewerRoute.Detail.of(directory.detail, item.value, item.label)?.let { SearchLink(it, item.label, artworkId = item.artworkId, workCount = item.count) }
                })
            }
            if (selection.includes(SearchScope.Planets)) {
                // The directory includes all active planets. Search only planets attached to works
                // in the account's scoped facets, then resolve their slugs to stable route IDs.
                val facets = current.entityFacets[selection.includeHidden]?.groups
                val allowed = facets?.firstOrNull { it.key == "planets" }?.options.orEmpty()
                    .matchingEntities(options).map { it.value }.toSet()
                if (allowed.isNotEmpty()) put(SearchScope.Planets, loadPlanets(transport).filter { it.slug in allowed }.mapNotNull { planet ->
                    ViewerRoute.Detail.of(ViewerDetail.Planet, planet.id, planet.nameAr)?.let { SearchLink(it, planet.nameAr, planet = planet) }
                })
            }
        }
    }

    fun openWork(id: String, installmentId: String? = null, showReleases: Boolean = false) =
        openCatalogTarget(id, installmentId, showReleases = showReleases)

    suspend fun featuredWatchLabel(id: String): String? {
        val transport = api ?: return null
        return try {
            val detail = transport.work(id)
            val viewing = transport.workViewerState(id)
            detail.nextWatchChoice(viewing, state.value.deviceDownloads.orEmpty())?.label.takeIf { api === transport }
        } catch (_: ViewerException) {
            null
        }
    }

    fun watchFeatured(id: String) = openCatalogTarget(id, null, watch = true)

    fun openViewingItem(item: HomeViewingItem, resume: Boolean, watch: Boolean = false) =
        openCatalogTarget(item.work.id, item.installmentId, item.episodeId,
            startAt = if (resume) item.positionSeconds.coerceAtLeast(0) else 0,
            watch = watch, requireInstallment = true,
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
        showReleases: Boolean = false, startAt: Int = 0, watch: Boolean = false,
        backFromEpisodeTo: ViewerDestination? = null, requireInstallment: Boolean = false, download: Boolean = false,
    ) {
        val transport = api ?: return
        if (!isServerId(id) || (installmentId != null && !isServerId(installmentId)) ||
            (episodeId != null && (installmentId == null || !isServerId(episodeId))) || state.value.busy
        ) return
        player.positions.clear()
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
                player.positions[episode?.id ?: part.id] = startAt.toDouble()
            }
            mutableState.update {
                it.copy(work = WorkRoute(id, detail, episode = episode, installmentId = part?.id, showReleases = showReleases,
                    backFromEpisodeTo = backFromEpisodeTo))
            }
            if (download && part != null) {
                val target = LinkedTarget.from(detail, part.id, episode?.id) ?: return@runRequest
                val choice = detail.playbackChoice(part.id, episode?.id) ?: return@runRequest
                if (choice.linked) queueDeviceDownload(id, part.id, episode?.id)
                else loadTorrentPicker(transport, TorrentPicker(target, downloading = true))
            }
            if (watch) {
                val viewing = try {
                    transport.workViewerState(id)
                } catch (failure: ViewerException) {
                    if (failure.reason == ViewerError.Expired) throw failure
                    null
                }
                val downloads = state.value.deviceDownloads.orEmpty()
                val choice = if (part == null) detail.nextWatchChoice(viewing, downloads) else {
                    val unit = viewing?.units?.firstOrNull { it.installmentId == part.id && it.episodeId == episode?.id }
                    detail.playbackChoice(part.id, episode?.id, downloads)?.withProgress(unit)
                }
                mutableState.update { it.copy(work = it.work?.copy(viewing = viewing)) }
                if (choice != null) {
                    val route = checkNotNull(state.value.work)
                    playChoice(route, choice, forceSources = false, restart = choice.restart, inlineEpisode = false)
                }
            }
        }
    }

    suspend fun browseWatchChange(entry: CatalogEntry, title: String): WorkWatchChange? {
        val transport = api ?: return null
        val detail = transport.work(entry.work.id)
        val viewing = transport.workViewerState(entry.work.id)
        return WorkWatchChange(title, entry.watchState != "watched", entry.installment?.id)
            .withScope(detail, viewing).takeIf { api === transport }
    }

    fun setBrowseWatched(entry: CatalogEntry) {
        val current = state.value.browse
        if (state.value.work != null || !isServerId(entry.work.id)) return
        val eligible = when (state.value.destination) {
            ViewerDestination.Home -> state.value.homeReleases.any { it.browseKey == entry.browseKey }
            ViewerDestination.Browse -> current.page?.items?.any { it.browseKey == entry.browseKey } == true
            ViewerDestination.Search -> state.value.search.works?.items?.any { it.browseKey == entry.browseKey } == true
            else -> false
        }
        if (eligible) setWatched(entry.work.id, entry.installment?.id, entry.watchState != "watched")
    }

    fun openEpisode(id: String) {
        val current = state.value.work ?: return
        val part = current.detail?.installments?.firstOrNull { part -> part.episodes.any { it.id == id } } ?: return
        val episode = part.episodes.first { it.id == id }
        if (state.value.busy || state.value.playback != null) return
        mutableState.update { it.copy(work = current.copy(episode = episode, installmentId = part.id, inlineEpisode = false), torrent = null, error = null) }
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
        val route = state.value.work ?: return
        if (route.viewing == null) return
        if (installmentId != null && route.viewing.units.none {
            it.installmentId == installmentId && (episodeId == null || it.episodeId == episodeId) && it.isReleased
        }) return
        setWatched(route.id, installmentId, watched, episodeId)
    }

    private fun setWatched(workId: String, installmentId: String?, watched: Boolean, episodeId: String? = null) {
        mutateWorkState(workId) { tracking.set(workId, installmentId, watched, episodeId) }
    }

    fun toggleWorkFavorite() {
        val viewing = state.value.work?.viewing ?: return
        mutateWorkState(viewing.workId) { api.setFavorite(viewing.workId, !viewing.isFavorite) }
    }

    fun removePersonalFavorite(workId: String) {
        if (state.value.personalSection != PersonalSection.Favorites || state.value.work != null || !isServerId(workId)) return
        mutateWorkState(workId) { api.setFavorite(workId, false) }
    }

    fun loadDiscussion(workId: String, page: Int = 1) {
        if (state.value.work?.id != workId || page !in 1..discoveryPageLimit) return
        val previous = state.value.discussion?.takeIf { it.workId == workId } ?: DiscussionState(workId)
        if (previous.saving) return
        runDiscussion(workId, previous.copy(loading = true, error = null)) { transport ->
            val result = transport.discussion(workId, page)
            previous.copy(result = result, error = null)
        }
    }

    fun setDiscussionDraft(workId: String, draft: DiscussionDraft?) {
        updateDiscussion(workId) { if (it.loading || it.saving) it else it.copy(draft = draft) }
    }

    fun saveDiscussion(workId: String, mutation: io.nahhasio.client.api.model.CommentMutation) {
        val previous = state.value.discussion?.takeIf { it.workId == workId } ?: return
        if (state.value.work?.id != workId || previous.loading || previous.saving) return
        runDiscussion(workId, previous.copy(saving = true, error = null)) { transport ->
            transport.changeDiscussion(workId, mutation)
            val isDelete = mutation.action == io.nahhasio.client.api.model.CommentMutation.Action.delete
            val draft = if (isDelete && previous.draft?.commentId != mutation.commentId) previous.draft else null
            if (api === transport) updateDiscussion(workId) { it.copy(draft = draft, result = null) }
            previous.copy(result = transport.discussion(workId, 1), draft = draft, error = null)
        }
    }

    private fun updateDiscussion(workId: String, change: (DiscussionState) -> DiscussionState) {
        mutableState.update { current ->
            val discussion = current.discussion?.takeIf { it.workId == workId } ?: return@update current
            current.copy(discussion = change(discussion))
        }
    }

    private fun runDiscussion(
        workId: String,
        pending: DiscussionState,
        operation: suspend (ViewerApi) -> DiscussionState,
    ) {
        val owner = api ?: return
        if (discussionRequest?.isActive == true && state.value.discussion?.saving == true) return
        discussionRequest?.cancel()
        mutableState.update { it.copy(discussion = pending) }
        discussionRequest = viewModelScope.launch {
            try {
                val resolved = operation(owner)
                if (api === owner) updateDiscussion(workId) { resolved.copy(loading = false, saving = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = (error as? ViewerException)?.reason ?: ViewerError.Connection
                if (api === owner) updateDiscussion(workId) { it.copy(loading = false, saving = false, error = reason) }
            }
        }
    }

    suspend fun personalWatchDetails(workId: String): Pair<WorkDetail, WorkViewerState> {
        val owner = session ?: throw ViewerException(ViewerError.Expired)
        val work = owner.api.work(workId)
        val viewing = owner.tracking.state(workId)
        if (session !== owner) throw ViewerException(ViewerError.Expired)
        return work to viewing
    }

    fun openPersonalWatchUnit(detail: WorkDetail, unit: io.nahhasio.client.api.model.ViewerUnitState) {
        val target = LinkedTarget.from(detail, unit.installmentId, unit.episodeId) ?: return
        val current = state.value
        openCatalogTarget(target.workId, target.installmentId, target.episodeId,
            startAt = unit.positionSeconds.takeUnless { unit.isPlayed } ?: 0,
            backFromEpisodeTo = current.destination, requireInstallment = true)
    }

    fun editPersonalWatch(
        detail: WorkDetail, unit: io.nahhasio.client.api.model.ViewerUnitState, clear: Boolean, saved: (WorkViewerState) -> Unit,
    ) {
        if (state.value.work != null || state.value.destination !in listOf(ViewerDestination.History, ViewerDestination.Profile)) return
        val target = LinkedTarget.from(detail, unit.installmentId, unit.episodeId) ?: return
        if (!unit.isReleased) return
        val reset = PlaybackProgress.reset(unit.durationSeconds).takeIf { clear }
        mutateWorkState(detail.id, saved) { api.savePlaybackProgress(target, unit, reset, watched = !clear && !unit.isPlayed) }
    }

    // Navigation cancels reads, not a write already sent to the server.
    private fun mutateWorkState(
        workId: String, saved: (WorkViewerState) -> Unit = {}, write: suspend ViewerSession.() -> WorkViewerState,
    ) {
        val owner = session ?: return
        if (mutation?.isActive == true || state.value.reading) return
        mutableState.update { it.copy(mutating = true, error = null) }
        mutation = viewModelScope.launch {
            try {
                val viewing = owner.write()
                // Wait for any navigational read already underway before publishing invalidation.
                while (session === owner) {
                    val read = request?.takeIf { it.isActive } ?: break
                    read.join()
                }
                if (session !== owner) return@launch
                val current = state.value
                val page = current.browse.page?.page ?: 1
                mutableState.update {
                    it.copy(
                        work = it.work?.let { route -> if (route.id == workId) route.copy(viewing = viewing) else route },
                        home = null, episodes = it.episodes.copy(results = null), browse = it.browse.copy(page = null),
                        profileActivity = null,
                        personalResults = it.personalResults - setOf(PersonalSection.Favorites, PersonalSection.Watching, PersonalSection.Watched),
                        search = it.search.copy(works = it.search.works?.let { result ->
                            val summary = viewing.summary
                            result.copy(items = result.items.map { entry ->
                                if (entry.work.id == workId) entry.copy(watchState = summary.watchState.value,
                                    watchProgress = CatalogEntryWatchProgress(summary.releasedUnits, summary.watchedReleasedUnits))
                                else entry
                            })
                        }),
                        history = it.history.map { location ->
                            location.copy(work = location.work?.let { route ->
                                if (route.id == workId) route.copy(viewing = viewing) else route
                            })
                        },
                    )
                }
                saved(viewing)
                if (current.work == null && current.destination == ViewerDestination.Browse) {
                    readBrowse(owner.api, current.browse.query, page, current.browse.options, refreshLoaded = true)
                } else if (current.work == null) {
                    loadDestination(owner.api)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (session === owner) reportRequestError(error)
            } finally {
                if (session === owner) mutableState.update { it.copy(mutating = false) }
            }
        }
    }

    suspend fun workRecommendations(id: String) = api?.recommendations(id)

    fun playerSubtitleContext(playback: ServerPlayback): PlayerSubtitleContext? {
        val current = state.value
        if (playback !== current.playback) return null
        val owner = session
        val scope = localScope() ?: return null
        val detail = current.work?.detail
        val part = detail?.installments?.firstOrNull { it.id == current.work.installmentId }
        val episode = current.work?.episode
        val download = current.activeDeviceDownload
        if (part == null && download == null) return null
        val workId = detail?.id ?: download?.workId ?: return null
        val installmentId = part?.id ?: download?.installmentId ?: return null
        val episodeId = episode?.id ?: download?.episodeId
        val key = "${scope.serverId}-${scope.accountId}-$workId-$installmentId-${episodeId ?: "film"}"
        val title = detail?.canonicalTitle ?: (download?.title ?: return null)
        if (owner == null || detail == null) return PlayerSubtitleContext(key, title)
        val providerId = part?.externalIds
        fun checkOwner() {
            if (session !== owner || state.value.playback !== playback) throw ViewerException(ViewerError.Expired)
        }
        return PlayerSubtitleContext(key, title, lookup = { provider, query, language, page ->
            checkOwner()
            val sameTitle = query == title
            owner.api.findSubtitles(provider, SubtitleQuery(query, language.wire, page,
                year = detail.releaseYear.takeIf { sameTitle && episode == null },
                episode = episode?.number?.toIntOrNull()?.takeIf { sameTitle && it in 0..10000 },
                imdbId = (if (episode == null) providerId?.imdbId ?: detail.externalIds.imdbId else detail.externalIds.imdbId)
                    ?.takeIf { sameTitle && (episode == null || provider == SubtitleProvider.SubDl) },
                tmdbId = (if (episode == null) providerId?.tmdbId ?: detail.externalIds.tmdbId else detail.externalIds.tmdbId)
                    ?.takeIf { sameTitle && (episode == null || provider == SubtitleProvider.SubDl) },
            )).also { checkOwner() }
        }, download = { provider, choice ->
            checkOwner()
            owner.api.fetchSubtitle(provider, choice).also { checkOwner() }
        })
    }

    fun playWork(installmentId: String, episodeId: String?, restart: Boolean = false) {
        startWorkPlayback(installmentId, episodeId, forceSources = false, restart = restart)
    }

    fun playEpisodeFromWork(installmentId: String, episodeId: String, restart: Boolean = false) {
        startWorkPlayback(installmentId, episodeId, forceSources = false, restart = restart, inlineEpisode = true)
    }

    fun selectWorkPlaybackSources(installmentId: String, episodeId: String?) {
        startWorkPlayback(installmentId, episodeId, forceSources = true)
    }

    private fun startWorkPlayback(
        installmentId: String, episodeId: String?, forceSources: Boolean, restart: Boolean = false,
        inlineEpisode: Boolean = state.value.work?.inlineEpisode == true,
    ) {
        val current = state.value
        val work = current.work ?: return
        val detail = work.detail ?: return
        if (api == null || current.busy || current.playback != null) return
        val choice = detail.playbackChoice(installmentId, episodeId, current.deviceDownloads.orEmpty()) ?: return
        if (forceSources && detail.playbackPolicy?.value == "files-only") return
        runRequest { playChoice(work, choice, forceSources, restart, inlineEpisode) }
    }

    private suspend fun playChoice(
        work: WorkRoute, choice: WorkPlaybackChoice, forceSources: Boolean, restart: Boolean, inlineEpisode: Boolean,
    ) {
        val transport = api ?: return
        val detail = work.detail ?: return
        val target = LinkedTarget.from(detail, choice.installmentId, choice.episode?.id) ?: return
        val unitId = target.episodeId ?: target.installmentId
        if (restart) player.positions.remove(unitId)
        else work.viewing?.unit(target)?.takeIf { !it.isPlayed && it.positionSeconds > 0 }?.let {
            player.positions.getOrPut(unitId) { it.positionSeconds.toDouble() }
        }
        mutableState.update {
            it.copy(work = work.copy(installmentId = target.installmentId, episode = choice.episode, inlineEpisode = inlineEpisode),
                torrent = it.torrent?.takeIf { picker -> !picker.downloading &&
                    picker.target.installmentId == target.installmentId && picker.target.episodeId == target.episodeId })
        }
        val downloaded = state.value.downloadFor(target.workId, target.installmentId, target.episodeId)
        if (downloaded != null && !forceSources) {
            playDeviceFile(downloaded, restart)
            return
        }
        if (choice.linked && !forceSources) {
            val linked = transport.firstLinkedPlayback(target)
            if (linked != null) {
                showPlayback(target, linked)
                return
            }
        }
        if (detail.playbackPolicy?.value == "files-only") throw ViewerException(ViewerError.NoLinkedFile)
        val picker = state.value.torrent
        if (picker?.choices != null) mutableState.update { it.copy(torrent = picker.copy(visible = true)) }
        else loadTorrentPicker(transport, TorrentPicker(target))
    }

    fun openEpisodeWork() {
        val work = state.value.work ?: return
        if (work.episode == null || state.value.busy) return
        mutableState.update { it.copy(work = work.copy(episode = null, showReleases = false,
            releasesFromOverview = false, backFromEpisodeTo = null), torrent = null, error = null) }
    }

    fun back() {
        val current = state.value
        if (current.savedDetail != null && current.playback == null && current.work == null) {
            cancelRequest()
            mutableState.update { it.copy(savedDetail = null, error = null, offlineNotice = null) }
            return
        }
        if (current.workInfo != null) {
            showWorkInfo(null)
            return
        }
        if (!current.canGoBack) return
        val work = current.work
        val returnedWork = work?.let { if (it.inlineEpisode) it.copy(episode = null, inlineEpisode = false) else it }
        cancelRequest()
        if (state.value.playback != null) {
            player.end()
            finishDevicePlayback(current)
            mutableState.update { it.copy(work = returnedWork, playback = null, error = null) }
            return
        }
        if (state.value.torrent?.visible == true) {
            player.finishProgress()
            mutableState.update { it.copy(work = returnedWork, torrent = it.torrent?.copy(visible = false), preparingTorrent = false, error = null) }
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

    private suspend fun ViewerApi.firstLinkedPlayback(target: LinkedTarget): LinkedPlayback? =
        linkedFiles(target).firstOrNull()?.let { file ->
            LinkedPlayback(file) { offset, length -> readLinkedRange(file, offset, length) }
        }

    fun openTorrentSources(installmentId: String, refresh: Boolean = false, inPlayer: Boolean = false) {
        val route = state.value.work ?: return
        val detail = route.detail ?: return
        val target = LinkedTarget.from(detail, installmentId, route.episode?.id) ?: return
        showTorrentSources(target, refresh, inPlayer)
    }

    fun openTorrentDownloadSources(target: LinkedTarget) {
        if (!canDownloadToDevice) return
        mutableState.update { it.copy(workInfo = null) }
        showTorrentSources(target, downloading = true)
    }

    fun refreshTorrentSources() {
        val picker = state.value.torrent ?: return
        showTorrentSources(picker.target, refresh = true, downloading = picker.downloading)
    }

    private fun showTorrentSources(
        target: LinkedTarget, refresh: Boolean = false, inPlayer: Boolean = false, downloading: Boolean = false,
    ) {
        val transport = api ?: return
        val detail = state.value.work?.detail?.takeIf { it.id == target.workId } ?: return
        if (state.value.busy || detail.playbackPolicy?.value == "files-only" ||
            downloading && state.value.downloadFor(target.workId, target.installmentId, target.episodeId) != null
        ) return
        val previous = state.value.torrent?.takeIf {
            it.target.installmentId == target.installmentId && it.target.episodeId == target.episodeId && it.downloading == downloading
        }
        if (previous?.choices != null && !refresh) {
            mutableState.update { it.copy(torrent = previous.copy(visible = !inPlayer, downloading = downloading), error = null) }
            return
        }
        val picker = TorrentPicker(target, choices = previous?.choices, selectedId = previous?.selectedId,
            visible = !inPlayer, downloading = downloading)
        runRequest { loadTorrentPicker(transport, picker) }
    }

    private suspend fun loadTorrentPicker(transport: ViewerApi, picker: TorrentPicker) {
        mutableState.update { it.copy(torrent = picker) }
        val choices = transport.torrentSources(picker.target, download = picker.downloading)
        val previous = picker.choices?.sources?.firstOrNull { it.id == picker.selectedId }
        val selected = previous?.downloadKey?.let { key ->
            choices.sources.firstOrNull { it.downloadKey == key && it.provider == previous.provider }
        }?.id
        mutableState.update { it.copy(torrent = picker.copy(choices = choices, selectedId = selected)) }
    }

    fun playTorrent(sourceId: String) = playTorrent(sourceId, release = null)

    private fun playTorrent(sourceId: String, release: Job?) {
        val transport = api ?: return
        val picker = state.value.torrent?.takeIf { it.visible && !it.downloading } ?: return
        if (state.value.busy || picker.choices?.sources?.none { it.id == sourceId } != false) return
        mutableState.update { it.copy(torrent = picker.copy(selectedId = sourceId), preparingTorrent = true) }
        runRequest {
            var unowned: ServerPlayback? = null
            try {
                release?.join()
                val choice = picker.choices.sources.first { it.id == sourceId }
                val playback = try {
                    transport.prepareTorrent(picker.target, sourceId)
                } catch (failure: ViewerException) {
                    if (failure.reason != ViewerError.SourceChanged) throw failure
                    val choices = transport.torrentSources(picker.target)
                    val refreshed = choice.downloadKey?.let { key ->
                        choices.sources.firstOrNull { it.downloadKey == key && it.provider == choice.provider }
                    }
                    mutableState.update { it.copy(torrent = picker.copy(choices = choices, selectedId = refreshed?.id)) }
                    if (refreshed == null) throw failure
                    transport.prepareTorrent(picker.target, refreshed.id)
                }
                unowned = playback
                showPlayback(picker.target, playback, choice.provider)
                player.lease = viewModelScope.launch {
                    try {
                        while (true) {
                            delay(10_000)
                            playback.keepAlive()
                        }
                    } catch (failure: ViewerException) {
                        if (state.value.playback === playback) {
                            player.finishProgress()
                            player.unit = null
                            mutableState.update { it.copy(playback = null, error = failure.reason,
                                torrent = it.torrent?.copy(visible = true)) }
                        }
                    } finally {
                        closeTorrent { playback.close() }
                    }
                }
                unowned = null // The playback lifetime now owns release.
            } finally {
                unowned?.let { active -> closeTorrent { active.close() } }
                mutableState.update { it.copy(preparingTorrent = false) }
            }
        }
    }

    private suspend fun ViewerApi.prepareTorrent(
        target: LinkedTarget, sourceId: String, download: Boolean = false,
    ): ServerPlayback {
        var lease = startTorrent(target, sourceId, download)
        val id = lease.id
        try {
            withTimeoutOrNull(30_000) {
                while (lease.stage == TorrentPlaybackLease.Stage.preparing) {
                    delay(400)
                    lease = torrentStatus(id)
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
            return torrentPlayback(lease)
        } catch (failure: Exception) {
            closeTorrent { closeTorrent(id) }
            throw failure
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
        player.unit = unit
        val transport = api
        val existing = player.progress?.target
        val sameUnit = existing != null && existing.workId == target.workId &&
            existing.installmentId == target.installmentId && existing.episodeId == target.episodeId
        if (transport != null && !sameUnit) {
            player.startProgress(checkNotNull(session).tracking, target, state.value.work?.viewing?.unit(target), viewModelScope,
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
            it.copy(playback = playback, playbackProvider = provider, playbackStart = player.positions[unit] ?: 0.0,
                progressNotice = it.progressNotice.takeIf { sameUnit },
                profileActivity = null,
                personalResults = it.personalResults - setOf(PersonalSection.Watching, PersonalSection.Watched),
                torrent = it.torrent?.copy(visible = false))
        }
    }

    fun reportPosition(position: Double) {
        player.unit?.let {
            if (position.isFinite() && position >= 0) player.positions[it] = position
        }
    }

    fun reportPlayback(playback: ServerPlayback, position: Double, duration: Double) {
        if (state.value.playback !== playback) return
        state.value.activeDeviceDownload?.let { record ->
            val sample = PlaybackProgress.from(position, duration) ?: return
            if (sample.position == 0 && deviceSample == null) return
            deviceSample = sample
            if (deviceCheckpointAt.elapsedNow().inWholeSeconds >= 12) {
                deviceCheckpointAt = TimeSource.Monotonic.markNow()
                persistDevicePlayback(record, sample)
            }
            return
        }
        reportPosition(position)
        PlaybackProgress.from(position, duration)?.let { player.progress?.report(it) }
    }

    fun loadPlayerSources(refresh: Boolean = false) {
        val state = state.value
        if (state.playback == null || state.playback.isDevice && state.activeDeviceDownload?.workId != state.work?.id) return
        val route = state.work ?: return
        val detail = route.detail ?: return
        val part = detail.installments.find { part ->
            part.id == route.installmentId
        } ?: return
        if (detail.playbackPolicy?.value == "files-only") return
        openTorrentSources(part.id, refresh, inPlayer = true)
    }

    fun selectPlayerSource(sourceId: String) = switchPlayerSource(sourceId, retry = false)

    fun retryPlayerSource() {
        val source = state.value.torrent?.selectedId ?: return
        switchPlayerSource(source, retry = true)
    }

    private fun switchPlayerSource(sourceId: String, retry: Boolean) {
        val current = state.value
        val playback = current.playback ?: return
        val picker = current.torrent ?: return
        if (current.busy || picker.choices?.sources?.none { it.id == sourceId } != false) return
        if (retry && !playback.isTorrent) return
        if (!retry && playback.isTorrent && picker.selectedId == sourceId) return
        val release = player.lease
        retainDevicePosition(current)
        player.end(keepProgress = true)
        mutableState.update { it.copy(playback = null, torrent = picker.copy(visible = true), error = null) }
        playTorrent(sourceId, release)
    }

    fun selectLinkedPlayerSource() {
        val transport = api ?: return
        val current = state.value
        val playback = current.playback ?: return
        val route = current.work ?: return
        val work = route.detail ?: return
        val installmentId = route.installmentId ?: return
        val target = LinkedTarget.from(work, installmentId, route.episode?.id) ?: return
        runRequest {
            val linked = transport.firstLinkedPlayback(target) ?: throw ViewerException(ViewerError.NoLinkedFile)
            if (api !== transport || state.value.playback !== playback) return@runRequest
            retainDevicePosition(current)
            player.end(keepProgress = true)
            showPlayback(target, linked)
        }
    }

    private fun retainDevicePosition(current: ViewerState) {
        val record = current.activeDeviceDownload ?: return
        player.positions[record.episodeId ?: record.installmentId] =
            deviceSample?.position?.toDouble() ?: current.playbackStart
        finishDevicePlayback(current)
    }

    private fun finishDevicePlayback(current: ViewerState) {
        val download = current.activeDeviceDownload ?: return
        deviceSample?.let { persistDevicePlayback(download, it) }
        deviceSample = null
        mutableState.update { it.copy(activeDeviceDownload = null) }
    }

    fun backToSeries() {
        if (state.value.playback == null || state.value.work?.episode == null) return
        back()
        mutableState.update { current ->
            current.copy(work = current.work?.copy(episode = null, showReleases = false, releasesFromOverview = false,
                inlineEpisode = false, backFromEpisodeTo = null), torrent = null)
        }
    }

    fun nextEpisode() {
        val current = state.value
        if (current.playback == null || current.busy) return
        val route = current.work ?: return
        val (part, next) = route.nextPlaybackEpisode(current.deviceDownloads.orEmpty()) ?: return
        cancelRequest()
        player.end()
        finishDevicePlayback(current)
        mutableState.update { it.copy(playback = null) }
        startWorkPlayback(part, next.id, forceSources = false)
    }

    fun switchWatchUnit(installmentId: String, episodeId: String?): Boolean {
        val current = state.value
        val work = current.work ?: return false
        val detail = work.detail ?: return false
        if (api == null || current.playback == null || current.busy) return false
        if (work.installmentId == installmentId && work.episode?.id == episodeId) return false
        if (detail.playbackChoice(installmentId, episodeId, current.deviceDownloads.orEmpty()) == null) return false
        cancelRequest()
        player.end()
        finishDevicePlayback(current)
        mutableState.update { it.copy(playback = null) }
        playWork(installmentId, episodeId)
        return true
    }

    suspend fun artwork(id: String, width: Int): ByteArray? = api?.artwork(id, width)

    fun catalogRecordChanged() {
        mutableState.update { it.copy(catalogEditVersion = it.catalogEditVersion + 1) }
    }

    fun refreshArtworkWork(detail: WorkDetail) {
        mutableState.update { current ->
            val route = current.work?.takeIf { it.id == detail.id } ?: return@update current
            val episode = route.episode?.let { selected ->
                detail.installments.firstNotNullOfOrNull { part -> part.episodes.firstOrNull { it.id == selected.id } }
            }
            current.copy(work = route.copy(detail = detail, episode = episode))
        }
    }

    fun refreshContext(target: ContextTarget) {
        val transport = api ?: return
        if (!state.value.viewerIsAdmin) return
        val current = state.value
        val route = current.entityWorks?.takeIf { it.id == target.id }
        if (route != null && current.work == null) {
            loadEntityWorks(transport, route)
        }
        viewModelScope.launch {
            try {
                if (target.kind.isPlanet) {
                    val planets = transport.planets()
                    if (api === transport) {
                        session?.planetCovers?.clear()
                        mutableState.update { it.copy(planets = planets) }
                    }
                }
                else {
                    loadEntityFacets(transport, includeHidden = false)
                    if (api === transport) loadEntityFacets(transport, includeHidden = true)
                }
                val workId = current.work?.id
                if (workId != null && api === transport) refreshArtworkWork(transport.work(workId))
            } catch (_: ViewerException) {
                // A failed viewer refresh does not undo a successful editor save.
            }
        }
    }

    fun settingsServerRenamed(name: String) {
        mutableState.update { it.copy(serverInfo = it.serverInfo?.copy(name = name)) }
    }

    suspend fun checkSettingsConnection(): Long {
        val transport = api ?: throw ViewerException(ViewerError.Connection)
        val start = TimeSource.Monotonic.markNow()
        val verified = withTimeoutOrNull(8_000) { transport.verifyLibrary() }
            ?: throw ViewerException(ViewerError.Connection)
        if (api !== transport) throw CancellationException("Library changed")
        mutableState.update { it.copy(serverInfo = verified) }
        return start.elapsedNow().inWholeMilliseconds
    }

    fun settingsAdminApi(): ViewerApi? = api?.takeIf { state.value.viewerIsAdmin && !state.value.offlineOnly }

    fun artworkStudio(): ArtworkStudioService? =
        api?.takeIf { state.value.viewerIsAdmin }?.let { transport ->
            ArtworkStudioService(
                call = { operation, input ->
                    if (api !== transport || !state.value.viewerIsAdmin) throw ViewerException(ViewerError.Forbidden)
                    transport.artworkEditor(operation, input)
                },
                work = { id ->
                    if (api !== transport || !state.value.viewerIsAdmin) throw ViewerException(ViewerError.Forbidden)
                    transport.work(id)
                },
            )
        }

    fun logout() {
        if (api == null) return
        val accountId = state.value.viewerAccountId
        cancelRequest()
        val transport = checkNotNull(detachSession())
        val library = state.value.library
        mutableState.value = ViewerState(library = library)
        runRequest {
            var error = try {
                transport.logout()
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ViewerException) {
                ViewerError.LogoutFailed
            } finally {
                transport.close()
            }
            val store = rememberedSessions
            if (store != null && library != null && accountId != null) {
                try {
                    store.remove(library, accountId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = ViewerError.SecureStoreUnavailable
                }
            }
            mutableState.value = ViewerState(library = library, error = error)
        }
    }

    private fun runRequest(operation: suspend () -> Unit) {
        if (state.value.reading) return
        mutableState.update { it.copy(reading = true, error = null) }
        request = viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportRequestError(error)
            }
            mutableState.update { it.copy(reading = false) }
        }
    }

    private fun reportRequestError(error: Exception) {
        val reason = (error as? ViewerException)?.reason ?: ViewerError.Connection
        if (reason == ViewerError.Expired || reason == ViewerError.RememberedExpired && api != null) {
            cancelRequest()
            clearSession()
            mutableState.value = ViewerState(library = state.value.library, error = reason)
        } else {
            mutableState.update { it.copy(error = reason) }
        }
    }

    private fun cancelRequest() {
        request?.cancel()
        request = null
        mutableState.update { it.copy(reading = false) }
    }

    private fun clearSession() {
        detachSession()?.close()
    }

    private fun detachSession(): ViewerApi? {
        player.clear()
        downloadRequest?.cancel()
        downloadRequest = null
        remainingDownloads = emptyList()
        deviceSample = null
        discussionRequest?.cancel()
        discussionRequest = null
        mutation?.cancel()
        mutation = null
        return session?.api.also { session = null }
    }

    override fun onCleared() {
        clearSession()
    }
}

internal fun WorkRoute.nextPlaybackEpisode(downloads: List<DeviceDownload> = emptyList()): Pair<String, Episode>? {
    val selected = episode ?: return null
    val work = detail ?: return null
    val seasons = work.installments.filter { it.kind == io.nahhasio.client.api.model.Installment.Kind.season }
        .sortedBy { it.position }
    val seasonIndex = seasons.indexOfFirst { part -> part.episodes.any { it.id == selected.id } }
    val season = seasons.getOrNull(seasonIndex) ?: return null
    val ordered = season.episodes.sortedBy { it.position }
    val next = ordered.getOrNull(ordered.indexOfFirst { it.id == selected.id } + 1)
    val part = if (next != null) season else seasons.getOrNull(seasonIndex + 1) ?: return null
    val episode = next ?: part.episodes.minByOrNull { it.position } ?: return null
    if (work.playbackChoice(part.id, episode.id, downloads) == null) return null
    return part.id to episode
}
