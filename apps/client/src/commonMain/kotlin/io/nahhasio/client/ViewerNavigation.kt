package io.nahhasio.client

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerNavigation(
    state: ViewerState,
    model: ViewerViewModel,
    brand: ImageBitmap?,
    bottom: Boolean,
    search: () -> Unit,
) {
    var account by remember { mutableStateOf(false) }
    val home = { model.navigate(ViewerDestination.Home) }
    val browse = { model.navigate(ViewerDestination.Browse) }
    val accountButton: @Composable () -> Unit = {
        Box {
            NavButton("الحساب", ViewerGlyph.Account, account, { account = !account }, avatar = true)
            DropdownMenu(expanded = account, onDismissRequest = { account = false }) {
                Text(state.viewerName.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
                HorizontalDivider()
                DropdownMenuItem(text = { Text("تسجيل الخروج") }, onClick = { account = false; model.logout() })
            }
        }
    }
    val pages: @Composable () -> Unit = {
        NavButton("الرئيسية", ViewerGlyph.Home, state.work == null && state.destination == ViewerDestination.Home, home)
        NavButton("تصفّح المكتبة", ViewerGlyph.Browse, state.work == null && state.destination == ViewerDestination.Browse, browse)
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
        Row(Modifier.fillMaxHeight()) {
            Column(
                Modifier.width(80.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(top = 12.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button, onClick = home)
                        .semantics { contentDescription = "نحّاسيو الرئيسية" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (brand != null) Image(brand, null, Modifier.size(36.dp))
                }
                Spacer(Modifier.height(0.dp))
                NavButton("البحث", ViewerGlyph.Search, false, search)
                Spacer(Modifier.height(0.dp))
                pages()
                Spacer(Modifier.weight(1f))
                accountButton()
            }
            VerticalDivider(color = viewerLine)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NavButton(label: String, glyph: ViewerGlyph, active: Boolean, action: () -> Unit, avatar: Boolean = false) {
    val shape = if (avatar) CircleShape else RoundedCornerShape(16.dp)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Left),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        Box(
            Modifier.size(48.dp).clip(shape).background(
                if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            ).clickable(role = Role.Button, onClick = action).semantics {
                contentDescription = label
                selected = active
            },
            contentAlignment = Alignment.Center,
        ) {
            if (avatar) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF124353)).border(1.dp, viewerLine, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { ViewerIcon(glyph, Color(0xFFB2DFED), Modifier.size(24.dp)) }
            } else {
                ViewerIcon(glyph, if (active) Color(0xFF9189FF) else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(25.dp))
            }
        }
    }
}
