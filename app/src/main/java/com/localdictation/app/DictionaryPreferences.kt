package com.localdictation.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Only explicit user-entered rules are stored. Dictated text is never persisted here. */
class DictionaryPreferences(private val prefs: SharedPreferences) {
    var enabled: Boolean
        get() = prefs.getBoolean("dictionary_enabled", true)
        set(value) { prefs.edit().putBoolean("dictionary_enabled", value).apply() }

    fun rules(): List<ReplacementRule> = runCatching {
        val array = JSONArray(prefs.getString("dictionary_rules", "[]") ?: "[]")
        (0 until minOf(array.length(), ReplacementDictionary.MAX_RULES)).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            ReplacementRule(obj.optString("heard"), obj.optString("replacement"), obj.optBoolean("enabled", true))
                .takeIf { ReplacementDictionary.valid(it) }
        }
    }.getOrDefault(emptyList())

    fun save(rules: List<ReplacementRule>) {
        require(rules.size <= ReplacementDictionary.MAX_RULES && rules.all { ReplacementDictionary.valid(it) })
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(JSONObject().put("heard", rule.heard).put("replacement", rule.replacement).put("enabled", rule.enabled))
        }
        prefs.edit().putString("dictionary_rules", array.toString()).apply()
    }

    fun snapshot() = ReplacementDictionary(rules(), enabled)
}
