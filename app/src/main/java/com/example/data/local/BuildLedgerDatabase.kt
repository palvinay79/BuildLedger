package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ProjectEntity::class,
        CategoryEntity::class,
        SupplierEntity::class,
        ExpenseEntity::class,
        ExpenseItemEntity::class,
        PaymentRecordEntity::class,
        LocalUserEntity::class,
        CustomCurrencyEntity::class,
        MaterialItemEntity::class,
        MaterialTransactionEntity::class,
        WorkerEntity::class,
        WorkerAttendanceEntity::class,
        WorkerPaymentEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class BuildLedgerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun categoryDao(): CategoryDao
    abstract fun supplierDao(): SupplierDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun localUserDao(): LocalUserDao
    abstract fun customCurrencyDao(): CustomCurrencyDao
    abstract fun materialInventoryDao(): MaterialInventoryDao
    abstract fun labourDao(): LabourDao

    companion object {
        @Volatile
        private var INSTANCE: BuildLedgerDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_users` (
                        `id` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `countryIso` TEXT NOT NULL,
                        `countryFlag` TEXT NOT NULL,
                        `countryDialCode` TEXT NOT NULL,
                        `phoneNumber` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `passwordSalt` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_users_email` ON `local_users` (`email`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_currencies` (
                        `code` TEXT NOT NULL,
                        `symbol` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`code`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `material_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `unit` TEXT NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `lowStockThreshold` REAL NOT NULL,
                        `defaultSupplier` TEXT NOT NULL,
                        `lastUnitPrice` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_material_items_projectId` ON `material_items` (`projectId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `material_transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `materialId` INTEGER NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `quantity` REAL NOT NULL,
                        `unitPrice` REAL NOT NULL,
                        `totalCost` REAL NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `transactionDateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`materialId`) REFERENCES `material_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_material_transactions_materialId` ON `material_transactions` (`materialId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_material_transactions_projectId` ON `material_transactions` (`projectId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `workers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `phone` TEXT NOT NULL,
                        `trade` TEXT NOT NULL,
                        `roleType` TEXT NOT NULL,
                        `payType` TEXT NOT NULL,
                        `rate` REAL NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_workers_projectId` ON `workers` (`projectId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `worker_attendance` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `workerId` INTEGER NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `dateMillis` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `dayWeight` REAL NOT NULL,
                        `overtimeBonus` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`workerId`) REFERENCES `workers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_worker_attendance_workerId_dateKey` ON `worker_attendance` (`workerId`, `dateKey`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_worker_attendance_projectId` ON `worker_attendance` (`projectId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `worker_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `workerId` INTEGER NOT NULL,
                        `projectId` INTEGER NOT NULL,
                        `paymentType` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `paymentDateMillis` INTEGER NOT NULL,
                        `paymentMethod` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`workerId`) REFERENCES `workers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_worker_payments_workerId` ON `worker_payments` (`workerId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_worker_payments_projectId` ON `worker_payments` (`projectId`)"
                )
            }
        }

        val DEFAULT_CATEGORIES: List<CategoryEntity> = listOf(
            CategoryEntity(name = "Cement", iconKey = "cement", colorHex = 0xFF607D8B, isDefault = true),
            CategoryEntity(name = "Sand", iconKey = "sand", colorHex = 0xFFD49A3A, isDefault = true),
            CategoryEntity(name = "Bricks", iconKey = "bricks", colorHex = 0xFFC8521D, isDefault = true),
            CategoryEntity(name = "Steel", iconKey = "steel", colorHex = 0xFF3E5C76, isDefault = true),
            CategoryEntity(name = "Gravel", iconKey = "gravel", colorHex = 0xFF7B6D65, isDefault = true),
            CategoryEntity(name = "Concrete", iconKey = "concrete", colorHex = 0xFF546E7A, isDefault = true),
            CategoryEntity(name = "Electrical", iconKey = "electrical", colorHex = 0xFFE6A100, isDefault = true),
            CategoryEntity(name = "Plumbing", iconKey = "plumbing", colorHex = 0xFF1976D2, isDefault = true),
            CategoryEntity(name = "Flooring", iconKey = "flooring", colorHex = 0xFF8D6E63, isDefault = true),
            CategoryEntity(name = "Paint", iconKey = "paint", colorHex = 0xFF8E24AA, isDefault = true),
            CategoryEntity(name = "Doors and Windows", iconKey = "doors", colorHex = 0xFF5D4037, isDefault = true),
            CategoryEntity(name = "Woodwork", iconKey = "woodwork", colorHex = 0xFFA16207, isDefault = true),
            CategoryEntity(name = "Labour", iconKey = "labour", colorHex = 0xFF2E7D5B, isDefault = true),
            CategoryEntity(name = "Contractor Payments", iconKey = "contractor", colorHex = 0xFF1565C0, isDefault = true),
            CategoryEntity(name = "Transportation", iconKey = "transport", colorHex = 0xFF00838F, isDefault = true),
            CategoryEntity(name = "Equipment Rental", iconKey = "equipment", colorHex = 0xFFD84315, isDefault = true),
            CategoryEntity(name = "Miscellaneous", iconKey = "misc", colorHex = 0xFF455A64, isDefault = true)
        )

        fun getInstance(context: Context): BuildLedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    BuildLedgerDatabase::class.java,
                    "buildledger_construction.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                INSTANCE?.categoryDao()?.insertAll(DEFAULT_CATEGORIES)
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
