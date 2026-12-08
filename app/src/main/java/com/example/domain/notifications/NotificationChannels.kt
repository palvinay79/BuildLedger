package com.example.domain.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppNotificationEntity
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationDestinationType
import com.example.data.repository.NotificationSettings
import com.example.domain.i18n.AppLocaleManager

object NotificationChannels {
    const val CHANNEL_PAYMENTS = "buildledger_payments"
    const val CHANNEL_LABOUR = "buildledger_labour"
    const val CHANNEL_STOCK = "buildledger_stock"
    const val CHANNEL_BUDGET = "buildledger_budget"
    const val CHANNEL_DEADLINES = "buildledger_deadlines"
    const val CHANNEL_CUSTOM = "buildledger_custom"

    fun channelIdForCategory(category: String): String = when (category) {
        NotificationCategory.PAYMENT -> CHANNEL_PAYMENTS
        NotificationCategory.LABOUR -> CHANNEL_LABOUR
        NotificationCategory.STOCK -> CHANNEL_STOCK
        NotificationCategory.BUDGET -> CHANNEL_BUDGET
        NotificationCategory.DEADLINE -> CHANNEL_DEADLINES
        else -> CHANNEL_CUSTOM
    }

    fun ensureAllCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val res = AppLocaleManager.localizedContext(context)
        val channels = listOf(
            NotificationChannel(
                CHANNEL_PAYMENTS,
                res.getString(R.string.notif_channel_payments),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Upcoming, due-today, partial, and overdue supplier payment alerts."
            },
            NotificationChannel(
                CHANNEL_LABOUR,
                res.getString(R.string.notif_channel_labour),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Pending worker wages, weekly settlements, and labour advance alerts."
            },
            NotificationChannel(
                CHANNEL_STOCK,
                res.getString(R.string.notif_channel_stock),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Low-stock site material alerts when stock reaches minimum thresholds."
            },
            NotificationChannel(
                CHANNEL_BUDGET,
                res.getString(R.string.notif_channel_budget),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when project spending reaches configured budget thresholds."
            },
            NotificationChannel(
                CHANNEL_DEADLINES,
                res.getString(R.string.notif_channel_deadlines),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Upcoming project completion deadlines and overdue project alerts."
            },
            NotificationChannel(
                CHANNEL_CUSTOM,
                res.getString(R.string.notif_channel_custom),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "User-scheduled construction reminders and snoozed alerts."
            }
        )
        manager.createNotificationChannels(channels)
    }
}

data class NotificationNavTarget(
    val destinationType: String,
    val projectId: Long? = null,
    val relatedRecordId: String = "",
    val notificationSyncId: String = ""
) {
    companion object {
        const val EXTRA_NAV_DESTINATION = "com.example.extra.NAV_DESTINATION"
        const val EXTRA_NAV_PROJECT_ID = "com.example.extra.NAV_PROJECT_ID"
        const val EXTRA_NAV_RECORD_ID = "com.example.extra.NAV_RECORD_ID"
        const val EXTRA_NOTIFICATION_SYNC_ID = "com.example.extra.NOTIFICATION_SYNC_ID"

        fun fromIntent(intent: Intent?): NotificationNavTarget? {
            if (intent == null) return null
            val dest = intent.getStringExtra(EXTRA_NAV_DESTINATION)?.takeIf { it.isNotBlank() }
                ?: return null
            val rawProj = intent.getLongExtra(EXTRA_NAV_PROJECT_ID, -1L)
            return NotificationNavTarget(
                destinationType = dest,
                projectId = rawProj.takeIf { it > 0L },
                relatedRecordId = intent.getStringExtra(EXTRA_NAV_RECORD_ID).orEmpty(),
                notificationSyncId = intent.getStringExtra(EXTRA_NOTIFICATION_SYNC_ID).orEmpty()
            )
        }

        fun clearExtras(intent: Intent?) {
            intent?.removeExtra(EXTRA_NAV_DESTINATION)
            intent?.removeExtra(EXTRA_NAV_PROJECT_ID)
            intent?.removeExtra(EXTRA_NAV_RECORD_ID)
            intent?.removeExtra(EXTRA_NOTIFICATION_SYNC_ID)
        }
    }
}

class LocalNotificationPublisher(private val context: Context) {

    fun ensureChannels() {
        NotificationChannels.ensureAllCreated(context)
    }

