package com.bazar.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.bazar.app.util.round2

// ---------- Enums as constants ----------
object InvType {
    const val SALE = "SALE"
    const val PURCHASE = "PURCHASE"
    const val WASTE = "WASTE"                     // تالف من مخزون المركز
    const val SALE_RETURN = "SALE_RETURN"         // مرتجع مبيعات (من زبون)
    const val PURCHASE_RETURN = "PURCHASE_RETURN" // مرتجع مشتريات (إلى مورد)
}

object InvMode {
    const val WHOLESALE = "WHOLESALE"   // جملة
    const val RETAIL = "RETAIL"         // مفرق
    const val COMMISSION = "COMMISSION" // عمولة
    const val CONSIGNMENT = "CONSIGNMENT" // أمانة
}

object PayMethod {
    const val CASH = "CASH"
    const val CREDIT = "CREDIT"
    const val INSTALLMENT = "INSTALLMENT"
}

object PartyCat {
    const val CONSUMER = "CONSUMER"           // مستهلك
    const val WHOLESALE_BUYER = "WHOLESALE_BUYER" // تاجر جملة
    const val RETAIL_BUYER = "RETAIL_BUYER"   // تاجر مفرق
    const val SUPPLIER_WHOLESALE = "SUPPLIER_WHOLESALE"       // مورد جملة
    const val SUPPLIER_COMM_FARMER = "SUPPLIER_COMM_FARMER"   // مورد بالعمولة - مزارع
    const val SUPPLIER_COMM_MERCHANT = "SUPPLIER_COMM_MERCHANT" // مورد بالعمولة - تاجر
}

object AccType {
    const val ASSET = "ASSET"
    const val LIABILITY = "LIABILITY"
    const val EQUITY = "EQUITY"
    const val REVENUE = "REVENUE"
    const val EXPENSE = "EXPENSE"
}

object RefType {
    const val INVOICE = "INVOICE"
    const val PAYMENT = "PAYMENT"
    const val MANUAL = "MANUAL"
    const val OPENING = "OPENING"
    const val CLOSING = "CLOSING"
    const val ROLLOVER = "ROLLOVER"
    const val VOUCHER = "VOUCHER"
}

object StockType {
    const val IN = "IN"
    const val OUT = "OUT"
    const val TRANSFER_IN = "TRANSFER_IN"
    const val TRANSFER_OUT = "TRANSFER_OUT"
}

object AccCode {
    const val CASH = "1000"
    const val INVENTORY = "1010"
    const val BANK = "1020" // المصرف: الحوالات والشيكات
    const val OPENING_EQ = "3000"
    const val RETAINED = "3100"
    const val SALES = "4000"
    const val COMMISSION_REV = "4100"
    const val PURCH_DISC = "4200"
    const val COGS = "5000"
    const val SALES_RETURNS = "4400" // مردودات المبيعات (مقابل الإيرادات)
    const val SPOILAGE = "5200"      // تالف وهالك بضاعة
    const val FEES_REV = "4300" // رسوم وأجور محمّلة على الموردين (في بيع العمولة)
}

@Entity(tableName = "settings")
data class Settings(
    @PrimaryKey val id: Int = 1,
    val companyName: String = "",
    val phone: String = "",
    val commercialReg: String = "",
    val taxReg: String = "",
    val defaultCommissionRate: Double = 0.0,
    val currency: String = "د.ل",
    val openingPosted: Boolean = false,
    val openingCash: Double = 0.0,
    val fiscalYear: Int = 2026
)

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val category: String = PartyCat.CONSUMER,
    val openingBalance: Double = 0.0, // ما على الزبون من دين أول المدة
    val accountId: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val address: String = ""
)

@Entity(tableName = "suppliers")
data class Supplier(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val category: String = PartyCat.SUPPLIER_WHOLESALE,
    val openingBalance: Double = 0.0, // ما علينا للمورد أول المدة
    val accountId: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val address: String = ""
)

