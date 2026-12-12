package io.nahhasio.client

import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.ActionSize
import io.nahhasio.client.ui.ActionTone
import io.nahhasio.client.ui.DesignAction

import io.nahhasio.client.ui.ViewerTooltip
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.LocalDetailGlass
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.DesignAnchored
import io.nahhasio.client.ui.ViewerSurfaceTokens
import io.nahhasio.client.ui.WorkButton
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.WorkMenuItem
import io.nahhasio.client.ui.viewerLine
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.nahhasio.client.api.model.Episode
import io.nahhasio.client.api.model.Installment
import io.nahhasio.client.api.model.WorkDetail
import io.nahhasio.client.api.model.WorkViewerState
import kotlin.math.roundToInt

@Composable
internal fun WorkPage(
    detail: WorkDetail, route: WorkRoute, state: ViewerState, model: ViewerViewModel,
    decodeImage: (ByteArray) -> ImageBitmap?, layout: ViewerLayout, workList: LazyListState,
    episodeList: LazyListState, canPlay: Boolean,
) {
    val title = detail.titleAr?.takeIf(String::isNotBlank) ?: detail.canonicalTitle
    LaunchedEffect(route.id) { if (route.viewing == null) model.loadWorkViewing(route.id) }
    val episode = route.episode.takeUnless { route.inlineEpisode }
    val part = detail.installments.firstOrNull { it.id == route.installmentId } ?: detail.installments.firstOrNull()
    val gutter = layout.gutter
    val film = detail.installments.singleOrNull()?.takeIf { it.kind == Installment.Kind.movie && it.episodes.isEmpty() }
    val fullList = route.showReleases && episode == null && film == null
    val pageList = if (episode == null) workList else episodeList
    var pendingWatch by remember(route.id, part?.id, episode?.id, fullList) { mutableStateOf<WorkWatchChange?>(null) }
    val requestWatch: (WorkWatchChange) -> Unit = { change ->
        if (!state.busy) pendingWatch = route.viewing?.let { change.withScope(detail, it) } ?: change
    }
    pendingWatch?.let { change ->
        WorkWatchConfirmation(change, state.busy, dismiss = { pendingWatch = null }) {
            pendingWatch = null
            model.setWorkUnitWatched(change.installmentId, change.episodeId, change.watched)
        }
    }
    var reverse by remember(route.id, part?.id) { mutableStateOf(false) }
    var episodeFilter by remember(route.id, part?.id) { mutableStateOf(WorkEpisodeFilter.All) }
    val episodeCount = part?.episodes.orEmpty().size
    val inlineReleases = !fullList && episode == null && part != null && film == null
    val orderedEpisodes = remember(part) { part?.episodes.orEmpty().sortedBy { it.position } }
    val releaseEpisodes = remember(orderedEpisodes, reverse, fullList, episodeFilter, route.viewing, part?.id) {
        val ordered = if (reverse) orderedEpisodes.asReversed() else orderedEpisodes
        if (!fullList) ordered.take(9)
        else if (episodeFilter == WorkEpisodeFilter.All) ordered
        else {
            val matching = route.viewing?.units.orEmpty().filter {
                it.installmentId == part?.id && it.isReleased && it.isPlayed == (episodeFilter == WorkEpisodeFilter.Watched)
            }.mapNotNull { it.episodeId }.toSet()
            ordered.filter { it.id in matching }
        }
    }
    state.workInfo?.let { info ->
        WorkInfoDialog(detail, part, episode, info, model, decodeImage) { model.showWorkInfo(null) }
    }
    val choice = if (canPlay) when {
        episode != null && part != null -> detail.playbackChoice(part.id, episode.id)
        !fullList -> detail.nextWatchChoice(route.viewing)
        part != null -> detail.firstPlayableRelease(listOf(part))
        else -> null
    } else null
    val openSources = if (canPlay && choice != null && choice.linked && detail.playbackPolicy?.value != "files-only") {
        { model.selectWorkPlaybackSources(choice.installmentId, choice.episode?.id) }
    } else null
    val detailGlass = if (layout.compactNavigation) rememberHazeState() else null
    androidx.compose.runtime.CompositionLocalProvider(LocalDetailGlass provides detailGlass) {
    Box(Modifier.fillMaxSize()) {
    if (!fullList) WorkBackdrop(episode?.still ?: detail.banner, model, decodeImage,
        if (detailGlass != null && (fullList || episode != null)) Modifier.hazeSource(detailGlass) else Modifier,
        crossfade = episode != null)
    LazyColumn(
        modifier = Modifier.fillMaxSize(), state = pageList,
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(if (fullList) 24.dp else 0.dp),
    ) {
        item(key = "work-header") {
            if (fullList) {
                Row(Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = if (layout.narrow) 16.dp else 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    EpisodeListBack(model::back,
                        if (route.releasesFromOverview) "العودة إلى العمل" else "العودة إلى المكتبة")
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (episodeCount > 0) "الحلقات" else "الإصدارات",
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        Text("⁨$title⁩", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else if (episode != null && part != null) {
                EpisodeStage(detail, part, episode, orderedEpisodes, route.viewing, choice,
                    state.busy, gutter, model, decodeImage,
                    when (route.backFromEpisodeTo) {
                        ViewerDestination.Calendar -> "العودة إلى التقويم"
                        ViewerDestination.Episodes -> "العودة إلى الحلقات"
                        else -> if (route.showReleases) "العودة إلى الحلقات" else "العودة إلى العمل"
                    },
                    openSources, requestWatch, viewportHeight = layout.height)
            } else {
                WorkMasthead(detail, title, part, choice, canPlay, state.busy, layout,
                    model, decodeImage, viewing = route.viewing, canEdit = state.viewerIsAdmin,
                    onInfo = model::showWorkInfo, openSources = openSources, requestWatch = requestWatch)
            }
        }
        state.error?.let { error ->
            item(key = "work-error") { Status(error.message, error = true) }
        }
        state.progressNotice?.let { notice ->
            item(key = "work-progress-notice") { Status(notice.message, error = true) }
        }
        if (!fullList && episode == null) {
            item(key = "work-overview") {
                WorkOverview(detail, film, gutter, layout, pageList, model, decodeImage,
                    openGuide = { model.showWorkInfo(WorkInfoSheet.Guide) },
                    openReleaseInfo = { model.showWorkInfo(WorkInfoSheet.Release) },
                    openDownload = { model.showWorkInfo(WorkInfoSheet.Download) },
                    releases = if (inlineReleases) ({
                        WorkReleaseSection(detail, part, route.viewing,
                            if (canPlay) detail.firstPlayableRelease(listOf(part)) else null, canPlay, state.busy, false, reverse,
                            { reverse = !reverse }, model, decodeImage, requestWatch) { model.showWorkInfo(WorkInfoSheet.Release) }
                        val columns = workEpisodeColumns(layout)
                        releaseEpisodes.chunked(columns).forEach { row ->
                            WorkEpisodeRow(row, columns, detail, part, route.viewing, model, decodeImage, canPlay, state.busy, requestWatch)
                        }
                        if (episodeCount > 0) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                WorkButton("كل الحلقات · ⁦$episodeCount⁩", ViewerGlyph.Episodes, model::showWorkReleases)
                            }
                        }
                    }) else null)
            }
        }
        if (part != null && fullList) {
            item(key = "work-release") {
                Column(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkReleaseSection(detail, part, route.viewing, choice, canPlay, state.busy, fullList, reverse,
                        { reverse = !reverse }, model, decodeImage, requestWatch,
                        filters = if (episodeCount > 0) ({
                            EpisodeListFilters(episodeFilter, releaseEpisodes.size, episodeCount, route.viewing != null) { episodeFilter = it }
                        }) else null) { model.showWorkInfo(WorkInfoSheet.Release) }
                    if (episodeCount > 0 && releaseEpisodes.isEmpty()) Text("لا توجد حلقات تطابق هذا المرشّح.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val columns = ((layout.width - gutter * 2 + 16.dp) / 300.dp).toInt().coerceIn(1, 4)
            val rows = releaseEpisodes.chunked(columns)
            items(rows.size, key = { "episodes-${rows[it].first().id}" }) { index ->
                Box(Modifier.padding(horizontal = gutter).padding(bottom = 4.dp)) {
                    WorkEpisodeRow(rows[index], columns, detail, part, route.viewing, model, decodeImage, canPlay, state.busy,
                        requestWatch, hideWatchedBadge = false)
                }
            }
        }
        if (!fullList && episode == null) item(key = "work-community") {
            WorkCommunity(detail, model, decodeImage, layout, gutter)
        }
        if (!fullList && episode == null && model.canSaveOffline) item(key = "work-save-device") {
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkButton("حفظ بيانات العمل على هذا الجهاز", ViewerGlyph.Bookmark, { model.saveWorkToDevice(detail.id) },
                    enabled = !state.busy)
                state.offlineNotice?.let { Status(it) }
            }
        }
        if (!fullList && episode == null) item(key = "work-discussion") {
            WorkDiscussion(detail.id, state, model, gutter)
        }
    }
    }
    }
}

private fun workEpisodeColumns(layout: ViewerLayout) = when {
    layout.wide -> 3
    layout.narrow -> 1
    else -> 2
}

@Composable
private fun EpisodeListBack(back: () -> Unit, label: String) {
    ViewerTooltip(label) {
        WorkIconButton(label, ViewerGlyph.Back, back, Modifier.size(ViewerSurfaceTokens.touchTarget))
    }
}

@Composable
private fun WorkActionMenu(
    detail: WorkDetail, openSources: (() -> Unit)?, openDetails: () -> Unit, openDownload: () -> Unit, busy: Boolean,
    isFavorite: Boolean?, toggleFavorite: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var external by remember { mutableStateOf(false) }
    val triggerFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val keyboard = LocalViewerKeyboardNavigation.current
    val uriHandler = LocalUriHandler.current
    val links = remember(detail) { workExternalLinks(detail) }
    fun closeMenu() {
        open = false
        if (keyboard) triggerFocus.requestFocus()
    }
    DesignAnchored(
        open, { if (it) open = true else if (external) external = false else closeMenu() },
        minimumWidth = 232.dp,
        anchor = {
            WorkIconButton("المزيد من الخيارات", ViewerGlyph.More, { external = false; open = !open },
                Modifier.size(workHeroActionHeight).focusRequester(triggerFocus).semantics {
                    stateDescription = if (open) "موسّع" else "مطوي"
                }, enabled = !busy, active = open)
        },
    ) {
            if (open && keyboard) LaunchedEffect(external) {
                withFrameNanos { }
                firstItemFocus.requestFocus()
            }
            if (external) {
                WorkMenuItem("المصادر الخارجية", ViewerGlyph.Back, modifier = Modifier.focusRequester(firstItemFocus)) {
                    external = false
                }
                ViewerDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = viewerLine)
                links.forEach { link ->
                    WorkMenuItem(link.label, ViewerGlyph.Link, trailing = ViewerGlyph.External, iconColor = link.tint) {
                        closeMenu()
                        runCatching { uriHandler.openUri(link.url) }
                    }
                }
            } else {
                Text("خيارات العمل", Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 5.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                WorkMenuItem("تفاصيل العمل", ViewerGlyph.Info, modifier = Modifier.focusRequester(firstItemFocus)) {
                    closeMenu()
                    openDetails()
                }
                if (links.isNotEmpty()) WorkMenuItem("المصادر الخارجية", ViewerGlyph.Link, trailing = ViewerGlyph.Forward) {
                    external = true
                }
                if (openSources != null) WorkMenuItem("مصادر التشغيل", ViewerGlyph.Layers) {
                    closeMenu()
                    openSources()
                }
                ViewerDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = viewerLine)
                WorkMenuItem("تنزيل الفيديو", ViewerGlyph.Download) { closeMenu(); openDownload() }
                WorkMenuItem(if (isFavorite == true) "إزالة من المفضلة" else "إضافة إلى المفضلة",
                    ViewerGlyph.Heart, enabled = isFavorite != null) { closeMenu(); toggleFavorite() }
            }
    }
}

private data class WorkExternalLink(val label: String, val url: String, val tint: Color)

private fun workExternalLinks(work: WorkDetail): List<WorkExternalLink> = buildList {
    val first = work.installments.firstOrNull()
    val series = work.installments.any { it.kind.value == "season" }
    fun addIds(ids: io.nahhasio.client.api.model.ExternalIds, television: Boolean) {
        ids.imdbId?.trim()?.takeIf { it.matches(Regex("tt[0-9]+")) }?.let {
            add(WorkExternalLink("IMDb", "https://www.imdb.com/title/$it/", Color(0xFFFFC246)))
        }
        ids.tmdbId?.takeIf { it > 0 }?.let {
            add(WorkExternalLink("TMDB", "https://www.themoviedb.org/${if (television) "tv" else "movie"}/$it", Color(0xFF72D8AA)))
        }
        ids.anilistId?.takeIf { it > 0 }?.let {
            add(WorkExternalLink("AniList", "https://anilist.co/anime/$it", Color(0xFF77C8FF)))
        }
        ids.malId?.takeIf { it > 0 }?.let {
            add(WorkExternalLink("MyAnimeList", "https://myanimelist.net/anime/$it", Color(0xFF77C8FF)))
        }
    }
    addIds(work.externalIds, series)
    if (first != null && (isEmpty() || (work.installments.size == 1 && first.kind.value == "movie"))) {
        addIds(first.externalIds, first.kind.value == "season")
    }
}.distinctBy { it.url }

@Composable
private fun WorkReleaseSection(
    detail: WorkDetail, part: Installment, viewing: WorkViewerState?, choice: WorkPlaybackChoice?,
    canPlay: Boolean, busy: Boolean, fullList: Boolean, reverse: Boolean, sort: () -> Unit,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, requestWatch: (WorkWatchChange) -> Unit,
    filters: (@Composable () -> Unit)? = null, onInfo: () -> Unit,
) {
    val units = viewing?.units?.filter { it.installmentId == part.id && it.isReleased }
    val watched = units?.count { it.isPlayed } ?: 0
    val complete = !units.isNullOrEmpty() && watched == units.size
    val title: @Composable () -> Unit = {
            Text(if (part.kind == Installment.Kind.season) "الحلقات" else "الإصدار",
                Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
    }
    val releasePicker: @Composable () -> Unit = {
        if (detail.installments.size > 1) {
            ViewerChoice("حدد الإصدار", part, detail.installments, Installment::displayTitle,
                Modifier.width(164.dp), leading = ViewerGlyph.Layers, choose = { model.selectWorkRelease(it.id) })
        } else if (fullList && part.episodes.isNotEmpty()) {
            ReleaseFact(part.displayTitle(), ViewerGlyph.Layers, MaterialTheme.colorScheme.onSurface)
        }
    }
    val commands: @Composable () -> Unit = {
        if (fullList && part.episodes.isNotEmpty()) DesignAction("تفاصيل الإصدار", onInfo,
            tone = ActionTone.Secondary, size = ActionSize.Medium, icon = ViewerGlyph.Info, iconOnly = true)
        DesignAction(if (complete) "إلغاء مشاهدة الإصدار" else "تعيين الإصدار كمُشاهد",
            { requestWatch(WorkWatchChange(part.displayTitle(), !complete, part.id)) },
            tone = ActionTone.Secondary, enabled = !busy && !units.isNullOrEmpty(), selected = complete,
            icon = ViewerGlyph.Tick, iconOnly = true)
        if (part.episodes.size > 1) DesignAction(
            if (reverse) "الأحدث أولًا" else "الأقدم أولًا", sort, tone = ActionTone.Secondary, icon = ViewerGlyph.Sort,
        )
        DesignAction("تنزيل", { model.showWorkInfo(WorkInfoSheet.Download) }, tone = ActionTone.Secondary,
            icon = ViewerGlyph.Download)
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (fullList) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, viewerLine)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val split = maxWidth >= 500.dp
                        if (split) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Box { releasePicker() }
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    commands()
                                }
                            }
                        } else FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            releasePicker()
                            commands()
                        }
                    }
                    if (filters != null) {
                        ViewerDivider()
                        filters()
                    }
                }
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val controls: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    releasePicker()
                    commands()
                }
            }
            if (maxWidth >= 520.dp) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                title()
                controls()
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                title()
                controls()
            }
        }
        if (!fullList || part.episodes.isEmpty()) {
            WorkReleaseCard(part, detail, model, decodeImage, choice, canPlay, busy, fullList, onInfo,
                watched = watched, released = units?.size, moviePosition = units?.firstOrNull { it.episodeId == null }?.positionSeconds ?: 0)
        }
    }
}

