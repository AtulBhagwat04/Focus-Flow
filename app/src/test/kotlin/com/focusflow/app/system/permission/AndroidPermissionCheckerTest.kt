package com.focusflow.app.system.permission

import android.content.Context
import android.provider.Settings
import com.focusflow.app.system.accessibility.FocusAccessibilityService
import com.focusflow.core.domain.permission.AppPermission
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidPermissionCheckerTest {

    @Test
    fun buildSettingIntentSpec_batteryOptimizationUsesSettingsAction_notRestrictedDialog() {
        val context = mockk<Context>(relaxed = true) {
            every { packageName } returns "com.focusflow.app"
        }
        val checker = AndroidPermissionChecker(context)

        val spec = checker.buildSettingIntentSpec(AppPermission.BATTERY_OPTIMIZATION)

        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, spec.action)
    }

    @Test
    fun buildSettingIntentSpec_accessibilityPassesValidFocusAccessibilityServiceComponent() {
        val context = mockk<Context>(relaxed = true) {
            every { packageName } returns "com.focusflow.app"
        }
        val checker = AndroidPermissionChecker(context)

        val spec = checker.buildSettingIntentSpec(AppPermission.ACCESSIBILITY)

        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, spec.action)
        val extra = spec.extras["extra_accessibility_service"] ?: ""
        assertEquals("com.focusflow.app/${FocusAccessibilityService::class.java.name}", extra)
    }

    @Test
    fun isAccessibilityServiceEnabledInSetting_matchesExactFullAndShortComponent_rejectsOtherServices() {
        val serviceClass = "com.focusflow.app.system.accessibility.FocusAccessibilityService"
        assertTrue(
            AndroidPermissionChecker.isAccessibilityServiceEnabledInSetting(
                enabledServices = "com.other/.Service:com.focusflow.app/$serviceClass",
                packageName = "com.focusflow.app",
                serviceClassName = serviceClass,
            ),
        )
        assertTrue(
            AndroidPermissionChecker.isAccessibilityServiceEnabledInSetting(
                enabledServices = "com.focusflow.app/.system.accessibility.FocusAccessibilityService",
                packageName = "com.focusflow.app",
                serviceClassName = serviceClass,
            ),
        )
        assertFalse(
            AndroidPermissionChecker.isAccessibilityServiceEnabledInSetting(
                enabledServices = "com.focusflow.app/.OtherService:com.focusflow.malware/$serviceClass",
                packageName = "com.focusflow.app",
                serviceClassName = serviceClass,
            ),
        )
    }
}
