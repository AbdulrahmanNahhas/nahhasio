package io.nahhasio.client

import io.nahhasio.client.api.model.ViewerUnitState
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Serializable
internal data class SavedWorkEntry(
    val id: String, val title: String, val originalTitle: String, val authorizedUntil: Long, val pendingCount: Int? = null,
) {
    val availableOffline get() = authorizedUntil > offlineTime()
}

@Serializable
internal data class SavedWork(
    val work: WorkDetail,
    val viewing: WorkViewerState,
    val entry: SavedWorkEntry,
    val posterBase64: String? = null,
    val pending: List<OfflineWatchChange> = emptyList(),
) {
    fun withChange(change: OfflineWatchChange): SavedWork {
        val existing = pending.firstOrNull { it.matches(change.baseline) }
        val next = if (existing == null) change else existing.copy(
            watched = change.watched ?: existing.watched,
            position = change.position ?: existing.position,
            duration = change.duration ?: existing.duration,
        )
        return copy(pending = pending.filterNot { it.matches(change.baseline) } + next)
    }
}

@Serializable
internal data class OfflineWatchChange(
    val baseline: ViewerUnitState,
    val watched: Boolean? = null,
    val position: Int? = null,
    val duration: Int? = null,
) {
    fun matches(unit: ViewerUnitState) = unit.installmentId == baseline.installmentId && unit.episodeId == baseline.episodeId

    fun watchedOnDevice(unit: ViewerUnitState) = watched ?: (unit.isPlayed || completesAutomatically(unit))

    fun alreadyApplied(unit: ViewerUnitState) = (!completesAutomatically(unit) || unit.isPlayed) &&
        (watched == null || watched == unit.isPlayed && unit.playedManually) &&
        (position == null || position == unit.positionSeconds) && (duration == null || duration == unit.durationSeconds)

    private fun completesAutomatically(unit: ViewerUnitState) =
        !unit.playedManually && position != null && duration != null && duration > 0 &&
            position.toLong() * 10 >= duration.toLong() * 9

    fun sameRevision(unit: ViewerUnitState) =
        if (baseline.revision != null && unit.revision != null) baseline.revision == unit.revision
        else baseline.revision == unit.revision && baseline.updatedAt == unit.updatedAt
}

internal interface OfflineLibraryStore {
    suspend fun list(scope: ViewerAccountScope): List<SavedWorkEntry>
    suspend fun load(scope: ViewerAccountScope, id: String): SavedWork?
    suspend fun write(scope: ViewerAccountScope, previous: SavedWork?, saved: SavedWork)
    suspend fun remove(scope: ViewerAccountScope, previous: SavedWork)
}

internal fun SavedWorkEntry.matches(query: String): Boolean {
    val term = normalizeCatalogQuery(query)
    return listOf(title, originalTitle).any { normalizeCatalogQuery(it).contains(term) }
}

@OptIn(ExperimentalTime::class)
internal fun offlineTime() = Clock.System.now().epochSeconds

internal const val offlineAuthorizationSeconds = 24 * 60 * 60L
