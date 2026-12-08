package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY isArchived ASC, updatedAt DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE isArchived = 0 ORDER BY updatedAt DESC")
    fun observeActiveProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    fun observeProjectById(projectId: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects ORDER BY isArchived ASC, updatedAt DESC")
    suspend fun getAllProjectsOnce(): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE syncId = :syncId LIMIT 1")
    suspend fun getProjectBySyncId(syncId: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getProjectById(projectId: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET isArchived = :archived, updatedAt = :updatedAt, syncStatus = :syncStatus WHERE id = :projectId")
    suspend fun setArchived(
        projectId: Long,
        archived: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
        syncStatus: String = SyncStatus.PENDING_UPLOAD
    )

    @Query("SELECT * FROM projects WHERE syncStatus != :syncedStatus ORDER BY updatedAt ASC")
    suspend fun getUnsyncedProjectsOnce(syncedStatus: String = SyncStatus.SYNCED): List<ProjectEntity>

    @Query("UPDATE projects SET syncStatus = :syncStatus WHERE id = :projectId")
    suspend fun updateProjectSyncStatus(projectId: Long, syncStatus: String)

    @Query("UPDATE projects SET syncId = :syncId, syncStatus = :syncStatus WHERE id = :projectId")
    suspend fun updateProjectSyncIdAndStatus(projectId: Long, syncId: String, syncStatus: String)

    @Query("UPDATE projects SET syncStatus = :syncStatus WHERE syncId = :syncId")
    suspend fun updateProjectSyncStatusBySyncId(syncId: String, syncStatus: String)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: Long)

    @Query("DELETE FROM projects WHERE syncStatus = :syncedStatus")
    suspend fun deleteAllSyncedProjects(syncedStatus: String = SyncStatus.SYNCED)

    @Query("DELETE FROM projects")
    suspend fun deleteAllProjects()

    @Query("UPDATE projects SET syncStatus = :pendingStatus")
    suspend fun markAllProjectsForMigration(pendingStatus: String = SyncStatus.PENDING_UPLOAD)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY isDefault DESC, name ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE isDefault = 0 ORDER BY name ASC")
    suspend fun getCustomCategoriesOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE isDefault = 0 AND syncStatus != :syncedStatus ORDER BY name ASC")
    suspend fun getUnsyncedCustomCategoriesOnce(syncedStatus: String = SyncStatus.SYNCED): List<CategoryEntity>

    @Query("UPDATE categories SET syncStatus = :syncStatus WHERE id = :categoryId")
    suspend fun updateCategorySyncStatus(categoryId: Long, syncStatus: String)

    @Query("UPDATE categories SET syncId = :syncId, syncStatus = :syncStatus WHERE id = :categoryId")
    suspend fun updateCategorySyncIdAndStatus(categoryId: Long, syncId: String, syncStatus: String)

    @Query("UPDATE categories SET syncStatus = :pendingStatus WHERE isDefault = 0")
    suspend fun markAllCustomCategoriesForMigration(pendingStatus: String = SyncStatus.PENDING_UPLOAD)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun getCategoryCount(): Int

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Delete
    suspend fun deleteCategory(category: CategoryEntity)
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun observeAllSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: SupplierEntity): Long

    @Update
    suspend fun updateSupplier(supplier: SupplierEntity)

    @Query("DELETE FROM suppliers")
    suspend fun deleteAllSuppliers()
}

@Dao
interface ExpenseDao {
    @Transaction
    @Query("SELECT * FROM expenses ORDER BY expenseDateMillis DESC, createdAt DESC")
    fun observeAllExpensesWithDetails(): Flow<List<ExpenseWithDetails>>

    @Transaction
    @Query("SELECT * FROM expenses ORDER BY expenseDateMillis DESC, createdAt DESC")
    suspend fun getAllExpensesWithDetailsOnce(): List<ExpenseWithDetails>

    @Transaction
    @Query("SELECT * FROM expenses WHERE syncStatus != :syncedStatus ORDER BY updatedAt ASC")
    suspend fun getUnsyncedExpensesWithDetailsOnce(syncedStatus: String = SyncStatus.SYNCED): List<ExpenseWithDetails>

