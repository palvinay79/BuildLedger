package com.example.data.repository

import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.ExpenseWithDetails
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectSummary
import com.example.data.local.SupplierEntity
import com.example.data.local.SyncStatus
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.data.sync.OfflineOnlySyncEngine
import com.example.data.sync.SyncConflictAndMigrationHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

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
    suspend fun updateAllProjectsCurrency(currencyCode: String)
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

    private fun naturalProjectGroupKey(project: ProjectEntity): String {
        val baseSig = SyncConflictAndMigrationHelper.projectSignature(
            name = project.name,
            startDateMillis = project.startDateMillis,
            estimatedBudget = project.estimatedBudget
        )
        val typeLower = project.projectType.trim().lowercase()
        val clientLower = project.clientName.trim().lowercase()
        return "$baseSig|$typeLower|$clientLower"
    }

    private fun deduplicateProjectsNonDestructively(projects: List<ProjectEntity>): List<ProjectEntity> {
        val bySyncId = projects
            .groupBy { FirestoreCloudSyncEngine.sanitizeId(it.syncId) }
            .values
            .map { group ->
                group.maxWithOrNull(
                    compareBy<ProjectEntity> { it.syncStatus == SyncStatus.SYNCED }
                        .thenBy { it.updatedAt }
                        .thenBy { -it.id }
                ) ?: group.first()
            }

        return bySyncId
            .groupBy { naturalProjectGroupKey(it) }
            .values
            .map { twinGroup ->
                twinGroup.maxWithOrNull(
                    compareBy<ProjectEntity> { it.syncStatus == SyncStatus.SYNCED }
                        .thenBy { it.updatedAt }
                        .thenBy { -it.id }
                ) ?: twinGroup.first()
            }
    }

    private fun deduplicateExpensesNonDestructively(expenses: List<ExpenseWithDetails>): List<ExpenseWithDetails> {
        return expenses
            .groupBy { FirestoreCloudSyncEngine.sanitizeId(it.expense.syncId) }
            .values
            .map { group ->
                group.maxWithOrNull(
                    compareBy<ExpenseWithDetails> { it.expense.syncStatus == SyncStatus.SYNCED }
                        .thenBy { it.expense.updatedAt }
                        .thenBy { -it.expense.id }
                ) ?: group.first()
            }
            .groupBy { detail ->
                val e = detail.expense
                val titleLower = e.title.trim().lowercase()
                val supplierLower = e.supplierName.trim().lowercase()
                val amountCents = kotlin.math.round(e.totalAmount * 100.0).toLong()
                val projKey = detail.project?.let { naturalProjectGroupKey(it) } ?: "pid_${e.projectId}"
                "$projKey|$titleLower|${e.expenseDateMillis}|$amountCents|$supplierLower"
            }
            .values
            .map { group ->
                group.maxWithOrNull(
                    compareBy<ExpenseWithDetails> { it.expense.syncStatus == SyncStatus.SYNCED }
                        .thenBy { it.expense.updatedAt }
                        .thenBy { -it.expense.id }
                ) ?: group.first()
            }
    }

    override fun observeAllProjects(): Flow<List<ProjectEntity>> =
        projectDao.observeAllProjects().map { deduplicateProjectsNonDestructively(it) }

    override fun observeActiveProjects(): Flow<List<ProjectEntity>> =
        projectDao.observeActiveProjects().map { deduplicateProjectsNonDestructively(it) }

    override fun observeProjectSummaries(): Flow<List<ProjectSummary>> {
        return combine(
            projectDao.observeAllProjects(),
            expenseDao.observeAllExpensesWithDetails()
        ) { allProjects, allExpenses ->
            val dedupedExpenses = deduplicateExpensesNonDestructively(allExpenses)
            val expensesByProjectId = dedupedExpenses.groupBy { it.expense.projectId }

            // Group any duplicate syncId or natural-key twin projects so the user never sees duplicated cards,
            // while aggregating distinct expenses across any twin project IDs so zero expense data is lost.
            val bySyncId = allProjects
                .groupBy { FirestoreCloudSyncEngine.sanitizeId(it.syncId) }
                .values
                .map { group ->
                    group.maxWithOrNull(
                        compareBy<ProjectEntity> { (expensesByProjectId[it.id]?.size ?: 0) }
                            .thenBy { it.syncStatus == SyncStatus.SYNCED }
                            .thenBy { it.updatedAt }
                    ) ?: group.first()
                }

            val twinGroups = bySyncId.groupBy { naturalProjectGroupKey(it) }
            twinGroups.values.map { group ->
                val primaryProject = group.maxWithOrNull(
                    compareBy<ProjectEntity> { (expensesByProjectId[it.id]?.size ?: 0) }
                        .thenBy { it.syncStatus == SyncStatus.SYNCED }
                        .thenBy { it.updatedAt }
                ) ?: group.first()

                val allTwinIds = allProjects
                    .filter { naturalProjectGroupKey(it) == naturalProjectGroupKey(primaryProject) ||
                        FirestoreCloudSyncEngine.sanitizeId(it.syncId) == FirestoreCloudSyncEngine.sanitizeId(primaryProject.syncId) }
                    .map { it.id }
                    .toSet()

                val projectExpenses = dedupedExpenses.filter { it.expense.projectId in allTwinIds }
                val total = projectExpenses.sumOf { it.expense.totalAmount }
                val paid = projectExpenses.sumOf { it.expense.paidAmount }
                val unpaid = projectExpenses.sumOf { it.expense.unpaidAmount }
                ProjectSummary(
                    project = primaryProject,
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
        expenseDao.observeAllExpensesWithDetails().map { deduplicateExpensesNonDestructively(it) }

    override fun observeExpensesForProject(projectId: Long): Flow<List<ExpenseWithDetails>> =
        combine(
            projectDao.observeAllProjects(),
            expenseDao.observeAllExpensesWithDetails()
        ) { allProjects, allExpenses ->
            val targetProject = allProjects.firstOrNull { it.id == projectId }
            val matchingProjectIds = if (targetProject != null) {
                val targetKey = naturalProjectGroupKey(targetProject)
                val targetSyncId = FirestoreCloudSyncEngine.sanitizeId(targetProject.syncId)
                allProjects.filter {
                    it.id == projectId ||
                        FirestoreCloudSyncEngine.sanitizeId(it.syncId) == targetSyncId ||
                        naturalProjectGroupKey(it) == targetKey
                }.map { it.id }.toSet()
            } else {
                setOf(projectId)
            }
            deduplicateExpensesNonDestructively(
                allExpenses.filter { it.expense.projectId in matchingProjectIds }
            )
        }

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
        val now = System.currentTimeMillis()
        val normalizedSyncId = FirestoreCloudSyncEngine.sanitizeId(project.syncId)
        val allExistingProjects = projectDao.getAllProjectsOnce()
        val existing = when {
            project.id > 0L -> {
                projectDao.getProjectById(project.id)
                    ?: projectDao.getProjectBySyncId(normalizedSyncId)
            }
            else -> {
                projectDao.getProjectBySyncId(normalizedSyncId)
                    ?: allExistingProjects.firstOrNull {
                        FirestoreCloudSyncEngine.sanitizeId(it.syncId) == normalizedSyncId ||
                            naturalProjectGroupKey(it) == naturalProjectGroupKey(project)
                    }
            }
        }
        val resolvedId = existing?.id ?: project.id
        val pendingProject = project.copy(
            id = resolvedId,
            syncId = existing?.syncId?.let { FirestoreCloudSyncEngine.sanitizeId(it) }
                ?: normalizedSyncId,
            createdAt = existing?.createdAt ?: project.createdAt,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        val savedId = if (resolvedId == 0L) {
            projectDao.insertProject(pendingProject)
        } else {
            projectDao.updateProject(pendingProject)
            // If any pre-existing twin rows existed in Room before deduplication, keep them updated in lockstep
            if (existing != null) {
                val previousNaturalKey = naturalProjectGroupKey(existing)
                val previousSyncId = FirestoreCloudSyncEngine.sanitizeId(existing.syncId)
                val twins = allExistingProjects.filter {
                    it.id != resolvedId &&
                        (FirestoreCloudSyncEngine.sanitizeId(it.syncId) == previousSyncId ||
                            naturalProjectGroupKey(it) == previousNaturalKey)
                }
                for (twin in twins) {
                    val updatedTwin = pendingProject.copy(
                        id = twin.id,
                        syncId = FirestoreCloudSyncEngine.sanitizeId(twin.syncId),
                        createdAt = twin.createdAt
                    )
                    projectDao.updateProject(updatedTwin)
                    syncEngine.scheduleProjectUpsert(twin.id)
                }
            }
            resolvedId
        }
        syncEngine.scheduleProjectUpsert(savedId)
        onDataMutated?.invoke()
        return savedId
    }

    override suspend fun updateAllProjectsCurrency(currencyCode: String) {
        val cleanCode = currencyCode.trim().uppercase().take(8).ifBlank { "USD" }
        val now = System.currentTimeMillis()
        val allProjects = projectDao.getAllProjectsOnce()
        var updatedAny = false
        for (project in allProjects) {
            if (!project.currencyCode.equals(cleanCode, ignoreCase = true)) {
                val updated = project.copy(
                    currencyCode = cleanCode,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING_UPLOAD
                )
                projectDao.updateProject(updated)
                syncEngine.scheduleProjectUpsert(project.id)
                updatedAny = true
            }
        }
        if (updatedAny) {
            onDataMutated?.invoke()
        }
    }

    override suspend fun setProjectArchived(projectId: Long, archived: Boolean) {
        val now = System.currentTimeMillis()
        val existing = projectDao.getProjectById(projectId)
        projectDao.setArchived(
            projectId = projectId,
            archived = archived,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        syncEngine.scheduleProjectUpsert(projectId)
        if (existing != null) {
            val previousNaturalKey = naturalProjectGroupKey(existing)
            val previousSyncId = FirestoreCloudSyncEngine.sanitizeId(existing.syncId)
            val twins = projectDao.getAllProjectsOnce().filter {
                it.id != projectId &&
                    (FirestoreCloudSyncEngine.sanitizeId(it.syncId) == previousSyncId ||
                        naturalProjectGroupKey(it) == previousNaturalKey)
            }
            for (twin in twins) {
                projectDao.setArchived(
                    projectId = twin.id,
                    archived = archived,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING_UPLOAD
                )
                syncEngine.scheduleProjectUpsert(twin.id)
            }
        }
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
                    isDefault = false,
                    syncStatus = SyncStatus.PENDING_UPLOAD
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
        val normalizedSyncId = com.example.data.sync.FirestoreCloudSyncEngine.sanitizeId(expense.syncId)
        val existingExpense = if (expense.id > 0L) {
            expenseDao.getExpenseById(expense.id)?.expense ?: expenseDao.getExpenseBySyncId(normalizedSyncId)?.expense
        } else {
            expenseDao.getExpenseBySyncId(normalizedSyncId)?.expense
        }
        val resolvedExpenseId = existingExpense?.id ?: expense.id
        val preparedExpense = expense.copy(
            id = resolvedExpenseId,
            syncId = existingExpense?.syncId?.let { com.example.data.sync.FirestoreCloudSyncEngine.sanitizeId(it) }
                ?: normalizedSyncId,
            supplierId = resolvedSupplierId,
            supplierName = trimmedSupplier,
            supplierContact = expense.supplierContact.trim(),
            createdAt = existingExpense?.createdAt ?: expense.createdAt,
            updatedAt = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING_UPLOAD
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
