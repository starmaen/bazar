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
        ConsignmentLot::class, ConsignmentLine::class, ConsignmentEvent::class,
        Voucher::class, VoucherAlloc::class
    ],
    version = 5,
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
    abstract fun voucherDao(): VoucherDao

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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `vouchers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`number` TEXT NOT NULL, `kind` TEXT NOT NULL, `date` INTEGER NOT NULL, `partyType` TEXT NOT NULL, " +
                        "`partyId` INTEGER NOT NULL, `partyName` TEXT NOT NULL, `amount` REAL NOT NULL, `method` TEXT NOT NULL, " +
                        "`docNumber` TEXT NOT NULL, `docDate` INTEGER NOT NULL, `personName` TEXT NOT NULL, " +
                        "`invoiceId` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `voucher_allocs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`voucherId` INTEGER NOT NULL, `paymentId` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `paidToFarmer` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `directToFarmer` REAL NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `transportCost` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `laborCost` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `invoices` ADD COLUMN `otherCost` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `address` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `suppliers` ADD COLUMN `address` TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, DB_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { INSTANCE = it }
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
