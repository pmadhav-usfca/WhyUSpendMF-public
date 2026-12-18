package com.whyuspendmf.app.data

import com.whyuspendmf.app.core.Palette
import com.whyuspendmf.app.core.Budgets
import com.whyuspendmf.app.core.CardOffer
import com.whyuspendmf.app.core.CardSetup
import com.whyuspendmf.app.core.CategoryBudget
import com.whyuspendmf.app.core.FlexSummary
import com.whyuspendmf.app.core.GoalProgress
import com.whyuspendmf.app.core.HoldingSnap
import com.whyuspendmf.app.core.InvPoint
import com.whyuspendmf.app.core.Offers
import com.whyuspendmf.app.core.Planning
import com.whyuspendmf.app.core.RewardCat
import com.whyuspendmf.app.core.Rewards
import com.whyuspendmf.app.core.Rollover
import com.whyuspendmf.app.core.Rule
import com.whyuspendmf.app.core.Spend
import com.whyuspendmf.app.core.SpendTxn
import java.time.LocalDate
import java.time.YearMonth

// --- What the screens show ------------------------------------------------------------
data class Summary(
    val netWorth: Double, val assets: Double, val liabilities: Double,
    val cash: Double, val credit: Double, val investments: Double, val loans: Double, val otherAssets: Double,
    val itemsUsed: Int, val itemCap: Int, val unreadAlerts: Int, val lastSync: String?,
    val environment: String, val hasKeys: Boolean,
)

data class AccountUi(
    val id: String, val institution: String, val name: String, val mask: String?, val type: String, val subtype: String?,
    val current: Double?, val available: Double?, val limit: Double?, val connectionOk: Boolean, val manual: Boolean,
    val statementBalance: Double?, val minimumPayment: Double?, val dueDate: String?, val lastPaymentDate: String?, val apr: Double?,
    val color: Long = Palette.account(id, null), val customColor: Boolean = false, val nickname: String? = null,
) {
    /** What the app calls this account: your nickname, else the bank's name. (Accounts and Connections show the real name.) */
    val label: String get() = nickname?.trim()?.takeIf { it.isNotEmpty() } ?: name
    val utilization: Double? get() = if (type == "credit" && limit != null && limit > 0 && current != null) current / limit else null
}

/** amount uses display sign: negative = money out, positive = money in. */
data class TxnUi(
    val id: String, val date: String, val amount: Double, val name: String, val merchant: String?, val category: String?,
    val pending: Boolean, val isTransfer: Boolean, val accountName: String, val mask: String?, val institution: String,
    val notes: String?, val accountId: String = "", val displayName: String? = null, val tags: List<String> = emptyList(),
    val excluded: Boolean = false, val accountColor: Long = Palette.account(accountId, null),
    val categoryColor: Long = Palette.category(category, null),
) {
    val title: String get() = displayName ?: merchant ?: name
}

/** Activity search. Amounts are absolute dollars; dates are inclusive yyyy-MM-dd. */
data class TxnFilter(
    val query: String = "", val from: String? = null, val to: String? = null,
    val minAmount: Double? = null, val maxAmount: Double? = null,
    val accountId: String? = null, val category: String? = null, val tag: String? = null,
    val excludedOnly: Boolean = false,
) {
    val active: Boolean get() = from != null || to != null || minAmount != null || maxAmount != null ||
        accountId != null || category != null || tag != null || excludedOnly
}

data class TagUi(val name: String, val count: Int, val spent: Double)
data class CategoryStat(val name: String, val spent: Double, val count: Int)
data class InvAccount(val id: String, val name: String, val institution: String, val points: List<InvPoint>)
data class WidgetData(val month: YearMonth, val spent: Double, val budget: Double, val top: List<Pair<String, Double>>,
                      val colors: Map<String, Long> = emptyMap())

data class HoldingUi(
    val accountId: String, val securityId: String, val accountName: String, val institution: String, val name: String,
    val ticker: String?, val type: String?, val quantity: Double?, val price: Double?, val value: Double?, val costBasis: Double?,
)

data class SecurityInfo(val name: String, val ticker: String?, val type: String?)

data class ConnectionUi(
    val id: String, val institution: String, val mode: String, val status: String, val errorCode: String?,
    val lastSync: String?, val accounts: Int, val products: Set<String> = emptySet(),
) {
    val needsRelink: Boolean get() = status != "ok"
    val hasInvestments: Boolean get() = "investments" in products || (products.isEmpty() && mode == "investments")
    /** What Plaid pulls for this login, in words. */
    val pulls: String get() = buildList {
        if ("transactions" in products || (products.isEmpty() && mode != "investments")) add("transactions")
        if (hasInvestments) add("holdings")
        if ("liabilities" in products) add("card bills")
    }.joinToString(" + ")
}

data class AlertUi(val id: Long, val kind: String, val message: String, val createdAt: String, val read: Boolean)
data class CategoryUi(val name: String, val kind: String, val group: String, val budget: Double,
                      val rollover: Boolean = false, val rolloverStart: String? = null, val rolloverBalance: Double = 0.0,
                      val custom: Boolean = false, val color: Long = Palette.category(name, null),
                      val customColor: Boolean = false)
