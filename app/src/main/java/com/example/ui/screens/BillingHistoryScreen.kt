package com.example.ui.screens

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
import com.example.data.local.ReturnDamageEntity
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.SaleItemEntity
import com.example.data.repository.ReturnLineRequest
import com.example.ui.components.EmptyStateView
import com.example.ui.components.InvoiceReturnDialog
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingHistoryScreen(
    invoices: List<SaleInvoiceEntity>,
    saleItems: List<SaleItemEntity>,
    returnsList: List<ReturnDamageEntity>,
    isOwner: Boolean,
    strings: AppStrings,
    onViewInvoice: (SaleInvoiceEntity) -> Unit,
    onReturnInvoice: (String, List<ReturnLineRequest>, String, () -> Unit) -> Unit,
    onCancelInvoice: (String, String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var dateRange by remember { mutableStateOf("ALL") } // ALL, TODAY, WEEK, MONTH, CUSTOM
    var customStartMs by remember { mutableStateOf(FormatUtils.startOfDaysAgo(7)) }
    var customEndMs by remember { mutableStateOf(FormatUtils.endOfToday()) }
    var showDateRangePicker by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<SaleInvoiceEntity?>(null) }
    var returnTarget by remember { mutableStateOf<SaleInvoiceEntity?>(null) }

    val (fromMs, toMs) = remember(dateRange, customStartMs, customEndMs) {
        when (dateRange) {
            "TODAY" -> FormatUtils.startOfToday() to FormatUtils.endOfToday()
            "WEEK" -> FormatUtils.startOfDaysAgo(6) to FormatUtils.endOfToday()
            "MONTH" -> FormatUtils.startOfDaysAgo(29) to FormatUtils.endOfToday()
            "CUSTOM" -> customStartMs to customEndMs
            else -> 0L to Long.MAX_VALUE
        }
    }

    val filtered = remember(invoices, search, fromMs, toMs) {
        val q = search.trim().lowercase()
        invoices.filter { inv ->
            val inRange = inv.createdAt in fromMs..toMs
            if (!inRange) return@filter false
            if (q.isEmpty()) true
            else inv.invoiceNumber.lowercase().contains(q) ||
                inv.customerName.lowercase().contains(q) ||
                inv.customerPhone.lowercase().contains(q) ||
                FormatUtils.date(inv.createdAt).lowercase().contains(q)
        }
    }

    val activeFiltered = remember(filtered) { filtered.filter { it.status != "CANCELLED" } }
    val filteredSalesTotal = remember(activeFiltered) { activeFiltered.sumOf { it.grandTotal } }
    val filteredDueTotal = remember(activeFiltered) { activeFiltered.sumOf { it.dueAmount } }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(if (strings.isBn) "ইনভয়েস নং, ক্রেতা, ফোন বা তারিখ..." else "Search invoice #, customer, phone or date...") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(onClick = { search = "" }) {
                        Icon(Icons.Outlined.Clear, contentDescription = strings.cancel)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp).testTag("history_search_input"),
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val options = listOf(
                "ALL" to (if (strings.isBn) "সব" else "All"),
                "TODAY" to (if (strings.isBn) "১ দিন (আজ)" else "1 Day"),
                "WEEK" to (if (strings.isBn) "৭ দিন" else "7 Days"),
                "MONTH" to (if (strings.isBn) "১ মাস" else "1 Month"),
                "CUSTOM" to (if (strings.isBn) "কাস্টম" else "Custom"),
            )
            items(options) { (key, label) ->
                FilterChip(
                    selected = dateRange == key,
                    onClick = {
                        if (key == "CUSTOM") {
                            dateRange = "CUSTOM"
                            showDateRangePicker = true
                        } else {
                            dateRange = key
                        }
                    },
                    leadingIcon = if (key == "CUSTOM") {
                        { Icon(Icons.Outlined.DateRange, null, Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("history_range_$key"),
                )
            }
        }

        // Compact range summary bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = when (dateRange) {
                        "TODAY" -> if (strings.isBn) "আজ: ${FormatUtils.date(fromMs)}" else "Today: ${FormatUtils.date(fromMs)}"
                        "WEEK" -> "${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)}"
                        "MONTH" -> "${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)}"
                        "CUSTOM" -> "${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)}"
                        else -> if (strings.isBn) "সব বিল" else "All Invoices"
                    } + " • ${filtered.size} ${if (strings.isBn) "টি" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (activeFiltered.isNotEmpty()) {
                    Text(
                        text = if (strings.isBn)
                            "মোট: ${FormatUtils.money(filteredSalesTotal)}" + if (filteredDueTotal > 0) " • বাকি: ${FormatUtils.money(filteredDueTotal)}" else ""
                        else
                            "Sales: ${FormatUtils.money(filteredSalesTotal)}" + if (filteredDueTotal > 0) " • Due: ${FormatUtils.money(filteredDueTotal)}" else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (filteredDueTotal > 0) AlertRed else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (dateRange == "CUSTOM") {
                TextButton(
                    onClick = { showDateRangePicker = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (strings.isBn) "তারিখ বদলান" else "Change")
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateView(
                title = if (strings.isBn) "কোনো ইনভয়েস নেই" else "No Invoices Found",
                subtitle = if (strings.isBn) "সম্পন্ন বিক্রিগুলো এখানে স্বয়ংক্রিয়ভাবে সংরক্ষিত হবে।" else "Completed POS invoices appear here for reprinting, PDF download, and WhatsApp sharing.",
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { inv ->
                    val cancelled = inv.status == "CANCELLED"
                    val fullyReturned = inv.status == "RETURNED"
                    val partialReturn = inv.status == "PARTIAL_RETURN"
                    Surface(
                        onClick = { onViewInvoice(inv) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (cancelled) AlertRedContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(inv.invoiceNumber, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                                StatusPill(
                                    text = when {
                                        cancelled -> if (strings.isBn) "বাতিল" else "CANCELLED"
                                        fullyReturned -> if (strings.isBn) "সম্পূর্ণ ফেরত" else "RETURNED"
                                        partialReturn -> if (strings.isBn) "আংশিক ফেরত" else "PARTIAL RETURN"
                                        else -> FormatUtils.paymentMethodLabel(inv.paymentMethod, strings.isBn)
                                    },
                                    bg = when {
                                        cancelled || fullyReturned -> AlertRedContainer
                                        partialReturn || inv.dueAmount > 0 -> AmberContainer
                                        else -> EmeraldContainer
                                    },
                                    fg = when {
                                        cancelled || fullyReturned -> OnAlertRedContainer
                                        partialReturn || inv.dueAmount > 0 -> OnAmberContainer
                                        else -> OnEmeraldContainer
                                    },
                                )
                            }
                            Text(
                                "${FormatUtils.dateTime(inv.createdAt)} • ${inv.customerName.ifBlank { if (strings.isBn) "খুচরা ক্রেতা" else "Walk-in" }} • By ${inv.performedBy}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Total: ${FormatUtils.money(inv.grandTotal)}  •  Paid: ${FormatUtils.money(inv.paidAmount)}" +
                                    if (inv.dueAmount > 0) "  •  Due: ${FormatUtils.money(inv.dueAmount)}" else "",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (inv.dueAmount > 0) AlertRed else MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!cancelled && !fullyReturned) {
                                    OutlinedButton(
                                        onClick = { returnTarget = inv },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("history_return_${inv.id}"),
                                    ) {
                                        Icon(Icons.Outlined.AssignmentReturn, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (strings.isBn) "ফেরত" else "Return")
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { onViewInvoice(inv) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.viewInvoice)
                                }
                                if (isOwner && !cancelled) {
                                    IconButton(onClick = { cancelTarget = inv }) {
                                        Icon(Icons.Outlined.Undo, "Reverse invoice", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    returnTarget?.let { inv ->
        val itemsForInv = remember(inv.id, saleItems) { saleItems.filter { it.invoiceId == inv.id } }
        InvoiceReturnDialog(
            invoice = inv,
            invoiceItems = itemsForInv,
            priorReturns = returnsList,
            strings = strings,
            onConfirmReturn = { reqs, reason ->
                onReturnInvoice(inv.id, reqs, reason) { returnTarget = null }
            },
            onDismiss = { returnTarget = null },
        )
    }

    cancelTarget?.let { inv ->
        var reason by remember(inv.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Reverse ${inv.invoiceNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (strings.isBn)
                            "আর্থিক লেনদেন স্থায়ীভাবে মুছে ফেলা হয় না। এই বিলটি CANCELLED হিসেবে চিহ্নিত হবে এবং মেয়াদ থাকা ওষুধ স্টকে ফিরে যাবে।"
                        else
                            "Completed financial transactions are never permanently deleted. This marks the invoice CANCELLED and restores unexpired stock.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Cancellation Reason") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = { onCancelInvoice(inv.id, reason.ifBlank { "Owner reversal" }); cancelTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Confirm Reversal") }
            },
            dismissButton = { TextButton(onClick = { cancelTarget = null }) { Text(strings.cancel) } },
        )
    }

    if (showDateRangePicker) {
        val dateRangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = customStartMs,
            initialSelectedEndDateMillis = customEndMs,
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangePicker = false },
            confirmButton = {
                Button(
                    onClick = {
                        val s = dateRangeState.selectedStartDateMillis
                        val e = dateRangeState.selectedEndDateMillis ?: s
                        if (s != null && e != null) {
                            customStartMs = FormatUtils.utcDateToLocalBoundary(minOf(s, e), endOfDay = false)
                            customEndMs = FormatUtils.utcDateToLocalBoundary(maxOf(s, e), endOfDay = true)
                            dateRange = "CUSTOM"
                        }
                        showDateRangePicker = false
                    },
                    enabled = dateRangeState.selectedStartDateMillis != null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("history_confirm_date_range_btn"),
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDateRangePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(strings.cancel)
                }
            },
        ) {
            DateRangePicker(
                state = dateRangeState,
                title = {
                    Text(
                        text = if (strings.isBn) "বিলের তারিখ নির্বাচন করুন" else "Select Invoice Date Range",
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    )
                },
                modifier = Modifier.heightIn(max = 500.dp),
            )
        }
    }
}
