package io.nahhasio.client

import io.nahhasio.client.ui.AppearancePreview
import io.nahhasio.client.ui.AppearanceTheme
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignCheck
import io.nahhasio.client.ui.LocalReduceMotion
import io.nahhasio.client.ui.LocalSelectAppearance
import io.nahhasio.client.ui.ViewerField
import io.nahhasio.client.ui.ViewerConfirmation
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerPagePanel
import io.nahhasio.client.ui.ViewerPanelDialog
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import io.nahhasio.client.ui.DesignBadge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.ProfileUpdate
import io.nahhasio.client.api.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsAppearance() {
    val design = Design.current
    val current = AppearanceTheme.current(design.settings)
    val selectAppearance = LocalSelectAppearance.current
    val changeMotion = LocalReduceMotion.current
    val themes = listOf(AppearanceTheme.Light, AppearanceTheme.Dark, AppearanceTheme.Phantom)
    var previous by remember { mutableStateOf<AppearanceTheme?>(null) }
    fun change(theme: AppearanceTheme) {
        if (theme != current) {
            previous = current
            selectAppearance(theme)
        }
    }

    ViewerPagePanel(Modifier.fillMaxWidth()) {
        AccountSectionTitle("مظهر التطبيق", ViewerGlyph.Artwork)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val threeAcross = maxWidth >= 400.dp
            if (threeAcross) {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (theme in themes) {
                        AppearancePreview(theme, theme == current, { change(theme) }, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (theme in themes) {
                        AppearancePreview(theme, theme == current, { change(theme) }, Modifier.fillMaxWidth(), compact = true)
                    }
                }
            }
        }
        previous?.let { theme ->
            WorkButton("تراجع عن تغيير السمة", ViewerGlyph.Reset, {
                selectAppearance(theme)
                previous = null
            }, compact = true)
        }
        ViewerDivider(color = design.colors.line)
        LocalUiScale.current?.let { (scale, setScale) ->
            AccountSectionTitle("حجم الواجهة", ViewerGlyph.Artwork)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignAction("تلقائي", { setScale(0) }, tone = ActionTone.Outline,
                    size = ActionSize.Small, selected = scale == 0)
                desktopUiScales.forEach { option ->
                    DesignAction("⁦$option%⁩", { setScale(option) }, tone = ActionTone.Outline,
                        size = ActionSize.Small, selected = scale == option)
                }
            }
            ViewerDivider(color = design.colors.line)
        }
        DesignCheck("تقليل الحركة", design.settings.reducedMotion, changeMotion, switch = true)
        SettingsHint("يخفّف حركات الواجهة ويوقف التنقّل التلقائي بين الأعمال المميّزة.")
    }
}

@Composable
internal fun ProfilePage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val route = state.route as? ViewerRoute.Detail
    val id = route?.id ?: state.viewerAccountId
    val owner = id != null && id.equals(state.viewerAccountId, ignoreCase = true)
    val public = state.publicProfile?.takeIf { it.id.equals(id, ignoreCase = true) }
    val account = state.ownProfile.takeIf { owner }
    var editing by remember(id) { mutableStateOf(false) }
    var editingAvatar by remember(id) { mutableStateOf(false) }
    var watchEntry by remember(id) { mutableStateOf<ProfileEntry?>(null) }
    watchEntry?.let { PersonalWatchEditor(it, state, model) { watchEntry = null } }
    val activity = state.profileActivity.takeIf { owner }
    val editProfile: ((Boolean) -> Unit)? = if (account == null) null else { avatar ->
        if (!state.busy) {
            model.beginAccountEdit()
            editingAvatar = avatar
            editing = true
        }
    }
    val back = { if (state.canGoBack) model.back() else model.navigate(ViewerDestination.Library) }
    DiscoveryGrid(layout, grid, columns = 1) {
        fullWidth("profile-header") {
            ProfileHero(
                account?.name ?: public?.name ?: state.viewerName.orEmpty().takeIf { owner }.orEmpty(),
                account?.bio ?: public?.bio.orEmpty(), account?.avatarKey ?: public?.avatarKey,
                public?.joinedAt, activity?.recent?.firstNotNullOfOrNull { it.artworkId },
                model, decodeImage, back,
                edit = editProfile?.let { { it(false) } },
                changeAvatar = editProfile?.let { { it(true) } },
            )
        }
        if (activity != null) {
            fullWidth("profile-totals") { ProfileActivityTotals(activity, layout.narrow) }
            fullWidth("profile-dashboard") {
                ProfileViewingDashboard(activity, layout, model, decodeImage, enabled = !state.busy) { watchEntry = it }
            }
        }
        if (!editing && watchEntry == null) fullWidth("profile-status") { AccountStatus(state, model::retryDiscovery) }
    }
    if (editing && account != null) {
        ProfileEditDialog(account, state, model, decodeImage, editingAvatar = editingAvatar) { editing = false }
        LaunchedEffect(state.accountNotice) { if (state.accountNotice == profileSavedNotice) editing = false }
    }
}

