package com.localdictation.app

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class StreamingTest {
    private fun word(s: String) = TimedWord(s)

    @Test fun partialIsReplacedNotAppended() {
        val text = LiveTranscript("es", PunctuationMode.ORIGINAL)
        text.partial(listOf(word("Hola")), listOf(word("tipo")))
        assertEquals("Hola tipo", text.preview())
        text.partial(listOf(word("Hola")), listOf(word("Guille")))
        assertEquals("Hola Guille", text.preview())
        assertEquals("", text.finalText())
    }

    @Test fun commitClearsSpeculation() {
        val text = LiveTranscript("es", PunctuationMode.ORIGINAL)
        text.partial(listOf(word("Mal")), emptyList())
        text.commit(listOf(word("Bien.")))
        text.partial(listOf(word("Después")), emptyList())
        assertEquals("Bien. Después", text.preview())
        assertEquals("Bien.", text.finalText())
        text.commit(listOf(word("Después.")))
        assertEquals("Bien. Después.", text.finalText())
    }

    @Test fun replaceResetsCommittedWords() {
        val text = LiveTranscript("es", PunctuationMode.ORIGINAL)
        text.commit(listOf(word("Uno.")))
        text.partial(listOf(word("Dos")), emptyList())
        text.replace(listOf(word("Texto"), word("final.")))
        assertEquals("Texto final.", text.finalText())
        assertEquals(text.finalText(), text.preview())
    }

    @Test fun naturalPunctuationAndJoinStillApply() {
        val text = LiveTranscript("es", PunctuationMode.NATURAL)
        text.commit(listOf(TimedWord("Hola.", end = 1.0)))
        text.commit(listOf(TimedWord("Como", start = 1.2), TimedWord("estás"), TimedWord("?", join = true)))
        assertEquals("Hola como estás?", text.finalText())
    }

    @Test fun chunksPreserveAllSamplesAndFlushRemainder() {
        val input = FloatArray(12001) { it.toFloat() }
        val blocks = mutableListOf<FloatArray>()
        val chunker = PcmBlocks { blocks.add(it) }
        var offset = 0
        while (offset < input.size) {
            val n = minOf(1024, input.size - offset)
            chunker.append(input, offset, n)
            offset += n
        }
        chunker.flush()
        chunker.flush()
        assertEquals(listOf(5120, 5120, 1761), blocks.map { it.size })
        assertArrayEquals(input, blocks.flatMap { it.asList() }.toFloatArray(), 0f)
    }

    @Test fun producerCanReceivePreviewBeforeStopAndFinishesOnSameThread() {
        val seen = CountDownLatch(1)
        val closed = AtomicBoolean(false)
        val pushed = mutableListOf<Float>()
        var owner: Thread? = null
        StreamingWorker({
            owner = Thread.currentThread()
            object : LiveSpeechSession {
                override fun push(samples: FloatArray): String {
                    assertSame(owner, Thread.currentThread())
                    pushed.addAll(samples.toList())
                    return "preview"
                }
                override fun finish(): String {
                    assertSame(owner, Thread.currentThread())
                    return "final"
                }
                override fun close() { assertSame(owner, Thread.currentThread()); closed.set(true) }
            }
        }, { false }, { if (it == "preview") seen.countDown() }).use { worker ->
            worker.submit(floatArrayOf(1f, 2f))
            assertTrue(seen.await(5, TimeUnit.SECONDS))
            worker.submit(floatArrayOf(3f))
            assertEquals("final", worker.finish())
        }
        assertEquals(listOf(1f, 2f, 3f), pushed)
        assertTrue(closed.get())
    }

    @Test fun cancellationClosesNativeSessionWithoutFinalizing() {
        val opened = CountDownLatch(1)
        val closed = AtomicBoolean(false)
        val finalized = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        StreamingWorker({
            opened.countDown()
            object : LiveSpeechSession {
                override fun push(samples: FloatArray) = ""
                override fun finish(): String { finalized.set(true); return "" }
                override fun close() { closed.set(true) }
            }
        }, { cancelled.get() }, {}).use { _ ->
            assertTrue(opened.await(5, TimeUnit.SECONDS))
            cancelled.set(true)
        }
        assertTrue(closed.get())
        assertFalse(finalized.get())
    }
    @Test fun recordingLimitIsFiveMinutesOnlyForStreaming() {
        assertEquals(16000 * 300, StreamingSettings.maxSamples(true))
        assertEquals(16000 * 60, StreamingSettings.maxSamples(false))
        assertTrue(StreamingSettings.MAX_PENDING_BLOCKS * StreamingSettings.BLOCK <
            StreamingSettings.maxSamples(true))
    }

    @Test fun boundedBacklogReservesEndMarker() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val pushed = java.util.concurrent.atomic.AtomicInteger()
        StreamingWorker({
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            object : LiveSpeechSession {
                override fun push(samples: FloatArray): String { pushed.incrementAndGet(); return "" }
                override fun finish() = "done"
                override fun close() {}
            }
        }, { false }, {}).use { worker ->
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                repeat(StreamingSettings.MAX_PENDING_BLOCKS) { worker.submit(floatArrayOf(1f)) }
                assertTrue(runCatching { worker.submit(floatArrayOf(2f)) }.isFailure)
            } finally { release.countDown() }
            assertEquals("done", worker.finish())
            assertEquals(StreamingSettings.MAX_PENDING_BLOCKS, pushed.get())
        }
    }
}
