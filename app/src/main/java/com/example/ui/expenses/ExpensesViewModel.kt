package com.example.ui.expenses

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.PaymentStatus
import com.example.data.local.ProjectEntity
import com.example.data.local.SupplierEntity
import com.example.data.repository.ConstructionRepository
import com.example.domain.ai.ReceiptScannerService
import com.example.domain.ai.ScannedReceiptResult
import com.example.domain.calculator.ExpenseCalculationBreakdown
import com.example.domain.calculator.ExpenseCalculator
import com.example.domain.calculator.ExpenseLineDraft
import com.example.domain.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface ReceiptScanUiState {
    data object Idle : ReceiptScanUiState
    data class Scanning(val imagePath: String) : ReceiptScanUiState
    data class ReviewReady(val result: ScannedReceiptResult) : ReceiptScanUiState
    data class Error(val imagePath: String, val message: String) : ReceiptScanUiState
}

data class ExpensePrefillDraft(
    val categoryName: String,
    val itemName: String,
    val description: String,
    val quantity: Double,
    val unit: String,
    val ratePerUnit: Double
)

data class ExpensesListUiState(
    val searchQuery: String = "",
    val selectedProjectId: Long? = null,
    val selectedCategoryId: Long? = null,
    val selectedStatus: String? = null,
    val projects: List<ProjectEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val expenses: List<ExpenseWithDetails> = emptyList(),
    val totalFilteredAmount: Double = 0.0,
    val totalUnpaidFiltered: Double = 0.0,
    val primaryCurrency: String = "USD"
)

data class ExpenseFormState(
    val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val projectId: Long? = null,
    val categoryId: Long? = null,
    val categoryName: String = "",
    val expenseDateMillis: Long = System.currentTimeMillis(),
    val referenceNumber: String = "",
    val description: String = "",
    val items: List<ExpenseLineDraft> = listOf(ExpenseLineDraft(id = UUID.randomUUID().toString())),
    val discountText: String = "",
    val taxPercentageText: String = "",
    val transportText: String = "",
    val supplierName: String = "",
    val supplierContact: String = "",
    val paymentMethod: String = Formatters.paymentMethods.first(),
    val paymentStatus: String = PaymentStatus.PAID,
    val paidAmountText: String = "",
    val notes: String = "",
    val receiptImagePath: String? = null,
    val projectError: String? = null,
    val categoryError: String? = null,
    val itemsError: String? = null,
    val paymentError: String? = null
) {
    val breakdown: ExpenseCalculationBreakdown
        get() = ExpenseCalculator.calculate(
            lineTotals = items.map { it.lineTotal },
            discount = discountText.toDoubleOrNull() ?: 0.0,
            taxPercentage = taxPercentageText.toDoubleOrNull() ?: 0.0,
            transportationCharges = transportText.toDoubleOrNull() ?: 0.0,
            paymentStatus = paymentStatus,
            partialPaidInput = paidAmountText.toDoubleOrNull() ?: 0.0
        )
}

