package com.example.ui.expenses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.PaymentStatus
import com.example.domain.util.Formatters
import com.example.ui.components.CategorySquircleBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.components.ModernSearchBar
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

@Composable
fun ExpensesScreen(
    viewModel: ExpensesViewModel,
    onAddExpense: (Long?) -> Unit,
    onOpenExpenseDetail: (Long) -> Unit,
    onCreateProject: () -> Unit
) {
    val state by viewModel.listUiState.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current
    var showCategoryDialog by remember { mutableStateOf(false) }

    val hasActiveFilters = state.searchQuery.isNotBlank() ||
        state.selectedProjectId != null ||
        state.selectedCategoryId != null ||
        state.selectedStatus != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Modern Editorial Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Expenses",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${state.expenses.size} ledger record${if (state.expenses.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { showCategoryDialog = true }
                        .testTag("manage_categories_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Filled.Category,
                            contentDescription = "Manage Categories",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Categories",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Button(
                    onClick = {
                        if (state.projects.isEmpty()) onCreateProject()
                        else onAddExpense(state.selectedProjectId)
                    },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    modifier = Modifier.testTag("expenses_fab_add")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Modern Pill Search Bar
        ModernSearchBar(
            query = state.searchQuery,
            onQueryChange = viewModel::updateSearchQuery,
            placeholder = "Search items, suppliers, invoice ref...",
            modifier = Modifier.testTag("expenses_search_input")
        )

        // Status & Project Filter Pills
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasActiveFilters) {
                item {
                    ModernPillChip(
                        label = "Reset",
                        selected = false,
                        leadingIcon = Icons.Filled.FilterAltOff,
                        onClick = viewModel::clearAllFilters
                    )
                }
            }
            items(PaymentStatus.all) { status ->
                ModernPillChip(
                    label = PaymentStatus.label(status),
                    selected = state.selectedStatus == status,
                    onClick = {
                        viewModel.filterByStatus(if (state.selectedStatus == status) null else status)
                    }
                )
            }
            items(state.projects, key = { "proj_${it.id}" }) { proj ->
                ModernPillChip(
                    label = proj.name,
                    selected = state.selectedProjectId == proj.id,
                    onClick = {
                        viewModel.filterByProject(if (state.selectedProjectId == proj.id) null else proj.id)
                    }
                )
            }
        }

        // Category Filter Pills
        if (state.categories.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(state.categories, key = { "cat_${it.id}" }) { cat ->
                    ModernPillChip(
                        label = cat.name,
                        selected = state.selectedCategoryId == cat.id,
                        onClick = {
                            viewModel.filterByCategory(if (state.selectedCategoryId == cat.id) null else cat.id)
                        }
                    )
                }
            }
        }

        // Obsidian Ledger Summary Banner
        if (state.expenses.isNotEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = BlueprintHeroNavy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "FILTERED TOTAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = Formatters.formatCurrency(state.totalFilteredAmount, state.primaryCurrency),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "UNPAID BALANCE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = Formatters.formatCurrency(state.totalUnpaidFiltered, state.primaryCurrency),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (state.totalUnpaidFiltered > 0.0) Color(0xFFFCA5A5) else Color(0xFF6EE7B7)
                        )
                    }
                }
            }
        }

        if (state.expenses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    title = when {
                        state.projects.isEmpty() -> "Create a Project First"
                        hasActiveFilters -> "No Matching Expenses"
                        else -> "No Expenses Recorded Yet"
                    },
                    body = when {
                        state.projects.isEmpty() -> "Every construction expense links to a project. Create your first project to start logging site costs."
                        hasActiveFilters -> "Try adjusting your search keywords or resetting active filters."
                        else -> "Log cement, steel, labour, equipment rental, or multi-item supplier bills with receipt photos."
                    },
                    showIllustration = !hasActiveFilters,
                    actionLabel = when {
                        state.projects.isEmpty() -> "Create Project"
                        hasActiveFilters -> "Reset Filters"
                        else -> "Add Expense"
                    },
                    onAction = {
                        when {
                            state.projects.isEmpty() -> onCreateProject()
                            hasActiveFilters -> viewModel.clearAllFilters()
                            else -> onAddExpense(null)
                        }
                    },
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.expenses, key = { it.expense.id }) { detail ->
                    ModernExpenseCard(
                        detail = detail,
                        onClick = { onOpenExpenseDetail(detail.expense.id) }
                    )
                }
            }
        }
    }

    if (showCategoryDialog) {
        CategoryManagerDialog(
            categories = state.categories,
            onAddCategory = { name, color, callback ->
                viewModel.addCustomCategory(name, color, callback)
            },
            onDeleteCategory = { cat -> viewModel.deleteCategory(cat) },
            onDismiss = { showCategoryDialog = false }
        )
    }
}

@Composable
private fun ModernExpenseCard(
    detail: ExpenseWithDetails,
    onClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("expense_card_${detail.expense.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategorySquircleBadge(
                iconKey = detail.category?.iconKey ?: "",
                categoryName = detail.displayCategoryName,
                colorHex = detail.displayCategoryColor
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = detail.expense.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (detail.expense.receiptImagePath != null) {
                        Icon(
                            imageVector = Icons.Filled.Receipt,
                            contentDescription = "Receipt attached",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = listOfNotNull(
                        detail.displayCategoryName,
                        detail.project?.name,
                        if (detail.items.size > 1) "${detail.items.size} items" else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        Formatters.formatDate(detail.expense.expenseDateMillis),
                        detail.expense.supplierName.ifBlank { null }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = Formatters.formatCurrency(detail.expense.totalAmount, detail.currencyCode),
                    style = NumericMediumStyle,
                    fontWeight = FontWeight.Bold
                )
                PaymentStatusBadge(status = detail.expense.paymentStatus)
                if (detail.expense.paymentStatus == PaymentStatus.PARTIALLY_PAID) {
                    Text(
                        text = "Due ${Formatters.formatCompactCurrency(detail.expense.unpaidAmount, detail.currencyCode)}",
                        style = NumericSmallStyle,
                        color = semantic.unpaid
                    )
                }
            }
        }
    }
}
