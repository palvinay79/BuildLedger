package com.example.domain.notifications

import com.example.data.local.AlertConditionStateEntity
import com.example.data.local.AppNotificationEntity
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTransactionEntity
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationDestinationType
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.data.local.ReminderStatus
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.data.repository.NotificationSettings
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.OfflineOnlySyncEngine
import com.example.domain.calculator.PayrollPeriod
import com.example.domain.calculator.SiteManagementCalculator
import com.example.domain.util.Formatters
import java.util.UUID
import kotlin.math.ceil

data class AlertEvaluationSummary(
    val generatedNotifications: List<AppNotificationEntity> = emptyList(),
    val resolvedConditionsCount: Int = 0
)

/**
 * Evaluates BuildLedger projects, expenses, material inventory, labour payroll, and due reminders
 * to emit deduplicated, user-scoped notifications while tracking state transitions so low-stock
 * and budget alerts never spam duplicates and cleanly re-arm after recovery.
 */
class NotificationAlertEngine(
    private val database: BuildLedgerDatabase,
    private val publisher: LocalNotificationPublisher,
    private val syncEngine: CloudSyncEngine = OfflineOnlySyncEngine()
) {
    private val projectDao = database.projectDao()
    private val expenseDao = database.expenseDao()
    private val materialDao = database.materialInventoryDao()
    private val labourDao = database.labourDao()
    private val notificationDao = database.notificationDao()
    private val reminderDao = database.reminderDao()
    private val conditionDao = database.alertConditionStateDao()

    suspend fun evaluateAll(
        userId: String,
        settings: NotificationSettings,
        nowMillis: Long = System.currentTimeMillis(),
        postSystemNotifications: Boolean = true
    ): AlertEvaluationSummary {
        if (userId.isBlank()) return AlertEvaluationSummary()

        val generated = mutableListOf<AppNotificationEntity>()
        var resolvedCount = 0

        val projects = projectDao.getAllProjectsOnce()
        val activeProjects = projects.filter { !it.isArchived }
        val projectsById = projects.associateBy { it.id }

        val allExpenses = expenseDao.getAllExpensesWithDetailsOnce()
        val allMaterials = materialDao.getAllMaterialsOnce()
        val allMaterialTxs = materialDao.getAllTransactionsOnce()
        val allWorkers = labourDao.getAllWorkersOnce()
        val allAttendance = labourDao.getAllAttendanceOnce()
        val allWorkerPayments = labourDao.getAllPaymentsOnce()

        // A. Payment reminders (supplier due today, upcoming, overdue, partial payments)
        val paymentRes = evaluatePayments(
            userId = userId,
            expenses = allExpenses,
            projectsById = projectsById,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += paymentRes.generatedNotifications
        resolvedCount += paymentRes.resolvedConditionsCount

        // B. Labour payment reminders (pending wages, weekly settlement, unpaid advances)
        val labourRes = evaluateLabour(
            userId = userId,
            activeProjects = activeProjects,
            workers = allWorkers,
            attendance = allAttendance,
            payments = allWorkerPayments,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += labourRes.generatedNotifications
        resolvedCount += labourRes.resolvedConditionsCount

        // C. Material stock alerts (low stock with recovery reset)
        val stockRes = evaluateMaterialStock(
            userId = userId,
            activeProjects = activeProjects,
            materials = allMaterials,
            transactions = allMaterialTxs,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += stockRes.generatedNotifications
        resolvedCount += stockRes.resolvedConditionsCount

        // D. Project budget alerts (configurable 75% / 90% / 100% thresholds)
        val budgetRes = evaluateBudgets(
            userId = userId,
            activeProjects = activeProjects,
            expenses = allExpenses,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += budgetRes.generatedNotifications
        resolvedCount += budgetRes.resolvedConditionsCount

        // E. Project deadline alerts (upcoming completion & overdue)
        val deadlineRes = evaluateDeadlines(
            userId = userId,
            activeProjects = activeProjects,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += deadlineRes.generatedNotifications
        resolvedCount += deadlineRes.resolvedConditionsCount

        // F. Catch-up sweep for missed custom reminders (e.g., OEM battery restriction)
        val customMissed = evaluateMissedCustomReminders(
            userId = userId,
            settings = settings,
            nowMillis = nowMillis
        )
        generated += customMissed

        if (postSystemNotifications) {
            generated.forEach { notif ->
                publisher.post(notif, settings, nowMillis)
            }
        }

        return AlertEvaluationSummary(
            generatedNotifications = generated,
            resolvedConditionsCount = resolvedCount
        )
    }

    private suspend fun evaluatePayments(
        userId: String,
        expenses: List<ExpenseWithDetails>,
        projectsById: Map<Long, ProjectEntity>,
        settings: NotificationSettings,
        nowMillis: Long
    ): AlertEvaluationSummary {
        val generated = mutableListOf<AppNotificationEntity>()
        var resolved = 0
        val todayStart = Formatters.startOfDay(nowMillis)
        val todayEnd = Formatters.endOfDay(nowMillis)
        val upcomingEnd = todayEnd + settings.daysBeforePaymentDue.coerceAtLeast(0) * DAY_MILLIS

        for (detail in expenses) {
            val exp = detail.expense
            val project = detail.project ?: projectsById[exp.projectId]
            if (project?.isArchived == true) continue

            val currency = project?.currencyCode ?: "USD"
            val unpaid = exp.unpaidAmount
            val isSettled = exp.paymentStatus == PaymentStatus.PAID || unpaid <= 0.01

            val overdueKey = "$userId|PAYMENT|exp_${exp.id}|OVERDUE"
            val dueTodayKey = "$userId|PAYMENT|exp_${exp.id}|DUE_TODAY"
            val upcomingKey = "$userId|PAYMENT|exp_${exp.id}|UPCOMING"

            if (isSettled) {
                if (resolveCondition(overdueKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                if (resolveCondition(dueTodayKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                if (resolveCondition(upcomingKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                continue
            }

            val supplierLabel = exp.supplierName.ifBlank { exp.title }
            val unpaidFormatted = Formatters.formatCurrency(unpaid, currency)
            val isPartial = exp.paymentStatus == PaymentStatus.PARTIALLY_PAID

            when {
                exp.expenseDateMillis < todayStart -> {
                    if (resolveCondition(dueTodayKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (resolveCondition(upcomingKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (settings.isCategoryEnabled(NotificationCategory.PAYMENT)) {
                        val daysLate = ceil((todayStart - exp.expenseDateMillis).toDouble() / DAY_MILLIS).toInt().coerceAtLeast(1)
                        val title = if (isPartial) {
                            "Overdue Partial Balance · $supplierLabel"
                        } else {
                            "Overdue Supplier Payment · $supplierLabel"
                        }
                        val desc = "$unpaidFormatted outstanding for \"${exp.title}\" ($daysLate day${if (daysLate == 1) "" else "s"} overdue)."
                        triggerConditionIfNew(
                            conditionKey = overdueKey,
                            userId = userId,
                            category = NotificationCategory.PAYMENT,
                            evaluatedValue = unpaidFormatted,
                            title = title,
                            description = desc,
                            project = project,
                            relatedRecordId = exp.id.toString(),
                            destinationType = NotificationDestinationType.EXPENSE,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                }

                exp.expenseDateMillis in todayStart..todayEnd -> {
                    if (resolveCondition(overdueKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (resolveCondition(upcomingKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (settings.isCategoryEnabled(NotificationCategory.PAYMENT)) {
                        val title = if (isPartial) {
                            "Partial Payment Due Today · $supplierLabel"
                        } else {
                            "Payment Due Today · $supplierLabel"
                        }
                        val desc = "$unpaidFormatted balance due today for \"${exp.title}\"."
                        triggerConditionIfNew(
                            conditionKey = dueTodayKey,
                            userId = userId,
                            category = NotificationCategory.PAYMENT,
                            evaluatedValue = unpaidFormatted,
                            title = title,
                            description = desc,
                            project = project,
                            relatedRecordId = exp.id.toString(),
                            destinationType = NotificationDestinationType.EXPENSE,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                }

                exp.expenseDateMillis in (todayEnd + 1)..upcomingEnd -> {
                    if (resolveCondition(overdueKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (resolveCondition(dueTodayKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (settings.isCategoryEnabled(NotificationCategory.PAYMENT)) {
                        val daysAhead = ceil((exp.expenseDateMillis - todayEnd).toDouble() / DAY_MILLIS).toInt().coerceAtLeast(1)
                        val title = if (isPartial) {
                            "Upcoming Partial Payment · $supplierLabel"
                        } else {
                            "Upcoming Supplier Payment · $supplierLabel"
                        }
                        val desc = "$unpaidFormatted due in $daysAhead day${if (daysAhead == 1) "" else "s"} (${Formatters.formatShortDate(exp.expenseDateMillis)}) for \"${exp.title}\"."
                        triggerConditionIfNew(
                            conditionKey = upcomingKey,
                            userId = userId,
                            category = NotificationCategory.PAYMENT,
                            evaluatedValue = unpaidFormatted,
                            title = title,
                            description = desc,
                            project = project,
                            relatedRecordId = exp.id.toString(),
                            destinationType = NotificationDestinationType.EXPENSE,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                }

                else -> {
                    if (resolveCondition(overdueKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (resolveCondition(dueTodayKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                    if (resolveCondition(upcomingKey, userId, NotificationCategory.PAYMENT, nowMillis)) resolved++
                }
            }
        }

        return AlertEvaluationSummary(generated, resolved)
    }

    private suspend fun evaluateLabour(
        userId: String,
        activeProjects: List<ProjectEntity>,
        workers: List<WorkerEntity>,
        attendance: List<WorkerAttendanceEntity>,
        payments: List<WorkerPaymentEntity>,
        settings: NotificationSettings,
        nowMillis: Long
    ): AlertEvaluationSummary {
        val generated = mutableListOf<AppNotificationEntity>()
        var resolved = 0
        val todayKey = Formatters.daySortKey(nowMillis)
        val (weekKey, weekLabel) = Formatters.weekBucketLabel(nowMillis)

        val workersByProject = workers.groupBy { it.projectId }
        val attendanceByProject = attendance.groupBy { it.projectId }
        val paymentsByProject = payments.groupBy { it.projectId }

        for (project in activeProjects) {
            val projectWorkers = workersByProject[project.id].orEmpty()
            if (projectWorkers.isEmpty()) continue

            val payroll = SiteManagementCalculator.summarizePayroll(
                workers = projectWorkers,
                attendance = attendanceByProject[project.id].orEmpty(),
                payments = paymentsByProject[project.id].orEmpty(),
                period = PayrollPeriod.WEEKLY,
                selectedDateKey = todayKey,
                anchorMillis = nowMillis
            )

            for (ws in payroll.workers) {
                val wageKey = "$userId|LABOUR|proj_${project.id}|wrk_${ws.worker.id}|PENDING_WAGE"
                val advKey = "$userId|LABOUR|proj_${project.id}|wrk_${ws.worker.id}|UNPAID_ADVANCE"

                if (ws.overallPendingBalance > 0.01) {
                    if (settings.isCategoryEnabled(NotificationCategory.LABOUR)) {
                        val pendingStr = Formatters.formatCurrency(ws.overallPendingBalance, project.currencyCode)
                        val advanceNote = if (ws.totalAdvancesAllTime > 0.0) {
                            " (after ${Formatters.formatCurrency(ws.totalAdvancesAllTime, project.currencyCode)} advance)"
                        } else ""
                        triggerConditionIfNew(
                            conditionKey = wageKey,
                            userId = userId,
                            category = NotificationCategory.LABOUR,
                            evaluatedValue = pendingStr,
                            title = "Pending Wages · ${ws.worker.name}",
                            description = "$pendingStr pending for ${ws.worker.name} (${ws.worker.trade})$advanceNote.",
                            project = project,
                            relatedRecordId = ws.worker.id.toString(),
                            destinationType = NotificationDestinationType.LABOUR,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                } else {
                    if (resolveCondition(wageKey, userId, NotificationCategory.LABOUR, nowMillis)) resolved++
                }

                // Unadjusted / outstanding labour advance (paid more in advance than earned so far)
                val unsettledAdvance = ws.totalAdvancesAllTime - ws.totalEarnedAllTime
                if (ws.totalAdvancesAllTime > 0.01 && unsettledAdvance > 0.01) {
                    if (settings.isCategoryEnabled(NotificationCategory.LABOUR)) {
                        val advStr = Formatters.formatCurrency(unsettledAdvance, project.currencyCode)
                        triggerConditionIfNew(
                            conditionKey = advKey,
                            userId = userId,
                            category = NotificationCategory.LABOUR,
                            evaluatedValue = advStr,
                            title = "Unadjusted Labour Advance · ${ws.worker.name}",
                            description = "$advStr advance balance still unadjusted against attendance for ${ws.worker.name}.",
                            project = project,
                            relatedRecordId = ws.worker.id.toString(),
                            destinationType = NotificationDestinationType.LABOUR,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                } else {
                    if (resolveCondition(advKey, userId, NotificationCategory.LABOUR, nowMillis)) resolved++
                }
            }

            // Weekly wage settlement reminder (once per week per project when pending wages exist)
            val weeklyKey = "$userId|LABOUR|proj_${project.id}|WEEKLY_$weekKey"
            val workersWithDue = payroll.workers.count { it.overallPendingBalance > 0.01 }
            if (payroll.totalPendingWagesAllTime > 0.01 && workersWithDue > 0) {
                if (settings.isCategoryEnabled(NotificationCategory.LABOUR)) {
                    val totalStr = Formatters.formatCurrency(payroll.totalPendingWagesAllTime, project.currencyCode)
                    triggerConditionIfNew(
                        conditionKey = weeklyKey,
                        userId = userId,
                        category = NotificationCategory.LABOUR,
                        evaluatedValue = totalStr,
                        title = "Weekly Wage Settlement · ${project.name}",
                        description = "$totalStr pending across $workersWithDue worker${if (workersWithDue == 1) "" else "s"} for week $weekLabel.",
                        project = project,
                        relatedRecordId = project.id.toString(),
                        destinationType = NotificationDestinationType.LABOUR,
                        nowMillis = nowMillis
                    )?.let { generated += it }
                }
            } else {
                if (resolveCondition(weeklyKey, userId, NotificationCategory.LABOUR, nowMillis)) resolved++
            }
        }

        return AlertEvaluationSummary(generated, resolved)
    }

    private suspend fun evaluateMaterialStock(
        userId: String,
        activeProjects: List<ProjectEntity>,
        materials: List<MaterialItemEntity>,
        transactions: List<MaterialTransactionEntity>,
        settings: NotificationSettings,
        nowMillis: Long
    ): AlertEvaluationSummary {
        val generated = mutableListOf<AppNotificationEntity>()
        var resolved = 0
        val materialsByProject = materials.groupBy { it.projectId }
        val txsByProject = transactions.groupBy { it.projectId }

        for (project in activeProjects) {
            val projMaterials = materialsByProject[project.id].orEmpty()
            if (projMaterials.isEmpty()) continue

            val overview = SiteManagementCalculator.summarizeMaterials(
                materials = projMaterials,
                transactions = txsByProject[project.id].orEmpty()
            )

            for (summary in overview.items) {
                val mat = summary.material
                val conditionKey = "$userId|STOCK|proj_${project.id}|mat_${mat.id}"

                // Only monitor materials with a configured minimum threshold and recorded stock activity
                if (mat.lowStockThreshold <= 0.0 || summary.totalPurchased <= 0.0) {
                    if (resolveCondition(conditionKey, userId, NotificationCategory.STOCK, nowMillis)) resolved++
                    continue
                }

                if (summary.currentStock <= mat.lowStockThreshold) {
                    if (settings.isCategoryEnabled(NotificationCategory.STOCK)) {
                        val stockStr = Formatters.formatNumber(summary.currentStock.coerceAtLeast(0.0))
                        val threshStr = Formatters.formatNumber(mat.lowStockThreshold)
                        val supplierSuffix = mat.defaultSupplier.takeIf { it.isNotBlank() }?.let { " Supplier: $it." }.orEmpty()
                        triggerConditionIfNew(
                            conditionKey = conditionKey,
                            userId = userId,
                            category = NotificationCategory.STOCK,
                            evaluatedValue = stockStr,
                            title = "Low Stock · ${mat.name}",
                            description = "${mat.name} dropped to $stockStr ${mat.unit} (minimum $threshStr ${mat.unit}).$supplierSuffix",
                            project = project,
                            relatedRecordId = mat.id.toString(),
                            destinationType = NotificationDestinationType.MATERIALS,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                } else {
                    // Stock recovered above threshold: reset condition so future drops re-trigger cleanly!
                    if (resolveCondition(conditionKey, userId, NotificationCategory.STOCK, nowMillis)) resolved++
                }
            }
        }

        return AlertEvaluationSummary(generated, resolved)
    }

    private suspend fun evaluateBudgets(
        userId: String,
        activeProjects: List<ProjectEntity>,
        expenses: List<ExpenseWithDetails>,
        settings: NotificationSettings,
        nowMillis: Long
    ): AlertEvaluationSummary {
        val generated = mutableListOf<AppNotificationEntity>()
        var resolved = 0
        val expensesByProject = expenses.groupBy { it.expense.projectId }
        val thresholds = settings.sortedBudgetThresholds()

        for (project in activeProjects) {
            if (project.estimatedBudget <= 0.0) continue
            val totalSpent = expensesByProject[project.id].orEmpty().sumOf { it.expense.totalAmount }
            val percentUsed = (totalSpent / project.estimatedBudget) * 100.0
            val spentFormatted = Formatters.formatCompactCurrency(totalSpent, project.currencyCode)
            val budgetFormatted = Formatters.formatCompactCurrency(project.estimatedBudget, project.currencyCode)

            for (threshold in thresholds) {
                val conditionKey = "$userId|BUDGET|proj_${project.id}|t$threshold"
                if (percentUsed >= threshold.toDouble()) {
                    if (settings.isCategoryEnabled(NotificationCategory.BUDGET)) {
                        val pctInt = percentUsed.toInt()
                        val title = if (threshold >= 100) {
                            "Budget Reached ($pctInt%) · ${project.name}"
                        } else {
                            "Budget Alert ($threshold%) · ${project.name}"
                        }
                        val desc = "Spending reached $spentFormatted of $budgetFormatted ($pctInt% of budget)."
                        triggerConditionIfNew(
                            conditionKey = conditionKey,
                            userId = userId,
                            category = NotificationCategory.BUDGET,
                            evaluatedValue = "$pctInt%",
                            title = title,
                            description = desc,
                            project = project,
                            relatedRecordId = project.id.toString(),
                            destinationType = NotificationDestinationType.PROJECT,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                } else {
                    if (resolveCondition(conditionKey, userId, NotificationCategory.BUDGET, nowMillis)) resolved++
                }
            }
        }

        return AlertEvaluationSummary(generated, resolved)
    }

    private suspend fun evaluateDeadlines(
        userId: String,
        activeProjects: List<ProjectEntity>,
        settings: NotificationSettings,
        nowMillis: Long
    ): AlertEvaluationSummary {
        val generated = mutableListOf<AppNotificationEntity>()
        var resolved = 0
        val todayStart = Formatters.startOfDay(nowMillis)
        val todayEnd = Formatters.endOfDay(nowMillis)
        val leadDays = settings.daysBeforeProjectDeadline.coerceAtLeast(0)
        val upcomingWindowEnd = todayEnd + leadDays * DAY_MILLIS

        for (project in activeProjects) {
            val dueMillis = project.expectedCompletionDateMillis
            if (dueMillis <= 0L) continue

            val overdueKey = "$userId|DEADLINE|proj_${project.id}|OVERDUE"
            val upcomingKey = "$userId|DEADLINE|proj_${project.id}|UPCOMING_$leadDays"

            when {
                dueMillis < todayStart -> {
                    if (resolveCondition(upcomingKey, userId, NotificationCategory.DEADLINE, nowMillis)) resolved++
                    if (settings.isCategoryEnabled(NotificationCategory.DEADLINE)) {
                        val daysOverdue = ceil((todayStart - dueMillis).toDouble() / DAY_MILLIS).toInt().coerceAtLeast(1)
                        triggerConditionIfNew(
                            conditionKey = overdueKey,
                            userId = userId,
                            category = NotificationCategory.DEADLINE,
                            evaluatedValue = "$daysOverdue",
                            title = "Project Overdue · ${project.name}",
                            description = "Expected completion (${Formatters.formatDate(dueMillis)}) passed $daysOverdue day${if (daysOverdue == 1) "" else "s"} ago.",
                            project = project,
                            relatedRecordId = project.id.toString(),
                            destinationType = NotificationDestinationType.PROJECT,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                }

                dueMillis in todayStart..upcomingWindowEnd -> {
                    if (resolveCondition(overdueKey, userId, NotificationCategory.DEADLINE, nowMillis)) resolved++
                    if (settings.isCategoryEnabled(NotificationCategory.DEADLINE)) {
                        val daysLeft = if (dueMillis <= todayEnd) 0 else ceil((dueMillis - todayEnd).toDouble() / DAY_MILLIS).toInt()
                        val timing = if (daysLeft == 0) "today" else "in $daysLeft day${if (daysLeft == 1) "" else "s"}"
                        triggerConditionIfNew(
                            conditionKey = upcomingKey,
                            userId = userId,
                            category = NotificationCategory.DEADLINE,
                            evaluatedValue = "$daysLeft",
                            title = "Upcoming Project Deadline · ${project.name}",
                            description = "Expected completion is $timing (${Formatters.formatDate(dueMillis)}).",
                            project = project,
                            relatedRecordId = project.id.toString(),
                            destinationType = NotificationDestinationType.PROJECT,
                            nowMillis = nowMillis
                        )?.let { generated += it }
                    }
                }

                else -> {
                    if (resolveCondition(overdueKey, userId, NotificationCategory.DEADLINE, nowMillis)) resolved++
                    if (resolveCondition(upcomingKey, userId, NotificationCategory.DEADLINE, nowMillis)) resolved++
                }
            }
        }

        return AlertEvaluationSummary(generated, resolved)
    }

    private suspend fun evaluateMissedCustomReminders(
        userId: String,
        settings: NotificationSettings,
        nowMillis: Long
    ): List<AppNotificationEntity> {
        if (!settings.isCategoryEnabled(NotificationCategory.CUSTOM)) return emptyList()
        val generated = mutableListOf<AppNotificationEntity>()
        val activeReminders = reminderDao.getActiveEnabledForUserOnce(userId)

        for (reminder in activeReminders) {
            val triggerAt = reminder.effectiveTriggerMillis
            val alreadyTriggeredForThisSlot = (reminder.lastTriggeredAtMillis ?: 0L) >= triggerAt
            if (triggerAt <= nowMillis && !alreadyTriggeredForThisSlot) {
                val dedupKey = "CUSTOM|${reminder.syncId}|$triggerAt"
                if (notificationDao.getByDedupKey(userId, dedupKey) == null) {
                    val entity = AppNotificationEntity(
                        syncId = UUID.randomUUID().toString(),
                        userId = userId,
                        dedupKey = dedupKey,
                        title = reminder.title,
                        description = reminder.description.ifBlank { "Scheduled reminder is due." },
                        category = NotificationCategory.CUSTOM,
                        projectId = reminder.projectId,
                        projectSyncId = reminder.projectSyncId,
                        projectName = reminder.projectName,
                        relatedRecordId = reminder.syncId,
                        destinationType = NotificationDestinationType.REMINDER,
                        createdAtMillis = nowMillis,
                        isRead = false,
                        isDeleted = false,
                        updatedAt = nowMillis
                    )
                    val insertedId = notificationDao.insert(entity)
                    val saved = entity.copy(id = insertedId)
                    syncEngine.scheduleNotificationUpsert(saved.syncId)
                    generated += saved
                }

                val nextOccurrence = ReminderScheduler.computeNextOccurrenceMillis(reminder, nowMillis)
                val updated = if (nextOccurrence != null) {
                    reminder.copy(
                        scheduledAtMillis = nextOccurrence,
                        snoozedUntilMillis = null,
                        lastTriggeredAtMillis = nowMillis,
                        updatedAt = nowMillis
                    )
                } else {
                    reminder.copy(
                        snoozedUntilMillis = null,
                        lastTriggeredAtMillis = nowMillis,
                        updatedAt = nowMillis
                    )
                }
                reminderDao.update(updated)
                syncEngine.scheduleReminderUpsert(updated.syncId)
            }
        }
        return generated
    }

    private suspend fun triggerConditionIfNew(
        conditionKey: String,
        userId: String,
        category: String,
        evaluatedValue: String,
        title: String,
        description: String,
        project: ProjectEntity?,
        relatedRecordId: String,
        destinationType: String,
        nowMillis: Long
    ): AppNotificationEntity? {
        val existingState = conditionDao.getByKey(conditionKey)
        if (existingState != null && existingState.isActive) {
            // Condition already active — do NOT duplicate notifications on edits/recalculations.
            return null
        }

        val nextCycle = (existingState?.triggerCount ?: 0) + 1
        conditionDao.upsert(
            AlertConditionStateEntity(
                conditionKey = conditionKey,
                userId = userId,
                category = category,
                isActive = true,
                triggerCount = nextCycle,
                lastEvaluatedValue = evaluatedValue,
                lastTriggeredAtMillis = nowMillis,
                updatedAt = nowMillis
            )
        )

        val dedupKey = "$conditionKey#c$nextCycle"
        if (notificationDao.getByDedupKey(userId, dedupKey) != null) {
            return null
        }

        val notification = AppNotificationEntity(
            syncId = UUID.randomUUID().toString(),
            userId = userId,
            dedupKey = dedupKey,
            title = title.take(160),
            description = description.take(1000),
            category = category,
            projectId = project?.id,
            projectSyncId = project?.syncId.orEmpty(),
            projectName = project?.name.orEmpty(),
            relatedRecordId = relatedRecordId,
            destinationType = destinationType,
            createdAtMillis = nowMillis,
            isRead = false,
            isDeleted = false,
            updatedAt = nowMillis
        )
        val insertedId = notificationDao.insert(notification)
        val saved = notification.copy(id = insertedId)
        syncEngine.scheduleNotificationUpsert(saved.syncId)
        return saved
    }

    private suspend fun resolveCondition(
        conditionKey: String,
        userId: String,
        category: String,
        nowMillis: Long
    ): Boolean {
        val existing = conditionDao.getByKey(conditionKey) ?: return false
        if (!existing.isActive) return false
        conditionDao.upsert(
            existing.copy(
                userId = userId,
                category = category,
                isActive = false,
                updatedAt = nowMillis
            )
        )
        return true
    }

    companion object {
        private const val DAY_MILLIS = 86_400_000L
    }
}
