package io.nahhasio.client

import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.CatalogPage
import io.nahhasio.client.api.model.FacetGroup

internal enum class BrowseSort(val value: String, val label: String) {
    LatestAvailable("latest-released-desc", "أحدث إصدار متاح"),
    Latest("year-desc", "الأحدث إصدارًا"), Oldest("year-asc", "الأقدم إصدارًا"),
    TopRated("score-desc", "الأعلى تقييمًا"), LowestRated("score-asc", "الأقل تقييمًا"),
    Title("title", "الاسم"), ReverseTitle("title-desc", "الاسم عكسيًا"),
    Updated("updated-desc", "آخر تحديث"), Added("added-desc", "آخر إضافة"),
}

internal enum class BrowseWatch(val value: String?, val label: String) {
    All(null, "كل حالات المشاهدة"), Unwatched("unwatched", "لم يُشاهَد"),
    InProgress("in-progress", "قيد المشاهدة"), Watched("watched", "تمّت مشاهدته"),
}

internal enum class BrowseView(val value: String, val label: String, val resultLabel: String) {
    Works("works", "الأعمال", "عمل"),
    Installments("installments", "المواسم والإصدارات", "موسم وإصدار"),
}

internal enum class BrowsePrivacy(val value: String, val label: String) {
    Public("public", "العامة فقط"), All("all", "العامة والخاصة"), Private("private", "الخاصة فقط"),
}

internal enum class BrowseGroup(val value: String?, val label: String, val facet: String? = null) {
    None(null, "بلا تجميع"), Year("year", "سنة الإصدار"), Format("format", "الصيغة"),
    Audience("audience", "الجمهور"), Status("status", "حالة الإصدار"), Watch("watchState", "حالة المشاهدة"),
    Country("country", "بلد الإنتاج", "countries"), Studio("studio", "الاستوديو الرئيسي", "studios"),
    Planet("planet", "الكوكب", "planets");

    fun title(key: String, catalogLabel: String? = null) = when (this) {
        Year -> key.toIntOrNull()?.toString()
        Format -> when (key) { "animated" -> "رسوم متحركة"; "live-action" -> "تمثيل حي"; else -> null }
        Audience -> when (key) {
            "general" -> "للجميع"
            "teen" -> "لليافعين"
            "young-adult" -> "للشباب"
            "adult" -> "للبالغين"
            else -> null
        }
        Status -> statusLabel(key)
        Watch -> BrowseWatch.entries.firstOrNull { it.value == key }?.label
        Country, Studio, Planet -> catalogLabel ?: key.takeUnless { it == "__none__" || isServerId(it) }
        None -> null
    } ?: "غير معروف"
}

internal data class BrowseFacet(val key: String, val include: List<String> = emptyList(), val exclude: List<String> = emptyList()) {
    fun selectedOptions(group: FacetGroup?): List<BrowseFacetSelection> {
        val labels = group?.options.orEmpty().associate { it.value to it.label }
        return include.map { BrowseFacetSelection(it, labels[it] ?: it, excluded = false) } +
            exclude.map { BrowseFacetSelection(it, labels[it] ?: it, excluded = true) }
    }
}

internal data class BrowseFacetSelection(val value: String, val label: String, val excluded: Boolean)

internal enum class BrowseCriterion(val key: String, val label: String) {
    Story("story", "القصة"), Characters("characters", "الشخصيات"), Depth("depth", "العمق"),
    WorldBuilding("worldBuilding", "بناء العالم"), Originality("originality", "الأصالة"), Craft("craft", "الإتقان"),
}

