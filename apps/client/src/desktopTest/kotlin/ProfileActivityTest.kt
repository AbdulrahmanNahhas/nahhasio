package io.nahhasio.client

import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.ProfileOverview
import io.nahhasio.client.api.model.ProfileViewing
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileActivityTest {
    @Test
    fun currentStreakCanContinueThroughYesterdayAndStopsAtTheFirstGap() {
        val today = LocalDate(2026, 12, 11)
        val counts = mapOf(
            LocalDate(2026, 12, 1) to 1,
            LocalDate(2026, 12, 2) to 1,
            LocalDate(2026, 12, 3) to 1,
            LocalDate(2026, 12, 9) to 2,
            LocalDate(2026, 12, 10) to 1,
        )
        val activity = ViewingActivity(today, LocalDate(2026, 9, 21), counts,
            ProfileOverview(true, emptyList(), ProfileViewing(0, 0, 0, 0)),
            emptyList(), complete = true)
        assertEquals(2, activity.currentStreak)
        assertEquals(3, activity.longestStreak)
        assertEquals(3, activity.copy(counts = counts + (today to 1)).currentStreak)
        assertEquals(0, activity.copy(counts = emptyMap()).longestStreak)
    }

    @Test
    fun registeredDownloadSizesMayExceedTwoGigabytes() {
        val entry = Json.decodeFromString<ProfileEntry>(
            """{"id":"fixture","name":"Fixture","body":null,"workId":null,"artworkId":null,
                "createdAt":null,"detail":null,"value":4294967296,"spoiler":false,"status":"completed"}""",
        )
        assertEquals(4_294_967_296L, entry.value)
    }
}
