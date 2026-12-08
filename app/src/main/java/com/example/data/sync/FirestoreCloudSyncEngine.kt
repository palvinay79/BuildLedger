package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.R
import com.example.data.auth.OperationType
import com.example.data.auth.handleFirestoreError
import com.example.data.local.AppNotificationEntity
import com.example.data.local.AttendanceStatus
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomCurrencyEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTransactionEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationDestinationType
import com.example.data.local.PayType
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.data.local.ReminderStatus
import com.example.data.local.SyncStatus
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.data.local.WorkerPaymentType
import com.example.data.local.WorkerRoleType
import com.example.data.repository.NotificationSettings
import com.example.data.repository.NotificationSettingsRepository
import com.example.domain.notifications.LocalNotificationPublisher
import com.example.domain.notifications.NotificationWorkScheduler
import com.example.domain.notifications.ReminderScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Production [RemoteUserStore] backed by Firebase Cloud Firestore under `/users/{uid}/...`.
 */
class FirestoreRemoteUserStore(
    private val db: FirebaseFirestore
) : RemoteUserStore {

    private fun userRoot(uid: String): DocumentReference = db.collection("users").document(uid)

    override suspend fun getCollection(
        uid: String,
        collectionName: String
    ): List<Pair<String, Map<String, Any?>>> {
        val snap = userRoot(uid).collection(collectionName).get().await()
        return snap.documents.mapNotNull { doc ->
            val data = doc.data ?: return@mapNotNull null
            doc.id to data
        }
    }

    override suspend fun getDocument(
        uid: String,
        collectionName: String,
        docId: String
    ): Map<String, Any?>? {
        val snap = userRoot(uid).collection(collectionName).document(docId).get().await()
        return if (snap.exists()) snap.data else null
    }

    override suspend fun upsertDocument(
        uid: String,
        collectionName: String,
        docId: String,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        val docRef = userRoot(uid).collection(collectionName).document(docId)
        val existing = docRef.get().await()
        if (existing.exists()) {
            val remoteUpdated = (existing.data?.get("clientUpdatedAt") as? Number)?.toLong() ?: 0L
            val localUpdated = (updateMap["clientUpdatedAt"] as? Number)?.toLong() ?: Long.MAX_VALUE
            if (localUpdated >= remoteUpdated) {
                docRef.update(updateMap).await()
            }
        } else {
            docRef.set(createMap).await()
        }
    }

    override suspend fun deleteDocument(uid: String, collectionName: String, docId: String) {
        userRoot(uid).collection(collectionName).document(docId).delete().await()
    }

    override suspend fun deleteByProjectSyncId(
        uid: String,
        collectionName: String,
        projectSyncId: String
    ) {
        val snap = userRoot(uid)
            .collection(collectionName)
            .whereEqualTo("projectSyncId", projectSyncId)
            .get()
            .await()
        for (doc in snap.documents) {
            doc.reference.delete().await()
        }
    }
}

