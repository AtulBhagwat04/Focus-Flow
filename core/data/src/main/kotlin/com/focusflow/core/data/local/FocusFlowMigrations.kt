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
}
