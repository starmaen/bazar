package com.bazar.app.data

import androidx.room.withTransaction
import com.bazar.app.util.AccException
import com.bazar.app.util.commissionSettlement
import com.bazar.app.util.extraCosts
import com.bazar.app.util.landedValues
import com.bazar.app.util.computeTotals
import com.bazar.app.util.fmtQty
import com.bazar.app.util.isCommissionSale
import com.bazar.app.util.isConsignmentReceipt
import com.bazar.app.util.typeLabel
import com.bazar.app.util.voucherMethodLabel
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
    private val consDao = db.consignmentDao()
    private val voucherDao = db.voucherDao()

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
        val defs = listOf(
            Account(code = AccCode.CASH, name = "الصندوق", type = AccType.ASSET, isSystem = true),
            Account(code = AccCode.INVENTORY, name = "المخزون (بضاعة)", type = AccType.ASSET, isSystem = true),
            Account(code = AccCode.BANK, name = "المصرف (حوالات وشيكات)", type = AccType.ASSET, isSystem = true),
            Account(code = AccCode.OPENING_EQ, name = "أرصدة أول المدة", type = AccType.EQUITY, isSystem = true),
            Account(code = AccCode.RETAINED, name = "الأرباح المحتجزة", type = AccType.EQUITY, isSystem = true),
            Account(code = AccCode.SALES, name = "إيرادات المبيعات", type = AccType.REVENUE, isSystem = true),
            Account(code = AccCode.COMMISSION_REV, name = "إيرادات العمولة", type = AccType.REVENUE, isSystem = true),
            Account(code = AccCode.PURCH_DISC, name = "حسميات وخصومات مشتريات", type = AccType.REVENUE, isSystem = true),
            Account(code = AccCode.FEES_REV, name = "أجور وحسميات محمّلة على الموردين", type = AccType.REVENUE, isSystem = true),
            Account(code = AccCode.SALES_RETURNS, name = "مردودات المبيعات", type = AccType.REVENUE, isSystem = true),
            Account(code = AccCode.COGS, name = "تكلفة المبيعات", type = AccType.EXPENSE, isSystem = true),
            Account(code = AccCode.SPOILAGE, name = "تالف وهالك بضاعة", type = AccType.EXPENSE, isSystem = true),
            Account(code = "5100", name = "أجور نقل", type = AccType.EXPENSE, isSystem = true),
            Account(code = "5110", name = "أجور عمال", type = AccType.EXPENSE, isSystem = true),
            Account(code = "5120", name = "رواتب", type = AccType.EXPENSE, isSystem = true),
            Account(code = "5190", name = "مصروفات جانبية أخرى", type = AccType.EXPENSE, isSystem = true),
            Account(code = "1100", name = "ذمم الزبائن", type = AccType.ASSET, isSystem = true),
            Account(code = "2100", name = "ذمم الموردين", type = AccType.LIABILITY, isSystem = true)
        )
        if (accountDao.getAll().isEmpty()) {
            defs.forEach { accountDao.insert(it) }
            warehouseDao.insert(Warehouse(name = "المستودع الرئيسي"))
        } else {
            // قواعد بيانات قديمة: أضف الحسابات النظامية الناقصة (مثل حساب الأجور المحمّلة) دون المساس بالباقي
            defs.forEach { if (accountDao.getByCode(it.code) == null) accountDao.insert(it) }
        }
    }

    // ---------------- Settings ----------------
    suspend fun saveSettings(s: Settings) = mutex.withLock { settingsDao.save(s.copy(id = 1)) }
    suspend fun settings(): Settings = settingsDao.get() ?: Settings()

    // ---------------- Customers ----------------
    suspend fun addCustomer(name: String, phone: String, category: String, opening: Double, address: String = ""): Long =
        mutex.withLock {
            val accId = accountDao.insert(
                Account(code = "1100", name = "زبون: $name", type = AccType.ASSET, partyType = "CUSTOMER")
            )
            val id = customerDao.insert(
                Customer(name = name, phone = phone, category = category, openingBalance = opening, accountId = accId, address = address)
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
    suspend fun addSupplier(name: String, phone: String, category: String, opening: Double, address: String = ""): Long =
        mutex.withLock {
            val accId = accountDao.insert(
                Account(code = "2100", name = "مورد: $name", type = AccType.LIABILITY, partyType = "SUPPLIER")
            )
            val id = supplierDao.insert(
                Supplier(name = name, phone = phone, category = category, openingBalance = opening, accountId = accId, address = address)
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
        val item = itemDao.findByName(name.trim())
            ?: throw AccException("الصنف «${name.trim()}» غير موجود في المخزون. سجّل فاتورة شراء له أولاً")
        val stock = stockDao.get(item.id, warehouseId)
        val have = stock?.qty ?: 0.0
        if (have + 0.0001 < qty) {
            throw AccException("الكمية المتاحة من «${item.name}» في المستودع ${fmtQty(have)} كغ فقط، والمطلوب ${fmtQty(qty)} كغ")
        }
        val newQty = round2(have - qty)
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
    suspend fun nextNumber(type: String, year: Int, mode: String = InvMode.WHOLESALE): String {
        val letter = when {
            isConsignmentReceipt(type, mode) -> "أ"
            type == InvType.WASTE -> "ت"
            type == InvType.SALE_RETURN -> "م"
            type == InvType.PURCHASE_RETURN -> "ر"
            type == InvType.SALE -> "ب"
            else -> "ش"
        }
        val prefix = "$letter-$year-"
        // أكبر رقم مستخدم + 1 (وليس العدد) حتى لا يتكرر رقم بعد حذف فاتورة
        val maxUsed = invoiceDao.numbersByPrefix(prefix).maxOfOrNull { it.removePrefix(prefix).toIntOrNull() ?: 0 } ?: 0
        return prefix + (maxUsed + 1).toString().padStart(3, '0')
    }

    private suspend fun ledgerAccounts() = LedgerRules.Accounts(
        cash = accId(AccCode.CASH),
        inventory = accId(AccCode.INVENTORY),
        sales = accId(AccCode.SALES),
        cogs = accId(AccCode.COGS),
        commissionRev = accId(AccCode.COMMISSION_REV),
        feesRev = accId(AccCode.FEES_REV),
        spoilage = accId(AccCode.SPOILAGE),
        salesReturns = accId(AccCode.SALES_RETURNS)
    )

    /**
     * Saves an invoice, posts its accounting entry, updates stock and schedules payments.
     * Returns new invoice id. Throws AccException on validation errors.
     */
    suspend fun saveInvoice(draft: Invoice, rawItems: List<InvoiceItem>, installments: List<Payment>): Long =
        mutex.withLock {
            db.withTransaction {
                val items = rawItems.filter { it.name.trim().isNotEmpty() && it.weight > 0 }
                if (items.isEmpty()) throw AccException("أضف صنفاً واحداً على الأقل مع الوزن")
                val commissionSale = isCommissionSale(draft.type, draft.mode)
                val receipt = isConsignmentReceipt(draft.type, draft.mode)
                val warehouseId = if (draft.warehouseId > 0) draft.warehouseId else warehouseDao.getAll().first().id
                val customer = draft.customerId?.let { customerDao.getById(it) }
                val supplier = draft.supplierId?.let { supplierDao.getById(it) }
                if (commissionSale && supplier == null)
                    throw AccException("فاتورة البيع بالعمولة تحتاج اختيار المورد (المزارع)")
                if (receipt && supplier == null)
                    throw AccException("استلام الأمانة يحتاج اختيار المورد (مالك البضاعة)")
                if (!receipt && draft.paymentMethod != PayMethod.CASH) {
                    if (draft.type == InvType.SALE && customer == null)
                        throw AccException("البيع الآجل يحتاج اختيار الزبون")
                    if (draft.type == InvType.PURCHASE && supplier == null)
                        throw AccException("الشراء الآجل يحتاج اختيار المورد")
                }
                val withItems = items.mapIndexed { idx, row ->
                    row.copy(seq = idx + 1, name = row.name.trim(), total = round2(row.weight * row.unitPrice))
                }
                val t = computeTotals(
                    draft.type, draft.mode, withItems.map { it.total },
                    draft.commission, draft.otherDiscounts, draft.fees, draft.sellerDiscount
                )
                if (!receipt && t.net <= 0) throw AccException("صافي الفاتورة يجب أن يكون أكبر من صفر")
                if (commissionSale && t.payBase <= 0) throw AccException("قيمة الفاتورة بعد حسم البائع يجب أن تكون أكبر من صفر")
                val cs = if (commissionSale) {
                    commissionSettlement(t, draft.paymentMethod == PayMethod.CASH, draft.paidAmount, draft.paidToFarmer, draft.directToFarmer)
                } else null
                if (cs != null && cs.direct > 0 && customer == null)
                    throw AccException("الدفع المباشر من التاجر للمزارع يحتاج اختيار التاجر")
                val paid = when {
                    receipt -> 0.0
                    cs != null -> cs.toBox
                    draft.paymentMethod == PayMethod.CASH -> t.payBase
                    else -> round2(draft.paidAmount).coerceIn(0.0, t.payBase)
                }
                val year = yearOf(draft.date)
                val number = draft.number.ifBlank { nextNumber(draft.type, year, draft.mode) }
                val inv = draft.copy(
                    id = 0, number = number, subtotal = t.subtotal, commission = t.commission,
                    otherDiscounts = t.other, fees = t.fees, sellerDiscount = t.sellerDiscount, net = t.net,
                    paidAmount = paid, warehouseId = warehouseId,
                    paidToFarmer = cs?.farmerCash ?: 0.0, directToFarmer = cs?.direct ?: 0.0,
                    transportCost = if (draft.type == InvType.PURCHASE && !receipt) round2(draft.transportCost).coerceAtLeast(0.0) else 0.0,
                    laborCost = if (draft.type == InvType.PURCHASE && !receipt) round2(draft.laborCost).coerceAtLeast(0.0) else 0.0,
                    otherCost = if (draft.type == InvType.PURCHASE && !receipt) round2(draft.otherCost).coerceAtLeast(0.0) else 0.0,
                    paymentMethod = if (receipt) PayMethod.CASH else draft.paymentMethod,
                    customerName = customer?.name ?: draft.customerName,
                    supplierName = supplier?.name ?: draft.supplierName,
                    farmerName = supplier?.name ?: draft.farmerName,
                    merchantName = customer?.name ?: draft.merchantName,
                    createdAt = System.currentTimeMillis()
                )
                val invId = invoiceDao.insert(inv)
                // مهم: القيود وحركات المخزون تُربط بالرقم الحقيقي للفاتورة حتى يعمل الحذف والعكس
                val saved = inv.copy(id = invId)
                invoiceDao.insertItems(withItems.map { it.copy(id = 0, invoiceId = invId) })

                when {
                    receipt -> receiveConsignment(saved, withItems, supplier!!)
                    saved.type == InvType.SALE -> postSaleEntry(saved, withItems, customer, supplier)
                    else -> postPurchaseEntry(saved, withItems, supplier)
                }

                if (!receipt) {
                    val remaining = cs?.buyerRemaining ?: round2(t.payBase - paid)
                    if (remaining > 0) {
                        val toInsert = if (saved.paymentMethod == PayMethod.INSTALLMENT && installments.isNotEmpty()) {
                            installments.filter { it.amount > 0 }.map {
                                Payment(invoiceId = invId, dueDate = it.dueDate, amount = round2(it.amount), paid = false, note = it.note)
                            }
                        } else listOf(
                            Payment(invoiceId = invId, dueDate = saved.date, amount = remaining, paid = false, note = "دين آجل")
                        )
                        if (toInsert.isNotEmpty()) paymentDao.insertAll(toInsert)
                    }
                }
                invId
            }
        }

    private suspend fun postSaleEntry(inv: Invoice, items: List<InvoiceItem>, customer: Customer?, supplier: Supplier?) {
        val acc = ledgerAccounts()
        val lines: List<EntryLine>
        if (inv.mode == InvMode.COMMISSION) {
            val sup = supplier ?: throw AccException("اختر المورد (المزارع) لفاتورة العمولة")
            // البضاعة تدخل وتخرج في العملية نفسها: لا تمس مخزون المركز، ولا يلزم لها فاتورة شراء.
            // وإن كان للمزارع دفعة أمانة مفتوحة بها المادة تُخصم منها الكمية تلقائياً.
            allocateConsignment(inv, items, sup)
            val mainLines = LedgerRules.commissionSale(inv, acc, customer?.accountId, sup.accountId)
            postEntry(inv.date, "فاتورة عمولة ${inv.number} - المزارع ${sup.name} / التاجر ${inv.customerName.ifBlank { "نقدي" }}", RefType.INVOICE, inv.id, mainLines)
            val delivery = LedgerRules.farmerDelivery(
                acc, sup.accountId, customer?.accountId, inv.paidToFarmer, inv.directToFarmer,
                "تسليم للمزارع ${sup.name} ضمن فاتورة عمولة ${inv.number}"
            )
            if (delivery.isNotEmpty()) {
                postEntry(inv.date, "تسليم للمزارع ${sup.name} ضمن فاتورة عمولة ${inv.number}", RefType.INVOICE, inv.id, delivery)
            }
            return
        } else {
            var cogsValue = 0.0
            for (row in items) {
                cogsValue += stockOut(row.name, inv.warehouseId, row.weight, inv.date, inv.id, "فاتورة بيع ${inv.number}")
            }
            lines = LedgerRules.ordinarySale(inv, acc, customer?.accountId, round2(cogsValue))
        }
        postEntry(inv.date, "فاتورة بيع ${inv.number} - ${inv.customerName}", RefType.INVOICE, inv.id, lines)
    }

    private suspend fun postPurchaseEntry(inv: Invoice, items: List<InvoiceItem>, supplier: Supplier?) {
        val acc = ledgerAccounts()
        val extra = inv.extraCosts()
        val lines = LedgerRules.purchase(inv, acc, supplier?.accountId, extra)
        postEntry(
            inv.date,
            "فاتورة شراء ${inv.number} - ${inv.supplierName}" + if (extra > 0) " (+ مصاريف شراء ${fmtQty(extra)})" else "",
            RefType.INVOICE, inv.id, lines
        )
        // تكلفة المخزون = صافي ثمن البضاعة + حصة كل كغ من مصاريف الشراء (النقل والعمال والنفقات)
        val values = landedValues(items.map { it.total }, items.map { it.weight }, inv.net, inv.subtotal, extra)
        items.forEachIndexed { i, row ->
            stockIn(row.name, inv.warehouseId, row.weight, values[i], inv.date, inv.id, "فاتورة شراء ${inv.number}")
        }
    }

    // ---------------- تالف ومرتجع ----------------
    data class AdjustmentLine(val name: String, val weight: Double, val price: Double)

    /**
     * فاتورة تالف أو مرتجع لمخزون المركز (الأمانات تخرج تلقائياً من مخزون الأمانات ولها شاشتها).
     * - WASTE: يخرج من المخزون ويُحتسب خسارة (تالف وهالك) بالتكلفة.
     * - PURCHASE_RETURN: يخرج من المخزون ويُخفَّض دين المورد (أو يُستردّ نقداً) بالسعر المدخل، والفرق عن التكلفة للتالف والهالك.
     * - SALE_RETURN: يعود للمخزون بالتكلفة ويُخفَّض دين الزبون (أو يُردّ نقداً) بالسعر المدخل (مردودات مبيعات).
     */
    suspend fun saveAdjustment(
        type: String, date: Long, warehouseId: Long, partyId: Long?, lines: List<AdjustmentLine>,
        settleCash: Boolean, notes: String
    ): Long = mutex.withLock {
        db.withTransaction {
            if (type != InvType.WASTE && type != InvType.SALE_RETURN && type != InvType.PURCHASE_RETURN)
                throw AccException("نوع غير صالح")
            val rows = lines.filter { it.name.trim().isNotEmpty() && it.weight > 0 }.map { it.copy(name = it.name.trim()) }
            if (rows.isEmpty()) throw AccException("أضف مادة واحدة على الأقل مع الكمية")
            val wh = if (warehouseId > 0) warehouseId else warehouseDao.getAll().first().id
            val customer = if (type == InvType.SALE_RETURN) partyId?.let { customerDao.getById(it) } else null
            val supplier = if (type == InvType.PURCHASE_RETURN) partyId?.let { supplierDao.getById(it) } else null
            if (type == InvType.SALE_RETURN && !settleCash && customer == null) throw AccException("اختر الزبون لتسوية المرتجع على حسابه")
            if (type == InvType.PURCHASE_RETURN && !settleCash && supplier == null) throw AccException("اختر المورد لتسوية المرتجع على حسابه")

            val costs = rows.map { itemDao.findByName(it.name)?.cost ?: 0.0 }
            val costValue = round2(rows.indices.sumOf { round2(rows[it].weight * costs[it]) })
            val priced = rows.mapIndexed { i, r ->
                val p = when (type) {
                    InvType.WASTE -> costs[i]
                    InvType.PURCHASE_RETURN -> if (r.price > 0) r.price else costs[i]
                    else -> r.price
                }
                r.copy(price = p)
            }
            if (type == InvType.SALE_RETURN && priced.any { it.price <= 0 }) throw AccException("أدخل سعر الكغ للمرتجع (ما يُرَدّ للزبون)")
            val value = round2(priced.sumOf { round2(it.weight * it.price) })

            val year = yearOf(date)
            val inv = Invoice(
                number = nextNumber(type, year), type = type, mode = InvMode.WHOLESALE, date = date,
                customerId = customer?.id, supplierId = supplier?.id,
                customerName = customer?.name ?: "", supplierName = supplier?.name ?: "",
                subtotal = value, net = value, paidAmount = value,
                paymentMethod = if (settleCash) PayMethod.CASH else PayMethod.CREDIT,
                warehouseId = wh, notes = notes.trim()
            )
            val invId = invoiceDao.insert(inv)
            invoiceDao.insertItems(priced.mapIndexed { i, r ->
                InvoiceItem(invoiceId = invId, seq = i + 1, name = r.name, weight = r.weight, unitPrice = r.price, total = round2(r.weight * r.price))
            })

            val acc = ledgerAccounts()
            val label = typeLabel(type)
            val note = "$label ${inv.number}"
            when (type) {
                InvType.WASTE -> {
                    for (r in priced) stockOut(r.name, wh, r.weight, date, invId, note)
                    postEntry(date, "$note - تالف وهالك بضاعة", RefType.INVOICE, invId, LedgerRules.waste(acc, costValue, note))
                }
                InvType.PURCHASE_RETURN -> {
                    for (r in priced) stockOut(r.name, wh, r.weight, date, invId, note)
                    val counterpart = if (settleCash) acc.cash else supplier!!.accountId
                    postEntry(date, "$note - ${supplier?.name ?: "استرداد نقدي"}", RefType.INVOICE, invId,
                        LedgerRules.purchaseReturn(acc, counterpart, value, costValue, note))
                }
                else -> {
                    for ((i, r) in priced.withIndex()) stockIn(r.name, wh, r.weight, round2(r.weight * costs[i]), date, invId, note)
                    val counterpart = if (settleCash) acc.cash else customer!!.accountId
                    postEntry(date, "$note - ${customer?.name ?: "ردّ نقدي"}", RefType.INVOICE, invId,
                        LedgerRules.saleReturn(acc, counterpart, value, costValue, note))
                }
            }
            invId
        }
    }

    suspend fun deleteInvoice(id: Long) = mutex.withLock {
        db.withTransaction {
            val inv = invoiceDao.getById(id) ?: return@withTransaction
            val linked = voucherDao.ofInvoice(id)
            if (linked.isNotEmpty()) {
                throw AccException(
                    "على هذه الفاتورة ${linked.size} إيصال (${linked.joinToString("، ") { it.number }}). احذف الإيصالات من شاشة الصندوق أولاً"
                )
            }
            if (isConsignmentReceipt(inv.type, inv.mode)) {
                val lot = consDao.lotByReceipt(id)
                if (lot != null) {
                    if (consDao.eventCount(lot.id) > 0)
                        throw AccException("لا يمكن حذف إيصال أمانة عليه مبيعات أو مرتجعات أو تالف. احذف تلك الحركات أولاً")
                    consDao.deleteLines(lot.id)
                    consDao.deleteLot(lot.id)
                }
            }
            if (isCommissionSale(inv.type, inv.mode)) {
                if (consDao.settledSaleEvents(id) > 0)
                    throw AccException("هذه الفاتورة ضمن دفعة أمانة مصفّاة. أعد فتح الدفعة أولاً ثم احذفها")
                consDao.deleteSaleEvents(id)
            }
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

    // ---------------- Consignment (الأمانات) ----------------
    // الأمانة = بضاعة المزارع عندنا. لا قيد محاسبي عند الاستلام ولا التزام مالي ولا مخزون للمركز.
    // المبيع يُسجَّل بفاتورة عمولة، والمرتجع والتالف يُخرجان من الدفعة قبل التصفية والفاتورة النهائية.
    private fun mergeByName(items: List<InvoiceItem>): Map<String, Double> =
        items.groupBy { it.name.trim() }.mapValues { e -> round2(e.value.sumOf { it.weight }) }

    private suspend fun receiveConsignment(inv: Invoice, items: List<InvoiceItem>, supplier: Supplier) {
        val lotId = consDao.insertLot(
            ConsignmentLot(
                supplierId = supplier.id, supplierName = supplier.name, receiptInvoiceId = inv.id,
                warehouseId = inv.warehouseId, date = inv.date, note = inv.notes
            )
        )
        consDao.insertLines(mergeByName(items).map { (name, qty) ->
            ConsignmentLine(lotId = lotId, itemName = name, receivedQty = qty)
        })
    }

    private suspend fun allocateConsignment(inv: Invoice, items: List<InvoiceItem>, supplier: Supplier) {
        for ((name, qty) in mergeByName(items)) {
            var left = qty
            for (line in consDao.openLines(supplier.id, name)) {
                if (left <= 0) break
                val rem = line.remaining()
                if (rem <= 0) continue
                val take = minOf(rem, left)
                consDao.insertEvent(
                    ConsignmentEvent(
                        lotId = line.lotId, lineId = line.lineId, type = ConsEvent.SALE, qty = take,
                        date = inv.date, invoiceId = inv.id, note = "فاتورة ${inv.number}"
                    )
                )
                left = round2(left - take)
            }
            // ما زاد عن دفعات الأمانة المسجلة يُباع مباشرة (بيع وشراء في عملية واحدة) فلا يُرفض
        }
    }

    /** تسجيل مرتجع (يعود للمالك) أو تالف (فاسد) يُخرج الكمية من الدفعة. */
    suspend fun recordConsignmentLoss(lineId: Long, type: String, qty: Double, note: String, date: Long): String? =
        mutex.withLock {
            db.withTransaction {
                if (type != ConsEvent.RETURN && type != ConsEvent.SPOIL) return@withTransaction "نوع الحركة غير صالح"
                if (qty <= 0) return@withTransaction "أدخل كمية صحيحة"
                val line = consDao.lineSummary(lineId) ?: return@withTransaction "البند غير موجود"
                val lot = consDao.lot(line.lotId) ?: return@withTransaction "الدفعة غير موجودة"
                if (lot.status != LotStatus.OPEN) return@withTransaction "الدفعة مصفّاة، أعد فتحها أولاً"
                if (qty > line.remaining() + 0.0001) {
                    return@withTransaction "الكمية أكبر من المتبقي في الدفعة (${fmtQty(line.remaining())} كغ)"
                }
                consDao.insertEvent(
                    ConsignmentEvent(
                        lotId = lot.id, lineId = lineId, type = type, qty = round2(qty), date = date, note = note.trim()
                    )
                )
                null
            }
        }

    suspend fun deleteConsignmentLoss(eventId: Long): String? = mutex.withLock {
        db.withTransaction {
            val e = consDao.event(eventId) ?: return@withTransaction null
            if (e.type == ConsEvent.SALE) return@withTransaction "المبيع يُحذف بحذف فاتورته"
            val lot = consDao.lot(e.lotId) ?: return@withTransaction null
            if (lot.status != LotStatus.OPEN) return@withTransaction "الدفعة مصفّاة، أعد فتحها أولاً"
            consDao.deleteEvent(eventId)
            null
        }
    }

    private val autoReturnNote = "متبقٍ عند التصفية (مرتجع للمالك)"

    /** تصفية الدفعة: ما تبقّى يُعتبر مرتجعاً للمالك، وتُقفل الدفعة وتصدر الفاتورة النهائية. */
    suspend fun settleLot(lotId: Long, date: Long = System.currentTimeMillis()): String? = mutex.withLock {
        db.withTransaction {
            val lot = consDao.lot(lotId) ?: return@withTransaction "الدفعة غير موجودة"
            if (lot.status == LotStatus.SETTLED) return@withTransaction "الدفعة مصفّاة مسبقاً"
            for (l in consDao.lineSummaries(lotId)) {
                val rem = l.remaining()
                if (rem > 0) {
                    consDao.insertEvent(
                        ConsignmentEvent(
                            lotId = lotId, lineId = l.lineId, type = ConsEvent.RETURN, qty = rem, date = date, note = autoReturnNote
                        )
                    )
                }
            }
            consDao.updateLot(lot.copy(status = LotStatus.SETTLED, settledAt = date))
            null
        }
    }

    suspend fun reopenLot(lotId: Long): String? = mutex.withLock {
        db.withTransaction {
            val lot = consDao.lot(lotId) ?: return@withTransaction "الدفعة غير موجودة"
            if (lot.status != LotStatus.SETTLED) return@withTransaction null
            consDao.deleteAutoReturns(lotId, autoReturnNote)
            consDao.updateLot(lot.copy(status = LotStatus.OPEN, settledAt = 0))
            null
        }
    }

    /** كشف حساب الدفعة: قيمة المبيع ناقص العمولة والأجور وحسم البائع = صافي المزارع. */
    suspend fun settlement(lotId: Long): Settlement? {
        val lot = consDao.lot(lotId) ?: return null
        val lines = consDao.lineSummaries(lotId)
        val nameOf = lines.associate { it.lineId to it.itemName }
        var gross = 0.0
        var comm = 0.0
        var fees = 0.0
        var sd = 0.0
        val sales = consDao.events(lotId).filter { it.type == ConsEvent.SALE && it.invoiceId > 0 }
        for ((invId, evs) in sales.groupBy { it.invoiceId }) {
            val inv = invoiceDao.getById(invId) ?: continue
            val rows = invoiceDao.items(invId)
            var lotValue = 0.0
            for (e in evs) {
                val name = nameOf[e.lineId] ?: continue
                val same = rows.filter { it.name.trim() == name }
                val w = same.sumOf { it.weight }
                val avg = if (w > 0) same.sumOf { it.total } / w else 0.0
                lotValue += e.qty * avg
            }
            val share = if (inv.subtotal > 0) lotValue / inv.subtotal else 0.0
            gross += lotValue
            comm += inv.commission * share
            fees += (inv.fees + inv.otherDiscounts) * share
            sd += inv.sellerDiscount * share
        }
        val supplier = supplierDao.getById(lot.supplierId)
        val balance = if (supplier != null) -entryDao.accountBalance(supplier.accountId) else 0.0
        return Settlement(
            lot = lot, lines = lines, gross = round2(gross), commission = round2(comm), fees = round2(fees),
            sellerDiscount = round2(sd), net = round2(gross - comm - fees - sd), supplierBalance = round2(balance)
        )
    }

    // ---------------- Vouchers: إيصالات القبض والدفع ----------------
    // التسديد الآجل (بيع أو شراء) يتم بإيصال فيه التاريخ وطريقة الدفع (نقد/حوالة/شيك) ورقم الوثيقة وتاريخها
    // واسم الدافع أو القابض، ويُرحَّل إلى الحسابات كالفاتورة (قيد: الصندوق أو المصرف مقابل حساب الطرف).
    private suspend fun nextVoucherNumber(kind: String, year: Int): String {
        val prefix = (if (kind == VoucherKind.RECEIPT) "ق" else "د") + "-$year-"
        val maxUsed = voucherDao.numbersByPrefix(prefix).maxOfOrNull { it.removePrefix(prefix).toIntOrNull() ?: 0 } ?: 0
        return prefix + (maxUsed + 1).toString().padStart(3, '0')
    }

    /** فواتير الطرف التي ما زال عليها مبلغ غير مسدد. */
    suspend fun openInvoicesOf(kind: String, partyId: Long): List<OpenInvoice> {
        val invs = if (kind == VoucherKind.RECEIPT) invoiceDao.salesOfCustomer(partyId) else invoiceDao.purchasesOfSupplier(partyId)
        return invs.mapNotNull { inv ->
            val rem = round2(paymentDao.getByInvoice(inv.id).filter { !it.paid }.sumOf { it.amount })
            if (rem > 0) OpenInvoice(inv, rem) else null
        }
    }

    /** رصيد الطرف: موجب = مستحق (للزبون: ما عليه لنا، للمورد: ما علينا له). */
    suspend fun partyBalance(kind: String, partyId: Long): Double {
        return if (kind == VoucherKind.RECEIPT) {
            val c = customerDao.getById(partyId) ?: return 0.0
            round2(entryDao.accountBalance(c.accountId))
        } else {
            val sup = supplierDao.getById(partyId) ?: return 0.0
            round2(-entryDao.accountBalance(sup.accountId))
        }
    }

    suspend fun createVoucher(draft: Voucher, preferPaymentId: Long = 0): String? = mutex.withLock {
        db.withTransaction {
            val receipt = draft.kind == VoucherKind.RECEIPT
            if (!receipt && draft.kind != VoucherKind.PAYMENT) return@withTransaction "نوع الإيصال غير صالح"
            val amount = round2(draft.amount)
            if (amount <= 0) return@withTransaction "أدخل مبلغاً صحيحاً"
            if (draft.method != VoucherMethod.CASH && draft.method != VoucherMethod.TRANSFER && draft.method != VoucherMethod.CHEQUE)
                return@withTransaction "طريقة الدفع غير صالحة"
            if (draft.method != VoucherMethod.CASH && draft.docNumber.isBlank()) {
                return@withTransaction if (draft.method == VoucherMethod.CHEQUE) "أدخل رقم الشيك" else "أدخل رقم الحوالة"
            }
            if (draft.personName.isBlank()) return@withTransaction if (receipt) "أدخل اسم الدافع" else "أدخل اسم القابض"
            val partyAccount: Long
            val partyName: String
            if (receipt) {
                val c = customerDao.getById(draft.partyId) ?: return@withTransaction "اختر الزبون"
                partyAccount = c.accountId; partyName = c.name
            } else {
                val sup = supplierDao.getById(draft.partyId) ?: return@withTransaction "اختر المورد"
                partyAccount = sup.accountId; partyName = sup.name
            }

            var unpaid: List<Payment> = emptyList()
            if (draft.invoiceId > 0) {
                val inv = invoiceDao.getById(draft.invoiceId) ?: return@withTransaction "الفاتورة غير موجودة"
                val ok = if (receipt) inv.type == InvType.SALE && inv.customerId == draft.partyId
                else inv.type == InvType.PURCHASE && inv.supplierId == draft.partyId
                if (!ok) return@withTransaction "الفاتورة لا تخص هذا الطرف"
                unpaid = paymentDao.getByInvoice(inv.id).filter { !it.paid }
                    .sortedWith(compareBy({ if (it.id == preferPaymentId) 0 else 1 }, { it.dueDate }, { it.id }))
                val remaining = round2(unpaid.sumOf { it.amount })
                if (amount > remaining + 0.005) return@withTransaction "المبلغ أكبر من المتبقي على الفاتورة (${fmtQty(remaining)})"
            }

            val number = nextVoucherNumber(draft.kind, yearOf(draft.date))
            val v = draft.copy(
                id = 0, number = number, amount = amount, partyName = partyName,
                partyType = if (receipt) VoucherParty.CUSTOMER else VoucherParty.SUPPLIER,
                docDate = if (draft.method == VoucherMethod.CASH) 0 else draft.docDate,
                personName = draft.personName.trim(), docNumber = draft.docNumber.trim(), note = draft.note.trim(),
                createdAt = System.currentTimeMillis()
            )
            val vid = voucherDao.insert(v)

            val moneyAccount = accId(if (v.method == VoucherMethod.CASH) AccCode.CASH else AccCode.BANK)
            val how = voucherMethodLabel(v.method) + if (v.docNumber.isNotBlank()) " رقم ${v.docNumber}" else ""
            val desc = if (receipt) "إيصال قبض ${v.number} من ${v.personName} (حساب $partyName) - $how"
            else "إيصال دفع ${v.number} إلى ${v.personName} (حساب $partyName) - $how"
            val lines = LedgerRules.voucher(receipt, moneyAccount, partyAccount, amount, desc)
            postEntry(v.date, desc, RefType.VOUCHER, vid, lines)

            // تسديد الدفعات المستحقة على الفاتورة المرتبطة (الأقدم أولاً، أو الدفعة المطلوبة أولاً)
            var left = amount
            for (u in unpaid) {
                if (left <= 0.0049) break
                val take = minOf(left, u.amount)
                left = round2(left - take)
                if (take >= u.amount - 0.0049) {
                    paymentDao.update(u.copy(paid = true, paidDate = v.date))
                    voucherDao.insertAlloc(VoucherAlloc(voucherId = vid, paymentId = u.id))
                } else {
                    paymentDao.update(u.copy(amount = round2(u.amount - take)))
                    val pid = paymentDao.insert(
                        Payment(invoiceId = u.invoiceId, dueDate = u.dueDate, amount = round2(take), paid = true, paidDate = v.date, note = "دفعة جزئية - ${v.number}")
                    )
                    voucherDao.insertAlloc(VoucherAlloc(voucherId = vid, paymentId = pid))
                }
            }
            null
        }
    }

    /** حذف إيصال: يُعكس قيده وتعود الدفعات التي سدّدها غير مسددة. */
    suspend fun deleteVoucher(id: Long): String? = mutex.withLock {
        db.withTransaction {
            voucherDao.getById(id) ?: return@withTransaction null
            entryDao.deleteLinesByRef(RefType.VOUCHER, id)
            entryDao.deleteEntriesByRef(RefType.VOUCHER, id)
            for (a in voucherDao.allocs(id)) {
                paymentDao.getById(a.paymentId)?.let { paymentDao.update(it.copy(paid = false, paidDate = null)) }
            }
            voucherDao.deleteAllocs(id)
            voucherDao.delete(id)
            null
        }
    }

    // ---------------- Cash book (دفتر الصندوق / اليومية) ----------------
    suspend fun bankAccountId(): Long = accId(AccCode.BANK)

    /** كشف حساب (الصندوق أو المصرف) لفترة: رصيد أول الفترة + الحركات + رصيد آخر الفترة. */
    suspend fun ledgerBook(accountId: Long, from: Long, to: Long): LedgerBook {
        val opening = if (from <= 0) 0.0 else
            entryDao.balancesUpTo(from - 1).firstOrNull { it.accountId == accountId }?.let { round2(it.debit - it.credit) } ?: 0.0
        val lines = entryDao.statement(accountId, from, to).filter { it.refType != RefType.ROLLOVER }
        val closing = round2(opening + lines.sumOf { it.debit - it.credit })
        return LedgerBook(opening, lines, closing)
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
        for (b in entryDao.balancesUpTo(to)) {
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