    @Query("UPDATE expenses SET syncStatus = :syncStatus WHERE id = :expenseId")
    suspend fun updateExpenseSyncStatus(expenseId: Long, syncStatus: String)

    @Query("UPDATE expenses SET syncId = :syncId, syncStatus = :syncStatus WHERE id = :expenseId")
    suspend fun updateExpenseSyncIdAndStatus(expenseId: Long, syncId: String, syncStatus: String)

    @Query("UPDATE expenses SET syncStatus = :syncStatus WHERE syncId = :syncId")
    suspend fun updateExpenseSyncStatusBySyncId(syncId: String, syncStatus: String)

    @Query("UPDATE expenses SET syncStatus = :pendingStatus")
    suspend fun markAllExpensesForMigration(pendingStatus: String = SyncStatus.PENDING_UPLOAD)

    @Transaction
    @Query("SELECT * FROM expenses WHERE syncId = :syncId LIMIT 1")
    suspend fun getExpenseBySyncId(syncId: String): ExpenseWithDetails?

    @Transaction
    @Query("SELECT * FROM expenses WHERE projectId = :projectId ORDER BY expenseDateMillis DESC, createdAt DESC")
    fun observeExpensesForProject(projectId: Long): Flow<List<ExpenseWithDetails>>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    fun observeExpenseById(expenseId: Long): Flow<ExpenseWithDetails?>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    suspend fun getExpenseById(expenseId: Long): ExpenseWithDetails?

    @Query("SELECT COUNT(*) FROM expenses WHERE projectId = :projectId")
    suspend fun countExpensesForProject(projectId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpenseById(expenseId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ExpenseItemEntity>)

    @Query("DELETE FROM expense_items WHERE expenseId = :expenseId")
    suspend fun deleteItemsForExpense(expenseId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaymentRecord(payment: PaymentRecordEntity): Long

    @Query("DELETE FROM payment_records WHERE expenseId = :expenseId")
    suspend fun deletePaymentsForExpense(expenseId: Long)

    @Transaction
    suspend fun saveExpenseWithItems(
        expense: ExpenseEntity,
        items: List<ExpenseItemEntity>,
        recordInitialPayment: Boolean
    ): Long {
        val expenseId = if (expense.id == 0L) {
            insertExpense(expense)
        } else {
            updateExpense(expense)
            deleteItemsForExpense(expense.id)
            expense.id
        }
        val linkedItems = items.map { it.copy(id = 0L, expenseId = expenseId) }
        insertItems(linkedItems)

        if (recordInitialPayment && expense.paidAmount > 0.0) {
            deletePaymentsForExpense(expenseId)
            insertPaymentRecord(
                PaymentRecordEntity(
                    expenseId = expenseId,
                    amount = expense.paidAmount,
                    paymentDateMillis = expense.expenseDateMillis,
                    paymentMethod = expense.paymentMethod,
                    referenceNote = expense.referenceNumber
                )
            )
        } else if (expense.paidAmount <= 0.0) {
            deletePaymentsForExpense(expenseId)
        }
        return expenseId
    }
}

@Dao
interface LocalUserDao {
    @Query("SELECT * FROM local_users WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalUserEntity?

    @Query("SELECT * FROM local_users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun getByEmail(email: String): LocalUserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: LocalUserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: LocalUserEntity)

    @Update
    suspend fun updateUser(user: LocalUserEntity)

    @Query("DELETE FROM local_users WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CustomCurrencyDao {
    @Query("SELECT * FROM custom_currencies ORDER BY code ASC")
    fun observeAll(): Flow<List<CustomCurrencyEntity>>

    @Query("SELECT * FROM custom_currencies ORDER BY code ASC")
    suspend fun getAllOnce(): List<CustomCurrencyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(currency: CustomCurrencyEntity)

    @Query("DELETE FROM custom_currencies WHERE code = :code")
    suspend fun deleteByCode(code: String)
}

