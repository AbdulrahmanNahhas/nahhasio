package io.nahhasio.client.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

@Composable
internal fun DesignProgress(progress: Float, modifier: Modifier = Modifier) {
    val p = Design.current.colors
    LinearProgressIndicator({ progress.coerceIn(0f, 1f) }, modifier, color = p.accent, trackColor = p.raised)
}

@Composable
internal fun DesignEmpty(title: String, description: String, glyph: ViewerGlyph) {
    val p = Design.current.colors
    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ViewerIcon(glyph, p.muted, Modifier.size(26.dp))
        Text(title, color = p.ink, style = MaterialTheme.typography.titleMedium)
        Text(description, color = p.muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun DesignToast(visible: Boolean, text: String, dismiss: () -> Unit) {
    val t = Design.current
    val p = t.colors
    androidx.compose.animation.AnimatedVisibility(
        visible,
        enter = if (t.motion.enter == 0) androidx.compose.animation.EnterTransition.None
        else androidx.compose.animation.slideInVertically { it / 2 },
        exit = if (t.motion.exit == 0) androidx.compose.animation.ExitTransition.None
        else androidx.compose.animation.shrinkVertically(),
    ) {
        Row(
            Modifier.fillMaxWidth().background(p.raised, t.shape(SurfaceKind.Card))
                .padding(start = 16.dp, end = 8.dp, top = 3.dp, bottom = 3.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ViewerIcon(ViewerGlyph.Check, p.ink)
            Text(text, Modifier.weight(1f), color = p.ink)
            DesignAction("إغلاق الإشعار", dismiss, tone = ActionTone.Ghost, icon = ViewerGlyph.Close, iconOnly = true)
        }
    }
}

@Composable
internal fun DesignListItem(title: String, subtitle: String, glyph: ViewerGlyph, modifier: Modifier = Modifier) {
    val p = Design.current.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ViewerIcon(glyph, p.ink, Modifier.size(22.dp))
        Column {
            Text(title, color = p.ink, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = p.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

internal data class MediaSample(val title: String, val detail: String, val palette: Color, val glyph: ViewerGlyph)

@Composable
internal fun DesignArtwork(color: Color, modifier: Modifier = Modifier) {
    val phantom = Design.current.phantom
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF171230), color, Color(0xFF140F27))))
        val w = size.width
        val h = size.height
        drawCircle(Color(0xFFF9DCC8).copy(alpha = .8f), minOf(w, h) * .19f, Offset(w * .66f, h * .38f))
        val silhouette = Path().apply {
            moveTo(0f, h * .76f)
            lineTo(w * .31f, h * .48f)
            lineTo(w * .52f, h * .72f)
            lineTo(w * .84f, h * .55f)
            lineTo(w, h * .68f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(silhouette, Color(0xFF160E23))
        if (phantom) {
            val slash = Path().apply {
                moveTo(w * .68f, h)
                lineTo(w, h * .4f)
                lineTo(w, h)
                close()
            }
            drawPath(slash, Color(0xFFE62348).copy(alpha = .8f))
        }
    }
}

@Composable
internal fun DesignMediaShelf(items: List<MediaSample>, active: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((index, item) in items.withIndex()) {
            DesignMediaCard(item, index == active, { select(index) }, Modifier.width(190.dp))
        }
    }
}

@Composable
internal fun DesignMediaCard(item: MediaSample, selected: Boolean, select: () -> Unit, modifier: Modifier = Modifier) {
    val theme = Design.current
    DesignPanel(modifier, highlighted = selected) {
        DesignArtwork(item.palette, Modifier.fillMaxWidth().aspectRatio(if (item.glyph == ViewerGlyph.Poster) .9f else 16f / 10f)
            .clip(theme.shape(SurfaceKind.Card, 1)))
        DesignListItem(item.title, item.detail, item.glyph)
        DesignAction(if (selected) "مختار" else "اختيار", select, selected = selected, tone = ActionTone.Outline, size = ActionSize.Small)
    }
}

@Composable
internal fun DesignPlayback(item: MediaSample, playing: Boolean, toggle: () -> Unit, position: Float, seek: (Float) -> Unit) {
    val t = Design.current
    Box(Modifier.fillMaxWidth().height(240.dp).clip(t.shape(SurfaceKind.Card))) {
        DesignArtwork(item.palette, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEB120F18)))))
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().designGlass().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(item.title, color = Color.White, style = MaterialTheme.typography.titleLarge)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                DesignSlider("موضع التشغيل", position, seek, Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignAction(if (playing) "إيقاف مؤقت" else "تشغيل", toggle, iconOnly = true,
                    icon = if (playing) ViewerGlyph.Pause else ViewerGlyph.Play)
                Text("⁦${(position * 24).toInt()}:00 / 24:00⁩", color = Color.White)
            }
        }
    }
}

@Composable
internal fun Modifier.designGlass(haze: HazeState? = null): Modifier {
    val t = Design.current
    val shape = t.shape(SurfaceKind.Card)
    if (t.phantom) return clip(shape).background(Color(0xE31A111A)).border(1.dp, t.colors.accent, shape)
    if (haze != null) return viewerGlass(haze, RoundedCornerShape(t.settings.radius.coerceIn(0, 30).dp))
    return clip(shape).background(Color(0xB9252232)).border(1.dp, Color.White.copy(alpha = .17f), shape)
}
