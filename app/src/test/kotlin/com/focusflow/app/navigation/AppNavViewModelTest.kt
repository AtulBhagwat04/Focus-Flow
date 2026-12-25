package com.focusflow.app.navigation

import app.cash.turbine.test
import com.focusflow.core.domain.auth.model.UserAccount
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.model.FocusTask
import com.focusflow.core.domain.repository.TaskRepository
import com.focusflow.core.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppNavViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeAuthRepository(initialUser: UserAccount?) : AuthRepository {
        val userFlow = MutableStateFlow(initialUser)
        override val currentUser: StateFlow<UserAccount?> = userFlow.asStateFlow()
        override val userProfile: Flow<UserProfile?> = flowOf(null)
        override suspend fun signInAnonymously() = Result.failure<UserAccount>(UnsupportedOperationException())
        override suspend fun signInWithGoogle(idToken: String) = Result.failure<UserAccount>(UnsupportedOperationException())
        override suspend fun linkGoogleAccount(idToken: String) = Result.failure<UserAccount>(UnsupportedOperationException())
        override suspend fun updateDisplayName(displayName: String) = Result.success(Unit)
        override suspend fun signOut(): Result<Unit> {
            userFlow.value = null
            return Result.success(Unit)
        }
        override suspend fun deleteAccount(): Result<Unit> {
            userFlow.value = null
            return Result.success(Unit)
        }
    }

    private class FakeTaskRepository : TaskRepository {
        val activeTaskFlow = MutableStateFlow<FocusTask?>(null)
        override val tasks: Flow<List<FocusTask>> = flowOf(emptyList())
        override val activeTask: Flow<FocusTask?> = activeTaskFlow
        override suspend fun getTasks(): List<FocusTask> = emptyList()
        override suspend fun addTask(title: String, durationMinutes: Int) = error("unused")
        override suspend fun toggleTaskCompleted(taskId: String): FocusTask? = null
        override suspend fun selectTaskForFocus(taskId: String): FocusTask? = null
        override suspend fun recordFocusProgress(taskId: String, additionalSeconds: Int): FocusTask? = null
        override suspend fun completeTask(taskId: String): FocusTask? = null
        override suspend fun clearActiveTask() {}
    }

    private class FakePrefsRepository : UserPreferencesRepository {
        val onboardingFlow = MutableStateFlow(false)
        override fun getWeeklyGoalHours(): Flow<Int> = flowOf(16)
        override suspend fun setWeeklyGoalHours(hours: Int) {}
        override fun getRemindersEnabled(): Flow<Boolean> = flowOf(true)
        override suspend fun setRemindersEnabled(enabled: Boolean) {}
        override fun getStrictFocusModeEnabled(): Flow<Boolean> = flowOf(false)
        override suspend fun setStrictFocusModeEnabled(enabled: Boolean) {}
        override fun getAppearanceTheme(): Flow<String> = flowOf("Light")
        override suspend fun setAppearanceTheme(theme: String) {}
        override fun hasCompletedOnboarding(): Flow<Boolean> = onboardingFlow
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            onboardingFlow.value = completed
        }
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun unauthenticatedStartup_reportsSignedOut_andObservesOnboardingCompletion() = runTest {
        val auth = FakeAuthRepository(initialUser = null)
        val tasks = FakeTaskRepository()
        val prefs = FakePrefsRepository()

        val vm = AppNavViewModel(auth, tasks, prefs)

        assertFalse(vm.isUserSignedInAtStartup)
        assertNull(vm.currentUser.value)

        vm.hasCompletedOnboarding.test {
            assertEquals(false, awaitItem())
            prefs.setOnboardingCompleted(true)
            runCurrent()
            assertEquals(true, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun signedInStartup_tracksRuntimeSignOut_failClosed() = runTest {
        val account = UserAccount(id = "u-1", displayName = "Sam", email = "sam@example.com", isAnonymous = false)
        val auth = FakeAuthRepository(initialUser = account)
        val tasks = FakeTaskRepository()
        val prefs = FakePrefsRepository()

        val vm = AppNavViewModel(auth, tasks, prefs)

        assertTrue(vm.isUserSignedInAtStartup)
        assertEquals("u-1", vm.currentUser.value?.id)

        auth.signOut()
        runCurrent()

        assertNull(vm.currentUser.value)
    }
}
