package io.nahhasio.client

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
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState

internal enum class ViewerGlyph { Home, Browse, Search, Account, Back, Chevron, Mail, Server, Lock, Check, Calendar, Orbit, Episodes, Music, Studio, Award, People, Download,
    Poster, Banner, Type, Table, Reset, Close, Settings, More, Layers, Plus, Play, Pause, Forward, Info, Star, Bookmark, Eye,
    Heart, External, Link, Chat, Sort, FilledPlay, Tick, Swords, Book, Warning, Note, Clock, Upload, Artwork }

@Composable
internal fun ViewerIcon(glyph: ViewerGlyph, color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        val stroke = 1.8f * unit
        fun p(x: Number, y: Number) = Offset(x.toFloat() * unit, y.toFloat() * unit)
        fun line(x: Number, y: Number, x2: Number, y2: Number) =
            drawLine(color, p(x, y), p(x2, y2), stroke, StrokeCap.Round)
        fun circle(x: Number, y: Number, radius: Float) = drawCircle(color, radius * unit, p(x, y), style = Stroke(stroke))
        fun rect(x: Int, y: Int, w: Int, h: Int) =
            drawRoundRect(color, p(x, y), Size(w * unit, h * unit), CornerRadius(2f * unit), style = Stroke(stroke))
        when (glyph) {
            ViewerGlyph.Home -> {
                line(3, 10, 12, 3); line(12, 3, 21, 10)
                line(5, 9, 5, 21); line(19, 9, 19, 21); line(5, 21, 19, 21)
                line(10, 21, 10, 14); line(10, 14, 14, 14); line(14, 14, 14, 21)
            }
            ViewerGlyph.Browse -> {
                circle(12, 12, 9f)
                line(9, 9, 16, 8); line(16, 8, 15, 15); line(15, 15, 8, 16); line(8, 16, 9, 9)
            }
            ViewerGlyph.Search -> { circle(10, 10, 6.5f); line(15, 15, 21, 21) }
            ViewerGlyph.Account -> {
                circle(12, 8, 3.5f)
                drawArc(color, 180f, 180f, false, p(4, 14), Size(16 * unit, 13 * unit), style = Stroke(stroke))
            }
            ViewerGlyph.Back -> { line(4, 12, 20, 12); line(20, 12, 14, 6); line(20, 12, 14, 18) }
            ViewerGlyph.Chevron -> { line(8, 10, 12, 14); line(12, 14, 16, 10) }
            ViewerGlyph.Mail -> {
                rect(3, 5, 18, 14); line(4, 7, 12, 13); line(12, 13, 20, 7)
            }
            ViewerGlyph.Server -> { rect(3, 4, 18, 6); rect(3, 14, 18, 6); line(7, 7, 8, 7); line(7, 17, 8, 17) }
            ViewerGlyph.Lock -> {
                rect(5, 10, 14, 11); line(8, 10, 8, 6); line(16, 10, 16, 6); line(8, 6, 12, 3)
                line(12, 3, 16, 6); line(12, 14, 12, 17)
            }
            ViewerGlyph.Calendar -> { rect(3, 5, 18, 16); line(3, 10, 21, 10); line(8, 3, 8, 7); line(16, 3, 16, 7) }
            ViewerGlyph.Orbit -> { circle(12, 12, 8f); circle(12, 12, 2f); line(4, 17, 20, 7) }
            ViewerGlyph.Episodes -> { rect(3, 8, 18, 13); line(3, 12, 21, 12); line(3, 8, 20, 3); line(8, 6, 10, 8) }
            ViewerGlyph.Music -> { line(9, 17, 9, 5); line(9, 5, 19, 3); line(19, 3, 19, 15); circle(6, 18, 3f); circle(16, 16, 3f) }
            ViewerGlyph.Studio -> { rect(5, 3, 14, 18); line(9, 8, 15, 8); line(9, 12, 15, 12); line(9, 16, 15, 16) }
            ViewerGlyph.Award -> { circle(12, 9, 5f); line(9, 13, 7, 21); line(15, 13, 17, 21); line(7, 21, 12, 18); line(12, 18, 17, 21) }
            ViewerGlyph.People -> {
                circle(9, 8, 3.5f); drawArc(color, 180f, 180f, false, p(2, 14), Size(14 * unit, 12 * unit), style = Stroke(stroke))
                circle(18, 9, 2f); drawArc(color, 270f, 90f, false, p(14, 14), Size(8 * unit, 12 * unit), style = Stroke(stroke))
            }
            ViewerGlyph.Download -> { line(12, 3, 12, 15); line(8, 11, 12, 15); line(16, 11, 12, 15); line(4, 16, 4, 21); line(4, 21, 20, 21); line(20, 21, 20, 16) }
            ViewerGlyph.Upload -> { line(12, 3, 12, 15); line(8, 7, 12, 3); line(16, 7, 12, 3); line(4, 16, 4, 21); line(4, 21, 20, 21); line(20, 21, 20, 16) }
            ViewerGlyph.Artwork -> { rect(3, 4, 18, 16); line(3, 17, 9, 11); line(9, 11, 13, 15); line(13, 15, 16, 12); line(16, 12, 21, 17); rect(14, 7, 2, 2) }
            ViewerGlyph.Layers -> {
                line(3, 10, 12, 4); line(12, 4, 21, 10); line(21, 10, 12, 16); line(12, 16, 3, 10)
                line(3, 15, 12, 21); line(12, 21, 21, 15)
            }
            ViewerGlyph.Poster -> rect(6, 3, 12, 18)
            ViewerGlyph.Banner -> rect(3, 6, 18, 12)
            ViewerGlyph.Type -> { line(5, 5, 19, 5); line(12, 5, 12, 20); line(9, 20, 15, 20) }
            ViewerGlyph.Table -> { rect(3, 5, 18, 14); line(3, 10, 21, 10); line(3, 15, 21, 15); line(9, 10, 9, 19) }
            ViewerGlyph.Reset -> {
                drawArc(color, 210f, 290f, false, p(4, 4), Size(16 * unit, 16 * unit), style = Stroke(stroke))
                line(4, 4, 4, 10); line(4, 10, 10, 10)
            }
            ViewerGlyph.More -> {
                for (x in listOf(5, 12, 19)) drawCircle(color, 1.4f * unit, p(x, 12))
            }
            ViewerGlyph.Plus -> { line(12, 5, 12, 19); line(5, 12, 19, 12) }
            ViewerGlyph.Play -> { line(8, 5, 19, 12); line(19, 12, 8, 19); line(8, 19, 8, 5) }
            ViewerGlyph.FilledPlay -> drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(7 * unit, 4 * unit); lineTo(21 * unit, 12 * unit); lineTo(7 * unit, 20 * unit); close()
            }, color)
            ViewerGlyph.Heart -> drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(12 * unit, 20 * unit)
                cubicTo(2 * unit, 14 * unit, 1 * unit, 8 * unit, 5 * unit, 5 * unit)
                cubicTo(8 * unit, 3 * unit, 11 * unit, 5 * unit, 12 * unit, 7 * unit)
                cubicTo(13 * unit, 5 * unit, 16 * unit, 3 * unit, 19 * unit, 5 * unit)
                cubicTo(23 * unit, 8 * unit, 22 * unit, 14 * unit, 12 * unit, 20 * unit)
            }, color, style = Stroke(stroke))
            ViewerGlyph.External -> {
                line(13, 4, 20, 4); line(20, 4, 20, 11); line(20, 4, 10, 14)
                line(9, 6, 4, 6); line(4, 6, 4, 20); line(4, 20, 18, 20); line(18, 20, 18, 15)
            }
            ViewerGlyph.Link -> { rect(2, 8, 12, 8); rect(10, 8, 12, 8); line(8, 12, 16, 12) }
            ViewerGlyph.Chat -> { rect(3, 4, 18, 13); line(4, 16, 4, 21); line(4, 21, 9, 17) }
            ViewerGlyph.Sort -> {
                line(7, 4, 7, 20); line(3, 8, 7, 4); line(7, 4, 11, 8)
                line(17, 4, 17, 20); line(13, 16, 17, 20); line(17, 20, 21, 16)
            }
            ViewerGlyph.Pause -> { line(9, 5, 9, 19); line(15, 5, 15, 19) }
            ViewerGlyph.Forward -> { line(15, 6, 9, 12); line(9, 12, 15, 18) }
            ViewerGlyph.Info -> { circle(12, 12, 9f); line(12, 11, 12, 16); circle(12, 7, .55f) }
            ViewerGlyph.Star -> {
                val points = listOf(p(12, 3), p(15, 9), p(21, 10), p(17, 15), p(18, 21),
                    p(12, 18), p(6, 21), p(7, 15), p(3, 10), p(9, 9), p(12, 3))
                points.zipWithNext { a, b -> drawLine(color, a, b, stroke, StrokeCap.Round) }
            }
            ViewerGlyph.Close -> { line(6, 6, 18, 18); line(6, 18, 18, 6) }
            ViewerGlyph.Settings -> {
                line(3, 6, 21, 6); line(3, 12, 21, 12); line(3, 18, 21, 18)
                line(9, 3, 9, 9); line(15, 9, 15, 15); line(8, 15, 8, 21)
            }
            ViewerGlyph.Check -> { circle(12, 12, 9f); line(8, 12, 11, 15); line(11, 15, 16, 9) }
            ViewerGlyph.Tick -> { line(5, 12, 10, 17); line(10, 17, 19, 7) }
            ViewerGlyph.Clock -> { circle(12, 12, 9f); line(12, 7, 12, 12); line(12, 12, 16, 14) }
            ViewerGlyph.Swords -> {
                line(4, 4, 19, 19); line(4, 4, 4, 8); line(4, 8, 16, 20); line(15, 21, 21, 15)
                line(20, 4, 20, 8); line(20, 4, 15, 9); line(20, 8, 17, 11)
                line(9, 15, 4, 20); line(3, 16, 8, 21)
            }
            ViewerGlyph.Book -> {
                line(12, 6, 12, 20); line(12, 6, 8, 4); line(8, 4, 3, 4); line(3, 4, 3, 18)
                line(3, 18, 8, 18); line(8, 18, 12, 20); line(12, 6, 16, 4); line(16, 4, 21, 4)
                line(21, 4, 21, 18); line(21, 18, 16, 18); line(16, 18, 12, 20)
            }
            ViewerGlyph.Warning -> {
                line(12, 3, 22, 20); line(22, 20, 2, 20); line(2, 20, 12, 3)
                line(12, 9, 12, 13); line(12, 16, 12, 16)
            }
            ViewerGlyph.Note -> {
                line(5, 3, 14, 3); line(14, 3, 19, 8); line(19, 8, 19, 21); line(19, 21, 5, 21)
                line(5, 21, 5, 3); line(14, 3, 14, 8); line(14, 8, 19, 8)
                line(8, 12, 16, 12); line(8, 16, 16, 16)
            }
            ViewerGlyph.Bookmark -> {
                line(7, 4, 17, 4); line(17, 4, 17, 20); line(17, 20, 12, 16)
                line(12, 16, 7, 20); line(7, 20, 7, 4)
            }
            ViewerGlyph.Eye -> {
                drawArc(color, 200f, 140f, false, p(2, 6), Size(20 * unit, 12 * unit), style = Stroke(stroke))
                drawArc(color, 20f, 140f, false, p(2, 6), Size(20 * unit, 12 * unit), style = Stroke(stroke))
                circle(12, 12, 2.4f)
            }
        }
    }
}

