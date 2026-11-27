package com.whyuspendmf.app.core

import java.time.LocalDate
import java.util.Locale

/** Spending categories that card issuers reward differently. */
enum class RewardCat(val label: String) {
    DINING("Dining"), GROCERIES("Groceries"), TRAVEL("Travel"), RENT("Rent"), GAS("Gas & EV"),
    STREAMING("Streaming"), ONLINE("Online shopping"), PHONE("Phone, internet & cable"), DRUGSTORE("Drugstores"),
    ENTERTAINMENT("Entertainment"), UTILITIES("Utilities"), HOME("Home improvement"), OTHER("Everything else");

    companion object {
        /** Which reward category a WhyUSpendMF category usually falls in. */
        fun fromCategory(category: String?): RewardCat = when (category) {
            "Restaurants", "Coffee", "Delivery" -> DINING
            "Groceries" -> GROCERIES
            "Travel", "Rideshare" -> TRAVEL
            "Rent & Housing" -> RENT
            "Gas & Transit" -> GAS
            "Subscriptions" -> STREAMING
            "Shopping", "Electronics" -> ONLINE
            "Phone & Internet" -> PHONE
            "Medical" -> DRUGSTORE
            "Entertainment" -> ENTERTAINMENT
            "Utilities" -> UTILITIES
            "Home Improvement" -> HOME
            else -> OTHER
        }
    }
}

/** Earn rate for one category: [rate] is points/miles per dollar, or percent for cash back. */
data class Earn(val rate: Double, val note: String? = null)

/** Your settings for one card. Null preset = rates you typed in yourself (or 1x everywhere). */
data class CardSetup(
    val accountId: String, val name: String, val mask: String?,
    val preset: String?, val variant: String? = null, val choice: String? = null,
    /** Bank of America Preferred Rewards and similar: 0.25 = 25% more on every purchase. */
    val boost: Double = 0.0,
    /** What one point or mile is worth to you, in cents. Cash back is always 1. */
    val pointCents: Double? = null,
    val overrides: Map<RewardCat, Double> = emptyMap(),
)

data class CardPick(val card: CardSetup, val rate: Double, val returnPct: Double, val unit: String, val note: String?)

/** Per reward category over a period: what you earned with the cards you used vs. the best card for each purchase. */
data class MissedRewards(val category: RewardCat, val spent: Double, val earned: Double, val best: Double, val bestCard: String?) {
    val missed: Double get() = (best - earned).coerceAtLeast(0.0)
}

data class CardPreset(
    val id: String, val name: String, val unit: String, val cash: Boolean,
    val variants: List<String> = emptyList(), val choices: List<RewardCat> = emptyList(), val choiceLabel: String? = null,
    val boosts: List<Double> = emptyList(), val asOf: String,
    val rates: (variant: String?, choice: RewardCat?, date: LocalDate) -> Map<RewardCat, Earn>,
)

object Rewards {
    private fun all(rate: Double): MutableMap<RewardCat, Earn> = RewardCat.entries.associateWith { Earn(rate) }.toMutableMap()

    /** Published earn rates as of November 2026. Issuers change these: every rate can be edited in the app. */
    val PRESETS: List<CardPreset> = listOf(
        CardPreset("chase_sapphire_preferred", "Chase Sapphire Preferred", "points", cash = false, asOf = "Nov 2026") { _, _, _ ->
            all(1.0).apply {
                put(RewardCat.DINING, Earn(3.0, "Includes takeout and eligible delivery"))
                put(RewardCat.GAS, Earn(3.0, "Gas stations and EV charging"))
                put(RewardCat.STREAMING, Earn(3.0, "Select streaming services"))
                put(RewardCat.GROCERIES, Earn(1.0, "3x on online groceries (not Walmart, Target or wholesale clubs)"))
                put(RewardCat.TRAVEL, Earn(2.0, "5x through Chase Travel; 3x on vacation homes"))
            }
        },
        CardPreset("capital_one_venture_x", "Capital One Venture X", "miles", cash = false, asOf = "Nov 2026") { _, _, _ ->
            all(2.0).apply {
                put(RewardCat.TRAVEL, Earn(2.0, "10x hotels and rental cars, 5x flights and vacation rentals through Capital One Travel"))
                put(RewardCat.ENTERTAINMENT, Earn(2.0, "5x through Capital One Entertainment"))
            }
        },
        CardPreset("bilt", "Bilt", "points", cash = false, variants = listOf("Blue", "Obsidian", "Palladium"),
            choices = listOf(RewardCat.DINING, RewardCat.GROCERIES), choiceLabel = "Obsidian 3x category", asOf = "Nov 2026") { variant, choice, _ ->
            val rentNote = "Up to 1.25x with no fee when paid through Bilt; depends on your card spending"
            when (variant) {
                "Palladium" -> all(2.0).apply { put(RewardCat.RENT, Earn(1.0, rentNote)) }
                "Obsidian" -> all(1.0).apply {
                    put(RewardCat.TRAVEL, Earn(2.0))
                    val pick = choice ?: RewardCat.DINING
                    put(pick, Earn(3.0, if (pick == RewardCat.GROCERIES) "Groceries up to $25,000 a year" else "Your 3x pick for the year"))
                    put(RewardCat.RENT, Earn(1.0, rentNote))
                }
                else -> all(1.0).apply { put(RewardCat.RENT, Earn(1.0, rentNote)) }
            }
        },
        CardPreset("discover_it", "Discover it Cash Back", "% back", cash = true, asOf = "2026 calendar") { _, _, date ->
            val note = "5% on up to $1,500 a quarter once you activate, then 1%"
            val q = (date.monthValue - 1) / 3 + 1
            val bonus: List<RewardCat> = if (date.year != 2026) emptyList() else when (q) {
                1 -> listOf(RewardCat.GROCERIES, RewardCat.STREAMING)
                2 -> listOf(RewardCat.DINING, RewardCat.HOME)
                3 -> listOf(RewardCat.GAS, RewardCat.TRAVEL, RewardCat.DRUGSTORE)
                else -> listOf(RewardCat.ENTERTAINMENT, RewardCat.DINING, RewardCat.UTILITIES)
            }
            all(1.0).apply {
                for (c in bonus) put(c, Earn(5.0, note + if (c == RewardCat.TRAVEL) " (flights and transportation)" else ""))
                if (bonus.isEmpty()) put(RewardCat.OTHER, Earn(1.0, "This quarter's 5% categories aren't in the app yet: set them by hand"))
            }
        },
        CardPreset("bofa_customized_cash", "BofA Customized Cash Rewards", "% back", cash = true,
            choices = listOf(RewardCat.ONLINE, RewardCat.DINING, RewardCat.GAS, RewardCat.TRAVEL, RewardCat.DRUGSTORE, RewardCat.HOME),
            choiceLabel = "3% choice category", boosts = listOf(0.0, 0.25, 0.5, 0.75), asOf = "Nov 2026") { _, choice, _ ->
            val cap = "3% / 2% on the first $2,500 of combined choice + grocery purchases each quarter, then 1%"
            all(1.0).apply {
                put(RewardCat.GROCERIES, Earn(2.0, "Grocery stores and wholesale clubs. $cap"))
                val pick = choice ?: RewardCat.ONLINE
                // The online-shopping choice also covers cable, internet, phone plans and streaming.
                val covered = if (pick == RewardCat.ONLINE) listOf(RewardCat.ONLINE, RewardCat.PHONE, RewardCat.STREAMING) else listOf(pick)
                for (c in covered) put(c, Earn(3.0, cap))
            }
        },
    )

