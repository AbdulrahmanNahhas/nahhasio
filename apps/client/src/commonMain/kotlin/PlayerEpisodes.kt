package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch

internal class PlayerEpisodes(
    val workId: String,
    val strips: List<EpisodeStrip>,
    val currentStrip: Int,
    val currentEpisode: Int,
    val play: (EpisodeFrame) -> Boolean,
)

internal data class EpisodeStrip(val id: String, val title: String, val frames: List<EpisodeFrame>)

internal class EpisodeFrame(
    val installmentId: String,
    val episodeId: String?,
    val label: String,
    val title: String,
    val playable: Boolean,
    val watched: Boolean,
    val artwork: @Composable (Modifier) -> Unit,
)

internal fun playerEpisodes(
    work: WorkRoute?, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): PlayerEpisodes? {
    val detail = work?.detail ?: return null
    val parts = detail.installments.sortedBy { it.position }
    val currentStrip = parts.indexOfFirst { it.id == work.installmentId }
    if (currentStrip < 0 || parts.size == 1 && parts.single().episodes.size < 2) return null
    val downloads = model.state.value.deviceDownloads.orEmpty()
    val viewing = work.viewing?.units.orEmpty().associateBy { it.installmentId to it.episodeId }
    val strips = parts.map { part ->
        val episodes = part.episodes.sortedBy { it.position }
        EpisodeStrip(part.id, part.title, episodes.ifEmpty { listOf(null) }.map { episode ->
            val still = episode?.still ?: detail.banner
            val label = episode?.let { episodeLabel(it.number) } ?: "إصدار مستقل"
            EpisodeFrame(
                part.id, episode?.id, label, episode?.title?.takeIf(String::isNotBlank) ?: if (episode == null) part.title else label,
                detail.playbackChoice(part.id, episode?.id, downloads) != null,
                viewing[part.id to episode?.id]?.isPlayed == true,
            ) { modifier ->
                if (still != null) CatalogArtwork(still, 480, modifier, model, decodeImage)
            }
        })
    }
    val currentEpisode = strips[currentStrip].frames.indexOfFirst { it.episodeId == work.episode?.id }.coerceAtLeast(0)
    return PlayerEpisodes(work.id, strips, currentStrip, currentEpisode) { frame ->
        model.switchWatchUnit(frame.installmentId, frame.episodeId)
    }
}

internal fun LayoutCoordinates.playerBounds(): Rect =
    Rect(positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))

