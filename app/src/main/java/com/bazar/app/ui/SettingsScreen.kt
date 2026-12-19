package com.bazar.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import com.bazar.app.backup.BackupManager
import com.bazar.app.data.AppDatabase
import com.bazar.app.data.Settings
import com.bazar.app.util.fmtQty
import com.bazar.app.util.parseNum
import com.bazar.app.util.yearOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by remember { repo.db.settingsDao().observe() }.collectAsState(initial = null)

    var companyName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var commercialReg by remember { mutableStateOf("") }
    var taxReg by remember { mutableStateOf("") }
    var commissionRate by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("") }
    var fiscalYear by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<ByteArray?>(null) }
    var restartNow by remember { mutableStateOf(false) }
    var backupFile by remember { mutableStateOf<File?>(null) }
    var filesVersion by remember { mutableStateOf(0) }

    LaunchedEffect(settings) {
        val s = settings
        if (s != null && !loaded) {
            companyName = s.companyName
            phone = s.phone
            commercialReg = s.commercialReg
            taxReg = s.taxReg
            commissionRate = fmtQty(s.defaultCommissionRate)
            currency = s.currency
            fiscalYear = s.fiscalYear.toString()
            loaded = true
        }
    }

    // Storage permission for old Android versions (API <= 28)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { BackupManager.exportDatabaseBytes(ctx, AppDatabase.get(ctx)) }.getOrNull()
            }
            if (bytes != null) {
                val name = "bazar_backup_${BackupManager.stamp()}.db"
                val path = withContext(Dispatchers.IO) { BackupManager.saveFile(ctx, name, "application/octet-stream", bytes) }
                backupFile = File(BackupManager.exportsDir(ctx), name)
                filesVersion++
                infoDialog = "تم إنشاء النسخة الاحتياطية: $name\n$path"
            } else {
                Toast.makeText(ctx, "تعذر إنشاء النسخة", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun doExport() {
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    val db = AppDatabase.get(ctx)
                    BackupManager.exportDatabaseBytes(ctx, db)
                }
                val name = "bazar_backup_${BackupManager.stamp()}.db"
                val path = withContext(Dispatchers.IO) {
                    BackupManager.saveFile(ctx, name, "application/octet-stream", bytes)
                }
                backupFile = File(BackupManager.exportsDir(ctx), name)
                filesVersion++
                infoDialog = "تم إنشاء النسخة الاحتياطية:\n$name\n\nمكان الحفظ: $path\n\nيمكنك مشاركتها إلى Google Drive أو أي تطبيق من زر المشاركة."
            } catch (e: Exception) {
                Toast.makeText(ctx, "تعذر إنشاء النسخة: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
                if (bytes == null) {
                    Toast.makeText(ctx, "تعذر قراءة الملف", Toast.LENGTH_LONG).show()
                    return@launch
                }
                val err = withContext(Dispatchers.IO) { BackupManager.validateDb(ctx, bytes) }
                if (err != null) {
                    Toast.makeText(ctx, err, Toast.LENGTH_LONG).show()
                } else {
                    pendingRestore = bytes
                }
            } catch (e: Exception) {
                Toast.makeText(ctx, "تعذر قراءة الملف: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    ScreenScaffold(title = "الإعدادات والنسخ الاحتياطي", onBack = { nav.popBackStack() }) {
        if (restartNow) {
            RestartNotice()
            return@ScreenScaffold
        }
        SectionCard(title = "بيانات المركز (تظهر في ترويسة الفواتير)") {
            AppTextField(companyName, { companyName = it }, "اسم الشركة / المركز")
            AppTextField(phone, { phone = it }, "رقم الهاتف", numeric = true)
            AppTextField(commercialReg, { commercialReg = it }, "السجل التجاري")
            AppTextField(taxReg, { taxReg = it }, "السجل الضريبي")
        }
        SectionCard(title = "الإعدادات المحاسبية") {
            AppTextField(commissionRate, { commissionRate = it }, "نسبة العمولة الافتراضية %", numeric = true)
            AppTextField(currency, { currency = it }, "رمز العملة (مثل: د.ل)")
            AppTextField(fiscalYear, { fiscalYear = it }, "السنة المالية الحالية", numeric = true)
            Button(onClick = {
                scope.launch {
                    val base = settings ?: Settings()
                    val y = parseNum(fiscalYear).toInt().let { if (it in 2000..2100) it else yearOf(System.currentTimeMillis()) }
                    repo.saveSettings(
                        base.copy(
                            companyName = companyName.trim(),
                            phone = phone.trim(),
                            commercialReg = commercialReg.trim(),
                            taxReg = taxReg.trim(),
                            defaultCommissionRate = parseNum(commissionRate),
                            currency = currency.trim().ifBlank { base.currency },
                            fiscalYear = y
                        )
                    )
                    Toast.makeText(ctx, "تم حفظ الإعدادات", Toast.LENGTH_SHORT).show()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("حفظ الإعدادات") }
        }

        SectionCard(title = "النسخ الاحتياطي والاستعادة") {
            Text(
                "النسخة الاحتياطية تحفظ قاعدة البيانات كاملة (الفواتير، الحسابات، الإعدادات). تُحفظ نسخة داخل التطبيق ونسخة في مجلد التنزيلات، ويمكن إرسالها إلى Google Drive أو أي تطبيق.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = {
                val needPermission = Build.VERSION.SDK_INT <= 28 &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                if (needPermission) permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                else doExport()
            }, modifier = Modifier.fillMaxWidth()) { Text("إنشاء نسخة احتياطية (تصدير)") }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = {
                    val f = backupFile ?: BackupManager.exportsDir(ctx).listFiles()
                        ?.filter { it.name.startsWith("bazar_backup_") }
                        ?.maxByOrNull { it.lastModified() }
                    if (f != null && f.exists()) {
                        BackupManager.shareFile(ctx, f, "application/octet-stream", "نسخة احتياطية - بازار")
                    } else {
                        // create then share
                        scope.launch {
                            val bytes = withContext(Dispatchers.IO) { BackupManager.exportDatabaseBytes(ctx, AppDatabase.get(ctx)) }
                            val name = "bazar_backup_${BackupManager.stamp()}.db"
                            val f2 = withContext(Dispatchers.IO) { File(BackupManager.exportsDir(ctx), name).also { it.writeBytes(bytes) } }
                            backupFile = f2
                            filesVersion++
                            BackupManager.shareFile(ctx, f2, "application/octet-stream", "نسخة احتياطية - بازار")
                        }
                    }
                }, modifier = Modifier.weight(1f)) { Text("مشاركة النسخة") }
                OutlinedButton(onClick = {
                    filePicker.launch(arrayOf("*/*"))
                }, modifier = Modifier.weight(1f)) { Text("استعادة من ملف") }
            }
            Text(
                "الاستعادة تستبدل كل البيانات الحالية بالنسخة المختارة. يُنشأ حفظ تلقائي للبيانات الحالية قبل الاستعادة.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline
            )
            val files = remember(filesVersion) {
                BackupManager.exportsDir(ctx).listFiles()?.sortedByDescending { it.lastModified() }?.toList() ?: emptyList()
            }
            if (files.isNotEmpty()) {
                Text("النسخ المحفوظة داخل التطبيق:", style = MaterialTheme.typography.labelLarge, color = GreenPrimary)
                files.take(5).forEach { f ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("نسخ", style = MaterialTheme.typography.labelMedium, color = GreenSecondary)
                    }
                }
            }
        }

        SectionCard(title = "عن التطبيق") {
            Text("بازار - تطبيق محلي لإدارة تجارة الخضروات والفواكه، يعمل بدون إنترنت.", style = MaterialTheme.typography.bodySmall)
        }
    }

    infoDialog?.let { msg ->
        InfoDialog(title = "تم", text = msg, onDismiss = { infoDialog = null })
    }

    pendingRestore?.let { bytes ->
        ConfirmDialog(
            title = "استعادة النسخة الاحتياطية",
            text = "سيتم استبدال جميع البيانات الحالية بمحتوى الملف المختار. هل تريد المتابعة؟",
            confirmLabel = "استعادة",
            onConfirm = {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { BackupManager.restoreDatabase(ctx, bytes) }
                        restartNow = true
                    } catch (e: Exception) {
                        Toast.makeText(ctx, "فشلت الاستعادة: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    pendingRestore = null
                }
            },
            onDismiss = { pendingRestore = null }
        )
    }
}

@Composable
private fun RestartNotice() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("تمت استعادة النسخة الاحتياطية بنجاح.", style = MaterialTheme.typography.titleMedium, color = GreenPrimary)
        Text("أعد فتح التطبيق لتظهر البيانات المستعادة.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = {
            Process.killProcess(Process.myPid())
        }, modifier = Modifier.fillMaxWidth()) { Text("إغلاق التطبيق الآن") }
    }
}
