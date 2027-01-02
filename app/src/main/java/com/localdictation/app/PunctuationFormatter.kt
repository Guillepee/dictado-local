package com.localdictation.app

/** Formatting is deterministic, local, and independent of Android or the ASR runtime. */
enum class PunctuationMode(val label: String, val pauseSeconds: Double?) {
    NATURAL("Natural", 0.75),
    ORIGINAL("Original del modelo", null),
    FLUID("Fluida", 1.5);
    companion object {
        const val PREF_KEY = "punctuation_mode"
        fun fromPreference(value: String?) = values().firstOrNull { it.name == value } ?: NATURAL
    }
}

data class TimedWord(val text: String, val join: Boolean = false,
                     val start: Double = Double.NaN, val end: Double = Double.NaN)

object PunctuationFormatter {
    // Only lowercase known common continuation words, never arbitrary names/acronyms.
    private val commonSpanish = setOf(
        "a", "al", "algo", "ahora", "además", "así", "aunque", "bien", "como", "cómo",
        "con", "contra", "cuando", "cuándo", "de", "del", "desde", "donde", "dónde",
        "el", "ella", "ellos", "ellas", "en", "entonces", "entre", "es", "esa", "ese",
        "eso", "esta", "este", "esto", "está", "están", "estoy", "fue", "hay",
        "hasta", "la", "las", "le", "les", "lo", "los", "luego", "más", "me", "mi",
        "mis", "muy", "ni", "no", "nos", "o", "para", "pero", "por", "porque", "pues",
        "que", "qué", "quien", "quién", "se", "si", "sí", "sin", "sobre", "son", "su",
        "sus", "también", "tampoco", "te", "tengo", "tiene", "todo", "tu", "tú", "un",
        "una", "uno", "unos", "unas", "vamos", "voy", "y", "ya", "yo", "quiero", "puedo",
        "podemos", "hace", "hacer", "hacemos", "había", "era", "sería", "bueno",
        "vos", "sos", "tenés", "podés", "querés", "sabés", "hacés", "decís", "venís", "andás",
        "mirá", "escuchá", "fijate", "dale", "che", "acá", "allá"
    )
    private val abbreviations = setOf(
        "sr", "sra", "srta", "dr", "dra", "ud", "uds", "etc", "av", "pág", "págs",
        "núm", "nro", "aprox", "prof", "lic", "ing", "atte", "art", "ej", "tel",
        "d", "dña", "vs", "ref", "fig", "cap", "vol", "p", "a", "m"
    )

    fun format(pieces: List<List<TimedWord>>, language: String, mode: PunctuationMode): String {
        val nonEmpty = pieces.map { it.filter { word -> word.text.isNotEmpty() }.toMutableList() }
            .filter { it.isNotEmpty() }
        // This heuristic is deliberately limited to Spanish; other languages keep native punctuation.
        val pauseLimit = mode.pauseSeconds
        if (pauseLimit != null &&
            (language.equals("es", true) || language.startsWith("es-", true))) {
            for (i in 0 until nonEmpty.lastIndex) {
                val prev = nonEmpty[i]
                val next = nonEmpty[i + 1]
                if (prev.isEmpty() || next.isEmpty()) continue
                val last = prev.last()
                val first = next.first()
                // Inverted opening punctuation signals a new question/exclamation.
                if (first.join || first.text.firstOrNull()?.isLetter() != true) continue
                val separatePeriod = last.text == "." && last.join && prev.size >= 2
                val lexical = if (separatePeriod) prev[prev.lastIndex - 1] else last
                val stem = if (separatePeriod) lexical.text else lexical.text.removeSuffix(".")
                if (!separatePeriod && (!last.text.endsWith(".") || last.text.endsWith(".."))) continue
                // Preserve ellipses, acronyms/initials, abbreviations, decimals and other symbols.
                if (!stem.all { it.isLetter() || it == '-' || it == '’' || it == '\'' } ||
                    stem.length <= 1 || stem.lowercase() in abbreviations ||
                    stem.all { !it.isLetter() || it.isUpperCase() }) continue
                val gap = first.start - lexical.end
                if (!first.start.isFinite() || !lexical.end.isFinite() || first.start < 0.0 ||
                    lexical.end < 0.0 || gap < -0.05 || gap > pauseLimit) continue
                if (separatePeriod) prev.removeAt(prev.lastIndex)
                else prev[prev.lastIndex] = last.copy(text = stem)
                val firstWord = first.text.takeWhile { it.isLetter() }
                if (firstWord.lowercase() in commonSpanish && firstWord.drop(1).none { it.isUpperCase() }) {
                    next[0] = first.copy(text = first.text.replaceFirstChar { it.lowercaseChar() })
                }
            }
        }
        val text = StringBuilder()
        for (piece in nonEmpty) for (word in piece) {
            if (text.isNotEmpty() && !word.join) text.append(' ')
            text.append(word.text)
        }
        return text.toString().trim()
    }
}
