package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.uuid.Uuid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.MediaJob
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal enum class SettingsInventory(val path: String) {
    Family("accounts"), Devices("devices"), Policies("account_content_policies"),
    Restrictions("account_admin_restrictions"),
}

internal fun JsonObject.record(key: String) = this[key] as? JsonObject ?: JsonObject(emptyMap())
internal fun JsonObject.records(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true
internal fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.longOrNull

@Composable
internal fun AdminSettingsContent(
    page: ServerSettingsPage, api: ViewerApi, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    onDraft: (Boolean) -> Unit,
) {
    when (page) {
        ServerSettingsPage.Health -> SettingsHealth(api, model, onDraft)
        ServerSettingsPage.Jobs -> SettingsColumns(main = { SettingsJobs(api) }, side = { SettingsMaintenance(api) })
        ServerSettingsPage.Family, ServerSettingsPage.Restrictions, ServerSettingsPage.Devices ->
            SettingsAccess(api, model, decodeImage, page, onDraft)
        ServerSettingsPage.Providers -> ProviderSettingsPage(api)
        ServerSettingsPage.Addons -> TorrentAddonSettings(api, onDraft)
    }
}

@Composable
private fun SettingsHealth(api: ViewerApi, model: ViewerViewModel, onDraft: (Boolean) -> Unit) {
    var dirty by remember { mutableStateOf(false) }
    SettingsResource(load = {
        dirty = false
        onDraft(false)
        api.settingsOverview()
    }, confirmRefresh = dirty) { overview ->
        var identity by remember(overview) { mutableStateOf(overview.record("server")) }
        val checks = overview.records("checks")
        val version = "⁦${overview.text("version") ?: "—"}⁩"
        SettingsColumns(
            main = {
                ViewerPagePanel(Modifier.fillMaxWidth()) {
                    AccountSectionTitle("حالة الخادم", ViewerGlyph.Server)
                    SettingsActions {
                        SettingsValue("إصدار الخادم", version)
                        SettingsValue("قاعدة البيانات", if (overview.text("database") == "connected") "متصلة" else "غير متاحة")
                        SettingsValue("مخطط البيانات", if (overview.record("schema").flag("compatible")) "متوافق" else "يحتاج إلى مراجعة")
                        overview.number("uptimeSeconds")?.let { SettingsValue("مدة التشغيل", "⁦${it / 3600}⁩ ساعة و⁦${it / 60 % 60}⁩ دقيقة") }
                    }
                }
                if (checks.isNotEmpty()) ViewerPagePanel(Modifier.fillMaxWidth()) {
                    AccountSectionTitle("فحوصات التهيئة", ViewerGlyph.Check)
                    checks.forEachIndexed { index, check ->
                        if (index > 0) ViewerDivider(color = Design.current.colors.line)
                        SettingsItem(check.text("label").orEmpty(), if (check.flag("ok")) "سليم" else "يحتاج إلى مراجعة") {
                            SettingsHint(check.text("detail").orEmpty())
                        }
                    }
                }
            },
            side = {
                ServerIdentitySettings(identity, api, onChange = { name ->
                    identity = name
                    name.text("name")?.let(model::settingsServerRenamed)
                }, onDraft = { dirty = it; onDraft(it) })
                val counts = overview.record("counts")
                if (counts.isNotEmpty()) ViewerPagePanel(Modifier.fillMaxWidth()) {
                    AccountSectionTitle("المكتبة على الخادم", ViewerGlyph.Book)
                    SettingsActions {
                        for ((key, label) in listOf("works" to "الأعمال", "episodes" to "الحلقات", "accounts" to "الحسابات النشطة")) {
                            counts.number(key)?.let { SettingsValue(label, "⁦$it⁩") }
                        }
                    }
                    counts.number("databaseBytes")?.let { SettingsValue("حجم قاعدة البيانات", sourceSizeLabel(it)) }
                }
            },
        )
    }
}

@Composable
private fun ServerIdentitySettings(
    identity: JsonObject, api: ViewerApi, onChange: (JsonObject) -> Unit, onDraft: (Boolean) -> Unit,
) {
    val saved = identity.text("name").orEmpty()
    val revision = identity.text("revision")
    var name by remember(saved) { mutableStateOf(saved) }
    var undo by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ViewerError?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val changed = name.trim() != saved
    LaunchedEffect(changed) { onDraft(changed) }
    fun save(value: String, reverse: Boolean) {
        busy = true
        error = null
        notice = null
        scope.launch {
            try {
                val next = api.renameSettingsServer(buildJsonObject {
                    put("name", value)
                    put("expectedRevision", checkNotNull(revision))
                })
                undo = if (reverse) null else saved
                onChange(next)
                notice = if (reverse) "استُعيد اسم الخادم السابق." else "حُفظ اسم الخادم."
            } catch (failure: ViewerException) {
                error = failure.reason
            } finally {
                busy = false
            }
        }
    }
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        AccountSectionTitle("هوية الخادم", ViewerGlyph.Settings)
        ViewerField(name, { name = it.take(100) }, Modifier.fillMaxWidth(), label = "اسم الخادم",
            enabled = !busy && revision != null, error = if (name.isBlank()) "أدخل اسمًا للخادم." else null)
        SettingsActions {
            WorkButton("حفظ الاسم", ViewerGlyph.Check, { save(name.trim(), reverse = false) },
                enabled = revision != null && changed && name.isNotBlank() && !busy, primary = true, compact = true)
            if (changed) WorkButton("تراجع", ViewerGlyph.Reset, { name = saved }, enabled = !busy, compact = true)
            else undo?.let { previous ->
                WorkButton("استعادة الاسم السابق", ViewerGlyph.Reset, { save(previous, reverse = true) },
                    enabled = !busy && revision != null, compact = true)
            }
        }
        notice?.let { Status(it) }
        error?.let { Status(it.message, error = true) }
    }
}

