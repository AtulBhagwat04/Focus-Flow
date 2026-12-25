package com.focusflow.app.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.focusflow.core.designsystem.theme.FocusFlowTheme
import com.focusflow.feature.limits.components.AccessibilityDisclosureDialog
import com.focusflow.feature.timer.TimerScreenContent
import com.focusflow.feature.timer.TimerUiCallbacks
import com.focusflow.feature.timer.TimerUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FocusFlowScreenFlowsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun timerScreen_missingPermissions_showsWarningBannerAndBlocksBlindStart() {
        var started = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                TimerScreenContent(
                    uiState = TimerUiState(
                        hasOverlayPermission = false,
                        hasUsageAccessPermission = false,
                    ),
                    callbacks = TimerUiCallbacks(
                        onStartClicked = { started = true },
                        onPauseClicked = {},
                        onResumeClicked = {},
                        onCompleteClicked = {},
                        onSelectMode = {},
                        onSelectTag = {},
                        onSelectSound = {},
                        onDismissCelebration = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Permissions Needed").assertIsDisplayed()
        composeRule.onNodeWithText("Start Focus").performClick()
        composeRule.onNodeWithText("Not Now").assertIsDisplayed()
        assertTrue(!started)
    }

    @Test
    fun accessibilityDisclosureDialog_confirmsExplicitUserConsent() {
        var confirmed = false
        var dismissed = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                AccessibilityDisclosureDialog(
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.onNodeWithText("Accessibility Disclosure").assertIsDisplayed()
        composeRule.onNodeWithText("Open Settings").performClick()
        assertTrue(confirmed)
        assertTrue(!dismissed)
    }
}
