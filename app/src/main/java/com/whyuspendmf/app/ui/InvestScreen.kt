package com.whyuspendmf.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.core.DailyMoves
import com.whyuspendmf.app.core.DayTotal
import com.whyuspendmf.app.core.Move
import com.whyuspendmf.app.data.HoldingUi
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val dayFmtLong = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val UpOnPurple = Color(0xFF8EF0B0)
private val DownOnPurple = Color(0xFFFF9E94)

// \u2060 (word joiner) keeps the sign on the same line as the number.
internal fun signedMoney(v: Double): String = (if (v < 0) "−" else "+") + "\u2060" + money(abs(v))
internal fun signedPct(v: Double?): String = v?.let { (if (it < 0) "−" else "+") + "\u2060" + "%.2f%%".format(Locale.US, abs(it)) } ?: ""
private fun gainColor(v: Double): Color = if (v < 0) Negative else Positive

/** One row on the Invest tab: a position as it stands now, with its move on the chosen day. */
private data class PositionRow(val accountId: String, val securityId: String, val title: String, val subtitle: String?,
                               val qty: Double?, val price: Double?, val value: Double?, val costBasis: Double?, val move: Move?)

// --- Invest -----------------------------------------------------------------------------------
@Composable
fun InvestScreen(state: UiState, vm: AppViewModel) {
    val h = state.holdings
    val days = remember(state.invMoves) { DailyMoves.byDay(state.invMoves) }
    val sel = state.invDay?.takeIf { d -> days.any { it.date == d } } ?: days.lastOrNull()?.date
    val selIdx = days.indexOfFirst { it.date == sel }
    val dayTotal = days.getOrNull(selIdx)
    val dayMoves = state.invMoves.filter { it.date == sel }
    val byAccount = remember(state.invMoves, sel) { sel?.let { DailyMoves.byAccount(state.invMoves, it) } ?: emptyMap() }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }

    // Accounts: every investment account, plus any account that moved on the day.
    val invAccounts = state.accounts.filter { it.type == "investment" || it.type == "brokerage" }
    val acctIds = (invAccounts.map { it.id } + h.map { it.accountId } + dayMoves.map { it.accountId }).distinct()
    val valueOf = { id: String ->
        h.filter { it.accountId == id }.takeIf { it.isNotEmpty() }?.sumOf { it.value ?: 0.0 } ?: invAccounts.firstOrNull { it.id == id }?.current
    }
    val total = acctIds.sumOf { valueOf(it) ?: 0.0 }
    val withBasis = h.filter { it.costBasis != null && it.value != null }
    val gain = withBasis.sumOf { (it.value ?: 0.0) - (it.costBasis ?: 0.0) }
    val basis = withBasis.sumOf { it.costBasis ?: 0.0 }

    val byType = h.groupBy { securityTypeLabel(it.type) }
        .mapValues { (_, v) -> v.sumOf { it.value ?: 0.0 } }.toList().sortedByDescending { it.second }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { InvestHeader(total, dayTotal, if (withBasis.isNotEmpty()) gain else null, basis) }
        if (days.isEmpty()) item {
            Text("Daily gains and losses show up once the app has seen two days of prices. It saves your positions each " +
                "time it syncs (about every 12 hours), because Plaid only reports today's holdings.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else item { DailyBarsCard(days, selIdx, vm) }

        if (h.isEmpty() && acctIds.isEmpty()) item { Text("No holdings yet. Connect your 401(k), HSA or E*TRADE under More → Connections.") }

        if (dayMoves.any { it.securityId.isNotEmpty() }) item { TopMovers(state, dayMoves, h) }

        if (acctIds.isNotEmpty()) item {
            SectionHeader(if (sel != null) "Accounts on ${sel.format(dayFmtLong)}" else "Accounts")
        }
        for (id in acctIds.sortedByDescending { valueOf(it) ?: 0.0 }) {
            val acct = state.accounts.firstOrNull { it.id == id }
            val holds = h.filter { it.accountId == id }
            val first = holds.firstOrNull()
            val title = state.accountTitle(id, acct?.name ?: first?.accountName ?: "Account", acct?.institution ?: first?.institution)
            val moveFor = dayMoves.filter { it.accountId == id && it.securityId.isNotEmpty() }.associateBy { it.securityId }
            val rows = holds.map { p ->
                PositionRow(id, p.securityId, p.ticker ?: p.name, if (p.ticker != null) p.name else null, p.quantity, p.price, p.value,
                    p.costBasis, moveFor[p.securityId])
            } + moveFor.values.filter { m -> holds.none { it.securityId == m.securityId } }.map { m ->
                // Sold since: still show how it moved that day.
                val sec = state.securities[m.securityId]
                val sub = if (sec?.ticker != null) "${sec.name} · sold" else "sold"
                PositionRow(id, m.securityId, sec?.ticker ?: sec?.name ?: "Security", sub, null, null, null, null, m)
            }
            val open = expanded[id] ?: true
            item(key = "acct-$id") {
                AccountMoveCard(title, state.accountColor(id), acct?.institution ?: first?.institution, valueOf(id), byAccount[id],
                    rows.size, open) { expanded[id] = !open }
            }
            if (open) items(rows.sortedByDescending { it.value ?: 0.0 }, key = { "pos-${it.accountId}|${it.securityId}" }) { PositionCard(it) }
        }

        if (state.invHistory.isNotEmpty()) item { InvestPerformance(state, vm) }
        if (byType.isNotEmpty()) {
            item { SectionHeader("Allocation") }
            items(byType, key = { "t-" + it.first }) { (type, v) ->
                HBar(type, v, total, "${money0(v)} · ${"%.0f".format(if (total > 0) v / total * 100 else 0.0)}%")
            }
        }
    }
}

