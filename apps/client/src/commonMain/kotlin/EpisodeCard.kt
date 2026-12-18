package io.nahhasio.client

import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.CardCornerTag
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.FramedArtwork
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.ViewerTooltip
import io.nahhasio.client.ui.WorkIconButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.focusGroup
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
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
    val airDate: String? = null,
    val airDateLabel: String? = null,
) {
    val metadataLine: String get() = listOfNotNull(metadata.takeIf(String::isNotBlank), airDate?.let { "⁦$it⁩" }).joinToString(" · ")
}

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
    playLabel: String? = null,
    directoryCard: Boolean = false,
    revealPlayOnHover: Boolean = directoryCard,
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
    val design = Design.current
    val motion = design.motion
    val variant = episodeSilhouette(details)
    var artworkHasFocus by remember { mutableStateOf(false) }
    val highlighted = hovered || (keyboard && artworkHasFocus)
    val hasPlayAction = onPlay != null && playLabel != null
    var origin by remember { mutableStateOf(Rect.Zero) }
    val (liftPending, onLift) = rememberCardLiftPress {
        if (enabled && actions.isNotEmpty()) {
            preview.visible = false
            val currentBitmap = bitmap
            overlay?.show(CardLift(
                token, origin.pressedCardBounds(), 16f / 9f, 520.dp, details.workTitle,
                listOf(details.unitTitle, details.metadataLine).filter(String::isNotBlank).joinToString(" · "),
                actions, { focus.requestFocus() },
                artwork = { EpisodeCardFace(details, currentBitmap, it, showWatchedBadge = showWatchedBadge,
                    directoryCard = directoryCard) },
            ))
        }
    }
    val scale by animateFloatAsState(
        when {
            motion.feedback == 0 -> 1f
            pressed || liftPending -> cardLiftPressScale
            design.phantom && highlighted -> motion.hoverScale
            focused && keyboard -> .98f
            hovered -> 1.045f
            else -> 1f
        },
        when {
            motion.feedback == 0 -> tween(0)
            pressed || liftPending -> tween(80)
            design.phantom -> tween(motion.selection, easing = motion.curve)
            else -> spring(.86f, 450f)
        },
    )
    val lifted = overlay?.isLifted(token) == true
    val tilt = animateFloatAsState(
        when {
            motion.feedback == 0 || pressed || liftPending || !highlighted -> 0f
            design.phantom -> motion.rotation * if (variant == 1) -.65f else .65f
            else -> cardTilt("${details.workTitle}:${details.context}:${details.unitTitle}:${details.metadata}")
        },
        tween(motion.selection, easing = motion.curve),
    )
    val reveal = animateFloatAsState(
        if (design.phantom && highlighted && !pressed && !liftPending) 1f else 0f,
        tween(motion.selection, easing = motion.curve), label = "Episode cutout reveal",
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .onGloballyPositioned {
                origin = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }
            .graphicsLayer { alpha = if (lifted) 0f else 1f }
            .onFocusChanged { artworkHasFocus = it.hasFocus }.focusGroup()
            .cardPreviewPointer(preview, enabled)) {
            if (design.phantom) {
                Box(Modifier.matchParentSize().graphicsLayer {
                    alpha = reveal.value
                    translationX = reveal.value * (if (variant == 1) 7.dp else (-7).dp).toPx()
                    translationY = reveal.value * 5.dp.toPx()
                    rotationZ = -tilt.value * .5f
                }.background(design.colors.accent, design.shape(SurfaceKind.Media, variant + 1)))
            }
            EpisodeCardFace(details, bitmap, Modifier.matchParentSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = tilt.value
                translationY = -reveal.value * 3.dp.toPx()
            }.focusRequester(focus).onPreviewKeyEvent {
                if (enabled && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                    onLift()
                    true
                } else false
            }.cardSecondaryClick(onLift).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .combinedClickable(
                    interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button,
                    onClickLabel = "عرض التفاصيل",
                    onLongClickLabel = "خيارات المشاهدة", onLongClick = if (actions.isNotEmpty()) onLift else null,
                    onClick = open,
                ), outlined = highlighted, showWatchedBadge = showWatchedBadge,
                directoryCard = directoryCard)
            if (onDetails != null && !workCard) {
                WorkIconButton("تفاصيل الحلقة", ViewerGlyph.Info, onDetails,
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(ViewerSurfaceTokens.touchTarget), enabled = enabled)
            }
            if (!lifted && (!revealPlayOnHover || (enabled && highlighted)) && onPlay != null && playLabel != null) {
                Box(Modifier.align(Alignment.Center)) {
                    EpisodeIconAction(playLabel, ViewerGlyph.FilledPlay, onPlay, enabled = enabled)
                }
            }
            if (!workCard && !directoryCard && !hasPlayAction && preview.visible && overlay?.active != true) {
                CardHoverPreview(details.banner, null, details.workTitle,
                    listOf(details.metadataLine, details.unitTitle).filter(String::isNotBlank).joinToString(" · "), "", null,
                    model, decodeImage, preview.popup, preview.leaving, watched = false,
                    open = { preview.visible = false; open() }, context = onLift, onScroll = { preview.scrolledAway = true })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⁨${details.unitTitle.ifBlank { details.workTitle }}⁩", Modifier.weight(1f).padding(horizontal = 3.dp),
                style = MaterialTheme.typography.titleMedium, maxLines = if (workCard) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (workCard && onDetails != null) EpisodeIconAction("تفاصيل الحلقة", ViewerGlyph.Info, onDetails, enabled = enabled, compact = true)
            if (workCard) EpisodeIconAction(
                if (details.watched) "إلغاء مشاهدة الحلقة" else "تعيين الحلقة كمُشاهدة",
                ViewerGlyph.Tick, { toggleWatched?.invoke() },
                enabled = enabled && toggleWatched != null, selected = details.watched, compact = true,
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
private fun EpisodeIconAction(
    label: String, glyph: ViewerGlyph, onClick: () -> Unit, enabled: Boolean, selected: Boolean? = null,
    compact: Boolean = false,
) {
    val quiet = compact && !Design.current.phantom
    ViewerTooltip(label, enabled = enabled) {
        DesignAction(label, onClick, if (quiet) Modifier else Modifier.size(ViewerSurfaceTokens.touchTarget),
            tone = if (quiet) ActionTone.Ghost else ActionTone.Outline,
            size = if (quiet) ActionSize.Small else ActionSize.Medium,
            enabled = enabled, selected = selected, icon = glyph, iconOnly = true, overArtwork = !quiet)
    }
}

@Composable
private fun EpisodeCardFace(
    details: EpisodeCardDetails, bitmap: ImageBitmap?, modifier: Modifier, outlined: Boolean = false,
    showWatchedBadge: Boolean = true,
    directoryCard: Boolean = false,
) {
    val design = Design.current
    val p = design.colors
    val dim by animateFloatAsState(if (details.watched && !outlined) (if (directoryCard) .15f else .28f) else 0f, tween(170))
    val ring by androidx.compose.animation.animateColorAsState(when {
        design.phantom && outlined -> p.ink
        directoryCard && !outlined -> Color.Transparent
        directoryCard && details.watched -> Color(0xFF66D9A5)
        directoryCard && details.progress != null -> Color(0xFFC9B7FF)
        outlined -> Color.White.copy(alpha = .58f)
        else -> Color.White.copy(alpha = .22f)
    })
    val shape = design.shape(SurfaceKind.Media, episodeSilhouette(details))
    val topTag = if (design.phantom) Modifier.offset(y = (-2).dp) else Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
    val bottomTag = if (design.phantom) Modifier.offset(y = 2.dp) else Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
    BoxWithConstraints(modifier.aspectRatio(16f / 9f)) {
        val paired = details.badge != null || details.airDateLabel != null
        val topWidth = maxWidth * (if (details.airDateLabel != null) .5f else if (paired) .64f else .94f)
        Box(Modifier.matchParentSize().clip(shape).background(p.raised)
            .border(if (directoryCard) 1.5.dp else 1.dp, ring, shape)) {
            if (bitmap != null) FramedArtwork(bitmap, Modifier.matchParentSize(), fit = false)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color(0x450A0A10), .35f to Color.Transparent, .65f to Color.Transparent, 1f to Color(0x550A0A10),
            )))
            if (details.watched) Box(Modifier.matchParentSize().graphicsLayer { alpha = dim }.background(Color(0xFF08090C)))
            details.progress?.let { progress ->
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = .16f))
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(if (design.phantom) p.accent else Color(0xFFE0D4FF)))
                }
            }
        }
        if (details.metadata.isNotBlank()) {
            EpisodeMark(details.metadata, Modifier.align(Alignment.TopStart).widthIn(max = topWidth).then(topTag),
                ViewerGlyph.Episodes)
        }
        val endTag = Modifier.align(Alignment.TopEnd).widthIn(max = maxWidth * if (details.airDateLabel != null) .5f else .36f).then(topTag)
        val dateTag = details.airDateLabel ?: details.airDate?.let { "⁦$it⁩" }
        if (dateTag != null) {
            val position = if (details.metadata.isNotBlank()) endTag
                else Modifier.align(Alignment.TopStart).widthIn(max = topWidth).then(topTag)
            EpisodeMark(dateTag, position, ViewerGlyph.Calendar.takeIf { details.metadata.isBlank() })
        }
        details.badge?.let { EpisodeMark(it, endTag) }
        if (details.watched && showWatchedBadge) {
            EpisodeMark("تمّت المشاهدة", Modifier.align(Alignment.BottomStart).then(bottomTag), ViewerGlyph.Tick,
                color = Color(0xFFAAE9CE), background = Color(0xF015382D))
        }
        details.runtime?.let { EpisodeMark("⁦$it⁩ د", Modifier.align(Alignment.BottomEnd).then(bottomTag)) }
    }
}

private fun episodeSilhouette(details: EpisodeCardDetails): Int =
    (details.workTitle.hashCode() * 31 + details.unitTitle.hashCode()).mod(3)

@Composable
private fun EpisodeMark(
    text: String, modifier: Modifier, icon: ViewerGlyph? = null,
    color: Color = Color.White, background: Color = Color(0xED141115),
) {
    CardCornerTag(modifier, color = color, fill = background) {
        if (icon != null) ViewerIcon(icon, color, Modifier.size(13.dp))
        if (text.isNotBlank()) Text(text, color = color, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
