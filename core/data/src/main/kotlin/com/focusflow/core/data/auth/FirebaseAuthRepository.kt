package com.focusflow.core.data.auth

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.auth.model.UserAccount
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.PresenceState
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val RECENT_AUTH_WINDOW_MS = 4 * 60_000L
private const val PRESENCE_CLEANUP_TIMEOUT_MS = 2_000L
private const val MAX_DISPLAY_NAME_LENGTH = 50
private const val FIRESTORE_DELETE_BATCH_LIMIT = 100L

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class FirebaseAuthRepository internal constructor(
    private val cleanupCoordinator: AccountCleanupCoordinator,
    private val clock: Clock,
    private val dispatcherProvider: DispatcherProvider,
    private val authProvider: () -> FirebaseAuth,
    private val firestoreProvider: () -> FirebaseFirestore,
    private val databaseProvider: () -> FirebaseDatabase,
    private val profileRequestFactory: (String) -> UserProfileChangeRequest = { cleanName ->
        UserProfileChangeRequest.Builder()
            .setDisplayName(cleanName)
            .build()
    },
) : AuthRepository {

    @Inject
    constructor(
        cleanupCoordinator: AccountCleanupCoordinator,
        clock: Clock,
        dispatcherProvider: DispatcherProvider,
    ) : this(
        cleanupCoordinator = cleanupCoordinator,
        clock = clock,
        dispatcherProvider = dispatcherProvider,
        authProvider = { FirebaseAuth.getInstance() },
        firestoreProvider = { FirebaseFirestore.getInstance() },
        databaseProvider = { FirebaseDatabase.getInstance() },
    )

    private val auth: FirebaseAuth get() = authProvider()
    private val firestore: FirebaseFirestore get() = firestoreProvider()
    private val database: FirebaseDatabase get() = databaseProvider()

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    override val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    init {
        val current = runCatching { auth.currentUser }.getOrNull()
        _currentUser.value = current?.toDomain()
        runCatching {
            auth.addAuthStateListener { firebaseAuth ->
                _currentUser.value = firebaseAuth.currentUser?.toDomain()
            }
        }
    }

    override val userProfile: Flow<UserProfile?> = currentUser.flatMapLatest { user ->
        if (user == null) {
            flowOf(null)
        } else {
            callbackFlow {
                val docRef = firestore.collection("users").document(user.uid)
                val registration = docRef.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        return@addSnapshotListener
                    }
                    if (snapshot != null && snapshot.exists()) {
                        val profile = UserProfile(
                            uid = user.uid,
                            level = (snapshot.getLong("level")?.toInt() ?: 1).coerceAtLeast(1),
                            xp = (snapshot.getLong("xp") ?: 0L).coerceAtLeast(0L),
                            coins = (snapshot.getLong("coins") ?: 0L).coerceAtLeast(0L),
                            currentStreakDays = (snapshot.getLong("currentStreakDays")?.toInt() ?: 0).coerceAtLeast(0),
                            longestStreakDays = (snapshot.getLong("longestStreakDays")?.toInt() ?: 0).coerceAtLeast(0),
                            totalFocusMinutes = (snapshot.getLong("totalFocusMinutes") ?: 0L).coerceAtLeast(0L),
                        )
                        trySend(profile)
                    } else {
                        trySend(UserProfile(uid = user.uid))
                    }
                }
                awaitClose { registration.remove() }
            }
        }
    }

    override suspend fun signInAnonymously(): Result<UserAccount> {
        return try {
            val previousUid = cleanupCoordinator.getLastActiveUid() ?: auth.currentUser?.uid
            val result = auth.signInAnonymously().await()
            val firebaseUser = result.user
                ?: return Result.failure(IllegalStateException("Anonymous user is null"))
            if (previousUid != null && previousUid != firebaseUser.uid) {
                cleanupCoordinator.clearAccountScopedData(resetAllPreferences = false)
            }
            cleanupCoordinator.recordActiveUser(firebaseUser.uid)
            val user = firebaseUser.toDomain()
            _currentUser.value = user
            syncNonProtectedUserMetadata(user)
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun signInWithGoogle(idToken: String): Result<UserAccount> {
        val cleanToken = idToken.trim()
        if (cleanToken.isBlank()) {
            return Result.failure(IllegalArgumentException("Google ID token cannot be blank"))
        }
        return try {
            val previousUid = cleanupCoordinator.getLastActiveUid() ?: auth.currentUser?.uid
            val credential = GoogleAuthProvider.getCredential(cleanToken, null)
            val current = auth.currentUser
            val result = if (current != null && current.isAnonymous) {
                try {
                    current.linkWithCredential(credential).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    auth.signInWithCredential(credential).await()
                }
            } else {
                auth.signInWithCredential(credential).await()
            }
            val firebaseUser = result.user
                ?: return Result.failure(IllegalStateException("User is null after Google sign-in"))
            if (previousUid != null && previousUid != firebaseUser.uid) {
                cleanupCoordinator.clearAccountScopedData(resetAllPreferences = false)
            }
            cleanupCoordinator.recordActiveUser(firebaseUser.uid)
            val user = firebaseUser.toDomain()
            _currentUser.value = user
            syncNonProtectedUserMetadata(user)
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun linkGoogleAccount(idToken: String): Result<UserAccount> {
        val cleanToken = idToken.trim()
        if (cleanToken.isBlank()) {
            return Result.failure(IllegalArgumentException("Google ID token cannot be blank"))
        }
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No current user to link"))
            val previousUid = cleanupCoordinator.getLastActiveUid() ?: user.uid
            val credential = GoogleAuthProvider.getCredential(cleanToken, null)
            val result = user.linkWithCredential(credential).await()
            val firebaseUser = result.user
                ?: return Result.failure(IllegalStateException("Linked user is null"))
            if (previousUid != firebaseUser.uid) {
                cleanupCoordinator.clearAccountScopedData(resetAllPreferences = false)
            }
            cleanupCoordinator.recordActiveUser(firebaseUser.uid)
            val linkedUser = firebaseUser.toDomain()
            _currentUser.value = linkedUser
            syncNonProtectedUserMetadata(linkedUser)
            Result.success(linkedUser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateDisplayName(displayName: String): Result<Unit> {
        val cleanName = displayName.trim()
            .filterNot { it.isISOControl() }
            .take(MAX_DISPLAY_NAME_LENGTH)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Display name cannot be blank"))
        }
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No authenticated user"))
            val request = profileRequestFactory(cleanName)
            user.updateProfile(request).await()
            _currentUser.value = auth.currentUser?.toDomain() ?: _currentUser.value?.copy(displayName = cleanName)
            withTimeoutOrNull(PRESENCE_CLEANUP_TIMEOUT_MS) {
                firestore.collection("users").document(user.uid).set(
                    mapOf(
                        "uid" to user.uid,
                        "displayName" to cleanName,
                        "updatedAtEpochMs" to clock.now(),
                    ),
                    SetOptions.merge(),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun signOut(): Result<Unit> {
        return try {
            val uid = auth.currentUser?.uid
            withContext(dispatcherProvider.io) {
                if (uid != null) {
                    withTimeoutOrNull(PRESENCE_CLEANUP_TIMEOUT_MS) {
                        runCatching {
                            database.getReference("presence").child(uid).updateChildren(
                                mapOf(
                                    "state" to PresenceState.OFFLINE.name,
                                    "sessionRemainingSeconds" to 0L,
                                    "lastSeenTimestamp" to clock.now(),
                                ),
                            ).await()
                        }
                    }
                }
                auth.signOut()
                _currentUser.value = null
                cleanupCoordinator.clearAccountScopedData(resetAllPreferences = false)
                cleanupCoordinator.recordActiveUser(null)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteAccount(): Result<Unit> {
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No current user to delete"))
            val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
            if (lastSignIn > 0L && (clock.now() - lastSignIn) > RECENT_AUTH_WINDOW_MS) {
                return Result.failure(
                    IllegalStateException("Please sign in again before deleting your account."),
                )
            }
            val uid = user.uid
            withContext(dispatcherProvider.io) {
                withTimeoutOrNull(PRESENCE_CLEANUP_TIMEOUT_MS) {
                    runCatching { database.getReference("presence").child(uid).removeValue().await() }
                }
                deleteRemoteUserRecordsBestEffort(uid)
                try {
                    user.delete().await()
                } catch (_: FirebaseAuthRecentLoginRequiredException) {
                    return@withContext Result.failure(
                        IllegalStateException("Please sign in again before deleting your account."),
                    )
                }
                _currentUser.value = null
                cleanupCoordinator.clearAccountScopedData(resetAllPreferences = true)
                cleanupCoordinator.recordActiveUser(null)
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun deleteRemoteUserRecordsBestEffort(uid: String) {
        val userDocRef = firestore.collection("users").document(uid)
        runCatching {
            val userSnapshot = userDocRef.get().await()
            val inviteCode = userSnapshot.getString("inviteCode")?.trim()
            if (!inviteCode.isNullOrBlank()) {
                firestore.collection("inviteCodes").document(inviteCode).delete().await()
            }
        }
        for (subcollection in listOf("sessions", "tasks", "tags")) {
            runCatching {
                val docs = userDocRef.collection(subcollection).limit(FIRESTORE_DELETE_BATCH_LIMIT).get().await()
                if (!docs.isEmpty) {
                    val batch = firestore.batch()
                    docs.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
        }
        runCatching {
            userDocRef.delete().await()
        }
    }

    private suspend fun syncNonProtectedUserMetadata(user: UserAccount) {
        withTimeoutOrNull(PRESENCE_CLEANUP_TIMEOUT_MS) {
            runCatching {
                val data = buildMap<String, Any?> {
                    put("uid", user.uid)
                    put("isAnonymous", user.isAnonymous)
                    put("updatedAtEpochMs", clock.now())
                    user.displayName?.takeIf { it.isNotBlank() }?.let { put("displayName", it.take(MAX_DISPLAY_NAME_LENGTH)) }
                    user.email?.takeIf { it.isNotBlank() }?.let { put("email", it) }
                }
                firestore.collection("users").document(user.uid)
                    .set(data, SetOptions.merge())
                    .await()
            }
        }
    }

    private fun FirebaseUser.toDomain() = UserAccount(
        uid = uid,
        email = email,
        displayName = displayName,
        isAnonymous = isAnonymous,
        photoUrl = photoUrl?.toString(),
    )
}
