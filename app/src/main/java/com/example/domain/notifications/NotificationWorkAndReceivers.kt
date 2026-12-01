package com.example.domain.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppNotificationEntity
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationDestinationType
import com.example.data.local.ReminderStatus
import com.example.data.repository.NotificationSettingsRepository
import com.example.data.sync.FirestoreCloudSyncEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit

object NotificationWorkScheduler {
    const val PERIODIC_WORK_NAME = "buildledger_periodic_notification_check"
    const val IMMEDIATE_WORK_NAME = "buildledger_immediate_notification_check"

    fun ensurePeriodicChecksScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<NotificationCheckWorker>(
            repeatInterval = 6,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        ).build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    fun enqueueImmediateCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<NotificationCheckWorker>().build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancelAllChecks(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        }
    }
}

class NotificationCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val settingsRepo = NotificationSettingsRepository(applicationContext)
            val userId = resolveActiveUserId(settingsRepo)
                ?: return Result.success()

            val database = BuildLedgerDatabase.getInstance(applicationContext)
            val settings = settingsRepo.getSettings(userId)
            val publisher = LocalNotificationPublisher(applicationContext)
            val syncEngine = runCatching {
                FirestoreCloudSyncEngine(applicationContext, database, settingsRepo)
            }.getOrNull()
            val engine = if (syncEngine != null) {
                NotificationAlertEngine(database, publisher, syncEngine)
            } else {
                NotificationAlertEngine(database, publisher)
            }

            engine.evaluateAll(
                userId = userId,
                settings = settings,
                nowMillis = System.currentTimeMillis(),
                postSystemNotifications = true
            )

            // Keep active reminder alarms healthy on background ticks
            val scheduler = ReminderScheduler(applicationContext)
            val activeReminders = database.reminderDao().getActiveEnabledForUserOnce(userId)
            scheduler.rescheduleAll(activeReminders)

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun resolveActiveUserId(settingsRepo: NotificationSettingsRepository): String? {
        val firebaseUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (!firebaseUid.isNullOrBlank()) return firebaseUid
        return settingsRepo.getActiveNotificationUserId()
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val reminderSyncId = intent.getStringExtra(EXTRA_REMINDER_SYNC_ID)?.takeIf { it.isNotBlank() }
            ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val database = BuildLedgerDatabase.getInstance(appContext)
                val settingsRepo = NotificationSettingsRepository(appContext)
                val publisher = LocalNotificationPublisher(appContext)
                val scheduler = ReminderScheduler(appContext)
                val syncEngine = runCatching {
                    FirestoreCloudSyncEngine(appContext, database, settingsRepo)
                }.getOrNull()

                val reminder = database.reminderDao().getBySyncId(reminderSyncId) ?: return@launch
                val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                    ?: settingsRepo.getActiveNotificationUserId()
                if (!activeUid.isNullOrBlank() && reminder.userId != activeUid) {
                    // Never fire reminders belonging to another signed-out account
                    scheduler.cancel(reminder.syncId)
                    return@launch
                }

                val now = System.currentTimeMillis()
                when (action) {
                    ACTION_FIRE_REMINDER -> {
                        if (!reminder.isEnabled || reminder.status != ReminderStatus.ACTIVE) {
                            scheduler.cancel(reminder.syncId)
                            return@launch
                        }
                        val triggerSlot = reminder.effectiveTriggerMillis
                        if ((reminder.lastTriggeredAtMillis ?: 0L) >= triggerSlot) {
                            // Duplicate delivery guard
                            return@launch
                        }

                        val settings = settingsRepo.getSettings(reminder.userId)
                        val dedupKey = "CUSTOM|${reminder.syncId}|$triggerSlot"
                        val notifDao = database.notificationDao()
                        val existing = notifDao.getByDedupKey(reminder.userId, dedupKey)
                        val savedNotif = if (existing == null) {
                            val entity = AppNotificationEntity(
                                syncId = UUID.randomUUID().toString(),
                                userId = reminder.userId,
                                dedupKey = dedupKey,
                                title = reminder.title,
                                description = reminder.description.ifBlank { "Scheduled reminder is due." },
                                category = NotificationCategory.CUSTOM,
                                projectId = reminder.projectId,
                                projectSyncId = reminder.projectSyncId,
                                projectName = reminder.projectName,
                                relatedRecordId = reminder.syncId,
                                destinationType = NotificationDestinationType.REMINDER,
                                createdAtMillis = now,
                                isRead = false,
                                isDeleted = false,
                                updatedAt = now
                            )
                            val id = notifDao.insert(entity)
                            val inserted = entity.copy(id = id)
                            syncEngine?.scheduleNotificationUpsert(inserted.syncId)
                            inserted
                        } else {
                            existing
                        }

                        publisher.post(savedNotif, settings, now)

                        val nextOccurrence = ReminderScheduler.computeNextOccurrenceMillis(reminder, now)
                        val updatedReminder = if (nextOccurrence != null) {
                            reminder.copy(
                                scheduledAtMillis = nextOccurrence,
                                snoozedUntilMillis = null,
                                lastTriggeredAtMillis = now,
                                updatedAt = now
                            )
                        } else {
                            reminder.copy(
                                snoozedUntilMillis = null,
                                lastTriggeredAtMillis = now,
                                updatedAt = now
                            )
                        }
                        database.reminderDao().update(updatedReminder)
                        syncEngine?.scheduleReminderUpsert(updatedReminder.syncId)

                        if (nextOccurrence != null) {
                            scheduler.schedule(updatedReminder, now)
                        }
                    }

                    ACTION_COMPLETE_REMINDER -> {
                        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                        if (notifId > 0) publisher.cancel(notifId)
                        if (reminder.status == ReminderStatus.ACTIVE) {
                            val nextOccurrence = ReminderScheduler.computeNextOccurrenceMillis(reminder, now)
                            val updated = if (nextOccurrence != null) {
                                reminder.copy(
                                    scheduledAtMillis = nextOccurrence,
                                    snoozedUntilMillis = null,
                                    updatedAt = now
                                )
                            } else {
                                reminder.copy(
                                    status = ReminderStatus.COMPLETED,
                                    isEnabled = false,
                                    snoozedUntilMillis = null,
                                    updatedAt = now
                                )
                            }
                            database.reminderDao().update(updated)
                            if (updated.isActionable) {
                                scheduler.schedule(updated, now)
                            } else {
                                scheduler.cancel(updated.syncId)
                            }
                            syncEngine?.scheduleReminderUpsert(updated.syncId)
                        }
                    }

                    ACTION_SNOOZE_1H -> {
                        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                        if (notifId > 0) publisher.cancel(notifId)
                        if (reminder.status == ReminderStatus.ACTIVE) {
                            val snoozeUntil = now + 60L * 60L * 1000L
                            val updated = reminder.copy(
                                isEnabled = true,
                                snoozedUntilMillis = snoozeUntil,
                                updatedAt = now
                            )
                            database.reminderDao().update(updated)
                            scheduler.schedule(updated, now)
                            syncEngine?.scheduleReminderUpsert(updated.syncId)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.example.action.FIRE_REMINDER"
        const val ACTION_COMPLETE_REMINDER = "com.example.action.COMPLETE_REMINDER"
        const val ACTION_SNOOZE_1H = "com.example.action.SNOOZE_1H"
        const val EXTRA_REMINDER_SYNC_ID = "extra_reminder_sync_id"
        const val EXTRA_USER_ID = "extra_user_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}

class ReminderRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val settingsRepo = NotificationSettingsRepository(appContext)
                val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                    ?: settingsRepo.getActiveNotificationUserId()
                if (activeUid.isNullOrBlank()) return@launch

                val database = BuildLedgerDatabase.getInstance(appContext)
                val scheduler = ReminderScheduler(appContext)
                val activeReminders = database.reminderDao().getActiveEnabledForUserOnce(activeUid)
                scheduler.rescheduleAll(activeReminders)

                NotificationWorkScheduler.ensurePeriodicChecksScheduled(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}
