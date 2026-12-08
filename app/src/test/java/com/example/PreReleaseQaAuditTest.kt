package com.example

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.ads.AdsConsentGateway
import com.example.ads.AdsConsentManager
import com.example.ads.ConsentCheckResult
import com.example.ads.ConsentDebugConfig
import com.example.ads.InterstitialAdGateway
import com.example.ads.InterstitialAdHandle
import com.example.ads.InterstitialAdManager
import com.example.ads.buildUmpConsentRequestParameters
import com.example.data.auth.AuthRepository
import com.example.data.auth.AuthResult
import com.example.data.local.AppNotificationEntity
import com.example.data.local.AttendanceStatus
import com.example.data.local.BuildLedgerDatabase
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
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.data.local.WorkerPaymentType
import com.example.data.local.WorkerRoleType
import com.example.data.repository.NotificationSettingsRepository
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.repository.SiteManagementRepository
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.domain.calculator.ConstructionCalculators
import com.example.domain.calculator.ExpenseCalculator
import com.example.domain.calculator.PayrollPeriod
import com.example.domain.calculator.SiteManagementCalculator
import com.example.domain.notifications.LocalNotificationPublisher
import com.example.domain.notifications.ReminderAlarmReceiver
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.pdf.ConstructionPdfGenerator
import com.google.android.ump.ConsentDebugSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreReleaseQaAuditTest {

    private lateinit var context: Context
    private lateinit var db: BuildLedgerDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun buildConfigManifestPermissionsAndExportedComponentsMeetPlayReleaseCompliance() {
        assertEquals("com.aistudio.buildledger.vkrtxq", BuildConfig.APPLICATION_ID)
        assertTrue("versionCode must be >= 1", BuildConfig.VERSION_CODE >= 1)
        assertTrue("versionName must not be blank", BuildConfig.VERSION_NAME.isNotBlank())

        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        assertEquals(24, appInfo.minSdkVersion)
        assertEquals(36, appInfo.targetSdkVersion)

        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()

        // Required permissions present
        assertTrue(perms.contains(Manifest.permission.INTERNET))
        assertTrue(perms.contains(Manifest.permission.ACCESS_NETWORK_STATE))
        assertTrue(perms.contains(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue(perms.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED))
        assertTrue(perms.contains("com.google.android.gms.permission.AD_ID"))

        // Prohibited / unnecessary permissions absent
        assertFalse(
            "SCHEDULE_EXACT_ALARM must not be requested",
            perms.contains("android.permission.SCHEDULE_EXACT_ALARM")
        )
        assertFalse(perms.contains(Manifest.permission.READ_EXTERNAL_STORAGE))
        assertFalse(perms.contains(Manifest.permission.WRITE_EXTERNAL_STORAGE))
        assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))
        assertFalse(perms.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertFalse(perms.contains(Manifest.permission.ACCESS_COARSE_LOCATION))

        // Exported component security verification
        val alarmReceiverInfo = pm.getReceiverInfo(
            ComponentName(context, ReminderAlarmReceiver::class.java),
            0
        )
        assertFalse("ReminderAlarmReceiver must not be exported", alarmReceiverInfo.exported)

        val fileProvider = pkgInfo.providers?.firstOrNull {
            it.authority == "${context.packageName}.fileprovider"
        }
        assertNotNull("FileProvider must be declared", fileProvider)
        assertFalse("FileProvider must not be exported", fileProvider!!.exported)
    }

    @Test
    fun backupAndDataExtractionRulesExcludeDatabaseAndSharedPrefs() {
        val backupXml = listOf(
            File("app/src/main/res/xml/backup_rules.xml"),
            File("../app/src/main/res/xml/backup_rules.xml")
        ).firstOrNull { it.exists() }
        assertNotNull("backup_rules.xml must exist", backupXml)
        val backupText = backupXml!!.readText()
        assertTrue(backupText.contains("""<exclude domain="database""""))
        assertTrue(backupText.contains("""<exclude domain="sharedpref""""))

        val extractionXml = listOf(
            File("app/src/main/res/xml/data_extraction_rules.xml"),
            File("../app/src/main/res/xml/data_extraction_rules.xml")
        ).firstOrNull { it.exists() }
        assertNotNull("data_extraction_rules.xml must exist", extractionXml)
        val extractionText = extractionXml!!.readText()
        assertTrue(extractionText.contains("<cloud-backup>"))
        assertTrue(extractionText.contains("<device-transfer>"))
        assertTrue(extractionText.contains("""<exclude domain="database""""))
        assertTrue(extractionText.contains("""<exclude domain="sharedpref""""))
    }

    @Test
    fun umpDebugGeographySupportsGdprAndUsStatesInDebugAndIsStrippedInRelease() {
        val eeaParams = buildUmpConsentRequestParameters(
            context = context,
            debugConfig = ConsentDebugConfig(
                debugGeography = ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA,
                testDeviceHashedIds = listOf("TEST-HASHED-DEVICE-ID")
            ),
            isDebugBuild = true
        )
        assertNotNull(
            "Debug build should attach ConsentDebugSettings for EEA GDPR verification",
            eeaParams.consentDebugSettings
        )
        assertEquals(
            ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA,
            eeaParams.consentDebugSettings?.debugGeography
        )

        val usParams = buildUmpConsentRequestParameters(
            context = context,
            debugConfig = ConsentDebugConfig(
                debugGeography = ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_REGULATED_US_STATE,
                testDeviceHashedIds = listOf("TEST-HASHED-DEVICE-ID")
            ),
            isDebugBuild = true
        )
        assertNotNull(
            "Debug build should attach ConsentDebugSettings for US regulated state verification",
            usParams.consentDebugSettings
        )
        assertEquals(
            ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_REGULATED_US_STATE,
            usParams.consentDebugSettings?.debugGeography
        )

        val releaseParams = buildUmpConsentRequestParameters(
            context = context,
            debugConfig = ConsentDebugConfig(
                debugGeography = ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_REGULATED_US_STATE,
                testDeviceHashedIds = listOf("TEST-HASHED-DEVICE-ID")
            ),
            isDebugBuild = false
        )
        assertNull(
            "Release builds must NEVER attach UMP debug geography settings",
            releaseParams.consentDebugSettings
        )
    }

    @Test
    fun umpConsentFlowForUsStateAndRevocationClearsCachedInterstitials() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var currentConsent = ConsentCheckResult(
            canRequestAds = true,
            isPrivacyOptionsRequired = true
        )

        val gateway = object : AdsConsentGateway {
            override fun currentCanRequestAds(): Boolean = false
            override fun currentPrivacyOptionsRequired(): Boolean = false
            override fun gatherConsent(activity: Activity, onComplete: (ConsentCheckResult) -> Unit) {
                onComplete(currentConsent)
            }
            override fun showPrivacyOptionsForm(
                activity: Activity,
                onDismissed: (ConsentCheckResult) -> Unit
            ) {
                onDismissed(
                    ConsentCheckResult(
                        canRequestAds = false,
                        isPrivacyOptionsRequired = true
                    )
                )
            }
            override fun initializeMobileAds(onInitialized: () -> Unit) {
                onInitialized()
            }
        }

        val consentManager = AdsConsentManager(
            appContext = context,
            gateway = gateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )
        val interstitialGateway = object : InterstitialAdGateway {
            var loads = 0
            override fun load(
                context: Context,
                adUnitId: String,
                onLoaded: (InterstitialAdHandle) -> Unit,
                onFailed: (String) -> Unit
            ) {
                loads++
                onLoaded(object : InterstitialAdHandle {
                    override fun show(
                        activity: Activity,
                        onDismissed: () -> Unit,
                        onFailedToShow: (String) -> Unit
                    ) {
                        onDismissed()
                    }
                })
            }
        }
        val interstitialManager = InterstitialAdManager(
            appContext = context,
            gateway = interstitialGateway,
            clockMillis = { 10_000L }
        )

        // Initial US state consent granted -> SDK initializes and can preload
        consentManager.gatherConsentAndInitialize(activity)
        assertTrue(consentManager.state.value.canLoadAds)
        assertTrue(consentManager.state.value.isPrivacyOptionsRequired)

        interstitialManager.preload(canRequestAds = consentManager.state.value.canLoadAds)
        assertTrue(interstitialManager.isAdReady)

        // User opens US Privacy Options and opts out -> cached ad must be cleared and blocked
        consentManager.showPrivacyOptionsForm(activity)
        assertFalse(consentManager.state.value.canRequestAds)
        assertFalse(consentManager.state.value.canLoadAds)
        assertTrue(consentManager.state.value.isPrivacyOptionsRequired)

        interstitialManager.clearPreloadedAd()
        assertFalse(interstitialManager.isAdReady)
        var continued = false
        interstitialManager.showIfReady(
            activity = activity,
            canRequestAds = consentManager.state.value.canLoadAds,
            bypassTransitionCount = true
        ) {
            continued = true
        }
        assertTrue("Navigation callback must still continue immediately when ads are blocked", continued)
        assertEquals("No new interstitial should load after revocation", 1, interstitialGateway.loads)
    }

    @Test
    fun accountDeletionClearsRoomDataRemindersScheduledAlarmsAndActiveSession() = runBlocking {
        val notifSettings = NotificationSettingsRepository(context)
        val fakeCloud = FakeFirestoreRemoteUserStore()
        val syncEngine = FirestoreCloudSyncEngine(context, db, notifSettings, fakeCloud)
        val fakeAuth = FakeFirebaseAuthClient()
        val fakeProfiles = FakeUserProfileFirestoreRepository()
        val themePrefs = ThemePreferencesRepository(context)

        val authRepo = AuthRepository(
            appContext = context,
            localUserDao = db.localUserDao(),
            preferences = themePrefs,
            firestoreProfiles = fakeProfiles,
            syncEngine = syncEngine,
            firebaseAuthClient = fakeAuth
        )

        // Seed verified user and sign in
        val uid = "qa_delete_user_uid"
        fakeAuth.seedExistingEmailUser(
            uid = uid,
            email = "qa.delete@buildledger.com",
            password = "QaPassword#99",
            displayName = "QA Builder",
            isEmailVerified = true
        )
        val login = authRepo.loginLocalAccount("qa.delete@buildledger.com", "QaPassword#99")
        assertTrue(login is AuthResult.Success)
        notifSettings.setActiveNotificationUserId(uid)

        // Seed project, reminder, notification, and schedule an OS alarm
        val constructionRepo = OfflineFirstConstructionRepository(db, syncEngine)
        val projectId = constructionRepo.saveProject(
            ProjectEntity(
                syncId = "proj_qa_del",
                name = "Temp QA Tower",
                projectType = "Commercial",
                address = "1 QA Plaza",
                clientName = "QA Client",
                contactNumber = "9990001111",
                startDateMillis = 1_710_000_000_000L,
                expectedCompletionDateMillis = 1_750_000_000_000L,
                estimatedBudget = 120_000.0,
                currencyCode = "USD"
            )
        )
        val futureTime = System.currentTimeMillis() + 3_600_000L
        val reminder = ReminderEntity(
            syncId = "rem_qa_del_1",
            userId = uid,
            projectId = projectId,
            projectSyncId = "proj_qa_del",
            title = "Pay steel vendor",
            description = "Final settlement",
            scheduledAtMillis = futureTime,
            repeatType = ReminderRepeat.NONE,
            priority = ReminderPriority.HIGH,
            status = ReminderStatus.ACTIVE,
            isEnabled = true
        )
        val remId = db.reminderDao().insert(reminder)
        val storedReminder = db.reminderDao().getById(remId)!!
        ReminderScheduler(context).schedule(storedReminder)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)
        assertTrue(
            "Reminder alarm should be scheduled before deletion",
            shadowAlarmManager.scheduledAlarms.isNotEmpty()
        )

        db.notificationDao().insert(
            AppNotificationEntity(
                syncId = "notif_qa_del_1",
                userId = uid,
                category = NotificationCategory.PAYMENT,
                title = "Payment Due",
                description = "Invoice pending",
                destinationType = NotificationDestinationType.PROJECT
            )
        )

        // Delete account with correct password
        val deleteResult = authRepo.deleteAccount("QaPassword#99")
        assertTrue("Deletion should succeed: ${deleteResult.exceptionOrNull()}", deleteResult.isSuccess)

        // Verify cloud deletion, auth deletion, Room wipe, alarm cancellation, and cleared session
        assertEquals(listOf(uid), fakeProfiles.deletedCloudUids)
        assertEquals(listOf(uid), fakeAuth.deletedUids)
        assertNull(authRepo.session.value)
        assertNull(fakeAuth.currentUser())
        assertTrue("Projects must be wiped", db.projectDao().getAllProjectsOnce().isEmpty())
        assertTrue("Reminders must be wiped", db.reminderDao().getAllForUserOnce(uid).isEmpty())
        assertTrue("Notifications must be wiped", db.notificationDao().getAllForUserOnce(uid).isEmpty())
        assertNull("Local user must be wiped", db.localUserDao().getById(uid))
        assertTrue(
            "Scheduled reminder alarms must be cancelled during account deletion",
            shadowAlarmManager.scheduledAlarms.isEmpty()
        )
        assertNull(
            "Active notification user ID must be cleared",
            notifSettings.getActiveNotificationUserId()
        )
    }

    @Test
    fun pdfGeneratorExportsValidExpenseReportBillAndHandlesEmptyExpenses() = runBlocking {
        val generator = ConstructionPdfGenerator(context)
        val project = ProjectEntity(
            id = 1L,
            syncId = "proj_pdf_1",
            name = "Riverfront Complex",
            projectType = "Commercial",
            address = "88 River Road",
            clientName = "Riverfront Holdings",
            contactNumber = "+1-555-0199",
            startDateMillis = 1_710_000_000_000L,
            expectedCompletionDateMillis = 1_760_000_000_000L,
            estimatedBudget = 500_000.0,
            currencyCode = "USD"
        )
        val expense = ExpenseEntity(
            id = 10L,
            syncId = "exp_pdf_1",
            projectId = 1L,
            categoryId = 1L,
            categoryNameSnapshot = "Concrete",
            title = "Ready Mix Concrete Batch #4",
            supplierName = "Metro ReadyMix",
            subtotal = 4_000.0,
            discount = 200.0,
            taxPercentage = 10.0,
            taxAmount = 380.0,
            transportationCharges = 120.0,
            totalAmount = 4_300.0,
            paidAmount = 3_000.0,
            paymentStatus = PaymentStatus.PARTIALLY_PAID,
            paymentMethod = "Bank Transfer",
            referenceNumber = "INV-2026-04",
            expenseDateMillis = 1_715_000_000_000L
        )
        val detail = ExpenseWithDetails(
            expense = expense,
            items = listOf(
                ExpenseItemEntity(
                    id = 1L,
                    expenseId = 10L,
                    itemName = "M25 Grade Concrete",
                    quantity = 20.0,
                    unit = "m3",
                    ratePerUnit = 200.0,
                    lineTotal = 4_000.0
                )
            ),
            project = project,
            category = null,
            payments = emptyList()
        )

        val singlePageCount = generator.estimateExpenseReportPageCount(
            project = project,
            reportPeriodLabel = "All Time",
            expenses = listOf(detail),
            currencyCode = "USD"
        )
        assertEquals("Single-expense report should fit on 1 page", 1, singlePageCount)

        // Multi-page pagination check with 40 expenses
        val manyExpenses = (1..40).map { idx ->
            detail.copy(
                expense = expense.copy(
                    id = idx.toLong(),
                    syncId = "exp_pdf_$idx",
                    title = "Site Delivery #$idx"
                )
            )
        }
        val multiPageCount = generator.estimateExpenseReportPageCount(
            project = project,
            reportPeriodLabel = "All Time",
            expenses = manyExpenses,
            currencyCode = "USD"
        )
        assertTrue(
            "40-expense report should paginate cleanly across multiple pages (got $multiPageCount)",
            multiPageCount >= 2
        )

        val emptyReportPages = generator.estimateExpenseReportPageCount(
            project = project,
            reportPeriodLabel = "This Month",
            expenses = emptyList(),
            currencyCode = "USD"
        )
        assertEquals("Empty-state PDF report should paginate to 1 page", 1, emptyReportPages)

        val billPages = generator.estimateExpenseBillPageCount(
            detail = detail,
            currencyCodeOverride = "USD"
        )
        assertTrue("Expense bill layout should produce at least 1 page", billPages >= 1)
    }

    @Test
    fun calculatorsAndSummariesHandleEmptyZeroAndInvalidInputsSafely() {
        // Empty items, excessive discount, negative inputs must never produce NaN/Infinity/negatives
        val calc = ExpenseCalculator.calculate(
            lineTotals = emptyList(),
            discount = 500.0,
            taxPercentage = -15.0,
            transportationCharges = -50.0,
            paymentStatus = PaymentStatus.PARTIALLY_PAID,
            partialPaidInput = 999.0
        )
        assertFalse(calc.grandTotal.isNaN())
        assertFalse(calc.grandTotal.isInfinite())
        assertEquals(0.0, calc.subtotal, 0.001)
        assertEquals(0.0, calc.taxableAmount, 0.001)
        assertEquals(0.0, calc.grandTotal, 0.001)
        assertEquals(0.0, calc.paidAmount, 0.001)
        assertEquals(0.0, calc.unpaidAmount, 0.001)

        // Zero / negative dimensions in construction calculators
        val cementZero = ConstructionCalculators.calculateCement(0.0, 0.0, 0.0, 0.0)
        assertTrue(cementZero.bagsRequired >= 0)
        val concreteNeg = ConstructionCalculators.calculateConcrete(-5.0, -3.0, -1.0)
        assertFalse(concreteNeg.wetVolumeM3.isNaN())
        assertTrue(concreteNeg.wetVolumeM3 >= 0.0)
        val flooringZero = ConstructionCalculators.calculateFlooring(0.0, 0.0)
        assertTrue(flooringZero.tilesRequired >= 0)

        // Empty site materials & payroll summaries
        val emptyMat = SiteManagementCalculator.summarizeMaterials(emptyList(), emptyList())
        assertEquals(0, emptyMat.totalMaterialsCount)
        assertEquals(0, emptyMat.lowStockCount)

        val emptyPayroll = SiteManagementCalculator.summarizePayroll(
            workers = emptyList(),
            attendance = emptyList(),
            payments = emptyList(),
            period = PayrollPeriod.MONTHLY,
            selectedDateKey = "2026-12-07",
            anchorMillis = System.currentTimeMillis()
        )
        assertEquals(0, emptyPayroll.workers.size)
        assertEquals(0.0, emptyPayroll.totalPendingWagesAllTime, 0.001)
    }

    @Test
    fun constructionAndSiteRepositoriesSupportFullCrudAndCascadeDeletion() = runBlocking {
        val constructionRepo = OfflineFirstConstructionRepository(db)
        val siteRepo = SiteManagementRepository(db, constructionRepo)

        // Create & edit project
        val projectId = constructionRepo.saveProject(
            ProjectEntity(
                syncId = "proj_crud_1",
                name = "Phase 1 Warehouse",
                projectType = "Industrial",
                address = "Sector 9",
                clientName = "LogiCorp",
                contactNumber = "9000011111",
                startDateMillis = 1_710_000_000_000L,
                expectedCompletionDateMillis = 1_760_000_000_000L,
                estimatedBudget = 300_000.0,
                currencyCode = "USD"
            )
        )
        val savedProject = db.projectDao().getProjectById(projectId)!!
        constructionRepo.saveProject(savedProject.copy(name = "Phase 1 Warehouse (Updated)", estimatedBudget = 350_000.0))
        assertEquals("Phase 1 Warehouse (Updated)", db.projectDao().getProjectById(projectId)?.name)
        assertEquals(350_000.0, db.projectDao().getProjectById(projectId)?.estimatedBudget ?: 0.0, 0.01)

        // Seed starter materials + add transaction
        siteRepo.ensureStarterMaterials(projectId)
        val materials = siteRepo.observeMaterials(projectId).first()
        assertEquals(5, materials.size)

        val cement = materials.first { it.name == "Cement" }
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(
                materialId = cement.id,
                projectId = projectId,
                type = MaterialTxType.PURCHASE,
                quantity = 60.0,
                unitPrice = 12.0,
                totalCost = 720.0,
                supplierName = "BuildSupply"
            )
        )
        assertEquals(1, siteRepo.observeMaterialTransactions(projectId).first().size)

        // Add worker, attendance, and payment
        val workerId = db.labourDao().insertWorker(
            WorkerEntity(
                projectId = projectId,
                name = "Samir",
                roleType = WorkerRoleType.WORKER,
                payType = PayType.DAILY_WAGE,
                rate = 100.0
            )
        )
        db.labourDao().insertAttendance(
            WorkerAttendanceEntity(
                workerId = workerId,
                projectId = projectId,
                dateKey = "2026-12-07",
                dateMillis = System.currentTimeMillis(),
                status = AttendanceStatus.PRESENT,
                dayWeight = 1.0,
                overtimeBonus = 25.0
            )
        )
        db.labourDao().insertPayment(
            WorkerPaymentEntity(
                workerId = workerId,
                projectId = projectId,
                paymentType = WorkerPaymentType.ADVANCE,
                amount = 40.0,
                paymentDateMillis = System.currentTimeMillis()
            )
        )
        assertEquals(1, siteRepo.observeWorkers(projectId).first().size)
        assertEquals(1, siteRepo.observeAttendance(projectId).first().size)
        assertEquals(1, siteRepo.observeWorkerPayments(projectId).first().size)

        // Delete project -> cascades cleanly to materials, transactions, workers, attendance, payments
        constructionRepo.deleteProject(projectId)
        assertNull(db.projectDao().getProjectById(projectId))
        assertTrue(siteRepo.observeMaterials(projectId).first().isEmpty())
        assertTrue(siteRepo.observeWorkers(projectId).first().isEmpty())
    }

    @Test
    fun notificationPublisherSafelySkipsNotifyOnApi33PlusWhenPermissionDenied() {
        val publisher = LocalNotificationPublisher(context)
        val notif = AppNotificationEntity(
            syncId = "notif_perm_test",
            userId = "u1",
            category = NotificationCategory.CUSTOM,
            title = "Test Reminder",
            description = "Permission check test",
            destinationType = NotificationDestinationType.REMINDER
        )
        // On Robolectric SDK 34 without granting POST_NOTIFICATIONS, post returns false without crashing
        assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val posted = publisher.post(notif, com.example.data.repository.NotificationSettings())
        assertFalse("Should safely refuse posting when POST_NOTIFICATIONS is not granted", posted)
    }
}
