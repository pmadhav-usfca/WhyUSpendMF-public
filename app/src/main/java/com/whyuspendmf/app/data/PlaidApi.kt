package com.whyuspendmf.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class PlaidException(
    val status: Int, val type: String, val code: String, message: String, val displayMessage: String?,
) : Exception(message) {
    val needsRelink: Boolean get() = code in RELINK_CODES
    val retryable: Boolean get() = status >= 500 || code in RETRYABLE
    val friendly: String get() = displayMessage?.ifBlank { null } ?: "$code: $message"

    companion object {
        val RELINK_CODES = setOf("ITEM_LOGIN_REQUIRED", "PENDING_EXPIRATION", "PENDING_DISCONNECT",
            "INVALID_UPDATED_USERNAME", "USER_PERMISSION_REVOKED", "ACCESS_NOT_GRANTED")
        private val RETRYABLE = setOf("RATE_LIMIT_EXCEEDED", "INTERNAL_SERVER_ERROR", "PLANNED_MAINTENANCE")
    }
}

/**
 * Calls Plaid directly from the phone. The app only talks to plaid.com hosts, only over
 * HTTPS, and only asks for read-only products. Keys come from the encrypted database.
 */
class PlaidApi(private val clientId: String, private val secret: String, env: String) {
    private val base = if (env == "production") "https://production.plaid.com" else "https://sandbox.plaid.com"

    private suspend fun post(path: String, body: JSONObject, retries: Int = 3): JSONObject = withContext(Dispatchers.IO) {
        body.put("client_id", clientId).put("secret", secret)
        var wait = 1_000L
        var attempt = 0
        while (true) {
            try {
                val req = Request.Builder().url(base + path)
                    .header("Plaid-Version", PLAID_VERSION)
                    .post(body.toString().toRequestBody(JSON))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) return@withContext JSONObject(text)
                    val err = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                    val ex = PlaidException(resp.code, err.str("error_type") ?: "API_ERROR",
                        err.str("error_code") ?: "HTTP_${resp.code}", err.str("error_message") ?: "request failed",
                        err.str("display_message"))
                    if (!ex.retryable || attempt >= retries) throw ex
                }
            } catch (e: IOException) {
                if (attempt >= retries) throw e
            }
            attempt++
            delay(wait)
            wait *= 2
        }
        @Suppress("UNREACHABLE_CODE")
        JSONObject()
    }

    suspend fun linkTokenCreate(userId: String, mode: String?, packageName: String, accessToken: String?): String {
        val b = JSONObject()
            .put("client_name", "WhyUSpendMF")
            .put("language", "en")
            .put("country_codes", JSONArray().put("US"))
            .put("user", JSONObject().put("client_user_id", userId))
            .put("android_package_name", packageName)
        if (accessToken != null) {
            b.put("access_token", accessToken)               // update mode: same Item, no new Trial slot
            if (mode == MODE_ADD_INVESTMENTS) {
                // Ask for consent to Investments on this login and let the user tick the brokerage, 401(k) or HSA
                // accounts that weren't shared the first time. Update mode takes no `products` (Plaid docs).
                b.put("additional_consented_products", JSONArray().put("investments"))
                    .put("update", JSONObject().put("account_selection_enabled", true))
            }
        } else if (mode == "investments") {
            b.put("products", JSONArray().put("investments")).put("optional_products", JSONArray().put("transactions"))
                .put("transactions", JSONObject().put("days_requested", 730))
        } else {
            b.put("products", JSONArray().put("transactions")).put("optional_products", JSONArray().put("liabilities"))
                .put("transactions", JSONObject().put("days_requested", 730))
        }
        return post("/link/token/create", b).getString("link_token")
    }

    suspend fun exchange(publicToken: String): JSONObject = post("/item/public_token/exchange", JSONObject().put("public_token", publicToken))
    suspend fun itemGet(token: String) = post("/item/get", at(token))
    suspend fun itemRemove(token: String) = post("/item/remove", at(token))
    suspend fun accountsGet(token: String) = post("/accounts/get", at(token))
    suspend fun balanceGet(token: String) = post("/accounts/balance/get", at(token))
    suspend fun liabilitiesGet(token: String) = post("/liabilities/get", at(token))
    suspend fun holdingsGet(token: String) = post("/investments/holdings/get", at(token))
    suspend fun transactionsRefresh(token: String) = post("/transactions/refresh", at(token))
    suspend fun investmentsRefresh(token: String) = post("/investments/refresh", at(token))

    suspend fun transactionsSync(token: String, cursor: String?): JSONObject {
        val b = at(token).put("count", 500).put("options", JSONObject().put("include_personal_finance_category", true))
        if (cursor != null) b.put("cursor", cursor)
        return post("/transactions/sync", b)
    }

    private fun at(token: String) = JSONObject().put("access_token", token)

    companion object {
        const val PLAID_VERSION = "2020-09-14"
        /** Link mode for "Add investments to this connection" (update mode on an existing login). */
        const val MODE_ADD_INVESTMENTS = "add_investments"
        private val JSON = "application/json".toMediaType()
        private val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()

        fun fromSettings(db: Db): PlaidApi? {
            val id = db.setting("plaid_client_id")?.ifBlank { null } ?: return null
            val env = db.setting("plaid_env") ?: "sandbox"
            val secret = db.setting(if (env == "production") "plaid_secret_production" else "plaid_secret_sandbox")
                ?.ifBlank { null } ?: return null
            return PlaidApi(id, secret, env)
        }
    }
}

// --- org.json helpers (null-safe; optString would turn JSON null into "null") ----------
fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
fun JSONObject.dbl(k: String): Double? = if (isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }
fun JSONObject.bool(k: String): Boolean? = if (isNull(k)) null else optBoolean(k)
fun JSONObject.objects(k: String): List<JSONObject> {
    val a = optJSONArray(k) ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}
fun JSONObject.strings(k: String): List<String> {
    val a = optJSONArray(k) ?: return emptyList()
    return (0 until a.length()).mapNotNull { if (a.isNull(it)) null else a.optString(it) }
}
