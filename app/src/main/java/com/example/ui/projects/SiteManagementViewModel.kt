package com.example.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.WorkerEntity
import com.example.data.repository.SiteManagementRepository
import com.example.domain.calculator.PayrollPeriod
import com.example.domain.calculator.SiteInventoryOverview
import com.example.domain.calculator.SiteManagementCalculator
import com.example.domain.calculator.SitePayrollOverview
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class SiteManagementViewModel(
    private val repository: SiteManagementRepository
) : ViewModel() {

    private val _selectedDateMillis = MutableStateFlow(Formatters.startOfDay(System.currentTimeMillis()))
    val selectedDateMillis: StateFlow<Long> = _selectedDateMillis.asStateFlow()

    private val _selectedPeriod = MutableStateFlow(PayrollPeriod.WEEKLY)
    val selectedPeriod: StateFlow<PayrollPeriod> = _selectedPeriod.asStateFlow()

    fun ensureStarterMaterials(projectId: Long) {
        viewModelScope.launch {
            repository.ensureStarterMaterials(projectId)
        }
    }

    fun observeInventory(projectId: Long): StateFlow<SiteInventoryOverview> {
        return combine(
            repository.observeMaterials(projectId),
            repository.observeMaterialTransactions(projectId)
        ) { materials, transactions ->
            SiteManagementCalculator.summarizeMaterials(materials, transactions)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SiteInventoryOverview()
        )
    }

    fun observePayroll(projectId: Long): StateFlow<SitePayrollOverview> {
        return combine(
            repository.observeWorkers(projectId),
            repository.observeAttendance(projectId),
            repository.observeWorkerPayments(projectId),
            _selectedPeriod,
            _selectedDateMillis
        ) { workers, attendance, payments, period, dateMillis ->
            SiteManagementCalculator.summarizePayroll(
                workers = workers,
                attendance = attendance,
                payments = payments,
                period = period,
                selectedDateKey = Formatters.daySortKey(dateMillis),
                anchorMillis = dateMillis
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SitePayrollOverview()
        )
    }

    fun selectPayrollPeriod(period: PayrollPeriod) {
        _selectedPeriod.value = period
    }

    fun selectAttendanceDate(dateMillis: Long) {
        _selectedDateMillis.value = Formatters.startOfDay(dateMillis)
    }

    fun shiftAttendanceDate(daysDelta: Int) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = _selectedDateMillis.value
            add(Calendar.DAY_OF_YEAR, daysDelta)
        }
        _selectedDateMillis.value = Formatters.startOfDay(cal.timeInMillis)
    }

    fun jumpToToday() {
        _selectedDateMillis.value = Formatters.startOfDay(System.currentTimeMillis())
    }

    fun saveMaterial(
        item: MaterialItemEntity,
        initialQuantity: Double = 0.0,
        addToExpense: Boolean = false,
        paymentStatus: String = com.example.data.local.PaymentStatus.PAID,
        paymentMethod: String = "Cash",
        purchaseDateMillis: Long = System.currentTimeMillis(),
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveMaterial(
                item = item,
                initialQuantity = initialQuantity,
                addToExpense = addToExpense,
                paymentStatus = paymentStatus,
                paymentMethod = paymentMethod,
                purchaseDateMillis = purchaseDateMillis
            )
            onDone()
        }
    }

    fun deleteMaterial(materialId: Long) {
        viewModelScope.launch {
            repository.deleteMaterial(materialId)
        }
    }

    fun recordMaterialPurchase(
        materialId: Long,
        projectId: Long,
        quantity: Double,
        unitPrice: Double,
        supplierName: String,
        dateMillis: Long,
        notes: String,
        addToExpense: Boolean = false,
        paymentStatus: String = com.example.data.local.PaymentStatus.PAID,
        paymentMethod: String = "Cash",
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.recordMaterialTransaction(
                materialId = materialId,
                projectId = projectId,
                type = MaterialTxType.PURCHASE,
                quantity = quantity,
                unitPrice = unitPrice,
                supplierName = supplierName,
                transactionDateMillis = dateMillis,
                notes = notes,
                addToExpense = addToExpense,
                paymentStatus = paymentStatus,
                paymentMethod = paymentMethod
            )
            onDone()
        }
    }

    fun recordMaterialConsumption(
        materialId: Long,
        projectId: Long,
        quantity: Double,
        dateMillis: Long,
        notes: String,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.recordMaterialTransaction(
                materialId = materialId,
                projectId = projectId,
                type = MaterialTxType.CONSUME,
                quantity = quantity,
                unitPrice = 0.0,
                supplierName = "",
                transactionDateMillis = dateMillis,
                notes = notes
            )
            onDone()
        }
    }

    fun deleteMaterialTransaction(txId: Long) {
        viewModelScope.launch {
            repository.deleteMaterialTransaction(txId)
        }
    }

    fun saveWorker(worker: WorkerEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveWorker(worker)
            onDone()
        }
    }

    fun deleteWorker(workerId: Long) {
        viewModelScope.launch {
            repository.deleteWorker(workerId)
        }
    }

    fun markAttendance(
        workerId: Long,
        projectId: Long,
        status: String,
        overtimeBonus: Double = 0.0,
        notes: String = ""
    ) {
        viewModelScope.launch {
            repository.setWorkerAttendance(
                workerId = workerId,
                projectId = projectId,
                dateMillis = _selectedDateMillis.value,
                status = status,
                overtimeBonus = overtimeBonus,
                notes = notes
            )
        }
    }

    fun deleteAttendance(attendanceId: Long) {
        viewModelScope.launch {
            repository.deleteAttendance(attendanceId)
        }
    }

    fun recordWorkerPayment(
        workerId: Long,
        projectId: Long,
        paymentType: String,
        amount: Double,
        paymentDateMillis: Long,
        paymentMethod: String,
        notes: String,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.recordWorkerPayment(
                workerId = workerId,
                projectId = projectId,
                paymentType = paymentType,
                amount = amount,
                paymentDateMillis = paymentDateMillis,
                paymentMethod = paymentMethod,
                notes = notes
            )
            onDone()
        }
    }

    fun deleteWorkerPayment(paymentId: Long) {
        viewModelScope.launch {
            repository.deleteWorkerPayment(paymentId)
        }
    }

    companion object {
        fun factory(repository: SiteManagementRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SiteManagementViewModel(repository) as T
                }
            }
    }
}
