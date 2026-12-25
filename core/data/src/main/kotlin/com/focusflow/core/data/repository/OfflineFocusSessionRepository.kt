package com.focusflow.core.data.repository

import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.FocusSessionDao
import com.focusflow.core.data.local.entity.asDomainModel
import com.focusflow.core.data.local.entity.asEntity
import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionMode
import com.focusflow.core.domain.model.SessionState
import com.focusflow.core.domain.repository.FocusSessionRepository
import com.focusflow.core.domain.statemachine.FocusStateMachine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OfflineFocusSessionRepository @Inject constructor(
    private val focusSessionDao: FocusSessionDao,
    private val clock: Clock,
) : FocusSessionRepository {

    private val transitionMutex = Mutex()

    override val currentSession: Flow<FocusSession?> =
        focusSessionDao.getActiveSession().map { it?.asDomainModel() }

    override suspend fun startSession(
        mode: SessionMode,
        tagId: String?,
        customTargetDurationMs: Long?,
    ): FocusSession = transitionMutex.withLock {
        val nowEpoch = clock.now()
        val nowElapsed = clock.elapsedRealtime()
        focusSessionDao.abortAllActiveSessions(completedAtEpochMs = nowEpoch)

        val validatedCustomTarget = customTargetDurationMs?.coerceIn(
            1_000L,
            FocusStateMachine.MAX_COUNTDOWN_DURATION_MS,
        )
        val newSession = FocusStateMachine.start(
            id = UUID.randomUUID().toString(),
            mode = mode,
            tagId = tagId,
            startTimeEpochMs = nowEpoch,
            customTargetDurationMs = validatedCustomTarget,
            startElapsedMs = nowElapsed,
        )
        focusSessionDao.upsertSession(newSession.asEntity())
        newSession
    }

    override suspend fun pauseSession(): FocusSession? = transitionMutex.withLock {
        val current = focusSessionDao.getActiveSessionOnce()?.asDomainModel()
        if (current == null || current.state != SessionState.RUNNING) {
            null
        } else {
            val paused = FocusStateMachine.pause(current, clock.now(), clock.elapsedRealtime())
            focusSessionDao.upsertSession(paused.asEntity())
            paused
        }
    }

    override suspend fun resumeSession(): FocusSession? = transitionMutex.withLock {
        val current = focusSessionDao.getActiveSessionOnce()?.asDomainModel()
        if (current == null || current.state != SessionState.PAUSED) {
            null
        } else {
            val resumed = FocusStateMachine.resume(current, clock.now(), clock.elapsedRealtime())
            focusSessionDao.upsertSession(resumed.asEntity())
            resumed
        }
    }

    override suspend fun completeSession(): FocusSession? = transitionMutex.withLock {
        val current = focusSessionDao.getActiveSessionOnce()?.asDomainModel()
        if (current == null || !current.state.isActive) {
            null
        } else {
            val completed = FocusStateMachine.complete(
                session = current,
                completeTimeEpochMs = clock.now(),
                completeElapsedMs = clock.elapsedRealtime(),
            )
            focusSessionDao.upsertSession(completed.asEntity())
            completed
        }
    }

    override suspend fun abortSession(): FocusSession? = transitionMutex.withLock {
        val current = focusSessionDao.getActiveSessionOnce()?.asDomainModel()
        if (current == null || !current.state.isActive) {
            null
        } else {
            val aborted = FocusStateMachine.abort(
                session = current,
                abortTimeEpochMs = clock.now(),
                abortElapsedMs = clock.elapsedRealtime(),
            )
            focusSessionDao.upsertSession(aborted.asEntity())
            aborted
        }
    }

    override suspend fun reconcileActiveSessionAfterBootOrClockChange() = transitionMutex.withLock {
        val current = focusSessionDao.getActiveSessionOnce()?.asDomainModel() ?: return@withLock
        if (current.state != SessionState.RUNNING) return@withLock
        val nowEpoch = clock.now()
        val nowElapsed = clock.elapsedRealtime()
        val reconciled = FocusStateMachine.reconcileAfterReboot(current, nowEpoch, nowElapsed)
        if (reconciled.isTargetReached(nowEpoch, nowElapsed)) {
            val completed = FocusStateMachine.complete(
                session = reconciled,
                completeTimeEpochMs = nowEpoch,
                completeElapsedMs = nowElapsed,
            )
            focusSessionDao.upsertSession(completed.asEntity())
        } else if (reconciled != current) {
            focusSessionDao.upsertSession(reconciled.asEntity())
        }
    }

    override fun getSessionHistory(limit: Int): Flow<List<FocusSession>> =
        focusSessionDao.getHistoricalSessions(limit).map { list ->
            list.map { it.asDomainModel() }
        }

    override fun observeFocusDurationBetween(startEpochMs: Long, endEpochMs: Long): Flow<Long> =
        focusSessionDao.observeFocusDurationBetween(startEpochMs, endEpochMs)

    override fun observeCompletedSessionsBetween(startEpochMs: Long, endEpochMs: Long): Flow<List<FocusSession>> =
        focusSessionDao.observeCompletedSessionsBetween(startEpochMs, endEpochMs).map { list ->
            list.map { it.asDomainModel() }
        }

    override fun observeCompletedSessionCount(): Flow<Int> =
        focusSessionDao.observeCompletedSessionCount()

    override fun observeAllCompletedSessions(): Flow<List<FocusSession>> =
        focusSessionDao.observeAllCompletedSessions().map { list ->
            list.map { it.asDomainModel() }
        }
}
