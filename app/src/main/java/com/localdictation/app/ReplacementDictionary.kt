package com.localdictation.app

data class ReplacementRule(val heard: String, val replacement: String, val enabled: Boolean = true)

/** Pure text transformation. One pass: replacements are never processed again. */
class ReplacementDictionary(rules: List<ReplacementRule>, enabled: Boolean = true) {
    private val active = if (enabled) rules.filter { it.enabled && valid(it) }
        .distinctBy { it.heard.lowercase(java.util.Locale.ROOT) }
        .sortedByDescending { it.heard.length } else emptyList()
    private val pattern = active.takeIf { it.isNotEmpty() }?.let { items ->
        val alternatives = items.joinToString("|") { "(" + Regex.escape(it.heard) + ")" }
        Regex("(?<![\\p{L}\\p{M}\\p{N}_])(?:$alternatives)(?![\\p{L}\\p{M}\\p{N}_])", RegexOption.IGNORE_CASE)
    }

    fun apply(text: String): String = pattern?.replace(text) { match ->
        val index = active.indices.first { match.groups[it + 1] != null }
        active[index].replacement
    } ?: text

    companion object {
        const val MAX_RULES = 200
        const val MAX_LENGTH = 120

        fun valid(rule: ReplacementRule): Boolean =
            rule.heard.isNotBlank() && rule.replacement.isNotBlank() &&
            rule.heard == rule.heard.trim() && rule.replacement == rule.replacement.trim() &&
            rule.heard.length <= MAX_LENGTH && rule.replacement.length <= MAX_LENGTH &&
            rule.heard.none { it == '\n' || it == '\r' } &&
            rule.replacement.none { it == '\n' || it == '\r' }
    }
}
