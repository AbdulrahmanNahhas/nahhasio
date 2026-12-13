package io.nahhasio.client

import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerTooltip
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerButtonMotion
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first

internal enum class WorkEpisodeFilter(val label: String) {
    All("الكل"), Watched("شُوهدت"), Unwatched("لم تُشاهد"),
}

@Composable
internal fun EpisodeListFilters(
    filter: WorkEpisodeFilter, shown: Int, total: Int, trackingAvailable: Boolean, choose: (WorkEpisodeFilter) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val filters: @Composable () -> Unit = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WorkEpisodeFilter.entries.forEach { option ->
                    ViewerChip(selected = option == filter, onClick = { choose(option) }, label = { Text(option.label) },
                        shape = RoundedCornerShape(10.dp), enabled = trackingAvailable || option == WorkEpisodeFilter.All)
                }
            }
        }
        val count: @Composable () -> Unit = {
            Text("⁦$shown⁩ من ⁦$total⁩ حلقة", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        }
        if (maxWidth >= 440.dp) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            filters()
            count()
        } else Column {
            filters()
            Box(Modifier.align(Alignment.End)) { count() }
        }
    }
}

@Composable
internal fun EpisodeStage(
    work: WorkDetail, part: Installment, current: Episode, episodes: List<Episode>,
    viewing: WorkViewerState?, choice: WorkPlaybackChoice?, busy: Boolean, gutter: Dp,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, backLabel: String, openSources: (() -> Unit)?,
    requestWatch: (WorkWatchChange) -> Unit, viewportHeight: Dp, saved: SavedWorkEntry?, downloaded: DeviceDownload?,
) {
    val index = episodes.indexOfFirst { it.id == current.id }
    val previous = episodes.getOrNull(index - 1)
    val next = episodes.getOrNull(index + 1)
    val focus = remember { FocusRequester() }
    val context = "⁨${work.displayTitle()}⁩ · ⁨${part.displayTitle()}⁩"
    fun navigate(target: Episode?, anchor: Boolean = false) {
        if (!busy && target != null && target.id != current.id) {
            if (anchor) focus.requestFocus()
            model.openEpisode(target.id)
        }
    }
    LaunchedEffect(work.id, part.id) { focus.requestFocus() }
    Box(Modifier.fillMaxWidth().padding(horizontal = gutter), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 1320.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val wide = maxWidth >= 760.dp
            val backWidth = maxWidth * .56f
            val windowHeight = viewportHeight
            val heightLimit = if (windowHeight > 0.dp) (windowHeight * .51f * (16f / 9f)).coerceAtLeast(320.dp) else 780.dp
            val frameWidth = if (episodes.size < 2) minOf(maxWidth, 780.dp, heightLimit)
                else if (wide) minOf(maxWidth * .66f, 780.dp, heightLimit)
                else minOf(maxWidth * .90f, 600.dp, heightLimit)
            val editorialWidth = if (wide) maxOf(frameWidth, 590.dp) else minOf(maxWidth, 600.dp)
            val strip: @Composable (Modifier) -> Unit = { modifier ->
                if (episodes.size > 1) EpisodeFilmstrip(
                    episodes, index, work, part, viewing, busy, !wide, model, decodeImage, modifier, ::navigate,
                )
            }
            Column(Modifier.fillMaxWidth().heightIn(min = if (wide) (viewportHeight - 36.dp).coerceAtLeast(0.dp) else 0.dp)
                .padding(vertical = if (wide) 20.dp else 12.dp)
                .onPreviewKeyEvent {
                    if (busy || it.type != KeyEventType.KeyDown || it.isAltPressed || it.isCtrlPressed ||
                        it.isMetaPressed || it.isShiftPressed) false
                    else when (it.key) {
                        Key.DirectionRight -> previous?.let { navigate(it, true); true } ?: false
                        Key.DirectionLeft -> next?.let { navigate(it, true); true } ?: false
                        else -> false
                    }
                }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkButton(backLabel, ViewerGlyph.Back, model::back,
                        Modifier.focusRequester(focus).widthIn(max = backWidth).heightIn(min = 44.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (backLabel == "العودة إلى العمل") {
                            Text(context, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End,
                                maxLines = if (wide) 1 else 2, overflow = TextOverflow.Ellipsis,
                                style = if (wide) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall)
                        } else WorkButton("فتح العمل", ViewerGlyph.Browse, { model.openEpisodeWork() }, enabled = !busy)
                    }
                }
                Spacer(Modifier.height(if (wide) 16.dp else 10.dp))
                EpisodeCarousel(work, current, episodes, index, busy, wide, frameWidth, model, decodeImage, ::navigate)
                Spacer(Modifier.height(if (wide) 18.dp else 12.dp))
                EpisodeEditorial(work, part, current, viewing, choice, busy, model, openSources, requestWatch, saved, downloaded, wide,
                    Modifier.width(editorialWidth), compactStrip = if (wide) null else ({ strip(Modifier.fillMaxWidth()) }))
                if (wide && episodes.size > 1) strip(Modifier.width(editorialWidth).padding(top = 18.dp))
            }
        }
    }
}

