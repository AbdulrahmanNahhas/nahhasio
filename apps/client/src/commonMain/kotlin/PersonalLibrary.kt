package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.ProfileSection
import io.nahhasio.client.ui.*

internal enum class PersonalSection(
    val group: ViewerDestination, val section: ProfileSection, val label: String, val glyph: ViewerGlyph,
) {
    Favorites(ViewerDestination.Collections, ProfileSection.favorites, "المفضلة", ViewerGlyph.Heart),
    Collections(ViewerDestination.Collections, ProfileSection.collections, "المجموعات", ViewerGlyph.Layers),
    Watching(ViewerDestination.History, ProfileSection.watching, "قيد المشاهدة", ViewerGlyph.Play),
    Watched(ViewerDestination.History, ProfileSection.watched, "المشاهدة المكتملة", ViewerGlyph.Check),
    History(ViewerDestination.History, ProfileSection.history, "زيارات صفحات الأعمال", ViewerGlyph.Clock),
}

@Composable
internal fun LibraryNavigation(active: ViewerDestination, model: ViewerViewModel) {
    val sections = listOf(ViewerDestination.Library) + ViewerDestination.Library.childDestinations()
        .filter { it != ViewerDestination.DeviceSaved || model.canSaveOffline }
    BoxWithConstraints {
        ViewerTabs(sections, active, { destination ->
            when (destination) {
                ViewerDestination.Library -> "نظرة عامة"
                ViewerDestination.DeviceSaved -> "المحفوظة"
                ViewerDestination.History -> "النشاط"
                else -> if (maxWidth < 430.dp) "المفضلة" else "المفضلة والمجموعات"
            }
        }, compact = maxWidth < 430.dp, change = model::navigate)
    }
}

private enum class ContinueFilter(val label: String) {
    All("الكل"), Movies("الأفلام"), Series("المسلسلات"),
}

