package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import com.example.data.local.BatchEntity
import com.example.data.local.MedicineEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils
import com.example.util.ReportExporter

@Composable
fun StockScreen(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    strings: AppStrings,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    var showLowOnly by remember { mutableStateOf(false) }

    val todayStart = remember { FormatUtils.startOfToday() }
    val (validStockByMed, expiredByMed) = remember(batches, todayStart) {
        val valid = HashMap<String, Int>()
        val expired = HashMap<String, Int>()
        for (b in batches) {
            if (b.qtyRemaining <= 0) continue
            if (FormatUtils.isExpiredAt(b.expiryDate, todayStart)) {
                expired[b.medicineId] = (expired[b.medicineId] ?: 0) + b.qtyRemaining
            } else {
                valid[b.medicineId] = (valid[b.medicineId] ?: 0) + b.qtyRemaining
            }
        }
        valid to expired
    }

    val stockRows = remember(medicines, validStockByMed, expiredByMed, showLowOnly) {
        val all = medicines.map { m ->
            Triple(m, validStockByMed[m.id] ?: 0, expiredByMed[m.id] ?: 0)
        }.sortedBy { (m, qty, _) -> qty - m.minStockQty }
        if (showLowOnly) all.filter { (m, qty, _) -> qty < m.minStockQty } else all
    }

    val lowStockSuggestions = remember(medicines, validStockByMed) {
        medicines.mapNotNull { m ->
            val current = validStockByMed[m.id] ?: 0
            if (current < m.minStockQty) {
                val suggestedOrder = (m.minStockQty * 2 - current).coerceAtLeast(1)
                Triple(m, current, suggestedOrder)
            } else null
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !showLowOnly,
                onClick = { showLowOnly = false },
                label = { Text("${if (strings.isBn) "সব স্টক" else "All"} (${medicines.size})") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = showLowOnly,
                onClick = { showLowOnly = true },
                label = { Text("${strings.lowStockAlerts} (${lowStockSuggestions.size})") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("stock_low_filter"),
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = {
                    val rows = lowStockSuggestions.map { (m, cur, sug) ->
                        listOf(m.name, m.strength, m.company, cur.toString(), m.minStockQty.toString(), sug.toString())
                    }
                    ReportExporter.exportCsvAndShare(
                        context,
                        "purchase_suggestions.csv",
                        listOf("Medicine", "Strength", "Company", "CurrentStock", "MinStock", "SuggestedOrder"),
                        rows,
                    ).onSuccess { onFeedback(it) }.onFailure { onFeedback(it.localizedMessage ?: "Export failed") }
                },
                enabled = lowStockSuggestions.isNotEmpty(),
                modifier = Modifier.testTag("export_purchase_suggestions"),
            ) {
                Icon(Icons.Outlined.Download, strings.purchaseSuggestions)
            }
        }

        if (stockRows.isEmpty()) {
            EmptyStateView(
                title = if (showLowOnly) (if (strings.isBn) "কোনো লো-স্টক নেই!" else "All Stock Healthy!") else (if (strings.isBn) "কোনো স্টক ডাটা নেই" else "No Inventory Yet"),
                subtitle = if (showLowOnly) (if (strings.isBn) "সব ওষুধ ন্যূনতম স্টকের উপরে আছে।" else "Every medicine is above its minimum alert quantity.") else (if (strings.isBn) "ওষুধ ও ক্রয় এন্ট্রি যোগ করুন।" else "Add medicines and record purchases to track live stock."),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(stockRows, key = { it.first.id }) { (med, valid, expired) ->
                    val isLow = valid < med.minStockQty
                    val suggested = if (isLow) (med.minStockQty * 2 - valid).coerceAtLeast(1) else 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${med.name} ${med.strength}".trim(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                if (med.rackLocation.isNotBlank()) {
                                    com.example.ui.components.RackLocatorBadge(rackLocation = med.rackLocation, isBn = strings.isBn)
                                }
                                Text("${med.company} • Min: ${med.minStockQty}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (valid > 0 && (med.unitsPerStrip > 1 || med.stripsPerBox > 1)) {
                                    Text(
                                        FormatUtils.formatStockBreakdown(valid, med.unitsPerStrip, med.stripsPerBox, strings.isBn),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (isLow) {
                                    Text(
                                        "${strings.purchaseSuggestions}: +$suggested ${med.unit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarning,
                                    )
                                }
                                if (expired > 0) {
                                    Text("Expired stock (blocked): $expired", style = MaterialTheme.typography.labelSmall, color = AlertRed)
                                }
                            }
                            StatusPill(
                                text = "$valid ${strings.pieceUnit}",
                                bg = if (isLow) AlertRedContainer else EmeraldContainer,
                                fg = if (isLow) OnAlertRedContainer else OnEmeraldContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
