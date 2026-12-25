package com.focusflow.core.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusFlowMigrationsTest {

    @Test
    fun migration6To7_altersFocusSessionsNonDestructively() {
        val executedSql = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true) {
            every { execSQL(capture(executedSql)) } returns Unit
        }

        FocusFlowMigrations.MIGRATION_6_7.migrate(db)

        assertEquals(6, FocusFlowMigrations.MIGRATION_6_7.startVersion)
        assertEquals(7, FocusFlowMigrations.MIGRATION_6_7.endVersion)
        assertEquals(3, executedSql.size)
        verify { db.execSQL("ALTER TABLE focus_sessions ADD COLUMN startedAtElapsedMs INTEGER") }
        verify { db.execSQL("ALTER TABLE focus_sessions ADD COLUMN pausedAtElapsedMs INTEGER") }
        verify {
            db.execSQL(
                "ALTER TABLE focus_sessions ADD COLUMN accumulatedElapsedBeforeCurrentRunMs INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    @Test
    fun migration7To8_createsQueryAlignedIndexesOnly() {
        val executedSql = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true) {
            every { execSQL(capture(executedSql)) } returns Unit
        }

        FocusFlowMigrations.MIGRATION_7_8.migrate(db)

        assertEquals(7, FocusFlowMigrations.MIGRATION_7_8.startVersion)
        assertEquals(8, FocusFlowMigrations.MIGRATION_7_8.endVersion)
        assertEquals(6, executedSql.size)
        assertEquals(true, executedSql.all { it.startsWith("CREATE INDEX IF NOT EXISTS") })
    }
}
