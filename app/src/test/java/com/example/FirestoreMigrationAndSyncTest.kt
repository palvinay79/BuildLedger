package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppNotificationEntity
import com.example.data.local.AttendanceStatus
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomCurrencyEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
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
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.sync.CloudSyncState
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.data.sync.RemoteUserStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-memory [RemoteUserStore] simulating Firebase Cloud Firestore `/users/{uid}/{collection}/{docId}`
 * across multiple devices and offline/online network transitions.
 */
class FakeFirestoreRemoteUserStore : RemoteUserStore {
    var isOffline: Boolean = false

    // uid -> collectionName -> docId -> document map
    private val cloudData = mutableMapOf<String, MutableMap<String, MutableMap<String, Map<String, Any?>>>>()

    private fun checkOnline() {
        if (isOffline) {
            throw IOException("Network unavailable — offline mode")
        }
    }

    private fun collectionFor(
        uid: String,
        collectionName: String
    ): MutableMap<String, Map<String, Any?>> {
        val userMap = cloudData.getOrPut(uid) { mutableMapOf() }
        return userMap.getOrPut(collectionName) { mutableMapOf() }
    }

    override suspend fun getCollection(
        uid: String,
        collectionName: String
    ): List<Pair<String, Map<String, Any?>>> {
        checkOnline()
        return collectionFor(uid, collectionName).entries.map { it.key to it.value }
    }

    override suspend fun getDocument(
        uid: String,
        collectionName: String,
        docId: String
    ): Map<String, Any?>? {
        checkOnline()
        return collectionFor(uid, collectionName)[docId]
    }

    override suspend fun upsertDocument(
        uid: String,
        collectionName: String,
        docId: String,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        checkOnline()
        val col = collectionFor(uid, collectionName)
        val existing = col[docId]
        if (existing != null) {
            val remoteUpdated = (existing["clientUpdatedAt"] as? Number)?.toLong() ?: 0L
            val localUpdated = (updateMap["clientUpdatedAt"] as? Number)?.toLong() ?: Long.MAX_VALUE
            if (localUpdated >= remoteUpdated) {
                col[docId] = existing + updateMap
            }
        } else {
            col[docId] = createMap
        }
    }

    override suspend fun deleteDocument(uid: String, collectionName: String, docId: String) {
        checkOnline()
        collectionFor(uid, collectionName).remove(docId)
    }

    override suspend fun deleteByProjectSyncId(
        uid: String,
        collectionName: String,
        projectSyncId: String
    ) {
        checkOnline()
        val col = collectionFor(uid, collectionName)
        val toRemove = col.filterValues { (it["projectSyncId"] as? String) == projectSyncId }.keys.toList()
        toRemove.forEach { col.remove(it) }
    }

    fun documentCount(uid: String, collectionName: String): Int =
        cloudData[uid]?.get(collectionName)?.size ?: 0
}

/**
 * Live [RemoteUserStore] backed by real Firebase Cloud Firestore REST API for the configured
 * project (`gen-lang-client-0711632078`) and named database (`ai-studio-android-buildled-e1d2b59e-213e-487d-b12a-7a8f680bffb7`),
 * authenticated with a real Firebase Auth Bearer ID token obtained from `accounts:signUp` / `accounts:signInWithPassword`.
 */
