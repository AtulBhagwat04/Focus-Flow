package com.focusflow.core.data.social

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.SocialDao
import com.focusflow.core.data.local.entity.FriendEntity
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.Friend
import com.focusflow.core.domain.social.model.FriendStatus
import com.focusflow.core.domain.social.repository.FriendsRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_INVITE_CODE_LEN = 24
private const val MAX_DISPLAY_NAME_LEN = 80

@Singleton
class FirestoreFriendsRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val socialDao: SocialDao,
    private val authRepository: AuthRepository,
    private val dispatcherProvider: DispatcherProvider,
    private val clock: Clock,
) : FriendsRepository {

    override fun getFriends(): Flow<List<Friend>> = callbackFlow {
        val localJob = launch(dispatcherProvider.io) {
            socialDao.getFriends().collect { entities ->
                trySend(entities.map { it.toDomain() })
            }
        }

        val user = authRepository.currentUser.value
        if (user != null) {
            val listener = firestore.collection("users")
                .document(user.id)
                .collection("friends")
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val friends = snapshot.documents.mapNotNull { doc ->
                        val friendId = doc.id
                        val displayName = doc.getString("displayName") ?: "Friend"
                        val inviteCode = doc.getString("inviteCode") ?: ""
                        val status = doc.getString("status") ?: FriendStatus.ACCEPTED.name
                        FriendEntity(
                            userId = friendId,
                            displayName = displayName,
                            inviteCode = inviteCode,
                            status = status,
                        )
                    }
                    launch(dispatcherProvider.io) {
                        socialDao.insertFriends(friends)
                    }
                }

            awaitClose {
                localJob.cancel()
                listener.remove()
            }
        } else {
            awaitClose {
                localJob.cancel()
            }
        }
    }

    override suspend fun sendFriendRequest(inviteCode: String): Result<Unit> = runCatching {
        val user = authRepository.currentUser.value
            ?: throw IllegalStateException("Must be signed in to add friends")

        val normalizedCode = inviteCode.trim().uppercase()
        require(normalizedCode.isNotBlank() && normalizedCode.length <= MAX_INVITE_CODE_LEN) {
            "Invite code must be between 1 and $MAX_INVITE_CODE_LEN characters"
        }

        val inviteDoc = firestore.collection("inviteCodes")
            .document(normalizedCode)
            .get()
            .await()

        if (!inviteDoc.exists()) {
            throw IllegalArgumentException("Invite code not found")
        }

        val targetUserId = inviteDoc.getString("uid")
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Invite code is invalid")
        if (targetUserId == user.id) {
            throw IllegalArgumentException("You cannot add yourself as a friend")
        }

        val targetName = (inviteDoc.getString("displayName") ?: "Focus Buddy")
            .trim()
            .take(MAX_DISPLAY_NAME_LEN)
            .ifBlank { "Focus Buddy" }

        val friendData = hashMapOf(
            "displayName" to targetName,
            "inviteCode" to normalizedCode,
            "status" to FriendStatus.ACCEPTED.name,
            "addedAt" to clock.now(),
        )
        firestore.collection("users")
            .document(user.id)
            .collection("friends")
            .document(targetUserId)
            .set(friendData)
            .await()

        val entity = FriendEntity(
            userId = targetUserId,
            displayName = targetName,
            inviteCode = normalizedCode,
            status = FriendStatus.ACCEPTED.name,
        )
        socialDao.insertFriends(listOf(entity))
    }

    override suspend fun acceptFriendRequest(userId: String): Result<Unit> = runCatching {
        val user = authRepository.currentUser.value ?: return@runCatching
        firestore.collection("users")
            .document(user.id)
            .collection("friends")
            .document(userId)
            .update("status", FriendStatus.ACCEPTED.name)
            .await()
    }

    override suspend fun removeFriend(userId: String): Result<Unit> = runCatching {
        val user = authRepository.currentUser.value
        socialDao.deleteFriend(userId)

        if (user != null) {
            firestore.collection("users")
                .document(user.id)
                .collection("friends")
                .document(userId)
                .delete()
                .await()
        }
    }

    private fun FriendEntity.toDomain() = Friend(
        userId = userId,
        displayName = displayName,
        inviteCode = inviteCode,
        status = runCatching { FriendStatus.valueOf(status) }.getOrDefault(FriendStatus.ACCEPTED),
        currentPresence = null,
    )
}
