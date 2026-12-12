package io.nahhasio.client.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Shared dimensions for dense controls and layered viewer surfaces. */
internal object ViewerSurfaceTokens {
    val compactGap = 6.dp
    val controlGap = 10.dp
    val inset = 14.dp
    val touchTarget = 44.dp
    val pillHeight = 38.dp
    val borderWidth = 1.dp
    val card = RoundedCornerShape(14.dp)
    val menuRadius = 18.dp
    val choiceMenuRadius = 16.dp
    val menuElevation = 12.dp
    val panelRadius = 20.dp
    val panelPadding = 16.dp
    const val enterMillis = 220
    const val exitMillis = 160
    const val feedbackMillis = 120
}
