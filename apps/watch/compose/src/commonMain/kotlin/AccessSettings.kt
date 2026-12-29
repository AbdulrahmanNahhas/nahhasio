package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private data class DirectoryPage(val rows: List<JsonObject>, val total: Long, val editable: Boolean)

private suspend fun ViewerApi.accessDirectory(accounts: Boolean, page: Int, search: String): DirectoryPage {
    return try {
        val result = settingsDirectory(accounts, page, search)
        DirectoryPage(result.records("rows"), result.number("total") ?: 0, true)
    } catch (failure: ViewerException) {
        if (failure.reason != ViewerError.SettingsUnavailable) throw failure
        if (search.isNotBlank()) return DirectoryPage(emptyList(), 0, false)
        val result = settingsInventory(if (accounts) SettingsInventory.Family else SettingsInventory.Devices, page)
        val rows = result.records("rows").map { row ->
            JsonObject(row + mapOf(
                "name" to (row["display_name"] ?: row["name"] ?: JsonNull),
                "avatarKey" to (row["avatar_key"] ?: JsonNull),
                "lastSeenAt" to (row["last_seen_at"] ?: JsonNull),
                "revoked" to JsonPrimitive(row.text("revoked_at") != null),
            ))
        }
        DirectoryPage(rows, result.number("total") ?: 0, false)
    }
}

@Composable
internal fun SettingsAccess(
    api: ViewerApi, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    pageType: ServerSettingsPage, onDraft: (Boolean) -> Unit,
) {
    val accounts = pageType != ServerSettingsPage.Devices
    val policy = pageType == ServerSettingsPage.Restrictions
    var search by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val detail = remember { BringIntoViewRequester() }
    fun changeDraft(value: Boolean) {
        dirty = value
        onDraft(value)
    }
    fun changeView(action: () -> Unit) {
        if (dirty) pending = action else action()
    }
    fun reload(message: String) {
        notice = message
        changeDraft(false)
        revision++
    }
    notice?.let { Status(it) }
    key(query, page, revision) {
        SettingsResource(load = { api.accessDirectory(accounts, page, query) }, confirmRefresh = dirty,
            refreshLabel = "تحديث القائمة") { result ->
            val item = result.rows.firstOrNull { it.text("id") == selected } ?: result.rows.firstOrNull()
            SettingsColumns(
                main = {
                    ViewerPagePanel(Modifier.fillMaxWidth()) {
                        AccountSectionTitle(if (accounts) "الحسابات" else "الأجهزة", if (accounts) ViewerGlyph.People else ViewerGlyph.Link)
                        if (result.editable || query.isNotEmpty()) SettingsActions {
                            ViewerField(search, { search = it.take(100) }, Modifier.widthIn(max = 300.dp),
                                label = if (accounts) "البحث بالاسم" else "البحث عن جهاز")
                            WorkButton("بحث", ViewerGlyph.Search, {
                                changeView { page = 1; query = search.trim(); changeDraft(false) }
                            }, enabled = search.trim() != query, compact = true)
                        }
                        if (result.rows.isEmpty()) SettingsHint(if (query.isBlank()) "لا توجد سجلات هنا بعد." else "لا نتائج لهذا الاسم.")
                        for (row in result.rows) {
                            val id = row.text("id") ?: continue
                            val active = item?.text("id") == id
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (accounts) AccountAvatar(row.text("avatarKey"), model, decodeImage, Modifier.size(36.dp))
                                else ViewerIcon(ViewerGlyph.Link, Design.current.colors.muted, Modifier.size(22.dp))
                                DesignAction(row.text("name")?.takeIf(String::isNotBlank) ?: if (accounts) "حساب" else "جهاز بلا اسم",
                                    { if (!active) changeView { selected = id; changeDraft(false) } },
                                    Modifier.weight(1f), tone = ActionTone.Ghost, size = ActionSize.Small,
                                    selected = active, startAligned = true)
                                if (accounts && row.text("status") == "suspended") DesignBadge("موقوف")
                                if (!accounts && row.flag("revoked")) DesignBadge("ملغى")
                            }
                        }
                        if (page > 1 || result.total > 20) SettingsActions {
                            WorkButton("السابق", ViewerGlyph.Back, {
                                changeView { page--; changeDraft(false) }
                            }, enabled = page > 1, compact = true)
                            SettingsHint("صفحة ⁦$page⁩")
                            WorkButton("التالي", ViewerGlyph.Chevron, {
                                changeView { page++; changeDraft(false) }
                            }, enabled = page * 20L < result.total, compact = true)
                        }
                    }
                },
                side = {
                    Box(Modifier.fillMaxWidth().bringIntoViewRequester(detail)) {
                        if (item != null) key(item.text("id"), item.text("revision")) {
                            if (accounts) SettingsAccountDetail(item, result.editable, policy, api, model, decodeImage, ::changeDraft, ::reload)
                            else SettingsDeviceDetail(item, result.editable, api, ::reload)
                        } else SettingsRecord(if (accounts) "تفاصيل الحساب" else "تفاصيل الجهاز", "") {
                            SettingsHint("اختر عنصرًا من القائمة لعرض تفاصيله.")
                        }
                    }
                    LaunchedEffect(selected) {
                        if (selected != null && item?.text("id") == selected) {
                            withFrameNanos { }
                            detail.bringIntoView()
                        }
                    }
                },
            )
        }
    }
    pending?.let { action ->
        ViewerConfirmation("تجاهل التغييرات؟", "تجاهل", ViewerGlyph.Reset, false,
            dismiss = { pending = null }, confirm = { pending = null; action() }) {
            Text("لديك تغييرات لم تُحفظ في الحساب الحالي.")
        }
    }
}

