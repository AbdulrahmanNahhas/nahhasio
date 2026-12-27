package io.nahhasio.client

import io.nahhasio.client.ui.ViewerDialog
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.WorkDetail
import kotlinx.coroutines.delay

@Composable
internal fun studioDraftPreview(
    draft: StudioDraft?, inherited: Artwork?, service: ArtworkStudioService, model: ViewerViewModel,
    decode: (ByteArray) -> ImageBitmap?, comparison: Boolean,
): ImageBitmap? = when (draft) {
    is StudioDraft.Pick -> studioPreview(draft.candidate, service, decode, comparison)
    is StudioDraft.Existing -> rememberCatalogBitmapId(draft.image.id, if (comparison) 1280 else 640, model, decode).value
    is StudioDraft.Upload -> draft.preview
    is StudioDraft.Restore -> null
    StudioDraft.Inherit -> rememberCatalogBitmap(inherited, 1280, model, decode).value
    null -> null
}

@Composable
internal fun StudioReview(
    doc: StudioSnapshot, detail: WorkDetail, draft: Map<StudioSlot, StudioDraft>,
    fields: Map<WorkField, kotlinx.serialization.json.JsonElement>, service: ArtworkStudioService,
    model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?, busy: Boolean, error: String?,
    back: () -> Unit, remove: (StudioSlot) -> Unit, apply: () -> Unit,
) {
    val groups = draft.entries.sortedWith(compareBy({ it.key.part != null }, { it.key.part }, { it.key.episode }, { it.key.role }))
        .groupBy { it.key.part to it.key.episode }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("مراجعة تغييرات ⁨${doc.title}⁩", style = MaterialTheme.typography.titleLarge)
        if (busy) SourceNotice("جارٍ تطبيق التغييرات…", busy = true)
        error?.let { SourceNotice(it, error = true) }
        LazyVerticalGrid(if (draft.size == 1) GridCells.Fixed(1) else GridCells.Adaptive(430.dp),
            Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fields.forEach { (field, value) ->
                fullWidth("field:${field.path}") {
                    io.nahhasio.client.ui.ViewerPagePanel(Modifier.fillMaxWidth()) {
                        val part = detail.installments.firstOrNull { it.id == field.part }
                        val episode = part?.episodes?.firstOrNull { it.id == field.episode }
                        val heading = listOfNotNull(part?.title, episode?.displayTitle(), workFieldLabels[field.name])
                        Text(heading.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                        Text("قبل: ${workFieldDisplay(field.name, field.value(doc))}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("بعد: ${workFieldDisplay(field.name, value)}")
                    }
                }
            }
            groups.forEach { (owner, changes) ->
                val part = detail.installments.firstOrNull { it.id == owner.first }
                val episode = part?.episodes?.firstOrNull { it.id == owner.second }
                fullWidth("owner:$owner") {
                    val location = listOfNotNull(part?.title, episode?.let { episodeLabel(it.number) }).joinToString(" · ")
                    Text(location.ifBlank { "صور العمل" }, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                items(changes, key = { it.key.toString() }) { (slot, change) ->
                    val workSlot = StudioSlot(slot.role)
                    val workArt = studioArtwork(detail, workSlot)
                    val current = studioArtwork(detail, slot) ?: workArt.takeIf { slot.part != null && slot.episode == null }
                    val currentBitmap by rememberCatalogBitmap(current, 1280, model, decode)
                    val next = if (change == StudioDraft.Inherit) draft[workSlot] ?: change else change
                    val proposed = studioDraftPreview(next, workArt, service, model, decode, true)
                    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, viewerLine),
                        color = MaterialTheme.colorScheme.surface) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(slot.role.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                WorkIconButton("إزالة هذا التغيير", ViewerGlyph.Close, { remove(slot) },
                                    Modifier.size(40.dp), enabled = !busy)
                            }
                            StudioArtworkComparison(slot.role, currentBitmap,
                                if (current == null) "بلا صورة" else if (doc.path(slot) == null) "من العمل" else "",
                                proposed, if (change == StudioDraft.Inherit) "استخدام صورة العمل"
                                else if (change is StudioDraft.Restore) "استعادة صورة محفوظة"
                                else if (proposed == null) "المعاينة غير متاحة بعد" else "في المسودة")
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            WorkButton("العودة للتحرير", ViewerGlyph.Back, back, enabled = !busy)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (draft.isNotEmpty()) Text("تبقى الصور السابقة في المكتبة.", style = MaterialTheme.typography.labelMedium)
            }
            WorkButton("تطبيق · ⁦${draft.size + fields.size}⁩", ViewerGlyph.Check, apply,
                enabled = !busy && (draft.isNotEmpty() || fields.isNotEmpty()), primary = true, neutralPrimary = true)
        }
    }
}

internal class StudioLibraryGrid(
    val controls: @Composable () -> Unit,
    val result: StudioLibraryPage?,
    val status: @Composable () -> Unit,
    val footer: @Composable () -> Unit,
)

@Composable
internal fun rememberStudioLibraryGrid(
    slot: StudioSlot, shown: Boolean, enabled: Boolean, grid: LazyGridState, service: ArtworkStudioService,
    exactRole: Boolean = true,
): StudioLibraryGrid {
    var query by remember(slot) { mutableStateOf("") }
    var page by remember(slot) { mutableIntStateOf(1) }
    var retry by remember(slot) { mutableIntStateOf(0) }
    var result by remember(slot, query, page, retry) { mutableStateOf<StudioLibraryPage?>(null) }
    var error by remember(slot, query, page, retry) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(shown, slot, query, page, retry) {
        if (shown && result == null) {
            delay(180)
            runStudio({ error = it }) { result = service.library(query, page, slot.role.takeIf { exactRole }) }
        }
    }
    return StudioLibraryGrid(
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                ViewerCatalogSearch(query, { query = it.take(300); page = 1 }, focus, {},
                    Modifier.widthIn(max = 350.dp).fillMaxWidth(.65f), "اسم الصورة أو مسارها…")
                Text(slot.role.label, style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        result = result,
        status = {
            val failure = error
            if (failure == null) SourceNotice("جارٍ تحميل مكتبة الصور…", busy = true)
            else {
                SourceNotice(failure, error = true)
                WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ }, enabled = enabled)
            }
        },
        footer = {
            val more = result?.hasNext == true
            if (page > 1 || more) Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                WorkButton("السابق", ViewerGlyph.Back, { page--; grid.requestScrollToItem(0) }, enabled = enabled && page > 1)
                Text("⁦$page⁩")
                WorkButton("التالي", ViewerGlyph.Forward, { page++; grid.requestScrollToItem(0) }, enabled = enabled && more)
            }
        },
    )
}

