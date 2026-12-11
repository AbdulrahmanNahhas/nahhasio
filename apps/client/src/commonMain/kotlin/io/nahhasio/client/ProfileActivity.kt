package io.nahhasio.client

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.nahhasio.client.api.model.ProfileEntry
import io.nahhasio.client.api.model.ProfileOverview
import io.nahhasio.client.api.model.ProfileSection
import io.nahhasio.client.ui.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

private const val activityWeeks = 12

internal data class ViewingActivity(
    val today: LocalDate,
    val firstDay: LocalDate,
    val counts: Map<LocalDate, Int>,
    val overview: ProfileOverview,
    val recent: List<ProfileEntry>,
    val complete: Boolean,
) {
    val days = (0 until activityWeeks * 7).map { firstDay.plus(it, DateTimeUnit.DAY) }

    val currentStreak: Int
        get() {
            val end = if (today in counts) today else today.plus(-1, DateTimeUnit.DAY)
            return days.asReversed().dropWhile { it > end }.takeWhile { it in counts }.size
        }

    val longestStreak: Int
        get() {
            var run = 0
            return days.maxOf { day ->
                run = if (day in counts) run + 1 else 0
                run
            }
        }
}

internal suspend fun ViewerApi.viewingActivity(account: String): ViewingActivity {
    val today = Clock.System.now().toLocalDateTime(TimeZone.UTC).date
    val first = today.plus(-today.dayOfWeek.ordinal - 7 * (activityWeeks - 1), DateTimeUnit.DAY)
    val overview = profileOverview(account)
    if (!overview.owner) throw ViewerException(ViewerError.InvalidResponse)
    val recent = profileEntries(account, ProfileSection.watched, 1)
    var response = recent
    val counts = mutableMapOf<LocalDate, Int>()
    val seen = mutableSetOf<String>()
    // Bound a busy account's request count; the UI identifies partial coverage.
    for (page in 1..12) {
        if (page != 1) response = profileEntries(account, ProfileSection.watched, page)
        for (entry in response.items) {
            val date = entry.createdAt?.let { runCatching { Instant.parse(it).toLocalDateTime(TimeZone.UTC).date }.getOrNull() }
                ?: continue
            if (date < first) return ViewingActivity(today, first, counts, overview, recent.items.take(6), true)
            if (date <= today && seen.add(entry.id)) counts[date] = (counts[date] ?: 0) + 1
        }
        if (response.items.isEmpty() || page.toLong() * response.pageSize >= response.total) {
            return ViewingActivity(today, first, counts, overview, recent.items.take(6), true)
        }
    }
    return ViewingActivity(today, first, counts, overview, recent.items.take(6), false)
}

