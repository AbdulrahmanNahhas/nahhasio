package io.nahhasio.client

import io.nahhasio.client.api.model.TorrentSourceChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackSourcePresentationTest {
    private val unknown = TorrentSourceChoice("unknown", "Fixture A", null, null, false, null, null)
    private val complete = TorrentSourceChoice("complete", "Fixture B", 1080, "HEVC", true, 600_000_000L, 14L,
        reportedLanguages = listOf("ja"), englishInferred = true)

    @Test
    fun unknownProviderFieldsDoNotBecomeAvailabilityFacts() {
        assertTrue(unknown.face().facts.isEmpty())
        assertNull(unknown.face().note)
        assertTrue(complete.face().facts.any { it.contains("1080p") })
        assertTrue(complete.face().note.orEmpty().contains("ترجيح"))
    }

    @Test
    fun sourceFiltersPreserveReportedAndInferredHintsAndSortUnknownLast() {
        val sources = listOf(unknown, complete)
        assertEquals(listOf(complete), TorrentFilters(provider = "Fixture B", resolution = 1080, language = "ja").apply(sources))
        assertEquals(listOf(complete), TorrentFilters(language = "en").apply(sources))
        assertEquals(listOf(complete, unknown), TorrentFilters(sort = TorrentSort.Smallest).apply(sources))
        assertEquals(listOf(complete, unknown), TorrentFilters(sort = TorrentSort.Seeders).apply(sources))
    }
}
