package com.example.data.repository

import com.example.data.local.AttendanceStatus
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.MaterialItemEntity
import com.example.data.local.MaterialTransactionEntity
import com.example.data.local.MaterialTxType
import com.example.data.local.PaymentStatus
import com.example.data.local.WorkerAttendanceEntity
import com.example.data.local.WorkerEntity
import com.example.data.local.WorkerPaymentEntity
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.Flow

class SiteManagementRepository(
    private val database: BuildLedgerDatabase,
    private val constructionRepository: ConstructionRepository
) {
    private val materialDao = database.materialInventoryDao()
    private val labourDao = database.labourDao()
    private val categoryDao = database.categoryDao()

    fun observeMaterials(projectId: Long): Flow<List<MaterialItemEntity>> =
        materialDao.observeMaterialsForProject(projectId)

    fun observeMaterialTransactions(projectId: Long): Flow<List<MaterialTransactionEntity>> =
        materialDao.observeTransactionsForProject(projectId)

    fun observeWorkers(projectId: Long): Flow<List<WorkerEntity>> =
        labourDao.observeWorkersForProject(projectId)

    fun observeAttendance(projectId: Long): Flow<List<WorkerAttendanceEntity>> =
        labourDao.observeAttendanceForProject(projectId)

    fun observeWorkerPayments(projectId: Long): Flow<List<WorkerPaymentEntity>> =
        labourDao.observePaymentsForProject(projectId)

    suspend fun ensureStarterMaterials(projectId: Long) {
        if (projectId <= 0L) return
        val existingCount = materialDao.getMaterialCountForProject(projectId)
        if (existingCount > 0) return
        val now = System.currentTimeMillis()
        val starters = listOf(
            MaterialItemEntity(
                projectId = projectId,
                name = "Cement",
                unit = "Bags",
                iconKey = "cement",
                lowStockThreshold = 20.0,
                createdAt = now,
                updatedAt = now
            ),
            MaterialItemEntity(
                projectId = projectId,
                name = "Steel",
                unit = "Kg",
                iconKey = "steel",
                lowStockThreshold = 200.0,
                createdAt = now + 1,
                updatedAt = now + 1
            ),
            MaterialItemEntity(
                projectId = projectId,
                name = "Sand",
                unit = "CFT",
                iconKey = "sand",
                lowStockThreshold = 100.0,
                createdAt = now + 2,
                updatedAt = now + 2
            ),
            MaterialItemEntity(
                projectId = projectId,
                name = "Bricks",
                unit = "Pieces",
                iconKey = "bricks",
                lowStockThreshold = 500.0,
                createdAt = now + 3,
                updatedAt = now + 3
            ),
            MaterialItemEntity(
                projectId = projectId,
                name = "Tiles",
                unit = "Sq.Ft",
                iconKey = "flooring",
                lowStockThreshold = 100.0,
                createdAt = now + 4,
                updatedAt = now + 4
            )
        )
        materialDao.insertMaterials(starters)
    }

    suspend fun saveMaterial(
        item: MaterialItemEntity,
        initialQuantity: Double = 0.0,
        addToExpense: Boolean = false,
        paymentStatus: String = PaymentStatus.PAID,
        paymentMethod: String = "Cash",
        purchaseDateMillis: Long = System.currentTimeMillis()
    ): Long {
        val now = System.currentTimeMillis()
        val isNew = item.id == 0L
        val savedId = if (isNew) {
            materialDao.insertMaterial(item.copy(createdAt = now, updatedAt = now))
        } else {
            materialDao.updateMaterial(item.copy(updatedAt = now))
            item.id
        }

        val safeInitialQty = initialQuantity.coerceAtLeast(0.0)
        if (isNew && safeInitialQty > 0.0) {
            val safePrice = item.lastUnitPrice.coerceAtLeast(0.0)
            val totalCost = safeInitialQty * safePrice
            materialDao.insertTransaction(
                MaterialTransactionEntity(
                    materialId = savedId,
                    projectId = item.projectId,
                    type = MaterialTxType.PURCHASE,
                    quantity = safeInitialQty,
                    unitPrice = safePrice,
                    totalCost = totalCost,
                    supplierName = item.defaultSupplier.trim(),
                    transactionDateMillis = purchaseDateMillis,
                    notes = "Initial stock"
                )
            )
            if (addToExpense && totalCost > 0.0) {
                createProjectExpenseForMaterial(
                    projectId = item.projectId,
                    materialName = item.name,
                    iconKey = item.iconKey,
                    unit = item.unit,
                    quantity = safeInitialQty,
                    unitPrice = safePrice,
                    supplierName = item.defaultSupplier,
                    dateMillis = purchaseDateMillis,
                    paymentStatus = paymentStatus,
                    paymentMethod = paymentMethod,
                    notes = "Added from Material Inventory"
                )
            }
        }
        return savedId
    }

    suspend fun deleteMaterial(materialId: Long) {
        materialDao.deleteMaterialById(materialId)
    }

    suspend fun recordMaterialTransaction(
        materialId: Long,
        projectId: Long,
        type: String,
        quantity: Double,
        unitPrice: Double,
        supplierName: String,
        transactionDateMillis: Long,
        notes: String,
        addToExpense: Boolean = false,
        paymentStatus: String = PaymentStatus.PAID,
        paymentMethod: String = "Cash"
    ): Long {
        val safeQty = quantity.coerceAtLeast(0.0)
        val safePrice = unitPrice.coerceAtLeast(0.0)
        val totalCost = if (type == MaterialTxType.PURCHASE) safeQty * safePrice else 0.0
        val txId = materialDao.insertTransaction(
            MaterialTransactionEntity(
                materialId = materialId,
                projectId = projectId,
                type = type,
                quantity = safeQty,
                unitPrice = safePrice,
                totalCost = totalCost,
                supplierName = supplierName.trim(),
                transactionDateMillis = transactionDateMillis,
                notes = notes.trim()
            )
        )
        if (type == MaterialTxType.PURCHASE) {
            val current = materialDao.getMaterialById(materialId)
            if (current != null) {
                materialDao.updateMaterial(
                    current.copy(
                        lastUnitPrice = if (safePrice > 0.0) safePrice else current.lastUnitPrice,
                        defaultSupplier = supplierName.trim().ifBlank { current.defaultSupplier },
                        updatedAt = System.currentTimeMillis()
                    )
                )
                if (addToExpense && totalCost > 0.0) {
                    createProjectExpenseForMaterial(
                        projectId = projectId,
                        materialName = current.name,
                        iconKey = current.iconKey,
                        unit = current.unit,
                        quantity = safeQty,
                        unitPrice = safePrice,
                        supplierName = supplierName.trim().ifBlank { current.defaultSupplier },
                        dateMillis = transactionDateMillis,
                        paymentStatus = paymentStatus,
                        paymentMethod = paymentMethod,
                        notes = notes.trim().ifBlank { "Material purchase logged from site inventory" }
                    )
                }
            }
        }
        return txId
    }

    private suspend fun createProjectExpenseForMaterial(
        projectId: Long,
        materialName: String,
        iconKey: String,
        unit: String,
        quantity: Double,
        unitPrice: Double,
        supplierName: String,
        dateMillis: Long,
        paymentStatus: String,
        paymentMethod: String,
        notes: String
    ) {
        constructionRepository.ensureDefaultCategories()
        val categoryName = resolveCategoryName(materialName, iconKey)
        val category = categoryDao.getByName(categoryName)
            ?: categoryDao.getByName("Miscellaneous")
        val totalAmount = (quantity * unitPrice).coerceAtLeast(0.0)
        val paidAmount = when (paymentStatus) {
            PaymentStatus.PAID -> totalAmount
            else -> 0.0
        }
        val qtyText = Formatters.formatNumber(quantity)
        val expense = ExpenseEntity(
            projectId = projectId,
            categoryId = category?.id,
            categoryNameSnapshot = category?.name ?: categoryName,
            supplierName = supplierName.trim(),
            expenseDateMillis = dateMillis,
            title = "$materialName ($qtyText $unit)",
            description = notes,
            subtotal = totalAmount,
            totalAmount = totalAmount,
            paidAmount = paidAmount,
            paymentMethod = paymentMethod.ifBlank { "Cash" },
            paymentStatus = paymentStatus,
            notes = notes
        )
        val item = ExpenseItemEntity(
            itemName = materialName,
            description = notes,
            quantity = quantity,
            unit = unit,
            ratePerUnit = unitPrice,
            lineTotal = totalAmount
        )
        constructionRepository.saveExpense(expense, listOf(item))
    }

    private fun resolveCategoryName(materialName: String, iconKey: String): String {
        val key = "${iconKey.lowercase()} ${materialName.lowercase()}"
        return when {
            key.contains("cement") -> "Cement"
            key.contains("sand") -> "Sand"
            key.contains("brick") || key.contains("block") -> "Bricks"
            key.contains("steel") || key.contains("iron") || key.contains("rebar") -> "Steel"
            key.contains("gravel") || key.contains("aggregate") -> "Gravel"
            key.contains("concrete") -> "Concrete"
            key.contains("electric") || key.contains("wire") || key.contains("cable") -> "Electrical"
            key.contains("plumb") || key.contains("pipe") -> "Plumbing"
            key.contains("floor") || key.contains("tile") || key.contains("marble") || key.contains("granite") -> "Flooring"
            key.contains("paint") -> "Paint"
            key.contains("door") || key.contains("window") -> "Doors and Windows"
            key.contains("wood") || key.contains("ply") -> "Woodwork"
            else -> "Miscellaneous"
        }
    }

    suspend fun deleteMaterialTransaction(txId: Long) {
        materialDao.deleteTransactionById(txId)
    }

    suspend fun saveWorker(worker: WorkerEntity): Long {
        val now = System.currentTimeMillis()
        return if (worker.id == 0L) {
            labourDao.insertWorker(worker.copy(createdAt = now, updatedAt = now))
        } else {
            labourDao.updateWorker(worker.copy(updatedAt = now))
            worker.id
        }
    }

    suspend fun deleteWorker(workerId: Long) {
        labourDao.deleteWorkerById(workerId)
    }

    suspend fun setWorkerAttendance(
        workerId: Long,
        projectId: Long,
        dateMillis: Long,
        status: String,
        overtimeBonus: Double = 0.0,
        notes: String = ""
    ) {
        val normalizedDay = Formatters.startOfDay(dateMillis)
        val dateKey = Formatters.daySortKey(normalizedDay)
        val existing = labourDao.getAttendanceByWorkerAndDate(workerId, dateKey)
        val weight = AttendanceStatus.weightFor(status)
        if (existing != null) {
            labourDao.updateAttendance(
                existing.copy(
                    status = status,
                    dayWeight = weight,
                    overtimeBonus = overtimeBonus.coerceAtLeast(0.0),
                    notes = notes.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            labourDao.insertAttendance(
                WorkerAttendanceEntity(
                    workerId = workerId,
                    projectId = projectId,
                    dateKey = dateKey,
                    dateMillis = normalizedDay,
                    status = status,
                    dayWeight = weight,
                    overtimeBonus = overtimeBonus.coerceAtLeast(0.0),
                    notes = notes.trim()
                )
            )
        }
    }

    suspend fun deleteAttendance(attendanceId: Long) {
        labourDao.deleteAttendanceById(attendanceId)
    }

    suspend fun recordWorkerPayment(
        workerId: Long,
        projectId: Long,
        paymentType: String,
        amount: Double,
        paymentDateMillis: Long,
        paymentMethod: String,
        notes: String
    ): Long {
        return labourDao.insertPayment(
            WorkerPaymentEntity(
                workerId = workerId,
                projectId = projectId,
                paymentType = paymentType,
                amount = amount.coerceAtLeast(0.0),
                paymentDateMillis = paymentDateMillis,
                paymentMethod = paymentMethod.trim().ifBlank { "Cash" },
                notes = notes.trim()
            )
        )
    }

    suspend fun deleteWorkerPayment(paymentId: Long) {
        labourDao.deletePaymentById(paymentId)
    }
}
