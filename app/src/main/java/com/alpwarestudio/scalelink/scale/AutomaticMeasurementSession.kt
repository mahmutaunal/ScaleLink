package com.alpwarestudio.scalelink.scale

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout

internal enum class AutomaticSessionResult {
    COMPLETED,
    IGNORED_DUPLICATE_EVENT,
    TIMED_OUT,
    PERMISSION_DENIED,
    FAILED,
}

/**
 * Serializes presence callbacks into short measurement sessions. Android can report the same
 * appearance through both BLE-presence and connection events, so a cooldown is applied in
 * addition to rejecting an event while a session is already active.
 */
internal class AutomaticMeasurementSession(
    private val timeoutMillis: Long = SESSION_TIMEOUT_MILLIS,
    private val cooldownMillis: Long = EVENT_COOLDOWN_MILLIS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val measure: suspend (String) -> Unit,
    private val cleanup: suspend () -> Unit,
) {
    private val mutex = Mutex()
    private var lastAddress: String? = null
    private var lastStartedAt = Long.MIN_VALUE

    suspend fun run(address: String): AutomaticSessionResult {
        if (!mutex.tryLock()) return AutomaticSessionResult.IGNORED_DUPLICATE_EVENT
        return try {
            val now = clockMillis()
            if (address.equals(lastAddress, ignoreCase = true) &&
                elapsedSince(lastStartedAt, now) < cooldownMillis
            ) {
                return AutomaticSessionResult.IGNORED_DUPLICATE_EVENT
            }
            lastAddress = address
            lastStartedAt = now
            try {
                withTimeout(timeoutMillis) { measure(address) }
                AutomaticSessionResult.COMPLETED
            } catch (_: TimeoutCancellationException) {
                AutomaticSessionResult.TIMED_OUT
            } catch (_: SecurityException) {
                AutomaticSessionResult.PERMISSION_DENIED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AutomaticSessionResult.FAILED
            } finally {
                cleanup()
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun elapsedSince(start: Long, end: Long): Long =
        if (start == Long.MIN_VALUE) Long.MAX_VALUE else (end - start).coerceAtLeast(0L)

    companion object {
        const val SESSION_TIMEOUT_MILLIS = 45_000L
        const val EVENT_COOLDOWN_MILLIS = 30_000L
    }
}
