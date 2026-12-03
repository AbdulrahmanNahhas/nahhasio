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
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.ImageBitmap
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
    Poster, Banner, Type, Table, Reset, Close, Settings, More, Layers, Plus, Play, Pause, Forward, Info, Star }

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
        }
    }
}

internal val viewerRailWidth = 80.dp

@Composable
internal fun ViewerNavigation(
    state: ViewerState,
    model: ViewerViewModel,
    brand: ImageBitmap?,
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
    val home = { model.navigate(ViewerDestination.Home) }
    val browse = { model.navigate(ViewerDestination.Browse) }
    val accountButton: @Composable () -> Unit = {
        val viewer = state.viewerName.orEmpty()
        Box {
            NavButton(viewer.ifBlank { "الحساب" }, ViewerGlyph.Account, account, { account = !account },
                rail = !bottom, labels = labels, avatar = true)
            ViewerAccountMenu(account, viewer, { account = false }) { account = false; model.logout() }
        }
    }
    val pages: @Composable () -> Unit = {
        NavButton("الرئيسية", ViewerGlyph.Home, state.work == null && state.destination == ViewerDestination.Home,
            home, rail = !bottom, labels = labels)
        NavButton("تصفّح المكتبة", ViewerGlyph.Browse, state.work == null && state.destination == ViewerDestination.Browse,
            browse, rail = !bottom, labels = labels)
    }
    if (bottom) {
        FloatingViewerBar(
            selected = state.destination.takeIf { state.work == null },
            home = home, browse = browse,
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
                    NavButton("نحّاسيو", ViewerGlyph.Home, false, home, rail = true, labels = labels, brand = brand)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pages()
                        for ((label, glyph) in pendingLibraryPages) {
                            NavButton(label, glyph, false, rail = true, labels = labels)
                        }
                    }
                    NavButton("التنزيلات", ViewerGlyph.Download, false, rail = true, labels = labels)
                    accountButton()
                }
                VerticalDivider(color = viewerLine)
            }
        }
    }
}

@Composable
internal fun ViewerAccountMenu(open: Boolean, viewer: String, dismiss: () -> Unit, logout: () -> Unit) {
    ViewerMenu(open, dismiss) {
        Text(viewer, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(color = viewerLine)
        DropdownMenuItem(text = { Text("تسجيل الخروج") }, onClick = logout)
    }
}

private val pendingLibraryPages = listOf(
    "البحث" to ViewerGlyph.Search,
    "التقويم" to ViewerGlyph.Calendar,
    "الكواكب" to ViewerGlyph.Orbit,
    "الحلقات" to ViewerGlyph.Episodes,
    "الشارات والإعلانات التشويقية" to ViewerGlyph.Music,
    "الاستوديوهات" to ViewerGlyph.Studio,
    "الجوائز" to ViewerGlyph.Award,
    "الصنّاع" to ViewerGlyph.People,
)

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
    rail: Boolean = false, labels: Float = 0f, avatar: Boolean = false, brand: ImageBitmap? = null,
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
                brand != null -> Image(brand, null, Modifier.size(36.dp))
                avatar -> Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF124353)).border(1.dp, viewerLine, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { ViewerIcon(glyph, Color(0xFFB2DFED), Modifier.size(24.dp)) }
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
