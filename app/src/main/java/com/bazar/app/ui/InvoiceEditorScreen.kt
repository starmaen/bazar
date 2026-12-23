package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.data.Customer
import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.Invoice
import com.bazar.app.data.InvoiceItem
import com.bazar.app.data.PayMethod
import com.bazar.app.data.Payment
import com.bazar.app.data.Supplier
import com.bazar.app.util.AccException
import com.bazar.app.util.commissionSettlement
import com.bazar.app.util.computeTotals
import com.bazar.app.util.isCommissionSale
import com.bazar.app.util.isConsignmentReceipt
import com.bazar.app.util.landedValues
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.fmtQty
import com.bazar.app.util.modeLabel
import com.bazar.app.util.parseNum
import com.bazar.app.util.round2
import com.bazar.app.util.typeLabel
import kotlinx.coroutines.launch
import java.util.Calendar

data class ItemDraft(
    val key: Long,
    val name: String = "",
    val weight: String = "",
    val price: String = ""
)

private fun addMonths(millis: Long, months: Int): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = millis
    cal.add(Calendar.MONTH, months)
    return cal.timeInMillis
}

fun buildSchedule(remaining: Double, count: Int, firstDue: Long): List<Payment> {
    if (count <= 0 || remaining <= 0) return emptyList()
    val each = round2(remaining / count)
    val list = mutableListOf<Payment>()
    var acc = 0.0
    for (i in 0 until count) {
        val amt = if (i == count - 1) round2(remaining - acc) else each
        acc = round2(acc + amt)
        list += Payment(
            invoiceId = 0, dueDate = addMonths(firstDue, i), amount = amt, paid = false,
            note = "القسط ${i + 1}"
        )
    }
    return list
}

/** الأنماط المسموحة لكل نوع: بيع (جملة/مفرق/عمولة) وشراء (عادي/استلام أمانة). */
private fun normalizeMode(type: String, mode: String): String = when {
    type == InvType.SALE && (mode == InvMode.WHOLESALE || mode == InvMode.RETAIL || mode == InvMode.COMMISSION) -> mode
    type == InvType.PURCHASE && mode == InvMode.CONSIGNMENT -> mode
    else -> InvMode.WHOLESALE
}

