package com.localdictation.app

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build

/** Captures the same PCM for batch and streaming; in streaming mode no full audio buffer is kept. */
internal object AudioCapture {
    @SuppressLint("MissingPermission")
    fun capture(recording: () -> Boolean, cancelled: () -> Boolean, onBlock: ((FloatArray) -> Unit)?): FloatArray? {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0) { "Audio no compatible" }
        val audio = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
        val maxSamples = StreamingSettings.maxSamples(onBlock != null)
        val pcm = if (onBlock == null) FloatArray(maxSamples) else null
        val blocks = onBlock?.let { PcmBlocks(it) }
        var total = 0
        try {
            check(audio.state == AudioRecord.STATE_INITIALIZED) { "Micrófono no disponible" }
            check(recording() && !cancelled()) { "Dictado detenido" }
            audio.startRecording()
            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Android no permitió grabar" }
            val shorts = ShortArray(1024)
            val floats = FloatArray(shorts.size)
            while (recording() && !cancelled() && total < maxSamples) {
                val n = audio.read(shorts, 0, minOf(shorts.size, maxSamples - total))
                check(n >= 0) { "Error del micrófono: $n" }
                if (Build.VERSION.SDK_INT >= 29 && audio.activeRecordingConfiguration?.isClientSilenced == true)
                    error("Android silenció el micrófono")
                for (i in 0 until n) floats[i] = shorts[i] / 32768f
                if (pcm != null) floats.copyInto(pcm, total, 0, n) else blocks!!.append(floats, 0, n)
                total += n
            }
        } finally {
            try {
                if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
            } finally { audio.release() }
        }
        check(!cancelled()) { "Dictado cancelado" }
        require(total > 0) { "No hay audio" }
        blocks?.flush()
        return pcm?.copyOf(total)
    }
}

internal data class DictationResult(val text: String, val finalizationMs: Long, val modelReused: Boolean? = null)

/** Both entry points share the same engine, cancellation and post-processing. */
internal fun runDictation(
    engine: SpeechEngine, language: String, models: ModelFiles, punctuation: PunctuationMode,
    dictionary: ReplacementDictionary, streaming: Boolean, voiceCommands: Boolean,
    recording: () -> Boolean, cancelled: () -> Boolean,
    onCaptured: () -> Unit, onPreview: (String) -> Unit
): DictationResult {
    fun format(text: String) = dictionary.apply(VoiceCommands.apply(text, language, voiceCommands))
    val liveEngine = engine as? StreamingSpeechEngine
    val worker = if (streaming && liveEngine != null) StreamingWorker(
        { liveEngine.openStreaming(language, models, punctuation) }, cancelled,
        { onPreview(format(it)) }
    ) else null
    try {
        val pcm = AudioCapture.capture(recording, cancelled, worker?.let { w -> { block: FloatArray -> w.submit(block) } })
        val start = android.os.SystemClock.elapsedRealtime()
        onCaptured()
        check(!cancelled()) { "Dictado cancelado" }
        val result = if (worker != null) worker.finish() else engine.transcribe(requireNotNull(pcm), language, models, punctuation)
        check(!cancelled()) { "Dictado cancelado" }
        return DictationResult(format(result), android.os.SystemClock.elapsedRealtime() - start,
            (engine as? CacheAwareEngine)?.lastModelReused)
    } finally { worker?.close() }
}