@Composable
private fun SettingsAccountDetail(
    item: JsonObject, supported: Boolean, policyPage: Boolean, api: ViewerApi, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, onDraft: (Boolean) -> Unit, onSaved: (String) -> Unit,
) {
    val id = item.text("id").orEmpty()
    val revision = item.text("revision")
    val canEdit = supported && item.flag("editable") && revision != null && isServerId(id)
    val savedName = item.text("name").orEmpty()
    val savedDiscoverable = item.flag("discoverable")
    val savedAccess = item.text("access")
    var name by remember { mutableStateOf(savedName) }
    var discoverable by remember { mutableStateOf(savedDiscoverable) }
    var access by remember { mutableStateOf(savedAccess) }
    var suspended by remember { mutableStateOf<Boolean?>(null) }
    var signOut by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ViewerError?>(null) }
    val scope = rememberCoroutineScope()
    val changed = name.trim() != savedName || discoverable != savedDiscoverable || access != savedAccess
    LaunchedEffect(changed) { onDraft(changed) }
    val admin = item.text("kind") == "admin"
    val status = when (item.text("status")) {
        "active" -> "نشط"
        "invited" -> "بانتظار التفعيل"
        "suspended" -> "موقوف"
        else -> "غير معروف"
    }
    fun save() {
        busy = true
        error = null
        scope.launch {
            try {
                api.updateSettingsAccount(id, buildJsonObject {
                    put("expectedRevision", checkNotNull(revision))
                    put("name", name.trim())
                    put("discoverable", discoverable)
                    if (access != savedAccess) put("access", access == "allowed")
                    suspended?.let { put("suspended", it) }
                    if (signOut) put("signOut", true)
                })
                onSaved(if (signOut) "أُنهيت جلسات الحساب." else "حُفظت إعدادات الحساب.")
            } catch (failure: ViewerException) {
                error = failure.reason
            } finally {
                busy = false
                signOut = false
                suspended = null
            }
        }
    }
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccountAvatar(item.text("avatarKey"), model, decodeImage, Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(savedName.ifBlank { "حساب" }, style = MaterialTheme.typography.titleLarge)
                SettingsHint(if (admin) "حساب إداري · $status" else "⁨$status⁩ · ${settingsDate(item.text("lastSeenAt"))}")
            }
        }
        ViewerDivider(color = Design.current.colors.line)
        if (!supported) SettingsHint("الخادم المتصل يدعم عرض الحسابات فقط. يلزم إصدار أحدث للتعديل.")
        else if (!canEdit) SettingsHint(if (admin) "تُدار إعدادات المدير من حسابه. لا يمكن إيقافه هنا." else "هذا الحساب غير قابل للتعديل هنا.")
        if (!policyPage && canEdit) {
            ViewerField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = "اسم العرض",
                enabled = !busy, error = if (name.isBlank()) "أدخل اسمًا للحساب." else null)
            SettingsValue("ظهور الملف الشخصي", "")
            SettingsActions {
                DesignAction("ظاهر للعائلة", { discoverable = true }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = discoverable, enabled = !busy)
                DesignAction("مخفي", { discoverable = false }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = !discoverable, enabled = !busy)
            }
        }
        if (supported) {
            SettingsValue("وصول المشاهدة", when {
                admin -> "وصول إداري"
                access == "allowed" -> "المكتبة العائلية متاحة"
                access == "custom" -> "سياسة خاصة مسجّلة"
                else -> "المكتبة محجوبة"
            })
            if (canEdit && savedAccess != "custom") {
                SettingsActions {
                    DesignAction("السماح", { access = "allowed" }, tone = ActionTone.Outline,
                        size = ActionSize.Small, selected = access == "allowed", enabled = !busy)
                    DesignAction("حجب المكتبة", { access = "blocked" }, tone = ActionTone.Outline,
                        size = ActionSize.Small, selected = access == "blocked", enabled = !busy)
                }
                SettingsHint("الحجب يوقف التصفّح والمشاهدة من الخادم، ويبقي تسجيل الدخول متاحًا. لا يحذف الملفات المحفوظة على الأجهزة.")
            }
            if (savedAccess == "custom") SettingsHint("يمنع الخادم تصفّح المكتبة عند وجود سياسة مخصّصة. لا تتوفر تصفية جزئية للمحتوى حاليًا.")
            if (policyPage) {
                val rules = item.record("policy")
                SettingsActions {
                    rules.text("age")?.let { SettingsValue("العمر المسجّل", if (it == "all") "الجميع" else "⁦$it⁩") }
                    rules.text("audience")?.let { SettingsValue("الجمهور المسجّل", audienceLabel(it)) }
                    rules.text("sexualityRisk")?.let { SettingsValue("المحتوى الجنسي", guideRiskLabel(it)) }
                    rules.text("behavioralRisk")?.let { SettingsValue("السلوكيات", guideRiskLabel(it)) }
                    rules.text("theologyRisk")?.let { SettingsValue("المعتقدات", guideRiskLabel(it)) }
                }
                if (rules.flag("hasInclusionFilter")) SettingsHint("يتضمن الحساب مرشّح إدراج مسجّلًا.")
            }
        }
        if (canEdit) {
            if (changed) SettingsActions {
                WorkButton("مراجعة الحفظ", ViewerGlyph.Check, { confirm = true },
                    enabled = name.isNotBlank() && !busy, primary = true, compact = true)
                WorkButton("تراجع", ViewerGlyph.Reset, {
                    name = savedName
                    discoverable = savedDiscoverable
                    access = savedAccess
                }, enabled = !busy, compact = true)
            } else if (!policyPage) {
                ViewerDivider(color = Design.current.colors.line)
                SettingsActions {
                    WorkButton(if (item.text("status") == "suspended") "إعادة تفعيل الحساب" else "إيقاف الحساب",
                        ViewerGlyph.Lock, { suspended = item.text("status") != "suspended"; confirm = true },
                        enabled = !busy, compact = true)
                    if (item.text("status") != "suspended") WorkButton("إنهاء الجلسات", ViewerGlyph.Close,
                        { signOut = true; confirm = true }, enabled = !busy, compact = true)
                }
            }
        }
        if (busy) SettingsLoading()
        error?.let { Status(it.message, error = true) }
    }
    if (confirm) {
        val title = when {
            signOut -> "إنهاء جلسات الحساب؟"
            suspended == true -> "إيقاف الحساب؟"
            suspended == false -> "إعادة تفعيل الحساب؟"
            else -> "حفظ إعدادات الحساب؟"
        }
        ViewerConfirmation(title, "تأكيد", ViewerGlyph.Check, busy,
            dismiss = { confirm = false; suspended = null; signOut = false }, confirm = { confirm = false; save() }) {
            Text("⁨$savedName⁩")
            if (name.trim() != savedName) Text("اسم العرض الجديد: ⁨${name.trim()}⁩")
            if (discoverable != savedDiscoverable) Text(if (discoverable) "سيظهر الملف الشخصي للعائلة." else "سيُخفى الملف الشخصي عن العائلة.")
            when {
                signOut || suspended == true -> Text("ستنتهي جميع جلسات هذا الحساب على الخادم.")
                suspended == false -> Text("سيتمكّن هذا الحساب من تسجيل الدخول مجددًا حسب سياسة المشاهدة المحفوظة.")
                access != savedAccess -> Text(if (access == "allowed") "سيتاح تصفّح مكتبة العائلة ومشاهدتها."
                    else "سيتوقف تصفّح مكتبة العائلة والمشاهدة عبر الخادم.")
            }
        }
    }
}

