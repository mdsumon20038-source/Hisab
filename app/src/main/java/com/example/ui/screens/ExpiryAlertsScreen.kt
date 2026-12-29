package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.RackLocatorBadge
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun ExpiryAlertsScreen(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    reminderSettings: ReminderSettingsEntity,
    isOwner: Boolean,
    strings: AppStrings,
    onSaveReminderSettings: (ReminderSettingsEntity) -> Unit,
    onRestoreDefaults: () -> Unit,
    onRunCheckNow: () -> Unit,
    onRecordReturnOrDamage: (
        type: String,
        invoiceNumber: String?,
        medicineId: String,
        batchId: String,
        quantity: Int,
        reason: String,
        restockIfSellable: Boolean,
        onDone: () -> Unit,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) } // 0=Expiry Report, 1=Stock Limit Report
    var selectedBucket by remember { mutableStateOf("ALL") } // ALL_BATCHES, ALL (<=90d), EXPIRED, 7, 30, 60, 90
    var selectedStockBucket by remember { mutableStateOf("ALL") } // ALL_ITEMS, ALL (below limit), OUT, CRITICAL, VERY_LOW, LOW, SAFE
    var returnTargetBatch by remember { mutableStateOf<BatchEntity?>(null) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onRunCheckNow()
        else onFeedback("Notification permission denied. In-app expiry report still works.")
    }

    val todayStart = remember { FormatUtils.startOfToday() }
    val medMap = remember(medicines) { medicines.associateBy { it.id } }
    val activeBatches = remember(batches) { batches.filter { it.qtyRemaining > 0 }.sortedBy { it.expiryDate } }
    val buckets = remember(activeBatches, todayStart) {
        val expiredList = mutableListOf<BatchEntity>()
        val d7List = mutableListOf<BatchEntity>()
        val d30List = mutableListOf<BatchEntity>()
        val d60List = mutableListOf<BatchEntity>()
        val d90List = mutableListOf<BatchEntity>()
        val upTo30 = mutableListOf<BatchEntity>()
        val upTo60 = mutableListOf<BatchEntity>()
        val upTo90 = mutableListOf<BatchEntity>()
        val allFlagged = mutableListOf<BatchEntity>()
        for (b in activeBatches) {
            val days = FormatUtils.daysUntilExpiryAt(b.expiryDate, todayStart)
            when {
                days < 0 -> {
                    expiredList.add(b)
                    allFlagged.add(b)
                }
                days <= 7 -> {
                    d7List.add(b); upTo30.add(b); upTo60.add(b); upTo90.add(b); allFlagged.add(b)
                }
                days <= 30 -> {
                    d30List.add(b); upTo30.add(b); upTo60.add(b); upTo90.add(b); allFlagged.add(b)
                }
                days <= 60 -> {
                    d60List.add(b); upTo60.add(b); upTo90.add(b); allFlagged.add(b)
                }
                days <= 90 -> {
                    d90List.add(b); upTo90.add(b); allFlagged.add(b)
                }
            }
        }
        ExpiryBuckets(expiredList, d7List, d30List, d60List, d90List, upTo30, upTo60, upTo90, allFlagged)
    }
    val expired = buckets.expired
    val d7 = buckets.d7
    val d30 = buckets.d30
    val d60 = buckets.d60
    val d90 = buckets.d90

    val displayBatches = remember(activeBatches, buckets, selectedBucket) {
        when (selectedBucket) {
            "ALL_BATCHES" -> activeBatches
            "EXPIRED" -> buckets.expired
            "7" -> buckets.d7
            "30" -> buckets.upTo30
            "60" -> buckets.upTo60
            "90" -> buckets.upTo90
            else -> buckets.allFlagged
        }
    }

    val purchasedMedIds = remember(batches) {
        batches.mapTo(HashSet()) { it.medicineId }
    }

    val stockBuckets = remember(medicines, purchasedMedIds, activeBatches, todayStart) {
        val validMap = HashMap<String, Int>()
        val expiredMap = HashMap<String, Int>()
        for (b in activeBatches) {
            if (FormatUtils.isExpiredAt(b.expiryDate, todayStart)) {
                expiredMap[b.medicineId] = (expiredMap[b.medicineId] ?: 0) + b.qtyRemaining
            } else {
                validMap[b.medicineId] = (validMap[b.medicineId] ?: 0) + b.qtyRemaining
            }
        }
        val outList = mutableListOf<StockLimitRow>()
        val criticalList = mutableListOf<StockLimitRow>()
        val veryLowList = mutableListOf<StockLimitRow>()
        val lowList = mutableListOf<StockLimitRow>()
        val safeList = mutableListOf<StockLimitRow>()
        val allBelowLimit = mutableListOf<StockLimitRow>()
        val allItemsList = mutableListOf<StockLimitRow>()

        for (med in medicines) {
            if (med.id !in purchasedMedIds) continue
            val validQty = validMap[med.id] ?: 0
            val expiredQty = expiredMap[med.id] ?: 0
            val minQty = med.minStockQty.coerceAtLeast(0)
            val suggestedOrder = if (minQty > 0 && validQty < minQty) {
                (minQty * 2 - validQty).coerceAtLeast(1)
            } else {
                0
            }
            val tier = when {
                validQty == 0 -> StockTier.OUT
                minQty > 0 && validQty < minQty -> {
                    val ratio = validQty.toFloat() / minQty.toFloat()
                    when {
                        ratio <= 0.25f -> StockTier.CRITICAL
                        ratio <= 0.50f -> StockTier.VERY_LOW
                        else -> StockTier.LOW
                    }
                }
                else -> StockTier.SAFE
            }
            val row = StockLimitRow(
                medicine = med,
                validQty = validQty,
                expiredQty = expiredQty,
                minQty = minQty,
                suggestedOrder = suggestedOrder,
                tier = tier,
            )
            allItemsList.add(row)
            when (tier) {
                StockTier.OUT -> {
                    outList.add(row)
                    allBelowLimit.add(row)
                }
                StockTier.CRITICAL -> {
                    criticalList.add(row)
                    allBelowLimit.add(row)
                }
                StockTier.VERY_LOW -> {
                    veryLowList.add(row)
                    allBelowLimit.add(row)
                }
                StockTier.LOW -> {
                    lowList.add(row)
                    allBelowLimit.add(row)
                }
                StockTier.SAFE -> safeList.add(row)
            }
        }
        fun List<StockLimitRow>.sortByUrgency() = sortedWith(
            compareBy<StockLimitRow> { it.validQty }.thenBy { it.validQty - it.minQty }.thenBy { it.medicine.name },
        )
        StockLimitBuckets(
            out = outList.sortByUrgency(),
            critical = criticalList.sortByUrgency(),
            veryLow = veryLowList.sortByUrgency(),
            low = lowList.sortByUrgency(),
            safe = safeList.sortedBy { it.medicine.name },
            allFlagged = allBelowLimit.sortByUrgency(),
            allItems = allItemsList.sortByUrgency(),
        )
    }

    val displayStockRows = remember(stockBuckets, selectedStockBucket) {
        when (selectedStockBucket) {
            "ALL_ITEMS" -> stockBuckets.allItems
            "OUT" -> stockBuckets.out
            "CRITICAL" -> stockBuckets.critical
            "VERY_LOW" -> stockBuckets.veryLow
            "LOW" -> stockBuckets.low
            "SAFE" -> stockBuckets.safe
            else -> stockBuckets.allFlagged
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(if (strings.isBn) "মেয়াদ রিপোর্ট" else "Expiry Report") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_tab_report"),
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(if (strings.isBn) "স্টক লিমিট রিপোর্ট" else "Stock Limit Report") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_tab_stock_limit"),
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    // Daily report summary strip
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(strings.dailyReportTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                FilledTonalButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            onRunCheckNow()
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("run_expiry_check_btn"),
                                ) {
                                    Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isBn) "চেক করুন" else "Notify")
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                SummaryCountChip("Expired", expired.size, AlertRedContainer, OnAlertRedContainer) { selectedBucket = "EXPIRED" }
                                SummaryCountChip("≤7d", d7.size, AlertRedContainer.copy(alpha = 0.7f), OnAlertRedContainer) { selectedBucket = "7" }
                                SummaryCountChip("≤30d", d30.size, AmberContainer, OnAmberContainer) { selectedBucket = "30" }
                                SummaryCountChip("≤60d", d60.size, AmberContainer.copy(alpha = 0.7f), OnAmberContainer) { selectedBucket = "60" }
                                SummaryCountChip("≤90d", d90.size, MintContainer, OnMintContainer) { selectedBucket = "90" }
                            }
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val chips = listOf(
                            "ALL_BATCHES" to (if (strings.isBn) "সব ওষুধ (${activeBatches.size})" else "All (${activeBatches.size})"),
                            "ALL" to (if (strings.isBn) "≤৯০ দিন সব (${buckets.allFlagged.size})" else "All ≤90d (${buckets.allFlagged.size})"),
                            "EXPIRED" to (if (strings.isBn) "মেয়াদ শেষ (${expired.size})" else "Expired (${expired.size})"),
                            "7" to (if (strings.isBn) "≤৭ দিন (${d7.size})" else "≤7d (${d7.size})"),
                            "30" to (if (strings.isBn) "≤৩০ দিন (${buckets.upTo30.size})" else "≤30d (${buckets.upTo30.size})"),
                            "60" to (if (strings.isBn) "≤৬০ দিন (${buckets.upTo60.size})" else "≤60d (${buckets.upTo60.size})"),
                            "90" to (if (strings.isBn) "≤৯০ দিন (${buckets.upTo90.size})" else "≤90d (${buckets.upTo90.size})"),
                        )
                        items(chips) { (key, label) ->
                            FilterChip(
                                selected = selectedBucket == key,
                                onClick = { selectedBucket = key },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_chip_$key"),
                            )
                        }
                    }
                }

                if (displayBatches.isEmpty()) {
                    item {
                        EmptyStateView(
                            title = if (selectedBucket == "ALL_BATCHES") {
                                if (strings.isBn) "কোনো স্টক ব্যাচ নেই" else "No Active Stock Batches"
                            } else {
                                if (strings.isBn) "কোনো ঝুঁকিপূর্ণ ব্যাচ নেই" else "No Expiring Batches"
                            },
                            subtitle = if (selectedBucket == "ALL_BATCHES") {
                                if (strings.isBn) "ক্রয় এন্ট্রি করলে সব ওষুধের মেয়াদ ও স্টক এখানে দেখাবে।" else "Record a purchase entry to see all medicine batches and expiry dates here."
                            } else {
                                if (strings.isBn) "নির্বাচিত সময়সীমার মধ্যে কোনো ওষুধের মেয়াদ শেষ হচ্ছে না।" else "All active medicine batches are safe outside this expiry window."
                            },
                        )
                    }
                } else {
                    items(displayBatches, key = { it.id }) { batch ->
                        val med = medMap[batch.medicineId]
                        val isExp = FormatUtils.isExpiredAt(batch.expiryDate, todayStart)
                        val riskValue = batch.qtyRemaining * batch.purchasePrice
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isExp) AlertRedContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth().testTag("expiry_batch_card_${batch.id}"),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            med?.let { "${it.name} ${it.strength}".trim() } ?: "Unknown Medicine",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        )
                                        Text(
                                            if (strings.isBn) "ব্যাচ: ${batch.batchNumber} • পরিমাণ: ${batch.qtyRemaining} পিস"
                                            else "Batch: ${batch.batchNumber} • Qty: ${batch.qtyRemaining}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            if (strings.isBn) "মেয়াদ: ${FormatUtils.date(batch.expiryDate)} • ক্রয়মূল্য: ${FormatUtils.money(riskValue)}"
                                            else "Expiry: ${FormatUtils.date(batch.expiryDate)} • Cost: ${FormatUtils.money(riskValue)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (isExp) {
                                            Text(strings.expiredBlocked, style = MaterialTheme.typography.labelSmall, color = AlertRed, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    ExpiryBadge(batch.expiryDate, strings.isBn)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val rackLoc = med?.rackLocation?.takeIf { it.isNotBlank() }
                                    if (rackLoc != null) {
                                        RackLocatorBadge(rackLocation = rackLoc, isBn = strings.isBn)
                                    } else {
                                        Spacer(Modifier.width(1.dp))
                                    }
                                    FilledTonalButton(
                                        onClick = { returnTargetBatch = batch },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        colors = if (isExp) {
                                            ButtonDefaults.filledTonalButtonColors(
                                                containerColor = AlertRedContainer,
                                                contentColor = OnAlertRedContainer,
                                            )
                                        } else {
                                            ButtonDefaults.filledTonalButtonColors()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_return_btn_${batch.id}"),
                                    ) {
                                        Icon(Icons.Outlined.AssignmentReturn, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (strings.isBn) "রিটার্ন / ড্যামেজ" else "Return / Damage",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Stock Limit Report (mirrors Expiry Report layout and severity chips)
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth().testTag("stock_limit_summary_card"),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (strings.isBn) "দৈনিক স্টক লিমিট রিপোর্ট" else "Daily Stock Limit Report",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val isShowingAll = selectedStockBucket == "ALL_ITEMS"
                                        val shareRows = if (isShowingAll) stockBuckets.allItems else stockBuckets.allFlagged
                                        if (shareRows.isEmpty()) {
                                            onFeedback(
                                                if (isShowingAll) {
                                                    if (strings.isBn) "শেয়ার করার মতো কোনো ওষুধের স্টক নেই।"
                                                    else "No purchased medicines to share."
                                                } else {
                                                    if (strings.isBn) "সব ওষুধের স্টক নিরাপদ সীমায় আছে।"
                                                    else "All medicines are safely stocked."
                                                },
                                            )
                                        } else {
                                            val header = if (isShowingAll) {
                                                if (strings.isBn) "সকল ওষুধের স্টক রিপোর্ট" else "All Medicines Stock Report"
                                            } else {
                                                if (strings.isBn) "স্টক লিমিট অর্ডার লিস্ট" else "Stock Limit Reorder List"
                                            }
                                            val body = shareRows.joinToString("\n") { row ->
                                                val name = "${row.medicine.name} ${row.medicine.strength}".trim()
                                                if (strings.isBn) {
                                                    val orderPart = if (row.suggestedOrder > 0) " | অর্ডার: ${row.suggestedOrder}" else ""
                                                    "- $name | স্টক: ${row.validQty} / লিমিট: ${row.minQty}$orderPart"
                                                } else {
                                                    val orderPart = if (row.suggestedOrder > 0) " | Order: ${row.suggestedOrder}" else ""
                                                    "- $name | Stock: ${row.validQty} / Limit: ${row.minQty}$orderPart"
                                                }
                                            }
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, header)
                                                putExtra(Intent.EXTRA_TEXT, "$header\n\n$body")
                                            }
                                            context.startActivity(Intent.createChooser(intent, header))
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("share_stock_limit_report_btn"),
                                ) {
                                    Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isBn) "শেয়ার" else "Share")
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                SummaryCountChip(
                                    label = if (strings.isBn) "শেষ" else "Out",
                                    count = stockBuckets.out.size,
                                    bg = AlertRedContainer,
                                    fg = OnAlertRedContainer,
                                ) { selectedStockBucket = "OUT" }
                                SummaryCountChip(
                                    label = if (strings.isBn) "≤২৫%" else "≤25%",
                                    count = stockBuckets.critical.size,
                                    bg = AlertRedContainer.copy(alpha = 0.7f),
                                    fg = OnAlertRedContainer,
                                ) { selectedStockBucket = "CRITICAL" }
                                SummaryCountChip(
                                    label = if (strings.isBn) "≤৫০%" else "≤50%",
                                    count = stockBuckets.veryLow.size,
                                    bg = AmberContainer,
                                    fg = OnAmberContainer,
                                ) { selectedStockBucket = "VERY_LOW" }
                                SummaryCountChip(
                                    label = if (strings.isBn) "কম" else "Low",
                                    count = stockBuckets.low.size,
                                    bg = AmberContainer.copy(alpha = 0.7f),
                                    fg = OnAmberContainer,
                                ) { selectedStockBucket = "LOW" }
                                SummaryCountChip(
                                    label = if (strings.isBn) "পর্যাপ্ত" else "Safe",
                                    count = stockBuckets.safe.size,
                                    bg = MintContainer,
                                    fg = OnMintContainer,
                                ) { selectedStockBucket = "SAFE" }
                            }
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val chips = listOf(
                            "ALL_ITEMS" to (if (strings.isBn) "সব ওষুধ (${stockBuckets.allItems.size})" else "All (${stockBuckets.allItems.size})"),
                            "ALL" to (if (strings.isBn) "সব সীমার নিচে (${stockBuckets.allFlagged.size})" else "All Low (${stockBuckets.allFlagged.size})"),
                            "OUT" to (if (strings.isBn) "স্টক শেষ (${stockBuckets.out.size})" else "Out (${stockBuckets.out.size})"),
                            "CRITICAL" to (if (strings.isBn) "জরুরি ≤২৫% (${stockBuckets.critical.size})" else "Critical ≤25% (${stockBuckets.critical.size})"),
                            "VERY_LOW" to (if (strings.isBn) "খুব কম ≤৫০% (${stockBuckets.veryLow.size})" else "Very Low ≤50% (${stockBuckets.veryLow.size})"),
                            "LOW" to (if (strings.isBn) "কম (<লিমিট) (${stockBuckets.low.size})" else "Low (${stockBuckets.low.size})"),
                            "SAFE" to (if (strings.isBn) "পর্যাপ্ত (${stockBuckets.safe.size})" else "Safe (${stockBuckets.safe.size})"),
                        )
                        items(chips) { (key, label) ->
                            FilterChip(
                                selected = selectedStockBucket == key,
                                onClick = { selectedStockBucket = key },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("stock_limit_chip_$key"),
                            )
                        }
                    }
                }

                if (displayStockRows.isEmpty()) {
                    item {
                        EmptyStateView(
                            title = when {
                                purchasedMedIds.isEmpty() ->
                                    if (strings.isBn) "ক্রয় এন্ট্রি করা কোনো ওষুধ নেই" else "No Purchased Medicines"
                                selectedStockBucket == "SAFE" ->
                                    if (strings.isBn) "পর্যাপ্ত স্টকের ওষুধ নেই" else "No Safe Stock Items"
                                else ->
                                    if (strings.isBn) "কোনো কম স্টকের ওষুধ নেই" else "No Low Stock Medicines"
                            },
                            subtitle = if (purchasedMedIds.isEmpty()) {
                                if (strings.isBn) "ক্রয় এন্ট্রি করা হলে সেই ওষুধের স্টক লিমিট রিপোর্ট এখানে দেখাবে।"
                                else "Record a purchase entry first to track stock limits here."
                            } else {
                                if (strings.isBn) "নির্বাচিত ক্যাটাগরিতে কোনো ওষুধ স্টক লিমিটের নিচে নেই।"
                                else "All medicines in this filter are above their stock limit."
                            },
                        )
                    }
                } else {
                    items(displayStockRows, key = { it.medicine.id }) { row ->
                        val med = row.medicine
                        val cardBg = when (row.tier) {
                            StockTier.OUT -> AlertRedContainer.copy(alpha = 0.35f)
                            StockTier.CRITICAL -> AmberContainer.copy(alpha = 0.25f)
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val (badgeText, badgeBg, badgeFg) = when (row.tier) {
                            StockTier.OUT -> Triple(
                                if (strings.isBn) "স্টক শেষ" else "Out of Stock",
                                AlertRedContainer,
                                OnAlertRedContainer,
                            )
                            StockTier.CRITICAL -> Triple(
                                if (strings.isBn) "জরুরি" else "Critical",
                                AlertRedContainer.copy(alpha = 0.8f),
                                OnAlertRedContainer,
                            )
                            StockTier.VERY_LOW -> Triple(
                                if (strings.isBn) "খুব কম" else "Very Low",
                                AmberContainer,
                                OnAmberContainer,
                            )
                            StockTier.LOW -> Triple(
                                if (strings.isBn) "কম স্টক" else "Low Stock",
                                AmberContainer.copy(alpha = 0.75f),
                                OnAmberContainer,
                            )
                            StockTier.SAFE -> Triple(
                                if (strings.isBn) "পর্যাপ্ত" else "Healthy",
                                MintContainer,
                                OnMintContainer,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cardBg,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth().testTag("stock_limit_row_${med.id}"),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "${med.name} ${med.strength}".trim(),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (strings.isBn) {
                                            "স্টক: ${row.validQty} • লিমিট: ${row.minQty} পিস"
                                        } else {
                                            "Stock: ${row.validQty} • Limit: ${row.minQty} pc"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (row.suggestedOrder > 0) {
                                        Text(
                                            text = if (strings.isBn) {
                                                "অর্ডার পরামর্শ: +${row.suggestedOrder} পিস"
                                            } else {
                                                "Suggested order: +${row.suggestedOrder} pc"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (row.expiredQty > 0) {
                                        Text(
                                            text = if (strings.isBn) {
                                                "মেয়াদোত্তীর্ণ বাদ: ${row.expiredQty} পিস"
                                            } else {
                                                "Excluded expired: ${row.expiredQty} pc"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AlertRed,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (med.rackLocation.isNotBlank()) {
                                        RackLocatorBadge(rackLocation = med.rackLocation, isBn = strings.isBn)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(text = badgeText, bg = badgeBg, fg = badgeFg)
                            }
                        }
                    }
                }
            }
        }
    }

    val activeReturnBatch = returnTargetBatch
    if (activeReturnBatch != null) {
        val med = medMap[activeReturnBatch.medicineId]
        val isExp = FormatUtils.isExpiredAt(activeReturnBatch.expiryDate, todayStart)
        var actionType by remember(activeReturnBatch.id) {
            mutableStateOf(if (isExp) "EXPIRED_WRITEOFF" else "SUPPLIER_RETURN")
        }
        var qtyText by remember(activeReturnBatch.id) {
            mutableStateOf(activeReturnBatch.qtyRemaining.toString())
        }
        var reasonText by remember(activeReturnBatch.id) { mutableStateOf("") }
        val parsedQty = (qtyText.toIntOrNull() ?: 0).coerceAtLeast(0)
        val totalLossOrReturn = parsedQty * activeReturnBatch.purchasePrice

        AlertDialog(
            onDismissRequest = { returnTargetBatch = null },
            title = {
                Text(
                    if (strings.isBn) "রিটার্ন / ড্যামেজ রেকর্ড করুন" else "Record Return / Damage",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = med?.let { "${it.name} ${it.strength}".trim() } ?: "Medicine",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            Text(
                                text = if (strings.isBn) {
                                    "ব্যাচ: ${activeReturnBatch.batchNumber} • মজুদ: ${activeReturnBatch.qtyRemaining} পিস • মেয়াদ: ${FormatUtils.date(activeReturnBatch.expiryDate)}"
                                } else {
                                    "Batch: ${activeReturnBatch.batchNumber} • Stock: ${activeReturnBatch.qtyRemaining} • Exp: ${FormatUtils.date(activeReturnBatch.expiryDate)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val types = listOf(
                            "SUPPLIER_RETURN" to (if (strings.isBn) "কোম্পানি রিটার্ন" else "Supplier Return"),
                            "EXPIRED_WRITEOFF" to (if (strings.isBn) "মেয়াদ শেষ / নষ্ট" else "Expired Write-off"),
                            "DAMAGED" to (if (strings.isBn) "ড্যামেজ" else "Damaged"),
                        )
                        items(types) { (key, label) ->
                            FilterChip(
                                selected = actionType == key,
                                onClick = { actionType = key },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it.filter(Char::isDigit) },
                            label = { Text(if (strings.isBn) "পরিমাণ (পিস) *" else "Qty (pc) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("expiry_return_qty_input"),
                        )
                        FilledTonalButton(
                            onClick = { qtyText = activeReturnBatch.qtyRemaining.toString() },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (strings.isBn) "সব (${activeReturnBatch.qtyRemaining})" else "All (${activeReturnBatch.qtyRemaining})")
                        }
                    }

                    OutlinedTextField(
                        value = reasonText,
                        onValueChange = { reasonText = it },
                        label = { Text(if (strings.isBn) "কারণ / নোট (ঐচ্ছিক)" else "Reason / Note (optional)") },
                        placeholder = {
                            Text(
                                if (strings.isBn) "যেমন: SR কে ফেরত দেওয়া হলো"
                                else "e.g. Returned to SR / expired",
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Surface(
                        color = if (actionType == "SUPPLIER_RETURN") EmeraldContainer.copy(alpha = 0.45f)
                        else AlertRedContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (actionType == "SUPPLIER_RETURN") {
                                if (strings.isBn) "রিটার্ন মূল্য: ${FormatUtils.money(totalLossOrReturn)} (লস হিসেবে কাটা হবে না)"
                                else "Return value: ${FormatUtils.money(totalLossOrReturn)} (excluded from loss)"
                            } else {
                                if (strings.isBn) "ক্ষতির পরিমাণ: ${FormatUtils.money(totalLossOrReturn)} (রিপোর্টে লস হিসেবে যোগ হবে)"
                                else "Write-off loss: ${FormatUtils.money(totalLossOrReturn)} (recorded as wastage loss)"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (actionType == "SUPPLIER_RETURN") OnEmeraldContainer else OnAlertRedContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsedQty <= 0 || parsedQty > activeReturnBatch.qtyRemaining) {
                            onFeedback(
                                if (strings.isBn) "সঠিক পরিমাণ দিন (১ থেকে ${activeReturnBatch.qtyRemaining} এর মধ্যে)।"
                                else "Enter a valid quantity (1 to ${activeReturnBatch.qtyRemaining}).",
                            )
                            return@Button
                        }
                        val defaultReason = when (actionType) {
                            "SUPPLIER_RETURN" -> if (strings.isBn) "কোম্পানি রিটার্ন (মেয়াদ রিপোর্ট)" else "Supplier return from expiry report"
                            "EXPIRED_WRITEOFF" -> if (strings.isBn) "মেয়াদ উত্তীর্ণ" else "Expired stock write-off"
                            else -> if (strings.isBn) "ড্যামেজ / নষ্ট ওষুধ" else "Damaged stock"
                        }
                        onRecordReturnOrDamage(
                            actionType,
                            null,
                            activeReturnBatch.medicineId,
                            activeReturnBatch.id,
                            parsedQty,
                            reasonText.trim().ifBlank { defaultReason },
                            false,
                        ) {
                            returnTargetBatch = null
                            onFeedback(
                                if (strings.isBn) "রিটার্ন/ড্যামেজ সফলভাবে রেকর্ড হয়েছে এবং স্টক আপডেট করা হয়েছে।"
                                else "Return/damage recorded and stock updated.",
                            )
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_return_confirm_btn"),
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { returnTargetBatch = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
private fun SummaryCountChip(
    label: String,
    count: Int,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("$count", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = fg)
            Text(label, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}

private enum class StockTier {
    OUT, CRITICAL, VERY_LOW, LOW, SAFE
}

private data class StockLimitRow(
    val medicine: MedicineEntity,
    val validQty: Int,
    val expiredQty: Int,
    val minQty: Int,
    val suggestedOrder: Int,
    val tier: StockTier,
)

private data class StockLimitBuckets(
    val out: List<StockLimitRow>,
    val critical: List<StockLimitRow>,
    val veryLow: List<StockLimitRow>,
    val low: List<StockLimitRow>,
    val safe: List<StockLimitRow>,
    val allFlagged: List<StockLimitRow>,
    val allItems: List<StockLimitRow>,
)

private data class ExpiryBuckets(
    val expired: List<BatchEntity>,
    val d7: List<BatchEntity>,
    val d30: List<BatchEntity>,
    val d60: List<BatchEntity>,
    val d90: List<BatchEntity>,
    val upTo30: List<BatchEntity>,
    val upTo60: List<BatchEntity>,
    val upTo90: List<BatchEntity>,
    val allFlagged: List<BatchEntity>,
)
