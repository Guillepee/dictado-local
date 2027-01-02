package com.localdictation.app

import java.text.Normalizer
import java.util.Locale

/** Explicit opt-in Spanish text commands; never performs actions or submits messages. */
internal object VoiceCommands {
    const val PREF_KEY = "voice_commands_enabled"
    const val HELP = "Con la opción activada y el idioma español seleccionado:\n\n" +
        "Nueva línea → salto de línea\nNuevo párrafo → dos saltos de línea\n\n" +
        "Comando coma → ,\nComando punto → .\nComando punto y coma → ;\n" +
        "Comando dos puntos → :\nComando puntos suspensivos → …\n" +
        "Comando abrir interrogación → ¿\nComando cerrar interrogación → ?\n" +
        "Comando abrir exclamación → ¡\nComando cerrar exclamación → !\n\n" +
        "También podés decir abrir/cerrar interrogante.\n\n" +
        "Las palabras de puntuación sin el prefijo comando se conservan como texto. " +
        "Los comandos solo modifican el dictado actual; no ejecutan acciones en otras apps."

    private const val WORD = "\\p{L}\\p{M}\\p{N}_"
    private const val SEP = "[\\s.,;:]+"
    private val phrase = Regex(
        "(?<![$WORD])(?:(?:comando$SEP)?(nueva${SEP}l[ií]nea|nuevo${SEP}p[aá]rrafo)" +
            "|comando$SEP(punto${SEP}y${SEP}coma|puntos${SEP}suspensivos|dos${SEP}puntos|" +
            "abrir${SEP}(?:interrogaci[oó]n|interrogante)|cerrar${SEP}(?:interrogaci[oó]n|interrogante)|abrir${SEP}exclamaci[oó]n|" +
            "cerrar${SEP}exclamaci[oó]n|coma|punto))(?![$WORD])[.,;:!?…]*",
        RegexOption.IGNORE_CASE
    )
    private val separators = Regex(SEP)
    private val marks = Regex("\\p{M}+")
    private val generatedPunctuation = setOf('.', ',', ';', ':', '!', '?', '…')
    private val replacement = mapOf(
        "nueva linea" to "\n", "nuevo parrafo" to "\n\n",
        "coma" to ",", "punto" to ".", "punto y coma" to ";", "dos puntos" to ":",
        "puntos suspensivos" to "…", "abrir interrogacion" to "¿", "cerrar interrogacion" to "?",
        "abrir interrogante" to "¿", "cerrar interrogante" to "?",
        "abrir exclamacion" to "¡", "cerrar exclamacion" to "!"
    )
    private fun key(value: String): String = marks.replace(
        Normalizer.normalize(separators.replace(value, " ").lowercase(Locale.ROOT), Normalizer.Form.NFD), "")

    fun supportsLanguage(language: String) = language.equals("es", true) || language.startsWith("es-", true)

    fun apply(text: String, language: String, enabled: Boolean): String {
        if (!enabled || !supportsLanguage(language)) return text
        val out = StringBuilder(text.length)
        var cursor = 0
        var prior: String? = null
        fun appendSegment(raw: String) {
            var segment = if (prior?.endsWith('\n') == true || prior == "¿" || prior == "¡")
                raw.trimStart(' ', '\t') else raw
            // TinyASR may already add the same opening mark to the next spoken words.
            if (prior == "¿" && segment.startsWith("¿")) segment = segment.removePrefix("¿").trimStart(' ', '\t')
            if (prior == "¡" && segment.startsWith("¡")) segment = segment.removePrefix("¡").trimStart(' ', '\t')
            if (segment.isNotEmpty() && prior?.let { it in listOf(",", ".", ";", ":", "…", "?", "!") } == true &&
                segment.first().isLetterOrDigit()) out.append(' ')
            out.append(segment)
        }
        for (match in phrase.findAll(text)) {
            val spoken = match.groups[1]?.value ?: match.groups[2]?.value ?: continue
            val command = replacement[key(spoken)] ?: continue
            var segment = text.substring(cursor, match.range.first).trimEnd(' ', '\t')
            val opening = command == "¿" || command == "¡"
            // Replace punctuation immediately before explicit closing marks,
            // but never remove punctuation produced by an earlier explicit command.
            if (!command.startsWith('\n') && !opening) {
                segment = segment.trimEnd { it in generatedPunctuation }.trimEnd(' ', '\t')
            }
            if (opening) segment = segment.trimEnd('¿', '¡').trimEnd(' ', '\t')
            appendSegment(segment)
            while (out.isNotEmpty() && (out.last() == ' ' || out.last() == '\t')) out.setLength(out.length - 1)
            if (opening && out.isNotEmpty() && out.last() != '\n' && !out.last().isWhitespace()) out.append(' ')
            out.append(command)
            prior = command
            cursor = match.range.last + 1
        }
        if (cursor == 0) return text
        appendSegment(text.substring(cursor))
        return out.toString()
    }
}
