package com.example.ui.expenses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ExpenseWithDetails
import com.example.domain.util.Formatters
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDetailScreen(
    expenseId: Long,
    activeCurrencyCode: String = "USD",
    viewModel: ExpensesViewModel,
    onNavigateBack: () -> Unit,
    onEditExpense: (Long) -> Unit,
    onGenerateBillPdf: (ExpenseWithDetails) -> Unit
) {
    val detailFlow = remember(expenseId) { viewModel.observeExpenseDetail(expenseId) }
    val detail by detailFlow.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current
    var showDeleteDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.expense_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (detail != null) {
                        IconButton(onClick = { onEditExpense(expenseId) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val current = detail
        if (current == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Expense record not found.", style = MaterialTheme.typography.titleMedium)
            }
            return@Scaffold
        }

        val e = current.expense
        val currency = activeCurrencyCode.trim().uppercase().ifBlank { current.currencyCode }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = current.displayCategoryName.uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            PaymentStatusBadge(status = e.paymentStatus)
                        }

                        Text(
                            text = e.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = Formatters.formatCurrency(e.totalAmount, currency),
                            style = NumericDisplayStyle,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        HorizontalDivider()

                        DetailRow("Project", current.project?.name ?: "Unknown Project")
                        DetailRow("Expense Date", Formatters.formatDate(e.expenseDateMillis))
                        if (e.referenceNumber.isNotBlank()) {
                            DetailRow("Reference / Bill No.", e.referenceNumber)
                        }
                        DetailRow("Supplier", e.supplierName.ifBlank { "Direct Purchase" })
                        if (e.supplierContact.isNotBlank()) {
                            DetailRow("Supplier Contact", e.supplierContact)
                        }
                        DetailRow("Payment Method", e.paymentMethod)
                    }
                }
            }

            // Generate Expense Bill / Invoice Record PDF Action
            item {
                Button(
                    onClick = { onGenerateBillPdf(current) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("expense_generate_bill_pdf"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Generate Expense Bill PDF",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Line Items Card
            item {
                Text(
                    text = "Line Items (${current.items.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            itemsIndexed(current.items) { idx, item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${idx + 1}. ${item.itemName}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (item.description.isNotBlank()) {
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${Formatters.formatNumber(item.quantity)} ${item.unit} × ${Formatters.formatCurrency(item.ratePerUnit, currency)}",
                                style = NumericSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = Formatters.formatCurrency(item.lineTotal, currency),
                            style = NumericMediumStyle
                        )
                    }
                }
            }

            // Financial Breakdown Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailRow("Subtotal", Formatters.formatCurrency(e.subtotal, currency), mono = true)
                        DetailRow("Discount", "- ${Formatters.formatCurrency(e.discount, currency)}", mono = true)
                        DetailRow("Tax (${Formatters.formatNumber(e.taxPercentage)}%)", Formatters.formatCurrency(e.taxAmount, currency), mono = true)
                        DetailRow("Transportation", Formatters.formatCurrency(e.transportationCharges, currency), mono = true)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        DetailRow("Grand Total", Formatters.formatCurrency(e.totalAmount, currency), mono = true, bold = true)
                        DetailRow(
                            "Paid Amount",
                            Formatters.formatCurrency(e.paidAmount, currency),
                            mono = true,
                            valueColor = semantic.paid
                        )
                        DetailRow(
                            "Balance Due",
                            Formatters.formatCurrency(e.unpaidAmount, currency),
                            mono = true,
                            valueColor = if (e.unpaidAmount > 0.0) semantic.unpaid else semantic.paid
                        )
                    }
                }
            }

            // Notes
            if (e.description.isNotBlank() || e.notes.isNotBlank()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Notes & Remarks", style = MaterialTheme.typography.titleSmall)
                            if (e.description.isNotBlank()) {
                                Text(e.description, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (e.notes.isNotBlank()) {
                                Text(
                                    e.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Receipt Photo Preview
            if (e.receiptImagePath != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Attached Bill / Receipt", style = MaterialTheme.typography.titleSmall)
                            AsyncImage(
                                model = File(e.receiptImagePath),
                                contentDescription = "Bill or receipt photograph",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                                    .clip(MaterialTheme.shapes.small),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showDeleteDialog) {
        ConfirmActionDialog(
            title = "Delete Expense?",
            message = "Delete this expense record and all of its line items? Project totals will recalculate immediately.",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteDialog = false
                viewModel.deleteExpense(expenseId) { onNavigateBack() }
            },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false,
    bold: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            style = if (mono) NumericMediumStyle else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
