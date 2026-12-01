package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.NotificationCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Calendar

private val Context.notificationSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "buildledger_notification_settings"
)

data class NotificationSettings(
    val masterEnabled: Boolean = true,
    val paymentRemindersEnabled: Boolean = true,
    val labourRemindersEnabled: Boolean = true,
    val materialStockAlertsEnabled: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    val projectDeadlineRemindersEnabled: Boolean = true,
    val customRemindersEnabled: Boolean = true,
    val defaultReminderHour: Int = 9,
    val defaultReminderMinute: Int = 0,
    val daysBeforePaymentDue: Int = 3,
    val daysBeforeProjectDeadline: Int = 7,
    val budgetThreshold1: Int = 75,
    val budgetThreshold2: Int = 90,
    val budgetThreshold3: Int = 100,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 22,
    val quietStartMinute: Int = 0,
    val quietEndHour: Int = 7,
    val quietEndMinute: Int = 0,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val updatedAt: Long = 0L
) {
    fun isCategoryEnabled(category: String): Boolean {
        if (!masterEnabled) return false
        return when (category) {
            NotificationCategory.PAYMENT -> paymentRemindersEnabled
            NotificationCategory.LABOUR -> labourRemindersEnabled
            NotificationCategory.STOCK -> materialStockAlertsEnabled
            NotificationCategory.BUDGET -> budgetAlertsEnabled
            NotificationCategory.DEADLINE -> projectDeadlineRemindersEnabled
            NotificationCategory.CUSTOM -> customRemindersEnabled
            else -> true
        }
    }

    fun sortedBudgetThresholds(): List<Int> = listOf(
        budgetThreshold1.coerceIn(1, 200),
        budgetThreshold2.coerceIn(1, 200),
        budgetThreshold3.coerceIn(1, 200)
    ).distinct().sorted()

    fun isInQuietHours(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!quietHoursEnabled) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val startMinutes = quietStartHour.coerceIn(0, 23) * 60 + quietStartMinute.coerceIn(0, 59)
        val endMinutes = quietEndHour.coerceIn(0, 23) * 60 + quietEndMinute.coerceIn(0, 59)
        return if (startMinutes == endMinutes) {
            false
        } else if (startMinutes < endMinutes) {
            nowMinutes in startMinutes until endMinutes
        } else {
            // Spans midnight (e.g., 22:00 to 07:00)
            nowMinutes >= startMinutes || nowMinutes < endMinutes
        }
    }
}

class NotificationSettingsRepository(private val context: Context) {

    private val activeUidKey = stringPreferencesKey("active_notification_uid")

    private fun prefix(userId: String): String =
        userId.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(64).ifBlank { "default" }

    private fun boolKey(userId: String, name: String) = booleanPreferencesKey("${prefix(userId)}_$name")
    private fun intKey(userId: String, name: String) = intPreferencesKey("${prefix(userId)}_$name")
    private fun longKey(userId: String, name: String) = longPreferencesKey("${prefix(userId)}_$name")

    val activeNotificationUserId: Flow<String?> = context.notificationSettingsDataStore.data.map { prefs ->
        prefs[activeUidKey]?.takeIf { it.isNotBlank() }
    }

    suspend fun getActiveNotificationUserId(): String? = activeNotificationUserId.first()

    suspend fun setActiveNotificationUserId(userId: String?) {
        context.notificationSettingsDataStore.edit { prefs ->
            if (userId.isNullOrBlank()) {
                prefs.remove(activeUidKey)
            } else {
                prefs[activeUidKey] = userId
            }
        }
    }

    fun observeSettings(userId: String): Flow<NotificationSettings> =
        context.notificationSettingsDataStore.data.map { prefs ->
            readSettings(prefs, userId)
        }

    suspend fun getSettings(userId: String): NotificationSettings =
        observeSettings(userId).first()

