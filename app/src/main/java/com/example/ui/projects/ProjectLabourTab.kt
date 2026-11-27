package com.example.ui.projects

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AttendanceStatus
import com.example.data.local.PayType
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerRoleType
import com.example.domain.calculator.PayrollPeriod
import com.example.domain.calculator.SitePayrollOverview
import com.example.domain.calculator.WorkerPayrollSummary
import com.example.domain.util.Formatters
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle
import kotlin.math.abs

private enum class LabourFilter(val label: String) {
    ALL("All"),
    WORKERS("Workers"),
    CONTRACTORS("Contractors"),
    PENDING("Pending Pay")
}

@Composable
fun ProjectLabourTab(
    projectId: Long,
    currencyCode: String,
    viewModel: SiteManagementViewModel
) {
    val payrollFlow = remember(projectId) { viewModel.observePayroll(projectId) }
    val overview by payrollFlow.collectAsStateWithLifecycle()
    val selectedDateMillis by viewModel.selectedDateMillis.collectAsStateWithLifecycle()

    var selectedFilter by remember { mutableStateOf(LabourFilter.ALL) }
    var showAddWorkerDialog by remember { mutableStateOf(false) }
    var editingWorker by remember { mutableStateOf<WorkerEntity?>(null) }
    var paymentTarget by remember { mutableStateOf<WorkerPayrollSummary?>(null) }
    var overtimeTarget by remember { mutableStateOf<WorkerPayrollSummary?>(null) }
    var historyWorkerId by remember { mutableStateOf<Long?>(null) }
    var deleteWorkerTarget by remember { mutableStateOf<WorkerEntity?>(null) }

    val todayMillis = remember { Formatters.startOfDay(System.currentTimeMillis()) }
    val isToday = Formatters.daySortKey(selectedDateMillis) == Formatters.daySortKey(todayMillis)

    val filteredWorkers = remember(overview.workers, selectedFilter) {
        when (selectedFilter) {
            LabourFilter.ALL -> overview.workers
            LabourFilter.WORKERS -> overview.workers.filter { it.worker.roleType == WorkerRoleType.WORKER }
            LabourFilter.CONTRACTORS -> overview.workers.filter { it.worker.roleType == WorkerRoleType.CONTRACTOR }
            LabourFilter.PENDING -> overview.workers.filter { it.overallPendingBalance > 0.009 }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LabourObsidianPayrollCard(
                overview = overview,
                currencyCode = currencyCode,
                onSelectPeriod = viewModel::selectPayrollPeriod,
                onAddWorker = { showAddWorkerDialog = true }
            )
        }

        item {
            DailyAttendanceDateBar(
                dateMillis = selectedDateMillis,
                isToday = isToday,
                presentCount = overview.presentCountOnSelectedDate,
                halfDayCount = overview.halfDayCountOnSelectedDate,
                totalCount = overview.totalWorkersCount,
                onPreviousDay = { viewModel.shiftAttendanceDate(-1) },
                onNextDay = { viewModel.shiftAttendanceDate(1) },
                onJumpToday = viewModel::jumpToToday
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LabourFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        LabourFilter.ALL -> overview.workers.size
                        LabourFilter.WORKERS -> overview.workers.count { it.worker.roleType == WorkerRoleType.WORKER }
                        LabourFilter.CONTRACTORS -> overview.workers.count { it.worker.roleType == WorkerRoleType.CONTRACTOR }
                        LabourFilter.PENDING -> overview.workers.count { it.overallPendingBalance > 0.009 }
                    }
                    ModernPillChip(
                        label = "${filter.label} ($count)",
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        modifier = Modifier.testTag("labour_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (filteredWorkers.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (overview.workers.isEmpty()) "No Workers or Contractors Yet" else "No Matching Personnel",
                    body = if (overview.workers.isEmpty()) {
                        "Add site workers and contractors to track daily attendance, advances, pending wages, and automatic weekly or monthly payroll."
                    } else {
                        "No team members match this filter."
                    },
                    showIllustration = false,
                    actionLabel = if (overview.workers.isEmpty()) "Add Worker / Contractor" else "Show All",
                    actionTestTag = "empty_add_worker_button",
                    onAction = {
                        if (overview.workers.isEmpty()) showAddWorkerDialog = true
                        else selectedFilter = LabourFilter.ALL
                    }
                )
            }
        } else {
            items(filteredWorkers, key = { it.worker.id }) { summary ->
                WorkerPayrollCard(
                    summary = summary,
                    period = overview.period,
                    currencyCode = currencyCode,
                    onMarkAttendance = { status ->
                        viewModel.markAttendance(
                            workerId = summary.worker.id,
                            projectId = projectId,
                            status = status,
                            overtimeBonus = summary.selectedDateAttendance?.overtimeBonus ?: 0.0,
                            notes = summary.selectedDateAttendance?.notes.orEmpty()
                        )
                    },
                    onOpenOvertime = { overtimeTarget = summary },
                    onRecordPayment = { paymentTarget = summary },
                    onViewHistory = { historyWorkerId = summary.worker.id },
                    onEdit = { editingWorker = summary.worker },
                    onDelete = { deleteWorkerTarget = summary.worker }
                )
            }
        }
    }

    if (showAddWorkerDialog || editingWorker != null) {
        AddOrEditWorkerDialog(
            projectId = projectId,
            editing = editingWorker,
            currencyCode = currencyCode,
            onSave = { worker ->
                viewModel.saveWorker(worker)
                showAddWorkerDialog = false
                editingWorker = null
            },
            onDismiss = {
                showAddWorkerDialog = false
                editingWorker = null
            }
        )
    }

    paymentTarget?.let { target ->
        RecordWorkerPaymentDialog(
            summary = target,
            currencyCode = currencyCode,
            onSubmit = { type, amount, dateMillis, method, notes ->
                viewModel.recordWorkerPayment(
                    workerId = target.worker.id,
                    projectId = projectId,
                    paymentType = type,
                    amount = amount,
                    paymentDateMillis = dateMillis,
                    paymentMethod = method,
                    notes = notes
                )
                paymentTarget = null
            },
            onDismiss = { paymentTarget = null }
        )
    }

    overtimeTarget?.let { target ->
        OvertimeBonusDialog(
            workerName = target.worker.name,
            dateLabel = Formatters.formatDate(selectedDateMillis),
            existing = target.selectedDateAttendance,
            currencyCode = currencyCode,
            onSave = { otBonus, notes ->
                val activeStatus = target.selectedDateAttendance?.status ?: AttendanceStatus.PRESENT
                viewModel.markAttendance(
                    workerId = target.worker.id,
                    projectId = projectId,
                    status = activeStatus,
                    overtimeBonus = otBonus,
                    notes = notes
                )
                overtimeTarget = null
            },
            onDismiss = { overtimeTarget = null }
        )
    }

    historyWorkerId?.let { targetId ->
        val liveSummary = overview.workers.firstOrNull { it.worker.id == targetId }
        if (liveSummary != null) {
            WorkerHistorySheet(
                summary = liveSummary,
                currencyCode = currencyCode,
                onDeletePayment = { payId -> viewModel.deleteWorkerPayment(payId) },
                onDeleteAttendance = { attId -> viewModel.deleteAttendance(attId) },
                onDismiss = { historyWorkerId = null }
            )
        }
    }

    deleteWorkerTarget?.let { worker ->
        ConfirmActionDialog(
            title = "Remove ${worker.name}?",
            message = "Delete \"${worker.name}\" and all their attendance and payment history from this project?",
            confirmLabel = "Remove",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteWorker(worker.id)
                deleteWorkerTarget = null
            },
            onDismiss = { deleteWorkerTarget = null }
        )
    }
}

