package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.FramedArtwork
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.ViewerDialog
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalOpenArtworkStudio = compositionLocalOf<((String?) -> Unit)?> { null }

internal val LocalOpenEpisodeArtwork = compositionLocalOf<((StudioTarget) -> Unit)?> { null }
internal data class StudioTarget(val work: String, val slot: StudioSlot = StudioSlot(StudioRole.Poster))
internal typealias StudioFilePicker = ((Result<StudioDraft.Upload?>) -> Unit) -> Unit

@Composable
internal fun episodeArtworkAction(work: String, part: String?, episode: String?): CardLiftAction? {
    val open = LocalOpenEpisodeArtwork.current ?: return null
    if (part == null || episode == null) return null
    return CardLiftAction("تحرير صورة الحلقة", ViewerGlyph.Artwork) {
        open(StudioTarget(work, StudioSlot(StudioRole.Still, part, episode)))
    }
}
private data class StudioRestore(val old: String?, val saved: String?)

@Composable
internal fun ArtworkStudio(
    start: StudioTarget?, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    pickArtwork: StudioFilePicker?, close: () -> Unit,
) {
    val service = remember(model) { model.artworkStudio() } ?: return
    var workId by remember(start) { mutableStateOf(start?.work) }
    var dirty by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var discardStudio by remember { mutableStateOf(false) }
    fun leave(studio: Boolean) {
        if (locked) return
        if (dirty) { discardStudio = studio; askDiscard = true }
        else if (studio) close() else workId = null
    }
    ViewerDialog(onDismissRequest = { leave(true) }) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                val studioWidth = maxWidth
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkIconButton("إغلاق استوديو الصور", ViewerGlyph.Close, { leave(true) }, Modifier.size(44.dp), enabled = !locked)
                        Text("استوديو الصور", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        if (workId != null) WorkButton("معرض المكتبة", ViewerGlyph.Artwork, { leave(false) }, enabled = !locked)
                    }
                    val id = workId
                    if (id == null) StudioGallery(service, model, decodeImage) { workId = it }
                    else key(id) { StudioWork(id, start?.takeIf { it.work == id }?.slot, service, model, decodeImage,
                        pickArtwork, studioWidth, { dirty = it }, { locked = it }) }
                }
            }
        }
        if (askDiscard) ViewerConfirmation("تجاهل المسودة؟", "تجاهل", ViewerGlyph.Close, locked,
            dismiss = { askDiscard = false },
            confirm = { askDiscard = false; dirty = false; if (discardStudio) close() else workId = null }) {
            Text("لم تُطبَّق التغييرات على المكتبة.")
        }
    }
}

@Composable
private fun StudioGallery(service: ArtworkStudioService, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?, open: (String) -> Unit) {
    var search by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var role by remember { mutableStateOf(StudioRole.Poster) }
    var result by remember { mutableStateOf<CatalogPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var missing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(search, page, retry) {
        result = null; error = null
        delay(190)
        runStudio({ error = it }) { result = service.browse(search, page) }
    }
    fun artwork(item: io.nahhasio.client.api.model.WorkSummary): Artwork? = when (role) {
        StudioRole.Poster -> item.poster
        StudioRole.Banner -> item.banner
        StudioRole.Logo -> item.logo
        StudioRole.Still, StudioRole.Profile -> null
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ViewerCatalogSearch(search, { search = it.take(100); page = 1 }, focus, {}, Modifier.fillMaxWidth(), "ابحث عن عمل…")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            StudioRole.entries.filter { it != StudioRole.Still && it != StudioRole.Profile }.forEach { kind ->
                ViewerChip(role == kind, { role = kind }, { Text(kind.label) })
            }
            ViewerChip(missing, { missing = !missing }, { Text("الصور الناقصة في هذه الصفحة") })
        }
        error?.let { SourceNotice(it, error = true); WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ }) }
        if (result == null && error == null) SourceNotice("جارٍ تحميل المعرض…", busy = true)
        val rows = result?.items.orEmpty().filter { !missing || artwork(it.work) == null }
        if (result != null && rows.isEmpty()) SourceNotice("لا توجد نتائج في هذه الصفحة.")
        LazyVerticalGrid(GridCells.Adaptive(if (role == StudioRole.Poster) 133.dp else 195.dp),
            Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.work.id }) { row ->
                val art = artwork(row.work)
                val image by rememberCatalogBitmap(art, 320, model, decode)
                StudioTile(role, image, catalogTitle(row.work, null, false),
                    if (art == null) "بلا صورة" else "⁦${art.width} × ${art.height}⁩") { open(row.work.id) }
            }
        }
        result?.let { catalog ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                WorkButton("السابق", ViewerGlyph.Back, { page-- }, enabled = page > 1)
                Text("⁦$page⁩", Modifier.weight(1f))
                WorkButton("التالي", ViewerGlyph.Forward, { page++ }, enabled = page.toLong() * catalog.pageSize < catalog.total)
            }
        }
    }
}

