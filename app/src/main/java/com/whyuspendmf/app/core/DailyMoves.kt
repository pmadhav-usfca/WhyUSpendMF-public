package com.whyuspendmf.app.core

import java.time.LocalDate
import kotlin.math.abs

/**
 * One saved snapshot of a position, as the broker reported it when the app synced on [synced].
 * [asOf] is the day the price is from, when the broker says (often the previous trading day).
 */
data class HoldingSnap(
    val accountId: String, val securityId: String, val synced: LocalDate, val asOf: LocalDate?,
    val quantity: Double, val price: Double,
)

/** How much one position (or, with an empty securityId, a whole account) moved on [date], since the price on [from]. */
data class Move(
    val accountId: String, val securityId: String, val date: LocalDate, val from: LocalDate,
    val change: Double, val startValue: Double,
) {
    val pct: Double? get() = if (startValue > 0) change / startValue * 100 else null
}

/** Moves added up, for a day (and optionally one account). */
data class DayTotal(val date: LocalDate, val change: Double, val startValue: Double, val from: LocalDate) {
    val pct: Double? get() = if (startValue > 0) change / startValue * 100 else null
}

/**
 * Daily gains and losses. Plaid only reports today's holdings, so the app keeps a snapshot of every position each
 * time it syncs (holdings_daily); a day's gain or loss is the shares you held times how far the price moved since
 * the previous price seen. Money you add or withdraw doesn't count as a gain or loss.
 */
object DailyMoves {
    private data class Obs(val date: LocalDate, val qty: Double, val price: Double, val dated: Boolean)

    /** Price observations for one position, oldest first, each dated by the day the price is from. */
    private fun observations(snaps: List<HoldingSnap>): MutableList<Obs> {
        val out = ArrayList<Obs>()
        for (s in snaps.sortedBy { it.synced }) {
            if (s.price <= 0.0 || s.quantity.isNaN()) continue
            val last = out.lastOrNull()
            // The same quote seen again (a weekend, or two syncs before the broker updated): not a new day.
            if (last != null && abs(last.price - s.price) < 1e-9) {
                out[out.lastIndex] = last.copy(qty = s.quantity)
                continue
            }
            val asOf = s.asOf?.takeIf { !it.isAfter(s.synced) && (last == null || it.isAfter(last.date)) }
            out.add(Obs(asOf ?: s.synced, s.quantity, s.price, asOf != null))
        }
        return out
    }

    /**
     * Every daily move of every position. [closes] is Plaid's previous close per security (date, price), used to
     * give the newest price a starting point when the app hasn't seen the price before it.
     */
    fun moves(snaps: List<HoldingSnap>, closes: Map<String, Pair<LocalDate, Double>> = emptyMap()): List<Move> {
        val out = ArrayList<Move>()
        for ((key, list) in snaps.groupBy { it.accountId to it.securityId }) {
            val obs = observations(list)
            val newest = obs.lastOrNull() ?: continue
            closes[key.second]?.let { (closeDate, closePrice) ->
                val prev = obs.getOrNull(obs.size - 2)
                if (newest.dated && closePrice > 0 && closeDate.isBefore(newest.date) && (prev == null || prev.date.isBefore(closeDate)) &&
                    abs(closePrice - newest.price) > 1e-9) {
                    obs.add(obs.size - 1, Obs(closeDate, newest.qty, closePrice, true))
                }
            }
            for (i in 1 until obs.size) {
                val a = obs[i - 1]
                val b = obs[i]
                out.add(Move(key.first, key.second, b.date, a.date, a.qty * (b.price - a.price), a.qty * a.price))
            }
        }
        return out
    }

    /**
     * For an account with no position history (a manual account, or a broker that only reports a balance):
     * day-to-day value changes, less new money when the cost basis says how much was added.
     */
    fun accountMoves(accountId: String, points: List<InvPoint>): List<Move> {
        val pts = points.sortedBy { it.date }
        val out = ArrayList<Move>()
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val added = if (a.costBasis != null && b.costBasis != null) b.costBasis - a.costBasis else 0.0
            val change = b.value - a.value - added
            if (abs(change) < 0.005 && abs(b.value - a.value) < 0.005) continue      // nothing happened (weekend)
            out.add(Move(accountId, "", b.date, a.date, change, a.value))
        }
        return out
    }

    /** Portfolio total per day, oldest first. */
    fun byDay(moves: List<Move>): List<DayTotal> =
        moves.groupBy { it.date }.map { (d, ms) -> DayTotal(d, ms.sumOf { it.change }, ms.sumOf { it.startValue }, ms.minOf { it.from }) }
            .sortedBy { it.date }

    /** Each account's total on [date]. */
    fun byAccount(moves: List<Move>, date: LocalDate): Map<String, DayTotal> =
        moves.filter { it.date == date }.groupBy { it.accountId }
            .mapValues { (_, ms) -> DayTotal(date, ms.sumOf { it.change }, ms.sumOf { it.startValue }, ms.minOf { it.from }) }
}
