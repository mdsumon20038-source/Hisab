package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ShopProfileEntity::class,
        MedicineEntity::class,
        BatchEntity::class,
        PurchaseEntity::class,
        SaleInvoiceEntity::class,
        SaleItemEntity::class,
        CustomerEntity::class,
        CustomerPaymentEntity::class,
        SupplierEntity::class,
        SupplierPaymentEntity::class,
        ReturnDamageEntity::class,
        ExpenseEntity::class,
        EmployeeEntity::class,
        ReminderSettingsEntity::class,
        SentReminderLogEntity::class,
        BackupHistoryEntity::class,
        AuditLogEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class PharmacyDatabase : RoomDatabase() {
    abstract fun pharmacyDao(): PharmacyDao

    companion object {
        @Volatile
        private var INSTANCE: PharmacyDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medicines ADD COLUMN unitsPerStrip INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE medicines ADD COLUMN stripsPerBox INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE medicines ADD COLUMN rackLocation TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): PharmacyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PharmacyDatabase::class.java,
                    "pharmacy_smart_manager.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
