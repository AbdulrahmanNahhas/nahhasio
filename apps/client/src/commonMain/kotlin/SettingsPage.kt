package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*
import kotlinx.coroutines.launch

internal enum class ServerSettingsPage(val title: String, val description: String, val glyph: ViewerGlyph) {
    Health("صحة الخادم", "معلومات الخادم وفحوصات التهيئة والإصدارات.", ViewerGlyph.Server),
    Jobs("المهام والصيانة", "تابع المهام الجارية وسجل الوسائط والنسخ الاحتياطية.", ViewerGlyph.Clock),
    Family("حسابات العائلة", "اختر حسابًا لمراجعة ملفه وصلاحياته وجلساته.", ViewerGlyph.People),
    Restrictions("قيود المشاهدة", "راجع الوصول إلى مكتبة العائلة وعدّله لكل حساب.", ViewerGlyph.Lock),
    Devices("الأجهزة المتصلة", "راجع الأجهزة المسجّلة وآخر نشاطها، وألغِ تفويض الأجهزة غير المعروفة.", ViewerGlyph.Link),
    Providers("المزوّدون والمفاتيح", "اختبر مصادر البيانات والصور وأدر مفاتيحها.", ViewerGlyph.Artwork),
    Addons("إضافات التورنت", "أدر مصادر المشاهدة المشتركة ورتّبها.", ViewerGlyph.Download),
}

internal fun settingsServerPages(isAdmin: Boolean, offline: Boolean): List<ServerSettingsPage> =
    if (isAdmin && !offline) ServerSettingsPage.entries else emptyList()

@Composable
internal fun SettingsPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val serverPages = settingsServerPages(state.viewerIsAdmin, state.offlineOnly)
    val leaf = (state.route as? ViewerRoute.Settings)?.adminPage?.takeIf { it in serverPages }
    val wide = layout.width >= 720.dp && serverPages.isNotEmpty()
    val p = Design.current.colors
    var passwordOpen by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var dirty by remember(leaf) { mutableStateOf(false) }
    var leaveDraft by remember(leaf) { mutableStateOf<(() -> Unit)?>(null) }
    var compactMenu by remember { mutableStateOf(false) }
    fun leave(action: () -> Unit) {
        if (dirty) leaveDraft = action else action()
    }
    fun select(page: ServerSettingsPage?) {
        if (leaf == page) compactMenu = false
        else leave {
            compactMenu = false
            model.openSettings(page)
        }
    }
    val exit = { leave { model.back() } }
    val sections: @Composable ColumnScope.() -> Unit = {
        SettingsNavItem("عام", ViewerGlyph.Settings, leaf == null) { select(null) }
        SettingsNavGroup("الخادم", listOf(ServerSettingsPage.Health, ServerSettingsPage.Jobs), leaf, ::select)
        SettingsNavGroup("الوصول", listOf(ServerSettingsPage.Family, ServerSettingsPage.Restrictions, ServerSettingsPage.Devices),
            leaf, ::select)
        SettingsNavGroup("المصادر", listOf(ServerSettingsPage.Providers, ServerSettingsPage.Addons), leaf, ::select)
    }
    val content: @Composable () -> Unit = {
        if (leaf == null) {
            ViewerPageHeading("عام", "حسابك، ومظهر التطبيق، والاتصال بالمكتبة.", ViewerGlyph.Settings)
            if (state.viewerIsAdmin) WorkButton("إدارة الفهرس", ViewerGlyph.Browse,
                { model.navigate(ViewerDestination.Admin) })
            SettingsColumns(
                main = {
                    SettingsAccount(state, model, decodeImage, passwordOpen, onPassword = {
                        model.beginAccountEdit()
                        passwordOpen = true
                    }, onSignOut = { signingOut = true })
                    SettingsAppearance()
                },
                side = { ServerConnection(state, model) },
            )
        } else {
            ViewerPageHeading(leaf.title, leaf.description, leaf.glyph)
            val api = model.settingsAdminApi()
            if (api == null) Status("يلزم اتصال بحساب مدير الخادم.", error = true)
            else key(api, leaf) { AdminSettingsContent(leaf, api, model, decodeImage, onDraft = { dirty = it }) }
        }
    }
    val latestContent by rememberUpdatedState(content)
    val pageContent = remember { movableContentOf { latestContent() } }
    val escape = Modifier.onPreviewKeyEvent {
        if (it.key != Key.Escape || it.type != KeyEventType.KeyDown || passwordOpen || signingOut || leaveDraft != null) false
        else {
            if (compactMenu && !wide) compactMenu = false else exit()
            true
        }
    }
    val scroll = key(leaf) { rememberScrollState() }
    if (wide) {
        Row(Modifier.fillMaxSize().then(escape)) {
            Column(
                Modifier.width(248.dp).fillMaxHeight().background(p.panel).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                SettingsHeader(exit)
                ViewerDivider(color = p.line)
                sections()
            }
            Box(Modifier.fillMaxHeight().width(1.dp).background(p.line))
            Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 1360.dp).fillMaxWidth().padding(horizontal = layout.gutter, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)) { pageContent() }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().then(escape)) {
            Row(Modifier.fillMaxWidth().background(p.panel).padding(horizontal = layout.gutter, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                SettingsHeader { if (compactMenu) compactMenu = false else exit() }
                if (serverPages.isNotEmpty()) DesignAction("صفحات الإعدادات", { compactMenu = !compactMenu },
                    tone = ActionTone.Outline, size = ActionSize.Small, icon = if (compactMenu) ViewerGlyph.Close else ViewerGlyph.More,
                    selected = compactMenu, iconOnly = layout.width < 400.dp)
            }
            ViewerDivider(color = p.line)
            Column(
                (if (compactMenu) Modifier.height(0.dp).clipToBounds() else Modifier.weight(1f))
                    .fillMaxWidth().verticalScroll(scroll).padding(layout.gutter),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { pageContent() }
            if (compactMenu) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(layout.gutter), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    sections()
                }
            }
        }
    }
    leaveDraft?.let { action ->
        ViewerConfirmation("تجاهل التغييرات؟", "تجاهل ومغادرة", ViewerGlyph.Close, false,
            dismiss = { leaveDraft = null }, confirm = { leaveDraft = null; action() }) {
            Text("ستُفقد التغييرات التي لم تُحفظ.")
        }
    }
    if (passwordOpen) {
        PasswordDialog(state, model, dismiss = { passwordOpen = false })
        LaunchedEffect(state.accountNotice) {
            if (state.accountNotice == passwordChangedNotice) passwordOpen = false
        }
    }
    if (signingOut) ViewerConfirmation("تسجيل الخروج؟", "تسجيل الخروج", ViewerGlyph.Back, state.busy,
        dismiss = { signingOut = false }, confirm = { signingOut = false; model.logout() }) {
        Text("يمكنك تسجيل الدخول مجددًا أو اختيار مكتبة أخرى.")
    }
}

