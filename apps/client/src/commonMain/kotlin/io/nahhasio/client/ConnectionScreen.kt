package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val connectionColors = darkColorScheme(
    background = Color(0xFF05090D),
    surface = Color(0xFF171717),
    onSurface = Color(0xFFFAFAFA),
    onSurfaceVariant = Color(0xFFA1A1A1),
    primary = Color(0xFFFAFAFA),
    outline = Color(0xFF737373),
    outlineVariant = Color(0xFF333333),
    error = Color(0xFFFF6467),
)

@Composable
internal fun ConnectionScreen(viewModel: ConnectionViewModel, onContinue: (SavedLibrary) -> Unit) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = connectionColors) {
            Box(
                modifier = Modifier.fillMaxSize().background(connectionColors.background)
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 576.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(32.dp),
                    color = connectionColors.surface,
                    border = BorderStroke(1.dp, connectionColors.onSurface.copy(alpha = 0.05f)),
                ) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text(
                            if (state.adding) "أضف مكتبتك" else "اختر مكتبتك",
                            modifier = Modifier.semantics { heading() },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.adding) AddLibrary(state, viewModel)
                        else LibraryPicker(state, viewModel, onContinue)
                        if (state.busy) {
                            Text(
                                if (state.libraries == null) "جارٍ تحميل الاتصالات…" else "جارٍ التحقق من الاتصال…",
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = connectionColors.onSurfaceVariant,
                                fontSize = 14.sp,
                            )
                        }
                        if (state.storageError) {
                            Text(
                                "تعذّر قراءة الاتصالات المحفوظة أو تحديثها على هذا الجهاز.",
                                color = connectionColors.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                fontSize = 14.sp,
                            )
                            OutlinedButton(onClick = viewModel::reload) { Text("إعادة تحميل الاتصالات") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryPicker(
    state: ConnectionState,
    viewModel: ConnectionViewModel,
    onContinue: (SavedLibrary) -> Unit,
) {
    val libraries = state.libraries ?: return
    var removing by remember { mutableStateOf<SavedLibrary?>(null) }
    if (libraries.servers.isEmpty()) {
        Text(
            "أضف عنوان الخادم الذي يحتفظ بأعمالك وصورك وسجل مشاهدتك.",
            color = connectionColors.onSurfaceVariant,
            fontSize = 14.sp,
        )
    }
    for (library in libraries.servers) {
        val selected = library.origin == libraries.selected
        Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, connectionColors.outlineVariant),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("⁨${library.name}⁩", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    "⁦${library.origin}⁩",
                    fontSize = 13.sp,
                    color = connectionColors.onSurfaceVariant,
                )
                if (selected) {
                    Text("المكتبة المختارة على هذا الجهاز", fontSize = 13.sp, color = connectionColors.onSurfaceVariant)
                }
                if (state.checkedOrigin == library.origin) state.result?.let { ConnectionResult(it) }
                if (selected && state.checkedOrigin == library.origin &&
                    state.result is ProbeResult.Found && library.serverId != null
                ) {
                    OutlinedButton(onClick = { onContinue(library) }, enabled = !state.busy) {
                        Text("متابعة إلى تسجيل الدخول")
                    }
                } else if (selected && state.result is ProbeResult.Found && library.serverId == null) {
                    Text(
                        if (state.result.server.serverId != null) "أعد فحص الاتصال لحفظ هوية المكتبة."
                        else "يلزم إصدار خادم يعرّف هوية المكتبة لتسجيل الدخول.",
                        color = connectionColors.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.select(library.origin) }, enabled = !state.busy) {
                        Text(if (selected) "إعادة فحص الاتصال" else "اختيار المكتبة")
                    }
                    TextButton(onClick = { removing = library }, enabled = !state.busy) { Text("إزالة") }
                }
            }
        }
    }
    if (libraries.servers.size < Libraries.limit) {
        OutlinedButton(onClick = viewModel::add, enabled = !state.busy) { Text("أضف مكتبة") }
    } else {
        Text("يمكن حفظ ثماني مكتبات. أزل اتصالًا قديمًا لإضافة مكتبة أخرى.", fontSize = 14.sp)
    }

    removing?.let { library ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("إزالة الاتصال؟") },
            text = { Text("سيُزال اتصال «⁨${library.name}⁩» من هذا الجهاز.") },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("إلغاء") } },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    viewModel.remove(library.origin)
                }) { Text("إزالة الاتصال") }
            },
        )
    }
}

