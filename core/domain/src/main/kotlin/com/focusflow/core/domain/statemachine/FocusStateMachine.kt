package com.focusflow.core.domain.statemachine

import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionMode
import com.focusflow.core.domain.model.SessionState

/**
 * Pure state machine governing focus session transitions.
 *
 * Rules from AGENTS.md:
 * - "The domain layer is pure Kotlin with no Android or Firebase classes."
 * - "Time is stored as timestamps, never as tick counts."
 * - "Persist every focus-session transition so it can be rebuilt after process death or reboot."
 */
object FocusStateMachine {

    const val MILLIS_PER_MINUTE = 60_000L
    const val MIN_MINUTES_FOR_XP = 5L
    const val MAX_COUNTDOWN_DURATION_MS = 12 * 60 * 60_000L

    /**
     * Initializes and starts a new focus session in RUNNING state.
     */
    fun start(
        id: String,
        mode: SessionMode,
        tagId: String? = null,
        startTimeEpochMs: Long,
        customTargetDurationMs: Long? = null,
        startElapsedMs: Long? = null,
    ): FocusSession {
        require(startTimeEpochMs >= 0L) { "Start timestamp must be non-negative" }
        val rawTargetMs = customTargetDurationMs ?: when (mode) {
            is SessionMode.Pomodoro -> mode.workDurationMs
            is SessionMode.Custom -> mode.durationMs
            is SessionMode.UntilTime -> (mode.targetEpochMs - startTimeEpochMs).coerceAtLeast(0L)
            is SessionMode.Stopwatch -> 0L
        }
        val targetDurationMs = if (mode is SessionMode.Stopwatch) {
            0L
        } else {
            rawTargetMs.coerceIn(1L, MAX_COUNTDOWN_DURATION_MS)
        }

        return FocusSession(
            id = id,
            mode = mode,
            state = SessionState.RUNNING,
            tagId = tagId,
            targetDurationMs = targetDurationMs,
            startedAtEpochMs = startTimeEpochMs,
            pausedAtEpochMs = null,
            totalPausedDurationMs = 0L,
            completedAtEpochMs = null,
            xpEarned = 0,
            startedAtElapsedMs = startElapsedMs,
            pausedAtElapsedMs = null,
            accumulatedElapsedBeforeCurrentRunMs = 0L,
        )
    }

    /**
     * Transitions an active session from RUNNING to PAUSED.
     *
     * @throws IllegalStateException if session is not currently [SessionState.RUNNING].
     */
    fun pause(
        session: FocusSession,
        pauseTimeEpochMs: Long,
        pauseElapsedMs: Long? = null,
    ): FocusSession {
        check(session.state == SessionState.RUNNING) {
            "Cannot pause session in state ${session.state}. Session must be RUNNING."
        }
        val elapsedSoFar = session.elapsedDurationMs(pauseTimeEpochMs, pauseElapsedMs)
        return session.copy(
            state = SessionState.PAUSED,
            pausedAtEpochMs = pauseTimeEpochMs,
            pausedAtElapsedMs = pauseElapsedMs,
            accumulatedElapsedBeforeCurrentRunMs = elapsedSoFar,
        )
    }

    /**
     * Transitions an active session from PAUSED to RUNNING.
     * Accumulates the paused interval into [FocusSession.totalPausedDurationMs] and re-anchors monotonic run time.
     *
     * @throws IllegalStateException if session is not currently [SessionState.PAUSED].
     */
    fun resume(
        session: FocusSession,
        resumeTimeEpochMs: Long,
        resumeElapsedMs: Long? = null,
    ): FocusSession {
        check(session.state == SessionState.PAUSED) {
            "Cannot resume session in state ${session.state}. Session must be PAUSED."
        }
        val lastPausedAt = session.pausedAtEpochMs ?: resumeTimeEpochMs
        val pauseDeltaMs = (resumeTimeEpochMs - lastPausedAt).coerceAtLeast(0L)

        return session.copy(
            state = SessionState.RUNNING,
            pausedAtEpochMs = null,
            pausedAtElapsedMs = null,
            startedAtElapsedMs = resumeElapsedMs ?: session.startedAtElapsedMs,
            totalPausedDurationMs = session.totalPausedDurationMs + pauseDeltaMs,
        )
    }

