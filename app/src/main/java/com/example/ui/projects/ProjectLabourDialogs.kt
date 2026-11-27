package com.example.ui.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AttendanceStatus
import com.example.data.local.PayType
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentType
import com.example.data.local.WorkerRoleType
import com.example.domain.calculator.WorkerPayrollSummary
import com.example.domain.util.Formatters
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField
import com.example.ui.components.ModernPillChip
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

private val CommonTrades = listOf(
    "Mason",
    "Helper",
    "Steel Fixer",
    "Carpenter",
    "Electrician",
    "Plumber",
    "Tile Contractor",
    "Painter",
    "Civil Contractor",
    "Site Supervisor"
)

@Composable
fun AddOrEditWorkerDialog(
    projectId: Long,
    editing: WorkerEntity?,
    currencyCode: String,
    onSave: (WorkerEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var phone by remember(editing) { mutableStateOf(editing?.phone.orEmpty()) }
    var trade by remember(editing) { mutableStateOf(editing?.trade ?: "Mason") }
    var roleType by remember(editing) { mutableStateOf(editing?.roleType ?: WorkerRoleType.WORKER) }
    var payType by remember(editing) { mutableStateOf(editing?.payType ?: PayType.DAILY_WAGE) }
    var rateText by remember(editing) {
        mutableStateOf(
            if (editing != null && editing.rate > 0.0) Formatters.formatNumber(editing.rate) else ""
        )
    }
    var notes by remember(editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var rateError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (editing == null) "Add Worker / Contractor" else "Edit Profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModernSegmentedControl(
                    items = listOf(WorkerRoleType.WORKER, WorkerRoleType.CONTRACTOR),
                    selectedItem = roleType,
                    itemLabel = { WorkerRoleType.label(it) },
                    onItemSelected = { selected ->
                        roleType = selected
                        if (editing == null && selected == WorkerRoleType.CONTRACTOR && payType == PayType.DAILY_WAGE) {
                            payType = PayType.CONTRACT_RATE
                        } else if (editing == null && selected == WorkerRoleType.WORKER) {
                            payType = PayType.DAILY_WAGE
                        }
                    }
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = { Text("Full Name *") },
                    placeholder = { Text(if (roleType == WorkerRoleType.CONTRACTOR) "e.g. Sharma Electricals" else "e.g. Rajesh Kumar") },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { err -> { Text(err) } },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worker_name_input")
                )

                Text(
                    text = "Trade / Skill",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CommonTrades.forEach { preset ->
                        ModernPillChip(
                            label = preset,
                            selected = trade.equals(preset, ignoreCase = true),
                            onClick = { trade = preset }
                        )
                    }
                }

                OutlinedTextField(
                    value = trade,
                    onValueChange = { trade = it },
                    label = { Text("Trade / Role") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Payment Basis",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ModernSegmentedControl(
                    items = listOf(PayType.DAILY_WAGE, PayType.CONTRACT_RATE),
                    selectedItem = payType,
                    itemLabel = { PayType.label(it) },
                    onItemSelected = { payType = it }
                )

                val sym = Formatters.symbolFor(currencyCode).trim()
                OutlinedTextField(
                    value = rateText,
                    onValueChange = {
                        rateText = it.filter { c -> c.isDigit() || c == '.' }
                        rateError = null
                    },
                    label = {
                        Text(
                            if (payType == PayType.CONTRACT_RATE) "Total Contract Amount ($sym) *"
                            else "Daily Wage Rate ($sym / day) *"
                        )
                    },
                    placeholder = { Text(if (payType == PayType.CONTRACT_RATE) "e.g. 5000" else "e.g. 800") },
                    singleLine = true,
                    isError = rateError != null,
                    supportingText = rateError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worker_rate_input")
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number (Optional)") },
                    placeholder = { Text("+91 98765 43210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Scope (Optional)") },
                    placeholder = { Text("e.g. Plastering & brickwork team") },
                    maxLines = 2,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val parsedRate = rateText.toDoubleOrNull()
                    if (trimmedName.isEmpty()) {
                        nameError = "Enter a name"
                        return@Button
                    }
                    if (parsedRate == null || parsedRate <= 0.0) {
                        rateError = "Enter a valid rate greater than 0"
                        return@Button
                    }
                    val entity = (editing ?: WorkerEntity(
                        projectId = projectId,
                        name = trimmedName
                    )).copy(
                        name = trimmedName,
                        phone = phone.trim(),
                        trade = trade.trim().ifBlank { "General Labour" },
                        roleType = roleType,
                        payType = payType,
                        rate = parsedRate,
                        notes = notes.trim()
                    )
                    onSave(entity)
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("save_worker_button")
            ) {
                Text(
                    text = if (editing == null) "Add" else "Save",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun RecordWorkerPaymentDialog(
    summary: WorkerPayrollSummary,
    currencyCode: String,
    onSubmit: (paymentType: String, amount: Double, dateMillis: Long, method: String, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val defaultType = if (summary.overallPendingBalance > 0.0) {
        WorkerPaymentType.WAGE_PAYMENT
    } else {
        WorkerPaymentType.ADVANCE
    }
    var paymentType by remember { mutableStateOf(defaultType) }
    var amountText by remember {
        mutableStateOf(
            if (summary.overallPendingBalance > 0.0) {
                Formatters.formatNumber(summary.overallPendingBalance)
            } else ""
        )
    }
    var paymentMethod by remember { mutableStateOf(Formatters.paymentMethods.first()) }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var notes by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Pay ${summary.worker.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (summary.overallPendingBalance >= 0.0) "Pending Balance" else "Advance Credit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = Formatters.formatCurrency(kotlin.math.abs(summary.overallPendingBalance), currencyCode),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (summary.overallPendingBalance > 0.0) semantic.unpaid else semantic.paid,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                ModernSegmentedControl(
                    items = listOf(WorkerPaymentType.WAGE_PAYMENT, WorkerPaymentType.ADVANCE),
                    selectedItem = paymentType,
                    itemLabel = { WorkerPaymentType.label(it) },
                    onItemSelected = { paymentType = it }
                )

                val sym = Formatters.symbolFor(currencyCode).trim()
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it.filter { c -> c.isDigit() || c == '.' }
                        errorText = null
                    },
                    label = { Text("Amount ($sym) *") },
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worker_payment_amount_input")
                )

                if (summary.overallPendingBalance > 0.0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ModernPillChip(
                            label = "Full Pending (${Formatters.formatCompactCurrency(summary.overallPendingBalance, currencyCode)})",
                            selected = false,
                            onClick = {
                                paymentType = WorkerPaymentType.WAGE_PAYMENT
                                amountText = Formatters.formatNumber(summary.overallPendingBalance)
                                errorText = null
                            }
                        )
                    }
                }

                DropdownSelectorField(
                    label = "Payment Method",
                    selectedLabel = paymentMethod,
                    options = Formatters.paymentMethods,
                    optionLabel = { it },
                    onOptionSelected = { paymentMethod = it },
                    modifier = Modifier.fillMaxWidth()
                )

                DatePickerOutlinedField(
                    label = "Payment Date",
                    dateMillis = dateMillis,
                    onDateSelected = { dateMillis = it },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    placeholder = { Text(if (paymentType == WorkerPaymentType.ADVANCE) "e.g. Festival advance" else "e.g. Weekly settlement") },
                    maxLines = 2,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountText.toDoubleOrNull()
                    if (amount == null || amount <= 0.0) {
                        errorText = "Enter an amount greater than 0"
                        return@Button
                    }
                    onSubmit(paymentType, amount, dateMillis, paymentMethod, notes.trim())
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("worker_payment_submit_button")
            ) {
                Text(
                    text = if (paymentType == WorkerPaymentType.ADVANCE) "Save Advance" else "Record Payment",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun OvertimeBonusDialog(
    workerName: String,
    dateLabel: String,
    existing: WorkerAttendanceEntity?,
    currencyCode: String,
    onSave: (overtimeBonus: Double, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    var overtimeText by remember(existing) {
        mutableStateOf(
            if (existing != null && existing.overtimeBonus > 0.0) {
                Formatters.formatNumber(existing.overtimeBonus)
            } else ""
        )
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    val sym = Formatters.symbolFor(currencyCode).trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Overtime & Note",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "$workerName · $dateLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = overtimeText,
                    onValueChange = { overtimeText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Overtime / Extra Bonus ($sym)") },
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Work Note (Optional)") },
                    placeholder = { Text("e.g. 2 hrs night concrete pour") },
                    maxLines = 2,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(overtimeText.toDoubleOrNull() ?: 0.0, notes.trim())
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text("Save", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

private enum class WorkerLedgerTab(val label: String) {
    PAYMENTS("Payments"),
    ATTENDANCE("Attendance")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkerHistorySheet(
    summary: WorkerPayrollSummary,
    currencyCode: String,
    onDeletePayment: (Long) -> Unit,
    onDeleteAttendance: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableStateOf(WorkerLedgerTab.PAYMENTS) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.worker.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${summary.worker.trade} · ${WorkerRoleType.label(summary.worker.roleType)} · ${
                        if (summary.worker.payType == PayType.CONTRACT_RATE) {
                            "${Formatters.formatCurrency(summary.worker.rate, currencyCode)} contract"
                        } else {
                            "${Formatters.formatCurrency(summary.worker.rate, currencyCode)}/day"
                        }
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerMiniTile(
                    label = "Total Earned",
                    value = Formatters.formatCompactCurrency(summary.totalEarnedAllTime, currencyCode),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                LedgerMiniTile(
                    label = "Advances",
                    value = Formatters.formatCompactCurrency(summary.totalAdvancesAllTime, currencyCode),
                    color = semantic.partial,
                    modifier = Modifier.weight(1f)
                )
                LedgerMiniTile(
                    label = if (summary.overallPendingBalance >= 0.0) "Pending" else "Credit",
                    value = Formatters.formatCompactCurrency(kotlin.math.abs(summary.overallPendingBalance), currencyCode),
                    color = if (summary.overallPendingBalance > 0.0) semantic.unpaid else semantic.paid,
                    modifier = Modifier.weight(1f)
                )
            }

            ModernSegmentedControl(
                items = WorkerLedgerTab.entries,
                selectedItem = selectedTab,
                itemLabel = { it.label },
                onItemSelected = { selectedTab = it }
            )

            when (selectedTab) {
                WorkerLedgerTab.PAYMENTS -> {
                    if (summary.recentPayments.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No wage payments or advances recorded yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(summary.recentPayments, key = { it.id }) { pay ->
                                val isAdvance = pay.paymentType == WorkerPaymentType.ADVANCE
                                val accent = if (isAdvance) semantic.partial else semantic.paid
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${WorkerPaymentType.label(pay.paymentType)} · ${Formatters.formatCurrency(pay.amount, currencyCode)}",
                                                style = NumericMediumStyle,
                                                fontWeight = FontWeight.Bold,
                                                color = accent
                                            )
                                            Text(
                                                text = "${Formatters.formatDate(pay.paymentDateMillis)} · ${pay.paymentMethod}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (pay.notes.isNotBlank()) {
                                                Text(
                                                    text = pay.notes,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeletePayment(pay.id) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete payment",
                                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                WorkerLedgerTab.ATTENDANCE -> {
                    if (summary.recentAttendance.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No attendance logged for ${summary.worker.name} yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(summary.recentAttendance, key = { it.id }) { att ->
                                val accent = when (att.status) {
                                    AttendanceStatus.PRESENT -> semantic.paid
                                    AttendanceStatus.HALF_DAY -> semantic.partial
                                    else -> semantic.unpaid
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (att.status == AttendanceStatus.PRESENT) Icons.Filled.CheckCircle else Icons.Filled.Schedule,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${Formatters.formatDate(att.dateMillis)} · ${AttendanceStatus.shortLabel(att.status)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = accent
                                            )
                                            val extra = buildList {
                                                if (summary.worker.payType == PayType.DAILY_WAGE) {
                                                    val dayPay = att.dayWeight * summary.worker.rate + att.overtimeBonus
                                                    add("Wage: ${Formatters.formatCurrency(dayPay, currencyCode)}")
                                                }
                                                if (att.overtimeBonus > 0.0) {
                                                    add("+OT ${Formatters.formatCurrency(att.overtimeBonus, currencyCode)}")
                                                }
                                                if (att.notes.isNotBlank()) add(att.notes)
                                            }.joinToString(" · ")
                                            if (extra.isNotBlank()) {
                                                Text(
                                                    text = extra,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteAttendance(att.id) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete attendance entry",
                                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LedgerMiniTile(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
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
                style = NumericSmallStyle,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
