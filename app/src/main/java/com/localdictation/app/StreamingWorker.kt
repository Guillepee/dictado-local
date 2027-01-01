package com.localdictation.app

import java.io.Closeable
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean

/** Optional capability: other engines can keep using complete recordings. */
interface LiveSpeechSession : Closeable {
    fun push(samples: FloatArray): String
    fun finish(): String
}
interface StreamingSpeechEngine : SpeechEngine {
    fun openStreaming(language: String, files: ModelFiles, punctuation: PunctuationMode): LiveSpeechSession
}

internal object StreamingSettings {
    const val ENABLED = "streaming_enabled"
    const val PREVIEW = "streaming_preview"
    const val BLOCK = 5120 // 320 ms at 16 kHz
    const val SAMPLE_RATE = 16000
    const val BATCH_SECONDS = 60
    const val LIVE_SECONDS = 300
    const val MAX_PENDING_BLOCKS = BATCH_SECONDS * SAMPLE_RATE / BLOCK + 2
    fun durationSeconds(streaming: Boolean) = if (streaming) LIVE_SECONDS else BATCH_SECONDS
    fun maxSamples(streaming: Boolean) = SAMPLE_RATE * durationSeconds(streaming)
}

/** Capture never waits for inference. Backlog is capped independently of session duration.
 * The worker alone creates, calls and frees the native session. */
internal class StreamingWorker(
    open: () -> LiveSpeechSession,
    private val cancelled: () -> Boolean,
    private val preview: (String) -> Unit
) : Closeable {
    private val queue = ArrayBlockingQueue<FloatArray>(StreamingSettings.MAX_PENDING_BLOCKS + 1)
    private val stop = FloatArray(0)
    private val closed = AtomicBoolean(false)
    private val ending = AtomicBoolean(false)
    private val task = FutureTask<String> {
        check(!cancelled() && !closed.get()) { "Dictado cancelado" }
        open().use { live ->
            var lastPreview = ""
            while (true) {
                check(!cancelled() && !closed.get()) { "Dictado cancelado" }
                val block = queue.take()
                check(!cancelled() && !closed.get()) { "Dictado cancelado" }
                if (block === stop) break
                val text = live.push(block)
                if (!cancelled() && !closed.get() && text != lastPreview) {
                    lastPreview = text
                    preview(text)
                }
            }
            check(!cancelled() && !closed.get()) { "Dictado cancelado" }
            live.finish()
        }
    }

    init { Thread(task, "dictado-streaming").start() }

    fun submit(block: FloatArray) {
        check(block.isNotEmpty() && block.size <= StreamingSettings.BLOCK)
        check(!ending.get() && !closed.get() && !cancelled()) { "Dictado cancelado" }
        if (task.isDone) await() // propagates model/decoder errors promptly
        // The single producer reserves a slot for the end marker, even under load.
        check(queue.remainingCapacity() > 1 && queue.offer(block)) {
            "El modelo no puede seguir el ritmo del audio. Probá un dictado más corto."
        }
    }
    fun finish(): String {
        check(ending.compareAndSet(false, true)) { "Sesión finalizada" }
        check(queue.offer(stop)) { "Cola de audio llena" }
        return await()
    }
    private fun await(): String = try { task.get() }
        catch (e: ExecutionException) { throw (e.cause ?: e) }

    override fun close() {
        closed.set(true)
        queue.clear()
        queue.offer(stop)
        // Do not free the handle from another thread or start another session before cleanup.
        // The app's capture executor, not the UI thread, calls close().
        runCatching { await() }
        queue.clear()
    }
}

/** Accumulates exactly 320 ms blocks, plus the final short block. No samples are lost. */
internal class PcmBlocks(private val send: (FloatArray) -> Unit) {
    private var buffer = FloatArray(StreamingSettings.BLOCK)
    private var filled = 0
    fun append(samples: FloatArray, offset: Int, count: Int) {
        require(offset >= 0 && count >= 0 && offset <= samples.size - count)
        var copied = 0
        while (copied < count) {
            val n = minOf(count - copied, buffer.size - filled)
            samples.copyInto(buffer, filled, offset + copied, offset + copied + n)
            filled += n; copied += n
            if (filled == buffer.size) {
                val full = buffer
                buffer = FloatArray(StreamingSettings.BLOCK)
                filled = 0
                send(full)
            }
        }
    }
    fun flush() {
        if (filled > 0) {
            val last = buffer.copyOf(filled)
            filled = 0
            send(last)
        }
    }
}
