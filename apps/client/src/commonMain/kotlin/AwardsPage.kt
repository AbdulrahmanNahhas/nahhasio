package io.nahhasio.client

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.AwardEntry
import io.nahhasio.client.ui.*

@Composable
internal fun AwardsPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val route = state.route as? ViewerRoute.Detail
    val archive = state.awardArchive?.takeIf { it.slug == route?.id }
    val program = archive?.program
    val directory = state.awards.result
    val page = state.awards.page
    fun changePage(next: Int) {
        grid.requestScrollToItem(0)
        model.changeAwardsPage(next)
    }
    DiscoveryGrid(layout, grid, columns = 1) {
        fullWidth("awards-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.canGoBack) WorkBack(model::back, if (route == null) "رجوع" else "كل الجوائز")
                ViewerPageHeading(program?.name ?: route?.title ?: "الجوائز",
                    if (route == null) "الجهات المانحة والأعمال الفائزة في مكتبتك"
                    else "الفائزون والترشيحات حسب السنة", ViewerGlyph.Award)
                if (state.busy) Status("جارٍ تحميل نتائج الجوائز…")
                state.error?.let { error ->
                    Status(error.message, error = true)
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { changePage(if (route == null) page else 1) },
                        enabled = !state.busy)
                }
            }
        }

        if (route == null) {
            for (provider in directory?.programs.orEmpty()) fullWidth("program:${provider.slug}") {
                val destination = ViewerRoute.Detail.of(ViewerDetail.Award, provider.slug, provider.name)
                val open = destination?.let { { model.navigate(it) } }
                if (provider.propertyEntries.isEmpty()) {
                    WorkSectionLink(provider.name, ViewerGlyph.Award, enabled = open != null) { open?.invoke() }
                } else ViewerShelf(provider.name, layout, open = open, inset = 0.dp, edgeClearance = 10.dp,
                    controls = { DesignBadge("⁦${provider.workCount}⁩ عمل") }) {
                    items(provider.propertyEntries, key = { it.id }) { entry ->
                        AwardCard(entry, model, decodeImage, Modifier.width(if (layout.narrow) 150.dp else 178.dp),
                            caption = "⁨${entry.category}⁩ · ${awardYearLabel(entry.year?.toString())}")
                    }
                }
            }
            if (!state.busy && directory?.programs?.isEmpty() == true) fullWidth("awards-empty") {
                DesignEmpty("لا توجد جوائز في هذه الصفحة", "ستظهر هنا الجهات التي لديها أعمال مكرّمة في مكتبتك.", ViewerGlyph.Award)
            }
            val pages = (((directory?.totalPrograms ?: 0).toLong() + awardDirectoryPageSize - 1) / awardDirectoryPageSize)
                .toInt().coerceIn(1, discoveryPageLimit)
            if (page > 1 || pages > 1) fullWidth("awards-pagination") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    DesignPagination(page, pages) { if (!state.busy) changePage(it) }
                }
            }
        } else if (archive?.ready == true) {
            if (program == null) fullWidth("archive-empty") {
                DesignEmpty("الأرشيف غير متاح", "لا توجد نتائج مسجّلة لهذه الجهة في المكتبة.", ViewerGlyph.Award)
            } else fullWidth("archive-years") {
                AwardYearShelf(archive, layout, state.busy, model, decodeImage) { year ->
                    grid.requestScrollToItem(0)
                    model.changeAwardYear(year)
                }
            }
        }
    }
}

@Composable
private fun AwardYearShelf(
    archive: AwardArchiveState, layout: ViewerLayout, busy: Boolean, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, changeYear: (String) -> Unit,
) {
    val program = archive.program ?: return
    val year = archive.year ?: return
    val availableCategories = remember(archive.columns) {
        archive.columns.flatMap { it.entries }.associate { it.categoryKey to it.category }
            .entries.sortedBy { it.value }.associate { it.key to it.value }
    }
    var selectedCategory by rememberSaveable(archive.slug) { mutableStateOf<String?>(null) }
    val category = selectedCategory?.takeIf { it in availableCategories }
    val anchorIndex = program.years.indexOf(year)
    val nextGroup = program.years.getOrNull(anchorIndex + awardYearWindowSize)
    val previousGroup = program.years.getOrNull((anchorIndex - awardYearWindowSize).coerceAtLeast(0))
        ?.takeUnless { it == year }
    val width = if (layout.narrow) (layout.width * .68f).coerceIn(142.dp, 188.dp) else 190.dp
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (program.years.size > 1) {
                ViewerChoice("اذهب إلى سنة", year, program.years, ::awardYearLabel, Modifier.width(156.dp),
                    leading = ViewerGlyph.Calendar, selectedLabel = "اذهب إلى سنة", enabled = !busy,
                    choose = { if (it != year) changeYear(it) })
            }
            if (availableCategories.size > 1 || category != null) {
                ViewerChoice("الفئات المعروضة", category, listOf(null) + availableCategories.keys,
                    { availableCategories[it] ?: "كل الفئات المعروضة" },
                    Modifier.width(200.dp), leading = ViewerGlyph.Layers, enabled = !busy, choose = { selectedCategory = it })
            }
            previousGroup?.let { WorkButton("سنوات أحدث", ViewerGlyph.Back, { changeYear(it) }, enabled = !busy) }
            nextGroup?.let { WorkButton("سنوات أقدم", ViewerGlyph.Forward, { changeYear(it) }, enabled = !busy) }
        }
        key(year) {
            ViewerShelf("السنوات", layout, inset = 0.dp, gap = 18.dp, edgeClearance = 10.dp) {
                items(archive.columns, key = { it.year }) { column ->
                    AwardYearEntries(column, category, busy, model, decodeImage, Modifier.width(width))
                }
            }
        }
    }
}

