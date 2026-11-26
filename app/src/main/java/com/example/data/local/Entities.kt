package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.util.UUID

object PaymentStatus {
    const val PAID = "PAID"
    const val PARTIALLY_PAID = "PARTIALLY_PAID"
    const val UNPAID = "UNPAID"

    val all = listOf(PAID, PARTIALLY_PAID, UNPAID)

    fun label(status: String): String = when (status) {
        PAID -> "Paid"
        PARTIALLY_PAID -> "Partially Paid"
        UNPAID -> "Unpaid"
        else -> status
    }
}

object SyncStatus {
    const val LOCAL = "LOCAL"
    const val PENDING_UPLOAD = "PENDING_UPLOAD"
    const val SYNCED = "SYNCED"
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val name: String,
    val projectType: String,
    val address: String,
    val clientName: String,
    val contactNumber: String,
    val startDateMillis: Long,
    val expectedCompletionDateMillis: Long,
    val estimatedBudget: Double,
    val currencyCode: String = "USD",
    val description: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncStatus.LOCAL
)

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val name: String,
    val iconKey: String = "category",
    val colorHex: Long = 0xFFC8521D,
    val isDefault: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncStatus.LOCAL
)

@Entity(
    tableName = "suppliers",
    indices = [Index(value = ["name"])]
)
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val name: String,
    val contactNumber: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncStatus.LOCAL
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["projectId"]),
        Index(value = ["categoryId"]),
        Index(value = ["supplierId"]),
        Index(value = ["expenseDateMillis"])
    ]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val projectId: Long,
    val categoryId: Long?,
    val categoryNameSnapshot: String,
    val supplierId: Long? = null,
    val supplierName: String = "",
    val supplierContact: String = "",
    val referenceNumber: String = "",
    val expenseDateMillis: Long,
    val title: String,
    val description: String = "",
    val subtotal: Double,
    val discount: Double = 0.0,
    val taxPercentage: Double = 0.0,
    val taxAmount: Double = 0.0,
    val transportationCharges: Double = 0.0,
    val totalAmount: Double,
    val paidAmount: Double,
    val paymentMethod: String = "Cash",
    val paymentStatus: String = PaymentStatus.PAID,
    val notes: String = "",
    val receiptImagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncStatus.LOCAL
) {
    val unpaidAmount: Double
        get() = (totalAmount - paidAmount).coerceAtLeast(0.0)
}

@Entity(
    tableName = "expense_items",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["expenseId"])]
)
data class ExpenseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val expenseId: Long = 0L,
    val itemName: String,
    val description: String = "",
    val quantity: Double,
    val unit: String,
    val ratePerUnit: Double,
    val lineTotal: Double
)

@Entity(
    tableName = "payment_records",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["expenseId"])]
)
data class PaymentRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val syncId: String = UUID.randomUUID().toString(),
    val expenseId: Long,
    val amount: Double,
    val paymentDateMillis: Long,
    val paymentMethod: String,
    val referenceNote: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncStatus.LOCAL
)

data class ExpenseWithDetails(
    @Embedded val expense: ExpenseEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "expenseId"
    )
    val items: List<ExpenseItemEntity>,
    @Relation(
        parentColumn = "projectId",
        entityColumn = "id"
    )
    val project: ProjectEntity?,
    @Relation(
        parentColumn = "categoryId",
        entityColumn = "id"
    )
    val category: CategoryEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "expenseId"
    )
    val payments: List<PaymentRecordEntity>
) {
    val displayCategoryName: String
        get() = category?.name ?: expense.categoryNameSnapshot.ifBlank { "Uncategorized" }

    val displayCategoryColor: Long
        get() = category?.colorHex ?: 0xFF607D8B

    val currencyCode: String
        get() = project?.currencyCode ?: "USD"
}

data class ProjectSummary(
    val project: ProjectEntity,
    val totalExpenses: Double,
    val paidExpenses: Double,
    val unpaidExpenses: Double,
    val expenseCount: Int
) {
    val remainingBudget: Double
        get() = project.estimatedBudget - totalExpenses

    val utilizationRatio: Float
        get() = if (project.estimatedBudget > 0.0) {
            (totalExpenses / project.estimatedBudget).toFloat()
        } else 0f

    val isOverBudget: Boolean
        get() = totalExpenses > project.estimatedBudget && project.estimatedBudget > 0.0
}

@Entity(
    tableName = "local_users",
    indices = [Index(value = ["email"], unique = true)]
)
data class LocalUserEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val fullName: String,
    val email: String,
    val countryIso: String,
    val countryFlag: String,
    val countryDialCode: String,
    val phoneNumber: String,
    val passwordHash: String,
    val passwordSalt: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_currencies")
data class CustomCurrencyEntity(
    @PrimaryKey val code: String,
    val symbol: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

