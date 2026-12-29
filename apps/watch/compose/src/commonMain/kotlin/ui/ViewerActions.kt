package io.nahhasio.client.ui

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

internal val LocalViewerKeyboardNavigation = compositionLocalOf { false }

@Composable
internal fun ViewerConfirmation(
    title: String, action: String, glyph: ViewerGlyph, busy: Boolean, dismiss: () -> Unit, confirm: () -> Unit,
    canConfirm: Boolean = true,
    details: @Composable ColumnScope.() -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    ViewerPanelDialog({ if (!busy) dismiss() }, Modifier.widthIn(max = 400.dp).fillMaxWidth(.92f)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        details()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically) {
            WorkButton("إلغاء", ViewerGlyph.Close, dismiss, Modifier.height(48.dp).focusRequester(cancelFocus), enabled = !busy)
            WorkButton(action, glyph, confirm, enabled = !busy && canConfirm, primary = true, neutralPrimary = true)
        }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    }
}

@Composable
private fun Modifier.workFeedback(source: MutableInteractionSource, enabled: Boolean) =
    viewerButtonMotion(source, enabled).then(if (enabled) Modifier.hoverable(source).pointerHoverIcon(PointerIcon.Hand) else Modifier)

@Composable
internal fun WorkIconButton(
    label: String, glyph: ViewerGlyph, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, active: Boolean = false,
) {
    DesignAction(label, onClick, modifier, tone = ActionTone.Secondary,
        enabled = enabled, selected = active, icon = glyph, iconOnly = true)
}

@Composable
internal fun WorkSectionLink(
    label: String, glyph: ViewerGlyph, enabled: Boolean = true, modifier: Modifier = Modifier, open: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val design = Design.current
    val p = design.colors
    val highlighted = enabled && (hover || (focus && LocalViewerKeyboardNavigation.current))
    val background by animateColorAsState(when {
        highlighted && design.phantom -> p.accent.copy(alpha = .18f)
        highlighted -> p.raised
        else -> p.canvas
    })
    val shape = design.buttonShape(1)
    Surface(onClick = open, enabled = enabled, interactionSource = source, shape = shape,
        color = background, border = if (highlighted) BorderStroke(1.dp, p.accent.copy(alpha = .62f)) else null,
        modifier = modifier.fillMaxWidth().workFeedback(source, enabled)) {
        Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerIcon(glyph, if (highlighted) p.accent else p.muted, Modifier.size(17.dp))
            Text("⁨$label⁩", Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge)
            ViewerIcon(ViewerGlyph.Forward, p.muted, Modifier.size(14.dp))
        }
    }
}

@Composable
internal fun WorkShortcut(label: String, glyph: ViewerGlyph, open: () -> Unit) {
    DesignAction(label, open, tone = ActionTone.Secondary, size = ActionSize.Small, icon = glyph)
}

@Composable
internal fun WorkButton(
    label: String, glyph: ViewerGlyph, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, primary: Boolean = false, neutralPrimary: Boolean = false, compact: Boolean = false,
    filled: Boolean = false,
) {
    val tone = when {
        filled || (primary && neutralPrimary) -> ActionTone.Secondary
        primary -> ActionTone.Primary
        else -> ActionTone.Outline
    }
    DesignAction(label, onClick, modifier, tone = tone,
        size = if (primary && !compact) ActionSize.Large else ActionSize.Medium,
        enabled = enabled, icon = glyph)
}

@Composable
internal fun WorkMenuItem(
    title: String, glyph: ViewerGlyph, enabled: Boolean = true, trailing: ViewerGlyph? = null,
    iconColor: Color? = null, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    DesignMenuItem(DesignMenuEntry(title, glyph, enabled), modifier, trailing, iconColor, onClick)
}