@Composable
private fun StudioWork(
    id: String, initial: StudioSlot?, service: ArtworkStudioService, model: ViewerViewModel,
    decode: (ByteArray) -> ImageBitmap?, pickArtwork: StudioFilePicker?, studioWidth: Dp,
    setDirty: (Boolean) -> Unit, setLocked: (Boolean) -> Unit,
) {
    var snapshot by remember { mutableStateOf<StudioSnapshot?>(null) }
    var work by remember { mutableStateOf<WorkDetail?>(null) }
    var slot by remember { mutableStateOf(initial ?: StudioSlot(StudioRole.Poster)) }
    val draft = remember { mutableStateMapOf<StudioSlot, StudioDraft>() }
    val restored = remember { mutableStateMapOf<StudioSlot, StudioRestore>() }
    var candidates by remember { mutableStateOf<StudioCandidates?>(null) }
    var batch by remember { mutableStateOf<Map<Int, StudioCandidate>>(emptyMap()) }
    var batchPart by remember { mutableStateOf<String?>(null) }
    var library by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SideEffect { setDirty(draft.isNotEmpty()); setLocked(busy) }
    fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; notice = null
        scope.launch { try { runStudio({ error = it }, block) } finally { busy = false } }
    }
    LaunchedEffect(id, retry) {
        error = null
        runStudio({ error = it }) { snapshot = service.read(id); work = service.work(id) }
    }
    val doc = snapshot
    val detail = work
    if (doc == null || detail == null) {
        if (error == null) SourceNotice("جارٍ تحميل صور العمل…", busy = true)
        else { SourceNotice(error.orEmpty(), error = true); WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ }) }
        return
    }
    fun select(next: StudioSlot) {
        if (busy || next == slot) return
        slot = next; library = false; candidates = null
    }
    val partDetail = detail.installments.firstOrNull { it.id == slot.part }
    val standalone = doc.parts.size == 1 && doc.parts.first().string("kind") == "movie"
    val roles = StudioRole.entries.filter { it != StudioRole.Still && it != StudioRole.Profile }
    val episode = partDetail?.episodes?.firstOrNull { it.id == slot.episode }
    fun upload(target: StudioSlot) {
        if (busy || pickArtwork == null) return
        busy = true
        error = null
        pickArtwork { result ->
            busy = false
            result.fold({ if (it != null) draft[target] = it },
                { error = it.message ?: "تعذّر فتح الصورة." })
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(doc.title, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineSmall)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { SourceNotice(it, error = true) }
        notice?.let { SourceNotice(it) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val partIds = listOf(null) + doc.parts.mapNotNull { it.string("id") }
                    ViewerChoice("النطاق", slot.part, partIds, { key ->
                        doc.part(key)?.string("title")?.takeIf(String::isNotBlank)
                            ?: if (key == null) "العمل" else "الإصدار ⁦${doc.part(key)?.string("position").orEmpty()}⁩"
                    }, Modifier.width(178.dp)) { select(StudioSlot(StudioRole.Poster, it)) }
                    if (episode != null) WorkButton("صور الحلقات", ViewerGlyph.Back,
                        { select(StudioSlot(StudioRole.Poster, slot.part)) }, enabled = !busy,
                        primary = true, neutralPrimary = true)
                }
            }
            if (standalone && slot.part == null) item { SourceNotice("يستخدم الفيلم صور العمل ما لم يكن له اختيار مستقل.") }
            item {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 820.dp) 3 else 1
                    val previewHeight = if (episode != null) 270.dp else if (columns == 3) 220.dp else 164.dp
                    val targets = if (episode != null) listOf(slot) else roles.map { StudioSlot(it, slot.part) }
                    val card: @Composable (StudioSlot, Modifier) -> Unit = { target, modifier ->
                        val own = studioArtwork(detail, target)
                        val inherited = studioArtwork(detail, StudioSlot(target.role)).takeIf {
                            target.part != null && target.episode == null
                        }
                        val art = own ?: inherited
                        val largePreview = episode != null
                        val bitmap by rememberCatalogBitmap(art, if (largePreview) 1280 else 640, model, decode)
                        val pending = draft[target]
                        val preview = studioDraftPreview(pending, inherited, service, model, decode, largePreview)
                        Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (pending != null) MaterialTheme.colorScheme.onSurface else viewerLine)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (largePreview && pending != null) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StudioTile(target.role, bitmap, "الحالية", "", Modifier.weight(1f), fit = true)
                                        StudioTile(target.role, preview, "في المسودة", "", Modifier.weight(1f), fit = true)
                                    }
                                } else StudioImage(target.role, preview ?: bitmap, Modifier.fillMaxWidth(), fit = !largePreview,
                                    previewHeight = previewHeight.takeUnless { largePreview })
                                Text(episode?.displayTitle() ?: target.role.label, style = MaterialTheme.typography.titleLarge)
                                Text(when {
                                    pending != null -> "تغيير في المسودة"
                                    art == null -> "بلا صورة"
                                    own == null -> "يستخدم صورة العمل"
                                    else -> "⁦${art.width} × ${art.height}⁩"
                                }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    WorkButton("مكتبة الصور", ViewerGlyph.Artwork, { select(target); library = true }, enabled = !busy)
                                    WorkButton("المزوّدون", ViewerGlyph.Search, {
                                        select(target)
                                        candidates = null
                                        task { candidates = service.find(doc, target) }
                                    }, enabled = !busy)
                                    if (pickArtwork != null) WorkButton("رفع صورة", ViewerGlyph.Upload,
                                        { upload(target) }, enabled = !busy)
                                    if (target.part != null && target.episode == null && doc.path(target) != null) {
                                        WorkButton("استخدام صورة العمل", ViewerGlyph.Link,
                                            { draft[target] = StudioDraft.Inherit }, enabled = !busy)
                                    }
                                    restored[target]?.takeIf { doc.path(target) == it.saved }?.let { prior ->
                                        WorkButton("استعادة الصورة السابقة", ViewerGlyph.Reset,
                                            { draft[target] = StudioDraft.Restore(prior.old) }, enabled = !busy)
                                    }
                                    if (pending != null) WorkIconButton("إزالة من المسودة", ViewerGlyph.Close,
                                        { draft.remove(target) }, Modifier.size(44.dp), enabled = !busy)
                                }
                            }
                        }
                    }
                    if (columns == 3 && targets.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            targets.forEach { card(it, Modifier.weight(1f)) }
                        }
                    } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        targets.forEach { card(it, Modifier.widthIn(max = if (episode != null) 760.dp else 820.dp).fillMaxWidth()) }
                    }
                }
            }
            if (partDetail != null && episode == null && partDetail.episodes.isNotEmpty()) {
                val columns = when {
                    studioWidth >= 940.dp -> 3
                    studioWidth >= 510.dp -> 2
                    else -> 1
                }
                val missing = partDetail.episodes.filter { it.still == null }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("صور الحلقات", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        if (missing.isNotEmpty()) WorkButton("ابحث عن الصور الناقصة · ⁦${missing.size}⁩", ViewerGlyph.Search, {
                            task {
                                batch = service.batch(doc, partDetail.id)
                                    .filterKeys { number -> missing.any { it.number.toDoubleOrNull() == number.toDouble() } }
                                batchPart = partDetail.id
                                notice = if (batch.isEmpty()) "لم يُعثر على صور للحلقات الناقصة."
                                    else "وُجدت صور لـ ⁦${batch.size}⁩ من الحلقات الناقصة."
                            }
                        }, enabled = !busy)
                    }
                }
                val episodes = partDetail.episodes.sortedBy { it.position }
                items(episodes.chunked(columns), key = { "episodes:${it.first().id}" }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { entry ->
                            val target = StudioSlot(StudioRole.Still, partDetail.id, entry.id)
                            val number = entry.number.toDoubleOrNull()?.let { n -> n.toInt().takeIf { it.toDouble() == n } }
                            val found = if (entry.still == null && batchPart == partDetail.id) batch[number] else null
                            val image by rememberCatalogBitmap(entry.still, 640, model, decode)
                            val staged = studioDraftPreview(draft[target], null, service, model, decode, false)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StudioTile(StudioRole.Still, staged ?: image, entry.displayTitle(),
                                    if (target in draft) "في المسودة" else if (entry.still == null) "بلا صورة" else "تحرير الصورة",
                                    Modifier.fillMaxWidth(), selected = target in draft, enabled = !busy) { select(target) }
                                if (found != null && target !in draft) WorkButton("استخدم المقترحة", ViewerGlyph.Plus,
                                    { draft[target] = StudioDraft.Pick(found) }, enabled = !busy)
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (draft.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            WorkButton("راجع التغييرات · ⁦${draft.size}⁩", ViewerGlyph.Check, { review = true },
                enabled = !busy, primary = true, neutralPrimary = true)
        }
    }
    candidates?.let { results ->
        key(slot, results) {
            StudioProviderPicker(slot, results, (draft[slot] as? StudioDraft.Pick)?.candidate, service, decode,
                close = { candidates = null }, select = { draft[slot] = StudioDraft.Pick(it) })
        }
    }
    if (library) key(slot) {
        StudioLibraryPicker(slot, doc.path(slot), draft[slot], service, model, decode,
            close = { library = false }, select = { draft[slot] = StudioDraft.Existing(it) })
    }
    if (review) ViewerDialog(onDismissRequest = { if (!busy) review = false }) {
        Surface(Modifier.widthIn(max = 960.dp).fillMaxWidth(.94f).heightIn(max = 720.dp),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.padding(18.dp)) {
                StudioReview(doc, detail, draft, service, model, decode, busy, error,
                    back = { review = false }, remove = { draft.remove(it) }, apply = {
                        val pending = draft.toMap()
                        task {
                            val latest = service.read(id)
                            if (latest.revision != doc.revision) {
                                snapshot = latest
                                work = service.work(id)
                                draft.clear()
                                error("تغيّر العمل. أُعيد تحميله ولم تُحفظ المسودة؛ راجع الصور ثم اختر من جديد.")
                            }
                            val paths = pending.mapValues { (target, item) ->
                                service.resolve(item, target.role, doc.title)
                            }.filter { (target, path) -> doc.path(target) != path }
                            if (paths.isNotEmpty()) {
                                val saved = service.apply(doc, paths)
                                paths.forEach { (target, path) -> restored[target] = StudioRestore(doc.path(target), path) }
                                snapshot = saved
                                draft.clear()
                                val updated = service.work(id)
                                work = updated
                                model.refreshArtworkWork(updated)
                                review = false
                                notice = "حُفظت تغييرات الصور."
                            } else { draft.clear(); review = false; notice = "الصور المحددة معيّنة بالفعل." }
                        }
                    })
            }
        }
    }
}

