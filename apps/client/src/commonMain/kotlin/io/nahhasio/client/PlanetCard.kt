package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PlanetCard(
    name: String, icon: String, primary: String, secondary: String, artwork: ImageBitmap?,
    modifier: Modifier = Modifier, workCount: Int? = null, planetId: String? = null, open: () -> Unit,
) {
    val tint = planetColor(primary) ?: Color(0xFF804669)
    val accent = planetColor(secondary) ?: Color(0xFF30172D)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val highlighted = hovered || (focused && LocalViewerKeyboardNavigation.current)
    val overlay = LocalCardOverlay.current
    val edit = contextEditAction(ContextKind.Planet, planetId)
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val (pending, lift) = rememberCardLiftPress {
        overlay?.show(CardLift(
            token, bounds.pressedCardBounds(), 16f / 9f, 520.dp, name, workCount?.let { "$it عمل" } ?: "كوكب",
            listOf(CardLiftAction("افتح صفحة الكوكب", ViewerGlyph.Orbit, open)) +
                listOfNotNull(edit),
            { focus.requestFocus() },
        ) { PlanetArtwork(name, icon, tint, accent, artwork, true, it.fillMaxSize(), workCount) })
    }
    val scale by animateFloatAsState(
        when { pending || pressed -> cardLiftPressScale; highlighted -> 1.025f; else -> 1f },
        tween(130),
    )
    val tilt by animateFloatAsState(if (highlighted && !pending && !pressed) cardTilt(name) else 0f, tween(155))
    PlanetArtwork(name, icon, tint, accent, artwork, highlighted,
        modifier.fillMaxWidth().aspectRatio(16f / 9f).onGloballyPositioned {
            bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
        }.focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                lift()
                true
            } else false
        }.graphicsLayer {
            alpha = if (overlay?.isLifted(token) == true) 0f else 1f
            scaleX = scale
            scaleY = scale
            rotationZ = tilt
        }.cardSecondaryClick(lift).hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .combinedClickable(interactionSource = interaction, indication = null, role = Role.Button,
                onLongClickLabel = "خيارات البطاقة", onLongClick = lift, onClick = open), workCount)
}

@Composable
internal fun PlanetEmblem(icon: String, primary: String, secondary: String, artwork: ImageBitmap?, modifier: Modifier) {
    PlanetArtwork("", icon, planetColor(primary) ?: Color(0xFF804669), planetColor(secondary) ?: Color(0xFF30172D),
        artwork, false, modifier, emblem = true)
}

@Composable
internal fun PlanetCardPreview(name: String, icon: String, primary: String, secondary: String, artwork: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    PlanetArtwork(name, icon, planetColor(primary) ?: Color(0xFF804669), planetColor(secondary) ?: Color(0xFF30172D),
        artwork, false, modifier.aspectRatio(16f / 9f))
}

@Composable
private fun PlanetArtwork(
    name: String, icon: String, tint: Color, accent: Color, artwork: ImageBitmap?,
    highlighted: Boolean, modifier: Modifier, workCount: Int? = null, emblem: Boolean = false,
) {
    val design = Design.current
    Surface(modifier, shape = design.shape(if (emblem) SurfaceKind.Control else SurfaceKind.Card, 1),
        color = design.colors.panel,
        border = BorderStroke(if (highlighted) 2.dp else 1.dp, if (highlighted) tint else tint.copy(alpha = .64f))) {
        Box(contentAlignment = if (emblem) Alignment.Center else Alignment.BottomStart) {
            artwork?.let {
                Image(it, null, Modifier.matchParentSize().then(if (emblem) Modifier.blur(12.dp) else Modifier),
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.tint(lerp(tint, accent, .35f), BlendMode.Color))
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to tint.copy(alpha = if (artwork == null) .5f else .32f),
                .55f to accent.copy(alpha = if (artwork == null) .45f else .15f),
                1f to Color(0xF40C0810),
            )))
            if (emblem) {
                Box(Modifier.matchParentSize().background(Color(0x3D080410)))
                PlanetIcon(icon, 48)
            } else {
                val compact = workCount != null
                Row(Modifier.fillMaxWidth().padding(horizontal = if (design.phantom) 15.dp else 12.dp,
                    vertical = if (design.phantom) 13.dp else 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 34.dp else 40.dp).background(Color.Black.copy(alpha = .32f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        PlanetIcon(icon, if (compact) 18 else 24)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("⁨$name⁩", color = Color.White, fontWeight = FontWeight.SemiBold,
                            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
                        if (workCount != null) Text("$workCount عمل", color = Color.White.copy(alpha = .82f),
                            style = MaterialTheme.typography.labelSmall)
                    }
                    if (!compact) ViewerIcon(ViewerGlyph.Forward, Color.White.copy(alpha = .8f), Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun PlanetIcon(icon: String, size: Int) {
    if (icon.isNotBlank()) Text(icon, color = Color.White, fontSize = size.sp, lineHeight = (size + 4).sp)
    else ViewerIcon(ViewerGlyph.Orbit, Color.White, Modifier.size((size - 5).dp))
}

internal fun planetColor(value: String): Color? =
    value.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000L or it) }
