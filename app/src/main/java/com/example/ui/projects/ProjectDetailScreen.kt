package com.example.ui.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.domain.util.Formatters
import com.example.ui.components.BudgetProgressBar
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernSegmentedControl
import com.example.ui.components.PaymentStatusBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.NumericMediumStyle

private enum class ProjectDetailTab(val label: String) {
    OVERVIEW("Overview"),
    MATERIALS("Materials"),
    LABOUR("Labour")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    projectId: Long,
    activeCurrencyCode: String = "USD",
    viewModel: ProjectsViewModel,
    siteManagementViewModel: SiteManagementViewModel,
    initialTab: String = "OVERVIEW",
    onNavigateBack: () -> Unit,
    onEditProject: (Long) -> Unit,
    onAddExpense: (Long) -> Unit,
    onOpenExpenseDetail: (Long) -> Unit,
    onGenerateProjectReportPdf: (ProjectEntity, List<ExpenseWithDetails>) -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val unifiedCurrencyCode = activeCurrencyCode.trim().uppercase().ifBlank { "USD" }
    val detailFlow = remember(projectId) { viewModel.observeProjectDetail(projectId) }
    val state by detailFlow.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current
    var showDeleteDialog by remember { mutableStateOf(false) }
    var activeTab by remember(projectId, initialTab) {
        mutableStateOf(
            when (initialTab.uppercase()) {
                "MATERIALS" -> ProjectDetailTab.MATERIALS
                "LABOUR" -> ProjectDetailTab.LABOUR
                else -> ProjectDetailTab.OVERVIEW
            }
        )
    }

