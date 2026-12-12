package io.nahhasio.client.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun ViewerPageHeading(title: String, description: String, glyph: ViewerGlyph) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = Design.current.shape(SurfaceKind.Control), color = colors.secondaryContainer) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                ViewerIcon(glyph, colors.onSecondaryContainer, Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            if (description.isNotBlank()) Text(description, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun ViewerPagePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val design = Design.current
    Surface(modifier, shape = design.shape(SurfaceKind.Card),
        border = BorderStroke(1.dp, design.colors.line.copy(alpha = .64f)), color = design.colors.panel) {
        Column(Modifier.padding(ViewerSurfaceTokens.panelPadding),
            verticalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.controlGap), content = content)
    }
}