data class BudgetMonth(val month: YearMonth, val rows: List<CategoryBudget>, val flex: FlexSummary, val income: Double, val spent: Double)
data class GoalUi(val id: Long, val name: String, val target: Double, val targetDate: String?, val accountIds: List<String>, val progress: GoalProgress)
data class RecurringUi(val id: String, val name: String, val cadence: String, val amount: Double, val varies: Boolean,
                       val nextDate: String, val category: String?, val hidden: Boolean)
data class MonthFlow(val month: String, val income: Double, val spending: Double)
data class Point(val date: String, val value: Double)

/** All reads and edits the UI needs. Plain SQL over the encrypted database. */
class Repo(private val db: Db) {

    fun summary(engine: SyncEngine): Summary {
        val by = db.rows("SELECT type, COALESCE(SUM(current), 0) AS total FROM accounts WHERE hidden = 0 GROUP BY type")
            .associate { (it.s("type") ?: "other") to (it.d("total") ?: 0.0) }
        val cash = by["depository"] ?: 0.0
        val credit = by["credit"] ?: 0.0
        val inv = (by["investment"] ?: 0.0) + (by["brokerage"] ?: 0.0)
        val loans = by["loan"] ?: 0.0
        val other = by["other"] ?: 0.0
        val env = db.setting("plaid_env") ?: "sandbox"
        return Summary(
            cash + inv + other - credit - loans, cash + inv + other, credit + loans, cash, credit, inv, loans, other,
            engine.itemsUsed, engine.itemCap, db.one("SELECT COUNT(*) AS n FROM alerts WHERE read = 0")?.i("n") ?: 0,
            db.setting("last_sync_at"), env, PlaidApi.fromSettings(db) != null,
        )
    }

    fun accounts(): List<AccountUi> = ensureAccountColors().let { db.rows(
        "SELECT a.*, COALESCE(i.institution_name, 'Manual') AS institution, COALESCE(i.status, 'ok') AS item_status, " +
            "c.last_statement_balance, c.minimum_payment, c.next_payment_due_date, c.last_payment_date, c.purchase_apr " +
            "FROM accounts a LEFT JOIN items i ON i.id = a.item_id LEFT JOIN card_details c ON c.account_id = a.id " +
            "WHERE a.hidden = 0 ORDER BY a.type, institution, a.name").map {
        AccountUi(it.s("id")!!, it.s("institution") ?: "", it.s("name") ?: "Account", it.s("mask"), it.s("type") ?: "other",
            it.s("subtype"), it.d("current"), it.d("available"), it.d("credit_limit"), it.s("item_status") == "ok", it.b("manual"),
            it.d("last_statement_balance"), it.d("minimum_payment"), it.s("next_payment_due_date"), it.s("last_payment_date"),
            it.d("purchase_apr"), Palette.account(it.s("id")!!, it.l("color")), it.l("color") != null, it.s("nickname"))
    } }

    /**
     * Gives every account without a color the least-used one, oldest connection first, so your cards
     * and accounts all look different from day one. Stored, so a color never changes unless you change it.
     */
    fun ensureAccountColors() {
        val rows = db.rows("SELECT a.id, a.color FROM accounts a LEFT JOIN items i ON i.id = a.item_id " +
            "ORDER BY COALESCE(i.created_at, a.updated_at, ''), a.type, a.name, a.id")
        if (rows.none { it.l("color") == null }) return
        val used = rows.mapNotNull { it.l("color") }.toMutableList()
        db.tx {
            for (r in rows) if (r.l("color") == null) {
                val c = Palette.nextAccount(used)
                db.exec("UPDATE accounts SET color = ? WHERE id = ?", c, r.s("id"))
                used += c
            }
        }
    }

    /** null = automatic. */
    fun setAccountColor(id: String, color: Long?) {
        db.exec("UPDATE accounts SET color = ? WHERE id = ?", color, id)
        if (color == null) ensureAccountColors()
    }

    /** Nickname (null or blank = the bank's name) and, when [colorChanged], the color (null = automatic). */
    fun editAccount(id: String, nickname: String?, colorChanged: Boolean, color: Long?) {
        db.exec("UPDATE accounts SET nickname = ? WHERE id = ?", nickname?.trim()?.takeIf { it.isNotEmpty() }, id)
        if (colorChanged) setAccountColor(id, color)
    }

    fun setCategoryColor(name: String, color: Long?) = db.exec("UPDATE categories SET color = ? WHERE name = ?", color, name)

    fun transactions(query: String = "", limit: Int = 300, category: String? = null, month: String? = null): List<TxnUi> =
        transactions(TxnFilter(query = query, category = category), limit, month)