@Composable
private fun EpisodeCarousel(
    work: WorkDetail, current: Episode, episodes: List<Episode>, index: Int, busy: Boolean, wide: Boolean,
    frameWidth: Dp, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    navigate: (Episode?, Boolean) -> Unit,
) {
    val previous = episodes.getOrNull(index - 1)
    val next = episodes.getOrNull(index + 1)
    val onSnap by rememberUpdatedState<(Boolean) -> Unit>({ forward -> navigate(if (forward) next else previous, false) })
    var drag by remember(current.id) { mutableFloatStateOf(0f) }
    var dragging by remember(current.id) { mutableStateOf(false) }
    val dragShift by animateFloatAsState(drag, if (dragging) snap() else spring(), label = "Episode swipe")
    val swipe = if (!busy && (previous != null || next != null)) Modifier.pointerInput(current.id) {
        val threshold = (size.width * .12f).coerceIn(38.dp.toPx(), 100.dp.toPx())
        detectHorizontalDragGestures(
            onDragStart = { dragging = true; drag = 0f },
            onDragCancel = { dragging = false; drag = 0f },
            onDragEnd = {
                val moved = drag
                dragging = false
                drag = 0f
                if (kotlin.math.abs(moved) >= threshold) onSnap(moved > 0)
            },
        ) { change, amount ->
            change.consume()
            drag = (drag + amount).coerceIn(-size.width.toFloat(), size.width.toFloat())
        }
    } else Modifier
    val slots = if (index < 0) listOf(current to 0) else
        (-2..2).mapNotNull { slot -> episodes.getOrNull(index + slot)?.let { it to slot } }
    val stageWidth = if (wide) Modifier.width(frameWidth * 1.72f) else Modifier.fillMaxWidth()
    BoxWithConstraints(stageWidth.then(swipe), contentAlignment = Alignment.Center) {
        val sideTravel = if (wide) minOf(frameWidth * .46f, (maxWidth - frameWidth * .78f) / 2)
            else frameWidth * .53f
        val peek = ((maxWidth - frameWidth) / 2).coerceAtLeast(0.dp)
        Box(Modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
            slots.forEach { (episode, slot) ->
                key(episode.id) {
                    val position by animateFloatAsState(slot.toFloat(),
                        tween(360, easing = FastOutSlowInEasing), label = "Episode frame position")
                    val preview by rememberCatalogBitmap(episode.still ?: work.banner, 640, model, decodeImage)
                    val width = if (wide) 1920 else 1280
                    val still = episode.still
                    val banner = work.banner
                    val highRes by produceState<ImageBitmap?>(null, still?.id, banner?.id, width, slot == 0) {
                        if (slot == 0 && value == null) {
                            val source = still?.id ?: banner?.id
                            value = (if (still?.let(::useOriginalEpisodeArtwork) == true)
                                loadEpisodeArtwork(still.id, 0, model, decodeImage) else null)
                                ?: loadEpisodeArtwork(source, width, model, decodeImage)
                                ?: (if (width > 1280) loadEpisodeArtwork(source, 1280, model, decodeImage) else null)
                                ?: loadEpisodeArtwork(banner?.id?.takeUnless { it == source }, 1280, model, decodeImage)
                        }
                    }
                    var entered by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) { entered = true }
                    val reveal by animateFloatAsState(if (entered) 1f else 0f, tween(220), label = "Episode frame reveal")
                    EpisodeStill(highRes ?: preview, Modifier.width(frameWidth).zIndex(if (slot == 0) 1f else 0f)
                        .graphicsLayer {
                            val available = if (dragShift > 0) next != null else previous != null
                            val shift = dragShift * if (available) .64f else .14f
                            val travel = sideTravel.toPx().coerceAtLeast(1f)
                            val visualSlot = position - shift / travel
                            val depth = kotlin.math.abs(visualSlot).coerceIn(0f, 1f)
                            translationX = -visualSlot * travel
                            scaleX = 1f - .22f * depth
                            scaleY = scaleX
                            rotationY = visualSlot.coerceIn(-1f, 1f) * (if (wide) 13f else 9f)
                            cameraDistance = 48.dp.toPx()
                            alpha = reveal * (2f - kotlin.math.abs(visualSlot)).coerceIn(0f, 1f)
                        }, wide, shade = { .40f * kotlin.math.abs(position).coerceIn(0f, 1f) },
                    )
                }
            }
            if (wide) {
                previous?.let {
                    EpisodePeek(it, true, busy, Modifier.matchParentSize().wrapContentWidth(Alignment.Start)
                        .width(peek).padding(bottom = frameWidth * .06f),
                        onClick = { navigate(it, true) })
                }
                next?.let {
                    EpisodePeek(it, false, busy, Modifier.matchParentSize().wrapContentWidth(Alignment.End)
                        .width(peek).padding(bottom = frameWidth * .06f),
                        onClick = { navigate(it, true) })
                }
            }
        }
    }
}