internal const val profileSavedNotice = "حُفظ الملف الشخصي."
internal const val passwordChangedNotice = "تغيّرت كلمة المرور وأُنهيت الجلسات الأخرى."

@Composable
private fun ProfileEditDialog(
    account: User, state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    editingAvatar: Boolean, dismiss: () -> Unit,
) {
    var name by remember(account.updatedAt) { mutableStateOf(account.name) }
    var bio by remember(account.updatedAt) { mutableStateOf(account.bio) }
    var avatar by remember(account.updatedAt) { mutableStateOf(ProfileUpdate.AvatarKey.entries.firstOrNull { it.value == account.avatarKey }) }
    var choosingAvatar by remember { mutableStateOf(editingAvatar) }
    val nameFocus = remember { FocusRequester() }
    val applyAvatar: () -> Unit = {
        if (editingAvatar) {
            avatar?.let { model.saveOwnProfile(name, bio, it, account.updatedAt) }
        } else choosingAvatar = false
    }
    ViewerPanelDialog({ if (!state.mutating) { if (choosingAvatar && !editingAvatar) choosingAvatar = false else dismiss() } },
        Modifier.widthIn(max = 620.dp).fillMaxWidth(.94f)) {
        if (choosingAvatar) {
            AvatarGallery(avatar, state.busy, { avatar = it }, {
                if (editingAvatar) dismiss() else choosingAvatar = false
            }, if (editingAvatar) "حفظ الصورة" else "استخدام الصورة", applyAvatar,
                canApply = avatar != null && (!editingAvatar || avatar?.value != account.avatarKey), model, decodeImage)
            if (state.error == ViewerError.AccountConflict) {
                WorkButton("تحميل البيانات الحالية", ViewerGlyph.Reset, model::refreshOwnProfile, enabled = !state.busy)
            }
            state.error?.let { Status(it.message, error = true) }
            return@ViewerPanelDialog
        }
        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountSectionTitle("تعديل الملف الشخصي", ViewerGlyph.Settings)
            ViewerField(name, { name = it.take(80) }, Modifier.fillMaxWidth().focusRequester(nameFocus),
                enabled = !state.busy, label = "الاسم", singleLine = true)
            ViewerField(bio, { bio = it.take(500) }, Modifier.fillMaxWidth(),
                enabled = !state.busy, label = "نبذة", singleLine = false, minLines = 2, maxLines = 4)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountAvatar(avatar?.value, model, decodeImage, Modifier.size(52.dp))
                WorkButton("اختيار صورة رمزية", ViewerGlyph.Artwork,
                    { choosingAvatar = true }, enabled = !state.busy)
            }
            if (state.error == ViewerError.AccountConflict) {
                WorkButton("تحميل البيانات الحالية", ViewerGlyph.Reset, model::refreshOwnProfile, enabled = !state.busy)
            }
            state.error?.let { Status(it.message, error = true) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkButton("حفظ التغييرات", ViewerGlyph.Check, {
                    avatar?.let { model.saveOwnProfile(name, bio, it, account.updatedAt) }
                }, enabled = !state.busy && name.isNotBlank() && avatar != null &&
                    (name.trim() != account.name || bio.trim() != account.bio || avatar?.value != account.avatarKey), primary = true)
                WorkButton("إلغاء", ViewerGlyph.Close, dismiss, enabled = !state.busy)
            }
        }
        LaunchedEffect(Unit) { if (!editingAvatar) nameFocus.requestFocus() }
    }
}

