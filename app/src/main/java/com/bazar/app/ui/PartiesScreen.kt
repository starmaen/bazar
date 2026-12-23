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
import com.bazar.app.data.Customer
import com.bazar.app.data.Supplier
import com.bazar.app.util.AccException
import com.bazar.app.util.CUSTOMER_CATS
import com.bazar.app.util.SUPPLIER_CATS
import com.bazar.app.util.customerCatLabel
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.parseNum
import com.bazar.app.util.supplierCatLabel
import kotlinx.coroutines.launch

@Composable
fun CustomersScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val customers by remember { repo.db.customerDao().observeAll() }.collectAsState(initial = emptyList())
    val balances by remember { repo.db.entryDao().observeAccountBalances() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var editing by remember { mutableStateOf<Customer?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Customer?>(null) }
    val balanceMap = balances.associate { it.accountId to it.debit }

    ScreenScaffold(title = "الزبائن", onBack = { nav.popBackStack() }) {
        Button(onClick = {
            editing = null
            showDialog = true
        }, modifier = Modifier.fillMaxWidth()) { Text("+ إضافة زبون جديد") }

        if (customers.isEmpty()) EmptyHint("لا يوجد زبائن بعد")
        customers.forEach { c ->
            val bal = balanceMap[c.accountId] ?: 0.0
            SectionCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(customerCatLabel(c.category), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (c.phone.isNotBlank()) Text("هاتف: ${c.phone}", style = MaterialTheme.typography.bodySmall)
                        if (c.address.isNotBlank()) Text("العنوان: ${c.address}", style = MaterialTheme.typography.bodySmall)
                        val text = when {
                            bal > 0.001 -> "عليه دين: ${fmtMoney(bal)} $cur"
                            bal < -0.001 -> "له رصيد: ${fmtMoney(-bal)} $cur"
                            else -> "الرصيد: 0.00 $cur"
                        }
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (bal > 0.001) RedAccent else GreenPrimary
                        )
                    }
                    IconButton(onClick = {
                        editing = c
                        showDialog = true
                    }) { Icon(Icons.Filled.Edit, contentDescription = "تعديل", tint = GreenPrimary) }
                    IconButton(onClick = { deleting = c }) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                    }
                }
            }
        }
    }

    if (showDialog) {
        PartyDialog(
            isSupplier = false,
            initialName = editing?.name ?: "",
            initialPhone = editing?.phone ?: "",
            initialAddress = editing?.address ?: "",
            initialCat = editing?.category ?: CUSTOMER_CATS.first(),
            initialOpening = editing?.openingBalance ?: 0.0,
            openingLabel = "دين أول المدة على الزبون",
            onDismiss = { showDialog = false },
            onSave = { name, phone, cat, opening, address ->
                scope.launch {
                    try {
                        if (editing == null) repo.addCustomer(name, phone, cat, opening, address)
                        else repo.updateCustomer(editing!!.copy(name = name, phone = phone, category = cat, openingBalance = opening, address = address))
                        showDialog = false
                    } catch (e: AccException) {
                        Toast.makeText(ctx, e.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    deleting?.let { c ->
        ConfirmDialog(
            title = "حذف زبون",
            text = "هل تريد حذف الزبون ${c.name}؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val err = repo.deleteCustomer(c)
                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
fun SuppliersScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val suppliers by remember { repo.db.supplierDao().observeAll() }.collectAsState(initial = emptyList())
    val balances by remember { repo.db.entryDao().observeAccountBalances() }.collectAsState(initial = emptyList())
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)
    val cur = settings?.currency ?: ""
    var editing by remember { mutableStateOf<Supplier?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Supplier?>(null) }
    val balanceMap = balances.associate { it.accountId to it.debit }

    ScreenScaffold(title = "الموردون", onBack = { nav.popBackStack() }) {
        Button(onClick = {
            editing = null
            showDialog = true
        }, modifier = Modifier.fillMaxWidth()) { Text("+ إضافة مورد جديد") }

        if (suppliers.isEmpty()) EmptyHint("لا يوجد موردون بعد")
        suppliers.forEach { s ->
            val bal = balanceMap[s.accountId] ?: 0.0
            SectionCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(supplierCatLabel(s.category), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (s.phone.isNotBlank()) Text("هاتف: ${s.phone}", style = MaterialTheme.typography.bodySmall)
                        if (s.address.isNotBlank()) Text("العنوان: ${s.address}", style = MaterialTheme.typography.bodySmall)
                        val text = when {
                            bal < -0.001 -> "له علينا: ${fmtMoney(-bal)} $cur"
                            bal > 0.001 -> "له رصيد لنا: ${fmtMoney(bal)} $cur"
                            else -> "الرصيد: 0.00 $cur"
                        }
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (bal < -0.001) RedAccent else GreenPrimary
                        )
                    }
                    IconButton(onClick = {
                        editing = s
                        showDialog = true
                    }) { Icon(Icons.Filled.Edit, contentDescription = "تعديل", tint = GreenPrimary) }
                    IconButton(onClick = { deleting = s }) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = RedAccent)
                    }
                }
            }
        }
    }

    if (showDialog) {
        PartyDialog(
            isSupplier = true,
            initialName = editing?.name ?: "",
            initialPhone = editing?.phone ?: "",
            initialAddress = editing?.address ?: "",
            initialCat = editing?.category ?: SUPPLIER_CATS.first(),
            initialOpening = editing?.openingBalance ?: 0.0,
            openingLabel = "دين أول المدة للمورد",
            onDismiss = { showDialog = false },
            onSave = { name, phone, cat, opening, address ->
                scope.launch {
                    try {
                        if (editing == null) repo.addSupplier(name, phone, cat, opening, address)
                        else repo.updateSupplier(editing!!.copy(name = name, phone = phone, category = cat, openingBalance = opening, address = address))
                        showDialog = false
                    } catch (e: AccException) {
                        Toast.makeText(ctx, e.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    deleting?.let { s ->
        ConfirmDialog(
            title = "حذف مورد",
            text = "هل تريد حذف المورد ${s.name}؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val err = repo.deleteSupplier(s)
                    if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun PartyDialog(
    isSupplier: Boolean,
    initialName: String,
    initialPhone: String,
    initialAddress: String,
    initialCat: String,
    initialOpening: Double,
    openingLabel: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Double, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var address by remember { mutableStateOf(initialAddress) }
    var cat by remember { mutableStateOf(initialCat) }
    var opening by remember { mutableStateOf(if (initialOpening == 0.0) "" else initialOpening.toString()) }
    val cats = if (isSupplier) SUPPLIER_CATS else CUSTOMER_CATS
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isSupplier) "بيانات المورد" else "بيانات الزبون") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it }, "الاسم")
                AppTextField(phone, { phone = it }, "رقم الهاتف", numeric = true)
                AppTextField(address, { address = it }, "العنوان")
                DropdownField(
                    label = "التصنيف",
                    selected = cat,
                    options = cats,
                    labelOf = { if (isSupplier) supplierCatLabel(it) else customerCatLabel(it) },
                    onSelect = { cat = it }
                )
                AppTextField(opening, { opening = it }, openingLabel, numeric = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "أدخل الاسم"
                } else {
                    onSave(name.trim(), phone.trim(), cat, parseNum(opening), address.trim())
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