class ExpensesViewModel(
    private val repository: ConstructionRepository,
    private val receiptScannerService: ReceiptScannerService = ReceiptScannerService(),
    preferredCurrencyFlow: Flow<String> = flowOf("USD")
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val selectedProjectFilter = MutableStateFlow<Long?>(null)
    private val selectedCategoryFilter = MutableStateFlow<Long?>(null)
    private val selectedStatusFilter = MutableStateFlow<String?>(null)

    private val _receiptScanState = MutableStateFlow<ReceiptScanUiState>(ReceiptScanUiState.Idle)
    val receiptScanState: StateFlow<ReceiptScanUiState> = _receiptScanState.asStateFlow()
    private var activeScanJob: Job? = null

    private var pendingPrefill: ExpensePrefillDraft? = null

    val projects: StateFlow<List<ProjectEntity>> = repository.observeAllProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repository.observeAllCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<SupplierEntity>> = repository.observeAllSuppliers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private data class FilterTuple(
        val query: String,
        val projectId: Long?,
        val categoryId: Long?,
        val status: String?
    )

    private val filtersFlow = combine(
        searchQueryFlow,
        selectedProjectFilter,
        selectedCategoryFilter,
        selectedStatusFilter
    ) { q, p, c, s -> FilterTuple(q, p, c, s) }

    val listUiState: StateFlow<ExpensesListUiState> = combine(
        repository.observeAllExpenses(),
        repository.observeAllProjects(),
        repository.observeAllCategories(),
        filtersFlow,
        preferredCurrencyFlow
    ) { allExpenses, allProjects, allCategories, filters, preferredCurrency ->
        val q = filters.query.trim().lowercase()
        val filtered = allExpenses.filter { detail ->
            val matchProject = filters.projectId == null || detail.expense.projectId == filters.projectId
            val matchCategory = filters.categoryId == null || detail.expense.categoryId == filters.categoryId
            val matchStatus = filters.status == null || detail.expense.paymentStatus == filters.status
            val matchQuery = q.isEmpty() ||
                detail.expense.title.lowercase().contains(q) ||
                detail.expense.supplierName.lowercase().contains(q) ||
                detail.expense.referenceNumber.lowercase().contains(q) ||
                detail.expense.notes.lowercase().contains(q) ||
                detail.displayCategoryName.lowercase().contains(q) ||
                detail.items.any { it.itemName.lowercase().contains(q) }
            matchProject && matchCategory && matchStatus && matchQuery
        }

        val activeCurrency = preferredCurrency.trim().uppercase().ifBlank { "USD" }

        ExpensesListUiState(
            searchQuery = filters.query,
            selectedProjectId = filters.projectId,
            selectedCategoryId = filters.categoryId,
            selectedStatus = filters.status,
            projects = allProjects,
            categories = allCategories,
            expenses = filtered,
            totalFilteredAmount = filtered.sumOf { it.expense.totalAmount },
            totalUnpaidFiltered = filtered.sumOf { it.expense.unpaidAmount },
            primaryCurrency = activeCurrency
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ExpensesListUiState()
    )

    fun setPrefillFromCalculator(draft: ExpensePrefillDraft) {
        pendingPrefill = draft
    }

    fun scanReceiptImage(
        imagePath: String,
        availableCategories: List<CategoryEntity>
    ) {
        activeScanJob?.cancel()
        activeScanJob = viewModelScope.launch {
            _receiptScanState.value = ReceiptScanUiState.Scanning(imagePath)
            try {
                val scanned = receiptScannerService.scanReceipt(
                    imagePath = imagePath,
                    availableCategories = availableCategories.map { it.name }
                )
                _receiptScanState.value = ReceiptScanUiState.ReviewReady(scanned)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ExpensesViewModel", "AI receipt scan failed", e)
                _receiptScanState.value = ReceiptScanUiState.Error(
                    imagePath = imagePath,
                    message = e.localizedMessage ?: "Failed to read the receipt. Please try again with a clearer photo."
                )
            }
        }
    }

    fun clearReceiptScan() {
        activeScanJob?.cancel()
        activeScanJob = null
        _receiptScanState.value = ReceiptScanUiState.Idle
    }

    fun applyScannedReceiptToForm(
        currentForm: ExpenseFormState,
        reviewed: ScannedReceiptResult,
        availableCategories: List<CategoryEntity>
    ): ExpenseFormState {
        val includedItems = reviewed.items.filter { it.included && it.materialName.isNotBlank() }
        val mappedDrafts = if (includedItems.isNotEmpty()) {
            includedItems.map { item ->
                ExpenseLineDraft(
                    id = UUID.randomUUID().toString(),
                    itemName = item.materialName.trim(),
                    description = item.description.trim(),
                    quantityText = stripZeros(item.quantity.coerceAtLeast(0.001)),
                    unit = item.unit,
                    rateText = if (item.rate > 0.0) stripZeros(item.rate) else ""
                )
            }
        } else {
            currentForm.items
        }

        val matchedCategory = availableCategories.firstOrNull {
            it.name.equals(reviewed.suggestedCategory.trim(), ignoreCase = true)
        } ?: availableCategories.firstOrNull { cat ->
            reviewed.suggestedCategory.isNotBlank() &&
                (cat.name.contains(reviewed.suggestedCategory.trim(), ignoreCase = true) ||
                    reviewed.suggestedCategory.trim().contains(cat.name, ignoreCase = true))
        }

        val combinedNotes = buildString {
            if (reviewed.notes.isNotBlank()) append(reviewed.notes.trim())
            if (currentForm.notes.isNotBlank() && !currentForm.notes.contains(reviewed.notes.trim())) {
                if (isNotEmpty()) append("\n")
                append(currentForm.notes.trim())
            }
        }

        return currentForm.copy(
            categoryId = matchedCategory?.id ?: currentForm.categoryId,
            categoryName = matchedCategory?.name ?: currentForm.categoryName,
            categoryError = if (matchedCategory != null) null else currentForm.categoryError,
            expenseDateMillis = reviewed.billDateMillis ?: currentForm.expenseDateMillis,
            referenceNumber = reviewed.billNumber.ifBlank { currentForm.referenceNumber },
            supplierName = reviewed.supplierName.ifBlank { currentForm.supplierName },
            supplierContact = reviewed.supplierContact.ifBlank { currentForm.supplierContact },
            items = mappedDrafts,
            itemsError = null,
            discountText = if (reviewed.discountAmount > 0.0) stripZeros(reviewed.discountAmount) else "",
            taxPercentageText = if (reviewed.taxPercentage > 0.0) stripZeros(reviewed.taxPercentage) else "",
            transportText = if (reviewed.transportationCharges > 0.0) stripZeros(reviewed.transportationCharges) else "",
            notes = combinedNotes,
            receiptImagePath = reviewed.imagePath
        )
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun filterByProject(projectId: Long?) {
        selectedProjectFilter.value = projectId
    }

    fun filterByCategory(categoryId: Long?) {
        selectedCategoryFilter.value = categoryId
    }

    fun filterByStatus(status: String?) {
        selectedStatusFilter.value = status
    }

    fun clearAllFilters() {
        searchQueryFlow.value = ""
        selectedProjectFilter.value = null
        selectedCategoryFilter.value = null
        selectedStatusFilter.value = null
    }

    fun observeExpenseDetail(expenseId: Long): StateFlow<ExpenseWithDetails?> {
        return repository.observeExpenseById(expenseId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    suspend fun loadFormState(
        expenseId: Long?,
        preselectedProjectId: Long?,
        availableProjects: List<ProjectEntity>,
        availableCategories: List<CategoryEntity>
    ): ExpenseFormState {
        if (expenseId != null && expenseId > 0L) {
            val detail = repository.getExpenseById(expenseId)
            if (detail != null) {
                val e = detail.expense
                val drafts = if (detail.items.isNotEmpty()) {
                    detail.items.map { item ->
                        ExpenseLineDraft(
                            id = UUID.randomUUID().toString(),
                            itemName = item.itemName,
                            description = item.description,
                            quantityText = stripZeros(item.quantity),
                            unit = item.unit,
                            rateText = stripZeros(item.ratePerUnit)
                        )
                    }
                } else {
                    listOf(
                        ExpenseLineDraft(
                            id = UUID.randomUUID().toString(),
                            itemName = e.title,
                            description = e.description,
                            quantityText = "1",
                            unit = "Lump Sum",
                            rateText = stripZeros(e.subtotal)
                        )
                    )
                }
                return ExpenseFormState(
                    id = e.id,
                    syncId = e.syncId,
                    projectId = e.projectId,
                    categoryId = e.categoryId,
                    categoryName = detail.displayCategoryName,
                    expenseDateMillis = e.expenseDateMillis,
                    referenceNumber = e.referenceNumber,
                    description = e.description,
                    items = drafts,
                    discountText = if (e.discount > 0) stripZeros(e.discount) else "",
                    taxPercentageText = if (e.taxPercentage > 0) stripZeros(e.taxPercentage) else "",
                    transportText = if (e.transportationCharges > 0) stripZeros(e.transportationCharges) else "",
                    supplierName = e.supplierName,
                    supplierContact = e.supplierContact,
                    paymentMethod = e.paymentMethod,
                    paymentStatus = e.paymentStatus,
                    paidAmountText = if (e.paymentStatus == PaymentStatus.PARTIALLY_PAID) stripZeros(e.paidAmount) else "",
                    notes = e.notes,
                    receiptImagePath = e.receiptImagePath
                )
            }
        }

        val defaultProjectId = preselectedProjectId?.takeIf { it > 0L }
            ?: availableProjects.firstOrNull { !it.isArchived }?.id
            ?: availableProjects.firstOrNull()?.id

        val prefill = pendingPrefill
        pendingPrefill = null

        val matchedCategory = if (prefill != null) {
            availableCategories.firstOrNull {
                it.name.equals(prefill.categoryName, ignoreCase = true)
            } ?: availableCategories.firstOrNull()
        } else {
            availableCategories.firstOrNull()
        }

        val initialItems = if (prefill != null) {
            listOf(
                ExpenseLineDraft(
                    id = UUID.randomUUID().toString(),
                    itemName = prefill.itemName,
                    description = prefill.description,
                    quantityText = stripZeros(prefill.quantity),
                    unit = prefill.unit,
                    rateText = if (prefill.ratePerUnit > 0) stripZeros(prefill.ratePerUnit) else ""
                )
            )
        } else {
            listOf(ExpenseLineDraft(id = UUID.randomUUID().toString()))
        }

        return ExpenseFormState(
            projectId = defaultProjectId,
            categoryId = matchedCategory?.id,
            categoryName = matchedCategory?.name ?: "",
            items = initialItems,
            notes = if (prefill != null) "Created from Construction Cost Estimator" else ""
        )
    }

    fun saveExpense(
        form: ExpenseFormState,
        onSaved: (Long) -> Unit,
        onValidationError: (ExpenseFormState) -> Unit
    ) {
        val projectErr = if (form.projectId == null || form.projectId <= 0L) {
            "Please select a construction project."
        } else null

        val catErr = if (form.categoryName.isBlank()) {
            "Please select an expense category."
        } else null

        val validItems = form.items.filter { it.itemName.trim().isNotEmpty() }
        val itemsErr = when {
            validItems.isEmpty() -> "Add at least one item with a valid name."
            validItems.any { it.quantity <= 0.0 } -> "Every item must have a quantity greater than 0."
            validItems.any { it.rate < 0.0 } -> "Rate per unit cannot be negative."
            else -> null
        }

        val breakdown = form.breakdown
        val paymentErr = if (form.paymentStatus == PaymentStatus.PARTIALLY_PAID) {
            val entered = form.paidAmountText.toDoubleOrNull()
            when {
                entered == null || entered <= 0.0 -> "Enter the paid amount (> 0) for partially paid status."
                entered >= breakdown.grandTotal && breakdown.grandTotal > 0.0 ->
                    "Paid amount equals or exceeds total. Select Paid status instead."
                else -> null
            }
        } else null

        if (projectErr != null || catErr != null || itemsErr != null || paymentErr != null) {
            onValidationError(
                form.copy(
                    projectError = projectErr,
                    categoryError = catErr,
                    itemsError = itemsErr,
                    paymentError = paymentErr
                )
            )
            return
        }

        viewModelScope.launch {
            val existing = if (form.id > 0L) repository.getExpenseById(form.id)?.expense else null
            val permanentSyncId = com.example.data.sync.FirestoreCloudSyncEngine.sanitizeId(
                existing?.syncId ?: form.syncId.ifBlank { UUID.randomUUID().toString() }
            )
            val primaryTitle = if (validItems.size == 1) {
                validItems.first().itemName.trim()
            } else {
                "${validItems.first().itemName.trim()} & ${validItems.size - 1} more"
            }

            val expenseEntity = ExpenseEntity(
                id = existing?.id ?: form.id,
                syncId = permanentSyncId,
                projectId = form.projectId!!,
                categoryId = form.categoryId,
                categoryNameSnapshot = form.categoryName.trim(),
                supplierId = existing?.supplierId,
                supplierName = form.supplierName.trim(),
                supplierContact = form.supplierContact.trim(),
                referenceNumber = form.referenceNumber.trim(),
                expenseDateMillis = form.expenseDateMillis,
                title = primaryTitle,
                description = form.description.trim(),
                subtotal = breakdown.subtotal,
                discount = breakdown.discount,
                taxPercentage = breakdown.taxPercentage,
                taxAmount = breakdown.taxAmount,
                transportationCharges = breakdown.transportationCharges,
                totalAmount = breakdown.grandTotal,
                paidAmount = breakdown.paidAmount,
                paymentMethod = form.paymentMethod,
                paymentStatus = form.paymentStatus,
                notes = form.notes.trim(),
                receiptImagePath = form.receiptImagePath,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )

            val itemEntities = validItems.map { draft ->
                ExpenseItemEntity(
                    itemName = draft.itemName.trim(),
                    description = draft.description.trim(),
                    quantity = draft.quantity,
                    unit = draft.unit,
                    ratePerUnit = draft.rate,
                    lineTotal = draft.lineTotal
                )
            }

            val savedId = repository.saveExpense(expenseEntity, itemEntities)
            onSaved(savedId)
        }
    }

    fun deleteExpense(expenseId: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteExpense(expenseId)
            onDeleted()
        }
    }

    fun addCustomCategory(
        name: String,
        colorHex: Long,
        onResult: (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.addCustomCategory(name, colorHex)
            onResult(res)
        }
    }

    fun deleteCategory(category: CategoryEntity, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.deleteCategory(category)
            onResult(res)
        }
    }

    private fun stripZeros(value: Double): String {
        return value.toBigDecimal().stripTrailingZeros().toPlainString()
    }

    companion object {
        fun factory(
            repository: ConstructionRepository,
            receiptScannerService: ReceiptScannerService = ReceiptScannerService(),
            preferredCurrencyFlow: Flow<String> = flowOf("USD")
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ExpensesViewModel(repository, receiptScannerService, preferredCurrencyFlow) as T
                }
            }
    }
}