    /**
     * Re-anchors an active RUNNING session after a device reboot resets [android.os.SystemClock.elapsedRealtime].
     * Preserves pre-reboot focus time safely using wall-clock elapsed delta clamped to session bounds.
     */
    fun reconcileAfterReboot(
        session: FocusSession,
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): FocusSession {
        val previousElapsedAnchor = session.startedAtElapsedMs
        return when {
            session.state != SessionState.RUNNING -> session
            previousElapsedAnchor == null -> session.copy(startedAtElapsedMs = nowElapsedMs)
            nowElapsedMs >= previousElapsedAnchor -> session
            else -> {
                val rawWallElapsed = (nowEpochMs - session.startedAtEpochMs - session.totalPausedDurationMs)
                    .coerceAtLeast(session.accumulatedElapsedBeforeCurrentRunMs)
                val clampedElapsed = if (session.targetDurationMs > 0L && session.mode !is SessionMode.Stopwatch) {
                    rawWallElapsed.coerceAtMost(session.targetDurationMs)
                } else {
                    rawWallElapsed
                }
                session.copy(
                    startedAtElapsedMs = nowElapsedMs,
                    accumulatedElapsedBeforeCurrentRunMs = clampedElapsed,
                )
            }
        }
    }

    /**
     * Concludes a session successfully as COMPLETED.
     *
     * @throws IllegalStateException if session is already terminal.
     */
    fun complete(
        session: FocusSession,
        completeTimeEpochMs: Long,
        xpEarned: Int? = null,
        completeElapsedMs: Long? = null,
    ): FocusSession {
        check(session.state.isActive) {
            "Cannot complete session in terminal state ${session.state}."
        }

        var accumulatedPause = session.totalPausedDurationMs
        if (session.state == SessionState.PAUSED && session.pausedAtEpochMs != null) {
            accumulatedPause += (completeTimeEpochMs - session.pausedAtEpochMs).coerceAtLeast(0L)
        }

        val finalElapsedMs = session.elapsedDurationMs(completeTimeEpochMs, completeElapsedMs)
        val completedSession = session.copy(
            state = SessionState.COMPLETED,
            pausedAtEpochMs = null,
            pausedAtElapsedMs = null,
            totalPausedDurationMs = accumulatedPause,
            completedAtEpochMs = completeTimeEpochMs,
            accumulatedElapsedBeforeCurrentRunMs = finalElapsedMs,
        )

        val xp = xpEarned ?: calculateBaseXp(completedSession, completeTimeEpochMs, completeElapsedMs)
        return completedSession.copy(xpEarned = xp)
    }

    /**
     * Aborts an active session before its target is reached.
     *
     * @throws IllegalStateException if session is already terminal.
     */
    fun abort(
        session: FocusSession,
        abortTimeEpochMs: Long,
        abortElapsedMs: Long? = null,
    ): FocusSession {
        check(session.state.isActive) {
            "Cannot abort session in terminal state ${session.state}."
        }

        var accumulatedPause = session.totalPausedDurationMs
        if (session.state == SessionState.PAUSED && session.pausedAtEpochMs != null) {
            accumulatedPause += (abortTimeEpochMs - session.pausedAtEpochMs).coerceAtLeast(0L)
        }

        val finalElapsedMs = session.elapsedDurationMs(abortTimeEpochMs, abortElapsedMs)
        return session.copy(
            state = SessionState.ABORTED,
            pausedAtEpochMs = null,
            pausedAtElapsedMs = null,
            totalPausedDurationMs = accumulatedPause,
            completedAtEpochMs = abortTimeEpochMs,
            accumulatedElapsedBeforeCurrentRunMs = finalElapsedMs,
            xpEarned = 0,
        )
    }

    /**
     * Calculates base XP earned for a completed session.
     * Awards 1 XP per full minute of net focused time (minimum 5 minutes required).
     */
    fun calculateBaseXp(
        session: FocusSession,
        currentEpochMs: Long,
        currentElapsedMs: Long? = null,
    ): Int {
        val elapsedMs = session.elapsedDurationMs(currentEpochMs, currentElapsedMs)
        val elapsedMinutes = elapsedMs / MILLIS_PER_MINUTE
        return if (elapsedMinutes >= MIN_MINUTES_FOR_XP) elapsedMinutes.toInt() else 0
    }
}