private val profileAvatars = ProfileUpdate.AvatarKey.entries

@Composable
private fun ColumnScope.AvatarGallery(
    avatar: ProfileUpdate.AvatarKey?, busy: Boolean, choose: (ProfileUpdate.AvatarKey) -> Unit, back: () -> Unit,
    applyLabel: String, apply: () -> Unit, canApply: Boolean, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?,
) {
    AccountSectionTitle("اختيار صورة رمزية", ViewerGlyph.Artwork)
    DesignBadge("⁦${profileAvatars.size}⁩ صورة")
    LazyVerticalGrid(GridCells.Adaptive(74.dp), Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 380.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(profileAvatars, key = { it.value }) { choice ->
            val chosen = avatar == choice
            Surface(
                onClick = { choose(choice) }, modifier = Modifier.aspectRatio(1f).semantics {
                    contentDescription = "صورة رمزية ⁦${choice.ordinal + 1}⁩"
                    selected = chosen
                }, enabled = !busy, shape = CircleShape,
                border = BorderStroke(2.dp, if (chosen) Design.current.colors.accent else viewerLine),
            ) {
                AccountAvatar(choice.value, model, decode, Modifier.padding(4.dp))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WorkButton(applyLabel, ViewerGlyph.Check, apply, enabled = !busy && canApply, primary = true)
        WorkButton("رجوع", ViewerGlyph.Back, back, enabled = !busy)
    }
}

@Composable
internal fun PasswordDialog(state: ViewerState, model: ViewerViewModel, dismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    ViewerPanelDialog({ if (!state.busy) dismiss() }, Modifier.widthIn(max = 480.dp).fillMaxWidth(.94f)) {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountSectionTitle("تغيير كلمة المرور", ViewerGlyph.Lock)
            Text("سيُنهي الخادم الجلسات الأخرى بعد التغيير.", style = MaterialTheme.typography.bodyMedium)
            PasswordField("كلمة المرور الحالية", current, { current = it }, !state.busy, Modifier.focusRequester(focus))
            PasswordField("كلمة المرور الجديدة", next, { next = it }, !state.busy)
            PasswordField("تأكيد كلمة المرور الجديدة", confirmation, { confirmation = it }, !state.busy)
            if (confirmation.isNotEmpty() && confirmation != next) Status("كلمتا المرور الجديدتان غير متطابقتين.", error = true)
            state.error?.let { Status(it.message, error = true) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkButton("تغيير كلمة المرور", ViewerGlyph.Check, {
                    model.changePassword(current, next)
                    current = ""; next = ""; confirmation = ""
                }, enabled = !state.busy && current.isNotBlank() && next.length >= 6 && next == confirmation, primary = true)
                WorkButton("إلغاء", ViewerGlyph.Close, dismiss, enabled = !state.busy)
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
private fun PasswordField(label: String, value: String, change: (String) -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    ViewerField(value, { change(it.take(128)) }, modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        label = label, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

@Composable
internal fun AccountSectionTitle(title: String, glyph: ViewerGlyph) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ViewerIcon(glyph, MaterialTheme.colorScheme.primary)
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun AccountAvatar(key: String?, model: ViewerViewModel, decode: (ByteArray) -> ImageBitmap?, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, key) {
        value = null
        if (key != null) {
            val bytes = try { model.avatar(key) } catch (_: ViewerException) { null }
            if (bytes != null) value = withContext(Dispatchers.Default) { decode(bytes) }
        }
    }
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            val bitmap = image
            if (bitmap == null) ViewerIcon(when (key) {
                "nahhasio-library.svg" -> ViewerGlyph.Book
                "nahhasio-orbit.svg" -> ViewerGlyph.Orbit
                else -> ViewerGlyph.Account
            }, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.size(28.dp))
            else Image(bitmap, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun AccountStatus(state: ViewerState, retry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.busy) Status("جارٍ تحميل بيانات الحساب…")
        state.accountNotice?.let { Status(it) }
        state.error?.let {
            Status(it.message, error = true)
            WorkButton("إعادة المحاولة", ViewerGlyph.Reset, retry, enabled = !state.busy)
        }
    }
}
