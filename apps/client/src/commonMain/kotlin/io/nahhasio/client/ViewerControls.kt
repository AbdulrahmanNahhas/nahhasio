package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ViewerMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = dismiss, shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, viewerLine), tonalElevation = 0.dp, content = content,
    )
}

@Composable
internal fun ViewerPill(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = CircleShape
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier.heightIn(min = 38.dp).clip(shape)
            .background(if (hovered || focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
            .border(1.dp, if (focused) Color(0xFFA8A1FF) else viewerLine, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun <T> ViewerChoice(
    selected: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier, choose: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        ViewerPill({ open = true }, Modifier.fillMaxWidth()) {
            Text(label(selected), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ViewerIcon(ViewerGlyph.Chevron, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(17.dp))
        }
        ViewerMenu(open, { open = false }) {
            for (option in options) DropdownMenuItem(
                modifier = Modifier.semantics { this.selected = option == selected },
                text = { Text(label(option)) },
                trailingIcon = if (option == selected) {
                    { ViewerIcon(ViewerGlyph.Check, Color(0xFF9189FF), Modifier.size(17.dp)) }
                } else null,
                onClick = { open = false; choose(option) },
            )
        }
    }
}