internal fun LazyGridScope.studioLibrary(
    state: StudioLibraryGrid, slot: StudioSlot, path: String?, draft: StudioDraft?, model: ViewerViewModel,
    decode: (ByteArray) -> ImageBitmap?, enabled: Boolean, select: (StudioLibraryImage) -> Unit,
) {
    val page = state.result
    if (page == null) fullWidth("asset-status", state.status)
    else {
        if (page.images.isEmpty()) fullWidth("asset-empty") { SourceNotice("لا توجد ملفات صور صالحة في هذه الصفحة.") }
        items(page.images, key = { "asset:${it.id}" }) { image ->
            val bitmap by rememberCatalogBitmapId(image.id, 640, model, decode)
            StudioTile(slot.role, bitmap, image.name, image.dimensions, Modifier.fillMaxWidth(),
                selected = (draft as? StudioDraft.Existing)?.image?.id == image.id || (draft == null && path == image.path),
                enabled = enabled) { select(image) }
        }
    }
}

@Composable
internal fun StudioLibraryPicker(
    slot: StudioSlot, currentPath: String?, initial: StudioDraft?, service: ArtworkStudioService,
    model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?, close: () -> Unit,
    select: (StudioLibraryImage) -> Unit, exactRole: Boolean = true,
) {
    var choice by remember { mutableStateOf((initial as? StudioDraft.Existing)?.image) }
    val grid = rememberLazyGridState()
    val library = rememberStudioLibraryGrid(slot, true, true, grid, service, exactRole)
    ViewerDialog(onDismissRequest = close) {
        Surface(Modifier.widthIn(max = 1140.dp).fillMaxWidth(.94f).fillMaxHeight(.88f),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("مكتبة الصور · ${slot.role.label}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    WorkIconButton("إغلاق مكتبة الصور", ViewerGlyph.Close, close, Modifier.size(44.dp))
                }
                library.controls()
                LazyVerticalGrid(GridCells.Adaptive(if (slot.role == StudioRole.Poster) 135.dp else 175.dp),
                    Modifier.weight(1f).fillMaxWidth(), state = grid,
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    studioLibrary(library, slot, currentPath, choice?.let { StudioDraft.Existing(it) } ?: initial,
                        model, decode, true) { choice = it }
                }
                ViewerDivider()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    library.footer()
                    WorkButton("إضافة إلى المسودة", ViewerGlyph.Check,
                        { choice?.let { select(it); close() } }, enabled = choice != null, primary = true, neutralPrimary = true)
                }
            }
        }
    }
}

