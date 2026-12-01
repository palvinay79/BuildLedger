package com.example.data.repository

import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectSummary
import com.example.data.local.SupplierEntity
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.OfflineOnlySyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

interface ConstructionRepository {
    val syncEngine: CloudSyncEngine
    fun observeAllProjects(): Flow<List<ProjectEntity>>
    fun observeActiveProjects(): Flow<List<ProjectEntity>>
    fun observeProjectSummaries(): Flow<List<ProjectSummary>>
    fun observeProjectById(projectId: Long): Flow<ProjectEntity?>
    fun observeAllCategories(): Flow<List<CategoryEntity>>
    fun observeAllSuppliers(): Flow<List<SupplierEntity>>
    fun observeAllExpenses(): Flow<List<ExpenseWithDetails>>
    fun observeExpensesForProject(projectId: Long): Flow<List<ExpenseWithDetails>>
    fun observeExpenseById(expenseId: Long): Flow<ExpenseWithDetails?>

    suspend fun ensureDefaultCategories()
    suspend fun getProjectById(projectId: Long): ProjectEntity?
    suspend fun saveProject(project: ProjectEntity): Long
    suspend fun setProjectArchived(projectId: Long, archived: Boolean)
    suspend fun deleteProject(projectId: Long)
    suspend fun countExpensesForProject(projectId: Long): Int

    suspend fun addCustomCategory(name: String, colorHex: Long): Result<Long>
    suspend fun deleteCategory(category: CategoryEntity): Result<Unit>

    suspend fun saveExpense(expense: ExpenseEntity, items: List<ExpenseItemEntity>): Long
    suspend fun deleteExpense(expenseId: Long)
    suspend fun getExpenseById(expenseId: Long): ExpenseWithDetails?
}

