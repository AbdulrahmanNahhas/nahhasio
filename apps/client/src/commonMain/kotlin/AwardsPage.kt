package io.nahhasio.client

import androidx.compose.runtime.key
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerPageHeading
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkSectionLink
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.AwardEntry

@Composable
internal fun AwardsPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val route = state.route as? ViewerRoute.Detail
    val archive = state.awardArchive?.takeIf { it.slug == route?.id }
    val program = archive?.program
    val directory = state.awards.result
    val page = if (route == null) state.awards.page else archive?.page ?: 1
    val total = if (route == null) directory?.totalPrograms ?: 0 else program?.totalEntries ?: 0
    val size = if (route == null) awardDirectoryPageSize else awardArchivePageSize
    fun changePage(next: Int) {
        grid.requestScrollToItem(0)
        model.changeAwardsPage(next)
    }
    val columns = if (route == null) 1 else
        ((minOf(layout.contentWidth, layout.width) - layout.gutter * 2) / (layout.posterMinWidth + layout.posterGap))
            .toInt().coerceIn(2, 7)
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("awards-header") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (state.canGoBack) WorkBack(model::back, if (route == null) "رجوع" else "كل الجوائز")
                ViewerPageHeading(program?.name ?: route?.title ?: "الجوائز",
                    if (route == null) "الجهات المانحة والأعمال الفائزة في مكتبتك" else "أرشيف الفائزين والترشيحات حسب السنة والفئة",
                    ViewerGlyph.Award)
                val year = program?.selectedYear
                if (year != null) {
                    Text("سنة الجائزة", style = MaterialTheme.typography.labelLarge)
                    key(program.years, year) {
                        val years = rememberLazyListState(program.years.indexOf(year).coerceAtLeast(0))
                        LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = years,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(program.years, key = { it }) { option ->
                                DesignAction(if (option == "undated") "بلا سنة" else "⁦$option⁩", {
                                    if (option != year) {
                                        grid.requestScrollToItem(0)
                                        model.changeAwardYear(option)
                                    }
                                }, tone = ActionTone.Secondary, size = ActionSize.Small, selected = option == year)
                            }
                        }
                    }
                }
            }
        }
        if (route == null) for (item in directory?.programs.orEmpty()) fullWidth("program:${item.slug}") {
            val detail = ViewerRoute.Detail.of(ViewerDetail.Award, item.slug, item.name)
            if (item.propertyEntries.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorkSectionLink(item.name, ViewerGlyph.Award, enabled = detail != null) { detail?.let(model::navigate) }
                    Text("⁦${item.workCount}⁩ عمل مرتبط · لا توجد أعمال فائزة مسجّلة",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            } else ViewerShelf(item.name, layout, open = detail?.let { { model.navigate(it) } }, inset = 0.dp) {
                items(item.propertyEntries, key = { it.id }) { entry ->
                    AwardCard(entry, model, decodeImage, Modifier.width(if (layout.narrow) 146.dp else 178.dp), showCategory = true)
                }
            }
        }
        if (program != null) for ((key, entries) in program.propertyEntries.groupBy { it.categoryKey }) {
            fullWidth("category:$key") {
                Text(entries.first().category, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            items(entries, key = { "award:${it.id}" }) { entry ->
                AwardCard(entry, model, decodeImage, Modifier.fillMaxWidth())
            }
        }
        fullWidth("awards-status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.busy -> Status("جارٍ تحميل الجوائز…")
                    state.error != null -> {
                        Status(state.error.message, error = true)
                        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { changePage(page) })
                    }
                    route == null && directory?.programs?.isEmpty() == true -> Status("لا توجد جوائز في هذه الصفحة.")
                    archive?.ready == true && program == null -> Status("هذه الجهة غير متاحة في المكتبة.")
                    program?.propertyEntries?.isEmpty() == true -> Status("لا توجد نتائج لهذه السنة والصفحة.")
                }
                if (page > 1 || page.toLong() * size < total) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        WorkButton("السابق", ViewerGlyph.Back, { changePage(page - 1) }, enabled = page > 1 && !state.busy)
                        Text("الصفحة ⁦$page⁩", style = MaterialTheme.typography.labelLarge)
                        WorkButton("التالي", ViewerGlyph.Forward, { changePage(page + 1) }, enabled = page.toLong() * size < total && !state.busy)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AwardCard(entry: AwardEntry, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    modifier: Modifier, showCategory: Boolean = false,
) {
    val art by rememberCatalogBitmapId(entry.posterId, 320, model, decodeImage)
    val colors = MaterialTheme.colorScheme
    val winning = entry.result.value == "winner"
    val caption = listOfNotNull(
        if (winning) "فائز" else "ترشيح",
        entry.year?.let { "⁦$it⁩" },
        entry.installmentTitle?.takeIf(String::isNotBlank),
    ).joinToString(" · ")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val open = { model.openWork(entry.workId, entry.installmentId) }
        WorkPosterCard(entry.title, caption, art, liftActions = buildList {
            add(CardLiftAction(if (entry.installmentId != null) "فتح الإصدار" else "فتح العمل", ViewerGlyph.Browse, open))
            if (entry.installmentId != null) {
                add(CardLiftAction("صفحة العمل", ViewerGlyph.Layers) { model.openWork(entry.workId) })
            }
        }, open = open)
        if (showCategory) Text(entry.category, Modifier.padding(horizontal = 2.dp),
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
