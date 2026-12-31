package com.localdictation.app

import java.io.File
import org.json.JSONArray

/** Independent of Android capture and UI. A new runtime implements this contract. */
interface SpeechEngine {
    val id: String
    fun transcribe(samples: FloatArray, language: String, files: ModelFiles, punctuation: PunctuationMode = PunctuationMode.NATURAL): String
}
data class ModelFiles(val acoustic: File, val vad: File)
class EngineRegistry(engines: List<SpeechEngine>) {
    private val byId = engines.associateBy { it.id }
    init { require(byId.size == engines.size) }
    val ids: Set<String> get() = byId.keys
    fun get(id: String): SpeechEngine = requireNotNull(byId[id]) { "Motor no instalado: $id" }
}

class TinyAsrEngine : SpeechEngine {
    override val id = "tinyasr"
    override fun transcribe(samples: FloatArray, language: String, files: ModelFiles, punctuation: PunctuationMode): String {
        require(samples.isNotEmpty()) { "No hay audio" }
        require(files.acoustic.isFile && files.vad.isFile) { "Importá el modelo y VAD" }
        val groups = JSONArray(NativeTinyAsr.transcribe(files.acoustic.path, files.vad.path, language, samples)
            .toString(Charsets.UTF_8))
        val pieces = List(groups.length()) { i ->
            val words = groups.getJSONArray(i)
            List(words.length()) { j ->
                val word = words.getJSONObject(j)
                TimedWord(word.getString("text"), word.optBoolean("join", false),
                    word.optDouble("start", Double.NaN), word.optDouble("end", Double.NaN))
            }
        }
        return PunctuationFormatter.format(pieces, language, punctuation)
    }
}
internal object NativeTinyAsr {
    init { System.loadLibrary("dictado_native") }
    external fun transcribe(model: String, vad: String, language: String, audio: FloatArray): ByteArray
}
