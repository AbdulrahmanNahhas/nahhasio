package io.nahhasio.client

import io.nahhasio.client.ui.ViewerTabs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.BrowseToolbarButton
import io.nahhasio.client.ui.ViewerCatalogSearch
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.WorkButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogPlanet
import io.nahhasio.client.api.model.HomeViewingItem

@Composable
internal fun DiscoveryPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean,
) {
    val directory = EntityDirectory.forPage(state.destination)
    val detail = state.route as? ViewerRoute.Detail
    when {
        detail != null -> EntityWorksPage(directory, detail, state, model, layout, grid, decodeImage)
        state.destination == ViewerDestination.Planets -> PlanetsPage(state, model, layout, grid, decodeImage)
        directory == null -> EpisodeDirectoryPage(state, model, layout, grid, decodeImage, canPlay)
        else -> EntityDirectoryPage(directory, state, model, layout, grid, decodeImage)
    }
}

@Composable
private fun EntityDirectoryPage(
    directory: EntityDirectory, state: ViewerState, model: ViewerViewModel, layout: ViewerLayout,
    grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val options = state.directory(directory)
    val entities = state.entities(directory, options.includeHidden)
    val ready = options.includeHidden in state.entityFacets
    val matches = remember(entities, options.copy(limit = directoryBatchSize)) { entities.matchingEntities(options) }
    val roles = remember(entities, directory, options.role) {
        buildMap<String?, String> {
            put(null, "جميع الأدوار")
            directory.defaultRole?.let { put(it, "استوديو رسوم متحركة") }
            entities.flatMap { it.roles.orEmpty() }.distinctBy { it.value }.sortedBy { it.label }
                .forEach { put(it.value, it.label) }
            options.role?.let { if (it !in keys) put(it, it) }
        }
    }
    val languages = remember(entities, options.language) {
        (entities.flatMap { it.languages.orEmpty() } + listOfNotNull(options.language)).distinct().sortedBy(::workLanguage)
    }
    val studio = directory == EntityDirectory.Studios
    val change: (DirectoryOptions) -> Unit = { model.updateDirectory(directory, it.copy(limit = directoryBatchSize)) }

    DiscoveryGrid(layout, grid, directoryColumns(layout, if (studio) options.columns else 5)) {
        fullWidth("header") {
            DiscoveryHeader(state.destination.label, if (ready) "${matches.size} ${directory.itemLabel}" else null,
                layout, options.query, if (studio) "ابحث باسم الاستوديو…" else "ابحث باسم الصانع…") {
                change(options.copy(query = it))
            }
        }
        fullWidth("filters") {
            DiscoveryToolbar(filters = {
                ViewerChoice("الدور", options.role, roles.keys.toList(), { roles[it] ?: it.orEmpty() },
                    Modifier.width(layout.discoveryFilterWidth(if (studio) 190.dp else 166.dp))) { change(options.copy(role = it)) }
                if (languages.isNotEmpty()) {
                    ViewerChoice("لغة المساهمة", options.language, listOf(null) + languages,
                        { it?.let(::workLanguage) ?: "جميع لغات المساهمة" }, Modifier.width(layout.discoveryFilterWidth(180.dp))) {
                        change(options.copy(language = it))
                    }
                }
                ViewerChoice(if (studio) "توفر الشعار" else "توفر الصورة", options.artwork,
                    EntityArtworkFilter.entries, { image ->
                        if (!studio) image.label else when (image) {
                            EntityArtworkFilter.All -> "كل الشعارات"
                            EntityArtworkFilter.With -> "بشعار"
                            EntityArtworkFilter.Without -> "بدون شعار"
                        }
                    }, Modifier.width(layout.discoveryFilterWidth(146.dp))) { change(options.copy(artwork = it)) }
            }, controls = {
                ViewerChoice("ترتيب النتائج", options.sortByName, listOf(false, true),
                    { if (it) "الاسم أبجديًا" else "الأكثر أعمالًا" }, Modifier.width(layout.discoveryFilterWidth(148.dp))) {
                    change(options.copy(sortByName = it))
                }
                if (studio) {
                    ViewerChoice("عدد البطاقات في الصف الواسع", options.columns, listOf(5, 4, 3),
                        { "العرض: $it" }, Modifier.width(114.dp)) { change(options.copy(columns = it)) }
                    ViewerChoice("شكل البطاقات", options.alternateShape, listOf(false, true),
                        { if (it) "لافتة" else "مربّع" }, Modifier.width(112.dp)) { change(options.copy(alternateShape = it)) }
                }
                if (state.viewerIsAdmin) {
                    ViewerTabs(listOf(false, true), options.includeHidden, { if (it) "تشمل المخفية" else "الظاهرة" }) {
                        change(options.copy(includeHidden = it))
                    }
                }
                if (options.query.isNotBlank() || options.role != directory.defaultRole || options.language != null ||
                    options.artwork != EntityArtworkFilter.All
                ) ViewerAction(style = ViewerActionStyle.Text, onClick = {
                    change(options.copy(query = "", role = directory.defaultRole, language = null, artwork = EntityArtworkFilter.All))
                }) { Text("مسح التصفية") }
            })
        }
        val visible = matches.take(options.limit)
        items(visible, key = { it.value }) { entity ->
            val bitmap by rememberCatalogBitmapId(entity.artworkId, entityArtworkWidth, model, decodeImage)
            val target = ViewerRoute.Detail.of(directory.detail, entity.value, entity.label)
            EntityCard(entity.label, directory.kind, bitmap, target?.let { { model.navigate(it) } },
                details = "${entity.count} عمل",
                entityId = entity.value, aspectRatio = (16f / 9).takeIf { studio && options.alternateShape },
            ) {
                val labels = entity.roles.orEmpty().joinToString(" · ") { it.label }
                if (labels.isNotBlank()) DiscoveryCaption(labels)
                DiscoveryCaption("${entity.count} عمل")
            }
        }
        fullWidth("status") {
            DiscoveryFooter(
                busy = state.busy, error = state.error, empty = ready && matches.isEmpty(),
                emptyLabel = if (studio) "لا توجد استوديوهات مطابقة" else "لا توجد أسماء مطابقة",
                total = matches.size.takeIf { ready }, shown = visible.size, itemLabel = directory.itemLabel,
                more = if (visible.size < matches.size) ({
                    model.updateDirectory(directory, options.copy(limit = options.limit + directoryBatchSize))
                }) else null,
                retry = model::retryDiscovery,
            )
        }
    }
}

