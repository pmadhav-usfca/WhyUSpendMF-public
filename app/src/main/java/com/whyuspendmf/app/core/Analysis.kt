package com.whyuspendmf.app.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** A transaction as the analysis code sees it. amount uses Plaid's sign: positive = money out. */
data class Tx(
    val id: String,
    val accountId: String,
    val date: LocalDate,
    val amount: Double,
    val category: String?,
    val pending: Boolean = false,
    val merchantKey: String = "",
    val displayName: String = "",
)

// --- Transfers -----------------------------------------------------------------------
object Transfers {
    /**
     * Pairs money leaving one account with the same amount arriving in another within
     * [windowDays]: card payments (checking -> card) and checking <-> savings. Both sides
     * must be transfer-type categories; each transaction is used once; closest date wins.
     */
    fun match(txns: List<Tx>, windowDays: Int = 4): List<Pair<String, String>> {
        val outs = txns.filter { it.amount > 0 && !it.pending && it.category in Categorizer.TRANSFER_CATEGORIES }
            .sortedBy { it.date }
        val ins = txns.filter { it.amount < 0 && !it.pending && it.category in Categorizer.TRANSFER_CATEGORIES }
        val used = HashSet<String>()
        val pairs = ArrayList<Pair<String, String>>()
        for (o in outs) {
            var best: Tx? = null
            var bestGap = Long.MAX_VALUE
            for (i in ins) {
                if (i.id in used || i.accountId == o.accountId) continue
                if (abs(abs(i.amount) - o.amount) > 0.005) continue
                val gap = abs(ChronoUnit.DAYS.between(o.date, i.date))
                if (gap <= windowDays && gap < bestGap) {
                    best = i
                    bestGap = gap
                }
            }
            if (best != null) {
                used.add(best.id)
                pairs.add(o.id to best.id)
            }
        }
        return pairs
    }
}

// --- Recurring bills, subscriptions and paychecks -----------------------------------
data class RecurringSeries(
    val merchantKey: String,
    val displayName: String,
    val accountId: String,
    val category: String?,
    val cadence: String,          // weekly | biweekly | monthly | quarterly | yearly
    val cadenceDays: Int,
    val typicalAmount: Double,    // positive = bill, negative = income
    val amountVaries: Boolean,
    val lastDate: LocalDate,
    val nextDate: LocalDate,
    val occurrences: Int,
)

object Recurring {
    private val CADENCES = listOf(
        Triple("weekly", 7, 1), Triple("biweekly", 14, 2), Triple("monthly", 30, 4),
        Triple("quarterly", 91, 8), Triple("yearly", 365, 20),
    )

    fun detect(txns: List<Tx>, today: LocalDate): List<RecurringSeries> {
        val groups = txns.filter { !it.pending && it.merchantKey.isNotBlank() &&
            it.category !in Categorizer.TRANSFER_CATEGORIES }
            .groupBy { it.merchantKey to (it.amount > 0) }
        val out = ArrayList<RecurringSeries>()
        for ((key, list) in groups) {
            val sorted = list.sortedBy { it.date }.distinctBy { it.date }
            if (sorted.size < 3 && !(sorted.size == 2 && isYearlyPair(sorted))) continue
            val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date).toInt() }
            val median = gaps.sorted()[gaps.size / 2]
            val cadence = CADENCES.firstOrNull { (_, days, tol) -> abs(median - days) <= max(tol, days / 10) } ?: continue
            val (label, days, tol) = cadence
            val regular = gaps.count { abs(it - days) <= max(tol, days / 10) + 2 }
            if (regular < ceil(gaps.size * 0.7)) continue
            val last = sorted.last()
            // Stale: missed two periods in a row.
            if (ChronoUnit.DAYS.between(last.date, today) > days * 2 + tol) continue
            val amounts = sorted.takeLast(6).map { it.amount }
            val mean = amounts.average()
            val sd = sqrt(amounts.map { (it - mean) * (it - mean) }.average())
            out.add(
                RecurringSeries(
                    merchantKey = key.first, displayName = last.displayName.ifBlank { key.first },
                    accountId = last.accountId, category = last.category, cadence = label, cadenceDays = days,
                    typicalAmount = amounts.sorted()[amounts.size / 2],
                    amountVaries = mean != 0.0 && sd / abs(mean) > 0.10,
                    lastDate = last.date, nextDate = nextAfter(last.date, label, days, today),
                    occurrences = sorted.size,
                )
            )
        }
        return out.sortedBy { it.nextDate }
    }

    private fun isYearlyPair(s: List<Tx>) = abs(ChronoUnit.DAYS.between(s[0].date, s[1].date) - 365) <= 20

    private fun nextAfter(last: LocalDate, label: String, days: Int, today: LocalDate): LocalDate {
        var next = when (label) {
            "monthly" -> last.plusMonths(1)
            "quarterly" -> last.plusMonths(3)
            "yearly" -> last.plusYears(1)
            else -> last.plusDays(days.toLong())
        }
        while (next.isBefore(today)) {
            next = when (label) {
                "monthly" -> next.plusMonths(1)
                "quarterly" -> next.plusMonths(3)
                "yearly" -> next.plusYears(1)
                else -> next.plusDays(days.toLong())
            }
        }
        return next
    }
}

