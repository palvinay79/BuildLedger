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
 * Result of migrating existing local Room data to Firebase Cloud Firestore
 * under `/users/{uid}/...` and marking local records as `SyncStatus.SYNCED`.
 */
data class CloudMigrationReport(
    val uid: String,
    val migratedProjects: Int = 0,
    val migratedExpenses: Int = 0,
    val migratedCategories: Int = 0,
    val migratedCurrencies: Int = 0,
    val migratedMaterials: Int = 0,
    val migratedMaterialTransactions: Int = 0,
    val migratedWorkers: Int = 0,
    val migratedAttendance: Int = 0,
    val migratedWorkerPayments: Int = 0,
    val migratedReminders: Int = 0,
    val migratedNotifications: Int = 0,
    val migratedNotificationSettings: Int = 0,
    val verifiedInCloud: Boolean = false
) {
    val totalMigratedRecords: Int
        get() = migratedProjects +
            migratedExpenses +
            migratedCategories +
            migratedCurrencies +
            migratedMaterials +
            migratedMaterialTransactions +
            migratedWorkers +
            migratedAttendance +
            migratedWorkerPayments +
            migratedReminders +
            migratedNotifications +
            migratedNotificationSettings
}

/**
 * Abstraction for per-user cloud document storage under `/users/{uid}/{collectionName}/{docId}`.
 * Backed by Firebase Cloud Firestore in production (`FirestoreRemoteUserStore`).
 */
interface RemoteUserStore {
    suspend fun getCollection(uid: String, collectionName: String): List<Pair<String, Map<String, Any?>>>
    suspend fun getDocument(uid: String, collectionName: String, docId: String): Map<String, Any?>?
    suspend fun upsertDocument(
        uid: String,
        collectionName: String,
        docId: String,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    )
    suspend fun deleteDocument(uid: String, collectionName: String, docId: String)
    suspend fun deleteByProjectSyncId(uid: String, collectionName: String, projectSyncId: String)
}

/**
 * Bidirectional sync contract layering Firebase Cloud Firestore as the primary
 * database for all authenticated users (both Google Sign-In and Email/Password),
 * keeping Room as the fast offline cache.
 */
interface CloudSyncEngine {
    val isEnabled: Boolean
    val status: StateFlow<CloudSyncStatus>

    fun setAuthenticatedUser(uid: String?, isGoogleAccount: Boolean = true)
    fun recordLegacyUidForMigration(legacyUid: String, targetFirebaseUid: String)
    fun updateAccountMode(isGoogleAccount: Boolean)
    suspend fun migrateLocalDataToFirestore(uid: String? = null): Result<CloudMigrationReport>
    suspend fun syncAll(): Result<String>
    suspend fun pushPendingChanges(): Result<Unit>
    suspend fun pullRemoteChanges(): Result<Unit>
    suspend fun clearLocalUserData(uid: String)
    fun onConnectivityRestored()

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

    override fun setAuthenticatedUser(uid: String?, isGoogleAccount: Boolean) = Unit
    override fun recordLegacyUidForMigration(legacyUid: String, targetFirebaseUid: String) = Unit
    override fun updateAccountMode(isGoogleAccount: Boolean) = Unit
    override suspend fun migrateLocalDataToFirestore(uid: String?): Result<CloudMigrationReport> =
        Result.success(CloudMigrationReport(uid = uid.orEmpty(), verifiedInCloud = false))
    override suspend fun syncAll(): Result<String> = Result.success("Local storage only")
    override suspend fun pushPendingChanges(): Result<Unit> = Result.success(Unit)
    override suspend fun pullRemoteChanges(): Result<Unit> = Result.success(Unit)
    override suspend fun clearLocalUserData(uid: String) = Unit
    override fun onConnectivityRestored() = Unit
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
