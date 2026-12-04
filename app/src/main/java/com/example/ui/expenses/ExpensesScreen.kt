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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.PaymentStatus
import com.example.domain.util.Formatters
import com.example.ui.components.CategorySquircleBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernSearchBar
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.theme.BlueprintHeroAccent
import com.example.ui.theme.BlueprintHeroDeep
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.BlueprintHeroSlate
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
    var showCategoryDialog by remember { mutableStateOf(false) }

    val hasActiveFilters = state.searchQuery.isNotBlank() ||
        state.selectedProjectId != null ||
        state.selectedCategoryId != null ||
        state.selectedStatus != null

    val selectedProjectName = remember(state.selectedProjectId, state.projects) {
        state.projects.firstOrNull { it.id == state.selectedProjectId }?.name
    }
    val selectedCategoryName = remember(state.selectedCategoryId, state.categories) {
        state.categories.firstOrNull { it.id == state.selectedCategoryId }?.name
    }
    val selectedStatusLabel = when (state.selectedStatus) {
        PaymentStatus.PAID -> stringResource(R.string.expense_status_paid)
        PaymentStatus.PARTIALLY_PAID -> stringResource(R.string.expense_status_partial)
        PaymentStatus.UNPAID -> stringResource(R.string.expense_status_unpaid)
        else -> null
    }

    var projectMenuExpanded by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var statusMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Modern Editorial Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.nav_expenses),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${state.expenses.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { showCategoryDialog = true }
                        .testTag("manage_categories_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Filled.Category,
                            contentDescription = stringResource(R.string.expense_category),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.expense_classification),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Button(
                    onClick = {
                        if (state.projects.isEmpty()) onCreateProject()
                        else onAddExpense(state.selectedProjectId)
                    },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("expenses_fab_add")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_add_expense),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Modern Pill Search Bar
        ModernSearchBar(
            query = state.searchQuery,
            onQueryChange = viewModel::updateSearchQuery,
            placeholder = stringResource(R.string.expenses_search_hint),
            modifier = Modifier.testTag("expenses_search_input")
        )

        // Ultra-Compact Modern Dropdown Filter Bar (Single Row)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Project Dropdown Filter
            Box(modifier = Modifier.weight(1f)) {
                CompactFilterDropdownTrigger(
                    label = selectedProjectName ?: stringResource(R.string.dashboard_quick_project),
                    isActive = state.selectedProjectId != null,
                    onClick = { projectMenuExpanded = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_filter_project_dropdown")
                )
                DropdownMenu(
                    expanded = projectMenuExpanded,
                    onDismissRequest = { projectMenuExpanded = false },
                    modifier = Modifier.heightIn(max = 320.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.projects_filter_all), fontWeight = if (state.selectedProjectId == null) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = if (state.selectedProjectId == null) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            viewModel.filterByProject(null)
                            projectMenuExpanded = false
                        }
                    )
                    state.projects.forEach { proj ->
                        val selected = state.selectedProjectId == proj.id
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = proj.name,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                viewModel.filterByProject(proj.id)
                                projectMenuExpanded = false
                            }
                        )
                    }
                }
            }

            // Category Dropdown Filter
            Box(modifier = Modifier.weight(1f)) {
                CompactFilterDropdownTrigger(
                    label = selectedCategoryName ?: "Category",
                    isActive = state.selectedCategoryId != null,
                    onClick = { categoryMenuExpanded = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_filter_category_dropdown")
                )
                DropdownMenu(
                    expanded = categoryMenuExpanded,
                    onDismissRequest = { categoryMenuExpanded = false },
                    modifier = Modifier.heightIn(max = 340.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("All Categories", fontWeight = if (state.selectedCategoryId == null) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = if (state.selectedCategoryId == null) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            viewModel.filterByCategory(null)
                            categoryMenuExpanded = false
                        }
                    )
                    state.categories.forEach { cat ->
                        val selected = state.selectedCategoryId == cat.id
                        DropdownMenuItem(
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(cat.colorHex))
                                )
                            },
                            text = {
                                Text(
                                    text = cat.name,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                viewModel.filterByCategory(cat.id)
                                categoryMenuExpanded = false
                            }
                        )
                    }
                }
            }

            // Status Dropdown Filter
            Box(modifier = Modifier.weight(0.9f)) {
                CompactFilterDropdownTrigger(
                    label = selectedStatusLabel ?: stringResource(R.string.expense_payment),
                    isActive = state.selectedStatus != null,
                    onClick = { statusMenuExpanded = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_filter_status_dropdown")
                )
                DropdownMenu(
                    expanded = statusMenuExpanded,
                    onDismissRequest = { statusMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.projects_filter_all), fontWeight = if (state.selectedStatus == null) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = if (state.selectedStatus == null) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            viewModel.filterByStatus(null)
                            statusMenuExpanded = false
                        }
                    )
                    PaymentStatus.all.forEach { status ->
                        val selected = state.selectedStatus == status
                        val statusLabel = when (status) {
                            PaymentStatus.PAID -> stringResource(R.string.expense_status_paid)
                            PaymentStatus.PARTIALLY_PAID -> stringResource(R.string.expense_status_partial)
                            else -> stringResource(R.string.expense_status_unpaid)
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = statusLabel,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                viewModel.filterByStatus(status)
                                statusMenuExpanded = false
                            }
                        )
                    }
                }
            }

            // Compact Inline Reset Button when any filter is active
            if (hasActiveFilters) {
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = viewModel::clearAllFilters)
                        .testTag("expense_filter_clear_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear filters",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 2026 Obsidian Mesh Ledger Summary Banner
        if (state.expenses.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BlueprintHeroDeep,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.22f), BlueprintHeroAccent.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))
                    )
                ),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(BlueprintHeroDeep, BlueprintHeroNavy, BlueprintHeroSlate.copy(alpha = 0.85f))
                            )
                        )
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(BlueprintHeroAccent.copy(alpha = 0.24f), Color.Transparent),
                                    center = Offset(size.width * 0.9f, size.height * 0.1f),
                                    radius = size.width * 0.45f
                                ),
                                radius = size.width * 0.45f,
                                center = Offset(size.width * 0.9f, size.height * 0.1f)
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.dashboard_total_expenses).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = Formatters.formatCurrency(state.totalFilteredAmount, state.primaryCurrency),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            stringResource(R.string.dashboard_unpaid_expenses).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = Formatters.formatCurrency(state.totalUnpaidFiltered, state.primaryCurrency),
                            style = NumericMediumStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (state.totalUnpaidFiltered > 0.0) Color(0xFFFCA5A5) else Color(0xFF6EE7B7),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                        state.projects.isEmpty() -> stringResource(R.string.empty_projects_title)
                        else -> stringResource(R.string.empty_expenses_title)
                    },
                    body = when {
                        state.projects.isEmpty() -> stringResource(R.string.empty_projects_body)
                        else -> stringResource(R.string.empty_expenses_body)
                    },
                    showIllustration = !hasActiveFilters,
                    actionLabel = when {
                        state.projects.isEmpty() -> stringResource(R.string.action_create_project)
                        hasActiveFilters -> stringResource(R.string.action_clear_search)
                        else -> stringResource(R.string.action_add_expense)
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
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.expenses, key = { it.expense.id }) { detail ->
                    ModernExpenseCard(
                        detail = detail,
                        currencyCode = state.primaryCurrency,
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
private fun CompactFilterDropdownTrigger(
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    }
    val contentColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Open $label filter",
                tint = contentColor.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ModernExpenseCard(
    detail: ExpenseWithDetails,
    currencyCode: String,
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
                    text = Formatters.formatCurrency(detail.expense.totalAmount, currencyCode),
                    style = NumericMediumStyle,
                    fontWeight = FontWeight.Bold
                )
                PaymentStatusBadge(status = detail.expense.paymentStatus)
                if (detail.expense.paymentStatus == PaymentStatus.PARTIALLY_PAID) {
                    Text(
                        text = "Due ${Formatters.formatCompactCurrency(detail.expense.unpaidAmount, currencyCode)}",
                        style = NumericSmallStyle,
                        color = semantic.unpaid
                    )
                }
            }
        }
    }
}
