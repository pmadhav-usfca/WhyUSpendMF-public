package com.whyuspendmf.app.data

import android.util.Log
import com.whyuspendmf.app.core.Categorizer
import com.whyuspendmf.app.core.Recurring
import com.whyuspendmf.app.core.Rule
import com.whyuspendmf.app.core.RuleOutcome
import com.whyuspendmf.app.core.Rules
import com.whyuspendmf.app.core.Transfers
import com.whyuspendmf.app.core.Tx
import com.whyuspendmf.app.core.TxnFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

class DuplicateConnection(message: String) : Exception(message)
class TrialCapReached(message: String) : Exception(message)
class MissingKeys : Exception("Add your Plaid keys in More → Settings first.")
class NoInvestmentAccounts : Exception("No investment accounts were shared. Try again and tick your brokerage, 401(k) or HSA " +
    "accounts on Plaid's account screen.")
class InvestmentsNotSupported : Exception("Plaid can't read holdings from this institution, so investments can't be added to it.")

data class SyncResult(
    val itemId: String, val institution: String, val ok: Boolean,
    val added: Int = 0, val modified: Int = 0, val removed: Int = 0,
    val error: String? = null, val newTxnIds: List<String> = emptyList(),
)

data class SyncOutcome(val results: List<SyncResult>, val newAlerts: List<NewAlert>)

/**
 * Pulls Plaid data into the encrypted database. Safe to repeat: rows are keyed by Plaid ids
 * and written with upserts, and the transactions cursor is saved in the same database
 * transaction as the rows it describes. One sync runs at a time (UI and background share this).
 */
class SyncEngine(private val db: Db) {
    private val mutex = Mutex()
    @Volatile var running = false
        private set

    private val env: String get() = db.setting("plaid_env") ?: "sandbox"
    /** Connections ever created in the current environment. Sandbox links never count toward the Trial cap. */
    val itemsUsed: Int get() = db.setting("items_created_$env")?.toIntOrNull() ?: 0
    val itemCap: Int get() = db.setting("item_cap")?.toIntOrNull() ?: Db.ITEM_CAP_DEFAULT
    private val capReached: Boolean get() = env == "production" && itemsUsed >= itemCap

    private fun plaid(): PlaidApi = PlaidApi.fromSettings(db) ?: throw MissingKeys()

    fun accessToken(itemId: String): String =
        db.one("SELECT access_token FROM items WHERE id = ?", itemId)?.s("access_token")
            ?: throw IllegalArgumentException("Connection not found")

    suspend fun createLinkToken(mode: String?, itemId: String?, packageName: String): String {
        if (itemId == null && capReached) {
            throw TrialCapReached("All $itemCap Plaid Trial connections are used. Removing one does not free a slot.")
        }
        val token = itemId?.let { accessToken(it) }
        return plaid().linkTokenCreate(db.setting("client_user_id") ?: "me", mode, packageName, token)
    }

