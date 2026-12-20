package com.bazar.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bazar.app.backup.BackupManager
import com.bazar.app.license.ArchiveEntry
import com.bazar.app.license.LicenseCore
import com.bazar.app.license.LicenseManager
import com.bazar.app.license.LicenseStatus
import com.bazar.app.license.LicenseType
import com.bazar.app.license.OwnerSession
import com.bazar.app.license.describe
import com.bazar.app.util.fmtDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** بيانات الاتصال بمالك التطبيق. */
object OwnerContact {
    const val EMAIL = LicenseCore.OWNER_EMAIL
    const val WHATSAPP_LOCAL = "0938466549"
    const val WHATSAPP_INTL = "963938466549"
}

fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "تم النسخ", Toast.LENGTH_SHORT).show()
}

private fun readClipboard(ctx: Context): String {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: ""
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "تعذر فتح الرابط", Toast.LENGTH_SHORT).show()
    }
}

fun openWhatsApp(ctx: Context, text: String = "") {
    openUrl(ctx, "https://wa.me/${OwnerContact.WHATSAPP_INTL}" + if (text.isNotBlank()) "?text=${Uri.encode(text)}" else "")
}

fun openEmail(ctx: Context, subject: String = "", body: String = "") {
    try {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${OwnerContact.EMAIL}"))
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (e: Exception) {
        Toast.makeText(ctx, "لا يوجد تطبيق بريد", Toast.LENGTH_SHORT).show()
    }
}

/** سبع نقرات متتالية (خلال ثانيتين بين كل نقرة) تُفعّل الإجراء السري. لا يظهر أي أثر بصري. */
@Composable
fun Modifier.secretTaps(count: Int = 7, onTriggered: () -> Unit): Modifier {
    var taps by remember { mutableStateOf(0) }
    var last by remember { mutableStateOf(0L) }
    return this.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
        val now = System.currentTimeMillis()
        taps = if (now - last > 2000) 1 else taps + 1
        last = now
        if (taps >= count) {
            taps = 0
            onTriggered()
        }
    }
}

/** شعار بازار: سلة خضار وفواكه على خلفية خضراء بإطار ذهبي. */
@Composable
fun BazarLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 100f
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFF2E7D32), Color(0xFF0F3D14))),
            cornerRadius = CornerRadius(26 * u, 26 * u)
        )
        drawRoundRect(
            color = Color(0xFFFFD54F), topLeft = Offset(4 * u, 4 * u), size = Size(92 * u, 92 * u),
            cornerRadius = CornerRadius(22 * u, 22 * u), style = Stroke(width = 2.2f * u)
        )
        // المقبض
        val handle = Path().apply {
            moveTo(26 * u, 52 * u)
            cubicTo(26 * u, 14 * u, 74 * u, 14 * u, 74 * u, 52 * u)
        }
        drawPath(handle, Color.White, style = Stroke(width = 3.5f * u, cap = StrokeCap.Round))
        // الثمار
        drawCircle(Color(0xFFE53935), 11 * u, Offset(38 * u, 41 * u))
        drawCircle(Color(0xFFFF9800), 12 * u, Offset(55 * u, 37 * u))
        drawCircle(Color(0xFF8BC34A), 10 * u, Offset(69 * u, 45 * u))
        // ورقة
        val leaf = Path().apply {
            moveTo(52 * u, 27 * u)
            cubicTo(54 * u, 18 * u, 62 * u, 16 * u, 66 * u, 18 * u)
            cubicTo(65 * u, 26 * u, 59 * u, 29 * u, 52 * u, 27 * u)
            close()
        }
        drawPath(leaf, Color(0xFFA5D6A7))
        // السلة
        val basket = Path().apply {
            moveTo(20 * u, 50 * u); lineTo(80 * u, 50 * u); lineTo(72 * u, 82 * u); lineTo(28 * u, 82 * u); close()
        }
        drawPath(basket, Color.White)
        val weave = Color(0xFF2E7D32)
        val w = Stroke(width = 2f * u, cap = StrokeCap.Round)
        for (y in listOf(61f, 72f)) {
            val p = Path().apply { moveTo(24 * u, y * u); lineTo(76 * u, y * u) }
            drawPath(p, weave, style = w)
        }
        for ((x1, x2) in listOf(40f to 38f, 60f to 62f)) {
            val p = Path().apply { moveTo(x1 * u, 50 * u); lineTo(x2 * u, 82 * u) }
            drawPath(p, weave, style = w)
        }
        drawRoundRect(Color(0xFFFFD54F), Offset(18 * u, 47 * u), Size(64 * u, 6 * u), CornerRadius(3 * u, 3 * u))
    }
}

