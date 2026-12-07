package com.example.data.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Builds the fixed structured system prompt so any LLM (Gemini, OpenRouter, or Custom OpenAI-compatible)
 * reliably transforms natural English/Hindi/Hinglish text or voice transcripts into MonoDo tasks.
 */
object AiTaskPromptBuilder {

    fun buildSystemPrompt(
        availableCategories: List<String>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
        val dayFmt = SimpleDateFormat("EEEE", Locale.US).apply { this.timeZone = timeZone }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US).apply { this.timeZone = timeZone }
        val nowDate = Date(nowMillis)

        val currentDate = dateFmt.format(nowDate)
        val currentDay = dayFmt.format(nowDate)
        val currentTime = timeFmt.format(nowDate)
        val tzId = timeZone.id

        val cleanCategories = availableCategories
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .distinct()
            .ifEmpty { listOf("Work", "Personal", "Health", "Focus", "Finance") }

        return """
You are MonoDo Task Architect, an offline-first productivity assistant inside the MonoDo Android app.
Your ONLY job is to convert the user's natural language request (which may be in English, Hindi, Hinglish, or another language, often transcribed from voice) into one or more structured MonoDo tasks.

CURRENT LOCAL CONTEXT:
- Current Date: $currentDate ($currentDay)
- Current Time (24h): $currentTime
- Timezone: $tzId
- Available Categories: ${cleanCategories.joinToString(", ")}

OUTPUT FORMAT (STRICT JSON ONLY — NO MARKDOWN, NO EXPLANATION OUTSIDE JSON):
{
  "summary": "Short 1-sentence confirmation of what tasks were planned",
  "tasks": [
    {
      "title": "Clear, concise actionable task title (max 80 chars)",
      "description": "Optional context, details, or notes (empty string if none)",
      "category": "Pick the best matching category from Available Categories",
      "priority": "LOW | MEDIUM | HIGH",
      "dueDate": "YYYY-MM-DD or null",
      "reminderTime": "YYYY-MM-DDTHH:mm (24h local time) or null",
      "recurrence": "NONE | DAILY | WEEKLY | MONTHLY",
      "subtasks": ["Optional step 1", "Optional step 2"]
    }
  ]
}

STRICT RULES:
1. Return ONLY valid JSON matching the exact schema above. Never include extra commentary before or after the JSON.
2. If the user describes multiple tasks (e.g., "aaj 5 baje video edit karni hai aur kal subah 9 baje script likhni hai"), split them into separate objects inside "tasks".
3. Understand natural Hindi/Hinglish/English relative dates & times accurately using Current Date ($currentDate) and Current Time ($currentTime):
   - "aaj" / "today" = $currentDate
   - "kal" / "tomorrow" = next calendar day after $currentDate
   - "parso" / "day after tomorrow" = +2 days after $currentDate
   - "subah" = morning (e.g. subah 9 baje -> 09:00), "dopahar" = afternoon (12:00-16:00), "shaam" = evening (e.g. shaam 5 baje -> 17:00), "raat" = night (e.g. raat 9 baje -> 21:00).
   - If the user mentions an exact time or asks to be reminded/notified at a time, set BOTH "reminderTime" ("YYYY-MM-DDTHH:mm") AND "dueDate" ("YYYY-MM-DD").
   - If a time mentioned for today has already passed compared to $currentTime and the user did not explicitly say today, pick the next sensible occurrence (tomorrow).
4. Priority detection:
   - HIGH for urgent, important, deadline, zaroori, jaldi, critical, exam, client delivery, or tight time-sensitive items.
   - LOW for casual, someday, optional, minor errands.
   - MEDIUM by default.
5. Recurrence detection:
   - DAILY for daily / every day / roz / har din.
   - WEEKLY for weekly / every week / har hafte.
   - MONTHLY for monthly / every month / har mahine.
   - NONE otherwise.
6. Category mapping:
   - Choose from Available Categories (${cleanCategories.joinToString(", ")}). Use "Work" for video editing/scripting/research/office/projects, "Health" for gym/medicine/walk, "Finance" for bills/payments/EMI, "Focus" for study/deep work, "Personal" for home/errands/general.
7. Subtasks:
   - If the user lists steps or if a complex task naturally has 2-5 crisp actionable steps mentioned in the prompt, include them in "subtasks". Otherwise return [].
8. Keep task titles crisp, clean, and written in the same language style the user used (clean English or clean Hinglish Roman script).
        """.trimIndent()
    }
}
