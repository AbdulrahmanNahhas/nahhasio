package io.nahhasio.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class WorkWatchChange(
    val title: String, val watched: Boolean, val installmentId: String? = null, val episodeId: String? = null,
)

@Composable
internal fun WorkWatchConfirmation(change: WorkWatchChange, busy: Boolean, dismiss: () -> Unit, confirm: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    val bulk = change.episodeId == null
    val headline = when {
        bulk && change.watched -> "تعيين الكل كمُشاهد؟"
        bulk -> "إلغاء مشاهدة الكل؟"
        change.watched -> "تعيين الحلقة كمُشاهدة؟"
        else -> "إلغاء مشاهدة الحلقة؟"
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(headline) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("⁨${change.title}⁩", style = MaterialTheme.typography.titleMedium)
                if (bulk) Text("يسري التغيير على الحلقات والإصدارات المتاحة فقط.")
            }
        },
        confirmButton = {
            Button(onClick = confirm, enabled = !busy) {
                Text(if (change.watched) "تعيين كمُشاهد" else "إلغاء المشاهدة")
            }
        },
        dismissButton = {
            TextButton(dismiss, Modifier.focusRequester(cancelFocus)) { Text("إلغاء") }
            LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        },
    )
}

@Composable
private fun Modifier.workFeedback(source: MutableInteractionSource, enabled: Boolean) =
    viewerButtonMotion(source, enabled).then(if (enabled) Modifier.hoverable(source).pointerHoverIcon(PointerIcon.Hand) else Modifier)

@Composable
internal fun WorkIconButton(
    label: String, glyph: ViewerGlyph, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, active: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val ring = focused && LocalViewerKeyboardNavigation.current
    val background by animateColorAsState(when {
        active -> Color(0x302BBF8B)
        hovered -> Color(0x754F5053)
        else -> Color(0x523C3D40)
    })
    FilledTonalIconButton(onClick = onClick, enabled = enabled, interactionSource = source, shape = CircleShape,
        modifier = modifier.workFeedback(source, enabled).semantics { contentDescription = label },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = background,
            contentColor = if (active) Color(0xFF72D8AA) else MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color(0x293F4043), disabledContentColor = Color(0xFF98999A))) {
        Surface(shape = CircleShape, color = Color.Transparent, border = if (ring || active)
            BorderStroke(1.dp, if (ring) MaterialTheme.colorScheme.primary else Color(0x553FCB97)) else null,
            modifier = Modifier.fillMaxSize()) {
            Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                ViewerIcon(glyph, LocalContentColor.current, Modifier.size(19.dp))
            }
        }
    }
}

@Composable
internal fun WorkSectionLink(label: String, glyph: ViewerGlyph, enabled: Boolean = true, open: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val background by animateColorAsState(if (enabled && (hover || focus)) Color(0x263F4144) else Color.Transparent)
    Surface(onClick = open, enabled = enabled, interactionSource = source, shape = CircleShape,
        color = background, modifier = Modifier.fillMaxWidth().workFeedback(source, enabled)) {
        Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerIcon(glyph, LocalContentColor.current, Modifier.size(17.dp))
            Text("⁨$label⁩", Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium)
            ViewerIcon(ViewerGlyph.Forward, LocalContentColor.current, Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun WorkButton(
    label: String, glyph: ViewerGlyph, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, primary: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val ring = focused && LocalViewerKeyboardNavigation.current
    val background by animateColorAsState(when {
        primary -> if (hovered) Color(0xFF7466FF) else MaterialTheme.colorScheme.primary
        hovered -> Color(0x784F5053)
        else -> Color(0x463C3D40)
    })
    Button(onClick = onClick, enabled = enabled, interactionSource = source, shape = CircleShape,
        modifier = modifier.heightIn(min = if (primary) 48.dp else 40.dp).workFeedback(source, enabled),
        colors = ButtonDefaults.buttonColors(containerColor = background,
            contentColor = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface),
        border = if (primary && !ring) null else BorderStroke(1.dp, if (ring) MaterialTheme.colorScheme.primary else viewerLine),
        contentPadding = PaddingValues(horizontal = if (primary) 21.dp else 13.dp, vertical = 7.dp)) {
        ViewerIcon(glyph, LocalContentColor.current, Modifier.size(if (primary) 20.dp else 17.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = if (primary) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun WorkMenuItem(
    title: String, glyph: ViewerGlyph, enabled: Boolean = true, trailing: ViewerGlyph? = null,
    iconColor: Color? = null, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val tint by animateColorAsState(if (enabled && (hover || focus)) Color(0xFF2D2D30) else Color.Transparent)
    Surface(Modifier.padding(horizontal = 6.dp), color = tint, shape = RoundedCornerShape(11.dp)) {
        DropdownMenuItem(
            text = { Text(title, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = { ViewerIcon(glyph, iconColor ?: LocalContentColor.current, Modifier.size(19.dp)) },
            trailingIcon = trailing?.let { { ViewerIcon(it, LocalContentColor.current, Modifier.size(16.dp)) } },
            enabled = enabled, onClick = onClick, interactionSource = source,
            modifier = modifier.heightIn(min = 40.dp).workFeedback(source, enabled),
            contentPadding = PaddingValues(horizontal = 10.dp),
        )
    }
}
