package com.focusflow.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/**
 * Atomically clears all user-owned local tables on sign-out, account switch, or account deletion,
 * preserving seeded default subject tags while triggering Room invalidation notifications across active flows.
 */
@Dao
interface AccountCleanupDao {

    @Query("DELETE FROM focus_sessions")
    suspend fun clearFocusSessions()

    @Query("DELETE FROM tasks")
    suspend fun clearTasks()

    @Query("DELETE FROM block_rules")
    suspend fun clearBlockRules()

    @Query("DELETE FROM block_schedules")
    suspend fun clearBlockSchedules()

    @Query("DELETE FROM app_limits")
    suspend fun clearAppLimits()

    @Query("DELETE FROM emergency_pass_state")
    suspend fun clearEmergencyPassState()

    @Query("DELETE FROM focus_rooms")
    suspend fun clearFocusRooms()

    @Query("DELETE FROM friends")
    suspend fun clearFriends()

    @Query("DELETE FROM leaderboard_entries")
    suspend fun clearLeaderboardEntries()

    @Query("DELETE FROM study_channels")
    suspend fun clearStudyChannels()

    @Query("DELETE FROM daily_usage")
    suspend fun clearDailyUsage()

    @Query("DELETE FROM app_usage")
    suspend fun clearAppUsage()

    @Query("DELETE FROM user_essential_apps")
    suspend fun clearUserEssentialApps()

    @Query("DELETE FROM subject_tags WHERE isDefault = 0")
    suspend fun clearCustomSubjectTags()

    @Transaction
    suspend fun clearAllUserScopedData() {
        clearFocusSessions()
        clearTasks()
        clearBlockRules()
        clearBlockSchedules()
        clearAppLimits()
        clearEmergencyPassState()
        clearFocusRooms()
        clearFriends()
        clearLeaderboardEntries()
        clearStudyChannels()
        clearDailyUsage()
        clearAppUsage()
        clearUserEssentialApps()
        clearCustomSubjectTags()
    }
}
