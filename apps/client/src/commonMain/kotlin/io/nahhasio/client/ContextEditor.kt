package io.nahhasio.client

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal val LocalContextEditor = compositionLocalOf<((ContextTarget) -> Unit)?> { null }

@Composable
internal fun contextEditAction(kind: ContextKind, id: String?): CardLiftAction? {
    val open = LocalContextEditor.current ?: return null
    if (id == null || !isServerId(id)) return null
    return CardLiftAction(kind.label, ViewerGlyph.Artwork) { open(ContextTarget(kind, id)) }
}

@Composable
internal fun ContextEditor(
    target: ContextTarget, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    pick: StudioFilePicker?, close: () -> Unit,
) {
    val service = remember(model, target) { model.artworkStudio()?.let { ContextEditorService(it, target) } } ?: return
    var record by remember { mutableStateOf<ContextRecord?>(null) }
    var draft by remember { mutableStateOf(JsonObject(emptyMap())) }
    val images = remember { mutableStateMapOf<ContextImage, StudioDraft>() }
    val membership = remember { mutableStateMapOf<String, MembershipEdit>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var review by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf<ContextImage?>(null) }
    var suggestions by remember { mutableStateOf<Pair<ContextImage, StudioCandidates>?>(null) }
    val scope = rememberCoroutineScope()
    val before = record
    val dirty = before != null && (before.draft != draft || images.isNotEmpty() || membership.isNotEmpty())
    fun leave() { if (!busy) { if (dirty) discard = true else close() } }
    fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        message = null
        scope.launch { try { runStudio({ error = it }, block) } finally { busy = false } }
    }
    LaunchedEffect(retry) {
        error = null
        runStudio({ error = it }) {
            service.read().let { record = it; draft = it.draft }
        }
    }

    Dialog(onDismissRequest = ::leave, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "Context editor entrance")
        Surface(Modifier.fillMaxSize().graphicsLayer { alpha = progress; translationY = (1f - progress) * 18.dp.toPx() },
            color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val title = draft.string("name").orEmpty()
                Row(Modifier.widthIn(max = 1100.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(target.kind.label, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge)
                        if (title.isNotBlank()) Text("⁨$title⁩", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall)
                    }
                    WorkIconButton("إغلاق المحرّر", ViewerGlyph.Close, ::leave, Modifier.size(44.dp), enabled = !busy)
                }
                if (before == null) {
                    SourceNotice(error ?: "جارٍ تحميل السجل…", busy = error == null, error = error != null)
                    if (error != null) WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { retry++ })
                } else {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { SourceNotice(it, error = true) }
                    message?.let { SourceNotice(it) }
                    LazyColumn(Modifier.weight(1f).widthIn(max = 1100.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 14.dp)) {
                        if (review) {
                            item { Text("راجع التغييرات", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
                            items(images.entries.toList(), key = { "art:" + it.key.key }) { (slot, staged) ->
                                ContextImageComparison(slot, before, staged, service.images, model, decode)
                            }
                            item { ContextReview(target.kind, before.draft, draft, membership.values.toList(), service, model, decode) }
                        } else {
                            item {
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val wide = maxWidth >= 760.dp
                                    val card: @Composable (ContextImage, Modifier) -> Unit = { slot, modifier ->
                                        ContextPanel(slot.role.label, modifier) {
                                            val picked = images[slot]
                                            ContextImageComparison(slot, before, picked, service.images, model, decode,
                                                cardName = title, cardKind = target.kind)
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                WorkButton("مكتبة الصور", ViewerGlyph.Artwork, { library = slot },
                                                    Modifier.fillMaxWidth(), enabled = !busy)
                                                WorkButton("المزوّدون", ViewerGlyph.Search, {
                                                    task { suggestions = slot to service.suggestions(slot, title) }
                                                }, Modifier.fillMaxWidth(), enabled = !busy && title.isNotBlank())
                                                WorkButton("رفع صورة", ViewerGlyph.Upload, {
                                                    busy = true
                                                    error = null
                                                    pick?.invoke { result ->
                                                        busy = false
                                                        result.fold({ if (it != null) images[slot] = it },
                                                            { error = it.message ?: "تعذّر فتح الصورة." })
                                                    }
                                                }, Modifier.fillMaxWidth(), enabled = !busy && pick != null)
                                                WorkButton(if (picked != null) "إزالة من المسودة" else "إلغاء تعيين الصورة",
                                                    ViewerGlyph.Close, {
                                                        if (picked != null) images.remove(slot) else images[slot] = StudioDraft.Inherit
                                                    }, Modifier.fillMaxWidth(),
                                                    enabled = !busy && (picked != null || before.draft.string(slot.key) != null))
                                            }
                                        }
                                    }
                                    val preview: @Composable (Modifier) -> Unit = { modifier ->
                                        if (target.kind.isPlanet) ContextPanel("معاينة بطاقة الكوكب", modifier) {
                                            val fallback by rememberCatalogBitmapId(before.fallbackImage, 640, model, decode)
                                            PlanetCardPreview(title, draft.string("icon").orEmpty(), draft.string("primaryColor").orEmpty(),
                                                draft.string("secondaryColor").orEmpty(), fallback, Modifier.fillMaxWidth())
                                            Text("تُعرض لافتة أحدث إصدار أو عمل يملك لافتة تلقائيًا.",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else target.kind.artwork.singleOrNull()?.let { card(it, modifier) }
                                    }
                                    val form: @Composable (Modifier) -> Unit = { modifier ->
                                        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            ContextFields(target.kind, draft, !busy) { key, value ->
                                                val fields = draft + (key to value)
                                                draft = JsonObject(if (key == "name" && !target.kind.isPlanet &&
                                                    draft["sortName"] == draft["name"]) fields + ("sortName" to value) else fields)
                                            }
                                        }
                                    }
                                    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        preview(Modifier.width(310.dp))
                                        form(Modifier.weight(1f))
                                    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        preview(Modifier.fillMaxWidth())
                                        form(Modifier.fillMaxWidth())
                                    }
                                }
                            }
                            item {
                                ContextWorks(service, target, before.revision, draft, membership, model, decode, !busy) { credits ->
                                    draft = JsonObject(draft + ("credits" to credits))
                                }
                            }
                        }
                    }
                    Box(Modifier.widthIn(max = 1100.dp).fillMaxWidth().align(Alignment.CenterHorizontally)) {
                    ContextActions(centered = review) {
                            if (review) {
                                WorkButton("العودة للتحرير", ViewerGlyph.Back, { review = false }, enabled = !busy)
                                WorkButton("حفظ التغييرات", ViewerGlyph.Check, {
                                    task {
                                        val saved = service.save(before, draft, images.toMap(), membership.values.toList())
                                        record = saved
                                        draft = saved.draft
                                        images.clear()
                                        membership.clear()
                                        review = false
                                        message = "حُفظت التغييرات."
                                        model.refreshContext(target)
                                    }
                                }, enabled = !busy && dirty, primary = true, neutralPrimary = true, compact = true)
                            } else if (dirty) WorkButton("راجع التغييرات", ViewerGlyph.Check, {
                                error = checkContextDraft(target.kind, draft)
                                review = error == null
                            }, enabled = !busy, primary = true, neutralPrimary = true, compact = true)
                    }
                    }
                }
            }
        }
        library?.let { slot ->
            StudioLibraryPicker(StudioSlot(slot.role), null, images[slot], service.images, model, decode,
                close = { library = null }, select = { images[slot] = StudioDraft.Existing(it) }, exactRole = false)
        }
        suggestions?.let { (slot, result) ->
            StudioProviderPicker(StudioSlot(slot.role), result, (images[slot] as? StudioDraft.Pick)?.candidate, service.images,
                decode, close = { suggestions = null }, select = { images[slot] = StudioDraft.Pick(it) }, showMatch = true)
        }
        if (discard) ViewerConfirmation("تجاهل المسودة؟", "تجاهل", ViewerGlyph.Close, busy,
            dismiss = { discard = false }, confirm = { discard = false; close() }) { Text("لم تُحفظ التغييرات.") }
    }
}

