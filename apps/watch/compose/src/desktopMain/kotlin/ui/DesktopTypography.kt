package io.nahhasio.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

@Composable
internal fun rememberDesktopTypography(): FontFamily = remember {
    FontFamily(
        Font("fonts/IBMPlexSansArabic-Regular.ttf", FontWeight.Normal),
        Font("fonts/IBMPlexSansArabic-SemiBold.ttf", FontWeight.SemiBold),
    )
}
