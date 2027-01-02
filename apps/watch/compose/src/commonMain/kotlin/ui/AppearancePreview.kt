package io.nahhasio.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun AppearancePreview(
    theme: AppearanceTheme, selected: Boolean, select: () -> Unit, modifier: Modifier, compact: Boolean = false,
) {
    val design = Design.current
    val current = design.colors
    val sample = remember(theme) { resolveDesignTheme(theme.settings()) }
    val shape = design.shape(SurfaceKind.Card)
    val title = when (theme) {
        AppearanceTheme.Dark -> "داكن"
        AppearanceTheme.Light -> "فاتح"
        AppearanceTheme.Phantom -> "فانتوم"
    }
    Column(
        modifier.clip(shape).background(if (selected) current.raised else current.panel)
            .border(if (selected) 2.dp else 1.dp, if (selected) current.accent else current.line, shape)
            .selectable(selected, role = Role.RadioButton, onClick = select)
            .padding(horizontal = 12.dp, vertical = if (compact) 9.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!compact) PreviewSwatch(sample, Modifier.fillMaxWidth().height(64.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (compact) PreviewSwatch(sample, Modifier.size(width = 56.dp, height = 32.dp))
            Text(title, Modifier.weight(1f), color = current.ink, style = MaterialTheme.typography.titleMedium)
            if (selected) ViewerIcon(ViewerGlyph.Tick, current.accent, Modifier.size(19.dp))
        }
    }
}

@Composable
private fun PreviewSwatch(theme: DesignThemeValues, modifier: Modifier) {
    val p = theme.colors
    Canvas(modifier.clip(theme.shape(SurfaceKind.Control)).background(p.canvas)) {
        val w = size.width
        val h = size.height
        drawRect(p.panel, topLeft = Offset(w * .77f, 0f), size = Size(w * .23f, h))
        drawRect(p.raised, topLeft = Offset(w * .08f, h * .26f), size = Size(w * .62f, h * .51f))
        if (theme.phantom) {
            drawPath(Path().apply {
                moveTo(w * .06f, h * .79f)
                lineTo(w * .54f, h * .44f)
                lineTo(w * .39f, h * .76f)
                lineTo(w * .12f, h * .91f)
                close()
            }, p.accent)
        } else {
            drawRect(p.accent, Offset(w * .16f, h * .54f), Size(w * .28f, h * .12f))
        }
        drawRect(p.ink, Offset(w * .45f, h * .36f), Size(w * .17f, h * .065f))
        for (index in 0..2) drawRect(if (index == 0) p.accent else p.line,
            Offset(w * .84f, h * (.22f + .22f * index)), Size(w * .09f, h * .065f))
    }
}
