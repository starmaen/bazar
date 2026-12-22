package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.backup.BackupManager
import com.bazar.app.data.ConsEvent
import com.bazar.app.data.InvType
import com.bazar.app.data.LineSummary
import com.bazar.app.data.LotStatus
import com.bazar.app.data.Settlement
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.fmtQty
import com.bazar.app.util.parseNum
import kotlinx.coroutines.launch

/** نص الفاتورة النهائية (كشف حساب دفعة الأمانة) للمشاركة. */
fun settlementText(s: Settlement, cur: String, company: String): String {
    val sb = StringBuilder()
    if (company.isNotBlank()) sb.appendLine(company)
    val settled = s.lot.status == LotStatus.SETTLED
    sb.appendLine(if (settled) "الفاتورة النهائية - تصفية أمانة" else "كشف حساب أمانة (مبدئي)")
    sb.appendLine("المورد: ${s.lot.supplierName}")
    sb.appendLine("تاريخ الاستلام: ${fmtDate(s.lot.date)}" + if (settled) " | تاريخ التصفية: ${fmtDate(s.lot.settledAt)}" else "")
    sb.appendLine("----------------------------")
    s.lines.forEach { l ->
        sb.appendLine(
            "${l.itemName}: استلام ${fmtQty(l.received)} | مباع ${fmtQty(l.sold)} | مرتجع ${fmtQty(l.returned)} | " +
                "تالف ${fmtQty(l.spoiled)} | متبقي ${fmtQty(l.remaining())} كغ"
        )
    }
    sb.appendLine("----------------------------")
    sb.appendLine("قيمة المبيع: ${fmtMoney(s.gross)} $cur")
    sb.appendLine("العمولة: - ${fmtMoney(s.commission)} $cur")
    if (s.fees > 0) sb.appendLine("أجور وحسميات: - ${fmtMoney(s.fees)} $cur")
    if (s.sellerDiscount > 0) sb.appendLine("حسم بائع: - ${fmtMoney(s.sellerDiscount)} $cur")
    sb.appendLine("صافي المستحق للمزارع: ${fmtMoney(s.net)} $cur")
    sb.appendLine("رصيد المزارع الدائن حالياً (بعد الدفعات): ${fmtMoney(s.supplierBalance)} $cur")
    sb.appendLine("ملاحظة: المرتجع والتالف لا يُحتسب ثمنهما على المزارع.")
    return sb.toString().trim()
}

@Composable
fun ConsignmentScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val lots by remember { repo.db.consignmentDao().observeLots() }.collectAsState(initial = emptyList())
    val summaries by remember { repo.db.consignmentDao().observeAllLineSummaries() }.collectAsState(initial = emptyList())
    val warehouses by remember { repo.db.warehouseDao().observeAll() }.collectAsState(initial = emptyList())
    var tab by remember { mutableStateOf("LOTS") }

    ScreenScaffold(title = "الأمانات", onBack = { nav.popBackStack() }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { nav.navigate("invoice_edit?type=${InvType.PURCHASE}&copyFrom=0&mode=CONSIGNMENT") },
                modifier = Modifier.weight(1f)
            ) { Text("+ استلام أمانة") }
            Button(
                onClick = { nav.navigate("invoice_edit?type=${InvType.SALE}&copyFrom=0&mode=COMMISSION") },
                modifier = Modifier.weight(1f)
            ) { Text("+ بيع من الأمانة") }
        }
        Text(
            "البيع من الأمانة فاتورة عمولة: تُخصم الكمية من مخزون الأمانات تلقائياً ويُرحَّل القيد وحساب المزارع كأي فاتورة.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ChipRow(
            options = listOf("LOTS" to "الدفعات", "STOCK" to "مخزون الأمانات", "MOVES" to "الحركة"),
            selected = tab,
            onSelect = { tab = it }
        )

        when (tab) {
            "STOCK" -> ConsignmentStockSection(nav, null)
            "MOVES" -> ConsignmentMovesSection()
            else -> {
                if (lots.isEmpty()) {
                    EmptyHint("لا توجد دفعات أمانة. سجّل استلام بضاعة من مزارع ثم بعها بفواتير عمولة.")
                }
                lots.forEach { lot ->
                    val ls = summaries.filter { it.lotId == lot.id }
                    val open = lot.status == LotStatus.OPEN
                    SectionCard(modifier = Modifier.clickable { nav.navigate("consignment/${lot.id}") }) {
                        TitleWithBadge(
                            lot.supplierName,
                            if (open) "مفتوحة" else "مصفّاة",
                            if (open) GoldAccent else GreenPrimary
                        )
                        KvRow("تاريخ الاستلام", fmtDate(lot.date))
                        val wh = warehouses.firstOrNull { it.id == lot.warehouseId }?.name
                        if (wh != null) KvRow("المستودع", wh)
                        KvRow("المستلم", "${fmtQty(ls.sumOf { it.received })} كغ")
                        KvRow("المباع", "${fmtQty(ls.sumOf { it.sold })} كغ")
                        KvRow("مرتجع + تالف", "${fmtQty(ls.sumOf { it.returned + it.spoiled })} كغ")
                        KvRow("المتبقي", "${fmtQty(ls.sumOf { it.remaining() })} كغ", bold = true, valueColor = GreenPrimary)
                    }
                }
            }
        }
    }
}

