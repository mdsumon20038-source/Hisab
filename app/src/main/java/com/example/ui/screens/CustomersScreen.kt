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
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.SaleInvoiceEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun CustomersScreen(
    customers: List<CustomerEntity>,
    payments: List<CustomerPaymentEntity>,
    invoices: List<SaleInvoiceEntity>,
    strings: AppStrings,
    onAddCustomer: (String, String, String, () -> Unit) -> Unit,
    onRecordPayment: (String, Double, String, String, () -> Unit) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var paymentCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var historyCustomer by remember { mutableStateOf<CustomerEntity?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AmberContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            ) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.customerDues, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    val totalDue = remember(customers) { customers.sumOf { it.outstandingDue } }
                    Text(
                        FormatUtils.money(totalDue),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = OnAmberContainer,
                    )
                }
            }

            if (customers.isEmpty()) {
                EmptyStateView(
                    title = if (strings.isBn) "কোনো ক্রেতা নেই" else "No Customers Yet",
                    subtitle = if (strings.isBn) "নিয়মিত ক্রেতা ও বাকি হিসাব সংরক্ষণের জন্য ক্রেতা যোগ করুন।" else "Add customers to track credit sales and payment history.",
                    actionLabel = if (strings.isBn) "ক্রেতা যোগ করুন" else "Add Customer",
                    onAction = { showAddDialog = true },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(customers, key = { it.id }) { cust ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f)) {
                                        Text(cust.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        if (cust.phone.isNotBlank()) Text(cust.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    StatusPill(
                                        text = "${strings.due}: ${FormatUtils.money(cust.outstandingDue)}",
                                        bg = if (cust.outstandingDue > 0) AlertRedContainer else EmeraldContainer,
                                        fg = if (cust.outstandingDue > 0) OnAlertRedContainer else OnEmeraldContainer,
                                    )
                                }
                                Text(
                                    "Total Bought: ${FormatUtils.money(cust.totalPurchases)} • Paid: ${FormatUtils.money(cust.totalPayments)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { paymentCustomer = cust },
                                        enabled = cust.outstandingDue > 0,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.Payments, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (strings.isBn) "বাকি আদায়" else "Collect Due")
                                    }
                                    OutlinedButton(
                                        onClick = { historyCustomer = cust },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text(if (strings.isBn) "লেনদেন" else "History") }
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(Icons.Outlined.PersonAdd, null) },
            text = { Text(if (strings.isBn) "ক্রেতা যোগ" else "Add Customer") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_customer_fab"),
        )
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (strings.isBn) "নতুন ক্রেতা" else "Add Customer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onAddCustomer(name, phone, address) { showAddDialog = false } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) } },
        )
    }

    paymentCustomer?.let { cust ->
        var amount by remember(cust.id) { mutableStateOf(cust.outstandingDue.toString()) }
        var method by remember(cust.id) { mutableStateOf("CASH") }
        var note by remember(cust.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paymentCustomer = null },
            title = { Text("${if (strings.isBn) "বাকি আদায়" else "Collect Payment"}: ${cust.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Current Due: ${FormatUtils.money(cust.outstandingDue)}", fontWeight = FontWeight.Bold, color = AlertRed)
                    OutlinedTextField(value = amount, onValueChange = { amount = FormatUtils.sanitizeDecimalInput(it) }, label = { Text("Amount (৳)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("CASH", "BKASH", "NAGAD").forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amount.toDoubleOrNull() ?: 0.0
                        onRecordPayment(cust.id, amt, method, note) { paymentCustomer = null }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { paymentCustomer = null }) { Text(strings.cancel) } },
        )
    }

    historyCustomer?.let { cust ->
        val custPayments = remember(cust.id, payments) { payments.filter { it.customerId == cust.id } }
        val custInvoices = remember(cust.id, invoices) { invoices.filter { it.customerId == cust.id } }
        AlertDialog(
            onDismissRequest = { historyCustomer = null },
            title = { Text("${cust.name} — History") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Invoices (${custInvoices.size})", fontWeight = FontWeight.Bold)
                    custInvoices.take(5).forEach { inv ->
                        Text("${inv.invoiceNumber}: ${FormatUtils.money(inv.grandTotal)} (Due ${FormatUtils.money(inv.dueAmount)})", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Payments (${custPayments.size})", fontWeight = FontWeight.Bold)
                    custPayments.take(8).forEach { pay ->
                        Text("${FormatUtils.date(pay.createdAt)} • ${FormatUtils.money(pay.amount)} (${pay.paymentMethod})", style = MaterialTheme.typography.bodySmall, color = EmeraldSuccess)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyCustomer = null }) { Text(strings.close) } },
        )
    }
}
