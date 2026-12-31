package com.localdictation.app

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class IdleModelCacheTest {
    private class Fixture(retention: Long = 120000, now: () -> Long = { System.nanoTime() / 1000000 }) : AutoCloseable {
        val loads = AtomicInteger()
        val frees = AtomicInteger()
        val timer = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
        val cache = IdleModelCache<String, Int>({ loads.incrementAndGet() }, { frees.incrementAndGet() }, now, retention, timer)
        override fun close() {
            cache.invalidate()
            timer.submit {}.get(5, TimeUnit.SECONDS)
            timer.shutdownNow()
        }
    }

    @Test fun repeatedSessionsReuseOneModel() {
        Fixture().use { f ->
            f.cache.acquire("a").use { assertFalse(it.reused); assertEquals(1, it.value) }
            f.cache.acquire("a").use { assertTrue(it.reused); assertEquals(1, it.value) }
            assertEquals(1, f.loads.get())
            assertEquals(0, f.frees.get())
        }
    }

    @Test fun cacheDisabledFreesAfterEverySession() {
        Fixture(0).use { f ->
            f.cache.acquire("a").close()
            assertEquals(1, f.frees.get())
            f.cache.acquire("a").use { assertFalse(it.reused); assertEquals(2, it.value) }
            assertEquals(2, f.frees.get())
        }
    }

    @Test fun differentModelReleasesOldBeforeLoad() {
        Fixture().use { f ->
            f.cache.acquire("a").close()
            f.cache.acquire("b").use {
                assertFalse(it.reused)
                assertEquals(1, f.frees.get())
                assertEquals(2, it.value)
            }
        }
    }

    @Test fun invalidationNeverFreesActiveLease() {
        Fixture().use { f ->
            val lease = f.cache.acquire("a")
            f.cache.invalidate()
            f.timer.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(0, f.frees.get())
            lease.close()
            lease.close() // idempotent
            assertEquals(1, f.frees.get())
            f.cache.acquire("a").use { assertFalse(it.reused) }
        }
    }

    @Test fun expiresAfterLastReleaseNotStart() {
        val clock = AtomicLong(1000)
        Fixture(120000) { clock.get() }.use { f ->
            val lease = f.cache.acquire("a")
            clock.addAndGet(240000)
            lease.close()
            clock.addAndGet(119999)
            f.cache.acquire("a").use { assertTrue(it.reused) }
            clock.addAndGet(120000)
            f.cache.acquire("a").use { assertFalse(it.reused); assertEquals(2, it.value) }
        }
    }

    @Test fun idleTimerActuallyDisposesWithoutAnotherDictation() {
        val disposed = CountDownLatch(1)
        val timer = ScheduledThreadPoolExecutor(1)
        val cache = IdleModelCache<String, String>({ it }, { disposed.countDown() }, initialRetentionMs = 75, scheduler = timer)
        try {
            cache.acquire("a").close()
            assertTrue(disposed.await(5, TimeUnit.SECONDS))
        } finally { timer.shutdownNow() }
    }

    @Test fun shorterTimeoutEvictsIdleModel() {
        val clock = AtomicLong(1000)
        Fixture(120000) { clock.get() }.use { f ->
            f.cache.acquire("a").close()
            clock.addAndGet(31000)
            f.cache.setRetention(30000)
            f.timer.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(1, f.frees.get())
        }
    }

    @Test fun disablingDuringUseDefersFreeUntilClose() {
        Fixture().use { f ->
            val lease = f.cache.acquire("a")
            f.cache.setRetention(0)
            f.timer.submit {}.get(5, TimeUnit.SECONDS)
            assertEquals(0, f.frees.get())
            lease.close()
            assertEquals(1, f.frees.get())
        }
    }

    @Test fun twoCallersCannotUseModelAtSameTime() {
        Fixture().use { f ->
            val first = f.cache.acquire("a")
            val executor = Executors.newSingleThreadExecutor()
            try {
                val waiting = CountDownLatch(1)
                val future = executor.submit<Boolean> {
                    waiting.countDown()
                    f.cache.acquire("a").use { it.reused }
                }
                assertTrue(waiting.await(5, TimeUnit.SECONDS))
                try { future.get(100, TimeUnit.MILLISECONDS); fail("Concurrent lease") }
                catch (_: TimeoutException) { }
                first.close()
                assertTrue(future.get(5, TimeUnit.SECONDS))
                assertEquals(1, f.loads.get())
            } finally { first.close(); executor.shutdownNow() }
        }
    }

    @Test fun failedLoadDoesNotBlockFutureAcquire() {
        val timer = ScheduledThreadPoolExecutor(1)
        val cache = IdleModelCache<String, String>({ if (it == "bad") error("Invalid model") else it }, {}, initialRetentionMs = 0, scheduler = timer)
        try {
            try { cache.acquire("bad"); fail("Expected load error") } catch (_: IllegalStateException) {}
            cache.acquire("good").use { assertEquals("good", it.value) }
        } finally { timer.shutdownNow() }
    }
}
