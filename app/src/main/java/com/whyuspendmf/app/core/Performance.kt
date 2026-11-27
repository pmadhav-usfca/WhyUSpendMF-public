package com.whyuspendmf.app.core

import java.time.LocalDate

/** One day's snapshot of an investment account (or the total). costBasis is null when the broker doesn't report it. */
data class InvPoint(val date: LocalDate, val value: Double, val costBasis: Double?)

enum class Period(val label: String) { M1("1M"), D90("90D"), YTD("YTD"), Y1("1Y") }

/**
 * Change over a period. marketGain = change in value minus change in cost basis, i.e. what the market did
 * after taking out money you added (new buys raise cost basis; sales lower it).
 */
data class PeriodPerformance(
    val start: InvPoint, val end: InvPoint, val points: List<InvPoint>,
    /** True when snapshots don't reach back to the start of the period. */
    val partial: Boolean,
) {
    val change: Double get() = end.value - start.value
    val changePct: Double? get() = if (start.value > 0) change / start.value * 100 else null
    val marketGain: Double? get() = if (start.costBasis != null && end.costBasis != null) change - (end.costBasis - start.costBasis) else null
    val marketGainPct: Double? get() = marketGain?.let { g -> if (start.value > 0) g / start.value * 100 else null }
    val contributions: Double? get() = if (start.costBasis != null && end.costBasis != null) end.costBasis - start.costBasis else null
}

object Performance {
    fun periodStart(p: Period, today: LocalDate): LocalDate = when (p) {
        Period.M1 -> today.minusMonths(1)
        Period.D90 -> today.minusDays(90)
        Period.YTD -> today.withDayOfYear(1)
        Period.Y1 -> today.minusYears(1)
    }

    /** Uses the last snapshot on or before [from] as the start (or the first one after it, flagged partial). */
    fun summarize(points: List<InvPoint>, from: LocalDate): PeriodPerformance? {
        val sorted = points.sortedBy { it.date }
        if (sorted.isEmpty()) return null
        val before = sorted.lastOrNull { !it.date.isAfter(from) }
        val start = before ?: sorted.first()
        val inPeriod = sorted.filter { !it.date.isBefore(start.date) }
        return PeriodPerformance(start, sorted.last(), inPeriod, partial = before == null)
    }

    /**
     * Adds accounts together day by day. On a day an account has no snapshot, its last earlier snapshot counts
     * (accounts sync at different times). Cost basis totals only where every account included reports one.
     */
    fun combine(series: Map<String, List<InvPoint>>): List<InvPoint> {
        val sorted = series.mapValues { (_, v) -> v.sortedBy { it.date } }
        val dates = sorted.values.flatten().map { it.date }.toSortedSet()
        val idx = sorted.mapValues { 0 }.toMutableMap()
        val last = HashMap<String, InvPoint>()
        val out = ArrayList<InvPoint>()
        for (d in dates) {
            for ((id, list) in sorted) {
                var i = idx[id]!!
                while (i < list.size && !list[i].date.isAfter(d)) { last[id] = list[i]; i++ }
                idx[id] = i
            }
            val present = last.values
            if (present.isEmpty()) continue
            val cb = if (present.all { it.costBasis != null }) present.sumOf { it.costBasis!! } else null
            out.add(InvPoint(d, present.sumOf { it.value }, cb))
        }
        return out
    }
}
