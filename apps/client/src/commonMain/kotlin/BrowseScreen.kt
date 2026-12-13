package io.nahhasio.client

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignEmpty
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ViewerSegments
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.BrowseToolbarButton
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.viewerLine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.FacetGroup
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun Browse(
    state: ViewerState,
    model: ViewerViewModel,
    grid: LazyGridState,
    query: String,
    changeQuery: (String) -> Unit,
    decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout,
    searchFocus: FocusRequester,
    returnFocus: String?,
    focused: () -> Unit,
    display: BrowseDisplay,
    changeDisplay: (BrowseDisplay) -> Unit,
    openWork: (CatalogEntry, Boolean) -> Unit,
) {
    val current = state.browse
    val page = current.page
    val search = { model.browse(query) }
    LaunchedEffect(query, current.query) {
        if (query.trim() != current.query) {
            delay(220)
            search()
        }
    }
    val changeOptions: (BrowseOptions) -> Unit = { model.browse(query, options = it) }
    var showFilters by remember { mutableStateOf(false) }
    val filtersFocus = remember { FocusRequester() }
    var restoreFiltersFocus by remember { mutableStateOf(false) }
    var filterLabels by remember(state.library, state.viewerAccountId, current.options.view, current.options.filters.privacy) {
        mutableStateOf<Map<String, FacetGroup>>(emptyMap())
    }
    val fetchFilters: suspend (BrowseOptions) -> io.nahhasio.client.api.model.FacetCatalog? = { options ->
        model.browseFacets(options)?.also { catalog ->
            if (options.view == current.options.view && options.filters.privacy == current.options.filters.privacy) {
                filterLabels = catalog.groups.associateBy { it.key }
            }
        }
    }
    LaunchedEffect(current.options.view, current.options.filters.privacy, current.options.filters.facets.isNotEmpty(), showFilters) {
        if (!showFilters && current.options.filters.facets.isNotEmpty() && filterLabels.isEmpty()) {
            try {
                fetchFilters(current.options.copy(filters = BrowseFilters(privacy = current.options.filters.privacy), publicOnly = false))
            } catch (_: ViewerException) {
                // Applied filters remain removable while labels are unavailable.
            }
        }
    }
    if (showFilters) {
        BrowseFiltersDialog(current.options, layout, state.viewerIsAdmin, !state.busy, fetchFilters,
            preview = { model.previewBrowse(query, it) }, dismiss = {
            showFilters = false
            restoreFiltersFocus = true
        }) {
            changeOptions(current.options.withAdvancedFilters(it))
        }
    }
    val entries = page?.items.orEmpty()
    val columns = if (display.table) 1 else display.columns(layout)
    val cardGap = layout.posterGap
    val cellWidth = if (columns == 1) {
        Modifier.wrapContentWidth(Alignment.Start).width(display.singleColumnWidth(layout))
    } else Modifier.fillMaxWidth()
    var showSkeleton by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy, page == null) {
        showSkeleton = false
        if (state.busy && page == null) {
            delay(160)
            showSkeleton = true
        }
    }
    val skeletonAlpha = if (showSkeleton) rememberInfiniteTransition(label = "Browse loading").animateFloat(
        initialValue = .45f, targetValue = .88f,
        animationSpec = infiniteRepeatable(tween(740), RepeatMode.Reverse), label = "Browse placeholder opacity",
    ) else null
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = grid,
        contentPadding = PaddingValues(
            start = layout.gutter, end = layout.gutter,
            top = if (layout.short) 12.dp else 28.dp,
            bottom = (if (layout.short) 12.dp else 28.dp) + LocalFloatingBarClearance.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(cardGap),
        verticalArrangement = Arrangement.spacedBy(if (display.table) 4.dp else cardGap),
    ) {
        item(key = "browse-header", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BrowseHeader(current, query, changeQuery, searchFocus, search, display, changeDisplay, changeOptions,
                    filterLabels = filterLabels, filtersFocus = filtersFocus,
                    openFilters = { showFilters = true })
                LaunchedEffect(restoreFiltersFocus) {
                    if (restoreFiltersFocus) {
                        withFrameNanos { }
                        filtersFocus.requestFocus()
                        restoreFiltersFocus = false
                    }
                }
                if (page != null) {
                    Box(Modifier.fillMaxWidth().height(2.dp)) {
                        if (state.busy) LinearProgressIndicator(Modifier.fillMaxSize())
                    }
                }
                state.error?.let {
                    Status(it.message, error = true)
                    ViewerAction(style = ViewerActionStyle.Text, onClick = search) { Text("إعادة المحاولة") }
                }
                if (page?.items?.isEmpty() == true && !state.busy && state.error == null) {
                    val reset = current.options.copy(
                        watch = BrowseWatch.All, library = BrowseLibrary.All, releasedOnly = false,
                        filters = BrowseFilters(privacy = current.options.filters.privacy),
                    )
                    val constrained = current.options != reset || query.isNotBlank()
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesignEmpty("لا توجد نتائج مطابقة",
                            if (constrained) "جرّب اسمًا أقصر أو امسح البحث وعوامل التصفية." else "لا توجد أعمال في هذا العرض حاليًا.",
                            ViewerGlyph.Search)
                        if (constrained) DesignAction("مسح البحث وعوامل التصفية", {
                            changeQuery("")
                            model.browse("", options = reset)
                        }, tone = ActionTone.Outline, icon = ViewerGlyph.Reset)
                    }
                }
            }
        }
        if (skeletonAlpha != null) {
            items(if (display.table) 5 else columns * 2, key = { "loading:$it" }) { index ->
                val placeholder = if (display.table) Modifier.fillMaxWidth().height(44.dp)
                else cellWidth.aspectRatio(display.artwork.ratio)
                Box(placeholder.clip(RoundedCornerShape(if (display.table) 10.dp else 17.dp))
                    .graphicsLayer { alpha = skeletonAlpha.value }
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .then(if (index == 0) Modifier.semantics {
                        contentDescription = "جارٍ تحميل النتائج"
                        liveRegion = LiveRegionMode.Polite
                    } else Modifier))
            }
        }
        val sections = entries.groupBy { it.groupKey.orEmpty() }
        val totals = page?.groups.orEmpty().associate { it.key to it.count }
        for ((key, groupEntries) in sections) {
            if (current.options.group != BrowseGroup.None) item(key = "group:$key", span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(current.options.group.title(key), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    totals[key]?.let { Text("⁦$it⁩", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (display.table) item(key = "heading:$key", span = { GridItemSpan(maxLineSpan) }) {
                BrowseTableLine(null, display, layout, model, decodeImage)
            }
            items(groupEntries, key = { it.browseKey }) { entry ->
                val work = entry.work
                val focus = remember { FocusRequester() }
                LaunchedEffect(returnFocus) {
                    if (returnFocus == entry.browseKey) {
                        withFrameNanos { }
                        if (focus.requestFocus()) focused()
                    }
                }
                if (display.table) {
                    BrowseTableLine(entry, display, layout, model, decodeImage, Modifier.focusRequester(focus),
                        enabled = !state.busy, open = { openWork(entry, false) })
                } else {
                    CatalogCard(work, model, decodeImage, display,
                        cellWidth.focusRequester(focus),
                        entry = entry, enabled = !state.busy,
                        openReleases = if (work.installmentCount > 0) ({ openWork(entry, true) }) else null,
                    ) { openWork(entry, false) }
                }
            }
        }
        if (page != null && (page.page > 1 || page.page.toLong() * browsePageSize < page.total)) {
            item(key = "browse-pages", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerAction(style = ViewerActionStyle.Text,
                        onClick = { model.browse(current.query, page.page - 1) },
                        enabled = !state.busy && page.page > 1,
                    ) { Text("السابق") }
                    Text("صفحة ⁦${page.page}⁩")
                    ViewerAction(style = ViewerActionStyle.Text,
                        onClick = { model.browse(current.query, page.page + 1) },
                        enabled = !state.busy && page.page.toLong() * browsePageSize < page.total,
                    ) { Text("التالي") }
                }
            }
        }
    }
}

@Composable
private fun BrowseHeader(
    state: BrowseState,
    query: String,
    editQuery: (String) -> Unit,
    searchFocus: FocusRequester,
    submit: () -> Unit,
    display: BrowseDisplay,
    changeDisplay: (BrowseDisplay) -> Unit,
    changeOptions: (BrowseOptions) -> Unit,
    filterLabels: Map<String, FacetGroup>,
    filtersFocus: FocusRequester,
    openFilters: () -> Unit,
) {
    val options = state.options
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val compact = width < 600.dp
        val title: @Composable (Modifier) -> Unit = { modifier ->
            FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(if (options.library == BrowseLibrary.All) "تصفّح المكتبة" else options.library.label,
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("⁦${state.page?.total ?: "…"}⁩ ${options.view.resultLabel}",
                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (compact) {
                title(Modifier.fillMaxWidth())
                ViewerCatalogSearch(query, editQuery, searchFocus, submit, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    title(Modifier.weight(1f))
                    ViewerCatalogSearch(query, editQuery, searchFocus, submit, Modifier.width(minOf(386.dp, width * .42f)))
                }
            }
            val gap = 8.dp
            val choiceWidth = if (width < 660.dp) ((width - gap) / 2).coerceAtLeast(0.dp) else 152.dp
            val actionsInline = width >= 1040.dp
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically) {
                ViewerChoice("فئة المكتبة", options.library, BrowseLibrary.entries, BrowseLibrary::label, Modifier.width(choiceWidth)) {
                    changeOptions(options.copy(library = it))
                }
                ViewerChoice("حالة المشاهدة", options.watch, BrowseWatch.entries, BrowseWatch::label, Modifier.width(choiceWidth),
                    selectedLabel = if (options.hasAdvancedWatch) "تصفية متعددة" else null) {
                    changeOptions(options.withWatch(it))
                }
                ViewerChoice("ترتيب النتائج", options.sort, BrowseSort.entries, BrowseSort::label, Modifier.width(choiceWidth)) {
                    changeOptions(options.copy(sort = it))
                }
                ViewerChoice("تجميع النتائج", options.group, BrowseGroup.entries, BrowseGroup::label, Modifier.width(choiceWidth)) {
                    changeOptions(options.copy(group = it))
                }
                FlowRow(
                    if (actionsInline) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(gap),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    BrowseToolbarButton(
                        if (options.filters.count == 0) "تصفية النتائج" else "تصفية النتائج · ⁦${options.filters.count}⁩",
                        openFilters, modifier = Modifier.focusRequester(filtersFocus), leading = ViewerGlyph.Settings,
                    )
                    BrowseDisplaySettings(display, changeDisplay)
                    BrowseViewSelector(options.view) { changeOptions(options.copy(view = it)) }
                }
            }
            AppliedBrowseFilters(options, filterLabels, change = changeOptions)
        }
    }
}

@Composable
private fun BrowseViewSelector(selected: BrowseView, change: (BrowseView) -> Unit) {
    if (Design.current.phantom) {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BrowseView.entries.forEach { view ->
                DesignAction(view.label, { change(view) }, tone = ActionTone.Secondary, size = ActionSize.Small,
                    selected = view == selected, iconOnly = true,
                    icon = if (view == BrowseView.Works) ViewerGlyph.Layers else ViewerGlyph.Episodes)
            }
        }
    } else ViewerSegments(BrowseView.entries, selected, BrowseView::label, change, iconContent = { view ->
        ViewerIcon(if (view == BrowseView.Works) ViewerGlyph.Layers else ViewerGlyph.Episodes,
            LocalContentColor.current, Modifier.size(18.dp))
    })
}

