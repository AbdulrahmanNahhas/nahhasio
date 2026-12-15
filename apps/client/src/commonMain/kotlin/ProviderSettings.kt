package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
internal fun ProviderSettingsPage(api: ViewerApi) {
    SettingsResource(load = { api.settingsProviders().record("providers") }) { loaded ->
        var settings by remember(loaded) { mutableStateOf(loaded) }
        var busy by remember { mutableStateOf<String?>(null) }
        var editing by remember { mutableStateOf<String?>(null) }
        var disabling by remember { mutableStateOf<String?>(null) }
        var result by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
        val scope = rememberCoroutineScope()
        val editable = settings.flag("editable")
        val revision = settings.number("revision")
        fun change(provider: String, action: String, secret: String? = null) {
            if (busy != null || revision == null) return
            busy = provider
            result = null
            scope.launch {
                try {
                    settings = api.updateProvider(buildJsonObject {
                        put("expectedRevision", revision)
                        put("provider", provider)
                        put("action", action)
                        if (secret != null) put("key", secret)
                    })
                    if (editing == provider) editing = null
                    result = Triple(provider, if (action == "disable") "عُطّل المفتاح." else "حُفظ المفتاح الجديد.", false)
                } catch (failure: ViewerException) {
                    result = Triple(provider, failure.reason.message, true)
                } finally {
                    busy = null
                }
            }
        }
        if (!editable) ViewerPagePanel(Modifier.fillMaxWidth()) {
            SettingsHint("إدارة المفاتيح من التطبيق غير متاحة على هذا الخادم.")
        }
        val providerCard: @Composable (String, String, String) -> Unit = { id, name, purpose ->
            val item = settings.record(id)
            val source = item.text("source")
            val configured = item.flag("configured")
            SettingsRecord(name, when {
                configured -> "مُهيّأ"
                source == "disabled" -> "معطّل"
                else -> "غير مُهيّأ"
            }) {
                SettingsHint(purpose)
                SettingsValue("مصدر الإعداد", when (source) {
                    "environment" -> if (configured) "بيئة الخادم · للقراءة فقط" else "لم يُضبط مفتاح"
                    "server" -> "يديره التطبيق"
                    "disabled" -> "عطّله مدير الخادم"
                    else -> "لم يُضبط مفتاح"
                })
                SettingsActions {
                    WorkButton("اختبار المفتاح", ViewerGlyph.Check, {
                        busy = id
                        result = null
                        scope.launch {
                            try {
                                val status = api.testProvider(buildJsonObject { put("provider", id) }).text("status")
                                val message = when (status) {
                                    "ok" -> "نجح الاختبار. قَبِل المزوّد المفتاح."
                                    "rejected" -> "رفض المزوّد المفتاح."
                                    "unconfigured" -> "لا يوجد مفتاح لاختباره."
                                    "rate-limited" -> "بلغ المزوّد حدّ الطلبات. حاول لاحقًا."
                                    else -> "تعذّر الوصول إلى المزوّد. حاول لاحقًا."
                                }
                                result = Triple(id, message, status != "ok")
                            } catch (failure: ViewerException) {
                                result = Triple(id, failure.reason.message, true)
                            } finally {
                                busy = null
                            }
                        }
                    }, enabled = busy == null && configured, compact = true)
                    if (editable && revision != null && !(configured && source == "environment")) {
                        WorkButton(if (configured) "استبدال المفتاح" else "إضافة مفتاح", ViewerGlyph.Lock,
                            { result = null; editing = id }, enabled = busy == null, compact = true)
                        if (source == "server" && configured) DesignAction("تعطيل المفتاح",
                            { disabling = id }, tone = ActionTone.Ghost, size = ActionSize.Small,
                            icon = ViewerGlyph.Close, enabled = busy == null)
                    }
                }
                if (busy == id) SettingsLoading()
                if (editing != id) result?.takeIf { it.first == id }?.let { Status(it.second, it.third) }
            }
        }
        SettingsColumns(
            main = { providerCard("tmdb", "TMDB", "بيانات الأفلام والمسلسلات والصور المرجعية.") },
            side = { providerCard("fanart", "Fanart.tv", "شعارات الأعمال وملصقاتها وصورها الإضافية.") },
        )
        editing?.let { id ->
            var secret by remember(id) { mutableStateOf("") }
            val valid = secret.length in 8..4096 && secret.all { it in '!'..'~' }
            ViewerPanelDialog({ if (busy == null) editing = null }, Modifier.widthIn(max = 500.dp).fillMaxWidth(.94f)) {
                AccountSectionTitle("إدخال مفتاح جديد", ViewerGlyph.Lock)
                SettingsHint("سيحلّ المفتاح الجديد محل المفتاح الحالي، إن وُجد.")
                ViewerField(secret, { secret = it }, Modifier.fillMaxWidth(), label = "المفتاح", enabled = busy == null,
                    direction = TextDirection.Ltr, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    error = if (secret.isNotEmpty() && !valid) "أدخل من 8 إلى 4096 حرفًا دون مسافات." else null)
                result?.takeIf { it.first == id }?.let { Status(it.second, it.third) }
                SettingsActions {
                    WorkButton("حفظ المفتاح", ViewerGlyph.Check, {
                        change(id, "set", secret)
                        secret = ""
                    }, enabled = valid && busy == null, primary = true)
                    WorkButton("إلغاء", ViewerGlyph.Close, { editing = null }, enabled = busy == null)
                }
            }
        }
        disabling?.let { id ->
            ViewerConfirmation("تعطيل المفتاح؟", "تعطيل المفتاح", ViewerGlyph.Lock, busy != null,
                dismiss = { disabling = null }, confirm = {
                    disabling = null
                    change(id, "disable")
                }) { Text("سيتوقف استخدام المزوّد حتى تضيف مفتاحًا آخر.") }
        }
    }
}