@Composable
private fun WorkEpisodeRow(
    row: List<Episode>, columns: Int, detail: WorkDetail, part: Installment, viewing: WorkViewerState?,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, canPlay: Boolean, busy: Boolean,
    requestWatch: (WorkWatchChange) -> Unit, hideWatchedBadge: Boolean = true,
) {
    val studio = LocalOpenEpisodeArtwork.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (entry in row) key(entry.id) {
            val selection = if (canPlay) detail.playbackChoice(part.id, entry.id) else null
            val unit = viewing?.units?.firstOrNull { it.installmentId == part.id && it.episodeId == entry.id }
            val watched = unit?.isPlayed == true
            val details = { model.openEpisode(entry.id) }
            val play = selection?.let { choice ->
                if (choice.linked) ({ model.playEpisodeFromWork(part.id, entry.id, restart = watched) }) else details
            }
            val toggle = { requestWatch(WorkWatchChange(entry.displayTitle(), unit?.isPlayed != true, part.id, entry.id)) }
            EpisodeCard(
                EpisodeCardDetails(detail.displayTitle(), entry.displayTitle(), episodeLabel(entry.number), entry.still ?: detail.banner,
                    progress = unit?.durationSeconds?.takeIf { it > 0 && unit.positionSeconds > 0 && !unit.isPlayed }
                        ?.let { (unit.positionSeconds.toFloat() / it).coerceIn(0f, 1f) },
                    badge = "قريبًا".takeIf { entry.releaseState == Episode.ReleaseState.upcoming },
                    summary = entry.summary, runtime = entry.runtimeMinutes, watched = watched),
                model, decodeImage, buildList {
                    add(CardLiftAction("تفاصيل الحلقة", ViewerGlyph.Info, details))
                    if (play != null) add(CardLiftAction(if (watched) "إعادة المشاهدة" else "المشاهدة",
                        if (watched) ViewerGlyph.Reset else ViewerGlyph.Play, play))
                    studio?.let { edit ->
                        add(CardLiftAction("تحرير صورة الحلقة", ViewerGlyph.Artwork) {
                            edit(StudioTarget(detail.id, StudioSlot(StudioRole.Still, part.id, entry.id)))
                        })
                    }
                }, Modifier.weight(1f), enabled = !busy, workCard = true,
                showWatchedBadge = !hideWatchedBadge,
                onPlay = play,
                onDetails = details.takeIf { play != null },
                toggleWatched = toggle.takeIf { unit?.isReleased == true && !busy },
                open = details,
            )
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun WorkMasthead(
    detail: WorkDetail, title: String, part: Installment?, choice: WorkPlaybackChoice?,
    canPlay: Boolean, busy: Boolean, layout: ViewerLayout, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    viewing: io.nahhasio.client.api.model.WorkViewerState?, canEdit: Boolean,
    onInfo: (WorkInfoSheet) -> Unit, openSources: (() -> Unit)?, requestWatch: (WorkWatchChange) -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val openArtworkStudio = LocalOpenArtworkStudio.current
    val artwork = detail.banner
    val completed = workFullyWatched(viewing)
    val selectedUnit = choice?.let { target ->
        viewing?.units?.firstOrNull { it.installmentId == target.installmentId && it.episodeId == target.episode?.id }
    }
    val height = when {
        layout.short -> 345.dp
        layout.narrow -> 490.dp
        else -> (layout.height * .90f).coerceIn(610.dp, 1050.dp)
    }
    val gutter = if (layout.wide) 48.dp else layout.gutter
    val wide = layout.wide && !layout.short
    val heroArt by rememberCatalogBitmap(artwork, if (layout.narrow) 640 else 1280, model, decodeImage)
    val glass = LocalDetailGlass.current
    Box(Modifier.fillMaxWidth().heightIn(min = height).clipToBounds()) {
        heroArt?.let { bitmap ->
            Box(Modifier.matchParentSize().then(if (glass != null) Modifier.hazeSource(glass) else Modifier)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.White, .59f to Color.White, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn)
                }) {
                Image(bitmap, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                    alignment = if (wide) Alignment.Center else Alignment.TopCenter)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to bg.copy(alpha = .36f), .16f to Color.Transparent, .56f to Color.Transparent, 1f to bg.copy(alpha = .62f),
                )))
                if (!layout.narrow) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    0f to Color.Transparent, .49f to bg.copy(alpha = .05f), 1f to bg.copy(alpha = .71f),
                )))
            }
        }
        val backModifier = Modifier.align(Alignment.TopStart).padding(horizontal = gutter, vertical = 16.dp)
        if (glass != null) WorkBack(model::back, "رجوع", backModifier)
        else WorkButton("العودة إلى المكتبة", ViewerGlyph.Back, model::back, backModifier, filled = true)
        if (canEdit && openArtworkStudio != null) {
            WorkButton(if (layout.narrow) "الصور" else "استوديو الصور", ViewerGlyph.Artwork,
                { openArtworkStudio(detail.id) },
                Modifier.align(Alignment.TopEnd).padding(horizontal = gutter, vertical = 16.dp), enabled = !busy, filled = true)
        }
        val main: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val logo by rememberCatalogBitmap(detail.logo, 640, model, decodeImage)
                if (logo != null) {
                    Image(checkNotNull(logo), title, Modifier.widthIn(max = 345.dp).fillMaxWidth()
                        .height(if (layout.narrow || layout.short) 92.dp else 128.dp).semantics { heading() },
                        alignment = Alignment.CenterStart, contentScale = ContentScale.Fit)
                } else {
                    val size = if (layout.narrow || layout.short) 37.sp else 56.sp
                    Text("⁨$title⁩", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = size, lineHeight = size * 1.16f,
                            fontWeight = FontWeight.SemiBold), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                val facts = listOfNotNull(
                    detail.age.takeIf(String::isNotBlank)?.let(::workAge),
                    detail.releaseYear?.let { "⁦$it⁩" },
                    part?.runtimeMinutes?.takeIf { part.episodes.isEmpty() }?.let { "⁦$it⁩ دقيقة" }
                        ?: detail.episodeCount.takeIf { it > 0 }?.let { "⁦$it⁩ حلقة" },
                )
                if (facts.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        facts.forEach { fact ->
                            Surface(shape = CircleShape, color = Color(0x77303034), border = BorderStroke(1.dp, viewerLine)) {
                                Text("⁨$fact⁩", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                WorkFacetChips(vocabularyChips(WorkFacet.Genres, detail.genres.take(5)), model)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    if (choice != null) WorkPlayButton(choice, model, busy, Modifier.height(workHeroActionHeight),
                        replay = completed, resume = selectedUnit?.let { !it.isPlayed && it.positionSeconds > 0 } == true)
                    // TODO: Wire Save Work to the account-scoped offline snapshot store.
                    WorkIconButton("حفظ العمل", ViewerGlyph.Bookmark, {}, Modifier.size(workHeroActionHeight), enabled = false)
                    WorkIconButton("الإعلانات التشويقية", ViewerGlyph.Episodes, { model.openWorkClips(detail) },
                        Modifier.size(workHeroActionHeight), enabled = !detail.trailers.isNullOrEmpty())
                    WorkActionMenu(detail, openSources, { onInfo(WorkInfoSheet.Details) }, { onInfo(WorkInfoSheet.Download) },
                        busy, viewing?.isFavorite, model::toggleWorkFavorite)
                }
                if (choice == null) {
                    Text(if (!canPlay) "مشغّل الفيديو غير متاح في هذا الإصدار من التطبيق." else "لا يوجد مصدر تشغيل متاح لهذا الإصدار.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val card: @Composable (Modifier) -> Unit = { modifier ->
            WorkViewingCard(detail, part, choice, viewing, busy, modifier, onInfo, requestWatch)
        }
        val content = Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .padding(start = gutter, end = gutter, top = 90.dp, bottom = if (wide) 76.dp else 24.dp)
        if (wide) {
            Row(content, verticalAlignment = Alignment.Bottom) {
                main(Modifier.weight(1f).widthIn(max = 560.dp))
                Spacer(Modifier.width(32.dp))
                card(Modifier.width(320.dp))
            }
        } else {
            Column(content, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                main(Modifier.fillMaxWidth())
                Box(Modifier.heightIn(min = 180.dp), contentAlignment = Alignment.BottomStart) {
                    card(Modifier.widthIn(max = 320.dp).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun WorkReleaseCard(
    part: Installment, detail: WorkDetail, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    choice: WorkPlaybackChoice?, canPlay: Boolean, busy: Boolean, fullList: Boolean, onInfo: () -> Unit,
    watched: Int, released: Int?, moviePosition: Int,
) {
    val design = Design.current
    val p = design.colors
    val season = part.kind == Installment.Kind.season
    val complete = released != null && released > 0 && watched >= released
    val accent = if (complete) Color(0xFF72D8AA) else MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val poster = part.artwork.firstOrNull { it.role.value == "poster" }?.id ?: detail.poster?.id
    val upcoming = part.releaseState == Installment.ReleaseState.upcoming
    val score = remember(part.scores) { installmentScore(criterionScores(part.scores)) }
    val languages = languageChips(workLanguageCodes(detail, part))
    val status = if (upcoming) "قريبًا" else statusLabel(part.status.value) ?: statusLabel(part.releaseState.value)
    val summary = part.summary.trim().takeIf { it.isNotEmpty() && (fullList || it != detail.summary.trim()) }
    Surface(Modifier.fillMaxWidth(), shape = design.shape(SurfaceKind.Card, 1), color = p.panel,
        border = BorderStroke(1.dp, p.line.copy(alpha = .58f))) {
        Column {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
                val wide = maxWidth >= 540.dp
                val badges: @Composable () -> Unit = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        status?.let {
                            Surface(shape = CircleShape, color = p.raised) {
                                Text(it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        score?.let { WorkScoreBadge((it * 10).roundToInt(), 29.dp) }
                    }
                }
                val header: @Composable (Modifier) -> Unit = { modifier ->
                    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⁨${part.displayTitle()}⁩", Modifier.weight(1f, fill = false).semantics { heading() },
                            style = if (wide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold)
                        WorkIconButton("تفاصيل الإصدار", ViewerGlyph.Info, onInfo, Modifier.size(38.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 11.dp)) {
                    if (poster != null) {
                        val bitmap by rememberCatalogBitmapId(poster, 320, model, decodeImage)
                        Surface(Modifier.width(if (wide) 88.dp else 62.dp).aspectRatio(2f / 3f),
                            shape = design.shape(SurfaceKind.Card), border = BorderStroke(1.dp, viewerLine)) {
                            bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            header(Modifier.weight(1f))
                            badges()
                        } else {
                            header(Modifier.fillMaxWidth())
                            badges()
                        }
                        val metadata: @Composable () -> Unit = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                part.releaseDate?.let { ReleaseFact("⁦${it.replace('-', '/')}⁩", ViewerGlyph.Calendar, muted) }
                                part.runtimeMinutes?.let { ReleaseFact("⁦$it⁩ دقيقة", ViewerGlyph.Clock, muted) }
                                if (season && released != null && released > 0) {
                                    ReleaseFact("شوهد ⁦$watched⁩ من ⁦$released⁩ حلقة", ViewerGlyph.Tick.takeIf { complete },
                                        if (complete) accent else muted)
                                }
                                if (part.episodes.isNotEmpty() && part.episodes.size != released) {
                                    ReleaseFact("⁦${part.episodes.size}⁩ حلقة", ViewerGlyph.Episodes, muted)
                                }
                            }
                        }
                        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { metadata() }
                            if (languages.isNotEmpty()) Box(Modifier.widthIn(max = 190.dp)) { WorkFacetChips(languages, model) }
                        } else {
                            metadata()
                            if (languages.isNotEmpty()) WorkFacetChips(languages, model)
                        }
                        summary?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                            maxLines = 4, overflow = TextOverflow.Ellipsis) }
                        if (part.episodes.isEmpty()) {
                            if (choice != null) Box(Modifier.align(if (wide) Alignment.End else Alignment.Start)) {
                                WorkPlayButton(choice, model, busy, replay = complete, resume = moviePosition > 0)
                            } else if (canPlay && !upcoming) Text("لا يتوفر ملف أو مصدر لهذا الإصدار.",
                                style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                }
            }
            if (season && released != null && released > 0) {
                LinearProgressIndicator(progress = { (watched.toFloat() / released).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp), color = accent,
                    trackColor = Color.White.copy(alpha = .08f), gapSize = 0.dp, drawStopIndicator = {})
            }
        }
    }
}

@Composable
private fun ReleaseFact(text: String, glyph: ViewerGlyph?, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) ViewerIcon(glyph, color, Modifier.size(15.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun WorkPlayButton(
    choice: WorkPlaybackChoice, model: ViewerViewModel, busy: Boolean, modifier: Modifier = Modifier,
    replay: Boolean = false, resume: Boolean = false,
) {
    val label = when {
        replay -> "إعادة المشاهدة"
        resume -> "تابع المشاهدة"
        else -> "شاهد الآن"
    }
    WorkButton(label, if (replay) ViewerGlyph.Reset else ViewerGlyph.FilledPlay,
        { model.playWork(choice.installmentId, choice.episode?.id, restart = replay) },
        modifier, enabled = !busy, primary = true)
}

private val workHeroActionHeight = 48.dp

internal fun Installment.displayTitle() = title.ifBlank { "الإصدار ⁦$position⁩" }
internal fun Episode.displayTitle() = title?.takeIf(String::isNotBlank) ?: episodeLabel(number)
internal fun workAge(age: String) = if (age == "all") "للجميع" else if (age.isBlank()) "دون تصنيف عمري" else age