@Composable
fun InvoiceEditorScreen(
    nav: NavHostController, type: String, copyFrom: Long, initialMode: String = "",
    initialSupplierId: Long = 0L, fillFromConsignment: Boolean = false
) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    val warehouses by remember { repo.db.warehouseDao().observeAll() }.collectAsState(initial = emptyList())
    val cur = settings?.currency ?: ""
    val allItems by remember { repo.db.itemDao().observeAll() }.collectAsState(initial = emptyList())

    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var mode by remember { mutableStateOf(normalizeMode(type, initialMode)) }
    var warehouseId by remember { mutableStateOf(0L) }
    var customerId by remember { mutableStateOf<Long?>(null) }
    var supplierId by remember { mutableStateOf<Long?>(initialSupplierId.takeIf { it > 0 }) }
    var filledFromConsignment by remember { mutableStateOf(false) }
    var commissionRate by remember { mutableStateOf("") }
    var commissionAmount by remember { mutableStateOf("") }
    var commissionManual by remember { mutableStateOf(false) }
    var otherDiscounts by remember { mutableStateOf("") }
    var fees by remember { mutableStateOf("") }
    var sellerDiscount by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf(PayMethod.CASH) }
    var paidNow by remember { mutableStateOf("") }
    var farmerCashText by remember { mutableStateOf("") }
    var directText by remember { mutableStateOf("") }
    var transportText by remember { mutableStateOf("") }
    var laborText by remember { mutableStateOf("") }
    var otherCostText by remember { mutableStateOf("") }
    var instCount by remember { mutableStateOf("3") }
    var instFirstDate by remember { mutableStateOf(addMonths(System.currentTimeMillis(), 1)) }
    var notes by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf(ItemDraft(1)) }
    var nextKey by remember { mutableStateOf(2L) }
    var saving by remember { mutableStateOf(false) }
    var copyLabel by remember { mutableStateOf("") }

    LaunchedEffect(warehouses, copyFrom) {
        if (warehouseId == 0L && copyFrom == 0L) warehouseId = warehouses.firstOrNull()?.id ?: 0L
    }

    LaunchedEffect(settings) {
        val s = settings
        if (s != null && commissionRate.isBlank()) commissionRate = fmtQty(s.defaultCommissionRate)
    }

    // Load a copy of an existing invoice
    LaunchedEffect(copyFrom) {
        if (copyFrom > 0) {
            val inv = repo.db.invoiceDao().getById(copyFrom)
            if (inv != null) {
                val its = repo.db.invoiceDao().items(copyFrom)
                mode = normalizeMode(type, inv.mode)
                if (inv.transportCost > 0) transportText = round2(inv.transportCost).toString()
                if (inv.laborCost > 0) laborText = round2(inv.laborCost).toString()
                if (inv.otherCost > 0) otherCostText = round2(inv.otherCost).toString()
                customerId = inv.customerId
                supplierId = inv.supplierId
                commissionRate = fmtQty(inv.commissionRate)
                if (isCommissionSale(type, inv.mode)) {
                    if (inv.paidToFarmer > 0) farmerCashText = round2(inv.paidToFarmer).toString()
                    if (inv.directToFarmer > 0) directText = round2(inv.directToFarmer).toString()
                    commissionAmount = round2(inv.commission).toString()
                    commissionManual = true
                }
                otherDiscounts = if (inv.otherDiscounts > 0) round2(inv.otherDiscounts).toString() else ""
                fees = if (inv.fees > 0) round2(inv.fees).toString() else ""
                sellerDiscount = if (inv.sellerDiscount > 0) round2(inv.sellerDiscount).toString() else ""
                notes = inv.notes
                warehouseId = inv.warehouseId
                items.clear()
                var k = 1L
                its.forEach { it2 ->
                    items += ItemDraft(k++, it2.name, fmtQty(it2.weight), round2(it2.unitPrice).toString())
                }
                if (items.isEmpty()) items += ItemDraft(k++)
                nextKey = k
                copyLabel = "نسخة من الفاتورة ${inv.number} - التاريخ الجديد ${fmtDate(System.currentTimeMillis())}"
            }
        }
    }

    val itemTotals = items.map { round2(parseNum(it.weight) * parseNum(it.price)) }
    val isCommission = isCommissionSale(type, mode)
    val isReceipt = isConsignmentReceipt(type, mode)
    val stockRows by remember(warehouseId) { repo.db.stockDao().observeRows(warehouseId) }.collectAsState(initial = emptyList())
    // الأصناف تُختار من قائمة المواد المسجلة (لا كتابة يدوية). في بيع العمولة تظهر كل المواد ولو لم تكن في المستودع
    // أمانة المزارع المختار (مخزون الأمانات): المادة والكمية المتاحة
    val supplierLines by remember(supplierId) {
        supplierId?.let { repo.db.consignmentDao().observeOpenLinesOfSupplier(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val consAvail: Map<String, Double> = supplierLines.groupBy { it.itemName }
        .mapValues { e -> round2(e.value.sumOf { it.remaining() }) }
        .filter { it.value > 0 }
    val itemOptions: List<Pair<String, String>> =
        if (type == InvType.SALE && !isCommission) stockRows.filter { it.qty > 0 }.map { it.name to "متاح ${fmtQty(it.qty)} كغ | تكلفة ${fmtMoney(it.cost)}" }
        else if (isCommission) consAvail.map { it.key to "أمانة المزارع: متاح ${fmtQty(it.value)} كغ" } +
            allItems.map { it.name }.filter { it !in consAvail.keys }.map { it to "" }
        else allItems.map { it.name to "" }
    fun plainQty(q: Double): String = if (q % 1.0 == 0.0) q.toLong().toString() else q.toString()
    fun fillFromConsignment() {
        items.clear()
        consAvail.forEach { (n, q) -> items += ItemDraft(nextKey, n, plainQty(q)); nextKey++ }
        if (items.isEmpty()) items += ItemDraft(nextKey).also { nextKey++ }
    }
    LaunchedEffect(consAvail, fillFromConsignment) {
        if (fillFromConsignment && !filledFromConsignment && consAvail.isNotEmpty() && items.all { it.name.isBlank() }) {
            fillFromConsignment()
            filledFromConsignment = true
        }
    }
    // كميات تزيد عن أمانة المزارع تُباع كبيع مباشر (سمسرة) ولا تُرفض
    val overSale: List<Pair<String, Double>> = if (!isCommission) emptyList() else
        items.map { it.name.trim() }.filter { it.isNotEmpty() && consAvail.containsKey(it) }.distinct().mapNotNull { n ->
            val w = items.filter { it.name.trim() == n }.sumOf { parseNum(it.weight) }
            val over = round2(w - (consAvail[n] ?: 0.0))
            if (over > 0.0001) n to over else null
        }
    val pickerHint = when {
        itemOptions.isNotEmpty() -> ""
        isCommission -> "لا توجد مواد مسجلة. أضفها أولاً من «المستودعات ← إضافة صنف»"
        type == InvType.SALE -> "لا توجد مواد برصيد في هذا المستودع. أضف المواد وسجّل شراءً لها من «المستودعات»"
        else -> "لا توجد مواد مسجلة. أضفها أولاً من «المستودعات ← إضافة صنف»"
    }
    val autoCommission = round2(round2(itemTotals.sum()) * parseNum(commissionRate) / 100.0)
    val commissionInput = if (commissionManual) parseNum(commissionAmount) else autoCommission
    val totals = computeTotals(
        type, mode, itemTotals, commissionInput,
        parseNum(otherDiscounts), parseNum(fees), parseNum(sellerDiscount)
    )
    val subtotal = totals.subtotal
    val commission = totals.commission
    val other = totals.other
    val feesVal = totals.fees
    val sellerDisc = totals.sellerDiscount
    val net = totals.net
    val payBase = totals.payBase
    val cs = commissionSettlement(totals, paymentMethod == PayMethod.CASH, parseNum(paidNow), parseNum(farmerCashText), parseNum(directText))
    val paid = if (isCommission) cs.toBox
    else if (paymentMethod == PayMethod.CASH) payBase.coerceAtLeast(0.0) else parseNum(paidNow).coerceIn(0.0, payBase.coerceAtLeast(0.0))
    val remaining = if (isCommission) cs.buyerRemaining else round2(payBase - paid)
    // مصاريف الشراء (نقل/عمال/نفقات) تُضاف إلى تكلفة المواد موزعةً على الكيلوغرامات
    val extraTotal = if (type == InvType.PURCHASE && !isReceipt) round2(parseNum(transportText) + parseNum(laborText) + parseNum(otherCostText)) else 0.0
    val itemWeights = items.map { parseNum(it.weight) }
    val landed = landedValues(itemTotals, itemWeights, net, subtotal, extraTotal)
    val instN = parseNum(instCount).toInt().coerceIn(1, 60)
    val schedule = if (paymentMethod == PayMethod.INSTALLMENT && remaining > 0) buildSchedule(remaining, instN, instFirstDate) else emptyList()

    fun onModeChange(newMode: String) {
        mode = newMode
        if (newMode == InvMode.COMMISSION) {
            if (commissionRate.isBlank()) commissionRate = fmtQty(settings?.defaultCommissionRate ?: 0.0)
            commissionManual = false
        } else {
            commissionManual = false
        }
    }

    val selectedCustomer = customers.firstOrNull { it.id == customerId }
    val selectedSupplier = suppliers.firstOrNull { it.id == supplierId }
    val selectedWarehouse = warehouses.firstOrNull { it.id == warehouseId } ?: warehouses.firstOrNull()

    ScreenScaffold(
        title = if (isReceipt) "استلام أمانة" else if (isCommission) "بيع بالعمولة" else "فاتورة ${typeLabel(type)} - ${modeLabel(mode)}",
        onBack = { nav.popBackStack() }
    ) {
        if (copyLabel.isNotBlank()) {
            Text(copyLabel, color = GoldAccent, style = MaterialTheme.typography.labelMedium)
        }

        SectionCard(title = "نوع الفاتورة") {
            if (!isCommission) ChipRow(
                options = if (type == InvType.SALE) listOf(
                    InvMode.WHOLESALE to "جملة",
                    InvMode.RETAIL to "مفرق"
                ) else listOf(
                    InvMode.WHOLESALE to "شراء عادي",
                    InvMode.CONSIGNMENT to "استلام أمانة"
                ),
                selected = mode,
                onSelect = { onModeChange(it) }
            )
            DateField("التاريخ", date, { date = it })
            DropdownField(
                label = "المستودع",
                selected = selectedWarehouse,
                options = warehouses,
                labelOf = { it.name },
                onSelect = { warehouseId = it.id }
            )
        }

        SectionCard(title = "الطرفان") {
            if (type == InvType.SALE) {
                DropdownField(
                    label = if (isCommission) "التاجر (المشتري)" else "الزبون",
                    selected = selectedCustomer,
                    options = listOf<Customer?>(null) + customers,
                    labelOf = { it?.name ?: "زبون نقدي (بدون حساب)" },
                    onSelect = { customerId = it?.id }
                )
                if (isCommission) {
                    DropdownField(
                        label = "المورد (المزارع) *",
                        selected = selectedSupplier,
                        options = listOf<Supplier?>(null) + suppliers,
                        labelOf = { it?.name ?: "اختر المزارع / المورد" },
                        onSelect = { supplierId = it?.id }
                    )
                }
            } else {
                DropdownField(
                    label = if (mode == InvMode.CONSIGNMENT) "مالك البضاعة (المورد)" else "المورد",
                    selected = selectedSupplier,
                    options = listOf<Supplier?>(null) + suppliers,
                    labelOf = { it?.name ?: if (isReceipt) "اختر المالك (المزارع / المورد)" else "بدون مورد (شراء نقدي)" },
                    onSelect = { supplierId = it?.id }
                )
            }
            if (isCommission) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AppTextField(
                        commissionRate, { v ->
                            commissionRate = v
                            commissionManual = false
                        }, "نسبة العمولة %", numeric = true, modifier = Modifier.weight(1f)
                    )
                    AppTextField(
                        commissionAmount, { v ->
                            commissionAmount = v
                            commissionManual = true
                        }, "قيمة العمولة", numeric = true, modifier = Modifier.weight(1f)
                    )
                }
                if (!commissionManual) {
                    Text(
                        "العمولة المحسوبة تلقائياً: ${fmtMoney(autoCommission)} $cur (يمكن تعديلها يدوياً)",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
                    )
                }
                OutlinedButton(onClick = {
                    commissionManual = false
                }, modifier = Modifier.fillMaxWidth()) { Text("إعادة حساب العمولة من النسبة") }
            }
            if (isCommission) {
                Text(
                    "بيع وشراء في عملية واحدة: البضاعة تدخل وتخرج معاً فلا حاجة لفاتورة شراء ولا لرصيد في المستودع. إن كان للمزارع دفعة أمانة مفتوحة تُخصم منها الكمية تلقائياً.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isReceipt) {
                Text(
                    "استلام أمانة: تُسجَّل الكميات فقط (بلا قيد محاسبي ولا التزام مالي). تُباع لاحقاً بفاتورة عمولة، وتُخرَج المرتجعات والتالف من شاشة «الأمانات» قبل التصفية والفاتورة النهائية.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard(title = "أصناف الفاتورة") {
            if (isCommission && consAvail.isNotEmpty()) {
                Text(
                    "أمانة المزارع المتاحة: " + consAvail.entries.joinToString("، ") { "${it.key} ${fmtQty(it.value)} كغ" },
                    style = MaterialTheme.typography.labelMedium, color = GreenPrimary
                )
                OutlinedButton(onClick = { fillFromConsignment() }, modifier = Modifier.fillMaxWidth()) {
                    Text("تعبئة الأصناف من أمانة المزارع")
                }
            }
            overSale.forEach { (n, over) ->
                Text(
                    "«$n»: الكمية تزيد ${fmtQty(over)} كغ عن أمانة المزارع، وتُباع الزيادة كبيع مباشر",
                    style = MaterialTheme.typography.labelMedium, color = RedAccent
                )
            }
            if (pickerHint.isNotEmpty()) {
                Text(pickerHint, style = MaterialTheme.typography.labelMedium, color = RedAccent)
                run {
                    OutlinedButton(onClick = { nav.navigate("inventory") }, modifier = Modifier.fillMaxWidth()) {
                        Text("فتح المستودعات لإضافة المواد")
                    }
                }
            }
            items.forEachIndexed { idx, draft ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${idx + 1}",
                            fontWeight = FontWeight.Bold,
                            color = GreenPrimary,
                            modifier = Modifier.width(24.dp)
                        )
                        DropdownField<Pair<String, String>>(
                            label = "اختر المادة",
                            selected = itemOptions.firstOrNull { it.first == draft.name }
                                ?: if (draft.name.isBlank()) null else (draft.name to ""),
                            options = itemOptions,
                            labelOf = { if (it.second.isBlank()) it.first else "${it.first} — ${it.second}" },
                            onSelect = { items[idx] = draft.copy(name = it.first) },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            if (items.size > 1) items.removeAt(idx) else items[0] = ItemDraft(items[0].key)
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف الصنف", tint = RedAccent)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        AppTextField(
                            draft.weight,
                            { v -> items[idx] = draft.copy(weight = v) },
                            "الوزن (كغ)",
                            numeric = true,
                            modifier = Modifier.weight(1f)
                        )
                        AppTextField(
                            draft.price,
                            { v -> items[idx] = draft.copy(price = v) },
                            if (isReceipt) "سعر تقديري (اختياري)" else "سعر الوحدة",
                            numeric = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("", modifier = Modifier.weight(1f))
                        Text(
                            "الإجمالي: ${fmtMoney(itemTotals[idx])} $cur",
                            fontWeight = FontWeight.SemiBold,
                            color = GreenPrimary
                        )
                    }
                }
                if (idx < items.size - 1) {
                    androidx.compose.material3.HorizontalDivider(color = GreenPale)
                }
            }
            OutlinedButton(
                onClick = {
                    items += ItemDraft(nextKey)
                    nextKey++
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("+ إضافة صنف") }
        }

        if (type == InvType.SALE && !isCommission) {
            // تكلفة المواد والربح: للتاجر فقط، لا تظهر في الفاتورة المطبوعة
            val analysis = items.mapNotNull { d ->
                val n = d.name.trim()
                val w = parseNum(d.weight)
                if (n.isEmpty() || w <= 0) null else Triple(n, w, parseNum(d.price)) to (stockRows.firstOrNull { it.name == n }?.cost ?: 0.0)
            }
            if (analysis.isNotEmpty()) {
                SectionCard(title = "تكلفة المواد والربح (للتاجر فقط)") {
                    analysis.forEach { (t, cost) ->
                        val (n, _, price) = t
                        KvRow(n, "التكلفة ${fmtMoney(cost)} | البيع ${fmtMoney(price)} $cur")
                        if (price > 0 && price < cost) {
                            Text(
                                "خسارة ${fmtMoney(cost - price)} للكغ. أقل سعر دون خسارة: ${fmtMoney(cost)}",
                                style = MaterialTheme.typography.labelMedium, color = RedAccent
                            )
                        } else if (price > 0) {
                            val pct = if (cost > 0) ((price - cost) / cost * 100).toInt() else 0
                            Text(
                                "ربح ${fmtMoney(price - cost)} للكغ" + if (cost > 0) " ($pct% فوق التكلفة)" else "",
                                style = MaterialTheme.typography.labelMedium, color = GreenPrimary
                            )
                        }
                    }
                    val totalCost = round2(analysis.sumOf { (t, c) -> t.second * c })
                    androidx.compose.material3.HorizontalDivider(color = GreenPale)
                    KvRow("إجمالي تكلفة البضاعة", "${fmtMoney(totalCost)} $cur")
                    KvRow("صافي البيع", "${fmtMoney(net)} $cur")
                    KvRow(
                        "الربح المتوقع", "${fmtMoney(net - totalCost)} $cur", bold = true,
                        valueColor = if (net - totalCost < 0) RedAccent else GreenPrimary
                    )
                }
            }
        }

        if (!isReceipt) {
        SectionCard(title = "الحسميات والصافي") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AppTextField(
                    otherDiscounts, { otherDiscounts = it }, "حسميات متفرقة", numeric = true,
                    modifier = Modifier.weight(1f)
                )
                if (type == InvType.SALE) AppTextField(
                    fees, { fees = it }, "أجور", numeric = true, modifier = Modifier.weight(1f)
                )
            }
            AppTextField(
                sellerDiscount, { sellerDiscount = it }, "حسم بائع", numeric = true
            )
            androidx.compose.material3.HorizontalDivider(color = GreenPale)
            KvRow("المجموع", "${fmtMoney(subtotal)} $cur")
            if (isCommission) KvRow("العمولة", "- ${fmtMoney(commission)} $cur")
            if (other != 0.0) KvRow("حسميات متفرقة", "- ${fmtMoney(other)} $cur")
            if (feesVal != 0.0) KvRow("أجور", "- ${fmtMoney(feesVal)} $cur")
            if (sellerDisc != 0.0) KvRow("حسم بائع", "- ${fmtMoney(sellerDisc)} $cur")
            if (isCommission) {
                KvRow("المطلوب من التاجر", "${fmtMoney(payBase)} $cur")
                KvRow("صافي المستحق للمزارع", "${fmtMoney(net)} $cur", bold = true, valueColor = GreenPrimary)
            } else {
                KvRow("الصافي", "${fmtMoney(net)} $cur", bold = true, valueColor = GreenPrimary)
            }
        }

        if (type == InvType.PURCHASE) {
            SectionCard(title = "مصاريف الشراء (تُضاف إلى تكلفة المواد)") {
                AppTextField(transportText, { transportText = it }, "أجور نقل وشحن", numeric = true)
                AppTextField(laborText, { laborText = it }, "أجور عمال", numeric = true)
                AppTextField(otherCostText, { otherCostText = it }, "نفقات ومصاريف إضافية أخرى", numeric = true)
                androidx.compose.material3.HorizontalDivider(color = GreenPale)
                KvRow("إجمالي المصاريف", "${fmtMoney(extraTotal)} $cur")
                KvRow("تكلفة الفاتورة الكلية (بضاعة + مصاريف)", "${fmtMoney(net + extraTotal)} $cur", bold = true, valueColor = GreenPrimary)
                val totalKg = itemWeights.sum()
                if (totalKg > 0) {
                    KvRow("متوسط تكلفة الكغ بعد المصاريف", "${fmtMoney((net + extraTotal) / totalKg)} $cur")
                    items.forEachIndexed { i, d ->
                        if (d.name.isNotBlank() && itemWeights[i] > 0) {
                            Text(
                                "${d.name}: ${fmtMoney(landed[i] / itemWeights[i])} $cur للكغ",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    "تُدفع المصاريف من الصندوق وتُرحَّل مع الفاتورة، وتُوزَّع على الكيلوغرامات فتُضاف تلقائياً إلى سعر تكلفة كل مادة.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard(title = "طريقة الدفع") {
            ChipRow(
                options = listOf(
                    PayMethod.CASH to "نقدي",
                    PayMethod.CREDIT to "دين (آجل)",
                    PayMethod.INSTALLMENT to "تقسيط دفعات"
                ),
                selected = paymentMethod,
                onSelect = {
                    paymentMethod = it
                    if (it == PayMethod.CASH) paidNow = ""
                }
            )
            if (paymentMethod != PayMethod.CASH) {
                AppTextField(paidNow, { paidNow = it }, "مدفوع الآن (اختياري)", numeric = true)
                if (paymentMethod == PayMethod.INSTALLMENT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        AppTextField(
                            instCount, { instCount = it }, "عدد الدفعات", numeric = true,
                            modifier = Modifier.weight(1f)
                        )
                        DateField(
                            "أول استحقاق", instFirstDate, { instFirstDate = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (schedule.isNotEmpty()) {
                        Text("جدول الدفعات:", style = MaterialTheme.typography.labelLarge, color = GreenPrimary)
                        schedule.forEachIndexed { i, p ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("القسط ${i + 1} - ${fmtDate(p.dueDate)}", style = MaterialTheme.typography.bodySmall)
                                Text("${fmtMoney(p.amount)} $cur", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            KvRow("المدفوع", "${fmtMoney(paid)} $cur")
            KvRow(
                "المتبقي",
                "${fmtMoney(remaining)} $cur",
                bold = true,
                valueColor = if (remaining > 0) RedAccent else GreenPrimary
            )
        }

        if (isCommission) {
            SectionCard(title = "التسوية مع المزارع") {
                AppTextField(farmerCashText, { farmerCashText = it }, "مسلَّم للمزارع نقداً من الصندوق", numeric = true)
                AppTextField(directText, { directText = it }, "دفعه التاجر للمزارع مباشرة (لا يدخل الصندوق)", numeric = true)
                androidx.compose.material3.HorizontalDivider(color = GreenPale)
                KvRow("يدخل الصندوق من التاجر", "${fmtMoney(cs.toBox)} $cur")
                KvRow("يخرج من الصندوق للمزارع", "- ${fmtMoney(cs.farmerCash)} $cur")
                KvRow("المتبقي على التاجر", "${fmtMoney(cs.buyerRemaining)} $cur")
                KvRow(
                    "المتبقي للمزارع في حسابه", "${fmtMoney(cs.farmerRemaining)} $cur",
                    bold = true, valueColor = if (cs.farmerRemaining > 0) RedAccent else GreenPrimary
                )
                Text(
                    "الجزء المسلَّم يُرحَّل لاسم المزارع ويبقى المتبقي دائناً في حسابه، وما لم يُسلَّم له يبقى في الصندوق.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        }

        SectionCard(title = "ملاحظات") {
            AppTextField(notes, { notes = it }, "ملاحظات على الفاتورة", singleLine = false)
        }

        Button(
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (saving) return@Button
                if (selectedWarehouse == null) {
                    Toast.makeText(ctx, "اختر المستودع", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                saving = true
                scope.launch {
                    try {
                        val draft = Invoice(
                            type = type,
                            mode = mode,
                            date = date,
                            customerId = customerId,
                            supplierId = supplierId,
                            commissionRate = parseNum(commissionRate),
                            commission = commission,
                            otherDiscounts = other,
                            fees = feesVal,
                            sellerDiscount = sellerDisc,
                            net = net,
                            paidAmount = paid,
                            paidToFarmer = if (isCommission) cs.farmerCash else 0.0,
                            directToFarmer = if (isCommission) cs.direct else 0.0,
                            transportCost = if (type == InvType.PURCHASE && !isReceipt) parseNum(transportText) else 0.0,
                            laborCost = if (type == InvType.PURCHASE && !isReceipt) parseNum(laborText) else 0.0,
                            otherCost = if (type == InvType.PURCHASE && !isReceipt) parseNum(otherCostText) else 0.0,
                            paymentMethod = paymentMethod,
                            warehouseId = selectedWarehouse.id,
                            notes = notes.trim(),
                            farmerName = selectedSupplier?.name ?: "",
                            merchantName = selectedCustomer?.name ?: ""
                        )
                        val its = items.filter { it.name.isNotBlank() && parseNum(it.weight) > 0 }.mapIndexed { i, d ->
                            InvoiceItem(
                                seq = i + 1, name = d.name.trim(), weight = round2(parseNum(d.weight)),
                                unitPrice = round2(parseNum(d.price)), total = round2(parseNum(d.weight) * parseNum(d.price))
                            )
                        }
                        repo.saveInvoice(draft, its, schedule)
                        Toast.makeText(ctx, "تم حفظ الفاتورة وترحيل قيودها", Toast.LENGTH_SHORT).show()
                        nav.navigate("invoices/$type") { popUpTo("home") }
                    } catch (e: AccException) {
                        Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "خطأ: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    saving = false
                }
            }
        ) { Text(if (saving) "جارٍ الحفظ..." else "حفظ الفاتورة وترحيل القيد") }
    }
}
