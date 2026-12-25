package com.focusflow.app.system.blocking

import android.content.Context
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.usage.AndroidUsageStatsReader
import com.focusflow.core.domain.blocking.engine.BlockingRulesEngine
import com.focusflow.core.domain.blocking.model.AppBlockRule
import com.focusflow.core.domain.blocking.model.BlockReason
import com.focusflow.core.domain.blocking.model.BlockSchedule
import com.focusflow.core.domain.blocking.model.BlockingDecision
import com.focusflow.core.domain.blocking.model.DailyAppLimit
import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionMode
import com.focusflow.core.domain.model.SessionState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundAppDetectorTest {

    private val syncDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val unconfined: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test
    fun cachedBlockingPolicy_requiresMonitoringOnlyWhenRuleLimitScheduleOrRunningSessionExists() {
        val emptyPolicy = CachedBlockingPolicy()
        assertFalse(emptyPolicy.requiresMonitoring)

        val alwaysBlockedPolicy = emptyPolicy.copy(
            rulesByPackage = mapOf("com.app.a" to AppBlockRule("com.app.a", isAlwaysBlocked = true)),
        )
        assertTrue(alwaysBlockedPolicy.requiresMonitoring)

        val dailyLimitPolicy = emptyPolicy.copy(
            limitsByPackage = mapOf("com.app.b" to DailyAppLimit("com.app.b", dailyTimeLimitMs = 60_000L)),
        )
        assertTrue(dailyLimitPolicy.requiresMonitoring)

        val enabledSchedulePolicy = emptyPolicy.copy(
            schedules = listOf(
                BlockSchedule("s1", "Night", setOf(1), 22 * 60, 7 * 60, setOf("com.app.c"), isEnabled = true),
            ),
        )
        assertTrue(enabledSchedulePolicy.requiresMonitoring)

        val disabledSchedulePolicy = emptyPolicy.copy(
            schedules = listOf(
                BlockSchedule("s1", "Night", setOf(1), 22 * 60, 7 * 60, setOf("com.app.c"), isEnabled = false),
            ),
        )
        assertFalse(disabledSchedulePolicy.requiresMonitoring)
    }

    @Test
    fun buildSignalsForPackage_passesRealUsageAndLaunchCountsAndEnforcesDailyLimitOutsideSession() {
        val context = mockk<Context>(relaxed = true) {
            every { packageName } returns "com.focusflow.app"
        }
        val detector = ForegroundAppDetector(
            context = context,
            screenStateReceiver = mockk(relaxed = true),
            overlayManager = mockk(relaxed = true),
            sessionRepository = mockk(relaxed = true),
            blockRuleRepository = mockk(relaxed = true),
            appLimitRepository = mockk(relaxed = true),
            emergencyPassRepository = mockk(relaxed = true),
            appListRepository = mockk(relaxed = true),
            userPreferencesRepository = mockk(relaxed = true),
            usageStatsReader = mockk<AndroidUsageStatsReader>(relaxed = true),
            clock = object : Clock { override fun now(): Long = 1_700_000_000_000L },
            dispatcherProvider = syncDispatchers,
        )

        val policy = CachedBlockingPolicy(
            session = null, // No focus session active!
            limitsByPackage = mapOf(
                "com.social.app" to DailyAppLimit("com.social.app", dailyTimeLimitMs = 900_000L, dailyLaunchLimit = 10),
            ),
        )

        val signals = detector.buildSignalsForPackage(
            packageName = "com.social.app",
            nowMs = 1_700_000_000_000L,
            nowElapsedMs = 50_000L,
            dayOfWeek = 2,
            minuteOfDay = 720,
            policy = policy,
            consumedDurationTodayMs = 950_000L,
            launchCountToday = 3,
            isDefaultLauncher = false,
            isDefaultDialer = false,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        assertTrue(decision is BlockingDecision.Block)
        assertEquals(BlockReason.TIME_LIMIT_EXCEEDED, (decision as BlockingDecision.Block).reason)
    }

    @Test
    fun buildSignalsForPackage_usesMonotonicRemainingDurationDuringActiveSession() {
        val context = mockk<Context>(relaxed = true)
        val detector = ForegroundAppDetector(
            context = context,
            screenStateReceiver = mockk(relaxed = true),
            overlayManager = mockk(relaxed = true),
            sessionRepository = mockk(relaxed = true),
            blockRuleRepository = mockk(relaxed = true),
            appLimitRepository = mockk(relaxed = true),
            emergencyPassRepository = mockk(relaxed = true),
            appListRepository = mockk(relaxed = true),
            userPreferencesRepository = mockk(relaxed = true),
            usageStatsReader = mockk(relaxed = true),
            clock = object : Clock { override fun now(): Long = 1_700_000_000_000L },
            dispatcherProvider = syncDispatchers,
        )
        val session = FocusSession(
            id = "s1",
            mode = SessionMode.Pomodoro(),
            state = SessionState.RUNNING,
            targetDurationMs = 1_500_000L,
            startedAtEpochMs = 1_000_000L,
            startedAtElapsedMs = 10_000L,
        )
        val policy = CachedBlockingPolicy(
            session = session,
            isStrictFocusMode = true,
        )

        val signals = detector.buildSignalsForPackage(
            packageName = "com.example.game",
            nowMs = 9_999_999_999L, // spoofed wall clock
            nowElapsedMs = 70_000L, // only 60s actually elapsed
            dayOfWeek = 1,
            minuteOfDay = 600,
            policy = policy,
            consumedDurationTodayMs = 0L,
            launchCountToday = 0,
            isDefaultLauncher = false,
            isDefaultDialer = false,
        )

        assertEquals(1_440_000L, signals.remainingSessionDurationMs)
    }
}
