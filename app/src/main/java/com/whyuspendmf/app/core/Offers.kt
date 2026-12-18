package com.whyuspendmf.app.core

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/**
 * A card-linked offer (Chase Offers, Capital One Offers, BofA deals…): "Disney+ 15% cash back on Sapphire".
 * Banks don't share these through Plaid, so they come from you: typed in, or read from a screenshot of the offers page.
 */
data class CardOffer(
    val id: Long = 0,
    val accountId: String,
    val merchant: String,
    val reward: String,                 // as the bank words it: "15% cash back", "$20 cash back"
    val percent: Double? = null,        // 15.0 for 15%
    val fixed: Double? = null,          // 20.0 for $20
    val minSpend: Double? = null,
    val maxBack: Double? = null,
    val expires: LocalDate? = null,
    val added: Boolean = false,         // "added to card" in the bank's app (Chase's ⊕)
    val note: String? = null,
)

/** One line of text found in a screenshot, with its position (pixels). */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

object Offers {
    private val REWARD = Regex(
        """(?i)(\$\s?\d[\d,]*(?:\.\d+)?|\d+(?:\.\d+)?\s?%)\s*(?:cash\s?back|back|off|statement credit|in (?:cash|points|rewards)|bonus)""",
    )

    /** True when a line reads like a reward ("5% cash back", "$20 back"). */
    fun isReward(text: String): Boolean = REWARD.containsMatchIn(text)

    /** (percent, fixed) from the reward wording: "15% cash back" → (15, null), "$20 cash back" → (null, 20). */
    fun parseReward(text: String): Pair<Double?, Double?> {
        val m = REWARD.find(text) ?: return null to null
        val v = m.groupValues[1].replace("$", "").replace(",", "").replace("%", "").trim().toDoubleOrNull()
        return if (m.groupValues[1].contains('%')) v to null else null to v
    }

    /** Merchant names compared loosely: "Disney+", "DISNEY PLUS", "disneyplus.com" all match. */
    fun key(name: String): String = name.lowercase()
        .replace("+", " plus ")
        .replace(Regex("""\.(com|net|org|co)\b"""), "")
        .replace(Regex("""^the\s+"""), "")
        .replace(Regex("[^a-z0-9]"), "")

    fun matches(offerMerchant: String, merchant: String?): Boolean {
        val a = key(offerMerchant)
        val b = key(merchant ?: return false)
        if (a.length < 3 || b.length < 3) return a.isNotEmpty() && a == b
        return a == b || b.contains(a) || (a.contains(b) && b.length >= 5)
    }

    fun active(o: CardOffer, today: LocalDate): Boolean = o.expires == null || !o.expires.isBefore(today)

    /** Cash back for a purchase of [amount] (dollars), following the minimum spend and cap. */
    fun estimate(o: CardOffer, amount: Double): Double {
        if (o.minSpend != null && amount < o.minSpend) return 0.0
        val v = when {
            o.percent != null -> amount * o.percent / 100.0
            o.fixed != null -> o.fixed
            else -> 0.0
        }
        return if (o.maxBack != null) min(v, o.maxBack) else v
    }

    /** Active offers for a merchant, best first (by what a $50 purchase would earn). */
    fun forMerchant(offers: List<CardOffer>, merchant: String?, today: LocalDate): List<CardOffer> =
        offers.filter { active(it, today) && matches(it.merchant, merchant) }.sortedByDescending { estimate(it, 50.0) }

    private val JUNK = Regex(
        """(?i)^(all offers|shopping|groceries|home.*|travel|dining|entertainment|sort and filter|\d+ results?|offers?|chase offers|capital one offers|bankamerideals|amex offers|\d{1,2}:\d{2}.*|new|expiring soon|added|.{0,2})$""",
    )

    /**
     * Offers on a screenshot of a bank's offers page. Each reward line ("15% cash back") belongs to the merchant name
     * printed just above it in the same column, which is how Chase, Capital One and Amex lay out their offer tiles.
     */
    fun fromScreenshot(lines: List<OcrLine>): List<Pair<String, String>> {
        val clean = lines.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        val out = LinkedHashMap<String, Pair<String, String>>()
        for (r in clean.filter { isReward(it.text) }) {
            val above = clean.filter { l ->
                l !== r && l.bottom <= r.top + (r.bottom - r.top) / 2 &&
                    overlap(l, r) > 0.3 * min(l.right - l.left, r.right - r.left) &&
                    !isReward(l.text) && !JUNK.matches(l.text)
            }.maxByOrNull { it.bottom } ?: continue
            if (r.top - above.bottom > 3 * max(r.bottom - r.top, 1)) continue      // too far: not the same tile
            val merchant = above.text.trimEnd('.', ':', '·').trim()
            val reward = REWARD.find(r.text)!!.value.trim()
            out.putIfAbsent(key(merchant), merchant to reward)
        }
        return out.values.toList()
    }

    private fun overlap(a: OcrLine, b: OcrLine) = max(0, min(a.right, b.right) - max(a.left, b.left))
}
