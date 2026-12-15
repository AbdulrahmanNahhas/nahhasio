package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.ViewerTooltip
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.viewerButtonMotion
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun PlayerTimeline(status: PlayerStatus, drag: Float?, change: (Float) -> Unit, finish: () -> Unit) {
    val played = drag ?: (status.position / status.duration).toFloat().coerceIn(0f, 1f)
    val buffered = (status.buffered / status.duration).toFloat().coerceIn(0f, 1f)
    val interactive = remember { MutableInteractionSource() }
    val hovered by interactive.collectIsHoveredAsState()
    val focused by interactive.collectIsFocusedAsState()
    val active = hovered || (focused && LocalViewerKeyboardNavigation.current) || drag != null
    val thumbSize by animateDpAsState(if (active) 12.dp else 0.dp, tween(140))
    val trackHeight by animateDpAsState(if (active) 10.dp else 6.dp, tween(140))
    val accent = playerInk
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Slider(
            value = played, onValueChange = change, onValueChangeFinished = finish,
            interactionSource = interactive,
            modifier = Modifier.fillMaxWidth().height(ViewerSurfaceTokens.touchTarget).hoverable(interactive).semantics { contentDescription = "موضع التشغيل" },
            thumb = {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(thumbSize).background(playerInk, CircleShape))
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(trackHeight)) {
                    val corner = CornerRadius(size.height / 2)
                    drawRoundRect(playerInk.copy(alpha = 0.23f), cornerRadius = corner)
                    if (buffered > 0) drawRoundRect(accent.copy(alpha = 0.45f), size = Size(size.width * buffered, size.height), cornerRadius = corner)
                    if (played > 0) drawRoundRect(accent, size = Size(size.width * played, size.height), cornerRadius = corner)
                }
            },
        )
    }
}

internal fun videoTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total / 60 % 60).toString().padStart(if (hours > 0) 2 else 1, '0')
    val rest = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:$minutes:$rest" else "$minutes:$rest"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VolumeSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier, enabled: Boolean) {
    val ink = playerInk.copy(alpha = if (enabled) 1f else .4f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Slider(value, onChange, modifier.height(ViewerSurfaceTokens.touchTarget)
            .semantics { contentDescription = "مستوى الصوت" }, enabled = enabled,
            thumb = { Box(Modifier.size(12.dp).background(ink, CircleShape)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val corners = CornerRadius(size.height / 2)
                    drawRoundRect(ink.copy(alpha = .3f), cornerRadius = corners)
                    if (value > 0) drawRoundRect(ink, size = Size(size.width * value.coerceIn(0f, 1f), size.height),
                        cornerRadius = corners)
                }
            },
        )
    }
}

