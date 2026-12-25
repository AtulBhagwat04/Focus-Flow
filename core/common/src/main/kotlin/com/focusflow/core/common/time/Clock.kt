package com.focusflow.core.common.time

import javax.inject.Inject

/**
 * Injected clock abstraction — NEVER call System.currentTimeMillis() directly in app code.
 *
 * Rule from STATE_MANAGEMENT: "Time is stored as timestamps. Inject a clock."
 * This makes all time-sensitive code testable with a fake clock.
 */
interface Clock {
    /** Returns current wall-clock time as epoch milliseconds. */
    fun now(): Long

    /**
     * Returns monotonic elapsed time since device boot (excluding deep sleep/reboot resets? No, includes sleep).
     * Immune to wall-clock adjustments, DST, and NTP shifts.
     */
    fun elapsedRealtime(): Long = now()
}

/**
 * Production implementation delegating to JVM/Android system clocks.
 * Injected as a singleton via Hilt.
 */
class SystemClock @Inject constructor() : Clock {
    override fun now(): Long = System.currentTimeMillis()

    override fun elapsedRealtime(): Long = try {
        android.os.SystemClock.elapsedRealtime()
    } catch (_: RuntimeException) {
        // Pure JVM unit tests lack Android framework stubs; System.nanoTime() is monotonic on JVM
        System.nanoTime() / NANOS_PER_MILLI
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
