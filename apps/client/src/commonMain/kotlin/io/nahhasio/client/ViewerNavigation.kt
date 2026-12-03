package io.nahhasio.client

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class ViewerGlyph { Home, Browse, Search, Account, Back, Chevron, Mail, Server, Lock, Check }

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
    search: () -> Unit,
) {
    var account by remember { mutableStateOf(false) }
    val railInteraction = remember { MutableInteractionSource() }
    val hovered by railInteraction.collectIsHoveredAsState()
    var keyboardWithin by remember { mutableStateOf(false) }
    val expanded = !bottom && (hovered || keyboardWithin || account)
    val railWidth by animateDpAsState(if (expanded) 224.dp else viewerRailWidth, tween(if (expanded) 190 else 150))
    val labels by animateFloatAsState(if (expanded) 1f else 0f, tween(145))
    val home = { model.navigate(ViewerDestination.Home) }
    val browse = { model.navigate(ViewerDestination.Browse) }
    val accountButton: @Composable () -> Unit = {
        val viewer = state.viewerName.orEmpty()
        Box {
            NavButton(viewer.ifBlank { "الحساب" }, ViewerGlyph.Account, account, { account = !account },
                rail = !bottom, labels = labels, avatar = true)
            ViewerMenu(account, { account = false }) {
                Text(viewer, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(color = viewerLine)
                DropdownMenuItem(text = { Text("تسجيل الخروج") }, onClick = { account = false; model.logout() })
            }
        }
    }
    val pages: @Composable () -> Unit = {
        NavButton("الرئيسية", ViewerGlyph.Home, state.work == null && state.destination == ViewerDestination.Home,
            home, rail = !bottom, labels = labels)
        NavButton("تصفّح المكتبة", ViewerGlyph.Browse, state.work == null && state.destination == ViewerDestination.Browse,
            browse, rail = !bottom, labels = labels)
    }
    if (bottom) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
        ) {
            pages()
            NavButton("البحث", ViewerGlyph.Search, false, search)
            accountButton()
        }
    } else {
        Row(Modifier.width(railWidth + 1.dp).fillMaxHeight().clipToBounds()
            .hoverable(railInteraction).onFocusChanged { keyboardWithin = it.hasFocus }.focusGroup()) {
            Column(
                Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NavButton("نحّاسيو", ViewerGlyph.Home, false, home, rail = true, labels = labels, brand = brand)
                Spacer(Modifier.height(0.dp))
                NavButton("البحث", ViewerGlyph.Search, false, search, rail = true, labels = labels)
                Spacer(Modifier.height(0.dp))
                pages()
                Spacer(Modifier.weight(1f))
                accountButton()
            }
            VerticalDivider(color = viewerLine)
        }
    }
}

@Composable
private fun NavButton(
    label: String, glyph: ViewerGlyph, active: Boolean, action: () -> Unit,
    rail: Boolean = false, labels: Float = 0f, avatar: Boolean = false, brand: ImageBitmap? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.height(48.dp).then(if (rail) Modifier.fillMaxWidth() else Modifier.width(48.dp))
            .clip(shape).background(when {
                active -> MaterialTheme.colorScheme.secondaryContainer
                hovered || focused -> Color(0xFF242429)
                else -> Color.Transparent
            }).then(if (focused) Modifier.border(1.dp, Color(0xFFA8A1FF), shape) else Modifier)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = action)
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
                else -> ViewerIcon(glyph, if (active) Color(0xFFAEA5FF) else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(24.dp))
            }
        }
        if (rail && labels > 0f) {
            Box(Modifier.weight(1f).clipToBounds()) {
                Text("⁨$label⁩", Modifier.requiredWidth(132.dp).padding(end = 8.dp).alpha(labels)
                    .clearAndSetSemantics {}, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
