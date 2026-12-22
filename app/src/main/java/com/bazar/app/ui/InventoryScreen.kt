package com.bazar.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.bazar.app.data.Item
import com.bazar.app.data.StockType
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.fmtQty
import com.bazar.app.util.parseNum
import kotlinx.coroutines.launch

@Composable
fun InventoryScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val warehouses by remember { repo.db.warehouseDao().observeAll() }.collectAsState(initial = emptyList())
    var warehouseId by remember { mutableStateOf(0L) }
    val currentWh = warehouses.firstOrNull { it.id == warehouseId } ?: warehouses.firstOrNull()
    val rows by remember(currentWh?.id) {
        repo.db.stockDao().observeRows(currentWh?.id ?: 0L)
    }.collectAsState(initial = emptyList())
    val movements by remember { repo.db.stockMovementDao().observeAll() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""

    var view by remember { mutableStateOf("STOCK") }
    var showAddItem by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<Item?>(null) }
    var showAddWh by remember { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    var deletingItem by remember { mutableStateOf<Item?>(null) }
    var deletingWh by remember { mutableStateOf<Long?>(null) }
    val allItems by remember { repo.db.itemDao().observeAll() }.collectAsState(initial = emptyList())

    ScreenScaffold(title = "المستودعات", onBack = { nav.popBackStack() }) {
        SectionCard(title = "المستودع") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DropdownField(
                    label = "اختر المستودع",
                    selected = currentWh,
                    options = warehouses,
                    labelOf = { it.name },
                    onSelect = { warehouseId = it.id },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showAddWh = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = "إضافة", tint = GreenPrimary)
                }
                if (warehouses.size > 1 && currentWh != null) {
                    IconButton(onClick = { deletingWh = currentWh.id }) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = {
                    editingItem = null
                    showAddItem = true
                }, modifier = Modifier.weight(1f)) { Text("+ صنف") }
                OutlinedButton(onClick = { showTransfer = true }, modifier = Modifier.weight(1f), enabled = warehouses.size > 1) {
                    Text("تحويل بين المخازن")
                }
            }
        }

        ChipRow(
            options = listOf("STOCK" to "مخزون المركز", "CONS" to "مخزون الأمانات", "MOVES" to "حركة الأمانات"),
            selected = view,
            onSelect = { view = it }
        )
        if (view == "CONS") {
            ConsignmentStockSection(nav, currentWh?.id, currentWh?.name ?: "")
        } else if (view == "MOVES") {
            ConsignmentMovesSection()
        } else {
            SectionCard(title = "أرصدة الأصناف - ${currentWh?.name ?: ""}") {
                if (rows.isEmpty()) EmptyHint("لا توجد أصناف")
                var totalValue = 0.0
                rows.forEach { r -> totalValue += r.qty * r.cost }
                rows.forEach { r ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "الرصيد: ${fmtQty(r.qty)} كغ   |   التكلفة: ${fmtMoney(r.cost)} $cur",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (r.qty < 0) RedAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            editingItem = Item(id = r.itemId, name = r.name, cost = r.cost)
                            showAddItem = true
                        }) { Icon(Icons.Filled.Edit, contentDescription = "تعديل", tint = GreenPrimary) }
                        IconButton(onClick = {
                            deletingItem = Item(id = r.itemId, name = r.name, cost = r.cost)
                        }) { Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent) }
                    }
                }
                if (rows.isNotEmpty()) {
                    KvRow("قيمة المخزون في هذا المستودع", "${fmtMoney(totalValue)} $cur", bold = true, valueColor = GreenPrimary)
                }
            }

            SectionCard(title = "آخر حركات المخزون") {
                if (movements.isEmpty()) EmptyHint("لا توجد حركات")
                movements.take(60).forEach { m ->
                    val whName = warehouses.firstOrNull { it.id == m.warehouseId }?.name ?: ""
                    val typeLabel = when (m.type) {
                        StockType.IN -> "وارد"
                        StockType.OUT -> "صادر"
                        StockType.TRANSFER_IN -> "تحويل وارد"
                        StockType.TRANSFER_OUT -> "تحويل صادر"
                        else -> m.type
                    }
                    val color = if (m.type == StockType.IN || m.type == StockType.TRANSFER_IN) GreenPrimary else RedAccent
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${m.itemName} - $whName", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            "$typeLabel ${fmtQty(m.qty)} كغ",
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text("${fmtDate(m.date)} ${if (m.note.isNotBlank()) " - ${m.note}" else ""}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    if (showAddItem) {
        var name by remember { mutableStateOf(editingItem?.name ?: "") }
        var cost by remember { mutableStateOf(editingItem?.let { if (it.cost == 0.0) "" else it.cost.toString() } ?: "") }
        var opening by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddItem = false },
            title = { Text(if (editingItem == null) "إضافة صنف" else "تعديل صنف") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(name, { name = it }, "اسم الصنف")
                    AppTextField(cost, { cost = it }, "تكلفة الكيلو (اختياري)", numeric = true)
                    if (editingItem == null) {
                        AppTextField(opening, { opening = it }, "كمية افتتاحية (كغ)", numeric = true)
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isBlank()) {
                        error = "أدخل اسم الصنف"
                    } else {
                        scope.launch {
                            try {
                                if (editingItem == null) {
                                    repo.addItem(name, parseNum(cost), currentWh?.id ?: 1L, parseNum(opening))
                                } else {
                                    repo.updateItem(editingItem!!.copy(name = name.trim(), cost = parseNum(cost)))
                                }
                                showAddItem = false
                            } catch (e: Exception) {
                                error = e.message ?: "خطأ"
                            }
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { showAddItem = false }) { Text("إلغاء") } }
        )
    }

    if (showAddWh) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddWh = false },
            title = { Text("إضافة مستودع") },
            text = { AppTextField(name, { name = it }, "اسم المستودع") },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            repo.addWarehouse(name.trim())
                            showAddWh = false
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { showAddWh = false }) { Text("إلغاء") } }
        )
    }

    if (showTransfer) {
        var item by remember { mutableStateOf<Item?>(null) }
        var fromWh by remember { mutableStateOf(currentWh) }
        var toWh by remember { mutableStateOf(warehouses.firstOrNull { it.id != currentWh?.id }) }
        var qty by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTransfer = false },
            title = { Text("تحويل بين المخازن") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("الصنف", item, allItems, { it.name }, { item = it })
                    DropdownField("من مستودع", fromWh, warehouses, { it.name }, { fromWh = it })
                    DropdownField("إلى مستودع", toWh, warehouses, { it.name }, { toWh = it })
                    AppTextField(qty, { qty = it }, "الكمية (كغ)", numeric = true)
                    AppTextField(note, { note = it }, "ملاحظة (اختياري)")
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val it = item
                    if (it == null || fromWh == null || toWh == null) {
                        error = "اختر الصنف والمستودعين"
                    } else {
                        scope.launch {
                            val err = repo.transferStock(it.id, fromWh!!.id, toWh!!.id, parseNum(qty), note.trim())
                            if (err != null) error = err else showTransfer = false
                        }
                    }
                }) { Text("تحويل") }
            },
            dismissButton = { TextButton(onClick = { showTransfer = false }) { Text("إلغاء") } }
        )
    }

    deletingItem?.let { item ->
        ConfirmDialog(
            title = "حذف صنف",
            text = "هل تريد حذف الصنف ${item.name}؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val err = repo.deleteItem(item)
                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { deletingItem = null }
        )
    }

    deletingWh?.let { id ->
        ConfirmDialog(
            title = "حذف مستودع",
            text = "هل تريد حذف المستودع؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val err = repo.deleteWarehouse(id)
                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show() else warehouseId = 0L
                }
            },
            onDismiss = { deletingWh = null }
        )
    }
}
