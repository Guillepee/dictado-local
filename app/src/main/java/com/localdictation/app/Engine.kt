package com.localdictation.app

import java.io.File
import org.json.JSONArray

/** Independent of Android capture and UI. A new runtime implements this contract. */
interface SpeechEngine {
    val id: String
    fun transcribe(samples: FloatArray, language: String, files: ModelFiles): String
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
    override fun transcribe(samples: FloatArray, language: String, files: ModelFiles): String {
        require(samples.isNotEmpty()) { "No hay audio" }
        require(files.acoustic.isFile && files.vad.isFile) { "Importá el modelo y VAD" }
        val groups = JSONArray(NativeTinyAsr.transcribe(files.acoustic.path, files.vad.path, language, samples)
            .toString(Charsets.UTF_8))
        val text = StringBuilder()
        for (i in 0 until groups.length()) {
            val words = groups.getJSONArray(i)
            for (j in 0 until words.length()) {
                val word = words.getJSONObject(j)
                val token = word.getString("text")
                if (text.isNotEmpty() && !word.optBoolean("join", false)) text.append(' ')
                text.append(token)
            }
        }
        return text.toString().trim()
    }
}
internal object NativeTinyAsr {
    init { System.loadLibrary("dictado_native") }
    external fun transcribe(model: String, vad: String, language: String, audio: FloatArray): ByteArray
}