@Composable
internal fun ContextPanel(title: String, modifier: Modifier = Modifier.fillMaxWidth(), content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, viewerLine)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ContextImageComparison(
    slot: ContextImage, record: ContextRecord, staged: StudioDraft?, service: ArtworkStudioService,
    model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
    cardName: String? = null, cardKind: ContextKind? = null,
) {
    val assigned = record.draft.string(slot.key)
    val fallback = record.fallbackImage.takeIf { slot.key == "artworkAssetId" }
    val current by rememberCatalogBitmapId(assigned ?: fallback, 640, model, decode)
    val proposed = studioDraftPreview(staged, null, service, model, decode, comparison = true)
    val fallbackBitmap by rememberCatalogBitmapId(fallback.takeIf { staged == StudioDraft.Inherit }, 640, model, decode)
    if (staged == null) {
        if (cardName != null && cardKind != null) {
            EntityPortrait(cardName, if (cardKind == ContextKind.Studio) EntityCardKind.Studio else EntityCardKind.Person,
                current, Modifier.fillMaxWidth().height(170.dp))
            Text(cardName, style = MaterialTheme.typography.titleSmall)
        } else StudioImage(slot.role, current, Modifier.fillMaxWidth(), fit = true, previewHeight = 170.dp)
    } else Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioTile(slot.role, current, "الحالية", "", Modifier.weight(1f), fit = true)
        StudioTile(slot.role, if (staged == StudioDraft.Inherit) fallbackBitmap else proposed, "المقترحة",
            if (staged == StudioDraft.Inherit) "إلغاء التعيين" else "في المسودة", Modifier.weight(1f), fit = true)
    }
}
