package io.nahhasio.client

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Artwork

internal data class EpisodeCardDetails(
    val workTitle: String,
    val unitTitle: String,
    val metadata: String,
    val artwork: Artwork?,
    val progress: Float? = null,
    val badge: String? = null,
    val banner: Artwork? = null,
    val context: String? = null,
)

@Composable
internal fun EpisodeCard(
    details: EpisodeCardDetails,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    actions: List<CardLiftAction>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    open: () -> Unit,
) {
    val bitmap by rememberCatalogBitmap(details.artwork, 640, model, decodeImage)
    val overlay = LocalCardOverlay.current
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val preview = rememberCardPreview(enabled)
    val hovered = preview.hovered
    val focused by interactions.collectIsFocusedAsState()
    val keyboard = LocalViewerKeyboardNavigation.current
    var origin by remember { mutableStateOf(Rect.Zero) }
    val (liftPending, onLift) = rememberCardLiftPress {
        if (enabled && actions.isNotEmpty()) {
            preview.visible = false
            val currentBitmap = bitmap
            overlay?.show(CardLift(
                token, origin.pressedCardBounds(), 16f / 9f, 520.dp, details.workTitle,
                listOf(details.unitTitle, details.metadata).filter(String::isNotBlank).joinToString(" · "),
                actions, { focus.requestFocus() },
                artwork = { EpisodeCardFace(details, currentBitmap, it) },
            ))
        }
    }
    val scale by animateFloatAsState(
        when {
            pressed || liftPending -> cardLiftPressScale
            focused && keyboard -> .98f
            hovered -> 1.025f
            else -> 1f
        },
        if (pressed || liftPending) tween(80) else spring(.86f, 450f),
    )
    val lifted = overlay?.isLifted(token) == true
    val tilt = animateFloatAsState(
        if (!pressed && !liftPending && (hovered || (focused && keyboard))) cardTilt(details.workTitle + details.unitTitle) else 0f,
        tween(155),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        EpisodeCardFace(details, bitmap, Modifier.fillMaxWidth()
            .onGloballyPositioned {
                origin = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }
            .focusRequester(focus).onPreviewKeyEvent {
                if (enabled && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                    onLift()
                    true
                } else false
            }
            .graphicsLayer { alpha = if (lifted) 0f else 1f; scaleX = scale; scaleY = scale; rotationZ = tilt.value }
            .cardSecondaryClick(onLift).cardPreviewPointer(preview, enabled)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .combinedClickable(
                interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button,
                onLongClickLabel = "خيارات المشاهدة", onLongClick = if (actions.isNotEmpty()) onLift else null,
                onClick = open,
            ), outlined = hovered || (focused && keyboard), playHint = hovered || (focused && keyboard)) {
            if (preview.visible && overlay?.active != true) {
                CardHoverPreview(details.banner, null, details.workTitle,
                    listOf(details.metadata, details.unitTitle).filter(String::isNotBlank).joinToString(" · "), "", null,
                    model, decodeImage, preview.popup, preview.leaving, watched = false,
                    open = { preview.visible = false; open() }, context = onLift, onScroll = { preview.scrolledAway = true })
            }
        }
        Text("⁨${details.unitTitle.ifBlank { details.workTitle }}⁩", Modifier.padding(horizontal = 3.dp),
            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (details.unitTitle.isNotBlank() && details.unitTitle != details.workTitle) {
            val caption = listOfNotNull(details.workTitle, details.context?.takeIf(String::isNotBlank)).joinToString(" — ")
            Text("⁨$caption⁩", Modifier.padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EpisodeCardFace(
    details: EpisodeCardDetails, bitmap: ImageBitmap?, modifier: Modifier, outlined: Boolean = false, playHint: Boolean = false,
    preview: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.aspectRatio(16f / 9f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, if (outlined) Color.White.copy(alpha = .46f) else viewerLine, shape),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (bitmap != null) Image(bitmap, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x450A0A10), .35f to Color.Transparent, .65f to Color.Transparent, 1f to Color(0x550A0A10),
        )))
        if (details.metadata.isNotBlank()) {
            Surface(Modifier.align(Alignment.TopStart).padding(10.dp), shape = CircleShape, color = Color(0xCC141418)) {
                Text(details.metadata, Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
        details.badge?.let {
            Surface(Modifier.align(Alignment.TopEnd).padding(10.dp), shape = CircleShape, color = Color(0xCC141418)) {
                Text(it, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        val playOpacity = animateFloatAsState(if (playHint) 1f else 0f, tween(140))
        Box(Modifier.align(Alignment.Center).size(45.dp).graphicsLayer {
            alpha = playOpacity.value
            scaleX = .85f + .15f * playOpacity.value
            scaleY = scaleX
        }.background(Color(0xDD131316), CircleShape).border(1.dp, Color.White.copy(alpha = .13f), CircleShape),
            contentAlignment = Alignment.Center) {
            ViewerIcon(ViewerGlyph.Play, Color.White, Modifier.size(23.dp))
        }
        details.progress?.let { progress ->
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = .16f))
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color(0xFFE0D4FF)))
            }
        }
        preview()
    }
}
