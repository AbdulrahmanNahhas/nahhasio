package io.nahhasio.client

import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

import androidx.compose.foundation.interaction.collectIsPressedAsState
import io.nahhasio.client.ui.ViewerDivider
import androidx.compose.ui.graphics.lerp
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind

import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerButtonMotion
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState

internal val viewerRailWidth = 80.dp

internal fun navDestinationDescription(label: String, badge: Int): String =
    if (badge > 0) "$label، ⁦$badge⁩ قيد التنزيل أو الانتظار" else label

@Composable
internal fun NavigationCountBadge(count: Int, modifier: Modifier) {
    val colors = Design.current.colors
    Box(modifier.defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
        .background(colors.accent, CircleShape).padding(horizontal = 3.dp).clearAndSetSemantics {},
        contentAlignment = Alignment.Center) {
        Text(if (count > 99) "⁦99+⁩" else count.toString(), color = colors.onAccent,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp))
    }
}
internal val LocalNavigationAvatar = compositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

@Composable
internal fun ViewerNavigation(
    state: ViewerState,
    model: ViewerViewModel,
    bottom: Boolean,
    keyboardNavigation: Boolean,
    haze: HazeState? = null,
    search: () -> Unit,
) {
    val design = Design.current
    var account by remember { mutableStateOf(false) }
    val railInteraction = remember { MutableInteractionSource() }
    val hovered by railInteraction.collectIsHoveredAsState()
    var keyboardWithin by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val expanded = !bottom && windowFocused && (hovered || (keyboardNavigation && keyboardWithin))
    val railWidth by animateDpAsState(if (expanded) 242.dp else viewerRailWidth,
        tween(if (expanded) design.motion.selection else design.motion.exit, easing = design.motion.curve))
    val labels by animateFloatAsState(if (expanded) 1f else 0f, tween(design.motion.feedback))
    val railColor by animateColorAsState(if (expanded) design.colors.panel else Color.Transparent)
    val selected = state.destination.takeIf { state.work == null }
    val queuedDownloads = state.transfer?.queuedCount ?: 0
    val home = { model.navigate(ViewerDestination.Home) }
    val browse = { model.navigate(ViewerDestination.Browse) }
    val openPage: (ViewerDestination) -> Unit = { account = false; model.navigate(it) }
    val accountButton: @Composable () -> Unit = {
        val viewer = state.viewerName.orEmpty()
        Box {
            NavButton(viewer.ifBlank { "الحساب" }, ViewerGlyph.Account, account, { account = !account },
                rail = !bottom, labels = labels, avatar = true)
            ViewerAccountMenu(account, viewer, { account = false }, openPage,
                logout = { account = false; model.logout() }, isAdmin = state.viewerIsAdmin,
                switchAccount = (model::switchAccount).takeIf { model.canRememberSession })
        }
    }
    if (bottom) {
        FloatingViewerBar(
            selected = selected, queuedDownloads = queuedDownloads,
            home = home, browse = browse, search = search, openPage = openPage,
            viewer = state.viewerName.orEmpty(), accountOpen = account,
            toggleAccount = { account = !account }, dismissAccount = { account = false },
            logout = { account = false; model.logout() },
            haze = haze,
            keyboardNavigation = keyboardNavigation,
            isAdmin = state.viewerIsAdmin,
            switchAccount = (model::switchAccount).takeIf { model.canRememberSession },
        )
    } else {
        CompositionLocalProvider(LocalViewerKeyboardNavigation provides keyboardNavigation) {
            Row(Modifier.width(railWidth + 1.dp).fillMaxHeight().clipToBounds()
                .hoverable(railInteraction).onFocusChanged { keyboardWithin = it.hasFocus }.focusGroup()) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(railColor)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (page in viewerRailDestinations) {
                            val active = page == selected || (page == ViewerDestination.Library &&
                                selected in ViewerDestination.Library.childDestinations())
                            val action = when {
                                page.upcoming -> null
                                page == ViewerDestination.Search -> search
                                else -> { { openPage(page) } }
                            }
                            NavButton(page.label, page.glyph, active, action, rail = true, labels = labels)
                        }
                    }
                    val downloads = ViewerDestination.Downloads
                    NavButton(downloads.label, downloads.glyph,
                        selected in listOf(downloads, ViewerDestination.DeviceDownloads, ViewerDestination.ServerDownloads),
                        { openPage(downloads) }, rail = true, labels = labels, badge = queuedDownloads)
                    accountButton()
                }
                VerticalDivider(color = viewerLine.copy(alpha = viewerLine.alpha * labels))
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ViewerAccountMenu(
    open: Boolean, viewer: String, dismiss: () -> Unit, openPage: (ViewerDestination) -> Unit, logout: () -> Unit,
    compact: Boolean = false, isAdmin: Boolean = false, switchAccount: (() -> Unit)? = null,
) {
    if (!open) return
    val design = Design.current
    val p = design.colors
    val menu: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            val profile = remember { MutableInteractionSource() }
            val profileHovered by profile.collectIsHoveredAsState()
            val profileFocused by profile.collectIsFocusedAsState()
            Row(Modifier.fillMaxWidth().clip(design.buttonShape())
                .background(if (profileHovered || (profileFocused && LocalViewerKeyboardNavigation.current)) p.raised else Color.Transparent)
                .pointerHoverIcon(PointerIcon.Hand).hoverable(profile)
                .clickable(interactionSource = profile, indication = null, role = Role.Button,
                    onClickLabel = "فتح الملف الشخصي") { openPage(ViewerDestination.Profile) }
                .padding(9.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(Modifier.size(40.dp))
                Column(Modifier.weight(1f)) {
                    Text("⁨${viewer.ifBlank { "الحساب" }}⁩", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    Text("ملفي الشخصي", color = p.muted, style = MaterialTheme.typography.labelMedium)
                }
            }
            ViewerDivider(Modifier.padding(vertical = 5.dp), color = p.line.copy(alpha = .46f))
            for (page in viewerAccountDestinations) {
                AccountAction(page.label, page.glyph, { openPage(page) })
            }
            ViewerDivider(Modifier.padding(vertical = 5.dp), color = p.line.copy(alpha = .46f))
            if (isAdmin) AccountAction(ViewerDestination.Admin.label, ViewerDestination.Admin.glyph,
                { openPage(ViewerDestination.Admin) })
            if (switchAccount != null) AccountAction("تبديل الحساب", ViewerGlyph.Account, {
                dismiss()
                switchAccount()
            })
            AccountAction("تسجيل الخروج", ViewerGlyph.Logout, logout, destructive = true)
        }
    }
    if (compact) {
        ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = p.panel, contentColor = p.ink,
            tonalElevation = 0.dp) { menu() }
    } else {
        val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
        val position = remember(gap) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
                ): IntOffset {
                    val x = if (layoutDirection == LayoutDirection.Rtl) anchorBounds.left - popupContentSize.width - gap
                    else anchorBounds.right + gap
                    val y = anchorBounds.bottom - popupContentSize.height
                    return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                        y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
                }
            }
        }
        Popup(position, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
            Surface(Modifier.width(296.dp), shape = design.shape(SurfaceKind.Overlay),
                color = p.panel, contentColor = p.ink) { menu() }
        }
    }
}