@Composable
private fun PlanetsPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val planets = state.planets
    val matches = remember(planets, state.planetQuery) { planets.orEmpty().matchingPlanets(state.planetQuery) }
    val columns = when {
        layout.width < 345.dp -> 1
        layout.width < 740.dp -> 2
        layout.width < 1100.dp -> 3
        else -> 4
    }
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("header") {
            DiscoveryHeader(state.destination.label, planets?.let { "${matches.size} كوكب" }, layout,
                state.planetQuery, "اسم العالم…", model::searchPlanets)
        }
        items(matches, key = { it.id }) { planet ->
            val bitmap = planetBitmap(planet, model, decodeImage)
            PlanetCard(planet.nameAr, planet.icon, planet.primaryColor, planet.secondaryColor, bitmap, workCount = planet.count, planetId = planet.id) {
                ViewerRoute.Detail.of(ViewerDetail.Planet, planet.id, planet.nameAr)?.let(model::navigate)
            }
        }
        if (state.busy || state.error != null || matches.isEmpty()) fullWidth("status") {
            DiscoveryFooter(state.busy, state.error, planets != null && matches.isEmpty(),
                if (state.planetQuery.isBlank()) "لم تُضف كواكب بعد" else "لا توجد كواكب مطابقة",
                null, matches.size, "كوكب", null, model::retryDiscovery)
        }
    }
}

@Composable
internal fun planetBitmap(
    planet: CatalogPlanet, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
): ImageBitmap? = planetBitmap(planet.slug, planet.artworkId, model, decodeImage, allowFallback = planet.count > 0)

@Composable
internal fun planetBitmap(
    slug: String, artworkId: String?, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    allowFallback: Boolean = true,
): ImageBitmap? = key(slug, artworkId, model) {
    val image by produceState(model.cachedPlanetCover(slug, artworkId), allowFallback) {
        value = model.loadPlanetCover(slug, artworkId, allowFallback, decodeImage)
    }
    image
}

