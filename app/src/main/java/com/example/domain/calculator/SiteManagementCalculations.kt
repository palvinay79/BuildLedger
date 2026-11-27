package com.example.domain.calculator

import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTransactionEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.PayType
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.data.local.WorkerPaymentType
import com.example.domain.util.Formatters
import java.util.Calendar
import kotlin.math.max

enum class PayrollPeriod(val label: String) {
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    ALL_TIME("All Time")
}

data class PeriodRange(
    val startMillis: Long,
    val endMillis: Long,
    val subtitle: String
)

data class MaterialStockSummary(
    val material: MaterialItemEntity,
    val totalPurchased: Double,
    val totalConsumed: Double,
    val currentStock: Double,
    val totalPurchaseSpend: Double,
    val averageUnitPrice: Double,
    val remainingStockValue: Double,
    val isLowStock: Boolean,
    val remainingRatio: Float,
    val transactions: List<MaterialTransactionEntity>
)

data class SiteInventoryOverview(
    val items: List<MaterialStockSummary> = emptyList(),
    val totalMaterialsCount: Int = 0,
    val lowStockCount: Int = 0,
    val totalPurchaseSpend: Double = 0.0,
    val estimatedStockValue: Double = 0.0
)

data class WorkerPayrollSummary(
    val worker: WorkerEntity,
    val daysWorkedInPeriod: Double,
    val overtimeInPeriod: Double,
    val earnedInPeriod: Double,
    val paidInPeriod: Double,
    val advancesInPeriod: Double,
    val periodNetPayable: Double,
    val totalDaysWorkedAllTime: Double,
    val totalEarnedAllTime: Double,
    val totalAdvancesAllTime: Double,
    val totalWagesPaidAllTime: Double,
    val totalPaidAllTime: Double,
    val overallPendingBalance: Double,
    val selectedDateAttendance: WorkerAttendanceEntity?,
    val recentAttendance: List<WorkerAttendanceEntity>,
    val recentPayments: List<WorkerPaymentEntity>
)

data class SitePayrollOverview(
    val period: PayrollPeriod = PayrollPeriod.WEEKLY,
    val periodSubtitle: String = "",
    val workers: List<WorkerPayrollSummary> = emptyList(),
    val totalWorkersCount: Int = 0,
    val presentCountOnSelectedDate: Int = 0,
    val halfDayCountOnSelectedDate: Int = 0,
    val totalEarnedInPeriod: Double = 0.0,
    val totalPaidInPeriod: Double = 0.0,
    val totalAdvancesAllTime: Double = 0.0,
    val totalPendingWagesAllTime: Double = 0.0,
    val totalEarnedAllTime: Double = 0.0
)

object SiteManagementCalculator {

