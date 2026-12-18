package io.nahhasio.client

import androidx.compose.ui.graphics.ImageBitmap

/** Stable storage identity. Never key personal data by an origin, name or token. */
internal data class ViewerAccountScope(val serverId: String, val accountId: String) {
    init {
        require(isServerId(serverId) && isServerId(accountId))
    }
}

internal class ViewerSession(library: SavedLibrary, identity: ViewerIdentity, val api: ViewerApi) {
    // Older replies without a usable account identity can browse, but cannot open personal storage.
    val accountScope = library.serverId?.let { server ->
        identity.accountId?.let { ViewerAccountScope(server.lowercase(), it.lowercase()) }
    }
    val tracking = ViewerTrackingRepository(api)
    val planetCovers = LinkedHashMap<Pair<String, String?>, ImageBitmap>()
}

/** Account identity for writes comes from the authenticated transport, never from a UI argument. */
internal class ViewerTrackingRepository(private val api: ViewerApi) {
    suspend fun set(workId: String, installmentId: String?, watched: Boolean, episodeId: String?) =
        api.setWatched(workId, installmentId, watched, episodeId)

    suspend fun state(workId: String) = api.workViewerState(workId)

    suspend fun save(target: LinkedTarget, expected: io.nahhasio.client.api.model.ViewerUnitState, sample: PlaybackProgress) =
        api.savePlaybackProgress(target, expected, sample)
}