@Composable
internal fun <T : Any> SettingsResource(
    load: suspend () -> T,
    confirmRefresh: Boolean = false,
    refreshLabel: String = "تحديث",
    content: @Composable (T) -> Unit,
) {
    var refresh by remember { mutableIntStateOf(0) }
    var value by remember { mutableStateOf<T?>(null) }
    var error by remember { mutableStateOf<ViewerError?>(null) }
    var loading by remember { mutableStateOf(true) }
    var discard by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) {
        loading = true
        error = null
        try {
            value = load()
        } catch (failure: ViewerException) {
            value = null
            error = failure.reason
        } finally {
            loading = false
        }
    }
    when {
        loading -> ViewerPagePanel(Modifier.fillMaxWidth()) { SettingsLoading() }
        error != null -> {
            val reason = checkNotNull(error)
            ViewerPagePanel(Modifier.fillMaxWidth()) {
                AccountSectionTitle(if (reason == ViewerError.SettingsUnavailable) "الصفحة غير متاحة" else "تعذّر تحميل الإعدادات", ViewerGlyph.Info)
                SettingsHint(reason.message)
                if (reason != ViewerError.SettingsUnavailable) {
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { refresh++ }, compact = true)
                }
            }
        }
        else -> {
            value?.let { content(it) }
            WorkButton(refreshLabel, ViewerGlyph.Reset, {
                if (confirmRefresh) discard = true else refresh++
            }, compact = true)
        }
    }
    if (discard) ViewerConfirmation("إعادة التحميل؟", "تجاهل المسوّدة وإعادة التحميل", ViewerGlyph.Reset, false,
        dismiss = { discard = false }, confirm = { discard = false; refresh++ }) {
        Text("ستُستبدل التغييرات غير المحفوظة بإعدادات الخادم الحالية.")
    }
}

@Composable
internal fun SettingsLoading() {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    SettingsHint("جارٍ التحميل…")
}

@Composable
internal fun SettingsRecord(title: String, badge: String, body: @Composable ColumnScope.() -> Unit = {}) {
    ViewerPagePanel(Modifier.fillMaxWidth()) { SettingsItem(title, badge, body) }
}

@Composable
private fun SettingsItem(title: String, badge: String, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("⁨$title⁩", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (badge.isNotBlank()) DesignBadge(badge)
        }
        body()
    }
}

