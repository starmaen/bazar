package com.bazar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.data.ConsEvent
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtQty

/** مخزون الأمانات: المادة والكمية المتاحة وصاحب البضاعة (منفصل عن مخزون المركز ولا يدخل في قيمته). */
@Composable
fun ConsignmentStockSection(nav: NavHostController, warehouseId: Long?, warehouseName: String = "") {
    val repo = rememberRepo()
    val views by remember { repo.db.consignmentDao().observeLineViews() }.collectAsState(initial = emptyList())
    val rows = views.filter { (warehouseId == null || it.warehouseId == warehouseId) && it.remaining() > 0 }

    SectionCard(title = "مخزون الأمانات" + if (warehouseName.isNotBlank()) " - $warehouseName" else "") {
        if (rows.isEmpty()) EmptyHint("لا توجد بضاعة أمانة متاحة. سجّل «استلام أمانة» من مزارع.")
        rows.groupBy { it.itemName }.forEach { (name, ls) ->
            KvRow(name, "${fmtQty(ls.sumOf { it.remaining() })} كغ", bold = true, valueColor = GreenPrimary)
        }
        if (rows.isNotEmpty()) {
            KvRow("إجمالي الأمانات المتاحة", "${fmtQty(rows.sumOf { it.remaining() })} كغ")
        }
        Text(
            "بضاعة المزارعين ليست ملكاً للمركز: لا تدخل في قيمة المخزون ولا في الأرباح إلا بعمولتها عند البيع.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    rows.groupBy { it.supplierId }.forEach { (sid, ls) ->
        SectionCard(title = "المالك: ${ls.first().supplierName}") {
            ls.forEach { l ->
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(l.itemName, fontWeight = FontWeight.SemiBold)
                        Text("المتاح ${fmtQty(l.remaining())} كغ", color = GreenPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "استلام ${fmtDate(l.date)}: ${fmtQty(l.received)} | مباع ${fmtQty(l.sold)} | مرتجع ${fmtQty(l.returned)} | تالف ${fmtQty(l.spoiled)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { nav.navigate("invoice_edit?type=SALE&copyFrom=0&mode=COMMISSION&supplierId=$sid&fill=1") },
                    modifier = Modifier.weight(1f)
                ) { Text("بيع من أمانته") }
                OutlinedButton(
                    onClick = { nav.navigate("consignment/${ls.first().lotId}") },
                    modifier = Modifier.weight(1f)
                ) { Text("الدفعة والحساب") }
            }
        }
    }
}

fun consKindLabel(kind: String): String = when (kind) {
    "ENTRY" -> "دخول أمانة"
    ConsEvent.SALE -> "بيع"
    ConsEvent.RETURN -> "مرتجع"
    ConsEvent.SPOIL -> "تالف"
    else -> kind
}

/** حركة الأمانات: دخول وبيع ومرتجع وتالف (لكل المزارعين أو لمزارع محدد). */
@Composable
fun ConsignmentMovesSection(supplierId: Long? = null, title: String = "حركة الأمانات", limit: Int = 100) {
    val repo = rememberRepo()
    val moves by remember { repo.db.consignmentDao().observeMoves() }.collectAsState(initial = emptyList())
    val list = moves.filter { supplierId == null || it.supplierId == supplierId }
    SectionCard(title = title) {
        if (list.isEmpty()) EmptyHint("لا توجد حركات أمانة")
        list.take(limit).forEach { m ->
            val color = when (m.kind) {
                "ENTRY" -> GreenPrimary
                ConsEvent.SALE -> GoldAccent
                else -> RedAccent
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${m.itemName}" + if (supplierId == null) " - ${m.supplierName}" else "",
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium
                    )
                    Text(
                        fmtDate(m.date) + if (m.note.isNotBlank()) " - ${m.note}" else "",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline
                    )
                }
                Text(
                    "${consKindLabel(m.kind)} ${fmtQty(m.qty)} كغ",
                    style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
