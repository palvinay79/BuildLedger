package com.example.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.data.repository.ConstructionRepository
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar

enum class ReportType(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    CUSTOM_RANGE("Custom Range"),
    CATEGORY("By Category"),
    SUPPLIER("By Supplier"),
    PAID_UNPAID("Paid vs Unpaid"),
    BUDGET_ACTUAL("Budget vs Actual")
}

data class ReportBucketRow(
    val title: String,
    val subtitle: String,
    val amount: Double,
    val secondaryAmount: Double? = null,
    val secondaryLabel: String? = null,
    val ratio: Float = 0f,
    val isWarning: Boolean = false
)

data class ReportsUiState(
    val selectedType: ReportType = ReportType.MONTHLY,
    val projects: List<ProjectEntity> = emptyList(),
    val selectedProjectId: Long? = null,
    val startDateMillis: Long = defaultStartDate(),
    val endDateMillis: Long = System.currentTimeMillis(),
    val filteredExpenses: List<ExpenseWithDetails> = emptyList(),
    val currencyCode: String = "USD",
    val totalExpenditure: Double = 0.0,
    val totalPaid: Double = 0.0,
    val totalUnpaid: Double = 0.0,
    val rows: List<ReportBucketRow> = emptyList(),
    val periodLabel: String = "All Time"
) {
    val selectedProject: ProjectEntity?
        get() = selectedProjectId?.let { id -> projects.firstOrNull { it.id == id } }

    companion object {
        fun defaultStartDate(): Long = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -30)
        }.timeInMillis
    }
}

