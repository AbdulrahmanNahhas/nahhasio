package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.viewerButtonMotion
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The same presentation can represent an authenticated home file, a local file or a provider choice. */
internal data class PlaybackSourceFace(
    val title: String,
    val category: String,
    val facts: List<String> = emptyList(),
    val note: String? = null,
    val label: String? = null,
    val headingFacts: List<String> = emptyList(),
)

@Composable
internal fun PlaybackSourceCard(
    face: PlaybackSourceFace,
    active: Boolean = false,
    onPlay: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val shape = ViewerSurfaceTokens.card
    val tint = when {
        active -> colors.primary.copy(alpha = .14f)
        focused || hovered -> colors.surfaceVariant
        else -> colors.onSurface.copy(alpha = .055f)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 82.dp)
            .viewerButtonMotion(interaction, enabled = onPlay != null)
            .clip(shape).background(tint)
            .border(1.dp, if (focused || active) colors.primary else viewerLine, shape)
            .then(if (onPlay != null) Modifier.hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
                .clickable(interaction, null, role = Role.Button, onClickLabel = "تشغيل المصدر", onClick = onPlay) else Modifier)
            .semantics { selected = active }
            .padding(horizontal = ViewerSurfaceTokens.inset, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.compactGap)) {
            Text("⁨${face.title}⁩", color = colors.onSurface, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(face.category, style = type.labelMedium, color = colors.onSurfaceVariant)
            val secondaryFacts = face.facts - face.headingFacts.toSet()
            if (secondaryFacts.isNotEmpty()) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(ViewerSurfaceTokens.compactGap),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                secondaryFacts.forEach { fact ->
                    Text(fact, Modifier.clip(shape).background(colors.onSurface.copy(alpha = .07f))
                        .padding(horizontal = 8.dp, vertical = 3.dp), color = colors.onSurface, style = type.labelSmall)
                }
            }
            face.note?.let { Text(it, style = type.labelMedium, color = colors.onSurfaceVariant) }
        }
        when {
            face.label != null -> Text(face.label, color = colors.primary, style = type.labelMedium)
            active || onPlay != null -> Box(
                Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (active) colors.primary.copy(alpha = .24f) else Color.White.copy(alpha = .08f)),
                contentAlignment = Alignment.Center,
            ) {
                ViewerIcon(if (active) ViewerGlyph.Check else ViewerGlyph.FilledPlay, colors.onSurface, Modifier.size(18.dp))
            }
        }
    }
}