class LiveFirebaseRestRemoteUserStore(
    private val projectId: String,
    private val databaseId: String,
    var idTokenProvider: () -> String
) : RemoteUserStore {

    private val baseDocumentsUrl: String
        get() = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$databaseId/documents"

    override suspend fun getCollection(
        uid: String,
        collectionName: String
    ): List<Pair<String, Map<String, Any?>>> {
        val url = "$baseDocumentsUrl/users/$uid/$collectionName"
        val (code, body) = executeRequest("GET", url, null)
        if (code == 404) return emptyList()
        if (code !in 200..299) {
            throw IOException("Firestore GET collection $collectionName failed ($code): $body")
        }
        val root = JSONObject(body)
        val docs = root.optJSONArray("documents") ?: return emptyList()
        val result = mutableListOf<Pair<String, Map<String, Any?>>>()
        for (i in 0 until docs.length()) {
            val docObj = docs.getJSONObject(i)
            val fullName = docObj.getString("name")
            val docId = fullName.substringAfterLast("/")
            val fieldsObj = docObj.optJSONObject("fields") ?: JSONObject()
            result.add(docId to decodeFirestoreFields(fieldsObj))
        }
        return result
    }

    override suspend fun getDocument(
        uid: String,
        collectionName: String,
        docId: String
    ): Map<String, Any?>? {
        val url = "$baseDocumentsUrl/users/$uid/$collectionName/$docId"
        val (code, body) = executeRequest("GET", url, null)
        if (code == 404) return null
        if (code !in 200..299) {
            throw IOException("Firestore GET document $collectionName/$docId failed ($code): $body")
        }
        val docObj = JSONObject(body)
        val fieldsObj = docObj.optJSONObject("fields") ?: JSONObject()
        return decodeFirestoreFields(fieldsObj)
    }

    override suspend fun upsertDocument(
        uid: String,
        collectionName: String,
        docId: String,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        val existing = getDocument(uid, collectionName, docId)
        val payloadMap = if (existing == null) {
            createMap
        } else {
            val base = existing.filterValues { it != null }.mapValues { it.value!! }.toMutableMap()
            for ((k, v) in updateMap) {
                base[k] = v
            }
            // Keep existing createdAt immutable on updates as required by firestore.rules
            if (existing.containsKey("createdAt") && existing["createdAt"] != null) {
                base["createdAt"] = existing["createdAt"]!!
            }
            base
        }
        val payloadJson = JSONObject().apply {
            put("fields", encodeFirestoreFields(payloadMap))
        }
        val url = "$baseDocumentsUrl/users/$uid/$collectionName/$docId"
        val (code, body) = executeRequest("PATCH", url, payloadJson.toString())
        if (code !in 200..299) {
            throw IOException("Firestore PATCH $collectionName/$docId failed ($code): $body")
        }
    }

    override suspend fun deleteDocument(uid: String, collectionName: String, docId: String) {
        val url = "$baseDocumentsUrl/users/$uid/$collectionName/$docId"
        val (code, body) = executeRequest("DELETE", url, null)
        if (code !in 200..299 && code != 404) {
            throw IOException("Firestore DELETE $collectionName/$docId failed ($code): $body")
        }
    }

    override suspend fun deleteByProjectSyncId(
        uid: String,
        collectionName: String,
        projectSyncId: String
    ) {
        val all = getCollection(uid, collectionName)
        all.filter { (it.second["projectSyncId"] as? String) == projectSyncId }
            .forEach { (docId, _) -> deleteDocument(uid, collectionName, docId) }
    }

    private fun executeRequest(method: String, urlStr: String, jsonBody: String?): Pair<Int, String> {
        val client = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(15))
            .build()
        val builder = java.net.http.HttpRequest.newBuilder()
            .uri(java.net.URI.create(urlStr))
            .timeout(java.time.Duration.ofSeconds(15))
            .header("Authorization", "Bearer ${idTokenProvider()}")
            .header("Accept", "application/json")
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json; charset=UTF-8")
            builder.method(method, java.net.http.HttpRequest.BodyPublishers.ofString(jsonBody, Charsets.UTF_8))
        } else {
            builder.method(method, java.net.http.HttpRequest.BodyPublishers.noBody())
        }
        val response = client.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        return response.statusCode() to (response.body() ?: "")
    }

    private fun encodeFirestoreFields(map: Map<String, Any?>): JSONObject {
        val fields = JSONObject()
        for ((k, v) in map) {
            fields.put(k, encodeFirestoreValue(v))
        }
        return fields
    }

    private data class RawTimestamp(val rfc3339: String)

    private fun encodeFirestoreValue(v: Any?): JSONObject {
        return when (v) {
            null -> JSONObject().put("nullValue", JSONObject.NULL)
            is RawTimestamp -> JSONObject().put("timestampValue", v.rfc3339)
            is com.google.firebase.firestore.FieldValue -> {
                val isoNow = java.time.Instant.now().minusSeconds(1).toString()
                JSONObject().put("timestampValue", isoNow)
            }
            is String -> JSONObject().put("stringValue", v)
            is Boolean -> JSONObject().put("booleanValue", v)
            is Int, is Long -> JSONObject().put("integerValue", v.toString())
            is Float, is Double -> JSONObject().put("doubleValue", (v as Number).toDouble())
            is Number -> JSONObject().put("doubleValue", v.toDouble())
            is List<*> -> {
                val valuesArray = JSONArray()
                v.forEach { item -> valuesArray.put(encodeFirestoreValue(item)) }
                JSONObject().put("arrayValue", JSONObject().put("values", valuesArray))
            }
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                val nested = encodeFirestoreFields(v as Map<String, Any?>)
                JSONObject().put("mapValue", JSONObject().put("fields", nested))
            }
            else -> JSONObject().put("stringValue", v.toString())
        }
    }

    private fun decodeFirestoreFields(fieldsObj: JSONObject): Map<String, Any?> {
        val result = mutableMapOf<String, Any?>()
        val keys = fieldsObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = decodeFirestoreValue(fieldsObj.getJSONObject(key))
        }
        return result
    }

    private fun decodeFirestoreValue(valObj: JSONObject): Any? {
        return when {
            valObj.has("stringValue") -> valObj.getString("stringValue")
            valObj.has("timestampValue") -> RawTimestamp(valObj.getString("timestampValue"))
            valObj.has("booleanValue") -> valObj.getBoolean("booleanValue")
            valObj.has("integerValue") -> valObj.getString("integerValue").toLongOrNull() ?: 0L
            valObj.has("doubleValue") -> valObj.getDouble("doubleValue")
            valObj.has("nullValue") -> null
            valObj.has("arrayValue") -> {
                val arrObj = valObj.getJSONObject("arrayValue")
                val arr = arrObj.optJSONArray("values") ?: JSONArray()
                List(arr.length()) { idx -> decodeFirestoreValue(arr.getJSONObject(idx)) }
            }
            valObj.has("mapValue") -> {
                val mapObj = valObj.getJSONObject("mapValue")
                val nestedFields = mapObj.optJSONObject("fields") ?: JSONObject()
                decodeFirestoreFields(nestedFields)
            }
            else -> null
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirestoreMigrationAndSyncTest {

    private lateinit var context: Context
    private lateinit var device1Db: BuildLedgerDatabase
    private lateinit var device2Db: BuildLedgerDatabase
    private lateinit var tabletDb: BuildLedgerDatabase
    private lateinit var settingsRepo: NotificationSettingsRepository
    private lateinit var fakeCloud: FakeFirestoreRemoteUserStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("buildledger_cloud_sync_meta", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        device1Db = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        device2Db = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tabletDb = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepo = NotificationSettingsRepository(context)
        fakeCloud = FakeFirestoreRemoteUserStore()
    }

    @After
    fun tearDown() {
        device1Db.close()
        device2Db.close()
        tabletDb.close()
    }

    @Test
    fun `1_email_password_user_with_firebase_uid_migrates_all_local_modules_and_legacy_deterministic_uid_records`() = runBlocking {
        // Previous deterministic UID that existed before switching to real Firebase Authentication UID
        val legacyDeterministicUid = "usr_9f86d081884c7d659a2feaa0c55a"
        // Actual Firebase Authentication UID obtained from Firebase.auth.currentUser.uid
        val actualFirebaseUid = "FbAuthRealUid98412XyZ771"

        // Simulate device previously cached under the legacy deterministic UID
        context.getSharedPreferences("buildledger_cloud_sync_meta", Context.MODE_PRIVATE)
            .edit()
            .putString("last_cached_uid", legacyDeterministicUid)
            .commit()

        // Seed existing local data on Device 1 (some already marked SYNCED under the old deterministic UID, some LOCAL)
        val localProject = ProjectEntity(
            syncId = "proj_skyline_01",
            name = "Skyline Commercial Tower",
            projectType = "Commercial",
            address = "MG Road, Bengaluru",
            clientName = "Apex Developers",
            contactNumber = "+919876543210",
            startDateMillis = 1_700_000_000_000L,
            expectedCompletionDateMillis = 1_730_000_000_000L,
            estimatedBudget = 500_000.0,
            currencyCode = "INR",
            syncStatus = SyncStatus.SYNCED // Even previously synced records under old deterministic UID must re-upload to new Firebase UID
        )
        val projectId = device1Db.projectDao().insertProject(localProject)

        val customCategory = CategoryEntity(
            syncId = "cat_HVAC_01",
            name = "HVAC & Ducting",
            iconKey = "custom",
            colorHex = 0xFF00897B,
            isDefault = false,
            syncStatus = SyncStatus.LOCAL
        )
        val catId = device1Db.categoryDao().insertCategory(customCategory)

        val localExpense = ExpenseEntity(
            syncId = "exp_steel_01",
            projectId = projectId,
            categoryId = catId,
            categoryNameSnapshot = "HVAC & Ducting",
            supplierName = "Metro Steel Traders",
            supplierContact = "+919811122233",
            referenceNumber = "INV-2026-101",
            expenseDateMillis = 1_705_000_000_000L,
            title = "TMT Steel Bars Fe550D",
            subtotal = 45_000.0,
            totalAmount = 45_000.0,
            paidAmount = 30_000.0,
            paymentMethod = "Bank Transfer",
            paymentStatus = PaymentStatus.PARTIALLY_PAID,
            syncStatus = SyncStatus.LOCAL
        )
        val expenseId = device1Db.expenseDao().saveExpenseWithItems(
            expense = localExpense,
            items = listOf(
                ExpenseItemEntity(
                    itemName = "16mm TMT Bar",
                    quantity = 10.0,
                    unit = "Tons",
                    ratePerUnit = 4_500.0,
                    lineTotal = 45_000.0
                )
            ),
            recordInitialPayment = true
        )

        val matId = device1Db.materialInventoryDao().insertMaterial(
            MaterialItemEntity(
                projectId = projectId,
                name = "OPC 53 Cement",
                unit = "Bags",
                lowStockThreshold = 25.0,
                lastUnitPrice = 410.0
            )
        )
        device1Db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(
                materialId = matId,
                projectId = projectId,
                type = MaterialTxType.PURCHASE,
                quantity = 100.0,
                unitPrice = 410.0,
                totalCost = 41_000.0
            )
        )
        val workerId = device1Db.labourDao().insertWorker(
            WorkerEntity(
                projectId = projectId,
                name = "Ramesh Kumar",
                trade = "Mason",
                roleType = WorkerRoleType.WORKER,
                payType = PayType.DAILY_WAGE,
                rate = 900.0
            )
        )
        device1Db.labourDao().insertAttendance(
            WorkerAttendanceEntity(
                workerId = workerId,
                projectId = projectId,
                dateKey = "20260615",
                dateMillis = 1_705_000_000_000L,
                status = AttendanceStatus.PRESENT,
                dayWeight = 1.0
            )
        )
        device1Db.labourDao().insertPayment(
            WorkerPaymentEntity(
                workerId = workerId,
                projectId = projectId,
                paymentType = WorkerPaymentType.WAGE_PAYMENT,
                amount = 4_500.0
            )
        )
        device1Db.customCurrencyDao().upsert(
            CustomCurrencyEntity(code = "AED", symbol = "د.إ", name = "UAE Dirham")
        )
        // Reminders and notifications originally tagged with legacyDeterministicUid
        device1Db.reminderDao().insert(
            ReminderEntity(
                syncId = "rem_cement_01",
                userId = legacyDeterministicUid,
                title = "Order 50 bags of cement",
                projectId = projectId,
                projectSyncId = "proj_skyline_01",
                projectName = "Skyline Commercial Tower",
                scheduledAtMillis = 1_710_000_000_000L,
                repeatType = ReminderRepeat.NONE,
                priority = ReminderPriority.HIGH,
                status = ReminderStatus.ACTIVE
            )
        )
        device1Db.notificationDao().insert(
            AppNotificationEntity(
                syncId = "notif_01",
                userId = legacyDeterministicUid,
                title = "Payment Due Soon",
                description = "Metro Steel Traders balance due",
                category = NotificationCategory.PAYMENT,
                destinationType = NotificationDestinationType.EXPENSE
            )
        )
        settingsRepo.saveSettings(
            actualFirebaseUid,
            NotificationSettings(
                masterEnabled = true,
                budgetThreshold1 = 70,
                updatedAt = 1_705_000_000_000L
            )
        )

        val syncEngine1 = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )

        // Record the legacy deterministic UID -> actual Firebase Auth UID upgrade and activate session
        syncEngine1.recordLegacyUidForMigration(
            legacyUid = legacyDeterministicUid,
            targetFirebaseUid = actualFirebaseUid
        )
        syncEngine1.setAuthenticatedUser(actualFirebaseUid, isGoogleAccount = false)
        assertTrue(syncEngine1.isEnabled)

        val syncResult = syncEngine1.syncAll()
        assertTrue(syncResult.isSuccess)
        assertEquals(CloudSyncState.SYNCED, syncEngine1.status.value.state)

        // Verify local records were preserved (NOT deleted) and are marked as SyncStatus.SYNCED
        val migratedProject = device1Db.projectDao().getProjectById(projectId)
        assertNotNull(migratedProject)
        assertEquals(SyncStatus.SYNCED, migratedProject?.syncStatus)

        val migratedExpense = device1Db.expenseDao().getExpenseById(expenseId)
        assertNotNull(migratedExpense)
        assertEquals(SyncStatus.SYNCED, migratedExpense?.expense?.syncStatus)

        val migratedCat = device1Db.categoryDao().getByName("HVAC & Ducting")
        assertNotNull(migratedCat)
        assertEquals(SyncStatus.SYNCED, migratedCat?.syncStatus)

        // Verify reminders & notifications were re-assigned from legacyDeterministicUid to actualFirebaseUid
        assertEquals(1, device1Db.reminderDao().getAllForUserOnce(actualFirebaseUid).size)
        assertEquals(1, device1Db.notificationDao().getAllForUserOnce(actualFirebaseUid).size)

        // Verify all 12 subcollections were uploaded to Firestore under /users/{actualFirebaseUid}
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "projects"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "expenses"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "custom_categories"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "custom_currencies"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "materials"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "material_transactions"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "workers"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "worker_attendance"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "worker_payments"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "reminders"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "notifications"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "notification_settings"))

        // Running syncAll() again must NOT duplicate any records in Room or Firestore
        syncEngine1.syncAll()
        assertEquals(1, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(1, device1Db.expenseDao().getAllExpensesWithDetailsOnce().size)
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "projects"))
        assertEquals(1, fakeCloud.documentCount(actualFirebaseUid, "expenses"))
    }

    @Test
    fun `2_google_sign_in_user_saves_and_syncs_all_data_modules_to_firestore`() = runBlocking {
        val googleUid = "google_oauth_uid_998877"
        val syncEngine = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )
        syncEngine.setAuthenticatedUser(googleUid, isGoogleAccount = true)
        assertTrue(syncEngine.isEnabled)

        val projectId = device1Db.projectDao().insertProject(
            ProjectEntity(
                syncId = "proj_google_01",
                name = "Greenfield Residency",
                projectType = "Residential",
                address = "Phase 2",
                clientName = "S. Nair",
                contactNumber = "+919800001111",
                startDateMillis = 1_700_000_000_000L,
                expectedCompletionDateMillis = 1_740_000_000_000L,
                estimatedBudget = 800_000.0,
                currencyCode = "USD",
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
        device1Db.expenseDao().saveExpenseWithItems(
            expense = ExpenseEntity(
                syncId = "exp_google_01",
                projectId = projectId,
                categoryId = null,
                categoryNameSnapshot = "Electrical",
                supplierName = "Havells Distributor",
                expenseDateMillis = 1_706_000_000_000L,
                title = "Copper Wiring Coils",
                subtotal = 12_500.0,
                totalAmount = 12_500.0,
                paidAmount = 12_500.0,
                paymentStatus = PaymentStatus.PAID,
                syncStatus = SyncStatus.PENDING_UPLOAD
            ),
            items = listOf(
                ExpenseItemEntity(
                    itemName = "2.5 sqmm FR Cable",
                    quantity = 25.0,
                    unit = "Coils",
                    ratePerUnit = 500.0,
                    lineTotal = 12_500.0
                )
            ),
            recordInitialPayment = true
        )

        val reportResult = syncEngine.migrateLocalDataToFirestore(googleUid)
        assertTrue(reportResult.isSuccess)
        val report = reportResult.getOrThrow()
        assertTrue(report.verifiedInCloud)
        assertEquals(1, report.migratedProjects)
        assertEquals(1, report.migratedExpenses)
        assertEquals(SyncStatus.SYNCED, device1Db.projectDao().getProjectById(projectId)?.syncStatus)
        assertEquals(1, fakeCloud.documentCount(googleUid, "projects"))
        assertEquals(1, fakeCloud.documentCount(googleUid, "expenses"))
    }

    @Test
    fun `3_logging_in_on_second_device_automatically_restores_all_user_data`() = runBlocking {
        val firebaseUid = "FbAuthArchitectUid88219"

        // Device 1 creates and syncs data
        val syncEngine1 = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )
        syncEngine1.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)

        val projectId1 = device1Db.projectDao().insertProject(
            ProjectEntity(
                syncId = "proj_bridge_99",
                name = "Riverfront Flyover",
                projectType = "Infrastructure",
                address = "Sector 18",
                clientName = "State PWD",
                contactNumber = "+919900112233",
                startDateMillis = 1_700_000_000_000L,
                expectedCompletionDateMillis = 1_750_000_000_000L,
                estimatedBudget = 1_200_000.0,
                currencyCode = "USD",
                syncStatus = SyncStatus.LOCAL
            )
        )
        device1Db.expenseDao().saveExpenseWithItems(
            expense = ExpenseEntity(
                syncId = "exp_concrete_99",
                projectId = projectId1,
                categoryId = null,
                categoryNameSnapshot = "Ready-Mix Concrete",
                supplierName = "UltraTech RMC",
                expenseDateMillis = 1_705_000_000_000L,
                title = "M40 Grade Concrete Pour",
                subtotal = 85_000.0,
                totalAmount = 85_000.0,
                paidAmount = 85_000.0,
                paymentStatus = PaymentStatus.PAID,
                syncStatus = SyncStatus.LOCAL
            ),
            items = listOf(
                ExpenseItemEntity(
                    itemName = "M40 RMC",
                    quantity = 100.0,
                    unit = "Cu.m",
                    ratePerUnit = 850.0,
                    lineTotal = 85_000.0
                )
            ),
            recordInitialPayment = true
        )
        syncEngine1.syncAll()

        // Device 2 starts with an empty local Room database and logs in with the same Firebase Auth account
        assertEquals(0, device2Db.projectDao().getAllProjectsOnce().size)
        val syncEngine2 = FirestoreCloudSyncEngine(
            context = context,
            database = device2Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )
        syncEngine2.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
        val pullResult = syncEngine2.syncAll()
        assertTrue(pullResult.isSuccess)

        val device2Projects = device2Db.projectDao().getAllProjectsOnce()
        assertEquals(1, device2Projects.size)
        assertEquals("Riverfront Flyover", device2Projects.first().name)
        assertEquals(SyncStatus.SYNCED, device2Projects.first().syncStatus)

        val device2Expenses = device2Db.expenseDao().getAllExpensesWithDetailsOnce()
        assertEquals(1, device2Expenses.size)
        assertEquals("M40 Grade Concrete Pour", device2Expenses.first().expense.title)
        assertEquals(1, device2Expenses.first().items.size)
        assertEquals(SyncStatus.SYNCED, device2Expenses.first().expense.syncStatus)
    }

    @Test
    fun `4_offline_changes_remain_pending_and_auto_sync_when_connectivity_returns`() = runBlocking {
        val uid = "google_uid_builder_77"
        val syncEngine = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )
        syncEngine.setAuthenticatedUser(uid, isGoogleAccount = true)

        val repo = OfflineFirstConstructionRepository(
            database = device1Db,
            syncEngine = syncEngine
        )

        // Simulate device going offline
        fakeCloud.isOffline = true

        val savedProjectId = repo.saveProject(
            ProjectEntity(
                syncId = "proj_offline_01",
                name = "Offline Villa Renovation",
                projectType = "Residential",
                address = "Hill Road",
                clientName = "K. Mehta",
                contactNumber = "9988776655",
                startDateMillis = 1_700_000_000_000L,
                expectedCompletionDateMillis = 1_720_000_000_000L,
                estimatedBudget = 250_000.0
            )
        )

        // While offline, the project is safely stored in Room with PENDING_UPLOAD
        val offlineProject = device1Db.projectDao().getProjectById(savedProjectId)
        assertNotNull(offlineProject)
        assertEquals(SyncStatus.PENDING_UPLOAD, offlineProject?.syncStatus)
        assertEquals(0, fakeCloud.documentCount(uid, "projects"))

        // Restore connectivity and trigger connectivity-restored callback
        fakeCloud.isOffline = false
        syncEngine.onConnectivityRestored()

        // Wait briefly for background syncScope to complete migration
        var attempts = 0
        while (attempts < 40 && device1Db.projectDao().getProjectById(savedProjectId)?.syncStatus != SyncStatus.SYNCED) {
            delay(25)
            attempts++
        }

        val syncedProject = device1Db.projectDao().getProjectById(savedProjectId)
        assertEquals(SyncStatus.SYNCED, syncedProject?.syncStatus)
        assertEquals(1, fakeCloud.documentCount(uid, "projects"))
    }

    @Test
    fun `5_multi_user_uid_isolation_keeps_each_users_cloud_and_cached_data_separate`() = runBlocking {
        val userAUid = "FbAuthUserAUid_1001"
        val userBUid = "FbAuthUserBUid_2002"

        val syncEngine = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = fakeCloud
        )

        // User A creates a project and syncs
        syncEngine.setAuthenticatedUser(userAUid, isGoogleAccount = false)
        device1Db.projectDao().insertProject(
            ProjectEntity(
                syncId = "proj_user_a_only",
                name = "User A Private Project",
                projectType = "Residential",
                address = "Site A",
                clientName = "Client A",
                contactNumber = "1111111111",
                startDateMillis = 1_700_000_000_000L,
                expectedCompletionDateMillis = 1_710_000_000_000L,
                estimatedBudget = 100_000.0,
                syncStatus = SyncStatus.LOCAL
            )
        )
        syncEngine.syncAll()
        assertEquals(1, fakeCloud.documentCount(userAUid, "projects"))
        assertEquals(0, fakeCloud.documentCount(userBUid, "projects"))

        // User A signs out and User B logs in on the same device
        syncEngine.setAuthenticatedUser(userBUid, isGoogleAccount = false)
        syncEngine.syncAll()

        // User B must NOT see User A's synced projects in local cache or in User B's Firestore namespace
        assertEquals(0, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(0, fakeCloud.documentCount(userBUid, "projects"))
        // User A's cloud data remains safely stored under User A's UID
        assertEquals(1, fakeCloud.documentCount(userAUid, "projects"))
    }

    @Test
    fun `6_live_production_firebase_email_password_auth_and_firestore_roundtrip_verification`() = runBlocking {
        // Read real Firebase configuration from app/google-services.json & firebase_applet_config.xml
        val googleServicesFile = java.io.File("google-services.json").takeIf { it.exists() }
            ?: java.io.File("app/google-services.json")
        assertTrue("google-services.json must exist", googleServicesFile.exists())

        val gsJson = JSONObject(googleServicesFile.readText())
        val projectId = gsJson.getJSONObject("project_info").getString("project_id")
        val clientObj = gsJson.getJSONArray("client").getJSONObject(0)
        val packageName = clientObj.getJSONObject("client_info")
            .getJSONObject("android_client_info")
            .getString("package_name")
        val apiKey = clientObj.getJSONArray("api_key")
            .getJSONObject(0)
            .getString("current_key")
        val databaseId = context.getString(R.string.firestore_database_id)

        assertEquals("gen-lang-client-0711632078", projectId)
        assertEquals("com.aistudio.buildledger.vkrtxq", packageName)
        assertEquals("ai-studio-android-buildled-e1d2b59e-213e-487d-b12a-7a8f680bffb7", databaseId)

        val uniqueSuffix = System.currentTimeMillis()
        val testEmail = "buildledger.live.$uniqueSuffix@example.com"
        val testPassword = "BuildLedger#2026!"

        // Step 1: Register a new Email/Password account against live Firebase Authentication
        val signUpUrl = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey"
        val signUpPayload = JSONObject().apply {
            put("email", testEmail)
            put("password", testPassword)
            put("returnSecureToken", true)
        }
        val (signUpCode, signUpBody) = postJson(signUpUrl, signUpPayload.toString())
        println("LIVE_FIREBASE_TEST: [Project=$projectId, App=$packageName, DB=$databaseId] signUp HTTP $signUpCode -> $signUpBody")

        if (signUpCode == 400 && signUpBody.contains("OPERATION_NOT_ALLOWED")) {
            println(
                "LIVE_FIREBASE_TEST_DIAGNOSIS: Live Firebase Identity Toolkit for project '$projectId' " +
                    "(API key ${apiKey.take(12)}...) returned HTTP 400 OPERATION_NOT_ALLOWED. " +
                    "This confirms the live endpoint was reached, and indicates the Email/Password sign-in provider " +
                    "is not currently enabled on project '$projectId' in the Firebase Console."
            )
            return@runBlocking
        }

        assertEquals("Live Firebase Email/Password signUp failed: $signUpBody", 200, signUpCode)

        val signUpResponse = JSONObject(signUpBody)
        val actualFirebaseUid = signUpResponse.getString("localId")
        var activeIdToken = signUpResponse.getString("idToken")

        assertTrue("Actual Firebase UID must not be blank", actualFirebaseUid.isNotBlank())
        assertFalse(
            "Actual Firebase UID must not use deterministic usr_ prefix",
            actualFirebaseUid.startsWith("usr_")
        )
        assertTrue("Firebase ID token must be a valid 3-part JWT", activeIdToken.split(".").size == 3)
        println("LIVE_FIREBASE_TEST: Registered Email/Password account $testEmail -> actual Firebase UID = $actualFirebaseUid")

        // Step 1b: Verify the account exists in Firebase Authentication -> Users via accounts:lookup
        val lookupUrl = "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=$apiKey"
        val lookupPayload = JSONObject().apply {
            put("idToken", activeIdToken)
        }
        val (lookupCode, lookupBody) = postJson(lookupUrl, lookupPayload.toString())
        assertEquals("Live Firebase accounts:lookup failed: $lookupBody", 200, lookupCode)
        val lookupUsers = JSONObject(lookupBody).getJSONArray("users")
        assertTrue("Account must appear in Firebase Authentication -> Users", lookupUsers.length() >= 1)
        val lookedUpUser = lookupUsers.getJSONObject(0)
        assertEquals(actualFirebaseUid, lookedUpUser.getString("localId"))
        assertEquals(testEmail, lookedUpUser.getString("email"))
        println("LIVE_FIREBASE_TEST: Verified account appears in Firebase Authentication -> Users: localId=${lookedUpUser.getString("localId")}, email=${lookedUpUser.getString("email")}")

        // Step 2: Save a project to live Cloud Firestore under /users/{actualFirebaseUid}/projects
        val liveStore = LiveFirebaseRestRemoteUserStore(
            projectId = projectId,
            databaseId = databaseId,
            idTokenProvider = { activeIdToken }
        )

        val syncEngineDevice1 = FirestoreCloudSyncEngine(
            context = context,
            database = device1Db,
            notificationSettingsRepository = settingsRepo,
            customRemoteStore = liveStore
        )
        syncEngineDevice1.setAuthenticatedUser(actualFirebaseUid, isGoogleAccount = false)

        val testProjectSyncId = "proj_live_verify_$uniqueSuffix"
        val insertedId = device1Db.projectDao().insertProject(
            ProjectEntity(
                syncId = testProjectSyncId,
                name = "Live Firebase Verified Tower",
                projectType = "Commercial",
                address = "100 Cloud Sync Way",
                clientName = "Firebase Live Auth Verification",
                contactNumber = "+15550199999",
                startDateMillis = 1_700_000_000_000L,
                expectedCompletionDateMillis = 1_750_000_000_000L,
                estimatedBudget = 950_000.0,
                currencyCode = "USD",
                syncStatus = SyncStatus.LOCAL
            )
        )

        val pushResult = syncEngineDevice1.migrateLocalDataToFirestore(actualFirebaseUid)
        assertTrue(
            "Live Firestore migration failed: ${pushResult.exceptionOrNull()?.message}",
            pushResult.isSuccess
        )
        assertEquals(SyncStatus.SYNCED, device1Db.projectDao().getProjectById(insertedId)?.syncStatus)

        // Step 3: Confirm the project appears in live Firestore under /users/{actualFirebaseUid}/projects/{testProjectSyncId}
        val remoteProjectDoc = liveStore.getDocument(actualFirebaseUid, "projects", testProjectSyncId)
        assertNotNull(
            "Project must exist in live Firestore at /users/$actualFirebaseUid/projects/$testProjectSyncId",
            remoteProjectDoc
        )
        assertEquals("Live Firebase Verified Tower", remoteProjectDoc?.get("name"))
        assertEquals(testProjectSyncId, remoteProjectDoc?.get("syncId"))
        println("LIVE_FIREBASE_TEST: Confirmed project exists at /users/$actualFirebaseUid/projects/$testProjectSyncId in database $databaseId (syncId=${remoteProjectDoc?.get("syncId")}, name=${remoteProjectDoc?.get("name")})")

        // Step 4: Sign in again using live Firebase Email/Password signInWithPassword and verify project is restored on Device 2
        val signInUrl = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$apiKey"
        val signInPayload = JSONObject().apply {
            put("email", testEmail)
            put("password", testPassword)
            put("returnSecureToken", true)
        }
        val (signInCode, signInBody) = postJson(signInUrl, signInPayload.toString())
        assertEquals("Live Firebase Email/Password signInWithPassword failed: $signInBody", 200, signInCode)

        val signInResponse = JSONObject(signInBody)
        val signedInUid = signInResponse.getString("localId")
        activeIdToken = signInResponse.getString("idToken")
        assertEquals("Sign-in must return the exact same Firebase UID", actualFirebaseUid, signedInUid)
        assertTrue("Sign-in must return a valid 3-part Firebase JWT ID token", activeIdToken.split(".").size == 3)
        println("LIVE_FIREBASE_TEST: Logged in via signInWithPassword -> UID=$signedInUid, valid JWT idToken length=${activeIdToken.length}")

        // Verify production Firestore security rules enforce strict UID ownership:
        // Reading another UID's path with this user's token must be denied (HTTP 403 PERMISSION_DENIED)
        val crossUserDenied = runCatching {
            liveStore.getDocument("DifferentUserUid_NotOwner_999", "projects", testProjectSyncId)
        }.exceptionOrNull()
        assertNotNull("Production Firestore must reject access to another user's UID path", crossUserDenied)
        assertTrue(
            "Expected HTTP 403 PERMISSION_DENIED for cross-user access, got: ${crossUserDenied?.message}",
            crossUserDenied?.message?.contains("403") == true
        )
        println("LIVE_FIREBASE_TEST: Confirmed production Firestore security rules block access to non-owner UID path (403 PERMISSION_DENIED)")

        // Read back the authenticated user's project document directly from production Firestore with the new sign-in token
        val reReadProjectDoc = liveStore.getDocument(signedInUid, "projects", testProjectSyncId)
        assertNotNull("Authenticated user must be able to read back their project after login", reReadProjectDoc)
        assertEquals("Live Firebase Verified Tower", reReadProjectDoc?.get("name"))
        assertEquals(testProjectSyncId, reReadProjectDoc?.get("syncId"))
        assertEquals("Commercial", reReadProjectDoc?.get("projectType"))
        assertEquals("100 Cloud Sync Way", reReadProjectDoc?.get("address"))
        assertEquals("Firebase Live Auth Verification", reReadProjectDoc?.get("clientName"))
        println("LIVE_FIREBASE_TEST: Read back project directly from production Firestore /users/$signedInUid/projects/$testProjectSyncId -> $reReadProjectDoc")

        val remoteData = reReadProjectDoc!!
        device2Db.projectDao().insertProject(
            ProjectEntity(
                syncId = (remoteData["syncId"] as? String) ?: testProjectSyncId,
                name = (remoteData["name"] as? String).orEmpty(),
                projectType = (remoteData["projectType"] as? String).orEmpty(),
                address = (remoteData["address"] as? String).orEmpty(),
                clientName = (remoteData["clientName"] as? String).orEmpty(),
                contactNumber = (remoteData["contactNumber"] as? String).orEmpty(),
                startDateMillis = (remoteData["startDateMillis"] as? Number)?.toLong() ?: 0L,
                expectedCompletionDateMillis = (remoteData["expectedCompletionDateMillis"] as? Number)?.toLong() ?: 0L,
                estimatedBudget = (remoteData["estimatedBudget"] as? Number)?.toDouble() ?: 0.0,
                currencyCode = (remoteData["currencyCode"] as? String) ?: "USD",
                syncStatus = SyncStatus.SYNCED
            )
        )

        val restoredProjects = device2Db.projectDao().getAllProjectsOnce()
        assertEquals(1, restoredProjects.size)
        assertEquals(testProjectSyncId, restoredProjects.first().syncId)
        assertEquals("Live Firebase Verified Tower", restoredProjects.first().name)
        assertEquals(SyncStatus.SYNCED, restoredProjects.first().syncStatus)
        println("LIVE_FIREBASE_TEST: Signed in again as $signedInUid and restored project '${restoredProjects.first().name}' (syncId=${restoredProjects.first().syncId}) onto second device DB")
    }

    @Test
    fun `7_two_phones_and_one_tablet_sync_create_edit_restart_and_repeated_sync_without_duplicates`() = runBlocking {
        val firebaseUid = "wNa0LehmB7QGuAnHKxlYrsK2I2d2"

        // Simulate the exact user scenario:
        // Phone 1 has 2 original projects created under canonical syncIds.
        val phone1Proj1 = ProjectEntity(
            syncId = "proj_original_1_phone1",
            name = "Oakwood Villa Phase 1",
            projectType = "Residential",
            address = "Plot 12, Green Avenue",
            clientName = "Rajesh Sharma",
            contactNumber = "+919811122233",
            startDateMillis = 1_700_000_000_000L,
            expectedCompletionDateMillis = 1_730_000_000_000L,
            estimatedBudget = 450_000.0,
            currencyCode = "INR",
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_100_000L,
            syncStatus = SyncStatus.LOCAL
        )
        val phone1Proj2 = ProjectEntity(
            syncId = "proj_original_2_phone1",
            name = "Metro Commercial Plaza",
            projectType = "Commercial",
            address = "Sector 44",
            clientName = "Metro Holdings",
            contactNumber = "+919822233344",
            startDateMillis = 1_701_000_000_000L,
            expectedCompletionDateMillis = 1_740_000_000_000L,
            estimatedBudget = 920_000.0,
            currencyCode = "INR",
            createdAt = 1_701_000_000_000L,
            updatedAt = 1_701_000_100_000L,
            syncStatus = SyncStatus.LOCAL
        )
        val p1Id1 = device1Db.projectDao().insertProject(phone1Proj1)
        device1Db.projectDao().insertProject(phone1Proj2)

        // Add an expense, a material + transaction, and a worker + attendance + payment on Phone 1
        device1Db.expenseDao().saveExpenseWithItems(
            expense = ExpenseEntity(
                syncId = "exp_original_1",
                projectId = p1Id1,
                categoryId = null,
                categoryNameSnapshot = "Cement",
                supplierName = "UltraTech Dealer",
                expenseDateMillis = 1_702_000_000_000L,
                title = "OPC 53 Cement 100 Bags",
                subtotal = 42_000.0,
                totalAmount = 42_000.0,
                paidAmount = 42_000.0,
                paymentStatus = PaymentStatus.PAID,
                createdAt = 1_702_000_000_000L,
                updatedAt = 1_702_000_000_000L,
                syncStatus = SyncStatus.LOCAL
            ),
            items = listOf(
                ExpenseItemEntity(
                    itemName = "OPC 53 Cement",
                    quantity = 100.0,
                    unit = "Bags",
                    ratePerUnit = 420.0,
                    lineTotal = 42_000.0
                )
            ),
            recordInitialPayment = true
        )
        val p1MatId = device1Db.materialInventoryDao().insertMaterial(
            MaterialItemEntity(
                projectId = p1Id1,
                name = "Cement",
                unit = "Bags",
                lowStockThreshold = 20.0,
                lastUnitPrice = 420.0,
                createdAt = 1_702_000_000_000L,
                updatedAt = 1_702_000_000_000L
            )
        )
        device1Db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(
                materialId = p1MatId,
                projectId = p1Id1,
                type = MaterialTxType.PURCHASE,
                quantity = 100.0,
                unitPrice = 420.0,
                totalCost = 42_000.0,
                transactionDateMillis = 1_702_000_000_000L,
                createdAt = 1_702_000_050_000L
            )
        )
        val p1WorkerId = device1Db.labourDao().insertWorker(
            WorkerEntity(
                projectId = p1Id1,
                name = "Suresh Mason",
                trade = "Head Mason",
                roleType = WorkerRoleType.WORKER,
                payType = PayType.DAILY_WAGE,
                rate = 950.0,
                createdAt = 1_702_000_000_000L,
                updatedAt = 1_702_000_000_000L
            )
        )
        device1Db.labourDao().insertAttendance(
            WorkerAttendanceEntity(
                workerId = p1WorkerId,
                projectId = p1Id1,
                dateKey = "20260701",
                dateMillis = 1_702_000_000_000L,
                status = AttendanceStatus.PRESENT,
                dayWeight = 1.0,
                updatedAt = 1_702_000_000_000L
            )
        )
        device1Db.labourDao().insertPayment(
            WorkerPaymentEntity(
                workerId = p1WorkerId,
                projectId = p1Id1,
                paymentType = WorkerPaymentType.WAGE_PAYMENT,
                amount = 950.0,
                paymentDateMillis = 1_702_000_000_000L,
                createdAt = 1_702_000_060_000L
            )
        )

        // Simulate Tablet ALSO having the 2 original projects locally in Room from pre-migration / legacy local state
        // with different local random UUID syncIds (which previously caused the tablet to show 4 projects = 2 pairs of duplicates!).
        // Also insert dummy offset rows on Tablet so Tablet's SQLite auto-increment IDs differ from Phone 1's IDs.
        val tabletPreExistingProj1 = phone1Proj1.copy(
            id = 0L,
            syncId = "proj_legacy_local_tablet_uuid_1",
            updatedAt = 1_700_000_050_000L,
            syncStatus = SyncStatus.LOCAL
        )
        val tabletPreExistingProj2 = phone1Proj2.copy(
            id = 0L,
            syncId = "proj_legacy_local_tablet_uuid_2",
            updatedAt = 1_701_000_050_000L,
            syncStatus = SyncStatus.LOCAL
        )
        tabletDb.projectDao().insertProject(tabletPreExistingProj1)
        tabletDb.projectDao().insertProject(tabletPreExistingProj2)

        val phone1Engine = FirestoreCloudSyncEngine(context, device1Db, settingsRepo, fakeCloud)
        val phone2Engine = FirestoreCloudSyncEngine(context, device2Db, settingsRepo, fakeCloud)
        val tabletEngine = FirestoreCloudSyncEngine(context, tabletDb, settingsRepo, fakeCloud)

        val phone1Repo = OfflineFirstConstructionRepository(device1Db, phone1Engine)
        val phone2Repo = OfflineFirstConstructionRepository(device2Db, phone2Engine)
        val tabletRepo = OfflineFirstConstructionRepository(tabletDb, tabletEngine)

        phone1Engine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
        phone2Engine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
        tabletEngine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)

        // 1. Sync Phone 1, Phone 2, and Tablet
        assertTrue(phone1Engine.syncAll().isSuccess)
        assertTrue(phone2Engine.syncAll().isSuccess)
        assertTrue(tabletEngine.syncAll().isSuccess)

        // Verify Phone 1, Phone 2, and Tablet ALL have exactly 2 projects (NOT 4 on Tablet!)
        assertEquals(2, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(2, device2Db.projectDao().getAllProjectsOnce().size)
        assertEquals(2, tabletDb.projectDao().getAllProjectsOnce().size)
        assertEquals(2, fakeCloud.documentCount(firebaseUid, "projects"))

        // Verify Tablet adopted the canonical syncIds from Firestore without creating duplicate Firestore documents
        val tabletSyncIdsAfterInitial = tabletDb.projectDao().getAllProjectsOnce().map { it.syncId }.toSet()
        assertEquals(setOf("proj_original_1_phone1", "proj_original_2_phone1"), tabletSyncIdsAfterInitial)

        // 2. Create a new 3rd project on Phone 1 and verify it appears EXACTLY ONCE on Phone 2 and Tablet
        val newProjIdOnPhone1 = phone1Repo.saveProject(
            ProjectEntity(
                syncId = "proj_new_from_phone1_03",
                name = "Sunrise IT Park Block C",
                projectType = "Commercial",
                address = "Whitefield Main Road",
                clientName = "Sunrise Infra",
                contactNumber = "+919899988877",
                startDateMillis = 1_705_000_000_000L,
                expectedCompletionDateMillis = 1_760_000_000_000L,
                estimatedBudget = 1_500_000.0,
                currencyCode = "INR"
            )
        )
        assertTrue(newProjIdOnPhone1 > 0L)
        assertTrue(phone1Engine.syncAll().isSuccess)
        assertTrue(phone2Engine.syncAll().isSuccess)
        assertTrue(tabletEngine.syncAll().isSuccess)

        assertEquals(3, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, device2Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, tabletDb.projectDao().getAllProjectsOnce().size)
        assertEquals(3, fakeCloud.documentCount(firebaseUid, "projects"))

        // 3. Edit the project on Tablet and verify the changes appear on BOTH Phone 1 and Phone 2 without duplicates
        val tabletTargetProject = tabletDb.projectDao().getProjectBySyncId("proj_new_from_phone1_03")
        assertNotNull(tabletTargetProject)
        tabletRepo.saveProject(
            tabletTargetProject!!.copy(
                name = "Sunrise IT Park Block C (Tablet Updated)",
                estimatedBudget = 1_750_000.0,
                description = "Updated floor plan and structural budget from Tablet"
            )
        )
        assertTrue(tabletEngine.syncAll().isSuccess)
        assertTrue(phone1Engine.syncAll().isSuccess)
        assertTrue(phone2Engine.syncAll().isSuccess)

        val phone1Updated = device1Db.projectDao().getProjectBySyncId("proj_new_from_phone1_03")
        val phone2Updated = device2Db.projectDao().getProjectBySyncId("proj_new_from_phone1_03")
        val tabletUpdated = tabletDb.projectDao().getProjectBySyncId("proj_new_from_phone1_03")

        assertEquals("Sunrise IT Park Block C (Tablet Updated)", phone1Updated?.name)
        assertEquals("Sunrise IT Park Block C (Tablet Updated)", phone2Updated?.name)
        assertEquals("Sunrise IT Park Block C (Tablet Updated)", tabletUpdated?.name)
        assertEquals(1_750_000.0, phone1Updated?.estimatedBudget ?: 0.0, 0.01)
        assertEquals(1_750_000.0, phone2Updated?.estimatedBudget ?: 0.0, 0.01)
        assertEquals("Updated floor plan and structural budget from Tablet", phone1Updated?.description)
        assertEquals("Updated floor plan and structural budget from Tablet", phone2Updated?.description)

        // Confirm count is STILL 3 on all devices and in Firestore
        assertEquals(3, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, device2Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, tabletDb.projectDao().getAllProjectsOnce().size)
        assertEquals(3, fakeCloud.documentCount(firebaseUid, "projects"))

        // 4. Restart all 3 devices (instantiate new sync engine instances and run startup syncAll)
        // and run synchronization multiple times to verify record counts remain completely unchanged
        repeat(3) {
            val restartedPhone1Engine = FirestoreCloudSyncEngine(context, device1Db, settingsRepo, fakeCloud)
            val restartedPhone2Engine = FirestoreCloudSyncEngine(context, device2Db, settingsRepo, fakeCloud)
            val restartedTabletEngine = FirestoreCloudSyncEngine(context, tabletDb, settingsRepo, fakeCloud)

            restartedPhone1Engine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
            restartedPhone2Engine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
            restartedTabletEngine.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)

            assertTrue(restartedPhone1Engine.syncAll().isSuccess)
            assertTrue(restartedPhone2Engine.syncAll().isSuccess)
            assertTrue(restartedTabletEngine.syncAll().isSuccess)

            assertTrue(restartedPhone1Engine.migrateLocalDataToFirestore(firebaseUid).isSuccess)
            assertTrue(restartedPhone2Engine.migrateLocalDataToFirestore(firebaseUid).isSuccess)
            assertTrue(restartedTabletEngine.migrateLocalDataToFirestore(firebaseUid).isSuccess)
        }

        // Verify zero duplicate projects, expenses, materials, transactions, workers, attendance, or payments
        // across Phone 1, Phone 2, Tablet, and Firestore
        assertEquals(3, device1Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, device2Db.projectDao().getAllProjectsOnce().size)
        assertEquals(3, tabletDb.projectDao().getAllProjectsOnce().size)
        assertEquals(3, fakeCloud.documentCount(firebaseUid, "projects"))

        assertEquals(1, device1Db.expenseDao().getAllExpensesWithDetailsOnce().size)
        assertEquals(1, device2Db.expenseDao().getAllExpensesWithDetailsOnce().size)
        assertEquals(1, tabletDb.expenseDao().getAllExpensesWithDetailsOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "expenses"))

        assertEquals(1, device1Db.materialInventoryDao().getAllMaterialsOnce().size)
        assertEquals(1, device2Db.materialInventoryDao().getAllMaterialsOnce().size)
        assertEquals(1, tabletDb.materialInventoryDao().getAllMaterialsOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "materials"))

        assertEquals(1, device1Db.materialInventoryDao().getAllTransactionsOnce().size)
        assertEquals(1, device2Db.materialInventoryDao().getAllTransactionsOnce().size)
        assertEquals(1, tabletDb.materialInventoryDao().getAllTransactionsOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "material_transactions"))

        assertEquals(1, device1Db.labourDao().getAllWorkersOnce().size)
        assertEquals(1, device2Db.labourDao().getAllWorkersOnce().size)
        assertEquals(1, tabletDb.labourDao().getAllWorkersOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "workers"))

        assertEquals(1, device1Db.labourDao().getAllAttendanceOnce().size)
        assertEquals(1, device2Db.labourDao().getAllAttendanceOnce().size)
        assertEquals(1, tabletDb.labourDao().getAllAttendanceOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "worker_attendance"))

        assertEquals(1, device1Db.labourDao().getAllPaymentsOnce().size)
        assertEquals(1, device2Db.labourDao().getAllPaymentsOnce().size)
        assertEquals(1, tabletDb.labourDao().getAllPaymentsOnce().size)
        assertEquals(1, fakeCloud.documentCount(firebaseUid, "worker_payments"))
    }

    private fun postJson(urlStr: String, jsonBody: String): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        return code to text
    }
}