internal data class BrowseFilters(
    val facets: List<BrowseFacet> = emptyList(), val minimumRating: Int = 0, val maximumRating: Int = 10,
    val minimumScores: Map<BrowseCriterion, Int> = emptyMap(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val privacy: BrowsePrivacy = BrowsePrivacy.Public,
) {
    val ratingCount: Int get() = minimumScores.count { it.value > 0 } + (if (minimumRating > 0 || maximumRating < 10) 1 else 0)
    val count: Int get() = facets.sumOf { it.include.size + it.exclude.size } + ratingCount +
        listOfNotNull(yearFrom, yearTo).size + if (privacy != BrowsePrivacy.Public) 1 else 0

    fun withScore(criterion: BrowseCriterion, value: Int) =
        copy(minimumScores = if (value <= 0) minimumScores - criterion else minimumScores + (criterion to value.coerceAtMost(10)))

    fun withFacet(key: String, value: String, excluded: Boolean): BrowseFilters {
        val current = facets.find { it.key == key } ?: BrowseFacet(key)
        val include = current.include - value
        val exclude = current.exclude - value
        val next = when {
            excluded && value !in current.exclude -> BrowseFacet(key, include, exclude + value)
            !excluded && value !in current.include -> BrowseFacet(key, include + value, exclude)
            else -> BrowseFacet(key, include, exclude)
        }
        return copy(facets = (facets.filterNot { it.key == key } + next)
            .filter { it.include.isNotEmpty() || it.exclude.isNotEmpty() })
    }

    fun withoutFacet(key: String) = copy(facets = facets.filterNot { it.key == key })
}

internal enum class BrowseLibrary(val label: String, vararg val facets: BrowseFacet) {
    All("كل المكتبة"),
    Anime("كرتون حديث", BrowseFacet("kinds", listOf("animated-series")), BrowseFacet("tags", exclude = listOf("childhood-classic"))),
    ArabicCartoon("كرتون عربي", BrowseFacet("kinds", listOf("animated-series")), BrowseFacet("languages", listOf("ar"))),
    EasternMovies("أفلام أنميشن شرقي", BrowseFacet("kinds", listOf("animated-movie")), BrowseFacet("tags", listOf("anime-movie"))),
    WesternMovies("أفلام أنميشن غربي", BrowseFacet("kinds", listOf("animated-movie")), BrowseFacet("tags", exclude = listOf("anime-movie"))),
    LiveMovies("أفلام تمثيل حي", BrowseFacet("kinds", listOf("live-action-movie"))),
    WesternSeries("مسلسلات غربية", BrowseFacet("kinds", listOf("live-action-series")), BrowseFacet("languages", exclude = listOf("ar"))),
    ArabicSeries("مسلسلات عربية", BrowseFacet("kinds", listOf("live-action-series")), BrowseFacet("languages", listOf("ar"))),
}

internal data class BrowseOptions(
    val sort: BrowseSort = BrowseSort.Latest,
    val watch: BrowseWatch = BrowseWatch.All,
    val view: BrowseView = BrowseView.Works,
    val group: BrowseGroup = BrowseGroup.None,
    val library: BrowseLibrary = BrowseLibrary.All,
    val releasedOnly: Boolean = false,
    val publicOnly: Boolean = false,
    val filters: BrowseFilters = BrowseFilters(),
) {
    val hasAdvancedWatch get() = filters.facets.any { it.key == "watchStates" }

    fun withWatch(value: BrowseWatch) = copy(watch = value, filters = filters.withoutFacet("watchStates"))

    fun withAdvancedFilters(value: BrowseFilters) = copy(
        filters = value, publicOnly = false,
        watch = if (value.facets.any { it.key == "watchStates" }) BrowseWatch.All else watch,
    )

    val fixedFacets: List<BrowseFacet>
        get() = library.facets.toList() + listOfNotNull(
            watch.value?.takeUnless { hasAdvancedWatch }?.let { BrowseFacet("watchStates", listOf(it)) },
            BrowseFacet("releaseStates", listOf("released")).takeIf { releasedOnly },
        )
}

internal data class BrowseState(
    val query: String = "",
    val page: CatalogPage? = null,
    val options: BrowseOptions = BrowseOptions(),
)

internal val CatalogEntry.browseKey: String
    get() = "${groupKey.orEmpty()}:${installment?.id ?: work.id}"

internal fun browseOptionLabel(key: String, value: String, catalogLabel: String = value): String = when (key) {
    "watchStates" -> BrowseWatch.entries.firstOrNull { it.value == value }?.label
    "favoriteStates" -> when (value) { "favorite" -> "في المفضّلة"; "other" -> "خارج المفضّلة"; else -> null }
    "awardResults" -> when (value) { "winner" -> "فاز"; "nominee" -> "ترشّح"; "honorable-mention" -> "تنويه"; else -> null }
    "formats" -> BrowseGroup.Format.title(value)
    "kinds" -> when (value) {
        "animated-series" -> "مسلسل رسوم متحركة"
        "animated-movie" -> "فيلم رسوم متحركة"
        "live-action-series" -> "مسلسل تمثيل حي"
        "live-action-movie" -> "فيلم تمثيل حي"
        else -> null
    }
    "releaseStatuses" -> statusLabel(value) ?: "غير معروف"
    "releaseStates" -> when (value) { "released" -> "صدر"; "unreleased" -> "لم يصدر بعد"; else -> null }
    "playableStates" -> when (value) { "available" -> "فيديو مسجّل"; "missing" -> "بلا فيديو مسجّل"; else -> null }
    "playbackPolicies" -> when (value) { "torrents-allowed" -> "يتاح التورنت"; "files-only" -> "ملفات الخادم فقط"; else -> null }
    "structureStates" -> when (value) { "title" -> "عمل كامل"; "season" -> "موسم"; "standalone" -> "إصدار مستقل"; else -> null }
    "ratingStates" -> when (value) { "rated" -> "مقيّم"; "unrated" -> "غير مقيّم"; else -> null }
    "warningStates" -> when (value) { "warnings" -> "يتضمن تنبيهات"; "none" -> "بلا تنبيهات"; else -> null }
    "sexualityRisks", "behavioralRisks", "theologyRisks" -> guideRiskLabel(value)
    "audiences" -> audienceLabel(value)
    "ages" -> workAge(value)
    "languages", "dubLanguages" -> workLanguage(value)
    else -> null
} ?: catalogLabel