@Composable
private fun AwardYearEntries(
    column: AwardYearColumn, category: String?, busy: Boolean, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, modifier: Modifier,
) {
    val (winners, nominees) = remember(column.entries, category) {
        column.entries.filter { category == null || it.categoryKey == category }.partition { it.isWinner }
    }
    var showWinners by rememberSaveable(category) { mutableStateOf(false) }
    var nomineeLimit by rememberSaveable(category) { mutableIntStateOf(3) }
    val showMore = nominees.size > nomineeLimit || column.hasMore
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(awardYearLabel(column.year), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        DesignBadge(if (winners.size > 1) "الفائزون" else "الفائز", emphasized = winners.isNotEmpty())
        if (winners.isEmpty()) {
            val label = when {
                column.error != null && column.entries.isEmpty() -> "تعذّر تحميل هذه السنة"
                column.hasMore -> "لا يوجد فائز في النتائج المعروضة"
                else -> "لا يوجد فائز مسجّل"
            }
            ViewerPagePanel(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                Text(label, color = Design.current.colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            for (entry in if (showWinners) winners else winners.take(1)) key(entry.id) {
                AwardCard(entry, model, decodeImage, Modifier.fillMaxWidth(), entry.category)
            }
            if (winners.size > 1) DesignAction(if (showWinners) "عرض الفائز الأول" else "كل الفائزين (⁦${winners.size}⁩)",
                { showWinners = !showWinners }, tone = ActionTone.Secondary, size = ActionSize.Small)
        }
        ViewerDivider()
        Text("الترشيحات", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        if (nominees.isEmpty() && column.error == null) {
            Text(if (column.hasMore) "لا توجد ترشيحات في النتائج المعروضة" else "لا توجد ترشيحات مسجّلة",
                color = Design.current.colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        for (entry in nominees.take(nomineeLimit)) key(entry.id) {
            AwardCard(entry, model, decodeImage, Modifier.fillMaxWidth(), entry.category)
        }
        if (column.error != null) {
            WorkButton("إعادة المحاولة", ViewerGlyph.Reset, { model.moreAwardEntries(column.year) }, enabled = !busy, compact = true)
        } else if (showMore) {
            DesignAction("مزيد من النتائج", {
                if (nominees.size > nomineeLimit) nomineeLimit += 3
                else model.moreAwardEntries(column.year)
            }, tone = ActionTone.Secondary, size = ActionSize.Small, enabled = !busy)
        }
        if (nomineeLimit > 3 && nominees.size > 3) {
            DesignAction("عرض ترشيحات أقل", { nomineeLimit = 3 }, tone = ActionTone.Ghost, size = ActionSize.Small)
        }
    }
}

private fun awardYearLabel(year: String?) = if (year == null || year == "undated") "بلا سنة" else "⁦$year⁩"
private val AwardEntry.isWinner get() = result == AwardEntry.Result.winner

@Composable
internal fun AwardCard(
    entry: AwardEntry, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, modifier: Modifier,
    caption: String? = null,
) {
    val open = { model.openWork(entry.workId, entry.installmentId) }
    val context = listOfNotNull(
        caption ?: "${if (entry.isWinner) "فائز" else "ترشيح"} · ${awardYearLabel(entry.year?.toString())}",
        entry.installmentTitle?.takeIf { it.isNotBlank() && !it.trim().equals(entry.title.trim(), ignoreCase = true) },
    ).joinToString(" · ")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val work = entry.work
        if (work != null) {
            CatalogCard(work, model, decodeImage, BrowseDisplay(), Modifier.fillMaxWidth(), open = open)
        } else {
            val art by rememberCatalogBitmapId(entry.posterId, 320, model, decodeImage)
            WorkPosterCard(entry.title, context, art, Modifier.fillMaxWidth(), liftActions = buildList {
                add(CardLiftAction(if (entry.installmentId == null) "فتح العمل" else "فتح الإصدار", ViewerGlyph.Browse, open))
                if (entry.installmentId != null) add(CardLiftAction("صفحة العمل", ViewerGlyph.Layers) { model.openWork(entry.workId) })
            }, expandOnHover = true, open = open)
        }
        if (work != null && context.isNotBlank()) {
            Text(context, Modifier.padding(horizontal = 2.dp), color = Design.current.colors.muted,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}
