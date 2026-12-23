package com.bazar.app

import com.bazar.app.data.EntryLine
import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.Invoice
import com.bazar.app.data.LedgerRules
import com.bazar.app.data.PayMethod
import com.bazar.app.data.LineSummary
import com.bazar.app.util.commissionSettlement
import com.bazar.app.util.computeTotals
import com.bazar.app.util.landedValues
import com.bazar.app.util.payBase
import com.bazar.app.util.round2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerRulesTest {
    private val acc = LedgerRules.Accounts(cash = 1, inventory = 2, sales = 3, cogs = 4, commissionRev = 5, feesRev = 6)
    private val buyer = 100L
    private val farmer = 200L

    private fun balanced(lines: List<EntryLine>) {
        val d = round2(lines.sumOf { it.debit })
        val c = round2(lines.sumOf { it.credit })
        assertEquals("القيد غير متوازن", d, c, 0.001)
        assertTrue(d > 0)
    }

    private fun credit(lines: List<EntryLine>, id: Long) = round2(lines.filter { it.accountId == id }.sumOf { it.credit })
    private fun debit(lines: List<EntryLine>, id: Long) = round2(lines.filter { it.accountId == id }.sumOf { it.debit })

    @Test
    fun commissionIsDeductedOnlyOnce() {
        val t = computeTotals(InvType.SALE, InvMode.COMMISSION, listOf(1000.0), 50.0, 10.0, 20.0, 0.0)
        assertEquals(1000.0, t.subtotal, 0.001)
        assertEquals(920.0, t.net, 0.001)
        assertEquals(1000.0, t.payBase, 0.001) // التاجر يدفع كامل قيمة البضاعة
    }

    @Test
    fun commissionCashSaleEntry() {
        val t = computeTotals(InvType.SALE, InvMode.COMMISSION, listOf(1000.0), 50.0, 10.0, 20.0, 0.0)
        val inv = Invoice(type = InvType.SALE, mode = InvMode.COMMISSION, subtotal = t.subtotal, commission = t.commission,
            otherDiscounts = t.other, fees = t.fees, net = t.net, paidAmount = t.payBase, paymentMethod = PayMethod.CASH)
        val lines = LedgerRules.commissionSale(inv, acc, null, farmer)
        balanced(lines)
        assertEquals(1000.0, debit(lines, acc.cash), 0.001)
        assertEquals(920.0, credit(lines, farmer), 0.001)
        assertEquals(50.0, credit(lines, acc.commissionRev), 0.001)
        assertEquals(30.0, credit(lines, acc.feesRev), 0.001)
    }

    @Test
    fun commissionCreditSaleWithSellerDiscount() {
        val t = computeTotals(InvType.SALE, InvMode.COMMISSION, listOf(600.0, 400.0), 100.0, 0.0, 0.0, 40.0)
        assertEquals(860.0, t.net, 0.001)
        assertEquals(960.0, t.payBase, 0.001)
        val inv = Invoice(type = InvType.SALE, mode = InvMode.COMMISSION, subtotal = t.subtotal, commission = t.commission,
            sellerDiscount = t.sellerDiscount, net = t.net, paidAmount = 300.0, paymentMethod = PayMethod.CREDIT)
        val lines = LedgerRules.commissionSale(inv, acc, buyer, farmer)
        balanced(lines)
        assertEquals(660.0, debit(lines, buyer), 0.001)
        assertEquals(300.0, debit(lines, acc.cash), 0.001)
    }

    @Test(expected = Exception::class)
    fun commissionCreditSaleNeedsBuyer() {
        val inv = Invoice(type = InvType.SALE, mode = InvMode.COMMISSION, subtotal = 100.0, commission = 10.0,
            net = 90.0, paidAmount = 0.0, paymentMethod = PayMethod.CREDIT)
        LedgerRules.commissionSale(inv, acc, null, farmer)
    }

    @Test
    fun ordinarySaleEntryIsBalanced() {
        val inv = Invoice(type = InvType.SALE, mode = InvMode.WHOLESALE, subtotal = 500.0, net = 480.0,
            otherDiscounts = 20.0, paidAmount = 100.0, paymentMethod = PayMethod.CREDIT)
        val lines = LedgerRules.ordinarySale(inv, acc, buyer, 300.0)
        balanced(lines)
        assertEquals(480.0, credit(lines, acc.sales), 0.001)
        assertEquals(300.0, debit(lines, acc.cogs), 0.001)
    }

    @Test
    fun purchaseCarriesNetCostIntoInventory() {
        val t = computeTotals(InvType.PURCHASE, InvMode.WHOLESALE, listOf(1000.0), 0.0, 50.0, 0.0, 0.0)
        val inv = Invoice(type = InvType.PURCHASE, subtotal = t.subtotal, otherDiscounts = t.other, net = t.net,
            paidAmount = 400.0, paymentMethod = PayMethod.CREDIT)
        val lines = LedgerRules.purchase(inv, acc, farmer)
        balanced(lines)
        assertEquals(950.0, debit(lines, acc.inventory), 0.001)
        assertEquals(550.0, credit(lines, farmer), 0.001)
    }

    @Test
    fun consignmentReceiptHasNoFinancialValue() {
        val t = computeTotals(InvType.PURCHASE, InvMode.CONSIGNMENT, listOf(100.0), 5.0, 5.0, 5.0, 5.0)
        assertEquals(0.0, t.net, 0.001)
        assertEquals(0.0, t.payBase, 0.001)
    }

    @Test
    fun payBaseOfInvoice() {
        val inv = Invoice(type = InvType.SALE, mode = InvMode.COMMISSION, subtotal = 1000.0, sellerDiscount = 25.0, net = 800.0)
        assertEquals(975.0, inv.payBase(), 0.001)
        val plain = Invoice(type = InvType.SALE, mode = InvMode.RETAIL, subtotal = 1000.0, net = 900.0)
        assertEquals(900.0, plain.payBase(), 0.001)
    }

    @Test
    fun consignmentRemainingAccountsForReturnsAndSpoilage() {
        val l = LineSummary(1, 1, "بندورة", received = 100.0, sold = 60.0, returned = 10.0, spoiled = 5.0)
        assertEquals(25.0, l.remaining(), 0.001)
    }

    @Test
    fun receiptVoucherDebitsMoneyAndCreditsCustomer() {
        val lines = LedgerRules.voucher(true, moneyAccountId = 1, partyAccountId = buyer, amount = 250.0, desc = "قبض")
        balanced(lines)
        assertEquals(250.0, debit(lines, 1), 0.001)
        assertEquals(250.0, credit(lines, buyer), 0.001)
    }

    @Test
    fun paymentVoucherDebitsSupplierAndCreditsMoney() {
        val lines = LedgerRules.voucher(false, moneyAccountId = 7, partyAccountId = farmer, amount = 400.0, desc = "دفع")
        balanced(lines)
        assertEquals(400.0, debit(lines, farmer), 0.001)
        assertEquals(400.0, credit(lines, 7), 0.001)
    }

    @Test
    fun commissionSettlementCashBuyerPartialFarmerPayment() {
        val t = computeTotals(InvType.SALE, InvMode.COMMISSION, listOf(1000.0), 50.0, 0.0, 0.0, 0.0)
        val cs = commissionSettlement(t, true, 0.0, 600.0, 0.0)
        assertEquals(1000.0, cs.toBox, 0.001)      // التاجر دفع كل شيء للصندوق
        assertEquals(600.0, cs.farmerCash, 0.001)  // سُلِّم للمزارع 600 من الصندوق
        assertEquals(350.0, cs.farmerRemaining, 0.001) // المتبقي له في حسابه
        assertEquals(0.0, cs.buyerRemaining, 0.001)
    }

    @Test
    fun commissionSettlementDirectPaymentByBuyer() {
        val t = computeTotals(InvType.SALE, InvMode.COMMISSION, listOf(1000.0), 50.0, 0.0, 0.0, 0.0)
        val cs = commissionSettlement(t, true, 0.0, 300.0, 200.0)
        assertEquals(800.0, cs.toBox, 0.001)       // 200 دفعها التاجر للمزارع مباشرة
        assertEquals(450.0, cs.farmerRemaining, 0.001) // 950 صافي - 300 نقداً - 200 مباشرة
        assertEquals(0.0, cs.buyerRemaining, 0.001)
    }

    @Test
    fun commissionFarmerDeliveryEntries() {
        val a = acc
        val lines = LedgerRules.farmerDelivery(a, farmer, buyer, cashPaid = 300.0, direct = 200.0, desc = "تسليم")
        balanced(lines)
        assertEquals(500.0, debit(lines, farmer), 0.001)
        assertEquals(300.0, credit(lines, a.cash), 0.001)
        assertEquals(200.0, credit(lines, buyer), 0.001)
    }

    @Test
    fun landedCostSpreadsExtraCostsPerKilo() {
        // بضاعة 1000 على 100 كغ (بندورة 60 كغ بـ 600، خيار 40 كغ بـ 400) + مصاريف نقل وعمال 100
        val v = landedValues(listOf(600.0, 400.0), listOf(60.0, 40.0), goodsNet = 1000.0, subtotal = 1000.0, extra = 100.0)
        assertEquals(660.0, v[0], 0.001) // 600 + 60 كغ × 1 لكل كغ
        assertEquals(440.0, v[1], 0.001)
        assertEquals(11.0, v[0] / 60.0, 0.001) // تكلفة الكغ 10 + 1
    }

    @Test
    fun landedCostRespectsPurchaseDiscounts() {
        // خصم 10% على البضاعة (صافي 900 من 1000) + مصاريف 50 على 100 كغ
        val v = landedValues(listOf(1000.0), listOf(100.0), goodsNet = 900.0, subtotal = 1000.0, extra = 50.0)
        assertEquals(950.0, v[0], 0.001)
    }

    @Test
    fun purchaseWithExtraCostsPostsToInventoryAndCash() {
        val t = computeTotals(InvType.PURCHASE, InvMode.WHOLESALE, listOf(1000.0), 0.0, 0.0, 77.0, 0.0)
        assertEquals(1000.0, t.net, 0.001) // «الأجور» لم تعد حسماً في الشراء
        val inv = Invoice(type = InvType.PURCHASE, subtotal = t.subtotal, net = t.net, paidAmount = 0.0,
            paymentMethod = PayMethod.CREDIT, transportCost = 60.0, laborCost = 30.0, otherCost = 10.0)
        val lines = LedgerRules.purchase(inv, acc, farmer, extraCost = 100.0)
        balanced(lines)
        assertEquals(1100.0, debit(lines, acc.inventory), 0.001)
        assertEquals(1000.0, credit(lines, farmer), 0.001)
        assertEquals(100.0, credit(lines, acc.cash), 0.001)
    }

    private val acc2 = LedgerRules.Accounts(cash = 1, inventory = 2, sales = 3, cogs = 4, commissionRev = 5, feesRev = 6, spoilage = 7, salesReturns = 8)

    @Test
    fun wasteIsExpenseAtCost() {
        val lines = LedgerRules.waste(acc2, 250.0, "تالف")
        balanced(lines)
        assertEquals(250.0, debit(lines, 7), 0.001)
        assertEquals(250.0, credit(lines, 2), 0.001)
    }

    @Test
    fun purchaseReturnReducesSupplierDebtAndBooksDifference() {
        // المخزون بتكلفة 300 والمورد يخصم 260 فقط: خسارة 40
        val lines = LedgerRules.purchaseReturn(acc2, farmer, refund = 260.0, costValue = 300.0, desc = "ر")
        balanced(lines)
        assertEquals(260.0, debit(lines, farmer), 0.001)
        assertEquals(300.0, credit(lines, 2), 0.001)
        assertEquals(40.0, debit(lines, 7), 0.001)
        // المورد يخصم أكثر من التكلفة: ربح 20
        val g = LedgerRules.purchaseReturn(acc2, farmer, refund = 320.0, costValue = 300.0, desc = "ر")
        balanced(g)
        assertEquals(20.0, credit(g, 7), 0.001)
    }

    @Test
    fun saleReturnReversesSaleAndRestocksAtCost() {
        val lines = LedgerRules.saleReturn(acc2, buyer, refund = 500.0, costValue = 380.0, desc = "م")
        balanced(lines)
        assertEquals(500.0, debit(lines, 8), 0.001)  // مردودات المبيعات
        assertEquals(500.0, credit(lines, buyer), 0.001)
        assertEquals(380.0, debit(lines, 2), 0.001)  // عودة المخزون بالتكلفة
        assertEquals(380.0, credit(lines, 4), 0.001) // عكس تكلفة المبيعات
    }
}