class ReportsViewModel(
    private val repository: ConstructionRepository,
    preferredCurrencyFlow: Flow<String> = flowOf("USD")
) : ViewModel() {

    private val reportTypeFlow = MutableStateFlow(ReportType.MONTHLY)
    private val selectedProjectFlow = MutableStateFlow<Long?>(null)
    private val startDateFlow = MutableStateFlow(ReportsUiState.defaultStartDate())
    private val endDateFlow = MutableStateFlow(System.currentTimeMillis())

    private data class ReportParams(
        val type: ReportType,
        val projectId: Long?,
        val startMillis: Long,
        val endMillis: Long
    )

    private val paramsFlow = combine(
        reportTypeFlow,
        selectedProjectFlow,
        startDateFlow,
        endDateFlow
    ) { t, p, s, e -> ReportParams(t, p, s, e) }

    val uiState: StateFlow<ReportsUiState> = combine(
        repository.observeAllProjects(),
        repository.observeAllExpenses(),
        paramsFlow,
        preferredCurrencyFlow
    ) { allProjects, allExpenses, params, preferredCurrency ->
        val scopedByProject = if (params.projectId != null) {
            allExpenses.filter { it.expense.projectId == params.projectId }
        } else {
            allExpenses
        }

        val filtered = if (params.type == ReportType.CUSTOM_RANGE) {
            val minT = Formatters.startOfDay(minOf(params.startMillis, params.endMillis))
            val maxT = Formatters.endOfDay(maxOf(params.startMillis, params.endMillis))
            scopedByProject.filter { it.expense.expenseDateMillis in minT..maxT }
        } else {
            scopedByProject
        }

        val selectedProject = params.projectId?.let { id -> allProjects.firstOrNull { it.id == id } }
        val currency = preferredCurrency.trim().uppercase().ifBlank { "USD" }

        val totalSpend = filtered.sumOf { it.expense.totalAmount }
        val totalPaid = filtered.sumOf { it.expense.paidAmount }
        val totalUnpaid = filtered.sumOf { it.expense.unpaidAmount }

        val periodLabel = when (params.type) {
            ReportType.CUSTOM_RANGE -> "${Formatters.formatDate(minOf(params.startMillis, params.endMillis))} - ${Formatters.formatDate(maxOf(params.startMillis, params.endMillis))}"
            else -> "${params.type.label} Report"
        }

        val rows = buildReportRows(
            type = params.type,
            projects = if (selectedProject != null) listOf(selectedProject) else allProjects,
            expenses = filtered,
            totalSpend = totalSpend,
            currencyCode = currency
        )

        ReportsUiState(
            selectedType = params.type,
            projects = allProjects,
            selectedProjectId = params.projectId,
            startDateMillis = params.startMillis,
            endDateMillis = params.endMillis,
            filteredExpenses = filtered,
            currencyCode = currency,
            totalExpenditure = totalSpend,
            totalPaid = totalPaid,
            totalUnpaid = totalUnpaid,
            rows = rows,
            periodLabel = periodLabel
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReportsUiState()
    )

    fun selectReportType(type: ReportType) {
        reportTypeFlow.value = type
    }

    fun selectProject(projectId: Long?) {
        selectedProjectFlow.value = projectId
    }

    fun setStartDate(millis: Long) {
        startDateFlow.value = millis
    }

    fun setEndDate(millis: Long) {
        endDateFlow.value = millis
    }

    private fun buildReportRows(
        type: ReportType,
        projects: List<ProjectEntity>,
        expenses: List<ExpenseWithDetails>,
        totalSpend: Double,
        currencyCode: String
    ): List<ReportBucketRow> {
        val safeTotal = totalSpend.coerceAtLeast(1.0)
        return when (type) {
            ReportType.DAILY -> {
                expenses.groupBy { Formatters.daySortKey(it.expense.expenseDateMillis) }
                    .toSortedMap(compareByDescending { it })
                    .map { (_, list) ->
                        val sum = list.sumOf { it.expense.totalAmount }
                        val unpaid = list.sumOf { it.expense.unpaidAmount }
                        ReportBucketRow(
                            title = Formatters.formatDate(list.first().expense.expenseDateMillis),
                            subtitle = "${list.size} transaction${if (list.size == 1) "" else "s"}",
                            amount = sum,
                            secondaryAmount = unpaid,
                            secondaryLabel = "Unpaid",
                            ratio = (sum / safeTotal).toFloat()
                        )
                    }
            }

            ReportType.WEEKLY -> {
                expenses.groupBy { Formatters.weekBucketLabel(it.expense.expenseDateMillis) }
                    .entries
                    .sortedByDescending { it.key.first }
                    .map { (keyPair, list) ->
                        val sum = list.sumOf { it.expense.totalAmount }
                        val unpaid = list.sumOf { it.expense.unpaidAmount }
                        ReportBucketRow(
                            title = "Week of ${keyPair.second}",
                            subtitle = "${list.size} transaction${if (list.size == 1) "" else "s"}",
                            amount = sum,
                            secondaryAmount = unpaid,
                            secondaryLabel = "Unpaid",
                            ratio = (sum / safeTotal).toFloat()
                        )
                    }
            }

            ReportType.MONTHLY -> {
                expenses.groupBy { Formatters.monthSortKey(it.expense.expenseDateMillis) }
                    .toSortedMap(compareByDescending { it })
                    .map { (_, list) ->
                        val sum = list.sumOf { it.expense.totalAmount }
                        val unpaid = list.sumOf { it.expense.unpaidAmount }
                        ReportBucketRow(
                            title = Formatters.formatMonthLabel(list.first().expense.expenseDateMillis),
                            subtitle = "${list.size} transaction${if (list.size == 1) "" else "s"}",
                            amount = sum,
                            secondaryAmount = unpaid,
                            secondaryLabel = "Unpaid",
                            ratio = (sum / safeTotal).toFloat()
                        )
                    }
            }

            ReportType.CUSTOM_RANGE -> {
                expenses.map { detail ->
                    ReportBucketRow(
                        title = detail.expense.title,
                        subtitle = "${Formatters.formatDate(detail.expense.expenseDateMillis)} · ${detail.displayCategoryName}",
                        amount = detail.expense.totalAmount,
                        secondaryAmount = detail.expense.unpaidAmount,
                        secondaryLabel = PaymentStatus.label(detail.expense.paymentStatus),
                        ratio = (detail.expense.totalAmount / safeTotal).toFloat(),
                        isWarning = detail.expense.unpaidAmount > 0.0
                    )
                }
            }

            ReportType.CATEGORY -> {
                expenses.groupBy { it.displayCategoryName }
                    .map { (cat, list) ->
                        val sum = list.sumOf { it.expense.totalAmount }
                        val pct = if (totalSpend > 0) (sum / totalSpend) * 100.0 else 0.0
                        ReportBucketRow(
                            title = cat,
                            subtitle = "${list.size} entr${if (list.size == 1) "y" else "ies"} · ${String.format("%.1f%%", pct)} of total",
                            amount = sum,
                            ratio = (sum / safeTotal).toFloat()
                        )
                    }
                    .sortedByDescending { it.amount }
            }

            ReportType.SUPPLIER -> {
                expenses.groupBy { it.expense.supplierName.ifBlank { "Direct / Unspecified Supplier" } }
                    .map { (supplier, list) ->
                        val sum = list.sumOf { it.expense.totalAmount }
                        val unpaid = list.sumOf { it.expense.unpaidAmount }
                        ReportBucketRow(
                            title = supplier,
                            subtitle = "${list.size} bill${if (list.size == 1) "" else "s"}",
                            amount = sum,
                            secondaryAmount = unpaid,
                            secondaryLabel = "Balance Due",
                            ratio = (sum / safeTotal).toFloat(),
                            isWarning = unpaid > 0.0
                        )
                    }
                    .sortedByDescending { it.amount }
            }

            ReportType.PAID_UNPAID -> {
                PaymentStatus.all.map { status ->
                    val list = expenses.filter { it.expense.paymentStatus == status }
                    val sum = list.sumOf { it.expense.totalAmount }
                    val due = list.sumOf { it.expense.unpaidAmount }
                    ReportBucketRow(
                        title = PaymentStatus.label(status),
                        subtitle = "${list.size} transaction${if (list.size == 1) "" else "s"}",
                        amount = sum,
                        secondaryAmount = due,
                        secondaryLabel = "Unpaid Portion",
                        ratio = (sum / safeTotal).toFloat(),
                        isWarning = status != PaymentStatus.PAID && due > 0.0
                    )
                }
            }

            ReportType.BUDGET_ACTUAL -> {
                val byProject = expenses.groupBy { it.expense.projectId }
                projects.map { proj ->
                    val actual = byProject[proj.id].orEmpty().sumOf { it.expense.totalAmount }
                    val remaining = proj.estimatedBudget - actual
                    val ratio = if (proj.estimatedBudget > 0.0) (actual / proj.estimatedBudget).toFloat() else 0f
                    ReportBucketRow(
                        title = proj.name,
                        subtitle = "Budget: ${Formatters.formatCurrency(proj.estimatedBudget, currencyCode)} · ${String.format("%.1f%%", ratio * 100f)} used",
                        amount = actual,
                        secondaryAmount = remaining,
                        secondaryLabel = if (remaining >= 0) "Remaining" else "Over Budget",
                        ratio = ratio,
                        isWarning = remaining < 0.0
                    )
                }
            }
        }
    }

    companion object {
        fun factory(
            repository: ConstructionRepository,
            preferredCurrencyFlow: Flow<String> = flowOf("USD")
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ReportsViewModel(repository, preferredCurrencyFlow) as T
                }
            }
    }
}
