package io.nahhasio.client

import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/** Owns resources and resume samples for the current authenticated viewer. */
internal class ViewerPlaybackLifetime {
    var lease: Job? = null
    var unit: String? = null
    var progress: PlaybackProgressWriter? = null
        private set
    val positions = mutableMapOf<String, Double>()
    private val draining = mutableMapOf<Triple<String, String, String?>, PlaybackProgressWriter>()

    fun startProgress(
        tracking: ViewerTrackingRepository, target: LinkedTarget, initial: ViewerUnitState?,
        scope: CoroutineScope, publish: (WorkViewerState) -> Unit, error: (ViewerError?) -> Unit,
    ) {
        finishProgress()
        val previous = draining.remove(target.key())
        draining.entries.removeAll { it.value.finished }
        progress = PlaybackProgressWriter(tracking, target, initial, scope, publish, error, previous)
        // Keep predecessors discoverable for cancellation even when a successor is awaiting one.
        if (previous != null && !previous.finished) {
            flushing.removeAll { it.finished }
            flushing.add(previous)
        }
    }

    private val flushing = mutableSetOf<PlaybackProgressWriter>()

    fun finishProgress() {
        val writer = progress ?: return
        progress = null
        writer.close(flush = true)
        draining[writer.target.key()] = writer
    }

    fun end(keepProgress: Boolean = false) {
        if (!keepProgress) finishProgress()
        unit = null
        lease?.cancel()
        lease = null
    }

    fun clear() {
        progress?.close(flush = false)
        progress = null
        draining.values.forEach { it.close(flush = false) }
        draining.clear()
        flushing.forEach { it.close(flush = false) }
        flushing.clear()
        end()
        positions.clear()
    }
}

private fun LinkedTarget.key() = Triple(workId, installmentId, episodeId)
