package io.nahhasio.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RememberedAccountPicker(
    state: ViewerState, library: SavedLibrary, brand: ImageBitmap?, model: ViewerViewModel,
    accounts: List<RememberedAccount>?, addAccount: () -> Unit,
) {
    val p = Design.current.colors
    var managing by remember(library) { mutableStateOf(false) }
    var removing by remember(library) { mutableStateOf<RememberedAccount?>(null) }
    val firstAccount = remember { FocusRequester() }
    val waiting = accounts == null || state.busy && state.autoSignIn
    val hasAccounts = !accounts.isNullOrEmpty()
    LaunchedEffect(hasAccounts, state.busy, managing, state.autoSignIn) {
        if (hasAccounts && !state.busy && !managing && !state.autoSignIn) firstAccount.requestFocus()
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas)) {
        LibraryAccessBackdrop(Modifier.matchParentSize())
        val viewportHeight = maxHeight
        val avatarSize = if (maxWidth < 480.dp || viewportHeight < 560.dp) 72.dp else 104.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)
                .padding(start = 16.dp, end = 16.dp, top = 72.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            if (brand != null) Image(brand, null, Modifier.size(58.dp))
            Text(if (managing) "إدارة الحسابات المحفوظة" else "من يشاهد؟", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            Text("⁨${library.name}⁩", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            if (waiting || state.busy) {
                CircularProgressIndicator(Modifier.size(28.dp), color = p.accent)
                Text(if (accounts == null) "جارٍ تحميل الحسابات…" else "جارٍ الاتصال بالمكتبة…",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (!waiting && hasAccounts) FlowRow(
                Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                accounts.orEmpty().forEachIndexed { index, account ->
                    val name = account.name ?: if (accounts.size == 1) "الحساب المحفوظ" else "الحساب ${index + 1}"
                    val action = if (managing) ({ removing = account }) else ({ model.resumeRemembered(account.id) })
                    val interaction = remember(account.id) { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    Column(
                        Modifier.width(avatarSize + 36.dp)
                            .then(if (index == 0 && !managing) Modifier.focusRequester(firstAccount) else Modifier)
                            .clip(Design.current.buttonShape())
                            .clickable(interactionSource = interaction, indication = null, enabled = !state.busy,
                                role = Role.Button, onClickLabel = if (managing) "إزالة الحساب" else "متابعة المشاهدة", onClick = action)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(avatarSize).background(p.raised, CircleShape)
                            .border(if (focused) 3.dp else 1.dp, if (focused) p.accent else p.line, CircleShape),
                            contentAlignment = Alignment.Center) {
                            val initial = account.name?.firstOrNull { it.isLetterOrDigit() }
                            if (initial == null) ViewerIcon(ViewerGlyph.Account, p.muted, Modifier.size(34.dp))
                            else Text(initial.toString(), color = p.ink, style = MaterialTheme.typography.headlineLarge)
                        }
                        Text("⁨$name⁩", color = p.ink, textAlign = TextAlign.Center, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        if (managing) Text("إزالة من الجهاز", color = p.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            state.error?.let {
                Text(it.message, Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = p.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            if (hasAccounts) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignAction(if (managing) "تم" else "إدارة الحسابات",
                    { managing = !managing }, tone = ActionTone.Outline, enabled = !state.busy)
                DesignAction("استخدام حساب آخر", addAccount, tone = ActionTone.Ghost, enabled = !state.busy)
            }
        }
        LibraryAccessThemeButton(Modifier.align(Alignment.TopStart).padding(12.dp))
        DesignAction("تغيير الخادم", model::changeLibrary, Modifier.align(Alignment.TopEnd).padding(12.dp),
            tone = ActionTone.Ghost, size = ActionSize.Small, icon = ViewerGlyph.Back, enabled = !state.busy)
    }
    removing?.let { account ->
        ViewerConfirmation("إزالة الحساب من هذا الجهاز؟", "إزالة الحساب", ViewerGlyph.Close, state.busy,
            dismiss = { removing = null }, confirm = { removing = null; model.forgetRememberedAccount(account.id) }) {
            Text("ستحتاج إلى تسجيل الدخول مرة أخرى لاستخدام هذا الحساب على الجهاز.")
        }
    }
}