@Composable
internal fun ProfileActivityPanel(activity: ViewingActivity, modifier: Modifier = Modifier) {
    var selected by remember(activity.today) { mutableStateOf(activity.today) }
    val month = LocalDate(selected.year, selected.month, 1)
    val previousMonth = month.plus(-1, DateTimeUnit.MONTH)
    val nextMonth = month.plus(1, DateTimeUnit.MONTH)
    val p = Design.current.colors
    val knownFrom = if (activity.complete) activity.firstDay else
        activity.counts.keys.minOrNull()?.plus(1, DateTimeUnit.DAY) ?: activity.today.plus(1, DateTimeUnit.DAY)
    val monthCount = activity.counts.entries.filter { (day, _) -> day >= month && day < nextMonth }.sumOf { it.value }

    DesignPanel(modifier) {
        Text("إيقاع المشاهدة", Modifier.semantics { heading() }, color = p.ink, style = MaterialTheme.typography.titleLarge)
        Text("آخر $activityWeeks أسبوعًا · التوقيت العالمي", color = p.muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DesignAction("الشهر الأسبق", { selected = maxOf(previousMonth, activity.firstDay) }, tone = ActionTone.Ghost,
                size = ActionSize.Small, enabled = month > activity.firstDay, icon = ViewerGlyph.Back, iconOnly = true)
            Text("${calendarMonths[month.month.ordinal]} ⁦${month.year}⁩", Modifier.weight(1f), color = p.ink,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            DesignAction("الشهر التالي", { selected = nextMonth }, tone = ActionTone.Ghost,
                size = ActionSize.Small, enabled = nextMonth <= activity.today, icon = ViewerGlyph.Forward, iconOnly = true)
        }
        val gap = 4.dp
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (day in listOf("أح", "إث", "ثل", "أر", "خم", "جم", "سب")) {
                    Text(day, Modifier.weight(1f), color = p.muted, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            val daysInMonth = monthDays(month.year, month.month.ordinal + 1)
            val weeks = (month.sundayIndex + daysInMonth + 6) / 7
            for (week in 0 until weeks) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (column in 0..6) {
                        val day = month.plus(week * 7 + column - month.sundayIndex, DateTimeUnit.DAY)
                        val size = Modifier.weight(1f).heightIn(min = 33.dp, max = 48.dp).aspectRatio(1f)
                        if (day < month || day >= nextMonth) Spacer(size)
                        else ActivityDay(day, activity, knownFrom, selected == day, size) { selected = day }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ActivityLegend("لا مشاهدة", 0)
            ActivityLegend("وحدة واحدة", 1)
            ActivityLegend("٣ وحدات فأكثر", 3)
        }
        ViewerDivider(color = p.line)
        val count = activity.counts[selected]
        val caption = when {
            count != null -> "⁦$count⁩ وحدة مكتملة"
            selected >= knownFrom -> "لا توجد مشاهدة مسجّلة"
            else -> "لا تتوفّر سجلات كاملة لهذا اليوم"
        }
        Text("${selected.calendarLabel()} · $caption", color = p.ink, style = MaterialTheme.typography.bodyMedium)
        Text("المسجّل في هذا الشهر: ⁦$monthCount⁩ · أطول سلسلة في الفترة: ⁦${activity.longestStreak}⁩ يوم",
            color = p.muted, style = MaterialTheme.typography.bodySmall)
        if (!activity.complete) Text("يعرض التقويم أحدث السجلات المتاحة فقط.", color = p.muted,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ActivityDay(
    day: LocalDate, activity: ViewingActivity, knownFrom: LocalDate, selected: Boolean, modifier: Modifier, select: () -> Unit,
) {
    val design = Design.current
    val p = design.colors
    val count = activity.counts[day]
    val available = day <= activity.today && (day >= knownFrom || count != null)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = design.shape(SurfaceKind.Control, 1)
    val color = if (available) activityColor(count ?: 0) else p.raised.copy(alpha = .30f)
    val outline = when {
        selected || focused -> p.ink
        day == activity.today -> p.accent
        else -> p.line.copy(alpha = .40f)
    }
    Box(modifier.clip(shape).background(color).border(if (selected || focused) 2.dp else 1.dp, outline, shape)
        .clickable(interactionSource = interaction, indication = null, enabled = available, role = Role.Button, onClick = select)
        .semantics {
            contentDescription = if (available) "${day.calendarLabel()}، ⁦${count ?: 0}⁩ وحدة مكتملة" else day.calendarLabel()
            this.selected = selected
        }, contentAlignment = Alignment.Center) {
        Text(day.day.toString(), color = if ((count ?: 0) >= 3) p.onAccent else if (available) p.ink else p.muted,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ActivityLegend(label: String, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).background(activityColor(count), Design.current.shape(SurfaceKind.Control, 1)))
        Text(label, color = Design.current.colors.muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun activityColor(count: Int): Color {
    val p = Design.current.colors
    return when (count) {
        0 -> p.raised
        1 -> lerp(p.raised, p.accent, .36f)
        2 -> lerp(p.raised, p.accent, .56f)
        else -> p.accent
    }
}

@Composable
internal fun ProfileActivityTotals(activity: ViewingActivity, narrow: Boolean) {
    val viewing = activity.overview.viewing
    val stats = listOf(
        Triple("السلسلة الحالية", "${activity.currentStreak} يوم", ViewerGlyph.Clock),
        Triple("أيام نشطة في الفترة", activity.counts.size.toString(), ViewerGlyph.Calendar),
        Triple("حلقات مكتملة", viewing.episodes.toString(), ViewerGlyph.Episodes),
        Triple("أفلام وأعمال خاصة", viewing.movies.toString(), ViewerGlyph.FilledPlay),
    )
    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (narrow) 2 else 4,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((label, count, glyph) in stats) {
            ViewerPagePanel(Modifier.weight(1f)) {
                val p = Design.current.colors
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ViewerIcon(glyph, p.accent, Modifier.size(16.dp))
                    Text(label, color = p.muted, style = MaterialTheme.typography.labelMedium)
                }
                Text("⁨$count⁩", color = p.ink, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}
