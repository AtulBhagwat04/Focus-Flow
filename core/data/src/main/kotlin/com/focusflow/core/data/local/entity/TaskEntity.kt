package com.focusflow.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.focusflow.core.domain.model.FocusTask

@Entity(
    tableName = "tasks",
    indices = [
        Index(value = ["isCurrentFocus"]),
        Index(value = ["isCompleted", "createdAtEpochMs"]),
    ],
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val durationMinutes: Int,
    val completedSeconds: Int,
    val isCompleted: Boolean,
    val isCurrentFocus: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

fun TaskEntity.asDomainModel(): FocusTask = FocusTask(
    id = id,
    title = title,
    durationMinutes = durationMinutes,
    completedSeconds = completedSeconds,
    isCompleted = isCompleted,
    isCurrentFocus = isCurrentFocus,
)

fun FocusTask.asEntity(
    createdAtEpochMs: Long = 0L,
    updatedAtEpochMs: Long = 0L,
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    durationMinutes = durationMinutes,
    completedSeconds = completedSeconds,
    isCompleted = isCompleted,
    isCurrentFocus = isCurrentFocus,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
)
