package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.HomeViewingItem
import io.nahhasio.client.api.model.WorkSummary
import kotlinx.coroutines.launch
import kotlin.math.abs

internal data class HomeContinuation(val item: HomeViewingItem, val resume: Boolean)

internal fun homeContinuation(resume: List<HomeViewingItem>, next: List<HomeViewingItem>): List<HomeContinuation> =
    (resume.filter { it.positionSeconds > 0 && !it.isPlayed }.map { HomeContinuation(it, true) } +
        next.filterNot { it.isPlayed }.map { HomeContinuation(it, it.positionSeconds > 0) })
        .filter { it.item.episodeId != null }.distinctBy { it.item.work.id }.take(12)

@Composable
internal fun Home(
    state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout, listState: LazyListState, canPlay: Boolean, openReleases: () -> Unit,
) {
    val feed = state.home
    val continuing = homeContinuation(feed?.resume.orEmpty(), feed?.nextUp.orEmpty())
    val continuingIds = continuing.map { it.item.work.id }.toSet()
    val following = feed?.followingEpisodes.orEmpty().filterNot { it.work.id in continuingIds }
    val recent = feed?.recentEpisodes.orEmpty()
    val recommended = feed?.recommendations?.items.orEmpty()
    val upcoming = feed?.upcoming.orEmpty()
    val episodeWidth = if (layout.narrow) 228.dp else 304.dp
    val posterWidth = if (layout.narrow) 143.dp else 180.dp
    LazyColumn(
        Modifier.fillMaxSize(), state = listState,
        verticalArrangement = Arrangement.spacedBy(if (layout.narrow) 28.dp else 42.dp),
        contentPadding = PaddingValues(bottom = 34.dp + LocalFloatingBarClearance.current),
    ) {
        item(key = "home-hero") {
            val featured = feed?.featured.orEmpty()
            if (featured.isNotEmpty()) HomeHero(featured, layout, model, decodeImage, canPlay)
            else if (feed != null || state.busy) Box(
                Modifier.fillMaxWidth().height(if (layout.short) 150.dp else 240.dp), contentAlignment = Alignment.Center,
            ) { Status(if (state.busy) "جارٍ تحميل المكتبة…" else "لا توجد أعمال عامة بعد.") }
        }
        state.error?.let { error ->
            item(key = "home-error") {
                Column(Modifier.padding(horizontal = layout.gutter)) {
                    Status(error.message, error = true)
                    TextButton(onClick = model::reloadHome) { Text("إعادة المحاولة") }
                }
            }
        }
        if (continuing.isNotEmpty()) item(key = "home-continue") {
            HomeShelf("تابع مشاهدتك", layout) {
                items(continuing, key = { it.item.work.id }) {
                    HomeEpisode(it.item, it.resume, episodeWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (state.homeReleases.isNotEmpty()) item(key = "home-latest-releases") {
            HomeShelf("صدر حديثًا", layout, open = openReleases.takeUnless { state.busy }) {
                items(state.homeReleases, key = { it.browseKey }) {
                    HomePoster(it.work, it, posterWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (recent.isNotEmpty() || following.isNotEmpty()) item(key = "home-episodes") {
            var showAll by remember { mutableStateOf(false) }
            val entries = if (showAll || following.isEmpty()) recent else following
            HomeShelf("أحدث الحلقات", layout, controls = {
                if (following.isNotEmpty() && recent.isNotEmpty()) HomeScopePicker("متابعتي", "كل المكتبة", showAll) { showAll = it }
            }) {
                items(entries.distinctBy { it.episodeId ?: it.installmentId }, key = { it.episodeId ?: it.installmentId }) {
                    HomeEpisode(it, false, episodeWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (recommended.isNotEmpty()) item(key = "home-recommendations") {
            HomeShelf("مختارات المكتبة", layout) {
                items(recommended.distinctBy { it.id }, key = { it.id }) {
                    HomePoster(it, null, posterWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (upcoming.isNotEmpty()) item(key = "home-upcoming") {
            HomeShelf("قريبًا", layout) {
                items(upcoming.distinctBy { it.id }, key = { it.id }) { part ->
                    val title = part.workTitleAr?.takeIf(String::isNotBlank) ?: part.workTitle
                    val open = { model.openWork(part.workId, part.id) }
                    EpisodeCard(EpisodeCardDetails(title, part.title, homeDate(part.releaseDate), part.banner ?: part.poster,
                        badge = "قريبًا", banner = part.banner), model, decodeImage,
                        listOf(CardLiftAction("عرض الإصدار", ViewerGlyph.Browse, open)), Modifier.width(episodeWidth),
                        enabled = !state.busy, open = open)
                }
            }
        }
        if (feed != null) {
            item(key = "home-planets") { HomeComingSoon("الكواكب", ViewerGlyph.Orbit, layout) }
            item(key = "home-awards") { HomeComingSoon("الجوائز", ViewerGlyph.Award, layout) }
            item(key = "home-studios") { HomeComingSoon("الاستوديوهات", ViewerGlyph.Studio, layout) }
            item(key = "home-people") { HomeComingSoon("الصنّاع", ViewerGlyph.People, layout) }
        }
        if (state.busy && feed == null) item(key = "home-loading") {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = layout.gutter))
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HomeShelf(
    title: String, layout: ViewerLayout, open: (() -> Unit)? = null,
    controls: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val bg = MaterialTheme.colorScheme.background
    val distance = with(LocalDensity.current) { (if (layout.narrow) 218.dp else 390.dp).toPx() }
    val wheelStep = with(LocalDensity.current) { 48.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val overlay = LocalCardOverlay.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = layout.gutter),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f)) { HomeShelfTitle(title, open, Modifier) }
            controls()
            if (!layout.narrow && (list.canScrollBackward || list.canScrollForward)) {
                HomeShelfArrow(false, list.canScrollBackward) { scope.launch { list.animateScrollBy(-distance) } }
                HomeShelfArrow(true, list.canScrollForward) { scope.launch { list.animateScrollBy(distance) } }
            }
        }
        LazyRow(
            state = list,
            contentPadding = PaddingValues(start = layout.gutter, end = layout.gutter, top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(layout.posterGap),
            modifier = Modifier.fillMaxWidth().onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
                val shift = event.keyboardModifiers.isShiftPressed
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                val delta = horizontalShelfDelta(change.scrollDelta.x, change.scrollDelta.y, shift, rtl)
                if (delta != 0f && list.dispatchRawDelta(delta * wheelStep) != 0f) {
                    event.changes.forEach { it.consume() }
                }
            }.platformShelfWheel { step ->
                overlay?.active != true &&
                    list.dispatchRawDelta(horizontalShelfDelta(step, 0f, shift = false, rtl = rtl) * wheelStep) != 0f
            }.drawWithContent {
                drawContent()
                val fade = (if (layout.narrow) 19.dp else 34.dp).toPx().coerceAtMost(size.width / 2)
                if (fade > 0f) {
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val left = if (rtl) list.canScrollForward else list.canScrollBackward
                    val right = if (rtl) list.canScrollBackward else list.canScrollForward
                    if (left) drawRect(Brush.horizontalGradient(listOf(bg, Color.Transparent), endX = fade),
                        size = Size(fade, size.height))
                    if (right) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, bg),
                        startX = size.width - fade, endX = size.width), Offset(size.width - fade, 0f), Size(fade, size.height))
                }
            }, content = content,
        )
    }
}

internal fun horizontalShelfDelta(x: Float, y: Float, shift: Boolean, rtl: Boolean): Float {
    // Shift-wheel represents logical next/previous, not a physical horizontal swipe.
    if (shift) return if (y != 0f) y else x
    if (x == 0f || abs(x) <= abs(y)) return 0f
    return if (rtl) -x else x
}

@Composable
private fun HomeShelfTitle(title: String, open: (() -> Unit)?, modifier: Modifier) {
    if (open == null) {
        Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        return
    }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val tint = MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(8.dp)).pointerHoverIcon(PointerIcon.Hand)
        .hoverable(source).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = open)
        .semantics { heading() }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall,
            color = if (hovered || focused) tint.primary else tint.onSurface)
        ViewerIcon(ViewerGlyph.Forward, if (hovered || focused) tint.primary else tint.onSurfaceVariant)
    }
}
@Composable
private fun HomeShelfArrow(forward: Boolean, enabled: Boolean, step: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    FilledTonalIconButton(onClick = step, enabled = enabled, interactionSource = source,
        modifier = Modifier.size(36.dp).viewerButtonMotion(source, enabled).semantics {
        contentDescription = if (forward) "المزيد في الرف" else "العودة في الرف"
    }) {
        ViewerIcon(ViewerGlyph.Back, LocalContentColor.current, Modifier.size(16.dp).graphicsLayer {
            scaleX = if (forward) -1f else 1f
        })
    }
}

@Composable
private fun HomeScopePicker(first: String, second: String, secondSelected: Boolean, change: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        listOf(first, second).forEachIndexed { index, label ->
            SegmentedButton(selected = secondSelected == (index == 1), onClick = { change(index == 1) },
                shape = SegmentedButtonDefaults.itemShape(index, 2), icon = {}, label = { Text(label, maxLines = 1) })
        }
    }
}

@Composable
private fun HomePoster(
    work: WorkSummary, entry: CatalogEntry?, width: Dp, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val part = entry?.installment
    val display = remember {
        BrowseDisplay().editCard { copy(title = true, metadata = true, status = false) }
    }
    CatalogCard(work, model, decodeImage, display, Modifier.width(width), entry = entry, enabled = !busy,
        openReleases = if (work.installmentCount > 0) ({ model.openWork(work.id, part?.id, showReleases = true) }) else null) {
        model.openWork(work.id, part?.id)
    }
}

@Composable
private fun HomeEpisode(
    item: HomeViewingItem, resume: Boolean, width: Dp, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val duration = item.durationSeconds?.takeIf { it > 0 }
    val progress = if (resume) duration?.let { (item.positionSeconds.toFloat() / it).coerceIn(0f, 1f) } else null
    val remaining = if (resume) duration?.minus(item.positionSeconds)?.takeIf { it > 0 } else null
    val unit = item.episodeTitle?.takeIf(String::isNotBlank) ?: item.installmentTitle
    val metadata = item.episodeNumber?.takeIf(String::isNotBlank)?.let(::episodeLabel).orEmpty()
    val open = { model.openViewingItem(item, resume) }
    EpisodeCard(EpisodeCardDetails(catalogTitle(item.work, null, false), unit, metadata,
        item.artwork ?: item.work.banner ?: item.work.poster, progress,
        badge = remaining?.let { "متبقٍ ⁦${(it - 1) / 60 + 1}⁩ د" }, banner = item.work.banner,
        context = item.installmentTitle),
        model, decodeImage, buildList {
            add(CardLiftAction(if (resume) "عرض الحلقة والمتابعة" else "عرض الإصدار", ViewerGlyph.Episodes, open))
            add(CardLiftAction("فتح العمل", ViewerGlyph.Browse) { model.openWork(item.work.id) })
            if (resume) add(CardLiftAction("فتح من البداية", ViewerGlyph.Reset) { model.openViewingItem(item, false) })
            add(CardLiftAction(if (item.isPlayed) "إلغاء علامة المشاهدة" else "وضع علامة تمت مشاهدته", ViewerGlyph.Check) {
                model.setHomeWatched(item)
            })
        }, Modifier.width(width), enabled = !busy, open = open)
}

private fun homeDate(date: String?): String =
    date?.takeIf(String::isNotBlank)?.let { "⁦$it⁩" }.orEmpty()

@Composable
private fun HomeComingSoon(title: String, glyph: ViewerGlyph, layout: ViewerLayout) {
    Column(Modifier.fillMaxWidth().padding(horizontal = layout.gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewerIcon(glyph, MaterialTheme.colorScheme.onSurfaceVariant)
                Text("قريبًا في تطبيق نحّاسيو", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
