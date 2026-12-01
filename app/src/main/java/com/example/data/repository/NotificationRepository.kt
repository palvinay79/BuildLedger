package com.example.data.repository

import android.content.Context
import com.example.data.local.AppNotificationEntity
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.data.local.ReminderStatus
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.OfflineOnlySyncEngine
import com.example.domain.notifications.AlertEvaluationSummary
import com.example.domain.notifications.LocalNotificationPublisher
import com.example.domain.notifications.NotificationAlertEngine
import com.example.domain.notifications.NotificationWorkScheduler
import com.example.domain.notifications.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class NotificationRepository(
    private val appContext: Context,
    private val database: BuildLedgerDatabase,
    private val settingsRepository: NotificationSettingsRepository,
    private val scheduler: ReminderScheduler,
    private val publisher: LocalNotificationPublisher,
    private val alertEngine: NotificationAlertEngine,
    private val syncEngine: CloudSyncEngine = OfflineOnlySyncEngine()
) {
    private val notificationDao = database.notificationDao()
    private val reminderDao = database.reminderDao()
    private val projectDao = database.projectDao()

    fun observeNotifications(userId: String): Flow<List<AppNotificationEntity>> =
        notificationDao.observeNotifications(userId)

    fun observeUnreadCount(userId: String): Flow<Int> =
        notificationDao.observeUnreadCount(userId)

    fun observeReminders(userId: String): Flow<List<ReminderEntity>> =
        reminderDao.observeReminders(userId)

    fun observeReminderById(id: Long): Flow<ReminderEntity?> =
        reminderDao.observeById(id)

    fun observeSettings(userId: String): Flow<NotificationSettings> =
        settingsRepository.observeSettings(userId)

    suspend fun getReminderById(id: Long): ReminderEntity? = reminderDao.getById(id)

    suspend fun getReminderBySyncId(syncId: String): ReminderEntity? = reminderDao.getBySyncId(syncId)

    suspend fun getSettings(userId: String): NotificationSettings = settingsRepository.getSettings(userId)

    suspend fun saveSettings(userId: String, settings: NotificationSettings) {
        val updated = settings.copy(updatedAt = System.currentTimeMillis())
        settingsRepository.saveSettings(userId, updated)
        syncEngine.scheduleNotificationSettingsUpsert(userId)
    }

    suspend fun saveReminder(
        userId: String,
        existingId: Long? = null,
        title: String,
        description: String,
        projectId: Long?,
        scheduledAtMillis: Long,
        repeatType: String,
        customRepeatDays: Int = 1,
        priority: String = ReminderPriority.MEDIUM,
        isEnabled: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ReminderEntity> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a reminder title."))
        }
        val existing = existingId?.let { reminderDao.getById(it) }
        if (existing != null && existing.userId != userId) {
            return Result.failure(IllegalAccessException("Reminder does not belong to current user."))
        }

        // Prevent scheduling active reminders in the past
        val targetStatus = existing?.status ?: ReminderStatus.ACTIVE
        if (isEnabled && targetStatus == ReminderStatus.ACTIVE && scheduledAtMillis <= nowMillis) {
            return Result.failure(IllegalArgumentException("Please select a future date and time."))
        }

        val project = projectId?.let { projectDao.getProjectById(it) }
        val safeRepeat = if (repeatType in ReminderRepeat.all) repeatType else ReminderRepeat.NONE
        val safePriority = if (priority in ReminderPriority.all) priority else ReminderPriority.MEDIUM

        if (existing != null) {
            scheduler.cancel(existing.syncId)
        }

        val entity = ReminderEntity(
            id = existing?.id ?: 0L,
            syncId = existing?.syncId ?: UUID.randomUUID().toString(),
            userId = userId,
            title = cleanTitle.take(150),
            description = description.trim().take(1000),
            projectId = project?.id,
            projectSyncId = project?.syncId.orEmpty(),
            projectName = project?.name.orEmpty(),
            scheduledAtMillis = scheduledAtMillis,
            repeatType = safeRepeat,
            customRepeatDays = customRepeatDays.coerceIn(1, 365),
            priority = safePriority,
            isEnabled = isEnabled,
            status = if (existing?.status == ReminderStatus.COMPLETED && scheduledAtMillis > nowMillis && isEnabled) {
                ReminderStatus.ACTIVE
            } else {
                targetStatus
            },
            snoozedUntilMillis = null,
            lastTriggeredAtMillis = existing?.lastTriggeredAtMillis,
            createdAt = existing?.createdAt ?: nowMillis,
            updatedAt = nowMillis
        )

        val savedId = if (entity.id == 0L) {
            reminderDao.insert(entity)
        } else {
            reminderDao.update(entity)
            entity.id
        }
        val saved = entity.copy(id = savedId)

        if (saved.isActionable) {
            scheduler.schedule(saved, nowMillis)
        } else {
            scheduler.cancel(saved.syncId)
        }
        syncEngine.scheduleReminderUpsert(saved.syncId)
        return Result.success(saved)
    }

    suspend fun toggleReminderEnabled(
        userId: String,
        reminderId: Long,
        enabled: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ReminderEntity> {
        val existing = reminderDao.getById(reminderId)
            ?: return Result.failure(IllegalArgumentException("Reminder not found."))
        if (existing.userId != userId) {
            return Result.failure(IllegalAccessException("Access denied."))
        }
        if (existing.status != ReminderStatus.ACTIVE) {
            return Result.failure(IllegalStateException("Completed or cancelled reminders cannot be toggled."))
        }
        if (enabled && existing.effectiveTriggerMillis <= nowMillis) {
            return Result.failure(IllegalArgumentException("Edit the reminder to choose a future time first."))
        }
        val updated = existing.copy(isEnabled = enabled, updatedAt = nowMillis)
        reminderDao.update(updated)
        if (updated.isActionable) {
            scheduler.schedule(updated, nowMillis)
        } else {
            scheduler.cancel(updated.syncId)
        }
        syncEngine.scheduleReminderUpsert(updated.syncId)
        return Result.success(updated)
    }

    suspend fun completeReminder(
        userId: String,
        reminderId: Long,
        completeEntireSeries: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ReminderEntity> {
        val existing = reminderDao.getById(reminderId)
            ?: return Result.failure(IllegalArgumentException("Reminder not found."))
        if (existing.userId != userId) {
            return Result.failure(IllegalAccessException("Access denied."))
        }
        if (existing.status == ReminderStatus.COMPLETED || existing.status == ReminderStatus.CANCELLED) {
            return Result.success(existing)
        }

        scheduler.cancel(existing.syncId)

        val nextOccurrence = if (!completeEntireSeries) {
            ReminderScheduler.computeNextOccurrenceMillis(existing, maxOf(nowMillis, existing.scheduledAtMillis))
        } else {
            null
        }

        val updated = if (nextOccurrence != null) {
            existing.copy(
                scheduledAtMillis = nextOccurrence,
                snoozedUntilMillis = null,
                lastTriggeredAtMillis = nowMillis,
                updatedAt = nowMillis
            )
        } else {
            existing.copy(
                status = ReminderStatus.COMPLETED,
                isEnabled = false,
                snoozedUntilMillis = null,
                updatedAt = nowMillis
            )
        }

        reminderDao.update(updated)
        if (updated.isActionable) {
            scheduler.schedule(updated, nowMillis)
        }
        syncEngine.scheduleReminderUpsert(updated.syncId)
        return Result.success(updated)
    }

    suspend fun snoozeReminder(
        userId: String,
        reminderId: Long,
        snoozeUntilMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ReminderEntity> {
        val existing = reminderDao.getById(reminderId)
            ?: return Result.failure(IllegalArgumentException("Reminder not found."))
        if (existing.userId != userId) {
            return Result.failure(IllegalAccessException("Access denied."))
        }
        if (existing.status == ReminderStatus.COMPLETED || existing.status == ReminderStatus.CANCELLED) {
            return Result.failure(IllegalStateException("Completed or cancelled reminders cannot be snoozed."))
        }
        if (snoozeUntilMillis <= nowMillis) {
            return Result.failure(IllegalArgumentException("Please choose a future snooze time."))
        }

        scheduler.cancel(existing.syncId)
        val updated = existing.copy(
            isEnabled = true,
            snoozedUntilMillis = snoozeUntilMillis,
            updatedAt = nowMillis
        )
        reminderDao.update(updated)
        scheduler.schedule(updated, nowMillis)
        syncEngine.scheduleReminderUpsert(updated.syncId)
        return Result.success(updated)
    }

    suspend fun deleteReminder(userId: String, reminderId: Long) {
        val existing = reminderDao.getById(reminderId) ?: return
        if (existing.userId != userId) return
        scheduler.cancel(existing.syncId)
        reminderDao.deleteById(reminderId, userId)
        syncEngine.scheduleReminderDelete(existing.syncId)
    }

    suspend fun markNotificationRead(userId: String, notificationId: Long) {
        val existing = notificationDao.getById(notificationId) ?: return
        if (existing.userId != userId || existing.isRead) return
        notificationDao.markAsRead(notificationId, userId)
        syncEngine.scheduleNotificationUpsert(existing.syncId)
    }

    suspend fun markNotificationReadBySyncId(userId: String, notificationSyncId: String) {
        if (notificationSyncId.isBlank()) return
        val existing = notificationDao.getBySyncId(notificationSyncId) ?: return
        if (existing.userId != userId || existing.isRead) return
        notificationDao.markAsReadBySyncId(notificationSyncId, userId)
        syncEngine.scheduleNotificationUpsert(existing.syncId)
    }

    suspend fun markAllNotificationsRead(userId: String) {
        val unread = notificationDao.getVisibleForUserOnce(userId).filter { !it.isRead }
        if (unread.isEmpty()) return
        notificationDao.markAllAsRead(userId)
        unread.forEach { syncEngine.scheduleNotificationUpsert(it.syncId) }
    }

    suspend fun deleteNotification(userId: String, notificationId: Long) {
        val existing = notificationDao.getById(notificationId) ?: return
        if (existing.userId != userId) return
        notificationDao.softDelete(notificationId, userId)
        syncEngine.scheduleNotificationUpsert(existing.syncId)
    }

    suspend fun clearAllNotifications(userId: String) {
        val visible = notificationDao.getVisibleForUserOnce(userId)
        if (visible.isEmpty()) return
        notificationDao.clearAllForUser(userId)
        visible.forEach { syncEngine.scheduleNotificationUpsert(it.syncId) }
    }

    suspend fun evaluateAlertsNow(
        userId: String,
        nowMillis: Long = System.currentTimeMillis(),
        postSystemNotifications: Boolean = true
    ): AlertEvaluationSummary {
        if (userId.isBlank()) return AlertEvaluationSummary()
        val settings = settingsRepository.getSettings(userId)
        return alertEngine.evaluateAll(
            userId = userId,
            settings = settings,
            nowMillis = nowMillis,
            postSystemNotifications = postSystemNotifications
        )
    }

    suspend fun rescheduleActiveRemindersForUser(
        userId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        if (userId.isBlank()) return 0
        val active = reminderDao.getActiveEnabledForUserOnce(userId)
        return scheduler.rescheduleAll(active, nowMillis)
    }

    suspend fun onUserSessionStarted(userId: String) {
        if (userId.isBlank()) return
        publisher.ensureChannels()
        settingsRepository.setActiveNotificationUserId(userId)
        rescheduleActiveRemindersForUser(userId)
        NotificationWorkScheduler.ensurePeriodicChecksScheduled(appContext)
        evaluateAlertsNow(userId, postSystemNotifications = true)
    }

    suspend fun onUserSessionEnded(userId: String?) {
        if (!userId.isNullOrBlank()) {
            val reminders = reminderDao.getAllForUserOnce(userId)
            scheduler.cancelAll(reminders)
        }
        publisher.cancelAll()
        settingsRepository.setActiveNotificationUserId(null)
    }
}
