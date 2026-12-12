package io.nahhasio.client

import io.nahhasio.client.ui.Design
import io.nahhasio.client.ui.SurfaceKind
import io.nahhasio.client.ui.ViewerDivider
import io.nahhasio.client.ui.ViewerChip
import io.nahhasio.client.ui.ViewerChipStyle
import io.nahhasio.client.ui.ViewerAction
import io.nahhasio.client.ui.ViewerActionStyle
import io.nahhasio.client.ui.BrowseToolbarButton
import io.nahhasio.client.ui.LocalViewerKeyboardNavigation
import io.nahhasio.client.ui.ViewerChoice
import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.ui.ViewerIcon
import io.nahhasio.client.ui.WorkIconButton
import io.nahhasio.client.ui.viewerButtonMotion
import io.nahhasio.client.ui.viewerLine
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ReleaseEntry
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.launch

internal data class CalendarDisplay(val logo: Boolean = false, val compact: Boolean = true)

@Composable
internal fun LibraryCalendar(
    state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, grid: LazyGridState,
    display: CalendarDisplay, setDisplay: (CalendarDisplay) -> Unit, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val calendar = state.calendar
    val selection = calendar.selection
    val posters = selection.view == CalendarView.Seasons || selection.view == CalendarView.Upcoming
    val columns = if (posters) when {
        layout.width < 600.dp -> 2
        layout.width < 980.dp -> if (display.compact) 4 else 3
        else -> if (display.compact) 5 else 4
    } else when {
        layout.width < 680.dp -> 1
        layout.width < 1150.dp -> 2
        else -> 3
    }

    DiscoveryGrid(layout, grid, columns) {
        fullWidth("calendar-header") {
            Column(verticalArrangement = Arrangement.spacedBy(17.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("تقويم المكتبة", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    BrowseToolbarButton(if (layout.narrow) "الحلقات" else "تصفّح الحلقات",
                        { model.navigate(ViewerDestination.Episodes) }, leading = ViewerGlyph.Episodes)
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = if (layout.narrow) Arrangement.Start else Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    CalendarTabs(selection.view, layout.narrow) { model.changeCalendar(selection.copy(view = it)) }
                    if (selection.view != CalendarView.Upcoming && selection.year != null) {
                        val year = selection.year
                        PeriodPicker("السنة", year, (calendar.years + year + listOfNotNull(calendar.asOf?.year)).distinct().sortedDescending(),
                            Int::toString, year > 1, year < 9999,
                            { delta -> model.changeCalendar(selection.copy(year = year + delta, day = null)) },
                            { model.changeCalendar(selection.copy(year = it, day = null)) })
                    }
                }
            }
        }
        when (selection.view) {
            CalendarView.Seasons -> {
                if (selection.year != null && selection.month != null) fullWidth("seasons-controls") {
                    SeasonsControls(selection, display, setDisplay, model::changeCalendar)
                }
                seasonCards(calendar.feed, display, "seasons", state.busy, model, decodeImage)
                fullWidth("seasons-status") {
                    CalendarStatus(calendar.feed, state.busy, state.error, "لا توجد مواعيد مسجّلة في هذه الفترة.",
                        { model.refreshCalendar() }, { model.moreCalendar() })
                }
            }
            CalendarView.Month -> if (selection.year != null && selection.month != null) {
                fullWidth("month-controls") { MonthControls(calendar, model::changeCalendar) }
                fullWidth("month-body") { CalendarMonth(calendar, state, model, layout, decodeImage) }
            } else fullWidth("month-loading") {
                CalendarStatus(null, state.busy, state.error, "", model::refreshCalendar, {})
            }
            CalendarView.Agenda -> {
                fullWidth("agenda-controls") {
                    CalendarPanel {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            CalendarHeading(selection.year?.let { "مواعيد $it" } ?: "المواعيد")
                            KindChoice(selection.kind) { model.changeCalendar(selection.copy(kind = it, day = null)) }
                            ViewerChoice("فترة القائمة", selection.agendaMonth, listOf(null) + (1..12).toList(),
                                { it?.let { month -> calendarMonths[month - 1] } ?: "السنة كاملة" }, Modifier.width(149.dp)) {
                                model.changeCalendar(selection.copy(agendaMonth = it))
                            }
                        }
                    }
                }
                agenda(calendar, model, state.busy, decodeImage)
                fullWidth("agenda-status") {
                    CalendarStatus(calendar.feed, state.busy, state.error, "لا توجد مواعيد مسجّلة بهذه التصفية.",
                        model::refreshCalendar, { model.moreCalendar() })
                }
            }
            CalendarView.Upcoming -> {
                fullWidth("upcoming-heading") {
                    CalendarHeading("القادم من اليوم", "أفلام وبدايات مواسم من كل السنوات، مرتّبة حسب موعدها.")
                }
                seasonCards(calendar.feed, display, "upcoming", state.busy, model, decodeImage)
                fullWidth("upcoming-status") {
                    CalendarStatus(calendar.feed, state.busy, state.error, "لا توجد أفلام أو مواسم بمواعيد قادمة مسجّلة.",
                        model::refreshCalendar, { model.moreCalendar() })
                }
                fullWidth("undated-heading") {
                    ViewerDivider(Modifier.padding(bottom = 16.dp), color = viewerLine)
                    CalendarHeading("بانتظار تحديد الموعد", "إصدارات معلنة دون تاريخ مسجّل؛ لا تظهر في يوم أو موسم تقديري.")
                }
                seasonCards(calendar.undated, display, "undated", state.busy, model, decodeImage)
                fullWidth("undated-status") {
                    CalendarStatus(calendar.undated, state.busy, calendar.undatedError,
                        "لا توجد إصدارات معلنة دون موعد.",
                        { if (calendar.undated == null) model.refreshCalendar() else model.moreCalendar(undated = true) },
                        { model.moreCalendar(undated = true) })
                }
            }
        }
    }
}

