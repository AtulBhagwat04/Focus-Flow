package com.focusflow.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.focusflow.core.data.local.entity.FocusSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusSessionDao {

    @Query(
        """
        SELECT * FROM focus_sessions 
        WHERE state IN ('RUNNING', 'PAUSED') 
        ORDER BY startedAtEpochMs DESC 
        LIMIT 1
        """
    )
    fun getActiveSession(): Flow<FocusSessionEntity?>

    @Query(
        """
        SELECT * FROM focus_sessions 
        WHERE state IN ('RUNNING', 'PAUSED') 
        ORDER BY startedAtEpochMs DESC 
        LIMIT 1
        """
    )
    suspend fun getActiveSessionOnce(): FocusSessionEntity?

    @Query(
        """
        UPDATE focus_sessions
        SET state = 'ABORTED',
            pausedAtEpochMs = NULL,
            pausedAtElapsedMs = NULL,
            completedAtEpochMs = :completedAtEpochMs,
            xpEarned = 0
        WHERE state IN ('RUNNING', 'PAUSED')
        """
    )
    suspend fun abortAllActiveSessions(completedAtEpochMs: Long)

    @Query(
        """
        SELECT * FROM focus_sessions 
        WHERE state IN ('COMPLETED', 'ABORTED') 
        ORDER BY startedAtEpochMs DESC 
        LIMIT :limit
        """
    )
    fun getHistoricalSessions(limit: Int): Flow<List<FocusSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    suspend fun getSessionById(id: String): FocusSessionEntity?

    @Query(
        """
        SELECT COALESCE(
            SUM(
                CASE
                    WHEN accumulatedElapsedBeforeCurrentRunMs > 0 THEN accumulatedElapsedBeforeCurrentRunMs
                    ELSE MAX(0, COALESCE(completedAtEpochMs, startedAtEpochMs) - startedAtEpochMs - totalPausedDurationMs)
                END
            ),
            0
        )
        FROM focus_sessions
        WHERE (state = 'COMPLETED' OR (state = 'ABORTED' AND completedAtEpochMs IS NOT NULL AND completedAtEpochMs > startedAtEpochMs))
          AND startedAtEpochMs >= :startEpochMs
          AND startedAtEpochMs < :endEpochMs
        """
    )
    fun observeFocusDurationBetween(startEpochMs: Long, endEpochMs: Long): Flow<Long>

    @Query(
        """
        SELECT * FROM focus_sessions 
        WHERE (state = 'COMPLETED' OR (state = 'ABORTED' AND completedAtEpochMs IS NOT NULL AND completedAtEpochMs > startedAtEpochMs))
          AND startedAtEpochMs >= :startEpochMs
          AND startedAtEpochMs < :endEpochMs
        ORDER BY startedAtEpochMs ASC
        """
    )
    fun observeCompletedSessionsBetween(startEpochMs: Long, endEpochMs: Long): Flow<List<FocusSessionEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM focus_sessions 
        WHERE (state = 'COMPLETED' OR (state = 'ABORTED' AND completedAtEpochMs IS NOT NULL AND completedAtEpochMs > startedAtEpochMs))
        """
    )
    fun observeCompletedSessionCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM focus_sessions 
        WHERE (state = 'COMPLETED' OR (state = 'ABORTED' AND completedAtEpochMs IS NOT NULL AND completedAtEpochMs > startedAtEpochMs))
        ORDER BY startedAtEpochMs DESC
        """
    )
    fun observeAllCompletedSessions(): Flow<List<FocusSessionEntity>>

    @Query("DELETE FROM focus_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)
}
