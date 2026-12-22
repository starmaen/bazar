package com.bazar.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

private const val LINE_SUMMARY_SELECT =
    "SELECT l.id AS lineId, l.lotId AS lotId, l.itemName AS itemName, l.receivedQty AS received, " +
        "COALESCE(SUM(CASE WHEN e.type = 'SALE' THEN e.qty END), 0) AS sold, " +
        "COALESCE(SUM(CASE WHEN e.type = 'RETURN' THEN e.qty END), 0) AS returned, " +
        "COALESCE(SUM(CASE WHEN e.type = 'SPOIL' THEN e.qty END), 0) AS spoiled " +
        "FROM consignment_lines l INNER JOIN consignment_lots t ON t.id = l.lotId " +
        "LEFT JOIN consignment_events e ON e.lineId = l.id "

private const val LINE_VIEW_SELECT =
    "SELECT l.id AS lineId, l.lotId AS lotId, l.itemName AS itemName, t.supplierId AS supplierId, " +
        "t.supplierName AS supplierName, t.warehouseId AS warehouseId, t.date AS date, l.receivedQty AS received, " +
        "COALESCE(SUM(CASE WHEN e.type = 'SALE' THEN e.qty END), 0) AS sold, " +
        "COALESCE(SUM(CASE WHEN e.type = 'RETURN' THEN e.qty END), 0) AS returned, " +
        "COALESCE(SUM(CASE WHEN e.type = 'SPOIL' THEN e.qty END), 0) AS spoiled " +
        "FROM consignment_lines l INNER JOIN consignment_lots t ON t.id = l.lotId " +
        "LEFT JOIN consignment_events e ON e.lineId = l.id "

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    fun observe(): Flow<Settings?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun get(): Settings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(s: Settings)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name")
    fun observeAll(): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY name")
    suspend fun getAll(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): Customer?

    @Insert
    suspend fun insert(c: Customer): Long

    @Update
    suspend fun update(c: Customer)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY name")
    fun observeAll(): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers ORDER BY name")
    suspend fun getAll(): List<Supplier>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun getById(id: Long): Supplier?

    @Insert
    suspend fun insert(s: Supplier): Long

    @Update
    suspend fun update(s: Supplier)

    @Query("DELETE FROM suppliers WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface WarehouseDao {
    @Query("SELECT * FROM warehouses ORDER BY id")
    fun observeAll(): Flow<List<Warehouse>>

    @Query("SELECT * FROM warehouses ORDER BY id")
    suspend fun getAll(): List<Warehouse>

    @Insert
    suspend fun insert(w: Warehouse): Long

    @Query("DELETE FROM warehouses WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items ORDER BY name")
    fun observeAll(): Flow<List<Item>>

    @Query("SELECT * FROM items ORDER BY name")
    suspend fun getAll(): List<Item>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun getById(id: Long): Item?

    @Query("SELECT * FROM items WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): Item?

    @Insert
    suspend fun insert(i: Item): Long

    @Update
    suspend fun update(i: Item)

    @Query("UPDATE items SET cost = :cost WHERE id = :id")
    suspend fun updateCost(id: Long, cost: Double)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface StockDao {
    @Query(
        "SELECT i.id AS itemId, i.name AS name, i.cost AS cost, :warehouseId AS warehouseId, " +
            "COALESCE(s.qty, 0) AS qty FROM items i LEFT JOIN stock s ON s.itemId = i.id AND s.warehouseId = :warehouseId ORDER BY i.name"
    )
    fun observeRows(warehouseId: Long): Flow<List<StockRow>>

    @Query(
        "SELECT i.id AS itemId, i.name AS name, i.cost AS cost, s.warehouseId AS warehouseId, s.qty AS qty " +
            "FROM stock s INNER JOIN items i ON i.id = s.itemId WHERE s.qty != 0 ORDER BY i.name"
    )
    fun observeAllStock(): Flow<List<StockRow>>

    @Query(
        "SELECT i.id AS itemId, i.name AS name, i.cost AS cost, :warehouseId AS warehouseId, " +
            "COALESCE(s.qty, 0) AS qty FROM items i LEFT JOIN stock s ON s.itemId = i.id AND s.warehouseId = :warehouseId ORDER BY i.name"
    )
    suspend fun rows(warehouseId: Long): List<StockRow>

    @Query("SELECT * FROM stock WHERE itemId = :itemId AND warehouseId = :warehouseId")
    suspend fun get(itemId: Long, warehouseId: Long): Stock?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(s: Stock)

    @Query("SELECT COALESCE(SUM(s.qty * i.cost), 0) FROM stock s INNER JOIN items i ON i.id = s.itemId")
    suspend fun totalValue(): Double

    @Query("UPDATE stock SET qty = qty + :delta WHERE itemId = :itemId AND warehouseId = :warehouseId")
    suspend fun addQty(itemId: Long, warehouseId: Long, delta: Double)

    @Query("SELECT COALESCE(SUM(qty), 0) FROM stock WHERE itemId = :itemId")
    suspend fun qtyOfItem(itemId: Long): Double
}

@Dao
interface StockMovementDao {
    @Query("SELECT * FROM stock_movements ORDER BY date DESC, id DESC LIMIT 500")
    fun observeAll(): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements WHERE refType = :refType AND refId = :refId")
    suspend fun getByRef(refType: String, refId: Long): List<StockMovement>

    @Insert
    suspend fun insert(m: StockMovement): Long

    @Query("DELETE FROM stock_movements WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface InvoiceDao {
    @Query("SELECT * FROM invoices ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<Invoice>>

    @Query("SELECT * FROM invoices WHERE type = :type ORDER BY date DESC, id DESC")
    fun observeByType(type: String): Flow<List<Invoice>>

    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun getById(id: Long): Invoice?

    @Query("SELECT COUNT(*) FROM invoices WHERE number LIKE :prefix || '%'")
    suspend fun countByPrefix(prefix: String): Int

    @Query("SELECT number FROM invoices WHERE number LIKE :prefix || '%'")
    suspend fun numbersByPrefix(prefix: String): List<String>

    @Query("SELECT * FROM invoices WHERE type = 'SALE' AND customerId = :customerId ORDER BY date, id")
    suspend fun salesOfCustomer(customerId: Long): List<Invoice>

    @Query("SELECT * FROM invoices WHERE type = 'PURCHASE' AND mode != 'CONSIGNMENT' AND supplierId = :supplierId ORDER BY date, id")
    suspend fun purchasesOfSupplier(supplierId: Long): List<Invoice>

    @Insert
    suspend fun insert(i: Invoice): Long

    @Update
    suspend fun update(i: Invoice)

    @Query("DELETE FROM invoices WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId ORDER BY seq")
    suspend fun items(invoiceId: Long): List<InvoiceItem>

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId ORDER BY seq")
    fun observeItems(invoiceId: Long): Flow<List<InvoiceItem>>

    @Insert
    suspend fun insertItems(items: List<InvoiceItem>)

    @Query("DELETE FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun deleteItems(invoiceId: Long)

    @Query(
        "SELECT COALESCE(SUM(CASE WHEN i.type = 'SALE' AND i.mode = 'COMMISSION' THEN i.subtotal - i.sellerDiscount ELSE i.net END), 0) " +
            "FROM invoices i WHERE i.type = :type AND i.date BETWEEN :from AND :to"
    )
    fun observeSumByType(type: String, from: Long, to: Long): Flow<Double>
}

@Dao
interface PaymentDao {
    @Query("SELECT * FROM payments WHERE invoiceId = :invoiceId ORDER BY dueDate, id")
    fun observeByInvoice(invoiceId: Long): Flow<List<Payment>>

    @Query("SELECT * FROM payments WHERE invoiceId = :invoiceId ORDER BY dueDate, id")
    suspend fun getByInvoice(invoiceId: Long): List<Payment>

    @Query("SELECT * FROM payments WHERE id = :id")
    suspend fun getById(id: Long): Payment?

    @Query(
        "SELECT p.* FROM payments p INNER JOIN invoices i ON i.id = p.invoiceId " +
            "WHERE p.paid = 0 ORDER BY p.dueDate"
    )
    fun observeUnpaid(): Flow<List<Payment>>

    @Insert
    suspend fun insert(p: Payment): Long

    @Insert
    suspend fun insertAll(list: List<Payment>)

    @Update
    suspend fun update(p: Payment)

    @Query("DELETE FROM payments WHERE invoiceId = :invoiceId AND paid = 0")
    suspend fun deleteUnpaid(invoiceId: Long)

    @Query("DELETE FROM payments WHERE invoiceId = :invoiceId")
    suspend fun deleteByInvoice(invoiceId: Long)

    @Query("DELETE FROM payments WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM payments ORDER BY dueDate DESC, id DESC")
    fun observeAll(): Flow<List<Payment>>
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY code, id")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM accounts ORDER BY code, id")
    suspend fun getAll(): List<Account>

    @Query("SELECT * FROM accounts WHERE code = :code LIMIT 1")
    suspend fun getByCode(code: String): Account?

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: Long): Account?

    @Insert
    suspend fun insert(a: Account): Long

    @Update
    suspend fun update(a: Account)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE accounts SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)
}

@Dao
interface EntryDao {
    @Insert
    suspend fun insertEntry(e: Entry): Long

    @Insert
    suspend fun insertLines(lines: List<EntryLine>)

    @Query("DELETE FROM entry_lines WHERE entryId = :entryId")
    suspend fun deleteLines(entryId: Long)

    @Query("DELETE FROM entries WHERE id = :entryId")
    suspend fun deleteEntry(entryId: Long)

    @Query("SELECT * FROM entries WHERE refType = :refType AND refId = :refId")
    suspend fun getByRef(refType: String, refId: Long): List<Entry>

    @Query("SELECT COUNT(*) FROM entries WHERE refType = :refType AND year = :year")
    suspend fun countByRefTypeAndYear(refType: String, year: Int): Int

    @Transaction
    @Query("SELECT * FROM entries ORDER BY date DESC, id DESC LIMIT 300")
    fun observeRecent(): Flow<List<EntryWithLines>>

    @Transaction
    @Query("SELECT * FROM entries WHERE date >= :from AND date <= :to ORDER BY date, id")
    suspend fun entriesBetween(from: Long, to: Long): List<EntryWithLines>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun entryWithLines(id: Long): EntryWithLines?

    @Query("SELECT * FROM entry_lines WHERE entryId = :entryId")
    suspend fun linesOf(entryId: Long): List<EntryLine>

    @Query(
        "SELECT l.accountId AS accountId, COALESCE(SUM(l.debit), 0) AS debit, COALESCE(SUM(l.credit), 0) AS credit " +
            "FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE e.date >= :from AND e.date <= :to GROUP BY l.accountId"
    )
    suspend fun balancesBetween(from: Long, to: Long): List<AccountBalance>

    @Query(
        "SELECT l.accountId AS accountId, COALESCE(SUM(l.debit), 0) AS debit, COALESCE(SUM(l.credit), 0) AS credit " +
            "FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId WHERE e.refType != 'ROLLOVER' GROUP BY l.accountId"
    )
    suspend fun balancesAll(): List<AccountBalance>

    // الميزانية: مجموع كل الحركات حتى تاريخ معين، دون قيود الترحيل (حتى لا تُحسب الأرصدة مرتين)
    @Query(
        "SELECT l.accountId AS accountId, COALESCE(SUM(l.debit), 0) AS debit, COALESCE(SUM(l.credit), 0) AS credit " +
            "FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE e.date <= :to AND e.refType != 'ROLLOVER' GROUP BY l.accountId"
    )
    suspend fun balancesUpTo(to: Long): List<AccountBalance>

    @Query(
        "SELECT e.id AS entryId, e.date AS date, e.description AS description, e.refType AS refType, e.refId AS refId, " +
            "l.debit AS debit, l.credit AS credit FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE l.accountId = :accountId AND e.date >= :from AND e.date <= :to ORDER BY e.date, e.id, l.id"
    )
    suspend fun statement(accountId: Long, from: Long, to: Long): List<StatementLine>

    @Query(
        "SELECT e.id AS entryId, e.date AS date, e.description AS description, e.refType AS refType, e.refId AS refId, " +
            "l.debit AS debit, l.credit AS credit FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE l.accountId = :accountId AND e.refType != 'ROLLOVER' ORDER BY e.date, e.id, l.id"
    )
    suspend fun statementAll(accountId: Long): List<StatementLine>

    @Query(
        "SELECT COALESCE(SUM(l.debit), 0) - COALESCE(SUM(l.credit), 0) FROM entry_lines l " +
            "INNER JOIN entries e ON e.id = l.entryId WHERE l.accountId = :accountId AND e.refType != 'ROLLOVER'"
    )
    suspend fun accountBalance(accountId: Long): Double

    @Query(
        "SELECT l.accountId AS accountId, COALESCE(SUM(l.debit), 0) - COALESCE(SUM(l.credit), 0) AS debit, 0.0 AS credit " +
            "FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId WHERE e.refType != 'ROLLOVER' GROUP BY l.accountId"
    )
    fun observeAccountBalances(): Flow<List<AccountBalance>>

    @Query("DELETE FROM entry_lines WHERE entryId IN (SELECT id FROM entries WHERE refType = :refType AND refId = :refId)")
    suspend fun deleteLinesByRef(refType: String, refId: Long)

    @Query("DELETE FROM entries WHERE refType = :refType AND refId = :refId")
    suspend fun deleteEntriesByRef(refType: String, refId: Long)
}

@Dao
interface ConsignmentDao {
    @Insert
    suspend fun insertLot(l: ConsignmentLot): Long

    @Update
    suspend fun updateLot(l: ConsignmentLot)

    @Insert
    suspend fun insertLines(lines: List<ConsignmentLine>): List<Long>

    @Insert
    suspend fun insertEvent(e: ConsignmentEvent): Long

    @Query("SELECT * FROM consignment_lots ORDER BY status ASC, date DESC, id DESC")
    fun observeLots(): Flow<List<ConsignmentLot>>

    @Query("SELECT * FROM consignment_lots WHERE id = :id")
    fun observeLot(id: Long): Flow<ConsignmentLot?>

    @Query("SELECT * FROM consignment_lots WHERE id = :id")
    suspend fun lot(id: Long): ConsignmentLot?

    @Query("SELECT * FROM consignment_lots WHERE receiptInvoiceId = :invoiceId LIMIT 1")
    suspend fun lotByReceipt(invoiceId: Long): ConsignmentLot?

    @Query(LINE_SUMMARY_SELECT + "WHERE l.lotId = :lotId GROUP BY l.id ORDER BY l.id")
    suspend fun lineSummaries(lotId: Long): List<LineSummary>

    @Query(LINE_SUMMARY_SELECT + "WHERE l.lotId = :lotId GROUP BY l.id ORDER BY l.id")
    fun observeLineSummaries(lotId: Long): Flow<List<LineSummary>>

    @Query(LINE_SUMMARY_SELECT + "GROUP BY l.id ORDER BY l.id")
    fun observeAllLineSummaries(): Flow<List<LineSummary>>

    @Query(LINE_SUMMARY_SELECT + "WHERE l.id = :lineId GROUP BY l.id")
    suspend fun lineSummary(lineId: Long): LineSummary?

    @Query(
        LINE_SUMMARY_SELECT +
            "WHERE t.supplierId = :supplierId AND t.status = 'OPEN' AND l.itemName = :name GROUP BY l.id ORDER BY t.date, l.id"
    )
    suspend fun openLines(supplierId: Long, name: String): List<LineSummary>

    @Query(
        LINE_SUMMARY_SELECT +
            "WHERE t.supplierId = :supplierId AND t.status = 'OPEN' GROUP BY l.id ORDER BY l.itemName"
    )
    fun observeOpenLinesOfSupplier(supplierId: Long): Flow<List<LineSummary>>

    @Query(LINE_VIEW_SELECT + "WHERE t.status = 'OPEN' GROUP BY l.id ORDER BY t.supplierName, l.itemName")
    fun observeLineViews(): Flow<List<ConsLineView>>

    @Query(
        "SELECT 'ENTRY' AS kind, t.date AS date, t.supplierId AS supplierId, t.supplierName AS supplierName, " +
            "l.itemName AS itemName, l.receivedQty AS qty, t.id AS lotId, t.receiptInvoiceId AS invoiceId, " +
            "'استلام أمانة' AS note, l.id AS sortId " +
            "FROM consignment_lines l INNER JOIN consignment_lots t ON t.id = l.lotId " +
            "UNION ALL " +
            "SELECT e.type AS kind, e.date AS date, t.supplierId AS supplierId, t.supplierName AS supplierName, " +
            "l.itemName AS itemName, e.qty AS qty, t.id AS lotId, e.invoiceId AS invoiceId, e.note AS note, e.id AS sortId " +
            "FROM consignment_events e INNER JOIN consignment_lots t ON t.id = e.lotId " +
            "INNER JOIN consignment_lines l ON l.id = e.lineId " +
            "ORDER BY date DESC, sortId DESC"
    )
    fun observeMoves(): Flow<List<ConsMoveRow>>

    @Query("SELECT * FROM consignment_events WHERE lotId = :lotId ORDER BY date DESC, id DESC")
    fun observeEvents(lotId: Long): Flow<List<ConsignmentEvent>>

    @Query("SELECT * FROM consignment_events WHERE lotId = :lotId ORDER BY date, id")
    suspend fun events(lotId: Long): List<ConsignmentEvent>

    @Query("SELECT * FROM consignment_events WHERE id = :id")
    suspend fun event(id: Long): ConsignmentEvent?

    @Query("DELETE FROM consignment_events WHERE id = :id")
    suspend fun deleteEvent(id: Long)

    @Query("SELECT COUNT(*) FROM consignment_events WHERE lotId = :lotId")
    suspend fun eventCount(lotId: Long): Int

    @Query("DELETE FROM consignment_events WHERE invoiceId = :invoiceId AND type = 'SALE'")
    suspend fun deleteSaleEvents(invoiceId: Long)

    @Query(
        "SELECT COUNT(*) FROM consignment_events e INNER JOIN consignment_lots t ON t.id = e.lotId " +
            "WHERE e.invoiceId = :invoiceId AND e.type = 'SALE' AND t.status = 'SETTLED'"
    )
    suspend fun settledSaleEvents(invoiceId: Long): Int

    @Query("DELETE FROM consignment_events WHERE lotId = :lotId AND type = 'RETURN' AND note = :note")
    suspend fun deleteAutoReturns(lotId: Long, note: String)

    @Query("DELETE FROM consignment_lines WHERE lotId = :lotId")
    suspend fun deleteLines(lotId: Long)

    @Query("DELETE FROM consignment_lots WHERE id = :lotId")
    suspend fun deleteLot(lotId: Long)
}

@Dao
interface VoucherDao {
    @Insert
    suspend fun insert(v: Voucher): Long

    @Query("SELECT * FROM vouchers ORDER BY date DESC, id DESC")
    fun observeAll(): Flow<List<Voucher>>

    @Query("SELECT * FROM vouchers WHERE partyType = :partyType AND partyId = :partyId ORDER BY date DESC, id DESC")
    fun observeOfParty(partyType: String, partyId: Long): Flow<List<Voucher>>

    @Query("SELECT * FROM vouchers WHERE id = :id")
    suspend fun getById(id: Long): Voucher?

    @Query("SELECT * FROM vouchers WHERE invoiceId = :invoiceId")
    suspend fun ofInvoice(invoiceId: Long): List<Voucher>

    @Query("SELECT number FROM vouchers WHERE number LIKE :prefix || '%'")
    suspend fun numbersByPrefix(prefix: String): List<String>

    @Query("DELETE FROM vouchers WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertAlloc(a: VoucherAlloc): Long

    @Query("SELECT * FROM voucher_allocs WHERE voucherId = :voucherId")
    suspend fun allocs(voucherId: Long): List<VoucherAlloc>

    @Query("DELETE FROM voucher_allocs WHERE voucherId = :voucherId")
    suspend fun deleteAllocs(voucherId: Long)
}
