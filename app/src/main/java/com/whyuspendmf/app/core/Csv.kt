package com.whyuspendmf.app.core

object Csv {
    fun row(values: List<Any?>): String = values.joinToString(",") { field(it) }

    private fun field(v: Any?): String {
        val s = when (v) {
            null -> ""
            is Double -> String.format(java.util.Locale.US, "%.2f", v)
            else -> v.toString()
        }
        // Quote when needed; also neutralise spreadsheet formulas (=, +, -, @ at the start of text).
        val safe = if (v is String && s.isNotEmpty() && s[0] in "=+-@") "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
