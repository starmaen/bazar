package com.bazar.app.data

import com.bazar.app.util.AccException
import com.bazar.app.util.payBase
import com.bazar.app.util.round2

/** قواعد القيود المحاسبية كدوال نقية (بلا قاعدة بيانات) ليسهل اختبارها. كل قيد متوازن بالبناء. */
object LedgerRules {

    class Accounts(
        val cash: Long,
        val inventory: Long,
        val sales: Long,
        val cogs: Long,
        val commissionRev: Long,
        val feesRev: Long,
        val spoilage: Long = 0,
        val salesReturns: Long = 0
    )

    private fun dr(acc: Long, amount: Double, note: String = "") = EntryLine(accountId = acc, debit = amount, note = note)
    private fun cr(acc: Long, amount: Double, note: String = "") = EntryLine(accountId = acc, credit = amount, note = note)

    /**
     * بيع بالعمولة: التاجر يدفع (المجموع - حسم البائع) نقداً أو ديناً، والمزارع يُقيَّد له الصافي،
     * والعمولة والأجور تُسجَّل إيراداً. البضاعة ملك المزارع فلا تمس مخزون المركز ولا تكلفة المبيعات.
     */
    fun commissionSale(inv: Invoice, a: Accounts, buyerAccountId: Long?, farmerAccountId: Long): List<EntryLine> {
        val due = inv.payBase()
        val paid = round2(inv.paidAmount)
        val credit = round2(due - paid)
        val net = round2(inv.net)
        val comm = round2(inv.commission)
        val charges = round2(due - net - comm) // أجور + حسميات متفرقة محمّلة على المزارع
        val lines = mutableListOf<EntryLine>()
        if (paid > 0) lines += dr(a.cash, paid, "مقبوض من التاجر")
        if (credit > 0) {
            val buyer = buyerAccountId ?: throw AccException("اختر التاجر (المشتري) للبيع الآجل")
            lines += dr(buyer, credit, "مستحق على التاجر")
        }
        lines += cr(farmerAccountId, net, "مستحق للمزارع")
        if (comm > 0) lines += cr(a.commissionRev, comm, "عمولة البيع")
        if (charges > 0) lines += cr(a.feesRev, charges, "أجور وحسميات محمّلة على المورد")
        return lines
    }

    /** بيع عادي (جملة/مفرق): مبيعات بقيمة الصافي، وتكلفة المبيعات من المخزون. */
    fun ordinarySale(inv: Invoice, a: Accounts, customerAccountId: Long?, cogsValue: Double): List<EntryLine> {
        val paid = round2(inv.paidAmount)
        val credit = round2(inv.net - paid)
        val lines = mutableListOf<EntryLine>()
        if (paid > 0) lines += dr(a.cash, paid)
        if (credit > 0) {
            val cust = customerAccountId ?: throw AccException("اختر الزبون للبيع الآجل")
            lines += dr(cust, credit)
        }
        lines += cr(a.sales, inv.net, "مبيعات")
        val cogs = round2(cogsValue)
        if (cogs > 0) {
            lines += dr(a.cogs, cogs, "تكلفة المبيعات")
            lines += cr(a.inventory, cogs)
        }
        return lines
    }

    /**
     * شراء: المخزون يُقيَّد بصافي ثمن البضاعة + مصاريف الشراء (نقل/عمال/نفقات)،
     * مقابل الصندوق أو المورد للبضاعة، ومقابل الصندوق لمصاريف الشراء المدفوعة نقداً.
     */
    fun purchase(inv: Invoice, a: Accounts, supplierAccountId: Long?, extraCost: Double = 0.0): List<EntryLine> {
        val paid = round2(inv.paidAmount)
        val credit = round2(inv.net - paid)
        val extra = round2(extraCost).coerceAtLeast(0.0)
        val lines = mutableListOf<EntryLine>()
        lines += dr(a.inventory, round2(inv.net + extra), "مشتريات" + if (extra > 0) " + مصاريف شراء" else "")
        if (paid > 0) lines += cr(a.cash, paid)
        if (credit > 0) {
            val sup = supplierAccountId ?: throw AccException("اختر المورد للشراء الآجل")
            lines += cr(sup, credit, "مستحق للمورد")
        }
        if (extra > 0) lines += cr(a.cash, extra, "مصاريف شراء مدفوعة (نقل/عمال/نفقات)")
        return lines
    }

