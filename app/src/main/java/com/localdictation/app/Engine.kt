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

class TinyAsrEngine : StreamingSpeechEngine {
    override val id = "tinyasr"
    override fun transcribe(samples: FloatArray, language: String, files: ModelFiles, punctuation: PunctuationMode): String {
        require(samples.isNotEmpty()) { "No hay audio" }
        require(files.acoustic.isFile && files.vad.isFile) { "Importá el modelo y VAD" }
        val groups = JSONArray(NativeTinyAsr.transcribe(files.acoustic.path, files.vad.path, language, samples)
            .toString(Charsets.UTF_8))
        val pieces = List(groups.length()) { i -> parseWords(groups.getJSONArray(i)) }
        return PunctuationFormatter.format(pieces, language, punctuation)
    }

    override fun openStreaming(language: String, files: ModelFiles, punctuation: PunctuationMode): LiveSpeechSession {
        require(files.acoustic.isFile && files.vad.isFile) { "Importá el modelo y VAD" }
        return TinyAsrLiveSession(files, language, punctuation)
    }
}

private fun parseWords(words: JSONArray): List<TimedWord> = List(words.length()) { j ->
    val word = words.getJSONObject(j)
    TimedWord(word.getString("text"), word.optBoolean("join", false),
        word.optDouble("start", Double.NaN), word.optDouble("end", Double.NaN))
}

private class TinyAsrLiveSession(files: ModelFiles, language: String, punctuation: PunctuationMode) : LiveSpeechSession {
    private val text = LiveTranscript(language, punctuation)
    private var handle = NativeTinyAsr.streamOpen(files.acoustic.path, files.vad.path, language)
    private var finished = false
    init { check(handle != 0L) { "No se pudo iniciar la sesión" } }

    private fun consume(bytes: ByteArray) {
        val events = JSONArray(bytes.toString(Charsets.UTF_8))
        for (i in 0 until events.length()) {
            val event = events.getJSONObject(i)
            when (event.getString("type")) {
                "commit" -> text.commit(parseWords(event.getJSONArray("words")))
                "replace" -> text.replace(parseWords(event.getJSONArray("words")))
                "partial" -> text.partial(parseWords(event.getJSONArray("open")), parseWords(event.getJSONArray("tail")))
            }
        }
    }

    override fun push(samples: FloatArray): String {
        check(!finished && handle != 0L)
        consume(NativeTinyAsr.streamPush(handle, samples))
        return text.preview()
    }

    override fun finish(): String {
        check(!finished && handle != 0L)
        finished = true
        consume(NativeTinyAsr.streamFinish(handle))
        return text.finalText()
    }

    override fun close() {
        if (handle != 0L) {
            NativeTinyAsr.streamClose(handle)
            handle = 0L
        }
    }
}
internal object NativeTinyAsr {
    init { System.loadLibrary("dictado_native") }
    external fun transcribe(model: String, vad: String, language: String, audio: FloatArray): ByteArray
    external fun streamOpen(model: String, vad: String, language: String): Long
    external fun streamPush(handle: Long, samples: FloatArray): ByteArray
    external fun streamFinish(handle: Long): ByteArray
    external fun streamClose(handle: Long)
}
