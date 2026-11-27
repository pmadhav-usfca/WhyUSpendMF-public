package com.whyuspendmf.app.core

/**
 * Turns Plaid's personal_finance_category into your categories, with your own
 * rules on top. Pure Kotlin (no Android), so it is unit tested on the JVM.
 */
/**
 * One rule. Conditions: matchType ("merchant" = exact merchant, "name_contains" = merchant or description
 * contains, "any" = no text condition, "pfc_detailed" = Plaid category), plus optional account and amount
 * range (absolute dollars). Actions: any of set category, rename, add tag, exclude from budget.
 */
data class Rule(
    val matchType: String,
    val pattern: String,
    val category: String?,
    val priority: Int = 100,
    val accountId: String? = null,
    val amountMin: Double? = null,
    val amountMax: Double? = null,
    val renameTo: String? = null,
    val tag: String? = null,
    val exclude: Boolean = false,
    val id: Long = 0,
)

/** What all matching rules decided for one transaction. */
data class RuleOutcome(val category: String?, val renameTo: String?, val tags: List<String>, val exclude: Boolean, val matched: Boolean)

object Rules {
    fun matches(r: Rule, merchant: String?, name: String?, pfcDetailed: String?, accountId: String?, amount: Double): Boolean {
        val m = merchant?.lowercase().orEmpty()
        val n = name?.lowercase().orEmpty()
        val p = r.pattern.lowercase().trim()
        val textOk = when (r.matchType) {
            "merchant" -> p.isNotEmpty() && (m == p || (m.isEmpty() && n == p))
            "name_contains" -> p.isNotEmpty() && (m.contains(p) || n.contains(p))
            "pfc_detailed" -> pfcDetailed == r.pattern
            "any" -> true
            else -> false
        }
        if (!textOk) return false
        if (r.accountId != null && r.accountId != accountId) return false
        val abs = kotlin.math.abs(amount)
        if (r.amountMin != null && abs < r.amountMin - 0.005) return false
        if (r.amountMax != null && abs > r.amountMax + 0.005) return false
        return true
    }

    /** Lowest priority number wins each action; tags from every matching rule are added. */
    fun apply(rules: List<Rule>, merchant: String?, name: String?, pfcDetailed: String?, accountId: String?, amount: Double): RuleOutcome {
        var category: String? = null
        var rename: String? = null
        var exclude = false
        val tags = LinkedHashSet<String>()
        var any = false
        for (r in rules.sortedWith(compareBy<Rule> { it.priority }.thenBy { it.id })) {
            if (!matches(r, merchant, name, pfcDetailed, accountId, amount)) continue
            any = true
            if (category == null && r.category != null) category = r.category
            if (rename == null && !r.renameTo.isNullOrBlank()) rename = r.renameTo.trim()
            r.tag?.trim()?.takeIf { it.isNotEmpty() }?.let { tags.add(it) }
            if (r.exclude) exclude = true
        }
        return RuleOutcome(category, rename, tags.toList(), exclude, any)
    }

    /** Plain-English summary for the Rules screen. */
    fun describe(r: Rule, accountName: String? = null, money: (Double) -> String = { "$" + "%,.2f".format(java.util.Locale.US, it) }): String {
        val cond = ArrayList<String>()
        when (r.matchType) {
            "merchant" -> cond.add("merchant is \"${r.pattern}\"")
            "name_contains" -> cond.add("description contains \"${r.pattern}\"")
            "pfc_detailed" -> cond.add("Plaid category is ${r.pattern}")
        }
        if (r.accountId != null) cond.add("account is ${accountName ?: "the chosen account"}")
        when {
            r.amountMin != null && r.amountMax != null -> cond.add("amount is ${money(r.amountMin)}–${money(r.amountMax)}")
            r.amountMin != null -> cond.add("amount is at least ${money(r.amountMin)}")
            r.amountMax != null -> cond.add("amount is at most ${money(r.amountMax)}")
        }
        val act = ArrayList<String>()
        r.category?.let { act.add("category $it") }
        r.renameTo?.takeIf { it.isNotBlank() }?.let { act.add("rename to \"$it\"") }
        r.tag?.takeIf { it.isNotBlank() }?.let { act.add("tag #$it") }
        if (r.exclude) act.add("exclude from budget")
        return "If " + (if (cond.isEmpty()) "any transaction" else cond.joinToString(" and ")) + " → " +
            (if (act.isEmpty()) "nothing" else act.joinToString(", "))
    }
}

data class TxnFacts(
    val merchant: String?,
    val name: String?,
    val pfcPrimary: String?,
    val pfcDetailed: String?,
    /** Plaid sign: positive = money out of the account. */
    val amount: Double,
)

/** kind: need | want | income | transfer | saving.  group: fixed | flexible | non_monthly (Flex budget). */
data class CategoryDef(val name: String, val kind: String, val group: String)

