package io.nahhasio.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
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
    Downloads(ViewerDestination.Downloads, ProfileSection.downloads, "التنزيلات المسجّلة", ViewerGlyph.Download),
    Saved(ViewerDestination.Saved, ProfileSection.saved, "علامات الحفظ", ViewerGlyph.Bookmark),
}

@Composable
internal fun LibraryPage(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val continuing = homeContinuation(state.home?.resume.orEmpty(), state.home?.nextUp.orEmpty()).take(8)
    DiscoveryGrid(layout, grid, columns = if (layout.narrow) 2 else 4) {
        fullWidth("library-heading") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    ViewerPageHeading("مكتبتي", "مساحتك الخاصة في مكتبة ${state.library?.name.orEmpty()}", ViewerGlyph.Bookmark)
                }
                WorkButton("الملف الشخصي", ViewerGlyph.Account, { model.navigate(ViewerDestination.Profile) })
            }
        }
        fullWidth("library-continue") {
            DesignPanel(kind = SurfaceKind.Banner) {
                when {
                    continuing.isNotEmpty() -> ViewerShelf("تابع مشاهدتك", layout,
                        open = { model.navigate(ViewerDestination.History) }, inset = 0.dp) {
                        items(continuing, key = { it.item.work.id }) {
                            HomeEpisode(it.item, it.resume, if (layout.narrow) 190.dp else 268.dp, state.busy, model, decodeImage)
                        }
                    }
                    state.busy -> Status("جارٍ تحميل نشاط المشاهدة…")
                    state.error != null -> {
                        Status(state.error.message, error = true)
                        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::reloadHome)
                    }
                    else -> {
                        Text("تابع مشاهدتك", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        Text("ستظهر هنا الأعمال التي بدأت مشاهدتها.", color = Design.current.colors.muted)
                    }
                }
            }
        }
        val pages = ViewerDestination.Library.childDestinations().filter { it != ViewerDestination.DeviceSaved || model.canSaveOffline }
        for (page in pages + ViewerDestination.Downloads) item(key = page.name) {
            ViewerDestinationTile(page, model, when (page) {
                ViewerDestination.History -> "تابع تقدّمك وراجع سجلّ المشاهدة"
                ViewerDestination.Collections -> "الأعمال التي تحبّها والقوائم التي تجمعها"
                ViewerDestination.Saved -> "الأعمال التي وضعت عليها علامة حفظ"
                ViewerDestination.DeviceSaved -> "تصفّح النسخ المحفوظة على جهازك"
                else -> "الملفات المسجّلة وعمليات الخادم"
            })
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
    val posters = selected.group == ViewerDestination.History || selected == PersonalSection.Favorites || selected == PersonalSection.Saved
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
                    ViewerDestination.Downloads -> "سجلّ التنزيلات المرتبط بحسابك على مختلف الأجهزة."
                    else -> "علامات الحفظ المرتبطة بحسابك."
                }, selected.glyph)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sections.size > 1) for (section in sections) {
                        DesignAction(section.label, {
                            grid.requestScrollToItem(0)
                            model.selectPersonalSection(section)
                        }, tone = ActionTone.Outline, selected = section == selected, icon = section.glyph)
                    }
                    results?.let { DesignBadge("⁦${it.total}⁩ عنصر") }
                }
                if (selected == PersonalSection.Downloads) {
                    DownloadLinks(state, model)
                    WorkButton("تحديث السجلّ", ViewerGlyph.Reset, model::refreshPersonal, enabled = !state.busy)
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
                        WorkButton("إعادة المحاولة", ViewerGlyph.Reset, model::loadMorePersonal)
                    }
                    state.busy -> Status("جارٍ تحميل النتائج…")
                    results?.items?.isEmpty() == true -> DesignPanel {
                        ViewerIcon(selected.glyph, Design.current.colors.accent)
                        Text("لا توجد عناصر في هذا القسم.", style = MaterialTheme.typography.titleMedium)
                    }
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
                if (section == PersonalSection.Downloads) {
                    Text(downloadStateLabel(entry.status), color = p.accent, style = MaterialTheme.typography.labelMedium)
                    entry.value?.let { Text(sourceSizeLabel(it), color = p.muted, style = MaterialTheme.typography.labelSmall) }
                } else {
                    if (entry.workId == null) entry.value?.let { Text("⁦$it⁩ عمل", color = p.accent, style = MaterialTheme.typography.labelMedium) }
                    entry.body?.takeUnless { entry.spoiler || it.isBlank() }?.let {
                        Text("⁨$it⁩", color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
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
