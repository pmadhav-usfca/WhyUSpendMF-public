package com.whyuspendmf.app.data

import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

data class NewAlert(val kind: String, val message: String)

/** Card due soon, checking below your buffer, large charges, connections needing sign-in. */
object Alerts {
    private val usd = NumberFormat.getCurrencyInstance(Locale.US)
    private fun money(v: Double?) = usd.format(v ?: 0.0)

    fun evaluate(db: Db, today: LocalDate, newTxnIds: List<String>): List<NewAlert> {
        val out = ArrayList<NewAlert>()
        val dueDays = db.setting("alert_due_days")?.toLongOrNull() ?: 5L
        val buffer = db.setting("low_balance_buffer")?.toDoubleOrNull() ?: 500.0
        val large = db.setting("large_txn_threshold")?.toDoubleOrNull() ?: 500.0

        fun add(kind: String, key: String, msg: String, account: String? = null, item: String? = null) {
            if (db.one("SELECT 1 AS x FROM alerts WHERE dedupe_key = ?", key) != null) return
            db.exec("INSERT INTO alerts(kind, message, account_id, item_id, dedupe_key) VALUES (?,?,?,?,?)", kind, msg, account, item, key)
            out.add(NewAlert(kind, msg))
        }

        for (r in db.rows("SELECT a.id, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS name, a.mask, c.* FROM card_details c JOIN accounts a ON a.id = c.account_id " +
            "WHERE c.next_payment_due_date BETWEEN ? AND ? AND COALESCE(c.last_statement_balance, 0) > 0",
            today.toString(), today.plusDays(dueDays).toString())) {
            val paid = r.s("last_payment_date") != null && r.s("last_statement_issue_date") != null &&
                r.s("last_payment_date")!! >= r.s("last_statement_issue_date")!!
            if (paid) continue
            val due = r.s("next_payment_due_date")!!
            val days = ChronoUnit.DAYS.between(today, LocalDate.parse(due))
            val whenText = if (days == 0L) "today" else "in $days day${if (days == 1L) "" else "s"}"
            add("card_due", "due:${r.s("id")}:$due",
                "${r.s("name")} ··${r.s("mask")}: ${money(r.d("last_statement_balance"))} due $whenText, minimum ${money(r.d("minimum_payment"))}",
                account = r.s("id"))
        }
        for (r in db.rows("SELECT id, name, mask, COALESCE(available, current) AS bal FROM accounts " +
            "WHERE type = 'depository' AND subtype = 'checking' AND hidden = 0")) {
            val bal = r.d("bal") ?: continue
            if (bal < buffer) add("low_balance", "low:${r.s("id")}:$today",
                "${r.s("name")} ··${r.s("mask")} is at ${money(bal)}, below your ${money(buffer)} buffer", account = r.s("id"))
        }
        for (id in newTxnIds) {
            val r = db.one("SELECT t.id, t.account_id, t.amount, t.name, t.merchant_name, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS acct, a.mask FROM transactions t " +
                "JOIN accounts a ON a.id = t.account_id WHERE t.id = ? AND t.is_transfer = 0", id) ?: continue
            val amt = r.d("amount") ?: 0.0
            if (amt >= large) add("large_charge", "large:$id",
                "${money(amt)} at ${r.s("merchant_name") ?: r.s("name")} on ${r.s("acct")} ··${r.s("mask")}", account = r.s("account_id"))
        }
        for (r in db.rows("SELECT id, institution_name, status, error_code FROM items WHERE status != 'ok'")) {
            add("relink", "relink:${r.s("id")}:${r.s("error_code")}",
                "${r.s("institution_name")} needs you to sign in again", item = r.s("id"))
        }
        return out
    }
}
