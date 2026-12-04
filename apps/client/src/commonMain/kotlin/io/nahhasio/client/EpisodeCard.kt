package io.nahhasio.client

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val summary: String? = null,
    val runtime: Int? = null,
    val watched: Boolean = false,
)

@Composable
internal fun EpisodeCard(
    details: EpisodeCardDetails,
    model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
    actions: List<CardLiftAction>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    workCard: Boolean = false,
    onDetails: (() -> Unit)? = null,
    toggleWatched: (() -> Unit)? = null,
    showWatchedBadge: Boolean = true,
    onPlay: (() -> Unit)? = null,
    directoryCard: Boolean = false,
    open: () -> Unit,
) {
    val bitmap by rememberCatalogBitmap(details.artwork, 640, model, decodeImage)
    val overlay = LocalCardOverlay.current
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val preview = rememberCardPreview(enabled)
    val playInteraction = remember { MutableInteractionSource() }
    val playFocused by playInteraction.collectIsFocusedAsState()
    val hovered = preview.hovered
    val focused by interactions.collectIsFocusedAsState()
    val keyboard = LocalViewerKeyboardNavigation.current
    var artworkHasFocus by remember { mutableStateOf(false) }
    val highlighted = hovered || (keyboard && artworkHasFocus)
    var origin by remember { mutableStateOf(Rect.Zero) }
    val (liftPending, onLift) = rememberCardLiftPress {
        if (enabled && actions.isNotEmpty()) {
            preview.visible = false
            val currentBitmap = bitmap
            overlay?.show(CardLift(
                token, origin.pressedCardBounds(), 16f / 9f, 520.dp, details.workTitle,
                listOf(details.unitTitle, details.metadata).filter(String::isNotBlank).joinToString(" · "),
                actions, { focus.requestFocus() },
                artwork = { EpisodeCardFace(details, currentBitmap, it, showWatchedBadge = showWatchedBadge,
                    directoryCard = directoryCard) },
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
        if (!pressed && !liftPending && highlighted) cardTilt(details.workTitle + details.unitTitle) else 0f,
        tween(155),
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .onGloballyPositioned {
                origin = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }
            .graphicsLayer { alpha = if (lifted) 0f else 1f; scaleX = scale; scaleY = scale; rotationZ = tilt.value }
            .onFocusChanged { artworkHasFocus = it.hasFocus }.focusGroup()
            .cardPreviewPointer(preview, enabled)) {
            EpisodeCardFace(details, bitmap, Modifier.matchParentSize().focusRequester(focus).onPreviewKeyEvent {
                if (enabled && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                    onLift()
                    true
                } else false
            }.cardSecondaryClick(onLift).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .combinedClickable(
                    interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button,
                    onLongClickLabel = "خيارات المشاهدة", onLongClick = if (actions.isNotEmpty()) onLift else null,
                    onClick = open,
                ), outlined = highlighted, playHint = !workCard && !directoryCard && highlighted, showWatchedBadge = showWatchedBadge,
                directoryCard = directoryCard)
            if (onDetails != null) {
                WorkIconButton("تفاصيل الحلقة", ViewerGlyph.Info, onDetails,
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(34.dp), enabled = enabled)
            }
            if (onPlay != null && enabled && highlighted && !lifted) {
                val label = if (details.watched) "إعادة مشاهدة الحلقة" else "تشغيل الحلقة"
                Surface(onClick = onPlay, interactionSource = playInteraction, shape = CircleShape,
                    modifier = Modifier.align(Alignment.Center).size(48.dp)
                        .pointerHoverIcon(PointerIcon.Hand).viewerButtonMotion(playInteraction)
                        .hoverable(playInteraction).semantics { contentDescription = label },
                    color = Color(0xE6131316), contentColor = Color.White,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (playFocused) .7f else .24f))) {
                    Box(contentAlignment = Alignment.Center) {
                        ViewerIcon(if (details.watched) ViewerGlyph.Reset else ViewerGlyph.FilledPlay, Color.White, Modifier.size(22.dp))
                    }
                }
            }
            if (!workCard && preview.visible && overlay?.active != true) {
                CardHoverPreview(details.banner, null, details.workTitle,
                    listOf(details.metadata, details.unitTitle).filter(String::isNotBlank).joinToString(" · "), "", null,
                    model, decodeImage, preview.popup, preview.leaving, watched = directoryCard && details.watched,
                    open = { preview.visible = false; open() }, context = onLift, onScroll = { preview.scrolledAway = true })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⁨${details.unitTitle.ifBlank { details.workTitle }}⁩", Modifier.weight(1f).padding(horizontal = 3.dp),
                style = MaterialTheme.typography.titleMedium, maxLines = if (workCard) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (workCard) WorkIconButton(
                if (details.watched) "إلغاء مشاهدة الحلقة" else "تعيين الحلقة كمُشاهدة",
                ViewerGlyph.Tick, { toggleWatched?.invoke() },
                Modifier.size(34.dp), enabled = toggleWatched != null, active = details.watched,
            )
        }
        if (workCard) {
            details.summary?.takeIf(String::isNotBlank)?.let {
                Text(it, Modifier.padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else if (details.unitTitle.isNotBlank() && details.unitTitle != details.workTitle) {
            val caption = listOfNotNull(details.workTitle, details.context?.takeIf(String::isNotBlank)).joinToString(" — ")
            Text("⁨$caption⁩", Modifier.padding(horizontal = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EpisodeCardFace(
    details: EpisodeCardDetails, bitmap: ImageBitmap?, modifier: Modifier, outlined: Boolean = false, playHint: Boolean = false,
    showWatchedBadge: Boolean = true,
    directoryCard: Boolean = false,
) {
    val dim by animateFloatAsState(if (details.watched && !outlined) (if (directoryCard) .15f else .28f) else 0f, tween(170))
    val ring by androidx.compose.animation.animateColorAsState(when {
        directoryCard && !outlined -> Color.Transparent
        directoryCard && details.watched -> Color(0xFF66D9A5)
        directoryCard && details.progress != null -> Color(0xFFC9B7FF)
        outlined -> Color.White.copy(alpha = .58f)
        else -> Color.White.copy(alpha = .22f)
    })
    val shape = RoundedCornerShape(19.dp)
    Box(
        modifier.aspectRatio(16f / 9f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (directoryCard) 1.5.dp else 1.dp, ring, shape),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (bitmap != null) Image(bitmap, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x450A0A10), .35f to Color.Transparent, .65f to Color.Transparent, 1f to Color(0x550A0A10),
        )))
        if (details.watched) Box(Modifier.matchParentSize().graphicsLayer { alpha = dim }.background(Color(0xFF08090C)))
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
        if (details.watched && showWatchedBadge) {
            val badge = Modifier.align(Alignment.BottomStart).padding(9.dp)
            if (directoryCard) Surface(badge, shape = CircleShape, color = Color(0xEB15382D), contentColor = Color(0xFFAAE9CE)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ViewerIcon(ViewerGlyph.Tick, Color(0xFF85DDB6), Modifier.size(13.dp))
                    Text("تمّت المشاهدة", style = MaterialTheme.typography.labelSmall)
                }
            } else EpisodeMark("شُوهدت ✓", badge)
        }
        details.runtime?.let { EpisodeMark("⁦$it⁩ د", Modifier.align(Alignment.BottomEnd).padding(9.dp)) }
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
    }
}

@Composable
private fun EpisodeMark(text: String, modifier: Modifier) {
    Surface(modifier, shape = CircleShape, color = Color(0xE42B2B2C)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White,
            style = MaterialTheme.typography.labelSmall)
    }
}