@Composable
private fun SettingsHeader(exit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DesignAction("الخروج من الإعدادات", exit, tone = ActionTone.Ghost,
            size = ActionSize.Small, icon = ViewerGlyph.Back, iconOnly = true)
        Text("الإعدادات", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SettingsNavGroup(
    title: String, pages: List<ServerSettingsPage>, active: ServerSettingsPage?, select: (ServerSettingsPage) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, Modifier.padding(start = 16.dp, bottom = 3.dp).semantics { heading() },
            color = Design.current.colors.muted, style = MaterialTheme.typography.labelLarge)
        for (page in pages) SettingsNavItem(page.title, page.glyph, page == active) { select(page) }
    }
}

@Composable
private fun SettingsNavItem(title: String, glyph: ViewerGlyph, selected: Boolean, open: () -> Unit) {
    DesignAction(title, open, Modifier.fillMaxWidth(), tone = ActionTone.Ghost, size = ActionSize.Medium,
        selected = selected, icon = glyph, startAligned = true)
}

@Composable
private fun SettingsAccount(
    state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    passwordOpen: Boolean, onPassword: () -> Unit, onSignOut: () -> Unit,
) {
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        AccountSectionTitle("حسابي", ViewerGlyph.Account)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountAvatar(state.ownProfile?.avatarKey, model, decodeImage, Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.ownProfile?.name ?: state.viewerName ?: "حسابي", style = MaterialTheme.typography.titleMedium)
                state.ownProfile?.email?.let { SettingsHint("⁦$it⁩") }
            }
            if (state.viewerIsAdmin) DesignBadge("مدير")
        }
        ViewerDivider(color = Design.current.colors.line)
        SettingsActions {
            WorkButton("الملف الشخصي", ViewerGlyph.Account, { model.navigate(ViewerDestination.Profile) }, compact = true)
            WorkButton("كلمة المرور", ViewerGlyph.Lock, onPassword, enabled = !state.busy, compact = true)
        }
        if (model.canRememberSession) DesignAction("تبديل الحساب", model::switchAccount, tone = ActionTone.Outline,
            size = ActionSize.Small, icon = ViewerGlyph.Account, enabled = !state.busy)
        DesignAction("تسجيل الخروج", onSignOut, tone = ActionTone.Ghost,
            size = ActionSize.Small, icon = ViewerGlyph.Back, enabled = !state.busy)
        if (!passwordOpen && (state.error != null || state.busy)) AccountStatus(state, model::refreshOwnProfile)
    }
}