internal val viewerRailWidth = 80.dp

@Composable
internal fun ViewerNavigation(
    state: ViewerState,
    model: ViewerViewModel,
    bottom: Boolean,
    keyboardNavigation: Boolean,
    haze: HazeState? = null,
) {
    var account by remember { mutableStateOf(false) }
    val railInteraction = remember { MutableInteractionSource() }
    val hovered by railInteraction.collectIsHoveredAsState()
    var keyboardWithin by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val expanded = !bottom && windowFocused && (hovered || (keyboardNavigation && keyboardWithin) || account)
    val railWidth by animateDpAsState(if (expanded) 224.dp else viewerRailWidth, tween(if (expanded) 190 else 150))
    val labels by animateFloatAsState(if (expanded) 1f else 0f, tween(145))
    val selected = state.destination.takeIf { state.work == null }
    val home = { model.navigate(ViewerDestination.Home) }
    val browse = { model.navigate(ViewerDestination.Browse) }
    val search = { model.navigate(ViewerDestination.Search) }
    val openPage: (ViewerDestination) -> Unit = { account = false; model.navigate(it) }
    val accountButton: @Composable () -> Unit = {
        val viewer = state.viewerName.orEmpty()
        Box {
            NavButton(viewer.ifBlank { "الحساب" }, ViewerGlyph.Account, account, { account = !account },
                rail = !bottom, labels = labels, avatar = true)
            ViewerAccountMenu(account, viewer, { account = false }, openPage) { account = false; model.logout() }
        }
    }
    if (bottom) {
        FloatingViewerBar(
            selected = selected,
            home = home, browse = browse, search = search, openPage = openPage,
            viewer = state.viewerName.orEmpty(), accountOpen = account,
            toggleAccount = { account = !account }, dismissAccount = { account = false },
            logout = { account = false; model.logout() },
            haze = haze,
            keyboardNavigation = keyboardNavigation,
        )
    } else {
        CompositionLocalProvider(LocalViewerKeyboardNavigation provides keyboardNavigation) {
            Row(Modifier.width(railWidth + 1.dp).fillMaxHeight().clipToBounds()
                .hoverable(railInteraction).onFocusChanged { keyboardWithin = it.hasFocus }.focusGroup()) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (page in viewerRailDestinations) {
                            val active = page == selected || (page == ViewerDestination.Library &&
                                selected in listOf(ViewerDestination.Saved, ViewerDestination.History, ViewerDestination.Collections))
                            NavButton(page.label, page.glyph, active, { openPage(page) }, rail = true, labels = labels)
                        }
                    }
                    val downloads = ViewerDestination.Downloads
                    NavButton(downloads.label, downloads.glyph,
                        selected in listOf(downloads, ViewerDestination.DeviceDownloads, ViewerDestination.ServerDownloads),
                        { openPage(downloads) }, rail = true, labels = labels)
                    accountButton()
                }
                VerticalDivider(color = viewerLine)
            }
        }
    }
}

