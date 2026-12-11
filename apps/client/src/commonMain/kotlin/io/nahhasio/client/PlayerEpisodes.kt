package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal class PlayerEpisodes(
    val release: String,
    val selectedIndex: Int,
    val content: LazyListScope.(dismiss: () -> Unit) -> Unit,
)

internal fun playerEpisodes(
    work: WorkRoute?, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): PlayerEpisodes? {
    val detail = work?.detail ?: return null
    val episode = work.episode ?: return null
    val part = detail.installments.firstOrNull { it.id == work.installmentId } ?: return null
    val selectedIndex = part.episodes.indexOfFirst { it.id == episode.id }
    if (selectedIndex < 0) return null
    val viewing = work.viewing?.units.orEmpty().filter { it.installmentId == part.id }.associateBy { it.episodeId }
    return PlayerEpisodes(part.title, selectedIndex) { dismiss ->
        items(part.episodes, key = { it.id }) { item ->
            val current = item.id == episode.id
            val selectable = !current && detail.playbackChoice(part.id, item.id) != null
            val unit = viewing[item.id]
            val color = if (current) Color(0xFF363638) else Color(0xFF242426)
            Surface(onClick = { dismiss(); model.switchWatchEpisode(item.id) }, enabled = selectable,
                modifier = Modifier.fillMaxWidth().then(if (selectable) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .semantics { selected = current },
                shape = RoundedCornerShape(16.dp), color = color,
                border = BorderStroke(1.dp, if (current) playerInk.copy(alpha = .72f) else viewerLine)) {
                Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val still = item.still ?: detail.banner
                    Box(Modifier.width(108.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp))) {
                        if (still != null) CatalogArtwork(still, 320, Modifier.matchParentSize(), model, decodeImage)
                        Surface(Modifier.align(Alignment.BottomStart).padding(4.dp), color = Color(0xD91B1B22),
                            shape = RoundedCornerShape(5.dp)) {
                            Text(episodeLabel(item.number).removePrefix("الحلقة "), Modifier.padding(horizontal = 5.dp), color = Color.White,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val title = item.title?.takeIf(String::isNotBlank)
                        Text(title ?: episodeLabel(item.number),
                            color = playerInk, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        val caption = if (current) "قيد المشاهدة" else item.releaseDate?.let { "⁦$it⁩" }
                        caption?.let { Text(it, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        item.summary.takeIf(String::isNotBlank)?.let {
                            Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (current) ViewerIcon(ViewerGlyph.Play, playerInk, Modifier.size(16.dp))
                    else if (unit?.isPlayed == true) ViewerIcon(ViewerGlyph.Tick, Color(0xFF72D8AA), Modifier.size(16.dp))
                }
            }
        }
    }
}
