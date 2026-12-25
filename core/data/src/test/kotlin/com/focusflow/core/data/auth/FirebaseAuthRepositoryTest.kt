package com.focusflow.core.data.auth

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.FirebaseUserMetadata
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseAuthRepositoryTest {

    private class FakeClock(var nowMs: Long = 1_700_000_000_000L) : Clock {
        override fun now(): Long = nowMs
    }

    private class FakeCleanupCoordinator(initialUid: String? = null) : AccountCleanupCoordinator {
        var lastUid: String? = initialUid
        val clearedCalls = mutableListOf<Boolean>()
        val recordedUids = mutableListOf<String?>()

        override suspend fun getLastActiveUid(): String? = lastUid

        override suspend fun recordActiveUser(uid: String?) {
            lastUid = uid
            recordedUids += uid
        }

        override suspend fun clearAccountScopedData(resetAllPreferences: Boolean) {
            clearedCalls += resetAllPreferences
        }
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val main: CoroutineDispatcher = dispatcher
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
        override val unconfined: CoroutineDispatcher = dispatcher
    }

    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore
    private lateinit var database: FirebaseDatabase
    private lateinit var usersCollection: CollectionReference
    private lateinit var userDoc: DocumentReference
    private lateinit var presenceRef: DatabaseReference
    private lateinit var presenceChildRef: DatabaseReference

    @Before
    fun setUp() {
        auth = mockk(relaxed = true)
        firestore = mockk(relaxed = true)
        database = mockk(relaxed = true)
        usersCollection = mockk(relaxed = true)
        userDoc = mockk(relaxed = true)
        presenceRef = mockk(relaxed = true)
        presenceChildRef = mockk(relaxed = true)

        every { firestore.collection("users") } returns usersCollection
        every { usersCollection.document(any()) } returns userDoc
        every { userDoc.set(any(), any<SetOptions>()) } returns Tasks.forResult(null)
        every { userDoc.delete() } returns Tasks.forResult(null)

        val emptySnap = mockk<DocumentSnapshot>(relaxed = true)
        every { emptySnap.exists() } returns false
        every { userDoc.get() } returns Tasks.forResult(emptySnap)

        val subCol = mockk<CollectionReference>(relaxed = true)
        val emptyQuerySnap = mockk<QuerySnapshot>(relaxed = true)
        every { emptyQuerySnap.isEmpty } returns true
        every { userDoc.collection(any()) } returns subCol
        every { subCol.limit(any()) } returns subCol
        every { subCol.get() } returns Tasks.forResult(emptyQuerySnap)

        val batch = mockk<WriteBatch>(relaxed = true)
        every { batch.commit() } returns Tasks.forResult(null)
        every { firestore.batch() } returns batch

        every { database.getReference("presence") } returns presenceRef
        every { presenceRef.child(any()) } returns presenceChildRef
        every { presenceChildRef.updateChildren(any()) } returns Tasks.forResult(null)
        every { presenceChildRef.removeValue() } returns Tasks.forResult(null)

        mockkStatic(GoogleAuthProvider::class)
        every { GoogleAuthProvider.getCredential(any(), any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkStatic(GoogleAuthProvider::class)
    }

    @Test
    fun signOut_marksPresenceOfflineBeforeSignOut_andClearsAccountData() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firebaseUser = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-a"
            every { isAnonymous } returns false
        }
        every { auth.currentUser } returns firebaseUser

        val cleanup = FakeCleanupCoordinator(initialUid = "uid-a")
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = cleanup,
            clock = FakeClock(),
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
        )

        val result = repo.signOut()

        assertTrue(result.isSuccess)
        assertNull(repo.currentUser.value)
        assertEquals(listOf(false), cleanup.clearedCalls)
        assertNull(cleanup.lastUid)
        verify { presenceRef.child("uid-a") }
        verify { presenceChildRef.updateChildren(match { it["state"] == "OFFLINE" }) }
        verify { auth.signOut() }
    }

    @Test
    fun signInWithGoogle_whenSwitchingAccounts_clearsPreviousUsersLocalData() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val userB = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-b"
            every { displayName } returns "User B"
            every { email } returns "b@example.com"
            every { isAnonymous } returns false
        }
        val authResult = mockk<AuthResult>(relaxed = true) {
            every { user } returns userB
        }
        every { auth.currentUser } returns null
        every { auth.signInWithCredential(any()) } returns Tasks.forResult(authResult)

        val cleanup = FakeCleanupCoordinator(initialUid = "uid-a")
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = cleanup,
            clock = FakeClock(),
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
        )

        val result = repo.signInWithGoogle("valid-google-id-token")

        assertTrue(result.isSuccess)
        assertEquals("uid-b", result.getOrNull()?.uid)
        assertEquals(listOf(false), cleanup.clearedCalls)
        assertEquals("uid-b", cleanup.lastUid)
    }

    @Test
    fun linkGoogleAccount_whenSameUidPreserved_doesNotWipeGuestData() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val guestUser = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-guest"
            every { isAnonymous } returns true
        }
        val linkedUser = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-guest"
            every { displayName } returns "Linked User"
            every { isAnonymous } returns false
        }
        val authResult = mockk<AuthResult>(relaxed = true) {
            every { user } returns linkedUser
        }
        every { auth.currentUser } returns guestUser
        every { guestUser.linkWithCredential(any()) } returns Tasks.forResult(authResult)

        val cleanup = FakeCleanupCoordinator(initialUid = "uid-guest")
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = cleanup,
            clock = FakeClock(),
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
        )

        val result = repo.linkGoogleAccount("valid-google-id-token")

        assertTrue(result.isSuccess)
        assertTrue(cleanup.clearedCalls.isEmpty())
        assertEquals("uid-guest", cleanup.lastUid)
    }

    @Test
    fun deleteAccount_whenLoginTooOld_failsWithoutDeletingRemoteOrLocalData() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeClock(nowMs = 1_700_000_000_000L)
        val meta = mockk<FirebaseUserMetadata> {
            every { lastSignInTimestamp } returns clock.nowMs - (10 * 60_000L)
        }
        val user = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-old"
            every { metadata } returns meta
        }
        every { auth.currentUser } returns user

        val cleanup = FakeCleanupCoordinator(initialUid = "uid-old")
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = cleanup,
            clock = clock,
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
        )

        val result = repo.deleteAccount()

        assertTrue(result.isFailure)
        assertTrue(cleanup.clearedCalls.isEmpty())
        verify(exactly = 0) { userDoc.delete() }
        verify(exactly = 0) { user.delete() }
    }

    @Test
    fun deleteAccount_whenRecentlySignedIn_deletesAccountAndResetsAllLocalState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeClock(nowMs = 1_700_000_000_000L)
        val meta = mockk<FirebaseUserMetadata> {
            every { lastSignInTimestamp } returns clock.nowMs - 30_000L
        }
        val user = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-fresh"
            every { metadata } returns meta
            every { delete() } returns Tasks.forResult(null)
        }
        every { auth.currentUser } returns user

        val cleanup = FakeCleanupCoordinator(initialUid = "uid-fresh")
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = cleanup,
            clock = clock,
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
        )

        val result = repo.deleteAccount()

        assertTrue(result.isSuccess)
        assertNull(repo.currentUser.value)
        assertEquals(listOf(true), cleanup.clearedCalls)
        verify { userDoc.delete() }
        verify { user.delete() }
    }

    @Test
    fun updateDisplayName_rejectsBlankAndSanitizesValidInput() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val user = mockk<FirebaseUser>(relaxed = true) {
            every { uid } returns "uid-1"
            every { displayName } returns "Aarav"
            every { updateProfile(any()) } returns Tasks.forResult(null)
        }
        every { auth.currentUser } returns user

        val capturedNames = mutableListOf<String>()
        val mockRequest = mockk<UserProfileChangeRequest>(relaxed = true)
        val repo = FirebaseAuthRepository(
            cleanupCoordinator = FakeCleanupCoordinator("uid-1"),
            clock = FakeClock(),
            dispatcherProvider = testDispatchers(dispatcher),
            authProvider = { auth },
            firestoreProvider = { firestore },
            databaseProvider = { database },
            profileRequestFactory = { name ->
                capturedNames += name
                mockRequest
            },
        )

        assertTrue(repo.updateDisplayName("   ").isFailure)

        val ok = repo.updateDisplayName("  Diya\nPatel  ")
        assertTrue(ok.isSuccess)
        assertEquals(listOf("DiyaPatel"), capturedNames)
        verify { userDoc.set(match<Map<String, Any?>> { it["displayName"] == "DiyaPatel" }, any<SetOptions>()) }
        assertFalse(repo.currentUser.value == null)
    }
}