@Composable
internal fun ViewerAccountMenu(
    open: Boolean, viewer: String, dismiss: () -> Unit, openPage: (ViewerDestination) -> Unit, logout: () -> Unit,
) {
    if (!open) return
    Dialog(onDismissRequest = dismiss) {
        Surface(Modifier.widthIn(max = 370.dp).fillMaxWidth(), shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface, shadowElevation = 18.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AccountAvatar(Modifier.size(48.dp))
                    Column(Modifier.weight(1f)) {
                        Text("حساب المكتبة", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                        Text("⁨${viewer.ifBlank { "الحساب" }}⁩", maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge)
                    }
                    WorkIconButton("إغلاق الحساب", ViewerGlyph.Close, dismiss, Modifier.size(36.dp))
                }
                for (pages in viewerAccountDestinations.chunked(2)) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        pages.forEach { page ->
                            AccountAction(page.label, page.glyph, { openPage(page) })
                        }
                    }
                }
                AccountAction("تسجيل الخروج", ViewerGlyph.Forward, logout, destructive = true)
            }
        }
    }
}

@Composable
private fun AccountAction(label: String, glyph: ViewerGlyph, open: () -> Unit, destructive: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val tint by animateColorAsState(color.copy(alpha = if (focused || hovered) .11f else 0f))
    Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).viewerButtonMotion(interaction).clip(RoundedCornerShape(13.dp))
        .background(tint).pointerHoverIcon(PointerIcon.Hand).hoverable(interaction)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = open)
        .padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
        ViewerIcon(glyph, color, Modifier.size(19.dp))
        Text(label, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
        if (!destructive) ViewerIcon(ViewerGlyph.Forward, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(15.dp))
    }
}

