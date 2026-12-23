package com.bazar.app.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.Invoice
import com.bazar.app.data.InvoiceItem
import com.bazar.app.data.Payment
import com.bazar.app.data.Settings
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtDateTime
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.fmtQty
import com.bazar.app.util.modeLabel
import com.bazar.app.util.payLabel
import com.bazar.app.util.buyerRemaining
import com.bazar.app.util.extraCosts
import com.bazar.app.util.invoiceTitle
import com.bazar.app.util.payBase
import com.bazar.app.util.round2
import com.bazar.app.util.typeLabel
import java.io.ByteArrayOutputStream

data class PrintData(
    val settings: Settings,
    val invoice: Invoice,
    val items: List<InvoiceItem>,
    val payments: List<Payment>,
    val partyAddress: String = ""
)

object InvoiceRenderer {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val M = 30f
    private const val RIGHT = PAGE_W - M
    private const val INK = 0xFF15231A.toInt()
    private const val GREEN = 0xFF1B5E20.toInt()
    private const val PALE = 0xFFE8F5E9.toInt()
    private const val GREY = 0xFF607066.toInt()

    private sealed interface Op {
        val y: Float
        fun shift(dy: Float): Op
    }

    private data class TextOp(
        override val y: Float, val x: Float, val text: String, val size: Float,
        val bold: Boolean, val color: Int, val align: Paint.Align
    ) : Op {
        override fun shift(dy: Float) = copy(y = y + dy)
    }

    private data class LineOp(override val y: Float, val color: Int, val width: Float) : Op {
        override fun shift(dy: Float) = copy(y = y + dy)
    }

    private data class RectOp(override val y: Float, val height: Float, val color: Int) : Op {
        override fun shift(dy: Float) = copy(y = y + dy)
    }

    private class Builder {
        val ops = mutableListOf<Op>()
        var y = M
        private val measure = Paint(Paint.ANTI_ALIAS_FLAG)

        fun text(
            s: String, size: Float = 10f, bold: Boolean = false, color: Int = INK,
            align: Paint.Align = Paint.Align.RIGHT, x: Float = RIGHT, lineHeight: Float = size * 1.55f
        ) {
            y += lineHeight
            ops += TextOp(y, x, s, size, bold, color, align)
        }

        fun rule(color: Int = GREEN, width: Float = 1.2f) {
            y += 5f
            ops += LineOp(y, color, width)
            y += 3f
        }

        fun band(height: Float, color: Int = PALE) {
            ops += RectOp(y, height, color)
        }

        fun gap(h: Float) {
            y += h
        }

        fun fit(s: String, size: Float, bold: Boolean, maxWidth: Float): String {
            measure.textSize = size
            measure.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            if (measure.measureText(s) <= maxWidth) return s
            var cut = s
            while (cut.length > 1 && measure.measureText("$cut…") > maxWidth) cut = cut.dropLast(1)
            return "$cut…"
        }
    }

