package com.raulshma.jellyplay.feature.player.video.engine

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VlcFontCachePreparerTest {

    @Test
    fun `warm and awaitReady share a single build invocation`() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger(0)
        val logs = mutableListOf<String>()

        try {
            val preparer = VlcFontCachePreparer(
                scope = scope,
                dispatcher = dispatcher,
                buildCache = {
                    calls.incrementAndGet()
                    started.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                    true
                },
                onLog = { synchronized(logs) { logs.add(it) } },
            )

            preparer.warm()
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertTrue(preparer.isPreparing.value)

            val firstWait = async { preparer.awaitReady() }
            val secondWait = async { preparer.awaitReady() }

            release.countDown()
            assertTrue(firstWait.await())
            assertTrue(secondWait.await())
            assertFalse(preparer.isPreparing.value)
            assertEquals(1, calls.get())
            // Cached result skips rebuild on subsequent calls.
            assertTrue(preparer.awaitReady())
            assertEquals(1, calls.get())
            assertTrue(logs.any { it.contains("vlcFontCacheMs=") && it.contains("ok=true") })
        } finally {
            release.countDown()
            scope.cancel()
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `cancelling caller does not abort or discard the in-flight scan`() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val calls = AtomicInteger(0)

        try {
            val preparer = VlcFontCachePreparer(
                scope = scope,
                dispatcher = dispatcher,
                buildCache = {
                    calls.incrementAndGet()
                    started.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                    finished.countDown()
                    true
                },
            )

            val waiter = async(Dispatchers.Default) { preparer.awaitReady() }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            waiter.cancel()
            try {
                waiter.await()
            } catch (_: CancellationException) {
                // Expected for the cancelled caller.
            }

            release.countDown()
            assertTrue(finished.await(5, TimeUnit.SECONDS))
            assertTrue(preparer.awaitReady())
            assertEquals(1, calls.get())
            assertFalse(preparer.isPreparing.value)
        } finally {
            release.countDown()
            scope.cancel()
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `runtime failure is cached for the process lifetime`() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val calls = AtomicInteger(0)

        try {
            val preparer = VlcFontCachePreparer(
                scope = scope,
                dispatcher = dispatcher,
                buildCache = {
                    calls.incrementAndGet()
                    throw IllegalStateException("fontconfig unavailable")
                },
            )

            assertFalse(preparer.awaitReady())
            assertFalse(preparer.awaitReady())
            assertEquals(1, calls.get())
            assertFalse(preparer.isPreparing.value)
        } finally {
            scope.cancel()
            dispatcher.close()
            executor.shutdownNow()
        }
    }
}