@Composable
private fun ServerConnection(state: ViewerState, model: ViewerViewModel) {
    var checking by remember(state.library) { mutableStateOf(false) }
    var elapsed by remember(state.library) { mutableStateOf<Long?>(null) }
    var error by remember(state.library) { mutableStateOf<ViewerError?>(null) }
    var details by remember(state.library) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ViewerPagePanel(Modifier.fillMaxWidth()) {
        AccountSectionTitle("اتصال المكتبة", ViewerGlyph.Server)
        val server = state.serverInfo
        Text(server?.name ?: state.library?.name ?: "المكتبة", style = MaterialTheme.typography.titleMedium)
        state.library?.origin?.let { SettingsHint("⁦$it⁩") }
        val secure = state.library?.trust != null || state.library?.origin?.startsWith("https://") == true
        DesignBadge(when {
            state.offlineOnly -> "وضع عدم الاتصال"
            secure -> "اتصال آمن عبر HTTPS"
            else -> "اتصال محلي"
        })
        SettingsActions {
            DesignAction("فحص الاتصال", {
                checking = true
                elapsed = null
                error = null
                scope.launch {
                    try {
                        elapsed = model.checkSettingsConnection()
                    } catch (failure: ViewerException) {
                        error = failure.reason
                    } finally {
                        checking = false
                    }
                }
            }, tone = ActionTone.Outline, size = ActionSize.Small, icon = ViewerGlyph.Check,
                enabled = !state.busy && !state.offlineOnly, loading = checking)
            WorkButton("تغيير المكتبة", ViewerGlyph.Server, model::switchLibrary, enabled = !state.busy && !checking, compact = true)
        }
        elapsed?.let { Status("تمّ التحقق من الخادم · ⁦$it⁩ ملّي ثانية") }
        error?.let { Status(it.message, error = true) }
        ViewerDivider(color = Design.current.colors.line)
        SettingsActions(horizontalGap = 20.dp) {
            SettingsValue("إصدار التطبيق", "⁦$clientBuildVersion⁩")
            SettingsValue("إصدار الخادم", server?.let { "⁦${it.version}⁩" } ?: "غير متاح")
            if (server != null) SettingsValue("واجهة الخادم", "⁦${server.apiVersion}⁩")
        }
        val capabilities = server?.capabilities
        if (capabilities != null) {
            DesignAction("إمكانات الخادم", { details = !details }, tone = ActionTone.Ghost,
                size = ActionSize.Small, icon = ViewerGlyph.Info, selected = details)
            if (details) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsCapability("ملفات الوسائط", capabilities.storedMedia)
                    SettingsCapability("تذكّر الحسابات", capabilities.rememberedAccounts)
                    SettingsCapability("تشغيل التورنت", capabilities.torrentPlayback)
                }
            }
        }
    }
}

@Composable
private fun SettingsCapability(label: String, enabled: Boolean?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        DesignBadge(when (enabled) {
            true -> "متاح"
            false -> "غير متاح"
            null -> "لم يُبلّغ الخادم"
        })
    }
}

@Composable
internal fun SettingsColumns(main: @Composable () -> Unit, side: @Composable () -> Unit) {
    val latestMain by rememberUpdatedState(main)
    val latestSide by rememberUpdatedState(side)
    val mainPane = remember { movableContentOf { latestMain() } }
    val sidePane = remember { movableContentOf { latestSide() } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 740.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(14.dp)) { mainPane() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { sidePane() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                mainPane()
                sidePane()
            }
        }
    }
}

@Composable
internal fun SettingsActions(horizontalGap: Dp = 8.dp, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(horizontalGap),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun SettingsHint(text: String) {
    Text(text, color = Design.current.colors.muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun SettingsValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Design.current.colors.muted, style = MaterialTheme.typography.labelLarge)
        if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
