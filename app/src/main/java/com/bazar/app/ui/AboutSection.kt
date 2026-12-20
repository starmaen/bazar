package com.bazar.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.bazar.app.license.LicenseCore
import com.bazar.app.license.LicenseManager
import com.bazar.app.license.describe

/**
 * قسم «حول التطبيق» في الإعدادات: شرح عام وطريقة التفعيل وبيانات التواصل مع المالك.
 * سبع نقرات متتالية على عنوان القسم تفتح شاشة دخول المالك (سري، بلا أي أثر ظاهر).
 */
@Composable
fun AboutSection(nav: NavHostController) {
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var taps by remember { mutableStateOf(0) }
    var last by remember { mutableStateOf(0L) }
    val status = remember(expanded) { LicenseManager.status(ctx) }
    val device = remember { LicenseCore.group(LicenseManager.deviceCode(ctx)) }

    SectionCard {
        Row(
            Modifier.fillMaxWidth().clickable {
                expanded = !expanded
                val now = System.currentTimeMillis()
                taps = if (now - last > 2000) 1 else taps + 1
                last = now
                if (taps >= 7) {
                    taps = 0
                    nav.navigate("owner_login")
                }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("حول التطبيق", style = MaterialTheme.typography.titleMedium, color = GreenPrimary, fontWeight = FontWeight.Bold)
            Text(if (expanded) "▲" else "▼", color = GreenPrimary)
        }
        Text("بازار - إصدار ${com.bazar.app.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium)
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("شرح عام", fontWeight = FontWeight.SemiBold)
                Text(
                    "بازار نظام متكامل لإدارة تجارة الخضار والفواكه في أسواق البازار، يعمل دون إنترنت وتبقى بياناتك على جهازك:\n" +
                        "• فواتير البيع (جملة ومفرق) والشراء.\n" +
                        "• البيع بالعمولة (سمسرة): بيع وشراء في فاتورة واحدة مع تسوية المزارع.\n" +
                        "• الأمانات: استلام بضاعة المزارعين، المرتجع والتالف، ثم التصفية بفاتورة نهائية.\n" +
                        "• المستودعات والمواد، الزبائن والموردون وكشوف حساباتهم.\n" +
                        "• الصندوق واليومية وإيصالات القبض والدفع (نقد، حوالة، شيك).\n" +
                        "• التقارير والأرباح وإقفال السنة، والنسخ الاحتياطي والاستعادة.\n" +
                        "• طباعة الفواتير مباشرة أو حفظها PDF وصورة ومشاركتها.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("طريقة التفعيل", fontWeight = FontWeight.SemiBold)
                Text(
                    "1) من شاشة الدخول اضغط «تسجيل / تفعيل».\n" +
                        "2) انسخ «كود هاتفك» وأرسله إلى المالك عبر واتساب أو البريد.\n" +
                        "3) يرسل لك المالك «كود التفعيل»: تجربة مجانية 15 يوماً، أو اشتراك سنوي، أو ترخيص دائم.\n" +
                        "4) الصق الكود في صندوق التفعيل، واختر اسم مستخدم وكلمة مرور، ثم اضغط «تفعيل».\n" +
                        "الكود مرتبط بهاتفك فقط ولا يعمل على هاتف آخر. عند انتهاء المدة كرر الخطوات لتجديد الترخيص.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("حالة الترخيص", fontWeight = FontWeight.SemiBold)
                Text(status.describe(), style = MaterialTheme.typography.bodySmall, color = GreenPrimary)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("كود هاتفك: $device", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { copyToClipboard(ctx, "device", device) }) { Text("نسخ") }
                }
                Text("للتواصل مع المالك", fontWeight = FontWeight.SemiBold)
                Text("البريد: ${OwnerContact.EMAIL}\nواتساب: ${OwnerContact.WHATSAPP_LOCAL}", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { openWhatsApp(ctx, "مرحباً، بخصوص تطبيق بازار") }, modifier = Modifier.weight(1f)) { Text("واتساب") }
                    OutlinedButton(onClick = { openEmail(ctx, "تطبيق بازار") }, modifier = Modifier.weight(1f)) { Text("البريد") }
                }
                Text("Star Syria", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
