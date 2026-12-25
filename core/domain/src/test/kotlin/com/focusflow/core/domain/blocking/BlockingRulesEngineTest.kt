package com.focusflow.core.domain.blocking

import com.focusflow.core.domain.blocking.engine.BlockingRulesEngine
import com.focusflow.core.domain.blocking.engine.BlockingSignals
import com.focusflow.core.domain.blocking.model.AdvancedBlockingConfig
import com.focusflow.core.domain.blocking.model.AppBlockRule
import com.focusflow.core.domain.blocking.model.BlockReason
import com.focusflow.core.domain.blocking.model.BlockSchedule
import com.focusflow.core.domain.blocking.model.BlockingDecision
import com.focusflow.core.domain.blocking.model.DailyAppLimit
import com.focusflow.core.domain.blocking.model.EmergencyPass
import com.focusflow.core.domain.blocking.model.StudyModeConfig
import com.focusflow.core.domain.model.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockingRulesEngineTest {

    private val testPackage = "com.example.distractingapp"
    private val nowMs = 1_000_000L

    @Test
    fun `safe listed packages are always allowed`() {
        val signals = BlockingSignals(
            packageName = "com.android.dialer",
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            isDefaultDialer = true,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `user essential packages are always allowed`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            userEssentials = setOf(testPackage),
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    // ── Selective Mode (isStrictFocusMode = false, the default) ──────────────

    @Test
    fun `selective mode - app with blockDuringFocus=true is blocked during session`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            remainingSessionDurationMs = 1500L,
            blockRule = AppBlockRule(packageName = testPackage, blockDuringFocus = true),
            isStrictFocusMode = false,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertTrue(decision is BlockingDecision.Block)
        val block = decision as BlockingDecision.Block
        assertEquals(BlockReason.IN_FOCUS_SESSION, block.reason)
    }

    @Test
    fun `selective mode - unconfigured app is allowed during session`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            blockRule = null,
            isStrictFocusMode = false,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `selective mode - app with blockDuringFocus=false is allowed during session`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            blockRule = AppBlockRule(
                packageName = testPackage,
                blockDuringFocus = false,
            ),
            isStrictFocusMode = false,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    // ── Strict Focus Mode ─────────────────────────────────────────────────────

    @Test
    fun `strict mode - any non-safe-listed app is blocked during session`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            remainingSessionDurationMs = 1500L,
            blockRule = null, // No explicit rule — still blocked in strict mode
            isStrictFocusMode = true,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertTrue(decision is BlockingDecision.Block)
        val block = decision as BlockingDecision.Block
        assertEquals(BlockReason.STRICT_FOCUS_MODE, block.reason)
    }

    @Test
    fun `strict mode - safe listed package still allowed even in strict mode`() {
        val signals = BlockingSignals(
            packageName = "com.android.dialer",
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            isDefaultDialer = true,
            isStrictFocusMode = true,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `strict mode - launcher is allowed when marked as default launcher`() {
        val signals = BlockingSignals(
            packageName = "com.android.launcher3",
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            isDefaultLauncher = true, // Launcher is in safe list
            isStrictFocusMode = true,
        )

        // Launcher is safe-listed, so it must always be allowed (AGENTS.md hard constraint)
        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    // ── Shared invariants ─────────────────────────────────────────────────────

    @Test
    fun `emergency pass bypasses focus session blocking`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.RUNNING,
            emergencyPass = EmergencyPass(
                expiresAtEpochMs = nowMs + 300_000L,
            ),
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `idle session does not block normal unconfigured app`() {
        val signals = BlockingSignals(
            packageName = testPackage,
            nowEpochMs = nowMs,
            dayOfWeek = 1,
            minuteOfDay = 600,
            sessionState = SessionState.IDLE,
            blockRule = null,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `priority matrix - safe list overrides alwaysBlocked, schedule, limits, shorts and study mode`() {
        val decision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.android.settings",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.RUNNING,
                isStrictFocusMode = true,
                blockRule = AppBlockRule("com.android.settings", blockDuringFocus = true, isAlwaysBlocked = true),
                dailyLimit = DailyAppLimit("com.android.settings", dailyTimeLimitMs = 100L, dailyLaunchLimit = 1),
                consumedDurationTodayMs = 10_000L,
                launchCountToday = 5,
                activeSchedules = listOf(
                    BlockSchedule(
                        id = "s1",
                        name = "Work",
                        daysOfWeek = setOf(1),
                        startMinuteOfDay = 0,
                        endMinuteOfDay = 1439,
                        packageNames = setOf("com.android.settings"),
                    ),
                ),
            ),
        )
        assertEquals(BlockingDecision.Allow, decision)
    }

    @Test
    fun `priority matrix - lookalike com focusflow prefix package is blocked in strict mode`() {
        val decision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.focusflow.malware",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.RUNNING,
                isStrictFocusMode = true,
            ),
        )
        assertTrue(decision is BlockingDecision.Block)
        assertEquals(BlockReason.STRICT_FOCUS_MODE, (decision as BlockingDecision.Block).reason)
    }

    @Test
    fun `priority matrix - alwaysBlocked overrides schedule and limits`() {
        val decision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = testPackage,
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                blockRule = AppBlockRule(testPackage, isAlwaysBlocked = true),
                dailyLimit = DailyAppLimit(testPackage, dailyTimeLimitMs = 100L),
                consumedDurationTodayMs = 500L,
                activeSchedules = listOf(
                    BlockSchedule(
                        id = "sch",
                        name = "All Day",
                        daysOfWeek = setOf(1),
                        startMinuteOfDay = 0,
                        endMinuteOfDay = 1439,
                        packageNames = setOf(testPackage),
                    ),
                ),
            ),
        )
        assertEquals(BlockReason.ALWAYS_BLOCKED, (decision as BlockingDecision.Block).reason)
    }

    @Test
    fun `priority matrix - active session overrides schedule, daily limits, shorts and study mode`() {
        val decision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.RUNNING,
                blockRule = AppBlockRule("com.google.android.youtube", blockDuringFocus = true),
                dailyLimit = DailyAppLimit("com.google.android.youtube", dailyTimeLimitMs = 100L),
                consumedDurationTodayMs = 500L,
                activeSchedules = listOf(
                    BlockSchedule(
                        id = "sch",
                        name = "All Day",
                        daysOfWeek = setOf(1),
                        startMinuteOfDay = 0,
                        endMinuteOfDay = 1439,
                        packageNames = setOf("com.google.android.youtube"),
                    ),
                ),
                isShortFormFeedDetected = true,
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true),
                studyModeConfig = StudyModeConfig(isEnabled = true, failClosed = true),
            ),
        )
        assertEquals(BlockReason.IN_FOCUS_SESSION, (decision as BlockingDecision.Block).reason)
    }

    @Test
    fun `priority matrix - schedule beats daily limits, time limit beats launch limit, launch limit beats shorts, shorts beats study mode`() {
        val activeSchedule = BlockSchedule(
            id = "sch",
            name = "Morning",
            daysOfWeek = setOf(1),
            startMinuteOfDay = 500,
            endMinuteOfDay = 700,
            packageNames = setOf("com.google.android.youtube"),
        )
        val overLimit = DailyAppLimit("com.google.android.youtube", dailyTimeLimitMs = 60_000L, dailyLaunchLimit = 2)

        val schedDecision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                activeSchedules = listOf(activeSchedule),
                dailyLimit = overLimit,
                consumedDurationTodayMs = 120_000L,
                launchCountToday = 5,
                isShortFormFeedDetected = true,
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true, blockDuringFocusOnly = false),
            ),
        )
        assertEquals(BlockReason.ACTIVE_SCHEDULE, (schedDecision as BlockingDecision.Block).reason)

        val timeDecision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                dailyLimit = overLimit,
                consumedDurationTodayMs = 120_000L,
                launchCountToday = 5,
                isShortFormFeedDetected = true,
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true, blockDuringFocusOnly = false),
            ),
        )
        assertEquals(BlockReason.TIME_LIMIT_EXCEEDED, (timeDecision as BlockingDecision.Block).reason)

        val launchDecision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                dailyLimit = overLimit,
                consumedDurationTodayMs = 1_000L,
                launchCountToday = 2,
                isShortFormFeedDetected = true,
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true, blockDuringFocusOnly = false),
            ),
        )
        assertEquals(BlockReason.LAUNCH_LIMIT_EXCEEDED, (launchDecision as BlockingDecision.Block).reason)

        val shortsDecision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                isShortFormFeedDetected = true,
                detectedChannelName = "Unlisted Channel",
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true, blockDuringFocusOnly = false),
                studyModeConfig = StudyModeConfig(isEnabled = true),
            ),
        )
        assertEquals(BlockReason.SHORT_FORM_FEED, (shortsDecision as BlockingDecision.Block).reason)

        val studyDecision = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                isShortFormFeedDetected = false,
                detectedChannelName = "Unlisted Channel",
                studyModeConfig = StudyModeConfig(isEnabled = true, allowlistedChannelNames = setOf("MIT OCW")),
            ),
        )
        assertEquals(BlockReason.STUDY_MODE_CHANNEL_NOT_ALLOWLISTED, (studyDecision as BlockingDecision.Block).reason)
    }

    @Test
    fun `kill switches and near limit warning behave consistently`() {
        val killSwitchedShorts = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = "com.google.android.youtube",
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.RUNNING,
                isShortFormFeedDetected = true,
                advancedBlockingConfig = AdvancedBlockingConfig(isShortsBlockingEnabled = true, isKillSwitchActive = true),
            ),
        )
        assertEquals(BlockingDecision.Allow, killSwitchedShorts)

        val warnNearLimit = BlockingRulesEngine.evaluate(
            BlockingSignals(
                packageName = testPackage,
                nowEpochMs = nowMs,
                dayOfWeek = 1,
                minuteOfDay = 600,
                sessionState = SessionState.IDLE,
                dailyLimit = DailyAppLimit(testPackage, dailyTimeLimitMs = 10 * 60_000L),
                consumedDurationTodayMs = 8 * 60_000L,
            ),
        )
        assertTrue(warnNearLimit is BlockingDecision.WarnNearLimit)
        assertEquals(2 * 60_000L, (warnNearLimit as BlockingDecision.WarnNearLimit).remainingLimitMs)
    }
}
