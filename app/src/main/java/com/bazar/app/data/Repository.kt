package com.bazar.app.data

import androidx.room.withTransaction
import com.bazar.app.util.AccException
import com.bazar.app.util.endOfYear
import com.bazar.app.util.round2
import com.bazar.app.util.startOfNextYear
import com.bazar.app.util.startOfYear
import com.bazar.app.util.yearOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class Repository(val db: AppDatabase) {
    private val mutex = Mutex()
    private val settingsDao = db.settingsDao()
    private val customerDao = db.customerDao()
    private val supplierDao = db.supplierDao()
    private val warehouseDao = db.warehouseDao()
    private val itemDao = db.itemDao()
    private val stockDao = db.stockDao()
    private val stockMovementDao = db.stockMovementDao()
    private val invoiceDao = db.invoiceDao()
    private val paymentDao = db.paymentDao()
    private val accountDao = db.accountDao()
    private val entryDao = db.entryDao()

    private fun dr(accountId: Long, amount: Double, note: String = "") =
        EntryLine(accountId = accountId, debit = amount, note = note)

    private fun cr(accountId: Long, amount: Double, note: String = "") =
        EntryLine(accountId = accountId, credit = amount, note = note)

    private suspend fun accId(code: String): Long =
        accountDao.getByCode(code)?.id ?: throw AccException("الحساب $code غير موجود")

    // ---------------- Seed ----------------
    suspend fun ensureSeed() = mutex.withLock {
        if (settingsDao.get() == null) {
            settingsDao.save(Settings(fiscalYear = yearOf(System.currentTimeMillis())))
        }
        if (accountDao.getAll().isEmpty()) {
            val accounts = listOf(
                Account(code = AccCode.CASH, name = "الصندوق", type = AccType.ASSET, isSystem = true),
                Account(code = AccCode.INVENTORY, name = "المخزون (بضاعة)", type = AccType.ASSET, isSystem = true),
                Account(code = AccCode.OPENING_EQ, name = "أرصدة أول المدة", type = AccType.EQUITY, isSystem = true),
                Account(code = AccCode.RETAINED, name = "الأرباح المحتجزة", type = AccType.EQUITY, isSystem = true),
                Account(code = AccCode.SALES, name = "إيرادات المبيعات", type = AccType.REVENUE, isSystem = true),
                Account(code = AccCode.COMMISSION_REV, name = "إيرادات العمولة", type = AccType.REVENUE, isSystem = true),
                Account(code = AccCode.PURCH_DISC, name = "حسميات وخصومات مشتريات", type = AccType.REVENUE, isSystem = true),
                Account(code = AccCode.COGS, name = "تكلفة المبيعات", type = AccType.EXPENSE, isSystem = true),
                Account(code = "5100", name = "أجور نقل", type = AccType.EXPENSE, isSystem = true),
                Account(code = "5110", name = "أجور عمال", type = AccType.EXPENSE, isSystem = true),
                Account(code = "5120", name = "رواتب", type = AccType.EXPENSE, isSystem = true),
                Account(code = "5190", name = "مصروفات جانبية أخرى", type = AccType.EXPENSE, isSystem = true),
                Account(code = "1100", name = "ذمم الزبائن", type = AccType.ASSET, isSystem = true),
                Account(code = "2100", name = "ذمم الموردين", type = AccType.LIABILITY, isSystem = true)
            )
            accounts.forEach { accountDao.insert(it) }
            warehouseDao.insert(Warehouse(name = "المستودع الرئيسي"))
        }
    }

    // ---------------- Settings ----------------
    suspend fun saveSettings(s: Settings) = mutex.withLock { settingsDao.save(s.copy(id = 1)) }
    suspend fun settings(): Settings = settingsDao.get() ?: Settings()

    // ---------------- Customers ----------------
    suspend fun addCustomer(name: String, phone: String, category: String, opening: Double): Long =
        mutex.withLock {
            val accId = accountDao.insert(
                Account(code = "1100", name = "زبون: $name", type = AccType.ASSET, partyType = "CUSTOMER")
            )
            val id = customerDao.insert(
                Customer(name = name, phone = phone, category = category, openingBalance = opening, accountId = accId)
            )
            val acc = accountDao.getById(accId)!!
            accountDao.update(acc.copy(partyId = id))
            id
        }

    suspend fun updateCustomer(c: Customer) = mutex.withLock {
        customerDao.update(c)
        accountDao.rename(c.accountId, "زبون: ${c.name}")
    }

    suspend fun deleteCustomer(c: Customer): String? = mutex.withLock {
        if (entryDao.statementAll(c.accountId).isNotEmpty()) return@withLock "لا يمكن حذف زبون له حركات محاسبية"
        customerDao.delete(c.id)
        accountDao.delete(c.accountId)
        null
    }

    // ---------------- Suppliers ----------------
    suspend fun addSupplier(name: String, phone: String, category: String, opening: Double): Long =
        mutex.withLock {
            val accId = accountDao.insert(
                Account(code = "2100", name = "مورد: $name", type = AccType.LIABILITY, partyType = "SUPPLIER")
            )
            val id = supplierDao.insert(
                Supplier(name = name, phone = phone, category = category, openingBalance = opening, accountId = accId)
            )
            val acc = accountDao.getById(accId)!!
            accountDao.update(acc.copy(partyId = id))
            id
        }

    suspend fun updateSupplier(s: Supplier) = mutex.withLock {
        supplierDao.update(s)
        accountDao.rename(s.accountId, "مورد: ${s.name}")
    }

    suspend fun deleteSupplier(s: Supplier): String? = mutex.withLock {
        if (entryDao.statementAll(s.accountId).isNotEmpty()) return@withLock "لا يمكن حذف مورد له حركات محاسبية"
        supplierDao.delete(s.id)
        accountDao.delete(s.accountId)
        null
    }

    // ---------------- Warehouses & items ----------------
    suspend fun addWarehouse(name: String) = mutex.withLock { warehouseDao.insert(Warehouse(name = name)) }

    suspend fun deleteWarehouse(id: Long): String? = mutex.withLock {
        val rows = stockDao.rows(id)
        if (rows.any { it.qty != 0.0 }) return@withLock "لا يمكن حذف مستودع به أرصدة"
        warehouseDao.delete(id)
        null
    }

    suspend fun addItem(name: String, cost: Double, warehouseId: Long, openingQty: Double): Long =
        mutex.withLock {
            val id = itemDao.insert(Item(name = name.trim(), cost = cost))
            if (openingQty != 0.0) {
                stockDao.upsert(Stock(itemId = id, warehouseId = warehouseId, qty = round2(openingQty)))
                stockMovementDao.insert(
                    StockMovement(
                        itemId = id, itemName = name.trim(), warehouseId = warehouseId,
                        type = StockType.IN, qty = round2(openingQty), date = System.currentTimeMillis(),
                        refType = "OPENING_STOCK", refId = id, note = "رصيد افتتاحي"
                    )
                )
            }
            id
        }

    suspend fun updateItem(item: Item) = mutex.withLock { itemDao.update(item) }

    suspend fun deleteItem(item: Item): String? = mutex.withLock {
        val hasStock = stockDao.qtyOfItem(item.id) != 0.0
        if (hasStock) return@withLock "لا يمكن حذف صنف له رصيد"
        itemDao.delete(item.id)
        null
    }

    suspend fun transferStock(itemId: Long, fromWh: Long, toWh: Long, qty: Double, note: String): String? =
        mutex.withLock {
            if (qty <= 0) return@withLock "أدخل كمية صحيحة"
            if (fromWh == toWh) return@withLock "اختر مستودعين مختلفين"
            val from = stockDao.get(itemId, fromWh)
            if (from == null || from.qty < qty) return@withLock "الرصيد في المستودع المصدر غير كافٍ"
            val item = itemDao.getById(itemId) ?: return@withLock "الصنف غير موجود"
            val to = stockDao.get(itemId, toWh)
            stockDao.upsert(from.copy(qty = round2(from.qty - qty)))
            stockDao.upsert(
                (to ?: Stock(itemId = itemId, warehouseId = toWh, qty = 0.0)).copy(qty = round2((to?.qty ?: 0.0) + qty))
            )
            val now = System.currentTimeMillis()
            stockMovementDao.insert(
                StockMovement(
                    itemId = itemId, itemName = item.name, warehouseId = fromWh, type = StockType.TRANSFER_OUT,
                    qty = qty, date = now, refType = "TRANSFER", refId = 0, note = note
                )
            )
            stockMovementDao.insert(
                StockMovement(
                    itemId = itemId, itemName = item.name, warehouseId = toWh, type = StockType.TRANSFER_IN,
                    qty = qty, date = now, refType = "TRANSFER", refId = 0, note = note
                )
            )
            null
        }

    // ---------------- Ledger ----------------
    private suspend fun postEntry(date: Long, desc: String, refType: String, refId: Long, lines: List<EntryLine>): Long {
        val clean = lines
            .map { it.copy(debit = round2(it.debit), credit = round2(it.credit)) }
            .filter { it.debit != 0.0 || it.credit != 0.0 }
        if (clean.isEmpty()) return 0
        val entryId = entryDao.insertEntry(
            Entry(date = date, description = desc, refType = refType, refId = refId, year = yearOf(date))
        )
        entryDao.insertLines(clean.map { it.copy(id = 0, entryId = entryId) })
        return entryId
    }

    // ---------------- Stock helpers ----------------
    private suspend fun stockOut(
        name: String, warehouseId: Long, qty: Double, date: Long, refId: Long, note: String
    ): Double {
        if (qty <= 0) return 0.0
        val item = itemDao.findByName(name.trim()) ?: return 0.0
        val stock = stockDao.get(item.id, warehouseId)
        val newQty = round2((stock?.qty ?: 0.0) - qty)
        if (stock == null) stockDao.upsert(Stock(item.id, warehouseId, newQty))
        else stockDao.upsert(stock.copy(qty = newQty))
        stockMovementDao.insert(
            StockMovement(
                itemId = item.id, itemName = item.name, warehouseId = warehouseId, type = StockType.OUT,
                qty = qty, date = date, refType = RefType.INVOICE, refId = refId, note = note
            )
        )
        return round2(qty * item.cost)
    }

    private suspend fun stockIn(
        name: String, warehouseId: Long, qty: Double, lineValue: Double, date: Long, refId: Long, note: String
    ) {
        if (qty <= 0) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val existing = itemDao.findByName(trimmed)
        val item: Item = existing ?: run {
            val id = itemDao.insert(Item(name = trimmed, cost = 0.0))
            itemDao.getById(id) ?: return
        }
        val stock = stockDao.get(item.id, warehouseId)
        val oldQty = stock?.qty ?: 0.0
        if (lineValue > 0) {
            val base = oldQty.coerceAtLeast(0.0)
            val newCost = round2((base * item.cost + lineValue) / (base + qty))
            itemDao.updateCost(item.id, newCost)
        }
        val newQty = round2(oldQty + qty)
        if (stock == null) stockDao.upsert(Stock(item.id, warehouseId, newQty))
        else stockDao.upsert(stock.copy(qty = newQty))
        stockMovementDao.insert(
            StockMovement(
                itemId = item.id, itemName = item.name, warehouseId = warehouseId, type = StockType.IN,
                qty = qty, date = date, refType = RefType.INVOICE, refId = refId, note = note
            )
        )
    }

    // ---------------- Invoices ----------------
    suspend fun nextNumber(type: String, year: Int): String {
        val prefix = (if (type == InvType.SALE) "ب" else "ش") + "-$year-"
        val n = invoiceDao.countByPrefix(prefix) + 1
        return prefix + n.toString().padStart(3, '0')
    }

    /**
     * Saves an invoice, posts its accounting entry, updates stock and schedules payments.
     * Returns new invoice id. Throws AccException on validation errors.
     */
    suspend fun saveInvoice(draft: Invoice, rawItems: List<InvoiceItem>, installments: List<Payment>): Long =
        mutex.withLock {
            db.withTransaction {
                val items = rawItems.filter { it.name.trim().isNotEmpty() && it.weight > 0 }
                if (items.isEmpty()) throw AccException("أضف صنفاً واحداً على الأقل مع الوزن")
                val warehouseId = if (draft.warehouseId > 0) draft.warehouseId else warehouseDao.getAll().first().id
                val customer = draft.customerId?.let { customerDao.getById(it) }
                val supplier = draft.supplierId?.let { supplierDao.getById(it) }
                if (draft.type == InvType.SALE && draft.mode == InvMode.COMMISSION && supplier == null)
                    throw AccException("فاتورة البيع بالعمولة تحتاج اختيار المورد (المزارع)")
                if (draft.paymentMethod != PayMethod.CASH) {
                    if (draft.type == InvType.SALE && customer == null)
                        throw AccException("البيع الآجل يحتاج اختيار الزبون")
                    if (draft.type == InvType.PURCHASE && supplier == null)
                        throw AccException("الشراء الآجل يحتاج اختيار المورد")
                }
                val withItems = items.mapIndexed { idx, it -> it.copy(seq = idx + 1, total = round2(it.weight * it.unitPrice)) }
                val subtotal = round2(withItems.sumOf { it.total })
                val commission = if (draft.mode == InvMode.COMMISSION) draft.commission.coerceIn(0.0, subtotal) else 0.0
                val other = draft.otherDiscounts.coerceAtLeast(0.0)
                val fees = draft.fees.coerceAtLeast(0.0)
                val sellerDisc = draft.sellerDiscount.coerceAtLeast(0.0)
                val net = round2(subtotal - commission - other - fees - sellerDisc)
                if (net <= 0) throw AccException("صافي الفاتورة يجب أن يكون أكبر من صفر")
                val paid = when (draft.paymentMethod) {
                    PayMethod.CASH -> net
                    else -> draft.paidAmount.coerceIn(0.0, net)
                }
                val year = yearOf(draft.date)
                val number = draft.number.ifBlank { nextNumber(draft.type, year) }
                val inv = draft.copy(
                    id = 0, number = number, subtotal = subtotal, commission = commission,
                    otherDiscounts = other, fees = fees, sellerDiscount = sellerDisc, net = net,
                    paidAmount = paid, warehouseId = warehouseId,
                    customerName = customer?.name ?: draft.customerName,
                    supplierName = supplier?.name ?: draft.supplierName,
                    farmerName = supplier?.name ?: draft.farmerName,
                    merchantName = customer?.name ?: draft.merchantName,
                    createdAt = System.currentTimeMillis()
                )
                val invId = invoiceDao.insert(inv)
                invoiceDao.insertItems(withItems.map { it.copy(id = 0, invoiceId = invId) })

                if (inv.type == InvType.SALE) postSaleEntry(inv, withItems, customer, supplier)
                else postPurchaseEntry(inv, withItems, supplier)

                // Payments tracking
                val remaining = round2(net - paid)
                if (remaining > 0) {
                    val toInsert = if (inv.paymentMethod == PayMethod.INSTALLMENT && installments.isNotEmpty()) {
                        installments.filter { it.amount > 0 }.map {
                            Payment(invoiceId = invId, dueDate = it.dueDate, amount = round2(it.amount), paid = false, note = it.note)
                        }
                    } else listOf(
                        Payment(invoiceId = invId, dueDate = inv.date, amount = remaining, paid = false, note = "دين آجل")
                    )
                    if (toInsert.isNotEmpty()) paymentDao.insertAll(toInsert)
                }
                invId
            }
        }

    private suspend fun postSaleEntry(inv: Invoice, items: List<InvoiceItem>, customer: Customer?, supplier: Supplier?) {
        val cash = accId(AccCode.CASH)
        val invAcc = accId(AccCode.INVENTORY)
        val paid = round2(inv.paidAmount)
        val credit = round2(inv.net - paid)
        val lines = mutableListOf<EntryLine>()
        if (paid > 0) lines += dr(cash, paid)
        if (credit > 0) {
            val custAcc = customer?.accountId ?: throw AccException("اختر الزبون للبيع الآجل")
            lines += dr(custAcc, credit)
        }
        var cogsValue = 0.0
        for (it in items) {
            cogsValue += stockOut(it.name, inv.warehouseId, it.weight, inv.date, inv.id, "فاتورة بيع ${inv.number}")
        }
        cogsValue = round2(cogsValue)
        if (inv.mode == InvMode.COMMISSION) {
            val sup = supplier ?: throw AccException("اختر المورد (المزارع) لفاتورة العمولة")
            val comm = inv.commission.coerceIn(0.0, inv.net)
            val farmerShare = round2(inv.net - comm)
            lines += cr(sup.accountId, farmerShare, "مستحق للمزارع")
            if (comm > 0) lines += cr(accId(AccCode.COMMISSION_REV), comm, "عمولة البيع")
            // relieve consignment inventory held for this supplier if he has a credit balance
            val supplierCredit = -entryDao.accountBalance(sup.accountId)
            if (cogsValue > 0 && supplierCredit >= cogsValue) {
                lines += dr(sup.accountId, cogsValue, "تسوية بضاعة أمانة مباعة")
                lines += cr(invAcc, cogsValue)
            }
        } else {
            lines += cr(accId(AccCode.SALES), inv.net, "مبيعات")
            if (cogsValue > 0) {
                lines += dr(accId(AccCode.COGS), cogsValue, "تكلفة المبيعات")
                lines += cr(invAcc, cogsValue)
            }
        }
        postEntry(inv.date, "فاتورة بيع ${inv.number} - ${inv.customerName}", RefType.INVOICE, inv.id, lines)
    }

    private suspend fun postPurchaseEntry(inv: Invoice, items: List<InvoiceItem>, supplier: Supplier?) {
        val cash = accId(AccCode.CASH)
        val invAcc = accId(AccCode.INVENTORY)
        val discAcc = accId(AccCode.PURCH_DISC)
        val paid = round2(inv.paidAmount)
        val credit = round2(inv.net - paid)
        val discount = round2(inv.subtotal - inv.net)
        val lines = mutableListOf<EntryLine>()
        lines += dr(invAcc, inv.subtotal, "مشتريات")
        if (paid > 0) lines += cr(cash, paid)
        if (credit > 0) {
            val supAcc = supplier?.accountId ?: throw AccException("اختر المورد للشراء الآجل")
            lines += cr(supAcc, credit, "مستحق للمورد")
        }
        if (discount > 0) lines += cr(discAcc, discount, "حسميات مشتريات")
        if (discount < 0) lines += dr(discAcc, -discount, "حسميات مشتريات")
        postEntry(inv.date, "فاتورة شراء ${inv.number} - ${inv.supplierName}", RefType.INVOICE, inv.id, lines)
        for (it in items) {
            stockIn(it.name, inv.warehouseId, it.weight, it.total, inv.date, inv.id, "فاتورة شراء ${inv.number}")
        }
    }

    suspend fun deleteInvoice(id: Long) = mutex.withLock {
        db.withTransaction {
            val inv = invoiceDao.getById(id) ?: return@withTransaction
            val movs = stockMovementDao.getByRef(RefType.INVOICE, id)
            for (m in movs) {
                val stock = stockDao.get(m.itemId, m.warehouseId)
                val delta = if (m.type == StockType.IN) -m.qty else m.qty
                stockDao.upsert(
                    (stock ?: Stock(itemId = m.itemId, warehouseId = m.warehouseId, qty = 0.0))
                        .copy(qty = round2((stock?.qty ?: 0.0) + delta))
                )
                stockMovementDao.delete(m.id)
            }
            entryDao.deleteLinesByRef(RefType.INVOICE, id)
            entryDao.deleteEntriesByRef(RefType.INVOICE, id)
            val pays = paymentDao.getByInvoice(id)
            for (p in pays) {
                entryDao.deleteLinesByRef(RefType.PAYMENT, p.id)
                entryDao.deleteEntriesByRef(RefType.PAYMENT, p.id)
            }
            paymentDao.deleteByInvoice(id)
            invoiceDao.deleteItems(id)
            invoiceDao.delete(id)
        }
    }

    // ---------------- Payments ----------------
    suspend fun payPayment(paymentId: Long, date: Long = System.currentTimeMillis()): String? = mutex.withLock {
        db.withTransaction {
            val p = paymentDao.getById(paymentId) ?: return@withTransaction "الدفعة غير موجودة"
            if (p.paid) return@withTransaction "الدفعة مسددة مسبقاً"
            val inv = invoiceDao.getById(p.invoiceId) ?: return@withTransaction "الفاتورة غير موجودة"
            checkPaymentParty(inv)?.let { return@withTransaction it }
            postPaymentEntry(inv, p.amount, date, p.id, "تسديد دفعة فاتورة ${inv.number}")
            paymentDao.update(p.copy(paid = true, paidDate = date))
            null
        }
    }

    suspend fun payPartial(invoiceId: Long, amount: Double, date: Long = System.currentTimeMillis()): String? =
        mutex.withLock {
            db.withTransaction {
                val inv = invoiceDao.getById(invoiceId) ?: return@withTransaction "الفاتورة غير موجودة"
                if (amount <= 0) return@withTransaction "أدخل مبلغاً صحيحاً"
                val unpaid = paymentDao.getByInvoice(invoiceId).filter { !it.paid }
                val remaining = round2(unpaid.sumOf { it.amount })
                if (amount > remaining) return@withTransaction "المبلغ أكبر من المتبقي ($remaining)"
                val check = checkPaymentParty(inv)
                if (check != null) return@withTransaction check
                val payId = paymentDao.insert(
                    Payment(
                        invoiceId = invoiceId, dueDate = date, amount = round2(amount), paid = true,
                        paidDate = date, note = "دفعة"
                    )
                )
                postPaymentEntry(inv, amount, date, payId, "دفعة على فاتورة ${inv.number}")
                var left = round2(amount)
                for (u in unpaid) {
                    if (left <= 0) break
                    val take = minOf(left, u.amount)
                    val newAmt = round2(u.amount - take)
                    left = round2(left - take)
                    if (newAmt <= 0) paymentDao.deleteById(u.id) else paymentDao.update(u.copy(amount = newAmt))
                }
                null
            }
        }

    private suspend fun checkPaymentParty(inv: Invoice): String? {
        return if (inv.type == InvType.SALE) {
            if (inv.customerId?.let { customerDao.getById(it) } == null) "الفاتورة بلا زبون مرتبط" else null
        } else {
            if (inv.supplierId?.let { supplierDao.getById(it) } == null) "الفاتورة بلا مورد مرتبط" else null
        }
    }

    private suspend fun postPaymentEntry(inv: Invoice, amount: Double, date: Long, paymentId: Long, desc: String) {
        val cash = accId(AccCode.CASH)
        val lines: List<EntryLine>
        if (inv.type == InvType.SALE) {
            val cust = inv.customerId?.let { customerDao.getById(it) }
                ?: throw AccException("الفاتورة بلا زبون مرتبط")
            lines = listOf(dr(cash, amount), cr(cust.accountId, amount))
        } else {
            val sup = inv.supplierId?.let { supplierDao.getById(it) }
                ?: throw AccException("الفاتورة بلا مورد مرتبط")
            lines = listOf(dr(sup.accountId, amount), cr(cash, amount))
        }
        postEntry(date, desc, RefType.PAYMENT, paymentId, lines)
    }

    // ---------------- Manual entries ----------------
    suspend fun addManualEntry(date: Long, desc: String, debitAccountId: Long, creditAccountId: Long, amount: Double) =
        mutex.withLock {
            if (amount <= 0) throw AccException("أدخل مبلغاً صحيحاً")
            if (debitAccountId == creditAccountId) throw AccException("اختر حسابين مختلفين")
            if (desc.isBlank()) throw AccException("أدخل بيان القيد")
            db.withTransaction {
                postEntry(
                    date, desc, RefType.MANUAL, 0,
                    listOf(dr(debitAccountId, amount, desc), cr(creditAccountId, amount, desc))
                )
            }
        }

    suspend fun deleteManualEntry(entryId: Long) = mutex.withLock {
        db.withTransaction {
            val e = entryDao.entryWithLines(entryId)?.entry ?: return@withTransaction
            if (e.refType != RefType.MANUAL) return@withTransaction
            entryDao.deleteLines(entryId)
            entryDao.deleteEntry(entryId)
        }
    }

    // ---------------- Opening balances ----------------
    suspend fun postOpening(cash: Double, year: Int): String? = mutex.withLock {
        db.withTransaction {
            val s = settingsDao.get() ?: Settings()
            if (s.openingPosted) return@withTransaction "تم ترحيل أرصدة أول المدة مسبقاً"
            val customers = customerDao.getAll().filter { it.openingBalance != 0.0 }
            val suppliers = supplierDao.getAll().filter { it.openingBalance != 0.0 }
            val invValue = round2(stockDao.totalValue())
            val lines = mutableListOf<EntryLine>()
            if (cash > 0) lines += dr(accId(AccCode.CASH), cash, "نقدية أول المدة")
            if (invValue > 0) lines += dr(accId(AccCode.INVENTORY), invValue, "بضاعة أول المدة")
            for (c in customers) {
                if (c.openingBalance > 0) lines += dr(c.accountId, c.openingBalance, "دين أول المدة")
                else lines += cr(c.accountId, -c.openingBalance, "رصيد أول المدة")
            }
            for (sup in suppliers) {
                if (sup.openingBalance > 0) lines += cr(sup.accountId, sup.openingBalance, "دين أول المدة")
                else lines += dr(sup.accountId, -sup.openingBalance, "رصيد أول المدة")
            }
            val totalDr = round2(lines.sumOf { it.debit })
            val totalCr = round2(lines.sumOf { it.credit })
            val diff = round2(totalDr - totalCr)
            val eq = accId(AccCode.OPENING_EQ)
            if (diff > 0) lines += cr(eq, diff, "رصيد أول المدة")
            if (diff < 0) lines += dr(eq, -diff, "رصيد أول المدة")
            if (lines.isEmpty()) return@withTransaction "لا توجد أرصدة أول المدة لترحيلها"
            postEntry(startOfYearWithHour(year), "قيد أرصدة أول المدة لسنة $year", RefType.OPENING, year.toLong(), lines)
            settingsDao.save(s.copy(openingPosted = true, openingCash = cash))
            null
        }
    }

    private fun startOfYearWithHour(year: Int): Long = startOfYear(year)

    // ---------------- Closing & rollover ----------------
    suspend fun closeYear(year: Int): Double = mutex.withLock {
        db.withTransaction {
            if (entryDao.countByRefTypeAndYear(RefType.CLOSING, year) > 0)
                throw AccException("السنة $year مقفلة مسبقاً")
            val from = startOfYear(year)
            val to = endOfYear(year)
            val accounts = accountDao.getAll().associateBy { it.id }
            val balances = entryDao.balancesBetween(from, to)
            val lines = mutableListOf<EntryLine>()
            var profit = 0.0
            for (b in balances) {
                val acc = accounts[b.accountId] ?: continue
                if (acc.type != AccType.REVENUE && acc.type != AccType.EXPENSE) continue
                val net = round2(b.debit - b.credit) // positive = debit balance
                profit = round2(profit - net)
                if (net > 0) lines += cr(acc.id, net, "إقفال الحساب")
                else if (net < 0) lines += dr(acc.id, -net, "إقفال الحساب")
            }
            val retained = accId(AccCode.RETAINED)
            if (profit > 0) lines += cr(retained, profit, "صافي ربح سنة $year")
            else if (profit < 0) lines += dr(retained, -profit, "صافي خسارة سنة $year")
            postEntry(to, "قيد إقفال سنة $year", RefType.CLOSING, year.toLong(), lines)

            // Roll forward balances to next year
            val next = year + 1
            if (entryDao.countByRefTypeAndYear(RefType.ROLLOVER, next) == 0) {
                val all = entryDao.balancesAll()
                val openLines = mutableListOf<EntryLine>()
                for (b in all) {
                    val acc = accounts[b.accountId] ?: continue
                    if (acc.type != AccType.ASSET && acc.type != AccType.LIABILITY && acc.type != AccType.EQUITY) continue
                    val net = round2(b.debit - b.credit)
                    if (net > 0) openLines += dr(acc.id, net, "رصيد مرحّل")
                    else if (net < 0) openLines += cr(acc.id, -net, "رصيد مرحّل")
                }
                postEntry(startOfNextYear(year), "قيد افتتاحي مرحّل من سنة $year", RefType.ROLLOVER, next.toLong(), openLines)
            }
            profit
        }
    }

    suspend fun reopenYear(year: Int): String? = mutex.withLock {
        db.withTransaction {
            if (entryDao.countByRefTypeAndYear(RefType.CLOSING, year) == 0)
                return@withTransaction "السنة $year غير مقفلة"
            val next = year + 1
            if (entryDao.countByRefTypeAndYear(RefType.CLOSING, next) > 0)
                return@withTransaction "لا يمكن فتح سنة $year لأن السنة $next مقفلة"
            entryDao.deleteLinesByRef(RefType.CLOSING, year.toLong())
            entryDao.deleteEntriesByRef(RefType.CLOSING, year.toLong())
            entryDao.deleteLinesByRef(RefType.ROLLOVER, next.toLong())
            entryDao.deleteEntriesByRef(RefType.ROLLOVER, next.toLong())
            null
        }
    }

    // ---------------- Reports ----------------
    suspend fun profitAndLoss(from: Long, to: Long): ProfitLoss {
        val accounts = accountDao.getAll()
        val byId = accounts.associateBy { it.id }
        val balances = entryDao.balancesBetween(from, to)
        val revenues = mutableListOf<Pair<Account, Double>>()
        val expenses = mutableListOf<Pair<Account, Double>>()
        for (b in balances) {
            val acc = byId[b.accountId] ?: continue
            when (acc.type) {
                AccType.REVENUE -> {
                    val v = round2(b.credit - b.debit)
                    if (v != 0.0) revenues += acc to v
                }
                AccType.EXPENSE -> {
                    val v = round2(b.debit - b.credit)
                    if (v != 0.0) expenses += acc to v
                }
            }
        }
        val totalRev = round2(revenues.sumOf { it.second })
        val totalExp = round2(expenses.sumOf { it.second })
        return ProfitLoss(revenues.sortedBy { it.first.code }, expenses.sortedBy { it.first.code }, totalRev, totalExp, round2(totalRev - totalExp))
    }

    suspend fun balanceSheet(to: Long): List<Pair<Account, Double>> {
        val accounts = accountDao.getAll().associateBy { it.id }
        val out = mutableListOf<Pair<Account, Double>>()
        for (b in entryDao.balancesBetween(0, to)) {
            val acc = accounts[b.accountId] ?: continue
            if (acc.type == AccType.REVENUE || acc.type == AccType.EXPENSE) continue
            val net = round2(b.debit - b.credit)
            if (net != 0.0) out += acc to net
        }
        return out.sortedBy { it.first.code }
    }

    suspend fun statement(accountId: Long, from: Long, to: Long): List<StatementLine> =
        entryDao.statement(accountId, from, to)

    suspend fun cashAccountId(): Long = accId(AccCode.CASH)

    suspend fun entryLines(entryId: Long): List<EntryLine> = entryDao.linesOf(entryId)

    suspend fun accounts(): List<Account> = accountDao.getAll()
}

data class ProfitLoss(
    val revenues: List<Pair<Account, Double>>,
    val expenses: List<Pair<Account, Double>>,
    val totalRevenue: Double,
    val totalExpense: Double,
    val netProfit: Double
)