/** Dark purple summary card: value, the chosen day's gain or loss, and gain against cost basis. */
@Composable
private fun InvestHeader(total: Double, day: DayTotal?, gain: Double?, basis: Double) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(listOf(NavPurpleTop, NavPurpleBottom))).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("401(k), HSA and brokerage", style = MaterialTheme.typography.labelLarge, color = NavLavender)
        Text(money(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
        if (day != null) {
            val c = if (day.change < 0) DownOnPurple else UpOnPurple
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (day.change < 0) "▼ " else "▲ ") + signedMoney(day.change) + "  " + signedPct(day.pct),
                    color = c, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            val gap = ChronoUnit.DAYS.between(day.from, day.date)
            Text(day.date.format(dayFmtLong) + (if (gap > 4) " · since ${shortDate(day.from.toString())}" else ""),
                style = MaterialTheme.typography.labelMedium, color = NavLavender)
        }
        if (gain != null) {
            Text("Total gain ${signedMoney(gain)}" + (if (basis > 0) " (${signedPct(gain / basis * 100)})" else "") + " vs cost basis",
                style = MaterialTheme.typography.bodySmall, color = if (gain < 0) DownOnPurple else UpOnPurple)
        }
    }
}

/** Last 30 days with a move: green up, red down; tap a bar or use the arrows to pick a day. */
@Composable
private fun DailyBarsCard(days: List<DayTotal>, selIdx: Int, vm: AppViewModel) {
    val end = if (selIdx < 0 || selIdx >= days.size - 30) days.lastIndex else selIdx
    val window = days.subList(maxOf(0, end - 29), end + 1)
    val sel = days.getOrNull(selIdx)
    val up = Positive
    val down = Negative
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily gains & losses", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { days.getOrNull(selIdx - 1)?.let { vm.setInvDay(it.date) } }, enabled = selIdx > 0) { Text("‹") }
                Text(sel?.date?.format(DateTimeFormatter.ofPattern("MMM d", Locale.US)) ?: "", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { days.getOrNull(selIdx + 1)?.let { vm.setInvDay(it.date) } }, enabled = selIdx in 0 until days.lastIndex) { Text("›") }
            }
            val maxAbs = window.maxOf { abs(it.change) }.takeIf { it > 0 } ?: 1.0
            Canvas(Modifier.fillMaxWidth().height(120.dp).pointerInput(window) {
                detectTapGestures { o ->
                    val i = (o.x / (size.width.toFloat() / window.size)).toInt().coerceIn(0, window.lastIndex)
                    vm.setInvDay(window[i].date)
                }
            }) {
                val slot = size.width / window.size
                val barW = (slot * 0.68f).coerceAtMost(28f * density)
                val mid = size.height / 2
                drawLine(Color.Gray.copy(alpha = 0.4f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1f)
                window.forEachIndexed { i, d ->
                    val hgt = (abs(d.change) / maxAbs * (mid - 2)).toFloat().coerceAtLeast(2f)
                    val x = i * slot + (slot - barW) / 2
                    val top = if (d.change >= 0) mid - hgt else mid
                    val color = (if (d.change >= 0) up else down).copy(alpha = if (d.date == sel?.date) 1f else 0.45f)
                    drawRoundRect(color, Offset(x, top), Size(barW, hgt), CornerRadius(3f * density))
                }
            }
            val ups = window.count { it.change > 0 }
            val best = window.maxBy { it.change }
            val worst = window.minBy { it.change }
            Text("Up $ups of ${window.size} days · best ${shortDate(best.date.toString())} ${signedMoney(best.change)} · " +
                "worst ${shortDate(worst.date.toString())} ${signedMoney(worst.change)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Biggest gainers and losers among your positions on the day. */
@Composable
private fun TopMovers(state: UiState, moves: List<Move>, holdings: List<HoldingUi>) {
    val pos = moves.filter { it.securityId.isNotEmpty() }
    val name = { m: Move ->
        holdings.firstOrNull { it.securityId == m.securityId }?.let { it.ticker ?: it.name }
            ?: state.securities[m.securityId]?.let { it.ticker ?: it.name } ?: "Security"
    }
    val gainers = pos.filter { it.change > 0 }.sortedByDescending { it.change }.take(3)
    val losers = pos.filter { it.change < 0 }.sortedBy { it.change }.take(3)
    if (gainers.isEmpty() && losers.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((title, list) in listOf("Top gainers" to gainers, "Top losers" to losers)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge)
                    if (list.isEmpty()) Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (m in list) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name(m), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(signedMoney(m.change), color = gainColor(m.change), style = MaterialTheme.typography.bodySmall)
                            Text(signedPct(m.pct), color = gainColor(m.change), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountMoveCard(title: String, color: Color, institution: String?, value: Double?, day: DayTotal?,
                            positions: Int, open: Boolean, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(enabled = positions > 0, onClick = onToggle)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AccountBadge(title, color, 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(institution?.takeIf { it.isNotBlank() },
                    if (positions > 0) "$positions position${if (positions == 1) "" else "s"} ${if (open) "▴" else "▾"}" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(value), style = MaterialTheme.typography.titleMedium)
                if (day != null) Text("${signedMoney(day.change)} (${signedPct(day.pct)})", color = gainColor(day.change),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                else Text("no change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PositionCard(p: PositionRow) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            p.subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (p.qty != null) Text("${"%,.3f".format(Locale.US, p.qty)} × ${money(p.price)} = ${money(p.value)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            val m = p.move
            if (m != null) {
                Text(signedMoney(m.change), color = gainColor(m.change), fontWeight = FontWeight.Medium)
                Text(signedPct(m.pct), color = gainColor(m.change), style = MaterialTheme.typography.labelSmall)
            } else Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val cb = p.costBasis
            val v = p.value
            if (cb != null && v != null && cb > 0) Text("total ${signedPct((v - cb) / cb * 100)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp, top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}
