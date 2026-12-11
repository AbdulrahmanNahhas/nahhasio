package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.ui.*

@Composable
internal fun ViewerDirectory(state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState) {
    val columns = when {
        layout.width >= 1100.dp -> 4
        layout.width >= 720.dp -> 3
        else -> 2
    }
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("directory-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back)
                ViewerPageHeading("صفحات المكتبة", "كل ما تحتاجه للتصفّح والمشاهدة وإدارة مساحتك.", ViewerGlyph.Layers)
            }
        }
        for ((group, pages) in viewerDirectoryGroups) {
            fullWidth("category:$group") {
                Text(group, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            for (page in pages) item(key = page.name) { ViewerDestinationTile(page, model) }
        }
    }
}

@Composable
internal fun ViewerDestinationTile(page: ViewerDestination, model: ViewerViewModel, description: String? = null) {
    val design = Design.current
    val p = design.colors
    val input = remember { MutableInteractionSource() }
    val focused by input.collectIsFocusedAsState()
    val hovered by input.collectIsHoveredAsState()
    val active = focused || hovered
    Surface(
        onClick = { model.navigate(page) }, modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand),
        interactionSource = input, shape = design.shape(SurfaceKind.Card, page.ordinal % 2),
        color = if (active) p.raised else p.panel,
        border = BorderStroke(if (focused) 2.dp else 1.dp, if (active) p.accent else p.line),
    ) {
        Column(Modifier.heightIn(min = if (description == null) 118.dp else 148.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = design.shape(SurfaceKind.Control, 1),
                    color = if (design.phantom && active) p.accent else p.raised) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        ViewerIcon(page.glyph, if (design.phantom && active) p.onAccent else p.accent)
                    }
                }
                Spacer(Modifier.weight(1f))
                ViewerIcon(ViewerGlyph.Forward, p.muted, Modifier.size(16.dp))
            }
            Text(page.label, color = p.ink, style = MaterialTheme.typography.titleMedium)
            if (description != null) Text(description, color = p.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
