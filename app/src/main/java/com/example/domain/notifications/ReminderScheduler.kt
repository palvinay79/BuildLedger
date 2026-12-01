package com.example.domain.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.ReminderStatus
import java.util.Calendar
import kotlin.math.abs

class ReminderScheduler(private val context: Context) {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    /**
     * Schedules a single reminder alarm. Always cancels any existing PendingIntent
     * for the same reminder syncId first to prevent duplicates, and never schedules
     * timestamps in the past.
     */
    fun schedule(
        reminder: ReminderEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        cancel(reminder.syncId)

        if (!reminder.isEnabled || reminder.status != ReminderStatus.ACTIVE) {
            return false
        }

        val triggerAt = reminder.effectiveTriggerMillis
        if (triggerAt <= nowMillis) {
            return false
        }

        val manager = alarmManager ?: return false
        val pendingIntent = buildPendingIntent(
            reminderSyncId = reminder.syncId,
            userId = reminder.userId,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ) ?: return false

        val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)

        return runCatching {
            if (canUseExact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                // Play-policy-safe fallback when exact alarms are not granted on Android 12+
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
            true
        }.getOrElse {
            runCatching {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                true
            }.getOrDefault(false)
        }
    }

    fun cancel(reminderSyncId: String) {
        val manager = alarmManager ?: return
        val existing = buildPendingIntent(
            reminderSyncId = reminderSyncId,
            userId = "",
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            runCatching { manager.cancel(existing) }
            runCatching { existing.cancel() }
        }
    }

    fun cancelAll(reminders: List<ReminderEntity>) {
        reminders.forEach { cancel(it.syncId) }
    }

    fun rescheduleAll(
        reminders: List<ReminderEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        var scheduledCount = 0
        reminders.forEach { reminder ->
            if (schedule(reminder, nowMillis)) {
                scheduledCount++
            }
        }
        return scheduledCount
    }

    private fun buildPendingIntent(
        reminderSyncId: String,
        userId: String,
        flags: Int
    ): PendingIntent? {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_SYNC_ID, reminderSyncId)
            if (userId.isNotBlank()) {
                putExtra(ReminderAlarmReceiver.EXTRA_USER_ID, userId)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(reminderSyncId),
            intent,
            flags
        )
    }

    companion object {
        fun requestCodeFor(reminderSyncId: String): Int {
            val hash = reminderSyncId.hashCode()
            val positive = if (hash == Int.MIN_VALUE) 1 else abs(hash)
            return (positive % 500_000) + 100_000
        }

        /**
         * Computes the next future occurrence for a recurring reminder strictly after [fromMillis].
         * Returns null if the reminder does not repeat.
         */
        fun computeNextOccurrenceMillis(
            reminder: ReminderEntity,
            fromMillis: Long
        ): Long? {
            if (reminder.repeatType == ReminderRepeat.NONE) return null

            val cal = Calendar.getInstance().apply {
                timeInMillis = reminder.scheduledAtMillis
            }
            var safety = 0
            while (cal.timeInMillis <= fromMillis && safety < 2000) {
                when (reminder.repeatType) {
                    ReminderRepeat.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                    ReminderRepeat.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                    ReminderRepeat.MONTHLY -> cal.add(Calendar.MONTH, 1)
                    ReminderRepeat.CUSTOM_DAYS -> cal.add(
                        Calendar.DAY_OF_YEAR,
                        reminder.customRepeatDays.coerceIn(1, 365)
                    )
                    else -> return null
                }
                safety++
            }
            return cal.timeInMillis.takeIf { it > fromMillis }
        }

        fun computeSnoozeTomorrowMillis(
            nowMillis: Long,
            defaultHour: Int,
            defaultMinute: Int
        ): Long {
            return Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, defaultHour.coerceIn(0, 23))
                set(Calendar.MINUTE, defaultMinute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
    }
}