@Composable
private fun SettingsJobs(api: ViewerApi) {
    var showHistory by remember { mutableStateOf(false) }
    SettingsResource(load = { api.serverMediaJobs() }, refreshLabel = "تحديث مهام الوسائط") { loaded ->
        var jobs by remember(loaded) { mutableStateOf(loaded) }
        var pending by remember { mutableStateOf<MediaJob?>(null) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        var error by remember { mutableStateOf<ViewerError?>(null) }
        val scope = rememberCoroutineScope()
        val active = jobs.filter { it.status == MediaJob.Status.queued || it.status == MediaJob.Status.running }
        val visible = if (showHistory) jobs - active.toSet() else active
        ViewerPagePanel(Modifier.fillMaxWidth()) {
            AccountSectionTitle("مهام الوسائط", ViewerGlyph.Download)
            SettingsActions {
                DesignAction("النشطة", { showHistory = false }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = !showHistory)
                DesignAction("السجل", { showHistory = true }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = showHistory)
            }
            if (showHistory) SettingsHint("العمليات المنتهية ضمن أحدث مهام الخادم. قد تظهر ملفات لم تعد في المكتبة.")
            if (visible.isEmpty()) SettingsHint(if (showHistory) "لا توجد مهام منتهية." else "لا توجد مهام نشطة.")
            visible.forEachIndexed { index, job ->
                if (index > 0) ViewerDivider(color = Design.current.colors.line)
                val running = job.status == MediaJob.Status.running
                val canCancel = !job.cancelRequested && !showHistory
                val canRetry = job.status == MediaJob.Status.failed || job.status == MediaJob.Status.cancelled
                SettingsItem(job.label ?: "عملية وسائط",
                    if (running && job.cancelRequested) "طُلب الإلغاء" else downloadStateLabel(job.status.value)) {
                    SettingsHint(settingsDate(job.createdAt))
                    if (running) LinearProgressIndicator({ job.progress.coerceIn(0, 100) / 100f }, Modifier.fillMaxWidth())
                    if (canCancel || canRetry) WorkButton(if (canRetry) "إعادة المحاولة" else "إلغاء المهمة",
                        if (canRetry) ViewerGlyph.Reset else ViewerGlyph.Close, { pending = job }, enabled = !busy, compact = true)
                }
            }
        }
        error?.let { Status(it.message, error = true) }
        message?.let { Status(it) }
        pending?.let { job ->
            val retry = job.status.value in setOf("failed", "cancelled")
            val label = if (retry) "إعادة تشغيل المهمة" else "إلغاء المهمة"
            ViewerConfirmation("$label؟", label, if (retry) ViewerGlyph.Reset else ViewerGlyph.Close,
                busy, dismiss = { pending = null }, confirm = {
                    pending = null
                    busy = true
                    error = null
                    message = null
                    scope.launch {
                        try {
                            api.controlMediaJob(job.id, retry)
                            message = "استلم الخادم الطلب."
                            jobs = api.serverMediaJobs()
                        } catch (failure: ViewerException) {
                            error = failure.reason
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("⁨${job.label ?: "عملية وسائط"}⁩") }
        }
    }
}

@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
@Composable
private fun SettingsMaintenance(api: ViewerApi) {
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<ViewerError?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmBackup by remember { mutableStateOf(false) }
    var backupPolicy by remember { mutableStateOf<JsonObject?>(null) }
    val scope = rememberCoroutineScope()
    fun request(operation: String, policy: JsonObject? = null) {
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                api.requestMaintenance(buildJsonObject {
                    put("id", Uuid.random().toString())
                    put("operation", operation)
                    if (policy != null) put("backupPolicy", policy)
                })
                message = "أُرسل الطلب إلى خدمة الصيانة."
                refresh++
            } catch (failure: ViewerException) {
                error = failure.reason
            } finally {
                busy = false
            }
        }
    }
    key(refresh) {
        SettingsResource(load = api::settingsOperations, refreshLabel = "تحديث حالة الصيانة") { operations ->
            ViewerPagePanel(Modifier.fillMaxWidth()) {
                AccountSectionTitle("صيانة الخادم", ViewerGlyph.Server)
                if (!operations.flag("available")) {
                    SettingsHint("خدمة الصيانة غير مهيّأة على هذا الخادم.")
                    return@ViewerPagePanel
                }
                val current = operations.record("activeJob")
                val last = operations.record("lastJob")
                if (current.isNotEmpty()) SettingsValue("المهمة الجارية", maintenanceLabel(current.text("operation")))
                if (last.isNotEmpty()) {
                    SettingsValue("آخر مهمة", "${maintenanceLabel(last.text("operation"))} · ${downloadStateLabel(last.text("state"))}")
                }
                val update = operations.record("update")
                update.text("availableVersion")?.let { SettingsValue("الإصدار المتاح", "⁦$it⁩") }
                SettingsActions {
                    WorkButton("نسخ احتياطي الآن", ViewerGlyph.Upload, { confirmBackup = true },
                        enabled = !busy && current.isEmpty(), compact = true)
                    WorkButton("تحقّق من التحديثات", ViewerGlyph.Reset, { request("check-update") },
                        enabled = !busy && current.isEmpty(), compact = true)
                }
                val backups = operations.records("backups")
                ViewerDivider(color = Design.current.colors.line)
                Text("النسخ الاحتياطية", style = MaterialTheme.typography.titleMedium)
                val policy = operations.record("backupPolicy")
                if (policy.isNotEmpty()) {
                    SettingsHint(if (policy.flag("dailyEnabled")) "النسخ اليومي مفعّل." else "النسخ اليومي متوقف.")
                    val capabilities = (operations["supportedOperations"] as? JsonArray).orEmpty()
                    if (JsonPrimitive("configure-backups") in capabilities) {
                        WorkButton("إعداد النسخ اليومي", ViewerGlyph.Settings, { backupPolicy = policy },
                            enabled = !busy && current.isEmpty(), compact = true)
                    }
                }
                if (backups.isEmpty()) SettingsHint("لا توجد نسخ احتياطية بعد.")
                for (backup in backups.sortedByDescending { it.text("createdAt") }.take(5)) {
                    SettingsItem(settingsDate(backup.text("createdAt")), backup.text("version").orEmpty()) {
                        backup.number("byteSize")?.let { SettingsHint(sourceSizeLabel(it)) }
                    }
                }
            }
        }
    }
    if (busy) SettingsLoading()
    message?.let { Status(it) }
    error?.let { Status(it.message, error = true) }
    if (confirmBackup) ViewerConfirmation("إنشاء نسخة احتياطية؟", "إنشاء النسخة", ViewerGlyph.Upload, busy,
        dismiss = { confirmBackup = false }, confirm = { confirmBackup = false; request("backup") }) {
        Text("ستُضاف مهمة نسخ احتياطي على الخادم.")
    }
    backupPolicy?.let { saved ->
        var enabled by remember(saved) { mutableStateOf(saved.flag("dailyEnabled")) }
        val savedRetention = saved.number("retainDaily")?.toString() ?: "7"
        var retention by remember(saved) { mutableStateOf(savedRetention) }
        val count = retention.toIntOrNull()?.takeIf { it in 1..30 }
        val changed = enabled != saved.flag("dailyEnabled") || retention != savedRetention
        ViewerPanelDialog({ backupPolicy = null }, Modifier.widthIn(max = 480.dp).fillMaxWidth(.94f)) {
            AccountSectionTitle("النسخ الاحتياطي اليومي", ViewerGlyph.Clock)
            SettingsActions {
                DesignAction("مفعّل", { enabled = true }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = enabled)
                DesignAction("متوقف", { enabled = false }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = !enabled)
            }
            ViewerField(retention, { retention = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(),
                label = "عدد النسخ اليومية المحتفَظ بها", error = if (count == null) "أدخل عددًا من 1 إلى 30." else null)
            SettingsActions {
                WorkButton("حفظ الجدول", ViewerGlyph.Check, {
                    if (count != null) {
                        backupPolicy = null
                        request("configure-backups", buildJsonObject {
                            put("dailyEnabled", enabled)
                            put("retainDaily", count)
                        })
                    }
                }, enabled = changed && count != null, primary = true, compact = true)
                WorkButton("إلغاء", ViewerGlyph.Close, { backupPolicy = null }, compact = true)
            }
        }
    }
}

private fun maintenanceLabel(value: String?) = when (value) {
    "backup" -> "نسخ احتياطي"
    "restore" -> "استعادة"
    "check-update" -> "البحث عن تحديث"
    "update" -> "تحديث الخادم"
    "upgrade-schema" -> "ترقية المخطط"
    "configure-backups" -> "تهيئة النسخ الاحتياطي"
    else -> "صيانة"
}

internal fun settingsDate(value: String?) = value?.let { "⁦${it.take(10)} ${it.drop(11).take(5)}⁩" } ?: "لم يُسجّل بعد"

