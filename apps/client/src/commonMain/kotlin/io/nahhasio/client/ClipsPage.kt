package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.Trailer
import io.nahhasio.client.api.model.TrailersPage
import io.nahhasio.client.ui.*

internal const val clipPageSize = 24

internal enum class ClipCategory(val label: String, val wire: String?) {
    Music("الشارات والأغاني", "music"), Trailers("الإعلانات التشويقية", "trailer"), All("الكل", null),
}

internal data class ClipsState(
    val category: ClipCategory = ClipCategory.Music,
    val query: String = "",
    val page: Int = 1,
    val result: TrailersPage? = null,
)

@Composable
internal fun ClipsPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val route = state.route as? ViewerRoute.Detail
    val clipWork = state.clipWork?.takeIf { it.id == route?.id }
    val selection = state.clips
    val result = selection.result
    var query by remember(selection.query) { mutableStateOf(selection.query) }
    fun search(category: ClipCategory = selection.category, page: Int = 1, term: String = query) {
        if (state.busy) return
        grid.requestScrollToItem(0)
        model.changeClips(category, term, page)
    }

    DiscoveryGrid(layout, grid, columns = if (layout.narrow) 1 else 3) {
        fullWidth("clips-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back)
                ViewerPageHeading(clipWork?.displayTitle() ?: route?.title ?: "الشارات والإعلانات",
                    "المقاطع المسجّلة في مكتبة نحّاسيو", ViewerGlyph.Music)
                if (route == null) {
                    ViewerSegments(ClipCategory.entries, selection.category, { it.label }, { search(it) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewerField(query, { query = it.take(200) }, Modifier.weight(1f), label = "البحث عن مقطع")
                        WorkButton("بحث", ViewerGlyph.Search, { search() }, enabled = !state.busy)
                    }
                }
            }
        }
        if (route == null) items(result?.items.orEmpty(), key = { it.trailer.id }) { entry ->
            ClipCard(entry.trailer) {
                val artwork = entry.work.banner ?: entry.work.poster
                if (artwork != null) {
                    CatalogArtwork(artwork, 480, Modifier.fillMaxWidth().aspectRatio(16f / 9f), model, decodeImage)
                }
                WorkSectionLink(catalogTitle(entry.work, null, false), ViewerGlyph.Browse) { model.openWork(entry.work.id) }
            }
        } else items(clipWork?.trailers.orEmpty(), key = { it.id }) { trailer ->
            ClipCard(trailer)
        }
        fullWidth("clips-status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.busy -> Status("جارٍ تحميل المقاطع…")
                    state.error != null -> {
                        Status(state.error.message, error = true)
                        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::retryDiscovery)
                    }
                    route == null && result?.items?.isEmpty() == true || clipWork?.trailers?.isEmpty() == true ->
                        Status("لا توجد مقاطع.")
                }
                if (!state.busy && route == null && result != null && result.total > clipPageSize) {
                    val pages = ((result.total.toLong() + clipPageSize - 1) / clipPageSize)
                        .coerceAtMost(discoveryPageLimit.toLong()).toInt()
                    DesignPagination(selection.page, pages) { page -> search(selection.category, page, selection.query) }
                }
            }
        }
    }
}

@Composable
private fun ClipCard(trailer: Trailer, context: @Composable ColumnScope.() -> Unit = {}) {
    val uri = LocalUriHandler.current
    var failed by remember(trailer.id) { mutableStateOf(false) }
    DesignPanel {
        context()
        Text(trailer.title, style = MaterialTheme.typography.titleMedium)
        trailer.language?.takeIf(String::isNotBlank)?.let { Text(it, color = Design.current.colors.muted) }
        WorkButton("فتح في يوتيوب", ViewerGlyph.External, {
            failed = runCatching { uri.openUri("https://www.youtube.com/watch?v=${trailer.youtubeVideoId}") }.isFailure
        }, enabled = youtubeVideoId.matches(trailer.youtubeVideoId))
        if (failed) Status("تعذّر فتح الرابط.", error = true)
    }
}