@Composable
private fun AccountAvatar(modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(Color(0xFF124353)), contentAlignment = Alignment.Center) {
        ViewerIcon(ViewerGlyph.Account, Color(0xFFB2DFED), Modifier.size(24.dp))
    }
}

private val railSquircle = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w * .5f, 0f)
    cubicTo(w * .93f, 0f, w, h * .07f, w, h * .5f)
    cubicTo(w, h * .93f, w * .93f, h, w * .5f, h)
    cubicTo(w * .07f, h, 0f, h * .93f, 0f, h * .5f)
    cubicTo(0f, h * .07f, w * .07f, 0f, w * .5f, 0f)
    close()
}

@Composable
private fun NavButton(
    label: String, glyph: ViewerGlyph, active: Boolean, action: (() -> Unit)? = null,
    rail: Boolean = false, labels: Float = 0f, avatar: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focusVisible = focused && LocalViewerKeyboardNavigation.current
    val shape = RoundedCornerShape(18.dp)
    val bg by animateColorAsState(when {
        hovered || focusVisible -> Color(0xFF242429)
        active -> Color(0xFF202026)
        else -> Color.Transparent
    })
    Row(
        Modifier.height(48.dp).then(if (rail) Modifier.fillMaxWidth() else Modifier.width(48.dp))
            .viewerButtonMotion(interaction, enabled = action != null)
            .clip(shape).background(bg).then(if (focusVisible) Modifier.border(1.dp, Color(0xFFA8A1FF), shape) else Modifier)
            .then(if (action != null) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .hoverable(interaction, enabled = action != null)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, enabled = action != null) {
                action?.invoke()
            }
            .semantics { contentDescription = label; selected = active },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            when {
                avatar -> AccountAvatar(Modifier.size(38.dp))
                else -> Box(Modifier.size(41.dp).clip(railSquircle)
                    .background(if (active) Color(0xFFF0EDF5) else Color.Transparent), contentAlignment = Alignment.Center) {
                    ViewerIcon(glyph, if (active) Color(0xFF19171F) else MaterialTheme.colorScheme.onSurfaceVariant,
                        Modifier.size(24.dp).alpha(if (action == null) .44f else 1f))
                }
            }
        }
        if (rail && labels > 0f) {
            Box(Modifier.weight(1f).clipToBounds()) {
                Text("⁨$label⁩", Modifier.requiredWidth(144.dp).padding(start = 8.dp, end = 8.dp)
                    .alpha(if (action == null) labels * .52f else labels).clearAndSetSemantics {},
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 19.sp))
            }
        }
    }
}
