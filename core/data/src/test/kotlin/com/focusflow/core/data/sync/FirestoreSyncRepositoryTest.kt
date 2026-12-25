package com.focusflow.core.data.sync

import android.content.Context
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.FocusSessionDao
import com.focusflow.core.data.local.dao.SubjectTagDao
import com.focusflow.core.data.local.dao.TaskDao
import com.focusflow.core.data.local.dao.UsageDao
import com.focusflow.core.data.local.entity.FocusSessionEntity
import com.focusflow.core.data.local.entity.SubjectTagEntity
import com.focusflow.core.data.local.entity.TaskEntity
import com.focusflow.core.domain.auth.model.UserAccount
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreSyncRepositoryTest {

    private class FakeClock(private var nowMs: Long = 1_700_000_000_000L) : Clock {
        override fun now(): Long = nowMs
    }

    private fun fakeAuth(uid: String = "user_1"): AuthRepository = object : AuthRepository {
        override val currentUser: StateFlow<UserAccount?> =
            MutableStateFlow(UserAccount(uid = uid, email = "test@example.com", isAnonymous = false))
        override val userProfile: Flow<UserProfile?> = flowOf(UserProfile(uid = uid))
        override suspend fun signInAnonymously() = kotlin.Result.success(currentUser.value!!)
        override suspend fun signInWithGoogle(idToken: String) = kotlin.Result.success(currentUser.value!!)
        override suspend fun linkGoogleAccount(idToken: String) = kotlin.Result.success(currentUser.value!!)
        override suspend fun updateDisplayName(displayName: String) = kotlin.Result.success(Unit)
        override suspend fun signOut() = kotlin.Result.success(Unit)
        override suspend fun deleteAccount() = kotlin.Result.success(Unit)
    }

    @Test
    fun exportUserDataJson_escapesMaliciousQuotesNewlinesAndBackslashes() = runTest {
        val context = mockk<Context>(relaxed = true)
        val sessionDao = mockk<FocusSessionDao>()
        val tagDao = mockk<SubjectTagDao>()
        val usageDao = mockk<UsageDao>(relaxed = true)
        val taskDao = mockk<TaskDao>()

        every { sessionDao.getHistoricalSessions(any()) } returns flowOf(
            listOf(
                FocusSessionEntity(
                    id = "s\"1",
                    modeType = "POMODORO",
                    state = "COMPLETED",
                    tagId = "t1",
                    targetDurationMs = 1_500_000L,
                    startedAtEpochMs = 1_000L,
                    completedAtEpochMs = 1_501_000L,
                    pausedAtEpochMs = null,
                    totalPausedDurationMs = 0L,
                ),
            ),
        )
        every { tagDao.getAllTags() } returns flowOf(
            listOf(
                SubjectTagEntity(
                    id = "t1",
                    name = "Deep\nWork\\Team",
                    colorHex = "#123456",
                ),
            ),
        )
        coEvery { taskDao.getAllTasks() } returns listOf(
            TaskEntity(
                id = "task1",
                title = "Read \"},\"admin\":true,\"x\":\"",
                durationMinutes = 25,
                completedSeconds = 0,
                isCompleted = false,
                isCurrentFocus = false,
            ),
        )

        val repo = FirestoreSyncRepository(
            context = context,
            focusSessionDao = sessionDao,
            subjectTagDao = tagDao,
            usageDao = usageDao,
            taskDao = taskDao,
            authRepository = fakeAuth(),
            clock = FakeClock(),
        )

        val json = repo.exportUserDataJson().getOrThrow()

        assertTrue(json.contains("""\"admin\":true"""))
        assertTrue(json.contains("""Deep\nWork\\Team"""))
        assertTrue(json.contains("""s\"1"""))
        assertFalse(json.contains(""""admin":true"""))
    }
}