internal enum class PlayerGlyph { Back, Fullscreen, Minimize, Play, Pause, Rewind, Forward, Next, Episodes, Sources, Audio, Captions, Volume, Speed, Fit, Download, Network, Info, Chat, Close, Lock }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerAction(
    label: String,
    glyph: PlayerGlyph,
    action: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    main: Boolean = false,
    showLabel: Boolean = false,
    transport: Boolean = false,
    onScrim: Boolean = false,
    actionSize: Dp = ViewerSurfaceTokens.touchTarget,
    accessibleLabel: String = label,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    val hovered by interaction.collectIsHoveredAsState()
    val color = (if (main && enabled) Color(0xFF151517) else playerInk).copy(alpha = if (enabled) 1f else .5f)
    val shape = Design.current.shape(SurfaceKind.Control)
    ViewerTooltip(accessibleLabel, enabled = glyph != PlayerGlyph.Close) {
        Row(
            modifier.height(actionSize).then(if (showLabel) Modifier else Modifier.width(actionSize))
                .viewerButtonMotion(interaction, enabled)
                .clip(shape)
                .then(if (main || transport) Modifier.background(Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = .42f), Color.Transparent))) else Modifier)
                .background(when {
                    main && enabled -> if (hovered) Color(0xFFDCDCE1) else playerInk
                    hovered || keyboardFocus -> Color(0xBB4B4A52)
                    onScrim -> Color.Black.copy(alpha = .36f)
                    else -> Color.Transparent
                }).then(if (keyboardFocus) Modifier.border(1.dp, playerInk, shape) else Modifier)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = action)
                .semantics { if (!showLabel || accessibleLabel != label) contentDescription = accessibleLabel }
                .padding(horizontal = if (showLabel) 12.dp else 0.dp),
            horizontalArrangement = if (showLabel) Arrangement.spacedBy(7.dp) else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(if (main) actionSize * .65f else if (transport) actionSize * .54f else 20.dp)) {
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(color, Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2),
                        strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                when (glyph) {
                    PlayerGlyph.Back -> {
                        line(.15f, .5f, .82f, .5f)
                        line(.82f, .5f, .53f, .22f)
                        line(.82f, .5f, .53f, .78f)
                    }
                    PlayerGlyph.Pause -> {
                        for (x in listOf(.27f, .57f)) drawRoundRect(color,
                            Offset(size.width * x, size.height * .19f), Size(size.width * .16f, size.height * .62f),
                            CornerRadius(size.width * .035f))
                    }
                    PlayerGlyph.Play -> drawPath(
                        Path().apply {
                            moveTo(size.width * .32f, size.height * .15f)
                            lineTo(size.width * .84f, size.height * .5f)
                            lineTo(size.width * .32f, size.height * .85f)
                            close()
                        }, color,
                    )
                    PlayerGlyph.Rewind, PlayerGlyph.Forward -> {
                        val flip = glyph == PlayerGlyph.Forward
                        fun x(value: Float) = if (flip) 1 - value else value
                        drawArc(color, if (flip) -130f else -50f, if (flip) -270f else 270f, false,
                            Offset(size.width * .15f, size.height * .18f), Size(size.width * .7f, size.height * .7f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx(), cap = StrokeCap.Round))
                        line(x(.21f), .14f, x(.21f), .38f)
                        line(x(.21f), .38f, x(.43f), .38f)
                        line(.42f, .52f, .42f, .71f)
                        line(.57f, .52f, .66f, .52f); line(.66f, .52f, .66f, .71f)
                        line(.66f, .71f, .57f, .71f); line(.57f, .71f, .57f, .52f)
                    }
                    PlayerGlyph.Next -> {
                        line(.71f, .22f, .71f, .78f); line(.28f, .22f, .28f, .78f)
                        line(.28f, .22f, .67f, .5f); line(.67f, .5f, .28f, .78f)
                    }
                    PlayerGlyph.Episodes -> {
                        for (y in listOf(.24f, .50f, .76f)) {
                            line(.12f, y, .20f, y); line(.36f, y, .87f, y)
                        }
                    }
                    PlayerGlyph.Sources -> {
                        for (step in listOf(0f, .19f, .37f)) {
                            if (step == 0f) {
                                line(.12f, .30f, .5f, .12f); line(.5f, .12f, .88f, .30f)
                            }
                            line(.12f, .30f + step, .5f, .50f + step); line(.5f, .50f + step, .88f, .30f + step)
                        }
                    }
                    PlayerGlyph.Audio -> {
                        for ((x, h) in listOf(.17f to .19f, .34f to .42f, .5f to .72f, .66f to .42f, .83f to .19f)) {
                            line(x, .5f - h / 2, x, .5f + h / 2)
                        }
                    }
                    PlayerGlyph.Captions -> {
                        drawRoundRect(color, Offset(size.width * .09f, size.height * .20f), Size(size.width * .82f, size.height * .6f),
                            CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()))
                        line(.24f, .45f, .44f, .45f); line(.55f, .45f, .75f, .45f)
                        line(.24f, .61f, .61f, .61f); line(.70f, .61f, .76f, .61f)
                    }
                    PlayerGlyph.Volume -> {
                        line(.15f,.38f,.34f,.38f); line(.34f,.38f,.57f,.16f); line(.57f,.16f,.57f,.84f)
                        line(.57f,.84f,.34f,.62f); line(.34f,.62f,.15f,.62f); line(.15f,.62f,.15f,.38f)
                        line(.72f,.30f,.84f,.50f); line(.84f,.50f,.72f,.70f)
                    }
                    PlayerGlyph.Speed -> {
                        drawArc(color, 190f, 160f, false, Offset(size.width * .1f,size.height * .18f),
                            Size(size.width * .8f,size.height * .72f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()))
                        line(.50f,.62f,.73f,.34f); line(.22f,.72f,.78f,.72f)
                    }
                    PlayerGlyph.Fit -> {
                        line(.10f,.22f,.90f,.22f); line(.90f,.22f,.90f,.78f); line(.90f,.78f,.10f,.78f); line(.10f,.78f,.10f,.22f)
                        line(.27f,.40f,.73f,.40f); line(.27f,.60f,.73f,.60f)
                    }
                    PlayerGlyph.Download -> {
                        line(.5f,.14f,.5f,.67f); line(.30f,.49f,.5f,.67f); line(.70f,.49f,.5f,.67f); line(.21f,.83f,.79f,.83f)
                    }
                    PlayerGlyph.Network -> {
                        line(.19f,.81f,.19f,.62f); line(.40f,.81f,.40f,.48f); line(.61f,.81f,.61f,.32f); line(.82f,.81f,.82f,.17f)
                    }
                    PlayerGlyph.Chat -> {
                        line(.16f, .18f, .84f, .18f); line(.84f, .18f, .84f, .68f)
                        line(.84f, .68f, .50f, .68f); line(.50f, .68f, .30f, .84f)
                        line(.30f, .84f, .30f, .68f); line(.30f, .68f, .16f, .68f); line(.16f, .68f, .16f, .18f)
                    }
                    PlayerGlyph.Info -> {
                        drawCircle(color, size.minDimension * .40f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()))
                        line(.50f,.47f,.50f,.70f)
                        drawCircle(color, 1.dp.toPx(), Offset(size.width * .50f, size.height * .33f))
                    }
                    PlayerGlyph.Close -> { line(.25f, .25f, .75f, .75f); line(.25f, .75f, .75f, .25f) }
                    PlayerGlyph.Lock -> {
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx())
                        drawRoundRect(color, Offset(size.width * .19f, size.height * .43f),
                            Size(size.width * .62f, size.height * .46f), CornerRadius(2.dp.toPx()), style = stroke)
                        drawArc(color, 180f, 180f, false, Offset(size.width * .32f, size.height * .13f),
                            Size(size.width * .36f, size.height * .57f), style = stroke)
                        line(.50f, .62f, .50f, .72f)
                    }
                    PlayerGlyph.Fullscreen, PlayerGlyph.Minimize -> {
                        val outer = if (glyph == PlayerGlyph.Fullscreen) .17f else .38f
                        val inner = if (glyph == PlayerGlyph.Fullscreen) .38f else .17f
                        for (x in listOf(false, true)) for (y in listOf(false, true)) {
                            fun mirror(value: Float, flip: Boolean) = if (flip) 1 - value else value
                            val x1 = mirror(outer, x)
                            val y1 = mirror(outer, y)
                            line(x1, y1, mirror(inner, x), y1)
                            line(x1, y1, x1, mirror(inner, y))
                        }
                    }
                }
            }
            if (showLabel) Text(label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
