package com.example.data.sync

import android.content.Context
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

class FirestoreCloudSyncEngine(
    context: Context,
    private val database: BuildLedgerDatabase,
    private val notificationSettingsRepository: NotificationSettingsRepository
) : CloudSyncEngine {

    private val appContext = context.applicationContext
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val projectDao = database.projectDao()
    private val categoryDao = database.categoryDao()
    private val expenseDao = database.expenseDao()
    private val customCurrencyDao = database.customCurrencyDao()
    private val materialDao = database.materialInventoryDao()
    private val labourDao = database.labourDao()
    private val notificationDao = database.notificationDao()
    private val reminderDao = database.reminderDao()

    @Volatile
    private var onSyncCompletedListener: (suspend (String) -> Unit)? = null

    private val _status = MutableStateFlow(CloudSyncStatus())
    override val status: StateFlow<CloudSyncStatus> = _status.asStateFlow()

    override val isEnabled: Boolean
        get() = Firebase.auth.currentUser != null

    override fun setOnSyncCompletedListener(listener: (suspend (String) -> Unit)?) {
        onSyncCompletedListener = listener
    }

    override fun updateAccountMode(isGoogleAccount: Boolean) {
        if (!isGoogleAccount) {
            _status.value = CloudSyncStatus(
                state = CloudSyncState.LOCAL_ONLY,
                summary = "Stored locally on this device"
            )
        } else if (_status.value.state == CloudSyncState.LOCAL_ONLY) {
            _status.value = CloudSyncStatus(state = CloudSyncState.IDLE)
        }
    }

    private fun currentUid(): String? = Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun userRoot(uid: String): DocumentReference = db.collection("users").document(uid)

    override suspend fun syncAll(): Result<String> = syncMutex.withLock {
        val uid = currentUid()
        if (uid == null) {
            _status.value = CloudSyncStatus(
                state = CloudSyncState.LOCAL_ONLY,
                summary = "Stored locally on this device"
            )
            return@withLock Result.success("Local storage only")
        }

        _status.value = _status.value.copy(state = CloudSyncState.SYNCING, errorMessage = null)
        return@withLock try {
            val pulled = pullAllForUser(uid)
            val pushed = pushAllForUser(uid)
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
            pushAllForUser(uid)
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
                val root = userRoot(uid)
                root.collection("projects").document(docId).delete().await()
                // Also clean up dependent cloud records for that project
                deleteByProjectSyncId(root, "expenses", docId)
                deleteByProjectSyncId(root, "materials", docId)
                deleteByProjectSyncId(root, "material_transactions", docId)
                deleteByProjectSyncId(root, "workers", docId)
                deleteByProjectSyncId(root, "worker_attendance", docId)
                deleteByProjectSyncId(root, "worker_payments", docId)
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
                userRoot(uid).collection("expenses").document(docId).delete().await()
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
                userRoot(uid).collection("custom_categories").document(docId).delete().await()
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
                userRoot(uid).collection("custom_currencies").document(clean).delete().await()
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
                userRoot(uid).collection("materials").document(cleanDocId).delete().await()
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
                userRoot(uid).collection("material_transactions").document(cleanDocId).delete().await()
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
                userRoot(uid).collection("workers").document(cleanDocId).delete().await()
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
                userRoot(uid).collection("worker_attendance").document(cleanDocId).delete().await()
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
                userRoot(uid).collection("worker_payments").document(cleanDocId).delete().await()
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
                userRoot(uid).collection("reminders").document(docId).delete().await()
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
                userRoot(uid).collection("notifications").document(docId).delete().await()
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
    // Full Pull (Cloud -> Room) & Full Push (Room -> Cloud)
    // -------------------------------------------------------------------------

    private suspend fun pullAllForUser(uid: String): Int {
        var mergedCount = 0
        val root = userRoot(uid)

        // 1. Custom Categories
        val catSnap = root.collection("custom_categories").get().await()
        for (doc in catSnap.documents) {
            val data = doc.data ?: continue
            val name = (data["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) continue
            if (categoryDao.getByName(name) == null) {
                runCatching {
                    categoryDao.insertCategory(
                        CategoryEntity(
                            syncId = (data["syncId"] as? String)?.ifBlank { doc.id } ?: doc.id,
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
            }
        }

        // 2. Custom Currencies
        val curSnap = root.collection("custom_currencies").get().await()
        for (doc in curSnap.documents) {
            val data = doc.data ?: continue
            val code = (data["code"] as? String)?.trim()?.uppercase(Locale.US).orEmpty()
            val symbol = (data["symbol"] as? String).orEmpty()
            val name = (data["name"] as? String).orEmpty()
            if (code.length !in 2..6 || symbol.isBlank() || name.isBlank()) continue
            customCurrencyDao.upsert(
                CustomCurrencyEntity(
                    code = code,
                    symbol = symbol,
                    name = name,
                    createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                )
            )
            mergedCount++
        }

        // 3. Projects
        val projectSyncToLocalId = mutableMapOf<String, Long>()
        projectDao.getAllProjectsOnce().forEach { projectSyncToLocalId[sanitizeId(it.syncId)] = it.id }

        val projSnap = root.collection("projects").get().await()
        for (doc in projSnap.documents) {
            val data = doc.data ?: continue
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { doc.id } ?: doc.id)
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val existing = projectDao.getProjectBySyncId(syncId)
            val entity = ProjectEntity(
                id = existing?.id ?: 0L,
                syncId = syncId,
                name = (data["name"] as? String)?.ifBlank { "Untitled Project" } ?: "Untitled Project",
                projectType = (data["projectType"] as? String).orEmpty(),
                address = (data["address"] as? String).orEmpty(),
                clientName = (data["clientName"] as? String).orEmpty(),
                contactNumber = (data["contactNumber"] as? String).orEmpty(),
                startDateMillis = (data["startDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                expectedCompletionDateMillis = (data["expectedCompletionDateMillis"] as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                estimatedBudget = (data["estimatedBudget"] as? Number)?.toDouble() ?: 0.0,
                currencyCode = (data["currencyCode"] as? String)?.ifBlank { "USD" } ?: "USD",
                description = (data["description"] as? String).orEmpty(),
                isArchived = (data["archived"] as? Boolean) ?: false,
                createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                updatedAt = if (remoteUpdated > 0L) remoteUpdated else System.currentTimeMillis(),
                syncStatus = SyncStatus.SYNCED
            )
            val localId = if (existing == null) {
                mergedCount++
                projectDao.insertProject(entity)
            } else if (remoteUpdated >= existing.updatedAt) {
                projectDao.updateProject(entity)
                existing.id
            } else {
                existing.id
            }
            projectSyncToLocalId[syncId] = localId
        }

        // 4. Expenses
        val expSnap = root.collection("expenses").get().await()
        for (doc in expSnap.documents) {
            val data = doc.data ?: continue
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { doc.id } ?: doc.id)
            val projSyncId = sanitizeId((data["projectSyncId"] as? String).orEmpty())
            val localProjectId = projectSyncToLocalId[projSyncId] ?: continue
            val remoteUpdated = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val existing = expenseDao.getExpenseBySyncId(syncId)
            if (existing != null && existing.expense.updatedAt > remoteUpdated) continue

            val categoryName = (data["categoryName"] as? String).orEmpty().ifBlank { "Miscellaneous" }
            val category = categoryDao.getByName(categoryName)
            val rawStatus = (data["paymentStatus"] as? String).orEmpty()
            val safeStatus = if (rawStatus in PaymentStatus.all) rawStatus else PaymentStatus.PAID

            val expense = ExpenseEntity(
                id = existing?.expense?.id ?: 0L,
                syncId = syncId,
                projectId = localProjectId,
                categoryId = category?.id,
                categoryNameSnapshot = category?.name ?: categoryName,
                supplierId = existing?.expense?.supplierId,
                supplierName = (data["supplierName"] as? String).orEmpty(),
                supplierContact = (data["supplierContact"] as? String).orEmpty(),
                referenceNumber = (data["referenceNumber"] as? String).orEmpty(),
                expenseDateMillis = (data["expenseDateMillis"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                title = (data["title"] as? String)?.ifBlank { "Expense" } ?: "Expense",
                description = (data["description"] as? String).orEmpty(),
                subtotal = (data["subtotal"] as? Number)?.toDouble() ?: 0.0,
                discount = (data["discount"] as? Number)?.toDouble() ?: 0.0,
                taxPercentage = (data["taxPercentage"] as? Number)?.toDouble() ?: 0.0,
                taxAmount = (data["taxAmount"] as? Number)?.toDouble() ?: 0.0,
                transportationCharges = (data["transportationCharges"] as? Number)?.toDouble() ?: 0.0,
                totalAmount = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0,
                paidAmount = (data["paidAmount"] as? Number)?.toDouble() ?: 0.0,
                paymentMethod = (data["paymentMethod"] as? String).orEmpty().ifBlank { "Cash" },
                paymentStatus = safeStatus,
                notes = (data["notes"] as? String).orEmpty(),
                createdAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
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

            expenseDao.saveExpenseWithItems(expense, items, recordInitialPayment = true)
            if (existing == null) mergedCount++
        }

        // 5. Materials
        val materialDocToLocalId = mutableMapOf<String, Long>()
        val existingMaterials = materialDao.getAllMaterialsOnce()
        val projLocalToSync = projectSyncToLocalId.entries.associate { (k, v) -> v to k }
        existingMaterials.forEach { mat ->
            val pSync = projLocalToSync[mat.projectId]
            if (pSync != null) {
                materialDocToLocalId[materialDocId(pSync, mat)] = mat.id
            }
        }

        val matSnap = root.collection("materials").get().await()
        for (doc in matSnap.documents) {
            val data = doc.data ?: continue
            val docId = sanitizeId((data["docId"] as? String)?.ifBlank { doc.id } ?: doc.id)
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
                if (remoteUpdated >= existing.updatedAt) {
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
        }

        // 6. Material Transactions
        val existingTxs = materialDao.getAllTransactionsOnce()
        val txSignatures = existingTxs.map {
            "${it.materialId}|${it.type}|${it.quantity}|${it.transactionDateMillis}|${it.createdAt}"
        }.toMutableSet()

        val mtxSnap = root.collection("material_transactions").get().await()
        for (doc in mtxSnap.documents) {
            val data = doc.data ?: continue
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

        val wrkSnap = root.collection("workers").get().await()
        for (doc in wrkSnap.documents) {
            val data = doc.data ?: continue
            val docId = sanitizeId((data["docId"] as? String)?.ifBlank { doc.id } ?: doc.id)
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
                if (remoteUpdated >= existing.updatedAt) {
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
        val attSnap = root.collection("worker_attendance").get().await()
        for (doc in attSnap.documents) {
            val data = doc.data ?: continue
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

        val paySnap = root.collection("worker_payments").get().await()
        for (doc in paySnap.documents) {
            val data = doc.data ?: continue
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
        val remSnap = root.collection("reminders").get().await()
        for (doc in remSnap.documents) {
            val data = doc.data ?: continue
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { doc.id } ?: doc.id)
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
            } else if (remoteUpdated >= existing.updatedAt) {
                reminderDao.update(entity)
            }
        }

        // 11. Notification History (user-scoped, deduplicated by syncId)
        val notifSnap = root.collection("notifications").get().await()
        for (doc in notifSnap.documents) {
            val data = doc.data ?: continue
            val syncId = sanitizeId((data["syncId"] as? String)?.ifBlank { doc.id } ?: doc.id)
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
            } else if (remoteUpdated >= existing.updatedAt) {
                notificationDao.update(entity)
            }
        }

        // 12. Notification Settings
        val settingsDoc = root.collection("notification_settings").document("default").get().await()
        val settingsData = settingsDoc.data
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

    private suspend fun pushAllForUser(uid: String): Int {
        var pushedCount = 0

        val projects = projectDao.getAllProjectsOnce()
        val projectIdToSyncId = projects.associate { it.id to sanitizeId(it.syncId) }

        for (project in projects) {
            pushProjectDoc(uid, project)
            pushedCount++
        }

        for (category in categoryDao.getCustomCategoriesOnce()) {
            pushCustomCategoryDoc(uid, category)
            pushedCount++
        }

        for (currency in customCurrencyDao.getAllOnce()) {
            pushCustomCurrencyDoc(uid, currency)
            pushedCount++
        }

        for (detail in expenseDao.getAllExpensesWithDetailsOnce()) {
            val projSyncId = projectIdToSyncId[detail.expense.projectId] ?: continue
            pushExpenseDoc(uid, detail, projSyncId)
            pushedCount++
        }

        val materials = materialDao.getAllMaterialsOnce()
        val materialIdToDocId = mutableMapOf<Long, String>()
        for (mat in materials) {
            val projSyncId = projectIdToSyncId[mat.projectId] ?: continue
            val docId = pushMaterialDoc(uid, mat, projSyncId)
            materialIdToDocId[mat.id] = docId
            pushedCount++
        }

        for (tx in materialDao.getAllTransactionsOnce()) {
            val projSyncId = projectIdToSyncId[tx.projectId] ?: continue
            val matDocId = materialIdToDocId[tx.materialId] ?: continue
            pushMaterialTxDoc(uid, tx, projSyncId, matDocId)
            pushedCount++
        }

        val workers = labourDao.getAllWorkersOnce()
        val workerIdToDocId = mutableMapOf<Long, String>()
        for (worker in workers) {
            val projSyncId = projectIdToSyncId[worker.projectId] ?: continue
            val docId = pushWorkerDoc(uid, worker, projSyncId)
            workerIdToDocId[worker.id] = docId
            pushedCount++
        }

        for (att in labourDao.getAllAttendanceOnce()) {
            val projSyncId = projectIdToSyncId[att.projectId] ?: continue
            val wrkDocId = workerIdToDocId[att.workerId] ?: continue
            pushAttendanceDoc(uid, att, projSyncId, wrkDocId)
            pushedCount++
        }

        for (pay in labourDao.getAllPaymentsOnce()) {
            val projSyncId = projectIdToSyncId[pay.projectId] ?: continue
            val wrkDocId = workerIdToDocId[pay.workerId] ?: continue
            pushWorkerPaymentDoc(uid, pay, projSyncId, wrkDocId)
            pushedCount++
        }

        for (reminder in reminderDao.getAllForUserOnce(uid)) {
            pushReminderDoc(uid, reminder)
            pushedCount++
        }

        for (notif in notificationDao.getAllForUserOnce(uid).take(200)) {
            pushNotificationDoc(uid, notif)
            pushedCount++
        }

        val currentSettings = notificationSettingsRepository.getSettings(uid)
        if (currentSettings.updatedAt > 0L) {
            pushNotificationSettingsDoc(uid, currentSettings)
            pushedCount++
        }

        return pushedCount
    }

    // -------------------------------------------------------------------------
    // Per-Entity Firestore Mappers (strictly matching firestore.rules schemas)
    // -------------------------------------------------------------------------

    private suspend fun pushProjectDoc(uid: String, project: ProjectEntity) {
        val docId = sanitizeId(project.syncId)
        val docRef = userRoot(uid).collection("projects").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushExpenseDoc(uid: String, detail: ExpenseWithDetails, projectSyncId: String) {
        val exp = detail.expense
        val docId = sanitizeId(exp.syncId)
        val docRef = userRoot(uid).collection("expenses").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushMaterialDoc(uid: String, item: MaterialItemEntity, projectSyncId: String): String {
        val docId = materialDocId(projectSyncId, item)
        val docRef = userRoot(uid).collection("materials").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
        return docId
    }

    private suspend fun pushMaterialTxDoc(
        uid: String,
        tx: MaterialTransactionEntity,
        projectSyncId: String,
        materialDocId: String
    ) {
        val docId = materialTxDocId(projectSyncId, tx)
        val docRef = userRoot(uid).collection("material_transactions").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushWorkerDoc(uid: String, worker: WorkerEntity, projectSyncId: String): String {
        val docId = workerDocId(projectSyncId, worker)
        val docRef = userRoot(uid).collection("workers").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
        return docId
    }

    private suspend fun pushAttendanceDoc(
        uid: String,
        att: WorkerAttendanceEntity,
        projectSyncId: String,
        workerDocId: String
    ) {
        val docId = attendanceDocId(workerDocId, att.dateKey)
        val docRef = userRoot(uid).collection("worker_attendance").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushWorkerPaymentDoc(
        uid: String,
        pay: WorkerPaymentEntity,
        projectSyncId: String,
        workerDocId: String
    ) {
        val docId = workerPaymentDocId(projectSyncId, pay)
        val docRef = userRoot(uid).collection("worker_payments").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushCustomCategoryDoc(uid: String, cat: CategoryEntity) {
        val docId = sanitizeId(cat.syncId)
        val docRef = userRoot(uid).collection("custom_categories").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushCustomCurrencyDoc(uid: String, cur: CustomCurrencyEntity) {
        val code = sanitizeId(cur.code.trim().uppercase(Locale.US)).take(6)
        if (code.length < 2) return
        val docRef = userRoot(uid).collection("custom_currencies").document(code)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushReminderDoc(uid: String, reminder: ReminderEntity) {
        val docId = sanitizeId(reminder.syncId)
        val docRef = userRoot(uid).collection("reminders").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushNotificationDoc(uid: String, notif: AppNotificationEntity) {
        val docId = sanitizeId(notif.syncId)
        val docRef = userRoot(uid).collection("notifications").document(docId)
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun pushNotificationSettingsDoc(uid: String, settings: NotificationSettings) {
        val clean = NotificationSettingsRepository.sanitize(settings)
        val docRef = userRoot(uid).collection("notification_settings").document("default")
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
        upsertDocument(docRef, createFields, mutableFields)
    }

    private suspend fun upsertDocument(
        docRef: DocumentReference,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        val existing = docRef.get().await()
        if (existing.exists()) {
            docRef.update(updateMap).await()
        } else {
            docRef.set(createMap).await()
        }
    }

    private suspend fun deleteByProjectSyncId(root: DocumentReference, collectionName: String, projectSyncId: String) {
        val snap = root.collection(collectionName)
            .whereEqualTo("projectSyncId", projectSyncId)
            .get()
            .await()
        for (doc in snap.documents) {
            doc.reference.delete().await()
        }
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

        fun materialTxDocId(projectSyncId: String, tx: MaterialTransactionEntity): String =
            sanitizeId("mtx_${shortProjectKey(projectSyncId)}_${tx.createdAt}_${tx.id}")

        fun workerDocId(projectSyncId: String, worker: WorkerEntity): String {
            val nameSlug = worker.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
            return sanitizeId("wrk_${shortProjectKey(projectSyncId)}_${nameSlug}_${worker.createdAt}")
        }

        fun attendanceDocId(workerDocId: String, dateKey: String): String =
            sanitizeId("att_${workerDocId.take(64)}_${dateKey.take(16)}")

        fun workerPaymentDocId(projectSyncId: String, pay: WorkerPaymentEntity): String =
            sanitizeId("wpy_${shortProjectKey(projectSyncId)}_${pay.createdAt}_${pay.id}")
    }
}
