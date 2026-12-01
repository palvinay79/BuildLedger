package com.example.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppNotificationEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.data.repository.ConstructionRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.NotificationSettings
import com.example.domain.notifications.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class NotificationsTab(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    REMINDERS("Reminders")
}

data class NotificationsUiState(
    val selectedTab: NotificationsTab = NotificationsTab.ALL,
    val selectedCategory: String? = null,
    val allNotifications: List<AppNotificationEntity> = emptyList(),
    val filteredNotifications: List<AppNotificationEntity> = emptyList(),
    val unreadCount: Int = 0,
    val reminders: List<ReminderEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val settings: NotificationSettings = NotificationSettings(),
    val isRefreshing: Boolean = false,
    val isLoaded: Boolean = false
)

class NotificationsViewModel(
    val userId: String,
    private val notificationRepository: NotificationRepository,
    private val constructionRepository: ConstructionRepository
) : ViewModel() {

    private val selectedTab = MutableStateFlow(NotificationsTab.ALL)
    private val selectedCategory = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)

    private val notificationsAndRemindersFlow = combine(
        notificationRepository.observeNotifications(userId),
        notificationRepository.observeUnreadCount(userId),
        notificationRepository.observeReminders(userId),
        notificationRepository.observeSettings(userId)
    ) { notifications, unreadCount, reminders, settings ->
        Quad(notifications, unreadCount, reminders, settings)
    }

    val uiState: StateFlow<NotificationsUiState> = combine(
        notificationsAndRemindersFlow,
        constructionRepository.observeAllProjects(),
        selectedTab,
        selectedCategory,
        isRefreshing
    ) { quad, projects, tab, category, refreshing ->
        val (notifications, unreadCount, reminders, settings) = quad
        val filtered = notifications.filter { item ->
            val matchesTab = when (tab) {
                NotificationsTab.ALL -> true
                NotificationsTab.UNREAD -> !item.isRead
                NotificationsTab.REMINDERS -> true
            }
            val matchesCat = category == null || item.category == category
            matchesTab && matchesCat
        }
        NotificationsUiState(
            selectedTab = tab,
            selectedCategory = category,
            allNotifications = notifications,
            filteredNotifications = filtered,
            unreadCount = unreadCount,
            reminders = reminders,
            projects = projects,
            settings = settings,
            isRefreshing = refreshing,
            isLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotificationsUiState()
    )

    fun observeReminder(reminderId: Long): Flow<ReminderEntity?> =
        notificationRepository.observeReminderById(reminderId)

    suspend fun getReminderOnce(reminderId: Long): ReminderEntity? =
        notificationRepository.getReminderById(reminderId)

    fun selectTab(tab: NotificationsTab) {
        selectedTab.value = tab
    }

    fun selectCategory(category: String?) {
        selectedCategory.value = category
    }

    fun markAsRead(notificationId: Long) {
        viewModelScope.launch {
            notificationRepository.markNotificationRead(userId, notificationId)
        }
    }

    fun markAllAsRead(onComplete: (String) -> Unit = {}) {
        viewModelScope.launch {
            notificationRepository.markAllNotificationsRead(userId)
            onComplete("All notifications marked as read")
        }
    }

    fun deleteNotification(notificationId: Long, onComplete: (String) -> Unit = {}) {
        viewModelScope.launch {
            notificationRepository.deleteNotification(userId, notificationId)
            onComplete("Notification removed")
        }
    }

    fun clearAllNotifications(onComplete: (String) -> Unit = {}) {
        viewModelScope.launch {
            notificationRepository.clearAllNotifications(userId)
            onComplete("Notification history cleared")
        }
    }

    fun refreshAlertsNow(onComplete: (String) -> Unit = {}) {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                val summary = notificationRepository.evaluateAlertsNow(
                    userId = userId,
                    postSystemNotifications = true
                )
                val createdCount = summary.generatedNotifications.size
                val msg = if (createdCount > 0) {
                    "$createdCount new alert${if (createdCount == 1) "" else "s"} generated"
                } else {
                    "All project alerts are up to date"
                }
                onComplete(msg)
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun saveReminder(
        existingId: Long? = null,
        title: String,
        description: String,
        projectId: Long?,
        scheduledAtMillis: Long,
        repeatType: String = ReminderRepeat.NONE,
        customRepeatDays: Int = 1,
        priority: String = ReminderPriority.MEDIUM,
        isEnabled: Boolean = true,
        onResult: (Result<ReminderEntity>) -> Unit
    ) {
        viewModelScope.launch {
            val result = notificationRepository.saveReminder(
                userId = userId,
                existingId = existingId,
                title = title,
                description = description,
                projectId = projectId,
                scheduledAtMillis = scheduledAtMillis,
                repeatType = repeatType,
                customRepeatDays = customRepeatDays,
                priority = priority,
                isEnabled = isEnabled
            )
            onResult(result)
        }
    }

    fun toggleReminder(
        reminderId: Long,
        enabled: Boolean,
        onResult: (Result<ReminderEntity>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = notificationRepository.toggleReminderEnabled(
                userId = userId,
                reminderId = reminderId,
                enabled = enabled
            )
            onResult(result)
        }
    }

    fun completeReminder(
        reminderId: Long,
        completeEntireSeries: Boolean = false,
        onResult: (Result<ReminderEntity>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = notificationRepository.completeReminder(
                userId = userId,
                reminderId = reminderId,
                completeEntireSeries = completeEntireSeries
            )
            onResult(result)
        }
    }

    fun snoozeForMinutes(
        reminderId: Long,
        minutes: Int,
        onResult: (Result<ReminderEntity>) -> Unit = {}
    ) {
        val target = System.currentTimeMillis() + minutes * 60_000L
        snoozeUntil(reminderId, target, onResult)
    }

    fun snoozeUntilTomorrow(
        reminderId: Long,
        onResult: (Result<ReminderEntity>) -> Unit = {}
    ) {
        val currentSettings = uiState.value.settings
        val target = ReminderScheduler.computeSnoozeTomorrowMillis(
            nowMillis = System.currentTimeMillis(),
            defaultHour = currentSettings.defaultReminderHour,
            defaultMinute = currentSettings.defaultReminderMinute
        )
        snoozeUntil(reminderId, target, onResult)
    }

    fun snoozeUntil(
        reminderId: Long,
        targetMillis: Long,
        onResult: (Result<ReminderEntity>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = notificationRepository.snoozeReminder(
                userId = userId,
                reminderId = reminderId,
                snoozeUntilMillis = targetMillis
            )
            onResult(result)
        }
    }

    fun deleteReminder(reminderId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            notificationRepository.deleteReminder(userId, reminderId)
            onDone()
        }
    }

    fun saveSettings(settings: NotificationSettings, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            notificationRepository.saveSettings(userId, settings)
            // Re-evaluate automatic alerts right away if thresholds or lead days changed
            notificationRepository.evaluateAlertsNow(
                userId = userId,
                postSystemNotifications = false
            )
            onDone()
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        fun factory(
            userId: String,
            notificationRepository: NotificationRepository,
            constructionRepository: ConstructionRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return NotificationsViewModel(
                    userId = userId,
                    notificationRepository = notificationRepository,
                    constructionRepository = constructionRepository
                ) as T
            }
        }
    }
}