@Composable
internal fun LibraryPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
    canPlay: Boolean,
) {
    val watching = state.destination == ViewerDestination.Watch
    val continuing = homeContinuation(state.home?.resume.orEmpty(), state.home?.nextUp.orEmpty())
    var filter by remember { mutableStateOf(ContinueFilter.All) }
    val matching = continuing.filter {
        when (filter) {
            ContinueFilter.All -> true
            ContinueFilter.Movies -> it.item.episodeId == null
            ContinueFilter.Series -> it.item.episodeId != null
        }
    }
    val availableWidth = minOf(layout.width, layout.contentWidth) - layout.gutter * 2
    val columns = if (watching) 1 else ((availableWidth + 18.dp) / 250.dp).toInt().coerceIn(1, 4)
    val saved = state.deviceSaved.orEmpty().take(6)
    val favorites = state.personalResults[PersonalSection.Favorites]?.items.orEmpty().take(6)
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("library-heading") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ViewerPageHeading(state.destination.label,
                    if (watching) "أكمل ما بدأت مشاهدته أو اكتشف إصدارًا جديدًا."
                    else "نشاطك ومفضّلتك والأعمال التي احتفظت بها.", state.destination.glyph)
                if (!watching) LibraryNavigation(ViewerDestination.Library, model)
            }
        }
        if (watching) fullWidth("watch-shortcuts") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (page in viewerWatchDestinations) {
                    DesignAction(page.label, { model.navigate(page) },
                        tone = ActionTone.Secondary, enabled = !page.upcoming, icon = page.glyph)
                }
            }
        }
        if (watching && continuing.isNotEmpty()) fullWidth("watch-continue") {
            ViewerShelf("تابع مشاهدتك", layout, open = { model.navigate(ViewerDestination.History) }, inset = 0.dp) {
                items(continuing.take(12), key = { it.item.work.id }) {
                    HomeEpisode(it.item, it.resume, Modifier.width(if (layout.narrow) 205.dp else 272.dp),
                        state.busy, model, decodeImage, canPlay, next = !it.resume)
                }
            }
        }
        if (!watching && continuing.isNotEmpty()) {
            fullWidth("library-continue-heading") {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("تابع مشاهدتك", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    ViewerTabs(ContinueFilter.entries, filter, ContinueFilter::label) {
                        grid.requestScrollToItem(0)
                        filter = it
                    }
                }
            }
            items(matching, key = { "continue:${it.item.work.id}" }) {
                HomeEpisode(it.item, it.resume, Modifier.fillMaxWidth(), state.busy, model, decodeImage,
                    canPlay, next = !it.resume)
            }
        }
        if (matching.isEmpty()) fullWidth("library-continue-empty") {
            when {
                state.busy -> Status("جارٍ تحميل نشاط المشاهدة…")
                state.error != null && state.home == null -> Unit
                continuing.isNotEmpty() -> DesignEmpty("لا توجد أعمال مطابقة",
                    "اختر «الكل» لعرض جميع الأعمال قيد المشاهدة.", ViewerGlyph.Play)
                else -> ViewerPagePanel(Modifier.fillMaxWidth()) {
                    DesignEmpty("ابدأ المشاهدة", "ستظهر هنا الأفلام والحلقات التي تبدأ مشاهدتها.", ViewerGlyph.Play)
                    DesignAction("تصفّح المكتبة", { model.navigate(ViewerDestination.Browse) },
                        tone = ActionTone.Secondary, icon = ViewerGlyph.Browse)
                }
            }
        }
        if (!watching && favorites.isNotEmpty()) fullWidth("library-favorites") {
            ViewerShelf("المفضلة", layout, open = { model.navigate(ViewerDestination.Collections) }, inset = 0.dp) {
                items(favorites, key = { it.id }) { entry ->
                    Box(Modifier.width(if (layout.narrow) 126.dp else 164.dp)) {
                        PersonalWorkCard(entry, PersonalSection.Favorites, model, decodeImage,
                            enabled = !state.busy, allowRemoveFavorite = false)
                    }
                }
            }
        }
        if (!watching && saved.isNotEmpty()) fullWidth("library-saved") {
            ViewerShelf("الأعمال المحفوظة", layout, open = { model.navigate(ViewerDestination.DeviceSaved) }, inset = 0.dp) {
                items(saved, key = SavedWorkEntry::id) { entry ->
                    SavedPosterCard(entry, state, model, decodeImage, Modifier.width(if (layout.narrow) 126.dp else 164.dp)) {
                        model.openDeviceSaved(entry.id)
                    }
                }
            }
        }
        state.error?.let { error ->
            fullWidth("library-error") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Status(error.message, error = true)
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::reloadHome)
                }
            }
        }
    }
}

