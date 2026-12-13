package io.nahhasio.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ViewerRoutesTest {
    @Test
    fun compactDirectoryCanReachEveryRootDestination() {
        val visited = mutableSetOf<ViewerDestination>()
        fun visit(page: ViewerDestination) {
            if (visited.add(page)) page.childDestinations().forEach(::visit)
        }
        visit(ViewerDestination.Directory)
        // DeviceDownloads is normalized to Downloads by the model.
        assertEquals(ViewerDestination.entries.toSet() - ViewerDestination.DeviceDownloads, visited)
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
