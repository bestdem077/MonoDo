package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiAssistantSettings
import com.example.data.ai.AiConfigManager
import com.example.data.ai.AiModelOption
import com.example.data.ai.AiProviderClient
import com.example.data.ai.AiProviderType
import com.example.data.ai.AiTaskDraft
import com.example.data.ai.AiTaskGenerationState
import com.example.data.ai.DeepgramStreamingClient
import com.example.data.ai.ProviderCredentialConfig
import com.example.data.ai.VoiceDictationState
import com.example.data.db.AppDatabase
import com.example.data.model.BirthdayEntity
import com.example.data.model.CustomCategoryEntity
import com.example.data.model.FocusSessionEntity
import com.example.data.model.HabitEntity
import com.example.data.model.HabitLogEntity
import com.example.data.model.NoteEntity
import com.example.data.model.NoteLink
import com.example.data.model.NoteLinkValidator
import com.example.data.model.RoutineTemplateEntity
import com.example.data.model.SubTask
import com.example.data.model.TaskEntity
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRecurrence
import com.example.data.model.TaskSortOrder
import com.example.data.model.TaskTrashRetention
import com.example.data.model.WorkStreamEntity
import com.example.data.reminder.NotificationHelper
import com.example.data.reminder.ReminderScheduler
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateState
import com.example.data.update.GitHubReleaseInfo
import com.example.data.update.VersionComparator
import com.example.data.user.AppThemeMode
import com.example.data.user.UserProfile
import com.example.data.user.UserProfileManager
import com.example.ui.components.QuickDateCalculator
import com.example.ui.components.QuickDeadlinePreset
import com.example.ui.theme.CategoryTheme
import com.example.ui.util.LocalDayUtils
import com.example.widget.MonoDoWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (suspend () -> Unit)? = null
)

data class PomodoroUiState(
    val isRunning: Boolean = false,
    val isBreak: Boolean = false,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val secondsRemaining: Int = 25 * 60,
    val activeWorkId: Long? = null,
    val activeWorkName: String = "",
    val lastCompletedBlockMinutes: Int? = null,
    val lastCompletedWorkName: String? = null
) {
    val totalSeconds: Int
        get() = (if (isBreak) breakMinutes else focusMinutes).coerceAtLeast(1) * 60

    val elapsedSeconds: Int
        get() = (totalSeconds - secondsRemaining).coerceIn(0, totalSeconds)

    val elapsedProgress: Float
        get() = if (totalSeconds > 0) (elapsedSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f) else 0f
}

class TaskViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val taskDao = database.taskDao()
    private val noteDao = database.noteDao()
    private val habitDao = database.habitDao()
    private val customCategoryDao = database.customCategoryDao()
    private val focusSessionDao = database.focusSessionDao()
    private val birthdayDao = database.birthdayDao()
    private val routineTemplateDao = database.routineTemplateDao()
    private val workStreamDao = database.workStreamDao()
    private val userProfileManager = UserProfileManager(application)
    private val aiConfigManager = AiConfigManager(application)
    private val aiProviderClient = AiProviderClient()
    private val deepgramClient = DeepgramStreamingClient()

    // Raw streams from DB
    val allTasks: StateFlow<List<TaskEntity>> = taskDao.getAllTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Recently Deleted Tasks kept for 7 days (visible in Settings → Recently Deleted Tasks)
    val recentlyDeletedTasks: StateFlow<List<TaskEntity>> = taskDao.getDeletedTasks()
        .map { deleted ->
            val now = System.currentTimeMillis()
            deleted.filter { TaskTrashRetention.isWithinRetention(it.deletedAt, now) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allNotes: StateFlow<List<NoteEntity>> = noteDao.getAllNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allHabits: StateFlow<List<HabitEntity>> = habitDao.getAllHabits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Full habit logs stream for accurate streaks, 7-day matrix, and 28-day heatmap across midnight
    val habitLogs: StateFlow<List<HabitLogEntity>> = habitDao.getAllLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val focusSessions: StateFlow<List<FocusSessionEntity>> = focusSessionDao.getAllSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allWorkStreams: StateFlow<List<WorkStreamEntity>> = workStreamDao.getAllWorkStreams()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customCategoriesFromDb: StateFlow<List<CustomCategoryEntity>> = customCategoryDao.getAllCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBirthdays: StateFlow<List<BirthdayEntity>> = birthdayDao.getAllBirthdays()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTemplates: StateFlow<List<RoutineTemplateEntity>> = routineTemplateDao.getAllTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Theme Mode, App Lock, Pinned Today Notification, and Self-Birthday Dismissal state
    private val _themeMode = MutableStateFlow(userProfileManager.getThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _isAppLockEnabled = MutableStateFlow(userProfileManager.isAppLockEnabled())
    val isAppLockEnabled: StateFlow<Boolean> = _isAppLockEnabled.asStateFlow()

    private val _hasCustomPin = MutableStateFlow(userProfileManager.hasCustomPin())
    val hasCustomPin: StateFlow<Boolean> = _hasCustomPin.asStateFlow()

    private val _defaultBirthdayWishTemplate = MutableStateFlow(userProfileManager.getDefaultBirthdayWishTemplate())
    val defaultBirthdayWishTemplate: StateFlow<String> = _defaultBirthdayWishTemplate.asStateFlow()

    private val _isPinnedTodayEnabled = MutableStateFlow(userProfileManager.isPinnedTodayNotificationEnabled())
    val isPinnedTodayEnabled: StateFlow<Boolean> = _isPinnedTodayEnabled.asStateFlow()

    private val _dismissedSelfBirthdayYear = MutableStateFlow(userProfileManager.getDismissedSelfBirthdayYear())
    val dismissedSelfBirthdayYear: StateFlow<Int> = _dismissedSelfBirthdayYear.asStateFlow()

    // UI Filter and Sort states for tasks
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _priorityFilter = MutableStateFlow<TaskPriority?>(null)
    val priorityFilter: StateFlow<TaskPriority?> = _priorityFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(TaskSortOrder.DEFAULT)
    val sortOrder: StateFlow<TaskSortOrder> = _sortOrder.asStateFlow()

    // Single-open swipe card coordinator
    private val _activeSwipedTaskId = MutableStateFlow<Long?>(null)
    val activeSwipedTaskId: StateFlow<Long?> = _activeSwipedTaskId.asStateFlow()

    // Snackbar / Undo event bus
    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<SnackbarEvent> = _snackbarEvents.asSharedFlow()

    // Zen Focus Mode state (null if inactive)
    private val _zenActiveTask = MutableStateFlow<TaskEntity?>(null)
    val zenActiveTask: StateFlow<TaskEntity?> = _zenActiveTask.asStateFlow()

    // Persistent Pomodoro Timer State (survives tab switches)
    private val _pomodoroState = MutableStateFlow(PomodoroUiState())
    val pomodoroState: StateFlow<PomodoroUiState> = _pomodoroState.asStateFlow()
    private var pomodoroJob: Job? = null
    private var pomodoroEndTimeMillis: Long = 0L

    // Notes filter states
    private val _noteSearchQuery = MutableStateFlow("")
    val noteSearchQuery: StateFlow<String> = _noteSearchQuery.asStateFlow()

    private val _noteSelectedCategory = MutableStateFlow("All")
    val noteSelectedCategory: StateFlow<String> = _noteSelectedCategory.asStateFlow()

    // User profile state
    private val _userProfile = MutableStateFlow(userProfileManager.getProfile())
    val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

    // In-App GitHub Release Updater State
    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private val _isUpdateSheetVisible = MutableStateFlow(false)
    val isUpdateSheetVisible: StateFlow<Boolean> = _isUpdateSheetVisible.asStateFlow()

    private val _dismissedUpdateTag = MutableStateFlow(userProfileManager.getDismissedUpdateTag())
    val dismissedUpdateTag: StateFlow<String> = _dismissedUpdateTag.asStateFlow()

    private var updateDownloadJob: Job? = null

    // BYOK AI Assistant & Deepgram Nova-3 Realtime Voice State
    private val _aiSettings = MutableStateFlow(aiConfigManager.loadSettings())
    val aiSettings: StateFlow<AiAssistantSettings> = _aiSettings.asStateFlow()

    private val _fetchedModelsByProvider = MutableStateFlow<Map<AiProviderType, List<AiModelOption>>>(emptyMap())
    val fetchedModelsByProvider: StateFlow<Map<AiProviderType, List<AiModelOption>>> = _fetchedModelsByProvider.asStateFlow()

    private val _isFetchingModels = MutableStateFlow(false)
    val isFetchingModels: StateFlow<Boolean> = _isFetchingModels.asStateFlow()

    private val _aiConnectionStatus = MutableStateFlow<Pair<Boolean, String>?>(null)
    val aiConnectionStatus: StateFlow<Pair<Boolean, String>?> = _aiConnectionStatus.asStateFlow()

    private val _aiGenerationState = MutableStateFlow<AiTaskGenerationState>(AiTaskGenerationState.Idle)
    val aiGenerationState: StateFlow<AiTaskGenerationState> = _aiGenerationState.asStateFlow()

    private val _voiceDictationState = MutableStateFlow<VoiceDictationState>(VoiceDictationState.Idle)
    val voiceDictationState: StateFlow<VoiceDictationState> = _voiceDictationState.asStateFlow()

    private val _aiPromptText = MutableStateFlow("")
    val aiPromptText: StateFlow<String> = _aiPromptText.asStateFlow()

    private var aiGenerateJob: Job? = null
    private var voiceTimerJob: Job? = null

    init {
        viewModelScope.launch {
            customCategoriesFromDb.collect { list ->
                list.forEach { cat ->
                    CategoryTheme.registerCustomStyle(cat.name, cat.colorHex)
                }
            }
        }
        // Keep optional Pinned Today's Tasks notification automatically synchronized with active tasks
        viewModelScope.launch {
            combine(allTasks, _isPinnedTodayEnabled) { tasks, pinnedEnabled ->
                tasks to pinnedEnabled
            }.collect { (tasks, pinnedEnabled) ->
                if (pinnedEnabled) {
                    NotificationHelper.updatePinnedTodayNotification(
                        getApplication(),
                        tasks.filter { !it.isCompleted }
                    )
                }
            }
        }
        // Keep active Work Stream name/selection synchronized with DB changes
        viewModelScope.launch {
            allWorkStreams.collect { streams ->
                val current = _pomodoroState.value
                if (streams.isEmpty()) {
                    if (!current.isRunning && current.activeWorkId != null) {
                        _pomodoroState.update { it.copy(activeWorkId = null, activeWorkName = "") }
                    }
                } else {
                    val matched = current.activeWorkId?.let { id -> streams.firstOrNull { it.id == id } }
                    if (matched != null) {
                        if (matched.name != current.activeWorkName) {
                            _pomodoroState.update { it.copy(activeWorkName = matched.name) }
                        }
                    } else if (!current.isRunning && current.elapsedSeconds == 0) {
                        val first = streams.first()
                        val mins = first.defaultBlockMinutes.coerceIn(1, 180)
                        _pomodoroState.update {
                            it.copy(
                                activeWorkId = first.id,
                                activeWorkName = first.name,
                                focusMinutes = mins,
                                secondsRemaining = if (it.isBreak) it.secondsRemaining else mins * 60
                            )
                        }
                        userProfileManager.savePomodoroState(
                            isRunning = false,
                            isBreak = current.isBreak,
                            focusMinutes = mins,
                            breakMinutes = current.breakMinutes,
                            endTimeMillis = 0L,
                            remainingSeconds = if (current.isBreak) current.secondsRemaining else mins * 60,
                            activeWorkId = first.id,
                            activeWorkName = first.name
                        )
                    }
                }
            }
        }
        syncPomodoroFromPersistence()
        purgeExpiredDeletedTasks()
        // Silent, offline-safe GitHub release check (throttled to once every 6 hours)
        checkForAppUpdates(userInitiated = false)
    }

    // Filtered & Sorted tasks state
    val filteredTasks: StateFlow<List<TaskEntity>> = combine(
        allTasks,
        _searchQuery,
        _selectedCategory,
        _priorityFilter,
        _sortOrder
    ) { tasks, query, category, priority, order ->
        val filtered = tasks.filter { task ->
            val matchesCategory = category.equals("All", ignoreCase = true) ||
                    task.category.equals(category, ignoreCase = true)
            val matchesQuery = query.isBlank() ||
                    task.title.contains(query, ignoreCase = true) ||
                    task.description.contains(query, ignoreCase = true) ||
                    task.subtasks.any { it.title.contains(query, ignoreCase = true) }
            val matchesPriority = priority == null || task.priority == priority
            matchesCategory && matchesQuery && matchesPriority
        }

        when (order) {
            TaskSortOrder.DEFAULT -> filtered.sortedWith(
                compareBy<TaskEntity> { it.dueDate ?: Long.MAX_VALUE }
                    .thenByDescending { it.priority.ordinal }
                    .thenByDescending { it.createdAt }
            )
            TaskSortOrder.PRIORITY -> filtered.sortedWith(
                compareByDescending<TaskEntity> { it.priority.ordinal }
                    .thenBy { it.dueDate ?: Long.MAX_VALUE }
                    .thenByDescending { it.createdAt }
            )
            TaskSortOrder.DUE_DATE -> filtered.sortedWith(
                compareBy<TaskEntity> { it.dueDate ?: Long.MAX_VALUE }
                    .thenByDescending { it.createdAt }
            )
            TaskSortOrder.CREATION_DATE -> filtered.sortedByDescending { it.createdAt }
            TaskSortOrder.ALPHABETICAL -> filtered.sortedBy { it.title.lowercase(Locale.getDefault()) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categoryList: StateFlow<List<String>> = combine(
        allTasks,
        customCategoriesFromDb
    ) { tasks, customEntities ->
        val defaults = listOf("All", "Work", "Personal", "Health", "Focus", "Finance")
        val fromCustom = customEntities.map { it.name }
        val fromTasks = tasks.map { it.category }.filter { it.isNotBlank() }
        (defaults + fromCustom + fromTasks).distinct()
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        listOf("All", "Work", "Personal", "Health", "Focus", "Finance")
    )

    val categoryCounts: StateFlow<Map<String, Int>> = allTasks.combine(_selectedCategory) { tasks, _ ->
        val map = mutableMapOf<String, Int>()
        val activeTasks = tasks.filter { !it.isCompleted }
        map["All"] = activeTasks.size
        activeTasks.forEach { task ->
            map[task.category] = (map[task.category] ?: 0) + 1
        }
        map
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Filtered notes (by category + search query)
    val filteredNotes: StateFlow<List<NoteEntity>> = combine(
        allNotes,
        _noteSearchQuery,
        _noteSelectedCategory
    ) { notes, query, category ->
        notes.filter { note ->
            val matchesCat = category.equals("All", ignoreCase = true) ||
                    note.category.equals(category, ignoreCase = true)
            val matchesQuery = query.isBlank() ||
                    note.title.contains(query, ignoreCase = true) ||
                    note.content.contains(query, ignoreCase = true) ||
                    note.links.any {
                        it.label.contains(query, ignoreCase = true) ||
                            it.url.contains(query, ignoreCase = true)
                    }
            matchesCat && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setThemeMode(mode: AppThemeMode) {
        userProfileManager.saveThemeMode(mode)
        _themeMode.value = mode
        MonoDoWidgetProvider.updateAllWidgets(getApplication())
    }

    fun setAppLockEnabled(enabled: Boolean) {
        userProfileManager.setAppLockEnabled(enabled)
        _isAppLockEnabled.value = enabled
        _snackbarEvents.tryEmit(
            SnackbarEvent(if (enabled) "MonoDo PIN Lock enabled" else "MonoDo PIN Lock disabled")
        )
    }

    fun setupCustomPin(
        pin: String,
        question: String,
        answer: String,
        dobText: String = "",
        dobTimestamp: Long = 0L
    ): Boolean {
        val saved = userProfileManager.saveCustomPin(pin, question, answer)
        if (saved) {
            if (dobText.isNotBlank() || dobTimestamp > 0L) {
                val p = userProfileManager.getProfile()
                userProfileManager.saveProfile(
                    userName = p.userName,
                    workspaceTitle = p.workspaceTitle,
                    userPurpose = p.userPurpose,
                    birthDate = dobText.ifBlank { p.birthDate },
                    birthTimestamp = if (dobTimestamp > 0L) dobTimestamp else p.birthTimestamp,
                    reminderHour = p.reminderHour,
                    reminderMinute = p.reminderMinute
                )
                refreshProfile()
            }
            _hasCustomPin.value = true
            _isAppLockEnabled.value = true
            _snackbarEvents.tryEmit(SnackbarEvent("MonoDo 4-digit PIN lock enabled"))
        }
        return saved
    }

    fun changeCustomPin(newPin: String): Boolean {
        val updated = userProfileManager.updatePinOnly(newPin)
        if (updated) {
            _hasCustomPin.value = true
            _isAppLockEnabled.value = true
            _snackbarEvents.tryEmit(SnackbarEvent("MonoDo 4-digit PIN updated"))
        }
        return updated
    }

    fun verifyCustomPin(pin: String): Boolean = userProfileManager.verifyCustomPin(pin)

    fun verifyCustomPinWithLockout(pin: String): Pair<Boolean, Long> {
        val now = System.currentTimeMillis()
        val existingLockout = userProfileManager.getPinLockoutUntilMillis()
        if (existingLockout > now) {
            return false to existingLockout
        }
        return if (userProfileManager.verifyCustomPin(pin)) {
            userProfileManager.resetFailedPinAttempts()
            true to 0L
        } else {
            val newLockout = userProfileManager.recordFailedPinAttempt(now)
            false to newLockout
        }
    }

    fun disableCustomPinWithVerification(currentPin: String): Boolean {
        if (!userProfileManager.verifyCustomPin(currentPin)) return false
        userProfileManager.clearCustomPin()
        _hasCustomPin.value = false
        _isAppLockEnabled.value = false
        _snackbarEvents.tryEmit(SnackbarEvent("MonoDo PIN Lock disabled"))
        return true
    }

    fun verifyPinRecovery(answer: String, dobInput: String): Boolean {
        return userProfileManager.verifyRecovery(answer, dobInput)
    }

    fun resetPinAfterRecovery(newPin: String): Boolean {
        val ok = userProfileManager.updatePinOnly(newPin)
        if (ok) {
            _hasCustomPin.value = true
            _isAppLockEnabled.value = true
            _snackbarEvents.tryEmit(SnackbarEvent("PIN reset successfully"))
        }
        return ok
    }

    fun setDefaultBirthdayWishTemplate(template: String) {
        userProfileManager.setDefaultBirthdayWishTemplate(template)
        _defaultBirthdayWishTemplate.value = userProfileManager.getDefaultBirthdayWishTemplate()
        _snackbarEvents.tryEmit(SnackbarEvent("Default birthday wish saved"))
    }

    fun scheduleTestBackgroundAlert() {
        ReminderScheduler.scheduleTestBackgroundAlert(getApplication(), delaySeconds = 10)
        _snackbarEvents.tryEmit(
            SnackbarEvent("Test alert armed for 10s — close MonoDo now to verify background delivery")
        )
    }

    fun setPinnedTodayEnabled(enabled: Boolean) {
        userProfileManager.setPinnedTodayNotificationEnabled(enabled)
        _isPinnedTodayEnabled.value = enabled
        if (enabled) {
            NotificationHelper.updatePinnedTodayNotification(
                getApplication(),
                allTasks.value.filter { !it.isCompleted }
            )
            _snackbarEvents.tryEmit(SnackbarEvent("Today's Tasks pinned to notification panel"))
        } else {
            NotificationHelper.cancelPinnedTodayNotification(getApplication())
            _snackbarEvents.tryEmit(SnackbarEvent("Pinned Today's Tasks notification turned off"))
        }
    }

    fun dismissSelfBirthdayBanner() {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        userProfileManager.setDismissedSelfBirthdayYear(currentYear)
        _dismissedSelfBirthdayYear.value = currentYear
    }

    fun saveRoutineTemplate(
        title: String,
        category: String,
        priority: TaskPriority,
        subtaskTitles: List<String>
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        viewModelScope.launch {
            routineTemplateDao.insertTemplate(
                RoutineTemplateEntity(
                    title = cleanTitle,
                    category = category.trim().ifBlank { "Personal" },
                    priority = priority,
                    subtaskTitles = subtaskTitles.map { it.trim() }.filter { it.isNotBlank() },
                    createdAt = System.currentTimeMillis()
                )
            )
            _snackbarEvents.tryEmit(SnackbarEvent("Saved \"$cleanTitle\" as a reusable template"))
        }
    }

    fun deleteRoutineTemplate(template: RoutineTemplateEntity) {
        if (template.id <= 0L) return
        viewModelScope.launch {
            routineTemplateDao.deleteTemplate(template.id)
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = "Template \"${template.title}\" removed",
                    actionLabel = "Undo",
                    onAction = { routineTemplateDao.insertTemplate(template) }
                )
            )
        }
    }

    fun spawnTaskFromTemplate(template: RoutineTemplateEntity, dueDate: Long? = null) {
        createTask(
            title = template.title,
            category = template.category,
            priority = template.priority,
            dueDate = dueDate ?: QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.TODAY),
            subtaskTitles = template.subtaskTitles
        )
        _snackbarEvents.tryEmit(SnackbarEvent("Created \"${template.title}\" from template"))
    }

    fun sendTestBriefingNotification() {
        viewModelScope.launch {
            val activeTasks = taskDao.getActiveTasksSync()
            val birthdays = birthdayDao.getAllBirthdaysSync()
            NotificationHelper.showDailyBriefingNotification(
                getApplication(),
                activeTasks,
                birthdays
            )
            _snackbarEvents.tryEmit(SnackbarEvent("Morning Briefing preview sent to notifications"))
        }
    }

    // ==================== BIRTHDAYS CRUD + LONG-TERM ALARM SCHEDULING ====================

    fun addBirthday(
        name: String,
        month: Int,
        day: Int,
        birthYear: Int?,
        relationship: String,
        note: String,
        hoursBeforeMidnight: Int = 3,
        notifyAtMidnight: Boolean = true,
        customWishMessage: String = "",
        eveReminderHour: Int? = null,
        eveReminderMinute: Int? = null
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val entity = BirthdayEntity(
                name = cleanName,
                month = month.coerceIn(1, 12),
                day = day.coerceIn(1, 31),
                birthYear = birthYear?.takeIf { it in 1900..2100 },
                relationship = relationship.trim().ifBlank { "Friends" },
                note = note.trim(),
                hoursBeforeMidnight = hoursBeforeMidnight.coerceIn(1, 48),
                notifyAtMidnight = notifyAtMidnight,
                createdAt = System.currentTimeMillis(),
                customWishMessage = customWishMessage.trim(),
                eveReminderHour = eveReminderHour?.coerceIn(0, 23),
                eveReminderMinute = eveReminderMinute?.coerceIn(0, 59)
            )
            val newId = birthdayDao.insertBirthday(entity)
            ReminderScheduler.scheduleBirthdayReminders(getApplication(), entity.copy(id = newId))
            _snackbarEvents.tryEmit(SnackbarEvent("Birthday saved & reminder armed for $cleanName"))
        }
    }

    fun updateBirthday(
        existing: BirthdayEntity,
        name: String,
        month: Int,
        day: Int,
        birthYear: Int?,
        relationship: String,
        note: String,
        hoursBeforeMidnight: Int,
        notifyAtMidnight: Boolean,
        customWishMessage: String = existing.customWishMessage,
        eveReminderHour: Int? = existing.eveReminderHour,
        eveReminderMinute: Int? = existing.eveReminderMinute
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val updated = existing.copy(
                name = cleanName,
                month = month.coerceIn(1, 12),
                day = day.coerceIn(1, 31),
                birthYear = birthYear?.takeIf { it in 1900..2100 },
                relationship = relationship.trim().ifBlank { "Friends" },
                note = note.trim(),
                hoursBeforeMidnight = hoursBeforeMidnight.coerceIn(1, 48),
                notifyAtMidnight = notifyAtMidnight,
                customWishMessage = customWishMessage.trim(),
                eveReminderHour = eveReminderHour?.coerceIn(0, 23),
                eveReminderMinute = eveReminderMinute?.coerceIn(0, 59)
            )
            birthdayDao.updateBirthday(updated)
            ReminderScheduler.scheduleBirthdayReminders(getApplication(), updated)
            _snackbarEvents.tryEmit(SnackbarEvent("Updated birthday reminder for $cleanName"))
        }
    }

    fun updateBirthdayWishAndSchedule(
        existing: BirthdayEntity,
        customWishMessage: String,
        eveReminderHour: Int?,
        eveReminderMinute: Int?,
        notifyAtMidnight: Boolean
    ) {
        viewModelScope.launch {
            val updated = existing.copy(
                customWishMessage = customWishMessage.trim(),
                eveReminderHour = eveReminderHour?.coerceIn(0, 23),
                eveReminderMinute = eveReminderMinute?.coerceIn(0, 59),
                notifyAtMidnight = notifyAtMidnight
            )
            birthdayDao.updateBirthday(updated)
            ReminderScheduler.scheduleBirthdayReminders(getApplication(), updated)
            _snackbarEvents.tryEmit(SnackbarEvent("Saved wish & alert time for ${existing.name}"))
        }
    }

    fun deleteBirthday(birthday: BirthdayEntity) {
        viewModelScope.launch {
            birthdayDao.deleteBirthday(birthday)
            ReminderScheduler.cancelBirthdayReminders(getApplication(), birthday.id)
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = "Removed ${birthday.name}'s birthday",
                    actionLabel = "Undo",
                    onAction = {
                        birthdayDao.insertBirthday(birthday)
                        ReminderScheduler.scheduleBirthdayReminders(getApplication(), birthday)
                    }
                )
            )
        }
    }

    fun sendTestBirthdayNotification(birthday: BirthdayEntity) {
        NotificationHelper.showBirthdayNotification(
            context = getApplication(),
            birthday = birthday,
            isMidnightAlert = false
        )
        _snackbarEvents.tryEmit(SnackbarEvent("Preview alert sent for ${birthday.name}'s birthday"))
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun setPriorityFilter(priority: TaskPriority?) {
        _priorityFilter.value = priority
    }

    fun setSortOrder(order: TaskSortOrder) {
        _sortOrder.value = order
    }

    fun setActiveSwipedTask(taskId: Long?) {
        _activeSwipedTaskId.value = taskId
    }

    fun addCustomCategory(name: String, colorHex: String = "#2563EB") {
        val trimmed = name.trim()
        if (trimmed.isNotBlank()) {
            CategoryTheme.registerCustomStyle(trimmed, colorHex)
            viewModelScope.launch {
                customCategoryDao.insertCategory(
                    CustomCategoryEntity(name = trimmed, colorHex = colorHex)
                )
            }
        }
    }

    fun enterZenFocus(task: TaskEntity) {
        _zenActiveTask.value = task
    }

    fun exitZenFocus() {
        _zenActiveTask.value = null
    }

    fun setNoteSearchQuery(query: String) {
        _noteSearchQuery.value = query
    }

    fun setNoteSelectedCategory(category: String) {
        _noteSelectedCategory.value = category
    }

    // ==================== WORK STREAM CRUD & INTERVAL-CAPPED STOPWATCH ====================

    fun addWorkStream(name: String, colorHex: String, defaultBlockMinutes: Int = 25) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val safeMins = defaultBlockMinutes.coerceIn(1, 180)
        viewModelScope.launch {
            val newId = workStreamDao.insertWorkStream(
                WorkStreamEntity(
                    name = cleanName,
                    colorHex = colorHex,
                    defaultBlockMinutes = safeMins
                )
            )
            val current = _pomodoroState.value
            // Auto-select newly created work stream when timer is idle
            if (!current.isRunning && current.elapsedSeconds == 0) {
                userProfileManager.savePomodoroState(
                    isRunning = false,
                    isBreak = false,
                    focusMinutes = safeMins,
                    breakMinutes = current.breakMinutes,
                    endTimeMillis = 0L,
                    remainingSeconds = safeMins * 60,
                    activeWorkId = newId,
                    activeWorkName = cleanName
                )
                _pomodoroState.update {
                    it.copy(
                        isRunning = false,
                        isBreak = false,
                        focusMinutes = safeMins,
                        secondsRemaining = safeMins * 60,
                        activeWorkId = newId,
                        activeWorkName = cleanName,
                        lastCompletedBlockMinutes = null,
                        lastCompletedWorkName = null
                    )
                }
            }
            _snackbarEvents.tryEmit(SnackbarEvent("Work stream \"$cleanName\" added"))
        }
    }

    fun updateWorkStream(workStream: WorkStreamEntity) {
        val cleanName = workStream.name.trim()
        if (cleanName.isBlank()) return
        val updated = workStream.copy(
            name = cleanName,
            defaultBlockMinutes = workStream.defaultBlockMinutes.coerceIn(1, 180)
        )
        viewModelScope.launch {
            workStreamDao.updateWorkStream(updated)
            val current = _pomodoroState.value
            if (current.activeWorkId == updated.id) {
                val applyNewDuration = !current.isRunning && !current.isBreak && current.elapsedSeconds == 0
                val nextFocus = if (applyNewDuration) updated.defaultBlockMinutes else current.focusMinutes
                val nextRemaining = if (applyNewDuration) nextFocus * 60 else current.secondsRemaining
                userProfileManager.savePomodoroState(
                    isRunning = current.isRunning,
                    isBreak = current.isBreak,
                    focusMinutes = nextFocus,
                    breakMinutes = current.breakMinutes,
                    endTimeMillis = if (current.isRunning) pomodoroEndTimeMillis else 0L,
                    remainingSeconds = nextRemaining,
                    activeWorkId = updated.id,
                    activeWorkName = updated.name
                )
                _pomodoroState.update {
                    it.copy(
                        activeWorkName = updated.name,
                        focusMinutes = nextFocus,
                        secondsRemaining = nextRemaining
                    )
                }
            }
            _snackbarEvents.tryEmit(SnackbarEvent("Updated \"$cleanName\""))
        }
    }

    fun deleteWorkStream(workStream: WorkStreamEntity) {
        viewModelScope.launch {
            workStreamDao.deleteWorkStream(workStream)
            val current = _pomodoroState.value
            if (current.activeWorkId == workStream.id) {
                pomodoroJob?.cancel()
                pomodoroJob = null
                val app = getApplication<Application>()
                ReminderScheduler.cancelPomodoroFinishAlarm(app)
                NotificationHelper.cancelPomodoroOngoingNotification(app)
                val remainingStreams = allWorkStreams.value.filter { it.id != workStream.id }
                val fallback = remainingStreams.firstOrNull()
                val nextMins = fallback?.defaultBlockMinutes?.coerceIn(1, 180) ?: 25
                userProfileManager.savePomodoroState(
                    isRunning = false,
                    isBreak = false,
                    focusMinutes = nextMins,
                    breakMinutes = current.breakMinutes,
                    endTimeMillis = 0L,
                    remainingSeconds = nextMins * 60,
                    activeWorkId = fallback?.id ?: -1L,
                    activeWorkName = fallback?.name ?: ""
                )
                _pomodoroState.update {
                    it.copy(
                        isRunning = false,
                        isBreak = false,
                        focusMinutes = nextMins,
                        secondsRemaining = nextMins * 60,
                        activeWorkId = fallback?.id,
                        activeWorkName = fallback?.name ?: ""
                    )
                }
            }
            _snackbarEvents.tryEmit(SnackbarEvent("Removed \"${workStream.name}\" (past logs kept)"))
        }
    }

    fun selectWorkStream(workStream: WorkStreamEntity, logPartialBeforeSwitch: Boolean = false) {
        val current = _pomodoroState.value
        if (current.activeWorkId == workStream.id && !current.isBreak) return

        val app = getApplication<Application>()
        if (logPartialBeforeSwitch && !current.isBreak) {
            val elapsedMins = current.elapsedSeconds / 60
            if (elapsedMins >= 1) {
                val prevName = current.activeWorkName.ifBlank { "Work Session" }
                logFocusSession(
                    durationMinutes = elapsedMins,
                    taskId = null,
                    taskTitle = prevName,
                    workStreamId = current.activeWorkId,
                    workStreamName = current.activeWorkName
                )
                _snackbarEvents.tryEmit(SnackbarEvent("+${elapsedMins}m logged to $prevName"))
            }
        }

        pomodoroJob?.cancel()
        pomodoroJob = null
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)

        val nextMins = workStream.defaultBlockMinutes.coerceIn(1, 180)
        val nextSec = nextMins * 60
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = false,
            focusMinutes = nextMins,
            breakMinutes = current.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = nextSec,
            sessionCompletedLogged = false,
            activeWorkId = workStream.id,
            activeWorkName = workStream.name
        )
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isBreak = false,
                focusMinutes = nextMins,
                secondsRemaining = nextSec,
                activeWorkId = workStream.id,
                activeWorkName = workStream.name,
                lastCompletedBlockMinutes = null,
                lastCompletedWorkName = null
            )
        }
    }

    fun setWorkBlockMinutes(minutes: Int) {
        val state = _pomodoroState.value
        if (state.isRunning) return
        val safeMins = minutes.coerceIn(1, 180)
        val sec = safeMins * 60
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = false,
            focusMinutes = safeMins,
            breakMinutes = state.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = sec,
            sessionCompletedLogged = false,
            activeWorkId = state.activeWorkId ?: -1L,
            activeWorkName = state.activeWorkName
        )
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isBreak = false,
                focusMinutes = safeMins,
                secondsRemaining = sec,
                lastCompletedBlockMinutes = null,
                lastCompletedWorkName = null
            )
        }
    }

    /**
     * Allows user to stop early and log completed whole minutes (>= 1m) to the active Work stream.
     */
    fun finishAndLogWorkBlockEarly() {
        val current = _pomodoroState.value
        if (current.isBreak) {
            exitUnloggedBreak()
            return
        }
        val app = getApplication<Application>()
        val liveRemaining = if (current.isRunning) {
            ((pomodoroEndTimeMillis - System.currentTimeMillis() + 500L) / 1000L)
                .toInt()
                .coerceIn(0, current.totalSeconds)
        } else {
            current.secondsRemaining
        }
        val elapsedSec = (current.totalSeconds - liveRemaining).coerceAtLeast(0)
        val loggedMinutes = elapsedSec / 60

        pomodoroJob?.cancel()
        pomodoroJob = null
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)

        val resetSec = current.focusMinutes * 60
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = false,
            focusMinutes = current.focusMinutes,
            breakMinutes = current.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = resetSec,
            sessionCompletedLogged = true,
            activeWorkId = current.activeWorkId ?: -1L,
            activeWorkName = current.activeWorkName
        )

        if (loggedMinutes >= 1) {
            val label = current.activeWorkName.ifBlank { "Work Session" }
            logFocusSession(
                durationMinutes = loggedMinutes,
                taskId = null,
                taskTitle = label,
                workStreamId = current.activeWorkId,
                workStreamName = current.activeWorkName
            )
            _pomodoroState.update {
                it.copy(
                    isRunning = false,
                    isBreak = false,
                    secondsRemaining = resetSec,
                    lastCompletedBlockMinutes = loggedMinutes,
                    lastCompletedWorkName = label
                )
            }
            _snackbarEvents.tryEmit(SnackbarEvent("+${loggedMinutes}m saved to $label"))
        } else {
            _pomodoroState.update {
                it.copy(
                    isRunning = false,
                    isBreak = false,
                    secondsRemaining = resetSec
                )
            }
            _snackbarEvents.tryEmit(SnackbarEvent("Under 1 minute — timer reset without logging"))
        }
    }

    /**
     * Starts an optional, strictly unlogged rest cue (e.g., 5m break) that NEVER counts toward Work totals.
     */
    fun startUnloggedBreak(minutes: Int = 5) {
        val safeMins = minutes.coerceIn(1, 30)
        val current = _pomodoroState.value
        val app = getApplication<Application>()
        pomodoroJob?.cancel()
        pomodoroJob = null
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)

        val totalSec = safeMins * 60
        val endTime = System.currentTimeMillis() + totalSec * 1000L
        pomodoroEndTimeMillis = endTime
        userProfileManager.savePomodoroState(
            isRunning = true,
            isBreak = true,
            focusMinutes = current.focusMinutes,
            breakMinutes = safeMins,
            endTimeMillis = endTime,
            remainingSeconds = totalSec,
            sessionCompletedLogged = false,
            activeWorkId = current.activeWorkId ?: -1L,
            activeWorkName = current.activeWorkName
        )
        ReminderScheduler.schedulePomodoroFinishAlarm(app, endTime, isBreak = true, durationMinutes = safeMins, workName = current.activeWorkName)
        NotificationHelper.showPomodoroOngoingNotification(app, endTime, isBreak = true, durationMinutes = safeMins, workName = current.activeWorkName)
        _pomodoroState.update {
            it.copy(
                isRunning = true,
                isBreak = true,
                breakMinutes = safeMins,
                secondsRemaining = totalSec,
                lastCompletedBlockMinutes = null,
                lastCompletedWorkName = null
            )
        }
        startPomodoroLoop()
    }

    fun exitUnloggedBreak() {
        val current = _pomodoroState.value
        val app = getApplication<Application>()
        pomodoroJob?.cancel()
        pomodoroJob = null
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)
        val nextSec = current.focusMinutes * 60
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = false,
            focusMinutes = current.focusMinutes,
            breakMinutes = current.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = nextSec,
            sessionCompletedLogged = false,
            activeWorkId = current.activeWorkId ?: -1L,
            activeWorkName = current.activeWorkName
        )
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isBreak = false,
                secondsRemaining = nextSec
            )
        }
    }

    fun dismissLastCompletedBanner() {
        _pomodoroState.update {
            it.copy(lastCompletedBlockMinutes = null, lastCompletedWorkName = null)
        }
    }

    fun deleteFocusSession(session: FocusSessionEntity) {
        viewModelScope.launch {
            focusSessionDao.deleteSessionById(session.id)
            val label = session.workStreamName.ifBlank { session.taskTitle.ifBlank { "Work" } }
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = "Removed ${session.durationMinutes}m from $label",
                    actionLabel = "Undo",
                    onAction = {
                        focusSessionDao.insertSession(session.copy(id = 0))
                    }
                )
            )
        }
    }

    /**
     * Reconciles UI timer state with SharedPreferences so background alarms,
     * notification Pause/Stop clicks, and app restarts stay 100% in sync.
     */
    fun syncPomodoroFromPersistence() {
        val persisted = userProfileManager.getPersistedPomodoroState()
        val now = System.currentTimeMillis()
        val persistedWorkId = persisted.activeWorkId.takeIf { it > 0L }
        val persistedWorkName = persisted.activeWorkName
        if (persisted.isRunning) {
            val remaining = ((persisted.endTimeMillis - now + 500L) / 1000L).toInt()
            if (remaining > 0) {
                pomodoroEndTimeMillis = persisted.endTimeMillis
                _pomodoroState.value = PomodoroUiState(
                    isRunning = true,
                    isBreak = persisted.isBreak,
                    focusMinutes = persisted.focusMinutes,
                    breakMinutes = persisted.breakMinutes,
                    secondsRemaining = remaining,
                    activeWorkId = persistedWorkId,
                    activeWorkName = persistedWorkName
                )
                startPomodoroLoop()
            } else {
                // Finished while app was closed or alarm was delayed
                pomodoroJob?.cancel()
                pomodoroJob = null
                NotificationHelper.cancelPomodoroOngoingNotification(getApplication())
                val workLabel = persistedWorkName.ifBlank { "Work Session" }
                if (!persisted.isBreak && !persisted.sessionCompletedLogged) {
                    logFocusSession(
                        durationMinutes = persisted.focusMinutes,
                        taskId = null,
                        taskTitle = workLabel,
                        workStreamId = persistedWorkId,
                        workStreamName = persistedWorkName
                    )
                }
                val nextSec = persisted.focusMinutes * 60
                userProfileManager.savePomodoroState(
                    isRunning = false,
                    isBreak = false,
                    focusMinutes = persisted.focusMinutes,
                    breakMinutes = persisted.breakMinutes,
                    endTimeMillis = 0L,
                    remainingSeconds = nextSec,
                    sessionCompletedLogged = true,
                    activeWorkId = persisted.activeWorkId,
                    activeWorkName = persistedWorkName
                )
                _pomodoroState.value = PomodoroUiState(
                    isRunning = false,
                    isBreak = false,
                    focusMinutes = persisted.focusMinutes,
                    breakMinutes = persisted.breakMinutes,
                    secondsRemaining = nextSec,
                    activeWorkId = persistedWorkId,
                    activeWorkName = persistedWorkName,
                    lastCompletedBlockMinutes = if (!persisted.isBreak) persisted.focusMinutes else null,
                    lastCompletedWorkName = if (!persisted.isBreak) workLabel else null
                )
            }
        } else {
            pomodoroJob?.cancel()
            pomodoroJob = null
            _pomodoroState.value = PomodoroUiState(
                isRunning = false,
                isBreak = persisted.isBreak,
                focusMinutes = persisted.focusMinutes,
                breakMinutes = persisted.breakMinutes,
                secondsRemaining = persisted.remainingSeconds.coerceAtLeast(1),
                activeWorkId = persistedWorkId,
                activeWorkName = persistedWorkName,
                lastCompletedBlockMinutes = _pomodoroState.value.lastCompletedBlockMinutes,
                lastCompletedWorkName = _pomodoroState.value.lastCompletedWorkName
            )
        }
    }

    fun togglePomodoro() {
        val current = _pomodoroState.value
        val app = getApplication<Application>()
        if (current.isRunning) {
            pomodoroJob?.cancel()
            pomodoroJob = null
            val remaining = ((pomodoroEndTimeMillis - System.currentTimeMillis() + 500L) / 1000L)
                .toInt()
                .coerceAtLeast(1)
            userProfileManager.savePomodoroState(
                isRunning = false,
                isBreak = current.isBreak,
                focusMinutes = current.focusMinutes,
                breakMinutes = current.breakMinutes,
                endTimeMillis = 0L,
                remainingSeconds = remaining,
                sessionCompletedLogged = false,
                activeWorkId = current.activeWorkId ?: -1L,
                activeWorkName = current.activeWorkName
            )
            ReminderScheduler.cancelPomodoroFinishAlarm(app)
            NotificationHelper.cancelPomodoroOngoingNotification(app)
            _pomodoroState.update { it.copy(isRunning = false, secondsRemaining = remaining) }
        } else {
            val remaining = if (current.secondsRemaining <= 0) current.totalSeconds else current.secondsRemaining
            val endTime = System.currentTimeMillis() + remaining * 1000L
            pomodoroEndTimeMillis = endTime
            val durationMinutes = if (current.isBreak) current.breakMinutes else current.focusMinutes
            userProfileManager.savePomodoroState(
                isRunning = true,
                isBreak = current.isBreak,
                focusMinutes = current.focusMinutes,
                breakMinutes = current.breakMinutes,
                endTimeMillis = endTime,
                remainingSeconds = remaining,
                sessionCompletedLogged = false,
                activeWorkId = current.activeWorkId ?: -1L,
                activeWorkName = current.activeWorkName
            )
            ReminderScheduler.schedulePomodoroFinishAlarm(app, endTime, current.isBreak, durationMinutes, current.activeWorkName)
            NotificationHelper.showPomodoroOngoingNotification(app, endTime, current.isBreak, durationMinutes, current.activeWorkName)
            _pomodoroState.update {
                it.copy(
                    isRunning = true,
                    secondsRemaining = remaining,
                    lastCompletedBlockMinutes = null,
                    lastCompletedWorkName = null
                )
            }
            startPomodoroLoop()
        }
    }

    private fun startPomodoroLoop() {
        pomodoroJob?.cancel()
        pomodoroJob = viewModelScope.launch {
            val app = getApplication<Application>()
            while (true) {
                // Re-check persisted running flag in case user paused/stopped from notification shade
                val persisted = userProfileManager.getPersistedPomodoroState()
                if (!persisted.isRunning) {
                    _pomodoroState.value = PomodoroUiState(
                        isRunning = false,
                        isBreak = persisted.isBreak,
                        focusMinutes = persisted.focusMinutes,
                        breakMinutes = persisted.breakMinutes,
                        secondsRemaining = persisted.remainingSeconds.coerceAtLeast(1),
                        activeWorkId = persisted.activeWorkId.takeIf { it > 0L },
                        activeWorkName = persisted.activeWorkName
                    )
                    break
                }

                val remaining = ((pomodoroEndTimeMillis - System.currentTimeMillis() + 500L) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)

                if (remaining <= 0) {
                    val finishedState = _pomodoroState.value
                    val durationMins = if (finishedState.isBreak) finishedState.breakMinutes else finishedState.focusMinutes
                    val workLabel = finishedState.activeWorkName.ifBlank { "Work Session" }
                    ReminderScheduler.cancelPomodoroFinishAlarm(app)
                    NotificationHelper.cancelPomodoroOngoingNotification(app)
                    if (!finishedState.isBreak && !persisted.sessionCompletedLogged) {
                        logFocusSession(
                            durationMinutes = finishedState.focusMinutes,
                            taskId = null,
                            taskTitle = workLabel,
                            workStreamId = finishedState.activeWorkId,
                            workStreamName = finishedState.activeWorkName
                        )
                        _snackbarEvents.tryEmit(
                            SnackbarEvent("+${finishedState.focusMinutes}m logged to $workLabel")
                        )
                    } else if (finishedState.isBreak) {
                        _snackbarEvents.tryEmit(
                            SnackbarEvent("Break finished — Ready for your next work block")
                        )
                    }
                    // Always reset cleanly to Work mode ready for next block (break time never counted)
                    val nextSeconds = finishedState.focusMinutes * 60
                    userProfileManager.savePomodoroState(
                        isRunning = false,
                        isBreak = false,
                        focusMinutes = finishedState.focusMinutes,
                        breakMinutes = finishedState.breakMinutes,
                        endTimeMillis = 0L,
                        remainingSeconds = nextSeconds,
                        sessionCompletedLogged = true,
                        activeWorkId = finishedState.activeWorkId ?: -1L,
                        activeWorkName = finishedState.activeWorkName
                    )
                    NotificationHelper.showPomodoroFinishedNotification(
                        app,
                        finishedState.isBreak,
                        durationMins,
                        finishedState.activeWorkName
                    )
                    _pomodoroState.update {
                        it.copy(
                            isRunning = false,
                            isBreak = false,
                            secondsRemaining = nextSeconds,
                            lastCompletedBlockMinutes = if (!finishedState.isBreak) finishedState.focusMinutes else null,
                            lastCompletedWorkName = if (!finishedState.isBreak) workLabel else null
                        )
                    }
                    break
                } else {
                    _pomodoroState.update { it.copy(secondsRemaining = remaining) }
                    delay(500L)
                }
            }
        }
    }

    fun resetPomodoro() {
        pomodoroJob?.cancel()
        pomodoroJob = null
        val app = getApplication<Application>()
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)
        val current = _pomodoroState.value
        val resetSec = current.totalSeconds
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = current.isBreak,
            focusMinutes = current.focusMinutes,
            breakMinutes = current.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = resetSec,
            sessionCompletedLogged = false,
            activeWorkId = current.activeWorkId ?: -1L,
            activeWorkName = current.activeWorkName
        )
        _pomodoroState.update { state ->
            state.copy(
                isRunning = false,
                secondsRemaining = resetSec
            )
        }
    }

    fun switchPomodoroMode(toBreak: Boolean) {
        pomodoroJob?.cancel()
        pomodoroJob = null
        val app = getApplication<Application>()
        ReminderScheduler.cancelPomodoroFinishAlarm(app)
        NotificationHelper.cancelPomodoroOngoingNotification(app)
        val state = _pomodoroState.value
        val targetSeconds = (if (toBreak) state.breakMinutes else state.focusMinutes) * 60
        userProfileManager.savePomodoroState(
            isRunning = false,
            isBreak = toBreak,
            focusMinutes = state.focusMinutes,
            breakMinutes = state.breakMinutes,
            endTimeMillis = 0L,
            remainingSeconds = targetSeconds,
            sessionCompletedLogged = false,
            activeWorkId = state.activeWorkId ?: -1L,
            activeWorkName = state.activeWorkName
        )
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isBreak = toBreak,
                secondsRemaining = targetSeconds
            )
        }
    }

    fun adjustPomodoroDuration(deltaMinutes: Int) {
        val state = _pomodoroState.value
        if (state.isRunning) return
        if (state.isBreak) {
            val nextBreak = (state.breakMinutes + deltaMinutes).coerceIn(1, 30)
            userProfileManager.savePomodoroState(
                isRunning = false,
                isBreak = true,
                focusMinutes = state.focusMinutes,
                breakMinutes = nextBreak,
                endTimeMillis = 0L,
                remainingSeconds = nextBreak * 60,
                activeWorkId = state.activeWorkId ?: -1L,
                activeWorkName = state.activeWorkName
            )
            _pomodoroState.update {
                it.copy(breakMinutes = nextBreak, secondsRemaining = nextBreak * 60)
            }
        } else {
            val nextFocus = (state.focusMinutes + deltaMinutes).coerceIn(1, 180)
            userProfileManager.savePomodoroState(
                isRunning = false,
                isBreak = false,
                focusMinutes = nextFocus,
                breakMinutes = state.breakMinutes,
                endTimeMillis = 0L,
                remainingSeconds = nextFocus * 60,
                activeWorkId = state.activeWorkId ?: -1L,
                activeWorkName = state.activeWorkName
            )
            _pomodoroState.update {
                it.copy(focusMinutes = nextFocus, secondsRemaining = nextFocus * 60)
            }
        }
    }

    fun logFocusSession(
        durationMinutes: Int,
        taskId: Long? = null,
        taskTitle: String = "",
        workStreamId: Long? = null,
        workStreamName: String = ""
    ) {
        if (durationMinutes <= 0) return
        viewModelScope.launch {
            focusSessionDao.insertSession(
                FocusSessionEntity(
                    durationMinutes = durationMinutes,
                    taskId = taskId,
                    taskTitle = taskTitle,
                    completedAt = System.currentTimeMillis(),
                    localEpochDay = LocalDayUtils.toLocalEpochDay(),
                    workStreamId = workStreamId,
                    workStreamName = workStreamName
                )
            )
        }
    }

    // ==================== TASK CRUD + EDIT + RECURRENCE + UNDO ====================

    fun createTask(
        title: String,
        description: String = "",
        category: String = "General",
        priority: TaskPriority = TaskPriority.MEDIUM,
        dueDate: Long? = null,
        subtaskTitles: List<String> = emptyList(),
        recurrence: TaskRecurrence = TaskRecurrence.NONE,
        reminderAt: Long? = null
    ) {
        viewModelScope.launch {
            val subtasks = subtaskTitles.map { subTitle ->
                SubTask(
                    id = UUID.randomUUID().toString(),
                    title = subTitle.trim(),
                    isCompleted = false
                )
            }
            val task = TaskEntity(
                title = title.trim(),
                description = description.trim(),
                category = category.trim().ifBlank { "General" },
                priority = priority,
                dueDate = dueDate,
                isCompleted = false,
                subtasks = subtasks,
                createdAt = System.currentTimeMillis(),
                recurrence = recurrence,
                reminderAt = reminderAt
            )
            val newId = taskDao.insertTask(task)
            if (reminderAt != null && reminderAt > System.currentTimeMillis()) {
                ReminderScheduler.scheduleTaskReminderAt(getApplication(), newId, reminderAt)
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun updateTask(
        existingTask: TaskEntity,
        title: String,
        description: String,
        category: String,
        priority: TaskPriority,
        dueDate: Long?,
        subtasks: List<SubTask>,
        recurrence: TaskRecurrence,
        reminderAt: Long? = existingTask.reminderAt
    ) {
        viewModelScope.launch {
            val updated = existingTask.copy(
                title = title.trim(),
                description = description.trim(),
                category = category.trim().ifBlank { "General" },
                priority = priority,
                dueDate = dueDate,
                subtasks = subtasks,
                recurrence = recurrence,
                reminderAt = reminderAt
            )
            taskDao.updateTask(updated)
            if (reminderAt != null && !updated.isCompleted && reminderAt > System.currentTimeMillis()) {
                ReminderScheduler.scheduleTaskReminderAt(getApplication(), updated.id, reminderAt)
            } else {
                ReminderScheduler.cancelTaskReminder(getApplication(), updated.id)
            }
            if (_zenActiveTask.value?.id == existingTask.id) {
                _zenActiveTask.value = updated
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            _snackbarEvents.tryEmit(SnackbarEvent("Task updated"))
        }
    }

    fun toggleTaskCompletion(task: TaskEntity) {
        viewModelScope.launch {
            val willBeCompleted = !task.isCompleted
            val updatedSubtasks = if (willBeCompleted) {
                task.subtasks.map { it.copy(isCompleted = true) }
            } else {
                task.subtasks
            }
            val updated = task.copy(
                isCompleted = willBeCompleted,
                completedAt = if (willBeCompleted) System.currentTimeMillis() else null,
                subtasks = updatedSubtasks
            )
            taskDao.updateTask(updated)

            if (willBeCompleted) {
                ReminderScheduler.cancelTaskReminder(getApplication(), task.id)
            } else if (task.reminderAt != null && task.reminderAt > System.currentTimeMillis()) {
                ReminderScheduler.scheduleTaskReminderAt(getApplication(), task.id, task.reminderAt)
            }

            var spawnedRecurringId: Long? = null
            if (willBeCompleted && task.recurrence != TaskRecurrence.NONE) {
                val nextDue = task.recurrence.nextDueDate(task.dueDate)
                val nextReminder = task.reminderAt?.let { oldRem ->
                    val delta = nextDue - (task.dueDate ?: nextDue)
                    if (delta > 0) oldRem + delta else task.recurrence.nextDueDate(oldRem)
                }
                val nextTask = task.copy(
                    id = 0,
                    dueDate = nextDue,
                    reminderAt = nextReminder,
                    isCompleted = false,
                    completedAt = null,
                    createdAt = System.currentTimeMillis(),
                    subtasks = task.subtasks.map { it.copy(isCompleted = false) }
                )
                spawnedRecurringId = taskDao.insertTask(nextTask)
                if (nextReminder != null && nextReminder > System.currentTimeMillis()) {
                    ReminderScheduler.scheduleTaskReminderAt(getApplication(), spawnedRecurringId, nextReminder)
                }
            }

            if (_zenActiveTask.value?.id == task.id) {
                _zenActiveTask.value = updated
            }
            if (_activeSwipedTaskId.value == task.id) {
                _activeSwipedTaskId.value = null
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())

            val msg = when {
                willBeCompleted && task.recurrence != TaskRecurrence.NONE ->
                    "Completed • Next ${task.recurrence.shortLabel.lowercase()} task scheduled"
                willBeCompleted -> "Task completed"
                else -> "Task reopened"
            }
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = msg,
                    actionLabel = "Undo",
                    onAction = {
                        taskDao.updateTask(task)
                        if (!task.isCompleted && task.reminderAt != null && task.reminderAt > System.currentTimeMillis()) {
                            ReminderScheduler.scheduleTaskReminderAt(getApplication(), task.id, task.reminderAt)
                        }
                        if (spawnedRecurringId != null) {
                            ReminderScheduler.cancelTaskReminder(getApplication(), spawnedRecurringId)
                            taskDao.deleteById(spawnedRecurringId)
                        }
                        MonoDoWidgetProvider.updateAllWidgets(getApplication())
                    }
                )
            )
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            taskDao.softDeleteTask(task.id, now)
            ReminderScheduler.cancelTaskReminder(getApplication(), task.id)
            if (_zenActiveTask.value?.id == task.id) {
                _zenActiveTask.value = null
            }
            if (_activeSwipedTaskId.value == task.id) {
                _activeSwipedTaskId.value = null
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = "Moved to Trash (kept 7 days in Settings)",
                    actionLabel = "Undo",
                    onAction = {
                        taskDao.restoreTask(task.id)
                        if (!task.isCompleted && task.reminderAt != null && task.reminderAt > System.currentTimeMillis()) {
                            ReminderScheduler.scheduleTaskReminderAt(getApplication(), task.id, task.reminderAt)
                        }
                        MonoDoWidgetProvider.updateAllWidgets(getApplication())
                    }
                )
            )
        }
    }

    fun purgeExpiredDeletedTasks() {
        viewModelScope.launch {
            taskDao.purgeExpiredDeletedTasks(TaskTrashRetention.cutoffMillis())
        }
    }

    fun restoreDeletedTask(task: TaskEntity) {
        viewModelScope.launch {
            taskDao.restoreTask(task.id)
            if (!task.isCompleted && task.reminderAt != null && task.reminderAt > System.currentTimeMillis()) {
                ReminderScheduler.scheduleTaskReminderAt(getApplication(), task.id, task.reminderAt)
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            _snackbarEvents.tryEmit(SnackbarEvent("Restored \"${task.title}\""))
        }
    }

    fun restoreAllDeletedTasks() {
        viewModelScope.launch {
            val trashed = taskDao.getDeletedTasksSync()
                .filter { TaskTrashRetention.isWithinRetention(it.deletedAt) }
            if (trashed.isEmpty()) return@launch
            taskDao.restoreAllDeletedTasks()
            val now = System.currentTimeMillis()
            trashed.forEach { task ->
                if (!task.isCompleted && task.reminderAt != null && task.reminderAt > now) {
                    ReminderScheduler.scheduleTaskReminderAt(getApplication(), task.id, task.reminderAt)
                }
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            _snackbarEvents.tryEmit(
                SnackbarEvent("Restored ${trashed.size} ${if (trashed.size == 1) "task" else "tasks"}")
            )
        }
    }

    fun permanentlyDeleteTask(task: TaskEntity) {
        viewModelScope.launch {
            taskDao.deleteTask(task)
            ReminderScheduler.cancelTaskReminder(getApplication(), task.id)
            _snackbarEvents.tryEmit(SnackbarEvent("Permanently deleted \"${task.title}\""))
        }
    }

    fun emptyDeletedTasksTrash() {
        viewModelScope.launch {
            val count = recentlyDeletedTasks.value.size
            taskDao.emptyDeletedTasks()
            if (count > 0) {
                _snackbarEvents.tryEmit(SnackbarEvent("Emptied Trash ($count removed)"))
            }
        }
    }

    fun rescheduleTask(task: TaskEntity, newDueDate: Long?) {
        viewModelScope.launch {
            val updated = task.copy(dueDate = newDueDate)
            taskDao.updateTask(updated)
            if (_zenActiveTask.value?.id == task.id) {
                _zenActiveTask.value = updated
            }
            _activeSwipedTaskId.value = null
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun deleteCustomCategory(name: String) {
        viewModelScope.launch {
            customCategoryDao.deleteCategoryByName(name)
            if (_selectedCategory.value.equals(name, ignoreCase = true)) {
                _selectedCategory.value = "All"
            }
        }
    }

    fun toggleSubtask(taskId: Long, subtaskId: String) {
        viewModelScope.launch {
            val task = taskDao.getTaskById(taskId) ?: return@launch
            val updatedSubtasks = task.subtasks.map { sub ->
                if (sub.id == subtaskId) sub.copy(isCompleted = !sub.isCompleted) else sub
            }
            val allCompleted = updatedSubtasks.isNotEmpty() && updatedSubtasks.all { it.isCompleted }
            val updated = task.copy(
                subtasks = updatedSubtasks,
                isCompleted = if (allCompleted) true else task.isCompleted,
                completedAt = if (allCompleted && !task.isCompleted) System.currentTimeMillis() else task.completedAt
            )
            taskDao.updateTask(updated)
            if (_zenActiveTask.value?.id == taskId) {
                _zenActiveTask.value = updated
            }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun addSubtask(taskId: Long, title: String) {
        viewModelScope.launch {
            val task = taskDao.getTaskById(taskId) ?: return@launch
            val newSub = SubTask(
                id = UUID.randomUUID().toString(),
                title = title.trim(),
                isCompleted = false
            )
            val updatedSubtasks = task.subtasks + newSub
            val updated = task.copy(
                subtasks = updatedSubtasks,
                isCompleted = false,
                completedAt = null
            )
            taskDao.updateTask(updated)
            if (_zenActiveTask.value?.id == taskId) {
                _zenActiveTask.value = updated
            }
        }
    }

    fun deleteSubtask(taskId: Long, subtaskId: String) {
        viewModelScope.launch {
            val task = taskDao.getTaskById(taskId) ?: return@launch
            val updatedSubtasks = task.subtasks.filter { it.id != subtaskId }
            val updated = task.copy(subtasks = updatedSubtasks)
            taskDao.updateTask(updated)
            if (_zenActiveTask.value?.id == taskId) {
                _zenActiveTask.value = updated
            }
        }
    }

    fun clearCompletedTasks() {
        viewModelScope.launch {
            val completed = allTasks.value.filter { it.isCompleted }
            val now = System.currentTimeMillis()
            completed.forEach { taskDao.softDeleteTask(it.id, now) }
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            if (completed.isNotEmpty()) {
                _snackbarEvents.tryEmit(
                    SnackbarEvent("Moved ${completed.size} completed ${if (completed.size == 1) "task" else "tasks"} to Trash (7 days)")
                )
            }
        }
    }

    // ==================== HABITS CRUD + STREAKS ====================

    fun addHabit(title: String, colorHex: String) {
        val clean = title.trim()
        if (clean.isNotBlank()) {
            viewModelScope.launch {
                habitDao.insertHabit(
                    HabitEntity(title = clean, colorHex = colorHex)
                )
            }
        }
    }

    fun updateHabit(habit: HabitEntity, newTitle: String, newColorHex: String) {
        val clean = newTitle.trim()
        if (clean.isNotBlank()) {
            viewModelScope.launch {
                habitDao.updateHabit(habit.copy(title = clean, colorHex = newColorHex))
            }
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            val existingHabit = allHabits.value.find { it.id == habitId }
            val existingLogs = habitLogs.value.filter { it.habitId == habitId }
            habitDao.deleteHabitById(habitId)
            habitDao.deleteLogsForHabit(habitId)
            if (existingHabit != null) {
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = "Habit \"${existingHabit.title}\" deleted",
                        actionLabel = "Undo",
                        onAction = {
                            habitDao.insertHabit(existingHabit)
                            existingLogs.forEach { habitDao.insertOrUpdateLog(it) }
                        }
                    )
                )
            }
        }
    }

    fun toggleHabitDay(habitId: Long, localEpochDay: Long) {
        viewModelScope.launch {
            val existing = habitDao.getLog(habitId, localEpochDay)
            if (existing != null) {
                habitDao.deleteLog(habitId, localEpochDay)
            } else {
                habitDao.insertOrUpdateLog(
                    HabitLogEntity(habitId = habitId, dateEpochDay = localEpochDay, isCompleted = true)
                )
            }
        }
    }

    /**
     * Returns (currentStreak, bestStreak) for a habit using timezone-safe local epoch days.
     */
    fun calculateHabitStreaks(habitId: Long, logs: List<HabitLogEntity> = habitLogs.value): Pair<Int, Int> {
        val days = logs
            .filter { it.habitId == habitId && it.isCompleted }
            .map { it.dateEpochDay }
            .distinct()
            .sorted()
        if (days.isEmpty()) return 0 to 0

        val daySet = days.toHashSet()
        val today = LocalDayUtils.toLocalEpochDay()

        // Current streak: count backwards from today (or yesterday if not yet checked today)
        var current = 0
        var cursor = if (daySet.contains(today)) today else today - 1L
        while (daySet.contains(cursor)) {
            current++
            cursor -= 1L
        }

        // Best streak: longest consecutive run
        var best = 1
        var run = 1
        for (i in 1 until days.size) {
            if (days[i] == days[i - 1] + 1L) {
                run++
                if (run > best) best = run
            } else {
                run = 1
            }
        }
        return current to maxOf(best, current)
    }

    // ==================== NOTES CRUD + NOTE-TO-TASK ====================

    fun createNote(
        title: String,
        content: String,
        category: String = "General",
        isPinned: Boolean = false,
        links: List<NoteLink> = emptyList()
    ) {
        viewModelScope.launch {
            val note = NoteEntity(
                title = title.trim(),
                content = content.trim(),
                category = category.trim().ifBlank { "General" },
                isPinned = isPinned,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                links = links
            )
            noteDao.insertNote(note)
        }
    }

    fun updateNote(note: NoteEntity) {
        viewModelScope.launch {
            noteDao.updateNote(note.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    fun togglePinNote(note: NoteEntity) {
        viewModelScope.launch {
            noteDao.updateNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch {
            noteDao.deleteNote(note)
            _snackbarEvents.tryEmit(
                SnackbarEvent(
                    message = "Note deleted",
                    actionLabel = "Undo",
                    onAction = { noteDao.insertNote(note) }
                )
            )
        }
    }

    fun convertNoteToTask(note: NoteEntity) {
        viewModelScope.launch {
            val title = note.title.trim().ifBlank {
                note.content.trim().lineSequence().firstOrNull()?.take(60) ?: "Note Action"
            }
            val desc = if (note.title.isNotBlank()) note.content.trim() else ""
            val task = TaskEntity(
                title = title,
                description = desc,
                category = note.category.ifBlank { "General" },
                priority = TaskPriority.MEDIUM,
                dueDate = QuickDateCalculator.getDeadlineTimestamp(QuickDeadlinePreset.TODAY),
                isCompleted = false,
                createdAt = System.currentTimeMillis()
            )
            taskDao.insertTask(task)
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
            _snackbarEvents.tryEmit(SnackbarEvent("Added \"$title\" to Tasks"))
        }
    }

    // ==================== PROFILE & RESET ====================

    fun refreshProfile() {
        _userProfile.value = userProfileManager.getProfile()
    }

    fun saveUserProfile(
        name: String,
        workspaceTitle: String = "MonoDo",
        birthDate: String = "",
        birthTimestamp: Long = 0L,
        reminderHour: Int = 9,
        reminderMinute: Int = 0
    ) {
        userProfileManager.saveProfile(
            userName = name,
            workspaceTitle = workspaceTitle,
            birthDate = birthDate,
            birthTimestamp = birthTimestamp,
            reminderHour = reminderHour,
            reminderMinute = reminderMinute
        )
        refreshProfile()
    }

    fun resetAllData() {
        viewModelScope.launch {
            pomodoroJob?.cancel()
            pomodoroJob = null
            _pomodoroState.value = PomodoroUiState()
            ReminderScheduler.cancelPomodoroFinishAlarm(getApplication())
            NotificationHelper.cancelPomodoroOngoingNotification(getApplication())
            NotificationHelper.cancelPinnedTodayNotification(getApplication())
            taskDao.deleteAllTasks()
            noteDao.deleteAllNotes()
            habitDao.deleteAllHabits()
            habitDao.deleteAllHabitLogs()
            customCategoryDao.deleteAllCategories()
            allBirthdays.value.forEach { b ->
                ReminderScheduler.cancelBirthdayReminders(getApplication(), b.id)
            }
            birthdayDao.deleteAllBirthdays()
            routineTemplateDao.deleteAllTemplates()
            focusSessionDao.deleteAllSessions()
            workStreamDao.deleteAllWorkStreams()
            userProfileManager.resetProfile()
            stopVoiceDictation()
            aiGenerateJob?.cancel()
            aiConfigManager.clearAll()
            _aiSettings.value = aiConfigManager.loadSettings()
            _fetchedModelsByProvider.value = emptyMap()
            _aiConnectionStatus.value = null
            _aiGenerationState.value = AiTaskGenerationState.Idle
            _aiPromptText.value = ""
            _themeMode.value = AppThemeMode.LIGHT_PAPER
            _isAppLockEnabled.value = false
            _hasCustomPin.value = false
            _defaultBirthdayWishTemplate.value = userProfileManager.getDefaultBirthdayWishTemplate()
            _isPinnedTodayEnabled.value = false
            _dismissedSelfBirthdayYear.value = -1
            ReminderScheduler.cancelDailyReminder(getApplication())
            refreshProfile()
            MonoDoWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    // ==================== OFFLINE JSON BACKUP & RESTORE ====================

    fun exportJsonBackup(): String {
        val root = JSONObject()
        root.put("app", "MonoDo")
        root.put("version", 8)
        root.put("themeMode", _themeMode.value.name)
        root.put("defaultBirthdayWishTemplate", _defaultBirthdayWishTemplate.value)
        root.put("timestamp", System.currentTimeMillis())
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))

        val tasksArray = JSONArray()
        allTasks.value.forEach { t ->
            val tObj = JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("description", t.description)
                put("category", t.category)
                put("priority", t.priority.name)
                put("recurrence", t.recurrence.name)
                if (t.dueDate != null) put("dueDate", t.dueDate)
                if (t.reminderAt != null) put("reminderAt", t.reminderAt)
                put("isCompleted", t.isCompleted)
                put("createdAt", t.createdAt)
                if (t.completedAt != null) put("completedAt", t.completedAt)

                val subArray = JSONArray()
                t.subtasks.forEach { s ->
                    subArray.put(JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("isCompleted", s.isCompleted)
                    })
                }
                put("subtasks", subArray)
            }
            tasksArray.put(tObj)
        }
        root.put("tasks", tasksArray)

        val notesArray = JSONArray()
        allNotes.value.forEach { n ->
            notesArray.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("content", n.content)
                put("category", n.category)
                put("isPinned", n.isPinned)
                put("createdAt", n.createdAt)
                put("updatedAt", n.updatedAt)
                val linksArr = JSONArray()
                n.links.forEach { lnk ->
                    linksArr.put(JSONObject().apply {
                        put("id", lnk.id)
                        put("label", lnk.label)
                        put("url", lnk.url)
                    })
                }
                put("links", linksArr)
            })
        }
        root.put("notes", notesArray)

        val habitsArray = JSONArray()
        allHabits.value.forEach { h ->
            habitsArray.put(JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("frequency", h.frequency)
                put("colorHex", h.colorHex)
                put("createdAt", h.createdAt)
            })
        }
        root.put("habits", habitsArray)

        val habitLogsArray = JSONArray()
        habitLogs.value.forEach { l ->
            habitLogsArray.put(JSONObject().apply {
                put("habitId", l.habitId)
                put("dateEpochDay", l.dateEpochDay)
                put("isCompleted", l.isCompleted)
                put("completedAt", l.completedAt)
            })
        }
        root.put("habitLogs", habitLogsArray)

        val categoriesArray = JSONArray()
        customCategoriesFromDb.value.forEach { c ->
            categoriesArray.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("colorHex", c.colorHex)
                put("createdAt", c.createdAt)
            })
        }
        root.put("customCategories", categoriesArray)

        val workStreamsArray = JSONArray()
        allWorkStreams.value.forEach { ws ->
            workStreamsArray.put(JSONObject().apply {
                put("id", ws.id)
                put("name", ws.name)
                put("colorHex", ws.colorHex)
                put("defaultBlockMinutes", ws.defaultBlockMinutes)
                put("createdAt", ws.createdAt)
            })
        }
        root.put("workStreams", workStreamsArray)

        val focusArray = JSONArray()
        focusSessions.value.forEach { f ->
            focusArray.put(JSONObject().apply {
                put("id", f.id)
                put("durationMinutes", f.durationMinutes)
                if (f.taskId != null) put("taskId", f.taskId)
                put("taskTitle", f.taskTitle)
                put("completedAt", f.completedAt)
                put("localEpochDay", f.localEpochDay)
                if (f.workStreamId != null) put("workStreamId", f.workStreamId)
                put("workStreamName", f.workStreamName)
            })
        }
        root.put("focusSessions", focusArray)

        val birthdaysArray = JSONArray()
        allBirthdays.value.forEach { b ->
            birthdaysArray.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("month", b.month)
                put("day", b.day)
                if (b.birthYear != null) put("birthYear", b.birthYear)
                put("relationship", b.relationship)
                put("note", b.note)
                put("hoursBeforeMidnight", b.hoursBeforeMidnight)
                put("notifyAtMidnight", b.notifyAtMidnight)
                put("createdAt", b.createdAt)
                put("customWishMessage", b.customWishMessage)
                if (b.eveReminderHour != null) put("eveReminderHour", b.eveReminderHour)
                if (b.eveReminderMinute != null) put("eveReminderMinute", b.eveReminderMinute)
            })
        }
        root.put("birthdays", birthdaysArray)

        val templatesArray = JSONArray()
        allTemplates.value.forEach { tpl ->
            templatesArray.put(JSONObject().apply {
                put("id", tpl.id)
                put("title", tpl.title)
                put("category", tpl.category)
                put("priority", tpl.priority.name)
                val subs = JSONArray()
                tpl.subtaskTitles.forEach { subs.put(it) }
                put("subtaskTitles", subs)
                put("createdAt", tpl.createdAt)
            })
        }
        root.put("routineTemplates", templatesArray)

        return root.toString(2)
    }

    fun saveBackupToInternalStorage(): String {
        val json = exportJsonBackup()
        val file = java.io.File(getApplication<Application>().filesDir, "monodo_backup_latest.json")
        file.writeText(json)
        return file.absolutePath
    }

    fun hasInternalBackupFile(): Boolean {
        val file = java.io.File(getApplication<Application>().filesDir, "monodo_backup_latest.json")
        return file.exists() && file.length() > 0
    }

    fun restoreFromInternalStorage(): Boolean {
        val file = java.io.File(getApplication<Application>().filesDir, "monodo_backup_latest.json")
        if (!file.exists()) return false
        return importJsonBackup(file.readText())
    }

    fun importJsonBackup(jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)

            root.optString("themeMode", "").takeIf { it.isNotBlank() }?.let { rawTheme ->
                runCatching { AppThemeMode.valueOf(rawTheme) }.getOrNull()?.let { setThemeMode(it) }
            }
            root.optString("defaultBirthdayWishTemplate", "").takeIf { it.isNotBlank() }?.let { tpl ->
                userProfileManager.setDefaultBirthdayWishTemplate(tpl)
                _defaultBirthdayWishTemplate.value = userProfileManager.getDefaultBirthdayWishTemplate()
            }

            viewModelScope.launch {
                val categoriesArray = root.optJSONArray("customCategories")
                if (categoriesArray != null) {
                    for (i in 0 until categoriesArray.length()) {
                        val cObj = categoriesArray.getJSONObject(i)
                        val name = cObj.optString("name", "")
                        val colorHex = cObj.optString("colorHex", "#2563EB")
                        if (name.isNotBlank()) {
                            CategoryTheme.registerCustomStyle(name, colorHex)
                            customCategoryDao.insertCategory(
                                CustomCategoryEntity(
                                    id = cObj.optLong("id", 0L),
                                    name = name,
                                    colorHex = colorHex,
                                    createdAt = cObj.optLong("createdAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                }

                val tasksArray = root.optJSONArray("tasks")
                if (tasksArray != null) {
                    for (i in 0 until tasksArray.length()) {
                        val tObj = tasksArray.getJSONObject(i)
                        val subtasksList = mutableListOf<SubTask>()
                        val subArray = tObj.optJSONArray("subtasks")
                        if (subArray != null) {
                            for (j in 0 until subArray.length()) {
                                val sObj = subArray.getJSONObject(j)
                                subtasksList.add(
                                    SubTask(
                                        id = sObj.optString("id", UUID.randomUUID().toString()),
                                        title = sObj.optString("title", ""),
                                        isCompleted = sObj.optBoolean("isCompleted", false)
                                    )
                                )
                            }
                        }

                        val priority = runCatching {
                            TaskPriority.valueOf(tObj.optString("priority", "MEDIUM"))
                        }.getOrDefault(TaskPriority.MEDIUM)

                        val recurrence = runCatching {
                            TaskRecurrence.valueOf(tObj.optString("recurrence", "NONE"))
                        }.getOrDefault(TaskRecurrence.NONE)

                        val task = TaskEntity(
                            id = tObj.optLong("id", 0L),
                            title = tObj.optString("title", "Imported Task"),
                            description = tObj.optString("description", ""),
                            category = tObj.optString("category", "General"),
                            priority = priority,
                            dueDate = if (tObj.has("dueDate") && !tObj.isNull("dueDate")) tObj.getLong("dueDate") else null,
                            isCompleted = tObj.optBoolean("isCompleted", false),
                            subtasks = subtasksList,
                            createdAt = tObj.optLong("createdAt", System.currentTimeMillis()),
                            completedAt = if (tObj.has("completedAt") && !tObj.isNull("completedAt")) tObj.getLong("completedAt") else null,
                            recurrence = recurrence,
                            reminderAt = if (tObj.has("reminderAt") && !tObj.isNull("reminderAt")) tObj.getLong("reminderAt") else null
                        )
                        val insertedId = taskDao.insertTask(task)
                        if (!task.isCompleted && task.reminderAt != null && task.reminderAt > System.currentTimeMillis()) {
                            ReminderScheduler.scheduleTaskReminderAt(getApplication(), insertedId, task.reminderAt)
                        }
                    }
                }

                val notesArray = root.optJSONArray("notes")
                if (notesArray != null) {
                    for (i in 0 until notesArray.length()) {
                        val nObj = notesArray.getJSONObject(i)
                        val linksList = mutableListOf<NoteLink>()
                        val linksArr = nObj.optJSONArray("links")
                        if (linksArr != null) {
                            for (j in 0 until linksArr.length()) {
                                val lObj = linksArr.getJSONObject(j)
                                val safeUrl = NoteLinkValidator.normalizeAndValidate(lObj.optString("url", ""))
                                if (safeUrl != null) {
                                    linksList.add(
                                        NoteLink(
                                            id = lObj.optString("id", UUID.randomUUID().toString()),
                                            label = lObj.optString("label", "").trim(),
                                            url = safeUrl
                                        )
                                    )
                                }
                            }
                        }
                        noteDao.insertNote(
                            NoteEntity(
                                id = nObj.optLong("id", 0L),
                                title = nObj.optString("title", "Imported Note"),
                                content = nObj.optString("content", ""),
                                category = nObj.optString("category", "General"),
                                isPinned = nObj.optBoolean("isPinned", false),
                                createdAt = nObj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = nObj.optLong("updatedAt", System.currentTimeMillis()),
                                links = linksList
                            )
                        )
                    }
                }

                val habitsArray = root.optJSONArray("habits")
                if (habitsArray != null) {
                    for (i in 0 until habitsArray.length()) {
                        val hObj = habitsArray.getJSONObject(i)
                        habitDao.insertHabit(
                            HabitEntity(
                                id = hObj.optLong("id", 0L),
                                title = hObj.optString("title", "Imported Habit"),
                                frequency = hObj.optString("frequency", "DAILY"),
                                colorHex = hObj.optString("colorHex", "#2563EB"),
                                createdAt = hObj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val habitLogsArray = root.optJSONArray("habitLogs")
                if (habitLogsArray != null) {
                    for (i in 0 until habitLogsArray.length()) {
                        val lObj = habitLogsArray.getJSONObject(i)
                        habitDao.insertOrUpdateLog(
                            HabitLogEntity(
                                habitId = lObj.optLong("habitId", 0L),
                                dateEpochDay = lObj.optLong("dateEpochDay", 0L),
                                isCompleted = lObj.optBoolean("isCompleted", true),
                                completedAt = lObj.optLong("completedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                val workStreamsArray = root.optJSONArray("workStreams")
                if (workStreamsArray != null) {
                    for (i in 0 until workStreamsArray.length()) {
                        val wObj = workStreamsArray.getJSONObject(i)
                        val name = wObj.optString("name", "").trim()
                        if (name.isNotBlank()) {
                            workStreamDao.insertWorkStream(
                                WorkStreamEntity(
                                    id = wObj.optLong("id", 0L),
                                    name = name,
                                    colorHex = wObj.optString("colorHex", "#2563EB"),
                                    defaultBlockMinutes = wObj.optInt("defaultBlockMinutes", 25).coerceIn(1, 180),
                                    createdAt = wObj.optLong("createdAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                }

                val focusArray = root.optJSONArray("focusSessions")
                if (focusArray != null) {
                    for (i in 0 until focusArray.length()) {
                        val fObj = focusArray.getJSONObject(i)
                        focusSessionDao.insertSession(
                            FocusSessionEntity(
                                id = fObj.optLong("id", 0L),
                                durationMinutes = fObj.optInt("durationMinutes", 25),
                                taskId = if (fObj.has("taskId") && !fObj.isNull("taskId")) fObj.getLong("taskId") else null,
                                taskTitle = fObj.optString("taskTitle", ""),
                                completedAt = fObj.optLong("completedAt", System.currentTimeMillis()),
                                localEpochDay = fObj.optLong("localEpochDay", LocalDayUtils.toLocalEpochDay()),
                                workStreamId = if (fObj.has("workStreamId") && !fObj.isNull("workStreamId")) fObj.getLong("workStreamId") else null,
                                workStreamName = fObj.optString("workStreamName", "")
                            )
                        )
                    }
                }

                val birthdaysArray = root.optJSONArray("birthdays")
                if (birthdaysArray != null) {
                    for (i in 0 until birthdaysArray.length()) {
                        val bObj = birthdaysArray.getJSONObject(i)
                        val entity = BirthdayEntity(
                            id = bObj.optLong("id", 0L),
                            name = bObj.optString("name", "Friend"),
                            month = bObj.optInt("month", 1).coerceIn(1, 12),
                            day = bObj.optInt("day", 1).coerceIn(1, 31),
                            birthYear = if (bObj.has("birthYear") && !bObj.isNull("birthYear")) bObj.getInt("birthYear") else null,
                            relationship = bObj.optString("relationship", "Friends"),
                            note = bObj.optString("note", ""),
                            hoursBeforeMidnight = bObj.optInt("hoursBeforeMidnight", 3).coerceIn(1, 48),
                            notifyAtMidnight = bObj.optBoolean("notifyAtMidnight", true),
                            createdAt = bObj.optLong("createdAt", System.currentTimeMillis()),
                            customWishMessage = bObj.optString("customWishMessage", ""),
                            eveReminderHour = if (bObj.has("eveReminderHour") && !bObj.isNull("eveReminderHour")) bObj.getInt("eveReminderHour").coerceIn(0, 23) else null,
                            eveReminderMinute = if (bObj.has("eveReminderMinute") && !bObj.isNull("eveReminderMinute")) bObj.getInt("eveReminderMinute").coerceIn(0, 59) else null
                        )
                        val insertedId = birthdayDao.insertBirthday(entity)
                        ReminderScheduler.scheduleBirthdayReminders(getApplication(), entity.copy(id = insertedId))
                    }
                }

                val templatesArray = root.optJSONArray("routineTemplates")
                if (templatesArray != null) {
                    for (i in 0 until templatesArray.length()) {
                        val tplObj = templatesArray.getJSONObject(i)
                        val subs = mutableListOf<String>()
                        val subArr = tplObj.optJSONArray("subtaskTitles")
                        if (subArr != null) {
                            for (j in 0 until subArr.length()) {
                                val s = subArr.optString(j, "")
                                if (s.isNotBlank()) subs.add(s)
                            }
                        }
                        val priority = runCatching {
                            TaskPriority.valueOf(tplObj.optString("priority", "MEDIUM"))
                        }.getOrDefault(TaskPriority.MEDIUM)
                        routineTemplateDao.insertTemplate(
                            RoutineTemplateEntity(
                                id = tplObj.optLong("id", 0L),
                                title = tplObj.optString("title", "Routine"),
                                category = tplObj.optString("category", "Personal"),
                                priority = priority,
                                subtaskTitles = subs,
                                createdAt = tplObj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                }

                MonoDoWidgetProvider.updateAllWidgets(getApplication())
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    // ==================== ANALYTICS ====================

    fun getCompletionStatsForLast7Days(): List<Pair<String, Int>> {
        val tasks = allTasks.value
        val result = mutableListOf<Pair<String, Int>>()
        val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

        for (i in 6 downTo 0) {
            val dayCal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -i)
            }
            val targetLocalDay = LocalDayUtils.toLocalEpochDay(dayCal.timeInMillis)
            val completedOnDay = tasks.count {
                it.isCompleted && it.completedAt != null &&
                        LocalDayUtils.toLocalEpochDay(it.completedAt) == targetLocalDay
            }
            val dayLabel = days[dayCal.get(Calendar.DAY_OF_WEEK) - 1]
            result.add(dayLabel to completedOnDay)
        }
        return result
    }

    fun calculateStreakDays(): Int {
        val tasks = allTasks.value
        val completedDays = tasks
            .filter { it.isCompleted && it.completedAt != null }
            .map { LocalDayUtils.toLocalEpochDay(it.completedAt!!) }
            .toHashSet()
        if (completedDays.isEmpty()) return 0

        var streak = 0
        val today = LocalDayUtils.toLocalEpochDay()
        var cursor = if (completedDays.contains(today)) today else today - 1L
        while (completedDays.contains(cursor)) {
            streak++
            cursor -= 1L
        }
        return streak
    }

    fun getTodayFocusMinutes(sessions: List<FocusSessionEntity> = focusSessions.value): Int {
        val today = LocalDayUtils.toLocalEpochDay()
        return sessions.filter { it.localEpochDay == today }.sumOf { it.durationMinutes }
    }

    fun getWeeklyFocusMinutes(sessions: List<FocusSessionEntity> = focusSessions.value): Int {
        val cutoff = LocalDayUtils.toLocalEpochDay() - 6L
        return sessions.filter { it.localEpochDay >= cutoff }.sumOf { it.durationMinutes }
    }

    // ==================== IN-APP GITHUB RELEASE UPDATER ====================

    fun checkForAppUpdates(userInitiated: Boolean) {
        val currentState = _appUpdateState.value
        if (currentState is AppUpdateState.Downloading || currentState is AppUpdateState.Checking) {
            if (userInitiated) _isUpdateSheetVisible.value = true
            return
        }
        if (currentState is AppUpdateState.ReadyToInstall && !userInitiated) {
            return
        }

        val now = System.currentTimeMillis()
        val sixHoursMillis = 6L * 60L * 60L * 1000L
        if (!userInitiated) {
            val lastCheck = userProfileManager.getLastUpdateCheckMillis()
            if (lastCheck > 0L && (now - lastCheck) < sixHoursMillis) return
            if (!AppUpdateManager.isOnline(getApplication())) return
        }

        if (userInitiated && !AppUpdateManager.isOnline(getApplication())) {
            _appUpdateState.value = AppUpdateState.Error(
                message = "You're offline. Connect to the internet to check GitHub for MonoDo updates."
            )
            _isUpdateSheetVisible.value = true
            return
        }

        viewModelScope.launch {
            if (userInitiated) {
                _appUpdateState.value = AppUpdateState.Checking
                _isUpdateSheetVisible.value = true
            }
            val installedTag = AppUpdateManager.getCurrentInstalledTag()
            val result = AppUpdateManager.fetchLatestRelease()
            result.fold(
                onSuccess = { release ->
                    userProfileManager.setLastUpdateCheckMillis(System.currentTimeMillis())
                    if (VersionComparator.isRemoteNewer(release.tagName, installedTag)) {
                        _appUpdateState.value = AppUpdateState.UpdateAvailable(
                            release = release,
                            currentVersion = installedTag
                        )
                    } else {
                        _appUpdateState.value = AppUpdateState.UpToDate(
                            currentVersion = installedTag,
                            checkedAtMillis = System.currentTimeMillis()
                        )
                    }
                },
                onFailure = { err ->
                    if (userInitiated) {
                        _appUpdateState.value = AppUpdateState.Error(
                            message = err.localizedMessage ?: "Couldn't reach GitHub right now."
                        )
                    }
                }
            )
        }
    }

    fun startUpdateDownload(releaseOverride: GitHubReleaseInfo? = null) {
        val release = releaseOverride ?: when (val state = _appUpdateState.value) {
            is AppUpdateState.UpdateAvailable -> state.release
            is AppUpdateState.Error -> state.release
            is AppUpdateState.ReadyToInstall -> state.release
            else -> null
        } ?: return

        if (!AppUpdateManager.isOnline(getApplication())) {
            _appUpdateState.value = AppUpdateState.Error(
                message = "No internet connection. Connect to Wi-Fi or mobile data and try again.",
                release = release
            )
            return
        }

        updateDownloadJob?.cancel()
        AppUpdateManager.cancelActiveDownload()

        _isUpdateSheetVisible.value = true
        _appUpdateState.value = AppUpdateState.Downloading(
            release = release,
            progressPercent = 0,
            downloadedBytes = 0L,
            totalBytes = release.apkSizeBytes
        )

        updateDownloadJob = viewModelScope.launch {
            val result = AppUpdateManager.downloadApkWithProgress(
                context = getApplication(),
                release = release,
                onProgress = { percent, downloaded, total ->
                    _appUpdateState.value = AppUpdateState.Downloading(
                        release = release,
                        progressPercent = percent,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }
            )

            result.fold(
                onSuccess = { downloaded ->
                    _appUpdateState.value = AppUpdateState.ReadyToInstall(
                        release = release,
                        cacheFilePath = downloaded.cacheFilePath,
                        savedInDownloadsName = downloaded.savedInDownloadsName,
                        savedInDownloadsSuccess = downloaded.savedInDownloadsSuccess
                    )
                },
                onFailure = { err ->
                    if (err is kotlinx.coroutines.CancellationException) {
                        _appUpdateState.value = AppUpdateState.UpdateAvailable(
                            release = release,
                            currentVersion = AppUpdateManager.getCurrentInstalledTag()
                        )
                    } else {
                        _appUpdateState.value = AppUpdateState.Error(
                            message = err.localizedMessage ?: "Download interrupted. Please retry.",
                            release = release
                        )
                    }
                }
            )
        }
    }

    fun cancelUpdateDownload() {
        val current = _appUpdateState.value
        val release = (current as? AppUpdateState.Downloading)?.release
        AppUpdateManager.cancelActiveDownload()
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        if (release != null) {
            _appUpdateState.value = AppUpdateState.UpdateAvailable(
                release = release,
                currentVersion = AppUpdateManager.getCurrentInstalledTag()
            )
        }
    }

    fun openUpdateSheet() {
        _isUpdateSheetVisible.value = true
    }

    fun closeUpdateSheet() {
        _isUpdateSheetVisible.value = false
    }

    fun dismissUpdateBanner(tag: String) {
        userProfileManager.setDismissedUpdateTag(tag)
        _dismissedUpdateTag.value = tag
    }

    // ==================== BYOK AI ASSISTANT & DEEPGRAM VOICE ====================

    fun saveAiProviderConfig(
        provider: AiProviderType,
        apiKey: String,
        modelId: String,
        baseUrl: String = ""
    ) {
        val updated = aiConfigManager.saveProviderConfig(
            provider = provider,
            apiKey = apiKey,
            modelId = modelId,
            baseUrl = baseUrl,
            activateIfFirstReady = true
        )
        _aiSettings.value = updated
        val isNowActive = updated.activeProvider == provider
        val msg = if (isNowActive) {
            "${provider.displayName} saved & active"
        } else {
            "${provider.displayName} configuration saved"
        }
        _aiConnectionStatus.value = true to msg
        _snackbarEvents.tryEmit(SnackbarEvent(msg))
    }

    fun setActiveAiProvider(provider: AiProviderType) {
        val updated = aiConfigManager.setActiveProvider(provider)
        _aiSettings.value = updated
        val msg = "${provider.displayName} is now your active AI provider"
        _aiConnectionStatus.value = true to msg
        _snackbarEvents.tryEmit(SnackbarEvent(msg))
    }

    fun saveDeepgramConfig(
        apiKey: String,
        languageCode: String
    ) {
        val updated = aiConfigManager.saveDeepgramConfig(
            apiKey = apiKey,
            languageCode = languageCode
        )
        _aiSettings.value = updated
        val msg = "Deepgram voice settings saved"
        _aiConnectionStatus.value = true to msg
        _snackbarEvents.tryEmit(SnackbarEvent(msg))
    }

    fun testDeepgramConnection(draftApiKey: String) {
        if (!AppUpdateManager.isOnline(getApplication())) {
            _aiConnectionStatus.value = false to "You're offline. Connect to the internet to test Deepgram."
            return
        }
        viewModelScope.launch {
            _isFetchingModels.value = true
            _aiConnectionStatus.value = null
            val result = deepgramClient.testConnection(draftApiKey)
            _isFetchingModels.value = false
            result.fold(
                onSuccess = { message ->
                    _aiConnectionStatus.value = true to message
                },
                onFailure = { err ->
                    _aiConnectionStatus.value = false to (err.message ?: "Deepgram connection test failed.")
                }
            )
        }
    }

    fun clearAiConnectionStatus() {
        _aiConnectionStatus.value = null
    }

    fun fetchModelsForProvider(
        provider: AiProviderType,
        draftApiKey: String,
        draftBaseUrl: String = ""
    ) {
        if (!AppUpdateManager.isOnline(getApplication())) {
            _aiConnectionStatus.value = false to "You're offline. Connect to the internet to fetch models."
            return
        }
        viewModelScope.launch {
            _isFetchingModels.value = true
            _aiConnectionStatus.value = null
            val draftConfig = ProviderCredentialConfig(
                apiKey = draftApiKey.trim(),
                modelId = _aiSettings.value.configFor(provider).modelId,
                baseUrl = draftBaseUrl.trim()
            )
            val result = aiProviderClient.fetchModels(provider, draftConfig)
            _isFetchingModels.value = false
            result.fold(
                onSuccess = { models ->
                    _fetchedModelsByProvider.update { it + (provider to models) }
                    _aiConnectionStatus.value = true to "Fetched ${models.size} models from ${provider.displayName}"
                },
                onFailure = { err ->
                    _aiConnectionStatus.value = false to (err.message ?: "Failed to fetch models from ${provider.displayName}")
                }
            )
        }
    }

    fun testAiProviderConnection(
        provider: AiProviderType,
        draftApiKey: String,
        draftModelId: String,
        draftBaseUrl: String = ""
    ) {
        if (!AppUpdateManager.isOnline(getApplication())) {
            _aiConnectionStatus.value = false to "You're offline. Connect to the internet to test connection."
            return
        }
        viewModelScope.launch {
            _isFetchingModels.value = true
            _aiConnectionStatus.value = null
            val draftConfig = ProviderCredentialConfig(
                apiKey = draftApiKey.trim(),
                modelId = draftModelId.trim(),
                baseUrl = draftBaseUrl.trim()
            )
            val result = aiProviderClient.testConnection(provider, draftConfig)
            _isFetchingModels.value = false
            result.fold(
                onSuccess = { message ->
                    _aiConnectionStatus.value = true to message
                },
                onFailure = { err ->
                    _aiConnectionStatus.value = false to (err.message ?: "Connection test failed.")
                }
            )
        }
    }

    fun updateAiPromptText(text: String) {
        _aiPromptText.value = text
    }

    fun startVoiceDictation() {
        val deepgramConfig = _aiSettings.value.deepgram
        if (deepgramConfig.apiKey.isBlank()) {
            _voiceDictationState.value = VoiceDictationState.Error(
                "Add your Deepgram API key in Settings → AI & Voice to use voice dictation."
            )
            return
        }
        if (!AppUpdateManager.isOnline(getApplication())) {
            _voiceDictationState.value = VoiceDictationState.Error(
                "You're offline. Voice dictation needs an internet connection."
            )
            return
        }

        stopVoiceDictation()
        _voiceDictationState.value = VoiceDictationState.Connecting

        deepgramClient.start(
            config = deepgramConfig,
            scope = viewModelScope,
            onConnected = {
                _voiceDictationState.value = VoiceDictationState.Listening(
                    elapsedSeconds = 0,
                    interimTranscript = ""
                )
                voiceTimerJob?.cancel()
                voiceTimerJob = viewModelScope.launch {
                    var secs = 0
                    while (true) {
                        delay(1000L)
                        secs++
                        val current = _voiceDictationState.value
                        if (current is VoiceDictationState.Listening) {
                            _voiceDictationState.value = current.copy(elapsedSeconds = secs)
                        } else {
                            break
                        }
                    }
                }
            },
            onPartialTranscript = { partial ->
                val current = _voiceDictationState.value
                if (current is VoiceDictationState.Listening) {
                    _voiceDictationState.value = current.copy(interimTranscript = partial)
                }
            },
            onFinalSegment = { finalizedText ->
                val clean = finalizedText.trim()
                if (clean.isNotBlank()) {
                    _aiPromptText.update { existing ->
                        val base = existing.trimEnd()
                        if (base.isBlank()) clean else "$base $clean"
                    }
                }
            },
            onError = { errorMsg ->
                voiceTimerJob?.cancel()
                voiceTimerJob = null
                _voiceDictationState.value = VoiceDictationState.Error(errorMsg)
            },
            onStopped = {
                voiceTimerJob?.cancel()
                voiceTimerJob = null
                if (_voiceDictationState.value !is VoiceDictationState.Error) {
                    _voiceDictationState.value = VoiceDictationState.Idle
                }
            }
        )
    }

    fun stopVoiceDictation() {
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        // Preserve any visible interim transcript if the user stops mid-sentence before finalization
        val currentListening = _voiceDictationState.value as? VoiceDictationState.Listening
        val leftoverInterim = currentListening?.interimTranscript?.trim().orEmpty()
        deepgramClient.stop()
        if (leftoverInterim.isNotBlank()) {
            _aiPromptText.update { existing ->
                val base = existing.trimEnd()
                when {
                    base.isBlank() -> leftoverInterim
                    base.endsWith(leftoverInterim, ignoreCase = true) -> base
                    else -> "$base $leftoverInterim"
                }
            }
        }
        _voiceDictationState.value = VoiceDictationState.Idle
    }

    fun clearVoiceDictationError() {
        if (_voiceDictationState.value is VoiceDictationState.Error) {
            _voiceDictationState.value = VoiceDictationState.Idle
        }
    }

    fun generateTasksWithAi(promptOverride: String? = null) {
        // Ensure microphone is cleanly stopped before generating tasks
        if (_voiceDictationState.value is VoiceDictationState.Listening ||
            _voiceDictationState.value is VoiceDictationState.Connecting
        ) {
            stopVoiceDictation()
        }

        val prompt = (promptOverride ?: _aiPromptText.value).trim()
        if (prompt.isBlank()) {
            _aiGenerationState.value = AiTaskGenerationState.Error(
                "Describe your tasks or dictate with the mic first."
            )
            return
        }

        val settings = _aiSettings.value
        val provider = settings.activeProvider
        val config = settings.configFor(provider)
        if (!settings.isActiveProviderReady()) {
            _aiGenerationState.value = AiTaskGenerationState.Error(
                "Set up ${provider.displayName} (API key & model) in Settings → AI & Voice first."
            )
            return
        }
        if (!AppUpdateManager.isOnline(getApplication())) {
            _aiGenerationState.value = AiTaskGenerationState.Error(
                "You're offline. Connect to the internet to generate tasks with AI."
            )
            return
        }

        aiGenerateJob?.cancel()
        _aiGenerationState.value = AiTaskGenerationState.Generating(
            providerName = provider.displayName,
            modelId = config.modelId
        )

        val categories = categoryList.value.filterNot { it.equals("All", ignoreCase = true) }

        aiGenerateJob = viewModelScope.launch {
            val result = aiProviderClient.generateTasks(
                provider = provider,
                config = config,
                userPrompt = prompt,
                availableCategories = categories
            )
            result.fold(
                onSuccess = { parsed ->
                    _aiGenerationState.value = AiTaskGenerationState.Preview(
                        drafts = parsed.drafts,
                        assistantSummary = parsed.summary
                    )
                },
                onFailure = { err ->
                    _aiGenerationState.value = AiTaskGenerationState.Error(
                        err.message ?: "Could not generate tasks from ${provider.displayName}."
                    )
                }
            )
        }
    }

    fun toggleAiDraftSelection(draftId: String) {
        val current = _aiGenerationState.value as? AiTaskGenerationState.Preview ?: return
        val updated = current.drafts.map { draft ->
            if (draft.draftId == draftId) draft.copy(isSelected = !draft.isSelected) else draft
        }
        _aiGenerationState.value = current.copy(drafts = updated)
    }

    fun removeAiDraft(draftId: String) {
        val current = _aiGenerationState.value as? AiTaskGenerationState.Preview ?: return
        val remaining = current.drafts.filterNot { it.draftId == draftId }
        _aiGenerationState.value = if (remaining.isEmpty()) {
            AiTaskGenerationState.Idle
        } else {
            current.copy(drafts = remaining)
        }
    }

    fun clearAiGenerationState(clearPrompt: Boolean = false) {
        aiGenerateJob?.cancel()
        aiGenerateJob = null
        _aiGenerationState.value = AiTaskGenerationState.Idle
        if (clearPrompt) {
            _aiPromptText.value = ""
        }
    }

    fun commitSelectedAiDrafts(): Int {
        val current = _aiGenerationState.value as? AiTaskGenerationState.Preview ?: return 0
        val selected = current.drafts.filter { it.isSelected && it.title.isNotBlank() }
        if (selected.isEmpty()) return 0

        selected.forEach { draft ->
            createTask(
                title = draft.title,
                description = draft.description,
                category = draft.category,
                priority = draft.priority,
                dueDate = draft.dueDateMillis,
                subtaskTitles = draft.subtasks,
                recurrence = draft.recurrence,
                reminderAt = draft.reminderAtMillis
            )
        }

        val count = selected.size
        val summaryText = if (count == 1) {
            "Added \"${selected.first().title}\" via AI"
        } else {
            "Added $count AI-generated tasks"
        }
        _snackbarEvents.tryEmit(SnackbarEvent(summaryText))
        clearAiGenerationState(clearPrompt = true)
        return count
    }

    override fun onCleared() {
        super.onCleared()
        pomodoroJob?.cancel()
        updateDownloadJob?.cancel()
        aiGenerateJob?.cancel()
        voiceTimerJob?.cancel()
        deepgramClient.stop()
        AppUpdateManager.cancelActiveDownload()
    }
}
