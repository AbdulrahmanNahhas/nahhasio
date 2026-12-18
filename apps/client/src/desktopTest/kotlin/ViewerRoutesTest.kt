package io.nahhasio.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ViewerRoutesTest {
    @Test
    fun downloadsAndWatchAreIndependentOfPersonalLibrary() {
        assertEquals(listOf(ViewerDestination.DeviceSaved, ViewerDestination.History, ViewerDestination.Collections),
            ViewerDestination.Library.childDestinations())
        assertEquals(listOf(ViewerDestination.ServerDownloads), ViewerDestination.Downloads.childDestinations())
        assertEquals(listOf(ViewerDestination.Watch, ViewerDestination.Settings), viewerAccountDestinations)
        assertEquals(viewerWatchDestinations, ViewerDestination.Watch.childDestinations())
    }

    @Test
    fun searchHistoryDeduplicatesAndKeepsTheMostRecentTerms() {
        val history = (1..8).map { "search $it" }
        assertEquals(listOf("SEARCH 4") + history.filterNot { it == "search 4" },
            rememberSearchQuery(history, " SEARCH 4 "))
        assertEquals(listOf("رحلة القمر") + history.take(7), rememberSearchQuery(history, "رحلة القمر"))
        assertEquals(history, rememberSearchQuery(history, " "))
    }

    @Test
    fun queueCountExcludesCompletedItemsAndPausedTransfers() {
        val transfer = DeviceDownloadStatus("work", "season", "episode", batchPosition = 3, batchSize = 8)
        assertEquals(6, transfer.queuedCount)
        assertEquals(0, transfer.copy(running = false).queuedCount)
        assertEquals(1, transfer.copy(batchPosition = null, batchSize = null).queuedCount)
    }

    @Test
    fun entityRoutesKeepDomainSpecificIdentifiers() {
        val id = "97100000-0000-4000-8000-000000000001"
        for (type in ViewerDetail.entries - ViewerDetail.Award) {
            val route = assertNotNull(ViewerRoute.Detail.of(type, id, " Example "))
            assertEquals(type.parent, route.destination)
            assertEquals(id, route.id)
            assertEquals("Example", route.title)
            assertNull(ViewerRoute.Detail.of(type, "example", null))
        }
        assertEquals("example-awards", ViewerRoute.Detail.of(ViewerDetail.Award, "example-awards", null)?.id)
        assertNull(ViewerRoute.Detail.of(ViewerDetail.Award, "../example-awards", null))
    }
}
