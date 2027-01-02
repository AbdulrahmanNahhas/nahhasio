package io.nahhasio.client

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerLayoutTest {
    @Test
    fun widthAndHeightAdaptIndependently() {
        val short = ViewerLayout(1280.dp, 440.dp)
        val narrow = ViewerLayout(360.dp, 760.dp)
        val desktop = ViewerLayout(1280.dp, 760.dp)
        assertTrue(short.wide && short.short)
        assertTrue(narrow.narrow)
        assertFalse(narrow.short)
        assertEquals(desktop.posterMinWidth, short.posterMinWidth)
        assertTrue(short.heroHeight < narrow.heroHeight && narrow.heroHeight < desktop.heroHeight)
        assertTrue(narrow.posterMinWidth * 2 + narrow.gutter * 2 + 12.dp <= narrow.width)
    }

    @Test
    fun desktopContentDoesNotGrowUnbounded() {
        val desktop = ViewerLayout(1440.dp, 900.dp)
        val ultraWide = ViewerLayout(2560.dp, 900.dp)
        assertEquals(desktop.contentWidth, ultraWide.contentWidth)
        assertEquals(desktop.gutter, ultraWide.gutter)
    }

    @Test
    fun cardDisplayScalesWithoutChangingViewportBreakpoints() {
        val compact = ViewerLayout(360.dp, 760.dp)
        val desktop = ViewerLayout(1100.dp, 720.dp)
        for (artwork in CardArtwork.entries) {
            val small = BrowseDisplay(artwork).editCard { copy(density = CardDensity.Compact) }
            val large = small.editCard { copy(density = CardDensity.Comfortable) }
            assertTrue(small.cardWidth(compact) < large.cardWidth(compact))
            assertTrue(small.cardWidth(desktop) < large.cardWidth(desktop))
            assertTrue(small.columns(desktop) > large.columns(desktop))
        }
        val defaults = BrowseDisplay().card
        assertTrue(defaults.score && defaults.progress)
        assertFalse(defaults.title || defaults.metadata || defaults.status)
        val poster = BrowseDisplay().editCard { copy(title = false, density = CardDensity.Comfortable) }
        val banner = poster.copy(artwork = CardArtwork.Banner).editCard { copy(score = false) }
        assertTrue(banner.card.title)
        assertFalse(banner.card.score)
        assertEquals(poster.card, banner.copy(artwork = CardArtwork.Poster).card)
        assertTrue(banner.tableOptions.score)
        assertTrue(compact.compactNavigation)
        assertFalse(ViewerLayout(1100.dp, 720.dp).compactNavigation)
    }

    @Test
    fun navigationDragMirrorsRtlAndSkipsUnavailableTargets() {
        assertEquals(0f, logicalNavPosition(50f, 400f, 4, rtl = false))
        assertEquals(0f, logicalNavPosition(350f, 400f, 4, rtl = true))
        assertEquals(1f, logicalNavPosition(250f, 400f, 4, rtl = true))
        assertEquals(1, nearestNavDestination(2.4f, listOf(0, 1)))
        assertNull(nearestNavDestination(0f, emptyList()))
    }

    @Test
    fun homeShelfScrollKeepsOrdinaryVerticalGesturesAndMirrorsHorizontalGestures() {
        assertEquals(0f, horizontalShelfDelta(.2f, 4f, shift = false, rtl = true))
        assertEquals(2f, horizontalShelfDelta(-2f, .4f, shift = false, rtl = true))
        assertEquals(-2f, horizontalShelfDelta(-2f, .4f, shift = false, rtl = false))
        assertEquals(2f, horizontalShelfDelta(0f, 2f, shift = true, rtl = true))
        assertEquals(2f, horizontalShelfDelta(2f, 0f, shift = true, rtl = true))
    }

    @Test
    fun watchIndicatorUsesReleasedUnitsAndClampsUntrustedCounts() {
        assertNull(watchFraction(0, 0))
        assertEquals(1f / 3, watchFraction(1, 3))
        assertEquals(0f, watchFraction(-1, 3))
        assertEquals(1f, watchFraction(9, 3))
    }

    @Test
    fun detailRoutesKeepTheFullViewportAtEveryWidth() {
        val phone = ViewerLayout(360.dp, 680.dp)
        val desktop = ViewerLayout(1280.dp, 800.dp)
        assertEquals(ViewerChrome.Dock, phone.chrome(detail = false))
        assertEquals(ViewerChrome.Rail, desktop.chrome(detail = false))
        assertEquals(ViewerChrome.Hidden, phone.chrome(detail = true))
        assertEquals(ViewerChrome.Hidden, desktop.chrome(detail = true))
    }

    @Test
    fun shortLandscapeUsesTheDock() {
        assertEquals(ViewerChrome.Dock, ViewerLayout(820.dp, 300.dp).chrome(detail = false))
    }
}
