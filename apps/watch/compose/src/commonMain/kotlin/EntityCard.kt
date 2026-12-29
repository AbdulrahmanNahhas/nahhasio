package io.nahhasio.client

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.interaction.collectIsPressedAsState
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class EntityCardKind { Person, Studio }

/** Used by Work credits and directory grids; the caller owns route and artwork loading. */
@Composable
internal fun EntityCard(
    label: String, kind: EntityCardKind, art: ImageBitmap?, open: (() -> Unit)?,
    modifier: Modifier = Modifier, details: String = "", aspectRatio: Float? = null,
    entityId: String? = null, metadata: @Composable ColumnScope.() -> Unit = {},
) {
    val studio = kind == EntityCardKind.Studio
    val edit = contextEditAction(if (studio) ContextKind.Studio else ContextKind.Person, entityId)
    val logoBackground by rememberEntityBackground(studio, art)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focusVisible = focused && LocalViewerKeyboardNavigation.current && LocalWindowInfo.current.isWindowFocused
    val highlighted = open != null && (hovered || focusVisible)
    val design = Design.current
    val variant = (entityId ?: label).hashCode().mod(3)
    val overlay = LocalCardOverlay.current
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val ratio = aspectRatio ?: if (studio) 1f else .8f
    val motion = design.motion
    val (pending, lift) = rememberCardLiftPress {
        if (open != null) overlay?.show(CardLift(
            token, if (motion.feedback > 0) bounds.pressedCardBounds() else bounds, ratio, 310.dp, label, details,
            listOf(CardLiftAction(if (studio) "افتح الاستوديو" else "افتح صفحة الصانع",
                if (studio) ViewerGlyph.Studio else ViewerGlyph.People, open)) +
                listOfNotNull(edit),
            { focus.requestFocus() },
        ) { EntityArtwork(label, studio, art, logoBackground, true, it.fillMaxSize(), variant) })
    }
    val scale by rememberWorkCardScale(pressed || pending, focusVisible, hovered && open != null)
    val tilt by animateFloatAsState(
        if (!pressed && !pending && highlighted && motion.feedback > 0) cardTilt(label) else 0f, tween(155),
    )
    Column(modifier.focusRequester(focus)
        .onPreviewKeyEvent {
            if (open != null && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                lift()
                true
            } else false
        }.cardSecondaryClick { if (open != null) lift() }
        .then(if (open != null) Modifier.hoverable(interaction).pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .combinedClickable(interactionSource = interaction, indication = null, role = Role.Button, enabled = open != null,
            onLongClickLabel = "خيارات البطاقة", onLongClick = lift, onClick = { open?.invoke() }),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio)
            .onGloballyPositioned { bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }) {
            EntityArtwork(label, studio, art, logoBackground, highlighted, Modifier.matchParentSize().graphicsLayer {
                alpha = if (overlay?.isLifted(token) == true) 0f else 1f
                scaleX = scale
                scaleY = scale
                rotationZ = tilt
            }, variant)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("⁨$label⁩", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            metadata()
        }
    }
}

@Composable
internal fun EntityPortrait(label: String, kind: EntityCardKind, art: ImageBitmap?, modifier: Modifier) {
    val studio = kind == EntityCardKind.Studio
    val logoBackground by rememberEntityBackground(studio, art)
    EntityArtwork(label, studio, art, logoBackground, false, modifier)
}

@Composable
private fun rememberEntityBackground(studio: Boolean, art: ImageBitmap?) = produceState<Color?>(null, studio, art) {
    value = if (studio && art != null) withContext(Dispatchers.Default) { studioCornerColor(art) } else null
}

@Composable
private fun EntityArtwork(label: String, studio: Boolean, art: ImageBitmap?, logoBackground: Color?, focusVisible: Boolean,
    modifier: Modifier, variant: Int = 0,
) {
        Surface(modifier,
            shape = Design.current.shape(SurfaceKind.Card, variant),
            color = if (studio && art != null) logoBackground ?: Color.White else Color(0xFF27282A),
            border = BorderStroke(1.dp, if (focusVisible) MaterialTheme.colorScheme.primary else viewerLine)) {
            Box(contentAlignment = Alignment.Center) {
                if (art != null) {
                    if (studio) Image(art, null, Modifier.fillMaxSize(if (logoBackground == null) .82f else .94f),
                        contentScale = ContentScale.Fit)
                    else Image(art, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
                } else if (studio) {
                    ViewerIcon(ViewerGlyph.Studio, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(34.dp))
                } else {
                    Text(label.firstOrNull()?.toString().orEmpty(), style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
}

private fun studioCornerColor(image: ImageBitmap): Color? = runCatching {
    val pixels = IntArray(4)
    repeat(4) { i ->
        image.readPixels(pixels, startX = if (i % 2 == 0) 0 else image.width - 1,
            startY = if (i < 2) 0 else image.height - 1, width = 1, height = 1, bufferOffset = i, stride = 1)
    }
    if (pixels.any { it ushr 24 < 250 }) return null
    val channels = listOf(16, 8, 0).map { shift -> pixels.map { it ushr shift and 0xff } }
    if (channels.any { it.max() - it.min() > 18 }) return null
    Color(channels[0].sum() / 4, channels[1].sum() / 4, channels[2].sum() / 4)
}.getOrNull()