@Composable
private fun EpisodePeek(
    episode: Episode, previous: Boolean, busy: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val direction = if (previous) ViewerGlyph.Back else ViewerGlyph.Forward
    val label = if (previous) "الحلقة السابقة" else "الحلقة التالية"
    Box(modifier.zIndex(2f).clickable(interactionSource = interaction, indication = null, enabled = !busy,
        role = Role.Button, onClick = onClick).semantics { contentDescription = "$label: ${episode.displayTitle()}" }
        .then(if (!busy) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .hoverable(interaction, enabled = !busy).padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = if (previous) Alignment.BottomStart else Alignment.BottomEnd) {
        val shape = CircleShape
        Row(Modifier.viewerButtonMotion(interaction, !busy).background(Color.Black.copy(alpha = if (hovered) .86f else .63f), shape)
            .border(1.dp, if (focused) Color.White else viewerLine, shape).padding(horizontal = 10.dp, vertical = 5.dp)
            .clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (previous) ViewerIcon(direction, Color.White, Modifier.size(14.dp))
            Text(episodeLabel(episode.number), color = Color.White, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (!previous) ViewerIcon(direction, Color.White, Modifier.size(14.dp))
        }
    }
}

internal suspend fun loadEpisodeArtwork(
    id: String?, size: Int, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): ImageBitmap? {
    val bytes = id?.let { model.artwork(it, size) } ?: return null
    return withContext(Dispatchers.Default) { decodeImage(bytes) }
}

@Composable
private fun EpisodeStill(
    bitmap: ImageBitmap?, modifier: Modifier, wide: Boolean, thumbnail: Boolean = false, shade: () -> Float,
) {
    val radius = if (thumbnail) 8.dp else if (wide) 19.dp else 13.dp
    val design = Design.current
    val shape = if (design.phantom && !thumbnail) design.shape(SurfaceKind.Media, 1) else RoundedCornerShape(radius)
    Box(modifier.aspectRatio(16f / 9f).shadow(if (thumbnail) 0.dp else if (wide) 17.dp else 8.dp, shape)
        .clip(shape).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, Color.White.copy(alpha = .14f), shape)) {
        Crossfade(bitmap, Modifier.matchParentSize(), tween(210), label = "Episode still") { image ->
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High)
            else Box(Modifier.fillMaxSize().background(Brush.linearGradient(
                listOf(Color(0xFF262626), Color(0xFF171717)),
            )), contentAlignment = Alignment.Center) {
                ViewerIcon(ViewerGlyph.Episodes, Color.White.copy(alpha = .35f), Modifier.size(if (thumbnail) 16.dp else 30.dp))
            }
        }
        Box(Modifier.matchParentSize().graphicsLayer { alpha = shade() }.background(Color.Black))
    }
}