private enum class DialogKind { RETURN, SPOIL }

@Composable
fun ConsignmentDetailScreen(nav: NavHostController, lotId: Long) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = repo.db.consignmentDao()
    val lot by remember(lotId) { dao.observeLot(lotId) }.collectAsState(initial = null)
    val lines by remember(lotId) { dao.observeLineSummaries(lotId) }.collectAsState(initial = emptyList())
    val events by remember(lotId) { dao.observeEvents(lotId) }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var settlement by remember { mutableStateOf<Settlement?>(null) }
    var dialog by remember { mutableStateOf<Pair<DialogKind, LineSummary?>?>(null) }
    var confirmSettle by remember { mutableStateOf(false) }
    var confirmReopen by remember { mutableStateOf(false) }

    LaunchedEffect(lot, lines, events) { settlement = repo.settlement(lotId) }

    val l = lot
    ScreenScaffold(title = "دفعة أمانة", onBack = { nav.popBackStack() }) {
        if (l == null) {
            EmptyHint("الدفعة غير موجودة")
            return@ScreenScaffold
        }
        val open = l.status == LotStatus.OPEN
        SectionCard(title = "بيانات الدفعة") {
            TitleWithBadge(l.supplierName, if (open) "مفتوحة" else "مصفّاة", if (open) GoldAccent else GreenPrimary)
            KvRow("تاريخ الاستلام", fmtDate(l.date))
            if (!open) KvRow("تاريخ التصفية", fmtDate(l.settledAt))
        }

        lines.forEach { line ->
            SectionCard(title = line.itemName) {
                KvRow("المستلم", "${fmtQty(line.received)} كغ")
                KvRow("المباع (فواتير عمولة)", "${fmtQty(line.sold)} كغ")
                KvRow("المرتجع للمالك", "${fmtQty(line.returned)} كغ")
                KvRow("التالف / الفاسد", "${fmtQty(line.spoiled)} كغ")
                KvRow("المتبقي", "${fmtQty(line.remaining())} كغ", bold = true, valueColor = GreenPrimary)
                if (open && line.remaining() > 0) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { dialog = DialogKind.RETURN to line },
                            modifier = Modifier.weight(1f)
                        ) { Text("تسجيل مرتجع") }
                        OutlinedButton(
                            onClick = { dialog = DialogKind.SPOIL to line },
                            modifier = Modifier.weight(1f)
                        ) { Text("تسجيل تالف") }
                    }
                }
            }
        }

        if (open && lines.any { it.remaining() > 0 }) {
            Button(
                onClick = { nav.navigate("invoice_edit?type=SALE&copyFrom=0&mode=COMMISSION&supplierId=${l.supplierId}&fill=1") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("بيع من هذه الأمانة (فاتورة عمولة)") }
        }
        val nameOf = lines.associate { it.lineId to it.itemName }
        if (events.isNotEmpty()) {
            SectionCard(title = "سجل الحركات") {
                events.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        val kind = when (e.type) {
                            ConsEvent.SALE -> "بيع"
                            ConsEvent.RETURN -> "مرتجع"
                            else -> "تالف"
                        }
                        Text(
                            "${fmtDate(e.date)} - $kind - ${nameOf[e.lineId] ?: ""}: ${fmtQty(e.qty)} كغ" +
                                if (e.note.isNotBlank()) " (${e.note})" else "",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (open && e.type != ConsEvent.SALE) {
                            IconButton(onClick = {
                                scope.launch {
                                    val err = repo.deleteConsignmentLoss(e.id)
                                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                                }
                            }) { Icon(Icons.Filled.Delete, contentDescription = "حذف الحركة", tint = RedAccent) }
                        }
                    }
                }
            }
        }

        val payments by remember(l.supplierId) {
            repo.db.voucherDao().observeOfParty(com.bazar.app.data.VoucherParty.SUPPLIER, l.supplierId)
        }.collectAsState(initial = emptyList())
        SectionCard(title = "دفعات المزارع (إيصالات الدفع)") {
            if (payments.isEmpty()) EmptyHint("لا توجد إيصالات دفع لهذا المزارع")
            payments.filter { it.kind == com.bazar.app.data.VoucherKind.PAYMENT }.forEach { v ->
                KvRow(
                    "${fmtDate(v.date)} - ${v.number}",
                    "${fmtMoney(v.amount)} $cur (${com.bazar.app.util.voucherMethodLabel(v.method)})"
                )
            }
            KvRow(
                "مجموع المدفوع بإيصالات",
                "${fmtMoney(payments.filter { it.kind == com.bazar.app.data.VoucherKind.PAYMENT }.sumOf { it.amount })} $cur",
                bold = true
            )
        }

        settlement?.let { s ->
            SectionCard(title = if (open) "كشف الحساب المبدئي" else "الفاتورة النهائية") {
                KvRow("قيمة المبيع", "${fmtMoney(s.gross)} $cur")
                KvRow("العمولة", "- ${fmtMoney(s.commission)} $cur")
                if (s.fees > 0) KvRow("أجور وحسميات", "- ${fmtMoney(s.fees)} $cur")
                if (s.sellerDiscount > 0) KvRow("حسم بائع", "- ${fmtMoney(s.sellerDiscount)} $cur")
                KvRow("صافي المستحق للمزارع", "${fmtMoney(s.net)} $cur", bold = true, valueColor = GreenPrimary)
                KvRow("رصيده الدائن الحالي", "${fmtMoney(s.supplierBalance)} $cur")
                Text(
                    "المرتجع والتالف لا يُحتسب ثمنهما: تُخرَج كمياتهما من الدفعة قبل الفاتورة النهائية.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        BackupManager.shareText(ctx, settlementText(s, cur, settings?.companyName ?: ""), "حساب أمانة ${l.supplierName}")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("مشاركة كشف الحساب") }
                OutlinedButton(
                    onClick = { nav.navigate("voucher_edit?kind=PAYMENT&supplierId=${l.supplierId}") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("إيصال دفع للمزارع") }
                if (open) {
                    Button(onClick = { confirmSettle = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("تصفية الدفعة وإصدار الفاتورة النهائية")
                    }
                } else {
                    OutlinedButton(onClick = { confirmReopen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("إعادة فتح الدفعة")
                    }
                }
            }
        }
    }

    if (confirmSettle) {
        ConfirmDialog(
            title = "تصفية الدفعة",
            text = "ما تبقّى من البضاعة سيُسجَّل مرتجعاً للمالك وتُقفل الدفعة. هل تريد المتابعة؟",
            confirmLabel = "تصفية",
            onConfirm = {
                scope.launch {
                    val err = repo.settleLot(lotId)
                    Toast.makeText(ctx, err ?: "تمت التصفية", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { confirmSettle = false }
        )
    }
    if (confirmReopen) {
        ConfirmDialog(
            title = "إعادة فتح الدفعة",
            text = "سيُلغى المرتجع التلقائي الذي سُجّل عند التصفية وتعود الدفعة مفتوحة.",
            confirmLabel = "إعادة فتح",
            onConfirm = {
                scope.launch {
                    val err = repo.reopenLot(lotId)
                    Toast.makeText(ctx, err ?: "أُعيد فتح الدفعة", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { confirmReopen = false }
        )
    }

    dialog?.let { (kind, line) ->
        var qty by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        val title = when (kind) {
            DialogKind.RETURN -> "مرتجع - ${line?.itemName ?: ""}"
            DialogKind.SPOIL -> "تالف - ${line?.itemName ?: ""}"
        }
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(qty, { qty = it }, "الكمية (كغ)", numeric = true)
                    AppTextField(note, { note = it }, "ملاحظة (اختياري)")
                    if (line != null) {
                        Text("المتبقي: ${fmtQty(line.remaining())} كغ", style = MaterialTheme.typography.labelMedium)
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val err = when (kind) {
                            DialogKind.RETURN -> repo.recordConsignmentLoss(line!!.lineId, ConsEvent.RETURN, parseNum(qty), note, now)
                            DialogKind.SPOIL -> repo.recordConsignmentLoss(line!!.lineId, ConsEvent.SPOIL, parseNum(qty), note, now)
                        }
                        if (err != null) error = err else {
                            Toast.makeText(ctx, "تم التسجيل", Toast.LENGTH_SHORT).show()
                            dialog = null
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("إلغاء") } }
        )
    }
}
