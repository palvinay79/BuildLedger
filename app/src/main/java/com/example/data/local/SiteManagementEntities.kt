package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object MaterialTxType {
    const val PURCHASE = "PURCHASE"
    const val CONSUME = "CONSUME"

    fun label(type: String): String = when (type) {
        PURCHASE -> "Stock In"
        CONSUME -> "Consumed"
        else -> type
    }
}

object WorkerRoleType {
    const val WORKER = "WORKER"
    const val CONTRACTOR = "CONTRACTOR"

    fun label(type: String): String = when (type) {
        CONTRACTOR -> "Contractor"
        else -> "Worker"
    }
}

object PayType {
    const val DAILY_WAGE = "DAILY_WAGE"
    const val CONTRACT_RATE = "CONTRACT_RATE"

    fun label(type: String): String = when (type) {
        CONTRACT_RATE -> "Contract Rate"
        else -> "Daily Wage"
    }
}

object AttendanceStatus {
    const val PRESENT = "PRESENT"
    const val HALF_DAY = "HALF_DAY"
    const val ABSENT = "ABSENT"

    fun weightFor(status: String): Double = when (status) {
        PRESENT -> 1.0
        HALF_DAY -> 0.5
        else -> 0.0
    }

    fun shortLabel(status: String): String = when (status) {
        PRESENT -> "Present"
        HALF_DAY -> "Half Day"
        ABSENT -> "Absent"
        else -> "Unmarked"
    }
}

object WorkerPaymentType {
    const val ADVANCE = "ADVANCE"
    const val WAGE_PAYMENT = "WAGE_PAYMENT"

    fun label(type: String): String = when (type) {
        ADVANCE -> "Advance"
        else -> "Wage Payment"
    }
}

@Entity(
    tableName = "material_items",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class MaterialItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val unit: String,
    val iconKey: String = "misc",
    val lowStockThreshold: Double = 0.0,
    val defaultSupplier: String = "",
    val lastUnitPrice: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "material_transactions",
    foreignKeys = [
        ForeignKey(
            entity = MaterialItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["materialId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["materialId"]),
        Index(value = ["projectId"])
    ]
)
data class MaterialTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val materialId: Long,
    val projectId: Long,
    val type: String,
    val quantity: Double,
    val unitPrice: Double = 0.0,
    val totalCost: Double = 0.0,
    val supplierName: String = "",
    val transactionDateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "workers",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class WorkerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val phone: String = "",
    val trade: String = "General Labour",
    val roleType: String = WorkerRoleType.WORKER,
    val payType: String = PayType.DAILY_WAGE,
    val rate: Double = 0.0,
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "worker_attendance",
    foreignKeys = [
        ForeignKey(
            entity = WorkerEntity::class,
            parentColumns = ["id"],
            childColumns = ["workerId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["workerId", "dateKey"], unique = true),
        Index(value = ["projectId"])
    ]
)
data class WorkerAttendanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workerId: Long,
    val projectId: Long,
    val dateKey: String,
    val dateMillis: Long,
    val status: String,
    val dayWeight: Double,
    val overtimeBonus: Double = 0.0,
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "worker_payments",
    foreignKeys = [
        ForeignKey(
            entity = WorkerEntity::class,
            parentColumns = ["id"],
            childColumns = ["workerId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["workerId"]),
        Index(value = ["projectId"])
    ]
)
data class WorkerPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workerId: Long,
    val projectId: Long,
    val paymentType: String,
    val amount: Double,
    val paymentDateMillis: Long = System.currentTimeMillis(),
    val paymentMethod: String = "Cash",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
