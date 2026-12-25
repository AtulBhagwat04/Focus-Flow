package com.focusflow.feature.home.onboarding

import com.focusflow.core.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var prefsRepository: FakeUserPreferencesRepository

    private class FakeUserPreferencesRepository : UserPreferencesRepository {
        val onboardingCompletedFlow = MutableStateFlow(false)
        override fun getWeeklyGoalHours(): Flow<Int> = flowOf(16)
        override suspend fun setWeeklyGoalHours(hours: Int) {}
        override fun getRemindersEnabled(): Flow<Boolean> = flowOf(true)
        override suspend fun setRemindersEnabled(enabled: Boolean) {}
        override fun getStrictFocusModeEnabled(): Flow<Boolean> = flowOf(false)
        override suspend fun setStrictFocusModeEnabled(enabled: Boolean) {}
        override fun getAppearanceTheme(): Flow<String> = flowOf("Light")
        override suspend fun setAppearanceTheme(theme: String) {}
        override fun hasCompletedOnboarding(): Flow<Boolean> = onboardingCompletedFlow
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            onboardingCompletedFlow.value = completed
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        prefsRepository = FakeUserPreferencesRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialUiState_hasStep1AndDefaults() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)
        val state = viewModel.uiState.first()

        assertEquals(1, state.currentStep)
        assertEquals(5, state.totalSteps)
        assertEquals(OnboardingGoal.STUDY, state.selectedGoal)
        assertEquals(DailyFocusTarget.MIN_15, state.selectedDailyTarget)
        assertFalse(state.isCompleted)
        assertFalse(prefsRepository.onboardingCompletedFlow.value)
    }

    @Test
    fun nextStep_advancesThroughSteps() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)

        viewModel.nextStep()
        assertEquals(2, viewModel.uiState.first().currentStep)

        viewModel.nextStep()
        assertEquals(3, viewModel.uiState.first().currentStep)

        viewModel.nextStep()
        assertEquals(4, viewModel.uiState.first().currentStep)

        viewModel.nextStep()
        assertEquals(5, viewModel.uiState.first().currentStep)

        // Calling next on last step completes and persists onboarding
        viewModel.nextStep()
        assertTrue(viewModel.uiState.first().isCompleted)
        assertTrue(prefsRepository.onboardingCompletedFlow.value)
    }

    @Test
    fun previousStep_navigatesBackwards() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)
        viewModel.nextStep() // at step 2
        viewModel.nextStep() // at step 3

        val canGoBack = viewModel.previousStep()
        assertTrue(canGoBack)
        assertEquals(2, viewModel.uiState.first().currentStep)

        val canGoBackAgain = viewModel.previousStep()
        assertTrue(canGoBackAgain)
        assertEquals(1, viewModel.uiState.first().currentStep)

        // Cannot go back from step 1
        val cannotGoBack = viewModel.previousStep()
        assertFalse(cannotGoBack)
        assertEquals(1, viewModel.uiState.first().currentStep)
    }

    @Test
    fun skip_completesOnboarding() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)
        viewModel.skip()
        assertTrue(viewModel.uiState.first().isCompleted)
        assertTrue(prefsRepository.onboardingCompletedFlow.value)
    }

    @Test
    fun selectGoal_updatesSelectedGoal() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)

        viewModel.selectGoal(OnboardingGoal.WORK)
        assertEquals(OnboardingGoal.WORK, viewModel.uiState.first().selectedGoal)

        viewModel.selectGoal(OnboardingGoal.HABITS)
        assertEquals(OnboardingGoal.HABITS, viewModel.uiState.first().selectedGoal)
    }

    @Test
    fun toggleDistraction_togglesItemsInSet() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)

        // DistractionType.GAMES is unselected by default
        viewModel.toggleDistraction(DistractionType.GAMES)
        assertTrue(viewModel.uiState.first().selectedDistractions.contains(DistractionType.GAMES))

        // Toggle again to remove
        viewModel.toggleDistraction(DistractionType.GAMES)
        assertFalse(viewModel.uiState.first().selectedDistractions.contains(DistractionType.GAMES))
    }

    @Test
    fun selectDailyTarget_updatesTarget() = runTest {
        val viewModel = OnboardingViewModel(prefsRepository)

        viewModel.selectDailyTarget(DailyFocusTarget.MIN_30)
        assertEquals(DailyFocusTarget.MIN_30, viewModel.uiState.first().selectedDailyTarget)

        viewModel.selectDailyTarget(DailyFocusTarget.MIN_60)
        assertEquals(DailyFocusTarget.MIN_60, viewModel.uiState.first().selectedDailyTarget)
    }
}
