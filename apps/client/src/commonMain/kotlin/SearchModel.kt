package io.nahhasio.client

import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.api.model.CatalogEntry

internal enum class SearchScope(val label: String, val glyph: ViewerGlyph) {
    All("الكل", ViewerGlyph.Search),
    Works("الأعمال", ViewerGlyph.Browse),
    Movies("الأفلام", ViewerGlyph.Play),
    Series("المسلسلات", ViewerGlyph.Episodes),
    People("الصنّاع", ViewerGlyph.People),
    Studios("الاستوديوهات", ViewerGlyph.Studio),
    Planets("الكواكب", ViewerGlyph.Orbit),
    Pages("الصفحات", ViewerGlyph.More);

    val searchesWorks get() = this == All || this == Works || this == Movies || this == Series
    val searchesEntities get() = this == All || this == People || this == Studios || this == Planets

    fun workFilters() = BrowseFilters(facets = when (this) {
        Movies -> listOf(BrowseFacet("kinds", listOf("animated-movie", "live-action-movie")))
        Series -> listOf(BrowseFacet("kinds", listOf("animated-series", "live-action-series")))
        else -> emptyList()
    })
}

internal data class SearchSelection(val text: String = "", val scope: SearchScope = SearchScope.All, val includeHidden: Boolean = false) {
    val query get() = text.trim()
    fun includes(section: SearchScope) = scope == SearchScope.All || scope == section
}

internal data class SearchLink(
    val route: ViewerRoute, val label: String, val artworkId: String? = null,
    val workCount: Int? = null, val planet: CatalogPlanet? = null,
) {
    val key get() = when (route) {
        is ViewerRoute.Page -> "page:${route.destination.name}"
        is ViewerRoute.Settings -> "settings:${route.adminPage.name}"
        is ViewerRoute.Detail -> "${route.kind.name}:${route.id}"
    }
}

internal data class SearchState(
    val selection: SearchSelection = SearchSelection(),
    val works: DiscoveryResults<CatalogEntry>? = null,
    val links: Map<SearchScope, List<SearchLink>> = emptyMap(),
    val limits: Map<SearchScope, Int> = emptyMap(),
    val loaded: Boolean = false,
) {
    fun limit(section: SearchScope) = limits[section] ?: browsePageSize
}

internal const val searchQueryLimit = 100
