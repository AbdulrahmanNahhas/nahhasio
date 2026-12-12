package io.nahhasio.client

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class ViewerChrome { Rail, Dock, Hidden }

/** Based on the available content area, not the physical monitor or platform. */
internal data class ViewerLayout(val width: Dp, val height: Dp) {
    val narrow = width < 600.dp
    val short = height < 520.dp
    val wide = width >= 980.dp
    val compactNavigation = width < 768.dp || height < 320.dp
    fun chrome(detail: Boolean) = when {
        detail -> ViewerChrome.Hidden
        compactNavigation -> ViewerChrome.Dock
        else -> ViewerChrome.Rail
    }
    val gutter = when {
        narrow -> 16.dp
        wide -> 40.dp
        else -> 28.dp
    }
    val contentWidth = 1440.dp
    val posterMinWidth = when {
        width < 380.dp -> 112.dp
        narrow -> 128.dp
        wide -> 136.dp
        else -> 135.dp
    }
    val posterGap = if (narrow) 12.dp else 20.dp
    val heroHeight = when {
        short -> 148.dp
        narrow -> 208.dp
        wide -> 340.dp
        else -> 256.dp
    }
}