    fun periodRange(period: PayrollPeriod, anchorMillis: Long): PeriodRange {
        return when (period) {
            PayrollPeriod.WEEKLY -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = anchorMillis
                    firstDayOfWeek = Calendar.MONDAY
                    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_YEAR, 6)
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                PeriodRange(
                    startMillis = start,
                    endMillis = end,
                    subtitle = "${Formatters.formatShortDate(start)} – ${Formatters.formatShortDate(end)}"
                )
            }
            PayrollPeriod.MONTHLY -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = anchorMillis
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val start = cal.timeInMillis
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                PeriodRange(
                    startMillis = start,
                    endMillis = end,
                    subtitle = Formatters.formatMonthLabel(start)
                )
            }
            PayrollPeriod.ALL_TIME -> PeriodRange(
                startMillis = Long.MIN_VALUE,
                endMillis = Long.MAX_VALUE,
                subtitle = "All site activity"
            )
        }
    }

    fun summarizeMaterials(
        materials: List<MaterialItemEntity>,
        transactions: List<MaterialTransactionEntity>
    ): SiteInventoryOverview {
        val txByMaterial = transactions.groupBy { it.materialId }
        val summaries = materials.map { item ->
            val itemTx = txByMaterial[item.id].orEmpty()
                .sortedWith(compareByDescending<MaterialTransactionEntity> { it.transactionDateMillis }.thenByDescending { it.id })
            val purchases = itemTx.filter { it.type == MaterialTxType.PURCHASE }
            val consumptions = itemTx.filter { it.type == MaterialTxType.CONSUME }

            val totalPurchased = purchases.sumOf { it.quantity.coerceAtLeast(0.0) }
            val totalConsumed = consumptions.sumOf { it.quantity.coerceAtLeast(0.0) }
            val currentStock = totalPurchased - totalConsumed
            val totalSpend = purchases.sumOf { tx ->
                if (tx.totalCost > 0.0) tx.totalCost else tx.quantity * tx.unitPrice
            }
            val avgPrice = if (totalPurchased > 0.0 && totalSpend > 0.0) {
                totalSpend / totalPurchased
            } else {
                item.lastUnitPrice
            }
            val remainingValue = max(0.0, currentStock) * avgPrice
            val isLowStock = item.lowStockThreshold > 0.0 && currentStock <= item.lowStockThreshold && totalPurchased > 0.0
            val remainingRatio = if (totalPurchased > 0.0) {
                (currentStock / totalPurchased).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }

            MaterialStockSummary(
                material = item,
                totalPurchased = totalPurchased,
                totalConsumed = totalConsumed,
                currentStock = currentStock,
                totalPurchaseSpend = totalSpend,
                averageUnitPrice = avgPrice,
                remainingStockValue = remainingValue,
                isLowStock = isLowStock,
                remainingRatio = remainingRatio,
                transactions = itemTx
            )
        }

        return SiteInventoryOverview(
            items = summaries,
            totalMaterialsCount = summaries.size,
            lowStockCount = summaries.count { it.isLowStock },
            totalPurchaseSpend = summaries.sumOf { it.totalPurchaseSpend },
            estimatedStockValue = summaries.sumOf { it.remainingStockValue }
        )
    }

    fun summarizePayroll(
        workers: List<WorkerEntity>,
        attendance: List<WorkerAttendanceEntity>,
        payments: List<WorkerPaymentEntity>,
        period: PayrollPeriod,
        selectedDateKey: String,
        anchorMillis: Long = System.currentTimeMillis()
    ): SitePayrollOverview {
        val range = periodRange(period, anchorMillis)
        val attendanceByWorker = attendance.groupBy { it.workerId }
        val paymentsByWorker = payments.groupBy { it.workerId }

        val workerSummaries = workers.map { worker ->
            val workerAttendance = attendanceByWorker[worker.id].orEmpty()
                .sortedByDescending { it.dateMillis }
            val workerPayments = paymentsByWorker[worker.id].orEmpty()
                .sortedWith(compareByDescending<WorkerPaymentEntity> { it.paymentDateMillis }.thenByDescending { it.id })

            val periodAttendance = workerAttendance.filter { it.dateMillis in range.startMillis..range.endMillis }
            val periodPayments = workerPayments.filter { it.paymentDateMillis in range.startMillis..range.endMillis }

            val daysInPeriod = periodAttendance.sumOf { it.dayWeight }
            val overtimeInPeriod = periodAttendance.sumOf { it.overtimeBonus }
            val totalDaysAllTime = workerAttendance.sumOf { it.dayWeight }
            val totalOvertimeAllTime = workerAttendance.sumOf { it.overtimeBonus }

            val earnedInPeriod = when (worker.payType) {
                PayType.CONTRACT_RATE -> worker.rate
                else -> (daysInPeriod * worker.rate) + overtimeInPeriod
            }

            val totalEarnedAllTime = when (worker.payType) {
                PayType.CONTRACT_RATE -> worker.rate
                else -> (totalDaysAllTime * worker.rate) + totalOvertimeAllTime
            }

            val advancesInPeriod = periodPayments
                .filter { it.paymentType == WorkerPaymentType.ADVANCE }
                .sumOf { it.amount }
            val paidInPeriod = periodPayments.sumOf { it.amount }

            val totalAdvancesAllTime = workerPayments
                .filter { it.paymentType == WorkerPaymentType.ADVANCE }
                .sumOf { it.amount }
            val totalWagesPaidAllTime = workerPayments
                .filter { it.paymentType == WorkerPaymentType.WAGE_PAYMENT }
                .sumOf { it.amount }
            val totalPaidAllTime = totalAdvancesAllTime + totalWagesPaidAllTime

            val overallPending = totalEarnedAllTime - totalPaidAllTime
            val periodNet = when (worker.payType) {
                PayType.CONTRACT_RATE -> overallPending
                else -> earnedInPeriod - paidInPeriod
            }

            val selectedAttendance = workerAttendance.firstOrNull { it.dateKey == selectedDateKey }

            WorkerPayrollSummary(
                worker = worker,
                daysWorkedInPeriod = daysInPeriod,
                overtimeInPeriod = overtimeInPeriod,
                earnedInPeriod = earnedInPeriod,
                paidInPeriod = paidInPeriod,
                advancesInPeriod = advancesInPeriod,
                periodNetPayable = periodNet,
                totalDaysWorkedAllTime = totalDaysAllTime,
                totalEarnedAllTime = totalEarnedAllTime,
                totalAdvancesAllTime = totalAdvancesAllTime,
                totalWagesPaidAllTime = totalWagesPaidAllTime,
                totalPaidAllTime = totalPaidAllTime,
                overallPendingBalance = overallPending,
                selectedDateAttendance = selectedAttendance,
                recentAttendance = workerAttendance,
                recentPayments = workerPayments
            )
        }

        val presentOnSelected = workerSummaries.count {
            it.selectedDateAttendance?.status == com.example.data.local.AttendanceStatus.PRESENT
        }
        val halfDayOnSelected = workerSummaries.count {
            it.selectedDateAttendance?.status == com.example.data.local.AttendanceStatus.HALF_DAY
        }

        return SitePayrollOverview(
            period = period,
            periodSubtitle = range.subtitle,
            workers = workerSummaries,
            totalWorkersCount = workerSummaries.size,
            presentCountOnSelectedDate = presentOnSelected,
            halfDayCountOnSelectedDate = halfDayOnSelected,
            totalEarnedInPeriod = workerSummaries.sumOf { it.earnedInPeriod },
            totalPaidInPeriod = workerSummaries.sumOf { it.paidInPeriod },
            totalAdvancesAllTime = workerSummaries.sumOf { it.totalAdvancesAllTime },
            totalPendingWagesAllTime = workerSummaries.sumOf { max(0.0, it.overallPendingBalance) },
            totalEarnedAllTime = workerSummaries.sumOf { it.totalEarnedAllTime }
        )
    }
}