/** ألوان حقول الإدخال: نص واضح دائماً (أسود/أبيض حسب الثيم) وحدود وعناوين خضراء. */
@Composable
fun authFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedTrailingIconColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurface,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface
)

@Composable
fun BrandHeader(logoSize: Dp = 120.dp, onLogoSecret: (() -> Unit)? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BazarLogo(logoSize, modifier = if (onLogoSecret != null) Modifier.secretTaps(7, onLogoSecret) else Modifier)
        Spacer(Modifier.height(8.dp))
        Text("بازار", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = GreenPrimary)
        Text("BAZAR", fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp, color = GoldAccent)
        Spacer(Modifier.height(2.dp))
        Text("إدارة تجارة الخضار والفواكه", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Text(
            "Fruit & Vegetable Market Management",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        colors = authFieldColors(),
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        modifier = modifier.fillMaxWidth(),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(
                    if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (show) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                )
            }
        }
    )
}

private enum class AuthPage { LOGIN, REGISTER, OWNER_LOGIN, OWNER_VAULT }

/** بوابة التطبيق: دخول ← تسجيل/تفعيل ← (سراً) حجرة المالك. */
@Composable
fun AuthHost(onAuthenticated: () -> Unit) {
    var page by remember { mutableStateOf(AuthPage.LOGIN) }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
    when (page) {
        AuthPage.LOGIN -> LoginScreen(
            onLogin = onAuthenticated,
            onRegister = { page = AuthPage.REGISTER },
            onOwner = { page = AuthPage.OWNER_LOGIN }
        )
        AuthPage.REGISTER -> {
            BackHandler { page = AuthPage.LOGIN }
            RegisterScreen(onDone = onAuthenticated, onBack = { page = AuthPage.LOGIN })
        }
        AuthPage.OWNER_LOGIN -> {
            BackHandler { page = AuthPage.LOGIN }
            OwnerLoginScreen(onSuccess = { page = AuthPage.OWNER_VAULT }, onBack = { page = AuthPage.LOGIN })
        }
        AuthPage.OWNER_VAULT -> {
            BackHandler { OwnerSession.clear(); page = AuthPage.LOGIN }
            OwnerVaultScreen(onExit = { OwnerSession.clear(); page = AuthPage.LOGIN })
        }
    }
    }
}