@Composable
private fun EntityWorksPage(
    directory: EntityDirectory?, route: ViewerRoute.Detail, state: ViewerState, model: ViewerViewModel, layout: ViewerLayout,
    grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val works = state.entityWorks?.takeIf { it.id == route.id && it.kind == route.kind }
    val includeHidden = works?.includeHidden == true
    val entity = directory?.let { state.entities(it, includeHidden).firstOrNull { item -> item.value == route.id } }
    val planet = if (route.kind == ViewerDetail.Planet) state.planets?.firstOrNull { it.id == route.id } else null
    val name = planet?.nameAr ?: entity?.label ?: route.title ?: route.kind.label
    val edit = contextEditAction(when (directory?.kind) {
        EntityCardKind.Studio -> ContextKind.Studio
        EntityCardKind.Person -> ContextKind.Person
        null -> ContextKind.Planet
    }, route.id)
    val results = works?.results
    val sort = works?.sort ?: BrowseSort.Latest
    val display = remember { BrowseDisplay().editCard { copy(title = true, metadata = true, status = false) } }
    DiscoveryGrid(layout, grid, directoryColumns(layout, 5)) {
        fullWidth("header") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val previous = state.history.lastOrNull()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    WorkBack(model::back, if (previous?.route == ViewerRoute.Page(route.destination) && previous.work == null)
                        "العودة إلى ${route.destination.label}" else "رجوع")
                    Spacer(Modifier.weight(1f))
                    edit?.invoke?.let { WorkButton(edit.label, edit.glyph, it, enabled = !state.busy) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val artworkSize = if (layout.narrow) 78.dp else 128.dp
                    if (directory != null) {
                        val bitmap by rememberCatalogBitmapId(entity?.artworkId, entityArtworkWidth, model, decodeImage)
                        val ratio = if (directory.kind == EntityCardKind.Person) {
                            bitmap?.let { (it.width.toFloat() / it.height).coerceIn(.68f, 1f) } ?: .8f
                        } else 1f
                        EntityPortrait(name, directory.kind, bitmap, Modifier.width(artworkSize).aspectRatio(ratio))
                    } else {
                        PlanetEmblem(planet?.icon.orEmpty(), planet?.primaryColor.orEmpty(), planet?.secondaryColor.orEmpty(),
                            planet?.let { planetBitmap(it, model, decodeImage) }, Modifier.size(artworkSize))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(name, Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineLarge)
                        (planet?.description ?: entity?.description)?.takeIf(String::isNotBlank)?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DiscoveryBadges(entity?.roles.orEmpty().map { it.label })
                        results?.let { DiscoveryCaption("${it.total} عمل في المكتبة") }
                    }
                }
            }
        }
        fullWidth("filters") {
            ViewerDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val title: @Composable () -> Unit = {
                Text("الأعمال", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            val filters: @Composable (Modifier) -> Unit = { modifier ->
                FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    ViewerChoice("ترتيب الأعمال", sort, BrowseSort.entries, BrowseSort::label,
                        Modifier.width(layout.discoveryFilterWidth(170.dp))) {
                        model.updateEntityWorks(it, includeHidden)
                    }
                    if (state.viewerIsAdmin) {
                        HiddenWorksChoice(includeHidden, Modifier.width(layout.discoveryFilterWidth(155.dp))) {
                            model.updateEntityWorks(sort, it)
                        }
                    }
                }
            }
            if (layout.narrow) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    title()
                    filters(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    title()
                    filters(Modifier.weight(1f))
                }
            }
        }
        items(results?.items.orEmpty(), key = { it.work.id }) { entry ->
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                CatalogCard(entry.work, model, decodeImage, display, entry = entry, enabled = !state.busy,
                    openReleases = if (entry.work.installmentCount > 0) ({ model.openWork(entry.work.id, showReleases = true) }) else null) {
                    model.openWork(entry.work.id)
                }
                DiscoveryBadges(entry.contributionRoles.orEmpty().filter { it.entityId == route.id }.map { it.label })
            }
        }
        fullWidth("status") {
            val more = if (results?.nextPage != null) model::loadMoreEntityWorks else null
            DiscoveryFooter(state.busy, state.error, results?.items?.isEmpty() == true,
                "لا توجد أعمال في هذا العرض", results?.total, results?.items?.size ?: 0, "عمل",
                more, more ?: model::retryDiscovery)
        }
    }
}

