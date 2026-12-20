package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.backup.BackupManager
import com.bazar.app.data.Customer
import com.bazar.app.data.InvType
import com.bazar.app.data.LedgerBook
import com.bazar.app.data.OpenInvoice
import com.bazar.app.data.Supplier
import com.bazar.app.data.Voucher
import com.bazar.app.data.VoucherKind
import com.bazar.app.data.VoucherMethod
import com.bazar.app.data.VoucherParty
import com.bazar.app.util.endOfMonth
import com.bazar.app.util.endOfYear
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.parseNum
import com.bazar.app.util.refLabel
import com.bazar.app.util.round2
import com.bazar.app.util.startOfMonth
import com.bazar.app.util.startOfYear
import com.bazar.app.util.voucherKindLabel
import com.bazar.app.util.voucherMethodLabel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** نص الإيصال للمشاركة. */
fun voucherText(v: Voucher, cur: String, company: String): String {
    val sb = StringBuilder()
    if (company.isNotBlank()) sb.appendLine(company)
    sb.appendLine("${voucherKindLabel(v.kind)}  رقم: ${v.number}")
    sb.appendLine("التاريخ: ${fmtDate(v.date)}")
    sb.appendLine(if (v.kind == VoucherKind.RECEIPT) "استلمنا من: ${v.personName}" else "دفعنا إلى: ${v.personName}")
    sb.appendLine((if (v.partyType == VoucherParty.CUSTOMER) "حساب الزبون: " else "حساب المورد: ") + v.partyName)
    sb.appendLine("المبلغ: ${fmtMoney(v.amount)} $cur")
    sb.appendLine("طريقة الدفع: ${voucherMethodLabel(v.method)}")
    if (v.docNumber.isNotBlank()) sb.appendLine("رقم الوثيقة: ${v.docNumber}" + if (v.docDate > 0) " | تاريخها: ${fmtDate(v.docDate)}" else "")
    if (v.note.isNotBlank()) sb.appendLine("ملاحظات: ${v.note}")
    return sb.toString().trim()
}

