package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.AppearanceTheme
import io.nahhasio.client.ui.LocalSelectAppearance
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignPanel
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerField
import io.nahhasio.client.ui.ViewerFieldStyle
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon

@Composable
internal fun ConnectionScreen(
    viewModel: ConnectionViewModel,
    onReturnToLogin: (() -> Unit)? = null,
    onOpenVideo: (() -> Unit)? = null,
    onContinue: (SavedLibrary) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val p = Design.current.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas).imePadding()) {
        val viewportHeight = maxHeight
        LibraryAccessBackdrop(Modifier.matchParentSize())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)
                .padding(start = 20.dp, end = 20.dp, top = 60.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            DesignPanel(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                if (onReturnToLogin != null) {
                    DesignAction(
                        "العودة إلى تسجيل الدخول",
                        {
                            viewModel.back()
                            onReturnToLogin()
                        },
                        tone = ActionTone.Ghost, size = ActionSize.Small, icon = ViewerGlyph.Back,
                        enabled = !state.showAddForm || !state.busy,
                    )
                }
                Text(
                    when {
                        onReturnToLogin != null -> "تغيير الخادم"
                        state.libraries?.servers?.isEmpty() == true -> "أضف مكتبتك"
                        else -> "اختر مكتبتك"
                    },
                    Modifier.semantics { heading() },
                    color = p.ink, style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    when {
                        state.libraries?.servers?.isEmpty() == true -> "أدخل عنوان خادم نحّاسيو للاتصال بمكتبتك."
                        else -> "اختر مكتبة محفوظة أو أضف خادمًا جديدًا."
                    },
                    color = p.muted, style = MaterialTheme.typography.bodyMedium,
                )
                val savedLibraries = state.libraries?.servers.orEmpty()
                if (savedLibraries.isNotEmpty() && savedLibraries.size < Libraries.limit) {
                    DesignAction(
                        if (state.adding) "إخفاء نموذج إضافة مكتبة" else "أضف مكتبة",
                        { if (state.adding) viewModel.back() else viewModel.add() },
                        tone = ActionTone.Outline, enabled = !state.busy, icon = ViewerGlyph.Server,
                    )
                }
                if (state.showAddForm) AddLibrary(state, viewModel)
                if (savedLibraries.isNotEmpty()) LibraryPicker(state, viewModel, onContinue)
                if (state.busy) {
                    Text(
                        if (state.libraries == null) "جارٍ تحميل الاتصالات…" else "جارٍ التحقق من الاتصال…",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = p.muted, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (state.storageError) {
                    Text(
                        "تعذّر قراءة الاتصالات المحفوظة أو تحديثها على هذا الجهاز.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = p.error, style = MaterialTheme.typography.bodyMedium,
                    )
                    DesignAction("إعادة تحميل الاتصالات", viewModel::reload, tone = ActionTone.Outline)
                }
                if (onOpenVideo != null) {
                    DesignAction("فتح فيديو من الجهاز", onOpenVideo, tone = ActionTone.Ghost, size = ActionSize.Small)
                }
            }
        }
        LibraryAccessThemeButton(Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}

@Composable
internal fun LibraryAccessThemeButton(modifier: Modifier = Modifier) {
    val current = AppearanceTheme.current(Design.current.settings)
    val selectTheme = LocalSelectAppearance.current
    val next = when (current) {
        AppearanceTheme.Phantom -> AppearanceTheme.Light
        AppearanceTheme.Light -> AppearanceTheme.Dark
        AppearanceTheme.Dark -> AppearanceTheme.Phantom
    }
    DesignAction(
        when (next) {
            AppearanceTheme.Phantom -> "التبديل إلى سمة فانتوم"
            AppearanceTheme.Light -> "التبديل إلى السمة الفاتحة"
            AppearanceTheme.Dark -> "التبديل إلى السمة الداكنة"
        },
        { selectTheme(next) }, modifier, tone = ActionTone.Outline, size = ActionSize.Small,
        icon = ViewerGlyph.Artwork, iconOnly = true,
    )
}

@Composable
private fun LibraryPicker(
    state: ConnectionState,
    viewModel: ConnectionViewModel,
    onContinue: (SavedLibrary) -> Unit,
) {
    val libraries = state.libraries ?: return
    val p = Design.current.colors
    var removing by remember { mutableStateOf<SavedLibrary?>(null) }
    for (library in libraries.servers) {
        val selected = library.origin == libraries.selected
        val result = state.result.takeIf { !state.adding && state.checkedOrigin == library.origin }
        DesignPanel(Modifier.fillMaxWidth()) {
            Text("⁨${library.name}⁩", color = p.ink, style = MaterialTheme.typography.titleMedium)
            Text("⁦${library.origin}⁩", color = p.muted, style = MaterialTheme.typography.bodySmall)
            if (result is ProbeResult.Found) {
                Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ViewerIcon(ViewerGlyph.Check, p.ink, Modifier.size(16.dp))
                    Text("الخادم جاهز · ⁦v${result.server.version}⁩", color = p.muted,
                        style = MaterialTheme.typography.bodySmall)
                }
            } else if (result != null) {
                ConnectionResult(result)
            }
            if (selected && result is ProbeResult.Found) {
                if (library.serverId != null) {
                    DesignAction(
                        "متابعة إلى تسجيل الدخول", { onContinue(library) }, Modifier.fillMaxWidth(),
                        enabled = !state.busy, icon = ViewerGlyph.Forward,
                    )
                } else {
                    Text(
                        if (result.server.serverId != null) "أعد فحص الاتصال لحفظ هوية المكتبة."
                        else "يلزم إصدار خادم يعرّف هوية المكتبة لتسجيل الدخول.",
                        color = p.muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignAction(
                    if (selected) "إعادة فحص الاتصال" else "اختيار المكتبة",
                    { viewModel.select(library.origin) }, tone = ActionTone.Outline, size = ActionSize.Small,
                    enabled = !state.busy && !state.adding,
                )
                DesignAction("إزالة", { removing = library }, tone = ActionTone.Ghost, size = ActionSize.Small,
                    enabled = !state.busy && !state.adding)
            }
        }
    }
    if (libraries.servers.size >= Libraries.limit) {
        Text("يمكن حفظ ثماني مكتبات. أزل اتصالًا قديمًا لإضافة مكتبة أخرى.", color = p.muted)
    }

    removing?.let { library ->
        ViewerConfirmation(
            "إزالة الاتصال؟", "إزالة الاتصال", ViewerGlyph.Server, state.busy,
            dismiss = { removing = null },
            confirm = {
                removing = null
                viewModel.remove(library.origin)
            },
        ) {
            Text("سيُزال اتصال «⁨${library.name}⁩» من هذا الجهاز.")
        }
    }
}

@Composable
private fun AddLibrary(state: ConnectionState, viewModel: ConnectionViewModel) {
    val p = Design.current.colors
    var showCertificate by remember { mutableStateOf(state.homeTrust != null) }
    ViewerField(
        state.address, viewModel::changeAddress, Modifier.fillMaxWidth(),
        label = "عنوان الخادم", placeholder = "⁦https://nahhasio.home⁩", enabled = !state.busy,
        style = ViewerFieldStyle.SignIn, direction = TextDirection.Ltr,
        error = when (state.addressError) {
            AddressError.Invalid -> "أدخل عنوان HTTPS دون مسار، أو استخدم عنوانًا محليًا."
            AddressError.Saved -> "هذا العنوان محفوظ. اختره من قائمة المكتبات."
            null -> null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (state.address.isNotBlank()) viewModel.check() }),
    )
    if (state.addressError == null) {
        Text("مثال لاتصال محلي: ⁦http://127.0.0.1:23103⁩", color = p.muted, style = MaterialTheme.typography.bodySmall)
    }
    DesignAction(
        if (showCertificate) "إخفاء شهادة الخادم المنزلي" else "شهادة خادم منزلي (اختياري)",
        {
            showCertificate = !showCertificate
            if (!showCertificate) viewModel.changeCertificate(HomeCertificate("", ""))
        },
        tone = ActionTone.Ghost, size = ActionSize.Small, enabled = !state.busy,
    )
    if (showCertificate) {
        ViewerField(
            state.certificate.certificate,
            { viewModel.changeCertificate(state.certificate.copy(certificate = it)) },
            Modifier.fillMaxWidth(), label = "شهادة الجذر العامة (PEM)", enabled = !state.busy,
            style = ViewerFieldStyle.SignIn, direction = TextDirection.Ltr, singleLine = false, minLines = 3, maxLines = 4,
        )
        ViewerField(
            state.certificate.fingerprint,
            { viewModel.changeCertificate(state.certificate.copy(fingerprint = it)) },
            Modifier.fillMaxWidth(), label = "بصمة شهادة الجذر SHA-256", enabled = !state.busy,
            style = ViewerFieldStyle.SignIn, direction = TextDirection.Ltr,
        )
        Text(
            "انقل الشهادة العامة وبصمتها من جهاز الخادم مباشرةً. لا تُدخل أي مفتاح خاص.",
            color = p.muted, style = MaterialTheme.typography.bodySmall,
        )
    }
    state.result?.let { ConnectionResult(it) }
    if (state.result is ProbeResult.Found) {
        DesignAction(
            "حفظ واختيار المكتبة", viewModel::save, Modifier.fillMaxWidth(),
            enabled = !state.busy && !state.storageError, icon = ViewerGlyph.Check,
        )
    } else {
        DesignAction(
            "اختبار الاتصال", viewModel::check, Modifier.fillMaxWidth(),
            enabled = !state.busy && state.address.isNotBlank(), icon = ViewerGlyph.Server,
        )
    }
}

@Composable
private fun ConnectionResult(result: ProbeResult) {
    val p = Design.current.colors
    DesignPanel(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        if (result is ProbeResult.Found) {
            Text("الخادم جاهز للاتصال", color = p.ink, style = MaterialTheme.typography.titleSmall)
        }
        Text(
            when (result) {
                is ProbeResult.Found -> "⁨${result.server.name}⁩ · ⁦v${result.server.version}⁩"
                ProbeResult.NotNahhasio -> "لم يُعرّف هذا العنوان عن خادم نحاسيو."
                ProbeResult.UnsupportedApi -> "إصدار واجهة الخادم غير مدعوم."
                ProbeResult.Unavailable -> "تعذّر الوصول إلى الخادم. تحقّق من العنوان والاتصال."
                ProbeResult.CertificateRejected -> "تعذّر التحقق من شهادة الخادم. افحص اسم الخادم وشهادة الجذر وبصمتها."
                ProbeResult.IdentityChanged -> "هوية الخادم لا تطابق المكتبة المعروفة."
            },
            color = if (result is ProbeResult.Found) p.muted else p.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
