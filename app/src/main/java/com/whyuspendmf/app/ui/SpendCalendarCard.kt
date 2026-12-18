package com.whyuspendmf.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.whyuspendmf.app.core.SpendCalendar
import com.whyuspendmf.app.core.SpendMonth
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Light to dark blue, GitHub-contributions style. Index 0 is unused (no spending uses the surface color). */
private val CalendarBlues = listOf(
    Color.Transparent, Color(0xFFB9D4F1), Color(0xFF86B6E8), Color(0xFF3D8CE0), Color(0xFF1F5FB4), Color(0xFF0E2F6B),
)
private val dayTitleFmt = DateTimeFormatter.ofPattern("EEE, MMM d yyyy", Locale.US)

/** Home: each square is a day of the month, darker = more spent. Tap a day for what you bought. */
@Composable
fun SpendCalendarCard(state: UiState, vm: AppViewModel) {
    val cal = state.calendar
    val month = state.homeMonth
    val today = LocalDate.now()
    var picked by remember(month) { mutableStateOf(if (YearMonth.from(today) == month) today else null) }
    var choosing by remember { mutableStateOf(false) }
    val empty = MaterialTheme.colorScheme.surface   // stands out against the card, like GitHub's gray squares
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Daily spending", style = MaterialTheme.typography.labelLarge)
                    Text(monthTitle(month), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { vm.shiftHomeMonth(-1) }) { Text("‹", fontSize = 22.sp) }
                TextButton(onClick = { vm.shiftHomeMonth(1) }, enabled = month < YearMonth.from(today)) { Text("›", fontSize = 22.sp) }
            }
            if (cal == null || cal.month != month) {
                Text("Loading…", style = MaterialTheme.typography.bodySmall)
            } else {
                MonthSummary(cal)
                CalendarGrid(cal, picked, today, empty) { picked = if (picked == it) null else it }
                Legend(empty)
                picked?.let { DayDetail(cal, it) }
                Row(Modifier.fillMaxWidth().clickable { choosing = true }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Leaves out: " + (cal.leftOut.sorted().joinToString().ifEmpty { "nothing" }) + ", transfers, income, excluded",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Change", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (choosing && cal != null) LeaveOutDialog(state, cal.leftOut, onDismiss = { choosing = false }) {
        choosing = false; vm.setCalendarLeaveOut(it)
    }
}

@Composable
private fun MonthSummary(cal: SpendMonth) {
    Text(money(cal.total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    val bits = listOfNotNull(
        if (cal.daysElapsed > 0) "${money0(cal.perDay)}/day" else null,
        if (cal.daysElapsed > 0) "${cal.noSpendDays} no-spend day${if (cal.noSpendDays == 1) "" else "s"}" else null,
        cal.biggest?.takeIf { it.total > 0 }?.let { "biggest ${shortDate(it.date.toString())} ${money0(it.total)}" },
    )
    if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
    if (cal.daysElapsed > 0 && cal.lastMonthSoFar > 0) {
        val diff = cal.total - cal.lastMonthSoFar
        val more = diff > 0
        Text("${if (more) "▲" else "▼"} ${money0(abs(diff))} ${if (more) "more" else "less"} than ${monthTitle(cal.month.minusMonths(1)).substringBefore(' ')} " +
            if (cal.daysElapsed < cal.month.lengthOfMonth()) "by day ${cal.daysElapsed}" else "",
            style = MaterialTheme.typography.labelMedium, color = if (more) Negative else Positive)
    }
}

/** GitHub layout: a column per week, Monday to Sunday top to bottom. */
@Composable
private fun CalendarGrid(cal: SpendMonth, picked: LocalDate?, today: LocalDate, empty: Color, onPick: (LocalDate) -> Unit) {
    val weeks = SpendCalendar.weeks(cal.month)
    val gap = 6.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val label = 22.dp
        val cell = min(40.dp, (maxWidth - label - gap * weeks.size) / weeks.size)
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (d in listOf("M", "T", "W", "T", "F", "S", "S")) Box(Modifier.width(label).height(cell), contentAlignment = Alignment.CenterStart) {
                    Text(d, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            for (week in weeks) Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (day in week) {
                    if (day == null) { Spacer(Modifier.size(cell)); continue }
                    val lvl = cal.level(day)
                    val future = day.isAfter(today)
                    val bg = if (lvl == 0) empty.copy(alpha = if (future) 0.35f else 1f) else CalendarBlues[lvl]
                    var m = Modifier.size(cell).background(bg, RoundedCornerShape(7.dp))
                    if (day == picked) m = m.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(7.dp))
                    else if (day == today) m = m.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(7.dp))
                    Box(m.clickable(enabled = !future) { onPick(day) }, contentAlignment = Alignment.Center) {
                        Text("${day.dayOfMonth}", fontSize = 10.sp,
                            color = when {
                                lvl >= 3 -> Color.White
                                lvl > 0 -> Color(0xFF0E2F6B)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (future) 0.4f else 0.8f)
                            })
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(empty: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Less", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(2.dp))
        for (i in 0..5) Box(Modifier.size(14.dp).background(if (i == 0) empty else CalendarBlues[i], RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(2.dp))
        Text("More", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What the tooltip in a web dashboard would say: the day, its total and what you bought. */
@Composable
private fun DayDetail(cal: SpendMonth, day: LocalDate) {
    val d = cal.days[day]
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(day.format(dayTitleFmt), fontWeight = FontWeight.SemiBold)
        if (d == null || d.txns.isEmpty()) {
            Text("No spending", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("${money(d.total)} · ${d.txns.size} txn${if (d.txns.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium)
            for (t in d.txns.take(6)) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(t.amount), style = MaterialTheme.typography.bodySmall,
                    color = if (t.amount < 0) Positive else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (d.txns.size > 6) Text("+${d.txns.size - 6} more", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LeaveOutDialog(state: UiState, current: Set<String>, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit) {
    val names = state.categories.filter { it.kind == "need" || it.kind == "want" }.map { it.name }.sorted()
    val chosen = remember { mutableStateListOf(*current.toTypedArray()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Leave out of the calendar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Big fixed bills like rent color every day they land dark. Transfers, income and transactions you excluded " +
                    "are always left out.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (n in names) Row(Modifier.fillMaxWidth().clickable { if (n in chosen) chosen.remove(n) else chosen.add(n) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(n in chosen, { on -> if (on) chosen.add(n) else chosen.remove(n) })
                    ColorDot(state.categoryColor(n))
                    Spacer(Modifier.width(8.dp))
                    Text(n)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(chosen.toSet()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
