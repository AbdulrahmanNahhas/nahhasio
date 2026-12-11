package io.nahhasio.client

import io.nahhasio.client.ui.ViewerGlyph
import io.nahhasio.client.api.model.ReleaseEntry
import io.nahhasio.client.api.model.ReleasesPage
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

internal enum class CalendarView(val label: String, val glyph: ViewerGlyph) {
    Seasons("المواسم", ViewerGlyph.Layers),
    Month("التقويم", ViewerGlyph.Calendar),
    Agenda("القائمة", ViewerGlyph.Table),
    Upcoming("القادم", ViewerGlyph.Star),
}

internal enum class CalendarKind(val value: String, val label: String) {
    All("all", "كل المواعيد"), Installments("installments", "الأفلام والمواسم"), Episodes("episodes", "الحلقات"),
}

internal enum class CalendarScope(val value: String) { Year("year"), Upcoming("upcoming"), Undated("undated") }

internal data class CalendarQuery(
    val scope: CalendarScope = CalendarScope.Year, val year: Int? = null,
    val month: Int? = null, val day: Int? = null, val season: Int? = null, val kind: CalendarKind = CalendarKind.All,
)

internal const val calendarPageSize = 24
internal const val calendarOverviewSize = 100
internal val calendarMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
internal val calendarSeasons = listOf("الشتاء", "الربيع", "الصيف", "الخريف")
internal val calendarWeekdays = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
internal val LocalDate.sundayIndex get() = if (dayOfWeek == DayOfWeek.SUNDAY) 0 else dayOfWeek.ordinal + 1
internal fun calendarDate(value: String?) = value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
internal fun LocalDate.calendarLabel() = "$day ${calendarMonths[month.ordinal]} $year"

internal fun monthDays(year: Int, month: Int): Int = when (month) {
    2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

internal data class CalendarSelection(
    val view: CalendarView = CalendarView.Seasons,
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val wholeYear: Boolean = false,
    val agendaMonth: Int? = null,
    val kind: CalendarKind = CalendarKind.All,
) {
    val season get() = ((month ?: 1) - 1) / 3 + 1

    fun withDate(date: LocalDate) = copy(year = date.year, month = date.month.ordinal + 1, day = date.day)

    fun shiftMonths(offset: Int): CalendarSelection {
        val index = ((requireNotNull(year) - 1) * 12 + requireNotNull(month) - 1 + offset).coerceIn(0, 9999 * 12 - 1)
        return copy(year = index / 12 + 1, month = index % 12 + 1, day = null)
    }

    fun query() = when (view) {
        CalendarView.Seasons -> CalendarQuery(year = year, season = season.takeUnless { wholeYear }, kind = CalendarKind.Installments)
        CalendarView.Month -> CalendarQuery(year = year, month = month, kind = kind)
        CalendarView.Agenda -> CalendarQuery(year = year, month = agendaMonth, kind = kind)
        CalendarView.Upcoming -> CalendarQuery(scope = CalendarScope.Upcoming, kind = CalendarKind.Installments)
    }
}

internal val calendarUndatedQuery = CalendarQuery(scope = CalendarScope.Undated, kind = CalendarKind.Installments)
internal val ReleaseEntry.isEpisode get() = kind == ReleaseEntry.Kind.episode
internal val ReleaseEntry.calendarKey get() = "${kind.value}:$id"
internal val ReleaseEntry.calendarWorkTitle get() = workTitleAr?.takeIf(String::isNotBlank) ?: workTitle

internal data class CalendarState(
    val selection: CalendarSelection = CalendarSelection(),
    val asOf: LocalDate? = null,
    val years: List<Int> = emptyList(),
    val overview: ReleasesPage? = null,
    val feed: DiscoveryResults<ReleaseEntry>? = null,
    val undated: DiscoveryResults<ReleaseEntry>? = null,
    val undatedError: ViewerError? = null,
) {
    val detailDay get() = selection.day ?: overview?.days?.firstOrNull()?.date?.let(::calendarDate)?.day
}