@Composable
internal fun EpisodeFilmstrip(
    episodes: PlayerEpisodes, title: String, status: PlayerStatus, live: Boolean,
    onDock: (Rect?) -> Unit, onViewport: (Rect) -> Unit, dismiss: () -> Unit,
) {
    val design = Design.current
    val accent = if (design.phantom) Color(0xFFFF718A) else Color(0xFFA0E2DE)
    val ground = if (design.phantom) Color(0xFF15111A) else Color(0xFF121A21)
    val tint = if (design.phantom) Color(0xFF35222F) else Color(0xFF233B43)
    val closeFocus = remember { FocusRequester() }
    val currentFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val latestDock by rememberUpdatedState(onDock)
    val offsets = remember(episodes.strips) { episodes.strips.runningFold(0) { count, strip -> count + 1 + strip.frames.size }.dropLast(1) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint, ground, ground)))) {
        val narrow = maxWidth < 690.dp
        val columns = if (narrow) 2 else 4
        val gap = if (narrow) 8.dp else 12.dp
        val inset = if (narrow) 12.dp else 24.dp
        val firstItem = offsets[episodes.currentStrip] +
            if (episodes.currentEpisode < columns) 0 else 1 + episodes.currentEpisode / columns * columns
        val grid = rememberLazyGridState(initialFirstVisibleItemIndex = firstItem)
        val currentStrip by remember(grid, offsets) {
            derivedStateOf { offsets.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceAtLeast(0) }
        }

        LaunchedEffect(episodes.workId) {
            withFrameNanos { }
            if (!runCatching { currentFocus.requestFocus() }.getOrDefault(false)) closeFocus.requestFocus()
        }

        Column(Modifier.fillMaxSize().padding(top = if (maxHeight < 430.dp) 6.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 1220.dp).fillMaxWidth().padding(horizontal = inset, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("⁨$title⁩", color = accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("الحلقات والإصدارات", Modifier.semantics { heading() }, color = playerInk,
                        style = if (narrow) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                }
                PlayerAction("العودة إلى الفيديو", PlayerGlyph.Minimize, dismiss, Modifier.focusRequester(closeFocus),
                    showLabel = !narrow, onScrim = true)
            }
            if (episodes.strips.size > 1) {
                LazyRow(Modifier.widthIn(max = 1220.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = inset, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(episodes.strips, key = { _, strip -> strip.id }) { index, strip ->
                        DesignAction(strip.title, { scope.launch { grid.animateScrollToItem(offsets[index]) } },
                            size = ActionSize.Small, tone = ActionTone.Outline, selected = index == currentStrip)
                    }
                }
            }

            LazyVerticalGrid(GridCells.Fixed(columns),
                Modifier.widthIn(max = 1220.dp).fillMaxWidth().weight(1f)
                    .onGloballyPositioned { onViewport(it.playerBounds()) },
                state = grid, contentPadding = PaddingValues(start = inset, end = inset, top = 7.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                episodes.strips.forEachIndexed { index, strip ->
                    item(key = "slate:${strip.id}", span = { GridItemSpan(maxLineSpan) }) {
                        InstallmentSlate(strip, index, index == episodes.currentStrip, accent, tint,
                            Modifier.padding(top = if (index == 0) 0.dp else 12.dp))
                    }
                    itemsIndexed(strip.frames, key = { _, frame -> "${frame.installmentId}:${frame.episodeId.orEmpty()}" }) { frameIndex, frame ->
                        val current = index == episodes.currentStrip && frameIndex == episodes.currentEpisode
                        val docked = current && live
                        if (docked) DisposableEffect(frame.installmentId, frame.episodeId) {
                            onDispose { latestDock(null) }
                        }
                        val dockModifier = if (docked) Modifier.onGloballyPositioned { latestDock(it.playerBounds()) } else Modifier
                        FilmstripFrame(frame, current, docked, accent, ground, status,
                            if (current) Modifier.focusRequester(currentFocus) else Modifier, dockModifier) {
                            if (current || frame.playable && episodes.play(frame)) dismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallmentSlate(
    strip: EpisodeStrip, index: Int, current: Boolean, accent: Color, tint: Color, modifier: Modifier,
) {
    val shape = Design.current.shape(SurfaceKind.Control)
    Row(modifier.fillMaxWidth().background(tint.copy(alpha = .77f), shape)
        .drawBehind {
            drawLine(accent.copy(alpha = if (current) .62f else .24f),
                Offset(12.dp.toPx(), size.height - 2.dp.toPx()), Offset(size.width - 12.dp.toPx(), size.height - 2.dp.toPx()),
                strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 7.dp.toPx())))
        }.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("⁦${(index + 1).toString().padStart(2, '0')}⁩",
            Modifier.background(accent.copy(alpha = .13f), shape).padding(horizontal = 7.dp, vertical = 2.dp),
            color = accent, style = MaterialTheme.typography.labelMedium)
        Text("⁨${strip.title}⁩", Modifier.weight(1f).semantics { heading() },
            color = playerInk, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (current) ViewerIcon(ViewerGlyph.FilledPlay, accent, Modifier.size(13.dp))
        Text("⁨${strip.frames.size}⁩", color = playerInk.copy(alpha = .68f), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun FilmstripFrame(
    frame: EpisodeFrame, current: Boolean, docked: Boolean, accent: Color, ground: Color, status: PlayerStatus,
    modifier: Modifier, dockModifier: Modifier, choose: () -> Unit,
) {
    val clickable = frame.playable || current
    var focused by remember { mutableStateOf(false) }
    val fill = if (current || focused) accent.copy(alpha = .12f) else Color.White.copy(alpha = .042f)
    val outline = if (current || focused) accent else Color.White.copy(alpha = .16f)
    Surface(onClick = choose, enabled = clickable,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }
            .then(if (clickable) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .semantics { selected = current },
        shape = Design.current.shape(SurfaceKind.Card), color = ground, border = BorderStroke(1.dp, outline)) {
        Column(Modifier.background(fill)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).then(dockModifier).background(Color(0xFF08080B))) {
                if (!docked) frame.artwork(Modifier.matchParentSize())
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = .06f))) {
                if (current && status.duration > 0) {
                    val progress = (status.position / status.duration).toFloat().coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth(progress).height(2.dp).background(accent))
                }
            }
            Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("⁨${frame.title}⁩", color = playerInk, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (frame.title != frame.label || current) {
                        Text(if (current) "قيد المشاهدة" else frame.label, color = if (current) accent else playerInk.copy(alpha = .68f),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                when {
                    current -> ViewerIcon(if (status.paused) ViewerGlyph.Pause else ViewerGlyph.FilledPlay, accent, Modifier.size(15.dp))
                    frame.watched -> ViewerIcon(ViewerGlyph.Tick, playerInk.copy(alpha = .7f), Modifier.size(15.dp))
                    !clickable -> ViewerIcon(ViewerGlyph.Lock, playerInk.copy(alpha = .48f), Modifier.size(14.dp))
                }
            }
        }
    }
}