    private fun build(data: PrintData): List<Op> {
        val s = data.settings
        val inv = data.invoice
        val cur = s.currency
        val b = Builder()
        val isSale = inv.type == InvType.SALE || inv.type == InvType.SALE_RETURN

        // Header band
        b.band(78f)
        b.ops += TextOp(M + 26f, RIGHT - 6, s.companyName.ifBlank { "بازار" }, 18f, true, GREEN, Paint.Align.RIGHT)
        var hy = M + 44f
        val contact = buildList {
            if (s.phone.isNotBlank()) add("هاتف: ${s.phone}")
            if (s.commercialReg.isNotBlank()) add("السجل التجاري: ${s.commercialReg}")
            if (s.taxReg.isNotBlank()) add("السجل الضريبي: ${s.taxReg}")
        }.joinToString("   |   ")
        if (contact.isNotBlank()) {
            b.ops += TextOp(hy, RIGHT - 6, contact, 9f, false, INK, Paint.Align.RIGHT)
            hy += 15f
        }
        b.ops += TextOp(hy, RIGHT - 6, "لإدارة تجارة الخضروات والفواكه", 9f, false, GREY, Paint.Align.RIGHT)
        b.y = M + 78f + 6f
        b.gap(6f)

        // Title
        val title = invoiceTitle(inv.type, inv.mode)
        b.text(title, 15f, true, GREEN)
        b.text("رقم الفاتورة: ${inv.number}", 10.5f, true, INK, lineHeight = 17f)
        b.text("التاريخ: ${fmtDate(inv.date)}", 10f, false, INK, lineHeight = 15f)
        b.rule()

        // Parties
        val partyLine = if (isSale) "الزبون: ${inv.customerName.ifBlank { "زبون نقدي" }}" else "المورد: ${inv.supplierName.ifBlank { "-" }}"
        b.text(partyLine, 10.5f, true, INK, lineHeight = 16f)
        if (data.partyAddress.isNotBlank()) b.text("العنوان: ${data.partyAddress}", 10f, false, INK, lineHeight = 15f)
        if (inv.mode == InvMode.COMMISSION) {
            if (inv.farmerName.isNotBlank()) b.text("المورد (المزارع): ${inv.farmerName}", 10f, false, INK, lineHeight = 15f)
            if (inv.merchantName.isNotBlank()) b.text("التاجر (المشتري): ${inv.merchantName}", 10f, false, INK, lineHeight = 15f)
            b.text("نسبة العمولة: ${fmtQty(inv.commissionRate)}%", 10f, false, INK, lineHeight = 15f)
        }
        if (inv.mode == InvMode.CONSIGNMENT && !isSale) {
            b.text("بضاعة أمانة لدى المركز - المالك: ${inv.supplierName.ifBlank { inv.farmerName }}", 10f, false, INK, lineHeight = 15f)
        }
        b.text("طريقة الدفع: ${payLabel(inv.paymentMethod)}", 10f, false, INK, lineHeight = 15f)
        b.gap(6f)

        // Table header
        val colSeq = RIGHT - 2
        val colName = RIGHT - 36
        val colWeight = RIGHT - 225
        val colPrice = RIGHT - 320
        val colTotal = RIGHT - 440
        b.band(22f, GREEN)
        val headerBaseline = b.y - 20f
        b.ops += TextOp(headerBaseline, colSeq, "ت", 9.5f, true, Color.WHITE, Paint.Align.RIGHT)
        b.ops += TextOp(headerBaseline, colName, "اسم الصنف", 9.5f, true, Color.WHITE, Paint.Align.RIGHT)
        b.ops += TextOp(headerBaseline, colWeight, "الوزن (كغ)", 9.5f, true, Color.WHITE, Paint.Align.RIGHT)
        b.ops += TextOp(headerBaseline, colPrice, "سعر الوحدة", 9.5f, true, Color.WHITE, Paint.Align.RIGHT)
        b.ops += TextOp(headerBaseline, colTotal, "الإجمالي", 9.5f, true, Color.WHITE, Paint.Align.RIGHT)
        b.y += 3f

        // Items
        var rowIndex = 0
        for (it in data.items) {
            if (rowIndex % 2 == 1) b.band(19f, 0xFFF3F8F2.toInt())
            val baseline = b.y - 4f
            val name = b.fit(it.name, 9.5f, false, 175f)
            b.ops += TextOp(baseline, colSeq, it.seq.toString(), 9.5f, false, INK, Paint.Align.RIGHT)
            b.ops += TextOp(baseline, colName, name, 9.5f, false, INK, Paint.Align.RIGHT)
            b.ops += TextOp(baseline, colWeight, fmtQty(it.weight), 9.5f, false, INK, Paint.Align.RIGHT)
            b.ops += TextOp(baseline, colPrice, fmtMoney(it.unitPrice), 9.5f, false, INK, Paint.Align.RIGHT)
            b.ops += TextOp(baseline, colTotal, fmtMoney(it.total), 9.5f, false, INK, Paint.Align.RIGHT)
            b.y += 19f
            rowIndex++
        }
        b.rule(PALE, 1f)
        b.gap(6f)

        // Totals
        fun totalLine(label: String, value: Double, bold: Boolean = false, size: Float = 10.5f) {
            b.text("$label: ${fmtMoney(value)} $cur", size, bold, if (bold) GREEN else INK, lineHeight = size * 1.6f)
        }
        totalLine("المجموع", inv.subtotal)
        if (inv.mode == InvMode.COMMISSION || inv.commission > 0) totalLine("العمولة", inv.commission)
        if (inv.otherDiscounts > 0) totalLine("حسميات متفرقة", inv.otherDiscounts)
        if (inv.fees > 0) totalLine("أجور", inv.fees)
        if (inv.sellerDiscount > 0) totalLine("حسم بائع", inv.sellerDiscount)
        if (inv.type == InvType.PURCHASE) {
            if (inv.transportCost > 0) totalLine("أجور نقل وشحن (تُضاف للتكلفة)", inv.transportCost)
            if (inv.laborCost > 0) totalLine("أجور عمال (تُضاف للتكلفة)", inv.laborCost)
            if (inv.otherCost > 0) totalLine("نفقات ومصاريف أخرى (تُضاف للتكلفة)", inv.otherCost)
        }
        b.gap(2f)
        b.band(24f)
        b.ops += TextOp(b.y - 6f, RIGHT - 4, "الصافي: ${fmtMoney(inv.net)} $cur", 12.5f, true, GREEN, Paint.Align.RIGHT)
        b.y += 4f
        if (inv.mode == InvMode.COMMISSION && isSale) {
            totalLine("المطلوب من التاجر", inv.payBase())
            if (inv.paidToFarmer > 0) totalLine("مسلَّم للمزارع نقداً", inv.paidToFarmer)
            if (inv.directToFarmer > 0) totalLine("دفعه التاجر للمزارع مباشرة", inv.directToFarmer)
            totalLine("المتبقي للمزارع", round2(inv.net - inv.paidToFarmer - inv.directToFarmer), true)
        }
        totalLine("المدفوع (للصندوق)", inv.paidAmount)
        val remaining = inv.buyerRemaining()
        if (remaining > 0) totalLine("المتبقي", remaining, true)

        // Installments
        if (data.payments.isNotEmpty()) {
            b.gap(8f)
            b.text("الدفعات", 11f, true, GREEN, lineHeight = 18f)
            b.band(20f, PALE)
            val hb = b.y - 5f
            b.ops += TextOp(hb, colSeq, "ت", 9.5f, true, GREEN, Paint.Align.RIGHT)
            b.ops += TextOp(hb, colName, "تاريخ الاستحقاق", 9.5f, true, GREEN, Paint.Align.RIGHT)
            b.ops += TextOp(hb, colWeight - 30, "المبلغ", 9.5f, true, GREEN, Paint.Align.RIGHT)
            b.ops += TextOp(hb, colPrice - 40, "الحالة", 9.5f, true, GREEN, Paint.Align.RIGHT)
            b.y += 2f
            data.payments.forEachIndexed { i, p ->
                val bl = b.y - 4f
                b.ops += TextOp(bl, colSeq, (i + 1).toString(), 9.5f, false, INK, Paint.Align.RIGHT)
                b.ops += TextOp(bl, colName, fmtDate(p.dueDate), 9.5f, false, INK, Paint.Align.RIGHT)
                b.ops += TextOp(bl, colWeight - 30, fmtMoney(p.amount), 9.5f, false, INK, Paint.Align.RIGHT)
                b.ops += TextOp(bl, colPrice - 40, if (p.paid) "مسددة" else "غير مسددة", 9.5f, false, if (p.paid) GREEN else GREY, Paint.Align.RIGHT)
                b.y += 19f
            }
        }

        if (inv.notes.isNotBlank()) {
            b.gap(8f)
            b.text("ملاحظات: ${inv.notes}", 9.5f, false, GREY, lineHeight = 16f)
        }

        b.gap(10f)
        b.rule(PALE, 1f)
        b.text("شكراً لتعاملكم معنا - ${s.companyName.ifBlank { "بازار" }}", 9.5f, true, GREEN, lineHeight = 18f)
        b.text("طُبعت في: ${fmtDateTime(System.currentTimeMillis())}", 8f, false, GREY, lineHeight = 14f)
        return b.ops
    }

