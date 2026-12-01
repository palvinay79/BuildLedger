package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

object NotificationCategory {
    const val PAYMENT = "PAYMENT"
    const val LABOUR = "LABOUR"
    const val STOCK = "STOCK"
    const val BUDGET = "BUDGET"
    const val DEADLINE = "DEADLINE"
    const val CUSTOM = "CUSTOM"

    val all = listOf(PAYMENT, LABOUR, STOCK, BUDGET, DEADLINE, CUSTOM)

    fun label(category: String): String = when (category) {
        PAYMENT -> "Payments"
        LABOUR -> "Labour"
        STOCK -> "Material Stock"
        BUDGET -> "Budget"
        DEADLINE -> "Deadlines"
        CUSTOM -> "Reminders"
        else -> category
    }
}

object ReminderRepeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val CUSTOM_DAYS = "CUSTOM_DAYS"

    val all = listOf(NONE, DAILY, WEEKLY, MONTHLY, CUSTOM_DAYS)

    fun label(repeatType: String, customDays: Int = 1): String = when (repeatType) {
        NONE -> "Does not repeat"
        DAILY -> "Daily"
        WEEKLY -> "Weekly"
        MONTHLY -> "Monthly"
        CUSTOM_DAYS -> if (customDays <= 1) "Every day" else "Every $customDays days"
        else -> "Does not repeat"
    }
}

object ReminderPriority {
    const val LOW = "LOW"
    const val MEDIUM = "MEDIUM"
    const val HIGH = "HIGH"

    val all = listOf(LOW, MEDIUM, HIGH)

    fun label(priority: String): String = when (priority) {
        LOW -> "Low"
        MEDIUM -> "Medium"
        HIGH -> "High"
        else -> "Medium"
    }
}

object ReminderStatus {
    const val ACTIVE = "ACTIVE"
    const val COMPLETED = "COMPLETED"
    const val CANCELLED = "CANCELLED"

    val all = listOf(ACTIVE, COMPLETED, CANCELLED)

    fun label(status: String): String = when (status) {
        ACTIVE -> "Active"
        COMPLETED -> "Completed"
        CANCELLED -> "Cancelled"
        else -> status
    }
}

object NotificationDestinationType {
    const val PROJECT = "PROJECT"
    const val EXPENSE = "EXPENSE"
    const val MATERIALS = "MATERIALS"
    const val LABOUR = "LABOUR"
    const val REMINDER = "REMINDER"
    const val DASHBOARD = "DASHBOARD"

    val all = listOf(PROJECT, EXPENSE, MATERIALS, LABOUR, REMINDER, DASHBOARD)
}

@Entity(
    tableName = "notifications",
    indices = [
        Index(value = ["syncId"], unique = true),
        Index(value = ["userId"]),
        Index(value = ["userId", "dedupKey"])
    ]
)
data class AppNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val userId: String,
    val dedupKey: String = "",
    val title: String,
    val description: String,
    val category: String,
    val projectId: Long? = null,
    val projectSyncId: String = "",
    val projectName: String = "",
    val relatedRecordId: String = "",
    val destinationType: String = NotificationDestinationType.DASHBOARD,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isDeleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reminders",
    indices = [
        Index(value = ["syncId"], unique = true),
        Index(value = ["userId"]),
        Index(value = ["projectId"])
    ]
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val userId: String,
    val title: String,
    val description: String = "",
    val projectId: Long? = null,
    val projectSyncId: String = "",
    val projectName: String = "",
    val scheduledAtMillis: Long,
    val repeatType: String = ReminderRepeat.NONE,
    val customRepeatDays: Int = 1,
    val priority: String = ReminderPriority.MEDIUM,
    val isEnabled: Boolean = true,
    val status: String = ReminderStatus.ACTIVE,
    val snoozedUntilMillis: Long? = null,
    val lastTriggeredAtMillis: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val effectiveTriggerMillis: Long
        get() = snoozedUntilMillis ?: scheduledAtMillis

    val isActionable: Boolean
        get() = status == ReminderStatus.ACTIVE && isEnabled
}

@Entity(
    tableName = "alert_condition_states",
    indices = [
        Index(value = ["userId"])
    ]
)
data class AlertConditionStateEntity(
    @PrimaryKey val conditionKey: String,
    val userId: String,
    val category: String,
    val isActive: Boolean,
    val triggerCount: Int = 1,
    val lastEvaluatedValue: String = "",
    val lastTriggeredAtMillis: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)
