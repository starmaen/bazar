package com.bazar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocalOffer
import com.bazar.app.ui.GoldAccent
import com.bazar.app.ui.ConsignmentDetailScreen
import com.bazar.app.ui.ConsignmentScreen
import com.bazar.app.ui.AuthHost
import com.bazar.app.ui.OwnerLoginScreen
import com.bazar.app.ui.OwnerVaultScreen
import com.bazar.app.license.LicenseManager
import com.bazar.app.license.LicenseStatus
import com.bazar.app.license.OwnerSession
import com.bazar.app.ui.CashBookScreen
import com.bazar.app.ui.AdjustmentScreen
import androidx.compose.material.icons.filled.DeleteSweep
import com.bazar.app.ui.VoucherEditorScreen
import androidx.compose.material.icons.filled.AccountBalanceWallet
import com.bazar.app.data.InvType
import com.bazar.app.ui.AccountingScreen
import com.bazar.app.ui.BazarTheme
import com.bazar.app.ui.CustomersScreen
import com.bazar.app.ui.InventoryScreen
import com.bazar.app.ui.InvoiceEditorScreen
import com.bazar.app.ui.InvoicesScreen
import com.bazar.app.ui.ReportsScreen
import com.bazar.app.ui.SettingsScreen
import com.bazar.app.ui.SuppliersScreen
import com.bazar.app.ui.rememberRepo
import com.bazar.app.util.endOfYear
import com.bazar.app.util.fmtMoney
import com.bazar.app.util.startOfYear
import com.bazar.app.util.yearOf

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                BazarTheme { Root() }
            }
        }
    }
}

