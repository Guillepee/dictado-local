package com.localdictation.app

import java.io.Closeable
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** One native model pair, one exclusive inference lease. No audio or transcript is cached.
 * Loading, decoding and disposal are never concurrent for this model.
 * Configuration/invalidation are safe to call on the UI thread. */
internal class IdleModelCache<K, V : Any>(
    private val load: (K) -> V,
    private val dispose: (V) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    initialRetentionMs: Long = 120_000L,
    private val scheduler: ScheduledThreadPoolExecutor = ScheduledThreadPoolExecutor(1) {
        Thread(it, "dictado-model-cache").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }
) {
    private data class Entry<K, V>(val key: K, val value: V, val generation: Long)
    private val lock = ReentrantLock()
    private val available = lock.newCondition()
    private val generation = AtomicLong(0)
    private val retention = AtomicLong(initialRetentionMs.coerceAtLeast(0))
    private var entry: Entry<K, V>? = null
    private var leased = false
    private var lastRelease = 0L
    private var timer: ScheduledFuture<*>? = null
    private var timerId = 0L

    internal class Lease<V : Any>(val value: V, val reused: Boolean, private val release: () -> Unit) : Closeable {
        private val closed = AtomicBoolean(false)
        override fun close() { if (closed.compareAndSet(false, true)) release() }
    }

    fun acquire(key: K): Lease<V> {
        lock.lockInterruptibly()
        try {
            while (leased) available.await()
            cancelTimerLocked()
            val old = entry
            if (old != null && (old.key != key || expiredLocked(old))) dropLocked()
            val reused = entry != null
            if (entry == null) {
                val version = generation.get()
                entry = Entry(key, load(key), version)
            }
            val acquired = checkNotNull(entry)
            leased = true
            return Lease(acquired.value, reused) { release(acquired) }
        } finally { lock.unlock() }
    }

    /** Change the timeout immediately for future releases and asynchronously reevaluate idle data. */
    fun setRetention(ms: Long) {
        retention.set(ms.coerceAtLeast(0))
        scheduler.execute { lock.withLock { scheduleLocked() } }
    }

    /** Mark stale immediately. A live lease continues safely until its session closes. */
    fun invalidate() {
        generation.incrementAndGet()
        scheduler.execute { lock.withLock { scheduleLocked() } }
    }

    private fun expiredLocked(value: Entry<K, V>): Boolean =
        value.generation != generation.get() || retention.get() == 0L ||
            nowMs() - lastRelease >= retention.get()

    private fun cancelTimerLocked() {
        timerId++
        timer?.cancel(false)
        timer = null
    }

    private fun dropLocked() {
        check(!leased)
        val old = entry ?: return
        entry = null
        dispose(old.value)
    }

    private fun scheduleLocked() {
        cancelTimerLocked()
        val current = entry ?: return
        if (leased) return
        if (expiredLocked(current)) { dropLocked(); return }
        val remaining = (retention.get() - (nowMs() - lastRelease)).coerceAtLeast(1)
        val id = timerId
        timer = scheduler.schedule({
            lock.withLock {
                if (id == timerId) scheduleLocked()
            }
        }, remaining, TimeUnit.MILLISECONDS)
    }

    private fun release(acquired: Entry<K, V>) {
        lock.withLock {
            check(leased && entry === acquired)
            leased = false
            lastRelease = nowMs()
            try { scheduleLocked() }
            finally { available.signalAll() }
        }
    }
}
