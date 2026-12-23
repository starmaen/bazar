package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.data.AccType
import com.bazar.app.data.Customer
import com.bazar.app.data.ProfitLoss
import com.bazar.app.data.RefType
import com.bazar.app.data.Repository
import com.bazar.app.data.StatementLine
import com.bazar.app.data.Supplier
import com.bazar.app.util.AccException
import com.bazar.app.util.customerCatLabel
import com.bazar.app.util.endOfYear
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.startOfYear
import com.bazar.app.util.supplierCatLabel
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
private fun <T : Any> loadState(vararg keys: Any?, loader: suspend () -> T): T? {
    val state = remember(*keys) { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) {
        state.value = loader()
    }
    return state.value
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(nav: NavHostController) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf(
        "الأرباح والخسائر", "صافي الربح", "المصروفات", "كشف حساب", "الحركة النقدية", "الإقفال والترحيل"
    )
    ScreenScaffold(title = "التقارير", onBack = { nav.popBackStack() }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.take(3).forEachIndexed { i, t ->
                    androidx.compose.material3.FilterChip(
                        selected = tab == i, onClick = { tab = i },
                        label = { Text(t, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.drop(3).forEachIndexed { i, t ->
                    androidx.compose.material3.FilterChip(
                        selected = tab == i + 3, onClick = { tab = i + 3 },
                        label = { Text(t, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        when (tab) {
            0 -> ProfitLossTab()
            1 -> NetProfitTab()
            2 -> ExpensesTab()
            3 -> StatementTab()
            4 -> CashFlowTab()
            else -> ClosingTab()
        }
    }
}

@Composable
private fun YearSelector(year: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        IconButton(onClick = { onChange(year - 1) }) { Text("‹", style = MaterialTheme.typography.titleLarge, color = GreenPrimary) }
        Text("السنة المالية $year", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GreenPrimary)
        IconButton(onClick = { onChange(year + 1) }) { Text("›", style = MaterialTheme.typography.titleLarge, color = GreenPrimary) }
    }
}

@Composable
private fun ProfitLossTab() {
    val repo = rememberRepo()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }
    val pl: ProfitLoss? = loadState(year) { repo.profitAndLoss(startOfYear(year), endOfYear(year)) }

    YearSelector(year) { year = it }
    if (pl == null) {
        EmptyHint("جارٍ الحساب...")
        return
    }
    SectionCard(title = "الإيرادات") {
        if (pl.revenues.isEmpty()) EmptyHint("لا توجد إيرادات")
        pl.revenues.forEach { (acc, v) -> KvRow(acc.name, "${fmtMoney(v)} $cur") }
        KvRow("إجمالي الإيرادات", "${fmtMoney(pl.totalRevenue)} $cur", bold = true, valueColor = GreenPrimary)
    }
    SectionCard(title = "المصروفات وتكلفة المبيعات") {
        if (pl.expenses.isEmpty()) EmptyHint("لا توجد مصروفات")
        pl.expenses.forEach { (acc, v) -> KvRow(acc.name, "${fmtMoney(v)} $cur") }
        KvRow("إجمالي المصروفات", "${fmtMoney(pl.totalExpense)} $cur", bold = true, valueColor = RedAccent)
    }
    SectionCard(title = "المحصلة") {
        val profit = pl.netProfit
        KvRow(
            if (profit >= 0) "صافي الربح" else "صافي الخسارة",
            "${fmtMoney(kotlin.math.abs(profit))} $cur",
            bold = true,
            valueColor = if (profit >= 0) GreenPrimary else RedAccent
        )
    }
}

@Composable
private fun NetProfitTab() {
    val repo = rememberRepo()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var mode by remember { mutableStateOf("MONTH") }
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }
    ChipRow(
        options = listOf("WEEK" to "أسبوعي", "MONTH" to "شهري", "YEAR" to "سنوي"),
        selected = mode,
        onSelect = { mode = it }
    )
    if (mode == "MONTH" || mode == "YEAR") YearSelector(year) { year = it }

    val rows: List<Pair<String, Double>> = loadState(mode, year) { profitSeries(repo, mode, year) } ?: emptyList()

    SectionCard(title = "صافي الربح " + when (mode) {
        "WEEK" -> "(آخر 8 أسابيع)"
        "MONTH" -> "(أشهر سنة $year)"
        else -> "(السنوات)"
    }) {
        if (rows.isEmpty()) EmptyHint("لا توجد بيانات")
        rows.forEach { (label, v) ->
            KvRow(label, "${fmtMoney(v)} $cur", valueColor = if (v >= 0) GreenPrimary else RedAccent)
        }
        if (rows.isNotEmpty()) {
            KvRow("الإجمالي", "${fmtMoney(rows.sumOf { it.second })} $cur", bold = true, valueColor = GreenPrimary)
        }
    }
    Text(
        "صافي الربح = الإيرادات - (تكلفة المبيعات + المصروفات)، محسوب من القيود المحاسبية.",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
    )
}

private suspend fun profitSeries(repo: Repository, mode: String, year: Int): List<Pair<String, Double>> {
    val accounts = repo.accounts().associateBy { it.id }
    val cal = Calendar.getInstance()
    when (mode) {
        "MONTH" -> {
            val entries = repo.db.entryDao().entriesBetween(startOfYear(year), endOfYear(year))
            val sums = DoubleArray(13)
            for (e in entries) {
                cal.timeInMillis = e.entry.date
                val m = cal.get(Calendar.MONTH) + 1
                for (l in e.lines) {
                    val acc = accounts[l.accountId] ?: continue
                    when (acc.type) {
                        AccType.REVENUE -> sums[m] += (l.credit - l.debit)
                        AccType.EXPENSE -> sums[m] -= (l.debit - l.credit)
                    }
                }
            }
            return (1..12).map { monthName(it) to Math.round(sums[it] * 100.0) / 100.0 }
        }
        "YEAR" -> {
            val entries = repo.db.entryDao().entriesBetween(startOfYear(2000), endOfYear(2100))
            val sums = sortedMapOf<Int, Double>()
            for (e in entries) {
                cal.timeInMillis = e.entry.date
                val y = cal.get(Calendar.YEAR)
                for (l in e.lines) {
                    val acc = accounts[l.accountId] ?: continue
                    when (acc.type) {
                        AccType.REVENUE -> sums[y] = (sums[y] ?: 0.0) + (l.credit - l.debit)
                        AccType.EXPENSE -> sums[y] = (sums[y] ?: 0.0) - (l.debit - l.credit)
                    }
                }
            }
            return sums.map { (y, v) -> "سنة $y" to Math.round(v * 100.0) / 100.0 }
        }
        else -> {
            val today = Calendar.getInstance()
            today.set(Calendar.HOUR_OF_DAY, 0); today.set(Calendar.MINUTE, 0)
            today.set(Calendar.SECOND, 0); today.set(Calendar.MILLISECOND, 0)
            val dayMs = 24 * 60 * 60 * 1000L
            val endToday = today.timeInMillis + dayMs - 1
            val start = today.timeInMillis - 7 * dayMs
            val entries = repo.db.entryDao().entriesBetween(start, endToday)
            val sums = DoubleArray(8)
            for (e in entries) {
                val idx = ((e.entry.date - start) / (7 * dayMs)).toInt().coerceIn(0, 7)
                for (l in e.lines) {
                    val acc = accounts[l.accountId] ?: continue
                    when (acc.type) {
                        AccType.REVENUE -> sums[idx] += (l.credit - l.debit)
                        AccType.EXPENSE -> sums[idx] -= (l.debit - l.credit)
                    }
                }
            }
            return (0..7).map { i ->
                val s = start + i * 7 * dayMs
                val e = s + 7 * dayMs - 1
                "من ${fmtDate(s)} إلى ${fmtDate(e)}" to Math.round(sums[i] * 100.0) / 100.0
            }
        }
    }
}

@Composable
private fun ExpensesTab() {
    val repo = rememberRepo()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }
    val pl: ProfitLoss? = loadState(year) { repo.profitAndLoss(startOfYear(year), endOfYear(year)) }
    val entries = loadState(year) { repo.db.entryDao().entriesBetween(startOfYear(year), endOfYear(year)) } ?: emptyList()
    val accounts = loadState(year) { repo.accounts() } ?: emptyList()

    YearSelector(year) { year = it }
    val expenseAccIds = remember(accounts) { accounts.filter { it.type == AccType.EXPENSE }.map { it.id }.toSet() }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val total = pl?.totalExpense ?: 0.0

    SectionCard(title = "إجمالي المصروفات وتكلفة المبيعات لسنة $year") {
        KvRow("الإجمالي", "${fmtMoney(total)} $cur", bold = true, valueColor = RedAccent)
    }
    SectionCard(title = "حسب الحساب") {
        val exp = pl?.expenses ?: emptyList()
        if (exp.isEmpty()) EmptyHint("لا توجد مصروفات")
        exp.forEach { (acc, v) -> KvRow(acc.name, "${fmtMoney(v)} $cur") }
    }
    SectionCard(title = "التفاصيل (القيود المدينة لحسابات المصروفات)") {
        var any = false
        entries.sortedByDescending { it.entry.date }.forEach { e ->
            e.lines.filter { it.accountId in expenseAccIds && it.debit > 0 }.forEach { l ->
                any = true
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("${accMap[l.accountId]?.name ?: ""} - ${e.entry.description}", style = MaterialTheme.typography.bodySmall)
                        Text(fmtDate(e.entry.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                    }
                    Text("${fmtMoney(l.debit)} $cur", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = RedAccent)
                }
            }
        }
        if (!any) EmptyHint("لا توجد حركات مصروفات")
    }
}

@Composable
private fun StatementTab() {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var isCustomer by remember { mutableStateOf(true) }
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    var customerId by remember { mutableStateOf<Long?>(null) }
    var supplierId by remember { mutableStateOf<Long?>(null) }
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }

    ChipRow(
        options = listOf("C" to "كشف حساب زبون", "S" to "كشف حساب مورد"),
        selected = if (isCustomer) "C" else "S",
        onSelect = { isCustomer = it == "C" }
    )
    YearSelector(year) { year = it }
    val selectedCustomer = customers.firstOrNull { it.id == customerId }
    val selectedSupplier = suppliers.firstOrNull { it.id == supplierId }
    if (isCustomer) {
        DropdownField(
            "الزبون", selectedCustomer, listOf<Customer?>(null) + customers,
            { it?.let { c -> "${c.name} (${customerCatLabel(c.category)})" } ?: "اختر الزبون" },
            { customerId = it?.id }
        )
    } else {
        DropdownField(
            "المورد", selectedSupplier, listOf<Supplier?>(null) + suppliers,
            { it?.let { s -> "${s.name} (${supplierCatLabel(s.category)})" } ?: "اختر المورد" },
            { supplierId = it?.id }
        )
    }
    val accountId: Long? = if (isCustomer) selectedCustomer?.accountId else selectedSupplier?.accountId
    val lines: List<StatementLine> = loadState(accountId, year) {
        if (accountId == null) emptyList() else repo.statement(accountId, startOfYear(year), endOfYear(year))
    } ?: emptyList()

    if (accountId == null) {
        EmptyHint("اختر الطرف لعرض كشف الحساب")
        return
    }
    val partyAddress = if (isCustomer) selectedCustomer?.address else selectedSupplier?.address
    val partyPhone = if (isCustomer) selectedCustomer?.phone else selectedSupplier?.phone
    SectionCard(title = "كشف الحساب لسنة $year") {
        if (!partyAddress.isNullOrBlank()) Text("العنوان: $partyAddress", style = MaterialTheme.typography.bodySmall)
        if (!partyPhone.isNullOrBlank()) Text("هاتف: $partyPhone", style = MaterialTheme.typography.bodySmall)
        if (lines.isEmpty()) EmptyHint("لا توجد حركات")
        var running = 0.0
        lines.forEach { l ->
            running += l.debit - l.credit
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(l.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text(fmtDate(l.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                }
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    if (l.debit > 0) Text("مدين ${fmtMoney(l.debit)}", style = MaterialTheme.typography.bodySmall, color = GreenPrimary)
                    if (l.credit > 0) Text("دائن ${fmtMoney(l.credit)}", style = MaterialTheme.typography.bodySmall, color = GoldAccent)
                    Text("الرصيد ${fmtMoney(running)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        val totalDr = lines.sumOf { it.debit }
        val totalCr = lines.sumOf { it.credit }
        androidx.compose.material3.HorizontalDivider(color = GreenPale)
        KvRow("مجموع المدين", "${fmtMoney(totalDr)} $cur")
        KvRow("مجموع الدائن", "${fmtMoney(totalCr)} $cur")
        val bal = totalDr - totalCr
        val balLabel = if (isCustomer) {
            if (bal >= 0) "الرصيد النهائي (عليه)" else "الرصيد النهائي (له)"
        } else {
            if (bal <= 0) "الرصيد النهائي (له علينا)" else "الرصيد النهائي (له رصيد لنا)"
        }
        KvRow(balLabel, "${fmtMoney(kotlin.math.abs(bal))} $cur", bold = true, valueColor = GreenPrimary)
        if (lines.isNotEmpty()) {
            OutlinedButton(onClick = {
                val sb = StringBuilder()
                sb.appendLine("كشف حساب ${if (isCustomer) selectedCustomer?.name else selectedSupplier?.name} - سنة $year")
                if (!partyAddress.isNullOrBlank()) sb.appendLine("العنوان: $partyAddress")
                sb.appendLine("-------------------------")
                var r = 0.0
                lines.forEach { l ->
                    r += l.debit - l.credit
                    sb.appendLine("${fmtDate(l.date)} | ${l.description} | مدين ${fmtMoney(l.debit)} | دائن ${fmtMoney(l.credit)} | الرصيد ${fmtMoney(r)}")
                }
                sb.appendLine("-------------------------")
                sb.appendLine("$balLabel: ${fmtMoney(kotlin.math.abs(bal))} $cur")
                com.bazar.app.backup.BackupManager.shareText(ctx, sb.toString().trim(), "كشف حساب")
            }, modifier = Modifier.fillMaxWidth()) { Text("مشاركة الكشف نصياً") }
        }
    }
    if (!isCustomer && selectedSupplier != null) {
        ConsignmentMovesSection(supplierId = selectedSupplier.id, title = "حركة أمانات ${selectedSupplier.name}")
    }
}

@Composable
private fun CashFlowTab() {
    val repo = rememberRepo()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }
    val lines: List<StatementLine> = loadState(year) {
        val cashId = repo.cashAccountId()
        repo.statement(cashId, startOfYear(year), endOfYear(year))
    } ?: emptyList()
    YearSelector(year) { year = it }
    SectionCard(title = "الحركة النقدية (الصندوق) لسنة $year") {
        if (lines.isEmpty()) EmptyHint("لا توجد حركات نقدية")
        var running = 0.0
        lines.forEach { l ->
            running += l.debit - l.credit
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(l.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text(fmtDate(l.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                }
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    if (l.debit > 0) Text("قبض ${fmtMoney(l.debit)}", style = MaterialTheme.typography.bodySmall, color = GreenPrimary)
                    if (l.credit > 0) Text("صرف ${fmtMoney(l.credit)}", style = MaterialTheme.typography.bodySmall, color = RedAccent)
                    Text("الرصيد ${fmtMoney(running)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        val totalIn = lines.sumOf { it.debit }
        val totalOut = lines.sumOf { it.credit }
        androidx.compose.material3.HorizontalDivider(color = GreenPale)
        KvRow("إجمالي المقبوضات", "${fmtMoney(totalIn)} $cur", valueColor = GreenPrimary)
        KvRow("إجمالي المدفوعات", "${fmtMoney(totalOut)} $cur", valueColor = RedAccent)
        KvRow("صافي الحركة النقدية", "${fmtMoney(totalIn - totalOut)} $cur", bold = true, valueColor = GreenPrimary)
        KvRow("رصيد الصندوق في نهاية السنة", "${fmtMoney(totalIn - totalOut)} $cur", bold = true, valueColor = GreenPrimary)
    }
}

@Composable
private fun ClosingTab() {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var year by remember { mutableStateOf(settings?.fiscalYear ?: nowYear()) }
    var refresh by remember { mutableStateOf(0) }
    val closed: Boolean = loadState(year, refresh) { repo.db.entryDao().countByRefTypeAndYear(RefType.CLOSING, year) > 0 } ?: false
    var confirmClose by remember { mutableStateOf(false) }
    var confirmReopen by remember { mutableStateOf(false) }
    var resultMsg by remember { mutableStateOf("") }

    YearSelector(year) { year = it; resultMsg = "" }
    SectionCard(title = "حالة السنة المالية $year") {
        Text(
            if (closed) "السنة $year مقفلة، وتم ترحيل الأرصدة إلى سنة ${year + 1}."
            else "السنة $year مفتوحة. الإقفال ينقل صافي الربح إلى الأرباح المحتجزة ويرحّل أرصدة الأصول والالتزامات كقيد افتتاحي للسنة القادمة.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (closed) GreenPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!closed) {
            Button(onClick = { confirmClose = true }, modifier = Modifier.fillMaxWidth()) { Text("إقفال سنة $year وترحيل الأرصدة") }
        } else {
            OutlinedButton(onClick = { confirmReopen = true }, modifier = Modifier.fillMaxWidth()) { Text("فتح السنة $year (إلغاء الإقفال)") }
        }
        if (resultMsg.isNotBlank()) {
            Text(resultMsg, fontWeight = FontWeight.Bold, color = GreenPrimary)
        }
    }
    if (closed) {
        val pl: ProfitLoss? = loadState(year, refresh) { repo.profitAndLoss(startOfYear(year), endOfYear(year)) }
        if (pl != null) {
            SectionCard(title = "ملخص سنة $year") {
                KvRow("إجمالي الإيرادات", "${fmtMoney(pl.totalRevenue)} $cur")
                KvRow("إجمالي المصروفات", "${fmtMoney(pl.totalExpense)} $cur")
                KvRow(
                    if (pl.netProfit >= 0) "صافي الربح المحول للأرباح المحتجزة" else "صافي الخسارة المحولة",
                    "${fmtMoney(kotlin.math.abs(pl.netProfit))} $cur",
                    bold = true,
                    valueColor = if (pl.netProfit >= 0) GreenPrimary else RedAccent
                )
            }
        }
    }

    if (confirmClose) {
        ConfirmDialog(
            title = "إقفال سنة $year",
            text = "سيتم إصدار قيد إقفال وإقفال حسابات الإيرادات والمصروفات، ثم ترحيل الأرصدة كقيد افتتاحي لسنة ${year + 1}. هل تريد المتابعة؟",
            confirmLabel = "إقفال",
            onConfirm = {
                scope.launch {
                    try {
                        val profit = repo.closeYear(year)
                        resultMsg = "تم الإقفال بنجاح. صافي الربح: ${fmtMoney(profit)} $cur"
                        refresh++
                        Toast.makeText(ctx, resultMsg, Toast.LENGTH_LONG).show()
                    } catch (e: AccException) {
                        resultMsg = e.message ?: "خطأ"
                    } catch (e: Exception) {
                        resultMsg = "خطأ: ${e.message}"
                    }
                }
            },
            onDismiss = { confirmClose = false }
        )
    }
    if (confirmReopen) {
        ConfirmDialog(
            title = "فتح سنة $year",
            text = "سيتم حذف قيد الإقفال وقيد الترحيل الافتتاحي لسنة ${year + 1}. هل تريد المتابعة؟",
            confirmLabel = "فتح السنة",
            onConfirm = {
                scope.launch {
                    val err = repo.reopenYear(year)
                    if (err != null) {
                        Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                    } else {
                        resultMsg = "تم فتح السنة $year"
                        refresh++
                    }
                }
            },
            onDismiss = { confirmReopen = false }
        )
    }
}
