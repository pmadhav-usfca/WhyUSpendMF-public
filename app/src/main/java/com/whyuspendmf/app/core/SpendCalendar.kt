package com.whyuspendmf.app.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** One purchase for the spending calendar (amount > 0 is money out; refunds are negative). */
data class SpendTxn(val id: String, val date: LocalDate, val name: String, val amount: Double, val category: String?)

data class SpendDay(val date: LocalDate, val total: Double, val txns: List<SpendTxn>)

/** A month of daily spending, GitHub-contributions style. */
data class SpendMonth(
    val month: YearMonth,
    val days: Map<LocalDate, SpendDay>,
    /** Dollar cut-offs between the 5 color levels (4 values, rising). */
    val cuts: List<Double>,
    val total: Double,
    /** Days counted so far: the whole month, or up to today for this month. */
    val daysElapsed: Int,
    val noSpendDays: Int,
    val biggest: SpendDay?,
    /** Last month's spending up to the same day of the month, for "vs last month". */
    val lastMonthSoFar: Double,
    val leftOut: Set<String>,
) {
    val perDay: Double get() = if (daysElapsed > 0) total / daysElapsed else 0.0
    fun level(date: LocalDate): Int = SpendCalendar.level(days[date]?.total ?: 0.0, cuts)
}

object SpendCalendar {
    /** Categories left out of the calendar until you choose otherwise: big fixed bills would color every 1st dark. */
    val DEFAULT_LEAVE_OUT = setOf("Rent & Housing")

    /** How many months before the shown one set the color scale, so colors mean the same thing month to month. */
    const val SCALE_MONTHS = 6L

    fun windowStart(month: YearMonth): LocalDate = month.minusMonths(SCALE_MONTHS).atDay(1)

    /**
     * [txns] should cover [windowStart] to the end of [month]. Transactions in [leaveOut] categories don't count.
     */
    fun build(month: YearMonth, txns: List<SpendTxn>, today: LocalDate, leaveOut: Set<String>): SpendMonth {
        val counted = txns.filter { it.category !in leaveOut }
        val daily = counted.groupBy { it.date }.mapValues { (d, ts) -> SpendDay(d, ts.sumOf { it.amount }, ts.sortedByDescending { it.amount }) }
        val days = daily.filterKeys { YearMonth.from(it) == month }
        val lastDay = when {
            month.isAfter(YearMonth.from(today)) -> null
            month == YearMonth.from(today) -> today
            else -> month.atEndOfMonth()
        }
        val elapsed = lastDay?.dayOfMonth ?: 0
        val total = days.values.sumOf { it.total }
        val noSpend = (1..elapsed).count { (days[month.atDay(it)]?.total ?: 0.0) <= 0.005 }
        val prev = month.minusMonths(1)
        val prevCut = minOf(elapsed, prev.lengthOfMonth())
        val lastMonthSoFar = daily.values.filter { YearMonth.from(it.date) == prev && it.date.dayOfMonth <= prevCut }.sumOf { it.total }
        val history = daily.values.filter { !it.date.isAfter(month.atEndOfMonth()) }.map { it.total }.filter { it > 0.005 }
        return SpendMonth(month, days, cuts(history), total, elapsed, noSpend, days.values.maxByOrNull { it.total },
            lastMonthSoFar, leaveOut)
    }

    /** Quintiles of the days you spent anything, so each color is about as common as the others. */
    fun cuts(dayTotals: List<Double>): List<Double> {
        val s = dayTotals.filter { it > 0 }.sorted()
        if (s.isEmpty()) return listOf(25.0, 50.0, 100.0, 200.0)
        if (s.size < 5) return listOf(0.2, 0.4, 0.6, 0.8).map { s.last() * it }
        return listOf(0.2, 0.4, 0.6, 0.8).map { q -> s[((s.size - 1) * q).toInt()] }
    }

    /** 0 = nothing spent, 1–5 = lighter to darker. */
    fun level(total: Double, cuts: List<Double>): Int = when {
        total <= 0.005 -> 0
        else -> 1 + cuts.count { total > it }
    }

    /** Columns of the grid: one per week (Monday first), 7 cells each; days outside the month are null. */
    fun weeks(month: YearMonth): List<List<LocalDate?>> {
        var start = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val out = ArrayList<List<LocalDate?>>()
        while (!start.isAfter(month.atEndOfMonth())) {
            out.add((0L until 7L).map { start.plusDays(it).takeIf { d -> YearMonth.from(d) == month } })
            start = start.plusWeeks(1)
        }
        return out
    }

    /** Settings value ↔ categories left out ("-" means none). */
    fun parseLeaveOut(v: String?): Set<String> = when (v) {
        null -> DEFAULT_LEAVE_OUT
        "-" -> emptySet()
        else -> v.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun formatLeaveOut(s: Set<String>): String = if (s.isEmpty()) "-" else s.sorted().joinToString("\n")
}