@Composable
fun Root() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var authed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!LicenseManager.enabled) }
    // إن انتهت صلاحية الترخيص أثناء الاستخدام يعود التطبيق إلى شاشة الدخول
    LaunchedEffect(authed) {
        while (authed && LicenseManager.enabled) {
            kotlinx.coroutines.delay(60_000)
            val st = LicenseManager.status(ctx)
            if (st !is LicenseStatus.Valid && st !is LicenseStatus.Disabled) authed = false
        }
    }
    if (authed) AppNav() else AuthHost(onAuthenticated = { authed = true })
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") { HomeScreen(nav) }
        composable("invoices/{type}") { entry ->
            val type = entry.arguments?.getString("type") ?: InvType.SALE
            InvoicesScreen(nav, type)
        }
        composable(
            "invoice_edit?type={type}&copyFrom={copyFrom}&mode={mode}&supplierId={supplierId}&fill={fill}",
            arguments = listOf(
                navArgument("supplierId") { type = NavType.StringType; defaultValue = "0" },
                navArgument("fill") { type = NavType.StringType; defaultValue = "0" },
                navArgument("type") { type = NavType.StringType; defaultValue = InvType.SALE },
                navArgument("copyFrom") { type = NavType.StringType; defaultValue = "0" },
                navArgument("mode") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val type = entry.arguments?.getString("type") ?: InvType.SALE
            val copyFrom = entry.arguments?.getString("copyFrom")?.toLongOrNull() ?: 0L
            val mode = entry.arguments?.getString("mode") ?: ""
            InvoiceEditorScreen(
                nav, type, copyFrom, mode,
                entry.arguments?.getString("supplierId")?.toLongOrNull() ?: 0L,
                entry.arguments?.getString("fill") == "1"
            )
        }
        composable("consignment") { ConsignmentScreen(nav) }
        composable("owner_login") {
            OwnerLoginScreen(
                onSuccess = { nav.navigate("owner_vault") { popUpTo("owner_login") { inclusive = true } } },
                onBack = { nav.popBackStack() }
            )
        }
        composable("owner_vault") {
            OwnerVaultScreen(onExit = { OwnerSession.clear(); nav.popBackStack() })
        }
        composable("cashbook") { CashBookScreen(nav) }
        composable(
            "adjust_edit?type={type}",
            arguments = listOf(navArgument("type") { type = NavType.StringType; defaultValue = "WASTE" })
        ) { entry -> AdjustmentScreen(nav, entry.arguments?.getString("type") ?: "WASTE") }
        composable(
            "voucher_edit?kind={kind}&invoiceId={invoiceId}&paymentId={paymentId}&customerId={customerId}&supplierId={supplierId}",
            arguments = listOf(
                navArgument("kind") { type = NavType.StringType; defaultValue = "RECEIPT" },
                navArgument("invoiceId") { type = NavType.StringType; defaultValue = "0" },
                navArgument("paymentId") { type = NavType.StringType; defaultValue = "0" },
                navArgument("customerId") { type = NavType.StringType; defaultValue = "0" },
                navArgument("supplierId") { type = NavType.StringType; defaultValue = "0" }
            )
        ) { entry ->
            val a = entry.arguments
            VoucherEditorScreen(
                nav,
                a?.getString("kind") ?: "RECEIPT",
                a?.getString("invoiceId")?.toLongOrNull() ?: 0L,
                a?.getString("paymentId")?.toLongOrNull() ?: 0L,
                a?.getString("customerId")?.toLongOrNull() ?: 0L,
                a?.getString("supplierId")?.toLongOrNull() ?: 0L
            )
        }
        composable(
            "consignment/{lotId}",
            arguments = listOf(navArgument("lotId") { type = NavType.LongType })
        ) { entry ->
            ConsignmentDetailScreen(nav, entry.arguments?.getLong("lotId") ?: 0L)
        }
        composable("customers") { CustomersScreen(nav) }
        composable("suppliers") { SuppliersScreen(nav) }
        composable("inventory") { InventoryScreen(nav) }
        composable("accounting") { AccountingScreen(nav) }
        composable("reports") { ReportsScreen(nav) }
        composable("settings") { SettingsScreen(nav) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavHostController) {
    val repo = rememberRepo()
    val year = yearOf(System.currentTimeMillis())
    val sales by remember(repo) {
        repo.db.invoiceDao().observeSumByType(InvType.SALE, startOfYear(year), endOfYear(year))
    }.collectAsState(initial = 0.0)
    val purchases by remember(repo) {
        repo.db.invoiceDao().observeSumByType(InvType.PURCHASE, startOfYear(year), endOfYear(year))
    }.collectAsState(initial = 0.0)
    val settings by remember(repo) { repo.db.settingsDao().observe() }.collectAsState(initial = null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("بازار", fontWeight = FontWeight.Bold)
                        Text(
                            settings?.companyName?.ifBlank { "لإدارة تجارة الخضروات والفواكه" }
                                ?: "لإدارة تجارة الخضروات والفواكه",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { nav.navigate("settings") }) {
                        Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ملخص سنة $year", color = Color.White, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("مبيعات السنة", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                            Text("${fmtMoney(sales)} ${settings?.currency ?: ""}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("مشتريات السنة", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                            Text("${fmtMoney(purchases)} ${settings?.currency ?: ""}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(
                    "فاتورة بيع", "بيع جملة / مفرق / عمولة", Icons.Filled.PointOfSale,
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f)
                ) { nav.navigate("invoice_edit?type=${InvType.SALE}&copyFrom=0") }
                HomeTile(
                    "فاتورة شراء", "شراء واستلام أمانة", Icons.Filled.ShoppingCart,
                    MaterialTheme.colorScheme.secondary, Modifier.weight(1f)
                ) { nav.navigate("invoice_edit?type=${InvType.PURCHASE}&copyFrom=0") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(
                    "بيع بالعمولة", "سمسرة: مورد ومشترٍ وتسوية", Icons.Filled.LocalOffer,
                    GoldAccent, Modifier.weight(1f)
                ) { nav.navigate("invoice_edit?type=${InvType.SALE}&copyFrom=0&mode=COMMISSION") }
                HomeTile(
                    "تالف ومرتجع", "تالف، مرتجع مبيعات ومشتريات", Icons.Filled.DeleteSweep,
                    MaterialTheme.colorScheme.error, Modifier.weight(1f)
                ) { nav.navigate("adjust_edit?type=WASTE") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile("فواتير البيع", "عرض وطباعة ومشاركة", Icons.Filled.Storefront, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)) {
                    nav.navigate("invoices/${InvType.SALE}")
                }
                HomeTile("فواتير الشراء", "عرض وطباعة ومشاركة", Icons.Filled.ShoppingCart, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)) {
                    nav.navigate("invoices/${InvType.PURCHASE}")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile("الزبائن", "مستهلك / جملة / مفرق", Icons.Filled.People, MaterialTheme.colorScheme.secondary, Modifier.weight(1f)) {
                    nav.navigate("customers")
                }
                HomeTile("الموردون", "جملة / عمولة / مزارع", Icons.Filled.People, MaterialTheme.colorScheme.secondary, Modifier.weight(1f)) {
                    nav.navigate("suppliers")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile("المستودعات", "أصناف وأرصدة وتحويل", Icons.Filled.Inventory2, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) {
                    nav.navigate("inventory")
                }
                HomeTile("المحاسبة", "قيود وحسابات وأول المدة", Icons.Filled.AccountBalance, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) {
                    nav.navigate("accounting")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile("الأمانات", "بضاعة المزارعين ومرتجع وتالف", Icons.Filled.LocalShipping, MaterialTheme.colorScheme.secondary, Modifier.weight(1f)) {
                    nav.navigate("consignment")
                }
                HomeTile("التقارير", "أرباح وكشوف وإقفال", Icons.Filled.Assessment, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)) {
                    nav.navigate("reports")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile("الصندوق والإيصالات", "اليومية وقبض ودفع", Icons.Filled.AccountBalanceWallet, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) {
                    nav.navigate("cashbook")
                }
                HomeTile("الإعدادات", "بيانات المركز والنسخ الاحتياطي", Icons.Filled.Settings, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)) {
                    nav.navigate("settings")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun HomeTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(30.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
