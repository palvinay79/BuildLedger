package com.example

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AttendanceStatus
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.ExpenseEntity
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTransactionEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationDestinationType
import com.example.data.local.PayType
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.data.local.ReminderPriority
import com.example.data.local.ReminderRepeat
import com.example.data.local.ReminderStatus
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.data.local.WorkerPaymentType
import com.example.data.repository.NotificationRepository
import com.example.data.repository.NotificationSettings
import com.example.data.repository.NotificationSettingsRepository
import com.example.domain.notifications.LocalNotificationPublisher
import com.example.domain.notifications.NotificationAlertEngine
import com.example.domain.notifications.NotificationNavTarget
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationsAndRemindersTest {

    private lateinit var context: Context
    private lateinit var db: BuildLedgerDatabase
    private lateinit var settingsRepo: NotificationSettingsRepository
    private lateinit var scheduler: ReminderScheduler
    private lateinit var publisher: LocalNotificationPublisher
    private lateinit var alertEngine: NotificationAlertEngine
    private lateinit var repo: NotificationRepository

    private val userA = "user_alpha_001"
    private val userB = "user_beta_002"
    private val baseNow = Calendar.getInstance().apply {
        set(2026, Calendar.JUNE, 15, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepo = NotificationSettingsRepository(context)
        scheduler = ReminderScheduler(context)
        publisher = LocalNotificationPublisher(context)
        alertEngine = NotificationAlertEngine(db, publisher)
        repo = NotificationRepository(
            appContext = context,
            database = db,
            settingsRepository = settingsRepo,
            scheduler = scheduler,
            publisher = publisher,
            alertEngine = alertEngine
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insertProject(
        name: String = "Sunrise Villa",
        budget: Double = 100_000.0,
        completionOffsetDays: Int = 60,
        isArchived: Boolean = false
    ): ProjectEntity {
        val completion = baseNow + completionOffsetDays * 86_400_000L
        val entity = ProjectEntity(
            name = name,
            projectType = "Residential",
            address = "Plot 12, Sector 4",
            clientName = "R. Sharma",
            contactNumber = "+919999999999",
            startDateMillis = baseNow - 30 * 86_400_000L,
            expectedCompletionDateMillis = completion,
            estimatedBudget = budget,
            currencyCode = "INR",
            isArchived = isArchived
        )
        val id = db.projectDao().insertProject(entity)
        return entity.copy(id = id)
    }

    @Test
    fun `1_create_custom_reminder_schedules_alarm_and_fires_when_due`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val scheduledTime = baseNow + 3_600_000L // +1 hour
        val saved = repo.saveReminder(
            userId = userA,
            title = "Order cement tomorrow at 10 AM",
            description = "Call UltraTech distributor for 50 bags",
            projectId = null,
            scheduledAtMillis = scheduledTime,
            repeatType = ReminderRepeat.NONE,
            priority = ReminderPriority.HIGH,
            isEnabled = true,
            nowMillis = baseNow
        ).getOrThrow()

        assertEquals(1, shadowAlarm.scheduledAlarms.size)
        assertEquals(scheduledTime, shadowAlarm.scheduledAlarms.first().triggerAtTime)

        // Simulate time reaching scheduledTime -> engine emits notification once
        val summary = repo.evaluateAlertsNow(
            userId = userA,
            nowMillis = scheduledTime + 1_000L,
            postSystemNotifications = false
        )
        assertEquals(1, summary.generatedNotifications.size)
        val notif = summary.generatedNotifications.first()
        assertEquals(NotificationCategory.CUSTOM, notif.category)
        assertEquals("Order cement tomorrow at 10 AM", notif.title)
        assertEquals(saved.syncId, notif.relatedRecordId)
        assertEquals(NotificationDestinationType.REMINDER, notif.destinationType)

        // Second evaluation does not duplicate
        val second = repo.evaluateAlertsNow(
            userId = userA,
            nowMillis = scheduledTime + 5_000L,
            postSystemNotifications = false
        )
        assertEquals(0, second.generatedNotifications.size)
    }

    @Test
    fun `2_edit_reminder_cancels_old_alarm_and_schedules_new_without_duplicates`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val firstTime = baseNow + 3_600_000L
        val secondTime = baseNow + 7_200_000L

        val created = repo.saveReminder(
            userId = userA,
            title = "Site inspection",
            description = "Check slab rebar",
            projectId = null,
            scheduledAtMillis = firstTime,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()
        assertEquals(1, shadowAlarm.scheduledAlarms.size)

        repo.saveReminder(
            userId = userA,
            existingId = created.id,
            title = "Site inspection updated",
            description = "Check slab rebar & electrical conduits",
            projectId = null,
            scheduledAtMillis = secondTime,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()

        // Must only have ONE scheduled alarm at the updated time
        assertEquals(1, shadowAlarm.scheduledAlarms.size)
        assertEquals(secondTime, shadowAlarm.scheduledAlarms.first().triggerAtTime)
    }

    @Test
    fun `3_delete_reminder_cancels_scheduled_alarm`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val created = repo.saveReminder(
            userId = userA,
            title = "Call steel vendor",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 3_600_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()
        assertEquals(1, shadowAlarm.scheduledAlarms.size)

        repo.deleteReminder(userA, created.id)
        assertEquals(0, shadowAlarm.scheduledAlarms.size)
        assertNull(repo.getReminderById(created.id))
    }

    @Test
    fun `4_complete_reminder_cancels_one_time_and_advances_repeating`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        // One-time reminder
        val oneTime = repo.saveReminder(
            userId = userA,
            title = "Collect client cheque",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 3_600_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()
        val completedOneTime = repo.completeReminder(userA, oneTime.id, nowMillis = baseNow).getOrThrow()
        assertEquals(ReminderStatus.COMPLETED, completedOneTime.status)
        assertFalse(completedOneTime.isEnabled)
        assertEquals(0, shadowAlarm.scheduledAlarms.size)

        // Weekly repeating reminder
        val weeklyTime = baseNow + 3_600_000L
        val weekly = repo.saveReminder(
            userId = userA,
            title = "Pay workers weekly",
            description = "",
            projectId = null,
            scheduledAtMillis = weeklyTime,
            repeatType = ReminderRepeat.WEEKLY,
            nowMillis = baseNow
        ).getOrThrow()

        val advanced = repo.completeReminder(userA, weekly.id, completeEntireSeries = false, nowMillis = baseNow).getOrThrow()
        assertEquals(ReminderStatus.ACTIVE, advanced.status)
        assertTrue(advanced.scheduledAtMillis > weeklyTime)
        assertEquals(1, shadowAlarm.scheduledAlarms.size)
    }

    @Test
    fun `5_snooze_reschedules_active_and_rejects_completed_reminders`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val created = repo.saveReminder(
            userId = userA,
            title = "Check electrical work",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 3_600_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()

        val snoozeTarget = baseNow + 30 * 60_000L
        val snoozed = repo.snoozeReminder(userA, created.id, snoozeTarget, nowMillis = baseNow).getOrThrow()
        assertEquals(snoozeTarget, snoozed.snoozedUntilMillis)
        assertEquals(1, shadowAlarm.scheduledAlarms.size)
        assertEquals(snoozeTarget, shadowAlarm.scheduledAlarms.first().triggerAtTime)

        // Past snooze rejected
        val pastResult = repo.snoozeReminder(userA, created.id, baseNow - 10_000L, nowMillis = baseNow)
        assertTrue(pastResult.isFailure)

        // Completed reminder cannot be snoozed
        repo.completeReminder(userA, created.id, nowMillis = baseNow).getOrThrow()
        val completedSnooze = repo.snoozeReminder(userA, created.id, baseNow + 7_200_000L, nowMillis = baseNow)
        assertTrue(completedSnooze.isFailure)
    }

    @Test
    fun `6_payment_reminders_detect_overdue_due_today_upcoming_partial_and_skip_paid`() = runBlocking {
        val project = insertProject()

        // Overdue unpaid
        val overdueId = db.expenseDao().insertExpense(
            ExpenseEntity(
                projectId = project.id,
                categoryId = null,
                categoryNameSnapshot = "Cement",
                supplierName = "Apex Cement",
                expenseDateMillis = baseNow - 2 * 86_400_000L,
                title = "OPC 53 Cement",
                subtotal = 10_000.0,
                totalAmount = 10_000.0,
                paidAmount = 0.0,
                paymentStatus = PaymentStatus.UNPAID
            )
        )
        // Due today partial
        db.expenseDao().insertExpense(
            ExpenseEntity(
                projectId = project.id,
                categoryId = null,
                categoryNameSnapshot = "Steel",
                supplierName = "Tata Steel Depot",
                expenseDateMillis = baseNow,
                title = "TMT 12mm Bars",
                subtotal = 20_000.0,
                totalAmount = 20_000.0,
                paidAmount = 8_000.0,
                paymentStatus = PaymentStatus.PARTIALLY_PAID
            )
        )
        // Upcoming in 2 days (within default 3-day lead window)
        db.expenseDao().insertExpense(
            ExpenseEntity(
                projectId = project.id,
                categoryId = null,
                categoryNameSnapshot = "Sand",
                supplierName = "River Sand Co",
                expenseDateMillis = baseNow + 2 * 86_400_000L,
                title = "M-Sand Load",
                subtotal = 5_000.0,
                totalAmount = 5_000.0,
                paidAmount = 0.0,
                paymentStatus = PaymentStatus.UNPAID
            )
        )
        // Already PAID -> must NEVER notify
        db.expenseDao().insertExpense(
            ExpenseEntity(
                projectId = project.id,
                categoryId = null,
                categoryNameSnapshot = "Bricks",
                supplierName = "Red Brick Kiln",
                expenseDateMillis = baseNow - 5 * 86_400_000L,
                title = "Settled Brick Invoice",
                subtotal = 12_000.0,
                totalAmount = 12_000.0,
                paidAmount = 12_000.0,
                paymentStatus = PaymentStatus.PAID
            )
        )

        val summary = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        val paymentNotifs = summary.generatedNotifications.filter { it.category == NotificationCategory.PAYMENT }
        assertEquals(3, paymentNotifs.size)
        assertTrue(paymentNotifs.any { it.title.contains("Overdue", ignoreCase = true) })
        assertTrue(paymentNotifs.any { it.title.contains("Partial Payment Due Today", ignoreCase = true) })
        assertTrue(paymentNotifs.any { it.title.contains("Upcoming", ignoreCase = true) })
        assertFalse(paymentNotifs.any { it.title.contains("Red Brick Kiln") })

        // Mark overdue expense as PAID -> resolves condition, no new notification
        val overdueExp = db.expenseDao().getExpenseById(overdueId)!!.expense
        db.expenseDao().updateExpense(overdueExp.copy(paidAmount = 10_000.0, paymentStatus = PaymentStatus.PAID))
        val afterPaid = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(0, afterPaid.generatedNotifications.size)
        assertTrue(afterPaid.resolvedConditionsCount >= 1)
    }

    @Test
    fun `7_labour_reminders_detect_pending_wages_weekly_settlement_and_unadjusted_advance`() = runBlocking {
        val project = insertProject()
        val masonId = db.labourDao().insertWorker(
            WorkerEntity(projectId = project.id, name = "Ramesh Kumar", trade = "Mason", payType = PayType.DAILY_WAGE, rate = 1_000.0)
        )
        val helperId = db.labourDao().insertWorker(
            WorkerEntity(projectId = project.id, name = "Suresh Yadav", trade = "Helper", payType = PayType.DAILY_WAGE, rate = 600.0)
        )

        // Ramesh worked 2 days (earned 2000, paid 0 -> pending wage)
        db.labourDao().insertAttendance(
            WorkerAttendanceEntity(
                workerId = masonId,
                projectId = project.id,
                dateKey = Formatters.daySortKey(baseNow),
                dateMillis = baseNow,
                status = AttendanceStatus.PRESENT,
                dayWeight = 1.0
            )
        )
        db.labourDao().insertAttendance(
            WorkerAttendanceEntity(
                workerId = masonId,
                projectId = project.id,
                dateKey = Formatters.daySortKey(baseNow - 86_400_000L),
                dateMillis = baseNow - 86_400_000L,
                status = AttendanceStatus.PRESENT,
                dayWeight = 1.0
            )
        )

        // Suresh took 1500 advance with 0 attendance -> unadjusted advance
        db.labourDao().insertPayment(
            WorkerPaymentEntity(
                workerId = helperId,
                projectId = project.id,
                paymentType = WorkerPaymentType.ADVANCE,
                amount = 1_500.0,
                paymentDateMillis = baseNow
            )
        )

        val summary = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        val labourNotifs = summary.generatedNotifications.filter { it.category == NotificationCategory.LABOUR }
        assertTrue(labourNotifs.any { it.title.contains("Pending Wages") && it.title.contains("Ramesh") })
        assertTrue(labourNotifs.any { it.title.contains("Weekly Wage Settlement") })
        assertTrue(labourNotifs.any { it.title.contains("Unadjusted Labour Advance") && it.title.contains("Suresh") })

        // Pay Ramesh in full -> resolves pending wage & weekly settlement
        db.labourDao().insertPayment(
            WorkerPaymentEntity(
                workerId = masonId,
                projectId = project.id,
                paymentType = WorkerPaymentType.WAGE_PAYMENT,
                amount = 2_000.0,
                paymentDateMillis = baseNow
            )
        )
        val afterPay = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(0, afterPay.generatedNotifications.size)
        assertTrue(afterPay.resolvedConditionsCount >= 2)
    }

    @Test
    fun `8_budget_alerts_fire_at_75_90_100_without_duplicating_on_edits`() = runBlocking {
        val project = insertProject(budget = 100_000.0)
        val expId = db.expenseDao().insertExpense(
            ExpenseEntity(
                projectId = project.id,
                categoryId = null,
                categoryNameSnapshot = "Steel",
                expenseDateMillis = baseNow,
                title = "Phase 1 Steel",
                subtotal = 76_000.0,
                totalAmount = 76_000.0,
                paidAmount = 76_000.0,
                paymentStatus = PaymentStatus.PAID
            )
        )

        // Crosses 75% -> 1 budget alert
        val run1 = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        val budget1 = run1.generatedNotifications.filter { it.category == NotificationCategory.BUDGET }
        assertEquals(1, budget1.size)
        assertTrue(budget1.first().title.contains("75%"))

        // Edit expense to 78,000 (still between 75% and 90%) -> MUST NOT duplicate 75% alert
        val exp = db.expenseDao().getExpenseById(expId)!!.expense
        db.expenseDao().updateExpense(exp.copy(subtotal = 78_000.0, totalAmount = 78_000.0, paidAmount = 78_000.0))
        val run2 = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(0, run2.generatedNotifications.count { it.category == NotificationCategory.BUDGET })

        // Increase to 102,000 -> crosses 90% and 100% (2 new alerts, 75% still deduplicated)
        db.expenseDao().updateExpense(exp.copy(subtotal = 102_000.0, totalAmount = 102_000.0, paidAmount = 102_000.0))
        val run3 = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        val budget3 = run3.generatedNotifications.filter { it.category == NotificationCategory.BUDGET }
        assertEquals(2, budget3.size)
    }

    @Test
    fun `9_material_stock_alerts_deduplicate_while_low_and_retrigger_after_restock`() = runBlocking {
        val project = insertProject()
        val matId = db.materialInventoryDao().insertMaterial(
            MaterialItemEntity(
                projectId = project.id,
                name = "OPC Cement",
                unit = "bags",
                lowStockThreshold = 20.0,
                defaultSupplier = "UltraTech"
            )
        )
        // Purchase 50 bags, consume 35 -> remaining 15 (<= 20 threshold)
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(materialId = matId, projectId = project.id, type = MaterialTxType.PURCHASE, quantity = 50.0)
        )
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(materialId = matId, projectId = project.id, type = MaterialTxType.CONSUME, quantity = 35.0)
        )

        val low1 = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(1, low1.generatedNotifications.count { it.category == NotificationCategory.STOCK })

        // Still low (consume 5 more -> 10 left) -> MUST NOT spam duplicate
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(materialId = matId, projectId = project.id, type = MaterialTxType.CONSUME, quantity = 5.0)
        )
        val low2 = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(0, low2.generatedNotifications.count { it.category == NotificationCategory.STOCK })

        // Restock 40 bags -> current stock 50 (> 20) -> condition resolves
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(materialId = matId, projectId = project.id, type = MaterialTxType.PURCHASE, quantity = 40.0)
        )
        val restocked = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(0, restocked.generatedNotifications.count { it.category == NotificationCategory.STOCK })
        assertTrue(restocked.resolvedConditionsCount >= 1)

        // Drop low again (consume 35 -> 15 left <= 20) -> MUST trigger a fresh alert!
        db.materialInventoryDao().insertTransaction(
            MaterialTransactionEntity(materialId = matId, projectId = project.id, type = MaterialTxType.CONSUME, quantity = 35.0)
        )
        val lowAgain = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        assertEquals(1, lowAgain.generatedNotifications.count { it.category == NotificationCategory.STOCK })
    }

    @Test
    fun `10_project_deadline_alerts_fire_for_upcoming_and_overdue_and_skip_archived`() = runBlocking {
        insertProject(name = "Tower A", completionOffsetDays = 4) // within 7-day lead
        insertProject(name = "Bridge B", completionOffsetDays = -3) // overdue
        insertProject(name = "Old Site C", completionOffsetDays = -10, isArchived = true) // archived -> skipped

        val summary = alertEngine.evaluateAll(userA, NotificationSettings(daysBeforeProjectDeadline = 7), baseNow, postSystemNotifications = false)
        val deadlineNotifs = summary.generatedNotifications.filter { it.category == NotificationCategory.DEADLINE }
        assertEquals(2, deadlineNotifs.size)
        assertTrue(deadlineNotifs.any { it.title.contains("Upcoming Project Deadline") && it.title.contains("Tower A") })
        assertTrue(deadlineNotifs.any { it.title.contains("Project Overdue") && it.title.contains("Bridge B") })
        assertFalse(deadlineNotifs.any { it.title.contains("Old Site C") })
    }

    @Test
    fun `11_denied_permission_and_disabled_categories_and_quiet_hours_handled_safely`() = runBlocking {
        val project = insertProject(completionOffsetDays = 2)
        // Permission is NOT granted by default on SDK 34 in Robolectric
        val summary = alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = true)
        // In-app notification center still records the alert even if Android tray permission is denied
        assertEquals(1, summary.generatedNotifications.size)
        val notif = summary.generatedNotifications.first()
        assertFalse(publisher.post(notif, NotificationSettings(), baseNow))

        // Quiet hours spanning midnight (22:00 - 07:00)
        val quietSettings = NotificationSettings(
            quietHoursEnabled = true,
            quietStartHour = 22,
            quietStartMinute = 0,
            quietEndHour = 7,
            quietEndMinute = 0
        )
        val lateNight = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 23, 30, 0)
        }.timeInMillis
        val earlyMorning = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 16, 6, 15, 0)
        }.timeInMillis
        val midday = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 16, 12, 0, 0)
        }.timeInMillis

        assertTrue(quietSettings.isInQuietHours(lateNight))
        assertTrue(quietSettings.isInQuietHours(earlyMorning))
        assertFalse(quietSettings.isInQuietHours(midday))

        // Disabled category suppresses generation for that category
        val disabledDeadline = NotificationSettings(projectDeadlineRemindersEnabled = false)
        insertProject(name = "Site ${project.id + 1}", completionOffsetDays = 1)
        val suppressed = alertEngine.evaluateAll(userA, disabledDeadline, baseNow, postSystemNotifications = false)
        assertEquals(0, suppressed.generatedNotifications.count { it.category == NotificationCategory.DEADLINE })
    }

    @Test
    fun `12_reboot_reschedule_restores_future_active_reminders_and_skips_past_or_completed`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val r1 = repo.saveReminder(
            userId = userA,
            title = "Active future 1",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 3_600_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()
        val r2 = repo.saveReminder(
            userId = userA,
            title = "Active future 2",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 7_200_000L,
            repeatType = ReminderRepeat.DAILY,
            nowMillis = baseNow
        ).getOrThrow()
        val r3 = repo.saveReminder(
            userId = userA,
            title = "Disabled reminder",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 10_800_000L,
            repeatType = ReminderRepeat.NONE,
            isEnabled = false,
            nowMillis = baseNow
        ).getOrThrow()

        // Simulate reboot clearing all alarms
        scheduler.cancelAll(listOf(r1, r2, r3))
        assertEquals(0, shadowAlarm.scheduledAlarms.size)

        // Reschedule restores only the 2 active future enabled reminders
        val restoredCount = repo.rescheduleActiveRemindersForUser(userA, nowMillis = baseNow)
        assertEquals(2, restoredCount)
        assertEquals(2, shadowAlarm.scheduledAlarms.size)
    }

    @Test
    fun `13_multi_user_isolation_and_logout_alarm_cleanup`() = runBlocking {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        val remA = repo.saveReminder(
            userId = userA,
            title = "User A Private Reminder",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 3_600_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()

        repo.saveReminder(
            userId = userB,
            title = "User B Private Reminder",
            description = "",
            projectId = null,
            scheduledAtMillis = baseNow + 7_200_000L,
            repeatType = ReminderRepeat.NONE,
            nowMillis = baseNow
        ).getOrThrow()

        // User A only sees User A reminders; cannot complete or delete User B's reminder
        val listA = repo.observeReminders(userA).first()
        val listB = repo.observeReminders(userB).first()
        assertEquals(1, listA.size)
        assertEquals("User A Private Reminder", listA.first().title)
        assertEquals(1, listB.size)
        assertEquals("User B Private Reminder", listB.first().title)

        // Cross-user mutation rejected
        val crossUserAttempt = repo.completeReminder(userB, remA.id, nowMillis = baseNow)
        assertTrue(crossUserAttempt.isFailure)

        // Logout User A cancels User A's alarms
        repo.onUserSessionEnded(userA)
        assertEquals(1, shadowAlarm.scheduledAlarms.size) // Only User B's alarm remains
        assertNull(settingsRepo.getActiveNotificationUserId())
    }

    @Test
    fun `14_notification_center_read_delete_and_clear_all_operations`() = runBlocking {
        insertProject(name = "Villa North", completionOffsetDays = 2)
        insertProject(name = "Villa South", completionOffsetDays = -2)

        alertEngine.evaluateAll(userA, NotificationSettings(), baseNow, postSystemNotifications = false)
        val initial = repo.observeNotifications(userA).first()
        assertEquals(2, initial.size)
        assertEquals(2, repo.observeUnreadCount(userA).first())

        // Mark single as read
        repo.markNotificationRead(userA, initial.first().id)
        assertEquals(1, repo.observeUnreadCount(userA).first())

        // Mark all as read
        repo.markAllNotificationsRead(userA)
        assertEquals(0, repo.observeUnreadCount(userA).first())

        // Delete one
        repo.deleteNotification(userA, initial.first().id)
        assertEquals(1, repo.observeNotifications(userA).first().size)

        // Clear all
        repo.clearAllNotifications(userA)
        assertEquals(0, repo.observeNotifications(userA).first().size)
    }

    @Test
    fun `15_notification_tap_deeplink_intent_parses_and_clears_extras`() {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(NotificationNavTarget.EXTRA_NAV_DESTINATION, NotificationDestinationType.MATERIALS)
            putExtra(NotificationNavTarget.EXTRA_NAV_PROJECT_ID, 42L)
            putExtra(NotificationNavTarget.EXTRA_NAV_RECORD_ID, "7")
            putExtra(NotificationNavTarget.EXTRA_NOTIFICATION_SYNC_ID, "sync-abc-123")
        }

        val parsed = NotificationNavTarget.fromIntent(intent)
        assertNotNull(parsed)
        assertEquals(NotificationDestinationType.MATERIALS, parsed!!.destinationType)
        assertEquals(42L, parsed.projectId)
        assertEquals("7", parsed.relatedRecordId)
        assertEquals("sync-abc-123", parsed.notificationSyncId)

        NotificationNavTarget.clearExtras(intent)
        assertNull(NotificationNavTarget.fromIntent(intent))
    }
}
