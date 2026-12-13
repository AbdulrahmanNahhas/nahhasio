package io.nahhasio.client

import io.nahhasio.client.ui.ViewerSegments
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.CatalogEntry
import io.nahhasio.client.api.model.FacetOption
import io.nahhasio.client.api.model.HomeViewingItem
import io.nahhasio.client.api.model.WorkSummary

internal data class HomeContinuation(val item: HomeViewingItem, val resume: Boolean)

internal fun homeContinuation(resume: List<HomeViewingItem>, next: List<HomeViewingItem>): List<HomeContinuation> =
    (resume.filter { it.positionSeconds > 0 && !it.isPlayed }.map { HomeContinuation(it, true) } +
        next.filterNot { it.isPlayed }.map { HomeContinuation(it, it.positionSeconds > 0) })
        .distinctBy { it.item.work.id }.take(12)

internal fun HomeViewingItem.watchIntent(next: Boolean) = when {
    !isPlayed && positionSeconds > 0 -> WatchIntent.Resume
    isPlayed -> WatchIntent.Replay
    startsNewSeason == true -> WatchIntent.NewSeason
    next && episodeId != null -> WatchIntent.NextEpisode
    else -> WatchIntent.Start
}

internal fun HomeViewingItem.watchLabel(state: ViewerState, next: Boolean = false) =
    watchLabel(watchIntent(next), episodeNumber,
        hasLinkedFile == true || state.downloadFor(work.id, installmentId, episodeId) != null)

internal fun HomeViewingItem.canWatch(state: ViewerState) =
    hasLinkedFile != false || work.playbackPolicy?.value != "files-only" ||
        state.downloadFor(work.id, installmentId, episodeId) != null

internal fun HomeViewingItem.downloadAction(state: ViewerState, model: ViewerViewModel): CardLiftAction? {
    if (!model.canDownloadToDevice || !canWatch(state) || state.downloadFor(work.id, installmentId, episodeId) != null) return null
    val label = if (episodeId == null) "تنزيل الفيديو" else "تنزيل الحلقة"
    return CardLiftAction(label, ViewerGlyph.Download) { model.downloadVideo(work.id, installmentId, episodeId) }
}

