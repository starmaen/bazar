package com.bazar.app.util

import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.Invoice

/**
 * حسابات الفاتورة في مكان واحد (تستخدمها الشاشة والمستودع والاختبارات) حتى لا تختلف الأرقام بينها.
 *
 * - فاتورة عادية (جملة/مفرق/شراء): الصافي = المجموع - الحسميات، وهو ما يدفعه الطرف الآخر.
 * - فاتورة بيع بالعمولة: المشتري (التاجر) يدفع (المجموع - حسم البائع)، والمزارع يستحق الصافي
 *   = المجموع - العمولة - الحسميات - الأجور - حسم البائع. العمولة تُخصم مرة واحدة فقط.
 * - استلام أمانة: كميات فقط بلا قيمة مالية ولا قيود.
 */
data class InvoiceTotals(
    val subtotal: Double,
    val commission: Double,
    val other: Double,
    val fees: Double,
    val sellerDiscount: Double,
    val net: Double,
    /** المبلغ المطلوب من الطرف الذي يسدد الفاتورة (التاجر في العمولة، وإلا الصافي). */
    val payBase: Double
)

fun isCommissionSale(type: String, mode: String): Boolean =
    type == InvType.SALE && mode == InvMode.COMMISSION

fun isConsignmentReceipt(type: String, mode: String): Boolean =
    type == InvType.PURCHASE && mode == InvMode.CONSIGNMENT

fun computeTotals(
    type: String,
    mode: String,
    itemTotals: List<Double>,
    commission: Double,
    other: Double,
    fees: Double,
    sellerDiscount: Double
): InvoiceTotals {
    val subtotal = round2(itemTotals.sumOf { round2(it) })
    if (isConsignmentReceipt(type, mode)) {
        return InvoiceTotals(subtotal, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
    val commissionSale = isCommissionSale(type, mode)
    val comm = if (commissionSale) round2(commission).coerceIn(0.0, subtotal) else 0.0
    val o = round2(other).coerceAtLeast(0.0)
    // في الشراء «الأجور» لم تعد حسماً: صارت مصاريف شراء تُضاف إلى التكلفة (نقل/عمال/نفقات)
    val f = if (type == InvType.PURCHASE) 0.0 else round2(fees).coerceAtLeast(0.0)
    val sd = round2(sellerDiscount).coerceAtLeast(0.0)
    val net = round2(subtotal - comm - o - f - sd)
    val payBase = if (commissionSale) round2(subtotal - sd) else net
    return InvoiceTotals(subtotal, comm, o, f, sd, net, payBase)
}

/** المبلغ الذي يُسدَّد على الفاتورة (يختلف عن الصافي في فاتورة العمولة). */
fun Invoice.payBase(): Double =
    if (isCommissionSale(type, mode)) round2(subtotal - sellerDiscount) else net

/**
 * التسوية في فاتورة العمولة (بيع وشراء في عملية واحدة):
 * - toBox: ما يدخل الصندوق من التاجر (المشتري).
 * - direct: ما دفعه التاجر للمزارع مباشرة (لا يمر بالصندوق).
 * - farmerCash: ما يُسلَّم للمزارع نقداً من الصندوق.
 * - buyerRemaining: المتبقي على التاجر. farmerRemaining: المتبقي للمزارع في حسابه.
 */
data class CommissionSettlement(
    val toBox: Double,
    val direct: Double,
    val farmerCash: Double,
    val buyerRemaining: Double,
    val farmerRemaining: Double
)

fun commissionSettlement(
    t: InvoiceTotals,
    buyerPaysCash: Boolean,
    buyerPaidNow: Double,
    farmerCash: Double,
    direct: Double
): CommissionSettlement {
    val net = t.net.coerceAtLeast(0.0)
    val base = t.payBase.coerceAtLeast(0.0)
    val d = round2(direct).coerceIn(0.0, minOf(base, net))
    val fc = round2(farmerCash).coerceIn(0.0, round2(net - d).coerceAtLeast(0.0))
    val toBox = if (buyerPaysCash) round2(base - d) else round2(buyerPaidNow).coerceIn(0.0, round2(base - d).coerceAtLeast(0.0))
    return CommissionSettlement(
        toBox = toBox, direct = d, farmerCash = fc,
        buyerRemaining = round2(base - toBox - d),
        farmerRemaining = round2(net - fc - d)
    )
}

/** المتبقي على الطرف الدافع للفاتورة بعد المدفوع للصندوق والدفع المباشر للمزارع. */
fun Invoice.buyerRemaining(): Double = round2(payBase() - paidAmount - directToFarmer)

fun isAdjustmentType(type: String): Boolean =
    type == InvType.WASTE || type == InvType.SALE_RETURN || type == InvType.PURCHASE_RETURN

/** مجموع مصاريف الشراء المضافة للتكلفة: نقل وشحن + عمال + نفقات أخرى. */
fun Invoice.extraCosts(): Double = round2(transportCost + laborCost + otherCost)

/**
 * التكلفة الواصلة (Landed cost): قيمة كل بند = ثمن البضاعة الصافي بعد الحسميات + حصته من مصاريف الشراء،
 * والمصاريف توزَّع بالتساوي على الكيلوغرامات (كل كغ يتحمل النسبة نفسها).
 */
fun landedValues(lineTotals: List<Double>, weights: List<Double>, goodsNet: Double, subtotal: Double, extra: Double): List<Double> {
    val ratio = if (subtotal > 0) goodsNet / subtotal else 1.0
    val totalW = weights.sum()
    return lineTotals.indices.map { i ->
        val share = if (totalW > 0) extra * weights[i] / totalW else 0.0
        round2(lineTotals[i] * ratio + share)
    }
}
