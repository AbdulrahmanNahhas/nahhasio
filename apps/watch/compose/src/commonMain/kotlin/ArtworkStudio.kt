package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.FramedArtwork
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.ViewerDialog
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerTabs
import io.nahhasio.client.ui.ViewerFieldLabel
import io.nahhasio.client.ui.ViewerPanelDialog
import io.nahhasio.client.ui.ViewerPagePanel
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.coroutines.withContext

internal val LocalOpenArtworkStudio = compositionLocalOf<((String) -> Unit)?> { null }

internal val LocalOpenEpisodeArtwork = compositionLocalOf<((StudioTarget) -> Unit)?> { null }
internal data class StudioTarget(
    val work: String, val slot: StudioSlot = StudioSlot(StudioRole.Poster),
    val page: WorkEditorPage = if (slot.part == null) WorkEditorPage.Details else WorkEditorPage.Episodes,
    val missingStills: Boolean = false,
    val addVideo: Boolean = false,
)
internal typealias StudioFilePicker = ((Result<StudioDraft.Upload?>) -> Unit) -> Unit

@Composable
internal fun episodeArtworkAction(work: String, part: String?, episode: String?): CardLiftAction? {
    val open = LocalOpenEpisodeArtwork.current ?: return null
    if (part == null || episode == null) return null
    return CardLiftAction("تهيئة العمل", ViewerGlyph.Settings) {
        open(StudioTarget(work, StudioSlot(StudioRole.Still, part, episode)))
    }
}
private data class StudioRestore(val old: String?, val saved: String?)

@Composable
internal fun ConfigureWork(
    target: StudioTarget, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    pickArtwork: StudioFilePicker?, close: () -> Unit,
) {
    val service = remember(model, target) { model.artworkStudio() } ?: return
    var dirty by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var backInside by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun leave() {
        if (!locked) {
            if (dirty) askDiscard = true else close()
        }
    }
    ViewerDialog(onDismissRequest = { if (!locked) backInside?.invoke() ?: leave() }) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val width = maxWidth
                Column(Modifier.width(width).fillMaxHeight().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    key(target) {
                        StudioWork(target, service, model, decodeImage,
                            pickArtwork, width - 32.dp, ::leave, { dirty = it }, { locked = it }, { backInside = it })
                    }
                }
            }
        }
        if (askDiscard) ViewerConfirmation("تجاهل المسودة؟", "تجاهل", ViewerGlyph.Close, locked,
            dismiss = { askDiscard = false }, confirm = close) {
            Text("لم تُطبَّق التغييرات على الفهرس.")
        }
    }
}