    val project = state.project

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = project?.name ?: stringResource(R.string.project_details_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                    if (project != null) {
                        IconButton(onClick = { onEditProject(project.id) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { viewModel.setArchived(project.id, !project.isArchived) }) {
                            Icon(
                                if (project.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                contentDescription = if (project.isArchived) {
                                    stringResource(R.string.action_unarchive)
                                } else {
                                    stringResource(R.string.action_archive)
                                }
                            )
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
        if (project == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.project_not_found), style = MaterialTheme.typography.titleMedium)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val overviewTabLabel = stringResource(R.string.project_tab_overview)
            val materialsTabLabel = stringResource(R.string.project_tab_materials)
            val labourTabLabel = stringResource(R.string.project_tab_labour)
            ModernSegmentedControl(
                items = ProjectDetailTab.entries,
                selectedItem = activeTab,
                itemLabel = {
                    when (it) {
                        ProjectDetailTab.OVERVIEW -> overviewTabLabel
                        ProjectDetailTab.MATERIALS -> materialsTabLabel
                        ProjectDetailTab.LABOUR -> labourTabLabel
                    }
                },
                onItemSelected = { activeTab = it },
                itemTestTag = { "project_tab_${it.name.lowercase()}" },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            when (activeTab) {
                ProjectDetailTab.MATERIALS -> {
                    ProjectMaterialsTab(
                        projectId = project.id,
                        currencyCode = unifiedCurrencyCode,
                        viewModel = siteManagementViewModel,
                        onNotify = onShowMessage
                    )
                }
                ProjectDetailTab.LABOUR -> {
                    ProjectLabourTab(
                        projectId = project.id,
                        currencyCode = unifiedCurrencyCode,
                        viewModel = siteManagementViewModel
                    )
                }
                ProjectDetailTab.OVERVIEW -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Financial Budget Overview Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.extraSmall,
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Text(
                                    text = project.projectType,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = stringResource(R.string.project_utilized_pct, (state.utilizationRatio * 100f).toInt().coerceAtLeast(0)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.isOverBudget) semantic.unpaid else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Column {
                            Text(
                                text = stringResource(R.string.project_total_expenditure),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = Formatters.formatCurrency(state.totalExpenses, unifiedCurrencyCode),
                                style = NumericDisplayStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        BudgetProgressBar(
                            ratio = state.utilizationRatio,
                            isOverBudget = state.isOverBudget
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricMini(
                                label = stringResource(R.string.project_budget),
                                value = Formatters.formatCurrency(project.estimatedBudget, unifiedCurrencyCode),
                                modifier = Modifier.weight(1f)
                            )
                            MetricMini(
                                label = if (state.remainingBudget >= 0) {
                                    stringResource(R.string.dashboard_remaining)
                                } else {
                                    stringResource(R.string.dashboard_over_budget)
                                },
                                value = Formatters.formatCurrency(state.remainingBudget, unifiedCurrencyCode),
                                highlightColor = if (state.isOverBudget) semantic.unpaid else semantic.paid,
                                alignEnd = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricMini(
                                label = stringResource(R.string.project_paid),
                                value = Formatters.formatCurrency(state.paidExpenses, unifiedCurrencyCode),
                                highlightColor = semantic.paid,
                                modifier = Modifier.weight(1f)
                            )
                            MetricMini(
                                label = stringResource(R.string.dashboard_unpaid_expenses),
                                value = Formatters.formatCurrency(state.unpaidExpenses, unifiedCurrencyCode),
                                highlightColor = semantic.unpaid,
                                alignEnd = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Primary Actions Row: Add Expense & Export PDF Report
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onAddExpense(project.id) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("project_detail_add_expense"),
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.action_add_expense),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { onGenerateProjectReportPdf(project, state.expenses) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("project_detail_export_pdf"),
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.action_pdf_report),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Project Specifications Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val notSpec = stringResource(R.string.project_not_specified)
                        Text(stringResource(R.string.project_site_owner_details), style = MaterialTheme.typography.titleMedium)
                        InfoLine(Icons.Filled.Person, stringResource(R.string.project_owner), project.clientName.ifBlank { notSpec })
                        InfoLine(Icons.Filled.Phone, stringResource(R.string.project_contact), project.contactNumber.ifBlank { notSpec })
                        InfoLine(Icons.Filled.LocationOn, stringResource(R.string.project_address), project.address.ifBlank { notSpec })
                        InfoLine(
                            Icons.Filled.CalendarMonth,
                            stringResource(R.string.project_schedule),
                            "${Formatters.formatDate(project.startDateMillis)}  →  ${Formatters.formatDate(project.expectedCompletionDateMillis)}"
                        )
                        if (project.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = project.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Linked Expenses Header
            item {
                SectionHeader(title = stringResource(R.string.project_expenses_count, state.expenses.size))
            }

            if (state.expenses.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = stringResource(R.string.project_no_expenses_title),
                        body = stringResource(R.string.project_no_expenses_body),
                        showIllustration = false,
                        actionLabel = stringResource(R.string.project_add_first_expense),
                        onAction = { onAddExpense(project.id) }
                    )
                }
            } else {
                items(state.expenses, key = { it.expense.id }) { detail ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenExpenseDetail(detail.expense.id) },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = detail.expense.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOf(
                                        detail.displayCategoryName,
                                        detail.expense.supplierName.ifBlank { null },
                                        Formatters.formatDate(detail.expense.expenseDateMillis)
                                    ).filterNotNull().joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = Formatters.formatCurrency(detail.expense.totalAmount, unifiedCurrencyCode),
                                    style = NumericMediumStyle
                                )
                                PaymentStatusBadge(status = detail.expense.paymentStatus)
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    if (showDeleteDialog && project != null) {
        ConfirmActionDialog(
            title = stringResource(R.string.project_delete_title),
            message = stringResource(R.string.project_delete_msg, project.name),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            onConfirm = {
                showDeleteDialog = false
                viewModel.deleteProject(project.id) { onNavigateBack() }
            },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

@Composable
private fun MetricMini(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlightColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    alignEnd: Boolean = false
) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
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
            color = highlightColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InfoLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