@Entity(tableName = "warehouses")
data class Warehouse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val cost: Double = 0.0, // متوسط تكلفة الكيلو
    val unit: String = "كغ"
)

@Entity(tableName = "stock", primaryKeys = ["itemId", "warehouseId"])
data class Stock(
    val itemId: Long,
    val warehouseId: Long,
    val qty: Double = 0.0
)

@Entity(tableName = "stock_movements")
data class StockMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val itemName: String,
    val warehouseId: Long,
    val type: String,
    val qty: Double,
    val date: Long,
    val refType: String = "",
    val refId: Long = 0,
    val note: String = ""
)

@Entity(tableName = "invoices")
data class Invoice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String = "",
    val type: String = InvType.SALE,
    val mode: String = InvMode.WHOLESALE,
    val date: Long = System.currentTimeMillis(),
    val customerId: Long? = null,
    val supplierId: Long? = null,
    val customerName: String = "",
    val supplierName: String = "",
    val farmerName: String = "",
    val merchantName: String = "",
    val commissionRate: Double = 0.0,
    val subtotal: Double = 0.0,
    val commission: Double = 0.0,
    val otherDiscounts: Double = 0.0,
    val fees: Double = 0.0,
    val sellerDiscount: Double = 0.0,
    val net: Double = 0.0,
    val paidAmount: Double = 0.0,
    val paymentMethod: String = PayMethod.CASH,
    val warehouseId: Long = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val paidToFarmer: Double = 0.0,   // عمولة: ما سُلِّم للمزارع نقداً من الصندوق
    val directToFarmer: Double = 0.0, // عمولة: ما دفعه التاجر للمزارع مباشرة
    val transportCost: Double = 0.0,  // شراء: أجور نقل وشحن (تُضاف إلى التكلفة)
    val laborCost: Double = 0.0,      // شراء: أجور عمال
    val otherCost: Double = 0.0       // شراء: نفقات ومصاريف إضافية أخرى
)

@Entity(tableName = "invoice_items")
data class InvoiceItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long = 0,
    val seq: Int = 1,
    val itemId: Long? = null,
    val name: String,
    val weight: Double = 0.0,
    val unitPrice: Double = 0.0,
    val total: Double = 0.0
)

@Entity(tableName = "payments")
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val dueDate: Long = System.currentTimeMillis(),
    val amount: Double = 0.0,
    val paid: Boolean = false,
    val paidDate: Long? = null,
    val note: String = ""
)

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val name: String,
    val type: String,
    val isSystem: Boolean = false,
    val partyType: String = "", // "" or "CUSTOMER" or "SUPPLIER"
    val partyId: Long = 0
)

@Entity(tableName = "entries")
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val description: String,
    val refType: String = RefType.MANUAL,
    val refId: Long = 0,
    val year: Int
)

@Entity(tableName = "entry_lines")
data class EntryLine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long = 0,
    val accountId: Long,
    val debit: Double = 0.0,
    val credit: Double = 0.0,
    val note: String = ""
)

data class EntryWithLines(
    @Embedded val entry: Entry,
    @Relation(parentColumn = "id", entityColumn = "entryId")
    val lines: List<EntryLine>
)

data class AccountBalance(
    val accountId: Long,
    val debit: Double,
    val credit: Double
)

data class StatementLine(
    val entryId: Long,
    val date: Long,
    val description: String,
    val refType: String,
    val refId: Long,
    val debit: Double,
    val credit: Double
)

data class StockRow(
    val itemId: Long,
    val name: String,
    val cost: Double,
    val warehouseId: Long,
    val qty: Double
)

data class PartyBalance(
    val partyId: Long,
    val balance: Double // debit - credit on the party account
)

// ---------- الأمانات: دفعات بضاعة المزارعين (لا تدخل مخزون المركز ولا قيوده) ----------
object LotStatus {
    const val OPEN = "OPEN"
    const val SETTLED = "SETTLED"
}

object ConsEvent {
    const val SALE = "SALE"       // بيع بفاتورة عمولة
    const val RETURN = "RETURN"   // مرتجع إلى المالك
    const val SPOIL = "SPOIL"     // بضاعة فاسدة / تالفة
}