    /** تالف: خسارة بتكلفة المادة (مصروف) مقابل المخزون. */
    fun waste(a: Accounts, costValue: Double, desc: String): List<EntryLine> {
        val c = round2(costValue)
        if (c <= 0) return emptyList()
        return listOf(dr(a.spoilage, c, desc), cr(a.inventory, c, desc))
    }

    /** مرتجع مشتريات إلى المورد: يُخفَّض دينه (أو يُستردّ نقداً) مقابل المخزون بالتكلفة، والفرق إلى حساب التالف والهالك. */
    fun purchaseReturn(a: Accounts, counterpartAccountId: Long, refund: Double, costValue: Double, desc: String): List<EntryLine> {
        val r = round2(refund)
        val c = round2(costValue)
        val diff = round2(r - c)
        val lines = mutableListOf<EntryLine>()
        if (r > 0) lines += dr(counterpartAccountId, r, desc)
        if (c > 0) lines += cr(a.inventory, c, desc)
        if (diff < 0) lines += dr(a.spoilage, -diff, "فرق مرتجع مشتريات")
        if (diff > 0) lines += cr(a.spoilage, diff, "فرق مرتجع مشتريات")
        return lines
    }

    /** مرتجع مبيعات من زبون: مردودات المبيعات مقابل الزبون/الصندوق، وإعادة البضاعة للمخزون بالتكلفة مقابل تكلفة المبيعات. */
    fun saleReturn(a: Accounts, counterpartAccountId: Long, refund: Double, costValue: Double, desc: String): List<EntryLine> {
        val r = round2(refund)
        val c = round2(costValue)
        val lines = mutableListOf<EntryLine>()
        if (r > 0) {
            lines += dr(a.salesReturns, r, desc)
            lines += cr(counterpartAccountId, r, desc)
        }
        if (c > 0) {
            lines += dr(a.inventory, c, desc)
            lines += cr(a.cogs, c, desc)
        }
        return lines
    }

    /**
     * تسوية المزارع في فاتورة العمولة: ما سُلِّم له نقداً من الصندوق، وما دفعه له التاجر مباشرة.
     * الباقي (الصافي − المسلَّم) يبقى في حسابه دائناً.
     */
    fun farmerDelivery(a: Accounts, farmerAccountId: Long, buyerAccountId: Long?, cashPaid: Double, direct: Double, desc: String): List<EntryLine> {
        val cash = round2(cashPaid)
        val dir = round2(direct)
        val lines = mutableListOf<EntryLine>()
        if (cash + dir <= 0) return lines
        lines += dr(farmerAccountId, round2(cash + dir), desc)
        if (cash > 0) lines += cr(a.cash, cash, desc)
        if (dir > 0) {
            val buyer = buyerAccountId ?: throw AccException("الدفع المباشر للمزارع يحتاج اختيار التاجر")
            lines += cr(buyer, dir, desc)
        }
        return lines
    }

    /** إيصال قبض: الصندوق/المصرف مدين وحساب الزبون دائن. إيصال دفع: حساب المورد مدين والصندوق/المصرف دائن. */
    fun voucher(receipt: Boolean, moneyAccountId: Long, partyAccountId: Long, amount: Double, desc: String): List<EntryLine> =
        if (receipt) listOf(dr(moneyAccountId, amount, desc), cr(partyAccountId, amount, desc))
        else listOf(dr(partyAccountId, amount, desc), cr(moneyAccountId, amount, desc))
}
