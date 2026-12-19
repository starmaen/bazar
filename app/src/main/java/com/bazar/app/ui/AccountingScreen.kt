package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.data.AccType
import com.bazar.app.data.Account
import com.bazar.app.data.RefType
import com.bazar.app.util.AccException
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.parseNum
import com.bazar.app.util.refLabel
import com.bazar.app.util.yearOf
import kotlinx.coroutines.launch

fun accTypeLabel(t: String): String = when (t) {
    AccType.ASSET -> "أصول"
    AccType.LIABILITY -> "التزامات"
    AccType.EQUITY -> "حقوق ملكية"
    AccType.REVENUE -> "إيرادات"
    AccType.EXPENSE -> "مصروفات"
    else -> t
}

@Composable
fun AccountingScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) } // 0 = القيود وأول المدة, 1 = دليل الحسابات

    ScreenScaffold(title = "المحاسبة", onBack = { nav.popBackStack() }) {
        ChipRow(
            options = listOf("0" to "القيود وأول المدة", "1" to "دليل الحسابات"),
            selected = tab.toString(),
            onSelect = { tab = it.toInt() }
        )
        if (tab == 0) JournalTab(repo, ctx, scope) else AccountsTab()
    }
}

@Composable
private fun JournalTab(repo: com.bazar.app.data.Repository, ctx: android.content.Context, scope: kotlinx.coroutines.CoroutineScope) {
    val accounts by remember { repo.db.accountDao().observeAll() }.collectAsState(initial = emptyList())
    val entries by remember { repo.db.entryDao().observeRecent() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    val stockRows by remember { repo.db.stockDao().observeAllStock() }.collectAsState(initial = emptyList())
    val cur = settings?.currency ?: ""
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    var showDialog by remember { mutableStateOf(false) }
    var deletingEntry by remember { mutableStateOf<Long?>(null) }
    var openingCash by remember { mutableStateOf("") }
    var openingMsg by remember { mutableStateOf("") }

    val invValue = stockRows.sumOf { it.qty * it.cost }
    val custDebts = customers.sumOf { it.openingBalance }
    val supDebts = suppliers.sumOf { it.openingBalance }

    SectionCard(title = "قيد يدوي (مصروفات جانبية: نقل، عمال، رواتب...)") {
        Button(onClick = { showDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("+ إضافة قيد يدوي") }
    }

    SectionCard(title = "أرصدة أول المدة") {
        val s = settings
        if (s?.openingPosted == true) {
            Text("تم ترحيل قيد أرصدة أول المدة (النقدية الافتتاحية: ${fmtMoney(s.openingCash)} $cur)", color = GreenPrimary, style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                "أدخل النقدية الموجودة في الصندوق أول المدة. تُحسب البضاعة من أرصدة الأصناف وتكلفتها، وديون الزبائن والموردين من بطاقاتهم.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            KvRow("بضاعة أول المدة (من المخزون)", "${fmtMoney(invValue)} $cur")
            KvRow("ديون على الزبائن (من بطاقاتهم)", "${fmtMoney(custDebts)} $cur")
            KvRow("ديون للموردين (من بطاقاتهم)", "${fmtMoney(supDebts)} $cur")
            AppTextField(openingCash, { openingCash = it }, "نقدية الصندوق أول المدة", numeric = true)
            if (openingMsg.isNotBlank()) Text(openingMsg, color = RedAccent, style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                scope.launch {
                    try {
                        val year = settings?.fiscalYear ?: yearOf(System.currentTimeMillis())
                        val err = repo.postOpening(parseNum(openingCash), year)
                        openingMsg = err ?: ""
                        if (err == null) Toast.makeText(ctx, "تم ترحيل قيد أول المدة", Toast.LENGTH_SHORT).show()
                    } catch (e: AccException) {
                        openingMsg = e.message ?: "خطأ"
                    } catch (e: Exception) {
                        openingMsg = e.message ?: "خطأ"
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("ترحيل قيد أول المدة") }
        }
    }

    SectionCard(title = "القيود اليومية (آخر 300 قيد)") {
        if (entries.isEmpty()) EmptyHint("لا توجد قيود بعد")
        entries.forEach { e ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.entry.description, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${fmtDate(e.entry.date)} - ${refLabel(e.entry.refType)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    if (e.entry.refType == RefType.MANUAL) {
                        IconButton(onClick = { deletingEntry = e.entry.id }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف القيد", tint = RedAccent)
                        }
                    }
                }
                e.lines.forEach { l ->
                    val acc = accountMap[l.accountId]
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            (acc?.name ?: "?") + if (l.note.isNotBlank() && l.note != e.entry.description) " - ${l.note}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            if (l.debit > 0) "مدين ${fmtMoney(l.debit)}" else "دائن ${fmtMoney(l.credit)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (l.debit > 0) GreenPrimary else GoldAccent
                        )
                    }
                }
                androidx.compose.material3.HorizontalDivider(color = GreenPale, modifier = Modifier.padding(vertical = 4.dp))
            }
        }
    }

    if (showDialog) {
        var date by remember { mutableStateOf(System.currentTimeMillis()) }
        var desc by remember { mutableStateOf("") }
        var debitAcc by remember { mutableStateOf<Account?>(null) }
        var creditAcc by remember { mutableStateOf<Account?>(null) }
        var amount by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        LaunchedEffect(accounts) {
            if (debitAcc == null) debitAcc = accounts.firstOrNull { it.code == "5190" } ?: accounts.firstOrNull { it.code.startsWith("5") }
            if (creditAcc == null) creditAcc = accounts.firstOrNull { it.code == "1000" }
        }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("قيد يدوي جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField("التاريخ", date, { date = it })
                    AppTextField(desc, { desc = it }, "البيان (مثل: أجور نقل)")
                    DropdownField("الحساب المدين (المصروف)", debitAcc, accounts, { "${it.code} - ${it.name}" }, { debitAcc = it })
                    DropdownField("الحساب الدائن (الصندوق عادة)", creditAcc, accounts, { "${it.code} - ${it.name}" }, { creditAcc = it })
                    AppTextField(amount, { amount = it }, "المبلغ", numeric = true)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = debitAcc
                    val c = creditAcc
                    if (desc.isBlank()) {
                        error = "أدخل البيان"
                    } else if (d == null || c == null) {
                        error = "اختر الحسابين"
                    } else if (parseNum(amount) <= 0) {
                        error = "أدخل مبلغاً صحيحاً"
                    } else {
                        scope.launch {
                            try {
                                repo.addManualEntry(date, desc.trim(), d.id, c.id, parseNum(amount))
                                showDialog = false
                            } catch (e: AccException) {
                                error = e.message ?: "خطأ"
                            }
                        }
                    }
                }) { Text("حفظ القيد") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("إلغاء") } }
        )
    }

    deletingEntry?.let { id ->
        ConfirmDialog(
            title = "حذف قيد",
            text = "هل تريد حذف هذا القيد اليدوي؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    repo.deleteManualEntry(id)
                    Toast.makeText(ctx, "تم حذف القيد", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { deletingEntry = null }
        )
    }
}

@Composable
private fun AccountsTab() {
    val repo = rememberRepo()
    val accounts by remember { repo.db.accountDao().observeAll() }.collectAsState(initial = emptyList())
    val balances by remember { repo.db.entryDao().observeAccountBalances() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    val balanceMap = balances.associate { it.accountId to it.debit }

    val groups = listOf(AccType.ASSET, AccType.LIABILITY, AccType.EQUITY, AccType.REVENUE, AccType.EXPENSE)
    groups.forEach { type ->
        val list = accounts.filter { it.type == type }
        if (list.isNotEmpty()) {
            SectionCard(title = accTypeLabel(type)) {
                list.forEach { a ->
                    val bal = balanceMap[a.id] ?: 0.0
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${a.code} - ${a.name}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            if (bal >= 0) "${fmtMoney(bal)} مدين" else "${fmtMoney(-bal)} دائن",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (bal >= 0) GreenPrimary else GoldAccent
                        )
                    }
                }
            }
        }
    }
    Text(
        "ملاحظة: الأرصدة تراكمية لكل الفترات. القوائم المالية في التقارير تُحسب حسب السنة المالية.",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
    )
}
