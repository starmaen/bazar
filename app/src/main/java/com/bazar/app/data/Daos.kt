package com.bazar.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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
        "SELECT COALESCE(SUM(i.net), 0) FROM invoices i WHERE i.type = :type AND i.date BETWEEN :from AND :to"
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
            "FROM entry_lines l GROUP BY l.accountId"
    )
    suspend fun balancesAll(): List<AccountBalance>

    @Query(
        "SELECT e.id AS entryId, e.date AS date, e.description AS description, e.refType AS refType, e.refId AS refId, " +
            "l.debit AS debit, l.credit AS credit FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE l.accountId = :accountId AND e.date >= :from AND e.date <= :to ORDER BY e.date, e.id, l.id"
    )
    suspend fun statement(accountId: Long, from: Long, to: Long): List<StatementLine>

    @Query(
        "SELECT e.id AS entryId, e.date AS date, e.description AS description, e.refType AS refType, e.refId AS refId, " +
            "l.debit AS debit, l.credit AS credit FROM entry_lines l INNER JOIN entries e ON e.id = l.entryId " +
            "WHERE l.accountId = :accountId ORDER BY e.date, e.id, l.id"
    )
    suspend fun statementAll(accountId: Long): List<StatementLine>

    @Query(
        "SELECT COALESCE(SUM(l.debit), 0) - COALESCE(SUM(l.credit), 0) FROM entry_lines l WHERE l.accountId = :accountId"
    )
    suspend fun accountBalance(accountId: Long): Double

    @Query("SELECT l.accountId AS accountId, COALESCE(SUM(l.debit), 0) - COALESCE(SUM(l.credit), 0) AS debit, 0.0 AS credit FROM entry_lines l GROUP BY l.accountId")
    fun observeAccountBalances(): Flow<List<AccountBalance>>

    @Query("DELETE FROM entry_lines WHERE entryId IN (SELECT id FROM entries WHERE refType = :refType AND refId = :refId)")
    suspend fun deleteLinesByRef(refType: String, refId: Long)

    @Query("DELETE FROM entries WHERE refType = :refType AND refId = :refId")
    suspend fun deleteEntriesByRef(refType: String, refId: Long)
}
