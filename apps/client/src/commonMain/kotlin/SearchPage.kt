package io.nahhasio.client

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignBadge
import io.nahhasio.client.ui.DesignEmpty
import io.nahhasio.client.ui.DesignSkeleton
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.ViewerTooltip
import io.nahhasio.client.ui.WorkSectionLink
import io.nahhasio.client.ui.ViewerCatalogSearch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?, focusSearch: Boolean, consumeSearchFocus: () -> Unit,
    returnFocus: String?, rememberFocus: (String?) -> Unit,
    recentSearches: List<String>, changeRecentSearches: (List<String>) -> Unit,
) {
    val search = state.search
    val selection = search.selection
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalViewerKeyboardNavigation.current
    var refocusSearch by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val display = remember { BrowseDisplay().editCard {
        copy(density = CardDensity.Compact, title = true, metadata = true, status = false)
    } }
    val change: (SearchSelection) -> Unit = {
        rememberFocus(null)
        grid.requestScrollToItem(0)
        model.changeSearch(it)
    }

    val columns = display.columns(layout)
    val overview = selection.scope == SearchScope.All
    val hasQuery = selection.query.isNotEmpty()
    val loading = hasQuery && !search.loaded && state.error == null
    val selectScope: (SearchScope) -> Unit = {
        change(selection.copy(scope = it))
        if (keyboard) refocusSearch = true
    }
    Box(Modifier.imePadding()) {
        DiscoveryGrid(layout, grid, columns) {
            fullWidth("search-header") {
                SearchHeader(state.viewerIsAdmin, layout, selection, searchFocus, { focusManager.clearFocus() }, change) {
                    if (recentSearches.isNotEmpty()) {
                        RecentSearches(recentSearches, select = { change(selection.copy(text = it)) },
                            remove = { query -> changeRecentSearches(recentSearches - query) },
                            clear = { changeRecentSearches(emptyList()) })
                    }
                }
            }
            val works = search.works
            if (works != null && works.items.isNotEmpty()) {
                fullWidth("works-header") {
                    SearchHeading(works.total, SearchScope.Works.takeIf { overview }, selectScope)
                }
                val entries = if (overview) works.items.take(columns * 2) else works.items
                items(entries, key = { "work:${it.work.id}" }) { entry ->
                    val key = "work:${entry.work.id}"
                    val focus = rememberSearchResultFocus(key, returnFocus, rememberFocus)
                    CatalogCard(entry.work, model, decodeImage, display,
                        modifier = Modifier.focusRequester(focus), entry = entry, enabled = !state.busy,
                        openReleases = if (entry.work.installmentCount > 0) {
                            { rememberFocus(key); model.openWork(entry.work.id, showReleases = true) }
                        } else null,
                    ) {
                        rememberFocus(key)
                        model.openWork(entry.work.id)
                    }
                }
                if (!overview && works.nextPage != null) fullWidth("works-more") {
                    WorkButton("تحميل المزيد", ViewerGlyph.More, model::moreSearchWorks, enabled = !state.busy)
                }
            }
            for ((section, links) in search.links) {
                if (links.isEmpty()) continue
                fullWidth("links:${section.name}") {
                    SearchHeading(links.size, section.takeIf { overview }, selectScope)
                }
                val span = searchLinkSpan(section, layout, columns)
                val limit = if (overview) (columns / span) * 2 else search.limit(section)
                items(links.take(limit), key = { it.key }, span = { GridItemSpan(span) }) { link ->
                    val focus = rememberSearchResultFocus(link.key, returnFocus, rememberFocus)
                    val open = {
                        rememberFocus(link.key)
                        model.navigate(link.route)
                    }
                    val modifier = Modifier.focusRequester(focus)
                    val planet = link.planet
                    when {
                        planet != null -> PlanetCard(planet.nameAr, planet.icon, planet.primaryColor, planet.secondaryColor,
                            planetBitmap(planet, model, decodeImage), modifier = modifier, workCount = planet.count,
                            planetId = planet.id, open = open)
                        section == SearchScope.People || section == SearchScope.Studios -> {
                            val art = rememberCatalogBitmapId(link.artworkId, entityArtworkWidth, model, decodeImage).value
                            val kind = if (section == SearchScope.Studios) EntityCardKind.Studio else EntityCardKind.Person
                            val count = link.workCount?.let { "⁦$it⁩ عمل" }
                            EntityCard(link.label, kind, art, open.takeUnless { state.busy }, modifier,
                                details = count.orEmpty(), entityId = (link.route as? ViewerRoute.Detail)?.id) {
                                if (count != null) Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        else -> WorkSectionLink(link.label, link.route.destination.glyph, enabled = !state.busy,
                            modifier = modifier, open = open)
                    }
                }
                if (!overview && links.size > limit) fullWidth("more:${section.name}") {
                    WorkButton("تحميل المزيد", ViewerGlyph.More, { model.moreSearchLinks(section) })
                }
            }
            val hasResults = works?.items.orEmpty().isNotEmpty() || search.links.values.any { it.isNotEmpty() }
            if (loading) {
                val span = if (selection.scope.searchesWorks) 1 else searchLinkSpan(selection.scope, layout, columns)
                val placeholders = columns / span
                fullWidth("search-loading") {
                    Box(Modifier.fillMaxWidth().padding(top = 5.dp).semantics {
                        contentDescription = "جارٍ البحث…"
                        liveRegion = LiveRegionMode.Polite
                    }) {
                        Box(Modifier.clearAndSetSemantics {}) {
                            DesignSkeleton(Modifier.fillMaxWidth(.16f).height(16.dp))
                        }
                    }
                }
                items(placeholders, key = { "search-placeholder:$it" }, span = { GridItemSpan(span) }) { index ->
                    Box(Modifier.clearAndSetSemantics {}) { SearchPlaceholder(selection.scope, index) }
                }
            } else if (state.error != null || (hasQuery && !hasResults)) fullWidth("search-status") {
                SearchStatus(state.error, overview, retry = model::moreSearchWorks,
                    searchAll = { selectScope(SearchScope.All) })
            }
        }
    }
    LaunchedEffect(focusSearch, refocusSearch) {
        if (focusSearch || refocusSearch) {
            grid.scrollToItem(0)
            withFrameNanos { }
            searchFocus.requestFocus()
            if (focusSearch) consumeSearchFocus()
            refocusSearch = false
        }
    }
}

private fun searchLinkSpan(section: SearchScope, layout: ViewerLayout, columns: Int): Int {
    val preferredColumns = when (section) {
        SearchScope.Pages -> if (layout.narrow) 1 else 2
        SearchScope.Planets -> if (layout.narrow) 1 else 3
        else -> if (layout.narrow) 2 else 4
    }
    return (columns / preferredColumns).coerceAtLeast(1)
}

@Composable
private fun SearchHeader(
    isAdmin: Boolean, layout: ViewerLayout, selection: SearchSelection, focus: FocusRequester,
    submit: () -> Unit, change: (SearchSelection) -> Unit, recent: @Composable () -> Unit,
) {
    val empty = selection.query.isEmpty()
    val p = Design.current.colors
    val top = if (empty) (layout.height * .22f - 28.dp).coerceIn(12.dp, 160.dp) else 4.dp
    Column(
        Modifier.fillMaxWidth().padding(top = top, bottom = if (empty) 24.dp else 0.dp),
        horizontalAlignment = if (empty) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(if (empty) 17.dp else 12.dp),
    ) {
        Column(horizontalAlignment = if (empty) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (empty) "ماذا تبحث عنه؟" else "البحث", Modifier.semantics { heading() }, color = p.ink,
                textAlign = if (empty) TextAlign.Center else TextAlign.Start,
                style = if (empty && !layout.narrow) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium)
            if (empty) Text("ابحث باسم العمل أو الصانع، بالعربية أو الإنجليزية.", color = p.muted,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        }
        ViewerCatalogSearch(selection.text, { change(selection.copy(text = it)) }, focus, submit,
            Modifier.widthIn(max = 690.dp).fillMaxWidth(), "اسم العمل أو الصانع أو العنوان البديل…", prominent = true)
        val showVisibility = isAdmin && selection.scope != SearchScope.Pages && !empty
        FlowRow(
            Modifier.widthIn(max = if (empty) 690.dp else layout.contentWidth).fillMaxWidth(),
            horizontalArrangement = when {
                empty -> Arrangement.Center
                showVisibility -> Arrangement.SpaceBetween
                else -> Arrangement.Start
            },
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, if (empty) Alignment.CenterHorizontally else Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (scope in SearchScope.entries) {
                    DesignAction(scope.label, { change(selection.copy(scope = scope)) },
                        tone = if (empty) ActionTone.Secondary else ActionTone.Ghost,
                        size = ActionSize.Small, selected = selection.scope == scope,
                        icon = scope.glyph.takeIf { empty })
                }
            }
            if (showVisibility) {
                DesignAction(if (selection.includeHidden) "تشمل النتائج المخفية" else "إظهار النتائج المخفية",
                    { change(selection.copy(includeHidden = !selection.includeHidden)) },
                    tone = ActionTone.Secondary, size = ActionSize.Small, selected = selection.includeHidden, icon = ViewerGlyph.Eye)
            }
        }
        if (empty) recent() else ViewerDivider(color = p.line.copy(alpha = .55f))
    }
}

internal fun rememberSearchQuery(history: List<String>, query: String): List<String> {
    val term = query.trim()
    if (term.isEmpty()) return history
    return (listOf(term) + history.filterNot { it.equals(term, ignoreCase = true) }).take(8)
}

@Composable
private fun RecentSearches(history: List<String>, select: (String) -> Unit, remove: (String) -> Unit, clear: () -> Unit) {
    val p = Design.current.colors
    Column(Modifier.widthIn(max = 690.dp).fillMaxWidth()) {
        ViewerDivider(color = p.line.copy(alpha = .55f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("عمليات البحث الأخيرة", Modifier.weight(1f).semantics { heading() },
                color = p.muted, style = MaterialTheme.typography.titleSmall)
            DesignAction("مسح الكل", clear, tone = ActionTone.Ghost, size = ActionSize.Small)
        }
        for (query in history) key(query) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                DesignAction(query, { select(query) }, Modifier.weight(1f), tone = ActionTone.Ghost,
                    size = ActionSize.Small, icon = ViewerGlyph.Clock, startAligned = true)
                val label = "إزالة البحث: $query"
                ViewerTooltip(label) {
                    DesignAction(label, { remove(query) }, Modifier.size(36.dp), tone = ActionTone.Ghost,
                        size = ActionSize.Small, icon = ViewerGlyph.Close, iconOnly = true)
                }
            }
        }
    }
}