object Categorizer {
    val DEFAULT_CATEGORIES = listOf(
        CategoryDef("Rent & Housing", "need", "fixed"),
        CategoryDef("Utilities", "need", "fixed"),
        CategoryDef("Phone & Internet", "need", "fixed"),
        CategoryDef("Insurance", "need", "fixed"),
        CategoryDef("Subscriptions", "want", "fixed"),
        CategoryDef("Groceries", "need", "flexible"),
        CategoryDef("Restaurants", "want", "flexible"),
        CategoryDef("Coffee", "want", "flexible"),
        CategoryDef("Delivery", "want", "flexible"),
        CategoryDef("Gas & Transit", "need", "flexible"),
        CategoryDef("Rideshare", "want", "flexible"),
        CategoryDef("Shopping", "want", "flexible"),
        CategoryDef("Electronics", "want", "flexible"),
        CategoryDef("Personal Care", "want", "flexible"),
        CategoryDef("Fitness & Sports", "want", "flexible"),
        CategoryDef("Entertainment", "want", "flexible"),
        CategoryDef("Medical", "need", "flexible"),
        CategoryDef("Pets", "want", "flexible"),
        CategoryDef("Fees & Interest", "need", "flexible"),
        CategoryDef("Other", "want", "flexible"),
        CategoryDef("Travel", "want", "non_monthly"),
        CategoryDef("Gifts & Donations", "want", "non_monthly"),
        CategoryDef("Education", "need", "non_monthly"),
        CategoryDef("Taxes", "need", "non_monthly"),
        CategoryDef("Government", "need", "non_monthly"),
        CategoryDef("Home Improvement", "want", "non_monthly"),
        CategoryDef("Income", "income", "none"),
        CategoryDef("Interest Income", "income", "none"),
        CategoryDef("Refunds", "income", "none"),
        CategoryDef("Transfer", "transfer", "none"),
        CategoryDef("Card Payment", "transfer", "none"),
        CategoryDef("Investing", "saving", "none"),
    )

    val TRANSFER_CATEGORIES = setOf("Transfer", "Card Payment", "Investing")

    private val DETAILED = mapOf(
        "FOOD_AND_DRINK_GROCERIES" to "Groceries",
        "FOOD_AND_DRINK_COFFEE" to "Coffee",
        "FOOD_AND_DRINK_FAST_FOOD" to "Restaurants",
        "FOOD_AND_DRINK_RESTAURANT" to "Restaurants",
        "GENERAL_SERVICES_INSURANCE" to "Insurance",
        "GENERAL_SERVICES_EDUCATION" to "Education",
        "GENERAL_MERCHANDISE_ELECTRONICS" to "Electronics",
        "GENERAL_MERCHANDISE_ONLINE_MARKETPLACES" to "Shopping",
        "RENT_AND_UTILITIES_RENT" to "Rent & Housing",
        "RENT_AND_UTILITIES_TELEPHONE" to "Phone & Internet",
        "RENT_AND_UTILITIES_INTERNET_AND_CABLE" to "Phone & Internet",
        "TRANSPORTATION_TAXIS_AND_RIDE_SHARES" to "Rideshare",
        "TRANSPORTATION_GAS" to "Gas & Transit",
        "TRANSPORTATION_PUBLIC_TRANSIT" to "Gas & Transit",
        "PERSONAL_CARE_GYMS_AND_FITNESS_CENTERS" to "Fitness & Sports",
        "ENTERTAINMENT_TV_AND_MOVIES" to "Subscriptions",
        "ENTERTAINMENT_MUSIC_AND_AUDIO" to "Subscriptions",
        "INCOME_INTEREST_EARNED" to "Interest Income",
        "LOAN_PAYMENTS_CREDIT_CARD_PAYMENT" to "Card Payment",
        "TRANSFER_IN_INVESTMENT_AND_RETIREMENT_FUNDS" to "Investing",
        "TRANSFER_OUT_INVESTMENT_AND_RETIREMENT_FUNDS" to "Investing",
        "BANK_FEES_INTEREST_CHARGE" to "Fees & Interest",
        "GOVERNMENT_AND_NON_PROFIT_TAX_PAYMENT" to "Taxes",
        "GOVERNMENT_AND_NON_PROFIT_DONATIONS" to "Gifts & Donations",
        "GENERAL_MERCHANDISE_GIFTS_AND_NOVELTIES" to "Gifts & Donations",
    )

    private val PRIMARY = mapOf(
        "INCOME" to "Income",
        "TRANSFER_IN" to "Transfer",
        "TRANSFER_OUT" to "Transfer",
        "LOAN_PAYMENTS" to "Card Payment",
        "BANK_FEES" to "Fees & Interest",
        "ENTERTAINMENT" to "Entertainment",
        "FOOD_AND_DRINK" to "Restaurants",
        "GENERAL_MERCHANDISE" to "Shopping",
        "HOME_IMPROVEMENT" to "Home Improvement",
        "MEDICAL" to "Medical",
        "PERSONAL_CARE" to "Personal Care",
        "GENERAL_SERVICES" to "Other",
        "GOVERNMENT_AND_NON_PROFIT" to "Government",
        "TRANSPORTATION" to "Gas & Transit",
        "TRAVEL" to "Travel",
        "RENT_AND_UTILITIES" to "Utilities",
    )

    fun categorize(t: TxnFacts, rules: List<Rule>, accountId: String? = null): String {
        Rules.apply(rules.filter { it.category != null }, t.merchant, t.name, t.pfcDetailed, accountId, t.amount).category?.let { return it }
        return byPlaid(t)
    }

    /** Plaid's category mapped to ours, ignoring rules. */
    fun byPlaid(t: TxnFacts): String {
        DETAILED[t.pfcDetailed]?.let { return it }
        if (t.amount < 0 && PRIMARY[t.pfcPrimary] == null) return "Refunds"
        return PRIMARY[t.pfcPrimary] ?: "Other"
    }

    /** Merchant key used for rules and recurring detection: Plaid's merchant name, else the description without digits. */
    fun merchantKey(merchant: String?, name: String?): String {
        val m = merchant?.trim()
        if (!m.isNullOrEmpty()) return m.lowercase()
        return (name ?: "").lowercase()
            .replace(Regex("[0-9#*]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
