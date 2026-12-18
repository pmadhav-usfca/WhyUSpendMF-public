package com.whyuspendmf.app.data

import android.content.Context
import android.database.Cursor
import com.whyuspendmf.app.core.Categorizer
import com.whyuspendmf.app.security.KeyVault
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.util.UUID

/** One result row: column name -> Long / Double / String / ByteArray / null. */
class Row(val values: Map<String, Any?>) {
    fun s(c: String): String? = values[c]?.toString()
    fun d(c: String): Double? = (values[c] as? Number)?.toDouble()
    fun l(c: String): Long? = (values[c] as? Number)?.toLong()
    fun i(c: String): Int = (values[c] as? Number)?.toInt() ?: 0
    fun b(c: String): Boolean = i(c) != 0
}

/**
 * Everything lives in one SQLCipher-encrypted database on the phone:
 * Plaid keys, access tokens, accounts, transactions, budgets, goals.
 */
class Db private constructor(private val sql: SQLiteDatabase) {

    fun rows(query: String, vararg args: Any?): List<Row> {
        val c: Cursor = sql.rawQuery(query, *args)
        c.use {
            val out = ArrayList<Row>(it.count.coerceAtLeast(0))
            val names = it.columnNames
            while (it.moveToNext()) {
                val m = HashMap<String, Any?>(names.size)
                for (i in names.indices) {
                    m[names[i]] = when (it.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> null
                        Cursor.FIELD_TYPE_INTEGER -> it.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> it.getDouble(i)
                        Cursor.FIELD_TYPE_BLOB -> it.getBlob(i)
                        else -> it.getString(i)
                    }
                }
                out.add(Row(m))
            }
            return out
        }
    }

    fun one(query: String, vararg args: Any?): Row? = rows(query, *args).firstOrNull()

    fun scalarDouble(query: String, vararg args: Any?): Double = one(query, *args)?.values?.values?.firstOrNull()
        .let { (it as? Number)?.toDouble() ?: 0.0 }

    fun exec(query: String, vararg args: Any?) {
        if (args.isEmpty()) sql.execSQL(query) else sql.execSQL(query, arrayOf(*args))
    }

    fun <T> tx(block: () -> T): T {
        sql.beginTransaction()
        try {
            val r = block()
            sql.setTransactionSuccessful()
            return r
        } finally {
            sql.endTransaction()
        }
    }

    fun setting(key: String): String? = one("SELECT value FROM settings WHERE key = ?", key)?.s("value")

    fun setSetting(key: String, value: String?) {
        if (value == null) exec("DELETE FROM settings WHERE key = ?", key)
        else exec("INSERT INTO settings(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value", key, value)
    }

    fun columns(table: String): Set<String> = rows("PRAGMA table_info($table)").mapNotNull { it.s("name") }.toSet()

    /** Deletes every row and puts the defaults back (used by "Erase all data" and before a restore). */
    fun wipe() = tx {
        for (t in TABLES.reversed()) exec("DELETE FROM $t")
        exec("DELETE FROM sync_log")
        seed()
    }

    private fun migrate() {
        val version = one("PRAGMA user_version")?.values?.values?.firstOrNull() as? Long ?: 0L
        if (version < 1) {
            tx {
                SCHEMA.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { sql.execSQL(it) }
                seed()
            }
            sql.execSQL("PRAGMA user_version = 1")
        }
        if (version < 2) {
            // v2: richer rules, tags, exclude from budget, renamed merchants, rollover, card rewards, investment history.
            tx { V2.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { sql.execSQL(it) } }
            sql.execSQL("PRAGMA user_version = 2")
        }
        if (version < 3) {
            // v3: colors you pick for categories and accounts (NULL = automatic).
            tx { V3.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { sql.execSQL(it) } }
            sql.execSQL("PRAGMA user_version = 3")
        }
        if (version < 4) {
            // v4: your nickname for an account, shown everywhere but the Accounts and Connections pages.
            sql.execSQL("ALTER TABLE accounts ADD COLUMN nickname TEXT")
            sql.execSQL("PRAGMA user_version = 4")
        }
        if (version < 5) {
            // v5: card-linked offers (Chase Offers, Capital One Offers…) that you add or read from a screenshot.
            tx {
                sql.execSQL("CREATE TABLE card_offers (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id TEXT NOT NULL, " +
                    "merchant TEXT NOT NULL, reward TEXT NOT NULL, percent REAL, fixed REAL, min_spend REAL, max_back REAL, " +
                    "expires TEXT, added INTEGER NOT NULL DEFAULT 0, note TEXT, created_at TEXT NOT NULL)")
                sql.execSQL("CREATE INDEX card_offers_account ON card_offers(account_id)")
            }
            sql.execSQL("PRAGMA user_version = 5")
        }
        if (version < 6) {
            // v6: the day each saved price is from, so a day's gain or loss lands on the right trading day.
            sql.execSQL("ALTER TABLE holdings_daily ADD COLUMN price_as_of TEXT")
            sql.execSQL("PRAGMA user_version = 6")
        }
    }

