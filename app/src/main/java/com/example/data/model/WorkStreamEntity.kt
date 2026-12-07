package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

@Entity(tableName = "work_streams")
data class WorkStreamEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val colorHex: String = "#2563EB",
    val defaultBlockMinutes: Int = 25,
    val createdAt: Long = System.currentTimeMillis()
)

enum class WorkTimeframe(val label: String) {
    TODAY("Today"),
    WEEK("7 Days"),
    ALL_TIME("All Time")
}

data class WorkBreakdownItem(
    val key: String,
    val workStreamId: Long?,
    val name: String,
    val colorHex: String,
    val totalMinutes: Int,
    val blockCount: Int,
    val shareFraction: Float
)

data class WorkAnalyticsSummary(
    val timeframe: WorkTimeframe,
    val totalMinutes: Int,
    val totalBlocks: Int,
    val items: List<WorkBreakdownItem>,
    val filteredSessions: List<FocusSessionEntity>
)

/**
 * Pure JVM helper for Work Tracker aggregations (Today / 7 Days / All Time)
 * and clean Swiss duration formatting.
 */
object WorkAnalyticsCalculator {

    val WORK_COLOR_PALETTE: List<String> = listOf(
        "#2563EB", // Royal Blue
        "#111111", // Ink Black
        "#059669", // Emerald
        "#D97706", // Amber
        "#DC2626", // Crimson
        "#7C3AED", // Violet
        "#0891B2", // Teal
        "#EA580C"  // Terracotta
    )

    val QUICK_SUGGESTIONS: List<String> = listOf(
        "Research",
        "Scripting",
        "Editing",
        "Design",
        "Study",
        "Coding"
    )

    fun formatDuration(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours == 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    fun formatClock(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    fun filterSessionsByTimeframe(
        sessions: List<FocusSessionEntity>,
        timeframe: WorkTimeframe,
        todayEpochDay: Long = LocalDate.now().toEpochDay()
    ): List<FocusSessionEntity> {
        return when (timeframe) {
            WorkTimeframe.TODAY -> sessions.filter { it.localEpochDay == todayEpochDay }
            WorkTimeframe.WEEK -> {
                val startEpochDay = todayEpochDay - 6L
                sessions.filter { it.localEpochDay in startEpochDay..todayEpochDay }
            }
            WorkTimeframe.ALL_TIME -> sessions
        }.sortedByDescending { it.completedAt }
    }

    fun computeTodayMinutesByWork(
        sessions: List<FocusSessionEntity>,
        todayEpochDay: Long = LocalDate.now().toEpochDay()
    ): Map<Long, Int> {
        return sessions
            .asSequence()
            .filter { it.localEpochDay == todayEpochDay && it.workStreamId != null && it.durationMinutes > 0 }
            .groupBy { it.workStreamId!! }
            .mapValues { (_, list) -> list.sumOf { it.durationMinutes } }
    }

    fun computeSummary(
        workStreams: List<WorkStreamEntity>,
        sessions: List<FocusSessionEntity>,
        timeframe: WorkTimeframe,
        todayEpochDay: Long = LocalDate.now().toEpochDay()
    ): WorkAnalyticsSummary {
        val filtered = filterSessionsByTimeframe(sessions, timeframe, todayEpochDay)
            .filter { it.durationMinutes > 0 }

        val workMap = workStreams.associateBy { it.id }

        val grouped = filtered.groupBy { session ->
            when {
                session.workStreamId != null -> "id:${session.workStreamId}"
                session.workStreamName.isNotBlank() -> "name:${session.workStreamName.trim().lowercase()}"
                session.taskTitle.isNotBlank() -> "legacy:${session.taskTitle.trim().lowercase()}"
                else -> "general"
            }
        }

        val totalMinutes = filtered.sumOf { it.durationMinutes }
        val totalBlocks = filtered.size

        val items = grouped.map { (groupKey, groupSessions) ->
            val first = groupSessions.first()
            val linkedWork = first.workStreamId?.let { workMap[it] }
            val resolvedName = linkedWork?.name
                ?: first.workStreamName.takeIf { it.isNotBlank() }
                ?: first.taskTitle.takeIf { it.isNotBlank() }
                ?: "General Work"
            val resolvedColor = linkedWork?.colorHex ?: "#525252"
            val mins = groupSessions.sumOf { it.durationMinutes }
            val share = if (totalMinutes > 0) (mins.toFloat() / totalMinutes.toFloat()).coerceIn(0f, 1f) else 0f

            WorkBreakdownItem(
                key = groupKey,
                workStreamId = linkedWork?.id ?: first.workStreamId,
                name = resolvedName,
                colorHex = resolvedColor,
                totalMinutes = mins,
                blockCount = groupSessions.size,
                shareFraction = share
            )
        }.sortedWith(compareByDescending<WorkBreakdownItem> { it.totalMinutes }.thenBy { it.name })

        return WorkAnalyticsSummary(
            timeframe = timeframe,
            totalMinutes = totalMinutes,
            totalBlocks = totalBlocks,
            items = items,
            filteredSessions = filtered
        )
    }
}