    suspend fun saveSettings(userId: String, settings: NotificationSettings) {
        val sanitized = sanitize(settings)
        context.notificationSettingsDataStore.edit { prefs ->
            prefs[boolKey(userId, "master")] = sanitized.masterEnabled
            prefs[boolKey(userId, "payment")] = sanitized.paymentRemindersEnabled
            prefs[boolKey(userId, "labour")] = sanitized.labourRemindersEnabled
            prefs[boolKey(userId, "stock")] = sanitized.materialStockAlertsEnabled
            prefs[boolKey(userId, "budget")] = sanitized.budgetAlertsEnabled
            prefs[boolKey(userId, "deadline")] = sanitized.projectDeadlineRemindersEnabled
            prefs[boolKey(userId, "custom")] = sanitized.customRemindersEnabled
            prefs[intKey(userId, "default_hour")] = sanitized.defaultReminderHour
            prefs[intKey(userId, "default_min")] = sanitized.defaultReminderMinute
            prefs[intKey(userId, "days_payment")] = sanitized.daysBeforePaymentDue
            prefs[intKey(userId, "days_deadline")] = sanitized.daysBeforeProjectDeadline
            prefs[intKey(userId, "budget_t1")] = sanitized.budgetThreshold1
            prefs[intKey(userId, "budget_t2")] = sanitized.budgetThreshold2
            prefs[intKey(userId, "budget_t3")] = sanitized.budgetThreshold3
            prefs[boolKey(userId, "quiet_enabled")] = sanitized.quietHoursEnabled
            prefs[intKey(userId, "quiet_start_h")] = sanitized.quietStartHour
            prefs[intKey(userId, "quiet_start_m")] = sanitized.quietStartMinute
            prefs[intKey(userId, "quiet_end_h")] = sanitized.quietEndHour
            prefs[intKey(userId, "quiet_end_m")] = sanitized.quietEndMinute
            prefs[boolKey(userId, "sound")] = sanitized.soundEnabled
            prefs[boolKey(userId, "vibration")] = sanitized.vibrationEnabled
            prefs[longKey(userId, "updated_at")] =
                if (sanitized.updatedAt > 0L) sanitized.updatedAt else System.currentTimeMillis()
        }
    }

    private fun readSettings(prefs: Preferences, userId: String): NotificationSettings {
        return NotificationSettings(
            masterEnabled = prefs[boolKey(userId, "master")] ?: true,
            paymentRemindersEnabled = prefs[boolKey(userId, "payment")] ?: true,
            labourRemindersEnabled = prefs[boolKey(userId, "labour")] ?: true,
            materialStockAlertsEnabled = prefs[boolKey(userId, "stock")] ?: true,
            budgetAlertsEnabled = prefs[boolKey(userId, "budget")] ?: true,
            projectDeadlineRemindersEnabled = prefs[boolKey(userId, "deadline")] ?: true,
            customRemindersEnabled = prefs[boolKey(userId, "custom")] ?: true,
            defaultReminderHour = (prefs[intKey(userId, "default_hour")] ?: 9).coerceIn(0, 23),
            defaultReminderMinute = (prefs[intKey(userId, "default_min")] ?: 0).coerceIn(0, 59),
            daysBeforePaymentDue = (prefs[intKey(userId, "days_payment")] ?: 3).coerceIn(0, 60),
            daysBeforeProjectDeadline = (prefs[intKey(userId, "days_deadline")] ?: 7).coerceIn(0, 90),
            budgetThreshold1 = (prefs[intKey(userId, "budget_t1")] ?: 75).coerceIn(1, 200),
            budgetThreshold2 = (prefs[intKey(userId, "budget_t2")] ?: 90).coerceIn(1, 200),
            budgetThreshold3 = (prefs[intKey(userId, "budget_t3")] ?: 100).coerceIn(1, 200),
            quietHoursEnabled = prefs[boolKey(userId, "quiet_enabled")] ?: false,
            quietStartHour = (prefs[intKey(userId, "quiet_start_h")] ?: 22).coerceIn(0, 23),
            quietStartMinute = (prefs[intKey(userId, "quiet_start_m")] ?: 0).coerceIn(0, 59),
            quietEndHour = (prefs[intKey(userId, "quiet_end_h")] ?: 7).coerceIn(0, 23),
            quietEndMinute = (prefs[intKey(userId, "quiet_end_m")] ?: 0).coerceIn(0, 59),
            soundEnabled = prefs[boolKey(userId, "sound")] ?: true,
            vibrationEnabled = prefs[boolKey(userId, "vibration")] ?: true,
            updatedAt = prefs[longKey(userId, "updated_at")] ?: 0L
        )
    }

    companion object {
        fun sanitize(settings: NotificationSettings): NotificationSettings {
            val sorted = listOf(
                settings.budgetThreshold1.coerceIn(10, 150),
                settings.budgetThreshold2.coerceIn(10, 180),
                settings.budgetThreshold3.coerceIn(10, 200)
            ).sorted()
            return settings.copy(
                defaultReminderHour = settings.defaultReminderHour.coerceIn(0, 23),
                defaultReminderMinute = settings.defaultReminderMinute.coerceIn(0, 59),
                daysBeforePaymentDue = settings.daysBeforePaymentDue.coerceIn(0, 60),
                daysBeforeProjectDeadline = settings.daysBeforeProjectDeadline.coerceIn(0, 90),
                budgetThreshold1 = sorted[0],
                budgetThreshold2 = sorted[1],
                budgetThreshold3 = sorted[2],
                quietStartHour = settings.quietStartHour.coerceIn(0, 23),
                quietStartMinute = settings.quietStartMinute.coerceIn(0, 59),
                quietEndHour = settings.quietEndHour.coerceIn(0, 23),
                quietEndMinute = settings.quietEndMinute.coerceIn(0, 59)
            )
        }
    }
}
