package io.nahhasio.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ViewerCatalogSearch(
    query: String, edit: (String) -> Unit, focus: FocusRequester, submit: () -> Unit, modifier: Modifier,
    hint: String = "ابحث في النتائج…",
    prominent: Boolean = false,
) {
    val design = Design.current
    val p = design.colors
    val shape = CircleShape
    val textStyle = if (prominent) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        query, edit, modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint },
        singleLine = true, textStyle = textStyle.copy(color = p.ink),
        cursorBrush = SolidColor(p.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        decorationBox = { input ->
            Row(Modifier.fillMaxWidth().height(if (prominent) 64.dp else ViewerSurfaceTokens.touchTarget)
                .viewerInputSurface(focused, shape)
                .padding(horizontal = if (prominent) 20.dp else 15.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ViewerIcon(ViewerGlyph.Search, if (focused) p.accent else p.muted, Modifier.size(17.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isBlank()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    input()
                }
                if (query.isNotEmpty()) IconButton(
                    onClick = { edit(""); focus.requestFocus() },
                    modifier = Modifier.size(32.dp).pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = "مسح البحث" },
                ) { ViewerIcon(ViewerGlyph.Close, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp)) }
            }
        },
    )
}

@Composable
internal fun Modifier.viewerInputSurface(
    focused: Boolean, shape: androidx.compose.ui.graphics.Shape, enabled: Boolean = true, invalid: Boolean = false,
): Modifier {
    val palette = Design.current.colors
    val borderColor = when {
        invalid -> palette.error
        focused -> palette.accent
        else -> palette.line
    }
    return clip(shape).background(if (focused && enabled) palette.raised else palette.panel)
        .border(1.dp, borderColor, shape)
}