class OfflineFirstConstructionRepository(
    private val database: BuildLedgerDatabase,
    override val syncEngine: CloudSyncEngine = OfflineOnlySyncEngine(),
    private val onDataMutated: (() -> Unit)? = null
) : ConstructionRepository {

    private val projectDao = database.projectDao()
    private val categoryDao = database.categoryDao()
    private val supplierDao = database.supplierDao()
    private val expenseDao = database.expenseDao()

    override fun observeAllProjects(): Flow<List<ProjectEntity>> = projectDao.observeAllProjects()

    override fun observeActiveProjects(): Flow<List<ProjectEntity>> = projectDao.observeActiveProjects()

    override fun observeProjectSummaries(): Flow<List<ProjectSummary>> {
        return combine(
            projectDao.observeAllProjects(),
            expenseDao.observeAllExpensesWithDetails()
        ) { projects, expenses ->
            val expensesByProject = expenses.groupBy { it.expense.projectId }
            projects.map { project ->
                val projectExpenses = expensesByProject[project.id].orEmpty()
                val total = projectExpenses.sumOf { it.expense.totalAmount }
                val paid = projectExpenses.sumOf { it.expense.paidAmount }
                val unpaid = projectExpenses.sumOf { it.expense.unpaidAmount }
                ProjectSummary(
                    project = project,
                    totalExpenses = total,
                    paidExpenses = paid,
                    unpaidExpenses = unpaid,
                    expenseCount = projectExpenses.size
                )
            }
        }
    }

    override fun observeProjectById(projectId: Long): Flow<ProjectEntity?> =
        projectDao.observeProjectById(projectId)

    override fun observeAllCategories(): Flow<List<CategoryEntity>> =
        categoryDao.observeAllCategories()

    override fun observeAllSuppliers(): Flow<List<SupplierEntity>> =
        supplierDao.observeAllSuppliers()

    override fun observeAllExpenses(): Flow<List<ExpenseWithDetails>> =
        expenseDao.observeAllExpensesWithDetails()

    override fun observeExpensesForProject(projectId: Long): Flow<List<ExpenseWithDetails>> =
        expenseDao.observeExpensesForProject(projectId)

    override fun observeExpenseById(expenseId: Long): Flow<ExpenseWithDetails?> =
        expenseDao.observeExpenseById(expenseId)

    override suspend fun ensureDefaultCategories() {
        if (categoryDao.getCategoryCount() == 0) {
            categoryDao.insertAll(BuildLedgerDatabase.DEFAULT_CATEGORIES)
        }
    }

    override suspend fun getProjectById(projectId: Long): ProjectEntity? =
        projectDao.getProjectById(projectId)

    override suspend fun saveProject(project: ProjectEntity): Long {
        val savedId = if (project.id == 0L) {
            projectDao.insertProject(project.copy(updatedAt = System.currentTimeMillis()))
        } else {
            projectDao.updateProject(project.copy(updatedAt = System.currentTimeMillis()))
            project.id
        }
        syncEngine.scheduleProjectUpsert(savedId)
        onDataMutated?.invoke()
        return savedId
    }

    override suspend fun setProjectArchived(projectId: Long, archived: Boolean) {
        projectDao.setArchived(projectId, archived)
        syncEngine.scheduleProjectUpsert(projectId)
        onDataMutated?.invoke()
    }

    override suspend fun deleteProject(projectId: Long) {
        val existing = projectDao.getProjectById(projectId)
        projectDao.deleteProjectById(projectId)
        if (existing != null) {
            syncEngine.scheduleProjectDelete(existing.syncId)
        }
        onDataMutated?.invoke()
    }

    override suspend fun countExpensesForProject(projectId: Long): Int =
        expenseDao.countExpensesForProject(projectId)

    override suspend fun addCustomCategory(name: String, colorHex: Long): Result<Long> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        val existing = categoryDao.getByName(trimmed)
        if (existing != null) {
            return Result.failure(IllegalArgumentException("A category named \"$trimmed\" already exists."))
        }
        return runCatching {
            val id = categoryDao.insertCategory(
                CategoryEntity(
                    name = trimmed,
                    iconKey = "custom",
                    colorHex = colorHex,
                    isDefault = false
                )
            )
            syncEngine.scheduleCustomCategoryUpsert(trimmed)
            id
        }
    }

    override suspend fun deleteCategory(category: CategoryEntity): Result<Unit> {
        if (category.isDefault) {
            return Result.failure(IllegalArgumentException("Default categories cannot be deleted."))
        }
        return runCatching {
            categoryDao.deleteCategory(category)
            syncEngine.scheduleCustomCategoryDelete(category.syncId)
        }
    }

    override suspend fun saveExpense(
        expense: ExpenseEntity,
        items: List<ExpenseItemEntity>
    ): Long {
        var resolvedSupplierId = expense.supplierId
        val trimmedSupplier = expense.supplierName.trim()
        if (trimmedSupplier.isNotEmpty()) {
            val existingSupplier = supplierDao.findByName(trimmedSupplier)
            resolvedSupplierId = if (existingSupplier != null) {
                if (expense.supplierContact.isNotBlank() && existingSupplier.contactNumber != expense.supplierContact) {
                    supplierDao.updateSupplier(
                        existingSupplier.copy(
                            contactNumber = expense.supplierContact.trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                existingSupplier.id
            } else {
                supplierDao.insertSupplier(
                    SupplierEntity(
                        name = trimmedSupplier,
                        contactNumber = expense.supplierContact.trim()
                    )
                )
            }
        }
        val preparedExpense = expense.copy(
            supplierId = resolvedSupplierId,
            supplierName = trimmedSupplier,
            supplierContact = expense.supplierContact.trim(),
            updatedAt = System.currentTimeMillis()
        )
        val savedId = expenseDao.saveExpenseWithItems(
            expense = preparedExpense,
            items = items,
            recordInitialPayment = true
        )
        syncEngine.scheduleExpenseUpsert(savedId)
        onDataMutated?.invoke()
        return savedId
    }

    override suspend fun deleteExpense(expenseId: Long) {
        val existing = expenseDao.getExpenseById(expenseId)
        expenseDao.deleteExpenseById(expenseId)
        if (existing != null) {
            syncEngine.scheduleExpenseDelete(existing.expense.syncId)
        }
        onDataMutated?.invoke()
    }

    override suspend fun getExpenseById(expenseId: Long): ExpenseWithDetails? =
        expenseDao.getExpenseById(expenseId)
}
