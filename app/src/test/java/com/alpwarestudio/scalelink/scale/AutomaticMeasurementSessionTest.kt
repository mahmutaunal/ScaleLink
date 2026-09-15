package com.alpwarestudio.scalelink.scale

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticMeasurementSessionTest {
    @Test
    fun `successful measurement always disconnects`() = runTest {
        var measured = false
        var disconnected = false
        val session = AutomaticMeasurementSession(
            measure = { measured = true },
            cleanup = { disconnected = true },
        )

        assertEquals(AutomaticSessionResult.COMPLETED, session.run(ADDRESS))
        assertTrue(measured)
        assertTrue(disconnected)
    }

    @Test
    fun `timeout cleans up the session`() = runTest {
        var disconnected = false
        val session = AutomaticMeasurementSession(
            timeoutMillis = 100,
            measure = { delay(Long.MAX_VALUE) },
            cleanup = { disconnected = true },
        )

        assertEquals(AutomaticSessionResult.TIMED_OUT, session.run(ADDRESS))
        assertTrue(disconnected)
    }

    @Test
    fun `permission failure is contained and cleaned up`() = runTest {
        var disconnected = false
        val session = AutomaticMeasurementSession(
            measure = { throw SecurityException("revoked") },
            cleanup = { disconnected = true },
        )

        assertEquals(AutomaticSessionResult.PERMISSION_DENIED, session.run(ADDRESS))
        assertTrue(disconnected)
    }

    @Test
    fun `repeated presence event cannot start a parallel measurement`() = runTest {
        val release = CompletableDeferred<Unit>()
        var starts = 0
        val session = AutomaticMeasurementSession(
            measure = { starts++; release.await() },
            cleanup = {},
        )
        val first = async { session.run(ADDRESS) }
        yield()

        assertEquals(
            AutomaticSessionResult.IGNORED_DUPLICATE_EVENT,
            session.run(ADDRESS),
        )
        release.complete(Unit)
        assertEquals(AutomaticSessionResult.COMPLETED, first.await())
        assertEquals(1, starts)
    }

    @Test
    fun `cooldown suppresses a duplicate event after completion`() = runTest {
        var now = 1_000L
        var starts = 0
        val session = AutomaticMeasurementSession(
            cooldownMillis = 30_000,
            clockMillis = { now },
            measure = { starts++ },
            cleanup = {},
        )

        assertEquals(AutomaticSessionResult.COMPLETED, session.run(ADDRESS))
        now += 5_000
        assertEquals(AutomaticSessionResult.IGNORED_DUPLICATE_EVENT, session.run(ADDRESS))
        assertEquals(1, starts)
    }

    @Test
    fun `presence API branches by Android version and feature`() {
        assertEquals(PresenceApi.API_36, presenceApiFor(36, true))
        assertEquals(PresenceApi.API_31_TO_35, presenceApiFor(31, true))
        assertEquals(PresenceApi.API_31_TO_35, presenceApiFor(35, true))
        assertEquals(PresenceApi.FILTERED_PENDING_INTENT, presenceApiFor(30, true))
        assertEquals(PresenceApi.FILTERED_PENDING_INTENT, presenceApiFor(36, false))
    }

    private companion object {
        const val ADDRESS = "AA:BB:CC:DD:EE:FF"
    }
}