    fun transactions(f: TxnFilter, limit: Int = 500, month: String? = null): List<TxnUi> {
        val where = ArrayList<String>()
        val args = ArrayList<Any?>()
        if (f.query.isNotBlank()) {
            where.add("(t.name LIKE ? OR t.merchant_name LIKE ? OR t.display_name LIKE ? OR t.notes LIKE ?)")
            repeat(4) { args.add("%${f.query.trim()}%") }
        }
        f.category?.let { where.add("t.category = ?"); args.add(it) }
        month?.let { where.add("substr(t.date, 1, 7) = ?"); args.add(it) }
        f.from?.let { where.add("t.date >= ?"); args.add(it) }
        f.to?.let { where.add("t.date <= ?"); args.add(it) }
        f.minAmount?.let { where.add("abs(t.amount) >= ?"); args.add(it - 0.005) }
        f.maxAmount?.let { where.add("abs(t.amount) <= ?"); args.add(it + 0.005) }
        f.accountId?.let { where.add("t.account_id = ?"); args.add(it) }
        f.tag?.let { where.add("EXISTS (SELECT 1 FROM transaction_tags x WHERE x.transaction_id = t.id AND x.tag = ?)"); args.add(it) }
        if (f.excludedOnly) where.add("t.excluded = 1")
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        args.add(limit)
        return db.rows(
            "SELECT t.*, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS account_name, a.mask, a.color AS account_color, cat.color AS category_color, " +
                "COALESCE(i.institution_name, 'Manual') AS institution, " +
                "(SELECT group_concat(tag, '|') FROM transaction_tags x WHERE x.transaction_id = t.id) AS tag_list " +
                "FROM transactions t JOIN accounts a ON a.id = t.account_id LEFT JOIN items i ON i.id = a.item_id " +
                "LEFT JOIN categories cat ON cat.name = t.category $clause " +
                "ORDER BY t.date DESC, t.id LIMIT ?", *args.toTypedArray()).map {
            TxnUi(it.s("id")!!, it.s("date")!!, -(it.d("amount") ?: 0.0), it.s("name") ?: "", it.s("merchant_name"),
                it.s("category"), it.b("pending"), it.b("is_transfer"), it.s("account_name") ?: "", it.s("mask"),
                it.s("institution") ?: "", it.s("notes"), it.s("account_id") ?: "", it.s("display_name"),
                it.s("tag_list")?.split('|')?.filter { t -> t.isNotBlank() }?.sorted() ?: emptyList(), it.b("excluded"),
                Palette.account(it.s("account_id") ?: "", it.l("account_color")), Palette.category(it.s("category"), it.l("category_color")))
        }
    }

