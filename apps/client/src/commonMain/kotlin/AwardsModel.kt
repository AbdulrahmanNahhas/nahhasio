package io.nahhasio.client

import io.nahhasio.client.api.model.AwardEntry
import io.nahhasio.client.api.model.AwardProgram
import io.nahhasio.client.api.model.AwardsPage

internal const val awardDirectoryPageSize = 12
internal const val awardArchivePageSize = 40
internal const val awardYearWindowSize = 4

internal fun validAwardYear(value: String) =
    value == "undated" || (value.length == 4 && value.toIntOrNull()?.let { it in 1900..2100 } == true)

internal data class AwardsDirectoryState(val page: Int = 1, val result: AwardsPage? = null)

internal data class AwardArchiveState(
    val slug: String, val year: String? = null, val page: Int = 1, val program: AwardProgram? = null,
    val ready: Boolean = false,
    val columns: List<AwardYearColumn> = emptyList(),
)

internal data class AwardYearColumn(
    val year: String,
    val entries: List<AwardEntry> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val error: ViewerError? = null,
) {
    val hasMore get() = page < discoveryPageLimit && page.toLong() * awardArchivePageSize < total
}