@Composable
fun LoginScreen(onLogin: () -> Unit, onRegister: () -> Unit, onOwner: () -> Unit) {
    val ctx = LocalContext.current
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val status = remember { LicenseManager.status(ctx) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        BrandHeader(onLogoSecret = onOwner)
        Spacer(Modifier.height(12.dp))
        Text(
            "الترخيص: ${status.describe()}", style = MaterialTheme.typography.labelMedium,
            color = if (status is LicenseStatus.Valid || status is LicenseStatus.Disabled) GreenPrimary else RedAccent
        )
        OutlinedTextField(
        colors = authFieldColors(),
            value = user, onValueChange = { user = it; error = "" }, label = { Text("اسم المستخدم") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        PasswordField(pass, { pass = it; error = "" }, "كلمة المرور")
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Button(
            modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = {
                val st = LicenseManager.status(ctx)
                error = when {
                    st is LicenseStatus.Disabled -> ""
                    st is LicenseStatus.NotActivated -> "التطبيق غير مفعّل. اضغط «تسجيل» لتفعيله"
                    st is LicenseStatus.Expired -> "انتهت مدة الترخيص. اضغط «تسجيل» لإدخال كود جديد"
                    st is LicenseStatus.WrongDevice -> "هذا الترخيص يخص هاتفاً آخر. اضغط «تسجيل»"
                    st is LicenseStatus.ClockTampered -> "تاريخ الجهاز غير صحيح. اضبط التاريخ والوقت تلقائياً"
                    !LicenseManager.hasAccount(ctx) -> "لم يُنشأ حساب بعد. اضغط «تسجيل»"
                    !LicenseManager.checkLogin(ctx, user, pass) -> "اسم المستخدم أو كلمة المرور غير صحيحة"
                    else -> ""
                }
                if (error.isEmpty()) onLogin()
            }
        ) { Text("دخول", fontSize = 18.sp) }
        OutlinedButton(onClick = onRegister, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("تسجيل / تفعيل", fontSize = 16.sp)
        }
        Text("Star Syria", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
fun RegisterScreen(onDone: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val device = remember { LicenseManager.deviceCode(ctx) }
    val deviceShown = LicenseCore.group(device)
    val status = remember { LicenseManager.status(ctx) }
    val needsCode = status !is LicenseStatus.Valid && status !is LicenseStatus.Disabled
    val needsAccount = !LicenseManager.hasAccount(ctx)
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BazarLogo(48.dp)
            Spacer(Modifier.size(12.dp))
            Text("تسجيل وتفعيل التطبيق", style = MaterialTheme.typography.titleLarge, color = GreenPrimary)
        }
        if (needsCode) {
            SectionCard(title = "1) كود هاتفك") {
                Text(
                    deviceShown, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                    color = GreenPrimary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { copyToClipboard(ctx, "device", deviceShown) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp)); Text("نسخ الكود")
                    }
                    OutlinedButton(
                        onClick = { openWhatsApp(ctx, "كود هاتفي لتفعيل تطبيق بازار: $deviceShown") },
                        modifier = Modifier.weight(1f)
                    ) { Text("إرساله واتساب") }
                }
                Text(
                    "أرسل هذا الكود إلى المالك (واتساب ${OwnerContact.WHATSAPP_LOCAL} أو البريد ${OwnerContact.EMAIL}) " +
                        "فيرسل لك كود التفعيل: تجربة مجانية 15 يوماً، أو سنوي، أو دائم.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            SectionCard(title = "2) كود التفعيل") {
                OutlinedTextField(
        colors = authFieldColors(),
                    value = code, onValueChange = { code = it; error = "" }, label = { Text("الصق كود التفعيل هنا") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
                OutlinedButton(onClick = { code = readClipboard(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("لصق من الحافظة") }
            }
        } else {
            Text("التطبيق مفعّل: ${status.describe()}", color = GreenPrimary, style = MaterialTheme.typography.titleSmall)
        }
        if (needsAccount) {
            SectionCard(title = if (needsCode) "3) حسابك" else "إنشاء الحساب") {
                OutlinedTextField(
        colors = authFieldColors(),
                    value = user, onValueChange = { user = it; error = "" }, label = { Text("اسم المستخدم") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                PasswordField(pass, { pass = it; error = "" }, "كلمة المرور")
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(
            modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = {
                if (needsAccount && (user.isBlank() || pass.length < 4)) {
                    error = "أدخل اسم مستخدم وكلمة مرور (4 أحرف على الأقل)"
                    return@Button
                }
                if (needsCode) {
                    val err = LicenseManager.activate(ctx, code)
                    if (err != null) {
                        error = err
                        return@Button
                    }
                }
                if (needsAccount) LicenseManager.saveAccount(ctx, user, pass)
                Toast.makeText(ctx, "تم التفعيل بنجاح", Toast.LENGTH_SHORT).show()
                onDone()
            }
        ) { Text(if (needsCode) "تفعيل" else "إنشاء الحساب", fontSize = 18.sp) }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
    }
}

@Composable
fun OwnerLoginScreen(onSuccess: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        BazarLogo(72.dp)
        Text("دخول المالك", style = MaterialTheme.typography.titleLarge, color = GreenPrimary)
        OutlinedTextField(
        colors = authFieldColors(),
            value = email, onValueChange = { email = it; error = "" }, label = { Text("البريد الإلكتروني") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        PasswordField(pass, { pass = it; error = "" }, "الرقم السري")
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = {
                val wait = LicenseManager.ownerLockRemainingSec(ctx)
                if (wait > 0) {
                    error = "محاولات كثيرة خاطئة. انتظر ${(wait + 59) / 60} دقيقة"
                    return@Button
                }
                busy = true
                scope.launch {
                    val key = withContext(Dispatchers.Default) { LicenseManager.ownerUnlock(email, pass) }
                    busy = false
                    if (key == null) {
                        LicenseManager.ownerFailed(ctx)
                        error = "بيانات الدخول غير صحيحة"
                    } else {
                        LicenseManager.ownerSucceeded(ctx)
                        OwnerSession.key = key
                        onSuccess()
                    }
                }
            }
        ) { Text(if (busy) "جارٍ التحقق..." else "دخول", fontSize = 18.sp) }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
    }
}

@Composable
fun OwnerVaultScreen(onExit: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val key = OwnerSession.key
    if (key == null) {
        onExit()
        return
    }
    var deviceInput by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(LicenseType.TRIAL) }
    var generated by remember { mutableStateOf("") }
    var generatedDevice by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var archive by remember { mutableStateOf(LicenseManager.archive(ctx)) }
    var newPass by remember { mutableStateOf("") }
    var newBlob by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BazarLogo(44.dp)
            Spacer(Modifier.size(10.dp))
            Text("حجرة المالك", style = MaterialTheme.typography.titleLarge, color = GreenPrimary, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onExit) { Text("خروج") }
        }

        SectionCard(title = "توليد كود تفعيل") {
            OutlinedTextField(
        colors = authFieldColors(),
                value = deviceInput, onValueChange = { deviceInput = it; message = "" },
                label = { Text("كود هاتف المستخدم") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
        colors = authFieldColors(),
                value = customer, onValueChange = { customer = it },
                label = { Text("اسم العميل (للأرشيف)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            ChipRow(
                options = LicenseType.values().map { it.name to it.label },
                selected = type.name,
                onSelect = { type = LicenseType.valueOf(it) }
            )
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val dev = LicenseCore.normalizeDeviceCode(deviceInput)
                    if (dev == null) {
                        message = "كود الهاتف غير صحيح (10 أحرف)"
                        return@Button
                    }
                    val day = LicenseCore.todayDay()
                    val code = LicenseCore.generateCode(key, type, dev, day, type.defaultDays)
                    LicenseManager.addArchive(
                        ctx, ArchiveEntry(System.currentTimeMillis(), dev, type, type.defaultDays, day, customer.trim(), code)
                    )
                    archive = LicenseManager.archive(ctx)
                    generated = code
                    generatedDevice = dev
                    message = ""
                }
            ) { Text("توليد الكود") }
        }

        if (generated.isNotBlank()) {
            SectionCard(title = "الكود المولَّد") {
                Text(
                    LicenseCore.group(generated, 6), fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { copyToClipboard(ctx, "code", generated) }, modifier = Modifier.weight(1f)) { Text("نسخ") }
                    OutlinedButton(
                        onClick = { BackupManager.shareText(ctx, generated, "كود تفعيل بازار") },
                        modifier = Modifier.weight(1f)
                    ) { Text("مشاركة") }
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val err = LicenseManager.activate(ctx, generated)
                        Toast.makeText(
                            ctx,
                            err ?: "تم تفعيل هذا الهاتف. اضغط «خروج» ثم «تسجيل» لإنشاء حساب المستخدم",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                ) { Text("تفعيل هذا الهاتف بهذا الكود") }
            }
        }

        SectionCard(title = "أرشيف الأكواد المولَّدة (${archive.size})") {
            if (archive.isEmpty()) Text("لا توجد أكواد بعد", style = MaterialTheme.typography.bodySmall)
            archive.forEach { e ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        (if (e.customer.isNotBlank()) e.customer + " - " else "") + e.type.label,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "تاريخ التوليد: ${fmtDate(e.ts)}  |  الهاتف: ${LicenseCore.group(e.deviceCode)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        if (e.type == LicenseType.PERPETUAL) "المدة: دائم" else
                            "المدة: ${e.days} يوماً  |  تنتهي: ${fmtDate(LicenseCore.dayToMillis(e.issueDay + e.days))}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        LicenseCore.group(e.code, 6), fontFamily = FontFamily.Monospace, fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Row {
                        IconButton(onClick = { copyToClipboard(ctx, "code", e.code) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ", tint = GreenSecondary)
                        }
                        IconButton(onClick = { BackupManager.shareText(ctx, e.code, "كود تفعيل بازار") }) {
                            Icon(Icons.Filled.Share, contentDescription = "مشاركة", tint = GreenPrimary)
                        }
                        IconButton(onClick = {
                            LicenseManager.deleteArchive(ctx, e.code)
                            archive = LicenseManager.archive(ctx)
                        }) { Icon(Icons.Filled.Delete, contentDescription = "حذف من الأرشيف", tint = RedAccent) }
                    }
                }
                androidx.compose.material3.HorizontalDivider()
            }
        }

        SectionCard(title = "تغيير كلمة سر المالك") {
            Text(
                "أدخل كلمة سر جديدة فيظهر مفتاح مشفّر جديد. ضعه في سر المستودع BAZAR_OWNER_BLOB على GitHub ثم أعد البناء.",
                style = MaterialTheme.typography.bodySmall
            )
            PasswordField(newPass, { newPass = it }, "كلمة السر الجديدة (12 حرفاً فأكثر)")
            Button(
                enabled = !busy && newPass.length >= 12, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    scope.launch {
                        val blob = withContext(Dispatchers.Default) {
                            LicenseCore.encryptOwnerBlob(key, LicenseCore.OWNER_EMAIL, newPass)
                        }
                        newBlob = LicenseCore.bytesToHex(blob)
                        busy = false
                    }
                }
            ) { Text(if (busy) "جارٍ التشفير..." else "توليد المفتاح المشفّر") }
            if (newBlob.isNotBlank()) {
                Text(newBlob, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                OutlinedButton(onClick = { copyToClipboard(ctx, "blob", newBlob) }, modifier = Modifier.fillMaxWidth()) { Text("نسخ المفتاح") }
            }
        }
        OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("خروج من الحجرة") }
    }
}
