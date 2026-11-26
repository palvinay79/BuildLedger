package com.example.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.data.repository.ConstructionRepository
import com.example.domain.util.Formatters
import com.example.ui.components.CategoryChartSlice
import com.example.ui.components.MonthlyChartPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar

data class DashboardUiState(
    val projects: List<ProjectEntity> = emptyList(),
    val selectedProjectId: Long? = null,
    val totalProjectsCount: Int = 0,
    val activeProjectsCount: Int = 0,
    val totalBudget: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val remainingBudget: Double = 0.0,
    val paidExpenses: Double = 0.0,
    val unpaidExpenses: Double = 0.0,
    val currencyCode: String = "USD",
    val hasMixedCurrencies: Boolean = false,
    val recentTransactions: List<ExpenseWithDetails> = emptyList(),
    val monthlyPoints: List<MonthlyChartPoint> = emptyList(),
    val categorySlices: List<CategoryChartSlice> = emptyList()
) {
    val utilizationRatio: Float
        get() = if (totalBudget > 0.0) (totalExpenses / totalBudget).toFloat() else 0f

    val isOverBudget: Boolean
        get() = totalBudget > 0.0 && totalExpenses > totalBudget
}

class DashboardViewModel(
    private val repository: ConstructionRepository,
    preferredCurrencyFlow: Flow<String>
) : ViewModel() {

    private val selectedProjectIdFlow = MutableStateFlow<Long?>(null)

    val uiState: StateFlow<DashboardUiState> = combine(
        repository.observeAllProjects(),
        repository.observeAllExpenses(),
        selectedProjectIdFlow,
        preferredCurrencyFlow
    ) { allProjects, allExpenses, selectedProjectId, preferredCurrency ->
        val activeProjects = allProjects.filter { !it.isArchived }
        val validSelectedId = selectedProjectId?.takeIf { id -> allProjects.any { it.id == id } }

        val scopedProjects = if (validSelectedId != null) {
            allProjects.filter { it.id == validSelectedId }
        } else {
            activeProjects.ifEmpty { allProjects }
        }

        val scopedProjectIds = scopedProjects.map { it.id }.toSet()
        val scopedExpenses = if (validSelectedId != null) {
            allExpenses.filter { it.expense.projectId == validSelectedId }
        } else {
            allExpenses.filter { it.expense.projectId in scopedProjectIds }
        }

        val currencies = scopedProjects.map { it.currencyCode }.distinct()
        val primaryCurrency = if (validSelectedId != null) {
            currencies.firstOrNull() ?: preferredCurrency
        } else {
            preferredCurrency.ifBlank { currencies.firstOrNull() ?: "USD" }
        }
        val mixedCurrencies = currencies.size > 1 && validSelectedId == null

        val totalBudget = scopedProjects.sumOf { it.estimatedBudget }
        val totalExpenses = scopedExpenses.sumOf { it.expense.totalAmount }
        val paidExpenses = scopedExpenses.sumOf { it.expense.paidAmount }
        val unpaidExpenses = scopedExpenses.sumOf { it.expense.unpaidAmount }

        val monthlyPoints = buildLastSixMonthsPoints(scopedExpenses)
        val categorySlices = scopedExpenses
            .groupBy { it.displayCategoryName }
            .map { (name, items) ->
                CategoryChartSlice(
                    categoryName = name,
                    amount = items.sumOf { it.expense.totalAmount },
                    colorHex = items.firstOrNull()?.displayCategoryColor ?: 0xFF607D8B,
                    count = items.size
                )
            }
            .sortedByDescending { it.amount }

        DashboardUiState(
            projects = allProjects,
            selectedProjectId = validSelectedId,
            totalProjectsCount = allProjects.size,
            activeProjectsCount = activeProjects.size,
            totalBudget = totalBudget,
            totalExpenses = totalExpenses,
            remainingBudget = totalBudget - totalExpenses,
            paidExpenses = paidExpenses,
            unpaidExpenses = unpaidExpenses,
            currencyCode = primaryCurrency,
            hasMixedCurrencies = mixedCurrencies,
            recentTransactions = scopedExpenses.take(6),
            monthlyPoints = monthlyPoints,
            categorySlices = categorySlices
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    fun selectProject(projectId: Long?) {
        selectedProjectIdFlow.value = projectId
    }

    private fun buildLastSixMonthsPoints(expenses: List<ExpenseWithDetails>): List<MonthlyChartPoint> {
        val grouped = expenses.groupBy { Formatters.monthSortKey(it.expense.expenseDateMillis) }
            .mapValues { (_, list) -> list.sumOf { it.expense.totalAmount } }

        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val result = mutableListOf<MonthlyChartPoint>()
        for (i in 5 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -i) }
            val key = Formatters.monthSortKey(c.timeInMillis)
            val label = Formatters.formatShortMonth(c.timeInMillis)
            result.add(
                MonthlyChartPoint(
                    monthKey = key,
                    label = label,
                    amount = grouped[key] ?: 0.0
                )
            )
        }
        return result
    }

    companion object {
        fun factory(
            repository: ConstructionRepository,
            preferredCurrencyFlow: Flow<String>
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return DashboardViewModel(repository, preferredCurrencyFlow) as T
                }
            }
    }
}
