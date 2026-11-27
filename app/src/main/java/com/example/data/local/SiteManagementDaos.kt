package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MaterialInventoryDao {
    @Query("SELECT * FROM material_items WHERE projectId = :projectId ORDER BY createdAt ASC, id ASC")
    fun observeMaterialsForProject(projectId: Long): Flow<List<MaterialItemEntity>>

    @Query("SELECT * FROM material_transactions WHERE projectId = :projectId ORDER BY transactionDateMillis DESC, id DESC")
    fun observeTransactionsForProject(projectId: Long): Flow<List<MaterialTransactionEntity>>

    @Query("SELECT COUNT(*) FROM material_items WHERE projectId = :projectId")
    suspend fun getMaterialCountForProject(projectId: Long): Int

    @Query("SELECT * FROM material_items WHERE id = :id LIMIT 1")
    suspend fun getMaterialById(id: Long): MaterialItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMaterial(item: MaterialItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMaterials(items: List<MaterialItemEntity>)

    @Update
    suspend fun updateMaterial(item: MaterialItemEntity)

    @Query("DELETE FROM material_items WHERE id = :id")
    suspend fun deleteMaterialById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: MaterialTransactionEntity): Long

    @Query("DELETE FROM material_transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)
}

@Dao
interface LabourDao {
    @Query("SELECT * FROM workers WHERE projectId = :projectId ORDER BY isActive DESC, roleType ASC, name COLLATE NOCASE ASC")
    fun observeWorkersForProject(projectId: Long): Flow<List<WorkerEntity>>

    @Query("SELECT * FROM worker_attendance WHERE projectId = :projectId ORDER BY dateMillis DESC, id DESC")
    fun observeAttendanceForProject(projectId: Long): Flow<List<WorkerAttendanceEntity>>

    @Query("SELECT * FROM worker_payments WHERE projectId = :projectId ORDER BY paymentDateMillis DESC, id DESC")
    fun observePaymentsForProject(projectId: Long): Flow<List<WorkerPaymentEntity>>

    @Query("SELECT * FROM worker_attendance WHERE workerId = :workerId AND dateKey = :dateKey LIMIT 1")
    suspend fun getAttendanceByWorkerAndDate(workerId: Long, dateKey: String): WorkerAttendanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorker(worker: WorkerEntity): Long

    @Update
    suspend fun updateWorker(worker: WorkerEntity)

    @Query("DELETE FROM workers WHERE id = :id")
    suspend fun deleteWorkerById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendance(attendance: WorkerAttendanceEntity): Long

    @Update
    suspend fun updateAttendance(attendance: WorkerAttendanceEntity)

    @Query("DELETE FROM worker_attendance WHERE id = :id")
    suspend fun deleteAttendanceById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: WorkerPaymentEntity): Long

    @Query("DELETE FROM worker_payments WHERE id = :id")
    suspend fun deletePaymentById(id: Long)
}
