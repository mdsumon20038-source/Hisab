package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

private const val DAY_MS = 86_400_000L

private data class TopSellingRow(
    val medicineId: String,
    val name: String,
    val company: String,
    val rackLocation: String,
    val qtySold: Int,
    val revenue: Double,
    val profit: Double,
    val validStock: Int,
    val minStock: Int,
)

private data class DeadStockRow(
    val medicine: MedicineEntity,
    val validQty: Int,
    val lockedCapital: Double,
    val daysIdle: Long,
    val neverSold: Boolean,
    val nearestExpiry: Long?,
)

@Composable
fun DeadStockAndTopSalesSection(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    invoices: List<SaleInvoiceEntity>,
    saleItems: List<SaleItemEntity>,
    strings: AppStrings,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("TOP") } // TOP, DEAD
    var topWindowDays by remember { mutableStateOf(30) } // 7, 30, 90, 0(all)
    var deadMinDays by remember { mutableStateOf(60) } // 30, 60, 90, -1(never sold)

    val todayStart = remember { FormatUtils.startOfToday() }
    val medMap = remember(medicines) { medicines.associateBy { it.id } }

    // Precompute valid stock, locked capital, earliest purchase date & nearest expiry per medicine
    val batchStats = remember(batches, todayStart) {
        val validQtyMap = HashMap<String, Int>()
        val lockedCapMap = HashMap<String, Double>()
        val nearestExpMap = HashMap<String, Long>()
        val firstPurchaseMap = HashMap<String, Long>()
        val purchasedIds = HashSet<String>()

        for (b in batches) {
            purchasedIds.add(b.medicineId)
            val prevFirst = firstPurchaseMap[b.medicineId]
            if (prevFirst == null || b.purchaseDate < prevFirst) {
                firstPurchaseMap[b.medicineId] = b.purchaseDate
            }
            if (b.qtyRemaining > 0 && !FormatUtils.isExpiredAt(b.expiryDate, todayStart)) {
                validQtyMap[b.medicineId] = (validQtyMap[b.medicineId] ?: 0) + b.qtyRemaining
                lockedCapMap[b.medicineId] = (lockedCapMap[b.medicineId] ?: 0.0) + (b.qtyRemaining * b.purchasePrice)
                val prevExp = nearestExpMap[b.medicineId]
                if (prevExp == null || b.expiryDate < prevExp) {
                    nearestExpMap[b.medicineId] = b.expiryDate
                }
            }
        }
        BatchInventoryStats(validQtyMap, lockedCapMap, nearestExpMap, firstPurchaseMap, purchasedIds)
    }

    val activeInvoiceMap = remember(invoices) {
        invoices.filter { it.status != "CANCELLED" }.associateBy { it.id }
    }

    // Last sale timestamp per medicine (across all non-cancelled sales)
    val lastSaleByMed = remember(saleItems, activeInvoiceMap) {
        val map = HashMap<String, Long>()
        for (item in saleItems) {
            val inv = activeInvoiceMap[item.invoiceId] ?: continue
            val prev = map[item.medicineId]
            if (prev == null || inv.createdAt > prev) {
                map[item.medicineId] = inv.createdAt
            }
        }
        map
    }

    // Top-selling aggregation for chosen window
    val topSellingRows = remember(saleItems, activeInvoiceMap, medMap, batchStats, topWindowDays, todayStart) {
        val cutoff = if (topWindowDays > 0) todayStart - (topWindowDays - 1L) * DAY_MS else 0L
        val qtyMap = HashMap<String, Int>()
        val revMap = HashMap<String, Double>()
        val profitMap = HashMap<String, Double>()
        val fallbackName = HashMap<String, String>()

        for (item in saleItems) {
            val inv = activeInvoiceMap[item.invoiceId] ?: continue
            if (inv.createdAt < cutoff) continue
            qtyMap[item.medicineId] = (qtyMap[item.medicineId] ?: 0) + item.quantity
            revMap[item.medicineId] = (revMap[item.medicineId] ?: 0.0) + item.lineTotal
            profitMap[item.medicineId] = (profitMap[item.medicineId] ?: 0.0) + item.lineProfit
            if (item.medicineId !in fallbackName) fallbackName[item.medicineId] = item.medicineName
        }

        qtyMap.entries.map { (medId, qty) ->
            val med = medMap[medId]
            TopSellingRow(
                medicineId = medId,
                name = med?.let { "${it.name} ${it.strength}".trim() } ?: (fallbackName[medId] ?: "Medicine"),
                company = med?.company.orEmpty(),
                rackLocation = med?.rackLocation.orEmpty(),
                qtySold = qty,
                revenue = revMap[medId] ?: 0.0,
                profit = profitMap[medId] ?: 0.0,
                validStock = batchStats.validQtyMap[medId] ?: 0,
                minStock = med?.minStockQty ?: 10,
            )
        }.sortedWith(compareByDescending<TopSellingRow> { it.qtySold }.thenByDescending { it.revenue })
    }

    // Slow-moving / Dead Stock aggregation
    val deadStockRows = remember(medicines, batchStats, lastSaleByMed, deadMinDays, todayStart) {
        val rows = mutableListOf<DeadStockRow>()
        for (med in medicines) {
            if (med.id !in batchStats.purchasedIds) continue
            val validQty = batchStats.validQtyMap[med.id] ?: 0
            if (validQty <= 0) continue

            val lastSale = lastSaleByMed[med.id]
            val neverSold = lastSale == null
            val refMs = lastSale ?: batchStats.firstPurchaseMap[med.id] ?: todayStart
            val daysIdle = ((todayStart - refMs) / DAY_MS).coerceAtLeast(0L)

            val include = when (deadMinDays) {
                -1 -> neverSold
                else -> daysIdle >= deadMinDays
            }
            if (!include) continue

            rows += DeadStockRow(
                medicine = med,
                validQty = validQty,
                lockedCapital = batchStats.lockedCapMap[med.id] ?: 0.0,
                daysIdle = daysIdle,
                neverSold = neverSold,
                nearestExpiry = batchStats.nearestExpMap[med.id],
            )
        }
        rows.sortedWith(compareByDescending<DeadStockRow> { it.lockedCapital }.thenByDescending { it.daysIdle })
    }

    val totalLockedCapital = remember(deadStockRows) { deadStockRows.sumOf { it.lockedCapital } }
    val totalDeadPieces = remember(deadStockRows) { deadStockRows.sumOf { it.validQty } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mode switcher: Top Selling vs Dead Stock
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mode == "TOP",
                    onClick = { mode = "TOP" },
                    leadingIcon = { Icon(Icons.Outlined.TrendingUp, null, Modifier.size(18.dp)) },
                    label = {
                        Text(
                            if (strings.isBn) "টপ সেলিং" else "Top Selling",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("analytics_tab_top"),
                )
                FilterChip(
                    selected = mode == "DEAD",
                    onClick = { mode = "DEAD" },
                    leadingIcon = { Icon(Icons.Outlined.HourglassEmpty, null, Modifier.size(18.dp)) },
                    label = {
                        Text(
                            if (strings.isBn) "ডেড স্টক / স্লো" else "Dead / Slow",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("analytics_tab_dead"),
                )
            }
        }

        if (mode == "TOP") {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val windows = listOf(
                        7 to (if (strings.isBn) "গত ৭ দিন" else "7 Days"),
                        30 to (if (strings.isBn) "গত ৩০ দিন" else "30 Days"),
                        90 to (if (strings.isBn) "গত ৯০ দিন" else "90 Days"),
                        0 to (if (strings.isBn) "সব সময়" else "All Time"),
                    )
                    items(windows) { (days, label) ->
                        FilterChip(
                            selected = topWindowDays == days,
                            onClick = { topWindowDays = days },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }

            if (topSellingRows.isEmpty()) {
                item {
                    EmptyStateView(
                        title = if (strings.isBn) "এই সময়ে কোনো বিক্রি নেই" else "No Sales Data Yet",
                        subtitle = if (strings.isBn) "বিক্রি রেকর্ড হলে এখানে সবচেয়ে বেশি বিক্রি হওয়া ওষুধের তালিকা দেখাবে।"
                        else "Complete sales to see your top-selling medicines ranked here.",
                    )
                }
            } else {
                item {
                    val totalSoldQty = topSellingRows.sumOf { it.qtySold }
                    val totalTopRev = topSellingRows.sumOf { it.revenue }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    if (strings.isBn) "মোট বিক্রি হওয়া ওষুধ" else "Total Units Sold",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    "${topSellingRows.size} টি ওষুধ • $totalSoldQty পিস",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Text(
                                text = FormatUtils.money(totalTopRev),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TealPrimary,
                            )
                        }
                    }
                }

                itemsIndexed(topSellingRows.take(50), key = { _, row -> row.medicineId }) { idx, row ->
                    val isLowStock = row.validStock < row.minStock
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth().testTag("top_selling_row_${row.medicineId}"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val badgeBg = when (idx) {
                                0 -> EmeraldContainer
                                1, 2 -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            val badgeFg = when (idx) {
                                0 -> OnEmeraldContainer
                                1, 2 -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = badgeBg,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = badgeFg,
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = row.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        if (row.company.isNotBlank()) append("${row.company} • ")
                                        append(if (strings.isBn) "মজুদ: ${row.validStock} পিস" else "Stock: ${row.validStock} pc")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isLowStock) AlertRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.rackLocation.isNotBlank() || isLowStock) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (row.rackLocation.isNotBlank()) {
                                            RackLocatorBadge(rackLocation = row.rackLocation, isBn = strings.isBn)
                                        }
                                        if (isLowStock) {
                                            StatusPill(
                                                text = if (strings.isBn) "আগে স্টক করুন" else "Restock",
                                                bg = AlertRedContainer,
                                                fg = OnAlertRedContainer,
                                            )
                                        }
                                    }
                                }
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (strings.isBn) "${row.qtySold} পিস" else "${row.qtySold} pc",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TealPrimary,
                                )
                                Text(
                                    text = FormatUtils.money(row.revenue),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (strings.isBn) "লাভ: ${FormatUtils.money(row.profit)}" else "Profit: ${FormatUtils.money(row.profit)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = EmeraldSuccess,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // DEAD / SLOW-MOVING STOCK
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val filters = listOf(
                        30 to (if (strings.isBn) "৩০ দিন+" else "30d+"),
                        60 to (if (strings.isBn) "৬০ দিন+" else "60d+"),
                        90 to (if (strings.isBn) "৯০ দিন+" else "90d+"),
                        -1 to (if (strings.isBn) "কখনো বিক্রি হয়নি" else "Never Sold"),
                    )
                    items(filters) { (days, label) ->
                        FilterChip(
                            selected = deadMinDays == days,
                            onClick = { deadMinDays = days },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("dead_stock_filter_$days"),
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AmberContainer.copy(alpha = 0.45f),
                    border = CardDefaults.outlinedCardBorder(),
                    modifier = Modifier.fillMaxWidth().testTag("dead_stock_summary_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (strings.isBn) "আটকে থাকা মূলধন (Dead Stock)" else "Locked Capital (Dead Stock)",
                                style = MaterialTheme.typography.labelMedium,
                                color = OnAmberContainer,
                            )
                            Text(
                                text = FormatUtils.money(totalLockedCapital),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = OnAmberContainer,
                            )
                            Text(
                                text = if (strings.isBn) {
                                    "${deadStockRows.size} টি ওষুধ • মোট $totalDeadPieces পিস অবিক্রীত"
                                } else {
                                    "${deadStockRows.size} medicines • $totalDeadPieces unsold pieces"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = OnAmberContainer.copy(alpha = 0.85f),
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                if (deadStockRows.isEmpty()) {
                                    onFeedback(
                                        if (strings.isBn) "কোনো ডেড স্টক নেই।" else "No dead stock to share.",
                                    )
                                } else {
                                    val title = if (strings.isBn) "ডেড স্টক / অবিক্রীত ওষুধের তালিকা" else "Dead / Slow-Moving Stock List"
                                    val body = deadStockRows.joinToString("\n") { r ->
                                        val medName = "${r.medicine.name} ${r.medicine.strength}".trim()
                                        val idle = if (r.neverSold) {
                                            if (strings.isBn) "কখনো বিক্রি হয়নি" else "Never sold"
                                        } else {
                                            if (strings.isBn) "${r.daysIdle} দিন বিক্রি নেই" else "${r.daysIdle}d idle"
                                        }
                                        "- $medName | Qty: ${r.validQty} | ${FormatUtils.money(r.lockedCapital)} | $idle"
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, title)
                                        putExtra(Intent.EXTRA_TEXT, "$title\nTotal Locked: ${FormatUtils.money(totalLockedCapital)}\n\n$body")
                                    }
                                    context.startActivity(Intent.createChooser(intent, title))
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("share_dead_stock_btn"),
                        ) {
                            Icon(Icons.Outlined.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isBn) "শেয়ার" else "Share")
                        }
                    }
                }
            }

            if (deadStockRows.isEmpty()) {
                item {
                    EmptyStateView(
                        title = if (strings.isBn) "কোনো ডেড স্টক নেই!" else "No Dead Stock!",
                        subtitle = if (strings.isBn) "নির্বাচিত সময়সীমার মধ্যে আপনার সব ওষুধ নিয়মিত বিক্রি হচ্ছে।"
                        else "All stocked medicines are moving well within this window.",
                    )
                }
            } else {
                items(deadStockRows, key = { it.medicine.id }) { row ->
                    val med = row.medicine
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth().testTag("dead_stock_row_${med.id}"),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${med.name} ${med.strength}".trim(),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            if (med.company.isNotBlank()) append("${med.company} • ")
                                            append(if (strings.isBn) "মজুদ: ${row.validQty} পিস" else "Stock: ${row.validQty} pc")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = FormatUtils.money(row.lockedCapital),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = AlertRed,
                                    )
                                    Text(
                                        text = if (strings.isBn) "আটকে থাকা টাকা" else "Locked cost",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        text = when {
                                            row.neverSold -> if (strings.isBn) "কখনো বিক্রি হয়নি" else "Never sold"
                                            else -> if (strings.isBn) "${row.daysIdle} দিন বিক্রি নেই" else "${row.daysIdle}d no sale"
                                        },
                                        bg = if (row.daysIdle >= 90 || row.neverSold) AlertRedContainer else AmberContainer,
                                        fg = if (row.daysIdle >= 90 || row.neverSold) OnAlertRedContainer else OnAmberContainer,
                                    )
                                    if (med.rackLocation.isNotBlank()) {
                                        RackLocatorBadge(rackLocation = med.rackLocation, isBn = strings.isBn)
                                    }
                                }
                                if (row.nearestExpiry != null) {
                                    ExpiryBadge(row.nearestExpiry, strings.isBn)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class BatchInventoryStats(
    val validQtyMap: Map<String, Int>,
    val lockedCapMap: Map<String, Double>,
    val nearestExpMap: Map<String, Long>,
    val firstPurchaseMap: Map<String, Long>,
    val purchasedIds: Set<String>,
)
