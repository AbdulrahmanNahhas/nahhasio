package io.nahhasio.client.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

@Composable
internal fun DesignPicker(
    title: String, options: List<String>, selected: Set<String>, change: (Set<String>) -> Unit,
    multiple: Boolean = false, searchable: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val p = Design.current.colors
    val summary = selected.singleOrNull() ?: if (selected.isEmpty()) title else "$title · ⁦${selected.size}⁩"
    if (!searchable && !multiple) {
        DesignDropdown(summary, options.map { DesignMenuEntry(it, selected = it in selected) }, { change(setOf(it.label)) })
        return
    }
    DesignAction(summary, { query = ""; open = true }, tone = ActionTone.Outline, icon = ViewerGlyph.Chevron)
    DesignOverlay(open, { open = false }, title) {
        if (searchable) DesignField(query, { query = it }, "تصفية الخيارات", Modifier.fillMaxWidth(), InputKind.Search)
        val results = options.filter { it.contains(query, ignoreCase = true) }
        if (results.isEmpty()) Text("لا توجد خيارات مطابقة.", color = p.muted)
        for (option in results) {
            val active = option in selected
            DesignAction(option, {
                if (multiple) change(if (active) selected - option else selected + option)
                else {
                    change(setOf(option))
                    open = false
                }
            }, modifier = Modifier.fillMaxWidth(), tone = ActionTone.Secondary, selected = active)
        }
        if (multiple) DesignAction("تم", { open = false })
    }
}

@Composable
internal fun DesignDatePicker(value: LocalDate?, initialMonth: LocalDate, change: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    DesignAction(value?.let { "⁦$it⁩" } ?: "اختر التاريخ", { open = true }, tone = ActionTone.Outline, icon = ViewerGlyph.Calendar)
    DesignOverlay(open, { open = false }, "اختيار التاريخ") {
        DesignCalendar(value, initialMonth) { change(it); open = false }
    }
}

@Composable
internal fun DesignCalendar(value: LocalDate?, initialMonth: LocalDate, select: (LocalDate) -> Unit) {
    var month by remember(initialMonth) { mutableStateOf(LocalDate(initialMonth.year, initialMonth.month, 1)) }
    val p = Design.current.colors
    val end = month.plus(1, DateTimeUnit.MONTH)
    val first = month.dayOfWeek.ordinal
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DesignAction("الشهر السابق", { month = month.plus(-1, DateTimeUnit.MONTH) }, icon = ViewerGlyph.Back,
                tone = ActionTone.Ghost, iconOnly = true)
            Text("⁦${month.year} / ${month.month.ordinal + 1}⁩", Modifier.weight(1f), color = p.ink,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            DesignAction("الشهر التالي", { month = end }, icon = ViewerGlyph.Forward, tone = ActionTone.Ghost, iconOnly = true)
        }
        Row(Modifier.fillMaxWidth()) {
            for (day in listOf("إث", "ثل", "أر", "خم", "جم", "سب", "أح")) {
                Text(day, Modifier.weight(1f), color = p.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0 until 7) {
                    val date = month.plus(week * 7 + column - first, DateTimeUnit.DAY)
                    if (date < month || date >= end) Spacer(Modifier.weight(1f))
                    else DesignAction(date.day.toString(), { select(date) }, Modifier.weight(1f).semantics {
                        contentDescription = "⁦$date⁩"
                    }, tone = ActionTone.Ghost, size = ActionSize.Calendar, selected = date == value)
                }
            }
        }
    }
}

@Composable
internal fun DesignColorPicker(label: String, value: androidx.compose.ui.graphics.Color, change: (androidx.compose.ui.graphics.Color) -> Unit) {
    var open by remember { mutableStateOf(false) }
    DesignAction(label, { open = true }, tone = ActionTone.Outline, icon = ViewerGlyph.Settings)
    DesignOverlay(open, { open = false }, label) {
        val channels = listOf(value.red, value.green, value.blue)
        for ((index, name) in listOf("أحمر", "أخضر", "أزرق").withIndex()) {
            Text(name, color = Design.current.colors.ink, style = MaterialTheme.typography.labelLarge)
            DesignSlider(name, channels[index], {
                change(when (index) {
                    0 -> value.copy(red = it)
                    1 -> value.copy(green = it)
                    else -> value.copy(blue = it)
                })
            })
        }
        Box(Modifier.fillMaxWidth().height(36.dp).background(value, Design.current.shape(SurfaceKind.Control)))
        DesignAction("تم", { open = false })
    }
}
