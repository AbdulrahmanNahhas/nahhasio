package io.nahhasio.client

import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.FacetOption
import io.nahhasio.client.api.model.HomeViewingItem

internal enum class EntityDirectory(
    val destination: ViewerDestination, val detail: ViewerDetail, val facet: String,
    val kind: EntityCardKind, val itemLabel: String, val defaultRole: String?,
) {
    Studios(ViewerDestination.Studios, ViewerDetail.Studio, "studios", EntityCardKind.Studio, "استوديو", "animation_studio"),
    People(ViewerDestination.People, ViewerDetail.Person, "contributors", EntityCardKind.Person, "صانع", null);

    fun options() = DirectoryOptions(role = defaultRole)

    companion object {
        fun forPage(destination: ViewerDestination) = when (destination) {
            ViewerDestination.Studios -> Studios
            ViewerDestination.People -> People
            else -> null
        }
    }
}

internal enum class EntityArtworkFilter(val label: String) {
    All("كل الصور"), With("بصورة"), Without("بدون صورة"),
}

internal data class DirectoryOptions(
    val query: String = "",
    val role: String? = null,
    val language: String? = null,
    val artwork: EntityArtworkFilter = EntityArtworkFilter.All,
    val sortByName: Boolean = false,
    val includeHidden: Boolean = false,
    val columns: Int = 5,
    val alternateShape: Boolean = false,
    val limit: Int = directoryBatchSize,
)

internal const val directoryBatchSize = 24
internal const val entityArtworkWidth = 320
internal const val episodesPageSize = 36
internal const val discoveryPageLimit = 100_000

private val directorySearchSeparators = Regex("[^\\p{L}\\p{N}]+")
internal fun String.directoryTokens() = lowercase()
    .replace(Regex("[\\u0640\\u064B-\\u065F\\u0670]"), "")
    .replace(Regex("[أإآٱ]"), "ا")
    .replace('ى', 'ي')
    .split(directorySearchSeparators)
    .filter(String::isNotEmpty)

internal fun List<CatalogPlanet>.matchingPlanets(query: String): List<CatalogPlanet> {
    val tokens = query.directoryTokens()
    return filter { planet ->
        tokens.isEmpty() || listOfNotNull(planet.nameAr, planet.nameEn, planet.slug)
            .flatMap { it.directoryTokens() }.let { names -> tokens.all { token -> names.any { token in it } } }
    }.sortedByDescending { it.count }
}

internal fun FacetOption.hasDirectoryArtwork() = artworkId?.let(::isServerId) == true

internal fun List<FacetOption>.matchingEntities(options: DirectoryOptions): List<FacetOption> {
    val tokens = options.query.directoryTokens()
    val byName = compareBy<FacetOption>({ it.label.lowercase() }, { it.value })
    return filter { entity ->
        val languageMatches = if (options.role == null) {
            options.language == null || options.language in entity.languages.orEmpty()
        } else {
            entity.roles.orEmpty().any { role ->
                role.value == options.role && (options.language == null || options.language in role.languages.orEmpty())
            }
        }
        languageMatches && when (options.artwork) {
            EntityArtworkFilter.All -> true
            EntityArtworkFilter.With -> entity.hasDirectoryArtwork()
            EntityArtworkFilter.Without -> !entity.hasDirectoryArtwork()
        } && (tokens.isEmpty() || (listOf(entity.label, entity.value) + entity.searchTerms.orEmpty())
            .flatMap { it.directoryTokens() }.let { names -> tokens.all { token -> names.any { token in it } } })
    }.sortedWith(if (options.sortByName) byName else compareByDescending<FacetOption> { it.count }.then(byName))
}

internal enum class EpisodeKind(val value: String, val label: String, val itemLabel: String) {
    Episodes("episodes", "الحلقات", "حلقة"), Movies("movies", "الأفلام", "فيلم"), All("all", "الحلقات والأفلام", "إصدار"),
}

internal enum class EpisodeVisibility(val value: String, val label: String) {
    Public("public", "الظاهرة"), Private("private", "المخفية"), All("all", "الظاهرة والمخفية"),
}

internal val episodeWatchOptions = listOf(BrowseWatch.All, BrowseWatch.Unwatched, BrowseWatch.Watched)

internal data class EpisodeQuery(
    val text: String = "",
    val kind: EpisodeKind = EpisodeKind.Episodes,
    val watch: BrowseWatch = BrowseWatch.All,
    val visibility: EpisodeVisibility = EpisodeVisibility.Public,
)

internal val HomeViewingItem.unitId get() = episodeId ?: installmentId

internal data class DiscoveryResults<T>(val items: List<T>, val total: Int, val nextPage: Int?) {
    companion object {
        fun <T> page(items: List<T>, total: Int, page: Int, pageSize: Int, key: (T) -> String, previous: List<T> = emptyList()) =
            DiscoveryResults(
                (previous + items).distinctBy(key), total,
                (page + 1).takeIf { items.isNotEmpty() && page < discoveryPageLimit && page.toLong() * pageSize < total },
            )
    }
}

internal data class EpisodeDirectoryState(
    val query: EpisodeQuery = EpisodeQuery(),
    val results: DiscoveryResults<HomeViewingItem>? = null,
)

internal data class EntityWorksState(
    val id: String,
    val kind: ViewerDetail,
    val includeHidden: Boolean,
    val sort: BrowseSort = BrowseSort.Latest,
    val results: DiscoveryResults<CatalogEntry>? = null,
) {
    fun browseOptions(planet: CatalogPlanet?) = BrowseOptions(sort = sort, publicOnly = !includeHidden,
        filters = BrowseFilters(facets = listOf(if (kind == ViewerDetail.Planet) {
            BrowseFacet("planets", listOf(requireNotNull(planet).slug))
        } else {
            BrowseFacet(requireNotNull(EntityDirectory.forPage(kind.parent)).facet, listOf(id))
        })))
}
