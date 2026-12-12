package io.nahhasio.client

import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.serialization.Serializable

internal class LinkedTarget private constructor(
    val workId: String,
    val installmentId: String,
    val episodeId: String?,
) {
    companion object {
        fun from(work: WorkDetail, installmentId: String, episodeId: String?): LinkedTarget? {
            if (!isServerId(work.id) || !isServerId(installmentId)) return null
            val part = work.installments.find { it.id == installmentId } ?: return null
            if (part.releaseState == Installment.ReleaseState.upcoming) return null
            if (episodeId == null) {
                if (part.kind == Installment.Kind.season) return null
            } else {
                if (!isServerId(episodeId)) return null
                val episode = part.episodes.find { it.id == episodeId } ?: return null
                if (episode.releaseState == Episode.ReleaseState.upcoming) return null
            }
            return LinkedTarget(work.id, installmentId, episodeId)
        }
    }
}

internal data class LinkedFile(val id: String, val size: Long, val sha256: String? = null)

internal data class WorkPlaybackChoice(val installmentId: String, val episode: Episode?, val linked: Boolean)

internal fun WorkDetail.playbackChoice(installmentId: String, episodeId: String?): WorkPlaybackChoice? {
    val target = LinkedTarget.from(this, installmentId, episodeId) ?: return null
    val part = installments.first { it.id == target.installmentId }
    val episode = part.episodes.firstOrNull { it.id == target.episodeId }
    val linked = episode?.hasMediaFile ?: part.hasMediaFile
    if (!linked && playbackPolicy?.value == "files-only") return null
    return WorkPlaybackChoice(installmentId, episode, linked)
}

internal fun WorkDetail.firstPlayableRelease(installments: List<Installment> = this.installments): WorkPlaybackChoice? =
    installments.firstNotNullOfOrNull { part ->
        if (part.episodes.isEmpty()) playbackChoice(part.id, null)
        else part.episodes.firstNotNullOfOrNull { playbackChoice(part.id, it.id) }
    }

internal fun WorkDetail.nextWatchChoice(viewing: WorkViewerState?): WorkPlaybackChoice? {
    val candidates = installments.flatMap { part ->
        if (part.episodes.isEmpty()) listOfNotNull(playbackChoice(part.id, null))
        else part.episodes.mapNotNull { playbackChoice(part.id, it.id) }
    }
    val units = viewing?.units.orEmpty().associateBy { it.installmentId to it.episodeId }
    fun unit(choice: WorkPlaybackChoice) = units[choice.installmentId to choice.episode?.id]
    return candidates.filter { unit(it)?.let { progress -> !progress.isPlayed && progress.positionSeconds > 0 } == true }
        .maxByOrNull { unit(it)?.updatedAt.orEmpty() }
        ?: candidates.firstOrNull { unit(it)?.isPlayed != true }
        ?: candidates.firstOrNull()
}

internal interface ServerPlayback {
    val size: Long
    val read: suspend (Long, Int) -> ByteArray
    val isTorrent: Boolean get() = false
    val isDevice: Boolean get() = false
    suspend fun keepAlive() {}
    suspend fun close() {}
}

internal class LinkedPlayback(val file: LinkedFile, override val read: suspend (Long, Int) -> ByteArray) : ServerPlayback {
    override val size get() = file.size
}

// Projection of ServerMediaFile. The Kotlin generator cannot serialize its untyped probeMetadata
// and maps byteSize to Int. Neither the probe payload nor server paths belong in the player.
@Serializable
internal data class LinkedFileEntry(
    val id: String,
    val workId: String,
    val installmentId: String,
    val episodeId: String?,
    val byteSize: Long?,
    val availability: String,
    val isTrashed: Boolean,
    val sha256: String? = null,
)

internal fun List<LinkedFileEntry>.forTarget(target: LinkedTarget): List<LinkedFile> =
    asSequence().filter {
        it.workId == target.workId && it.installmentId == target.installmentId && it.episodeId == target.episodeId &&
            it.availability == "present" && !it.isTrashed && isServerId(it.id) && (it.byteSize ?: 0) > 0
    }.map { LinkedFile(it.id, checkNotNull(it.byteSize), it.sha256) }.distinctBy { it.id }.toList()
