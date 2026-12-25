package com.focusflow.feature.rooms

import app.cash.turbine.test
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.auth.model.UserAccount
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.FocusRoom
import com.focusflow.core.domain.social.model.Friend
import com.focusflow.core.domain.social.model.FriendStatus
import com.focusflow.core.domain.social.model.LeaderboardEntry
import com.focusflow.core.domain.social.model.LeaderboardScope
import com.focusflow.core.domain.social.model.PresenceState
import com.focusflow.core.domain.social.model.RoomParticipant
import com.focusflow.core.domain.social.model.UserPresence
import com.focusflow.core.domain.social.repository.FocusRoomRepository
import com.focusflow.core.domain.social.repository.FriendsRepository
import com.focusflow.core.domain.social.repository.LeaderboardRepository
import com.focusflow.core.domain.social.repository.PresenceRepository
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeAuthRepository : AuthRepository {
        val currentUserFlow = MutableStateFlow<UserAccount?>(
            UserAccount(id = "user-1", displayName = "Alex", email = "alex@example.com", isAnonymous = false),
        )
        override val currentUser: StateFlow<UserAccount?> = currentUserFlow.asStateFlow()
        override val userProfile: Flow<UserProfile?> = flowOf(UserProfile(uid = "user-1"))
        override suspend fun signInAnonymously() = Result.success(currentUserFlow.value!!)
        override suspend fun signInWithGoogle(idToken: String) = Result.success(currentUserFlow.value!!)
        override suspend fun linkGoogleAccount(idToken: String) = Result.success(currentUserFlow.value!!)
        override suspend fun updateDisplayName(displayName: String) = Result.success(Unit)
        override suspend fun signOut(): Result<Unit> {
            currentUserFlow.value = null
            return Result.success(Unit)
        }
        override suspend fun deleteAccount(): Result<Unit> {
            currentUserFlow.value = null
            return Result.success(Unit)
        }
    }

    private class FakeFocusRoomRepository : FocusRoomRepository {
        val publicRoomsFlow = MutableStateFlow<List<FocusRoom>>(emptyList())
        val activeRoomFlow = MutableStateFlow<FocusRoom?>(null)
        val createdRooms = mutableListOf<FocusRoom>()
        var joinError: Throwable? = null

        override fun getPublicRooms(): Flow<List<FocusRoom>> = publicRoomsFlow
        override fun getActiveRoom(): Flow<FocusRoom?> = activeRoomFlow

        override suspend fun createRoom(room: FocusRoom): Result<FocusRoom> {
            createdRooms += room
            activeRoomFlow.value = room
            publicRoomsFlow.value = publicRoomsFlow.value + room
            return Result.success(room)
        }

        override suspend fun joinRoom(roomId: String, accessCode: String?): Result<FocusRoom> {
            joinError?.let { return Result.failure(it) }
            val room = publicRoomsFlow.value.firstOrNull { it.id == roomId }
                ?: return Result.failure(IllegalArgumentException("Missing room"))
            activeRoomFlow.value = room
            return Result.success(room)
        }

        override suspend fun leaveRoom(roomId: String): Result<Unit> {
            activeRoomFlow.value = null
            return Result.success(Unit)
        }
    }

    private class FakePresenceRepository : PresenceRepository {
        val updatedPresences = mutableListOf<UserPresence>()
        var incognitoEnabled = false

        override fun observeRoomPresence(roomId: String): Flow<List<RoomParticipant>> = flowOf(emptyList())
        override suspend fun updatePresence(presence: UserPresence) {
            updatedPresences += presence
        }
        override fun observeUserPresence(userId: String): Flow<UserPresence?> = flowOf(null)
        override suspend fun setIncognito(enabled: Boolean) {
            incognitoEnabled = enabled
        }
    }

    private class FakeLeaderboardRepository : LeaderboardRepository {
        override fun getWeeklyLeaderboard(scope: LeaderboardScope): Flow<List<LeaderboardEntry>> =
            flowOf(
                listOf(
                    LeaderboardEntry(
                        rank = 1,
                        userId = "user-1",
                        displayName = "Alex",
                        totalFocusMinutes = 120L,
                        isCurrentUser = true,
                    ),
                ),
            )
    }

    private class FakeFriendsRepository : FriendsRepository {
        val friendsFlow = MutableStateFlow<List<Friend>>(emptyList())
        var friendRequestError: Throwable? = null

        override fun getFriends(): Flow<List<Friend>> = friendsFlow
        override suspend fun sendFriendRequest(inviteCode: String): Result<Unit> {
            friendRequestError?.let { return Result.failure(it) }
            friendsFlow.value = friendsFlow.value + Friend(
                userId = "buddy-$inviteCode",
                displayName = "Buddy $inviteCode",
                inviteCode = inviteCode,
                status = FriendStatus.ACCEPTED,
            )
            return Result.success(Unit)
        }

        override suspend fun removeFriend(userId: String): Result<Unit> {
            friendsFlow.value = friendsFlow.value.filterNot { it.userId == userId }
            return Result.success(Unit)
        }
    }

    private class FakeClock : Clock {
        var currentMs = 5_000_000L
        override fun now(): Long = currentMs
    }

    private lateinit var authRepository: FakeAuthRepository
    private lateinit var roomRepository: FakeFocusRoomRepository
    private lateinit var presenceRepository: FakePresenceRepository
    private lateinit var leaderboardRepository: FakeLeaderboardRepository
    private lateinit var friendsRepository: FakeFriendsRepository
    private lateinit var clock: FakeClock
    private lateinit var viewModel: RoomsViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        authRepository = FakeAuthRepository()
        roomRepository = FakeFocusRoomRepository()
        presenceRepository = FakePresenceRepository()
        leaderboardRepository = FakeLeaderboardRepository()
        friendsRepository = FakeFriendsRepository()
        clock = FakeClock()
        viewModel = RoomsViewModel(
            focusRoomRepository = roomRepository,
            presenceRepository = presenceRepository,
            leaderboardRepository = leaderboardRepository,
            friendsRepository = friendsRepository,
            authRepository = authRepository,
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun createRoom_whileSignedOut_isRejectedWithoutWriting() = runTest {
        authRepository.currentUserFlow.value = null

        viewModel.uiState.test {
            awaitItem()
            viewModel.onCreateRoom("Deep Study", "Study", 25, isPrivate = false, accessCode = null)
            runCurrent()
            val updated = awaitItem()
            assertTrue(roomRepository.createdRooms.isEmpty())
            assertEquals("Sign in to host a focus room.", updated.message)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun createRoom_clampsInvalidDuration_andRecordsPresenceWithClock() = runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.onCreateRoom("Sprint", "Coding", -5, isPrivate = false, accessCode = null)
            runCurrent()
            awaitItem()
            val created = roomRepository.createdRooms.singleOrNull()
            assertNotNull(created)
            assertEquals(5, created!!.targetDurationMinutes)
            assertEquals("user-1", created.hostUserId)
            assertEquals(clock.currentMs, created.createdAtTimestamp)
            assertEquals(PresenceState.FOCUSING, presenceRepository.updatedPresences.last().state)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun joinAndLeaveRoom_updatesPresenceState_andHandlesPasscodeFailure() = runTest {
        roomRepository.publicRoomsFlow.value = listOf(
            FocusRoom(
                id = "room-1",
                name = "Quiet Hall",
                hostUserId = "host-2",
                hostDisplayName = "Maya",
                subjectTag = "Study",
                isPrivate = true,
                targetDurationMinutes = 50,
            ),
        )
        roomRepository.joinError = IllegalArgumentException("Invalid room passcode")

        viewModel.uiState.test {
            awaitItem()
            viewModel.onJoinRoom("room-1", "wrong")
            runCurrent()
            val failed = awaitItem()
            assertTrue(failed.message?.contains("Invalid room passcode") == true)

            roomRepository.joinError = null
            viewModel.onJoinRoom("room-1", "secret")
            runCurrent()
            awaitItem()
            assertEquals(PresenceState.FOCUSING, presenceRepository.updatedPresences.last().state)

            viewModel.onLeaveRoom("room-1")
            runCurrent()
            awaitItem()
            assertEquals(PresenceState.IDLE, presenceRepository.updatedPresences.last().state)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun incognitoAndScopeAndFriends_updateStateCleanly() = runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.onTabSelected(1)
            runCurrent()
            assertEquals(1, awaitItem().selectedTab)

            viewModel.onLeaderboardScopeChanged(LeaderboardScope.FRIENDS)
            runCurrent()
            assertEquals(LeaderboardScope.FRIENDS, awaitItem().leaderboardScope)

            viewModel.onToggleIncognito(true)
            runCurrent()
            val incognitoState = awaitItem()
            assertTrue(incognitoState.isIncognito)
            assertTrue(presenceRepository.incognitoEnabled)

            viewModel.onSendFriendRequest("ABC123")
            runCurrent()
            val withFriend = awaitItem()
            assertEquals(1, withFriend.friends.size)

            viewModel.onRemoveFriend("buddy-ABC123")
            runCurrent()
            assertEquals(0, awaitItem().friends.size)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