@Composable
internal fun StudioProviderPicker(
    slot: StudioSlot, results: StudioCandidates, initial: StudioCandidate?, service: ArtworkStudioService,
    decode: (ByteArray) -> ImageBitmap?, close: () -> Unit, select: (StudioCandidate) -> Unit,
    showMatch: Boolean = false,
) {
    var choice by remember { mutableStateOf(initial) }
    var provider by remember { mutableStateOf<String?>(null) }
    val role = slot.role
    var language by remember(slot, results) { mutableStateOf(studioDefaultLanguage(slot, results.images)) }
    var highRes by remember { mutableStateOf(false) }
    val unlabelled = ""
    val providers = remember(results) { listOf(null) + results.images.map { it.provider }.distinct() }
    val languages = remember(results) { buildList {
        add(null)
        val codes = results.images.mapNotNull { it.language?.takeIf(String::isNotBlank)?.let(::studioLanguageKey) }
        val default = studioDefaultLanguage(slot, results.images)
        if (default == unlabelled || results.images.any { it.language.isNullOrBlank() || it.textless }) add(unlabelled)
        addAll((codes + listOfNotNull(default?.takeIf(String::isNotBlank))).distinct().sortedBy(::studioLanguageName))
    } }
    val visible = remember(results, provider, language, highRes) {
        results.images.filter {
            (provider == null || it.provider == provider) && when (language) {
                null -> true
                unlabelled -> it.language.isNullOrBlank() || it.textless
                else -> it.language?.let(::studioLanguageKey) == language
            } &&
                (!highRes || (it.width ?: 0) >= if (role == StudioRole.Poster) 1000 else 1280)
        }.distinctBy { it.url }
    }
    ViewerDialog(onDismissRequest = close) {
        Surface(Modifier.widthIn(max = 1100.dp).fillMaxWidth(.94f).fillMaxHeight(.85f),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("صور المزوّدين · ${role.label}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    WorkIconButton("إغلاق صور المزوّدين", ViewerGlyph.Close, close, Modifier.size(44.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    ViewerChoice("المزوّد", provider, providers, { it ?: "كل المزوّدين" },
                        Modifier.width(145.dp)) { provider = it }
                    if (languages.size > 1) ViewerChoice("اللغة", language, languages,
                        { when (it) {
                            null -> "كل اللغات"
                            unlabelled -> "بلا لغة"
                            else -> studioLanguageName(it)
                        } }, Modifier.width(145.dp)) { language = it }
                    ViewerChoice("الدقّة", highRes, listOf(false, true),
                        { if (it) "دقّة عالية" else "كل الدقّات" }, Modifier.width(145.dp)) { highRes = it }
                }
                LazyVerticalGrid(GridCells.Adaptive(if (role == StudioRole.Poster) 140.dp else 184.dp),
                    Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    results.warnings.forEachIndexed { index, warning ->
                        fullWidth("warning:$index") { SourceNotice(warning) }
                    }
                    if (visible.isEmpty()) fullWidth("empty") { SourceNotice("لا توجد صور مطابقة.") }
                    items(visible, key = { it.url }) { candidate ->
                        val image = studioPreview(candidate, service, decode)
                        StudioTile(role, image, if (showMatch) candidate.match ?: candidate.provider else candidate.provider,
                            (if (showMatch) "${candidate.provider} · " else "") + candidate.dimensions +
                            (if (candidate.textless) " · بلا نص" else
                                candidate.language?.takeIf(String::isNotBlank)?.let { " · ${studioLanguageName(it)}" } ?: ""),
                            Modifier.fillMaxWidth(),
                            selected = candidate == choice, fit = true) { choice = candidate }
                    }
                }
                ViewerDivider()
                WorkButton("إضافة إلى المسودة", ViewerGlyph.Check,
                    { choice?.let { select(it); close() } }, enabled = choice != null, primary = true, neutralPrimary = true)
            }
        }
    }
}
