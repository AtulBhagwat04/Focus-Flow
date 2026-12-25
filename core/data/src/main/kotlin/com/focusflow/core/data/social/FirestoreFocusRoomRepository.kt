package com.focusflow.core.data.social

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.SocialDao
import com.focusflow.core.data.local.entity.RoomEntity
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.FocusRoom
import com.focusflow.core.domain.social.repository.FocusRoomRepository
import com.focusflow.core.domain.social.repository.PresenceRepository
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_PUBLIC_ROOMS = 50L
private const val MAX_ROOM_NAME_LEN = 60
private const val MAX_TAG_LEN = 30
private const val MIN_DURATION_MINUTES = 1
private const val MAX_DURATION_MINUTES = 480
private const val MIN_PASSCODE_LEN = 4
private const val MAX_PASSCODE_LEN = 32
private const val SALT_BYTES = 16
private const val MAX_PARTICIPANTS = 500
private const val BYTE_MASK = 0xff

@Singleton
class FirestoreFocusRoomRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val socialDao: SocialDao,
    private val authRepository: AuthRepository,
    private val presenceRepository: PresenceRepository,
    private val dispatcherProvider: DispatcherProvider,
    private val clock: Clock,
) : FocusRoomRepository {

    private val secureRandom = SecureRandom()

    override fun getPublicRooms(): Flow<List<FocusRoom>> = callbackFlow {
        val localJob = launch(dispatcherProvider.io) {
            socialDao.getAllRooms().collect { entities ->
                trySend(entities.map { it.toDomain() })
            }
        }

        val listener = firestore.collection("rooms")
            .whereEqualTo("isPrivate", false)
            .limit(MAX_PUBLIC_ROOMS)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val now = clock.now()
                val rooms = snapshot.documents.mapNotNull { doc ->
                    val name = doc.getString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    RoomEntity(
                        id = doc.id,
                        name = name.take(MAX_ROOM_NAME_LEN),
                        hostUserId = doc.getString("hostUserId") ?: "",
                        hostDisplayName = doc.getString("hostDisplayName") ?: "Host",
                        subjectTag = (doc.getString("subjectTag") ?: "General").take(MAX_TAG_LEN),
                        isPrivate = doc.getBoolean("isPrivate") ?: false,
                        accessCode = null,
                        targetDurationMinutes = (doc.getLong("targetDurationMinutes")?.toInt() ?: 25)
                            .coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES),
                        participantCount = (doc.getLong("participantCount")?.toInt() ?: 1)
                            .coerceIn(0, MAX_PARTICIPANTS),
                        createdAtTimestamp = (doc.getLong("createdAtTimestamp") ?: now).coerceAtLeast(0L),
                    )
                }
                launch(dispatcherProvider.io) {
                    socialDao.insertRooms(rooms)
                }
            }

        awaitClose {
            localJob.cancel()
            listener.remove()
        }
    }

    override fun getRoomById(roomId: String): Flow<FocusRoom?> {
        return socialDao.getRoomById(roomId).map { it?.toDomain() }
    }

    override fun getActiveRoom(): Flow<FocusRoom?> {
        return socialDao.getActiveJoinedRoom().map { it?.toDomain() }
    }

    override suspend fun createRoom(room: FocusRoom): Result<String> = runCatching {
        val user = authRepository.currentUser.value
            ?: throw IllegalStateException("Must be signed in to create a room")

        val cleanName = room.name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= MAX_ROOM_NAME_LEN) {
            "Room name must be between 1 and $MAX_ROOM_NAME_LEN characters"
        }
        val cleanTag = room.subjectTag.trim().ifEmpty { "General" }.take(MAX_TAG_LEN)
        require(room.targetDurationMinutes in MIN_DURATION_MINUTES..MAX_DURATION_MINUTES) {
            "Target duration must be between $MIN_DURATION_MINUTES and $MAX_DURATION_MINUTES minutes"
        }

        val cleanPasscode = room.accessCode?.trim()
        if (room.isPrivate) {
            require(!cleanPasscode.isNullOrBlank() && cleanPasscode.length in MIN_PASSCODE_LEN..MAX_PASSCODE_LEN) {
                "Private rooms require a passcode ($MIN_PASSCODE_LEN-$MAX_PASSCODE_LEN characters)"
            }
        }

        val roomId = if (room.id.isNotBlank()) room.id else UUID.randomUUID().toString()
        val now = clock.now()
        val salt = if (room.isPrivate) generateSaltHex() else null
        val passcodeHash = if (room.isPrivate && !cleanPasscode.isNullOrBlank() && salt != null) {
            hashPasscode(roomId, salt, cleanPasscode)
        } else {
            null
        }

        val roomMap = hashMapOf<String, Any?>(
            "name" to cleanName,
            "hostUserId" to user.id,
            "hostDisplayName" to (user.displayName ?: "Host"),
            "subjectTag" to cleanTag,
            "isPrivate" to room.isPrivate,
            "accessCode" to null,
            "passcodeSalt" to salt,
            "passcodeHash" to passcodeHash,
            "targetDurationMinutes" to room.targetDurationMinutes,
            "participantCount" to 1,
            "createdAtTimestamp" to now,
        )

        val roomRef = firestore.collection("rooms").document(roomId)
        val participantRef = roomRef.collection("participants").document(user.id)
        val batch = firestore.batch()
        batch.set(roomRef, roomMap)
        batch.set(
            participantRef,
            mapOf(
                "uid" to user.id,
                "displayName" to (user.displayName ?: "Host"),
                "joinedAtTimestamp" to now,
            ),
        )
        batch.commit().await()

        val entity = RoomEntity(
            id = roomId,
            name = cleanName,
            hostUserId = user.id,
            hostDisplayName = user.displayName ?: "Host",
            subjectTag = cleanTag,
            isPrivate = room.isPrivate,
            accessCode = null,
            targetDurationMinutes = room.targetDurationMinutes,
            participantCount = 1,
            createdAtTimestamp = now,
            isJoined = true,
        )
        socialDao.leaveAllRooms()
        socialDao.insertRoom(entity)

        roomId
    }

    override suspend fun joinRoom(roomId: String, accessCode: String?): Result<Unit> = runCatching {
        val user = authRepository.currentUser.value
            ?: throw IllegalStateException("Must be signed in to join a room")

        val roomRef = firestore.collection("rooms").document(roomId)
        val doc = roomRef.get().await()
        if (!doc.exists()) {
            throw IllegalArgumentException("Room does not exist")
        }

        val isPrivate = doc.getBoolean("isPrivate") ?: false
        if (isPrivate) {
            val salt = doc.getString("passcodeSalt")
            val expectedHash = doc.getString("passcodeHash")
            val provided = accessCode?.trim().orEmpty()
            val matches = if (!salt.isNullOrBlank() && !expectedHash.isNullOrBlank()) {
                hashPasscode(roomId, salt, provided) == expectedHash
            } else {
                false
            }
            if (!matches) {
                throw IllegalArgumentException("Invalid room passcode")
            }
        }

        val participantRef = roomRef.collection("participants").document(user.id)
        val batch = firestore.batch()
        batch.set(
            participantRef,
            mapOf(
                "uid" to user.id,
                "displayName" to (user.displayName ?: "Member"),
                "joinedAtTimestamp" to clock.now(),
            ),
        )
        batch.update(roomRef, "participantCount", FieldValue.increment(1))
        batch.commit().await()

        socialDao.leaveAllRooms()
        socialDao.setRoomJoined(roomId, true)
    }

    override suspend fun leaveRoom(roomId: String): Result<Unit> = runCatching {
        val user = authRepository.currentUser.value
        socialDao.setRoomJoined(roomId, false)

        if (user != null) {
            presenceRepository.leaveRoomPresence(roomId, user.id)
            runCatching {
                val roomRef = firestore.collection("rooms").document(roomId)
                val participantRef = roomRef.collection("participants").document(user.id)
                val batch = firestore.batch()
                batch.delete(participantRef)
                batch.update(roomRef, "participantCount", FieldValue.increment(-1))
                batch.commit().await()
            }
        }
    }

    private fun generateSaltHex(): String {
        val bytes = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it.toInt() and BYTE_MASK) }
    }

    private fun hashPasscode(roomId: String, salt: String, rawCode: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$roomId:$salt:$rawCode".toByteArray(Charsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it.toInt() and BYTE_MASK) }
    }

    private fun RoomEntity.toDomain() = FocusRoom(
        id = id,
        name = name,
        hostUserId = hostUserId,
        hostDisplayName = hostDisplayName,
        subjectTag = subjectTag,
        isPrivate = isPrivate,
        accessCode = accessCode,
        targetDurationMinutes = targetDurationMinutes,
        participantCount = participantCount,
        createdAtTimestamp = createdAtTimestamp,
    )
}
