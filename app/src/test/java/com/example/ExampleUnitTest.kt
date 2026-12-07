package com.example

import com.example.data.ai.AiAssistantSettings
import com.example.data.ai.AiCatalog
import com.example.data.ai.AiEndpointValidator
import com.example.data.ai.AiProviderType
import com.example.data.ai.AiTaskJsonParser
import com.example.data.ai.AiTaskPromptBuilder
import com.example.data.ai.DeepgramConfig
import com.example.data.ai.DeepgramStreamingClient
import com.example.data.ai.ProviderCredentialConfig
import com.example.data.model.BirthdayDateCalculator
import com.example.data.model.BirthdayEntity
import com.example.data.model.BirthdayWishTemplates
import com.example.data.model.DefaultRoutineTemplates
import com.example.data.model.FocusSessionEntity
import com.example.data.model.NoteLinkValidator
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRecurrence
import com.example.data.model.TaskTrashRetention
import com.example.data.model.WishCategory
import com.example.data.model.WorkAnalyticsCalculator
import com.example.data.model.WorkStreamEntity
import com.example.data.model.WorkTimeframe
import com.example.data.reminder.ReminderScheduler
import com.example.data.update.AppUpdateManager
import com.example.data.update.VersionComparator
import com.example.data.user.AppThemeMode
import com.example.data.user.PinSecurityHelper
import com.example.ui.components.QuickDateCalculator
import com.example.ui.components.QuickDeadlinePreset
import com.example.ui.util.LocalDayUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ExampleUnitTest {

    @Test
    fun `recurrence advances due dates accurately`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 23, 59, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = nowCal.timeInMillis
        val baseMillis = baseCal.timeInMillis

        val nextDaily = TaskRecurrence.DAILY.nextDueDate(baseMillis, nowMillis)
        val nextWeekly = TaskRecurrence.WEEKLY.nextDueDate(baseMillis, nowMillis)
        val nextMonthly = TaskRecurrence.MONTHLY.nextDueDate(baseMillis, nowMillis)

        assertEquals(
            LocalDayUtils.toLocalEpochDay(baseMillis) + 1L,
            LocalDayUtils.toLocalEpochDay(nextDaily)
        )
        assertEquals(
            LocalDayUtils.toLocalEpochDay(baseMillis) + 7L,
            LocalDayUtils.toLocalEpochDay(nextWeekly)
        )
        assertTrue(nextMonthly > nextWeekly)

        // Overdue task should advance from today rather than spawning another overdue task
        val overdueCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -5) }
        val nextFromOverdue = TaskRecurrence.DAILY.nextDueDate(overdueCal.timeInMillis, nowMillis)
        assertEquals(
            LocalDayUtils.toLocalEpochDay(nowMillis) + 1L,
            LocalDayUtils.toLocalEpochDay(nextFromOverdue)
        )
    }

    @Test
    fun `local day utils classifies overdue today and upcoming accurately`() {
        val nowCal = Calendar.getInstance()
        val nowMillis = nowCal.timeInMillis

        val yesterday = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val tomorrow = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis

        assertTrue(LocalDayUtils.isOverdue(yesterday, nowMillis))
        assertFalse(LocalDayUtils.isOverdue(nowMillis, nowMillis))
        assertFalse(LocalDayUtils.isOverdue(tomorrow, nowMillis))
        assertFalse(LocalDayUtils.isOverdue(null, nowMillis))

        assertTrue(LocalDayUtils.isToday(nowMillis, nowMillis))
        assertFalse(LocalDayUtils.isToday(yesterday, nowMillis))
        assertTrue(LocalDayUtils.isTomorrow(tomorrow, nowMillis))
    }

    @Test
    fun `quick date calculator presets order correctly`() {
        val baseTime = 1760698800000L
        val today = QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.TODAY, baseTime)
        val tomorrow = QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.TOMORROW, baseTime)
        val weekend = QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.THIS_WEEKEND, baseTime)
        val nextWeek = QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.NEXT_WEEK, baseTime)

        assertTrue(QuickDateCalculator.isSameCalendarDay(today, baseTime))
        assertTrue(tomorrow > today)
        assertTrue(weekend > today)
        assertTrue(nextWeek > today)
    }

    @Test
    fun `daily briefing trigger schedules same day when future and rolls over when past`() {
        val morningNow = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 20, 8, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val triggerToday = ReminderScheduler.calculateNextDailyTriggerMillis(9, 0, morningNow)
        assertEquals(
            LocalDayUtils.toLocalEpochDay(morningNow),
            LocalDayUtils.toLocalEpochDay(triggerToday)
        )
        assertTrue(triggerToday > morningNow)

        val afternoonNow = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 20, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val triggerTomorrow = ReminderScheduler.calculateNextDailyTriggerMillis(9, 0, afternoonNow)
        assertEquals(
            LocalDayUtils.toLocalEpochDay(afternoonNow) + 1L,
            LocalDayUtils.toLocalEpochDay(triggerTomorrow)
        )
        assertTrue(triggerTomorrow > afternoonNow)
    }

    @Test
    fun `birthday calculator computes 3h and 4h pre-midnight reminders and next-year rollover accurately`() {
        // Suppose today is Nov 25, 2026 at 2:00 PM, and friend's birthday is Nov 26 (tonight at 12:00 AM)
        val afternoonNov25 = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 25, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals(1, BirthdayDateCalculator.daysUntilBirthday(11, 26, afternoonNov25))
        assertEquals("TONIGHT 12 AM", BirthdayDateCalculator.formatCountdownLabel(1))
        assertEquals(26, BirthdayDateCalculator.turningAge(11, 26, 2000, afternoonNov25))

        // 3 hours before midnight -> Nov 25 at 21:00 (9:00 PM)
        val pre3h = BirthdayDateCalculator.nextPreReminderTriggerMillis(11, 26, 3, afternoonNov25)
        val pre3hCal = Calendar.getInstance().apply { timeInMillis = pre3h }
        assertEquals(2026, pre3hCal.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, pre3hCal.get(Calendar.MONTH))
        assertEquals(25, pre3hCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, pre3hCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, pre3hCal.get(Calendar.MINUTE))

        // 4 hours before midnight -> Nov 25 at 20:00 (8:00 PM)
        val pre4h = BirthdayDateCalculator.nextPreReminderTriggerMillis(11, 26, 4, afternoonNov25)
        val pre4hCal = Calendar.getInstance().apply { timeInMillis = pre4h }
        assertEquals(20, pre4hCal.get(Calendar.HOUR_OF_DAY))

        // Right after 9:00 PM fires (9:01 PM Nov 25):
        // Pre-reminder rolls over to NEXT YEAR (2027), while midnight alarm stays TONIGHT (Nov 26, 2026 00:00)!
        val after9pm = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 25, 21, 1, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nextYearPre = BirthdayDateCalculator.nextPreReminderTriggerMillis(11, 26, 3, after9pm)
        val tonightMidnight = BirthdayDateCalculator.nextMidnightTriggerMillis(11, 26, after9pm)

        assertEquals(2027, Calendar.getInstance().apply { timeInMillis = nextYearPre }.get(Calendar.YEAR))
        val midnightCal = Calendar.getInstance().apply { timeInMillis = tonightMidnight }
        assertEquals(2026, midnightCal.get(Calendar.YEAR))
        assertEquals(26, midnightCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, midnightCal.get(Calendar.HOUR_OF_DAY))

        // Feb 29 leap-year birthday safely clamps to Feb 28 in non-leap year 2027
        val feb1_2027 = Calendar.getInstance().apply {
            set(2027, Calendar.FEBRUARY, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val leapMidnight = BirthdayDateCalculator.nextMidnightTriggerMillis(2, 29, feb1_2027)
        val leapCal = Calendar.getInstance().apply { timeInMillis = leapMidnight }
        assertEquals(2027, leapCal.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, leapCal.get(Calendar.MONTH))
        assertEquals(28, leapCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `theme modes and priorities are properly defined`() {
        assertEquals(3, AppThemeMode.entries.size)
        assertEquals("Light Paper", AppThemeMode.LIGHT_PAPER.title)
        assertEquals("Dark Slate", AppThemeMode.DARK_SLATE.title)
        assertEquals("Pure Black", AppThemeMode.AMOLED_BLACK.title)
        assertEquals(3, TaskPriority.HIGH.level)
    }

    @Test
    fun `birthday wish templates personalize name relationship and turning age across categories`() {
        val friendWish = BirthdayWishTemplates.defaultWishFor("Aarav", "Friend", 24)
        assertTrue(friendWish.contains("Aarav"))
        assertTrue(friendWish.contains("24"))

        val familyWish = BirthdayWishTemplates.defaultWishFor("Maa", "Family", null)
        assertTrue(familyWish.contains("Maa"))
        assertTrue(familyWish.contains("grateful"))

        val colleagueWish = BirthdayWishTemplates.defaultWishFor("Rohan", "Colleague", null)
        assertTrue(colleagueWish.contains("Rohan"))
        assertTrue(colleagueWish.contains("success"))

        val allOptions = BirthdayWishTemplates.wishesFor("Priya", 27)
        assertTrue(allOptions.any { it.category == WishCategory.FRIEND && it.message.contains("Priya") })
        assertTrue(allOptions.any { it.category == WishCategory.FAMILY && it.message.contains("27") })
        assertTrue(allOptions.any { it.category == WishCategory.FORMAL && it.message.contains("Priya") })
        assertTrue(allOptions.all { it.message.isNotBlank() && it.title.isNotBlank() })
    }

    @Test
    fun `default routine templates provide clean reusable checklists`() {
        val starters = DefaultRoutineTemplates.starters
        assertEquals(3, starters.size)
        assertTrue(starters.all { it.title.isNotBlank() && it.subtaskTitles.size >= 3 })
        assertTrue(starters.all { it.id < 0L })
    }

    @Test
    fun `version comparator detects newer GitHub release tags accurately`() {
        assertTrue(VersionComparator.isRemoteNewer("v2.0.1.8", "v2.0.1.7"))
        assertTrue(VersionComparator.isRemoteNewer("v2.0.1.7", "v2.0.1"))
        assertTrue(VersionComparator.isRemoteNewer("v2.1.0", "v2.0.1.99"))
        assertTrue(VersionComparator.isRemoteNewer("v3.0.0", "2.9.9.9"))
        assertFalse(VersionComparator.isRemoteNewer("v2.0.1.7", "v2.0.1.7"))
        assertFalse(VersionComparator.isRemoteNewer("v2.0.1.6", "v2.0.1.7"))
        assertFalse(VersionComparator.isRemoteNewer("v2.0.1", "v2.0.1.7"))
        assertFalse(VersionComparator.isRemoteNewer("v2.0.1.7", "v2.1.0"))
        assertTrue(VersionComparator.isRemoteNewer("v2.1.0.8", "v2.1.0"))
        assertEquals("v2.0.1.8", VersionComparator.displayTag("2.0.1.8"))
        assertEquals("v2.0.1.8", VersionComparator.displayTag("V2.0.1.8"))
    }

    @Test
    fun `app update manager sanitizes filenames formats sizes and cleans release notes`() {
        assertEquals("MonoDo-v2.0.1.8.apk", AppUpdateManager.sanitizeApkFileName("../evil/MonoDo-v2.0.1.8.apk"))
        assertEquals("14.5 MB", AppUpdateManager.formatFileSize((14.5 * 1024 * 1024).toLong()))
        assertEquals("512 KB", AppUpdateManager.formatFileSize(512L * 1024L))

        val rawNotes = """
            ## MonoDo — Minimalist Workspace
            ### What's New in v2.0.1.8
            * Added in-app GitHub updater
            * Improved birthday notifications
            | Build | Details |
            SHA-256: abcdef123456
        """.trimIndent()
        val cleaned = AppUpdateManager.cleanReleaseNotes(rawNotes)
        assertTrue(cleaned.contains("Added in-app GitHub updater"))
        assertTrue(cleaned.contains("Improved birthday notifications"))
        assertFalse(cleaned.contains("SHA-256"))
    }

    @Test
    fun `work analytics calculator aggregates cumulative 25m blocks per work across today week and all time`() {
        val today = 20_500L
        val research = WorkStreamEntity(id = 1L, name = "Research", colorHex = "#2563EB", defaultBlockMinutes = 25)
        val scripting = WorkStreamEntity(id = 2L, name = "Scripting", colorHex = "#059669", defaultBlockMinutes = 25)
        val editing = WorkStreamEntity(id = 3L, name = "Editing", colorHex = "#DC2626", defaultBlockMinutes = 50)
        val streams = listOf(research, scripting, editing)

        val sessions = listOf(
            // Two 25m Research blocks today -> 50m cumulative (break time not logged!)
            FocusSessionEntity(id = 1, durationMinutes = 25, completedAt = 1000L, localEpochDay = today, workStreamId = 1L, workStreamName = "Research"),
            FocusSessionEntity(id = 2, durationMinutes = 25, completedAt = 2000L, localEpochDay = today, workStreamId = 1L, workStreamName = "Research"),
            // One 25m Scripting block today -> 25m
            FocusSessionEntity(id = 3, durationMinutes = 25, completedAt = 3000L, localEpochDay = today, workStreamId = 2L, workStreamName = "Scripting"),
            // One 50m Editing block 3 days ago (within 7-day window)
            FocusSessionEntity(id = 4, durationMinutes = 50, completedAt = 500L, localEpochDay = today - 3L, workStreamId = 3L, workStreamName = "Editing"),
            // One 60m Research block 15 days ago (All-Time only)
            FocusSessionEntity(id = 5, durationMinutes = 60, completedAt = 100L, localEpochDay = today - 15L, workStreamId = 1L, workStreamName = "Research")
        )

        val todaySummary = WorkAnalyticsCalculator.computeSummary(streams, sessions, WorkTimeframe.TODAY, today)
        assertEquals(75, todaySummary.totalMinutes)
        assertEquals(3, todaySummary.totalBlocks)
        assertEquals("Research", todaySummary.items[0].name)
        assertEquals(50, todaySummary.items[0].totalMinutes)
        assertEquals(2, todaySummary.items[0].blockCount)
        assertEquals("Scripting", todaySummary.items[1].name)
        assertEquals(25, todaySummary.items[1].totalMinutes)

        val weekSummary = WorkAnalyticsCalculator.computeSummary(streams, sessions, WorkTimeframe.WEEK, today)
        assertEquals(125, weekSummary.totalMinutes)
        assertEquals(4, weekSummary.totalBlocks)
        assertEquals(3, weekSummary.items.size)

        val allTimeSummary = WorkAnalyticsCalculator.computeSummary(streams, sessions, WorkTimeframe.ALL_TIME, today)
        assertEquals(185, allTimeSummary.totalMinutes)
        assertEquals(5, allTimeSummary.totalBlocks)
        assertEquals("Research", allTimeSummary.items[0].name)
        assertEquals(110, allTimeSummary.items[0].totalMinutes)

        assertEquals("25m", WorkAnalyticsCalculator.formatDuration(25))
        assertEquals("1h 15m", WorkAnalyticsCalculator.formatDuration(75))
        assertEquals("2h", WorkAnalyticsCalculator.formatDuration(120))
        assertEquals("00:00", WorkAnalyticsCalculator.formatClock(0))
        assertEquals("25:00", WorkAnalyticsCalculator.formatClock(1500))
    }

    @Test
    fun `pin security helper hashes with unique salt verifies constant-time and generates strong 4-digit PINs`() {
        val saltA = PinSecurityHelper.generateSalt()
        val saltB = PinSecurityHelper.generateSalt()
        assertEquals(32, saltA.length)
        assertNotEquals(saltA, saltB)

        val hashA = PinSecurityHelper.hashSecret("4829", saltA)
        val hashA2 = PinSecurityHelper.hashSecret("4829", saltA)
        val hashB = PinSecurityHelper.hashSecret("4829", saltB)
        val hashWrong = PinSecurityHelper.hashSecret("4828", saltA)

        assertTrue(PinSecurityHelper.constantTimeEquals(hashA, hashA2))
        assertFalse(PinSecurityHelper.constantTimeEquals(hashA, hashB))
        assertFalse(PinSecurityHelper.constantTimeEquals(hashA, hashWrong))

        assertTrue(PinSecurityHelper.isValidFourDigitPin("0492"))
        assertFalse(PinSecurityHelper.isValidFourDigitPin("123"))
        assertFalse(PinSecurityHelper.isValidFourDigitPin("12a4"))

        repeat(20) {
            val generated = PinSecurityHelper.generateRandomFourDigitPin()
            assertTrue(PinSecurityHelper.isValidFourDigitPin(generated))
            assertNotEquals("0000", generated)
            assertNotEquals("1234", generated)
        }

        assertEquals(
            "jaipur",
            PinSecurityHelper.normalizeRecoveryAnswer("  JAIPUR  ")
        )
        assertEquals(
            "may 14 2001",
            PinSecurityHelper.normalizeDobToken("  May 14,  2001 ")
        )
    }

    @Test
    fun `note link validator accepts http and https and rejects unsafe schemes`() {
        assertEquals("https://github.com/bestdem077/MonoDo", NoteLinkValidator.normalizeAndValidate("github.com/bestdem077/MonoDo"))
        assertEquals("https://example.com/docs?q=1", NoteLinkValidator.normalizeAndValidate("https://example.com/docs?q=1"))
        assertEquals("http://example.org/test", NoteLinkValidator.normalizeAndValidate("http://example.org/test"))

        assertNull(NoteLinkValidator.normalizeAndValidate("javascript:alert(1)"))
        assertNull(NoteLinkValidator.normalizeAndValidate("file:///etc/passwd"))
        assertNull(NoteLinkValidator.normalizeAndValidate("content://com.example/secret"))
        assertNull(NoteLinkValidator.normalizeAndValidate("intent://scan/#Intent;end"))
        assertNull(NoteLinkValidator.normalizeAndValidate("data:text/html,hello"))
        assertNull(NoteLinkValidator.normalizeAndValidate("not a url"))
        assertEquals("github.com", NoteLinkValidator.displayHost("https://www.github.com/bestdem077/MonoDo"))
    }

    @Test
    fun `birthday exact eve clock time and custom wish precedence work accurately`() {
        // Dec 8 birthday with exact eve alert at 11:30 PM -> must fire on Dec 7 at 23:30!
        val afternoonDec7 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val eveTrigger = BirthdayDateCalculator.nextPreReminderTriggerMillis(
            month = 12,
            day = 8,
            hoursBeforeMidnight = 3,
            nowMillis = afternoonDec7,
            eveReminderHour = 23,
            eveReminderMinute = 30
        )
        val cal = Calendar.getInstance().apply { timeInMillis = eveTrigger }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(7, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))

        // Wish resolution precedence: personal custom wish > global default template > built-in fallback
        val bdayWithCustom = BirthdayEntity(
            name = "Aarav",
            month = 12,
            day = 8,
            customWishMessage = "Cheers {name} on turning {age}!"
        )
        assertEquals(
            "Cheers Aarav on turning 25!",
            BirthdayWishTemplates.resolveWishFor(bdayWithCustom, "Default {name}", 25)
        )

        val bdayUsingGlobal = BirthdayEntity(
            name = "Priya",
            month = 12,
            day = 8,
            customWishMessage = ""
        )
        assertEquals(
            "Have a lovely day, Priya!",
            BirthdayWishTemplates.resolveWishFor(bdayUsingGlobal, "Have a lovely day, {name}!", 22)
        )
    }

    @Test
    fun `task trash retention keeps deleted tasks for 7 days and expires after 7 days`() {
        val now = 1_800_000_000_000L
        val day = TaskTrashRetention.DAY_MILLIS

        // Just deleted -> within retention, 7 days left
        assertTrue(TaskTrashRetention.isWithinRetention(now, now))
        assertEquals(7, TaskTrashRetention.daysRemaining(now, now))

        // Deleted 3 days ago -> within retention, 4 days left
        val threeDaysAgo = now - (3 * day)
        assertTrue(TaskTrashRetention.isWithinRetention(threeDaysAgo, now))
        assertEquals(4, TaskTrashRetention.daysRemaining(threeDaysAgo, now))

        // Deleted 6.5 days ago -> still within retention, 1 day left
        val sixAndHalfDaysAgo = now - (6 * day) - (day / 2)
        assertTrue(TaskTrashRetention.isWithinRetention(sixAndHalfDaysAgo, now))
        assertEquals(1, TaskTrashRetention.daysRemaining(sixAndHalfDaysAgo, now))

        // Deleted 7 days + 1ms ago -> expired, 0 days left
        val expired = now - (7 * day) - 1L
        assertFalse(TaskTrashRetention.isWithinRetention(expired, now))
        assertEquals(0, TaskTrashRetention.daysRemaining(expired, now))

        // Active task (deletedAt == null) -> not in trash
        assertFalse(TaskTrashRetention.isWithinRetention(null, now))
    }

    @Test
    fun `ai endpoint validator enforces https for remote hosts allows local lan strips suffixes and redacts secrets`() {
        assertEquals(
            "https://api.openai.com/v1",
            AiEndpointValidator.normalizeBaseUrl("https://api.openai.com/v1/chat/completions")
        )
        assertEquals(
            "https://api.groq.com/openai/v1",
            AiEndpointValidator.normalizeBaseUrl("api.groq.com/openai/v1/models/")
        )
        assertEquals(
            "http://localhost:11434/v1",
            AiEndpointValidator.normalizeBaseUrl("http://localhost:11434/v1/")
        )
        assertEquals(
            "http://192.168.1.42:1234/v1",
            AiEndpointValidator.normalizeBaseUrl("http://192.168.1.42:1234/v1/chat/completions")
        )

        // Unsafe remote HTTP & dangerous schemes must be rejected
        assertNull(AiEndpointValidator.normalizeBaseUrl("http://api.example.com/v1"))
        assertNull(AiEndpointValidator.normalizeBaseUrl("javascript:alert(1)"))
        assertNull(AiEndpointValidator.normalizeBaseUrl("file:///etc/passwd"))
        assertNull(AiEndpointValidator.normalizeBaseUrl("ftp://files.example.com"))

        // Secret redaction
        val fakeKey = "test-secret-token-998877"
        val redacted = AiEndpointValidator.redactSecrets("Auth failed for key $fakeKey", listOf(fakeKey))
        assertFalse(redacted.contains(fakeKey))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `ai assistant settings keeps 3 independent providers with one active provider at a time`() {
        val settings = AiAssistantSettings(
            activeProvider = AiProviderType.OPENROUTER,
            gemini = ProviderCredentialConfig(apiKey = "fake-gem-key", modelId = "gemini-2.5-flash"),
            openRouter = ProviderCredentialConfig(apiKey = "fake-or-key", modelId = "openai/gpt-4o-mini"),
            custom = ProviderCredentialConfig(apiKey = "", modelId = "llama3", baseUrl = "http://localhost:11434/v1")
        )
        assertTrue(settings.isProviderConfigured(AiProviderType.GEMINI))
        assertTrue(settings.isProviderConfigured(AiProviderType.OPENROUTER))
        assertTrue(settings.isProviderConfigured(AiProviderType.CUSTOM))
        assertTrue(settings.isActiveProviderReady())
        assertEquals("openai/gpt-4o-mini", settings.configFor(settings.activeProvider).modelId)
    }

    @Test
    fun `deepgram streaming url builder configures nova-3 hinglish multi languages smart format and omits api key`() {
        val hinglishConfig = DeepgramConfig(
            apiKey = "placeholder-user-key",
            languageCode = "hi-Latn"
        )
        val hinglishUrl = DeepgramStreamingClient.buildStreamingUrl(hinglishConfig)
        assertTrue(hinglishUrl.startsWith("wss://api.deepgram.com/v1/listen?"))
        assertTrue(hinglishUrl.contains("model=nova-3"))
        assertTrue(hinglishUrl.contains("language=hi-Latn"))
        assertTrue(hinglishUrl.contains("encoding=linear16"))
        assertTrue(hinglishUrl.contains("sample_rate=16000"))
        assertTrue(hinglishUrl.contains("channels=1"))
        assertTrue(hinglishUrl.contains("interim_results=true"))
        assertTrue(hinglishUrl.contains("smart_format=true"))
        assertTrue(hinglishUrl.contains("punctuate=true"))
        assertTrue(hinglishUrl.contains("endpointing=300"))
        assertFalse(hinglishUrl.contains("placeholder-user-key"))

        val multiUrl = DeepgramStreamingClient.buildStreamingUrl(
            DeepgramConfig(apiKey = "placeholder-user-key", languageCode = "multi")
        )
        assertTrue(multiUrl.contains("model=nova-3"))
        assertTrue(multiUrl.contains("language=multi"))

        val enInUrl = DeepgramStreamingClient.buildStreamingUrl(
            DeepgramConfig(apiKey = "placeholder-user-key", languageCode = "en-IN")
        )
        assertTrue(enInUrl.contains("language=en-IN"))

        // Unknown / legacy language code safely normalizes back to Hinglish (hi-Latn)
        assertEquals("hi-Latn", AiCatalog.normalizeDeepgramLanguage("unknown-code"))
        assertEquals("Hinglish", AiCatalog.deepgramLanguageLabelFor("hi-Latn"))
        assertEquals("Multi-Language", AiCatalog.deepgramLanguageLabelFor("multi"))
        assertEquals("English (India)", AiCatalog.deepgramLanguageLabelFor("en-IN"))
        assertEquals("Hindi", AiCatalog.deepgramLanguageLabelFor("hi"))
        assertEquals("Global English", AiCatalog.deepgramLanguageLabelFor("en"))
        assertEquals(5, AiCatalog.DEEPGRAM_LANGUAGES.size)
    }

    @Test
    fun `ai task prompt builder injects local date categories and strict json schema`() {
        val sampleNow = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val prompt = AiTaskPromptBuilder.buildSystemPrompt(
            availableCategories = listOf("Work", "YouTube", "Personal"),
            nowMillis = sampleNow
        )
        assertTrue(prompt.contains("2026-12-07"))
        assertTrue(prompt.contains("14:30"))
        assertTrue(prompt.contains("YouTube"))
        assertTrue(prompt.contains("\"tasks\""))
        assertTrue(prompt.contains("\"reminderTime\""))
        assertTrue(prompt.contains("\"subtasks\""))
    }

    @Test
    fun `ai task date parser parses valid local dates and rejects impossible calendar dates`() {
        val validDue = AiTaskJsonParser.parseLocalDateEndOfDayMillis("2026-12-07")
        val validRem = AiTaskJsonParser.parseLocalDateTimeMillis("2026-12-07T18:30")
        assertTrue(validDue != null && validDue > 0L)
        assertTrue(validRem != null && validRem > 0L)

        // Impossible calendar dates must return null instead of rolling over into March
        assertNull(AiTaskJsonParser.parseLocalDateEndOfDayMillis("2026-02-31"))
        assertNull(AiTaskJsonParser.parseLocalDateTimeMillis("2026-02-30T10:00"))
        assertNull(AiTaskJsonParser.parseLocalDateTimeMillis("2026-13-01T25:99"))
    }
}
