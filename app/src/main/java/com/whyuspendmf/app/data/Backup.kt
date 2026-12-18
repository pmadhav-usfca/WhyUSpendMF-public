package com.whyuspendmf.app.data

import com.whyuspendmf.app.core.BackupCrypto
import com.whyuspendmf.app.core.Csv
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class BackupInfo(val exportedAt: String, val transactions: Int, val connections: Int, val accounts: Int)

/**
 * Move to a new phone without re-linking: the backup holds everything, including your Plaid
 * keys and connection tokens, so restored connections keep working and use no new Trial slots.
 * Because of that, the file is always encrypted with your passphrase (see BackupCrypto).
 */
object Backup {
    const val FORMAT = "WhyUSpendMF-backup"
    const val VERSION = 1

    fun export(db: Db, passphrase: CharArray): ByteArray {
        val tables = JSONObject()
        for (t in Db.TABLES) {
            val arr = JSONArray()
            for (r in db.rows("SELECT * FROM $t")) {
                val o = JSONObject()
                for ((k, v) in r.values) {
                    o.put(k, when (v) {
                        null -> JSONObject.NULL
                        is ByteArray -> android.util.Base64.encodeToString(v, android.util.Base64.NO_WRAP)
                        else -> v
                    })
                }
                arr.put(o)
            }
            tables.put(t, arr)
        }
        val root = JSONObject()
            .put("format", FORMAT).put("version", VERSION).put("schema", Db.SCHEMA_VERSION)
            .put("exported_at", Instant.now().toString()).put("tables", tables)
        return BackupCrypto.encrypt(root.toString().toByteArray(Charsets.UTF_8), passphrase)
    }

    /** Decrypts and checks the file without changing anything. */
    fun inspect(file: ByteArray, passphrase: CharArray): Pair<JSONObject, BackupInfo> {
        val root = JSONObject(String(BackupCrypto.decrypt(file, passphrase), Charsets.UTF_8))
        if (root.optString("format") != FORMAT) throw BackupCrypto.NotABackup()
        if (root.optInt("version") > VERSION || root.optInt("schema") > Db.SCHEMA_VERSION) {
            throw IllegalStateException("This backup is from a newer WhyUSpendMF. Update the app first.")
        }
        val t = root.getJSONObject("tables")
        return root to BackupInfo(root.optString("exported_at"),
            t.optJSONArray("transactions")?.length() ?: 0, t.optJSONArray("items")?.length() ?: 0,
            t.optJSONArray("accounts")?.length() ?: 0)
    }

    /** Replaces everything on this phone with the backup, in one transaction (all or nothing). */
    fun restore(db: Db, file: ByteArray, passphrase: CharArray): BackupInfo {
        val (root, info) = inspect(file, passphrase)
        val tables = root.getJSONObject("tables")
        db.tx {
            for (t in Db.TABLES.reversed()) db.exec("DELETE FROM $t")
            db.exec("DELETE FROM sync_log")
            for (t in Db.TABLES) {
                val allowed = db.columns(t)                       // never trust column names from a file
                val rows = tables.optJSONArray(t) ?: continue
                for (i in 0 until rows.length()) {
                    val o = rows.getJSONObject(i)
                    val cols = o.keys().asSequence().filter { it in allowed }.toList()
                    if (cols.isEmpty()) continue
                    val values = cols.map { if (o.isNull(it)) null else o.get(it) }.toTypedArray()
                    db.exec("INSERT INTO $t (${cols.joinToString(",")}) VALUES (${cols.joinToString(",") { "?" }})", *values)
                }
            }
        }
        return info
    }

    /** Plain CSV of every transaction for spreadsheets. Not encrypted. */
    fun transactionsCsv(db: Db): ByteArray {
        val sb = StringBuilder()
        sb.append(Csv.row(listOf("date", "institution", "account", "mask", "description", "merchant", "amount",
            "category", "pending", "transfer", "notes"))).append('\n')
        for (r in db.rows("SELECT t.date, i.institution_name, COALESCE(NULLIF(TRIM(a.nickname), ''), a.name) AS account, a.mask, t.name, t.merchant_name, " +
            "-t.amount AS amount, t.category, t.pending, t.is_transfer, t.notes FROM transactions t " +
            "JOIN accounts a ON a.id = t.account_id LEFT JOIN items i ON i.id = a.item_id ORDER BY t.date")) {
            sb.append(Csv.row(listOf(r.s("date"), r.s("institution_name"), r.s("account"), r.s("mask"), r.s("name"),
                r.s("merchant_name"), r.d("amount"), r.s("category"), if (r.b("pending")) "yes" else "",
                if (r.b("is_transfer")) "yes" else "", r.s("notes")))).append('\n')
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}
