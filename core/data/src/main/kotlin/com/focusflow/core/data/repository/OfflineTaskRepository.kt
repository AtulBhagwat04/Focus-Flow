package com.focusflow.core.data.repository

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.TaskDao
import com.focusflow.core.data.local.entity.TaskEntity
import com.focusflow.core.data.local.entity.asDomainModel
import com.focusflow.core.data.local.entity.asEntity
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.model.FocusTask
import com.focusflow.core.domain.repository.TaskRepository
import com.focusflow.core.domain.sync.repository.SyncRepository
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

private const val MAX_TASK_TITLE_LENGTH = 200
private const val MAX_TASK_DURATION_MINUTES = 480
private const val DEFAULT_TASK_DURATION_MINUTES = 25
private const val SECONDS_PER_MINUTE = 60

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class OfflineTaskRepository @Inject constructor(
    private val taskDao: TaskDao,
    private val firestore: FirebaseFirestore,
    private val authRepository: AuthRepository,
    private val syncRepositoryProvider: Provider<SyncRepository>,
    private val clock: Clock,
    private val dispatcherProvider: DispatcherProvider,
) : TaskRepository {

    override val tasks: Flow<List<FocusTask>> = authRepository.currentUser.flatMapLatest { user ->
        if (user == null) {
            taskDao.getTasks().map { entities -> entities.map { it.asDomainModel() } }
        } else {
            channelFlow {
                val remoteListenerJob = launch(dispatcherProvider.io) {
                    observeRemoteTaskChanges(user.uid).collect {}
                }
                val localCollectorJob = launch {
                    taskDao.getTasks()
                        .map { entities -> entities.map { it.asDomainModel() } }
                        .collect { send(it) }
                }
                localCollectorJob.join()
                remoteListenerJob.cancel()
            }
        }
    }

    override val activeTask: Flow<FocusTask?> =
        taskDao.getActiveTask().map { it?.asDomainModel() }

    override suspend fun getTasks(): List<FocusTask> =
        taskDao.getAllTasks().map { it.asDomainModel() }

    override suspend fun addTask(title: String, durationMinutes: Int): FocusTask {
        val cleanTitle = sanitizeTitle(title)
        require(cleanTitle.isNotBlank()) { "Task title cannot be blank" }
        val safeDuration = durationMinutes.coerceIn(1, MAX_TASK_DURATION_MINUTES)
        val now = clock.now()
        val newTask = FocusTask(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            durationMinutes = safeDuration,
            completedSeconds = 0,
            isCompleted = false,
            isCurrentFocus = false,
        )
        val entity = newTask.asEntity(createdAtEpochMs = now, updatedAtEpochMs = now)
        taskDao.upsertTask(entity)
        syncTaskToFirestore(entity)
        return newTask
    }

    override suspend fun toggleTaskCompleted(taskId: String): FocusTask? {
        val current = taskDao.getTaskById(taskId) ?: return null
        val newCompleted = !current.isCompleted
        val newCompletedSec = if (newCompleted) current.durationMinutes * SECONDS_PER_MINUTE else 0
        val updated = current.copy(
            isCompleted = newCompleted,
            completedSeconds = newCompletedSec,
            isCurrentFocus = if (newCompleted) false else current.isCurrentFocus,
            updatedAtEpochMs = clock.now(),
        )
        taskDao.upsertTask(updated)
        syncTaskToFirestore(updated)
        return updated.asDomainModel()
    }

    override suspend fun selectTaskForFocus(taskId: String): FocusTask? {
        val current = taskDao.getTaskById(taskId) ?: return null
        taskDao.setActiveTask(taskId)
        val updated = current.copy(
            isCurrentFocus = true,
            updatedAtEpochMs = clock.now(),
        )
        taskDao.upsertTask(updated)
        syncTaskToFirestore(updated)
        return updated.asDomainModel()
    }

    override suspend fun recordFocusProgress(taskId: String, additionalSeconds: Int): FocusTask? {
        val current = taskDao.getTaskById(taskId) ?: return null
        val safeDelta = additionalSeconds.coerceAtLeast(0)
        return if (safeDelta == 0) {
            current.asDomainModel()
        } else {
            val maxSec = current.durationMinutes * SECONDS_PER_MINUTE
            val newSec = (current.completedSeconds + safeDelta).coerceAtMost(maxSec)
            val isDone = newSec >= maxSec
            val updated = current.copy(
                completedSeconds = newSec,
                isCompleted = current.isCompleted || isDone,
                isCurrentFocus = if (isDone) false else current.isCurrentFocus,
                updatedAtEpochMs = clock.now(),
            )
            taskDao.upsertTask(updated)
            syncTaskToFirestore(updated)
            updated.asDomainModel()
        }
    }

    override suspend fun completeTask(taskId: String): FocusTask? {
        val current = taskDao.getTaskById(taskId) ?: return null
        val updated = current.copy(
            isCompleted = true,
            completedSeconds = current.durationMinutes * SECONDS_PER_MINUTE,
            isCurrentFocus = false,
            updatedAtEpochMs = clock.now(),
        )
        taskDao.upsertTask(updated)
        syncTaskToFirestore(updated)
        return updated.asDomainModel()
    }

    override suspend fun clearActiveTask() {
        val active = taskDao.getActiveTask().firstOrNull()
        taskDao.clearActiveTask()
        if (active != null) {
            val updated = active.copy(isCurrentFocus = false, updatedAtEpochMs = clock.now())
            syncTaskToFirestore(updated)
        }
    }

    override suspend fun updateTask(taskId: String, title: String, durationMinutes: Int): FocusTask? {
        val current = taskDao.getTaskById(taskId) ?: return null
        val cleanTitle = sanitizeTitle(title)
        require(cleanTitle.isNotBlank()) { "Task title cannot be blank" }
        val newDuration = durationMinutes.coerceIn(1, MAX_TASK_DURATION_MINUTES)
        val maxSec = newDuration * SECONDS_PER_MINUTE
        val newCompletedSec = current.completedSeconds.coerceAtMost(maxSec)
        val isDone = current.isCompleted && newCompletedSec >= maxSec
        val updated = current.copy(
            title = cleanTitle,
            durationMinutes = newDuration,
            completedSeconds = newCompletedSec,
            isCompleted = isDone,
            updatedAtEpochMs = clock.now(),
        )
        taskDao.upsertTask(updated)
        syncTaskToFirestore(updated)
        return updated.asDomainModel()
    }

    override suspend fun deleteTask(taskId: String) {
        taskDao.deleteTask(taskId)
        deleteTaskFromFirestore(taskId)
    }

    /**
     * Scoped remote listener active strictly while a UI collector observes [tasks] for [userId].
     * Never uploads existing local Room rows across accounts on auth transition.
     */
    private fun observeRemoteTaskChanges(userId: String): Flow<Unit> = callbackFlow {
        val registration = firestore.collection("users")
            .document(userId)
            .collection("tasks")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val now = clock.now()
                val changes = snapshot.documentChanges
                if (changes.isEmpty()) return@addSnapshotListener

                launch(dispatcherProvider.io) {
                    for (change in changes) {
                        val doc = change.document
                        val docId = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id
                        if (change.type == DocumentChange.Type.REMOVED) {
                            taskDao.deleteTask(docId)
                            continue
                        }
                        val rawTitle = doc.getString("title") ?: continue
                        val cleanTitle = sanitizeTitle(rawTitle)
                        if (cleanTitle.isBlank()) continue
                        val durationMinutes = (doc.getLong("durationMinutes")?.toInt() ?: DEFAULT_TASK_DURATION_MINUTES)
                            .coerceIn(1, MAX_TASK_DURATION_MINUTES)
                        val maxSec = durationMinutes * SECONDS_PER_MINUTE
                        val completedSeconds = (doc.getLong("completedSeconds")?.toInt() ?: 0)
                            .coerceIn(0, maxSec)
                        val isCompleted = doc.getBoolean("isCompleted") ?: false
                        val isCurrentFocus = doc.getBoolean("isCurrentFocus") ?: false
                        val createdAtEpochMs = (doc.getLong("createdAtEpochMs") ?: now).coerceAtLeast(0L)
                        val updatedAtEpochMs = (doc.getLong("updatedAtEpochMs") ?: now).coerceAtLeast(0L)

                        val remote = TaskEntity(
                            id = docId,
                            title = cleanTitle,
                            durationMinutes = durationMinutes,
                            completedSeconds = completedSeconds,
                            isCompleted = isCompleted,
                            isCurrentFocus = isCurrentFocus,
                            createdAtEpochMs = createdAtEpochMs,
                            updatedAtEpochMs = updatedAtEpochMs,
                        )
                        val local = taskDao.getTaskById(remote.id)
                        if (local == null || remote.updatedAtEpochMs >= local.updatedAtEpochMs) {
                            taskDao.upsertTask(remote)
                        }
                    }
                }
            }
        awaitClose { registration.remove() }
    }

    private fun sanitizeTitle(raw: String): String =
        raw.trim().filterNot { it.isISOControl() }.take(MAX_TASK_TITLE_LENGTH)

    private fun syncTaskToFirestore(entity: TaskEntity) {
        runCatching {
            syncRepositoryProvider.get().enqueueSync()
        }

        val uid = authRepository.currentUser.value?.uid ?: return
        runCatching {
            val data = mapOf(
                "id" to entity.id,
                "title" to entity.title,
                "durationMinutes" to entity.durationMinutes,
                "completedSeconds" to entity.completedSeconds,
                "isCompleted" to entity.isCompleted,
                "isCurrentFocus" to entity.isCurrentFocus,
                "createdAtEpochMs" to entity.createdAtEpochMs,
                "updatedAtEpochMs" to entity.updatedAtEpochMs,
            )
            firestore.collection("users")
                .document(uid)
                .collection("tasks")
                .document(entity.id)
                .set(data, SetOptions.merge())
        }
    }

    private fun deleteTaskFromFirestore(taskId: String) {
        runCatching {
            syncRepositoryProvider.get().enqueueSync()
        }
        val uid = authRepository.currentUser.value?.uid ?: return
        runCatching {
            firestore.collection("users")
                .document(uid)
                .collection("tasks")
                .document(taskId)
                .delete()
        }
    }
}
