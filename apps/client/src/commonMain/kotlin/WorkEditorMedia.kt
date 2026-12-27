package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.ui.*
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal enum class WorkPlaybackPolicy(val wire: String, val label: String) {
    TorrentsAllowed("torrents-allowed", "ملفات الخادم والتورنت"),
    FilesOnly("files-only", "ملفات الخادم فقط"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkEditorMedia(
    doc: StudioSnapshot, detail: WorkDetail, slot: StudioSlot, model: ViewerViewModel,
    fields: Map<WorkField, JsonElement>, busy: Boolean, operationError: String?, change: (WorkField, JsonElement) -> Unit,
    task: (suspend () -> Unit) -> Unit, startImport: Boolean, notify: (String) -> Unit,
) {
    val api = model.settingsAdminApi() ?: return
    val policyField = WorkField("playbackPolicy")
    val value = (fields[policyField] ?: policyField.value(doc)) as? JsonPrimitive
    val policy = WorkPlaybackPolicy.entries.firstOrNull { it.wire == value?.contentOrNull }
    val part = detail.installments.firstOrNull { it.id == slot.part }
    val episode = part?.episodes?.firstOrNull { it.id == slot.episode }
    val fileDetails = detail.installments.flatMap { release -> release.mediaFiles + release.episodes.flatMap { it.mediaFiles } }
        .associateBy { it.id }
    var page by remember(detail.id, slot.part, slot.episode) { mutableIntStateOf(1) }
    var reload by remember { mutableIntStateOf(0) }
    val queued = remember(detail.id) { mutableStateMapOf<String, String>() }
    var inventory by remember(page, detail.id, slot.part, slot.episode, reload) { mutableStateOf<ServerFileInventoryPage?>(null) }
    var error by remember(page, detail.id, slot.part, slot.episode, reload) { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(startImport) }
    var replacing by remember { mutableStateOf<ServerFileRegistration?>(null) }
    var moving by remember(detail.id, slot.part, slot.episode) { mutableStateOf<ServerFileRegistration?>(null) }
    val pageSize = 10

    LaunchedEffect(api, detail.id, slot.part, slot.episode, page, reload) {
        runStudio({ error = it }) {
            val result = api.serverMediaInventory(page, pageSize, detail.id, slot.part, slot.episode)
            if (page > 1 && result.items.isEmpty()) page--
            else {
                inventory = result
                if (queued.isNotEmpty()) {
                    val finished = api.serverMediaJobs(pageSize = 100)
                        .filter { it.status.value !in setOf("queued", "running") }.map { it.id }.toSet()
                    queued.entries.removeAll { it.value in finished }
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (policy != null) ViewerPagePanel(Modifier.fillMaxWidth()) {
            ViewerLabeledChoice("مصادر تشغيل العمل", policy, WorkPlaybackPolicy.entries, WorkPlaybackPolicy::label,
                Modifier.widthIn(max = 280.dp).fillMaxWidth(), enabled = !busy) {
                change(policyField, JsonPrimitive(it.wire))
            }
            Text(if (policy == WorkPlaybackPolicy.FilesOnly)
                "تحتاج كل حلقة أو فيلم إلى ملف متاح على الخادم." else
                "يمكن استخدام التورنت إذا كان مفعّلًا على الخادم.",
                color = Design.current.colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        ViewerPagePanel(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("ملفات الفيديو", style = MaterialTheme.typography.titleMedium)
                    Text(episode?.displayTitle() ?: part?.title ?: "العمل كاملًا",
                        color = Design.current.colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                WorkButton("أضف فيديو", ViewerGlyph.Plus, { importing = true }, enabled = !busy, primary = true, compact = true)
                WorkIconButton("تحديث قائمة الملفات", ViewerGlyph.Reset, { reload++ }, enabled = !busy)
            }
            val files = inventory
            when {
                error != null -> SourceNotice(error.orEmpty(), error = true)
                files == null -> SourceNotice("جارٍ تحميل ملفات الفيديو…", busy = true)
                files.items.isEmpty() -> SourceNotice("لا توجد ملفات مسجّلة لهذا النطاق.")
                else -> {
                    files.items.forEach { file ->
                        ViewerDivider()
                        val pending = file.id in queued
                        val canMove = !file.isTrashed && !file.revision.isNullOrBlank() &&
                            detail.installments.any { release ->
                                if (release.kind.value == "season") release.episodes.any { it.id != file.episodeId }
                                else release.id != file.installmentId || file.episodeId != null
                            }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(file.relativePath?.substringAfterLast('/') ?: "فيديو مسجّل",
                                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            val owner = listOfNotNull(file.installmentTitle,
                                file.episodeTitle?.takeIf(String::isNotBlank) ?: file.episodeNumber?.let(::episodeLabel))
                            val size = file.byteSize?.let { bytes -> if (bytes >= 1048576) "⁦${bytes / 1048576} MiB⁩" else "⁦$bytes B⁩" }
                            Text((owner + listOfNotNull(fileStatus(file), size)).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = Design.current.colors.muted)
                            val tracks = fileDetails[file.id]?.tracks.orEmpty()
                            listOf("audio" to "الصوت", "subtitle" to "الترجمة").forEach { (kind, label) ->
                                val values = tracks.filter { it.kind.value == kind }.mapNotNull { track ->
                                    track.language?.takeIf(String::isNotBlank)?.let(::workLanguage) ?: track.codec
                                }.distinct()
                                if (values.isNotEmpty()) ViewerFieldLabel("$label: ${values.joinToString("، ")}")
                            }
                            file.lastVerifiedAt?.take(10)?.let { ViewerFieldLabel("آخر تحقّق: ⁦$it⁩") }
                            if (pending) ViewerFieldLabel("أُرسل إلى التنزيلات")
                            else if (!file.isTrashed) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (file.permits(ServerFileAction.Verify)) WorkButton("تحقّق", ViewerGlyph.Search, {
                                        task {
                                            queued[file.id] = api.queueServerFileAction(file, ServerFileAction.Verify)
                                            notify(ServerFileAction.Verify.queuedMessage)
                                        }
                                    }, enabled = !busy, filled = true)
                                    if (canMove) WorkButton("غيّر الربط", ViewerGlyph.Link, { moving = file }, enabled = !busy, filled = true)
                                    if (!file.revision.isNullOrBlank() && files.items.any { it.canReplace(file) }) {
                                        WorkButton("استبدل", ViewerGlyph.Reset, { replacing = file }, enabled = !busy, filled = true)
                                    }
                                }
                            }
                        }
                    }
                    if (page > 1 || page.toLong() * pageSize < files.total) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            WorkIconButton("الصفحة السابقة", ViewerGlyph.Back, { page-- }, enabled = !busy && page > 1)
                            Text("⁦$page⁩", style = MaterialTheme.typography.labelLarge)
                            WorkIconButton("الصفحة التالية", ViewerGlyph.Forward, { page++ },
                                enabled = !busy && page.toLong() * pageSize < files.total)
                        }
                    }
                }
            }
        }
    }
    if (importing) WorkVideoImport(api, detail, slot, { importing = false }) {
        importing = false
        notify("أُضيف الفيديو إلى قائمة الاستيراد في التنزيلات.")
    }
    replacing?.let { file ->
        val alternatives = inventory?.items.orEmpty().filter { it.canReplace(file) }
        var chosen by remember(file.id) { mutableStateOf<ServerFileRegistration?>(null) }
        ViewerPanelDialog({ if (!busy) replacing = null }, Modifier.widthIn(max = 510.dp).fillMaxWidth(.94f)) {
            Text("استبدال نسخة الفيديو", style = MaterialTheme.typography.titleLarge)
            Text("⁨${file.relativePath?.substringAfterLast('/').orEmpty()}⁩")
            operationError?.let { SourceNotice(it, error = true) }
            ViewerLabeledChoice("النسخة البديلة المتاحة", chosen, alternatives,
                { it?.relativePath?.substringAfterLast('/') ?: "اختر نسخة" }, Modifier.fillMaxWidth(), enabled = !busy) { chosen = it }
            Text("بعد التحقّق من البديل، ينقل الخادم النسخة القديمة إلى المهملات دون حذفها نهائيًا.")
            WorkButton("أرسل طلب الاستبدال", ViewerGlyph.Check, {
                val replacement = chosen ?: return@WorkButton
                task {
                    queued[file.id] = api.replaceServerFile(file, replacement)
                    replacing = null
                    notify("أُضيف طلب الاستبدال إلى التنزيلات.")
                }
            }, enabled = chosen != null && !busy, primary = true, compact = true)
        }
    }
    moving?.let { file ->
        WorkFileTargetDialog(detail, file, busy, operationError, { moving = null }) { installmentId, episodeId ->
            task {
                queued[file.id] = api.reassignServerFile(file, installmentId, episodeId)
                moving = null
                notify("أُضيف طلب تغيير الربط إلى التنزيلات.")
            }
        }
    }
}

private fun ServerFileRegistration.canReplace(old: ServerFileRegistration): Boolean =
    id != old.id && workId == old.workId && installmentId == old.installmentId && episodeId == old.episodeId &&
        availability == "present" && !isTrashed && !relativePath.isNullOrBlank()

private fun fileStatus(file: ServerFileRegistration): String = when {
    file.isTrashed -> "في المهملات"
    file.availability == "present" -> "متاح"
    file.availability == "missing" -> "مفقود"
    file.availability == "unreadable" -> "غير قابل للقراءة"
    else -> "غير مفحوص"
}

@Composable
private fun WorkFileTargetDialog(
    detail: WorkDetail, file: ServerFileRegistration, busy: Boolean, operationError: String?, close: () -> Unit, submit: (String, String?) -> Unit,
) {
    val parts = detail.installments.filter { it.kind.value != "season" || it.episodes.isNotEmpty() }
    var part by remember(file.id) { mutableStateOf(parts.firstOrNull { it.id == file.installmentId } ?: parts.firstOrNull()) }
    var episode by remember(file.id) { mutableStateOf(part?.episodes?.firstOrNull { it.id == file.episodeId }) }
    val selected = part ?: return
    val isSeason = selected.kind.value == "season"
    val canSubmit = (!isSeason || episode != null) && (selected.id != file.installmentId || episode?.id != file.episodeId)
    ViewerPanelDialog({ if (!busy) close() }, Modifier.widthIn(max = 480.dp).fillMaxWidth(.94f)) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("تغيير ربط الملف", style = MaterialTheme.typography.titleLarge)
            operationError?.let { SourceNotice(it, error = true) }
            file.relativePath?.substringAfterLast('/')?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            val previous = listOfNotNull(file.installmentTitle,
                file.episodeTitle?.takeIf(String::isNotBlank) ?: file.episodeNumber?.let(::episodeLabel)).joinToString(" · ")
            Text("الربط الحالي: $previous", color = Design.current.colors.muted, style = MaterialTheme.typography.bodySmall)
            ViewerLabeledChoice("الإصدار الجديد", selected, parts, { it.title }, enabled = !busy) {
                part = it
                episode = null
            }
            if (isSeason) {
                ViewerLabeledChoice("الحلقة الجديدة", episode, selected.episodes,
                    { it?.displayTitle() ?: "اختر حلقة" }, enabled = !busy) { episode = it }
            }
            Text("يتغيّر ربط الفيديو داخل الفهرس ويبقى الملف في مكانه.",
                style = MaterialTheme.typography.bodySmall, color = Design.current.colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WorkButton("إلغاء", ViewerGlyph.Close, close, enabled = !busy, filled = true)
                WorkButton("أرسل طلب الربط", ViewerGlyph.Check,
                    { submit(selected.id, episode?.id) },
                    primary = true, compact = true, enabled = canSubmit && !busy)
            }
        }
    }
}
