package com.focusflow.core.data.social

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.SocialDao
import com.focusflow.core.data.local.entity.FriendEntity
import com.focusflow.core.data.local.entity.LeaderboardEntryEntity
import com.focusflow.core.data.local.entity.RoomEntity
import com.focusflow.core.domain.auth.model.UserAccount
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.FocusRoom
import com.focusflow.core.domain.social.model.LeaderboardScope
import com.focusflow.core.domain.social.repository.PresenceRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreSocialSecurityTest {

    private class FakeSocialDao : SocialDao {
        val rooms = MutableStateFlow<List<RoomEntity>>(emptyList())
        val friends = MutableStateFlow<List<FriendEntity>>(emptyList())
        val leaderboard = MutableStateFlow<List<LeaderboardEntryEntity>>(emptyList())

        override fun getAllRooms(): Flow<List<RoomEntity>> = rooms
        override fun getRoomById(roomId: String): Flow<RoomEntity?> = flowOf(rooms.value.firstOrNull { it.id == roomId })
        override fun getActiveJoinedRoom(): Flow<RoomEntity?> = flowOf(rooms.value.firstOrNull { it.isJoined })
        override suspend fun insertRooms(rooms: List<RoomEntity>) { this.rooms.value = rooms }
        override suspend fun insertRoom(room: RoomEntity) { rooms.value = rooms.value + room }
        override suspend fun setRoomJoined(roomId: String, isJoined: Boolean) {
            rooms.value = rooms.value.map { if (it.id == roomId) it.copy(isJoined = isJoined) else it }
        }
        override suspend fun leaveAllRooms() { rooms.value = rooms.value.map { it.copy(isJoined = false) } }
        override suspend fun deleteRoom(roomId: String) { rooms.value = rooms.value.filterNot { it.id == roomId } }
        override fun getFriends(): Flow<List<FriendEntity>> = friends
        override suspend fun insertFriends(friends: List<FriendEntity>) { this.friends.value = friends }
        override suspend fun deleteFriend(userId: String) { friends.value = friends.value.filterNot { it.userId == userId } }
        override fun getLeaderboard(scope: String): Flow<List<LeaderboardEntryEntity>> = leaderboard
        override suspend fun insertLeaderboard(entries: List<LeaderboardEntryEntity>) { leaderboard.value = entries }
        override suspend fun clearLeaderboard(scope: String) { leaderboard.value = emptyList() }
    }

    private class FakeClock(private var nowMs: Long = 1_700_000_000_000L) : Clock {
        override fun now(): Long = nowMs
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val main: CoroutineDispatcher = dispatcher
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
        override val unconfined: CoroutineDispatcher = dispatcher
    }

    private fun fakeAuth(uid: String = "uid_owner"): AuthRepository = object : AuthRepository {
        override val currentUser: StateFlow<UserAccount?> =
            MutableStateFlow(UserAccount(uid = uid, displayName = "Owner", isAnonymous = false))
        override val userProfile: Flow<UserProfile?> = flowOf(UserProfile(uid = uid))
        override suspend fun signInAnonymously() = kotlin.Result.success(currentUser.value!!)
        override suspend fun signInWithGoogle(idToken: String) = kotlin.Result.success(currentUser.value!!)
        override suspend fun linkGoogleAccount(idToken: String) = kotlin.Result.success(currentUser.value!!)
        override suspend fun updateDisplayName(displayName: String) = kotlin.Result.success(Unit)
        override suspend fun signOut() = kotlin.Result.success(Unit)
        override suspend fun deleteAccount() = kotlin.Result.success(Unit)
    }

    @Test
    fun getWeeklyLeaderboard_whenEmpty_emitsEmptyListWithoutSeedingFakeEntries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firestore = mockk<FirebaseFirestore>(relaxed = true)
        val dao = FakeSocialDao()
        val query = mockk<Query>(relaxed = true)
        every { firestore.collection("leaderboards").document(any()).collection("entries") } returns mockk {
            every { orderBy(any<String>(), any()) } returns query
        }
        every { query.limit(any()) } returns query
        every { query.addSnapshotListener(any()) } returns mockk<ListenerRegistration>(relaxed = true)

        val repo = FirestoreLeaderboardRepository(
            firestore = firestore,
            socialDao = dao,
            authRepository = fakeAuth(),
            dispatcherProvider = testDispatchers(dispatcher),
        )

        val items = repo.getWeeklyLeaderboard(LeaderboardScope.GLOBAL).first()
        assertTrue(items.isEmpty())
        assertTrue(dao.leaderboard.value.isEmpty())
    }

    @Test
    fun sendFriendRequest_missingInviteCode_failsWithoutCreatingFakeFriend() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firestore = mockk<FirebaseFirestore>(relaxed = true)
        val dao = FakeSocialDao()
        val missingDoc = mockk<DocumentSnapshot> { every { exists() } returns false }
        val docRef = mockk<DocumentReference> { every { get() } returns Tasks.forResult(missingDoc) }
        val collectionRef = mockk<CollectionReference> { every { document("UNKNOWN123") } returns docRef }
        every { firestore.collection("inviteCodes") } returns collectionRef

        val repo = FirestoreFriendsRepository(
            firestore = firestore,
            socialDao = dao,
            authRepository = fakeAuth(),
            dispatcherProvider = testDispatchers(dispatcher),
            clock = FakeClock(),
        )

        val result = repo.sendFriendRequest("unknown123")
        assertTrue(result.isFailure)
        assertTrue(dao.friends.value.isEmpty())
    }

    @Test
    fun createRoom_privateRoom_neverStoresPlaintextAccessCodeInFirestoreDoc() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firestore = mockk<FirebaseFirestore>(relaxed = true)
        val dao = FakeSocialDao()
        val presence = mockk<PresenceRepository>(relaxed = true)
        val batch = mockk<WriteBatch>(relaxed = true)
        val mapSlot = slot<Map<String, Any?>>()
        val roomRef = mockk<DocumentReference>(relaxed = true)
        val participantRef = mockk<DocumentReference>(relaxed = true)
        every { firestore.collection("rooms").document(any()) } returns roomRef
        every { roomRef.collection("participants").document(any()) } returns participantRef
        every { firestore.batch() } returns batch
        every { batch.set(roomRef, capture(mapSlot)) } returns batch
        every { batch.commit() } returns Tasks.forResult(null)

        val repo = FirestoreFocusRoomRepository(
            firestore = firestore,
            socialDao = dao,
            authRepository = fakeAuth(),
            presenceRepository = presence,
            dispatcherProvider = testDispatchers(dispatcher),
            clock = FakeClock(),
        )

        val createdId = repo.createRoom(
            FocusRoom(
                id = "room_1",
                name = "Deep Study",
                hostUserId = "uid_owner",
                hostDisplayName = "Owner",
                subjectTag = "Math",
                isPrivate = true,
                accessCode = "9876",
                targetDurationMinutes = 50,
            ),
        ).getOrThrow()

        assertEquals("room_1", createdId)
        assertNull(mapSlot.captured["accessCode"])
        assertTrue((mapSlot.captured["passcodeHash"] as? String)?.isNotBlank() == true)
        assertTrue((mapSlot.captured["passcodeSalt"] as? String)?.isNotBlank() == true)
    }

    @Test
    fun createRoom_invalidDuration_rejectsInput() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = FirestoreFocusRoomRepository(
            firestore = mockk(relaxed = true),
            socialDao = FakeSocialDao(),
            authRepository = fakeAuth(),
            presenceRepository = mockk(relaxed = true),
            dispatcherProvider = testDispatchers(dispatcher),
            clock = FakeClock(),
        )

        val res = repo.createRoom(
            FocusRoom(
                id = "r2",
                name = "Bad Room",
                hostUserId = "uid_owner",
                hostDisplayName = "Owner",
                subjectTag = "Code",
                targetDurationMinutes = -15,
            ),
        )
        assertTrue(res.isFailure)
    }
}