@Composable
private fun EpisodeEditorial(
    work: WorkDetail, part: Installment, episode: Episode, viewing: WorkViewerState?, choice: WorkPlaybackChoice?,
    busy: Boolean, model: ViewerViewModel, openSources: (() -> Unit)?, requestWatch: (WorkWatchChange) -> Unit,
    saved: SavedWorkEntry?, downloaded: DeviceDownload?,
    wide: Boolean, modifier: Modifier, compactStrip: (@Composable () -> Unit)?,
) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val editArtwork = LocalOpenEpisodeArtwork.current
    val unit = viewing?.units?.firstOrNull { it.installmentId == part.id && it.episodeId == episode.id }
    val watched = unit?.isPlayed == true
    val upcoming = episode.releaseState == Episode.ReleaseState.upcoming
    val hasDistinctGuide = episode.classification.let {
        it.age.ifBlank { work.age } != work.age || it.audience.value != work.audience.value ||
            it.sexualityRisk.value != work.sexualityRisk.value || it.behavioralRisk.value != work.behavioralRisk.value ||
            it.theologyRisk.value != work.theologyRisk.value
    }
    val ordinal = episodeLabel(episode.number)
    val title = episode.displayTitle()
    val heading: @Composable (Modifier) -> Unit = { headingModifier ->
        Column(headingModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != ordinal) Text(ordinal, color = colors.onSurfaceVariant, style = type.labelLarge)
            Text("⁨$title⁩", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, color = colors.onSurface,
                style = if (wide) type.headlineLarge.copy(fontSize = 39.sp, lineHeight = 47.sp) else type.headlineMedium,
                fontWeight = FontWeight.SemiBold)
            val facts = listOfNotNull(episode.runtimeMinutes?.let { "⁦$it⁩ دقيقة" },
                episode.classification.age.ifBlank { work.age }.takeIf(String::isNotBlank)?.let(::workAge),
                episode.releaseDate?.let { "⁦${it.replace('-', '/')}⁩" })
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), color = colors.onSurfaceVariant, style = type.bodyMedium)
        }
    }
    val actions: @Composable (Modifier) -> Unit = { actionsModifier ->
        FlowRow(actionsModifier, horizontalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.controlGap),
            verticalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.compactGap),
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (choice != null) {
                val action = choice.withProgress(unit)
                val label = when {
                    !action.downloaded -> action.label
                    action.restart -> "أعد المشاهدة من الجهاز"
                    action.intent == WatchIntent.Resume -> "استأنف من الجهاز"
                    else -> "شاهد من الجهاز"
                }
                WorkButton(label, if (action.restart) ViewerGlyph.Reset else ViewerGlyph.FilledPlay,
                    { model.playWork(action.installmentId, episode.id, restart = action.restart) }, enabled = !busy,
                    primary = true, neutralPrimary = !Design.current.phantom)
            } else {
                WorkTags(listOf(if (upcoming) "قريبًا" else "التشغيل غير متاح"), compact = true)
            }
            if (model.canDownloadToDevice && downloaded == null && work.playbackChoice(part.id, episode.id) != null) {
                val state by model.state.collectAsState()
                val isDownloading = state.transfer?.let { it.running && it.workId == work.id && it.episodeId == episode.id } == true
                val label = if (isDownloading) "عرض تقدّم التنزيل" else "تنزيل الحلقة"
                ViewerTooltip(label) {
                    WorkIconButton(label, if (isDownloading) ViewerGlyph.Clock else ViewerGlyph.Download, {
                        if (isDownloading) model.navigate(ViewerDestination.Downloads)
                        else model.downloadVideo(work.id, part.id, episode.id)
                    }, Modifier.size(ViewerSurfaceTokens.touchTarget), enabled = !busy)
                }
            }
            if (unit?.isReleased == true) {
                WorkIconButton(if (watched) "إلغاء مشاهدة الحلقة" else "تعيين الحلقة كمُشاهدة", ViewerGlyph.Tick,
                    { requestWatch(WorkWatchChange(title, !watched, part.id, episode.id)) },
                    Modifier.size(ViewerSurfaceTokens.touchTarget), enabled = !busy, active = watched)
            }
            if (openSources != null) WorkButton("تغيير مصدر المشاهدة", ViewerGlyph.Layers, openSources, enabled = !busy)
            if (editArtwork != null) WorkIconButton("تحرير صورة الحلقة", ViewerGlyph.Artwork,
                { editArtwork(StudioTarget(work.id, StudioSlot(StudioRole.Still, part.id, episode.id))) },
                Modifier.size(ViewerSurfaceTokens.touchTarget), enabled = !busy)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 9.dp)) {
        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically) {
            heading(Modifier.weight(1f))
            actions(Modifier.widthIn(max = 420.dp))
        } else {
            heading(Modifier.fillMaxWidth())
            actions(Modifier.fillMaxWidth())
        }
        compactStrip?.invoke()
        episode.summary.takeIf(String::isNotBlank)?.let { summary ->
            var overflow by remember(episode.id) { mutableStateOf(false) }
            var expanded by remember(episode.id) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(summary, color = colors.onSurfaceVariant, style = type.bodyLarge,
                    maxLines = if (expanded) Int.MAX_VALUE else if (wide) 4 else 3,
                    overflow = TextOverflow.Ellipsis, onTextLayout = {
                        if (!expanded) overflow = it.hasVisualOverflow
                    })
                if (overflow || expanded) {
                    ViewerAction(style = ViewerActionStyle.Text, onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (expanded) "عرض أقل" else "عرض الملخص كاملًا", color = colors.onSurface)
                    }
                }
            }
        }
        val languages = languageChips(workLanguageCodes(work, part))
        if (languages.isNotEmpty() || hasDistinctGuide || saved != null || downloaded != null || model.canDownloadToDevice) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (hasDistinctGuide) WorkButton("دليل الوالدين", ViewerGlyph.Info,
                    { model.showWorkInfo(WorkInfoSheet.Guide) }, enabled = !busy)
                if (languages.isNotEmpty()) WorkFacetChips(languages, model)
                DeviceBadges(saved, downloaded, showMissingVideo = model.canDownloadToDevice)
            }
        }
    }
}

