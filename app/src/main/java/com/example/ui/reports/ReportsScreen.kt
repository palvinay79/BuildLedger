package com.example.ui.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ads.BuildLedgerNativeAdCard
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.domain.util.Formatters
import com.example.ui.components.BudgetProgressBar
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ModernPillChip
import com.example.ui.theme.BlueprintHeroAccent
import com.example.ui.theme.BlueprintHeroNavy
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    onExportReportPdf: (
        project: ProjectEntity?,
        periodLabel: String,
        expenses: List<ExpenseWithDetails>,
        currencyCode: String
    ) -> Unit,
    canRequestAds: Boolean = false
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Editorial Header
        item {
            Column {
                Text(
                    text = stringResource(R.string.nav_reports),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.action_pdf_report),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Report Type Selector Pills
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ReportType.entries) { type ->
                    val label = when (type) {
                        ReportType.DAILY -> stringResource(R.string.reports_period_daily)
                        ReportType.WEEKLY -> stringResource(R.string.reports_period_weekly)
                        ReportType.MONTHLY -> stringResource(R.string.reports_period_monthly)
                        else -> type.label
                    }
                    ModernPillChip(
                        label = label,
                        selected = state.selectedType == type,
                        onClick = { viewModel.selectReportType(type) },
                        modifier = Modifier.testTag("report_tab_${type.name.lowercase()}")
                    )
                }
            }
        }

        // Project Scope Pills
        if (state.projects.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ModernPillChip(
                            label = stringResource(R.string.projects_filter_all),
                            selected = state.selectedProjectId == null,
                            onClick = { viewModel.selectProject(null) }
                        )
                    }
                    items(state.projects, key = { it.id }) { proj ->
                        ModernPillChip(
                            label = proj.name,
                            selected = state.selectedProjectId == proj.id,
                            onClick = { viewModel.selectProject(proj.id) }
                        )
                    }
                }
            }
        }

        // Custom Date Range Pickers
        if (state.selectedType == ReportType.CUSTOM_RANGE) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DatePickerOutlinedField(
                        label = "From Date",
                        dateMillis = state.startDateMillis,
                        onDateSelected = viewModel::setStartDate,
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerOutlinedField(
                        label = "To Date",
                        dateMillis = state.endDateMillis,
                        onDateSelected = viewModel::setEndDate,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Obsidian Executive Summary + PDF CTA
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = BlueprintHeroNavy,
                shadowElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.dashboard_total_expenses).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Formatters.formatCompactCurrency(state.totalExpenditure, state.currencyCode),
                                style = NumericMediumStyle,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                stringResource(R.string.project_paid).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Formatters.formatCompactCurrency(state.totalPaid, state.currencyCode),
                                style = NumericMediumStyle,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF6EE7B7),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                stringResource(R.string.expense_status_unpaid).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Formatters.formatCompactCurrency(state.totalUnpaid, state.currencyCode),
                                style = NumericMediumStyle,
                                fontWeight = FontWeight.Bold,
                                color = if (state.totalUnpaid > 0) Color(0xFFFCA5A5) else Color(0xFF6EE7B7),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onExportReportPdf(
                                state.selectedProject,
                                state.periodLabel,
                                state.filteredExpenses,
                                state.currencyCode
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reports_export_pdf_button"),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlueprintHeroAccent,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_export_pdf),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Breakdown Rows
        if (state.rows.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Report Data Yet",
                    body = "Add projects and record expenses to unlock ${state.selectedType.label.lowercase()} analytics and multi-page PDF statements.",
                    showIllustration = false
                )
            }
        } else {
            items(state.rows) { row ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    shadowElevation = 1.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = row.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = Formatters.formatCurrency(row.amount, state.currencyCode),
                                    style = NumericMediumStyle,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (row.secondaryAmount != null && row.secondaryLabel != null) {
                                    Text(
                                        text = "${row.secondaryLabel}: ${Formatters.formatCompactCurrency(row.secondaryAmount, state.currencyCode)}",
                                        style = NumericSmallStyle,
                                        color = if (row.isWarning) semantic.unpaid else semantic.paid,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        BudgetProgressBar(
                            ratio = row.ratio,
                            isOverBudget = row.isWarning && state.selectedType == ReportType.BUDGET_ACTUAL
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.pdf_not_tax_invoice_notice),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (canRequestAds) {
            item(key = "reports_native_ad") {
                BuildLedgerNativeAdCard(
                    canRequestAds = true,
                    testTag = "reports_native_ad"
                )
            }
        }
    }
}
