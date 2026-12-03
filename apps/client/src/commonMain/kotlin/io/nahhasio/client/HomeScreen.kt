package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Artwork
import io.nahhasio.client.api.model.HomeViewingItem
import io.nahhasio.client.api.model.WorkSummary

@Composable
internal fun Home(state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout) {
    val feed = state.home
    val featured = feed?.featured.orEmpty()
    val hero = featured.firstOrNull()
    val resume = feed?.resume.orEmpty().filter { it.positionSeconds > 0 && !it.isPlayed }
    val next = feed?.nextUp.orEmpty()
    val viewed = (resume + next).map { it.work.id }.toSet()
    val following = feed?.followingEpisodes.orEmpty().filterNot { it.work.id in viewed }
    val followingKeys = following.map { it.homeKey }.toSet()
    val recent = feed?.recentEpisodes.orEmpty().filterNot { it.work.id in viewed || it.homeKey in followingKeys }
    val recommended = feed?.recommendations?.items.orEmpty()
    val upcoming = feed?.upcoming.orEmpty()
    val pictureWidth = if (layout.narrow) 158.dp else 214.dp
    val posterWidth = if (layout.narrow) 112.dp else 145.dp
    LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (layout.narrow) 24.dp else 36.dp),
        contentPadding = PaddingValues(bottom = 26.dp + LocalFloatingBarClearance.current),
    ) {
        if (hero != null) item(key = "home-hero") {
            val background = MaterialTheme.colorScheme.background
            val title = catalogTitle(hero, null, false)
            Box(Modifier.fillMaxWidth().height(layout.heroHeight + 60.dp), contentAlignment = Alignment.BottomStart) {
                CatalogArtwork(hero.banner ?: hero.poster, if (layout.wide) 1280 else 640,
                    Modifier.matchParentSize(), model, decodeImage, rounded = false)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to background.copy(alpha = .14f), .38f to background.copy(alpha = .24f), 1f to background,
                )))
                Column(Modifier.widthIn(max = 620.dp).padding(layout.gutter),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مختارات المكتبة", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text("⁨$title⁩", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (hero.summary.isNotBlank() && !layout.short) {
                        Text(hero.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Button(onClick = { model.openWork(hero.id) }) { Text("عرض العمل") }
                }
            }
        } else item(key = "home-heading") {
            Text("الرئيسية", Modifier.padding(layout.gutter).semantics { heading() },
                style = MaterialTheme.typography.headlineLarge)
        }
        if (state.busy || state.error != null) item(key = "home-state") {
            Column(Modifier.padding(horizontal = layout.gutter)) {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let {
                    Status(it.message, error = true)
                    TextButton(onClick = { model.navigate(ViewerDestination.Home) }) { Text("إعادة المحاولة") }
                }
            }
        }
        if (resume.isNotEmpty()) item(key = "home-resume") {
            HomeViewingShelf("متابعة المشاهدة", resume, layout, pictureWidth, model, decodeImage, resume = true)
        }
        if (next.isNotEmpty()) item(key = "home-next") {
            HomeViewingShelf("التالي للمشاهدة", next, layout, pictureWidth, model, decodeImage)
        }
        if (following.isNotEmpty()) item(key = "home-following") {
            HomeViewingShelf("جديد ما تتابعه", following, layout, pictureWidth, model, decodeImage)
        }
        if (recent.isNotEmpty()) item(key = "home-recent") {
            HomeViewingShelf("أحدث الحلقات", recent, layout, pictureWidth, model, decodeImage)
        }
        if (recommended.isNotEmpty()) item(key = "home-recommended") {
            HomeWorksShelf("قد يعجبك", recommended, layout, posterWidth, model, decodeImage)
        }
        if (upcoming.isNotEmpty()) item(key = "home-upcoming") {
            HomeShelf("قريبًا", layout) {
                items(upcoming, key = { it.id }) { part ->
                    HomePicture(part.workTitleAr?.takeIf(String::isNotBlank) ?: part.workTitle,
                        listOfNotNull(part.title.takeIf(String::isNotBlank), part.releaseDate).joinToString(" · "),
                        part.banner ?: part.poster, null, pictureWidth, model, decodeImage) {
                        model.openWork(part.workId, part.id)
                    }
                }
            }
        }
        if (featured.isNotEmpty()) item(key = "home-featured") {
            HomeWorksShelf("مختارات المكتبة", featured, layout, posterWidth, model, decodeImage)
        }
        item(key = "home-browse") {
            TextButton(onClick = { model.navigate(ViewerDestination.Browse) }, Modifier.padding(horizontal = layout.gutter)) {
                Text("تصفّح المكتبة")
            }
        }
    }
}

private val HomeViewingItem.homeKey: String get() = episodeId ?: installmentId

@Composable
private fun HomeShelf(title: String, layout: ViewerLayout, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.padding(horizontal = layout.gutter).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
        LazyRow(contentPadding = PaddingValues(horizontal = layout.gutter),
            horizontalArrangement = Arrangement.spacedBy(layout.posterGap), content = content)
    }
}

@Composable
private fun HomeWorksShelf(
    title: String, works: List<WorkSummary>, layout: ViewerLayout, width: androidx.compose.ui.unit.Dp,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    HomeShelf(title, layout) {
        items(works, key = { it.id }) { work ->
            CatalogCard(work, model, decodeImage, BrowseDisplay(), Modifier.width(width),
                openReleases = if (work.installmentCount > 0) ({ model.openWork(work.id, showReleases = true) }) else null) {
                model.openWork(work.id)
            }
        }
    }
}

@Composable
private fun HomeViewingShelf(
    title: String, entries: List<HomeViewingItem>, layout: ViewerLayout, width: androidx.compose.ui.unit.Dp,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, resume: Boolean = false,
) {
    HomeShelf(title, layout) {
        items(entries, key = { it.homeKey }) { item ->
            val part = item.episodeTitle?.takeIf(String::isNotBlank)
                ?: item.episodeNumber?.let { "الحلقة ⁦$it⁩" } ?: item.installmentTitle
            val progress = if (resume) item.durationSeconds?.takeIf { it > 0 }
                ?.let { (item.positionSeconds.toFloat() / it).coerceIn(0f, 1f) } else null
            HomePicture(catalogTitle(item.work, null, false), part, item.artwork ?: item.work.banner ?: item.work.poster,
                progress, width, model, decodeImage) { model.openViewingItem(item, resume) }
        }
    }
}

@Composable
private fun HomePicture(
    title: String, subtitle: String, artwork: Artwork?, progress: Float?, width: androidx.compose.ui.unit.Dp,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, open: () -> Unit,
) {
    Surface(onClick = open, modifier = Modifier.width(width).pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                CatalogArtwork(artwork, 640, Modifier.matchParentSize(), model, decodeImage, rounded = false)
                if (progress != null) LinearProgressIndicator(progress = { progress },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp))
            }
            Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text("⁨$title⁩", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("⁨$subtitle⁩", style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
