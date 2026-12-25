package com.focusflow.core.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Non-destructive Room database migrations preserving all existing user records.
 */
object FocusFlowMigrations {

    /**
     * Adds monotonic elapsed-time anchor columns to `focus_sessions` for clock-tamper resistance and
     * reboot reconciliation while preserving all historical sessions from schema version 6.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE focus_sessions ADD COLUMN startedAtElapsedMs INTEGER")
            db.execSQL("ALTER TABLE focus_sessions ADD COLUMN pausedAtElapsedMs INTEGER")
            db.execSQL(
                "ALTER TABLE focus_sessions ADD COLUMN accumulatedElapsedBeforeCurrentRunMs INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    /**
     * Adds query-backed indexes on high-frequency DAO filters (`focus_sessions`, `app_usage`, `tasks`,
     * and `leaderboard_entries`) without altering or removing any existing records.
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_focus_sessions_state_startedAtEpochMs` " +
                    "ON `focus_sessions` (`state`, `startedAtEpochMs`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_focus_sessions_startedAtEpochMs` " +
                    "ON `focus_sessions` (`startedAtEpochMs`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_app_usage_epochDay_totalTimeForegroundMs` " +
                    "ON `app_usage` (`epochDay`, `totalTimeForegroundMs`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_tasks_isCurrentFocus` " +
                    "ON `tasks` (`isCurrentFocus`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_tasks_isCompleted_createdAtEpochMs` " +
                    "ON `tasks` (`isCompleted`, `createdAtEpochMs`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_leaderboard_entries_scope_rank` " +
                    "ON `leaderboard_entries` (`scope`, `rank`)",
            )
        }
    }
}