@Composable
private fun SettingsDeviceDetail(item: JsonObject, supported: Boolean, api: ViewerApi, onSaved: (String) -> Unit) {
    val id = item.text("id").orEmpty()
    val revision = item.text("revision")
    val current = item.flag("current")
    val revoked = item.flag("revoked")
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ViewerError?>(null) }
    val scope = rememberCoroutineScope()
    SettingsRecord(item.text("name")?.takeIf(String::isNotBlank) ?: "جهاز بلا اسم",
        if (current) "هذا الجهاز" else if (revoked) "أُلغي تفويضه" else "مسجّل") {
        SettingsActions {
            SettingsValue("المنصّة", "⁦${item.text("platform") ?: "—"}⁩")
            SettingsValue("آخر اتصال", settingsDate(item.text("lastSeenAt")))
        }
        when {
            !supported -> SettingsHint("إلغاء التفويض يتطلب إصدارًا أحدث من الخادم.")
            current -> SettingsHint("لا يمكن إلغاء تفويض الجهاز الذي تستخدمه الآن.")
            !revoked && revision != null && isServerId(id) ->
                WorkButton("إلغاء التفويض", ViewerGlyph.Lock, { confirming = true }, enabled = !busy, compact = true)
        }
        if (busy) SettingsLoading()
        error?.let { Status(it.message, error = true) }
    }
    if (confirming && revision != null) ViewerConfirmation("إلغاء تفويض الجهاز؟", "إلغاء التفويض", ViewerGlyph.Lock, busy,
        dismiss = { confirming = false }, confirm = {
            confirming = false
            busy = true
            error = null
            scope.launch {
                try {
                    api.revokeSettingsDevice(id, buildJsonObject {
                        put("expectedRevision", revision)
                        put("revoke", true)
                    })
                    onSaved("أُلغي تفويض الجهاز.")
                } catch (failure: ViewerException) {
                    error = failure.reason
                } finally {
                    busy = false
                }
            }
        }) { Text("ستنقطع جلسات هذا الجهاز عن الخادم.") }
}