@Composable
internal fun PersonalLibrary(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val sections = PersonalSection.entries.filter { it.group == state.destination }
    val selected = checkNotNull(state.personalSection)
    val results = state.personalResults[selected]
    val posters = selected.group == ViewerDestination.History || selected == PersonalSection.Favorites
    val columns = if (posters) ((layout.width - layout.gutter * 2) / 180.dp).toInt().coerceIn(2, 7)
        else if (layout.narrow) 1 else 3
    var watchEntry by remember { mutableStateOf<ProfileEntry?>(null) }
    watchEntry?.let { PersonalWatchEditor(it, state, model) { watchEntry = null } }
    DiscoveryGrid(layout, grid, columns) {
        fullWidth("personal-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ViewerPageHeading(state.destination.label, when (state.destination) {
                    ViewerDestination.History -> "تابع تقدّمك، واستعرض الحلقات والأفلام المكتملة."
                    ViewerDestination.Collections -> "مكان واحد للأعمال المفضّلة والقوائم."
                    else -> "أعمالك وقوائمك."
                }, if (state.destination == ViewerDestination.Collections) ViewerGlyph.Heart else state.destination.glyph)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    LibraryNavigation(state.destination, model)
                    BoxWithConstraints {
                        val compact = maxWidth < 430.dp && sections.size > 2
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            results?.let { DesignBadge("⁦${it.total}⁩ عنصر") }
                            if (sections.size > 1) ViewerTabs(sections, selected, { section ->
                                if (compact && section == PersonalSection.Watched) "المكتملة"
                                else if (compact && section == PersonalSection.History) "الزيارات"
                                else section.label
                            }, compact = compact) {
                                grid.requestScrollToItem(0)
                                model.selectPersonalSection(it)
                            }
                        }
                    }
                }
            }
        }
        for (entry in results?.items.orEmpty()) item(key = "personal:${selected.name}:${entry.id}") {
            if (posters && entry.workId != null) {
                val manage = if (selected == PersonalSection.Watching || selected == PersonalSection.Watched) ({ watchEntry = entry }) else null
                PersonalWorkCard(entry, selected, model, decodeImage, enabled = !state.busy, manage = manage)
            } else {
                PersonalLibraryEntry(entry, selected, model, decodeImage, enabled = !state.busy)
            }
        }
        fullWidth("personal-status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.error != null -> {
                        Status(state.error.message, error = true)
                        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::refreshPersonal)
                    }
                    state.busy -> Status("جارٍ تحميل النتائج…")
                    results?.items?.isEmpty() == true -> DesignEmpty(
                        "لا توجد عناصر في «${selected.label}»",
                        when (selected) {
                            PersonalSection.Favorites -> "أضف أعمالًا إلى المفضّلة من صفحة العمل."
                            PersonalSection.Collections -> "ستظهر مجموعات حسابك هنا."
                            else -> "ستظهر مشاهداتك هنا أثناء استخدام المكتبة."
                        }, selected.glyph)
                }
                if (results?.nextPage != null && state.error == null) {
                    WorkButton("عرض المزيد", ViewerGlyph.More, model::loadMorePersonal, enabled = !state.busy)
                }
            }
        }
    }
}

@Composable
internal fun PersonalLibraryEntry(
    entry: ProfileEntry, section: PersonalSection, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
    enabled: Boolean = true,
) {
    val design = Design.current
    val p = design.colors
    val shape = design.shape(SurfaceKind.Card)
    val border = BorderStroke(1.dp, p.line)
    val body: @Composable () -> Unit = {
        val artwork by rememberCatalogBitmapId(entry.artworkId?.takeIf(::isServerId), 240, model, decodeImage)
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(Modifier.width(64.dp).height(91.dp), shape = design.shape(SurfaceKind.Control), color = p.raised) {
                Box(contentAlignment = Alignment.Center) {
                    val bitmap = artwork
                    if (bitmap == null) ViewerIcon(section.glyph, p.accent, Modifier.size(24.dp))
                    else Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("⁨${entry.name}⁩", color = p.ink, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                entry.detail?.let { Text("⁨$it⁩", color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (entry.workId == null) entry.value?.let {
                    val visibility = when (entry.status) {
                        "private" -> "خاصة"
                        "family" -> "للعائلة"
                        else -> null
                    }
                    Text(listOfNotNull("⁦$it⁩ عمل", visibility).joinToString(" · "), color = p.accent,
                        style = MaterialTheme.typography.labelMedium)
                }
                entry.body?.takeUnless { entry.spoiler || it.isBlank() }?.let {
                    Text("⁨$it⁩", color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                }
                entry.createdAt?.take(10)?.let { Text("⁦$it⁩", color = p.muted, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
    val work = entry.workId
    if (work == null) Surface(Modifier.fillMaxWidth(), shape = shape, color = p.panel, border = border, content = body)
    else Surface(onClick = { model.openWork(work) }, modifier = Modifier.fillMaxWidth(), enabled = enabled,
        shape = shape, color = p.panel, border = border, content = body)
}