@Composable
fun VoucherEditorScreen(
    nav: NavHostController,
    kindArg: String,
    invoiceId: Long,
    paymentId: Long,
    customerIdArg: Long,
    supplierIdArg: Long
) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    val cur = settings?.currency ?: ""

    var kind by remember { mutableStateOf(if (kindArg == VoucherKind.PAYMENT) VoucherKind.PAYMENT else VoucherKind.RECEIPT) }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var customerId by remember { mutableStateOf<Long?>(customerIdArg.takeIf { it > 0 }) }
    var supplierId by remember { mutableStateOf<Long?>(supplierIdArg.takeIf { it > 0 }) }
    var linkedInvoiceId by remember { mutableStateOf(0L) }
    var openInvoices by remember { mutableStateOf<List<OpenInvoice>>(emptyList()) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(VoucherMethod.CASH) }
    var docNumber by remember { mutableStateOf("") }
    var docDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var person by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf(0.0) }
    var saving by remember { mutableStateOf(false) }
    val receipt = kind == VoucherKind.RECEIPT
    val lockedByInvoice = invoiceId > 0

    // قدوم من فاتورة: عبّئ الطرف والمبلغ تلقائياً
    LaunchedEffect(invoiceId, paymentId) {
        if (invoiceId > 0) {
            val inv = repo.db.invoiceDao().getById(invoiceId) ?: return@LaunchedEffect
            linkedInvoiceId = inv.id
            if (inv.type == InvType.SALE) {
                kind = VoucherKind.RECEIPT; customerId = inv.customerId
            } else {
                kind = VoucherKind.PAYMENT; supplierId = inv.supplierId
            }
            val pays = repo.db.paymentDao().getByInvoice(invoiceId).filter { !it.paid }
            val p = pays.firstOrNull { it.id == paymentId }
            amount = round2(p?.amount ?: pays.sumOf { it.amount }).toString()
        }
    }

    val partyId = if (receipt) customerId else supplierId
    val partyName = if (receipt) customers.firstOrNull { it.id == customerId }?.name else suppliers.firstOrNull { it.id == supplierId }?.name

    LaunchedEffect(kind, partyId) {
        val pid = partyId
        if (pid != null) {
            openInvoices = repo.openInvoicesOf(kind, pid)
            balance = repo.partyBalance(kind, pid)
        } else {
            openInvoices = emptyList()
            balance = 0.0
        }
    }
    LaunchedEffect(partyName) {
        if (person.isBlank() && partyName != null) person = partyName
    }

    ScreenScaffold(title = voucherKindLabel(kind), onBack = { nav.popBackStack() }) {
        SectionCard(title = "بيانات الإيصال") {
            if (!lockedByInvoice) {
                ChipRow(
                    options = listOf(VoucherKind.RECEIPT to "إيصال قبض (من زبون)", VoucherKind.PAYMENT to "إيصال دفع (لمورد)"),
                    selected = kind,
                    onSelect = { kind = it; linkedInvoiceId = 0L; person = "" }
                )
            }
            DateField("التاريخ", date, { date = it })
            if (receipt) {
                DropdownField<Customer>(
                    label = "الزبون (الدافع)",
                    selected = customers.firstOrNull { it.id == customerId },
                    options = customers,
                    labelOf = { it.name },
                    onSelect = { customerId = it.id; linkedInvoiceId = 0L; person = it.name },
                    enabled = !lockedByInvoice
                )
            } else {
                DropdownField<Supplier>(
                    label = "المورد / المزارع (القابض)",
                    selected = suppliers.firstOrNull { it.id == supplierId },
                    options = suppliers,
                    labelOf = { it.name },
                    onSelect = { supplierId = it.id; linkedInvoiceId = 0L; person = it.name },
                    enabled = !lockedByInvoice
                )
            }
            if (partyId != null) {
                KvRow(
                    if (receipt) "المستحق على الزبون" else "المستحق للمورد",
                    "${fmtMoney(balance)} $cur", bold = true,
                    valueColor = if (balance > 0) RedAccent else GreenPrimary
                )
            }
            val linked = openInvoices.firstOrNull { it.invoice.id == linkedInvoiceId }
            DropdownField<OpenInvoice?>(
                label = "ربط بفاتورة (اختياري)",
                selected = linked,
                options = listOf<OpenInvoice?>(null) + openInvoices,
                labelOf = {
                    if (it == null) "دفعة على الحساب (بدون ربط)"
                    else "${it.invoice.number} - المتبقي ${fmtMoney(it.remaining)} $cur"
                },
                onSelect = {
                    linkedInvoiceId = it?.invoice?.id ?: 0L
                    if (it != null && amount.isBlank()) amount = round2(it.remaining).toString()
                },
                enabled = !lockedByInvoice
            )
            AppTextField(amount, { amount = it }, "المبلغ ($cur)", numeric = true)
        }

        SectionCard(title = "طريقة الدفع") {
            ChipRow(
                options = listOf(
                    VoucherMethod.CASH to "نقداً",
                    VoucherMethod.TRANSFER to "حوالة مالية",
                    VoucherMethod.CHEQUE to "شيك مصرفي"
                ),
                selected = method,
                onSelect = { method = it }
            )
            if (method != VoucherMethod.CASH) {
                val what = if (method == VoucherMethod.CHEQUE) "الشيك" else "الحوالة"
                AppTextField(docNumber, { docNumber = it }, "رقم $what")
                DateField("تاريخ $what", docDate, { docDate = it })
                Text(
                    "يُرحَّل إلى حساب المصرف (حوالات وشيكات) وليس إلى الصندوق.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AppTextField(person, { person = it }, if (receipt) "اسم الدافع" else "اسم القابض")
            AppTextField(note, { note = it }, "ملاحظات", singleLine = false)
        }

        Button(
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (saving) return@Button
                val pid = partyId
                if (pid == null) {
                    Toast.makeText(ctx, if (receipt) "اختر الزبون" else "اختر المورد", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                saving = true
                scope.launch {
                    val v = Voucher(
                        kind = kind, date = date,
                        partyType = if (receipt) VoucherParty.CUSTOMER else VoucherParty.SUPPLIER,
                        partyId = pid, amount = parseNum(amount), method = method,
                        docNumber = docNumber, docDate = docDate, personName = person,
                        invoiceId = linkedInvoiceId, note = note
                    )
                    val err = try {
                        repo.createVoucher(v, paymentId)
                    } catch (e: Exception) {
                        e.message ?: "تعذر الحفظ"
                    }
                    saving = false
                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                    else {
                        Toast.makeText(ctx, "تم حفظ الإيصال وترحيل قيده", Toast.LENGTH_SHORT).show()
                        nav.popBackStack()
                    }
                }
            }
        ) { Text(if (saving) "جارٍ الحفظ..." else "حفظ الإيصال وترحيل القيد") }
    }
}

private fun dayStart(millis: Long): Long =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun dayEnd(millis: Long): Long =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1

@Composable
fun CashBookScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val vouchers by remember { repo.db.voucherDao().observeAll() }.collectAsState(initial = emptyList())
    val balances by remember { repo.db.entryDao().observeAccountBalances() }.collectAsState(initial = emptyList())
    val cur = settings?.currency ?: ""
    var tab by remember { mutableStateOf("JOURNAL") }
    var account by remember { mutableStateOf("CASH") }
    var range by remember { mutableStateOf("MONTH") }
    var anchor by remember { mutableStateOf(System.currentTimeMillis()) }
    var cashId by remember { mutableStateOf(0L) }
    var bankId by remember { mutableStateOf(0L) }
    var book by remember { mutableStateOf<LedgerBook?>(null) }
    var deleting by remember { mutableStateOf<Voucher?>(null) }

    LaunchedEffect(Unit) {
        cashId = repo.cashAccountId()
        bankId = repo.bankAccountId()
    }
    LaunchedEffect(balances, account, range, anchor, cashId, bankId) {
        val id = if (account == "CASH") cashId else bankId
        if (id > 0) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = anchor }
            val y = cal.get(java.util.Calendar.YEAR)
            val m = cal.get(java.util.Calendar.MONTH) + 1
            val (from, to) = when (range) {
                "DAY" -> dayStart(anchor) to dayEnd(anchor)
                "MONTH" -> startOfMonth(y, m) to endOfMonth(y, m)
                "YEAR" -> startOfYear(y) to endOfYear(y)
                else -> 0L to Long.MAX_VALUE / 2
            }
            book = repo.ledgerBook(id, from, to)
        }
    }

    fun balanceOf(id: Long): Double = round2(balances.firstOrNull { it.accountId == id }?.debit ?: 0.0)

    ScreenScaffold(title = "الصندوق والإيصالات", onBack = { nav.popBackStack() }) {
        SectionCard(title = "الأرصدة الحالية") {
            KvRow("الصندوق (نقد)", "${fmtMoney(balanceOf(cashId))} $cur", bold = true, valueColor = GreenPrimary)
            KvRow("المصرف (حوالات وشيكات)", "${fmtMoney(balanceOf(bankId))} $cur")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { nav.navigate("voucher_edit?kind=${VoucherKind.RECEIPT}") },
                modifier = Modifier.weight(1f)
            ) { Text("+ إيصال قبض") }
            Button(
                onClick = { nav.navigate("voucher_edit?kind=${VoucherKind.PAYMENT}") },
                modifier = Modifier.weight(1f)
            ) { Text("+ إيصال دفع") }
        }
        ChipRow(
            options = listOf("JOURNAL" to "اليومية", "VOUCHERS" to "الإيصالات"),
            selected = tab,
            onSelect = { tab = it }
        )

        if (tab == "JOURNAL") {
            SectionCard(title = "دفتر اليومية") {
                ChipRow(
                    options = listOf("CASH" to "الصندوق", "BANK" to "المصرف"),
                    selected = account,
                    onSelect = { account = it }
                )
                ChipRow(
                    options = listOf("DAY" to "يوم", "MONTH" to "شهر", "YEAR" to "سنة", "ALL" to "الكل"),
                    selected = range,
                    onSelect = { range = it }
                )
                if (range != "ALL") DateField("التاريخ المرجعي للفترة", anchor, { anchor = it })
            }
            val b = book
            if (b == null) EmptyHint("جارٍ التحميل...") else {
                SectionCard {
                    KvRow("رصيد أول الفترة", "${fmtMoney(b.opening)} $cur")
                    val totalIn = round2(b.lines.sumOf { it.debit })
                    val totalOut = round2(b.lines.sumOf { it.credit })
                    KvRow("مجموع المقبوض", "${fmtMoney(totalIn)} $cur", valueColor = GreenPrimary)
                    KvRow("مجموع المدفوع", "${fmtMoney(totalOut)} $cur", valueColor = RedAccent)
                    KvRow("رصيد آخر الفترة", "${fmtMoney(b.closing)} $cur", bold = true, valueColor = GreenPrimary)
                }
                if (b.lines.isEmpty()) EmptyHint("لا توجد حركات في هذه الفترة")
                var running = b.opening
                b.lines.groupBy { fmtDate(it.date) }.forEach { (day, lines) ->
                    SectionCard(title = day) {
                        lines.forEach { l ->
                            running = round2(running + l.debit - l.credit)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(l.description, style = MaterialTheme.typography.bodySmall)
                                    Text(refLabel(l.refType), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (l.debit > 0) Text("+ ${fmtMoney(l.debit)}", color = GreenPrimary, fontWeight = FontWeight.SemiBold)
                                    if (l.credit > 0) Text("- ${fmtMoney(l.credit)}", color = RedAccent, fontWeight = FontWeight.SemiBold)
                                    Text("الرصيد ${fmtMoney(running)}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (vouchers.isEmpty()) EmptyHint("لا توجد إيصالات بعد")
            vouchers.forEach { v ->
                SectionCard {
                    TitleWithBadge(
                        v.number, voucherKindLabel(v.kind),
                        if (v.kind == VoucherKind.RECEIPT) GreenPrimary else GoldAccent
                    )
                    KvRow("التاريخ", fmtDate(v.date))
                    KvRow(if (v.kind == VoucherKind.RECEIPT) "الزبون" else "المورد", v.partyName)
                    KvRow(if (v.kind == VoucherKind.RECEIPT) "الدافع" else "القابض", v.personName)
                    KvRow("المبلغ", "${fmtMoney(v.amount)} $cur", bold = true, valueColor = GreenPrimary)
                    KvRow("طريقة الدفع", voucherMethodLabel(v.method))
                    if (v.docNumber.isNotBlank()) {
                        KvRow("رقم الوثيقة", v.docNumber + if (v.docDate > 0) " (${fmtDate(v.docDate)})" else "")
                    }
                    if (v.note.isNotBlank()) Text(v.note, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = {
                            BackupManager.shareText(ctx, voucherText(v, cur, settings?.companyName ?: ""), "${voucherKindLabel(v.kind)} ${v.number}")
                        }) { Icon(Icons.Filled.Share, contentDescription = "مشاركة", tint = GreenSecondary) }
                        IconButton(onClick = { deleting = v }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                        }
                    }
                }
            }
        }
    }

    deleting?.let { v ->
        ConfirmDialog(
            title = "حذف إيصال",
            text = "سيُحذف الإيصال ${v.number} ويُعكس قيده، وتعود الدفعات التي سدّدها غير مسددة. هل أنت متأكد؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val err = repo.deleteVoucher(v.id)
                    Toast.makeText(ctx, err ?: "تم حذف الإيصال وعكس قيده", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { deleting = null }
        )
    }
}