@Composable
private fun BrowseTableLine(
    entry: CatalogEntry?, display: BrowseDisplay, layout: ViewerLayout, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, modifier: Modifier = Modifier,
    enabled: Boolean = true, open: () -> Unit = {},
) {
    val part = entry?.installment
    val isHeader = entry == null
    val shape = RoundedCornerShape(10.dp)
    val input = remember { MutableInteractionSource() }
    val focused by input.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(shape).background(if (focused) colors.surfaceVariant else colors.surface)
        .then(if (focused) Modifier.border(2.dp, colors.primary, shape) else Modifier)
        .then(if (isHeader) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand)
            .clickable(input, null, enabled = enabled, role = Role.Button, onClick = open))
        .padding(horizontal = 10.dp, vertical = if (display.tableDensity == CardDensity.Compact) 6.dp else 12.dp)
        .heightIn(min = if (display.tableDensity == CardDensity.Compact) 32.dp else 42.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (display.tablePosters) {
            if (entry == null) Spacer(Modifier.width(26.dp))
            else CatalogArtwork(part?.poster ?: entry.work.poster, 160, Modifier.width(26.dp).height(36.dp),
                model, decodeImage)
        }
        Column(Modifier.weight(1f)) {
            Text(entry?.let { catalogTitle(it.work, it, display.tableOptions.originalTitle) } ?: "العنوان",
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (part != null && part.kind.value == "season") {
                Text(part.title, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (display.tableOptions.metadata && !layout.narrow) TableCell(
            entry?.let { catalogYear(it.work, it) ?: "—" } ?: "الإصدار", Modifier.width(58.dp))
        if (display.tableOptions.score) {
            val score = (part?.score ?: entry?.work?.score)?.rating?.let { (it * 10).roundToInt() }
            TableCell(if (isHeader) "التقييم" else score?.toString() ?: "—", Modifier.width(46.dp))
        }
        if (display.tableOptions.status && !layout.narrow) TableCell(
            if (isHeader) "حالة الإصدار" else statusLabel(entry.status) ?: "—", Modifier.width(88.dp))
        if (display.tableOptions.progress && !layout.narrow) TableCell(
            if (isHeader) "المشاهدة" else BrowseWatch.entries.firstOrNull { it.value == entry.watchState }?.label ?: "—",
            Modifier.width(94.dp))
    }
}

@Composable
private fun TableCell(value: String, modifier: Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