    private fun paginate(ops: List<Op>): List<List<Op>> {
        val maxY = (ops.maxOfOrNull { it.y } ?: 0f) + M
        if (maxY <= PAGE_H - M) return listOf(ops.map { it.shift(M - M) })
        val usable = PAGE_H - 2 * M
        val pages = mutableListOf<List<Op>>()
        var start = 0f
        while (start < maxY) {
            val end = start + usable
            val slice = ops.filter { it.y > start && it.y <= end }.map { it.shift(M - start) }
            pages += slice
            start = end
        }
        return if (pages.isEmpty()) listOf(emptyList()) else pages
    }

    private fun drawOps(canvas: Canvas, ops: List<Op>, pageNo: Int, pageCount: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (op in ops) {
            when (op) {
                is RectOp -> {
                    paint.style = Paint.Style.FILL
                    paint.color = op.color
                    canvas.drawRect(0f, op.y, PAGE_W.toFloat(), op.y + op.height, paint)
                }
                is LineOp -> {
                    paint.style = Paint.Style.STROKE
                    paint.color = op.color
                    paint.strokeWidth = op.width
                    canvas.drawLine(M - 6f, op.y, RIGHT + 6f, op.y, paint)
                }
                is TextOp -> {
                    paint.style = Paint.Style.FILL
                    paint.color = op.color
                    paint.textSize = op.size
                    paint.typeface = Typeface.create(Typeface.DEFAULT, if (op.bold) Typeface.BOLD else Typeface.NORMAL)
                    paint.textAlign = op.align
                    canvas.drawText(op.text, op.x, op.y, paint)
                }
            }
        }
        paint.textAlign = Paint.Align.LEFT
        paint.color = GREY
        paint.textSize = 8f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("صفحة $pageNo من $pageCount", M, PAGE_H - 14f, paint)
    }