@Composable
private fun AccountAction(
    label: String, glyph: ViewerGlyph, open: () -> Unit, destructive: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val hasFocus by interaction.collectIsFocusedAsState()
    val focused = hasFocus && LocalViewerKeyboardNavigation.current
    val design = Design.current
    val p = design.colors
    val color = if (destructive) p.error else p.ink
    val tint by animateColorAsState(when {
        hovered || focused -> if (destructive) p.error.copy(alpha = .14f) else p.raised
        else -> Color.Transparent
    })
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
        .clip(design.buttonShape(1))
        .background(tint).pointerHoverIcon(PointerIcon.Hand).hoverable(interaction)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = open)
        .padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
        ViewerIcon(glyph, color, Modifier.size(19.dp))
        Text(label, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AccountAvatar(modifier: Modifier) {
    val avatar = LocalNavigationAvatar.current
    val p = Design.current.colors
    if (avatar != null) avatar(modifier)
    else Box(modifier.clip(CircleShape).background(p.raised), contentAlignment = Alignment.Center) {
        ViewerIcon(ViewerGlyph.Account, p.ink, Modifier.size(24.dp))
    }
}

@Composable
private fun NavButton(
    label: String, glyph: ViewerGlyph, active: Boolean, action: (() -> Unit)? = null,
    rail: Boolean = false, labels: Float = 0f, avatar: Boolean = false, badge: Int = 0,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focusVisible = focused && LocalViewerKeyboardNavigation.current
    val design = Design.current
    val shape = design.shape(SurfaceKind.Control, 1)
    val p = design.colors
    val highlight = action != null && (hovered || focusVisible)
    val bg by animateColorAsState(when {
        !highlight -> Color.Transparent
        design.phantom -> p.accent
        else -> p.raised
    })
    val iconColor by animateColorAsState(when {
        highlight -> if (design.phantom) p.onAccent else p.ink
        active -> p.accent
        else -> p.muted
    })
    val tilt by animateFloatAsState(if (hovered && action != null) -design.motion.rotation * .42f else 0f,
        tween(design.motion.feedback, easing = design.motion.curve))
    val scale by animateFloatAsState(if (pressed) design.motion.pressScale else 1f,
        tween(design.motion.feedback, easing = design.motion.curve))
    Box(Modifier.height(48.dp).then(if (rail) Modifier.fillMaxWidth() else Modifier.width(48.dp))
        .graphicsLayer { rotationZ = tilt; scaleX = scale; scaleY = scale }) {
        if (design.phantom && highlight) {
            Box(Modifier.matchParentSize().offset((-3).dp, 3.dp).background(p.ink, shape))
        }
        Row(
            Modifier.fillMaxSize().clip(shape).background(bg)
                .then(if (focusVisible && !design.phantom) Modifier.border(2.dp, p.accent, shape) else Modifier)
                .then(if (action != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .hoverable(interaction, enabled = action != null)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, enabled = action != null) {
                    action?.invoke()
                }
                .semantics { contentDescription = navDestinationDescription(label, badge); selected = active },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                when {
                    avatar -> AccountAvatar(Modifier.size(38.dp))
                    else -> ViewerIcon(glyph, iconColor, Modifier.size(24.dp).alpha(if (action == null) .44f else 1f))
                }
                if (badge > 0) NavigationCountBadge(badge, Modifier.align(Alignment.TopEnd).padding(top = 2.dp))
            }
            if (rail && labels > 0f) {
                Box(Modifier.weight(1f).clipToBounds()) {
                    Text("⁨$label⁩", Modifier.requiredWidth(164.dp).padding(start = 8.dp, end = 8.dp)
                        .alpha(if (action == null) labels * .52f else labels).clearAndSetSemantics {},
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (highlight && design.phantom) p.onAccent else p.ink,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp))
                }
            }
        }
    }
}