internal fun useOriginalEpisodeArtwork(still: Artwork): Boolean =
    still.width in 1..2048 && still.height in 1..2048 && still.byteSize in 1..(4 * 1024 * 1024)

@Composable
private fun EpisodeFilmstrip(
    episodes: List<Episode>, index: Int, work: WorkDetail, part: Installment, viewing: WorkViewerState?,
    busy: Boolean, compact: Boolean, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    modifier: Modifier, navigate: (Episode?, Boolean) -> Unit,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (index - 1).coerceAtLeast(0))
    val watched = remember(viewing, part.id) {
        viewing?.units.orEmpty().filter { it.installmentId == part.id && it.isPlayed }.mapNotNull { it.episodeId }.toSet()
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = if (compact) 12.dp else 20.dp
    val cardWidth = if (compact) 88.dp else 114.dp
    val inset = with(LocalDensity.current) { edge.roundToPx() }
    LaunchedEffect(index, inset) {
        if (index !in episodes.indices) return@LaunchedEffect
        val layout = snapshotFlow { list.layoutInfo }.let { info ->
            info.first { it.visibleItemsInfo.isNotEmpty() }
        }
        val visible = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val start = layout.viewportStartOffset + inset
        val end = layout.viewportEndOffset - inset
        if (visible == null) {
            val neighbors = (layout.visibleItemsInfo.size - 1).coerceAtLeast(0) / 2
            list.animateScrollToItem((index - neighbors).coerceAtLeast(0))
        } else if (visible.offset < start || visible.offset + visible.size > end) {
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            list.animateScrollBy((visible.offset + visible.size / 2 - center).toFloat(), tween(250))
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp)) {
        ViewerDivider()
        Row(Modifier.fillMaxWidth().heightIn(min = if (compact) ViewerSurfaceTokens.touchTarget else 30.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.semantics { heading() }, horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("الحلقات", style = MaterialTheme.typography.titleSmall)
                Text("⁦${index + 1} / ${episodes.size}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
            if (compact) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WorkIconButton("الحلقة السابقة", ViewerGlyph.Back, { navigate(episodes.getOrNull(index - 1), false) },
                    Modifier.size(ViewerSurfaceTokens.touchTarget), enabled = !busy && index > 0)
                WorkIconButton("الحلقة التالية", ViewerGlyph.Forward, { navigate(episodes.getOrNull(index + 1), false) },
                    Modifier.size(ViewerSurfaceTokens.touchTarget), enabled = !busy && index < episodes.lastIndex)
            }
        }
        LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
                .pointerInput(list, rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.type != PointerType.Mouse) return@awaitEachGesture
                        val direction = if (rtl) 1f else -1f
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            list.dispatchRawDelta(over * direction)
                        } ?: return@awaitEachGesture
                        horizontalDrag(drag.id) { change ->
                            list.dispatchRawDelta((change.position.x - change.previousPosition.x) * direction)
                            change.consume()
                        }
                    }
                }
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = edge.toPx().coerceAtMost(size.width / 2)
                    if (fade > 0f) {
                        if (if (rtl) list.canScrollForward else list.canScrollBackward) {
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fade),
                                size = Size(fade, size.height), blendMode = BlendMode.DstIn)
                        }
                        if (if (rtl) list.canScrollBackward else list.canScrollForward) {
                            val start = size.width - fade
                            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = start, endX = size.width),
                                Offset(start, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
                        }
                    }
                }, contentPadding = PaddingValues(horizontal = edge, vertical = 4.dp)) {
            itemsIndexed(episodes, key = { _, episode -> episode.id }) { position, episode ->
                val bitmap by rememberCatalogBitmap(episode.still ?: work.banner, 320, model, decodeImage)
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val hovered by interaction.collectIsHoveredAsState()
                val current = index == position
                val seen = episode.id in watched
                val shape = RoundedCornerShape(8.dp)
                val design = Design.current
                val tint = if (current && design.phantom) design.colors.accent else design.colors.ink
                val label = if (seen) "${episode.displayTitle()} · شُوهدت" else episode.displayTitle()
                Surface(onClick = { navigate(episode, false) }, enabled = !busy, interactionSource = interaction,
                    shape = shape, color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.width(cardWidth).aspectRatio(16f / 9f)
                        .viewerButtonMotion(interaction, !busy).hoverable(interaction, enabled = !busy)
                        .then(if (!busy) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .semantics { contentDescription = label; selected = current }) {
                    Box {
                        EpisodeStill(bitmap, Modifier.matchParentSize().clearAndSetSemantics {},
                            wide = false, thumbnail = true, shade = { if (current || hovered || focused) 0f else .26f })
                        Text(episodeLabel(episode.number).removePrefix("الحلقة "), color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                .background(Color(0xDB0A0A0A), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp)
                                .clearAndSetSemantics {})
                        if (seen) {
                            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp)
                                .background(Color(0xDB0A0A0A), CircleShape), contentAlignment = Alignment.Center) {
                                ViewerIcon(ViewerGlyph.Tick, Color(0xFF72D8AA), Modifier.size(12.dp))
                            }
                        }
                        Box(Modifier.matchParentSize().border(if (current || focused) 2.dp else 1.dp,
                            if (current || focused) tint else viewerLine, shape))
                    }
                }
            }
        }
    }
}
