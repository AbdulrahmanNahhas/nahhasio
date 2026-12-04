package io.nahhasio.client

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
                    FilterChip(selected = option == filter, onClick = { choose(option) }, label = { Text(option.label) },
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
    work: WorkDetail, part: Installment, current: Episode, previous: Episode?, next: Episode?,
    viewing: WorkViewerState?, choice: WorkPlaybackChoice?, busy: Boolean, gutter: Dp,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, backLabel: String, openSources: (() -> Unit)?,
    requestWatch: (WorkWatchChange) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val previews = remember(work.id, part.id) { mutableStateMapOf<String, ImageBitmap?>() }
    val nearby = listOfNotNull(current.still?.id ?: work.banner?.id, previous?.let { it.still?.id ?: work.banner?.id },
        next?.let { it.still?.id ?: work.banner?.id }).distinct()
    LaunchedEffect(nearby) { previews.keys.filterNot(nearby::contains).forEach { previews.remove(it) } }
    nearby.forEach { id ->
        key(id) {
            LaunchedEffect(model) {
                if (!previews.containsKey(id)) previews[id] = loadEpisodeArtwork(id, 640, model, decodeImage)
            }
        }
    }
    fun navigate(target: Episode?) {
        if (!busy && target != null) {
            focus.requestFocus()
            model.openEpisode(target.id)
        }
    }
    LaunchedEffect(work.id, part.id) { focus.requestFocus() }
    val carousel = updateTransition(current, label = "Episode carousel")
    Column(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 22.dp).focusRequester(focus)
        .onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown || it.isAltPressed || it.isCtrlPressed || it.isMetaPressed || it.isShiftPressed) {
                false
            } else when (it.key) {
                Key.DirectionRight -> { navigate(previous); previous != null }
                Key.DirectionLeft -> { navigate(next); next != null }
                else -> false
            }
        }.focusable(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            WorkBack(model::back, backLabel)
            if (previous != null || next != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    WorkIconButton("الحلقة السابقة", ViewerGlyph.Back, { navigate(previous) }, Modifier.size(38.dp),
                        enabled = !busy && previous != null)
                    WorkIconButton("الحلقة التالية", ViewerGlyph.Forward, { navigate(next) }, Modifier.size(38.dp),
                        enabled = !busy && next != null)
                }
            }
        }
        BoxWithConstraints(Modifier.widthIn(max = 1320.dp).fillMaxWidth().align(Alignment.CenterHorizontally)) {
            val wide = maxWidth >= 780.dp && (previous != null || next != null)
            val flankWidth = (maxWidth * .19f).coerceIn(138.dp, 225.dp)
            val onSnap by rememberUpdatedState<(Boolean) -> Unit>({ forward -> navigate(if (forward) next else previous) })
            var drag by remember(current.id) { mutableFloatStateOf(0f) }
            var dragging by remember(current.id) { mutableStateOf(false) }
            val dragShift by animateFloatAsState(drag, if (dragging) snap() else tween(200), label = "Swipe offset")
            val swipe = Modifier.pointerInput(current.id) {
                val threshold = 48.dp.toPx()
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
            }
            val artworkWidth = if (maxWidth >= 620.dp) 1920 else 1280
            val feature: @Composable (Modifier) -> Unit = { modifier ->
                carousel.AnimatedContent(
                    modifier = modifier,
                    contentKey = { it.id },
                    transitionSpec = {
                        // Next arrives from the left in RTL; previous arrives from the right.
                        val direction = if (targetState.position > initialState.position) -1 else 1
                        (slideInHorizontally(tween(300)) { direction * it / 5 } + fadeIn(tween(230)))
                            .togetherWith(slideOutHorizontally(tween(260)) { -direction * it / 5 } + fadeOut(tween(180)))
                            .using(SizeTransform(clip = false))
                    },
                ) { episode ->
                    val direction = if (carousel.targetState.position > carousel.currentState.position) -1 else 1
                    val rotation by transition.animateFloat(transitionSpec = { tween(300) }, label = "Episode turn") {
                        when (it) {
                            EnterExitState.PreEnter -> 24f * direction
                            EnterExitState.Visible -> 0f
                            EnterExitState.PostExit -> -18f * direction
                        }
                    }
                    val currentTarget = episode.id == current.id
                    EpisodeFeature(work, part, episode, viewing, choice.takeIf { currentTarget },
                        busy || !currentTarget, model, decodeImage, openSources.takeIf { currentTarget }, requestWatch,
                        Modifier.fillMaxWidth().graphicsLayer { rotationY = rotation; cameraDistance = 36.dp.toPx() },
                        artworkWidth, (episode.still?.id ?: work.banner?.id)?.let(previews::get), currentTarget)
                }
            }
            if (wide) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EpisodeCarouselSide(work, previous, true, busy, previews, Modifier.width(flankWidth), tilted = true, ::navigate)
                    feature(Modifier.weight(1f).zIndex(1f))
                    EpisodeCarouselSide(work, next, false, busy, previews, Modifier.width(flankWidth), tilted = true, ::navigate)
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                feature(Modifier.fillMaxWidth().then(if (previous != null || next != null) swipe else Modifier)
                    .graphicsLayer {
                        val available = if (dragShift > 0) next != null else previous != null
                        translationX = dragShift * if (available) .30f else .10f
                        rotationY = 15f * translationX / size.width.coerceAtLeast(1f)
                    })
                if (previous != null || next != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EpisodeCarouselSide(work, previous, true, busy, previews, Modifier.weight(1f), tilted = false, ::navigate)
                        EpisodeCarouselSide(work, next, false, busy, previews, Modifier.weight(1f), tilted = false, ::navigate)
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeCarouselSide(
    work: WorkDetail, episode: Episode?, previous: Boolean, busy: Boolean, previews: Map<String, ImageBitmap?>,
    modifier: Modifier, tilted: Boolean, open: (Episode?) -> Unit,
) {
    Box(modifier) {
        if (episode != null) key(episode.id) {
            EpisodeNeighbor(episode, previous, busy, (episode.still?.id ?: work.banner?.id)?.let(previews::get),
                Modifier.fillMaxWidth(), tilted) { open(episode) }
        }
    }
}

private suspend fun loadEpisodeArtwork(
    id: String?, size: Int, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): ImageBitmap? {
    val bytes = id?.let { model.artwork(it, size) } ?: return null
    return withContext(Dispatchers.Default) { decodeImage(bytes) }
}

@Composable
private fun EpisodeFeature(
    work: WorkDetail, part: Installment, episode: Episode, viewing: WorkViewerState?, choice: WorkPlaybackChoice?,
    busy: Boolean, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    openSources: (() -> Unit)?, requestWatch: (WorkWatchChange) -> Unit, modifier: Modifier, width: Int,
    preview: ImageBitmap?, active: Boolean,
) {
    val stillId = episode.still?.id
    val bannerId = work.banner?.id
    val original = episode.still?.let(::useOriginalEpisodeArtwork) == true
    val highRes by produceState<ImageBitmap?>(null, stillId, bannerId, width, active) {
        if (active && value == null) {
            val source = stillId ?: bannerId
            value = (if (original) loadEpisodeArtwork(stillId, 0, model, decodeImage) else null)
                ?: loadEpisodeArtwork(source, width, model, decodeImage)
                ?: (if (width > 1280) loadEpisodeArtwork(source, 1280, model, decodeImage) else null)
                ?: loadEpisodeArtwork(bannerId?.takeUnless { it == source }, 1280, model, decodeImage)
        }
    }
    val unit = viewing?.units?.firstOrNull { it.installmentId == part.id && it.episodeId == episode.id }
    val watched = unit?.isPlayed == true
    val hasDistinctGuide = episode.classification.let {
        it.age.ifBlank { work.age } != work.age || it.audience.value != work.audience.value ||
            it.sexualityRisk.value != work.sexualityRisk.value || it.behavioralRisk.value != work.behavioralRisk.value ||
            it.theologyRisk.value != work.theologyRisk.value
    }
    Surface(modifier, shape = RoundedCornerShape(25.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = .16f)), shadowElevation = 12.dp) {
        val artwork: @Composable (Modifier) -> Unit = { imageModifier ->
            Box(imageModifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(topStart = 25.dp, topEnd = 25.dp))
                .background(Color(0xFF15151C))) {
                Crossfade(highRes ?: preview, Modifier.matchParentSize(), tween(180), label = "Episode artwork") { image ->
                    if (image != null) Box(Modifier.fillMaxSize()) {
                        Image(image, null, Modifier.matchParentSize().blur(26.dp), contentScale = ContentScale.Crop)
                        Box(Modifier.matchParentSize().background(Color(0x730B0B11)))
                        Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            .76f to Color.Transparent, 1f to Color(0xDD15151C),
                        )))
                    }
                    else Box(Modifier.fillMaxSize().background(Brush.linearGradient(
                        listOf(Color(0xFF282432), Color(0xFF16151D)),
                    )), contentAlignment = Alignment.Center) {
                        ViewerIcon(ViewerGlyph.Episodes, Color.White.copy(alpha = .35f), Modifier.size(34.dp))
                    }
                }
                if (episodeLabel(episode.number) != episode.displayTitle()) {
                    Surface(Modifier.align(Alignment.BottomStart).padding(14.dp), shape = RoundedCornerShape(10.dp),
                        color = Color(0xDD15151C), contentColor = Color.White, border = BorderStroke(1.dp, viewerLine)) {
                        Text(episodeLabel(episode.number), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        val editorial: @Composable (Modifier) -> Unit = { textModifier ->
            Column(textModifier.padding(horizontal = 19.dp, vertical = 17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("⁨${work.displayTitle()}⁩ · ⁨${part.displayTitle()}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                Text("⁨${episode.displayTitle()}⁩", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                WorkTags(listOfNotNull(episode.runtimeMinutes?.let { "⁦$it⁩ دقيقة" },
                    episode.classification.age.ifBlank { work.age }.takeIf(String::isNotBlank)?.let(::workAge),
                    "قريبًا".takeIf { episode.releaseState == Episode.ReleaseState.upcoming }), compact = true)
                episode.summary.takeIf(String::isNotBlank)?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp))
                }
                val languages = languageChips(workLanguageCodes(work, part))
                if (episode.releaseDate != null || languages.isNotEmpty()) {
                    HorizontalDivider(color = viewerLine)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        episode.releaseDate?.let { date ->
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                ViewerIcon(ViewerGlyph.Calendar, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(15.dp))
                                Text("⁦${date.replace('-', '/')}⁩", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (active) WorkFacetChips(languages, model)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    if (choice != null) {
                        val label = when {
                            watched -> "إعادة المشاهدة"
                            (unit?.positionSeconds ?: 0) > 0 -> "تابع المشاهدة"
                            else -> "شاهد الآن"
                        }
                        WorkButton(label, if (watched) ViewerGlyph.Reset else ViewerGlyph.FilledPlay,
                            { model.playWork(choice.installmentId, episode.id, restart = watched) }, enabled = !busy, primary = true)
                    }
                    else if (active && episode.releaseState != Episode.ReleaseState.upcoming) {
                        Text("التشغيل غير متاح", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (unit?.isReleased == true) {
                        WorkIconButton(if (watched) "إلغاء مشاهدة الحلقة" else "تعيين الحلقة كمُشاهدة", ViewerGlyph.Tick,
                            { requestWatch(WorkWatchChange(episode.displayTitle(), !watched, part.id, episode.id)) },
                            Modifier.size(42.dp), enabled = !busy, active = watched)
                    }
                    if (openSources != null) WorkIconButton("مصادر أخرى", ViewerGlyph.More, openSources,
                        Modifier.size(42.dp), enabled = !busy)
                    if (active && hasDistinctGuide) WorkButton("دليل الوالدين", ViewerGlyph.Info,
                        { model.showWorkInfo(WorkInfoSheet.Guide) })
                }
            }
        }
        Column {
            artwork(Modifier.fillMaxWidth())
            editorial(Modifier.fillMaxWidth())
        }
    }
}

internal fun useOriginalEpisodeArtwork(still: Artwork): Boolean =
    still.width in 1..2048 && still.height in 1..2048 && still.byteSize in 1..(4 * 1024 * 1024)

@Composable
private fun EpisodeNeighbor(
    episode: Episode, previous: Boolean, busy: Boolean, bitmap: ImageBitmap?,
    modifier: Modifier, tilted: Boolean, open: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val near = hovered || focused
    val angle by animateFloatAsState(if (tilted) (if (previous) -1 else 1) * (if (near) 8f else 30f) else 0f, tween(190))
    val shade by animateFloatAsState(if (near) 0f else .23f, tween(180))
    Surface(onClick = open, enabled = !busy, interactionSource = interaction,
        modifier = modifier.viewerButtonMotion(interaction, !busy).hoverable(interaction, enabled = !busy)
            .then(if (!busy) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .graphicsLayer { rotationY = angle; cameraDistance = 32.dp.toPx() },
        shape = RoundedCornerShape(17.dp), border = BorderStroke(1.dp, if (near) Color.White.copy(alpha = .42f) else viewerLine)) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                bitmap?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                Box(Modifier.matchParentSize().graphicsLayer { alpha = shade }.background(Color.Black))
            }
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViewerIcon(if (previous) ViewerGlyph.Back else ViewerGlyph.Forward,
                        MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(15.dp))
                    Text(if (previous) "الحلقة السابقة" else "الحلقة التالية",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                Text("⁨${episode.displayTitle()}⁩", style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