// --- Budgets -------------------------------------------------------------------------
/** rollover: money carried in from earlier months (negative = overspending carried in). */
data class CategoryBudget(val name: String, val group: String, val budget: Double, val spent: Double, val rollover: Double = 0.0,
                          val rolloverOn: Boolean = false) {
    val available: Double get() = budget + rollover
    val remaining: Double get() = available - spent
    val progress: Double get() = if (available <= 0) (if (spent > 0) 1.0 else 0.0) else spent / available
}

object Rollover {
    /**
     * Money carried into [month] for a category with rollover on since [start]: the starting balance plus
     * (budget − spent) for every month from [start] up to, but not including, [month].
     */
    fun carryInto(month: java.time.YearMonth, start: java.time.YearMonth?, startBalance: Double, budget: Double,
                  spentByMonth: Map<java.time.YearMonth, Double>): Double {
        if (start == null || month.isBefore(start)) return 0.0
        var carry = startBalance
        var m: java.time.YearMonth = start
        while (m.isBefore(month)) {
            carry += budget - (spentByMonth[m] ?: 0.0)
            m = m.plusMonths(1)
        }
        return carry
    }
}

data class FlexSummary(
    val expectedIncome: Double,
    val fixedBudget: Double, val fixedSpent: Double,
    val nonMonthlyBudget: Double, val nonMonthlySpent: Double,
    val flexiblePool: Double, val flexibleSpent: Double,
) {
    val flexibleRemaining: Double get() = flexiblePool - flexibleSpent
}

object Budgets {
    /**
     * Monarch-style Flex budgeting: income minus your fixed and non-monthly budgets is one
     * flexible pool, and everything in flexible categories spends from it.
     */
    fun flex(expectedIncome: Double, rows: List<CategoryBudget>): FlexSummary {
        fun budget(g: String) = rows.filter { it.group == g }.sumOf { it.budget }
        fun spent(g: String) = rows.filter { it.group == g }.sumOf { it.spent }
        val fixed = budget("fixed")
        val nonMonthly = budget("non_monthly")
        return FlexSummary(
            expectedIncome, fixed, spent("fixed"), nonMonthly, spent("non_monthly"),
            flexiblePool = expectedIncome - fixed - nonMonthly, flexibleSpent = spent("flexible"),
        )
    }
}

// --- Goals and forecast --------------------------------------------------------------
data class GoalProgress(val saved: Double, val target: Double, val monthlyNeeded: Double?) {
    val fraction: Double get() = if (target <= 0) 0.0 else (saved / target).coerceIn(0.0, 1.0)
}

object Planning {
    fun goal(currentBalance: Double, baseline: Double, target: Double, targetDate: LocalDate?, today: LocalDate): GoalProgress {
        val saved = currentBalance - baseline
        val monthly = targetDate?.let {
            val months = max(1L, ChronoUnit.MONTHS.between(today.withDayOfMonth(1), it.withDayOfMonth(1)))
            max(0.0, (target - saved) / months)
        }
        return GoalProgress(saved, target, monthly)
    }

    /** Straight-line net worth projection from the average monthly net cash flow. */
    fun projectNetWorth(current: Double, monthlyNetFlows: List<Double>, months: Int): List<Double> {
        val avg = if (monthlyNetFlows.isEmpty()) 0.0 else monthlyNetFlows.average()
        return (1..months).map { current + avg * it }
    }
}
