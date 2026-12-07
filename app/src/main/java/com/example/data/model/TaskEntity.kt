package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: String = "General",
    val tags: List<String> = emptyList(),
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val dueDate: Long? = null,
    val isCompleted: Boolean = false,
    val subtasks: List<SubTask> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val recurrence: TaskRecurrence = TaskRecurrence.NONE,
    val reminderAt: Long? = null,
    /** Epoch millis when soft-deleted into the 7-day Trash bin, or null if active/normal. */
    val deletedAt: Long? = null
)

object TaskTrashRetention {
    const val RETENTION_DAYS: Int = 7
    const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
    const val RETENTION_MILLIS: Long = RETENTION_DAYS * DAY_MILLIS

    fun cutoffMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return nowMillis - RETENTION_MILLIS
    }

    fun isWithinRetention(
        deletedAt: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (deletedAt == null) return false
        return deletedAt >= cutoffMillis(nowMillis)
    }

    /**
     * Returns whole days remaining before automatic purge (1..7 while active in Trash, 0 if expired).
     */
    fun daysRemaining(
        deletedAt: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        val expiresAt = deletedAt + RETENTION_MILLIS
        val remainingMillis = expiresAt - nowMillis
        if (remainingMillis <= 0L) return 0
        val ceilDays = ((remainingMillis + DAY_MILLIS - 1L) / DAY_MILLIS).toInt()
        return ceilDays.coerceIn(1, RETENTION_DAYS)
    }
}