@Composable
internal fun Home(
    state: ViewerState, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    layout: ViewerLayout, listState: LazyListState, canPlay: Boolean, openReleases: () -> Unit, openPicks: () -> Unit,
) {
    val feed = state.home
    val continuing = homeContinuation(feed?.resume.orEmpty(), feed?.nextUp.orEmpty())
    val continuingIds = continuing.map { it.item.work.id }.toSet()
    val following = feed?.followingEpisodes.orEmpty().filterNot { it.work.id in continuingIds }
    val recent = feed?.recentEpisodes.orEmpty()
    val recommended = feed?.recommendations?.items.orEmpty()
    val upcoming = feed?.upcoming.orEmpty()
    val planets = remember(state.planets) { state.planets.orEmpty().matchingPlanets("").filter { it.count > 0 }.take(8) }
    val studioOptions = state.entities(EntityDirectory.Studios, includeHidden = false)
    val peopleOptions = state.entities(EntityDirectory.People, includeHidden = false)
    val studios = remember(studioOptions) { homeEntities(studioOptions, EntityDirectory.Studios) }
    val people = remember(peopleOptions) { homeEntities(peopleOptions, EntityDirectory.People) }
    val winners = remember(state.awards.result) {
        state.awards.result?.programs.orEmpty().flatMap { it.propertyEntries }
            .filter { it.result.value == "winner" }.distinctBy { it.workId }.take(12)
    }
    LaunchedEffect(model, feed != null) {
        if (feed != null) model.loadHomeDirectories()
    }
    val episodeWidth = if (layout.narrow) 228.dp else 304.dp
    val posterWidth = if (layout.narrow) 143.dp else 180.dp
    LazyColumn(
        Modifier.fillMaxSize(), state = listState,
        verticalArrangement = Arrangement.spacedBy(if (layout.narrow) 28.dp else 42.dp),
        contentPadding = PaddingValues(bottom = 34.dp + LocalFloatingBarClearance.current),
    ) {
        item(key = "home-hero") {
            val featured = feed?.featured.orEmpty()
            if (featured.isNotEmpty()) HomeHero(featured, continuing, state, layout, model, decodeImage, canPlay)
            else if (feed != null || state.busy) Box(
                Modifier.fillMaxWidth().height(if (layout.short) 150.dp else 240.dp), contentAlignment = Alignment.Center,
            ) { Status(if (state.busy) "جارٍ تحميل المكتبة…" else "لا توجد أعمال عامة بعد.") }
        }
        state.error?.let { error ->
            item(key = "home-error") {
                Column(Modifier.padding(horizontal = layout.gutter)) {
                    Status(error.message, error = true)
                    ViewerAction(style = ViewerActionStyle.Text, onClick = model::reloadHome) { Text("إعادة المحاولة") }
                }
            }
        }
        if (continuing.isNotEmpty()) item(key = "home-continue") {
            ViewerShelf("تابع مشاهدتك", layout, open = { model.navigate(ViewerDestination.History) }) {
                items(continuing, key = { it.item.work.id }) {
                    HomeEpisode(it.item, it.resume, episodeWidth, state.busy, model, decodeImage, canPlay, next = !it.resume)
                }
            }
        }
        if (state.homeReleases.isNotEmpty()) item(key = "home-latest-releases") {
            ViewerShelf("صدر حديثًا", layout, open = openReleases.takeUnless { state.busy }) {
                items(state.homeReleases, key = { it.browseKey }) {
                    HomePoster(it.work, it, posterWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (recent.isNotEmpty() || following.isNotEmpty()) item(key = "home-episodes") {
            var showAll by remember { mutableStateOf(false) }
            val entries = if (showAll || following.isEmpty()) recent else following
            ViewerShelf("أحدث الحلقات", layout, open = { model.navigate(ViewerDestination.Episodes) }, controls = {
                if (following.isNotEmpty() && recent.isNotEmpty()) HomeScopePicker("متابعتي", "كل المكتبة", showAll) { showAll = it }
            }) {
                items(entries.distinctBy { it.episodeId ?: it.installmentId }, key = { it.episodeId ?: it.installmentId }) {
                    HomeEpisode(it, !it.isPlayed && it.positionSeconds > 0, episodeWidth, state.busy, model, decodeImage, canPlay)
                }
            }
        }
        if (recommended.isNotEmpty()) item(key = "home-recommendations") {
            ViewerShelf("مختارات المكتبة", layout, open = openPicks.takeUnless { state.busy }) {
                items(recommended.distinctBy { it.id }, key = { it.id }) {
                    HomePoster(it, null, posterWidth, state.busy, model, decodeImage)
                }
            }
        }
        if (upcoming.isNotEmpty()) item(key = "home-upcoming") {
            ViewerShelf("قريبًا", layout, open = model::openUpcomingCalendar) {
                items(upcoming.distinctBy { it.id }, key = { it.id }) { part ->
                    val title = part.workTitleAr?.takeIf(String::isNotBlank) ?: part.workTitle
                    val open = { model.openWork(part.workId, part.id) }
                    EpisodeCard(EpisodeCardDetails(title, part.title, homeDate(part.releaseDate), part.banner ?: part.poster,
                        badge = "قريبًا", banner = part.banner), model, decodeImage,
                        listOf(CardLiftAction("عرض الإصدار", ViewerGlyph.Browse, open)), Modifier.width(episodeWidth),
                        enabled = !state.busy, open = open)
                }
            }
        }
        if (planets.isNotEmpty()) item(key = "home-planets") {
            ViewerShelf(ViewerDestination.Planets.label, layout, open = { model.navigate(ViewerDestination.Planets) }) {
                items(planets, key = { it.id }) { planet ->
                    PlanetCard(planet.nameAr, planet.icon, planet.primaryColor, planet.secondaryColor,
                        planetBitmap(planet, model, decodeImage), Modifier.width(episodeWidth), workCount = planet.count, planetId = planet.id) {
                        ViewerRoute.Detail.of(ViewerDetail.Planet, planet.id, planet.nameAr)?.let(model::navigate)
                    }
                }
            }
        }
        if (studios.isNotEmpty()) item(key = "home-studios") {
            HomeEntityShelf(EntityDirectory.Studios, studios, layout, model, decodeImage)
        }
        if (people.isNotEmpty()) item(key = "home-people") {
            HomeEntityShelf(EntityDirectory.People, people, layout, model, decodeImage)
        }
        if (winners.isNotEmpty()) item(key = "home-awards") {
            ViewerShelf("أعمال فائزة", layout, open = { model.navigate(ViewerDestination.Awards) }) {
                items(winners, key = { it.id }) { award ->
                    AwardCard(award, model, decodeImage, Modifier.width(posterWidth))
                }
            }
        }
        if (feed != null) item(key = "home-discover") {
            HomeDirectoryLink(ViewerDestination.Calendar, layout, model, "تصفّح مواعيد الحلقات وإصدارات المكتبة")
        }
        if (state.busy && feed == null) item(key = "home-loading") {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = layout.gutter))
        }
    }
}

@Composable
private fun HomeScopePicker(first: String, second: String, secondSelected: Boolean, change: (Boolean) -> Unit) {
    ViewerSegments(listOf(false, true), secondSelected, { if (it) second else first }, change, showCheck = false)
}

@Composable
private fun HomePoster(
    work: WorkSummary, entry: CatalogEntry?, width: Dp, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val part = entry?.installment
    val display = remember {
        BrowseDisplay().editCard { copy(title = true, metadata = true, status = false) }
    }
    CatalogCard(work, model, decodeImage, display, Modifier.width(width), entry = entry, enabled = !busy,
        openReleases = if (work.installmentCount > 0) ({ model.openWork(work.id, part?.id, showReleases = true) }) else null) {
        model.openWork(work.id, part?.id)
    }
}

@Composable
internal fun HomeEpisode(
    item: HomeViewingItem, resume: Boolean, width: Dp, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean = true, next: Boolean = false,
) {
    val state by model.state.collectAsState()
    val label = item.watchLabel(state, next)
    val playable = canPlay && item.canWatch(state)
    val artworkAction = episodeArtworkAction(item.work.id, item.installmentId, item.episodeId)
    val duration = item.durationSeconds?.takeIf { it > 0 }
    val progress = if (resume) duration?.let { (item.positionSeconds.toFloat() / it).coerceIn(0f, 1f) } else null
    val remaining = if (resume) duration?.minus(item.positionSeconds)?.takeIf { it > 0 } else null
    val unit = item.episodeTitle?.takeIf(String::isNotBlank) ?: item.installmentTitle
    val metadata = item.episodeNumber?.takeIf(String::isNotBlank)?.let(::episodeLabel).orEmpty()
    val details = { model.openViewingItem(item, resume) }
    val play = { model.openViewingItem(item, resume, watch = true) }
    EpisodeCard(EpisodeCardDetails(catalogTitle(item.work, null, false), unit, metadata,
        item.artwork ?: item.work.banner ?: item.work.poster, progress,
        badge = remaining?.let { "متبقٍ ⁦${(it - 1) / 60 + 1}⁩ د" }, banner = item.work.banner,
        context = item.installmentTitle),
        model, decodeImage, buildList {
            if (playable) add(CardLiftAction(label, ViewerGlyph.Play, play))
            add(CardLiftAction("عرض التفاصيل", ViewerGlyph.Info, details))
            item.downloadAction(state, model)?.let { add(it) }
            add(CardLiftAction("فتح العمل", ViewerGlyph.Browse) { model.openWork(item.work.id) })
            add(CardLiftAction(if (item.isPlayed) "إلغاء علامة المشاهدة" else "وضع علامة تمت مشاهدته", ViewerGlyph.Check) {
                model.setHomeWatched(item)
            })
            artworkAction?.let { add(it) }
        }, Modifier.width(width), enabled = !busy, onPlay = play.takeIf { playable }, playLabel = label,
        open = details)
}

private fun homeDate(date: String?): String =
    date?.takeIf(String::isNotBlank)?.let { "⁦$it⁩" }.orEmpty()

private fun homeEntities(entities: List<FacetOption>, directory: EntityDirectory) =
    entities.matchingEntities(directory.options()).sortedByDescending(FacetOption::hasDirectoryArtwork).take(10)

@Composable
private fun HomeEntityShelf(
    directory: EntityDirectory, entities: List<FacetOption>, layout: ViewerLayout, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?,
) {
    ViewerShelf(directory.destination.label, layout, open = { model.navigate(directory.destination) }) {
        items(entities, key = { it.value }) { entity ->
            val bitmap by rememberCatalogBitmapId(entity.artworkId, entityArtworkWidth, model, decodeImage)
            val target = ViewerRoute.Detail.of(directory.detail, entity.value, entity.label)
            EntityCard(entity.label, directory.kind, bitmap, target?.let { { model.navigate(it) } },
                Modifier.width(if (layout.narrow) 116.dp else 168.dp), details = "⁦${entity.count}⁩ عمل", entityId = entity.value)
        }
    }
}

@Composable
private fun HomeDirectoryLink(destination: ViewerDestination, layout: ViewerLayout, model: ViewerViewModel, caption: String) {
    val open = { model.navigate(destination) }
    Column(Modifier.fillMaxWidth().padding(horizontal = layout.gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ViewerShelfTitle(destination.label, open, Modifier)
        Surface(onClick = open, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewerIcon(destination.glyph, MaterialTheme.colorScheme.onSurfaceVariant)
                Text(caption, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
