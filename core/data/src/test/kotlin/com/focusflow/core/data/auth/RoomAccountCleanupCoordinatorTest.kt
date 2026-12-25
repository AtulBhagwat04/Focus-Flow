package com.focusflow.core.data.auth

import android.app.NotificationManager
import android.content.Context
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.data.local.FocusFlowDatabase
import com.focusflow.core.data.local.dao.AccountCleanupDao
import com.focusflow.core.domain.repository.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomAccountCleanupCoordinatorTest {

    private class FakeUserPrefsRepo : UserPreferencesRepository {
        var lastUid: String? = "uid-a"
        val clearedFlags = mutableListOf<Boolean>()

        override fun getWeeklyGoalHours(): Flow<Int> = MutableStateFlow(16)
        override suspend fun setWeeklyGoalHours(hours: Int) {}
        override fun getRemindersEnabled(): Flow<Boolean> = MutableStateFlow(true)
        override suspend fun setRemindersEnabled(enabled: Boolean) {}
        override fun getStrictFocusModeEnabled(): Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setStrictFocusModeEnabled(enabled: Boolean) {}
        override fun getAppearanceTheme(): Flow<String> = MutableStateFlow("Light")
        override suspend fun setAppearanceTheme(theme: String) {}
        override suspend fun getLastSignedInUid(): String? = lastUid
        override suspend fun setLastSignedInUid(uid: String?) { lastUid = uid }
        override suspend fun clearAccountScopedPreferences(resetAll: Boolean) {
            clearedFlags += resetAll
            if (resetAll) lastUid = null
        }
    }

    @Test
    fun clearAccountScopedData_cancelsSyncWork_clearsRoomAndPreferences() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val unconfined: CoroutineDispatcher = dispatcher
        }
        val context = mockk<Context>(relaxed = true)
        val notificationManager = mockk<NotificationManager>(relaxed = true)
        every { context.getSystemService(Context.NOTIFICATION_SERVICE) } returns notificationManager

        val cancelledWorks = mutableListOf<String>()
        val cleanupDao = mockk<AccountCleanupDao>(relaxed = true)
        coEvery { cleanupDao.clearAllUserScopedData() } returns Unit
        val database = mockk<FocusFlowDatabase>(relaxed = true)
        every { database.accountCleanupDao() } returns cleanupDao

        val prefs = FakeUserPrefsRepo()
        val coordinator = RoomAccountCleanupCoordinator(
            context = context,
            database = database,
            userPreferencesRepository = prefs,
            dispatcherProvider = dispatchers,
            workCanceller = { _, workName -> cancelledWorks += workName },
        )

        coordinator.clearAccountScopedData(resetAllPreferences = true)

        assertEquals(listOf("focus_flow_cloud_sync"), cancelledWorks)
        verify { notificationManager.cancelAll() }
        coVerify(exactly = 1) { cleanupDao.clearAllUserScopedData() }
        assertEquals(listOf(true), prefs.clearedFlags)
    }
}