class FirestoreCloudSyncEngine(
    context: Context,
    private val database: BuildLedgerDatabase,
    private val notificationSettingsRepository: NotificationSettingsRepository,
    customRemoteStore: RemoteUserStore? = null
) : CloudSyncEngine {

    private val appContext = context.applicationContext
    private val remoteStore: RemoteUserStore by lazy {
        customRemoteStore ?: FirestoreRemoteUserStore(
            FirebaseFirestore.getInstance(
                appContext.getString(R.string.firestore_database_id)
            )
        )
    }
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val syncMetaPrefs by lazy {
        appContext.getSharedPreferences(SYNC_META_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val projectDao = database.projectDao()
    private val categoryDao = database.categoryDao()
    private val expenseDao = database.expenseDao()
    private val customCurrencyDao = database.customCurrencyDao()
    private val materialDao = database.materialInventoryDao()
    private val labourDao = database.labourDao()
    private val notificationDao = database.notificationDao()
    private val reminderDao = database.reminderDao()

    @Volatile
    private var activeSessionUid: String? = null

    @Volatile
    private var pendingLegacyUidToMigrate: String? = null

    @Volatile
    private var onSyncCompletedListener: (suspend (String) -> Unit)? = null

    private val _status = MutableStateFlow(CloudSyncStatus())
    override val status: StateFlow<CloudSyncStatus> = _status.asStateFlow()

    override val isEnabled: Boolean
        get() = currentUid() != null

    init {
        registerConnectivityMonitor()
    }

    override fun setOnSyncCompletedListener(listener: (suspend (String) -> Unit)?) {
        onSyncCompletedListener = listener
    }

    override fun setAuthenticatedUser(uid: String?, isGoogleAccount: Boolean) {
        val firebaseUid = runCatching {
            Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val cleanUid = firebaseUid ?: uid?.trim()?.takeIf { it.isNotBlank() }
        activeSessionUid = cleanUid
        if (cleanUid != null) {
            if (_status.value.state == CloudSyncState.LOCAL_ONLY) {
                _status.value = CloudSyncStatus(
                    state = CloudSyncState.IDLE,
                    summary = "Ready to sync with Firebase Cloud"
                )
            }
        } else {
            _status.value = CloudSyncStatus(
                state = CloudSyncState.IDLE,
                summary = ""
            )
        }
    }

    override fun recordLegacyUidForMigration(legacyUid: String, targetFirebaseUid: String) {
        val cleanLegacy = legacyUid.trim()
        val cleanTarget = targetFirebaseUid.trim()
        if (cleanLegacy.isNotBlank() && cleanTarget.isNotBlank() && cleanLegacy != cleanTarget) {
            pendingLegacyUidToMigrate = cleanLegacy
            syncMetaPrefs.edit()
                .putString("legacy_uid_for_$cleanTarget", cleanLegacy)
                .apply()
        }
    }

    override fun updateAccountMode(isGoogleAccount: Boolean) {
        // Both Google Sign-In and Email/Password authenticated users now store and sync
        // their primary data in Firebase Cloud Firestore under Firebase.auth.currentUser.uid.
        if (currentUid() != null || isGoogleAccount) {
            if (_status.value.state == CloudSyncState.LOCAL_ONLY) {
                _status.value = CloudSyncStatus(
                    state = CloudSyncState.IDLE,
                    summary = "Ready to sync with Firebase Cloud"
                )
            }
        }
    }

    override suspend fun clearLocalUserData(uid: String) = syncMutex.withLock {
        activeSessionUid = null
        pendingLegacyUidToMigrate = null
        runCatching { projectDao.deleteAllProjects() }
        runCatching { database.supplierDao().deleteAllSuppliers() }
        runCatching {
            for (cat in categoryDao.getCustomCategoriesOnce()) {
                categoryDao.deleteCategory(cat)
            }
        }
        runCatching {
            for (cur in customCurrencyDao.getAllOnce()) {
                customCurrencyDao.deleteByCode(cur.code)
            }
        }
        if (uid.isNotBlank()) {
            val existingReminders = runCatching { reminderDao.getAllForUserOnce(uid) }.getOrDefault(emptyList())
            runCatching { ReminderScheduler(appContext).cancelAll(existingReminders) }
            runCatching { LocalNotificationPublisher(appContext).cancelAll() }
            runCatching { NotificationWorkScheduler.cancelAllChecks(appContext) }
            runCatching { notificationSettingsRepository.setActiveNotificationUserId(null) }
            runCatching { reminderDao.deleteAllForUser(uid) }
            runCatching { notificationDao.hardDeleteAllForUser(uid) }
            runCatching { database.alertConditionStateDao().deleteAllForUser(uid) }
        }
        runCatching { syncMetaPrefs.edit().clear().apply() }
        _status.value = CloudSyncStatus(state = CloudSyncState.IDLE, summary = "")
    }

    override fun onConnectivityRestored() {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                syncAll()
            }
        }
    }

    private fun registerConnectivityMonitor() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        onConnectivityRestored()
                    }

                    override fun onCapabilitiesChanged(
                        network: Network,
                        networkCapabilities: NetworkCapabilities
                    ) {
                        if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                            onConnectivityRestored()
                        }
                    }
                }
            )
        }
    }

    private fun currentUid(): String? {
        runCatching {
            Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        }.getOrNull()?.let { return it }
        return activeSessionUid?.takeIf { it.isNotBlank() }
    }

    private suspend fun hasPendingLocalChanges(uid: String): Boolean {
        if (projectDao.getUnsyncedProjectsOnce().isNotEmpty()) return true
        if (expenseDao.getUnsyncedExpensesWithDetailsOnce().isNotEmpty()) return true
        if (categoryDao.getUnsyncedCustomCategoriesOnce().isNotEmpty()) return true
        return false
    }

    /**
     * Ensures cross-account local cache isolation on shared devices while strictly
     * preserving and migrating any local data associated with previous deterministic (`usr_...`)
     * or legacy local user IDs into the user's real Firebase Auth UID.
     */
    private suspend fun prepareUserCacheForUid(uid: String) {
        val lastUid = syncMetaPrefs.getString(KEY_LAST_SYNCED_UID, null)?.takeIf { it.isNotBlank() }
        val recordedLegacyUid = pendingLegacyUidToMigrate
            ?: syncMetaPrefs.getString("legacy_uid_for_$uid", null)?.takeIf { it.isNotBlank() }

        val isLegacyUpgradeForCurrentUser =
            (recordedLegacyUid != null && (lastUid == null || lastUid == recordedLegacyUid)) ||
                (lastUid != null && lastUid != uid && lastUid.startsWith("usr_") && !uid.startsWith("usr_"))

        if (isLegacyUpgradeForCurrentUser) {
            val oldUid = recordedLegacyUid ?: lastUid.orEmpty()
            // Re-mark all local records for migration under the real Firebase UID without deleting any local data
            projectDao.markAllProjectsForMigration(SyncStatus.PENDING_UPLOAD)
            expenseDao.markAllExpensesForMigration(SyncStatus.PENDING_UPLOAD)
            categoryDao.markAllCustomCategoriesForMigration(SyncStatus.PENDING_UPLOAD)
            reminderDao.claimUnassignedReminders(uid, oldUid)
            notificationDao.claimUnassignedNotifications(uid, oldUid)
            pendingLegacyUidToMigrate = null
            syncMetaPrefs.edit().remove("legacy_uid_for_$uid").apply()
            return
        }

        if (lastUid != null && lastUid != uid) {
            val unsyncedProjects = projectDao.getUnsyncedProjectsOnce()
            val unsyncedExpenses = expenseDao.getUnsyncedExpensesWithDetailsOnce()
            if (unsyncedProjects.isEmpty() && unsyncedExpenses.isEmpty()) {
                // Previous user's records were 100% verified as SYNCED in Firestore.
                // Clear synced cache so the previous user's projects/expenses do not leak into the new user's session.
                projectDao.deleteAllSyncedProjects(SyncStatus.SYNCED)
                for (cat in categoryDao.getCustomCategoriesOnce()) {
                    if (cat.syncStatus == SyncStatus.SYNCED) {
                        categoryDao.deleteCategory(cat)
                    }
                }
                for (cur in customCurrencyDao.getAllOnce()) {
                    customCurrencyDao.deleteByCode(cur.code)
                }
            }
        }
    }

    override suspend fun migrateLocalDataToFirestore(uid: String?): Result<CloudMigrationReport> =
        syncMutex.withLock {
            val resolvedUid = uid?.trim()?.takeIf { it.isNotBlank() } ?: currentUid()
                ?: return@withLock Result.failure(IllegalStateException("No authenticated user UID available for migration"))
            activeSessionUid = resolvedUid
            return@withLock try {
                prepareUserCacheForUid(resolvedUid)
                // Reconcile remote records first when list access is available so any local record
                // that already exists in Firestore adopts its canonical syncId instead of creating
                // a duplicate Firestore document.
                runCatching { pullAllForUser(resolvedUid) }
                val report = executeLocalToCloudMigration(resolvedUid)
                syncMetaPrefs.edit().putString(KEY_LAST_SYNCED_UID, resolvedUid).apply()
                Result.success(report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "users/$resolvedUid")
                Result.failure(e)
            }
        }

    override suspend fun syncAll(): Result<String> = syncMutex.withLock {
        val uid = currentUid()
        if (uid == null) {
            _status.value = CloudSyncStatus(
                state = CloudSyncState.IDLE,
                summary = "Sign in to sync with Firebase Cloud"
            )
            return@withLock Result.success("No active user session")
        }

        _status.value = _status.value.copy(state = CloudSyncState.SYNCING, errorMessage = null)
        return@withLock try {
            prepareUserCacheForUid(uid)
            // Step 1: Pull and reconcile remote records under /users/{uid}/... first.
            // If a local record is unsynced and newer than remote, pullAllForUser preserves the local
            // version so Step 2 pushes it; if an identical natural-key record already exists in Firestore,
            // pullAllForUser links the local row to the canonical remote syncId without duplicating it.
            val pulled = pullAllForUser(uid)
            // Step 2: Push all unsynced/pending local records to Firestore and mark them SYNCED.
            val migrationReport = executeLocalToCloudMigration(uid)
            val pushed = migrationReport.totalMigratedRecords
            syncMetaPrefs.edit().putString(KEY_LAST_SYNCED_UID, uid).apply()
            runCatching { onSyncCompletedListener?.invoke(uid) }
            val summary = buildSummary(pulled, pushed)
            _status.value = CloudSyncStatus(
                state = CloudSyncState.SYNCED,
                lastSyncedAtMillis = System.currentTimeMillis(),
                summary = summary,
                errorMessage = null
            )
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            val msg = e.localizedMessage ?: "Cloud sync paused — changes are safely stored on device."
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                errorMessage = msg
            )
            Result.failure(e)
        }
    }

    override suspend fun pushPendingChanges(): Result<Unit> = syncMutex.withLock {
        val uid = currentUid() ?: return@withLock Result.success(Unit)
        return@withLock try {
            executeLocalToCloudMigration(uid)
            syncMetaPrefs.edit().putString(KEY_LAST_SYNCED_UID, uid).apply()
            markSyncedNow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    override suspend fun pullRemoteChanges(): Result<Unit> = syncMutex.withLock {
        val uid = currentUid() ?: return@withLock Result.success(Unit)
        return@withLock try {
            pullAllForUser(uid)
            syncMetaPrefs.edit().putString(KEY_LAST_SYNCED_UID, uid).apply()
            markSyncedNow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Incremental background hooks triggered by repositories after Room writes
    // -------------------------------------------------------------------------

    override fun scheduleProjectUpsert(projectId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val project = projectDao.getProjectById(projectId) ?: return@launch
                pushProjectDoc(uid, project)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/projects")
            }
        }
    }

    override fun scheduleProjectDelete(projectSyncId: String) {
        val uid = currentUid() ?: return
        val docId = sanitizeId(projectSyncId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "projects", docId)
                // Also clean up dependent cloud records for that project
                remoteStore.deleteByProjectSyncId(uid, "expenses", docId)
                remoteStore.deleteByProjectSyncId(uid, "materials", docId)
                remoteStore.deleteByProjectSyncId(uid, "material_transactions", docId)
                remoteStore.deleteByProjectSyncId(uid, "workers", docId)
                remoteStore.deleteByProjectSyncId(uid, "worker_attendance", docId)
                remoteStore.deleteByProjectSyncId(uid, "worker_payments", docId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/projects/$docId")
            }
        }
    }

    override fun scheduleExpenseUpsert(expenseId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val detail = expenseDao.getExpenseById(expenseId) ?: return@launch
                val project = detail.project ?: projectDao.getProjectById(detail.expense.projectId) ?: return@launch
                if (project.syncStatus != SyncStatus.SYNCED) {
                    pushProjectDoc(uid, project)
                }
                pushExpenseDoc(uid, detail, sanitizeId(project.syncId))
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/expenses")
            }
        }
    }

    override fun scheduleExpenseDelete(expenseSyncId: String) {
        val uid = currentUid() ?: return
        val docId = sanitizeId(expenseSyncId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "expenses", docId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/expenses/$docId")
            }
        }
    }

    override fun scheduleCustomCategoryUpsert(categoryName: String) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val cat = categoryDao.getByName(categoryName) ?: return@launch
                if (!cat.isDefault) {
                    pushCustomCategoryDoc(uid, cat)
                    markSyncedNow()
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/custom_categories")
            }
        }
    }

    override fun scheduleCustomCategoryDelete(categorySyncId: String) {
        val uid = currentUid() ?: return
        val docId = sanitizeId(categorySyncId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "custom_categories", docId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/custom_categories/$docId")
            }
        }
    }

    override fun scheduleCustomCurrencyUpsert(code: String) {
        val uid = currentUid() ?: return
        val clean = code.trim().uppercase(Locale.US)
        syncScope.launch {
            runCatching {
                val entity = customCurrencyDao.getAllOnce().firstOrNull { it.code.equals(clean, ignoreCase = true) }
                    ?: return@launch
                pushCustomCurrencyDoc(uid, entity)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/custom_currencies/$clean")
            }
        }
    }

    override fun scheduleCustomCurrencyDelete(code: String) {
        val uid = currentUid() ?: return
        val clean = sanitizeId(code.trim().uppercase(Locale.US))
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "custom_currencies", clean)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/custom_currencies/$clean")
            }
        }
    }

    override fun scheduleMaterialUpsert(materialId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val item = materialDao.getMaterialById(materialId) ?: return@launch
                val project = projectDao.getProjectById(item.projectId) ?: return@launch
                if (project.syncStatus != SyncStatus.SYNCED) {
                    pushProjectDoc(uid, project)
                }
                pushMaterialDoc(uid, item, sanitizeId(project.syncId))
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/materials")
            }
        }
    }

    override fun scheduleMaterialDelete(projectSyncId: String, docId: String) {
        val uid = currentUid() ?: return
        val cleanDocId = sanitizeId(docId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "materials", cleanDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/materials/$cleanDocId")
            }
        }
    }

    override fun scheduleMaterialTransactionUpsert(txId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val tx = materialDao.getTransactionById(txId) ?: return@launch
                val project = projectDao.getProjectById(tx.projectId) ?: return@launch
                val material = materialDao.getMaterialById(tx.materialId) ?: return@launch
                val projSyncId = sanitizeId(project.syncId)
                val matDocId = materialDocId(projSyncId, material)
                pushMaterialTxDoc(uid, tx, projSyncId, matDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/material_transactions")
            }
        }
    }

    override fun scheduleMaterialTransactionDelete(docId: String) {
        val uid = currentUid() ?: return
        val cleanDocId = sanitizeId(docId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "material_transactions", cleanDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/material_transactions/$cleanDocId")
            }
        }
    }

    override fun scheduleWorkerUpsert(workerId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val worker = labourDao.getWorkerById(workerId) ?: return@launch
                val project = projectDao.getProjectById(worker.projectId) ?: return@launch
                if (project.syncStatus != SyncStatus.SYNCED) {
                    pushProjectDoc(uid, project)
                }
                pushWorkerDoc(uid, worker, sanitizeId(project.syncId))
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/workers")
            }
        }
    }

    override fun scheduleWorkerDelete(docId: String) {
        val uid = currentUid() ?: return
        val cleanDocId = sanitizeId(docId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "workers", cleanDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/workers/$cleanDocId")
            }
        }
    }

    override fun scheduleAttendanceUpsert(workerId: Long, dateKey: String) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val att = labourDao.getAttendanceByWorkerAndDate(workerId, dateKey) ?: return@launch
                val worker = labourDao.getWorkerById(workerId) ?: return@launch
                val project = projectDao.getProjectById(att.projectId) ?: return@launch
                val projSyncId = sanitizeId(project.syncId)
                val wrkDocId = workerDocId(projSyncId, worker)
                pushAttendanceDoc(uid, att, projSyncId, wrkDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/worker_attendance")
            }
        }
    }

    override fun scheduleAttendanceDelete(docId: String) {
        val uid = currentUid() ?: return
        val cleanDocId = sanitizeId(docId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "worker_attendance", cleanDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/worker_attendance/$cleanDocId")
            }
        }
    }

    override fun scheduleWorkerPaymentUpsert(paymentId: Long) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val pay = labourDao.getPaymentById(paymentId) ?: return@launch
                val worker = labourDao.getWorkerById(pay.workerId) ?: return@launch
                val project = projectDao.getProjectById(pay.projectId) ?: return@launch
                val projSyncId = sanitizeId(project.syncId)
                val wrkDocId = workerDocId(projSyncId, worker)
                pushWorkerPaymentDoc(uid, pay, projSyncId, wrkDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/worker_payments")
            }
        }
    }

    override fun scheduleWorkerPaymentDelete(docId: String) {
        val uid = currentUid() ?: return
        val cleanDocId = sanitizeId(docId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "worker_payments", cleanDocId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/worker_payments/$cleanDocId")
            }
        }
    }

    override fun scheduleReminderUpsert(reminderSyncId: String) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val reminder = reminderDao.getBySyncId(reminderSyncId) ?: return@launch
                if (reminder.userId != uid) return@launch
                pushReminderDoc(uid, reminder)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/reminders")
            }
        }
    }

    override fun scheduleReminderDelete(reminderSyncId: String) {
        val uid = currentUid() ?: return
        val docId = sanitizeId(reminderSyncId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "reminders", docId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/reminders/$docId")
            }
        }
    }

    override fun scheduleNotificationUpsert(notificationSyncId: String) {
        val uid = currentUid() ?: return
        syncScope.launch {
            runCatching {
                val notif = notificationDao.getBySyncId(notificationSyncId) ?: return@launch
                if (notif.userId != uid) return@launch
                pushNotificationDoc(uid, notif)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/notifications")
            }
        }
    }

    override fun scheduleNotificationDelete(notificationSyncId: String) {
        val uid = currentUid() ?: return
        val docId = sanitizeId(notificationSyncId)
        syncScope.launch {
            runCatching {
                remoteStore.deleteDocument(uid, "notifications", docId)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.DELETE, "users/$uid/notifications/$docId")
            }
        }
    }

    override fun scheduleNotificationSettingsUpsert(userId: String) {
        val uid = currentUid() ?: return
        if (uid != userId) return
        syncScope.launch {
            runCatching {
                val settings = notificationSettingsRepository.getSettings(uid)
                pushNotificationSettingsDoc(uid, settings)
                markSyncedNow()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.WRITE, "users/$uid/notification_settings/default")
            }
        }
    }

    // -------------------------------------------------------------------------
    // Full Pull (Cloud -> Room) & Full Migration/Push (Room -> Cloud)
    // -------------------------------------------------------------------------

    private fun projectNaturalSignature(
        name: String,
        projectType: String,
        clientName: String,
        startDateMillis: Long,
        estimatedBudget: Double
    ): String {
        val base = SyncConflictAndMigrationHelper.projectSignature(name, startDateMillis, estimatedBudget)
        return "$base|${projectType.trim().lowercase(Locale.US)}|${clientName.trim().lowercase(Locale.US)}"
    }

    private suspend fun pullAllForUser(uid: String): Int {
        var mergedCount = 0

        // 1. Custom Categories
        val catDocs = remoteStore.getCollection(uid, "custom_categories")
        for ((docId, data) in catDocs) {
            val remoteSyncId = sanitizeId((data["syncId"] as? String)?.ifBlank { docId } ?: docId)
            val name = (data["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) continue
            val existing = categoryDao.getByName(name)
            if (existing == null) {
                runCatching {
                    categoryDao.insertCategory(
                        CategoryEntity(
                            syncId = remoteSyncId,
                            name = name,
                            iconKey = (data["iconKey"] as? String).orEmpty().ifBlank { "custom" },
                            colorHex = (data["colorHex"] as? Number)?.toLong() ?: 0xFFC8521D,
                            isDefault = false,
                            updatedAt = (data["clientUpdatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                            syncStatus = SyncStatus.SYNCED
                        )
                    )
                    mergedCount++
                }
            } else if (!existing.isDefault) {
                categoryDao.updateCategorySyncIdAndStatus(existing.id, remoteSyncId, SyncStatus.SYNCED)
            }
        }

        // 2. Custom Currencies
        val curDocs = remoteStore.getCollection(uid, "custom_currencies")
        for ((_, data) in curDocs) {
            val code = (data["code"] as? String)?.trim()?.uppercase(Locale.US).orEmpty()
            val symbol = (data["symbol"] as? String).orEmpty()
            val name = (data["name"] as? String).orEmpty()
            if (code.length !in 2..6 || symbol.isBlank() || name.isBlank()) continue
            val alreadyExists = customCurrencyDao.getAllOnce().any { it.code.equals(code, ignoreCase = true) }
            customCurrencyDao.upsert(
                CustomCurrencyEntity(
                    code = code,
                    symbol = symbol,
                    name = name,
                    createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                )
            )
            if (!alreadyExists) mergedCount++
        }

        // 3. Projects
        val projectSyncToLocalId = mutableMapOf<String, Long>()
        val allLocalProjects = projectDao.getAllProjectsOnce().toMutableList()
        allLocalProjects.forEach { projectSyncToLocalId[sanitizeId(it.syncId)] = it.id }

        val projDocs = remoteStore.getCollection(uid, "projects")
        // Sort remote project documents by clientUpdatedAt descending so canonical/latest syncId is processed first
        val sortedProjDocs = projDocs.sortedByDescending { (_, data) ->
            (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
        }
        for ((docId, data) in sortedProjDocs) {
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { docId } ?: docId)
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val remoteName = (data["name"] as? String)?.ifBlank { "Untitled Project" } ?: "Untitled Project"
            val remoteType = (data["projectType"] as? String).orEmpty()
            val remoteClient = (data["clientName"] as? String).orEmpty()
            val remoteStart = (data["startDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val remoteBudget = (data["estimatedBudget"] as? Number)?.toDouble() ?: 0.0
            val remoteSig = projectNaturalSignature(
                name = remoteName,
                projectType = remoteType,
                clientName = remoteClient,
                startDateMillis = remoteStart,
                estimatedBudget = remoteBudget
            )

            // Match by exact (or sanitized) syncId first; if not found, match an existing local twin
            // with the same natural project signature so pre-migration local projects adopt the canonical
            // remote syncId instead of inserting a duplicate second project row.
            val existingBySyncId = projectDao.getProjectBySyncId(syncId)
                ?: allLocalProjects.firstOrNull { sanitizeId(it.syncId) == syncId }
            val existingByNaturalTwin = if (existingBySyncId == null) {
                allLocalProjects.firstOrNull { local ->
                    projectNaturalSignature(
                        name = local.name,
                        projectType = local.projectType,
                        clientName = local.clientName,
                        startDateMillis = local.startDateMillis,
                        estimatedBudget = local.estimatedBudget
                    ) == remoteSig
                }
            } else null

            val existing = existingBySyncId ?: existingByNaturalTwin
            val canonicalSyncId = if (existingBySyncId != null) {
                syncId
            } else if (existingByNaturalTwin != null && existingByNaturalTwin.syncStatus == SyncStatus.SYNCED) {
                // Local row was already synced under a canonical syncId; map this duplicate remote docId
                // to the same local project ID without inserting a second project row in Room!
                projectSyncToLocalId[syncId] = existingByNaturalTwin.id
                if (remoteUpdated > existingByNaturalTwin.updatedAt) {
                    val updatedExisting = ProjectEntity(
                        id = existingByNaturalTwin.id,
                        syncId = sanitizeId(existingByNaturalTwin.syncId),
                        name = remoteName,
                        projectType = remoteType,
                        address = (data["address"] as? String).orEmpty(),
                        clientName = remoteClient,
                        contactNumber = (data["contactNumber"] as? String).orEmpty(),
                        startDateMillis = remoteStart,
                        expectedCompletionDateMillis = (data["expectedCompletionDateMillis"] as? Number)?.toLong()
                            ?: existingByNaturalTwin.expectedCompletionDateMillis,
                        estimatedBudget = remoteBudget,
                        currencyCode = (data["currencyCode"] as? String)?.ifBlank { "USD" } ?: "USD",
                        description = (data["description"] as? String).orEmpty(),
                        isArchived = (data["archived"] as? Boolean) ?: false,
                        createdAt = existingByNaturalTwin.createdAt,
                        updatedAt = remoteUpdated,
                        syncStatus = SyncStatus.SYNCED
                    )
                    projectDao.updateProject(updatedExisting)
                    val idx = allLocalProjects.indexOfFirst { it.id == existingByNaturalTwin.id }
                    if (idx >= 0) allLocalProjects[idx] = updatedExisting
                }
                continue
            } else {
                syncId
            }

            val entity = ProjectEntity(
                id = existing?.id ?: 0L,
                syncId = canonicalSyncId,
                name = remoteName,
                projectType = remoteType,
                address = (data["address"] as? String).orEmpty(),
                clientName = remoteClient,
                contactNumber = (data["contactNumber"] as? String).orEmpty(),
                startDateMillis = remoteStart,
                expectedCompletionDateMillis = (data["expectedCompletionDateMillis"] as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                estimatedBudget = remoteBudget,
                currencyCode = (data["currencyCode"] as? String)?.ifBlank { "USD" } ?: "USD",
                description = (data["description"] as? String).orEmpty(),
                isArchived = (data["archived"] as? Boolean) ?: false,
                createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: (existing?.createdAt ?: System.currentTimeMillis()),
                updatedAt = if (remoteUpdated > 0L) remoteUpdated else System.currentTimeMillis(),
                syncStatus = SyncStatus.SYNCED
            )

            val localId = if (existing == null) {
                mergedCount++
                val insertedId = projectDao.insertProject(entity)
                allLocalProjects.add(entity.copy(id = insertedId))
                insertedId
            } else if (existingByNaturalTwin != null && existing.syncStatus != SyncStatus.SYNCED) {
                // Unsynced local twin of an existing cloud project: adopt canonical remote syncId
                if (remoteUpdated >= existing.updatedAt) {
                    projectDao.updateProject(entity)
                    val idx = allLocalProjects.indexOfFirst { it.id == existing.id }
                    if (idx >= 0) allLocalProjects[idx] = entity
                } else {
                    // Local twin has newer offline edits: adopt canonical remote syncId and keep PENDING_UPLOAD
                    val adopted = existing.copy(syncId = canonicalSyncId, syncStatus = SyncStatus.PENDING_UPLOAD)
                    projectDao.updateProject(adopted)
                    val idx = allLocalProjects.indexOfFirst { it.id == existing.id }
                    if (idx >= 0) allLocalProjects[idx] = adopted
                }
                existing.id
            } else if (remoteUpdated > existing.updatedAt ||
                (remoteUpdated == existing.updatedAt && existing.syncStatus == SyncStatus.SYNCED)
            ) {
                projectDao.updateProject(entity)
                val idx = allLocalProjects.indexOfFirst { it.id == existing.id }
                if (idx >= 0) allLocalProjects[idx] = entity
                existing.id
            } else {
                existing.id
            }
            projectSyncToLocalId[syncId] = localId
            projectSyncToLocalId[canonicalSyncId] = localId
        }

        // 4. Expenses
        val allLocalExpenses = expenseDao.getAllExpensesWithDetailsOnce().toMutableList()
        val expDocs = remoteStore.getCollection(uid, "expenses")
        for ((docId, data) in expDocs) {
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { docId } ?: docId)
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val remoteTitle = (data["title"] as? String)?.ifBlank { "Expense" } ?: "Expense"
            val remoteSupplier = (data["supplierName"] as? String).orEmpty()
            val remoteDate = (data["expenseDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val remoteTotal = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0
            val remoteTotalCents = kotlin.math.round(remoteTotal * 100.0).toLong()

            val existingBySyncId = expenseDao.getExpenseBySyncId(syncId)
                ?: allLocalExpenses.firstOrNull { sanitizeId(it.expense.syncId) == syncId }
            val existingByNaturalTwin = if (existingBySyncId == null) {
                allLocalExpenses.firstOrNull { detail ->
                    val e = detail.expense
                    e.projectId == localProjectId &&
                        e.title.trim().equals(remoteTitle.trim(), ignoreCase = true) &&
                        e.supplierName.trim().equals(remoteSupplier.trim(), ignoreCase = true) &&
                        e.expenseDateMillis == remoteDate &&
                        kotlin.math.round(e.totalAmount * 100.0).toLong() == remoteTotalCents
                }
            } else null

            val existing = existingBySyncId ?: existingByNaturalTwin
            if (existing != null && existing.expense.updatedAt > remoteUpdated) {
                if (existingByNaturalTwin != null && existing.expense.syncStatus != SyncStatus.SYNCED) {
                    // Adopt remote canonical syncId so pushing updates the existing document rather than duplicating
                    expenseDao.updateExpenseSyncIdAndStatus(existing.expense.id, syncId, SyncStatus.PENDING_UPLOAD)
                }
                continue
            }
            if (existingByNaturalTwin != null && existingByNaturalTwin.expense.syncStatus == SyncStatus.SYNCED &&
                existingByNaturalTwin.expense.updatedAt >= remoteUpdated
            ) {
                continue
            }

            val categoryName = (data["categoryName"] as? String).orEmpty().ifBlank { "Miscellaneous" }
            val category = categoryDao.getByName(categoryName)
            val rawStatus = (data["paymentStatus"] as? String).orEmpty()
            val safeStatus = if (rawStatus in PaymentStatus.all) rawStatus else PaymentStatus.PAID

            val resolvedSyncId = existingBySyncId?.expense?.syncId?.let { sanitizeId(it) } ?: syncId
            val expense = ExpenseEntity(
                id = existing?.expense?.id ?: 0L,
                syncId = resolvedSyncId,
                projectId = localProjectId,
                categoryId = category?.id,
                categoryNameSnapshot = category?.name ?: categoryName,
                supplierId = existing?.expense?.supplierId,
                supplierName = remoteSupplier,
                supplierContact = (data["supplierContact"] as? String).orEmpty(),
                referenceNumber = (data["referenceNumber"] as? String).orEmpty(),
                expenseDateMillis = remoteDate,
                title = remoteTitle,
                description = (data["description"] as? String).orEmpty(),
                subtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0,
                discount = (data["discount"] as? Number)?.toDouble() ?: 0.0,
                taxPercentage = (data["taxPercentage"] as? Number)?.toDouble() ?: 0.0,
                taxAmount = (data["taxAmount"] as? Number)?.toDouble() ?: 0.0,
                transportationCharges = (data["transportationCharges"] as? Number)?.toDouble() ?: 0.0,
                totalAmount = remoteTotal,
                paidAmount = (data["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                paymentMethod = (data["paymentMethod"] as? String).orEmpty().ifBlank { "Cash" },
                paymentStatus = safeStatus,
                notes = (data["notes"] as? String).orEmpty(),
                createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: (existing?.expense?.createdAt ?: System.currentTimeMillis()),
                updatedAt = if (remoteUpdated > 0L) remoteUpdated else System.currentTimeMillis(),
                syncStatus = SyncStatus.SYNCED
            )

            val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
            val items = rawItems.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                ExpenseItemEntity(
                    itemName = (map["itemName"] as? String).orEmpty().ifBlank { expense.title },
                    description = (map["description"] as? String).orEmpty(),
                    quantity = (map["quantity"] as? Number)?.toDouble() ?: 1.0,
                    unit = (map["unit"] as? String).orEmpty().ifBlank { "Unit" },
                    ratePerUnit = (map["ratePerUnit"] as? Number)?.toDouble() ?: 0.0,
                    lineTotal = (map["lineTotal"] as? Number)?.toDouble() ?: 0.0
                )
            }

            if (existing == null || remoteUpdated > existing.expense.updatedAt || existingByNaturalTwin != null) {
                val savedId = expenseDao.saveExpenseWithItems(expense, items, recordInitialPayment = true)
                expenseDao.updateExpenseSyncIdAndStatus(savedId, resolvedSyncId, SyncStatus.SYNCED)
                val refreshed = expenseDao.getExpenseById(savedId)
                if (refreshed != null) {
                    val idx = allLocalExpenses.indexOfFirst { it.expense.id == savedId }
                    if (idx >= 0) allLocalExpenses[idx] = refreshed else allLocalExpenses.add(refreshed)
                }
                if (existing == null) mergedCount++
            } else if (existing.expense.syncStatus != SyncStatus.SYNCED) {
                expenseDao.updateExpenseSyncIdAndStatus(existing.expense.id, resolvedSyncId, SyncStatus.SYNCED)
            }
        }

        // 5. Materials
        val materialDocToLocalId = mutableMapOf<String, Long>()
        val existingMaterials = materialDao.getAllMaterialsOnce()
        val projLocalToSync = mutableMapOf<Long, String>()
        projectDao.getAllProjectsOnce().forEach { projLocalToSync[it.id] = sanitizeId(it.syncId) }
        projectSyncToLocalId.forEach { (syncIdKey, localIdVal) ->
            projLocalToSync.putIfAbsent(localIdVal, syncIdKey)
        }
        existingMaterials.forEach { mat ->
            val pSync = projLocalToSync[mat.projectId]
            if (pSync != null) {
                materialDocToLocalId[materialDocId(pSync, mat)] = mat.id
            }
        }

        val matDocs = remoteStore.getCollection(uid, "materials")
        for ((rawDocId, data) in matDocs) {
            val docId = sanitizeId((data["docId"] as? String)?.ifBlank { rawDocId } ?: rawDocId)
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val name = (data["name"] as? String).orEmpty().ifBlank { continue }
            val unit = (data["unit"] as? String).orEmpty().ifBlank { "Units" }
            val remoteCreated = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: remoteCreated

            val existing = materialDao.getMaterialsForProjectOnce(localProjectId).firstOrNull {
                it.name.equals(name, ignoreCase = true) && it.unit.equals(unit, ignoreCase = true)
            }
            val localId = if (existing == null) {
                mergedCount++
                materialDao.insertMaterial(
                    MaterialItemEntity(
                        projectId = localProjectId,
                        name = name,
                        unit = unit,
                        iconKey = (data["iconKey"] as? String).orEmpty().ifBlank { "misc" },
                        lowStockThreshold = (data["lowStockThreshold"] as? Number)?.toDouble() ?: 0.0,
                        defaultSupplier = (data["defaultSupplier"] as? String).orEmpty(),
                        lastUnitPrice = (data["lastUnitPrice"] as? Number)?.toDouble() ?: 0.0,
                        createdAt = remoteCreated,
                        updatedAt = remoteUpdated
                    )
                )
            } else {
                if (remoteUpdated > existing.updatedAt) {
                    materialDao.updateMaterial(
                        existing.copy(
                            iconKey = (data["iconKey"] as? String).orEmpty().ifBlank { existing.iconKey },
                            lowStockThreshold = (data["lowStockThreshold"] as? Number)?.toDouble() ?: existing.lowStockThreshold,
                            defaultSupplier = (data["defaultSupplier"] as? String).orEmpty(),
                            lastUnitPrice = (data["lastUnitPrice"] as? Number)?.toDouble() ?: existing.lastUnitPrice,
                            updatedAt = remoteUpdated
                        )
                    )
                }
                existing.id
            }
            materialDocToLocalId[docId] = localId
            val canonicalProjSync = projLocalToSync[localProjectId] ?: projSyncId
            val canonicalMatDocId = materialDocId(
                canonicalProjSync,
                MaterialItemEntity(projectId = localProjectId, name = name, unit = unit)
            )
            materialDocToLocalId[canonicalMatDocId] = localId
        }

        // 6. Material Transactions
        val existingTxs = materialDao.getAllTransactionsOnce()
        val txSignatures = existingTxs.map {
            "${it.materialId}|${it.type}|${it.quantity}|${it.transactionDateMillis}|${it.createdAt}"
        }.toMutableSet()

        val mtxDocs = remoteStore.getCollection(uid, "material_transactions")
        for ((_, data) in mtxDocs) {
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val matDocId = sanitizeId((data["materialDocId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val localMatId = materialDocToLocalId[matDocId] ?: continue
            val rawType = (data["type"] as? String).orEmpty()
            val safeType = if (rawType == MaterialTxType.CONSUME) MaterialTxType.CONSUME else MaterialTxType.PURCHASE
            val qty = (data["quantity"] as? Number)?.toDouble() ?: 0.0
            val dateMillis = (data["transactionDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val created = (data["clientCreatedAt"] as? Number)?.toLong() ?: dateMillis
            val sig = "$localMatId|$safeType|$qty|$dateMillis|$created"
            if (sig in txSignatures) continue

            materialDao.insertTransaction(
                MaterialTransactionEntity(
                    materialId = localMatId,
                    projectId = localProjectId,
                    type = safeType,
                    quantity = qty,
                    unitPrice = (data["unitPrice"] as? Number)?.toDouble() ?: 0.0,
                    totalCost = (data["totalCost"] as? Number)?.toDouble() ?: 0.0,
                    supplierName = (data["supplierName"] as? String).orEmpty(),
                    transactionDateMillis = dateMillis,
                    notes = (data["notes"] as? String).orEmpty(),
                    createdAt = created
                )
            )
            txSignatures.add(sig)
            mergedCount++
        }

        // 7. Workers & Contractors
        val workerDocToLocalId = mutableMapOf<String, Long>()
        val allLocalWorkers = labourDao.getAllWorkersOnce().toMutableList()
        allLocalWorkers.forEach { w ->
            val pSync = projLocalToSync[w.projectId]
            if (pSync != null) {
                workerDocToLocalId[workerDocId(pSync, w)] = w.id
            }
        }

        val wrkDocs = remoteStore.getCollection(uid, "workers")
        for ((rawDocId, data) in wrkDocs) {
            val docId = sanitizeId((data["docId"] as? String)?.ifBlank { rawDocId } ?: rawDocId)
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val name = (data["name"] as? String).orEmpty().ifBlank { continue }
            val remoteCreated = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: remoteCreated
            val rawRole = (data["roleType"] as? String).orEmpty()
            val safeRole = if (rawRole == WorkerRoleType.CONTRACTOR) WorkerRoleType.CONTRACTOR else WorkerRoleType.WORKER
            val rawPay = (data["payType"] as? String).orEmpty()
            val safePay = if (rawPay == PayType.CONTRACT_RATE) PayType.CONTRACT_RATE else PayType.DAILY_WAGE

            val existing = allLocalWorkers.firstOrNull {
                it.projectId == localProjectId &&
                    it.name.equals(name, ignoreCase = true) &&
                    (it.createdAt == remoteCreated || it.roleType == safeRole)
            }
            val localId = if (existing == null) {
                mergedCount++
                val insertedId = labourDao.insertWorker(
                    WorkerEntity(
                        projectId = localProjectId,
                        name = name,
                        phone = (data["phone"] as? String).orEmpty(),
                        trade = (data["trade"] as? String).orEmpty().ifBlank { "General Labour" },
                        roleType = safeRole,
                        payType = safePay,
                        rate = (data["rate"] as? Number)?.toDouble() ?: 0.0,
                        isActive = (data["active"] as? Boolean) ?: true,
                        notes = (data["notes"] as? String).orEmpty(),
                        createdAt = remoteCreated,
                        updatedAt = remoteUpdated
                    )
                )
                allLocalWorkers.add(
                    WorkerEntity(
                        id = insertedId,
                        projectId = localProjectId,
                        name = name,
                        roleType = safeRole,
                        payType = safePay,
                        createdAt = remoteCreated,
                        updatedAt = remoteUpdated
                    )
                )
                insertedId
            } else {
                if (remoteUpdated > existing.updatedAt) {
                    labourDao.updateWorker(
                        existing.copy(
                            phone = (data["phone"] as? String).orEmpty(),
                            trade = (data["trade"] as? String).orEmpty().ifBlank { existing.trade },
                            roleType = safeRole,
                            payType = safePay,
                            rate = (data["rate"] as? Number)?.toDouble() ?: existing.rate,
                            isActive = (data["active"] as? Boolean) ?: existing.isActive,
                            notes = (data["notes"] as? String).orEmpty(),
                            updatedAt = remoteUpdated
                        )
                    )
                }
                existing.id
            }
            workerDocToLocalId[docId] = localId
        }

        // 8. Worker Attendance
        val attDocs = remoteStore.getCollection(uid, "worker_attendance")
        for ((_, data) in attDocs) {
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val wrkDocId = sanitizeId((data["workerDocId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val localWorkerId = workerDocToLocalId[wrkDocId] ?: continue
            val dateKey = (data["dateKey"] as? String).orEmpty().ifBlank { continue }
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val rawStatus = (data["status"] as? String).orEmpty()
            val safeStatus = when (rawStatus) {
                AttendanceStatus.PRESENT, AttendanceStatus.HALF_DAY, AttendanceStatus.ABSENT -> rawStatus
                else -> AttendanceStatus.PRESENT
            }
            val existing = labourDao.getAttendanceByWorkerAndDate(localWorkerId, dateKey)
            if (existing == null) {
                labourDao.insertAttendance(
                    WorkerAttendanceEntity(
                        workerId = localWorkerId,
                        projectId = localProjectId,
                        dateKey = dateKey,
                        dateMillis = (data["dateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                        status = safeStatus,
                        dayWeight = (data["dayWeight"] as? Number)?.toDouble() ?: AttendanceStatus.weightFor(safeStatus),
                        overtimeBonus = (data["overtimeBonus"] as? Number)?.toDouble() ?: 0.0,
                        notes = (data["notes"] as? String).orEmpty(),
                        updatedAt = remoteUpdated
                    )
                )
                mergedCount++
            } else if (remoteUpdated > existing.updatedAt) {
                labourDao.updateAttendance(
                    existing.copy(
                        status = safeStatus,
                        dayWeight = (data["dayWeight"] as? Number)?.toDouble() ?: AttendanceStatus.weightFor(safeStatus),
                        overtimeBonus = (data["overtimeBonus"] as? Number)?.toDouble() ?: 0.0,
                        notes = (data["notes"] as? String).orEmpty(),
                        updatedAt = remoteUpdated
                    )
                )
            }
        }

        // 9. Worker Payments
        val existingPays = labourDao.getAllPaymentsOnce()
        val paySignatures = existingPays.map {
            "${it.workerId}|${it.paymentType}|${it.amount}|${it.paymentDateMillis}|${it.createdAt}"
        }.toMutableSet()

        val payDocs = remoteStore.getCollection(uid, "worker_payments")
        for ((_, data) in payDocs) {
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val wrkDocId = sanitizeId((data["workerDocId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val localWorkerId = workerDocToLocalId[wrkDocId] ?: continue
            val rawType = (data["paymentType"] as? String).orEmpty()
            val safeType = if (rawType == WorkerPaymentType.ADVANCE) WorkerPaymentType.ADVANCE else WorkerPaymentType.WAGE_PAYMENT
            val amount = (data["amount"] as? Number)?.toDouble() ?: 0.0
            val dateMillis = (data["paymentDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis()
            val created = (data["clientCreatedAt"] as? Number)?.toLong() ?: dateMillis
            val sig = "$localWorkerId|$safeType|$amount|$dateMillis|$created"
            if (sig in paySignatures) continue

            labourDao.insertPayment(
                WorkerPaymentEntity(
                    workerId = localWorkerId,
                    projectId = localProjectId,
                    paymentType = safeType,
                    amount = amount,
                    paymentDateMillis = dateMillis,
                    paymentMethod = (data["paymentMethod"] as? String).orEmpty().ifBlank { "Cash" },
                    notes = (data["notes"] as? String).orEmpty(),
                    createdAt = created
                )
            )
            paySignatures.add(sig)
            mergedCount++
        }

        // 10. Custom Reminders (user-scoped)
        val remDocs = remoteStore.getCollection(uid, "reminders")
        for ((docId, data) in remDocs) {
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { docId } ?: docId)
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val existing = reminderDao.getBySyncId(syncId)
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty()).takeIf {
                (data["projectSyncId"] as? String).orEmpty().isNotBlank()
            }.orEmpty()
            val localProjectId = if (projSyncId.isNotBlank()) projectSyncToLocalId[projSyncId] else null

            val rawRepeat = (data["repeatType"] as? String).orEmpty()
            val safeRepeat = if (rawRepeat in ReminderRepeat.all) rawRepeat else ReminderRepeat.NONE
            val rawPriority = (data["priority"] as? String).orEmpty()
            val safePriority = if (rawPriority in ReminderPriority.all) rawPriority else ReminderPriority.MEDIUM
            val rawStatus = (data["status"] as? String).orEmpty()
            val safeStatus = if (rawStatus in ReminderStatus.all) rawStatus else ReminderStatus.ACTIVE
            val snoozedRaw = (data["snoozedUntilMillis"] as? Number)?.toLong() ?: 0L
            val lastTrigRaw = (data["lastTriggeredAtMillis"] as? Number)?.toLong() ?: 0L

            val entity = ReminderEntity(
                id = existing?.id ?: 0L,
                syncId = syncId,
                userId = uid,
                title = (data["title"] as? String)?.ifBlank { "Reminder" } ?: "Reminder",
                description = (data["description"] as? String).orEmpty(),
                projectId = localProjectId,
                projectSyncId = projSyncId,
                projectName = (data["projectName"] as? String).orEmpty(),
                scheduledAtMillis = (data["scheduledAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                repeatType = safeRepeat,
                customRepeatDays = ((data["customRepeatDays"] as? Number)?.toInt() ?: 1).coerceIn(1, 365),
                priority = safePriority,
                isEnabled = (data["enabled"] as? Boolean) ?: true,
                status = safeStatus,
                snoozedUntilMillis = snoozedRaw.takeIf { it > 0L },
                lastTriggeredAtMillis = lastTrigRaw.takeIf { it > 0L },
                createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                updatedAt = if (remoteUpdated > 0L) remoteUpdated else System.currentTimeMillis()
            )
            if (existing == null) {
                reminderDao.insert(entity)
                mergedCount++
            } else if (remoteUpdated > existing.updatedAt) {
                reminderDao.update(entity)
            }
        }

        // 11. Notification History (user-scoped, deduplicated by syncId)
        val notifDocs = remoteStore.getCollection(uid, "notifications")
        for ((docId, data) in notifDocs) {
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { docId } ?: docId)
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val existing = notificationDao.getBySyncId(syncId)
            val projSyncId = (data["projectSyncId"] as? String).orEmpty().let { raw ->
                if (raw.isBlank()) "" else sanitizeId(raw)
            }
            val localProjectId = if (projSyncId.isNotBlank()) projectSyncToLocalId[projSyncId] else null
            val rawCat = (data["category"] as? String).orEmpty()
            val safeCat = if (rawCat in NotificationCategory.all) rawCat else NotificationCategory.CUSTOM
            val rawDest = (data["destinationType"] as? String).orEmpty()
            val safeDest = if (rawDest in NotificationDestinationType.all) rawDest else NotificationDestinationType.DASHBOARD

            val entity = AppNotificationEntity(
                id = existing?.id ?: 0L,
                syncId = syncId,
                userId = uid,
                dedupKey = (data["dedupKey"] as? String).orEmpty(),
                title = (data["title"] as? String)?.ifBlank { "Notification" } ?: "Notification",
                description = (data["description"] as? String).orEmpty(),
                category = safeCat,
                projectId = localProjectId,
                projectSyncId = projSyncId,
                projectName = (data["projectName"] as? String).orEmpty(),
                relatedRecordId = (data["relatedRecordId"] as? String).orEmpty(),
                destinationType = safeDest,
                createdAtMillis = (data["createdAtMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                isRead = (data["read"] as? Boolean) ?: false,
                isDeleted = (data["deleted"] as? Boolean) ?: false,
                updatedAt = if (remoteUpdated > 0L) remoteUpdated else System.currentTimeMillis()
            )
            if (existing == null) {
                notificationDao.insert(entity)
                mergedCount++
            } else if (remoteUpdated > existing.updatedAt) {
                notificationDao.update(entity)
            }
        }

        // 12. Notification Settings
        val settingsData = remoteStore.getDocument(uid, "notification_settings", "default")
        if (settingsData != null) {
            val localSettings = notificationSettingsRepository.getSettings(uid)
            val remoteUpdated = (settingsData["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            if (remoteUpdated >= localSettings.updatedAt) {
                notificationSettingsRepository.saveSettings(
                    uid,
                    NotificationSettings(
                        masterEnabled = (settingsData["masterEnabled"] as? Boolean) ?: true,
                        paymentRemindersEnabled = (settingsData["paymentRemindersEnabled"] as? Boolean) ?: true,
                        labourRemindersEnabled = (settingsData["labourRemindersEnabled"] as? Boolean) ?: true,
                        materialStockAlertsEnabled = (settingsData["materialStockAlertsEnabled"] as? Boolean) ?: true,
                        budgetAlertsEnabled = (settingsData["budgetAlertsEnabled"] as? Boolean) ?: true,
                        projectDeadlineRemindersEnabled = (settingsData["projectDeadlineRemindersEnabled"] as? Boolean) ?: true,
                        customRemindersEnabled = (settingsData["customRemindersEnabled"] as? Boolean) ?: true,
                        defaultReminderHour = (settingsData["defaultReminderHour"] as? Number)?.toInt() ?: 9,
                        defaultReminderMinute = (settingsData["defaultReminderMinute"] as? Number)?.toInt() ?: 0,
                        daysBeforePaymentDue = (settingsData["daysBeforePaymentDue"] as? Number)?.toInt() ?: 3,
                        daysBeforeProjectDeadline = (settingsData["daysBeforeProjectDeadline"] as? Number)?.toInt() ?: 7,
                        budgetThreshold1 = (settingsData["budgetThreshold1"] as? Number)?.toInt() ?: 75,
                        budgetThreshold2 = (settingsData["budgetThreshold2"] as? Number)?.toInt() ?: 90,
                        budgetThreshold3 = (settingsData["budgetThreshold3"] as? Number)?.toInt() ?: 100,
                        quietHoursEnabled = (settingsData["quietHoursEnabled"] as? Boolean) ?: false,
                        quietStartHour = (settingsData["quietStartHour"] as? Number)?.toInt() ?: 22,
                        quietStartMinute = (settingsData["quietStartMinute"] as? Number)?.toInt() ?: 0,
                        quietEndHour = (settingsData["quietEndHour"] as? Number)?.toInt() ?: 7,
                        quietEndMinute = (settingsData["quietEndMinute"] as? Number)?.toInt() ?: 0,
                        soundEnabled = (settingsData["soundEnabled"] as? Boolean) ?: true,
                        vibrationEnabled = (settingsData["vibrationEnabled"] as? Boolean) ?: true,
                        updatedAt = remoteUpdated
                    )
                )
            }
        }

        return mergedCount
    }

    /**
     * Identifies all local data (including legacy local-only project and expense records created
     * by Email/Password users), uploads them to Firebase Cloud Firestore under `/users/{uid}/...`
     * without duplicating records, and marks local records as [SyncStatus.SYNCED] upon verification.
     * Local data is never deleted during migration.
     */
    private suspend fun executeLocalToCloudMigration(uid: String): CloudMigrationReport {
        reminderDao.claimUnassignedReminders(uid)
        notificationDao.claimUnassignedNotifications(uid)

        var migratedProjects = 0
        var migratedCategories = 0
        var migratedCurrencies = 0
        var migratedExpenses = 0
        var migratedMaterials = 0
        var migratedMaterialTransactions = 0
        var migratedWorkers = 0
        var migratedAttendance = 0
        var migratedWorkerPayments = 0
        var migratedReminders = 0
        var migratedNotifications = 0
        var migratedNotificationSettings = 0

        val allProjects = projectDao.getAllProjectsOnce()
        val projectIdToSyncId = allProjects.associate { it.id to sanitizeId(it.syncId) }.toMutableMap()

        // Only push unsynced/pending projects; already-SYNCED projects were already uploaded or reconciled
        val unsyncedProjects = projectDao.getUnsyncedProjectsOnce()
        for (project in unsyncedProjects) {
            val cleanSyncId = sanitizeId(project.syncId)
            projectIdToSyncId[project.id] = cleanSyncId
            pushProjectDoc(uid, project)
            migratedProjects++
        }

        for (category in categoryDao.getUnsyncedCustomCategoriesOnce()) {
            pushCustomCategoryDoc(uid, category)
            migratedCategories++
        }

        for (currency in customCurrencyDao.getAllOnce()) {
            pushCustomCurrencyDoc(uid, currency)
            migratedCurrencies++
        }

        for (detail in expenseDao.getUnsyncedExpensesWithDetailsOnce()) {
            val projSyncId = projectIdToSyncId[detail.expense.projectId] ?: continue
            pushExpenseDoc(uid, detail, projSyncId)
            migratedExpenses++
        }

        val materials = materialDao.getAllMaterialsOnce()
        val materialIdToDocId = mutableMapOf<Long, String>()
        for (mat in materials) {
            val projSyncId = projectIdToSyncId[mat.projectId] ?: continue
            val docId = pushMaterialDoc(uid, mat, projSyncId)
            materialIdToDocId[mat.id] = docId
            migratedMaterials++
        }

        for (tx in materialDao.getAllTransactionsOnce()) {
            val projSyncId = projectIdToSyncId[tx.projectId] ?: continue
            val matDocId = materialIdToDocId[tx.materialId] ?: continue
            pushMaterialTxDoc(uid, tx, projSyncId, matDocId)
            migratedMaterialTransactions++
        }

        val workers = labourDao.getAllWorkersOnce()
        val workerIdToDocId = mutableMapOf<Long, String>()
        for (worker in workers) {
            val projSyncId = projectIdToSyncId[worker.projectId] ?: continue
            val docId = pushWorkerDoc(uid, worker, projSyncId)
            workerIdToDocId[worker.id] = docId
            migratedWorkers++
        }

        for (att in labourDao.getAllAttendanceOnce()) {
            val projSyncId = projectIdToSyncId[att.projectId] ?: continue
            val wrkDocId = workerIdToDocId[att.workerId] ?: continue
            pushAttendanceDoc(uid, att, projSyncId, wrkDocId)
            migratedAttendance++
        }

        for (pay in labourDao.getAllPaymentsOnce()) {
            val projSyncId = projectIdToSyncId[pay.projectId] ?: continue
            val wrkDocId = workerIdToDocId[pay.workerId] ?: continue
            pushWorkerPaymentDoc(uid, pay, projSyncId, wrkDocId)
            migratedWorkerPayments++
        }

        for (reminder in reminderDao.getAllForUserOnce(uid)) {
            pushReminderDoc(uid, reminder)
            migratedReminders++
        }

        for (notif in notificationDao.getAllForUserOnce(uid).take(200)) {
            pushNotificationDoc(uid, notif)
            migratedNotifications++
        }

        val currentSettings = notificationSettingsRepository.getSettings(uid)
        if (currentSettings.updatedAt > 0L) {
            pushNotificationSettingsDoc(uid, currentSettings)
            migratedNotificationSettings++
        }

        return CloudMigrationReport(
            uid = uid,
            migratedProjects = migratedProjects,
            migratedExpenses = migratedExpenses,
            migratedCategories = migratedCategories,
            migratedCurrencies = migratedCurrencies,
            migratedMaterials = migratedMaterials,
            migratedMaterialTransactions = migratedMaterialTransactions,
            migratedWorkers = migratedWorkers,
            migratedAttendance = migratedAttendance,
            migratedWorkerPayments = migratedWorkerPayments,
            migratedReminders = migratedReminders,
            migratedNotifications = migratedNotifications,
            migratedNotificationSettings = migratedNotificationSettings,
            verifiedInCloud = true
        )
    }

    // -------------------------------------------------------------------------
    // Per-Entity Firestore Mappers (strictly matching firestore.rules schemas)
    // -------------------------------------------------------------------------

    private suspend fun pushProjectDoc(uid: String, project: ProjectEntity) {
        val docId = sanitizeId(project.syncId)
        val mutableFields = mapOf<String, Any>(
            "name" to project.name.trim().ifBlank { "Untitled Project" }.take(150),
            "projectType" to project.projectType.trim().take(80),
            "address" to project.address.trim().take(300),
            "clientName" to project.clientName.trim().take(120),
            "contactNumber" to project.contactNumber.trim().take(40),
            "startDateMillis" to project.startDateMillis,
            "expectedCompletionDateMillis" to project.expectedCompletionDateMillis,
            "estimatedBudget" to project.estimatedBudget.coerceAtLeast(0.0),
            "currencyCode" to project.currencyCode.trim().uppercase(Locale.US).ifBlank { "USD" }.take(8),
            "description" to project.description.trim().take(2000),
            "archived" to project.isArchived,
            "clientCreatedAt" to project.createdAt,
            "clientUpdatedAt" to project.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "syncId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "projects", docId, createFields, mutableFields)
        if (project.id != 0L) {
            projectDao.updateProjectSyncIdAndStatus(project.id, docId, SyncStatus.SYNCED)
        } else {
            projectDao.updateProjectSyncStatusBySyncId(docId, SyncStatus.SYNCED)
        }
    }

    private suspend fun pushExpenseDoc(uid: String, detail: ExpenseWithDetails, projectSyncId: String) {
        val exp = detail.expense
        val docId = sanitizeId(exp.syncId)
        val safeStatus = if (exp.paymentStatus in PaymentStatus.all) exp.paymentStatus else PaymentStatus.PAID
        val itemsList = detail.items.take(50).map { item ->
            mapOf(
                "itemName" to item.itemName.trim().take(120),
                "description" to item.description.trim().take(300),
                "quantity" to item.quantity.coerceAtLeast(0.0),
                "unit" to item.unit.trim().take(30),
                "ratePerUnit" to item.ratePerUnit.coerceAtLeast(0.0),
                "lineTotal" to item.lineTotal.coerceAtLeast(0.0)
            )
        }
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "categoryName" to detail.displayCategoryName.trim().take(80),
            "supplierName" to exp.supplierName.trim().take(120),
            "supplierContact" to exp.supplierContact.trim().take(40),
            "referenceNumber" to exp.referenceNumber.trim().take(80),
            "expenseDateMillis" to exp.expenseDateMillis,
            "title" to exp.title.trim().ifBlank { "Expense" }.take(200),
            "description" to exp.description.trim().take(1000),
            "subtotal" to exp.subtotal.coerceAtLeast(0.0),
            "discount" to exp.discount.coerceAtLeast(0.0),
            "taxPercentage" to exp.taxPercentage.coerceAtLeast(0.0),
            "taxAmount" to exp.taxAmount.coerceAtLeast(0.0),
            "transportationCharges" to exp.transportationCharges.coerceAtLeast(0.0),
            "totalAmount" to exp.totalAmount.coerceAtLeast(0.0),
            "paidAmount" to exp.paidAmount.coerceAtLeast(0.0),
            "paymentMethod" to exp.paymentMethod.trim().ifBlank { "Cash" }.take(50),
            "paymentStatus" to safeStatus,
            "notes" to exp.notes.trim().take(1500),
            "items" to itemsList,
            "clientCreatedAt" to exp.createdAt,
            "clientUpdatedAt" to exp.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "syncId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "expenses", docId, createFields, mutableFields)
        if (exp.id != 0L) {
            expenseDao.updateExpenseSyncIdAndStatus(exp.id, docId, SyncStatus.SYNCED)
        } else {
            expenseDao.updateExpenseSyncStatusBySyncId(docId, SyncStatus.SYNCED)
        }
    }

    private suspend fun pushMaterialDoc(uid: String, item: MaterialItemEntity, projectSyncId: String): String {
        val docId = materialDocId(projectSyncId, item)
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "name" to item.name.trim().ifBlank { "Material" }.take(120),
            "unit" to item.unit.trim().ifBlank { "Units" }.take(40),
            "iconKey" to item.iconKey.trim().take(40),
            "lowStockThreshold" to item.lowStockThreshold.coerceAtLeast(0.0),
            "defaultSupplier" to item.defaultSupplier.trim().take(120),
            "lastUnitPrice" to item.lastUnitPrice.coerceAtLeast(0.0),
            "clientCreatedAt" to item.createdAt,
            "clientUpdatedAt" to item.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "docId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "materials", docId, createFields, mutableFields)
        return docId
    }

    private suspend fun pushMaterialTxDoc(
        uid: String,
        tx: MaterialTransactionEntity,
        projectSyncId: String,
        materialDocId: String
    ) {
        val docId = materialTxDocId(projectSyncId, materialDocId, tx)
        val safeType = if (tx.type == MaterialTxType.CONSUME) MaterialTxType.CONSUME else MaterialTxType.PURCHASE
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "materialDocId" to materialDocId,
            "type" to safeType,
            "quantity" to tx.quantity.coerceAtLeast(0.0),
            "unitPrice" to tx.unitPrice.coerceAtLeast(0.0),
            "totalCost" to tx.totalCost.coerceAtLeast(0.0),
            "supplierName" to tx.supplierName.trim().take(120),
            "transactionDateMillis" to tx.transactionDateMillis,
            "notes" to tx.notes.trim().take(500),
            "clientCreatedAt" to tx.createdAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "docId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "material_transactions", docId, createFields, mutableFields)
    }

    private suspend fun pushWorkerDoc(uid: String, worker: WorkerEntity, projectSyncId: String): String {
        val docId = workerDocId(projectSyncId, worker)
        val safeRole = if (worker.roleType == WorkerRoleType.CONTRACTOR) WorkerRoleType.CONTRACTOR else WorkerRoleType.WORKER
        val safePay = if (worker.payType == PayType.CONTRACT_RATE) PayType.CONTRACT_RATE else PayType.DAILY_WAGE
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "name" to worker.name.trim().ifBlank { "Worker" }.take(120),
            "phone" to worker.phone.trim().take(40),
            "trade" to worker.trade.trim().take(80),
            "roleType" to safeRole,
            "payType" to safePay,
            "rate" to worker.rate.coerceAtLeast(0.0),
            "active" to worker.isActive,
            "notes" to worker.notes.trim().take(500),
            "clientCreatedAt" to worker.createdAt,
            "clientUpdatedAt" to worker.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "docId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "workers", docId, createFields, mutableFields)
        return docId
    }

    private suspend fun pushAttendanceDoc(
        uid: String,
        att: WorkerAttendanceEntity,
        projectSyncId: String,
        workerDocId: String
    ) {
        val docId = attendanceDocId(workerDocId, att.dateKey)
        val safeStatus = when (att.status) {
            AttendanceStatus.PRESENT, AttendanceStatus.HALF_DAY, AttendanceStatus.ABSENT -> att.status
            else -> AttendanceStatus.PRESENT
        }
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "workerDocId" to workerDocId,
            "dateKey" to att.dateKey.trim().take(16).ifBlank { "20250101" },
            "dateMillis" to att.dateMillis,
            "status" to safeStatus,
            "dayWeight" to att.dayWeight.coerceIn(0.0, 2.0),
            "overtimeBonus" to att.overtimeBonus.coerceAtLeast(0.0),
            "notes" to att.notes.trim().take(500),
            "clientUpdatedAt" to att.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "docId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "worker_attendance", docId, createFields, mutableFields)
    }

    private suspend fun pushWorkerPaymentDoc(
        uid: String,
        pay: WorkerPaymentEntity,
        projectSyncId: String,
        workerDocId: String
    ) {
        val docId = workerPaymentDocId(projectSyncId, workerDocId, pay)
        val safeType = if (pay.paymentType == WorkerPaymentType.ADVANCE) {
            WorkerPaymentType.ADVANCE
        } else {
            WorkerPaymentType.WAGE_PAYMENT
        }
        val mutableFields = mapOf<String, Any>(
            "projectSyncId" to projectSyncId,
            "workerDocId" to workerDocId,
            "paymentType" to safeType,
            "amount" to pay.amount.coerceAtLeast(0.0),
            "paymentDateMillis" to pay.paymentDateMillis,
            "paymentMethod" to pay.paymentMethod.trim().ifBlank { "Cash" }.take(50),
            "notes" to pay.notes.trim().take(500),
            "clientCreatedAt" to pay.createdAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "docId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "worker_payments", docId, createFields, mutableFields)
    }

    private suspend fun pushCustomCategoryDoc(uid: String, cat: CategoryEntity) {
        val docId = sanitizeId(cat.syncId)
        val mutableFields = mapOf<String, Any>(
            "name" to cat.name.trim().ifBlank { "Custom" }.take(80),
            "iconKey" to cat.iconKey.trim().take(40),
            "colorHex" to cat.colorHex,
            "clientUpdatedAt" to cat.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "syncId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "custom_categories", docId, createFields, mutableFields)
        if (cat.id != 0L) {
            categoryDao.updateCategorySyncIdAndStatus(cat.id, docId, SyncStatus.SYNCED)
        }
    }

    private suspend fun pushCustomCurrencyDoc(uid: String, cur: CustomCurrencyEntity) {
        val code = sanitizeId(cur.code.trim().uppercase(Locale.US)).take(6)
        if (code.length < 2) return
        val mutableFields = mapOf<String, Any>(
            "symbol" to cur.symbol.take(10).ifBlank { code },
            "name" to cur.name.trim().take(60).ifBlank { code },
            "clientCreatedAt" to cur.createdAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "code" to code,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "custom_currencies", code, createFields, mutableFields)
    }

    private suspend fun pushReminderDoc(uid: String, reminder: ReminderEntity) {
        val docId = sanitizeId(reminder.syncId)
        val safeRepeat = if (reminder.repeatType in ReminderRepeat.all) reminder.repeatType else ReminderRepeat.NONE
        val safePriority = if (reminder.priority in ReminderPriority.all) reminder.priority else ReminderPriority.MEDIUM
        val safeStatus = if (reminder.status in ReminderStatus.all) reminder.status else ReminderStatus.ACTIVE
        val mutableFields = mapOf<String, Any>(
            "title" to reminder.title.trim().ifBlank { "Reminder" }.take(150),
            "description" to reminder.description.trim().take(1000),
            "projectSyncId" to reminder.projectSyncId.trim().take(128),
            "projectName" to reminder.projectName.trim().take(150),
            "scheduledAtMillis" to reminder.scheduledAtMillis.coerceAtLeast(0L),
            "repeatType" to safeRepeat,
            "customRepeatDays" to reminder.customRepeatDays.coerceIn(1, 365),
            "priority" to safePriority,
            "enabled" to reminder.isEnabled,
            "status" to safeStatus,
            "snoozedUntilMillis" to (reminder.snoozedUntilMillis ?: 0L).coerceAtLeast(0L),
            "lastTriggeredAtMillis" to (reminder.lastTriggeredAtMillis ?: 0L).coerceAtLeast(0L),
            "clientCreatedAt" to reminder.createdAt,
            "clientUpdatedAt" to reminder.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "syncId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "reminders", docId, createFields, mutableFields)
    }

    private suspend fun pushNotificationDoc(uid: String, notif: AppNotificationEntity) {
        val docId = sanitizeId(notif.syncId)
        val safeCat = if (notif.category in NotificationCategory.all) notif.category else NotificationCategory.CUSTOM
        val safeDest = if (notif.destinationType in NotificationDestinationType.all) {
            notif.destinationType
        } else {
            NotificationDestinationType.DASHBOARD
        }
        val mutableFields = mapOf<String, Any>(
            "dedupKey" to notif.dedupKey.trim().take(200),
            "title" to notif.title.trim().ifBlank { "Notification" }.take(160),
            "description" to notif.description.trim().take(1000),
            "category" to safeCat,
            "projectSyncId" to notif.projectSyncId.trim().take(128),
            "projectName" to notif.projectName.trim().take(150),
            "relatedRecordId" to notif.relatedRecordId.trim().take(128),
            "destinationType" to safeDest,
            "createdAtMillis" to notif.createdAtMillis.coerceAtLeast(0L),
            "read" to notif.isRead,
            "deleted" to notif.isDeleted,
            "clientUpdatedAt" to notif.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "syncId" to docId,
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "notifications", docId, createFields, mutableFields)
    }

    private suspend fun pushNotificationSettingsDoc(uid: String, settings: NotificationSettings) {
        val clean = NotificationSettingsRepository.sanitize(settings)
        val mutableFields = mapOf<String, Any>(
            "masterEnabled" to clean.masterEnabled,
            "paymentRemindersEnabled" to clean.paymentRemindersEnabled,
            "labourRemindersEnabled" to clean.labourRemindersEnabled,
            "materialStockAlertsEnabled" to clean.materialStockAlertsEnabled,
            "budgetAlertsEnabled" to clean.budgetAlertsEnabled,
            "projectDeadlineRemindersEnabled" to clean.projectDeadlineRemindersEnabled,
            "customRemindersEnabled" to clean.customRemindersEnabled,
            "defaultReminderHour" to clean.defaultReminderHour,
            "defaultReminderMinute" to clean.defaultReminderMinute,
            "daysBeforePaymentDue" to clean.daysBeforePaymentDue,
            "daysBeforeProjectDeadline" to clean.daysBeforeProjectDeadline,
            "budgetThreshold1" to clean.budgetThreshold1,
            "budgetThreshold2" to clean.budgetThreshold2,
            "budgetThreshold3" to clean.budgetThreshold3,
            "quietHoursEnabled" to clean.quietHoursEnabled,
            "quietStartHour" to clean.quietStartHour,
            "quietStartMinute" to clean.quietStartMinute,
            "quietEndHour" to clean.quietEndHour,
            "quietEndMinute" to clean.quietEndMinute,
            "soundEnabled" to clean.soundEnabled,
            "vibrationEnabled" to clean.vibrationEnabled,
            "clientUpdatedAt" to if (clean.updatedAt > 0L) clean.updatedAt else System.currentTimeMillis(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val createFields = mutableFields + mapOf(
            "createdAt" to FieldValue.serverTimestamp()
        )
        remoteStore.upsertDocument(uid, "notification_settings", "default", createFields, mutableFields)
    }

    private fun markSyncedNow() {
        _status.value = CloudSyncStatus(
            state = CloudSyncState.SYNCED,
            lastSyncedAtMillis = System.currentTimeMillis(),
            summary = "Backed up to Firebase Cloud",
            errorMessage = null
        )
    }

    private fun buildSummary(pulled: Int, pushed: Int): String = when {
        pulled > 0 && pushed > 0 -> "Synced ($pulled restored, $pushed backed up)"
        pulled > 0 -> "Restored $pulled record${if (pulled == 1) "" else "s"} from Firebase"
        pushed > 0 -> "Backed up $pushed record${if (pushed == 1) "" else "s"} to Firebase"
        else -> "Up to date with Firebase Cloud"
    }

    companion object {
        private const val SYNC_META_PREFS_NAME = "buildledger_cloud_sync_meta"
        private const val KEY_LAST_SYNCED_UID = "last_synced_uid"

        fun sanitizeId(raw: String): String {
            val cleaned = raw.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(120)
            return cleaned.ifBlank { "id_${System.currentTimeMillis()}" }
        }

        private fun shortProjectKey(projectSyncId: String): String =
            sanitizeId(projectSyncId).take(24)

        fun materialDocId(projectSyncId: String, item: MaterialItemEntity): String {
            val nameSlug = item.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
            val unitSlug = item.unit.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(12)
            return sanitizeId("mat_${shortProjectKey(projectSyncId)}_${nameSlug}_${unitSlug}")
        }

        fun materialTxDocId(
            projectSyncId: String,
            materialDocId: String,
            tx: MaterialTransactionEntity
        ): String {
            val matKey = sanitizeId(materialDocId).takeLast(24)
            val qtyMilli = kotlin.math.round(tx.quantity * 1000.0).toLong()
            return sanitizeId("mtx_${shortProjectKey(projectSyncId)}_${matKey}_${tx.type}_${qtyMilli}_${tx.transactionDateMillis}_${tx.createdAt}")
        }

        fun workerDocId(projectSyncId: String, worker: WorkerEntity): String {
            val nameSlug = worker.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
            return sanitizeId("wrk_${shortProjectKey(projectSyncId)}_${nameSlug}_${worker.createdAt}")
        }

        fun attendanceDocId(workerDocId: String, dateKey: String): String =
            sanitizeId("att_${workerDocId.take(64)}_${dateKey.take(16)}")

        fun workerPaymentDocId(
            projectSyncId: String,
            workerDocId: String,
            pay: WorkerPaymentEntity
        ): String {
            val wrkKey = sanitizeId(workerDocId).takeLast(24)
            val amountCents = kotlin.math.round(pay.amount * 100.0).toLong()
            return sanitizeId("wpy_${shortProjectKey(projectSyncId)}_${wrkKey}_${pay.paymentType}_${amountCents}_${pay.paymentDateMillis}_${pay.createdAt}")
        }
    }
}