    /** Everything you can change on one transaction. makeRule: future charges from this merchant get the same category. */
    fun editTransaction(id: String, category: String, makeRule: Boolean, note: String?, displayName: String?,
                        tags: List<String>, excluded: Boolean) = db.tx {
        setCategory(id, category, makeRule, note)
        db.exec("UPDATE transactions SET display_name = ?, excluded = ? WHERE id = ?", displayName?.trim()?.ifBlank { null },
            if (excluded) 1 else 0, id)
        db.exec("DELETE FROM transaction_tags WHERE transaction_id = ?", id)
        for (t in tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }) {
            db.exec("INSERT OR IGNORE INTO tags(name) VALUES (?)", t)
            db.exec("INSERT OR IGNORE INTO transaction_tags(transaction_id, tag) VALUES (?, ?)", id, t)
        }
        db.exec("DELETE FROM tags WHERE name NOT IN (SELECT tag FROM transaction_tags) AND name NOT IN (SELECT tag FROM rules WHERE tag IS NOT NULL)")
    }

    fun setCategory(txnId: String, category: String, makeRule: Boolean, note: String?) = db.tx {
        val kind = db.one("SELECT kind FROM categories WHERE name = ?", category)?.s("kind")
            ?: throw IllegalArgumentException("Unknown category")
        val transfer = if (kind == "transfer" || kind == "saving") 1 else 0
        db.exec("UPDATE transactions SET category = ?, category_locked = 1, is_transfer = ?, notes = ? WHERE id = ?",
            category, transfer, note?.ifBlank { null }, txnId)
        if (transfer == 0) db.exec("UPDATE transactions SET transfer_pair_id = NULL WHERE id = ? OR transfer_pair_id = ?", txnId, txnId)
        val merchant = db.one("SELECT merchant_name FROM transactions WHERE id = ?", txnId)?.s("merchant_name")
        if (makeRule && merchant != null) {
            // Replace an earlier simple merchant → category rule; richer rules you built stay.
            db.exec("DELETE FROM rules WHERE match_type = 'merchant' AND pattern = ? AND account_id IS NULL AND amount_min IS NULL " +
                "AND amount_max IS NULL AND rename_to IS NULL AND tag IS NULL AND exclude = 0", merchant.lowercase())
            db.exec("INSERT INTO rules(match_type, pattern, category, priority) VALUES ('merchant', ?, ?, 10)", merchant.lowercase(), category)
            db.exec("UPDATE transactions SET category = ?, is_transfer = ? WHERE lower(merchant_name) = ? AND category_locked = 0",
                category, transfer, merchant.lowercase())
        }
    }

    // --- Rules ---------------------------------------------------------------------------
    fun rules(): List<Rule> = db.rows("SELECT * FROM rules ORDER BY priority, id").map { ruleOf(it) }

    fun addRule(r: Rule): Long {
        r.tag?.trim()?.takeIf { it.isNotEmpty() }?.let { db.exec("INSERT OR IGNORE INTO tags(name) VALUES (?)", it) }
        db.exec("INSERT INTO rules(match_type, pattern, account_id, amount_min, amount_max, category, rename_to, tag, exclude, priority) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?)", r.matchType, r.pattern.trim().lowercase(), r.accountId, r.amountMin, r.amountMax, r.category,
            r.renameTo?.trim()?.ifBlank { null }, r.tag?.trim()?.removePrefix("#")?.ifBlank { null }, if (r.exclude) 1 else 0, r.priority)
        return db.one("SELECT last_insert_rowid() AS id")?.l("id") ?: 0
    }

    fun deleteRule(id: Long) = db.exec("DELETE FROM rules WHERE id = ?", id)

    // --- Tags ----------------------------------------------------------------------------
    /** Every tag with how many transactions carry it and their net spending (refunds subtract). */
    fun tags(): List<TagUi> = db.rows(
        "SELECT g.name, COUNT(t.id) AS n, COALESCE(SUM(t.amount), 0) AS spent FROM tags g " +
            "LEFT JOIN transaction_tags x ON x.tag = g.name LEFT JOIN transactions t ON t.id = x.transaction_id " +
            "GROUP BY g.name ORDER BY spent DESC").map { TagUi(it.s("name")!!, it.i("n"), it.d("spent") ?: 0.0) }

    fun categories(): List<CategoryUi> = db.rows("SELECT * FROM categories WHERE hidden = 0 ORDER BY name").map {
        CategoryUi(it.s("name")!!, it.s("kind")!!, it.s("budget_group") ?: "flexible", it.d("monthly_budget") ?: 0.0,
            it.b("rollover"), it.s("rollover_start"), it.d("rollover_balance") ?: 0.0, it.b("custom"),
            Palette.category(it.s("name"), it.l("color")), it.l("color") != null)
    }

    fun addCategory(name: String, kind: String, group: String) {
        val n = name.trim()
        require(n.isNotEmpty()) { "Give the category a name." }
        if (db.one("SELECT name FROM categories WHERE lower(name) = lower(?)", n) != null) {
            db.exec("UPDATE categories SET hidden = 0 WHERE lower(name) = lower(?)", n)     // bring back a hidden one
            return
        }
        // A new category takes the least-used color so it stands apart from the ones you already see.
        val used = db.rows("SELECT name, color FROM categories WHERE hidden = 0").map { Palette.category(it.s("name"), it.l("color")) }
        db.exec("INSERT INTO categories(name, kind, budget_group, custom, color) VALUES (?, ?, ?, 1, ?)", n, kind,
            if (kind == "income" || kind == "transfer") "none" else group, Palette.nextCategory(used))
    }

    /** Rules follow automatically (ON UPDATE CASCADE); transactions and recurring items are updated here. */
    fun renameCategory(old: String, new: String) = db.tx {
        val n = new.trim()
        require(n.isNotEmpty()) { "Give the category a name." }
        if (n == old) return@tx
        if (db.one("SELECT name FROM categories WHERE lower(name) = lower(?) AND name != ?", n, old) != null) {
            throw IllegalArgumentException("There's already a category called $n.")
        }
        db.exec("UPDATE categories SET name = ? WHERE name = ?", n, old)
        db.exec("UPDATE transactions SET category = ? WHERE category = ?", n, old)
        db.exec("UPDATE recurring SET category = ? WHERE category = ?", n, old)
    }

    /** Your own categories are deleted (their transactions move to Other); built-in ones are hidden. */
    fun deleteCategory(name: String) = db.tx {
        val custom = db.one("SELECT custom FROM categories WHERE name = ?", name)?.b("custom") ?: return@tx
        if (custom) {
            db.exec("UPDATE transactions SET category = 'Other' WHERE category = ?", name)
            db.exec("UPDATE recurring SET category = 'Other' WHERE category = ?", name)
            db.exec("DELETE FROM categories WHERE name = ?", name)
        } else {
            db.exec("UPDATE categories SET hidden = 1, monthly_budget = 0 WHERE name = ?", name)
        }
    }

    fun setBudget(category: String, amount: Double, group: String) =
        db.exec("UPDATE categories SET monthly_budget = ?, budget_group = ? WHERE name = ?", amount, group, category)

    /** start: first month that counts (yyyy-MM). startBalance: money already set aside before then. */
    fun setRollover(category: String, on: Boolean, start: String?, startBalance: Double) =
        db.exec("UPDATE categories SET rollover = ?, rollover_start = ?, rollover_balance = ? WHERE name = ?",
            if (on) 1 else 0, if (on) (start ?: YearMonth.now().toString()) else null, if (on) startBalance else 0.0, category)

    fun categoryStats(month: YearMonth): List<CategoryStat> = db.rows(
        "SELECT category, SUM(amount) AS spent, COUNT(*) AS n FROM transactions WHERE substr(date, 1, 7) = ? AND pending = 0 " +
            "AND excluded = 0 GROUP BY category", month.toString()).map { CategoryStat(it.s("category") ?: "Other", it.d("spent") ?: 0.0, it.i("n")) }

    fun budgetMonth(month: YearMonth): BudgetMonth {
        val m = month.toString()
        val spent = db.rows("SELECT category, SUM(amount) AS total FROM transactions WHERE substr(date, 1, 7) = ? " +
            "AND is_transfer = 0 AND pending = 0 AND excluded = 0 GROUP BY category", m).associate { (it.s("category") ?: "Other") to (it.d("total") ?: 0.0) }
        val cats = categories().filter { it.kind == "need" || it.kind == "want" }
        // Rollover: what each category left unspent (or overspent) in earlier months since rollover was turned on.
        val rolling = cats.filter { it.rollover && it.rolloverStart != null }
        val history: Map<String, Map<YearMonth, Double>> = if (rolling.isEmpty()) emptyMap() else {
            val earliest = rolling.mapNotNull { it.rolloverStart }.min()
            db.rows("SELECT category, substr(date, 1, 7) AS m, SUM(amount) AS total FROM transactions WHERE substr(date, 1, 7) >= ? " +
                "AND substr(date, 1, 7) < ? AND is_transfer = 0 AND pending = 0 AND excluded = 0 GROUP BY category, m", earliest, m)
                .groupBy { it.s("category") ?: "Other" }
                .mapValues { (_, rs) -> rs.associate { YearMonth.parse(it.s("m")) to (it.d("total") ?: 0.0).coerceAtLeast(0.0) } }
        }
        val rows = cats.map {
            val carry = if (it.rollover) Rollover.carryInto(month, it.rolloverStart?.let { s -> runCatching { YearMonth.parse(s) }.getOrNull() },
                it.rolloverBalance, it.budget, history[it.name] ?: emptyMap()) else 0.0
            CategoryBudget(it.name, it.group, it.budget, (spent[it.name] ?: 0.0).coerceAtLeast(0.0), carry, it.rollover)
        }
            .filter { it.budget > 0 || it.spent > 0 || it.rolloverOn }
            .sortedWith(compareBy<CategoryBudget> { it.group }.thenByDescending { it.spent })
        val incomeNames = db.rows("SELECT name FROM categories WHERE kind = 'income'").mapNotNull { it.s("name") }.toSet()
        val income = -spent.filterKeys { it in incomeNames }.values.sum()
        val expected = db.setting("expected_monthly_income")?.toDoubleOrNull() ?: averageIncome(3)
        return BudgetMonth(month, rows, Budgets.flex(expected, rows), income, rows.sumOf { it.spent })
    }

    fun averageIncome(months: Int): Double {
        val flows = cashFlow(months + 1).dropLast(1)    // full months only
        return if (flows.isEmpty()) 0.0 else flows.map { it.income }.average()
    }

    fun cashFlow(months: Int): List<MonthFlow> {
        val start = YearMonth.now().minusMonths((months - 1).toLong()).atDay(1).toString()
        val byMonth = db.rows("SELECT substr(t.date, 1, 7) AS m, c.kind, SUM(t.amount) AS total FROM transactions t " +
            "LEFT JOIN categories c ON c.name = t.category WHERE t.date >= ? AND t.is_transfer = 0 AND t.pending = 0 AND t.excluded = 0 " +
            "GROUP BY m, c.kind", start)
        return (0 until months).map { YearMonth.now().minusMonths((months - 1 - it).toLong()).toString() }.map { m ->
            val rows = byMonth.filter { it.s("m") == m }
            MonthFlow(m, -rows.filter { it.s("kind") == "income" }.sumOf { it.d("total") ?: 0.0 },
                rows.filter { it.s("kind") != "income" }.sumOf { it.d("total") ?: 0.0 })
        }
    }

    fun spendingByCategory(month: String): List<Pair<String, Double>> =
        db.rows("SELECT t.category, SUM(t.amount) AS total FROM transactions t LEFT JOIN categories c ON c.name = t.category " +
            "WHERE substr(t.date, 1, 7) = ? AND t.is_transfer = 0 AND t.pending = 0 AND t.excluded = 0 AND COALESCE(c.kind, 'want') IN ('need','want') " +
            "GROUP BY t.category HAVING total > 0 ORDER BY total DESC", month)
            .map { (it.s("category") ?: "Other") to (it.d("total") ?: 0.0) }

    fun netWorthHistory(days: Int): List<Point> =
        db.rows("SELECT date, net FROM networth_daily WHERE date >= ? ORDER BY date", LocalDate.now().minusDays(days.toLong()).toString())
            .map { Point(it.s("date")!!, it.d("net") ?: 0.0) }

    fun holdings(): List<HoldingUi> = db.rows(
        "SELECT h.*, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS account_name, COALESCE(i.institution_name, '') AS institution, s.name AS sec_name, s.ticker, s.type " +
            "FROM holdings h JOIN accounts a ON a.id = h.account_id LEFT JOIN items i ON i.id = a.item_id " +
            "LEFT JOIN securities s ON s.id = h.security_id WHERE a.hidden = 0 ORDER BY institution, a.name, h.institution_value DESC").map {
        HoldingUi(it.s("account_id")!!, it.s("security_id")!!, it.s("account_name") ?: "", it.s("institution") ?: "",
            it.s("sec_name") ?: "Security", it.s("ticker"), it.s("type"), it.d("quantity"), it.d("institution_price"),
            it.d("institution_value"), it.d("cost_basis"))
    }

    fun connections(): List<ConnectionUi> = db.rows(
        "SELECT i.*, (SELECT COUNT(*) FROM accounts a WHERE a.item_id = i.id) AS n FROM items i ORDER BY institution_name").map {
        ConnectionUi(it.s("id")!!, it.s("institution_name") ?: "Institution", it.s("mode") ?: "banking", it.s("status") ?: "ok",
            it.s("error_code"), it.s("last_sync_at"), it.i("n"),
            (it.s("products") ?: "").split(",").map { p -> p.trim() }.filter { p -> p.isNotEmpty() }.toSet())
    }

    fun alerts(): List<AlertUi> = db.rows("SELECT * FROM alerts ORDER BY id DESC LIMIT 200").map {
        AlertUi(it.l("id") ?: 0, it.s("kind") ?: "", it.s("message") ?: "", it.s("created_at") ?: "", it.b("read"))
    }

    fun markAlertsRead() = db.exec("UPDATE alerts SET read = 1")

    // --- Goals -------------------------------------------------------------------------
    fun goals(): List<GoalUi> {
        val balances = db.rows("SELECT id, current FROM accounts").associate { it.s("id")!! to (it.d("current") ?: 0.0) }
        return db.rows("SELECT * FROM goals ORDER BY id").map {
            val ids = (it.s("account_ids") ?: "").split(",").filter { s -> s.isNotBlank() }
            val current = ids.sumOf { id -> balances[id] ?: 0.0 }
            val date = it.s("target_date")
            GoalUi(it.l("id") ?: 0, it.s("name") ?: "", it.d("target") ?: 0.0, date, ids,
                Planning.goal(current, it.d("baseline") ?: 0.0, it.d("target") ?: 0.0,
                    date?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() }, LocalDate.now()))
        }
    }

    /** onlyNewSavings: count money added from today, not what's already in the accounts. */
    fun addGoal(name: String, target: Double, targetDate: String?, accountIds: List<String>, onlyNewSavings: Boolean) {
        val baseline = if (onlyNewSavings) accountIds.sumOf { id ->
            db.one("SELECT current FROM accounts WHERE id = ?", id)?.d("current") ?: 0.0 } else 0.0
        db.exec("INSERT INTO goals(name, target, target_date, account_ids, baseline) VALUES (?,?,?,?,?)",
            name.trim(), target, targetDate?.ifBlank { null }, accountIds.joinToString(","), baseline)
    }

    fun deleteGoal(id: Long) = db.exec("DELETE FROM goals WHERE id = ?", id)

    // --- Recurring ---------------------------------------------------------------------
    fun recurring(includeHidden: Boolean = false): List<RecurringUi> =
        db.rows("SELECT * FROM recurring " + (if (includeHidden) "" else "WHERE hidden = 0 ") + "ORDER BY next_date").map {
            RecurringUi(it.s("id")!!, it.s("name") ?: "", it.s("cadence") ?: "", -(it.d("amount") ?: 0.0), it.b("varies"),
                it.s("next_date") ?: "", it.s("category"), it.b("hidden"))
        }

    fun hideRecurring(id: String) = db.exec("UPDATE recurring SET hidden = 1 WHERE id = ?", id)

    // --- Manual accounts (home, car, crypto wallet, loans not at a linked bank) ----------
    fun addManualAccount(name: String, kind: String, balance: Double) {
        val (type, subtype) = when (kind) {
            "Real estate" -> "other" to "real estate"
            "Vehicle" -> "other" to "vehicle"
            "Crypto" -> "other" to "crypto"
            "Cash" -> "depository" to "cash"
            "Loan" -> "loan" to "loan"
            else -> "other" to "other"
        }
        db.exec("INSERT INTO accounts(id, item_id, name, type, subtype, current, manual, updated_at) VALUES (?, NULL, ?, ?, ?, ?, 1, datetime('now'))",
            "manual-" + java.util.UUID.randomUUID(), name.trim(), type, subtype, balance)
    }

    fun setManualBalance(id: String, balance: Double) = db.tx {
        if (db.one("SELECT type FROM accounts WHERE id = ?", id)?.s("type") in setOf("investment", "brokerage")) {
            db.exec("INSERT INTO investment_daily(account_id, date, value) VALUES (?,?,?) ON CONFLICT(account_id, date) DO UPDATE SET value = excluded.value",
                id, LocalDate.now().toString(), balance)
        }
        db.exec("UPDATE accounts SET current = ?, updated_at = datetime('now') WHERE id = ? AND manual = 1", balance, id)
        db.exec("INSERT INTO balances_daily(account_id, date, current) VALUES (?,?,?) ON CONFLICT(account_id, date) DO UPDATE SET current = excluded.current",
            id, LocalDate.now().toString(), balance)
    }

    fun deleteManualAccount(id: String) = db.exec("DELETE FROM accounts WHERE id = ? AND manual = 1", id)

    // --- Which card should I use ---------------------------------------------------------
    /** Your credit cards with their reward setup; cards you haven't set up get a preset guessed from their name. */
    fun cardSetups(): List<CardSetup> {
        val overrides = db.rows("SELECT * FROM card_rates").groupBy { it.s("account_id")!! }.mapValues { (_, rs) ->
            rs.mapNotNull { r -> RewardCat.entries.firstOrNull { it.name == r.s("category") }?.let { it to (r.d("rate") ?: 1.0) } }.toMap()
        }
        return db.rows("SELECT a.id, a.name AS real_name, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS name, a.official_name, a.mask, COALESCE(i.institution_name, '') AS inst, p.preset, p.variant, p.choice, " +
            "p.boost, p.point_cents, p.account_id AS has_program FROM accounts a LEFT JOIN items i ON i.id = a.item_id " +
            "LEFT JOIN card_programs p ON p.account_id = a.id WHERE a.type = 'credit' AND a.hidden = 0 ORDER BY name").map {
            val id = it.s("id")!!
            val guess = if (it.s("has_program") == null) Rewards.guessPreset(it.s("real_name") ?: "", it.s("official_name"), it.s("inst")) else null
            CardSetup(id, it.s("name") ?: "Card", it.s("mask"), it.s("preset") ?: guess?.first, it.s("variant") ?: guess?.second,
                it.s("choice"), it.d("boost") ?: 0.0, it.d("point_cents"), overrides[id] ?: emptyMap())
        }
    }

    fun saveCardSetup(c: CardSetup) = db.tx {
        db.exec("INSERT INTO card_programs(account_id, preset, variant, choice, boost, point_cents) VALUES (?,?,?,?,?,?) " +
            "ON CONFLICT(account_id) DO UPDATE SET preset = excluded.preset, variant = excluded.variant, choice = excluded.choice, " +
            "boost = excluded.boost, point_cents = excluded.point_cents", c.accountId, c.preset, c.variant, c.choice, c.boost, c.pointCents)
        db.exec("DELETE FROM card_rates WHERE account_id = ?", c.accountId)
        for ((cat, rate) in c.overrides) db.exec("INSERT INTO card_rates(account_id, category, rate) VALUES (?,?,?)", c.accountId, cat.name, rate)
    }

    /** Purchases in the last [days] days (no transfers, income or refunds), for "what you could have earned". */
    fun rewardSpends(days: Long): List<Spend> = db.rows(
        "SELECT t.account_id, t.category, t.amount, t.date FROM transactions t LEFT JOIN categories c ON c.name = t.category " +
            "WHERE t.date >= ? AND t.amount > 0 AND t.is_transfer = 0 AND t.pending = 0 AND COALESCE(c.kind, 'want') IN ('need', 'want')",
        LocalDate.now().minusDays(days).toString()).map {
        Spend(it.s("account_id")!!, it.s("category"), it.d("amount") ?: 0.0, LocalDate.parse(it.s("date")))
    }

    // --- Card offers ------------------------------------------------------------------------
    /** Offers on your cards (Chase Offers and the like), newest first. */
    fun offers(): List<CardOffer> = db.rows("SELECT * FROM card_offers ORDER BY created_at DESC, id DESC").map {
        CardOffer(it.l("id") ?: 0, it.s("account_id")!!, it.s("merchant") ?: "", it.s("reward") ?: "", it.d("percent"), it.d("fixed"),
            it.d("min_spend"), it.d("max_back"), it.s("expires")?.let { e -> runCatching { LocalDate.parse(e) }.getOrNull() },
            it.i("added") == 1, it.s("note"))
    }

    fun saveOffer(o: CardOffer) {
        val args = arrayOf<Any?>(o.accountId, o.merchant.trim(), o.reward.trim(), o.percent, o.fixed, o.minSpend, o.maxBack,
            o.expires?.toString(), if (o.added) 1 else 0, o.note?.trim()?.takeIf { it.isNotEmpty() })
        if (o.id == 0L) db.exec("INSERT INTO card_offers(account_id, merchant, reward, percent, fixed, min_spend, max_back, expires, added, note, created_at) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?, datetime('now'))", *args)
        else db.exec("UPDATE card_offers SET account_id = ?, merchant = ?, reward = ?, percent = ?, fixed = ?, min_spend = ?, max_back = ?, " +
            "expires = ?, added = ?, note = ? WHERE id = ?", *args, o.id)
    }

    fun deleteOffer(id: Long) = db.exec("DELETE FROM card_offers WHERE id = ?", id)

    fun setOfferAdded(id: Long, added: Boolean) = db.exec("UPDATE card_offers SET added = ? WHERE id = ?", if (added) 1 else 0, id)

    /** Offers read from a screenshot: the same merchant on the same card is updated rather than added twice. Returns how many were new. */
    fun importOffers(accountId: String, found: List<Pair<String, String>>): Int = db.tx {
        val existing = offers().filter { it.accountId == accountId }.associateBy { Offers.key(it.merchant) }
        var added = 0
        for ((merchant, reward) in found) {
            val (pct, fixed) = Offers.parseReward(reward)
            val old = existing[Offers.key(merchant)]
            if (old != null) saveOffer(old.copy(reward = reward, percent = pct, fixed = fixed))
            else { saveOffer(CardOffer(accountId = accountId, merchant = merchant, reward = reward, percent = pct, fixed = fixed)); added++ }
        }
        added
    }

    // --- Investment history ------------------------------------------------------------------
    fun investmentHistory(): List<InvAccount> {
        val pts = db.rows("SELECT account_id, date, value, cost_basis FROM investment_daily WHERE value IS NOT NULL ORDER BY date")
            .groupBy { it.s("account_id")!! }
        return db.rows("SELECT a.id, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS name, COALESCE(i.institution_name, 'Manual') AS inst FROM accounts a LEFT JOIN items i ON i.id = a.item_id " +
            "WHERE a.type IN ('investment', 'brokerage') AND a.hidden = 0 ORDER BY inst, a.name").map {
            val id = it.s("id")!!
            InvAccount(id, it.s("name") ?: "Account", it.s("inst") ?: "",
                pts[id].orEmpty().map { r -> InvPoint(LocalDate.parse(r.s("date")), r.d("value") ?: 0.0, r.d("cost_basis")) })
        }
    }

    /** Every saved position snapshot since [since], for daily gains and losses (hidden accounts left out). */
    fun holdingSnaps(since: LocalDate): List<HoldingSnap> = db.rows(
        "SELECT h.account_id, h.security_id, h.date, h.price_as_of, h.quantity, h.price FROM holdings_daily h " +
            "JOIN accounts a ON a.id = h.account_id WHERE a.hidden = 0 AND h.date >= ? AND h.price IS NOT NULL AND h.quantity IS NOT NULL",
        since.toString()).mapNotNull {
        val synced = runCatching { LocalDate.parse(it.s("date")) }.getOrNull() ?: return@mapNotNull null
        HoldingSnap(it.s("account_id")!!, it.s("security_id")!!, synced,
            it.s("price_as_of")?.let { d -> runCatching { LocalDate.parse(d.take(10)) }.getOrNull() }, it.d("quantity")!!, it.d("price")!!)
    }

    /** Plaid's previous close per security: (day, price). */
    fun securityCloses(): Map<String, Pair<LocalDate, Double>> =
        db.rows("SELECT id, close_price, close_price_as_of FROM securities WHERE close_price IS NOT NULL AND close_price_as_of IS NOT NULL")
            .mapNotNull { r ->
                val d = runCatching { LocalDate.parse(r.s("close_price_as_of")!!.take(10)) }.getOrNull() ?: return@mapNotNull null
                r.s("id")!! to (d to r.d("close_price")!!)
            }.toMap()

    fun securities(): Map<String, SecurityInfo> = db.rows("SELECT id, name, ticker, type FROM securities")
        .associate { it.s("id")!! to SecurityInfo(it.s("name") ?: "Security", it.s("ticker"), it.s("type")) }

    /**
     * Purchases for the spending calendar: the same money-out the budget counts (no transfers, income or
     * excluded transactions), pending ones included so today shows up right away.
     */
    fun spendTxns(from: LocalDate, to: LocalDate): List<SpendTxn> = db.rows(
        "SELECT t.id, t.date, COALESCE(NULLIF(TRIM(t.display_name), ''), t.merchant_name, t.name) AS title, t.amount, t.category " +
            "FROM transactions t JOIN accounts a ON a.id = t.account_id LEFT JOIN categories c ON c.name = t.category " +
            "WHERE t.date >= ? AND t.date <= ? AND t.is_transfer = 0 AND t.excluded = 0 " +
            "AND COALESCE(c.kind, 'want') IN ('need','want')", from.toString(), to.toString()).mapNotNull {
        val d = runCatching { LocalDate.parse(it.s("date")!!.take(10)) }.getOrNull() ?: return@mapNotNull null
        SpendTxn(it.s("id")!!, d, it.s("title") ?: "", it.d("amount") ?: 0.0, it.s("category"))
    }

    // --- Home screen widget ------------------------------------------------------------------
    fun widgetData(month: YearMonth = YearMonth.now()): WidgetData {
        val cats = spendingByCategory(month.toString())
        val budget = db.scalarDouble("SELECT COALESCE(SUM(monthly_budget), 0) FROM categories WHERE hidden = 0 AND kind IN ('need', 'want')")
        val top = cats.take(5)
        val stored = db.rows("SELECT name, color FROM categories").associate { it.s("name") to it.l("color") }
        return WidgetData(month, cats.sumOf { it.second }, budget, top,
            top.associate { (name, _) -> name to Palette.category(name, stored[name]) })
    }

    // --- Settings ------------------------------------------------------------------------
    fun setting(key: String): String? = db.setting(key)
    fun setSetting(key: String, value: String?) = db.setSetting(key, value?.trim()?.ifBlank { null })

    companion object {
        fun ruleOf(r: Row): Rule = Rule(
            r.s("match_type") ?: "any", r.s("pattern") ?: "", r.s("category"), r.i("priority"),
            r.s("account_id"), r.d("amount_min"), r.d("amount_max"), r.s("rename_to"), r.s("tag"), r.b("exclude"), r.l("id") ?: 0,
        )
    }
}