@Composable
private fun EpisodeDirectoryPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean,
) {
    val page = state.episodes
    val query = page.query
    val results = page.results
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val columns = when {
        layout.width < 540.dp -> 1
        layout.width < 800.dp -> 2
        layout.width < 980.dp -> 3
        else -> 4
    }
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("header") {
            DiscoveryHeader("الحلقات", results?.let { "${it.total} ${query.kind.itemLabel}" }, layout,
                query.text, "اسم العمل أو الحلقة أو الفيلم…") { model.updateEpisodes(query.copy(text = it)) }
        }
        fullWidth("filters") {
            DiscoveryToolbar(filters = {
                ViewerTabs(episodeWatchOptions, query.watch, { option ->
                    when (option) {
                        BrowseWatch.All -> "الكل"
                        BrowseWatch.Unwatched -> "غير مشاهد"
                        else -> "مشاهد"
                    }
                }) { model.updateEpisodes(query.copy(watch = it)) }
                ViewerTabs(EpisodeKind.entries, query.kind, { if (it == EpisodeKind.All) "الكل" else it.label },
                    glyph = { kind ->
                        when (kind) {
                            EpisodeKind.Episodes -> ViewerGlyph.Episodes
                            EpisodeKind.Movies -> ViewerGlyph.Poster
                            EpisodeKind.All -> ViewerGlyph.Layers
                        }
                    }) { model.updateEpisodes(query.copy(kind = it)) }
            }, controls = {
                if (state.viewerIsAdmin) {
                    ViewerTabs(EpisodeVisibility.entries, query.visibility,
                        { if (it == EpisodeVisibility.All) "كل الأعمال" else it.label }) {
                        model.updateEpisodes(query.copy(visibility = it))
                    }
                }
                BrowseToolbarButton("تقويم المكتبة", { model.navigate(ViewerDestination.Calendar) }, leading = ViewerGlyph.Calendar)
            })
        }
        items(results?.items.orEmpty(), key = { it.unitId }) { item ->
            EpisodeDirectoryCard(item, today, state.busy, model, decodeImage, canPlay)
        }
        fullWidth("status") {
            val more = if (results?.nextPage != null) model::loadMoreEpisodes else null
            DiscoveryFooter(state.busy, state.error, results?.items?.isEmpty() == true,
                "لا توجد إصدارات مطابقة", results?.total, results?.items?.size ?: 0, query.kind.itemLabel,
                more, more ?: model::refreshEpisodes)
        }
    }
}

@Composable
private fun EpisodeDirectoryCard(
    item: HomeViewingItem, today: LocalDate, busy: Boolean, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean,
) {
    val artworkAction = episodeArtworkAction(item.work.id, item.installmentId, item.episodeId)
    val state by model.state.collectAsState()
    val details = { model.openViewingItem(item, resume = !item.isPlayed) }
    val label = item.watchLabel(state)
    val play = { model.openViewingItem(item, resume = !item.isPlayed, watch = true) }
    val playable = canPlay && item.canWatch(state)
    val number = item.episodeNumber?.takeIf(String::isNotBlank)?.let(::episodeLabel)
    val title = item.episodeTitle?.takeIf(String::isNotBlank) ?: number ?: item.installmentTitle
    val progress = item.durationSeconds?.takeIf { it > 0 && item.positionSeconds > 0 && !item.isPlayed }
        ?.let { (item.positionSeconds.toFloat() / it).coerceIn(0f, 1f) }
    EpisodeCard(
        EpisodeCardDetails(catalogTitle(item.work, null, false), title,
            number.orEmpty(),
            (if (item.episodeId == null) item.work.banner ?: item.artwork else item.artwork ?: item.work.banner)
                ?: item.work.poster, progress = progress, banner = item.work.banner,
            context = item.installmentTitle.takeUnless { item.episodeId == null }, watched = item.isPlayed, airDate = item.releaseDate,
            airDateLabel = item.releaseDate?.takeIf { item.episodeId != null }?.let { episodeDateLabel(it, today) }),
        model, decodeImage, listOfNotNull(
            CardLiftAction(label, ViewerGlyph.Play, play).takeIf { playable },
            CardLiftAction("عرض التفاصيل", ViewerGlyph.Info, details),
            item.downloadAction(state, model),
            CardLiftAction("فتح العمل", ViewerGlyph.Browse) { model.openWork(item.work.id) },
            CardLiftAction(if (item.isPlayed) "إلغاء علامة المشاهدة" else "تعيين كمُشاهد", ViewerGlyph.Check) {
                model.setEpisodeDirectoryWatched(item)
            },
        ) + listOfNotNull(artworkAction), enabled = !busy, directoryCard = true, onPlay = play.takeIf { playable }, playLabel = label, open = details,
    )
}

