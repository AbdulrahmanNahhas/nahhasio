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
        val normal = BrowseDisplay()
        val dense = normal.copy(density = CardDensity.Compact)
        val wideArt = normal.copy(artwork = CardArtwork.Banner)
        assertTrue(dense.minimumWidth(compact) < normal.minimumWidth(compact))
        assertTrue(normal.minimumWidth(compact) < wideArt.minimumWidth(compact))
        assertTrue(compact.compactNavigation)
        assertFalse(ViewerLayout(1100.dp, 720.dp).compactNavigation)
    }

    @Test
    fun watchIndicatorUsesReleasedUnitsAndClampsUntrustedCounts() {
        assertNull(watchFraction(0, 0))
        assertEquals(1f / 3, watchFraction(1, 3))
        assertEquals(0f, watchFraction(-1, 3))
        assertEquals(1f, watchFraction(9, 3))
    }
}