@Composable
private fun CalendarTabs(active: CalendarView, compact: Boolean, change: (CalendarView) -> Unit) {
    val design = Design.current
    val tabShape = if (design.phantom) design.shape(SurfaceKind.Control, 1) else CircleShape
    Row(Modifier.then(if (compact) Modifier.fillMaxWidth() else Modifier).selectableGroup()
        .then(if (design.phantom) Modifier else Modifier.background(design.colors.panel, CircleShape).padding(4.dp)),
        horizontalArrangement = Arrangement.spacedBy(if (design.phantom) 5.dp else 3.dp)) {
        CalendarView.entries.forEach { view ->
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            val focused by source.collectIsFocusedAsState()
            val selected = view == active
            val colors = MaterialTheme.colorScheme
            val color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            val tint by animateColorAsState(when {
                selected -> colors.primaryContainer
                hovered || focused -> MaterialTheme.colorScheme.onSurface.copy(alpha = .09f)
                design.phantom -> colors.surface
                else -> Color.Transparent
            })
            Row(Modifier.then(if (compact) Modifier.weight(1f) else Modifier).height(36.dp)
                .viewerButtonMotion(source).clip(tabShape).background(tint)
                .pointerHoverIcon(PointerIcon.Hand).hoverable(source)
                .selectable(selected, interactionSource = source, indication = null, role = Role.Tab) { change(view) }
                .padding(horizontal = if (compact) 2.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                if (!compact) ViewerIcon(view.glyph, color, Modifier.size(15.dp))
                Text(view.label, color = color, maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun <T> PeriodPicker(
    name: String, selected: T, items: List<T>, label: (T) -> String, canPrev: Boolean, canNext: Boolean,
    step: (Int) -> Unit, select: (T) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        WorkIconButton("$name السابق", ViewerGlyph.Back, { step(-1) }, Modifier.size(36.dp), enabled = canPrev)
        ViewerChoice(name, selected, items, label, Modifier.width(132.dp), choose = select)
        WorkIconButton("$name التالي", ViewerGlyph.Forward, { step(1) }, Modifier.size(36.dp), enabled = canNext)
    }
}

@Composable
private fun SeasonsControls(
    selection: CalendarSelection, display: CalendarDisplay, setDisplay: (CalendarDisplay) -> Unit,
    change: (CalendarSelection) -> Unit,
) {
    val year = requireNotNull(selection.year)
    val season = selection.season
    fun step(offset: Int) = if (selection.wholeYear) {
        selection.copy(year = (year + offset).coerceIn(1, 9999), day = null)
    } else selection.shiftMonths(offset * 3)
    CalendarPanel {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(10.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    WorkIconButton("الفترة السابقة", ViewerGlyph.Back, { change(step(-1)) }, Modifier.size(36.dp),
                        enabled = year > 1 || (!selection.wholeYear && season > 1))
                    CalendarHeading(if (selection.wholeYear) "مواسم وأفلام $year" else "${calendarSeasons[season - 1]} $year",
                        if (selection.wholeYear) "السنة كاملة"
                        else "${calendarMonths[(season - 1) * 3]} — ${calendarMonths[season * 3 - 1]}")
                    WorkIconButton("الفترة التالية", ViewerGlyph.Forward, { change(step(1)) }, Modifier.size(36.dp),
                        enabled = year < 9999 || (!selection.wholeYear && season < 4))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkIconButton(if (display.logo) "اعرض الملصقات" else "اعرض الشعارات",
                        if (display.logo) ViewerGlyph.Type else ViewerGlyph.Poster,
                        { setDisplay(display.copy(logo = !display.logo)) }, Modifier.size(36.dp), active = display.logo)
                    WorkIconButton(if (display.compact) "بطاقات أكبر" else "بطاقات أصغر", ViewerGlyph.Table,
                        { setDisplay(display.copy(compact = !display.compact)) }, Modifier.size(36.dp), active = display.compact)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth < 380.dp) 3 else 5
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (calendarSeasons + "السنة كاملة").withIndex().chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { (index, label) ->
                                val chosen = if (index == 4) selection.wholeYear else !selection.wholeYear && index + 1 == season
                                ViewerChip(selected = chosen, onClick = {
                                    change(selection.copy(wholeYear = index == 4,
                                        month = if (index == 4) selection.month else index * 3 + 1, day = null))
                                }, label = {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(label, maxLines = 1) }
                                        }, modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand), style = ViewerChipStyle.Calendar)
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthControls(calendar: CalendarState, change: (CalendarSelection) -> Unit) {
    val selection = calendar.selection
    val year = requireNotNull(selection.year)
    val month = requireNotNull(selection.month)
    CalendarPanel {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(7.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PeriodPicker("الشهر", month, (1..12).toList(), { calendarMonths[it - 1] },
                    year > 1 || month > 1, year < 9999 || month < 12,
                    { change(selection.shiftMonths(it)) }, { change(selection.copy(month = it, day = null)) })
                calendar.asOf?.let { date ->
                    ViewerAction(style = ViewerActionStyle.Text, onClick = { change(selection.withDate(date)) }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                        Text("اليوم")
                    }
                }
            }
            KindChoice(selection.kind) { change(selection.copy(kind = it, day = null)) }
        }
    }
}

@Composable
private fun KindChoice(kind: CalendarKind, change: (CalendarKind) -> Unit) =
    ViewerChoice("نوع المواعيد", kind, CalendarKind.entries, CalendarKind::label, Modifier.width(162.dp), choose = change)

@Composable
private fun CalendarMonth(
    calendar: CalendarState, state: ViewerState, model: ViewerViewModel, layout: ViewerLayout, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val selection = calendar.selection
    val year = requireNotNull(selection.year)
    val month = requireNotNull(selection.month)
    val wide = layout.width >= 1050.dp
    val details = remember { BringIntoViewRequester() }
    val gridAnchor = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var jumpToDay by remember { mutableStateOf(false) }
    LaunchedEffect(jumpToDay, calendar.feed) {
        if (jumpToDay && calendar.feed != null) {
            details.bringIntoView()
            jumpToDay = false
        }
    }
    val overview = calendar.overview
    val days = remember(overview) { overview?.days.orEmpty().associateBy { calendarDate(it.date)?.day } }
    val previews = remember(overview) { overview?.items.orEmpty().groupBy { calendarDate(it.releaseDate)?.day } }
    val start = LocalDate(year, month, 1).sundayIndex
    val count = monthDays(year, month)
    val monthGrid: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.bringIntoViewRequester(gridAnchor)) {
            CalendarPanel(padding = if (layout.narrow) 3 else 8, filled = false) {
                Column(verticalArrangement = Arrangement.spacedBy(if (layout.narrow) 4.dp else 6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        calendarWeekdays.forEach { weekday ->
                            Box(Modifier.weight(1f).padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                                CalendarCaption(if (layout.narrow) weekday.removePrefix("ال").take(3) else weekday)
                            }
                        }
                    }
                    repeat((start + count + 6) / 7) { week ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(7) { weekday ->
                                val day = week * 7 + weekday - start + 1
                                if (day in 1..count) {
                                    val date = LocalDate(year, month, day)
                                    val preview = days[day]?.previews.orEmpty().ifEmpty { previews[day].orEmpty() }
                                        .distinctBy { it.installmentId }.take(if (layout.narrow) 1 else 2)
                                    MonthCell(date, days[day]?.count, date == calendar.asOf, day == calendar.detailDay,
                                        preview, layout.narrow, Modifier.weight(1f), model, decodeImage) {
                                        jumpToDay = !wide
                                        model.changeCalendar(selection.copy(day = day))
                                    }
                                } else Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    val dayPanel: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.bringIntoViewRequester(details)) {
            CalendarPanel {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    val day = calendar.detailDay
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        CalendarHeading(day?.let { LocalDate(year, month, it).calendarLabel() } ?: "اختر يومًا",
                            if (day == null) "ستظهر مواعيد اليوم المختار هنا." else null)
                        if (!wide && day != null) WorkIconButton("العودة إلى أيام الشهر", ViewerGlyph.Calendar,
                            { scope.launch { gridAnchor.bringIntoView() } }, Modifier.size(34.dp))
                    }
                    timelineEvents(calendar.feed?.items.orEmpty()).forEach { entries ->
                        key(entries.first().installmentId) {
                            ScheduleEvent(entries, calendar.asOf, false, state.busy, model, decodeImage)
                        }
                    }
                    CalendarStatus(if (day != null) calendar.feed else null, state.busy, state.error,
                        "لا توجد مواعيد مسجّلة في هذا اليوم.", model::refreshCalendar, { model.moreCalendar() })
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            CalendarHeading("${calendarMonths[month - 1]} $year")
            overview?.let { CalendarCaption("${it.total} موعد · ${it.days.size} أيام إصدار") }
        }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            monthGrid(Modifier.weight(2f))
            dayPanel(Modifier.weight(1f))
        } else {
            monthGrid(Modifier.fillMaxWidth())
            dayPanel(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MonthCell(
    date: LocalDate, count: Int?, today: Boolean, selected: Boolean, previews: List<ReleaseEntry>, compact: Boolean,
    modifier: Modifier, model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?, open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    val fill by animateColorAsState(when {
        selected -> colors.primary.copy(alpha = .18f)
        hovered || keyboardFocus -> colors.surfaceVariant
        count != null -> colors.surface
        else -> colors.surface.copy(alpha = .52f)
    })
    val shape = RoundedCornerShape(if (compact) 9.dp else 14.dp)
    Surface(
        modifier.height(if (compact) 49.dp else 91.dp).viewerButtonMotion(interaction).clip(shape)
            .pointerHoverIcon(PointerIcon.Hand).hoverable(interaction)
            .selectable(selected, interactionSource = interaction, indication = null, role = Role.Button, onClick = open)
            .semantics { contentDescription = "${date.calendarLabel()}، ${count ?: 0} موعد" + if (today) "، اليوم" else "" },
        shape = shape,
        color = fill,
        border = if (today || keyboardFocus) BorderStroke(1.dp, colors.primary.copy(alpha = if (keyboardFocus) .85f else .50f)) else null,
    ) {
        Column(Modifier.padding(if (compact) 4.dp else 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(date.day.toString(), color = if (today) colors.primary else colors.onSurface, style = MaterialTheme.typography.labelLarge)
                if (count != null) CalendarTag(count.toString(), compact)
            }
            if (!compact && previews.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    previews.forEach { CatalogArtwork(it.poster, 320, Modifier.size(24.dp, 32.dp), model, decodeImage) }
                }
                Text(previews.first().calendarWorkTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            } else if (count != null) {
                Box(Modifier.size(12.dp).align(Alignment.End)) {
                    ViewerIcon(ViewerGlyph.Calendar, colors.primary, Modifier.fillMaxSize())
                }
            }
        }
    }
}

private fun timelineEvents(items: List<ReleaseEntry>) = items.groupBy { it.releaseDate to it.installmentId }.values

private fun LazyGridScope.agenda(
    calendar: CalendarState, model: ViewerViewModel, busy: Boolean, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val groups = calendar.feed?.items.orEmpty().groupBy { it.releaseDate?.take(7) }
    groups.forEach { (month, entries) ->
        val events = timelineEvents(entries).toList()
        fullWidth("agenda-month:$month") {
            val date = calendarDate(entries.first().releaseDate)
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViewerIcon(ViewerGlyph.Calendar, MaterialTheme.colorScheme.primary, Modifier.size(16.dp))
                    CalendarHeading(date?.let { "${calendarMonths[it.month.ordinal]} ${it.year}" } ?: "دون موعد")
                    CalendarCaption("${events.size} موعد")
                }
                ViewerDivider()
            }
        }
        items(events, key = { "agenda:${it.first().releaseDate}:${it.first().installmentId}" }) {
            ScheduleEvent(it, calendar.asOf, true, busy, model, decodeImage)
        }
    }
}

@Composable
private fun ScheduleEvent(
    entries: List<ReleaseEntry>, asOf: LocalDate?, showDate: Boolean, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    val start = entries.firstOrNull { !it.isEpisode }
    val item = start ?: entries.first()
    val date = calendarDate(item.releaseDate)
    val design = Design.current
    val p = design.colors
    val shape = design.shape(SurfaceKind.Card, item.installmentId.hashCode().mod(3))
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val keyboardFocus = focused && LocalViewerKeyboardNavigation.current
    val overlay = LocalCardOverlay.current
    val token = remember { Any() }
    val focus = remember { FocusRequester() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val open = { model.openCalendarEntry(item) }
    val bitmap by rememberCatalogBitmap(item.poster, 320, model, decodeImage)
    val liftArtwork = entries.firstOrNull { it.isEpisode }?.viewing?.artwork ?: item.work?.banner ?: item.poster
    val episodes = entries.filter { it.isEpisode }
    val face: @Composable (Modifier, Boolean) -> Unit = { modifier, interactive ->
        Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 104.dp)) {
            Row(Modifier.weight(1f).align(Alignment.CenterVertically).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val coverShape = design.shape(SurfaceKind.Card, 1)
                Box(Modifier.width(58.dp).aspectRatio(2f / 3f).clip(coverShape).background(p.raised),
                    contentAlignment = Alignment.Center) {
                    val cover = bitmap
                    if (cover != null) Image(cover, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                    else ViewerIcon(ViewerGlyph.Calendar, p.muted, Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("⁨${item.calendarWorkTitle}⁩", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    item.installmentTitle?.takeIf { it.isNotBlank() && it != item.calendarWorkTitle }?.let { CalendarCaption("⁨$it⁩") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (start != null) CalendarTag(when (item.installmentKind) {
                            "season" -> "بداية الموسم"
                            "movie" -> "فيلم"
                            else -> "إصدار خاص"
                        })
                        if (date != null && date == asOf) CalendarTag("اليوم")
                    }
                    if (episodes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        episodes.forEachIndexed { index, episode ->
                            CalendarEpisodeChip(episode, index + 1, episodes.size > 1, interactive && !busy) { if (interactive) model.openCalendarEntry(episode) }
                        }
                    }
                }
            }
            if (showDate && date != null) {
                val today = date == asOf
                Column(Modifier.width(64.dp).fillMaxHeight().background(if (today) p.accent else p.raised)
                    .padding(end = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text("⁦${date.day}⁩", color = if (today) p.onAccent else p.ink, style = MaterialTheme.typography.titleLarge)
                    Text(calendarWeekdays[date.sundayIndex], color = if (today) p.onAccent else p.muted,
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    val (pending, lift) = rememberCardLiftPress {
        if (!busy && bounds.height > 0) overlay?.show(CardLift(
            token, if (design.motion.feedback == 0) bounds else bounds.pressedCardBounds(), 16f / 9f, 520.dp,
            item.calendarWorkTitle, listOfNotNull(date?.calendarLabel(), item.installmentTitle).joinToString(" · "),
            entries.map { entry -> CardLiftAction(
                if (entry.isEpisode) releaseEpisodeLabel(entry) else "عرض الإصدار",
                if (entry.isEpisode) ViewerGlyph.Episodes else ViewerGlyph.Layers,
                watched = entry.viewing?.isPlayed == true,
            ) { model.openCalendarEntry(entry) } },
            { focus.requestFocus() },
            reframeFrom = { modifier -> Surface(modifier, shape = shape, color = MaterialTheme.colorScheme.surface) {
                face(Modifier.fillMaxSize(), false)
            } },
        ) {
            val cover by rememberCatalogBitmap(liftArtwork, 1280, model, decodeImage)
            CalendarEventCover(item, cover, it.fillMaxSize())
        })
    }
    val scale by animateFloatAsState(when {
        design.motion.feedback == 0 -> 1f
        pending -> cardLiftPressScale
        keyboardFocus && !busy -> .982f
        hovered && !busy -> 1.012f
        else -> 1f
    }, tween(design.motion.feedback))
    val fill by animateColorAsState(if (hovered || keyboardFocus) MaterialTheme.colorScheme.surfaceVariant
        else MaterialTheme.colorScheme.surface)
    Surface(Modifier.fillMaxWidth().onGloballyPositioned {
        bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }.graphicsLayer {
        alpha = if (overlay?.isLifted(token) == true) 0f else 1f
        scaleX = scale
        scaleY = scale
    }
        .focusRequester(focus).onPreviewKeyEvent {
            if (!busy && it.type == KeyEventType.KeyDown && (it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed))) {
                lift()
                true
            } else false
        }.then(if (!busy) Modifier.pointerHoverIcon(PointerIcon.Hand).cardSecondaryClick(lift) else Modifier)
        .clip(shape).hoverable(interaction, enabled = !busy)
        .combinedClickable(interactionSource = interaction, indication = null, enabled = !busy, role = Role.Button,
            onLongClickLabel = "خيارات الموعد", onLongClick = lift, onClick = open),
        shape = shape, color = fill, border = BorderStroke(1.dp, if (keyboardFocus) p.accent else p.line.copy(alpha = .54f))) {
        face(Modifier, true)
    }
}

@Composable
private fun CalendarEpisodeChip(episode: ReleaseEntry, index: Int, compact: Boolean, enabled: Boolean, open: () -> Unit) {
    val watched = episode.viewing?.isPlayed == true
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val tint by animateColorAsState(if (hovered || focused) MaterialTheme.colorScheme.onSurface.copy(alpha = .14f)
        else MaterialTheme.colorScheme.onSurface.copy(alpha = .07f))
    Surface(Modifier.viewerButtonMotion(interaction, enabled).clip(CircleShape)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .hoverable(interaction, enabled).combinedClickable(interactionSource = interaction, indication = null,
            enabled = enabled, role = Role.Button, onClick = open)
        .semantics { contentDescription = releaseEpisodeLabel(episode) + if (watched) "، تمّت المشاهدة" else "" },
        shape = CircleShape, color = tint) {
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (watched) ViewerIcon(ViewerGlyph.Tick, Color(0xFF85DDB6), Modifier.size(12.dp))
            Text(if (compact) episode.episodeNumber?.let(::episodeLabel) ?: "حلقة $index" else releaseEpisodeLabel(episode),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun releaseEpisodeLabel(episode: ReleaseEntry): String {
    val label = episode.episodeNumber?.let(::episodeLabel) ?: "حلقة"
    val title = episode.title?.takeIf { it.isNotBlank() && it != label }
    return if (title == null) label else "$label: ⁨$title⁩"
}

@Composable
private fun CalendarEventCover(item: ReleaseEntry, bitmap: ImageBitmap?, modifier: Modifier) {
    Surface(modifier, shape = Design.current.shape(SurfaceKind.Media, 1), color = MaterialTheme.colorScheme.surfaceVariant) {
        androidx.compose.animation.Crossfade(bitmap, Modifier.fillMaxSize(), tween(180), label = "Calendar still") { image ->
            Box(Modifier.fillMaxSize().background(Color(0xFF141319)), contentAlignment = Alignment.Center) {
                if (image != null) {
                    Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
                } else {
                    ViewerIcon(if (item.isEpisode) ViewerGlyph.Episodes else ViewerGlyph.Calendar,
                        MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(36.dp))
                }
            }
        }
    }
}

private fun LazyGridScope.seasonCards(
    results: DiscoveryResults<ReleaseEntry>?, display: CalendarDisplay, key: String, busy: Boolean,
    model: ViewerViewModel, decodeImage: (ByteArray) -> ImageBitmap?,
) {
    items(results?.items.orEmpty(), key = { "$key:${it.calendarKey}" }) { item ->
        val work = item.work
        val open = { model.openCalendarEntry(item) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (work != null) {
                val appearance = remember(display, work.logo != null) {
                    BrowseDisplay(artwork = if (display.logo && work.logo != null) CardArtwork.Logo else CardArtwork.Poster)
                        .editCard { copy(title = true, metadata = true, status = false, progress = false) }
                }
                CatalogCard(work, model, decodeImage, appearance, enabled = !busy, installment = item.installment, open = open)
            } else {
                ScheduleEvent(listOf(item), null, false, busy, model, decodeImage)
            }
            CalendarCaption(calendarDate(item.releaseDate)?.let {
                (if (item.installmentKind == "season") "بداية الموسم: " else "موعد الإصدار: ") + it.calendarLabel()
            } ?: "لم يُعلن الموعد بعد")
        }
    }
}

@Composable
private fun CalendarPanel(padding: Int = 13, filled: Boolean = true, content: @Composable () -> Unit) {
    val design = Design.current
    val color = if (filled) design.colors.panel else Color.Transparent
    Surface(Modifier.fillMaxWidth(), shape = design.shape(SurfaceKind.Card, 1), color = color) {
        Box(Modifier.padding(padding.dp)) { content() }
    }
}

@Composable
private fun CalendarHeading(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (subtitle != null) CalendarCaption(subtitle)
    }
}

@Composable
private fun CalendarCaption(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CalendarTag(text: String, compact: Boolean = false) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, Modifier.padding(horizontal = if (compact) 3.dp else 7.dp, vertical = if (compact) 0.dp else 2.dp),
            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CalendarStatus(
    results: DiscoveryResults<ReleaseEntry>?, busy: Boolean, error: ViewerError?, empty: String,
    retry: () -> Unit, more: () -> Unit,
) {
    if (busy || error != null || results != null) {
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                error != null -> {
                    Status(error.message, error = true)
                    ViewerAction(style = ViewerActionStyle.Text, onClick = if (results?.nextPage != null) more else retry,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) { Text("إعادة المحاولة") }
                }
                results?.total == 0 -> Status(empty)
                results != null -> {
                    CalendarCaption("${results.items.size} من ${results.total} موعد")
                    if (results.nextPage != null) BrowseToolbarButton("عرض المزيد", more)
                }
            }
        }
    }
}
