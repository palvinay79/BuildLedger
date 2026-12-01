package com.example.data.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CloudSyncState {
    IDLE,
    SYNCING,
    SYNCED,
    LOCAL_ONLY,
    ERROR
}

data class CloudSyncStatus(
    val state: CloudSyncState = CloudSyncState.IDLE,
    val lastSyncedAtMillis: Long? = null,
    val summary: String = "",
    val errorMessage: String? = null
)

/**
 * Bidirectional sync contract layering Firebase Cloud Firestore on top of the
 * offline-first Room database without blocking local UI responsiveness.
 */
interface CloudSyncEngine {
    val isEnabled: Boolean
    val status: StateFlow<CloudSyncStatus>

    fun updateAccountMode(isGoogleAccount: Boolean)
    suspend fun syncAll(): Result<String>
    suspend fun pushPendingChanges(): Result<Unit>
    suspend fun pullRemoteChanges(): Result<Unit>

    fun scheduleProjectUpsert(projectId: Long)
    fun scheduleProjectDelete(projectSyncId: String)
    fun scheduleExpenseUpsert(expenseId: Long)
    fun scheduleExpenseDelete(expenseSyncId: String)
    fun scheduleCustomCategoryUpsert(categoryName: String)
    fun scheduleCustomCategoryDelete(categorySyncId: String)
    fun scheduleCustomCurrencyUpsert(code: String)
    fun scheduleCustomCurrencyDelete(code: String)
    fun scheduleMaterialUpsert(materialId: Long)
    fun scheduleMaterialDelete(projectSyncId: String, docId: String)
    fun scheduleMaterialTransactionUpsert(txId: Long)
    fun scheduleMaterialTransactionDelete(docId: String)
    fun scheduleWorkerUpsert(workerId: Long)
    fun scheduleWorkerDelete(docId: String)
    fun scheduleAttendanceUpsert(workerId: Long, dateKey: String)
    fun scheduleAttendanceDelete(docId: String)
    fun scheduleWorkerPaymentUpsert(paymentId: Long)
    fun scheduleWorkerPaymentDelete(docId: String)
    fun scheduleReminderUpsert(reminderSyncId: String)
    fun scheduleReminderDelete(reminderSyncId: String)
    fun scheduleNotificationUpsert(notificationSyncId: String)
    fun scheduleNotificationDelete(notificationSyncId: String)
    fun scheduleNotificationSettingsUpsert(userId: String)
    fun setOnSyncCompletedListener(listener: (suspend (String) -> Unit)?)
}

class OfflineOnlySyncEngine : CloudSyncEngine {
    override val isEnabled: Boolean = false
    private val _status = MutableStateFlow(CloudSyncStatus(state = CloudSyncState.LOCAL_ONLY))
    override val status: StateFlow<CloudSyncStatus> = _status.asStateFlow()

    override fun updateAccountMode(isGoogleAccount: Boolean) = Unit
    override suspend fun syncAll(): Result<String> = Result.success("Local storage only")
    override suspend fun pushPendingChanges(): Result<Unit> = Result.success(Unit)
    override suspend fun pullRemoteChanges(): Result<Unit> = Result.success(Unit)
    override fun scheduleProjectUpsert(projectId: Long) = Unit
    override fun scheduleProjectDelete(projectSyncId: String) = Unit
    override fun scheduleExpenseUpsert(expenseId: Long) = Unit
    override fun scheduleExpenseDelete(expenseSyncId: String) = Unit
    override fun scheduleCustomCategoryUpsert(categoryName: String) = Unit
    override fun scheduleCustomCategoryDelete(categorySyncId: String) = Unit
    override fun scheduleCustomCurrencyUpsert(code: String) = Unit
    override fun scheduleCustomCurrencyDelete(code: String) = Unit
    override fun scheduleMaterialUpsert(materialId: Long) = Unit
    override fun scheduleMaterialDelete(projectSyncId: String, docId: String) = Unit
    override fun scheduleMaterialTransactionUpsert(txId: Long) = Unit
    override fun scheduleMaterialTransactionDelete(docId: String) = Unit
    override fun scheduleWorkerUpsert(workerId: Long) = Unit
    override fun scheduleWorkerDelete(docId: String) = Unit
    override fun scheduleAttendanceUpsert(workerId: Long, dateKey: String) = Unit
    override fun scheduleAttendanceDelete(docId: String) = Unit
    override fun scheduleWorkerPaymentUpsert(paymentId: Long) = Unit
    override fun scheduleWorkerPaymentDelete(docId: String) = Unit
    override fun scheduleReminderUpsert(reminderSyncId: String) = Unit
    override fun scheduleReminderDelete(reminderSyncId: String) = Unit
    override fun scheduleNotificationUpsert(notificationSyncId: String) = Unit
    override fun scheduleNotificationDelete(notificationSyncId: String) = Unit
    override fun scheduleNotificationSettingsUpsert(userId: String) = Unit
    override fun setOnSyncCompletedListener(listener: (suspend (String) -> Unit)?) = Unit
}
