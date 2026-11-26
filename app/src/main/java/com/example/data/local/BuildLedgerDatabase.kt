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
        CustomCurrencyEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class BuildLedgerDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun categoryDao(): CategoryDao
    abstract fun supplierDao(): SupplierDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun localUserDao(): LocalUserDao
    abstract fun customCurrencyDao(): CustomCurrencyDao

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
                    .addMigrations(MIGRATION_1_2)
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