@Composable
private fun AddLibrary(state: ConnectionState, viewModel: ConnectionViewModel) {
    var showCertificate by remember { mutableStateOf(state.homeTrust != null) }
    Text("اتصل بالخادم الذي يحتفظ بأعمالك وصورك وسجل مشاهدتك.", color = connectionColors.onSurfaceVariant, fontSize = 14.sp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConnectionField(
            label = "عنوان الخادم",
            value = state.address,
            onChange = viewModel::changeAddress,
            enabled = !state.busy,
            invalid = state.addressError != null,
            placeholder = "https://nahhasio.home",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            actions = KeyboardActions(onGo = { viewModel.check() }),
        )
        Text(
            when (state.addressError) {
                AddressError.Invalid -> "أدخل عنوان HTTPS للخادم دون مسار، أو عنوانًا محليًا للتجربة."
                AddressError.Saved -> "هذا العنوان محفوظ. ارجع إلى القائمة لاختياره."
                null -> "HTTPS لخادم الشبكة. للتجربة على هذا الجهاز: ⁦http://127.0.0.1:23103⁩"
            },
            color = if (state.addressError != null) connectionColors.error else connectionColors.onSurfaceVariant,
            fontSize = 14.sp,
        )
    }
    OutlinedButton(
        onClick = {
            showCertificate = !showCertificate
            if (!showCertificate) viewModel.changeCertificate(HomeCertificate("", ""))
        },
        enabled = !state.busy,
    ) {
        Text(if (showCertificate) "إخفاء شهادة خادم منزلي" else "شهادة خادم منزلي")
    }
    if (showCertificate) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ConnectionField(
                label = "شهادة الجذر العامة (PEM)",
                value = state.certificate.certificate,
                onChange = { viewModel.changeCertificate(state.certificate.copy(certificate = it)) },
                enabled = !state.busy,
                multiline = true,
            )
            ConnectionField(
                label = "بصمة شهادة الجذر SHA-256",
                value = state.certificate.fingerprint,
                onChange = { viewModel.changeCertificate(state.certificate.copy(fingerprint = it)) },
                enabled = !state.busy,
            )
            Text(
                "انقل الشهادة العامة وبصمتها من جهاز الخادم مباشرةً. لا تُدخل أي مفتاح خاص.",
                color = connectionColors.onSurfaceVariant,
                fontSize = 14.sp,
            )
        }
    }
    state.result?.let { ConnectionResult(it) }
    Column(
        horizontalAlignment = Alignment.End,
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (state.result is ProbeResult.Found) {
            OutlinedButton(
                onClick = viewModel::save,
                enabled = !state.busy && !state.storageError,
            ) { Text("حفظ واختيار المكتبة") }
        }
        OutlinedButton(onClick = viewModel::check, enabled = !state.busy && state.address.isNotBlank()) {
            Text("اختبار الاتصال")
        }
        TextButton(onClick = viewModel::back, enabled = !state.busy) { Text("العودة إلى المكتبات") }
    }
}

@Composable
private fun ConnectionField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    invalid: Boolean = false,
    placeholder: String = "",
    multiline: Boolean = false,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = if (multiline) RoundedCornerShape(12.dp) else RoundedCornerShape(28.dp)
    val style = MaterialTheme.typography.bodyMedium.copy(
        color = connectionColors.onSurface,
        textDirection = TextDirection.Ltr,
        fontSize = 14.sp,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
                enabled = enabled,
                singleLine = !multiline,
                minLines = if (multiline) 3 else 1,
                maxLines = if (multiline) 4 else 1,
                textStyle = style,
                cursorBrush = SolidColor(connectionColors.onSurface),
                keyboardOptions = keyboard,
                keyboardActions = actions,
                decorationBox = { input ->
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .background(connectionColors.onSurface.copy(alpha = 0.045f), shape)
                            .border(
                                1.dp,
                                when {
                                    invalid -> connectionColors.error
                                    focused -> connectionColors.outline
                                    else -> connectionColors.onSurface.copy(alpha = 0.15f)
                                },
                                shape,
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = style, color = connectionColors.onSurfaceVariant)
                        }
                        input()
                    }
                },
            )
        }
    }
}

@Composable
private fun ConnectionResult(result: ProbeResult) {
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, connectionColors.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (result is ProbeResult.Found) Text("الخادم جاهز للاتصال", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                when (result) {
                    is ProbeResult.Found -> "⁨${result.server.name}⁩ · ⁦v${result.server.version}⁩"
                    ProbeResult.NotNahhasio -> "لم يُعرّف هذا العنوان عن خادم نحاسيو."
                    ProbeResult.UnsupportedApi -> "إصدار واجهة الخادم غير مدعوم."
                    ProbeResult.Unavailable -> "تعذّر الوصول إلى الخادم. تحقّق من العنوان والاتصال."
                    ProbeResult.CertificateRejected -> "تعذّر التحقق من شهادة الخادم. افحص اسم الخادم وشهادة الجذر وبصمتها."
                    ProbeResult.IdentityChanged -> "هوية الخادم لا تطابق المكتبة المعروفة."
                },
                color = if (result is ProbeResult.Found) connectionColors.onSurfaceVariant else connectionColors.error,
                fontSize = 14.sp,
            )
        }
    }
}