@Composable
private fun StudioWork(
    target: StudioTarget, service: ArtworkStudioService, model: ViewerViewModel,
    decode: (ByteArray) -> ImageBitmap?, pickArtwork: StudioFilePicker?, studioWidth: Dp,
    close: () -> Unit, setDirty: (Boolean) -> Unit, setLocked: (Boolean) -> Unit, setBack: ((() -> Unit)?) -> Unit,
) {
    val id = target.work
    var snapshot by remember { mutableStateOf<StudioSnapshot?>(null) }
    var work by remember { mutableStateOf<WorkDetail?>(null) }
    var episodeScope by remember { mutableStateOf(target.slot) }
    var artworkScope by remember { mutableStateOf(StudioSlot(StudioRole.Poster, target.slot.part)) }
    val draft = remember { mutableStateMapOf<StudioSlot, StudioDraft>() }
    val fields = remember { mutableStateMapOf<WorkField, JsonElement>() }
    var page by remember { mutableStateOf(target.page) }
    var startVideoImport by remember { mutableStateOf(target.addVideo) }
    val restored = remember { mutableStateMapOf<StudioSlot, StudioRestore>() }
    var candidates by remember { mutableStateOf<Pair<StudioSlot, StudioCandidates>?>(null) }
    var batch by remember { mutableStateOf<Map<Int, StudioCandidate>>(emptyMap()) }
    var batchPart by remember { mutableStateOf<String?>(null) }
    var missingOnly by remember { mutableStateOf(target.missingStills) }
    var showPartFields by remember { mutableStateOf(false) }
    var documentMode by remember { mutableStateOf<WorkDocumentMode?>(null) }
    var expandedEpisode by remember { mutableStateOf<String?>(null) }
    var library by remember { mutableStateOf<StudioSlot?>(null) }
    var review by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val episodeList = rememberLazyListState()
    SideEffect { setDirty(draft.isNotEmpty() || fields.isNotEmpty()); setLocked(busy) }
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioHeading("تهيئة العمل", false, close)
            if (error == null) SourceNotice("جارٍ تحميل بيانات العمل…", busy = true)
            else {
                SourceNotice(error.orEmpty(), error = true)
                WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ })
            }
        }
        return
    }
    val slot = when (page) {
        WorkEditorPage.Artwork -> artworkScope
        WorkEditorPage.Episodes -> if (episodeScope.part == null) {
            val missingPart = if (target.missingStills) detail.installments.firstOrNull { part ->
                part.episodes.any { doc.path(StudioSlot(StudioRole.Still, part.id, it.id)) == null }
            } else null
            StudioSlot(StudioRole.Poster, missingPart?.id ?: detail.installments.firstOrNull()?.id)
        } else episodeScope
        else -> episodeScope
    }
    fun select(next: StudioSlot) {
        if (busy || next == slot) return
        if (page == WorkEditorPage.Artwork) artworkScope = next else episodeScope = next
        library = null
        candidates = null
    }
    fun change(field: WorkField, value: JsonElement) {
        if (busy) return
        if (field.value(doc) == value) fields.remove(field) else fields[field] = value
    }
    val partDetail = detail.installments.firstOrNull { it.id == slot.part }
    val roles = listOf(StudioRole.Poster, StudioRole.Banner, StudioRole.Logo)
    val episode = partDetail?.episodes?.firstOrNull { it.id == slot.episode }
    fun backToEpisodes() {
        episode?.let { expandedEpisode = it.id }
        episodeScope = StudioSlot(StudioRole.Poster, slot.part)
        page = WorkEditorPage.Episodes
    }
    SideEffect { setBack(if (episode != null && page in setOf(WorkEditorPage.Episodes, WorkEditorPage.Media)) ::backToEpisodes else null) }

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

    val editArtwork: @Composable (StudioSlot, Modifier) -> Unit = { slot, modifier ->
        val own = studioArtwork(detail, slot)
        val inherited = studioArtwork(detail, StudioSlot(slot.role)).takeIf { slot.part != null && slot.episode == null }
        val current = own ?: inherited
        val bitmap by rememberCatalogBitmap(current, 640, model, decode)
        val pending = draft[slot]
        val inheritedDraft = if (pending == StudioDraft.Inherit) draft[StudioSlot(slot.role)] ?: pending else pending
        val proposed = studioDraftPreview(inheritedDraft, inherited, service, model, decode, true)
        ViewerPagePanel(modifier) {
            val currentStatus = when {
                current == null -> "لم تُعيّن صورة"
                own == null -> "من العمل"
                else -> "⁦${current.width} × ${current.height}⁩"
            }
            Text(slot.role.label, style = MaterialTheme.typography.titleMedium)
            if (slot.role != StudioRole.Still && pending == null) {
                StudioImage(slot.role, bitmap, Modifier.fillMaxWidth(), fit = slot.role != StudioRole.Banner,
                    previewHeight = if (studioWidth >= 810.dp) 198.dp else 156.dp)
                ViewerFieldLabel(currentStatus)
            } else {
                StudioArtworkComparison(slot.role, bitmap, currentStatus, proposed, pending?.let(::studioDraftCaption),
                    previewWidth = if (slot.role == StudioRole.Still && pending == null) 392.dp else null)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WorkButton("المزوّدون", ViewerGlyph.Search, {
                    candidates = null
                    task { candidates = slot to service.find(doc, slot) }
                }, enabled = !busy, filled = true)
                WorkButton("المكتبة", ViewerGlyph.Artwork, { library = slot }, enabled = !busy, filled = true)
                if (pickArtwork != null) WorkButton("رفع", ViewerGlyph.Upload, { upload(slot) }, enabled = !busy, filled = true)
                if (slot.part != null && slot.episode == null && doc.path(slot) != null && pending != StudioDraft.Inherit) {
                    WorkButton("استخدام صورة العمل", ViewerGlyph.Link,
                        { draft[slot] = StudioDraft.Inherit }, enabled = !busy, filled = true)
                }
                restored[slot]?.takeIf { pending == null && doc.path(slot) == it.saved }?.let { prior ->
                    WorkButton("استعادة الصورة السابقة", ViewerGlyph.Reset,
                        { draft[slot] = StudioDraft.Restore(prior.old) }, enabled = !busy, filled = true)
                }
                if (pending != null) WorkButton("إزالة من المسودة", ViewerGlyph.Close,
                    { draft.remove(slot) }, enabled = !busy, filled = true)
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val tabs: @Composable () -> Unit = {
            ViewerTabs(WorkEditorPage.entries, page, WorkEditorPage::label, compact = studioWidth < 500.dp, enabled = !busy) {
                page = it
            }
        }
        StudioHeading(doc.title, busy, close, if (studioWidth >= 740.dp) tabs else null)
        if (studioWidth < 450.dp) {
            WorkEditorPage.entries.chunked(3).forEach { group ->
                ViewerTabs(group, page, WorkEditorPage::label, compact = true, enabled = !busy) { page = it }
            }
        } else if (studioWidth < 740.dp) tabs()
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.takeUnless { review }?.let { SourceNotice(it, error = true) }
        notice?.let { SourceNotice(it) }
        val scroll = if (page == WorkEditorPage.Episodes && episode == null) episodeList
            else key(page, slot.episode, slot.part) { rememberLazyListState() }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = scroll,
            contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (page) {
                WorkEditorPage.Details -> item {
                    WorkEditorDetails(doc, detail, model, decode, service, draft[StudioSlot(StudioRole.Poster)], fields, busy, ::change) {
                        artworkScope = StudioSlot(StudioRole.Poster)
                        page = WorkEditorPage.Artwork
                    }
                }
                WorkEditorPage.Editorial -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkButton("وثيقة العمل المتقدمة", ViewerGlyph.Note, { documentMode = WorkDocumentMode.Full },
                            enabled = !busy && fields.isEmpty() && draft.isEmpty(), filled = true)
                        WorkEditorialFields(doc, service, fields, busy, ::change)
                    }
                }
                WorkEditorPage.References -> item { WorkEditorReferences(doc, detail, fields, busy, ::change) }
                else -> item {
                    val partIds = doc.parts.mapNotNull { it.string("id") }.let {
                        if (page == WorkEditorPage.Episodes && it.isNotEmpty()) it else listOf(null) + it
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        if (episode != null && page in setOf(WorkEditorPage.Episodes, WorkEditorPage.Media)) {
                            WorkButton("كل الحلقات", ViewerGlyph.Back, ::backToEpisodes, enabled = !busy, filled = true)
                        }
                        if (partIds.size > 1 || partDetail != null) ViewerChoice(
                            "النطاق", slot.part, partIds, { part ->
                                doc.part(part)?.string("title")?.takeIf(String::isNotBlank)
                                    ?: if (part == null) "العمل كاملًا" else "الإصدار ⁦${doc.part(part)?.string("position").orEmpty()}⁩"
                            }, Modifier.width(206.dp), enabled = !busy,
                        ) {
                            if (page == WorkEditorPage.Episodes) {
                                episodeList.requestScrollToItem(0)
                                showPartFields = false
                            }
                            select(StudioSlot(if (page == WorkEditorPage.Artwork) slot.role else StudioRole.Poster, it))
                        }
                        if (page != WorkEditorPage.Artwork && partDetail?.episodes?.isNotEmpty() == true &&
                            (page == WorkEditorPage.Media || episode != null)) {
                            val choices = if (page == WorkEditorPage.Media) listOf(null) + partDetail.episodes else partDetail.episodes
                            ViewerChoice("الحلقة", episode, choices, { it?.displayTitle() ?: "كل الحلقات" }, Modifier.width(206.dp),
                                enabled = !busy) { select(StudioSlot(StudioRole.Still, slot.part, it?.id)) }
                        }
                        if (page == WorkEditorPage.Episodes && episode == null) {
                            val canEditStructure = !busy && fields.isEmpty() && draft.isEmpty()
                            WorkButton("أضف إصدارًا", ViewerGlyph.Plus, { documentMode = WorkDocumentMode.Release },
                                enabled = canEditStructure, filled = true)
                            if (partDetail?.kind?.value == "season") WorkButton("أضف حلقات", ViewerGlyph.Episodes,
                                { documentMode = WorkDocumentMode.Episodes }, enabled = canEditStructure, filled = true)
                        }
                        if (page == WorkEditorPage.Episodes && episode == null && partDetail?.episodes?.isNotEmpty() == true) {
                            WorkButton("بيانات الإصدار", ViewerGlyph.Info,
                                { showPartFields = true }, enabled = !busy, filled = true)
                        }
                    }
                }
            }
            if (page == WorkEditorPage.Media) item {
                val autoOpen = startVideoImport
                LaunchedEffect(Unit) { startVideoImport = false }
                WorkEditorMedia(doc, detail, slot, model, fields, busy, error, ::change, ::task, autoOpen) { notice = it }
            }
            if (page == WorkEditorPage.Artwork) {
                val columns = when {
                    studioWidth >= 810.dp -> 3
                    studioWidth >= 540.dp -> 2
                    else -> 1
                }
                items(roles.chunked(columns), key = { it.first().wire }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { role -> key(role) { editArtwork(StudioSlot(role, slot.part), Modifier.weight(1f)) } }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (page == WorkEditorPage.Episodes) {
                if (partDetail == null) item { SourceNotice("لا توجد مواسم أو إصدارات لهذا العمل.") }
                else if (episode != null || partDetail.episodes.isEmpty()) item {
                    val metadata: @Composable (Modifier) -> Unit = { modifier ->
                        ViewerPagePanel(modifier) {
                            WorkUnitFields(doc, slot, episode?.displayTitle() ?: partDetail.title, fields, busy, ::change)
                            WorkButton("ملفات الفيديو", ViewerGlyph.Link, {
                                episodeScope = slot
                                page = WorkEditorPage.Media
                            }, enabled = !busy, filled = true)
                        }
                    }
                    if (episode != null && studioWidth >= 770.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            editArtwork(slot, Modifier.weight(1f))
                            metadata(Modifier.weight(1f))
                        }
                    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        metadata(Modifier.fillMaxWidth())
                        if (episode != null) editArtwork(slot, Modifier.fillMaxWidth())
                    }
                }
            }
            if (page == WorkEditorPage.Episodes && partDetail != null && episode == null && partDetail.episodes.isNotEmpty()) {
                val columns = (studioWidth.value / 200).toInt().coerceIn(1, 4)
                val missing = partDetail.episodes.filter { entry ->
                    val target = StudioSlot(StudioRole.Still, partDetail.id, entry.id)
                    doc.path(target) == null && target !in draft
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        Text("الحلقات · ⁦${partDetail.episodes.size}⁩", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                        ViewerChip(missingOnly, { missingOnly = !missingOnly }, { Text("بلا صورة · ⁦${missing.size}⁩") },
                            enabled = !busy)
                        if (missing.isNotEmpty()) WorkButton("ابحث عن الصور الناقصة", ViewerGlyph.Search, {
                            task {
                                batch = service.batch(doc, partDetail.id)
                                    .filterKeys { number -> missing.any { it.number.toDoubleOrNull() == number.toDouble() } }
                                batchPart = partDetail.id
                                notice = if (batch.isEmpty()) "لم يُعثر على صور للحلقات الناقصة."
                                    else "وُجدت صور لـ ⁦${batch.size}⁩ من الحلقات الناقصة."
                            }
                        }, enabled = !busy, filled = true)
                    }
                    if (missingOnly && missing.isEmpty()) SourceNotice("كل حلقات هذا الإصدار لها صور.")
                }
                val episodes = (if (missingOnly) missing else partDetail.episodes).sortedBy { it.position }
                items(episodes.chunked(columns), key = { "episodes:${it.first().id}" }) { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { entry ->
                                val target = StudioSlot(StudioRole.Still, partDetail.id, entry.id)
                                EpisodeCard(
                                    EpisodeCardDetails(doc.title, entry.displayTitle(),
                                        if (target in draft) "صورة في المسودة" else if (doc.path(target) == null) "بلا صورة" else "",
                                        entry.still, airDate = entry.releaseDate),
                                    model, decode, emptyList(), Modifier.weight(1f), enabled = !busy, showWatchedBadge = false,
                                ) { expandedEpisode = entry.id.takeUnless { it == expandedEpisode } }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        row.firstOrNull { it.id == expandedEpisode }?.let { entry ->
                            val target = StudioSlot(StudioRole.Still, partDetail.id, entry.id)
                            val found = if (batchPart == partDetail.id && doc.path(target) == null)
                                entry.number.toDoubleOrNull()?.let { it.toInt().takeIf { number -> number.toDouble() == it } }?.let { batch[it] } else null
                            ViewerPagePanel(Modifier.fillMaxWidth()) {
                                Text(entry.displayTitle(), style = MaterialTheme.typography.titleMedium)
                                entry.summary.takeIf(String::isNotBlank)?.let {
                                    Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    WorkButton("تحرير الحلقة وصورتها", ViewerGlyph.Settings, { select(target) }, enabled = !busy, filled = true)
                                    WorkButton("أضف فيديو", ViewerGlyph.Plus, {
                                        episodeScope = target
                                        startVideoImport = true
                                        page = WorkEditorPage.Media
                                    }, enabled = !busy, filled = true)
                                    WorkButton("ملفات الحلقة", ViewerGlyph.Link, {
                                        episodeScope = target
                                        page = WorkEditorPage.Media
                                    }, enabled = !busy, filled = true)
                                    if (found != null && target !in draft) WorkButton("استخدم الصورة المقترحة", ViewerGlyph.Plus,
                                        { draft[target] = StudioDraft.Pick(found) }, enabled = !busy, filled = true)
                                }
                            }
                        }
                    }
                }
            }
        }
        val changes = draft.size + fields.size
        if (changes > 0) Surface(shape = Design.current.shape(SurfaceKind.Card), color = Design.current.colors.panel) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("مسودة · ⁦$changes⁩", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                WorkButton("راجع التغييرات", ViewerGlyph.Check, { review = true },
                    enabled = !busy && fields.none { (field, value) -> workFieldError(field, value) != null },
                    primary = true, compact = true)
            }
        }
    }
    documentMode?.let { mode ->
        WorkDocumentEditor(doc, service, mode, slot.part, { documentMode = null }) {
            val latest = service.read(id)
            val updated = service.work(id)
            snapshot = latest
            work = updated
            if (mode == WorkDocumentMode.Full) {
                episodeScope = StudioSlot(StudioRole.Poster)
                artworkScope = StudioSlot(StudioRole.Poster)
            }
            model.catalogRecordChanged()
            model.refreshArtworkWork(updated)
            notice = "حُفظت تغييرات العمل."
            documentMode = null
        }
    }
    if (showPartFields && partDetail != null && page == WorkEditorPage.Episodes) {
        ViewerPanelDialog({ showPartFields = false }, Modifier.widthIn(max = 640.dp).fillMaxWidth(.94f)) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkUnitFields(doc, StudioSlot(StudioRole.Poster, partDetail.id), partDetail.title, fields, busy, ::change)
                WorkButton("تمّ", ViewerGlyph.Check, { showPartFields = false }, filled = true)
            }
        }
    }
    candidates?.let { (slot, results) ->
        key(slot, results) {
            StudioProviderPicker(slot, results, (draft[slot] as? StudioDraft.Pick)?.candidate, service, decode,
                close = { candidates = null }, select = { draft[slot] = StudioDraft.Pick(it) })
        }
    }
    library?.let { slot ->
        key(slot) {
            StudioLibraryPicker(slot, doc.path(slot), draft[slot], service, model, decode,
                close = { library = null }, select = { draft[slot] = StudioDraft.Existing(it) })
        }
    }
    if (review) ViewerDialog(onDismissRequest = { if (!busy) review = false }) {
        Surface(Modifier.widthIn(max = 960.dp).fillMaxWidth(.94f).heightIn(max = 720.dp),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.padding(18.dp)) {
                StudioReview(doc, detail, draft, fields, service, model, decode, busy, error,
                    back = { review = false }, remove = { draft.remove(it) }, apply = {
                        val pending = draft.toMap()
                        val changes = fields.toMap()
                        task {
                            val latest = service.read(id)
                            if (latest.revision != doc.revision) {
                                val updated = service.work(id)
                                val missingOwner = pending.keys.any { runCatching { latest.owner(it) }.isFailure } ||
                                    changes.keys.any { runCatching { it.value(latest) }.isFailure }
                                if (missingOwner) error("تغيّرت بنية العمل. بقيت المسودة مفتوحة ولم يُحفظ شيء.")
                                snapshot = latest
                                work = updated
                                fields.entries.removeAll { (field, value) -> field.value(latest) == value }
                                error("تغيّر العمل. حُدّثت المقارنة مع إبقاء المسودة؛ راجع التغييرات مرة أخرى.")
                            }
                            val paths = pending.mapValues { (target, item) ->
                                service.resolve(item, target.role, doc.title)
                            }.filter { (target, path) -> doc.path(target) != path }
                            if (paths.isNotEmpty() || changes.isNotEmpty()) {
                                val saved = service.apply(doc, paths, changes)
                                paths.forEach { (target, path) -> restored[target] = StudioRestore(doc.path(target), path) }
                                snapshot = saved
                                draft.clear()
                                fields.clear()
                                review = false
                                model.catalogRecordChanged()
                                notice = "حُفظت تغييرات العمل."
                                val updated = service.work(id)
                                work = updated
                                model.refreshArtworkWork(updated)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkUnitFields(
    doc: StudioSnapshot, slot: StudioSlot, title: String, fields: Map<WorkField, JsonElement>,
    busy: Boolean, change: (WorkField, JsonElement) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    WorkEditorText(doc, WorkField("title", slot.part, slot.episode), fields, busy, change, nullable = slot.episode != null)
    WorkEditorText(doc, WorkField("summary", slot.part, slot.episode), fields, busy, change, multiline = true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.widthIn(max = 212.dp)) {
            WorkEditorText(doc, WorkField("releaseDate", slot.part, slot.episode), fields, busy, change, nullable = true, ltr = true)
        }
        Box(Modifier.widthIn(max = 160.dp)) {
            WorkEditorText(doc, WorkField("runtimeMinutes", slot.part, slot.episode), fields, busy, change, nullable = true, numeric = true, ltr = true)
        }
        if (slot.episode == null) WorkEnumField(doc, WorkField("status", slot.part), releaseStatuses, fields, busy, change)
    }
    if (slot.episode == null) {
        var advanced by remember(slot.part) { mutableStateOf(false) }
        WorkButton(if (advanced) "إخفاء تقييم الإصدار" else "تقييم الإصدار وتصنيفه", ViewerGlyph.Info,
            { advanced = !advanced }, filled = true)
        if (advanced) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkEnumField(doc, WorkField("audienceOverride", slot.part), workAudiences, fields, busy, change, inherit = true)
                WorkEnumField(doc, WorkField("ageOverride", slot.part), workAges, fields, busy, change, inherit = true)
                listOf("sexualityRisk", "behavioralRisk", "theologyRisk").forEach {
                    WorkEnumField(doc, WorkField("${it}Override", slot.part), workRisks, fields, busy, change, inherit = true)
                }
                editorialLabels.keys.filter { it.startsWith("score.") }.forEach { name ->
                    Box(Modifier.widthIn(max = 160.dp)) {
                        WorkEditorText(doc, WorkField(name, slot.part), fields, busy, change, nullable = true, decimal = true, ltr = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioHeading(title: String, busy: Boolean, close: () -> Unit, tabs: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge)
        tabs?.invoke()
        WorkIconButton("إغلاق محرّر العمل", ViewerGlyph.Close, close, enabled = !busy)
    }
}

private fun studioDraftCaption(change: StudioDraft): String = when (change) {
    StudioDraft.Inherit -> "استخدام صورة العمل"
    is StudioDraft.Restore -> "استعادة صورة محفوظة"
    else -> "في المسودة"
}

@Composable
internal fun StudioArtworkComparison(
    role: StudioRole, current: ImageBitmap?, currentStatus: String, proposed: ImageBitmap?, proposedStatus: String?,
    previewWidth: Dp? = null,
) {
    val width = previewWidth ?: if (role == StudioRole.Poster) 132.dp else 284.dp
    Row(Modifier.widthIn(max = if (proposedStatus == null) width else width * 2 + 8.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioTile(role, current, "الحالية", currentStatus, Modifier.weight(1f), fit = true)
        if (proposedStatus != null) StudioTile(role, proposed, "المقترحة", proposedStatus, Modifier.weight(1f), fit = true)
    }
}

@Composable
internal fun StudioTile(role: StudioRole, bitmap: ImageBitmap?, title: String, detail: String,
    modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, fit: Boolean = false,
    selectionMark: ViewerGlyph? = null, previewHeight: Dp? = null, open: (() -> Unit)? = null) {
    val theme = MaterialTheme.colorScheme
    val shape = Design.current.shape(SurfaceKind.Card)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val hasFocus by interaction.collectIsFocusedAsState()
    val focused = hasFocus && LocalViewerKeyboardNavigation.current
    val border = BorderStroke(1.dp, when {
        focused || selectionMark != null -> theme.onSurface
        selected -> theme.primary.copy(alpha = .65f)
        hovered -> theme.outline
        else -> viewerLine
    })
    val face: @Composable () -> Unit = {
        Column {
            Box {
                StudioImage(role, bitmap, Modifier.fillMaxWidth(), fit = fit, previewHeight = previewHeight)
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
            if (detail.isNotBlank()) Text(detail, Modifier.padding(horizontal = 9.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = theme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(8.dp))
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
