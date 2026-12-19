package com.bazar.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.backup.BackupManager
import com.bazar.app.data.InvMode
import com.bazar.app.data.InvType
import com.bazar.app.data.Invoice
import com.bazar.app.data.Repository
import com.bazar.app.pdf.InvoiceRenderer
import com.bazar.app.pdf.PrintData
import com.bazar.app.util.fmtDate
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.modeLabel
import com.bazar.app.util.parseNum
import com.bazar.app.util.round2
import com.bazar.app.util.typeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

suspend fun buildPrintData(repo: Repository, invoice: Invoice): PrintData {
    val settings = repo.settings()
    val items = repo.db.invoiceDao().items(invoice.id)
    val payments = repo.db.paymentDao().getByInvoice(invoice.id)
    return PrintData(settings, invoice, items, payments)
}

@Composable
fun InvoicesScreen(nav: NavHostController, type: String) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val invoices by remember { repo.db.invoiceDao().observeByType(type) }.collectAsState(initial = emptyList())
    val allPayments by remember { repo.db.paymentDao().observeAll() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    val paymentsByInvoice = remember(allPayments) { allPayments.groupBy { it.invoiceId } }
    var deleting by remember { mutableStateOf<Invoice?>(null) }
    var partialFor by remember { mutableStateOf<Invoice?>(null) }
    var busy by remember { mutableStateOf(false) }

    ScreenScaffold(title = "فواتير ${typeLabel(type)}", onBack = { nav.popBackStack() }) {
        Button(
            onClick = { nav.navigate("invoice_edit?type=$type&copyFrom=0") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("+ فاتورة ${typeLabel(type)} جديدة") }

        if (invoices.isEmpty()) EmptyHint("لا توجد فواتير ${typeLabel(type)} بعد")

        invoices.forEach { inv ->
            val pays = paymentsByInvoice[inv.id] ?: emptyList()
            val unpaid = pays.filter { !it.paid }
            val remaining = round2(unpaid.sumOf { it.amount })
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TitleWithBadge(inv.number, modeLabel(inv.mode), GreenPrimary)
                    Text(fmtDate(inv.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
                val party = if (inv.type == InvType.SALE) {
                    "الزبون: ${inv.customerName.ifBlank { "زبون نقدي" }}"
                } else "المورد: ${inv.supplierName.ifBlank { "-" }}"
                Text(party, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (inv.mode == InvMode.COMMISSION) {
                    Text(
                        "المزارع: ${inv.farmerName} | التاجر: ${inv.merchantName} | العمولة: ${fmtMoney(inv.commission)} $cur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("الصافي: ${fmtMoney(inv.net)} $cur", fontWeight = FontWeight.Bold, color = GreenPrimary)
                    if (remaining > 0) {
                        Text("المتبقي: ${fmtMoney(remaining)} $cur", fontWeight = FontWeight.Bold, color = RedAccent)
                    } else if (inv.paidAmount > 0) {
                        Text("مدفوعة", style = MaterialTheme.typography.labelMedium, color = GreenPrimary)
                    }
                }
                if (inv.commission > 0) {
                    Text(
                        "المجموع ${fmtMoney(inv.subtotal)} | العمولة ${fmtMoney(inv.commission)} | حسميات ${fmtMoney(inv.otherDiscounts + inv.sellerDiscount)} | أجور ${fmtMoney(inv.fees)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Unpaid installments
                if (unpaid.isNotEmpty()) {
                    Text("الدفعات المتبقية", style = MaterialTheme.typography.labelLarge, color = GreenPrimary)
                    unpaid.forEach { p ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${fmtDate(p.dueDate)} - ${fmtMoney(p.amount)} $cur",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = {
                                scope.launch {
                                    val err = repo.payPayment(p.id)
                                    Toast.makeText(ctx, err ?: "تم تسجيل السداد", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("تسديد") }
                        }
                    }
                    if (unpaid.size == 1) {
                        OutlinedButton(onClick = { partialFor = inv }, modifier = Modifier.fillMaxWidth()) {
                            Text("تسديد دفعة جزئية")
                        }
                    }
                }
                if (pays.any { it.paid }) {
                    Text(
                        "المسدد من الدفعات: ${fmtMoney(pays.filter { it.paid }.sumOf { it.amount })} $cur",
                        style = MaterialTheme.typography.labelMedium,
                        color = GreenPrimary
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = {
                        scope.launch {
                            val data = withContext(Dispatchers.IO) { buildPrintData(repo, inv) }
                            BackupManager.shareText(ctx, InvoiceRenderer.plainText(data), "فاتورة ${inv.number}")
                        }
                    }) { Icon(Icons.Filled.Share, contentDescription = "مشاركة نصية", tint = GreenPrimary) }
                    IconButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val data = withContext(Dispatchers.IO) { buildPrintData(repo, inv) }
                                val bytes = withContext(Dispatchers.Default) { InvoiceRenderer.renderPdf(data) }
                                val name = "Invoice_${inv.number}_${dateToIso(System.currentTimeMillis())}.pdf"
                                val path = withContext(Dispatchers.IO) {
                                    BackupManager.saveFile(ctx, InvoiceRenderer.sanitizeFileName(name), "application/pdf", bytes)
                                }
                                val f = BackupManager.cacheFile(ctx, InvoiceRenderer.sanitizeFileName(name), bytes)
                                Toast.makeText(ctx, "تم حفظ PDF في: $path", Toast.LENGTH_LONG).show()
                                BackupManager.shareFile(ctx, f, "application/pdf", "فاتورة ${inv.number}")
                            } catch (e: Exception) {
                                Toast.makeText(ctx, "خطأ PDF: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                            busy = false
                        }
                    }) { Icon(Icons.Filled.PictureAsPdf, contentDescription = "حفظ ومشاركة PDF", tint = RedAccent) }
                    IconButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val data = withContext(Dispatchers.IO) { buildPrintData(repo, inv) }
                                val bytes = withContext(Dispatchers.Default) {
                                    val bmp = InvoiceRenderer.renderBitmap(data)
                                    val baos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                                    baos.toByteArray()
                                }
                                val name = "Invoice_${inv.number}_${dateToIso(System.currentTimeMillis())}.png"
                                val path = withContext(Dispatchers.IO) {
                                    BackupManager.saveFile(ctx, InvoiceRenderer.sanitizeFileName(name), "image/png", bytes)
                                }
                                val f = BackupManager.cacheFile(ctx, InvoiceRenderer.sanitizeFileName(name), bytes)
                                Toast.makeText(ctx, "تم حفظ الصورة في: $path", Toast.LENGTH_LONG).show()
                                BackupManager.shareFile(ctx, f, "image/png", "فاتورة ${inv.number}")
                            } catch (e: Exception) {
                                Toast.makeText(ctx, "خطأ الصورة: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                            busy = false
                        }
                    }) { Icon(Icons.Filled.Image, contentDescription = "حفظ ومشاركة صورة", tint = GreenSecondary) }
                    IconButton(onClick = {
                        nav.navigate("invoice_edit?type=${inv.type}&copyFrom=${inv.id}")
                    }) { Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ الفاتورة", tint = GoldAccent) }
                    IconButton(onClick = { deleting = inv }) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                    }
                }
            }
        }
    }

    deleting?.let { inv ->
        ConfirmDialog(
            title = "حذف فاتورة",
            text = "سيتم حذف الفاتورة ${inv.number} وعكس قيودها المحاسبية وحركات المخزون. هل أنت متأكد؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    try {
                        repo.deleteInvoice(inv.id)
                        Toast.makeText(ctx, "تم حذف الفاتورة وعكس قيودها", Toast.LENGTH_SHORT).show()
                    } catch (e: com.bazar.app.util.AccException) {
                        Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { deleting = null }
        )
    }

    partialFor?.let { inv ->
        var amount by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { partialFor = null },
            title = { Text("تسديد دفعة جزئية - ${inv.number}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(amount, { amount = it }, "المبلغ", numeric = true)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val err = repo.payPartial(inv.id, parseNum(amount))
                        if (err != null) error = err else {
                            Toast.makeText(ctx, "تم تسجيل الدفعة", Toast.LENGTH_SHORT).show()
                            partialFor = null
                        }
                    }
                }) { Text("تسديد") }
            },
            dismissButton = { TextButton(onClick = { partialFor = null }) { Text("إلغاء") } }
        )
    }
}
