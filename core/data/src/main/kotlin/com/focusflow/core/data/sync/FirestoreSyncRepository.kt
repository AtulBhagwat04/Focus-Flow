package com.focusflow.core.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.FocusSessionDao
import com.focusflow.core.data.local.dao.SubjectTagDao
import com.focusflow.core.data.local.dao.TaskDao
import com.focusflow.core.data.local.dao.UsageDao
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.sync.model.SyncResult
import com.focusflow.core.domain.sync.repository.SyncRepository
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

private const val SYNC_WORK_NAME = "focus_flow_cloud_sync"
private const val SYNC_SESSION_LIMIT = 100
private const val EXPORT_SESSION_LIMIT = 500
private const val MAX_TASK_MINUTES = 480
private const val HEX_PAD_MASK = 0xFFFF

@Singleton
class FirestoreSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val focusSessionDao: FocusSessionDao,
    private val subjectTagDao: SubjectTagDao,
    private val usageDao: UsageDao,
    private val taskDao: TaskDao,
    private val authRepository: AuthRepository,
    private val clock: Clock,
) : SyncRepository {

    private val firestore: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    private val _isSyncing = MutableStateFlow(false)
    override val isSyncing: Flow<Boolean> = _isSyncing.asStateFlow()

    override fun enqueueSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            SYNC_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override suspend fun performSync(): SyncResult {
        val user = authRepository.currentUser.first() ?: return SyncResult.Success
        _isSyncing.value = true

        return try {
            val sessions = focusSessionDao.getHistoricalSessions(SYNC_SESSION_LIMIT).first()
            val batch = firestore.batch()

            for (session in sessions) {
                if (session.targetDurationMs < 0L || session.startedAtEpochMs < 0L) continue
                val docRef = firestore.collection("users")
                    .document(user.uid)
                    .collection("sessions")
                    .document(session.id)

                val data = mapOf(
                    "id" to session.id,
                    "state" to session.state,
                    "tagId" to session.tagId,
                    "targetDurationMs" to session.targetDurationMs,
                    "startedAtEpochMs" to session.startedAtEpochMs,
                    "completedAtEpochMs" to session.completedAtEpochMs,
                    "totalPausedDurationMs" to session.totalPausedDurationMs.coerceAtLeast(0L),
                )
                batch.set(docRef, data, SetOptions.merge())
            }

            // Sync validated tasks to Firestore
            val tasks = taskDao.getAllTasks()
            for (task in tasks) {
                val cleanTitle = task.title.trim()
                if (cleanTitle.isEmpty()) continue
                val docRef = firestore.collection("users")
                    .document(user.uid)
                    .collection("tasks")
                    .document(task.id)

                val data = mapOf(
                    "id" to task.id,
                    "title" to cleanTitle.take(200),
                    "durationMinutes" to task.durationMinutes.coerceIn(1, MAX_TASK_MINUTES),
                    "completedSeconds" to task.completedSeconds.coerceAtLeast(0),
                    "isCompleted" to task.isCompleted,
                    "isCurrentFocus" to task.isCurrentFocus,
                    "createdAtEpochMs" to task.createdAtEpochMs.coerceAtLeast(0L),
                    "updatedAtEpochMs" to task.updatedAtEpochMs.coerceAtLeast(0L),
                )
                batch.set(docRef, data, SetOptions.merge())
            }

            batch.commit().await()

            // Update sync metadata only (server-authoritative XP/streak/totalFocusMinutes remain protected)
            val userDocRef = firestore.collection("users").document(user.uid)
            userDocRef.set(
                mapOf(
                    "uid" to user.uid,
                    "lastSyncedEpochMs" to clock.now(),
                ),
                SetOptions.merge(),
            ).await()

            SyncResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SyncResult.Failure(e.message ?: "Sync failed")
        } finally {
            _isSyncing.value = false
        }
    }

    override suspend fun exportUserDataJson(): Result<String> {
        return try {
            val sessions = focusSessionDao.getHistoricalSessions(EXPORT_SESSION_LIMIT).first()
            val tags = subjectTagDao.getAllTags().first()
            val tasks = taskDao.getAllTasks()
            val user = authRepository.currentUser.first()

            val sessionsJson = sessions.joinToString(",", "[", "]") { s ->
                val safeId = encodeJsonString(s.id)
                val safeState = encodeJsonString(s.state)
                """{"id":$safeId,"state":$safeState,"startedAt":${s.startedAtEpochMs}}"""
            }
            val tagsJson = tags.joinToString(",", "[", "]") { t ->
                val safeId = encodeJsonString(t.id)
                val safeName = encodeJsonString(t.name)
                val safeColor = encodeJsonString(t.colorHex)
                """{"id":$safeId,"name":$safeName,"color":$safeColor}"""
            }
            val tasksJson = tasks.joinToString(",", "[", "]") { t ->
                val safeId = encodeJsonString(t.id)
                val safeTitle = encodeJsonString(t.title)
                val doneFlag = t.isCompleted
                """{"id":$safeId,"title":$safeTitle,"durationMinutes":${t.durationMinutes},"isCompleted":$doneFlag}"""
            }

            val safeUid = encodeJsonString(user?.uid ?: "anonymous")
            val export = buildString {
                append("{\n")
                append("  \"exportTimestamp\": ${clock.now()},\n")
                append("  \"userId\": $safeUid,\n")
                append("  \"tags\": $tagsJson,\n")
                append("  \"tasks\": $tasksJson,\n")
                append("  \"sessions\": $sessionsJson\n")
                append("}")
            }

            Result.success(export)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun encodeJsonString(raw: String): String {
        val sb = StringBuilder(raw.length + 2)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    val code = ch.code
                    if (code < 0x20 || code == 0x2028 || code == 0x2029) {
                        sb.append("\\u")
                        sb.append((code and HEX_PAD_MASK).toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
