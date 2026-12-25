package com.focusflow.core.domain.model

/**
 * Pure domain representation of a focus session.
 *
 * Rules from AGENTS.md:
 * - "Time is stored as timestamps, never as tick counts."
 * - "Persist every focus-session transition so it can be rebuilt after process death or reboot."
 */
data class FocusSession(
    val id: String,
    val mode: SessionMode,
    val state: SessionState,
    val tagId: String? = null,
    val targetDurationMs: Long = 0L,
    val startedAtEpochMs: Long,
    val pausedAtEpochMs: Long? = null,
    val totalPausedDurationMs: Long = 0L,
    val completedAtEpochMs: Long? = null,
    val xpEarned: Int = 0,
    val startedAtElapsedMs: Long? = null,
    val pausedAtElapsedMs: Long? = null,
    val accumulatedElapsedBeforeCurrentRunMs: Long = 0L,
) {

    /**
     * Calculates net elapsed focus time in milliseconds up to [currentEpochMs] / [currentElapsedMs],
     * excluding paused intervals and resisting device wall-clock changes when monotonic anchors are present.
     */
    fun elapsedDurationMs(
        currentEpochMs: Long,
        currentElapsedMs: Long? = null,
    ): Long {
        val rawElapsedMs = when (state) {
            SessionState.COMPLETED, SessionState.ABORTED -> {
                if (accumulatedElapsedBeforeCurrentRunMs > 0L) {
                    accumulatedElapsedBeforeCurrentRunMs
                } else {
                    val endEpoch = completedAtEpochMs ?: currentEpochMs
                    endEpoch - startedAtEpochMs - totalPausedDurationMs
                }
            }
            SessionState.PAUSED -> {
                if (startedAtElapsedMs != null || accumulatedElapsedBeforeCurrentRunMs > 0L) {
                    accumulatedElapsedBeforeCurrentRunMs
                } else {
                    val pauseEpoch = pausedAtEpochMs ?: currentEpochMs
                    pauseEpoch - startedAtEpochMs - totalPausedDurationMs
                }
            }
            SessionState.IDLE -> 0L
            SessionState.RUNNING -> {
                val monotonicStart = startedAtElapsedMs
                if (monotonicStart != null && currentElapsedMs != null) {
                    if (currentElapsedMs >= monotonicStart) {
                        accumulatedElapsedBeforeCurrentRunMs + (currentElapsedMs - monotonicStart)
                    } else {
                        // currentElapsedMs < monotonicStart indicates a device reboot occurred; fall back safely
                        (currentEpochMs - startedAtEpochMs - totalPausedDurationMs)
                            .coerceAtLeast(accumulatedElapsedBeforeCurrentRunMs)
                    }
                } else {
                    (currentEpochMs - startedAtEpochMs) - totalPausedDurationMs
                }
            }
        }
        return rawElapsedMs.coerceAtLeast(0L)
    }

    /**
     * Calculates the remaining focus time for countdown modes.
     * Returns 0 for Stopwatch mode or when the target duration is reached.
     */
    fun remainingDurationMs(
        currentEpochMs: Long,
        currentElapsedMs: Long? = null,
    ): Long {
        if (mode is SessionMode.Stopwatch) return 0L
        val elapsed = elapsedDurationMs(currentEpochMs, currentElapsedMs)
        return (targetDurationMs - elapsed).coerceAtLeast(0L)
    }

    /**
     * Normalized progress value between 0.0f and 1.0f.
     */
    fun progressFraction(
        currentEpochMs: Long,
        currentElapsedMs: Long? = null,
    ): Float {
        if (targetDurationMs <= 0L || mode is SessionMode.Stopwatch) return 0f
        val elapsed = elapsedDurationMs(currentEpochMs, currentElapsedMs)
        return (elapsed.toFloat() / targetDurationMs.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Indicates whether the target duration has been reached.
     */
    fun isTargetReached(
        currentEpochMs: Long,
        currentElapsedMs: Long? = null,
    ): Boolean {
        if (mode is SessionMode.Stopwatch || targetDurationMs <= 0L) return false
        return elapsedDurationMs(currentEpochMs, currentElapsedMs) >= targetDurationMs
    }
}
