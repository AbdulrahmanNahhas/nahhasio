package io.nahhasio.client

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal data class PlayerStatus(
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val paused: Boolean = false,
    val buffered: Double = 0.0,
    val buffering: Boolean = false,
)

internal data class PlayerTrack(val subtitle: Boolean, val id: Int, val language: String, val active: Boolean)

private val ink = Color(0xFFF9F8FF)
private val quiet = Color(0xFFD4D2DC)
private val accent = Color(0xFFABA7FF)

@Composable
internal fun PlayerChrome(
    title: String,
    detail: String?,
    status: PlayerStatus,
    tracks: List<PlayerTrack>,
    ready: Boolean,
    reconnecting: Boolean,
    fullscreen: Boolean,
    error: String?,
    back: () -> Unit,
    fullscreenToggle: () -> Unit,
    pause: () -> Unit,
    skip: (forward: Boolean) -> Unit,
    seek: (Double) -> Unit,
    selectTrack: (subtitle: Boolean, id: Int) -> Unit,
    sources: (() -> Unit)?,
    nextEpisode: (() -> Unit)?,
    controlsVisible: (Boolean) -> Unit,
    video: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Boolean?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val playerFocus = remember { FocusRequester() }
    val show: () -> Unit = { visible = true; activity++ }
    val pinned = !ready || reconnecting || status.paused || status.buffering || error != null ||
        menu != null || drag != null || focused
    LaunchedEffect(visible || pinned, ready) { if (ready) controlsVisible(visible || pinned) }
    LaunchedEffect(playerFocus) { playerFocus.requestFocus() }
    LaunchedEffect(activity, pinned) {
        if (pinned) visible = true else {
            delay(3_500)
            visible = false
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) show()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else {
                    show()
                    when (event.key) {
                        Key.F11 -> { fullscreenToggle(); true }
                        Key.Spacebar -> if (!focused && ready) { pause(); true } else false
                        Key.DirectionLeft -> if (!focused && ready) { skip(false); true } else false
                        Key.DirectionRight -> if (!focused && ready) { skip(true); true } else false
                        else -> false
                    }
                }
            }
            .focusRequester(playerFocus)
            .focusable(),
    ) {
        val compact = maxWidth < 570.dp || maxHeight < 380.dp
        val inset = if (compact) 12.dp else 24.dp
        video()
        Box(
            Modifier.fillMaxSize().focusProperties { canFocus = false }.clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                role = Role.Button, onClickLabel = "إظهار عناصر التحكم", onClick = show,
            ),
        )
        AnimatedVisibility(
            visible = visible || pinned, modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.focusGroup(),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.94f), Color.Transparent)))
                        .padding(horizontal = inset, vertical = if (compact) 8.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphButton("العودة", PlayerGlyph.Back, back)
                    Column(Modifier.weight(1f)) {
                        Text("⁨$title⁩", color = ink, style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        detail?.let {
                            Text("⁨$it⁩", color = quiet, style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    GlyphButton(
                        if (fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة",
                        if (fullscreen) PlayerGlyph.Minimize else PlayerGlyph.Fullscreen,
                        fullscreenToggle,
                    )
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.98f))))
                        .padding(start = inset, end = inset, top = 18.dp, bottom = if (compact) 8.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (status.duration > 0) {
                        Timeline(status, drag, { drag = it }, {
                            drag?.let { seek(it.toDouble() * status.duration) }
                            drag = null
                            show()
                        })
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlyphButton(
                            if (status.paused) "متابعة" else "إيقاف مؤقت",
                            if (status.paused) PlayerGlyph.Play else PlayerGlyph.Pause,
                            pause, ready, main = true,
                        )
                        PlayerChip("⁦−10⁩ ث", ready, "الرجوع عشر ثوانٍ") { skip(false) }
                        PlayerChip("⁦+10⁩ ث", ready, "التقديم عشر ثوانٍ") { skip(true) }
                        if (nextEpisode != null) PlayerChip("الحلقة التالية", onClick = nextEpisode)
                        if (sources != null) PlayerChip("المصادر", onClick = sources)
                        for (subtitle in listOf(false, true)) {
                            val options = tracks.filter { it.subtitle == subtitle }
                            if (options.isNotEmpty()) {
                                Box {
                                    PlayerChip(if (subtitle) "الترجمة" else "الصوت") { menu = subtitle }
                                    DropdownMenu(expanded = menu == subtitle, onDismissRequest = { menu = null }) {
                                        if (subtitle) TrackItem("إيقاف الترجمة", options.none { it.active }) {
                                            menu = null
                                            selectTrack(true, 0)
                                        }
                                        for (track in options) {
                                            TrackItem(trackLabel(track), track.active) {
                                                menu = null
                                                selectTrack(subtitle, track.id)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (error != null || !ready || status.buffering || reconnecting) {
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = inset)
                    .background(Color(0xEF15141B), RoundedCornerShape(18.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (error == null) CircularProgressIndicator(Modifier.size(24.dp), color = accent, strokeWidth = 2.dp)
                Text(error ?: when {
                    reconnecting -> "جارٍ إعادة الاتصال بالخادم…"
                    status.buffering -> "جارٍ تخزين الفيديو مؤقتًا…"
                    else -> "جارٍ فتح الفيديو…"
                }, color = ink)
                if (error != null && sources != null) PlayerChip("العودة إلى المصادر", onClick = sources)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun Timeline(status: PlayerStatus, drag: Float?, change: (Float) -> Unit, finish: () -> Unit) {
    val played = drag ?: (status.position / status.duration).toFloat().coerceIn(0f, 1f)
    val buffered = (status.buffered / status.duration).toFloat().coerceIn(0f, 1f)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(videoTime(played * status.duration), style = MaterialTheme.typography.labelMedium, color = ink)
            Text(videoTime(status.duration), style = MaterialTheme.typography.labelMedium, color = quiet)
        }
        Slider(
            value = played, onValueChange = change, onValueChangeFinished = finish,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "موضع التشغيل" },
            thumb = { Box(Modifier.size(12.dp).background(accent, CircleShape)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                    val corner = CornerRadius(size.height / 2)
                    drawRoundRect(ink.copy(alpha = 0.23f), cornerRadius = corner)
                    if (buffered > 0) drawRoundRect(ink.copy(alpha = 0.45f), size = Size(size.width * buffered, size.height), cornerRadius = corner)
                    if (played > 0) drawRoundRect(accent, size = Size(size.width * played, size.height), cornerRadius = corner)
                }
            },
        )
    }
}

private fun videoTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total / 60 % 60).toString().padStart(if (hours > 0) 2 else 1, '0')
    val rest = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:$minutes:$rest" else "$minutes:$rest"
}

@Composable
private fun TrackItem(label: String, active: Boolean, select: () -> Unit) {
    DropdownMenuItem(
        text = { Text(if (active) "✓  $label" else label) },
        modifier = Modifier.semantics { selected = active },
        onClick = select,
    )
}

private fun trackLabel(track: PlayerTrack): String {
    val language = when (track.language.lowercase().substringBefore('-')) {
        "ar", "ara" -> "العربية"
        "en", "eng" -> "الإنجليزية"
        "", "und" -> "لغة غير معروفة"
        else -> "⁦${track.language}⁩"
    }
    return "$language · ${track.id}"
}

@Composable
private fun PlayerChip(label: String, enabled: Boolean = true, spoken: String? = null, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp)).background(ink.copy(alpha = 0.12f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink.copy(alpha = if (enabled) 1f else 0.5f), style = MaterialTheme.typography.labelLarge)
    }
}

private enum class PlayerGlyph { Back, Fullscreen, Minimize, Play, Pause }

@Composable
private fun GlyphButton(
    label: String, glyph: PlayerGlyph, action: () -> Unit, enabled: Boolean = true, main: Boolean = false,
) {
    Box(
        Modifier.size(if (main) 46.dp else 42.dp).clip(CircleShape)
            .background(if (main) accent else Color.Black.copy(alpha = 0.52f))
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val color = (if (main) Color(0xFF171329) else ink).copy(alpha = if (enabled) 1f else 0.5f)
        Canvas(Modifier.size(20.dp)) {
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
                    line(.35f, .2f, .35f, .8f)
                    line(.65f, .2f, .65f, .8f)
                }
                PlayerGlyph.Play -> drawPath(
                    Path().apply {
                        moveTo(size.width * .32f, size.height * .15f)
                        lineTo(size.width * .84f, size.height * .5f)
                        lineTo(size.width * .32f, size.height * .85f)
                        close()
                    }, color,
                )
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
    }
}
