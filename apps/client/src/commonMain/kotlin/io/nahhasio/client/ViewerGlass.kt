package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

internal val LocalDetailGlass = compositionLocalOf<HazeState?> { null }

@Composable
internal fun Modifier.viewerGlass(haze: HazeState?, shape: RoundedCornerShape): Modifier {
    val fallback = Color(0xE631333E)
    val style = remember(shape) {
        GlassStyle.regular.then {
            shape(shape)
            tint(Color(0x77262835))
            fallbackColor(fallback)
            optics { copy(refractionStrength = .55f) }
            specularIntensity(.24f)
            rimHighlight(.26f, 1.dp, .45f)
        }
    }
    return clip(shape)
        .then(if (haze == null) Modifier.background(fallback) else Modifier.hazeGlass(HazeInput.Sources(haze), style))
        .border(1.dp, Color.White.copy(alpha = .21f), shape)
}
