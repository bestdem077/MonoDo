package com.example.data.ai

import com.example.data.model.TaskPriority
import com.example.data.model.TaskRecurrence
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class ParsedAiTasksResult(
    val summary: String,
    val drafts: List<AiTaskDraft>
)

/**
 * Defensive parser that extracts and strictly sanitizes MonoDo task drafts from LLM JSON output.
 * Handles raw JSON, markdown-fenced JSON, single task objects, or JSON arrays without crashing.
 */
object AiTaskJsonParser {

    private const val MAX_TASKS = 20
    private const val MAX_SUBTASKS = 15
    private const val MAX_TITLE_LEN = 140
    private const val MAX_DESC_LEN = 1000
    private const val MAX_SUBTASK_LEN = 120

    fun parse(
        rawContent: String,
        availableCategories: List<String>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ParsedAiTasksResult {
        val cleaned = extractJsonPayload(rawContent)
            ?: throw IllegalArgumentException("AI response did not contain valid JSON task data.")

        val rootTrimmed = cleaned.trim()
        val summary: String
        val tasksArray: JSONArray

        if (rootTrimmed.startsWith("[")) {
            summary = ""
            tasksArray = JSONArray(rootTrimmed)
        } else {
            val rootObj = JSONObject(rootTrimmed)
            summary = rootObj.optString("summary", "").trim().take(220)
            tasksArray = when {
                rootObj.has("tasks") && rootObj.optJSONArray("tasks") != null ->
                    rootObj.getJSONArray("tasks")
                rootObj.has("title") ->
                    JSONArray().put(rootObj)
                else ->
                    JSONArray()
            }
        }

        val normalizedCategoryLookup = availableCategories
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .associateBy { it.lowercase(Locale.US) }

        val drafts = mutableListOf<AiTaskDraft>()
        val count = minOf(tasksArray.length(), MAX_TASKS)
        for (i in 0 until count) {
            val obj = tasksArray.optJSONObject(i) ?: continue
            val rawTitle = obj.optString("title", "").trim()
            if (rawTitle.isBlank()) continue

            val title = rawTitle.take(MAX_TITLE_LEN)
            val description = obj.optString("description", "").trim().take(MAX_DESC_LEN)

            val rawCategory = obj.optString("category", "Personal").trim()
            val resolvedCategory = normalizedCategoryLookup[rawCategory.lowercase(Locale.US)]
                ?: rawCategory.ifBlank { "Personal" }.take(32)

            val priority = parsePriority(obj.optString("priority", "MEDIUM"))
            val recurrence = parseRecurrence(obj.optString("recurrence", "NONE"))

            val reminderStr = obj.optStringOrNull("reminderTime")
                ?: obj.optStringOrNull("reminderDateTime")
                ?: obj.optStringOrNull("reminder_time")
            val dueDateStr = obj.optStringOrNull("dueDate")
                ?: obj.optStringOrNull("due_date")

            val reminderMillis = parseLocalDateTimeMillis(reminderStr, timeZone)
            val dueDateMillis = parseLocalDateEndOfDayMillis(dueDateStr, timeZone)
                ?: reminderMillis?.let { endOfDayForMillis(it, timeZone) }

            val subtasks = mutableListOf<String>()
            val subArr = obj.optJSONArray("subtasks")
            if (subArr != null) {
                val subCount = minOf(subArr.length(), MAX_SUBTASKS)
                for (j in 0 until subCount) {
                    val item = subArr.opt(j)
                    val subTitle = when (item) {
                        is String -> item.trim()
                        is JSONObject -> item.optString("title", "").trim()
                        else -> ""
                    }
                    if (subTitle.isNotBlank()) {
                        subtasks.add(subTitle.take(MAX_SUBTASK_LEN))
                    }
                }
            }

            drafts.add(
                AiTaskDraft(
                    isSelected = true,
                    title = title,
                    description = description,
                    category = resolvedCategory,
                    priority = priority,
                    dueDateMillis = dueDateMillis,
                    reminderAtMillis = reminderMillis,
                    recurrence = recurrence,
                    subtasks = subtasks
                )
            )
        }

        if (drafts.isEmpty()) {
            throw IllegalArgumentException("AI did not return any actionable tasks. Try describing your task more clearly.")
        }

        return ParsedAiTasksResult(
            summary = summary.ifBlank {
                "Prepared ${drafts.size} ${if (drafts.size == 1) "task" else "tasks"} ready to review"
            },
            drafts = drafts
        )
    }

    internal fun extractJsonPayload(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // Strip ```json ... ``` or ``` ... ``` markdown code fences if present
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
        val fencedMatch = fenceRegex.find(trimmed)
        val candidate = fencedMatch?.groupValues?.getOrNull(1)?.trim() ?: trimmed

        if ((candidate.startsWith("{") && candidate.endsWith("}")) ||
            (candidate.startsWith("[") && candidate.endsWith("]"))
        ) {
            return candidate
        }

        val firstBrace = candidate.indexOf('{')
        val lastBrace = candidate.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return candidate.substring(firstBrace, lastBrace + 1)
        }

        val firstBracket = candidate.indexOf('[')
        val lastBracket = candidate.lastIndexOf(']')
        if (firstBracket >= 0 && lastBracket > firstBracket) {
            return candidate.substring(firstBracket, lastBracket + 1)
        }

        return null
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val v = optString(key, "").trim()
        return if (v.isBlank() || v.equals("null", ignoreCase = true)) null else v
    }

    private fun parsePriority(raw: String): TaskPriority {
        return when (raw.trim().uppercase(Locale.US)) {
            "HIGH", "URGENT", "CRITICAL", "P1" -> TaskPriority.HIGH
            "LOW", "MINOR", "P3" -> TaskPriority.LOW
            else -> TaskPriority.MEDIUM
        }
    }

    private fun parseRecurrence(raw: String): TaskRecurrence {
        return when (raw.trim().uppercase(Locale.US)) {
            "DAILY", "EVERY_DAY", "DAY" -> TaskRecurrence.DAILY
            "WEEKLY", "EVERY_WEEK", "WEEK" -> TaskRecurrence.WEEKLY
            "MONTHLY", "EVERY_MONTH", "MONTH" -> TaskRecurrence.MONTHLY
            else -> TaskRecurrence.NONE
        }
    }

    internal fun parseLocalDateEndOfDayMillis(raw: String?, timeZone: TimeZone = TimeZone.getDefault()): Long? {
        val s = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val match = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(s) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (year !in 2000..2100 || month !in 1..12 || day !in 1..31) return null

        return runCatching {
            Calendar.getInstance(timeZone).apply {
                isLenient = false
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.getOrNull()
    }

    internal fun parseLocalDateTimeMillis(raw: String?, timeZone: TimeZone = TimeZone.getDefault()): Long? {
        val s = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val match = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})[T\\s](\\d{1,2}):(\\d{2})").find(s) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        if (year !in 2000..2100 || month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59) {
            return null
        }

        return runCatching {
            Calendar.getInstance(timeZone).apply {
                isLenient = false
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.getOrNull()
    }

    private fun endOfDayForMillis(millis: Long, timeZone: TimeZone): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