    fun renderPdf(data: PrintData): ByteArray {
        val pages = paginate(build(data))
        val doc = PdfDocument()
        pages.forEachIndexed { index, ops ->
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, index + 1).create()
            val page = doc.startPage(info)
            page.canvas.drawColor(Color.WHITE)
            drawOps(page.canvas, ops, index + 1, pages.size)
            doc.finishPage(page)
        }
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    fun renderBitmap(data: PrintData): Bitmap {
        val ops = build(data)
        val scale = 2f
        val contentMaxY = (ops.maxOfOrNull { it.y } ?: PAGE_H.toFloat()) + M
        val height = minOf(contentMaxY, 6000f)
        val bmp = Bitmap.createBitmap((PAGE_W * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        val shifted = ops.map { it.shift(M) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (op in shifted) {
            if (op.y > height) break
            when (op) {
                is RectOp -> {
                    paint.style = Paint.Style.FILL
                    paint.color = op.color
                    canvas.drawRect(0f, op.y, PAGE_W.toFloat(), op.y + op.height, paint)
                }
                is LineOp -> {
                    paint.style = Paint.Style.STROKE
                    paint.color = op.color
                    paint.strokeWidth = op.width
                    canvas.drawLine(M - 6f, op.y, RIGHT + 6f, op.y, paint)
                }
                is TextOp -> {
                    paint.style = Paint.Style.FILL
                    paint.color = op.color
                    paint.textSize = op.size
                    paint.typeface = Typeface.create(Typeface.DEFAULT, if (op.bold) Typeface.BOLD else Typeface.NORMAL)
                    paint.textAlign = op.align
                    canvas.drawText(op.text, op.x, op.y, paint)
                }
            }
        }
        return bmp
    }

    fun plainText(data: PrintData): String {
        val s = data.settings
        val inv = data.invoice
        val cur = s.currency
        val sb = StringBuilder()
        if (s.companyName.isNotBlank()) sb.appendLine(s.companyName)
        if (s.phone.isNotBlank()) sb.appendLine("هاتف: ${s.phone}")
        sb.appendLine("${invoiceTitle(inv.type, inv.mode)}  رقم: ${inv.number}")
        sb.appendLine("التاريخ: ${fmtDate(inv.date)}")
        if (inv.type == InvType.SALE || inv.type == InvType.SALE_RETURN) sb.appendLine("الزبون: ${inv.customerName.ifBlank { "زبون نقدي" }}")
        else sb.appendLine("المورد: ${inv.supplierName.ifBlank { "-" }}")
        if (data.partyAddress.isNotBlank()) sb.appendLine("العنوان: ${data.partyAddress}")
        if (inv.mode == InvMode.COMMISSION) {
            sb.appendLine("المزارع: ${inv.farmerName} | التاجر: ${inv.merchantName} | العمولة: ${fmtQty(inv.commissionRate)}%")
        }
        sb.appendLine("----------------------------")
        data.items.forEach { it ->
            sb.appendLine("${it.seq}. ${it.name} | ${fmtQty(it.weight)} كغ × ${fmtMoney(it.unitPrice)} = ${fmtMoney(it.total)}")
        }
        sb.appendLine("----------------------------")
        sb.appendLine("المجموع: ${fmtMoney(inv.subtotal)} $cur")
        if (inv.commission > 0) sb.appendLine("العمولة: ${fmtMoney(inv.commission)} $cur")
        if (inv.otherDiscounts > 0) sb.appendLine("حسميات متفرقة: ${fmtMoney(inv.otherDiscounts)} $cur")
        if (inv.fees > 0) sb.appendLine("أجور: ${fmtMoney(inv.fees)} $cur")
        if (inv.sellerDiscount > 0) sb.appendLine("حسم بائع: ${fmtMoney(inv.sellerDiscount)} $cur")
        if (inv.type == InvType.PURCHASE && inv.extraCosts() > 0) {
            sb.appendLine("مصاريف الشراء (نقل ${fmtMoney(inv.transportCost)} | عمال ${fmtMoney(inv.laborCost)} | أخرى ${fmtMoney(inv.otherCost)}): ${fmtMoney(inv.extraCosts())} $cur")
        }
        sb.appendLine("الصافي: ${fmtMoney(inv.net)} $cur")
        sb.appendLine("طريقة الدفع: ${payLabel(inv.paymentMethod)} | المدفوع: ${fmtMoney(inv.paidAmount)} $cur")
        if (inv.mode == InvMode.COMMISSION && inv.type == InvType.SALE) {
            sb.appendLine("مسلَّم للمزارع نقداً: ${fmtMoney(inv.paidToFarmer)} | مباشرة من التاجر: ${fmtMoney(inv.directToFarmer)} | المتبقي للمزارع: ${fmtMoney(inv.net - inv.paidToFarmer - inv.directToFarmer)} $cur")
        }
        val rem = inv.buyerRemaining()
        if (rem > 0) sb.appendLine("المتبقي: ${fmtMoney(rem)} $cur")
        if (inv.notes.isNotBlank()) sb.appendLine("ملاحظات: ${inv.notes}")
        return sb.toString().trim()
    }

    fun sanitizeFileName(s: String): String = s.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
}
