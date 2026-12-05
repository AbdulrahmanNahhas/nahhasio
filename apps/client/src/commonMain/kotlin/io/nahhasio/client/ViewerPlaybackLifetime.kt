package io.nahhasio.client

import kotlinx.coroutines.Job

/** Owns resources and resume samples for the current authenticated viewer. */
internal class ViewerPlaybackLifetime {
    var lease: Job? = null
    var unit: String? = null
    var progress: PlaybackProgressWriter? = null
    val positions = mutableMapOf<String, Double>()

    fun finishProgress(flush: Boolean = true) {
        progress?.close(flush)
        progress = null
    }

    fun end(keepProgress: Boolean = false) {
        if (!keepProgress) finishProgress()
        unit = null
        lease?.cancel()
        lease = null
    }

    fun clear() {
        finishProgress(flush = false)
        end()
        positions.clear()
    }
}