internal fun studioArtwork(detail: WorkDetail, slot: StudioSlot): Artwork? {
    val part = detail.installments.firstOrNull { it.id == slot.part }
    if (slot.episode != null) return part?.episodes?.firstOrNull { it.id == slot.episode }?.still
    if (slot.part == null) return when (slot.role) {
        StudioRole.Poster -> detail.poster
        StudioRole.Banner -> detail.banner
        StudioRole.Logo -> detail.logo
        StudioRole.Still, StudioRole.Profile -> null
    }
    return part?.artwork?.firstOrNull { it.role.value == slot.role.wire }?.let {
        Artwork(it.id, it.url, it.mimeType, it.width, it.height, it.byteSize, it.sha256, it.originalFilename, it.focalX, it.focalY)
    }
}

@Composable
internal fun studioPreview(candidate: StudioCandidate?, service: ArtworkStudioService,
    decode: (ByteArray) -> ImageBitmap?, comparison: Boolean = false,
): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, candidate?.preview, service, comparison) {
        value = null
        if (candidate != null) runStudio({}) {
            val bytes = service.preview(candidate, comparison)
            value = withContext(Dispatchers.Default) { decode(bytes) }
        }
    }
    return image
}

@Composable
internal fun StudioTile(role: StudioRole, bitmap: ImageBitmap?, title: String, detail: String,
    modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, fit: Boolean = false,
    selectionMark: ViewerGlyph? = null, open: (() -> Unit)? = null) {
    val theme = MaterialTheme.colorScheme
    val shape = Design.current.shape(SurfaceKind.Card)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val border = BorderStroke(if (selected || focused) 2.dp else 1.dp,
        if (selectionMark != null) theme.onSurface else if (selected || focused) theme.primary else if (hovered) theme.outline else viewerLine)
    val face: @Composable () -> Unit = {
        Column {
            Box {
                StudioImage(role, bitmap, Modifier.fillMaxWidth(), fit = fit)
                if (selectionMark != null) Surface(
                    Modifier.align(Alignment.TopEnd).padding(7.dp).size(28.dp),
                    shape = CircleShape, color = theme.onSurface, contentColor = theme.surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ViewerIcon(selectionMark, LocalContentColor.current, Modifier.size(16.dp))
                    }
                }
            }
            Text("⁨$title⁩", Modifier.padding(start = 9.dp, end = 9.dp, top = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall)
            Text(detail, Modifier.padding(start = 9.dp, end = 9.dp, bottom = 8.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = theme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (open == null) Surface(modifier, shape = shape, color = theme.surface, border = border, content = face)
    else Surface(open, modifier.then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .semantics { this.selected = selected }, enabled = enabled, shape = shape,
        color = if (hovered) theme.surfaceVariant else theme.surface, border = border,
        interactionSource = interaction, content = face)
}

@Composable
internal fun StudioImage(role: StudioRole, bitmap: ImageBitmap?, modifier: Modifier, fit: Boolean = false,
    previewHeight: Dp? = null,
) {
    val shape = Design.current.shape(SurfaceKind.Card)
    Box(modifier.then(if (previewHeight != null) Modifier.height(previewHeight) else Modifier.aspectRatio(role.ratio)).clip(shape)
        .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Crossfade(bitmap, Modifier.matchParentSize(), label = "Artwork studio preview") { image ->
            if (image != null) FramedArtwork(image, Modifier.fillMaxSize(),
                fit = fit || role == StudioRole.Logo || role == StudioRole.Poster)
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ViewerIcon(ViewerGlyph.Poster, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(21.dp))
            }
        }
    }
}

internal suspend fun runStudio(fail: (String) -> Unit, block: suspend () -> Unit) {
    try { block() }
    catch (cancel: CancellationException) { throw cancel }
    catch (error: ViewerException) { fail(error.reason.message) }
    catch (_: IllegalArgumentException) { fail("تعذّر قراءة بيانات الصورة.") }
    catch (error: IllegalStateException) { fail(error.message ?: "تعذّرت عملية الصور.") }
}