internal fun episodeDateLabel(value: String, today: LocalDate): String {
    val date = calendarDate(value) ?: return "⁦$value⁩"
    return when (val daysAgo = today.toEpochDays() - date.toEpochDays()) {
        0L -> "اليوم"
        1L -> "أمس"
        2L -> "قبل يومين"
        in 3L..7L -> "قبل ⁦$daysAgo⁩ أيام"
        else -> "⁦$value⁩"
    }
}

private fun directoryColumns(layout: ViewerLayout, preferred: Int) = when {
    layout.width < 640.dp -> 2
    layout.width < 1000.dp -> 3
    else -> preferred
}

private fun ViewerLayout.discoveryFilterWidth(preferred: Dp) =
    if (narrow) minOf(preferred, ((width - gutter * 2 - 8.dp) / 2).coerceAtLeast(0.dp)) else preferred

@Composable
internal fun DiscoveryGrid(layout: ViewerLayout, grid: LazyGridState, columns: Int, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.widthIn(max = layout.contentWidth).fillMaxSize(), state = grid,
        contentPadding = PaddingValues(start = layout.gutter, end = layout.gutter, top = 24.dp,
            bottom = 28.dp + LocalFloatingBarClearance.current),
        horizontalArrangement = Arrangement.spacedBy(if (layout.narrow) 12.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (layout.narrow) 14.dp else 20.dp),
        content = content,
    )
}

internal fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
private fun DiscoveryToolbar(
    filters: @Composable FlowRowScope.() -> Unit,
    controls: @Composable FlowRowScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        if (maxWidth >= 820.dp) {
            val controlWidth = maxWidth * .54f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically,
                    content = filters)
                FlowRow(Modifier.widthIn(max = controlWidth), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(gap), itemVerticalAlignment = Alignment.CenterVertically,
                    content = controls)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
                    itemVerticalAlignment = Alignment.CenterVertically, content = filters)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
                    itemVerticalAlignment = Alignment.CenterVertically, content = controls)
            }
        }
    }
}

@Composable
private fun DiscoveryHeader(
    title: String, count: String?, layout: ViewerLayout, query: String, hint: String, edit: (String) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val heading: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            if (count != null) DiscoveryBadge(count)
        }
    }
    val search: @Composable (Modifier) -> Unit = {
        ViewerCatalogSearch(query, edit, focus, { focusManager.clearFocus() }, it, hint)
    }
    if (layout.narrow) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        heading()
        search(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        heading()
        search(Modifier.width(minOf(360.dp, layout.width * .42f)))
    }
}

@Composable
private fun HiddenWorksChoice(includeHidden: Boolean, modifier: Modifier = Modifier.width(156.dp), change: (Boolean) -> Unit) {
    ViewerChoice("ظهور الأعمال", includeHidden, listOf(false, true),
        { if (it) "تشمل المخفية" else "الأعمال الظاهرة" }, modifier, choose = change)
}

@Composable
private fun DiscoveryBadge(label: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiscoveryBadges(labels: List<String>) {
    if (labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        labels.distinct().forEach { DiscoveryBadge(it) }
    }
}

@Composable
private fun DiscoveryCaption(label: String) {
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DiscoveryFooter(
    busy: Boolean, error: ViewerError?, empty: Boolean, emptyLabel: String,
    total: Int?, shown: Int, itemLabel: String, more: (() -> Unit)?, retry: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            busy -> Status("جارٍ تحميل النتائج…")
            error != null -> {
                Status(error.message, error = true)
                ViewerAction(style = ViewerActionStyle.Outlined, onClick = retry) { Text("إعادة المحاولة") }
            }
            empty -> {
                Text(emptyLabel, style = MaterialTheme.typography.titleMedium)
                DiscoveryCaption("جرّب تغيير البحث أو التصفية.")
            }
        }
        if (total != null && shown > 0) DiscoveryCaption("$shown من $total $itemLabel")
        if (more != null && error == null) ViewerAction(style = ViewerActionStyle.Outlined, onClick = more, enabled = !busy) { Text("عرض المزيد") }
    }
}
