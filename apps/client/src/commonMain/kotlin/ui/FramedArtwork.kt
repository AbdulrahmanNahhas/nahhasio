package io.nahhasio.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** Keeps an entire image inside the card's safe area, including Phantom's diagonal edges. */
@Composable
internal fun FramedArtwork(bitmap: ImageBitmap, modifier: Modifier = Modifier, fit: Boolean = true) {
    val phantom = Design.current.phantom
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val inset = if (fit && phantom) minOf(maxWidth * .065f, maxHeight * .11f) else 0.dp
        Image(bitmap, null, Modifier.fillMaxSize().padding(horizontal = inset, vertical = inset / 2),
            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
    }
}
