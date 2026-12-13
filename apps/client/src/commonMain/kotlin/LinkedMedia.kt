package io.nahhasio.client

import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import io.nahhasio.client.api.model.ViewerUnitState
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
            if (part.releaseState == Installment.ReleaseState.upcoming || part.status == Installment.Status.announced) return null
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

internal enum class WatchIntent { Start, Resume, NextEpisode, NewSeason, Replay }

internal fun watchLabel(intent: WatchIntent, episodeNumber: String?, hasFile: Boolean): String {
    val episode = episodeNumber?.let(::episodeLabel)
    return when (intent) {
        WatchIntent.Resume -> if (episode == null) "استئناف المشاهدة" else "استئناف · $episode"
        WatchIntent.NextEpisode -> "الحلقة التالية"
        WatchIntent.NewSeason -> "ابدأ الموسم الجديد"
        WatchIntent.Replay -> if (episode == null) "أعد مشاهدة الفيلم" else "أعد مشاهدة الحلقة"
        WatchIntent.Start -> when {
            !hasFile -> "اختر مصدر المشاهدة"
            episode != null -> "شاهد $episode"
            else -> "شاهد الفيلم"
        }
    }
}

internal data class WorkPlaybackChoice(
    val installmentId: String, val episode: Episode?, val linked: Boolean, val downloaded: Boolean = false,
    val intent: WatchIntent = WatchIntent.Start,
) {
    val label get() = watchLabel(intent, episode?.number, linked || downloaded)
    val restart get() = intent == WatchIntent.Replay

    fun withProgress(unit: ViewerUnitState?) = copy(intent = when {
        unit?.isPlayed == true -> WatchIntent.Replay
        (unit?.positionSeconds ?: 0) > 0 -> WatchIntent.Resume
        else -> intent
    })
}

internal fun WorkDetail.playbackChoice(
    installmentId: String, episodeId: String?, downloads: List<DeviceDownload> = emptyList(),
): WorkPlaybackChoice? {
    val target = LinkedTarget.from(this, installmentId, episodeId) ?: return null
    val part = installments.first { it.id == target.installmentId }
    val episode = part.episodes.firstOrNull { it.id == target.episodeId }
    val linked = episode?.hasMediaFile ?: part.hasMediaFile
    val downloaded = downloads.any { it.matches(target) }
    if (!linked && !downloaded && playbackPolicy?.value == "files-only") return null
    return WorkPlaybackChoice(installmentId, episode, linked, downloaded)
}

internal fun WorkDetail.nextWatchChoice(
    viewing: WorkViewerState?, downloads: List<DeviceDownload> = emptyList(), parts: List<Installment> = installments,
): WorkPlaybackChoice? {
    val candidates = parts.sortedBy { it.position }.flatMap { part ->
        if (part.episodes.isEmpty()) listOfNotNull(playbackChoice(part.id, null, downloads))
        else part.episodes.sortedBy { it.position }.mapNotNull { playbackChoice(part.id, it.id, downloads) }
    }
    val units = viewing?.units.orEmpty().associateBy { it.installmentId to it.episodeId }
    fun unit(choice: WorkPlaybackChoice) = units[choice.installmentId to choice.episode?.id]
    val resume = candidates.filter { unit(it)?.let { progress -> !progress.isPlayed && progress.positionSeconds > 0 } == true }
        .maxByOrNull { unit(it)?.updatedAt.orEmpty() }
    if (resume != null) return resume.copy(intent = WatchIntent.Resume)
    val next = candidates.firstOrNull { unit(it)?.isPlayed != true }
        ?: return candidates.firstOrNull()?.copy(intent = WatchIntent.Replay)
    if (next.episode == null) return next
    val allSeasons = installments.filter { it.kind == Installment.Kind.season }.sortedBy { it.position }
    val earlierSeasons = allSeasons.takeWhile { it.id != next.installmentId }.map { it.id }.toSet()
    val currentSeasonWatched = units.values.any { it.installmentId == next.installmentId && it.episodeId != null && it.isPlayed }
    val previousSeasonWatched = units.values.any { it.installmentId in earlierSeasons && it.episodeId != null && it.isPlayed }
    return next.copy(intent = when {
        !currentSeasonWatched && previousSeasonWatched -> WatchIntent.NewSeason
        currentSeasonWatched || previousSeasonWatched -> WatchIntent.NextEpisode
        else -> WatchIntent.Start
    })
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