    /** Exchanges the public token and stores the new connection. Throws DuplicateConnection after removing a duplicate. */
    suspend fun addConnection(publicToken: String, institutionId: String?, institutionName: String?, mode: String): String =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val api = plaid()
                if (capReached) throw TrialCapReached("All $itemCap Plaid Trial connections are used.")
                val ex = api.exchange(publicToken)
                val token = ex.getString("access_token")
                val itemId = ex.getString("item_id")
                db.tx {
                    // The Item now exists at Plaid and counts toward the Trial cap whatever happens next.
                    db.setSetting("items_created_$env", (itemsUsed + 1).toString())
                    db.exec("INSERT INTO items(id, institution_id, institution_name, access_token, mode) VALUES (?, ?, ?, ?, ?)",
                        itemId, institutionId, institutionName, token, mode)
                }
                if (institutionId != null) {
                    val existing = db.rows("SELECT a.mask FROM accounts a JOIN items i ON i.id = a.item_id " +
                        "WHERE i.institution_id = ? AND i.id != ?", institutionId, itemId).mapNotNull { it.s("mask") }.toSet()
                    if (existing.isNotEmpty()) {
                        val masks = api.accountsGet(token).objects("accounts").mapNotNull { it.str("mask") }.toSet()
                        if (masks.intersect(existing).isNotEmpty()) {
                            runCatching { api.itemRemove(token) }
                            db.exec("DELETE FROM items WHERE id = ?", itemId)
                            throw DuplicateConnection("${institutionName ?: "That bank"} is already connected. " +
                                "Use Reconnect on it instead of adding it again.")
                        }
                    }
                }
                val item = api.itemGet(token).optJSONObject("item") ?: JSONObject()
                val products = (item.strings("products") + item.strings("billed_products")).toSortedSet()
                db.exec("UPDATE items SET products = ? WHERE id = ?", products.joinToString(","), itemId)
                itemId
            }
        }

    /**
     * After Link update mode granted Investments on an existing login: the first holdings call adds the product
     * to the Item (no new Item, so no Trial slot). Plaid may need a moment to prepare holdings, so retry briefly.
     * Returns the number of positions found, or null when Plaid is still preparing them (the next sync retries).
     */
    suspend fun addInvestments(itemId: String): Int? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val api = plaid()
            val token = accessToken(itemId)
            var positions: Int? = null
            for (attempt in 0 until 6) {
                try {
                    positions = api.holdingsGet(token).objects("holdings").size
                    break
                } catch (e: PlaidException) {
                    when (e.code) {
                        "PRODUCT_NOT_READY" -> delay(5_000)
                        "NO_INVESTMENT_ACCOUNTS" -> throw NoInvestmentAccounts()
                        "PRODUCTS_NOT_SUPPORTED", "INSTITUTION_NOT_SUPPORTED", "INVALID_PRODUCT" -> throw InvestmentsNotSupported()
                        else -> throw e
                    }
                }
            }
            val item = runCatching { api.itemGet(token).optJSONObject("item") }.getOrNull() ?: JSONObject()
            val old = db.one("SELECT products FROM items WHERE id = ?", itemId)?.s("products").orEmpty()
                .split(",").filter { it.isNotBlank() }
            val products = (old + item.strings("products") + item.strings("billed_products") + "investments").toSortedSet()
            db.exec("UPDATE items SET products = ?, status = 'ok', error_code = NULL WHERE id = ?", products.joinToString(","), itemId)
            db.exec("UPDATE alerts SET read = 1 WHERE item_id = ? AND kind = 'relink'", itemId)
            positions
        }
    }

    suspend fun removeConnection(itemId: String) = withContext(Dispatchers.IO) {
        val token = accessToken(itemId)
        runCatching { plaid().itemRemove(token) }
        db.exec("DELETE FROM items WHERE id = ?", itemId)
        db.exec("DELETE FROM recurring WHERE account_id NOT IN (SELECT id FROM accounts)")
    }

    fun markReconnected(itemId: String) = db.tx {
        db.exec("UPDATE items SET status = 'ok', error_code = NULL WHERE id = ?", itemId)
        db.exec("UPDATE alerts SET read = 1 WHERE item_id = ? AND kind = 'relink'", itemId)
    }

    suspend fun syncAll(force: Boolean = false, onlyItem: String? = null): SyncOutcome = mutex.withLock {
        withContext(Dispatchers.IO) {
            running = true
            try {
                val ids = db.rows("SELECT id FROM items").mapNotNull { it.s("id") }.filter { onlyItem == null || it == onlyItem }
                val api = if (ids.isEmpty()) null else plaid()
                val results = ids.map { syncItem(api!!, it, force) }
                val alerts = postProcess(results)
                db.setSetting("last_sync_at", Instant.now().toString())
                SyncOutcome(results, alerts)
            } finally {
                running = false
            }
        }
    }

    private suspend fun syncItem(api: PlaidApi, itemId: String, force: Boolean): SyncResult {
        val item = db.one("SELECT * FROM items WHERE id = ?", itemId) ?: return SyncResult(itemId, itemId, false, error = "gone")
        val name = item.s("institution_name") ?: itemId
        val products = (item.s("products") ?: "").split(",").filter { it.isNotBlank() }.toSet()
        val token = item.s("access_token") ?: return SyncResult(itemId, name, false, error = "no token")
        val started = Instant.now().toString()
        var result = SyncResult(itemId, name, true)
        try {
            if (force) refresh(api, token, products)
            if ("investments" in products) {
                // A login with both (e.g. a brokerage that also holds a bank account): balances for every account
                // first, then holdings, so the holdings-based investment snapshot is the one kept for today.
                if ("transactions" in products || "liabilities" in products) syncBalances(api, itemId, token)
                syncInvestments(api, itemId, token)
            } else syncBalances(api, itemId, token)
            if ("transactions" in products) {
                val initial = item.s("cursor") == null
                val (a, m, r, newIds) = syncTransactions(api, itemId, token, item.s("cursor"))
                result = result.copy(added = a, modified = m, removed = r, newTxnIds = if (initial) emptyList() else newIds)
            }
            if ("liabilities" in products) syncLiabilities(api, itemId, token)
            db.exec("UPDATE items SET status = 'ok', error_code = NULL, last_sync_at = ? WHERE id = ?", Instant.now().toString(), itemId)
        } catch (e: PlaidException) {
            result = result.copy(ok = false, error = e.code)
            if (e.needsRelink || e.type == "ITEM_ERROR") {
                db.exec("UPDATE items SET status = ?, error_code = ? WHERE id = ?",
                    if (e.needsRelink) "login_required" else "error", e.code, itemId)
            }
            Log.w(TAG, "sync $name failed: ${e.code}")
        } catch (e: Exception) {
            result = result.copy(ok = false, error = e.javaClass.simpleName)
            Log.w(TAG, "sync $name crashed: ${e.javaClass.simpleName}")
        }
        db.exec("INSERT INTO sync_log(item_id, started_at, finished_at, ok, added, modified, removed, error) VALUES (?,?,?,?,?,?,?,?)",
            itemId, started, Instant.now().toString(), if (result.ok) 1 else 0, result.added, result.modified, result.removed, result.error)
        return result
    }

    private suspend fun refresh(api: PlaidApi, token: String, products: Set<String>) {
        try {
            if ("transactions" in products) api.transactionsRefresh(token)
            if ("investments" in products) api.investmentsRefresh(token)
        } catch (e: PlaidException) {
            if (e.needsRelink) throw e   // otherwise just sync what Plaid already has
        }
    }

    private fun upsertAccounts(itemId: String, accounts: List<JSONObject>) {
        val today = LocalDate.now().toString()
        val now = Instant.now().toString()
        for (a in accounts) {
            val b = a.optJSONObject("balances") ?: JSONObject()
            val id = a.getString("account_id")
            db.exec(
                "INSERT INTO accounts(id, item_id, name, official_name, mask, type, subtype, current, available, credit_limit, currency, updated_at) " +
                    "VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET name=excluded.name, official_name=excluded.official_name, " +
                    "mask=excluded.mask, type=excluded.type, subtype=excluded.subtype, current=excluded.current, available=excluded.available, " +
                    "credit_limit=excluded.credit_limit, currency=excluded.currency, updated_at=excluded.updated_at",
                id, itemId, a.str("name"), a.str("official_name"), a.str("mask"), a.str("type"), a.str("subtype"),
                b.dbl("current"), b.dbl("available"), b.dbl("limit"), b.str("iso_currency_code") ?: "USD", now)
            b.dbl("current")?.let {
                db.exec("INSERT INTO balances_daily(account_id, date, current) VALUES (?,?,?) " +
                    "ON CONFLICT(account_id, date) DO UPDATE SET current = excluded.current", id, today, it)
                if (a.str("type") == "investment" || a.str("type") == "brokerage") {
                    db.exec("INSERT INTO investment_daily(account_id, date, value) VALUES (?,?,?) " +
                        "ON CONFLICT(account_id, date) DO UPDATE SET value = excluded.value", id, today, it)
                }
            }
        }
    }

    private suspend fun syncBalances(api: PlaidApi, itemId: String, token: String) {
        val accounts = try {
            api.balanceGet(token).objects("accounts")          // real-time balance
        } catch (e: PlaidException) {
            if (e.needsRelink) throw e
            api.accountsGet(token).objects("accounts")         // cached fallback
        }
        db.tx { upsertAccounts(itemId, accounts) }
    }

    private data class TxnPages(val added: Int, val modified: Int, val removed: Int, val newIds: List<String>)

    private suspend fun syncTransactions(api: PlaidApi, itemId: String, token: String, start: String?): TxnPages {
        var added = ArrayList<JSONObject>()
        var modified = ArrayList<JSONObject>()
        var removed = ArrayList<String>()
        var accounts: List<JSONObject> = emptyList()
        var cursor = start
        var attempts = 0
        while (true) {
            try {
                cursor = start
                added = ArrayList(); modified = ArrayList(); removed = ArrayList()
                do {
                    val page = api.transactionsSync(token, cursor)
                    added.addAll(page.objects("added"))
                    modified.addAll(page.objects("modified"))
                    removed.addAll(page.objects("removed").mapNotNull { it.str("transaction_id") })
                    page.objects("accounts").takeIf { it.isNotEmpty() }?.let { accounts = it }
                    cursor = page.getString("next_cursor")
                } while (page.optBoolean("has_more"))
                break
            } catch (e: PlaidException) {
                // Plaid's guidance: restart the whole pagination from the original cursor.
                if (e.code == "TRANSACTIONS_SYNC_MUTATION_DURING_PAGINATION" && ++attempts < 3) continue
                throw e
            }
        }
        db.tx {
            if (accounts.isNotEmpty()) upsertAccounts(itemId, accounts)
            val known = db.rows("SELECT id FROM accounts WHERE item_id = ?", itemId).mapNotNull { it.s("id") }.toSet()
            for (t in added + modified) {
                val acct = t.getString("account_id")
                if (acct !in known) continue
                val pfc = t.optJSONObject("personal_finance_category") ?: JSONObject()
                val id = t.getString("transaction_id")
                db.exec(
                    "INSERT INTO transactions(id, account_id, date, authorized_date, amount, name, merchant_name, pfc_primary, " +
                        "pfc_detailed, pending, pending_transaction_id, currency, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?, datetime('now')) " +
                        "ON CONFLICT(id) DO UPDATE SET date=excluded.date, authorized_date=excluded.authorized_date, amount=excluded.amount, " +
                        "name=excluded.name, merchant_name=excluded.merchant_name, pfc_primary=excluded.pfc_primary, " +
                        "pfc_detailed=excluded.pfc_detailed, pending=excluded.pending, pending_transaction_id=excluded.pending_transaction_id, " +
                        "currency=excluded.currency, updated_at=excluded.updated_at, " +
                        "category = CASE WHEN transactions.category_locked = 1 THEN transactions.category ELSE NULL END",
                    id, acct, t.getString("date"), t.str("authorized_date"), t.getDouble("amount"), t.str("name"),
                    t.str("merchant_name"), pfc.str("primary"), pfc.str("detailed"), if (t.optBoolean("pending")) 1 else 0,
                    t.str("pending_transaction_id"), t.str("iso_currency_code"))
                // A posted charge keeps the category (and note) you set on its pending version.
                t.str("pending_transaction_id")?.let { pid ->
                    db.one("SELECT category, notes FROM transactions WHERE id = ? AND category_locked = 1", pid)?.let { p ->
                        db.exec("UPDATE transactions SET category = ?, notes = COALESCE(notes, ?), category_locked = 1 WHERE id = ?",
                            p.s("category"), p.s("notes"), id)
                    }
                }
            }
            for (id in removed) {
                db.exec("UPDATE transactions SET transfer_pair_id = NULL, is_transfer = 0 WHERE transfer_pair_id = ?", id)
                db.exec("DELETE FROM transactions WHERE id = ?", id)
            }
            db.exec("UPDATE items SET cursor = ? WHERE id = ?", cursor, itemId)
        }
        val newIds = added.filter { !it.optBoolean("pending") }.map { it.getString("transaction_id") }
        return TxnPages(added.size, modified.size, removed.size, newIds)
    }

    private suspend fun syncLiabilities(api: PlaidApi, itemId: String, token: String) {
        val data = api.liabilitiesGet(token)
        val credit = data.optJSONObject("liabilities")?.objects("credit") ?: emptyList()
        db.tx {
            upsertAccounts(itemId, data.objects("accounts"))
            for (c in credit) {
                val apr = c.objects("aprs").firstOrNull { it.str("apr_type") == "purchase_apr" }?.dbl("apr_percentage")
                db.exec(
                    "INSERT INTO card_details(account_id, last_statement_balance, last_statement_issue_date, minimum_payment, " +
                        "next_payment_due_date, last_payment_date, last_payment_amount, purchase_apr, is_overdue, updated_at) " +
                        "VALUES (?,?,?,?,?,?,?,?,?, datetime('now')) ON CONFLICT(account_id) DO UPDATE SET " +
                        "last_statement_balance=excluded.last_statement_balance, last_statement_issue_date=excluded.last_statement_issue_date, " +
                        "minimum_payment=excluded.minimum_payment, next_payment_due_date=excluded.next_payment_due_date, " +
                        "last_payment_date=excluded.last_payment_date, last_payment_amount=excluded.last_payment_amount, " +
                        "purchase_apr=excluded.purchase_apr, is_overdue=excluded.is_overdue, updated_at=excluded.updated_at",
                    c.getString("account_id"), c.dbl("last_statement_balance"), c.str("last_statement_issue_date"),
                    c.dbl("minimum_payment_amount"), c.str("next_payment_due_date"), c.str("last_payment_date"),
                    c.dbl("last_payment_amount"), apr, c.bool("is_overdue")?.let { if (it) 1 else 0 })
            }
        }
    }

    private suspend fun syncInvestments(api: PlaidApi, itemId: String, token: String) {
        val data = api.holdingsGet(token)
        val accounts = data.objects("accounts")
        db.tx {
            upsertAccounts(itemId, accounts)
            for (s in data.objects("securities")) {
                db.exec("INSERT INTO securities(id, name, ticker, type, close_price, close_price_as_of) VALUES (?,?,?,?,?,?) " +
                    "ON CONFLICT(id) DO UPDATE SET name=excluded.name, ticker=excluded.ticker, type=excluded.type, " +
                    "close_price=excluded.close_price, close_price_as_of=excluded.close_price_as_of",
                    s.getString("security_id"), s.str("name"), s.str("ticker_symbol"), s.str("type"),
                    s.dbl("close_price"), s.str("close_price_as_of"))
            }
            for (a in accounts) db.exec("DELETE FROM holdings WHERE account_id = ?", a.getString("account_id"))  // sold positions disappear
            val today = LocalDate.now().toString()
            for (h in data.objects("holdings")) {
                db.exec("INSERT OR REPLACE INTO holdings(account_id, security_id, quantity, institution_price, institution_value, cost_basis, updated_at) " +
                    "VALUES (?,?,?,?,?,?, datetime('now'))",
                    h.getString("account_id"), h.getString("security_id"), h.dbl("quantity"), h.dbl("institution_price"),
                    h.dbl("institution_value"), h.dbl("cost_basis"))
                // Daily history for Invest → performance (Plaid only reports today's holdings).
                db.exec("INSERT OR REPLACE INTO holdings_daily(account_id, security_id, date, quantity, price, value, cost_basis, price_as_of) " +
                    "VALUES (?,?,?,?,?,?,?,?)",
                    h.getString("account_id"), h.getString("security_id"), today, h.dbl("quantity"), h.dbl("institution_price"),
                    h.dbl("institution_value"), h.dbl("cost_basis"), h.str("institution_price_as_of")?.take(10))
            }
            for (a in accounts) {
                val id = a.getString("account_id")
                val hs = data.objects("holdings").filter { it.getString("account_id") == id }
                if (hs.isEmpty()) continue
                val value = hs.sumOf { it.dbl("institution_value") ?: 0.0 }
                // Cost basis only counts when every position reports one, or the market-gain math would be off.
                val basis = if (hs.all { it.dbl("cost_basis") != null }) hs.sumOf { it.dbl("cost_basis")!! } else null
                db.exec("INSERT OR REPLACE INTO investment_daily(account_id, date, value, cost_basis) VALUES (?,?,?,?)", id, today, value, basis)
            }
        }
    }

    // --- After every sync: categories, transfers, recurring, net worth, alerts -------
    fun postProcess(results: List<SyncResult>): List<NewAlert> {
        val today = LocalDate.now()
        val newAlerts = db.tx {
            categorizeNew()
            matchTransfers(today.minusDays(730).toString())
            detectRecurring(today)
            snapshotNetWorth(today)
            Alerts.evaluate(db, today, results.flatMap { it.newTxnIds })
        }
        return newAlerts
    }

    fun rules(): List<Rule> = db.rows("SELECT * FROM rules").map { Repo.ruleOf(it) }

    private fun transferKinds(): Set<String> =
        db.rows("SELECT name FROM categories WHERE kind IN ('transfer', 'saving')").mapNotNull { it.s("name") }.toSet() +
            Categorizer.TRANSFER_CATEGORIES

    /** New (or re-categorized) transactions: your rules first, then Plaid's category. */
    fun categorizeNew() {
        val rules = rules()
        val transfers = transferKinds()
        for (r in db.rows("SELECT id, account_id, merchant_name, name, pfc_primary, pfc_detailed, amount FROM transactions " +
            "WHERE category IS NULL AND category_locked = 0")) {
            val amount = r.d("amount") ?: 0.0
            val id = r.s("id")!!
            val o = Rules.apply(rules, r.s("merchant_name"), r.s("name"), r.s("pfc_detailed"), r.s("account_id"), amount)
            val cat = o.category ?: Categorizer.byPlaid(TxnFacts(r.s("merchant_name"), r.s("name"), r.s("pfc_primary"), r.s("pfc_detailed"), amount))
            db.exec("UPDATE transactions SET category = ?, is_transfer = ? WHERE id = ?", cat, if (cat in transfers) 1 else 0, id)
            applyActions(id, o, overwriteName = false)
        }
    }

    private fun applyActions(id: String, o: RuleOutcome, overwriteName: Boolean) {
        o.renameTo?.let {
            db.exec("UPDATE transactions SET display_name = ? WHERE id = ?" + if (overwriteName) "" else " AND display_name IS NULL", it, id)
        }
        for (t in o.tags) {
            db.exec("INSERT OR IGNORE INTO tags(name) VALUES (?)", t)
            db.exec("INSERT OR IGNORE INTO transaction_tags(transaction_id, tag) VALUES (?, ?)", id, t)
        }
        if (o.exclude) db.exec("UPDATE transactions SET excluded = 1 WHERE id = ?", id)
    }

    /** Runs one rule over your existing history. Categories you set by hand are kept. Returns how many changed. */
    fun applyRuleToHistory(rule: Rule): Int = db.tx {
        val transfers = transferKinds()
        var n = 0
        for (r in db.rows("SELECT id, account_id, merchant_name, name, pfc_detailed, amount, category_locked FROM transactions")) {
            val amount = r.d("amount") ?: 0.0
            if (!Rules.matches(rule, r.s("merchant_name"), r.s("name"), r.s("pfc_detailed"), r.s("account_id"), amount)) continue
            val id = r.s("id")!!
            rule.category?.let { cat ->
                if (!r.b("category_locked")) {
                    db.exec("UPDATE transactions SET category = ?, is_transfer = ? WHERE id = ?", cat, if (cat in transfers) 1 else 0, id)
                }
            }
            applyActions(id, RuleOutcome(rule.category, rule.renameTo?.ifBlank { null },
                listOfNotNull(rule.tag?.trim()?.ifBlank { null }), rule.exclude, true), overwriteName = true)
            n++
        }
        n
    }

    private fun matchTransfers(since: String) {
        val txns = db.rows("SELECT id, account_id, date, amount, category, pending FROM transactions " +
            "WHERE date >= ? AND transfer_pair_id IS NULL", since).map {
            Tx(it.s("id")!!, it.s("account_id")!!, LocalDate.parse(it.s("date")), it.d("amount") ?: 0.0, it.s("category"), it.b("pending"))
        }
        for ((a, b) in Transfers.match(txns)) {
            db.exec("UPDATE transactions SET is_transfer = 1, transfer_pair_id = ? WHERE id = ?", b, a)
            db.exec("UPDATE transactions SET is_transfer = 1, transfer_pair_id = ? WHERE id = ?", a, b)
        }
    }

    private fun detectRecurring(today: LocalDate) {
        val txns = db.rows("SELECT id, account_id, date, amount, category, merchant_name, name FROM transactions " +
            "WHERE date >= ? AND pending = 0 AND is_transfer = 0", today.minusDays(400).toString()).map {
            Tx(it.s("id")!!, it.s("account_id")!!, LocalDate.parse(it.s("date")), it.d("amount") ?: 0.0, it.s("category"),
                false, Categorizer.merchantKey(it.s("merchant_name"), it.s("name")), it.s("merchant_name") ?: it.s("name") ?: "")
        }
        db.exec("DELETE FROM recurring WHERE hidden = 0")
        for (s in Recurring.detect(txns, today)) {
            db.exec("INSERT OR IGNORE INTO recurring(id, name, account_id, category, cadence, amount, varies, last_date, next_date) " +
                "VALUES (?,?,?,?,?,?,?,?,?)",
                s.merchantKey + if (s.typicalAmount > 0) "|out" else "|in", s.displayName, s.accountId, s.category, s.cadence,
                s.typicalAmount, if (s.amountVaries) 1 else 0, s.lastDate.toString(), s.nextDate.toString())
        }
    }

    private fun snapshotNetWorth(today: LocalDate) {
        val assets = db.scalarDouble("SELECT COALESCE(SUM(current), 0) FROM accounts WHERE hidden = 0 AND type IN ('depository','investment','brokerage','other')")
        val liabilities = db.scalarDouble("SELECT COALESCE(SUM(current), 0) FROM accounts WHERE hidden = 0 AND type IN ('credit','loan')")
        db.exec("INSERT INTO networth_daily(date, assets, liabilities, net) VALUES (?,?,?,?) ON CONFLICT(date) DO UPDATE SET " +
            "assets=excluded.assets, liabilities=excluded.liabilities, net=excluded.net",
            today.toString(), assets, liabilities, assets - liabilities)
    }

    companion object {
        private const val TAG = "WhyUSpendSync"
    }
}
