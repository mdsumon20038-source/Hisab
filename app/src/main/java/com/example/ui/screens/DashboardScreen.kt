package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.HeroBannerHeader
import com.example.ui.components.KpiCard
import com.example.ui.components.RackLocatorBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun DashboardScreen(
    profile: ShopProfileEntity?,
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    invoices: List<SaleInvoiceEntity>,
    purchases: List<PurchaseEntity>,
    customers: List<CustomerEntity>,
    suppliers: List<SupplierEntity>,
    cartCount: Int,
    heldBillsCount: Int,
    strings: AppStrings,
    onNavigate: (String) -> Unit,
    onOpenHeldBills: () -> Unit,
    onQuickAddToCart: (MedicineEntity, Int) -> Unit,
    onOpenBarcodeScan: () -> Unit,
    onOpenPrescriptionScan: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val todayStart = remember { FormatUtils.startOfToday() }
    val todayFormatted = remember(todayStart) { FormatUtils.date(todayStart) }
    val activeInvoices = remember(invoices) { invoices.filter { it.status != "CANCELLED" } }
    val todayInvoices = remember(activeInvoices, todayStart) { activeInvoices.filter { it.createdAt >= todayStart } }

    val todaySales = remember(todayInvoices) { todayInvoices.sumOf { it.grandTotal } }
    val todayProfit = remember(todayInvoices) { todayInvoices.sumOf { it.grossProfit } }
    val cashSales = remember(todayInvoices) {
        todayInvoices.filter { it.paymentMethod == "CASH" || it.paymentMethod == "PARTIAL" }.sumOf { it.paidAmount }
    }
    val dueSales = remember(todayInvoices) { todayInvoices.sumOf { it.dueAmount } }
    val onlineSales = remember(todayInvoices) {
        todayInvoices.filter { it.paymentMethod in listOf("BKASH", "NAGAD", "BANK") }.sumOf { it.paidAmount }
    }
    val customerDues = remember(customers) { customers.sumOf { it.outstandingDue } }
    val supplierDues = remember(suppliers) { suppliers.sumOf { it.outstandingDue } }

    val activeBatches = remember(batches) { batches.filter { it.qtyRemaining > 0 } }
    val batchSummary = remember(activeBatches, todayStart) {
        val stockMap = HashMap<String, Int>()
        val fefoExpiryMap = HashMap<String, Long>()
        val fefoPriceMap = HashMap<String, Double>()
        var expiredCount = 0
        var expiring90 = 0
        var totalStockVal = 0.0
        var totalStockPcs = 0
        for (batch in activeBatches) {
            val days = FormatUtils.daysUntilExpiryAt(batch.expiryDate, todayStart)
            if (days < 0) {
                expiredCount++
            } else {
                if (days <= 90) expiring90++
                stockMap[batch.medicineId] = (stockMap[batch.medicineId] ?: 0) + batch.qtyRemaining
                totalStockVal += batch.qtyRemaining * batch.purchasePrice
                totalStockPcs += batch.qtyRemaining
                val prevExpiry = fefoExpiryMap[batch.medicineId]
                if (prevExpiry == null || batch.expiryDate < prevExpiry) {
                    fefoExpiryMap[batch.medicineId] = batch.expiryDate
                    fefoPriceMap[batch.medicineId] = batch.sellingPrice
                }
            }
        }
        DashboardBatchSummary(
            stockByMed = stockMap,
            fefoPriceByMed = fefoPriceMap,
            expiredBatchCount = expiredCount,
            expiring90Count = expiring90,
            totalStockValue = totalStockVal,
            totalStockUnits = totalStockPcs,
        )
    }
    val stockByMed = batchSummary.stockByMed
    val fefoPriceByMed = batchSummary.fefoPriceByMed
    val expiredBatchCount = batchSummary.expiredBatchCount
    val expiring90Count = batchSummary.expiring90Count
    val totalStockValue = batchSummary.totalStockValue
    val totalStockUnits = batchSummary.totalStockUnits
    val purchasedMedIds = remember(batches) { batches.mapTo(HashSet()) { it.medicineId } }
    val lowStockCount = remember(medicines, purchasedMedIds, stockByMed) {
        medicines.count { it.id in purchasedMedIds && (stockByMed[it.id] ?: 0) < it.minStockQty }
    }

    val last7DaysSales = remember(activeInvoices, todayStart) {
        val dayMs = 86_400_000L
        val totals = DoubleArray(7)
        val firstStart = FormatUtils.startOfDaysAgo(6, todayStart)
        val endToday = FormatUtils.endOfToday(todayStart)
        for (inv in activeInvoices) {
            if (inv.createdAt !in firstStart..endToday) continue
            val daysAgo = ((todayStart - FormatUtils.startOfToday(inv.createdAt)) / dayMs).toInt()
            if (daysAgo in 0..6) {
                totals[6 - daysAgo] += inv.grandTotal
            }
        }
        totals.toList()
    }
    val last7DaysTotal = remember(last7DaysSales) { last7DaysSales.sum() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Quick Sale / Billing Bar right at app open (isolated so search typing never recomposes the full dashboard)
        item {
            QuickSaleBarCard(
                medicines = medicines,
                stockByMed = stockByMed,
                fefoPriceByMed = fefoPriceByMed,
                cartCount = cartCount,
                heldBillsCount = heldBillsCount,
                strings = strings,
                onNavigate = onNavigate,
                onOpenHeldBills = onOpenHeldBills,
                onQuickAddToCart = onQuickAddToCart,
                onOpenBarcodeScan = onOpenBarcodeScan,
                onOpenPrescriptionScan = onOpenPrescriptionScan,
                onFeedback = onFeedback,
            )
        }

        item {
            HeroBannerHeader(
                title = profile?.pharmacyName?.ifBlank { strings.appName } ?: strings.appName,
                subtitle = if (strings.isBn)
                    "আজ: $todayFormatted • অফলাইন-ফার্স্ট নিরাপদ"
                else
                    "Today: $todayFormatted • Offline-First Ready",
                badgeText = "BDT (৳) • ${strings.offlineReady}",
            )
        }

        // Prominent New Sale Button
        item {
            Button(
                onClick = { onNavigate("pos") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("dashboard_new_sale_cta"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Icon(Icons.Outlined.PointOfSale, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        cartCount > 0 && strings.isBn -> "বিলিং চালিয়ে যান ($cartCount)"
                        cartCount > 0 -> "Continue Billing ($cartCount)"
                        strings.isBn -> "নতুন বিক্রি / বিলিং শুরু করুন"
                        else -> "Start New Sale / POS"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }

        // Primary Today KPIs
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = strings.todaySales,
                    value = FormatUtils.money(todaySales),
                    subtitle = "${todayInvoices.size} ${if (strings.isBn) "টি ইনভয়েস" else "invoices"}",
                    icon = Icons.Outlined.TrendingUp,
                    accent = TealPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("history") },
                )
                KpiCard(
                    title = strings.todayProfit,
                    value = FormatUtils.money(todayProfit),
                    subtitle = if (strings.isBn) "ব্যাচ ক্রয়মূল্য অনুযায়ী" else "Batch-cost accurate",
                    icon = Icons.Outlined.Savings,
                    accent = EmeraldSuccess,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("reports") },
                )
            }
        }

        // Payment breakdown
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = strings.cashSales,
                    value = FormatUtils.money(cashSales),
                    icon = Icons.Outlined.Payments,
                    accent = EmeraldSuccess,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = strings.dueSales,
                    value = FormatUtils.money(dueSales),
                    icon = Icons.Outlined.ReceiptLong,
                    accent = AmberBright,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("customers") },
                )
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = strings.onlineSales,
                    value = FormatUtils.money(onlineSales),
                    subtitle = "bKash / Nagad / Bank",
                    icon = Icons.Outlined.AccountBalanceWallet,
                    accent = BkashPink,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    title = if (strings.isBn) "মোট স্টক মূল্য" else "Total Stock Value",
                    value = FormatUtils.money(totalStockValue),
                    subtitle = if (strings.isBn) "$totalStockUnits পিস (ক্রয়মূল্যে)" else "$totalStockUnits pcs (at cost)",
                    icon = Icons.Outlined.Inventory,
                    accent = BankBlue,
                    modifier = Modifier.weight(1f).testTag("dashboard_stock_value_card"),
                    onClick = { onNavigate("stock") },
                )
            }
        }

        // Alerts & Inventory Grid
        item {
            SectionHeader(title = if (strings.isBn) "স্টক ও মেয়াদ সতর্কতা" else "Alerts & Inventory")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = strings.expiredAlerts,
                    value = expiredBatchCount.toString(),
                    subtitle = if (strings.isBn) "বিক্রি নিষিদ্ধ" else "Blocked",
                    icon = Icons.Outlined.ErrorOutline,
                    accent = AlertRed,
                    containerColor = if (expiredBatchCount > 0) AlertRedContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("expiry") },
                )
                KpiCard(
                    title = strings.expiringSoon,
                    value = expiring90Count.toString(),
                    subtitle = if (strings.isBn) "৯০ দিনের মধ্যে" else "Within 90 days",
                    icon = Icons.Outlined.NotificationsActive,
                    accent = AmberWarning,
                    containerColor = if (expiring90Count > 0) AmberContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("expiry") },
                )
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    title = strings.lowStockAlerts,
                    value = lowStockCount.toString(),
                    subtitle = if (strings.isBn) "মোট ওষুধ: ${medicines.size}" else "Total meds: ${medicines.size}",
                    icon = Icons.Outlined.Inventory2,
                    accent = AmberBright,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("stock") },
                )
                KpiCard(
                    title = strings.customerDues,
                    value = FormatUtils.money(customerDues),
                    subtitle = "${strings.supplierDues}: ${FormatUtils.money(supplierDues)}",
                    icon = Icons.Outlined.Groups,
                    accent = TealPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate("customers") },
                )
            }
        }

        // 7-Day Real Sales Chart
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (strings.isBn) "গত ৭ দিনের বিক্রি (আসল ডাটা)" else "Last 7 Days Sales (Live Data)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                        StatusPill(
                            text = FormatUtils.money(last7DaysTotal),
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            fg = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    val barColor = MaterialTheme.colorScheme.primary
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                    ) {
                        val maxVal = last7DaysSales.maxOrNull()?.takeIf { it > 0 } ?: 1.0
                        val barCount = last7DaysSales.size
                        val spacing = size.width / (barCount * 2f + 1f)
                        last7DaysSales.forEachIndexed { idx, value ->
                            val x = spacing + idx * spacing * 2f
                            val ratio = (value / maxVal).toFloat().coerceIn(0f, 1f)
                            val barHeight = (size.height - 8f) * ratio
                            drawRoundRect(
                                color = trackColor,
                                topLeft = Offset(x, 0f),
                                size = Size(spacing, size.height - 8f),
                                cornerRadius = CornerRadius(10f, 10f),
                            )
                            if (barHeight > 2f) {
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(x, size.height - 8f - barHeight),
                                    size = Size(spacing, barHeight),
                                    cornerRadius = CornerRadius(10f, 10f),
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        listOf("D-6", "D-5", "D-4", "D-3", "D-2", "Yest", "Today").forEach { lbl ->
                            Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Quick Actions
        item {
            SectionHeader(title = if (strings.isBn) "দ্রুত কাজ" else "Quick Actions")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onNavigate("purchases") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_purchase_btn"),
                ) {
                    Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.navPurchases, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { onNavigate("medicines") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_medicine_btn"),
                ) {
                    Icon(Icons.Outlined.Medication, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.navMedicines, maxLines = 1)
                }
            }
        }
    }
}

private data class DashboardBatchSummary(
    val stockByMed: Map<String, Int>,
    val fefoPriceByMed: Map<String, Double>,
    val expiredBatchCount: Int,
    val expiring90Count: Int,
    val totalStockValue: Double,
    val totalStockUnits: Int,
)

@Composable
private fun QuickSaleBarCard(
    medicines: List<MedicineEntity>,
    stockByMed: Map<String, Int>,
    fefoPriceByMed: Map<String, Double>,
    cartCount: Int,
    heldBillsCount: Int,
    strings: AppStrings,
    onNavigate: (String) -> Unit,
    onOpenHeldBills: () -> Unit,
    onQuickAddToCart: (MedicineEntity, Int) -> Unit,
    onOpenBarcodeScan: () -> Unit,
    onOpenPrescriptionScan: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    var quickQuery by remember { mutableStateOf("") }
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                quickQuery = spoken
            }
        }
    }
    val quickMatches = remember(quickQuery, medicines) {
        val q = quickQuery.trim().lowercase()
        if (q.isBlank()) {
            emptyList()
        } else {
            medicines.filter {
                it.name.lowercase().contains(q) ||
                    it.genericName.lowercase().contains(q) ||
                    it.company.lowercase().contains(q) ||
                    it.barcode.lowercase().contains(q) ||
                    it.rackLocation.lowercase().contains(q)
            }.take(6)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = CardDefaults.outlinedCardBorder(),
        modifier = Modifier.fillMaxWidth().testTag("dashboard_quick_sale_card"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PointOfSale,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (strings.isBn) "দ্রুত বিক্রি ও ওষুধ খুঁজুন" else "Quick Sale & Locator",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (heldBillsCount > 0) {
                        Surface(
                            onClick = onOpenHeldBills,
                            shape = RoundedCornerShape(10.dp),
                            color = AmberContainer,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("dashboard_held_bills_pill"),
                        ) {
                            Text(
                                text = if (strings.isBn) "ড্রাফট ($heldBillsCount)" else "Drafts ($heldBillsCount)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = OnAmberContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (cartCount > 0) {
                        Surface(
                            onClick = { onNavigate("pos") },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("dashboard_open_cart_pill"),
                        ) {
                            Text(
                                text = if (strings.isBn) "বিল ($cartCount)" else "Bill ($cartCount)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = quickQuery,
                onValueChange = { quickQuery = it },
                placeholder = {
                    Text(
                        text = if (strings.isBn) "ওষুধের নাম, জেনেরিক, বারকোড বা র‍্যাক..." else "Search medicine, generic, barcode or rack...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (quickQuery.isNotBlank()) {
                            IconButton(onClick = { quickQuery = "" }) {
                                Icon(Icons.Outlined.Clear, contentDescription = if (strings.isBn) "মুছুন" else "Clear")
                            }
                        }
                        IconButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (strings.isBn) "bn-BD" else "en-US")
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, if (strings.isBn) "ওষুধের নাম বলুন" else "Speak medicine name")
                                    }
                                    voiceLauncher.launch(intent)
                                }.onFailure {
                                    onFeedback(if (strings.isBn) "ভয়েস সার্চ এই ডিভাইসে চালু নেই" else "Voice search unavailable")
                                }
                            },
                            modifier = Modifier.testTag("dashboard_voice_search_btn"),
                        ) {
                            Icon(Icons.Outlined.Mic, contentDescription = if (strings.isBn) "ভয়েস সার্চ" else "Voice search")
                        }
                        IconButton(
                            onClick = onOpenBarcodeScan,
                            modifier = Modifier.testTag("dashboard_barcode_scan_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.QrCodeScanner,
                                contentDescription = if (strings.isBn) "বারকোড স্ক্যান" else "Scan barcode",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = onOpenPrescriptionScan,
                            modifier = Modifier.testTag("dashboard_rx_scan_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MedicalInformation,
                                contentDescription = if (strings.isBn) "প্রেসক্রিপশন স্ক্যান" else "Scan prescription",
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        val exact = quickMatches.firstOrNull {
                            it.barcode.isNotBlank() && it.barcode.equals(quickQuery.trim(), ignoreCase = true)
                        } ?: quickMatches.singleOrNull()
                        if (exact != null && (stockByMed[exact.id] ?: 0) > 0) {
                            onQuickAddToCart(exact, 1)
                            quickQuery = ""
                            onNavigate("pos")
                        }
                    },
                ),
                modifier = Modifier.fillMaxWidth().testTag("dashboard_quick_sale_search"),
            )

            if (quickQuery.isNotBlank()) {
                if (quickMatches.isEmpty()) {
                    Text(
                        text = if (strings.isBn) "কোনো ওষুধ পাওয়া যায়নি।" else "No matching medicine found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickMatches.forEach { med ->
                            val availableQty = stockByMed[med.id] ?: 0
                            val displayPrice = fefoPriceByMed[med.id]?.takeIf { it > 0.0 } ?: med.defaultSellingPrice
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "${med.name} ${med.strength}".trim(),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (med.rackLocation.isNotBlank()) {
                                            RackLocatorBadge(rackLocation = med.rackLocation, isBn = strings.isBn)
                                        }
                                        Text(
                                            text = if (availableQty > 0) {
                                                if (strings.isBn) "${FormatUtils.money(displayPrice)} • স্টক: $availableQty"
                                                else "${FormatUtils.money(displayPrice)} • Stock: $availableQty"
                                            } else {
                                                if (strings.isBn) "${FormatUtils.money(displayPrice)} • স্টক শেষ"
                                                else "${FormatUtils.money(displayPrice)} • Out of stock"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (availableQty > 0) MaterialTheme.colorScheme.onSurfaceVariant else AlertRed,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onQuickAddToCart(med, 1)
                                            quickQuery = ""
                                            onNavigate("pos")
                                        },
                                        enabled = availableQty > 0,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("dashboard_quick_add_${med.id}"),
                                    ) {
                                        Icon(Icons.Outlined.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (strings.isBn) "+যোগ" else "Add", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
