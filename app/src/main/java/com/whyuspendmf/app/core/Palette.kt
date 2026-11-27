package com.whyuspendmf.app.core

import kotlin.math.abs

/**
 * Colors for categories and accounts, stored as ARGB (0xFFRRGGBB). Mid-tone shades so a dot, a chip tint
 * or a filled circle reads on both the light and the dark theme.
 */
object Palette {
    data class Swatch(val name: String, val argb: Long)

    val SWATCHES = listOf(
        Swatch("Red", 0xFFE53935), Swatch("Pink", 0xFFD81B60), Swatch("Purple", 0xFF8E24AA),
        Swatch("Violet", 0xFF5E35B1), Swatch("Indigo", 0xFF3949AB), Swatch("Blue", 0xFF1E88E5),
        Swatch("Sky", 0xFF039BE5), Swatch("Cyan", 0xFF00ACC1), Swatch("Teal", 0xFF00897B),
        Swatch("Green", 0xFF43A047), Swatch("Lime green", 0xFF7CB342), Swatch("Olive", 0xFFAFB42B),
        Swatch("Amber", 0xFFFFA000), Swatch("Orange", 0xFFFB8C00), Swatch("Tangerine", 0xFFF4511E),
        Swatch("Brown", 0xFF6D4C41), Swatch("Slate", 0xFF546E7A), Swatch("Mocha", 0xFF8D6E63),
        Swatch("Rose", 0xFFEC407A), Swatch("Navy", 0xFF283593), Swatch("Grey", 0xFF757575),
        Swatch("Berry", 0xFFAD1457), Swatch("Plum", 0xFF6A1B9A), Swatch("Charcoal", 0xFF37474F),
        Swatch("Moss", 0xFF827717), Swatch("Forest", 0xFF2E7D32), Swatch("Pine", 0xFF00695C),
    )
    val COLORS: List<Long> = SWATCHES.map { it.argb }
    private fun c(name: String): Long = SWATCHES.first { it.name == name }.argb

    /** Built-in categories get a fixed color, picked so the everyday spending ones differ from each other. */
    val CATEGORY_DEFAULTS: Map<String, Long> = mapOf(
        "Rent & Housing" to c("Brown"), "Utilities" to c("Amber"), "Phone & Internet" to c("Indigo"),
        "Insurance" to c("Slate"), "Subscriptions" to c("Violet"), "Groceries" to c("Green"),
        "Restaurants" to c("Tangerine"), "Coffee" to c("Mocha"), "Delivery" to c("Orange"),
        "Gas & Transit" to c("Blue"), "Rideshare" to c("Cyan"), "Shopping" to c("Pink"),
        "Electronics" to c("Sky"), "Personal Care" to c("Rose"), "Fitness & Sports" to c("Lime green"),
        "Entertainment" to c("Purple"), "Medical" to c("Teal"), "Pets" to c("Olive"),
        "Fees & Interest" to c("Red"), "Other" to c("Grey"), "Travel" to c("Navy"),
        "Gifts & Donations" to c("Berry"), "Education" to c("Plum"), "Taxes" to c("Charcoal"),
        "Government" to c("Charcoal"), "Home Improvement" to c("Moss"), "Income" to c("Forest"),
        "Interest Income" to c("Forest"), "Refunds" to c("Lime green"), "Transfer" to c("Grey"),
        "Card Payment" to c("Grey"), "Investing" to c("Pine"),
    )

    /** Order new accounts take colors in: neighbours look clearly different. */
    private val ACCOUNT_ORDER: List<Long> = listOf(
        "Blue", "Tangerine", "Green", "Purple", "Cyan", "Red", "Amber", "Indigo", "Teal", "Pink", "Brown",
        "Lime green", "Violet", "Sky", "Orange", "Slate", "Berry", "Navy", "Olive", "Plum", "Pine", "Mocha",
        "Rose", "Moss", "Forest", "Charcoal", "Grey",
    ).map { c(it) }

    /** Order new categories take colors in (greys last: they read as "no color"). */
    private val CATEGORY_ORDER: List<Long> = ACCOUNT_ORDER

    fun isKnown(argb: Long?): Boolean = argb != null && argb in COLORS

    /** The color a category shows: your choice, else its built-in color, else one derived from its name. */
    fun category(name: String?, stored: Long?): Long {
        if (stored != null) return stored
        val n = name ?: "Uncategorized"
        return CATEGORY_DEFAULTS[n] ?: CATEGORY_ORDER[abs(n.lowercase().hashCode() % CATEGORY_ORDER.size)]
    }

    /** Fallback for an account that has no color yet (normally every account is given one on first sight). */
    fun account(id: String, stored: Long?): Long = stored ?: ACCOUNT_ORDER[abs(id.hashCode() % ACCOUNT_ORDER.size)]

    /** Least-used color, earlier in the order on a tie, so the first accounts all differ. */
    fun nextAccount(used: Collection<Long>): Long = leastUsed(ACCOUNT_ORDER, used)
    fun nextCategory(used: Collection<Long>): Long = leastUsed(CATEGORY_ORDER, used)

    private fun leastUsed(order: List<Long>, used: Collection<Long>): Long {
        val counts = used.groupingBy { it }.eachCount()
        return order.minBy { counts[it] ?: 0 }        // minBy keeps the first of equal counts
    }

    /** Relative luminance (sRGB), 0 = black … 1 = white. Decides white or black text on a filled circle. */
    fun luminance(argb: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    /** Black text where it contrasts better than white (crossover ≈ 0.179). */
    fun darkText(argb: Long): Boolean = luminance(argb) > 0.179
}
