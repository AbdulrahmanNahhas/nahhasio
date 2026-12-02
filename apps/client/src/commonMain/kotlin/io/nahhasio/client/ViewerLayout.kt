package io.nahhasio.client

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Based on the available content area, not the physical monitor or platform. */
internal data class ViewerLayout(val width: Dp, val height: Dp) {
    val narrow = width < 600.dp
    val short = height < 520.dp
    val wide = width >= 1000.dp
    val gutter = when {
        narrow -> 16.dp
        wide -> 32.dp
        else -> 24.dp
    }
    val contentWidth = 1440.dp
    val posterMinWidth = when {
        width < 380.dp -> 112.dp
        narrow -> 128.dp
        wide -> 170.dp
        else -> 148.dp
    }
    val heroHeight = when {
        short -> 148.dp
        narrow -> 208.dp
        wide -> 340.dp
        else -> 256.dp
    }
}