@Entity(tableName = "consignment_lots")
data class ConsignmentLot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long,
    val supplierName: String,
    val receiptInvoiceId: Long = 0,
    val warehouseId: Long = 0,
    val date: Long,
    val status: String = LotStatus.OPEN,
    val settledAt: Long = 0,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "consignment_lines")
data class ConsignmentLine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lotId: Long,
    val itemName: String,
    val receivedQty: Double
)

@Entity(tableName = "consignment_events")
data class ConsignmentEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lotId: Long,
    val lineId: Long,
    val type: String,
    val qty: Double,
    val date: Long,
    val invoiceId: Long = 0,
    val note: String = ""
)

data class LineSummary(
    val lineId: Long,
    val lotId: Long,
    val itemName: String,
    val received: Double,
    val sold: Double,
    val returned: Double,
    val spoiled: Double
) {
    fun remaining(): Double = round2(received - sold - returned - spoiled)
}

/** كشف حساب دفعة أمانة (الفاتورة النهائية للمزارع). */
data class Settlement(
    val lot: ConsignmentLot,
    val lines: List<LineSummary>,
    val gross: Double,          // قيمة المبيع
    val commission: Double,     // عمولة المركز
    val fees: Double,           // أجور وحسميات متفرقة
    val sellerDiscount: Double, // حسم البائع
    val net: Double,            // صافي المستحق للمزارع من هذه الدفعة
    val supplierBalance: Double // رصيد المزارع الدائن كله (ما علينا له)
)

// ---------- سندات القبض والدفع ----------
object VoucherKind {
    const val RECEIPT = "RECEIPT" // إيصال قبض (من زبون)
    const val PAYMENT = "PAYMENT" // إيصال دفع (لمورد)
}

object VoucherMethod {
    const val CASH = "CASH"         // نقداً بالصندوق
    const val TRANSFER = "TRANSFER" // حوالة مالية
    const val CHEQUE = "CHEQUE"     // شيك مصرفي
}

object VoucherParty {
    const val CUSTOMER = "CUSTOMER"
    const val SUPPLIER = "SUPPLIER"
}

@Entity(tableName = "vouchers")
data class Voucher(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String = "",
    val kind: String,
    val date: Long,
    val partyType: String,
    val partyId: Long,
    val partyName: String = "",
    val amount: Double,
    val method: String = VoucherMethod.CASH,
    val docNumber: String = "",   // رقم الحوالة أو الشيك
    val docDate: Long = 0,        // تاريخ الوثيقة
    val personName: String = "",  // اسم الدافع أو القابض
    val invoiceId: Long = 0,      // فاتورة مرتبطة (اختياري)
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** ربط السند بالدفعات (الأقساط) التي سدّدها، ليمكن عكسها عند حذف السند. */
@Entity(tableName = "voucher_allocs")
data class VoucherAlloc(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val voucherId: Long,
    val paymentId: Long
)

data class OpenInvoice(val invoice: Invoice, val remaining: Double)

data class LedgerBook(val opening: Double, val lines: List<StatementLine>, val closing: Double)

/** سطر أمانة مع المورد والمستودع (لعرض مخزون الأمانات). */
data class ConsLineView(
    val lineId: Long,
    val lotId: Long,
    val itemName: String,
    val supplierId: Long,
    val supplierName: String,
    val warehouseId: Long,
    val date: Long,
    val received: Double,
    val sold: Double,
    val returned: Double,
    val spoiled: Double
) {
    fun remaining(): Double = round2(received - sold - returned - spoiled)
}

/** حركة أمانة موحّدة: ENTRY دخول، SALE بيع، RETURN مرتجع، SPOIL تالف. */
data class ConsMoveRow(
    val kind: String,
    val date: Long,
    val supplierId: Long,
    val supplierName: String,
    val itemName: String,
    val qty: Double,
    val lotId: Long,
    val invoiceId: Long,
    val note: String,
    val sortId: Long
)