    fun hasPostPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun post(
        notification: AppNotificationEntity,
        settings: NotificationSettings,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!settings.masterEnabled || !settings.isCategoryEnabled(notification.category)) {
            return false
        }
        if (settings.isInQuietHours(nowMillis)) {
            return false
        }
        if (!hasPostPermission()) {
            return false
        }

        ensureChannels()

        val notifId = stableNotificationId(notification.syncId)
        val channelId = NotificationChannels.channelIdForCategory(notification.category)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationNavTarget.EXTRA_NAV_DESTINATION, notification.destinationType)
            putExtra(NotificationNavTarget.EXTRA_NAV_PROJECT_ID, notification.projectId ?: -1L)
            putExtra(NotificationNavTarget.EXTRA_NAV_RECORD_ID, notification.relatedRecordId)
            putExtra(NotificationNavTarget.EXTRA_NOTIFICATION_SYNC_ID, notification.syncId)
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitlePrefix = notification.projectName.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
        val bodyText = "$subtitlePrefix${notification.description}".trim()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(notification.title)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setCategory(
                if (notification.category == NotificationCategory.CUSTOM) {
                    NotificationCompat.CATEGORY_REMINDER
                } else {
                    NotificationCompat.CATEGORY_STATUS
                }
            )
            .setPriority(
                when (notification.category) {
                    NotificationCategory.PAYMENT,
                    NotificationCategory.BUDGET,
                    NotificationCategory.STOCK,
                    NotificationCategory.CUSTOM -> NotificationCompat.PRIORITY_HIGH
                    else -> NotificationCompat.PRIORITY_DEFAULT
                }
            )

        if (!settings.soundEnabled && !settings.vibrationEnabled) {
            builder.setSilent(true)
        } else {
            var defaults = 0
            if (settings.soundEnabled) defaults = defaults or NotificationCompat.DEFAULT_SOUND
            if (settings.vibrationEnabled) defaults = defaults or NotificationCompat.DEFAULT_VIBRATE
            builder.setDefaults(defaults)
            if (!settings.soundEnabled) {
                builder.setSound(null)
            }
            if (!settings.vibrationEnabled) {
                builder.setVibrate(longArrayOf(0L))
            }
        }

        // Quick action buttons for custom reminders
        if (notification.category == NotificationCategory.CUSTOM && notification.relatedRecordId.isNotBlank()) {
            val localizedCtx = AppLocaleManager.localizedContext(context)
            val completeIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ReminderAlarmReceiver.ACTION_COMPLETE_REMINDER
                putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_SYNC_ID, notification.relatedRecordId)
                putExtra(ReminderAlarmReceiver.EXTRA_USER_ID, notification.userId)
                putExtra(ReminderAlarmReceiver.EXTRA_NOTIFICATION_ID, notifId)
            }
            val completePi = PendingIntent.getBroadcast(
                context,
                notifId + 10001,
                completeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, localizedCtx.getString(R.string.reminder_complete), completePi)

            val snoozeIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = ReminderAlarmReceiver.ACTION_SNOOZE_1H
                putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_SYNC_ID, notification.relatedRecordId)
                putExtra(ReminderAlarmReceiver.EXTRA_USER_ID, notification.userId)
                putExtra(ReminderAlarmReceiver.EXTRA_NOTIFICATION_ID, notifId)
            }
            val snoozePi = PendingIntent.getBroadcast(
                context,
                notifId + 20002,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, localizedCtx.getString(R.string.reminder_snooze_1h), snoozePi)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
            true
        }.getOrDefault(false)
    }

    fun cancel(notificationId: Int) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    fun cancelAll() {
        runCatching {
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    companion object {
        fun stableNotificationId(syncId: String): Int {
            val raw = syncId.hashCode()
            val positive = if (raw == Int.MIN_VALUE) 1 else kotlin.math.abs(raw)
            return (positive % 900_000) + 10_000
        }

        fun destinationForCategory(category: String): String = when (category) {
            NotificationCategory.PAYMENT -> NotificationDestinationType.EXPENSE
            NotificationCategory.LABOUR -> NotificationDestinationType.LABOUR
            NotificationCategory.STOCK -> NotificationDestinationType.MATERIALS
            NotificationCategory.BUDGET -> NotificationDestinationType.PROJECT
            NotificationCategory.DEADLINE -> NotificationDestinationType.PROJECT
            NotificationCategory.CUSTOM -> NotificationDestinationType.REMINDER
            else -> NotificationDestinationType.DASHBOARD
        }
    }
}
