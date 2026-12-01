package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ConnectionState(
    val address: String = "",
    val checking: Boolean = false,
    val invalidAddress: Boolean = false,
    val result: ProbeResult? = null,
)

internal class ConnectionViewModel(
    private val normalize: (String) -> String?,
    private val probe: ServerProbe,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ConnectionState())
    val state = mutableState.asStateFlow()

    fun changeAddress(address: String) {
        mutableState.update { if (it.checking) it else ConnectionState(address = address.take(2048)) }
    }

    fun check() {
        val current = mutableState.value
        if (current.checking) return
        val origin = normalize(current.address)
        if (origin == null) {
            mutableState.value = current.copy(invalidAddress = true, result = null)
            return
        }

        mutableState.value = current.copy(checking = true, invalidAddress = false, result = null)
        viewModelScope.launch {
            val result = try {
                probe.check(origin)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ProbeResult.Unavailable
            }
            mutableState.update { it.copy(checking = false, result = result) }
        }
    }
}

@Composable
internal fun ConnectionScreen(viewModel: ConnectionViewModel) {
    val state by viewModel.state.collectAsState()
    val panel = Color(0xFF171717)
    val foreground = Color(0xFFFAFAFA)
    val mutedForeground = Color(0xFFA1A1A1)
    val inputFill = foreground.copy(alpha = 0.045f)
    val line = foreground.copy(alpha = 0.10f)
    val error = Color(0xFFFF6467)
    val controlShape = RoundedCornerShape(28.dp)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = darkColorScheme(
            background = Color(0xFF05090D),
            surface = panel,
            onSurface = foreground,
            error = error,
        )) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xFF05090D))
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 576.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(32.dp),
                    color = panel,
                    border = BorderStroke(1.dp, foreground.copy(alpha = 0.05f)),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("أضف مكتبتك", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "اتصل بالخادم الذي يحتفظ بأعمالك وصورك وسجل مشاهدتك.",
                                color = mutedForeground,
                                fontSize = 14.sp,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val label = "عنوان الخادم"
                            var focused by remember { mutableStateOf(false) }
                            val fieldStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = foreground,
                                textDirection = TextDirection.Ltr,
                                fontSize = 14.sp,
                            )
                            val fieldBorder = when {
                                state.invalidAddress -> error
                                focused -> Color(0xFF737373)
                                else -> foreground.copy(alpha = 0.15f)
                            }
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                BasicTextField(
                                    value = state.address,
                                    onValueChange = viewModel::changeAddress,
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                                        .semantics { contentDescription = label },
                                    enabled = !state.checking,
                                    singleLine = true,
                                    textStyle = fieldStyle,
                                    cursorBrush = SolidColor(foreground),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go,
                                    ),
                                    keyboardActions = KeyboardActions(onGo = { viewModel.check() }),
                                    decorationBox = { input ->
                                        Box(
                                            modifier = Modifier.fillMaxWidth().height(36.dp)
                                                .background(inputFill, controlShape)
                                                .border(1.dp, fieldBorder, controlShape)
                                                .padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (state.address.isEmpty()) {
                                                Text(
                                                    "https://nahhasio.home",
                                                    style = fieldStyle,
                                                    color = mutedForeground,
                                                )
                                            }
                                            input()
                                        }
                                    },
                                )
                            }
                            Text(
                                if (state.invalidAddress) "أدخل عنوان HTTPS للخادم دون مسار."
                                else "HTTPS لخادم الشبكة. للتجربة على هذا الجهاز: ⁦http://127.0.0.1:23103⁩",
                                color = if (state.invalidAddress) error else mutedForeground,
                                fontSize = 14.sp,
                            )
                        }
                        val result = state.result
                        if (result != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, line),
                            ) {
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    if (result is ProbeResult.Found) {
                                        Text("الخادم جاهز للاتصال", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    }
                                    Text(
                                        when (result) {
                                            is ProbeResult.Found ->
                                                "⁨${result.server.name}⁩ · ⁦v${result.server.version}⁩"
                                            ProbeResult.NotNahhasio -> "لم يُعرّف هذا العنوان عن خادم نحاسيو."
                                            ProbeResult.UnsupportedApi -> "إصدار واجهة الخادم غير مدعوم."
                                            ProbeResult.Unavailable -> "تعذّر الوصول إلى الخادم. تحقّق من العنوان وثقة شهادة الاتصال."
                                        },
                                        color = if (result is ProbeResult.Found) mutedForeground else error,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            modifier = Modifier.align(Alignment.End).height(36.dp),
                            onClick = viewModel::check,
                            enabled = !state.checking && state.address.isNotBlank(),
                            shape = controlShape,
                            border = BorderStroke(1.dp, line),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = foreground,
                                containerColor = inputFill,
                                disabledContentColor = mutedForeground,
                            ),
                        ) {
                            Text(
                                if (state.checking) "جارٍ التحقق من الخادم…" else "اختبار الاتصال",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}
