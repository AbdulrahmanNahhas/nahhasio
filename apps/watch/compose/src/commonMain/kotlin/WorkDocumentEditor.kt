package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

internal enum class WorkDocumentMode { Full, Release, Episodes }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkDocumentEditor(
    snapshot: StudioSnapshot, service: ArtworkStudioService, mode: WorkDocumentMode, partId: String?,
    close: () -> Unit, saved: suspend () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pretty = remember { Json { prettyPrint = true } }
    val original = remember(snapshot.revision) { pretty.encodeToString(JsonObject.serializer(), snapshot.document) }
    var raw by remember(snapshot.revision) { mutableStateOf(original) }
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("season") }
    var count by remember { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var reviewed by remember { mutableStateOf<JsonObject?>(null) }
    var applied by remember { mutableStateOf(false) }
    val heading = when (mode) {
        WorkDocumentMode.Full -> "وثيقة العمل المتقدمة"
        WorkDocumentMode.Release -> "أضف إصدارًا"
        WorkDocumentMode.Episodes -> "أضف حلقات"
    }

    fun leave() {
        if (busy) return
        if (!applied && (raw != original || title.isNotBlank() || count != "1" || reviewed != null)) confirm = true else close()
    }
    fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch { try { runStudio({ error = it }, block) } finally { busy = false } }
    }

    fun projection(): JsonObject {
        if (mode == WorkDocumentMode.Full) {
            val parsed = try { Json.parseToJsonElement(raw) as? JsonObject }
            catch (_: SerializationException) { null } ?: error("أدخل وثيقة JSON صالحة.")
            if (parsed.string("id") != snapshot.id) error("لا يمكن تغيير معرّف العمل.")
            val edits = JsonObject(parsed.filter { (key, value) -> key != "id" && snapshot.document[key] != value })
            if (edits.isEmpty()) error("لم تتغيّر الوثيقة.")
            return edits
        }
        val added = count.toIntOrNull()?.takeIf { it in 1..500 }
        val oldPart = snapshot.part(partId)
        if (mode == WorkDocumentMode.Episodes && (oldPart?.string("kind") != "season" || added == null)) error("اختر موسمًا وعددًا صالحًا.")
        val existing = oldPart?.children("episodes").orEmpty()
        val maximum = existing.mapNotNull { it.string("number")?.toDoubleOrNull() }.maxOrNull() ?: 0.0
        val first = maximum.toLong() + 1
        val installments = snapshot.parts.map { part -> buildJsonObject {
            put("id", part.string("id"))
            if (mode == WorkDocumentMode.Episodes && part.string("id") == partId && added != null) putJsonArray("episodes") {
                existing.forEach { addJsonObject { put("id", it.string("id")) } }
                repeat(added) { index -> addJsonObject { put("number", first + index) } }
            }
        } }.toMutableList()
        if (mode == WorkDocumentMode.Release) installments += buildJsonObject {
            put("title", title.trim())
            put("kind", kind)
        }
        return buildJsonObject { put("installments", JsonArray(installments)) }
    }

    ViewerPanelDialog(::leave, Modifier.widthIn(max = 950.dp).fillMaxWidth(.96f).fillMaxHeight(.9f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            WorkIconButton("إغلاق", ViewerGlyph.Close, ::leave, enabled = !busy)
        }
        if (busy) SourceNotice("جارٍ معالجة الطلب…", busy = true)
        error?.let { SourceNotice(it, error = true) }
        val result = reviewed
        if (result == null) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (mode) {
                    WorkDocumentMode.Full -> {
                        Text("تحرير حقول الوثيقة المتاحة في الخادم، بما فيها الجوائز والمعرّفات وبنية الإصدارات. راجع كل تغيير قبل الحفظ.")
                        ViewerField(raw, { raw = it }, Modifier.fillMaxWidth(), label = "وثيقة JSON",
                            style = ViewerFieldStyle.Editor, direction = TextDirection.Ltr,
                            enabled = !busy, singleLine = false, minLines = 4, maxLines = 21)
                    }
                    WorkDocumentMode.Release -> {
                        val options = mapOf("season" to "موسم", "movie" to "فيلم", "special" to "حلقة خاصة")
                        ViewerLabeledChoice("نوع الإصدار", kind, options.keys.toList(), { options[it].orEmpty() }, enabled = !busy) { kind = it }
                        ViewerField(title, { title = it.take(300) }, Modifier.fillMaxWidth(), label = "عنوان الإصدار",
                            style = ViewerFieldStyle.Editor, enabled = !busy)
                    }
                    WorkDocumentMode.Episodes -> {
                        Text(snapshot.part(partId)?.string("title").orEmpty())
                        Text("تُلحق الحلقات الجديدة في نهاية الإصدار وتبقى معرفات الحلقات الموجودة.")
                        ViewerField(count, { count = it.take(3) }, Modifier.width(160.dp), label = "عدد الحلقات",
                            style = ViewerFieldStyle.Editor, enabled = !busy)
                    }
                }
            }
            val valid = when (mode) {
                WorkDocumentMode.Full -> raw != original && raw.length <= 4_000_000
                WorkDocumentMode.Release -> title.isNotBlank()
                WorkDocumentMode.Episodes -> count.toIntOrNull() in 1..500
            }
            WorkButton("راجع التغييرات", ViewerGlyph.Check, { task { reviewed = service.reviewWork(snapshot, projection()) } },
                primary = true, compact = true, enabled = !busy && valid)
        } else {
            val changes = result.children("records").singleOrNull()?.children("changes").orEmpty()
            Text("التغييرات التي حسبها الخادم · ${changes.size}", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(changes, key = { it.string("path").orEmpty() }) { change ->
                    val path = change.string("path").orEmpty()
                    var expanded by remember(path) { mutableStateOf(false) }
                    WorkSectionLink(workFieldLabels[path] ?: path, ViewerGlyph.Info) { expanded = !expanded }
                    if (expanded) ViewerPagePanel(Modifier.fillMaxWidth()) {
                        Text("قبل: ${change["before"]}", style = MaterialTheme.typography.bodySmall)
                        Text("بعد: ${change["after"]}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkButton("العودة للتحرير", ViewerGlyph.Back, { reviewed = null }, enabled = !busy && !applied, filled = true)
                WorkButton(if (applied) "حدّث المحرّر" else "احفظ التغييرات", ViewerGlyph.Check, {
                    task {
                        if (!applied) {
                            service.saveReviewedWork(result.string("ticket") ?: throw ViewerException(ViewerError.InvalidResponse))
                            applied = true
                        }
                        saved()
                    }
                }, primary = true, compact = true, enabled = !busy && changes.isNotEmpty())
            }
        }
    }
    if (confirm) ViewerConfirmation("تجاهل التغييرات؟", "تجاهل", ViewerGlyph.Close, false, { confirm = false }, close) {
        Text("لم تُطبَّق التغييرات على الفهرس.")
    }
}