    fun preset(id: String?): CardPreset? = PRESETS.firstOrNull { it.id == id }

    /** Guess a card's preset from its name at the bank, e.g. "Sapphire Preferred" → Chase Sapphire Preferred. */
    fun guessPreset(name: String, officialName: String?, institution: String?): Pair<String, String?>? {
        val t = listOfNotNull(name, officialName, institution).joinToString(" ").lowercase(Locale.US)
        return when {
            "sapphire preferred" in t -> "chase_sapphire_preferred" to null
            "venture x" in t -> "capital_one_venture_x" to null
            "bilt" in t -> "bilt" to when {
                "palladium" in t -> "Palladium"
                "obsidian" in t -> "Obsidian"
                else -> "Blue"
            }
            "customized cash" in t -> "bofa_customized_cash" to null
            "discover" in t && "miles" !in t -> "discover_it" to null
            else -> null
        }
    }

    /** The rate a card earns in a category, with your overrides and boost applied. */
    fun earn(card: CardSetup, cat: RewardCat, date: LocalDate): Earn {
        val p = preset(card.preset)
        val base = p?.rates?.invoke(card.variant, card.choice?.let { c -> RewardCat.entries.firstOrNull { it.name == c } }, date)?.get(cat)
            ?: Earn(1.0)
        val rate = card.overrides[cat] ?: base.rate
        return Earn(rate * (1 + card.boost), if (card.overrides.containsKey(cat)) "Your rate" else base.note)
    }

    fun unit(card: CardSetup): String = preset(card.preset)?.unit ?: "x"
    fun isCash(card: CardSetup): Boolean = preset(card.preset)?.cash == true

    /** Value of one dollar spent, in percent: 3x points at 1.25¢ = 3.75%. */
    fun returnPct(card: CardSetup, cat: RewardCat, date: LocalDate): Double {
        val e = earn(card, cat, date)
        return if (isCash(card)) e.rate else e.rate * (card.pointCents ?: 1.0)
    }

    /** Best card first. Ties keep the order you added your cards. */
    fun rank(cards: List<CardSetup>, cat: RewardCat, date: LocalDate): List<CardPick> =
        cards.map { c ->
            val e = earn(c, cat, date)
            CardPick(c, e.rate, returnPct(c, cat, date), unit(c), e.note)
        }.sortedByDescending { it.returnPct }

    /**
     * spends: (account id, WhyUSpendMF category, amount, date) for purchases in the period. Purchases on accounts
     * that aren't in [cards] (debit, cash) earned nothing.
     */
    fun missed(cards: List<CardSetup>, spends: List<Spend>): List<MissedRewards> {
        val byId = cards.associateBy { it.accountId }
        return spends.groupBy { RewardCat.fromCategory(it.category) }.map { (cat, list) ->
            var earned = 0.0
            var best = 0.0
            val bestCount = HashMap<String, Int>()
            for (s in list) {
                earned += byId[s.accountId]?.let { s.amount * returnPct(it, cat, s.date) / 100 } ?: 0.0
                val top = rank(cards, cat, s.date).firstOrNull()
                if (top != null) {
                    best += s.amount * top.returnPct / 100
                    bestCount[top.card.name] = (bestCount[top.card.name] ?: 0) + 1
                }
            }
            MissedRewards(cat, list.sumOf { it.amount }, earned, maxOf(best, earned), bestCount.maxByOrNull { it.value }?.key)
        }.sortedByDescending { it.missed }
    }
}

data class Spend(val accountId: String, val category: String?, val amount: Double, val date: LocalDate)
