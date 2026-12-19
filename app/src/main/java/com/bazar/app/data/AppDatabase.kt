package com.bazar.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Settings::class, Customer::class, Supplier::class, Warehouse::class, Item::class,
        Stock::class, StockMovement::class, Invoice::class, InvoiceItem::class, Payment::class,
        Account::class, Entry::class, EntryLine::class,
        ConsignmentLot::class, ConsignmentLine::class, ConsignmentEvent::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun customerDao(): CustomerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun warehouseDao(): WarehouseDao
    abstract fun itemDao(): ItemDao
    abstract fun stockDao(): StockDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun paymentDao(): PaymentDao
    abstract fun accountDao(): AccountDao
    abstract fun entryDao(): EntryDao
    abstract fun consignmentDao(): ConsignmentDao

    companion object {
        const val DB_NAME = "bazar.db"

        /**
         * ترحيلات قاعدة البيانات. لا نستخدم الحذف التلقائي أبداً: أي تغيير مستقبلي في البنية
         * يجب أن يأتي بترحيل جديد هنا (MIGRATION_2_3 ...) حتى لا تضيع بيانات المستخدم.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `consignment_lots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`supplierId` INTEGER NOT NULL, `supplierName` TEXT NOT NULL, `receiptInvoiceId` INTEGER NOT NULL, " +
                        "`warehouseId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "`settledAt` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `consignment_lines` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`lotId` INTEGER NOT NULL, `itemName` TEXT NOT NULL, `receivedQty` REAL NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `consignment_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`lotId` INTEGER NOT NULL, `lineId` INTEGER NOT NULL, `type` TEXT NOT NULL, `qty` REAL NOT NULL, " +
                        "`date` INTEGER NOT NULL, `invoiceId` INTEGER NOT NULL, `note` TEXT NOT NULL)"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, DB_NAME
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }

        fun close() {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Exception) {
                }
                INSTANCE = null
            }
        }
    }
}
