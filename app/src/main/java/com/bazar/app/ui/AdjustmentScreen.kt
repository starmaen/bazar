package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.data.Customer
import com.bazar.app.data.InvType
import com.bazar.app.data.Repository
import com.bazar.app.data.Supplier
import com.bazar.app.util.AccException
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.fmtQty
import com.bazar.app.util.parseNum
import com.bazar.app.util.round2
import com.bazar.app.util.typeLabel
import kotlinx.coroutines.launch

/**
 * فاتورة تالف / مرتجع مبيعات / مرتجع مشتريات لمخزون المركز.
 * (الأمانات تخرج تلقائياً من مخزون الأمانات: مرتجع وتالف الأمانة يُسجَّلان من شاشة «الأمانات».)
 */
@Composable
fun AdjustmentScreen(nav: NavHostController, typeArg: String) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    val warehouses by remember { repo.db.warehouseDao().observeAll() }.collectAsState(initial = emptyList())
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    val allItems by remember { repo.db.itemDao().observeAll() }.collectAsState(initial = emptyList())

    var type by remember {
        mutableStateOf(if (typeArg == InvType.SALE_RETURN || typeArg == InvType.PURCHASE_RETURN) typeArg else InvType.WASTE)
    }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var warehouseId by remember { mutableStateOf(0L) }
    var partyId by remember { mutableStateOf<Long?>(null) }
    var settle by remember { mutableStateOf("ACC") }
    var notes by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf(ItemDraft(1)) }
    var nextKey by remember { mutableStateOf(2L) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(warehouses) {
        if (warehouseId == 0L) warehouseId = warehouses.firstOrNull()?.id ?: 0L
    }
    val stockRows by remember(warehouseId) { repo.db.stockDao().observeRows(warehouseId) }.collectAsState(initial = emptyList())

    fun costOf(name: String): Double =
        stockRows.firstOrNull { it.name == name }?.cost ?: allItems.firstOrNull { it.name == name }?.cost ?: 0.0

    val fromStock = type == InvType.WASTE || type == InvType.PURCHASE_RETURN
    val options: List<Pair<String, String>> =
        if (fromStock) stockRows.filter { it.qty > 0 }.map { it.name to "متاح ${fmtQty(it.qty)} كغ | تكلفة ${fmtMoney(it.cost)}" }
        else allItems.map { it.name to "" }
    val hasPrice = type != InvType.WASTE

    val costTotal = round2(items.sumOf { parseNum(it.weight) * costOf(it.name.trim()) })
    val refundTotal = round2(items.sumOf { parseNum(it.weight) * (parseNum(it.price).let { p -> if (p > 0) p else if (type == InvType.PURCHASE_RETURN) costOf(it.name.trim()) else 0.0 }) })

    ScreenScaffold(title = "تالف ومرتجع", onBack = { nav.popBackStack() }) {
        SectionCard(title = "نوع العملية") {
            ChipRow(
                options = listOf(
                    InvType.WASTE to "تالف",
                    InvType.SALE_RETURN to "مرتجع مبيعات",
                    InvType.PURCHASE_RETURN to "مرتجع مشتريات"
                ),
                selected = type,
                onSelect = {
                    type = it
                    partyId = null
                    items.clear(); items += ItemDraft(nextKey); nextKey++
                }
            )
            Text(
                when (type) {
                    InvType.WASTE -> "تالف من مخزون المركز: يخرج من المستودع ويُحتسب خسارة (تالف وهالك) بسعر التكلفة ضمن المصاريف."
                    InvType.SALE_RETURN -> "بضاعة أعادها زبون: تعود للمستودع بتكلفتها، ويُخفَّض دينه (أو تُردّ له نقداً) وتُسجَّل في مردودات المبيعات."
                    else -> "بضاعة تُرجَع إلى المورد: تخرج من المستودع ويُخفَّض دين المورد (أو يُستردّ نقداً)، وفرق السعر عن التكلفة يُحتسب خسارة/ربح."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "بضاعة الأمانة (مرتجع/تالف المزارعين) تخرج تلقائياً من مخزون الأمانات ومن بضاعة المورد، وتُسجَّل من شاشة «الأمانات».",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { nav.navigate("consignment") }, modifier = Modifier.weight(1f)) { Text("شاشة الأمانات") }
                OutlinedButton(onClick = { nav.navigate("invoices/$type") }, modifier = Modifier.weight(1f)) { Text("سجل ${typeLabel(type)}") }
            }
        }

        SectionCard(title = "البيانات") {
            DateField("التاريخ", date, { date = it })
            DropdownField(
                label = "المستودع",
                selected = warehouses.firstOrNull { it.id == warehouseId },
                options = warehouses,
                labelOf = { it.name },
                onSelect = { warehouseId = it.id }
            )
            if (type == InvType.SALE_RETURN) {
                DropdownField<Customer?>(
                    label = "الزبون",
                    selected = customers.firstOrNull { it.id == partyId },
                    options = listOf<Customer?>(null) + customers,
                    labelOf = { it?.name ?: "بدون (نقدي)" },
                    onSelect = { partyId = it?.id }
                )
            } else if (type == InvType.PURCHASE_RETURN) {
                DropdownField<Supplier?>(
                    label = "المورد",
                    selected = suppliers.firstOrNull { it.id == partyId },
                    options = listOf<Supplier?>(null) + suppliers,
                    labelOf = { it?.name ?: "بدون (نقدي)" },
                    onSelect = { partyId = it?.id }
                )
            }
        }

        SectionCard(title = "المواد") {
            if (options.isEmpty()) {
                Text(
                    if (fromStock) "لا توجد مواد برصيد في هذا المستودع." else "لا توجد مواد مسجلة. أضفها من «المستودعات».",
                    style = MaterialTheme.typography.labelMedium, color = RedAccent
                )
            }
            items.forEachIndexed { idx, draft ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DropdownField<Pair<String, String>>(
                        label = "اختر المادة",
                        selected = options.firstOrNull { it.first == draft.name } ?: if (draft.name.isBlank()) null else (draft.name to ""),
                        options = options,
                        labelOf = { if (it.second.isBlank()) it.first else "${it.first} — ${it.second}" },
                        onSelect = {
                            val c = costOf(it.first)
                            items[idx] = draft.copy(
                                name = it.first,
                                price = if (type == InvType.PURCHASE_RETURN && draft.price.isBlank() && c > 0) round2(c).toString() else draft.price
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (items.size > 1) {
                        IconButton(onClick = { items.removeAt(idx) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(draft.weight, { items[idx] = draft.copy(weight = it) }, "الوزن (كغ)", numeric = true, modifier = Modifier.weight(1f))
                    if (hasPrice) {
                        AppTextField(
                            draft.price, { items[idx] = draft.copy(price = it) },
                            if (type == InvType.SALE_RETURN) "سعر الكغ المُرَدّ" else "سعر الكغ (سعر المورد)",
                            numeric = true, modifier = Modifier.weight(1f)
                        )
                    }
                }
                val c = costOf(draft.name.trim())
                if (draft.name.isNotBlank()) {
                    Text(
                        "تكلفة الكغ: ${fmtMoney(c)} $cur" + if (type == InvType.WASTE) " | قيمة التالف: ${fmtMoney(parseNum(draft.weight) * c)} $cur" else "",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            OutlinedButton(onClick = { items += ItemDraft(nextKey); nextKey++ }, modifier = Modifier.fillMaxWidth()) { Text("+ مادة") }
        }

        SectionCard(title = "الحساب") {
            KvRow("قيمة البضاعة بالتكلفة", "${fmtMoney(costTotal)} $cur")
            if (hasPrice) KvRow(if (type == InvType.SALE_RETURN) "المبلغ المُرَدّ للزبون" else "المبلغ المستحق من المورد", "${fmtMoney(refundTotal)} $cur", bold = true, valueColor = GreenPrimary)
            if (type == InvType.PURCHASE_RETURN && refundTotal != costTotal) {
                val d = round2(refundTotal - costTotal)
                KvRow(if (d < 0) "خسارة الفرق" else "ربح الفرق", "${fmtMoney(kotlin.math.abs(d))} $cur", valueColor = if (d < 0) RedAccent else GreenPrimary)
            }
            if (type == InvType.WASTE) KvRow("تُحتسب خسارة (تالف وهالك)", "${fmtMoney(costTotal)} $cur", bold = true, valueColor = RedAccent)
            if (hasPrice) {
                ChipRow(
                    options = listOf(
                        "ACC" to "على حساب الطرف",
                        "CASH" to if (type == InvType.SALE_RETURN) "نقداً من الصندوق" else "نقداً إلى الصندوق"
                    ),
                    selected = settle,
                    onSelect = { settle = it }
                )
            }
            AppTextField(notes, { notes = it }, "السبب / ملاحظات", singleLine = false)
        }

        Button(
            enabled = !saving, modifier = Modifier.fillMaxWidth(),
            onClick = {
                saving = true
                scope.launch {
                    try {
                        repo.saveAdjustment(
                            type, date, warehouseId, partyId,
                            items.map { Repository.AdjustmentLine(it.name, parseNum(it.weight), parseNum(it.price)) },
                            settle == "CASH" && hasPrice, notes
                        )
                        Toast.makeText(ctx, "تم الحفظ وترحيل القيد وتحديث المخزون", Toast.LENGTH_SHORT).show()
                        nav.popBackStack()
                    } catch (e: AccException) {
                        Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "تعذر الحفظ: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    saving = false
                }
            }
        ) { Text(if (saving) "جارٍ الحفظ..." else "حفظ وترحيل") }
    }
}
