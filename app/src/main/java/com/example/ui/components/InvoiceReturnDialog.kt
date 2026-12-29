package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.ReturnDamageEntity
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.SaleItemEntity
import com.example.data.repository.ReturnLineRequest
import com.example.data.repository.computeInvoiceReturnMath
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun InvoiceReturnDialog(
    invoice: SaleInvoiceEntity,
    invoiceItems: List<SaleItemEntity>,
    priorReturns: List<ReturnDamageEntity>,
    strings: AppStrings,
    onConfirmReturn: (requests: List<ReturnLineRequest>, reason: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val priorReturnedByBatch = remember(priorReturns) {
        priorReturns
            .filter { it.type == "SALES_RETURN" && it.invoiceId == invoice.id }
            .groupBy { it.batchId }
            .mapValues { e -> e.value.sumOf { it.quantity } }
    }

    val returnQtyMap = remember(invoice.id) { mutableStateMapOf<String, Int>() }
    val restockMap = remember(invoice.id) {
        mutableStateMapOf<String, Boolean>().apply {
            invoiceItems.forEach { item ->
                this[item.id] = !FormatUtils.isExpired(item.expiryDate)
            }
        }
    }
    var reason by remember(invoice.id) { mutableStateOf("") }

    val quickReasons = remember(strings.isBn) {
        if (strings.isBn) listOf("ভুল ওষুধ", "বেশি কেনা", "প্যাকেট খোলা/নষ্ট", "অন্যান্য")
        else listOf("Wrong medicine", "Extra qty", "Opened/Damaged", "Other")
    }

    val requests = invoiceItems.map { item ->
        ReturnLineRequest(
            saleItemId = item.id,
            quantity = returnQtyMap[item.id] ?: 0,
            restockIfSellable = restockMap[item.id] ?: false,
        )
    }

    val previewMath = computeInvoiceReturnMath(
        invoice = invoice,
        invoiceItems = invoiceItems,
        priorReturnedByBatch = priorReturnedByBatch,
        requests = requests,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBn) "ওষুধ ফেরত ও রিফান্ড" else "Return & Refund",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = "${invoice.invoiceNumber} • ${invoice.customerName.ifBlank { if (strings.isBn) "খুচরা ক্রেতা" else "Walk-in" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${strings.grandTotal}: ${FormatUtils.money(invoice.grandTotal)} • ${strings.paid}: ${FormatUtils.money(invoice.paidAmount)} • ${strings.due}: ${FormatUtils.money(invoice.dueAmount)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, strings.close)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(invoiceItems, key = { it.id }) { item ->
                        val alreadyReturned = priorReturnedByBatch[item.batchId] ?: 0
                        val maxReturnable = (item.quantity - alreadyReturned).coerceAtLeast(0)
                        val selectedQty = returnQtyMap[item.id] ?: 0
                        val expired = FormatUtils.isExpired(item.expiryDate)
                        val restockChecked = !expired && (restockMap[item.id] ?: true)

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selectedQty > 0) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            },
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = item.medicineName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        )
                                        Text(
                                            text = "Batch ${item.batchNumber} • ${FormatUtils.money(item.unitPrice)}/${strings.pieceUnit}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = if (strings.isBn) {
                                                "বিক্রি: ${item.quantity} • আগে ফেরত: $alreadyReturned • ফেরতযোগ্য: $maxReturnable"
                                            } else {
                                                "Sold: ${item.quantity} • Returned: $alreadyReturned • Max: $maxReturnable"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (maxReturnable > 0) MaterialTheme.colorScheme.primary else AlertRed,
                                        )
                                    }
                                    ExpiryBadge(item.expiryDate, strings.isBn)
                                }

                                if (maxReturnable > 0) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    if (selectedQty > 0) returnQtyMap[item.id] = selectedQty - 1
                                                },
                                                enabled = selectedQty > 0,
                                                modifier = Modifier.testTag("return_minus_${item.id}"),
                                            ) {
                                                Icon(Icons.Outlined.RemoveCircleOutline, "Decrease")
                                            }
                                            Text(
                                                text = "$selectedQty",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.padding(horizontal = 8.dp),
                                            )
                                            IconButton(
                                                onClick = {
                                                    if (selectedQty < maxReturnable) returnQtyMap[item.id] = selectedQty + 1
                                                },
                                                enabled = selectedQty < maxReturnable,
                                                modifier = Modifier.testTag("return_plus_${item.id}"),
                                            ) {
                                                Icon(Icons.Outlined.AddCircleOutline, "Increase", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        TextButton(
                                            onClick = {
                                                returnQtyMap[item.id] = if (selectedQty == maxReturnable) 0 else maxReturnable
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(
                                                if (selectedQty == maxReturnable) {
                                                    if (strings.isBn) "বাদ দিন" else "Clear"
                                                } else {
                                                    if (strings.isBn) "সব ($maxReturnable)" else "All ($maxReturnable)"
                                                },
                                            )
                                        }
                                    }

                                    if (selectedQty > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Checkbox(
                                                checked = restockChecked,
                                                enabled = !expired,
                                                onCheckedChange = { restockMap[item.id] = it },
                                            )
                                            Text(
                                                text = if (expired) {
                                                    if (strings.isBn) "মেয়াদোত্তীর্ণ — স্টকে ফিরবে না"
                                                    else "Expired — will NOT restock"
                                                } else {
                                                    if (strings.isBn) "ভালো অবস্থায় আছে — স্টকে ফিরবে"
                                                    else "Sellable condition — restore stock"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (expired) AlertRed else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (strings.isBn) "ফেরতের কারণ" else "Return Reason",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(quickReasons) { r ->
                                    FilterChip(
                                        selected = reason == r,
                                        onClick = { reason = r },
                                        label = { Text(r) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = reason,
                                onValueChange = { reason = it },
                                placeholder = {
                                    Text(if (strings.isBn) "কারণ লিখুন (ঐচ্ছিক)" else "Reason note (optional)")
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("return_reason_input"),
                            )
                        }
                    }
                }

                // Live Refund Summary Box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                if (strings.isBn) "মোট ফেরত মূল্য:" else "Total Return Value:",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                            Text(
                                FormatUtils.money(previewMath.totalRefund),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = OnAmberContainer,
                            )
                        }
                        if (previewMath.dueReduction > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (strings.isBn) "বাকি থেকে কমবে:" else "Due Reduction:",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    "−${FormatUtils.money(previewMath.dueReduction)}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = TealPrimary,
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                if (strings.isBn) "কাস্টমারকে নগদ ফেরত দেবেন:" else "Cash Refund to Customer:",
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                FormatUtils.money(previewMath.cashRefund),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = AlertRed,
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(strings.cancel)
                    }
                    Button(
                        onClick = { onConfirmReturn(requests.filter { it.quantity > 0 }, reason) },
                        enabled = previewMath.lines.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("confirm_return_refund_btn"),
                    ) {
                        Icon(Icons.Outlined.AssignmentReturn, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isBn) "রিফান্ড নিশ্চিত" else "Confirm Return")
                    }
                }
            }
        }
    }
}
