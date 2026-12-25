package com.focusflow.app.system.blocking

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import com.focusflow.core.domain.blocking.model.AppBlockRule
import com.focusflow.core.domain.blocking.model.BlockSchedule
import com.focusflow.core.domain.blocking.model.BlockingSignals
import com.focusflow.core.domain.blocking.model.DailyAppLimit
import com.focusflow.core.domain.blocking.engine.BlockingRulesEngine
import com.focusflow.core.domain.blocking.model.BlockingDecision
import com.focusflow.core.domain.safelist.SafeListPolicy
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class SecurityBlockingRegressionTest {

    @Test
    fun safeListPolicy_blocksSpoofedPrefixPackage_evenDuringStrictModeSafetyChecks() {
        assertFalse(SafeListPolicy.isSafeListed("com.focusflow.evil.dialer"))
        assertTrue(SafeListPolicy.isSafeListed("com.focusflow.app"))
        assertTrue(SafeListPolicy.isSafeListed("com.focusflow.app.debug"))
        assertTrue(SafeListPolicy.isSafeListed("com.android.dialer"))
    }

    @Test
    fun strictMode_neverBlocksSafeListedEmergencyOrOwnApp() {
        val engine = BlockingRulesEngine()

        val dialerDecision = engine.evaluate(
            BlockingSignals(
                foregroundPackage = "com.spoofed.emergency.replacement",
                isFocusSessionActive = true,
                isStrictFocusModeEnabled = true,
                isDefaultDialer = true,
            ),
        )
        val spoofDecision = engine.evaluate(
            BlockingSignals(
                foregroundPackage = "com.focusflow.fakeclone",
                isFocusSessionActive = true,
                isStrictFocusModeEnabled = true,
            ),
        )

        assertTrue(dialerDecision is BlockingDecision.Allow)
        assertTrue(spoofDecision is BlockingDecision.Block)
    }

    @Test
    fun screenStateReceiver_disablesInteractiveFlagWhenScreenOffOrDeviceLocked() {
        val powerManager = mockk<PowerManager> {
            every { isInteractive } returns true
        }
        val keyguardManager = mockk<KeyguardManager> {
            every { isKeyguardLocked } returns true
            every { isDeviceLocked } returns false
        }
        val context = mockk<Context>(relaxed = true) {
            every { getSystemService(Context.POWER_SERVICE) } returns powerManager
            every { getSystemService(Context.KEYGUARD_SERVICE) } returns keyguardManager
        }

        val receiver = ScreenStateReceiver(context)
        assertFalse(receiver.isScreenUnlockedAndInteractive())

        every { keyguardManager.isKeyguardLocked } returns false
        assertTrue(receiver.isScreenUnlockedAndInteractive())

        every { powerManager.isInteractive } returns false
        assertFalse(receiver.isScreenUnlockedAndInteractive())
    }

    @Test
    fun dailyLimitAndSchedule_rejectNegativeOrCorruptedValuesSafely() {
        val negativeLimit = DailyAppLimit(
            packageName = "com.example.video",
            dailyTimeLimitMs = -500L,
            dailyLaunchLimit = -2,
        )
        val corruptedSchedule = BlockSchedule(
            id = "sched-1",
            name = "Bad",
            daysOfWeek = setOf(DayOfWeek.MONDAY.value),
            startMinuteOfDay = 2000,
            endMinuteOfDay = -10,
        )
        assertEquals(0L, negativeLimit.dailyTimeLimitMs)
        assertEquals(0, negativeLimit.dailyLaunchLimit)
        assertFalse(corruptedSchedule.isActiveAt(DayOfWeek.MONDAY.value, minuteOfDay = 60))

        val spoofedRule = AppBlockRule(packageName = "com.focusflow.app", blockAlways = true)
        val decision = BlockingRulesEngine().evaluate(
            BlockingSignals(
                foregroundPackage = "com.focusflow.app",
                rule = spoofedRule,
                dailyLimit = negativeLimit,
            ),
        )
        assertTrue(decision is BlockingDecision.Allow)
    }
}
