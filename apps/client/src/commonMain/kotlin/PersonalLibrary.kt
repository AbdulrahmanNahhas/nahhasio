package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.grid.LazyGridState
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
    val sections = buildList {
        add(ViewerDestination.Library)
        if (model.canSaveOffline) add(ViewerDestination.DeviceSaved)
        add(ViewerDestination.History)
        add(ViewerDestination.Collections)
        if (model.canDownloadToDevice) add(ViewerDestination.Downloads)
    }
    FlowRow(Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sections.forEach { destination ->
            DesignAction(if (destination == ViewerDestination.Library) "نظرة عامة" else destination.label,
                { model.navigate(destination) }, tone = ActionTone.Outline, size = ActionSize.Small,
                selected = active == destination, icon = destination.glyph)
        }
    }
}

@Composable
internal fun LibraryPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
    canPlay: Boolean,
) {
    val continuing = homeContinuation(state.home?.resume.orEmpty(), state.home?.nextUp.orEmpty()).take(8)
    val saved = state.deviceSaved.orEmpty().take(6)
    val downloads = state.deviceDownloads.orEmpty()
    DiscoveryGrid(layout, grid, columns = 1) {
        fullWidth("library-heading") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) {
                        ViewerPageHeading("مكتبتي", "مشاهداتك ومفضّلتك وما احتفظت به على جهازك.", ViewerGlyph.Bookmark)
                    }
                    WorkButton("الملف الشخصي", ViewerGlyph.Account, { model.navigate(ViewerDestination.Profile) })
                }
                LibraryNavigation(ViewerDestination.Library, model)
                ViewerDivider()
            }
        }
        fullWidth("library-continue") {
            when {
                continuing.isNotEmpty() -> ViewerShelf("تابع مشاهدتك", layout,
                    open = { model.navigate(ViewerDestination.History) }, inset = 0.dp) {
                    items(continuing, key = { it.item.work.id }) {
                        HomeEpisode(it.item, it.resume, if (layout.narrow) 190.dp else 268.dp, state.busy, model, decodeImage, canPlay, next = !it.resume)
                    }
                }
                state.busy -> Status("جارٍ تحميل نشاط المشاهدة…")
                state.error != null -> Column {
                    Status(state.error.message, error = true)
                    WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::reloadHome)
                }
                else -> DesignEmpty("تابع مشاهدتك", "ستظهر هنا الأفلام والحلقات التي تبدأ مشاهدتها.", ViewerGlyph.Play)
            }
        }
        if (saved.isNotEmpty()) fullWidth("library-saved") {
            ViewerShelf("الأعمال المحفوظة", layout, open = { model.navigate(ViewerDestination.DeviceSaved) }, inset = 0.dp) {
                items(saved, key = SavedWorkEntry::id) { entry ->
                    SavedPosterCard(entry, state, model, decodeImage, Modifier.width(if (layout.narrow) 126.dp else 164.dp)) {
                        model.openDeviceSaved(entry.id)
                    }
                }
            }
        }
        if (downloads.isNotEmpty() || state.transfer != null) fullWidth("library-downloads") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ViewerDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("تنزيلات الجهاز", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        Text("⁦${downloads.size}⁩ ملفات · ${sourceSizeLabel(downloads.sumOf { it.size })}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    WorkButton("عرض التنزيلات", ViewerGlyph.Download, { model.navigate(ViewerDestination.Downloads) })
                }
                state.transfer?.let { DeviceTransferStatus(it, model, showChooseSource = false) }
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
                if (state.canGoBack) DesignAction("رجوع", model::back, tone = ActionTone.Ghost, size = ActionSize.Small,
                    icon = ViewerGlyph.Back, iconOnly = true)
                ViewerPageHeading(state.destination.label, when (state.destination) {
                    ViewerDestination.History -> "تابع تقدّمك، واستعرض الحلقات والأفلام المكتملة."
                    ViewerDestination.Collections -> "مكان واحد للأعمال المفضّلة والقوائم."
                    else -> "أعمالك وقوائمك."
                }, selected.glyph)
                LibraryNavigation(state.destination, model)
                ViewerDivider()
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sections.size > 1) for (section in sections) {
                        DesignAction(section.label, {
                            grid.requestScrollToItem(0)
                            model.selectPersonalSection(section)
                        }, tone = ActionTone.Outline, selected = section == selected, icon = section.glyph)
                    }
                    results?.let { DesignBadge("⁦${it.total}⁩ عنصر") }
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
