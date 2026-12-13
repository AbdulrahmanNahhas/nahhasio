package io.nahhasio.client

import androidx.compose.ui.text.style.TextOverflow
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.DesignAction
import io.nahhasio.client.ui.DesignBadge
import io.nahhasio.client.ui.DesignEmpty
import io.nahhasio.client.ui.DesignSpinner
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkSectionLink
import io.nahhasio.client.ui.ViewerCatalogSearch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?, focusSearch: Boolean, consumeSearchFocus: () -> Unit,
    returnFocus: String?, rememberFocus: (String?) -> Unit,
) {
    val search = state.search
    val selection = search.selection
    val searchFocus = remember { FocusRequester() }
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
    Box(Modifier.imePadding()) {
        DiscoveryGrid(layout, grid, columns) {
            fullWidth("search-header") {
                SearchHeader(state, model, layout, selection, searchFocus, { focusManager.clearFocus() }, change)
            }
            val works = search.works
            if (works != null && works.items.isNotEmpty()) {
                val heading = selection.scope.takeIf { it == SearchScope.Movies || it == SearchScope.Series } ?: SearchScope.Works
                fullWidth("works-header") { SearchHeading(heading, works.total) }
                items(works.items, key = { "work:${it.work.id}" }) { entry ->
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
                if (works.nextPage != null) fullWidth("works-more") {
                    WorkButton("عرض المزيد من الأعمال", ViewerGlyph.More, model::moreSearchWorks, enabled = !state.busy)
                }
            }
            for ((section, links) in search.links) {
                if (links.isEmpty()) continue
                fullWidth("links:${section.name}") { SearchHeading(section, links.size) }
                val linkColumns = minOf(columns, when (section) {
                    SearchScope.Pages -> if (layout.narrow) 1 else 2
                    SearchScope.Planets -> if (layout.narrow) 1 else 3
                    else -> if (layout.narrow) 2 else 4
                })
                items(links.take(search.limit(section)), key = { it.key },
                    span = { GridItemSpan(maxLineSpan / linkColumns) }) { link ->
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
                if (links.size > search.limit(section)) fullWidth("more:${section.name}") {
                    WorkButton("عرض المزيد: ${section.label}", ViewerGlyph.More, { model.moreSearchLinks(section) })
                }
            }
            val hasResults = works?.items.orEmpty().isNotEmpty() || search.links.values.any { it.isNotEmpty() }
            if (state.error != null || state.busy || !hasResults) fullWidth("search-status") {
                SearchStatus(state, selection, search.loaded, hasResults,
                    browse = { model.navigate(ViewerDestination.Browse) }, retry = model::moreSearchWorks,
                    searchAll = { change(selection.copy(scope = SearchScope.All)) })
            }
        }
    }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            grid.scrollToItem(0)
            withFrameNanos { }
            searchFocus.requestFocus()
            consumeSearchFocus()
        }
    }
}

@Composable
private fun SearchHeader(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, selection: SearchSelection, focus: FocusRequester,
    submit: () -> Unit, change: (SearchSelection) -> Unit,
) {
    val design = Design.current
    val p = design.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.canGoBack) DesignAction("رجوع", model::back, tone = ActionTone.Ghost,
                icon = ViewerGlyph.Back, iconOnly = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("البحث", Modifier.semantics { heading() }, color = p.ink,
                    style = if (layout.narrow) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall)
                Text("ابحث في الأعمال والصنّاع وأقسام المكتبة", color = p.muted,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        ViewerCatalogSearch(selection.text, { change(selection.copy(text = it)) }, focus, submit,
            Modifier.widthIn(max = 720.dp).fillMaxWidth(), "اسم العمل أو الصانع أو العنوان البديل…", prominent = true)
        val hidden: (@Composable () -> Unit)? =
            if (state.viewerIsAdmin && selection.scope != SearchScope.Pages && selection.query.isNotEmpty()) {
                {
                    DesignAction("إظهار النتائج المخفية", { change(selection.copy(includeHidden = !selection.includeHidden)) },
                        tone = ActionTone.Secondary, size = ActionSize.Small, selected = selection.includeHidden, icon = ViewerGlyph.Eye)
                }
            } else null
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (scope in SearchScope.entries) {
                    val selected = selection.scope == scope
                    DesignAction(scope.label, { change(selection.copy(scope = scope)) },
                        tone = ActionTone.Ghost, size = ActionSize.Small, selected = selected,
                        icon = scope.glyph.takeIf { selected })
                }
            }
            hidden?.invoke()
        }
        ViewerDivider(color = p.line.copy(alpha = .55f))
    }
}

@Composable
private fun SearchStatus(
    state: ViewerState, selection: SearchSelection, loaded: Boolean, hasResults: Boolean,
    browse: () -> Unit, retry: () -> Unit, searchAll: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = if (hasResults) 4.dp else 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.error != null -> {
                Status(state.error.message, error = true)
                WorkButton("إعادة المحاولة", ViewerGlyph.Reset, retry)
            }
            state.busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                DesignSpinner()
                Status("جارٍ البحث…")
            }
            selection.query.isEmpty() -> {
                DesignEmpty("ابدأ باسمٍ أو عنوان", "جرّب الاسم بالعربية أو الإنجليزية، أو اختر قسمًا لتضييق البحث.", ViewerGlyph.Search)
                DesignAction("تصفّح المكتبة", browse, tone = ActionTone.Outline, icon = ViewerGlyph.Browse)
            }
            loaded -> {
                DesignEmpty("لا توجد نتائج مطابقة", "جرّب كتابة جزء أقصر من الاسم أو تغيير القسم.", ViewerGlyph.Search)
                if (selection.scope != SearchScope.All) {
                    DesignAction("البحث في كل الأقسام", searchAll, tone = ActionTone.Outline, icon = ViewerGlyph.Search)
                }
            }
        }
    }
}

@Composable
private fun SearchHeading(scope: SearchScope, count: Int) {
    val p = Design.current.colors
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        ViewerIcon(scope.glyph, p.accent, Modifier.size(19.dp))
        Text(scope.label, Modifier.semantics { heading() }, color = p.ink, style = MaterialTheme.typography.titleLarge)
        DesignBadge("⁦$count⁩")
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
