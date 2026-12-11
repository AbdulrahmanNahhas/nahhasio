package io.nahhasio.client

import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlin.time.TimeSource

@ConsistentCopyVisibility
internal data class PlaybackProgress private constructor(val position: Int, val duration: Int) {
    companion object {
        fun reset(duration: Int?) = PlaybackProgress(0, duration ?: 0)

        fun from(position: Double, duration: Double): PlaybackProgress? {
            if (!position.isFinite() || !duration.isFinite() || position < 0 || duration !in 1.0..31_536_000.0) return null
            return PlaybackProgress(position.coerceAtMost(duration).toInt(), duration.toInt())
        }
    }
}

/** Only sends the latest sample; retries after conflicts never overwrite another device's changes. */
internal class PlaybackProgressWriter(
    private val tracking: ViewerTrackingRepository,
    val target: LinkedTarget,
    initial: ViewerUnitState?,
    scope: CoroutineScope,
    publish: (WorkViewerState) -> Unit,
    error: (ViewerError?) -> Unit,
    previous: PlaybackProgressWriter? = null,
) {
    private val samples = Channel<PlaybackProgress>(Channel.CONFLATED)
    private var latest: PlaybackProgress? = null
    private var queuedAt = TimeSource.Monotonic.markNow()
    private var reachedCompletion = false
    private val writer: Deferred<ViewerUnitState?> = scope.async {
        // Carry only an acknowledged local write across the handoff. A fresh server read after
        // a conflict would silently overwrite the other device's revision.
        var committed = previous?.writer?.await()
        var baseline = committed?.takeIf { it.isNewerThan(initial) } ?: initial
        var sent: PlaybackProgress? = null
        for (sample in samples) {
            if (sample == sent) continue
            try {
                val expected = baseline ?: tracking.state(target.workId).unit(target) ?: break
                if (!expected.isReleased) break
                val result = tracking.save(target, expected, sample)
                baseline = result.unit(target) ?: break
                committed = baseline
                sent = sample
                publish(result)
                error(null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ViewerException) {
                val conflict = failure.reason == ViewerError.ProgressConflict
                error(if (conflict) failure.reason else ViewerError.ProgressUnsaved)
                if (conflict || failure.reason in setOf(ViewerError.Expired, ViewerError.Forbidden, ViewerError.NotFound)) break
            }
        }
        samples.cancel()
        committed
    }

    val finished get() = writer.isCompleted

    fun report(sample: PlaybackProgress) {
        if (sample.position == 0 && latest == null) return
        latest = sample
        val completed = sample.position.toLong() * 10 >= sample.duration.toLong() * 9
        if ((!reachedCompletion && completed) || queuedAt.elapsedNow().inWholeSeconds >= 12) {
            reachedCompletion = reachedCompletion || completed
            queuedAt = TimeSource.Monotonic.markNow()
            samples.trySend(sample)
        }
    }

    fun close(flush: Boolean) {
        if (flush) {
            latest?.let { samples.trySend(it) }
            samples.close()
        } else {
            samples.cancel()
            writer.cancel()
        }
    }
}

private fun ViewerUnitState.isNewerThan(other: ViewerUnitState?): Boolean =
    other == null || if (revision != null && other.revision != null) {
        revision > other.revision
    } else {
        updatedAt.orEmpty() > other.updatedAt.orEmpty()
    }

internal fun WorkViewerState.unit(target: LinkedTarget): ViewerUnitState? = units.firstOrNull {
    it.installmentId == target.installmentId && it.episodeId == target.episodeId
}
