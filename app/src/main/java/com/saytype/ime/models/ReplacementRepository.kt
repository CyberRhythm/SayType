package com.saytype.ime.models

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ReplacementRepository(context: Context) {

    private val prefs = context.getSharedPreferences("saytype_prefs", Context.MODE_PRIVATE)

    fun getRules(): List<ReplacementRule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<ReplacementRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val from = obj.optString("from", "").trim()
                val to = obj.optString("to", "").trim()
                if (from.isNotEmpty() && to.isNotEmpty()) {
                    list.add(ReplacementRule(from, to))
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addRule(from: String, to: String) {
        val f = from.trim()
        val t = to.trim()
        if (f.isEmpty() || t.isEmpty()) return
        val current = getRules().filterNot { it.from.equals(f, ignoreCase = true) }.toMutableList()
        current.add(0, ReplacementRule(f, t))
        saveRules(current)
    }

    fun removeRule(from: String) {
        val updated = getRules().filterNot { it.from.equals(from.trim(), ignoreCase = true) }
        saveRules(updated)
    }

    fun buildContextBiasText(): String {
        val rules = getRules()
        if (rules.isEmpty()) return ""
        val sb = StringBuilder()
        for (r in rules) {
            if (sb.length + r.to.length + 2 > 1400) break
            if (sb.isNotEmpty()) sb.append(", ")
            sb.append(r.to)
        }
        return sb.toString()
    }

    private fun saveRules(rules: List<ReplacementRule>) {
        val arr = JSONArray()
        for (r in rules) {
            arr.put(JSONObject().apply {
                put("from", r.from)
                put("to", r.to)
            })
        }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    companion object {
        private const val KEY_RULES = "custom_replacements_json"
    }
}