@Composable
private fun SearchPlaceholder(scope: SearchScope, index: Int) {
    val ratio = when {
        scope.searchesWorks -> 2f / 3f
        scope == SearchScope.Planets -> 16f / 9f
        else -> 1f
    }
    if (scope == SearchScope.Pages) {
        DesignSkeleton(Modifier.fillMaxWidth().height(44.dp))
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            DesignSkeleton(Modifier.fillMaxWidth().aspectRatio(ratio))
            if (scope != SearchScope.Planets) {
                DesignSkeleton(Modifier.fillMaxWidth(if (index % 2 == 0) .72f else .58f).height(12.dp))
                DesignSkeleton(Modifier.fillMaxWidth(.38f).height(9.dp))
            }
        }
    }
}

@Composable
private fun SearchStatus(error: ViewerError?, overview: Boolean, retry: () -> Unit, searchAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (error != null) {
            Status(error.message, error = true)
            WorkButton("إعادة المحاولة", ViewerGlyph.Reset, retry)
        } else {
            DesignEmpty("لا توجد نتائج مطابقة", "جرّب كتابة جزء أقصر من الاسم أو تغيير القسم.", ViewerGlyph.Search)
            if (!overview) {
                DesignAction("البحث في كل الأقسام", searchAll, tone = ActionTone.Outline, icon = ViewerGlyph.Search)
            }
        }
    }
}

@Composable
private fun SearchHeading(count: Int, scope: SearchScope?, seeAll: (SearchScope) -> Unit) {
    val p = Design.current.colors
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        if (scope == null) {
            Text("⁦$count⁩ نتيجة", color = p.muted, style = MaterialTheme.typography.labelLarge)
        } else {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(scope.label, Modifier.semantics { heading() }, color = p.ink,
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                DesignBadge("⁦$count⁩")
            }
            DesignAction("عرض الكل", { seeAll(scope) }, tone = ActionTone.Secondary,
                size = ActionSize.Small, icon = ViewerGlyph.Forward)
        }
    }
}

@Composable
private fun rememberSearchResultFocus(key: String, returnFocus: String?, rememberFocus: (String?) -> Unit): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(returnFocus) {
        if (returnFocus == key) {
            withFrameNanos { }
            if (focus.requestFocus()) rememberFocus(null)
        }
    }
    return focus
}