    private fun seed() {
        for (c in Categorizer.DEFAULT_CATEGORIES) {
            exec("INSERT OR IGNORE INTO categories(name, kind, budget_group) VALUES (?, ?, ?)", c.name, c.kind, c.group)
        }
        if (setting("client_user_id") == null) setSetting("client_user_id", UUID.randomUUID().toString())
        if (setting("plaid_env") == null) setSetting("plaid_env", "sandbox")
    }

    companion object {
        const val SCHEMA_VERSION = 6
        const val ITEM_CAP_DEFAULT = 10

        /** Restore/backup order: parents before children. */
        val TABLES = listOf(
            "settings", "categories", "rules", "items", "accounts", "transactions", "card_details",
            "securities", "holdings", "balances_daily", "networth_daily", "goals", "recurring", "alerts",
            "tags", "transaction_tags", "card_programs", "card_rates", "investment_daily", "holdings_daily", "card_offers",
        )

        @Volatile private var instance: Db? = null

        fun get(context: Context): Db = instance ?: synchronized(this) {
            instance ?: open(context.applicationContext).also { instance = it }
        }

        private fun open(context: Context): Db {
            System.loadLibrary("sqlcipher")
            val file = context.getDatabasePath("whyuspendmf.db")
            file.parentFile?.mkdirs()
            val key = KeyVault.databaseKey(context)
            val db = SQLiteDatabase.openOrCreateDatabase(file, key, null, null)
            key.fill(0)
            db.execSQL("PRAGMA foreign_keys = ON")
            return Db(db).also { it.migrate() }
        }

        private val V3 = """
ALTER TABLE categories ADD COLUMN color INTEGER;
ALTER TABLE accounts ADD COLUMN color INTEGER
"""

        private val V2 = """
CREATE TABLE rules_v2 (
  id INTEGER PRIMARY KEY AUTOINCREMENT, match_type TEXT NOT NULL DEFAULT 'any', pattern TEXT NOT NULL DEFAULT '',
  account_id TEXT, amount_min REAL, amount_max REAL,
  category TEXT REFERENCES categories(name) ON UPDATE CASCADE ON DELETE SET NULL,
  rename_to TEXT, tag TEXT, exclude INTEGER NOT NULL DEFAULT 0, priority INTEGER NOT NULL DEFAULT 100,
  created_at TEXT NOT NULL DEFAULT (datetime('now')));
INSERT INTO rules_v2(id, match_type, pattern, category, priority) SELECT id, match_type, pattern, category, priority FROM rules;
DROP TABLE rules;
ALTER TABLE rules_v2 RENAME TO rules;
ALTER TABLE transactions ADD COLUMN display_name TEXT;
ALTER TABLE transactions ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0;
CREATE TABLE tags (name TEXT PRIMARY KEY COLLATE NOCASE, created_at TEXT NOT NULL DEFAULT (datetime('now')));
CREATE TABLE transaction_tags (
  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
  tag TEXT NOT NULL COLLATE NOCASE REFERENCES tags(name) ON UPDATE CASCADE ON DELETE CASCADE,
  PRIMARY KEY (transaction_id, tag));
CREATE INDEX idx_txn_tags_tag ON transaction_tags(tag);
ALTER TABLE categories ADD COLUMN rollover INTEGER NOT NULL DEFAULT 0;
ALTER TABLE categories ADD COLUMN rollover_start TEXT;
ALTER TABLE categories ADD COLUMN rollover_balance REAL NOT NULL DEFAULT 0;
ALTER TABLE categories ADD COLUMN custom INTEGER NOT NULL DEFAULT 0;
CREATE TABLE card_programs (
  account_id TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  preset TEXT, variant TEXT, choice TEXT, boost REAL NOT NULL DEFAULT 0, point_cents REAL);
CREATE TABLE card_rates (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE, category TEXT NOT NULL, rate REAL NOT NULL,
  PRIMARY KEY (account_id, category));
CREATE TABLE investment_daily (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE, date TEXT NOT NULL, value REAL, cost_basis REAL,
  PRIMARY KEY (account_id, date));
CREATE TABLE holdings_daily (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE, security_id TEXT NOT NULL, date TEXT NOT NULL,
  quantity REAL, price REAL, value REAL, cost_basis REAL, PRIMARY KEY (account_id, security_id, date));
INSERT OR IGNORE INTO investment_daily(account_id, date, value)
  SELECT b.account_id, b.date, b.current FROM balances_daily b JOIN accounts a ON a.id = b.account_id
  WHERE a.type IN ('investment', 'brokerage')
"""

        private val SCHEMA = """
CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE categories (
  name TEXT PRIMARY KEY, kind TEXT NOT NULL, budget_group TEXT NOT NULL DEFAULT 'flexible',
  monthly_budget REAL NOT NULL DEFAULT 0, hidden INTEGER NOT NULL DEFAULT 0);
CREATE TABLE rules (
  id INTEGER PRIMARY KEY AUTOINCREMENT, match_type TEXT NOT NULL, pattern TEXT NOT NULL,
  category TEXT NOT NULL REFERENCES categories(name) ON UPDATE CASCADE ON DELETE CASCADE,
  priority INTEGER NOT NULL DEFAULT 100, UNIQUE (match_type, pattern));
CREATE TABLE items (
  id TEXT PRIMARY KEY, institution_id TEXT, institution_name TEXT,
  access_token TEXT NOT NULL, mode TEXT NOT NULL, products TEXT NOT NULL DEFAULT '',
  cursor TEXT, status TEXT NOT NULL DEFAULT 'ok', error_code TEXT,
  created_at TEXT NOT NULL DEFAULT (datetime('now')), last_sync_at TEXT);
CREATE TABLE accounts (
  id TEXT PRIMARY KEY, item_id TEXT REFERENCES items(id) ON DELETE CASCADE,
  name TEXT, official_name TEXT, mask TEXT, type TEXT, subtype TEXT,
  current REAL, available REAL, credit_limit REAL, currency TEXT DEFAULT 'USD',
  manual INTEGER NOT NULL DEFAULT 0, hidden INTEGER NOT NULL DEFAULT 0, updated_at TEXT);
CREATE TABLE transactions (
  id TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  date TEXT NOT NULL, authorized_date TEXT, amount REAL NOT NULL,
  name TEXT, merchant_name TEXT, pfc_primary TEXT, pfc_detailed TEXT,
  category TEXT, category_locked INTEGER NOT NULL DEFAULT 0, notes TEXT,
  pending INTEGER NOT NULL DEFAULT 0, pending_transaction_id TEXT,
  is_transfer INTEGER NOT NULL DEFAULT 0, transfer_pair_id TEXT, currency TEXT,
  updated_at TEXT NOT NULL DEFAULT (datetime('now')));
CREATE INDEX idx_txn_date ON transactions(date);
CREATE INDEX idx_txn_account ON transactions(account_id, date);
CREATE TABLE card_details (
  account_id TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  last_statement_balance REAL, last_statement_issue_date TEXT, minimum_payment REAL,
  next_payment_due_date TEXT, last_payment_date TEXT, last_payment_amount REAL,
  purchase_apr REAL, is_overdue INTEGER, updated_at TEXT);
CREATE TABLE securities (
  id TEXT PRIMARY KEY, name TEXT, ticker TEXT, type TEXT, close_price REAL, close_price_as_of TEXT);
CREATE TABLE holdings (
  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE, security_id TEXT NOT NULL,
  quantity REAL, institution_price REAL, institution_value REAL, cost_basis REAL, updated_at TEXT,
  PRIMARY KEY (account_id, security_id));
CREATE TABLE balances_daily (account_id TEXT NOT NULL, date TEXT NOT NULL, current REAL, PRIMARY KEY (account_id, date));
CREATE TABLE networth_daily (date TEXT PRIMARY KEY, assets REAL, liabilities REAL, net REAL);
CREATE TABLE goals (
  id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, target REAL NOT NULL, target_date TEXT,
  account_ids TEXT NOT NULL DEFAULT '', baseline REAL NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL DEFAULT (datetime('now')));
CREATE TABLE recurring (
  id TEXT PRIMARY KEY, name TEXT, account_id TEXT, category TEXT, cadence TEXT, amount REAL,
  varies INTEGER NOT NULL DEFAULT 0, last_date TEXT, next_date TEXT, hidden INTEGER NOT NULL DEFAULT 0);
CREATE TABLE alerts (
  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, message TEXT NOT NULL,
  account_id TEXT, item_id TEXT, dedupe_key TEXT UNIQUE,
  created_at TEXT NOT NULL DEFAULT (datetime('now')), read INTEGER NOT NULL DEFAULT 0);
CREATE TABLE sync_log (
  id INTEGER PRIMARY KEY AUTOINCREMENT, item_id TEXT, started_at TEXT, finished_at TEXT, ok INTEGER,
  added INTEGER, modified INTEGER, removed INTEGER, error TEXT)
"""
    }
}
