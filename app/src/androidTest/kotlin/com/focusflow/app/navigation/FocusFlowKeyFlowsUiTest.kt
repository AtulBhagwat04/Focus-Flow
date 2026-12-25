package com.focusflow.app.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.focusflow.core.designsystem.theme.FocusFlowTheme
import com.focusflow.feature.home.HomeScreenContent
import com.focusflow.feature.home.HomeUiState
import com.focusflow.feature.home.login.LoginScreenContent
import com.focusflow.feature.home.login.LoginUiState
import com.focusflow.feature.home.onboarding.OnboardingScreenContent
import com.focusflow.feature.home.onboarding.OnboardingUiState
import com.focusflow.feature.home.tasks.TasksScreenContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FocusFlowKeyFlowsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loginScreen_rendersGoogleCta_andOpensTermsDialog() {
        var termsClicked = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                LoginScreenContent(
                    uiState = LoginUiState(showTermsDialog = false),
                    snackbarHostState = SnackbarHostState(),
                    onContinueWithGoogle = {},
                    onShowTerms = { termsClicked = true },
                    onDismissTerms = {},
                    onShowPrivacy = {},
                    onDismissPrivacy = {},
                )
            }
        }

        composeRule.onNodeWithText("Continue with Google").assertIsDisplayed()
        composeRule.onNodeWithText("Terms of Service").performClick()
        assertTrue(termsClicked)
    }

    @Test
    fun onboardingScreen_triggersNextAndSkipCallbacks() {
        var nextTapped = false
        var skipTapped = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                OnboardingScreenContent(
                    uiState = OnboardingUiState(currentStep = 1),
                    onNextStep = { nextTapped = true },
                    onSkip = { skipTapped = true },
                    onSelectGoal = {},
                    onToggleDistraction = {},
                    onSelectDailyTarget = {},
                )
            }
        }

        composeRule.onNodeWithText("Get Started →").performClick()
        assertTrue(nextTapped)

        composeRule.onNodeWithText("Skip").performClick()
        assertTrue(skipTapped)
    }

    @Test
    fun homeScreen_idleState_rendersAndStartsFocus() {
        var startClicked = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                HomeScreenContent(
                    uiState = HomeUiState(
                        isSessionActive = false,
                        selectedDurationMinutes = 25,
                    ),
                    onStartFocus = { startClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Start Focus").performClick()
        assertTrue(startClicked)
    }

    @Test
    fun homeScreen_runningState_invokesPauseControl() {
        var pauseClicked = false
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                HomeScreenContent(
                    uiState = HomeUiState(
                        isSessionActive = true,
                        isSessionRunning = true,
                        sessionRemainingMs = 900_000L,
                    ),
                    onPauseFocus = { pauseClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Pause").performClick()
        assertTrue(pauseClicked)
    }

    @Test
    fun tasksScreen_emptyState_showsAddPrompt() {
        composeRule.setContent {
            FocusFlowTheme(darkTheme = false, dynamicColor = false) {
                TasksScreenContent(
                    tasks = emptyList(),
                    activeTask = null,
                    onToggleTask = {},
                    onStartFocus = {},
                    onAddTask = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("Daily Tasks").assertIsDisplayed()
    }
}
