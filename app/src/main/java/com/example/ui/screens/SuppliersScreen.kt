package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.PurchaseEntity
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierPaymentEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun SuppliersScreen(
    suppliers: List<SupplierEntity>,
    purchases: List<PurchaseEntity>,
    payments: List<SupplierPaymentEntity>,
    strings: AppStrings,
    onAddSupplier: (String, String, String, () -> Unit) -> Unit,
    onRecordPayment: (String, Double, String, String, () -> Unit) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var paymentSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var historySupplier by remember { mutableStateOf<SupplierEntity?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            ) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.supplierDues, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    val totalDue = remember(suppliers) { suppliers.sumOf { it.outstandingDue } }
                    Text(
                        FormatUtils.money(totalDue),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TealPrimary,
                    )
                }
            }

            if (suppliers.isEmpty()) {
                EmptyStateView(
                    title = if (strings.isBn) "কোনো সরবরাহকারী নেই" else "No Suppliers Yet",
                    subtitle = if (strings.isBn) "ওষুধ কোম্পানি ও ডিস্ট্রিবিউটরের হিসাব রাখতে সরবরাহকারী যোগ করুন।" else "Add suppliers or pharmaceutical companies to track purchase balances.",
                    actionLabel = if (strings.isBn) "সরবরাহকারী যোগ" else "Add Supplier",
                    onAction = { showAddDialog = true },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(suppliers, key = { it.id }) { sup ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(sup.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        if (sup.phone.isNotBlank()) Text(sup.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StatusPill(
                                        text = "${strings.due}: ${FormatUtils.money(sup.outstandingDue)}",
                                        bg = if (sup.outstandingDue > 0) AmberContainer else EmeraldContainer,
                                        fg = if (sup.outstandingDue > 0) OnAmberContainer else OnEmeraldContainer,
                                    )
                                }
                                Text(
                                    "Total Purchased: ${FormatUtils.money(sup.totalPurchases)} • Paid: ${FormatUtils.money(sup.totalPaid)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { paymentSupplier = sup },
                                        enabled = sup.outstandingDue > 0,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(if (strings.isBn) "পেমেন্ট করুন" else "Pay Supplier")
                                    }
                                    OutlinedButton(
                                        onClick = { historySupplier = sup },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text(if (strings.isBn) "হিসাব" else "History") }
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(Icons.Outlined.AddBusiness, null) },
            text = { Text(if (strings.isBn) "সরবরাহকারী যোগ" else "Add Supplier") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_supplier_fab"),
        )
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (strings.isBn) "নতুন সরবরাহকারী" else "Add Supplier") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Company Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onAddSupplier(name, phone, address) { showAddDialog = false } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) } },
        )
    }

    paymentSupplier?.let { sup ->
        var amount by remember(sup.id) { mutableStateOf(sup.outstandingDue.toString()) }
        var method by remember(sup.id) { mutableStateOf("CASH") }
        var note by remember(sup.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paymentSupplier = null },
            title = { Text("Pay ${sup.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Outstanding: ${FormatUtils.money(sup.outstandingDue)}", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = amount, onValueChange = { amount = FormatUtils.sanitizeDecimalInput(it) }, label = { Text("Amount (৳)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("CASH", "BANK", "BKASH").forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Reference / Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onRecordPayment(sup.id, amount.toDoubleOrNull() ?: 0.0, method, note) { paymentSupplier = null } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { paymentSupplier = null }) { Text(strings.cancel) } },
        )
    }

    historySupplier?.let { sup ->
        val supPurchases = remember(sup.id, purchases) { purchases.filter { it.supplierId == sup.id } }
        val supPayments = remember(sup.id, payments) { payments.filter { it.supplierId == sup.id } }
        AlertDialog(
            onDismissRequest = { historySupplier = null },
            title = { Text("${sup.name} — History") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Purchases (${supPurchases.size})", fontWeight = FontWeight.Bold)
                    supPurchases.take(5).forEach { p ->
                        Text("${p.invoiceNumber}: ${p.medicineName} (${p.quantity}) • ${FormatUtils.money(p.totalCost)}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Payments (${supPayments.size})", fontWeight = FontWeight.Bold)
                    supPayments.take(8).forEach { pay ->
                        Text("${FormatUtils.date(pay.createdAt)} • ${FormatUtils.money(pay.amount)} (${pay.paymentMethod})", style = MaterialTheme.typography.bodySmall, color = EmeraldSuccess)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historySupplier = null }) { Text(strings.close) } },
        )
    }
}