@Composable
private fun LabourObsidianPayrollCard(
    overview: SitePayrollOverview,
    currencyCode: String,
    onSelectPeriod: (PayrollPeriod) -> Unit,
    onAddWorker: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF141B27), Color(0xFF1D283A), Color(0xFF231F29))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Engineering,
                            contentDescription = null,
                            tint = Color(0xFFFB923C),
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SITE PAYROLL & LABOUR",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = overview.periodSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.56f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = onAddWorker,
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFFEA580C),
                        modifier = Modifier.testTag("add_worker_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add worker",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Add Person",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Weekly / Monthly / All-Time automatic payroll switcher
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PayrollPeriod.entries.forEach { period ->
                            val selected = overview.period == period
                            val bg by animateColorAsState(
                                targetValue = if (selected) Color.White else Color.Transparent,
                                label = "payrollPeriodBg"
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) Color(0xFF0F172A) else Color.White.copy(alpha = 0.78f),
                                label = "payrollPeriodFg"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(bg)
                                    .clickable { onSelectPeriod(period) }
                                    .padding(horizontal = 4.dp, vertical = 6.dp)
                                    .testTag("payroll_period_${period.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = period.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = fg,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Total Pending Wages",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Text(
                        text = Formatters.formatCurrency(overview.totalPendingWagesAllTime, currencyCode),
                        style = NumericDisplayStyle,
                        color = if (overview.totalPendingWagesAllTime > 0.0) Color(0xFFFBBF24) else Color(0xFF34D399)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PayrollDarkStat(
                        label = "Earned (${overview.period.label})",
                        value = Formatters.formatCompactCurrency(overview.totalEarnedInPeriod, currencyCode),
                        accent = Color(0xFF60A5FA),
                        modifier = Modifier.weight(1f)
                    )
                    PayrollDarkStat(
                        label = "Paid (${overview.period.label})",
                        value = Formatters.formatCompactCurrency(overview.totalPaidInPeriod, currencyCode),
                        accent = Color(0xFF34D399),
                        modifier = Modifier.weight(1f)
                    )
                    PayrollDarkStat(
                        label = "Advances",
                        value = Formatters.formatCompactCurrency(overview.totalAdvancesAllTime, currencyCode),
                        accent = Color(0xFFFB923C),
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PayrollDarkStat(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.64f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = NumericSmallStyle,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DailyAttendanceDateBar(
    dateMillis: Long,
    isToday: Boolean,
    presentCount: Int,
    halfDayCount: Int,
    totalCount: Int,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onJumpToday: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onPreviousDay,
                    modifier = Modifier.testTag("attendance_prev_day")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous day"
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarToday,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isToday) {
                                "Today · ${Formatters.formatShortDate(dateMillis)}"
                            } else {
                                Formatters.formatDate(dateMillis)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (totalCount == 0) {
                            "Daily attendance register"
                        } else {
                            "$presentCount Present · $halfDayCount Half Day · $totalCount Total"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (presentCount > 0) semantic.paid else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onNextDay,
                    modifier = Modifier.testTag("attendance_next_day")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next day"
                    )
                }
            }

            if (!isToday) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onJumpToday) {
                        Text("Jump back to Today")
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkerPayrollCard(
    summary: WorkerPayrollSummary,
    period: PayrollPeriod,
    currencyCode: String,
    onMarkAttendance: (String) -> Unit,
    onOpenOvertime: () -> Unit,
    onRecordPayment: () -> Unit,
    onViewHistory: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val worker = summary.worker
    val isContractor = worker.roleType == WorkerRoleType.CONTRACTOR
    val isContractRate = worker.payType == PayType.CONTRACT_RATE
    val badgeColor = if (isContractor) Color(0xFF2563EB) else Color(0xFFEA580C)
    val selectedStatus = summary.selectedDateAttendance?.status
    val selectedOt = summary.selectedDateAttendance?.overtimeBonus ?: 0.0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("worker_card_${worker.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row: Avatar, Name, Trade/Role, Rate, Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(badgeColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = worker.name.trim().take(2).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = badgeColor
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = worker.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = WorkerRoleType.label(worker.roleType),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${worker.trade} · ${
                                if (isContractRate) "${Formatters.formatCurrency(worker.rate, currencyCode)} contract"
                                else "${Formatters.formatCurrency(worker.rate, currencyCode)}/day"
                            }",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (worker.phone.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = worker.phone,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Worker options")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("History & Ledger") },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onViewHistory()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Profile") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            // 1-Tap Daily Attendance Row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isContractRate) "Site Attendance (Optional)" else "Daily Attendance",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isContractRate && selectedStatus != null && selectedStatus != AttendanceStatus.ABSENT) {
                        Surface(
                            onClick = onOpenOvertime,
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = "Add overtime",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (selectedOt > 0.0) {
                                        "OT +${Formatters.formatCompactCurrency(selectedOt, currencyCode)}"
                                    } else {
                                        "+ Overtime"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AttendancePill(
                        label = "Present",
                        selected = selectedStatus == AttendanceStatus.PRESENT,
                        activeColor = semantic.paid,
                        onClick = { onMarkAttendance(AttendanceStatus.PRESENT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("att_present_${worker.id}")
                    )
                    AttendancePill(
                        label = "Half Day",
                        selected = selectedStatus == AttendanceStatus.HALF_DAY,
                        activeColor = semantic.partial,
                        onClick = { onMarkAttendance(AttendanceStatus.HALF_DAY) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("att_half_${worker.id}")
                    )
                    AttendancePill(
                        label = "Absent",
                        selected = selectedStatus == AttendanceStatus.ABSENT,
                        activeColor = semantic.unpaid,
                        onClick = { onMarkAttendance(AttendanceStatus.ABSENT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("att_absent_${worker.id}")
                    )
                }
            }

            // Automatic Weekly / Monthly Payroll Breakdown Strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PayrollStatColumn(
                        label = if (isContractRate) "Contract" else "${period.label} (${Formatters.formatNumber(summary.daysWorkedInPeriod, 1)}d)",
                        value = Formatters.formatCompactCurrency(summary.earnedInPeriod, currencyCode),
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    PayrollStatColumn(
                        label = "Adv / Paid",
                        value = Formatters.formatCompactCurrency(summary.totalPaidAllTime, currencyCode),
                        valueColor = semantic.paid,
                        modifier = Modifier.weight(1f)
                    )
                    PayrollStatColumn(
                        label = when {
                            summary.overallPendingBalance > 0.009 -> "Pending"
                            summary.overallPendingBalance < -0.009 -> "Adv Credit"
                            else -> "Settled"
                        },
                        value = Formatters.formatCompactCurrency(abs(summary.overallPendingBalance), currencyCode),
                        valueColor = when {
                            summary.overallPendingBalance > 0.009 -> semantic.unpaid
                            summary.overallPendingBalance < -0.009 -> Color(0xFF2563EB)
                            else -> semantic.paid
                        },
                        alignEnd = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Actions Row: Pay / Advance & Ledger History
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRecordPayment,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("worker_pay_${worker.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Pay / Advance",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = onViewHistory,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("worker_history_${worker.id}")
                ) {
                    Icon(Icons.Filled.History, contentDescription = "View ledger", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Ledger",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AttendancePill(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) activeColor else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "attPillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "attPillFg"
    )
    Surface(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PayrollStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false
) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = NumericMediumStyle,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
