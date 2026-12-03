package com.example.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectSummary
import com.example.data.repository.ConstructionRepository
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ProjectFilter(val label: String) {
    ACTIVE("Active"),
    ARCHIVED("Archived"),
    ALL("All")
}

data class ProjectsListUiState(
    val searchQuery: String = "",
    val filter: ProjectFilter = ProjectFilter.ACTIVE,
    val summaries: List<ProjectSummary> = emptyList(),
    val totalCount: Int = 0
)

data class ProjectDetailUiState(
    val project: ProjectEntity? = null,
    val expenses: List<ExpenseWithDetails> = emptyList(),
    val totalExpenses: Double = 0.0,
    val paidExpenses: Double = 0.0,
    val unpaidExpenses: Double = 0.0
) {
    val remainingBudget: Double
        get() = (project?.estimatedBudget ?: 0.0) - totalExpenses
    val utilizationRatio: Float
        get() = if ((project?.estimatedBudget ?: 0.0) > 0.0) {
            (totalExpenses / project!!.estimatedBudget).toFloat()
        } else 0f
    val isOverBudget: Boolean
        get() = (project?.estimatedBudget ?: 0.0) > 0.0 && totalExpenses > project!!.estimatedBudget
}

data class ProjectFormState(
    val id: Long = 0L,
    val syncId: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val projectType: String = Formatters.projectTypes.first(),
    val address: String = "",
    val clientName: String = "",
    val contactNumber: String = "",
    val startDateMillis: Long = System.currentTimeMillis(),
    val expectedCompletionDateMillis: Long = Formatters.defaultCompletionDate(),
    val estimatedBudgetText: String = "",
    val currencyCode: String = "USD",
    val description: String = "",
    val isArchived: Boolean = false,
    val nameError: String? = null,
    val budgetError: String? = null,
    val dateError: String? = null,
    val isSaving: Boolean = false
)

class ProjectsViewModel(
    private val repository: ConstructionRepository
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(ProjectFilter.ACTIVE)

    val listUiState: StateFlow<ProjectsListUiState> = combine(
        repository.observeProjectSummaries(),
        searchQueryFlow,
        filterFlow
    ) { allSummaries, query, filter ->
        val trimmed = query.trim().lowercase()
        val filtered = allSummaries.filter { summary ->
            val matchesFilter = when (filter) {
                ProjectFilter.ACTIVE -> !summary.project.isArchived
                ProjectFilter.ARCHIVED -> summary.project.isArchived
                ProjectFilter.ALL -> true
            }
            val matchesQuery = trimmed.isEmpty() ||
                summary.project.name.lowercase().contains(trimmed) ||
                summary.project.projectType.lowercase().contains(trimmed) ||
                summary.project.clientName.lowercase().contains(trimmed) ||
                summary.project.address.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
        ProjectsListUiState(
            searchQuery = query,
            filter = filter,
            summaries = filtered,
            totalCount = allSummaries.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProjectsListUiState()
    )

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun updateFilter(filter: ProjectFilter) {
        filterFlow.value = filter
    }

    fun observeProjectDetail(projectId: Long): StateFlow<ProjectDetailUiState> {
        return combine(
            repository.observeProjectById(projectId),
            repository.observeExpensesForProject(projectId)
        ) { project, expenses ->
            ProjectDetailUiState(
                project = project,
                expenses = expenses,
                totalExpenses = expenses.sumOf { it.expense.totalAmount },
                paidExpenses = expenses.sumOf { it.expense.paidAmount },
                unpaidExpenses = expenses.sumOf { it.expense.unpaidAmount }
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ProjectDetailUiState()
        )
    }

    suspend fun loadProjectForForm(projectId: Long?): ProjectFormState {
        if (projectId == null || projectId <= 0L) return ProjectFormState()
        val p = repository.getProjectById(projectId) ?: return ProjectFormState()
        return ProjectFormState(
            id = p.id,
            syncId = p.syncId,
            name = p.name,
            projectType = p.projectType,
            address = p.address,
            clientName = p.clientName,
            contactNumber = p.contactNumber,
            startDateMillis = p.startDateMillis,
            expectedCompletionDateMillis = p.expectedCompletionDateMillis,
            estimatedBudgetText = if (p.estimatedBudget > 0) p.estimatedBudget.toBigDecimal().stripTrailingZeros().toPlainString() else "",
            currencyCode = p.currencyCode,
            description = p.description,
            isArchived = p.isArchived
        )
    }

    fun saveProject(form: ProjectFormState, onSaved: (Long) -> Unit, onValidationError: (ProjectFormState) -> Unit) {
        if (form.isSaving) return
        val trimmedName = form.name.trim()
        val budget = form.estimatedBudgetText.trim().toDoubleOrNull()
        val nameErr = if (trimmedName.isEmpty()) "Project name is required." else null
        val budgetErr = when {
            form.estimatedBudgetText.isBlank() -> "Estimated budget is required."
            budget == null || budget <= 0.0 -> "Enter a valid budget greater than 0."
            else -> null
        }
        val dateErr = if (form.expectedCompletionDateMillis < form.startDateMillis) {
            "Expected completion date cannot be before start date."
        } else null

        if (nameErr != null || budgetErr != null || dateErr != null) {
            onValidationError(form.copy(nameError = nameErr, budgetError = budgetErr, dateError = dateErr))
            return
        }

        viewModelScope.launch {
            val existing = if (form.id > 0L) repository.getProjectById(form.id) else null
            val permanentSyncId = com.example.data.sync.FirestoreCloudSyncEngine.sanitizeId(
                existing?.syncId ?: form.syncId.ifBlank { java.util.UUID.randomUUID().toString() }
            )
            val entity = ProjectEntity(
                id = existing?.id ?: form.id,
                syncId = permanentSyncId,
                name = trimmedName,
                projectType = form.projectType,
                address = form.address.trim(),
                clientName = form.clientName.trim(),
                contactNumber = form.contactNumber.trim(),
                startDateMillis = form.startDateMillis,
                expectedCompletionDateMillis = form.expectedCompletionDateMillis,
                estimatedBudget = budget!!,
                currencyCode = form.currencyCode,
                description = form.description.trim(),
                isArchived = form.isArchived,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            val savedId = repository.saveProject(entity)
            onSaved(savedId)
        }
    }

    fun setArchived(projectId: Long, archived: Boolean) {
        viewModelScope.launch {
            repository.setProjectArchived(projectId, archived)
        }
    }

    fun deleteProject(projectId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            onDeleted()
        }
    }

    companion object {
        fun factory(repository: ConstructionRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ProjectsViewModel(repository) as T
                }
            }
    }
}
