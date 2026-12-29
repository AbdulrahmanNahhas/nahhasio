package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

@Serializable
internal data class TorrentAddonDraft(
    val name: String = "",
    val url: String? = null,
    val config: String? = null,
    val keep: Int? = null,
)

private val addonJson = Json { prettyPrint = true }

internal fun parseAddonDraft(raw: String): List<TorrentAddonDraft> {
    val rows = addonJson.parseToJsonElement(raw) as? JsonArray
        ?: throw IllegalArgumentException("استخدم مصفوفة JSON تبدأ بـ [ وتنتهي بـ ].")
    require(rows.size <= 2) { "يُسمح بإضافتين على الأكثر." }
    return rows.mapIndexed { index, row ->
        val entry = row as? JsonObject ?: throw IllegalArgumentException("الإضافة ${index + 1}: يجب أن تكون كائنًا.")
        require(entry.keys.all { it in setOf("name", "url", "config", "keep") }) {
            "الإضافة ${index + 1}: الحقول المتاحة هي name وurl وconfig وkeep."
        }
        fun string(field: String): String? {
            val value = entry[field]
            if (value == null || value == JsonNull) return null
            return (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw IllegalArgumentException("الإضافة ${index + 1} · $field: أدخل نصًا بين علامتَي اقتباس.")
        }
        val keep = entry["keep"]?.takeUnless { it == JsonNull }?.let {
            (it as? JsonPrimitive)?.takeUnless { value -> value.isString }?.intOrNull?.takeIf { value -> value >= 0 }
                ?: throw IllegalArgumentException("الإضافة ${index + 1} · keep: استخدم رقمًا صحيحًا غير سالب.")
        }
        TorrentAddonDraft(string("name").orEmpty(), string("url"), string("config"), keep)
    }
}

@Composable
internal fun TorrentAddonSettings(api: ViewerApi, onDirty: (Boolean) -> Unit) {
    var dirty by remember { mutableStateOf(false) }
    val updateDirty: (Boolean) -> Unit = {
        dirty = it
        onDirty(it)
    }
    SettingsResource(load = {
        updateDirty(false)
        api.settingsTorrentAddons()
    }, confirmRefresh = dirty) { loaded ->
        var settings by remember(loaded) { mutableStateOf(loaded) }
        var notice by remember(loaded) { mutableStateOf<String?>(null) }
        val source = when (settings.text("source")) {
            "server" -> "يديره التطبيق"
            "environment" -> "إعدادات بيئة الخادم"
            else -> "غير مُهيّأ"
        }
        val revision = settings.number("revision")
        SettingsColumns(
            main = {
                notice?.let { Status(it) }
                if (settings.flag("editable") && revision != null) {
                    key(revision) {
                        TorrentAddonEditor(settings, revision, api, onSave = {
                            updateDirty(false)
                            settings = it
                            notice = "حُفظت قائمة الإضافات على الخادم."
                        }, onEdit = { notice = null }, onDirty = updateDirty)
                    }
                } else SettingsRecord("محرّر الإضافات", "للقراءة فقط") {
                    SettingsHint("تحرير الإضافات من التطبيق غير متاح على هذا الخادم.")
                }
            },
            side = {
                SettingsRecord("القائمة المنشورة", source) {
                    val saved = settings.records("addons")
                    if (saved.isEmpty()) SettingsHint("لا توجد إضافات محفوظة.")
                    saved.forEachIndexed { index, row ->
                        if (index > 0) ViewerDivider(color = Design.current.colors.line)
                        SettingsValue("المصدر ⁦${index + 1}⁩", "⁨${row.text("name").orEmpty()}⁩")
                    }
                    if (settings.flag("invalid")) Status("تحتاج إعدادات الإضافات الحالية إلى مراجعة.", error = true)
                    if (settings.text("source") == "environment" && settings.flag("editable")) {
                        SettingsHint("ستحلّ القائمة المحفوظة من التطبيق محلّ قائمة بيئة الخادم.")
                    }
                }
            },
        )
    }
}

@Composable
private fun TorrentAddonEditor(
    settings: JsonObject, revision: Long, api: ViewerApi, onSave: (JsonObject) -> Unit, onEdit: () -> Unit,
    onDirty: (Boolean) -> Unit,
) {
    val saved = settings.records("addons")
    val initial = remember { saved.mapIndexed { index, item -> TorrentAddonDraft(item.text("name").orEmpty(), keep = index) } }
    var rows by remember { mutableStateOf(initial) }
    var undoRows by remember { mutableStateOf<List<TorrentAddonDraft>?>(null) }
    var advanced by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf("") }
    var fieldErrors by remember { mutableStateOf(JsonObject(emptyMap())) }
    var syntaxError by remember { mutableStateOf<String?>(null) }
    var requestError by remember { mutableStateOf<ViewerError?>(null) }
    var review by remember { mutableStateOf<AddonReview?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hosts = (settings["approvedHosts"] as? JsonArray).orEmpty().filterIsInstance<JsonPrimitive>().map { it.content }
    fun clearErrors() {
        fieldErrors = JsonObject(emptyMap())
        syntaxError = null
        requestError = null
    }
    fun change(next: List<TorrentAddonDraft>, reversible: Boolean = false) {
        undoRows = rows.takeIf { reversible }
        rows = next
        review = null
        clearErrors()
        onEdit()
    }
    fun parsed(): List<TorrentAddonDraft>? = try {
        parseAddonDraft(raw)
    } catch (_: SerializationException) {
        syntaxError = "صيغة JSON غير صالحة. تحقّق من الأقواس والفواصل وعلامات الاقتباس."
        null
    } catch (failure: IllegalArgumentException) {
        syntaxError = failure.message
        null
    }
    fun invoke(draft: List<TorrentAddonDraft>, save: Boolean) {
        busy = true
        requestError = null
        scope.launch {
            try {
                val input = buildJsonObject {
                    put("expectedRevision", revision)
                    put("addons", addonJson.encodeToJsonElement(draft))
                }
                val result = if (save) api.saveTorrentAddons(input) else api.previewTorrentAddons(input)
                fieldErrors = result.record("errors")
                if (fieldErrors.isNotEmpty()) review = null
                else if (save) onSave(result)
                else review = AddonReview(draft, result.records("addons"))
            } catch (failure: ViewerException) {
                requestError = failure.reason
            } finally {
                busy = false
            }
        }
    }

    val dirty = if (advanced) raw != addonJson.encodeToString(initial) else rows != initial
    LaunchedEffect(dirty) { onDirty(dirty) }
    SettingsActions {
        DesignAction("محرّر الإضافات", {
            if (advanced) parsed()?.let {
                change(it)
                advanced = false
            }
        }, tone = ActionTone.Outline, size = ActionSize.Small, selected = !advanced, enabled = !busy)
        DesignAction("JSON متقدّم", {
            if (!advanced) {
                raw = addonJson.encodeToString(rows)
                advanced = true
                clearErrors()
            }
        }, tone = ActionTone.Outline, size = ActionSize.Small, selected = advanced, enabled = !busy)
    }
    if (hosts.isEmpty()) SettingsHint("لا توجد مضيفات HTTPS إضافية معتمدة. يحددها مشغّل الخادم.")
    else SettingsHint("المضيفات المعتمدة: ⁦${hosts.joinToString(", ")}⁩")
    if (advanced) {
        SettingsHint("يُبقي keep الرابط والإعداد المحفوظَين إذا لم تستبدلهما. استخدم config فارغًا للمسح. تظهر هنا القيم الجديدة التي تكتبها.")
        ViewerField(raw, {
            raw = it
            review = null
            clearErrors()
            onEdit()
        }, Modifier.fillMaxWidth(), label = "قائمة الإضافات · JSON", enabled = !busy, singleLine = false,
            minLines = 6, maxLines = 14, direction = TextDirection.Ltr, error = syntaxError)
        fieldErrors.forEach { (field, error) -> Status("⁦$field⁩ · ${(error as? JsonPrimitive)?.content.orEmpty()}", error = true) }
    } else {
        for ((index, row) in rows.withIndex()) {
            val original = row.keep?.let(saved::getOrNull)
            fun replace(value: TorrentAddonDraft) {
                change(rows.mapIndexed { position, item -> if (position == index) value else item })
            }
            fun move(offset: Int) {
                val next = rows.toMutableList()
                next.add(index + offset, next.removeAt(index))
                change(next, reversible = true)
            }
            ViewerPagePanel(Modifier.fillMaxWidth()) {
                Text("الإضافة ⁦${index + 1}⁩", style = MaterialTheme.typography.titleMedium)
                ViewerField(row.name, { replace(row.copy(name = it)) }, Modifier.fillMaxWidth(),
                    label = "الاسم", enabled = !busy, error = fieldErrors.text("$index.name"))
                ViewerField(row.url.orEmpty(), { replace(row.copy(url = it.ifEmpty { null })) }, Modifier.fillMaxWidth(),
                    label = "رابط الإضافة", placeholder = if (original != null) "الإبقاء على الرابط المحفوظ" else "https://…",
                    enabled = !busy, direction = TextDirection.Ltr, error = fieldErrors.text("$index.url"),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                ViewerField(row.config.orEmpty(), { replace(row.copy(config = it.ifEmpty { null })) }, Modifier.fillMaxWidth(),
                    label = "مقطع الإعداد الخاص · اختياري", enabled = !busy, direction = TextDirection.Ltr,
                    error = fieldErrors.text("$index.config"), visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (original?.flag("hasConfig") == true) {
                    if (row.config == "") {
                        SettingsHint("سيُمسح مقطع الإعداد عند الحفظ.")
                        WorkButton("الإبقاء على المقطع المحفوظ", ViewerGlyph.Reset, { replace(row.copy(config = null)) }, enabled = !busy)
                    } else if (row.config == null) {
                        WorkButton("مسح مقطع الإعداد المحفوظ", ViewerGlyph.Close, { replace(row.copy(config = "")) }, enabled = !busy)
                    }
                }
                fieldErrors.text("$index.keep")?.let { Status(it, error = true) }
                SettingsActions {
                    WorkButton("نقل لأعلى", ViewerGlyph.Chevron, { move(-1) }, enabled = !busy && index > 0, compact = true)
                    WorkButton("نقل لأسفل", ViewerGlyph.Chevron, { move(1) }, enabled = !busy && index < rows.lastIndex, compact = true)
                    WorkButton("إزالة", ViewerGlyph.Close, { change(rows.filterIndexed { position, _ -> position != index }, reversible = true) },
                        enabled = !busy, compact = true)
                }
            }
        }
        fieldErrors.text("addons")?.let { Status(it, error = true) }
        if (rows.isEmpty()) SettingsHint("القائمة فارغة. أضف مصدرًا أو احفظ القائمة الفارغة لتعطيل المصادر الحالية.")
        WorkButton("إضافة مصدر", ViewerGlyph.Plus, { change(rows + TorrentAddonDraft(), reversible = true) }, enabled = !busy && rows.size < 2)
    }
    SettingsActions {
        WorkButton("معاينة قبل الحفظ", ViewerGlyph.Check, {
            (if (advanced) parsed() else rows)?.let { invoke(it, save = false) }
        }, enabled = !busy && dirty, primary = true)
        if (!advanced) undoRows?.let { previous ->
            WorkButton("تراجع", ViewerGlyph.Reset, { change(previous) }, enabled = !busy, compact = true)
        }
        WorkButton("تجاهل المسوّدة", ViewerGlyph.Reset, {
            change(initial)
            raw = addonJson.encodeToString(initial)
        }, enabled = !busy && dirty)
    }
    if (busy) SettingsLoading()
    if (review == null) requestError?.let { Status(it.message, error = true) }
    review?.let { preview ->
        ViewerPanelDialog({ if (!busy) review = null }, Modifier.widthIn(max = 520.dp).fillMaxWidth(.94f)) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountSectionTitle("معاينة قائمة التورنت", ViewerGlyph.Download)
                SettingsHint("هذه القائمة بالترتيب الذي سيستخدمه الخادم. لا تُعرض الروابط أو مقاطع الإعداد الخاصة.")
                if (preview.entries.isEmpty()) Status("سيُعطّل البحث عبر إضافات التورنت.")
                preview.entries.forEachIndexed { index, item ->
                    val draft = preview.draft[index]
                    val changes = buildList {
                        if (draft.keep == null) add("إضافة جديدة")
                        else {
                            if (draft.keep != index) add("تغيّر الترتيب")
                            if (draft.name != initial.getOrNull(draft.keep)?.name) add("اسم جديد")
                            if (draft.url != null) add("رابط بديل")
                        }
                        if (draft.config == "") add("إزالة مقطع الإعداد")
                        else if (draft.config != null) add("مقطع إعداد جديد")
                        if (isEmpty()) add(if (item.flag("hasConfig")) "مقطع إعداد محفوظ" else "دون مقطع إعداد")
                    }
                    SettingsValue("⁦${index + 1}⁩. ⁨${item.text("name").orEmpty()}⁩", changes.joinToString(" · "))
                }
                val retained = preview.draft.mapNotNull { it.keep }.toSet()
                for (removed in initial.filter { it.keep !in retained }) {
                    SettingsHint("ستُزال: ⁨${removed.name}⁩")
                }
                requestError?.let { Status(it.message, error = true) }
                if (busy) SettingsLoading()
                SettingsActions {
                    WorkButton("حفظ على الخادم", ViewerGlyph.Check, {
                        invoke(preview.draft, save = true)
                    }, enabled = !busy, primary = true)
                    WorkButton("متابعة التحرير", ViewerGlyph.Back, { review = null }, enabled = !busy)
                }
            }
        }
    }
}

private data class AddonReview(val draft: List<TorrentAddonDraft>, val entries: List<JsonObject>)
