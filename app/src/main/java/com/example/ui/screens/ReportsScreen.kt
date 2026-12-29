package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.DeadStockAndTopSalesSection
import com.example.ui.components.KpiCard
import com.example.ui.components.SectionHeader
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils
import com.example.util.FullReportPayload
import com.example.util.ReportExporter
import com.example.util.ReportSectionData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    invoices: List<SaleInvoiceEntity>,
    saleItems: List<SaleItemEntity>,
    purchases: List<PurchaseEntity>,
    customers: List<CustomerEntity>,
    suppliers: List<SupplierEntity>,
    expenses: List<ExpenseEntity>,
    returnsList: List<ReturnDamageEntity>,
    isOwner: Boolean,
    pharmacyName: String = "",
    strings: AppStrings,
    onAddExpense: (String, String, Double, String, () -> Unit) -> Unit,
    onRecordReturn: (String, String?, String, String, Int, String, Boolean, () -> Unit) -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) } // 0=P&L Report, 1=Top Selling & Dead Stock
    var range by remember { mutableStateOf("TODAY") } // TODAY, WEEK, MONTH, CUSTOM, ALL
    var customStartMs by remember { mutableStateOf(FormatUtils.startOfDaysAgo(7)) }
    var customEndMs by remember { mutableStateOf(FormatUtils.endOfToday()) }
    var showDateRangePicker by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showReturnDialog by remember { mutableStateOf(false) }

    val (fromMs, toMs) = remember(range, customStartMs, customEndMs) {
        when (range) {
            "TODAY" -> FormatUtils.startOfToday() to FormatUtils.endOfToday()
            "WEEK" -> FormatUtils.startOfDaysAgo(6) to FormatUtils.endOfToday()
            "MONTH" -> FormatUtils.startOfDaysAgo(29) to FormatUtils.endOfToday()
            "CUSTOM" -> customStartMs to customEndMs
            else -> 0L to Long.MAX_VALUE
        }
    }

    val periodLabel = remember(range, fromMs, toMs, strings.isBn) {
        when (range) {
            "TODAY" -> if (strings.isBn) "আজ (${FormatUtils.date(fromMs)})" else "Today (${FormatUtils.date(fromMs)})"
            "WEEK" -> if (strings.isBn) "গত ৭ দিন (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})" else "Last 7 Days (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})"
            "MONTH" -> if (strings.isBn) "গত ১ মাস (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})" else "Last 1 Month (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})"
            "CUSTOM" -> if (strings.isBn) "কাস্টম (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})" else "Custom (${FormatUtils.date(fromMs)} - ${FormatUtils.date(toMs)})"
            else -> if (strings.isBn) "সব সময়ের রিপোর্ট (All Time)" else "All Time Report"
        }
    }

    val filteredInvoices = remember(invoices, fromMs, toMs) {
        invoices.filter { it.status != "CANCELLED" && it.createdAt in fromMs..toMs }
    }
    val filteredInvoiceIds = remember(filteredInvoices) { filteredInvoices.map { it.id }.toSet() }
    val filteredItems = remember(saleItems, filteredInvoiceIds) {
        saleItems.filter { it.invoiceId in filteredInvoiceIds }
    }
    val filteredPurchases = remember(purchases, fromMs, toMs) { purchases.filter { it.purchaseDate in fromMs..toMs } }
    val filteredExpenses = remember(expenses, fromMs, toMs) { expenses.filter { it.date in fromMs..toMs } }
    val filteredReturns = remember(returnsList, fromMs, toMs) { returnsList.filter { it.createdAt in fromMs..toMs } }

    val (totalSales, totalDiscounts, totalCostOfGoods, grossProfit) = remember(filteredInvoices) {
        val sales = filteredInvoices.sumOf { it.grandTotal }
        val disc = filteredInvoices.sumOf { it.discountAmount }
        val cogs = filteredInvoices.sumOf { it.totalCostOfGoods }
        listOf(sales, disc, cogs, sales - cogs)
    }
    val totalPurchases = remember(filteredPurchases) { filteredPurchases.sumOf { it.totalCost } }
    val totalExpenses = remember(filteredExpenses) { filteredExpenses.sumOf { it.amount } }
    val totalWastage = remember(filteredReturns) {
        filteredReturns.filter { it.type in listOf("DAMAGED", "EXPIRED_WRITEOFF") }.sumOf { it.totalValue }
    }
    val estimatedNetProfit = grossProfit - totalExpenses - totalWastage

    val medWise = remember(filteredItems) {
        filteredItems.groupBy { it.medicineName }
            .map { (name, list) -> Triple(name, list.sumOf { it.quantity }, list.sumOf { it.lineProfit }) }
            .sortedByDescending { it.third }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(if (strings.isBn) "লাভ-ক্ষতি ও বিক্রি" else "Profit & Sales") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("reports_tab_pnl"),
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(if (strings.isBn) "টপ সেল ও ডেড স্টক" else "Top & Dead Stock") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("reports_tab_analytics"),
            )
        }

        if (selectedTab == 1) {
            DeadStockAndTopSalesSection(
                medicines = medicines,
                batches = batches,
                invoices = invoices,
                saleItems = saleItems,
                strings = strings,
                onFeedback = onFeedback,
            )
        } else {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf(
                        "TODAY" to (if (strings.isBn) "১ দিন (আজ)" else "1 Day"),
                        "WEEK" to (if (strings.isBn) "৭ দিন" else "7 Days"),
                        "MONTH" to (if (strings.isBn) "১ মাস" else "1 Month"),
                        "CUSTOM" to (if (strings.isBn) "কাস্টম" else "Custom"),
                        "ALL" to (if (strings.isBn) "সব" else "All"),
                    )
                    items(options) { (k, label) ->
                        FilterChip(
                            selected = range == k,
                            onClick = {
                                if (k == "CUSTOM") {
                                    range = "CUSTOM"
                                    showDateRangePicker = true
                                } else {
                                    range = k
                                }
                            },
                            leadingIcon = if (k == "CUSTOM") {
                                { Icon(Icons.Outlined.DateRange, null, Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("report_range_$k"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = periodLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (range == "CUSTOM") {
                        TextButton(
                            onClick = { showDateRangePicker = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (strings.isBn) "তারিখ বদলান" else "Change Dates")
                        }
                    }
                }
            }
        }

        if (!isOwner) {
            item {
                Surface(color = AmberContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (strings.isBn) "পূর্ণাঙ্গ লাভ-ক্ষতি রিপোর্ট দেখতে মালিক মোডে স্যুইচ করুন।" else "Switch to Owner Mode to view confidential profit & loss details.",
                        color = OnAmberContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(strings.grossProfit, FormatUtils.money(grossProfit), "Sales − Batch COGS", Icons.Outlined.TrendingUp, EmeraldSuccess, modifier = Modifier.weight(1f))
                    KpiCard(strings.netProfit, FormatUtils.money(estimatedNetProfit), "Gross − Expense − Loss", Icons.Outlined.AccountBalance, if (estimatedNetProfit >= 0) TealPrimary else AlertRed, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Sales Revenue", FormatUtils.money(totalSales), "Discount: ${FormatUtils.money(totalDiscounts)}", Icons.Outlined.PointOfSale, TealPrimary, modifier = Modifier.weight(1f))
                    KpiCard("Purchases", FormatUtils.money(totalPurchases), "${filteredPurchases.size} orders", Icons.Outlined.ShoppingCart, BankBlue, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(strings.expenses, FormatUtils.money(totalExpenses), "${filteredExpenses.size} entries", Icons.Outlined.MoneyOff, AmberWarning, modifier = Modifier.weight(1f))
                    KpiCard("Returns & Loss", FormatUtils.money(totalWastage), "${filteredReturns.size} entries", Icons.Outlined.ReportProblem, AlertRed, modifier = Modifier.weight(1f))
                }
            }
            item {
                val buildReportPayload: () -> FullReportPayload = {
                    val fileSuffix = when (range) {
                        "CUSTOM" -> "${FormatUtils.isoDate(fromMs)}_to_${FormatUtils.isoDate(toMs)}"
                        else -> "${range.lowercase()}_${FormatUtils.isoDate(System.currentTimeMillis())}"
                    }
                    val totalCollected = filteredInvoices.sumOf { it.paidAmount }
                    val periodDue = filteredInvoices.sumOf { it.dueAmount }
                    val totalCustDue = customers.sumOf { it.outstandingDue }
                    val totalSuppDue = suppliers.sumOf { it.outstandingDue }
                    FullReportPayload(
                        filenameBase = "pharmacy_report_$fileSuffix",
                        title = pharmacyName.ifBlank { strings.appName },
                        subtitle = periodLabel,
                        generatedLabel = if (strings.isBn)
                            "তৈরির সময়: ${FormatUtils.dateTime(System.currentTimeMillis())} • ${filteredInvoices.size} টি বিল"
                        else
                            "Generated: ${FormatUtils.dateTime(System.currentTimeMillis())} • ${filteredInvoices.size} invoices",
                        summaryCards = listOf(
                            (if (strings.isBn) "মোট বিক্রি" else "Total Sales") to FormatUtils.money(totalSales),
                            (if (strings.isBn) "নগদ/অনলাইন জমা" else "Cash/Online Paid") to FormatUtils.money(totalCollected),
                            (if (strings.isBn) "এই সময়ের বাকি" else "Period Due") to FormatUtils.money(periodDue),
                            (if (strings.isBn) "ছাড় (Discount)" else "Discounts") to FormatUtils.money(totalDiscounts),
                            (if (strings.isBn) "মোট লাভ (Gross)" else "Gross Profit") to FormatUtils.money(grossProfit),
                            (if (strings.isBn) "নিট লাভ (Net)" else "Net Profit") to FormatUtils.money(estimatedNetProfit),
                            (if (strings.isBn) "মোট ক্রয়" else "Purchases") to FormatUtils.money(totalPurchases),
                            (if (strings.isBn) "খরচ + ক্ষতি" else "Expense + Loss") to FormatUtils.money(totalExpenses + totalWastage),
                            (if (strings.isBn) "মোট কাস্টমার বাকি" else "Customer Dues") to FormatUtils.money(totalCustDue),
                            (if (strings.isBn) "মোট সাপ্লায়ার বাকি" else "Supplier Dues") to FormatUtils.money(totalSuppDue),
                        ),
                        sections = listOf(
                            ReportSectionData(
                                title = if (strings.isBn) "ওষুধভিত্তিক বিক্রি ও লাভ" else "Medicine-wise Sales & Profit",
                                rows = medWise.take(25).map { (n, q, p) ->
                                    "$n (Qty: $q)" to FormatUtils.money(p)
                                },
                            ),
                            ReportSectionData(
                                title = if (strings.isBn) "খরচের হিসাব" else "Expenses Breakdown",
                                rows = filteredExpenses.take(20).map { e ->
                                    "${e.title} (${FormatUtils.date(e.date)})" to FormatUtils.money(e.amount)
                                },
                            ),
                            ReportSectionData(
                                title = if (strings.isBn) "রিটার্ন ও নষ্ট ওষুধ" else "Returns & Wastage",
                                rows = filteredReturns.take(20).map { r ->
                                    "${r.type}: ${r.medicineName} (${r.quantity})" to FormatUtils.money(r.totalValue)
                                },
                            ),
                        ),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                ReportExporter.exportFullReportPng(context, buildReportPayload())
                                    .onSuccess { onFeedback(it) }
                                    .onFailure { onFeedback(it.localizedMessage ?: "PNG export failed") }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_png_btn"),
                        ) {
                            Icon(Icons.Outlined.Image, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (strings.isBn) "PNG ছবি" else "Save PNG")
                        }
                        Button(
                            onClick = {
                                ReportExporter.exportFullReportPdf(context, buildReportPayload())
                                    .onSuccess { onFeedback(it) }
                                    .onFailure { onFeedback(it.localizedMessage ?: "PDF failed") }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_pdf_btn"),
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.exportPdf)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val rows = medWise.map { listOf(it.first, it.second.toString(), String.format(java.util.Locale.ENGLISH, "%.2f", it.third)) }
                            val suffix = if (range == "CUSTOM") "${FormatUtils.isoDate(fromMs)}_to_${FormatUtils.isoDate(toMs)}" else range.lowercase()
                            ReportExporter.exportCsvAndShare(context, "profit_report_$suffix.csv", listOf("Medicine", "QtySold", "GrossProfitBDT"), rows)
                                .onSuccess { onFeedback(it) }
                                .onFailure { onFeedback(it.localizedMessage ?: "Export failed") }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_csv_btn"),
                    ) {
                        Icon(Icons.Outlined.TableChart, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.exportCsv)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showExpenseDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("add_expense_btn")) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.expenses)
                    }
                    FilledTonalButton(onClick = { showReturnDialog = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("add_return_btn")) {
                        Icon(Icons.Outlined.AssignmentReturn, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.returnsAndDamage)
                    }
                }
            }

            item { SectionHeader(title = if (strings.isBn) "ওষুধভিত্তিক লাভ" else "Medicine-wise Sales & Profit") }
            if (medWise.isEmpty()) {
                item { Text(if (strings.isBn) "এই সময়ে কোনো বিক্রি নেই।" else "No sales recorded in this period.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items(medWise, key = { it.first }) { (name, qty, profit) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(name, fontWeight = FontWeight.SemiBold)
                                Text("Sold Qty: $qty", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(FormatUtils.money(profit), fontWeight = FontWeight.Bold, color = EmeraldSuccess)
                        }
                    }
                }
            }

            if (filteredReturns.isNotEmpty()) {
                item { SectionHeader(title = strings.returnsAndDamage) }
                items(filteredReturns, key = { it.id }) { r ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${r.type}: ${r.medicineName} (${r.quantity})", fontWeight = FontWeight.SemiBold)
                            Text("Batch ${r.batchNumber} • Restocked: ${if (r.restocked) "Yes" else "No"} • ${FormatUtils.money(r.totalValue)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (r.reason.isNotBlank()) Text("Reason: ${r.reason}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
        }
    }

    if (showExpenseDialog) {
        var title by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Rent / Bill") }
        var amount by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExpenseDialog = false },
            title = { Text(if (strings.isBn) "দোকান খরচ যোগ করুন" else "Add Operating Expense") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Expense Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amount, onValueChange = { amount = FormatUtils.sanitizeDecimalInput(it) }, label = { Text("Amount (৳) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onAddExpense(title, category, amount.toDoubleOrNull() ?: 0.0, note) { showExpenseDialog = false } }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showExpenseDialog = false }) { Text(strings.cancel) } },
        )
    }

    if (showReturnDialog) {
        var type by remember { mutableStateOf("DAMAGED") }
        var selectedBatch by remember { mutableStateOf<BatchEntity?>(null) }
        var invoiceNo by remember { mutableStateOf("") }
        var qty by remember { mutableStateOf("1") }
        var reason by remember { mutableStateOf("") }
        var restock by remember { mutableStateOf(false) }
        var batchMenu by remember { mutableStateOf(false) }
        val medMap = remember(medicines) { medicines.associateBy { it.id } }

        AlertDialog(
            onDismissRequest = { showReturnDialog = false },
            title = { Text(strings.returnsAndDamage) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("SALES_RETURN", "DAMAGED", "EXPIRED_WRITEOFF", "SUPPLIER_RETURN")) { t ->
                            FilterChip(selected = type == t, onClick = { type = t; if (t != "SALES_RETURN") restock = false }, label = { Text(t.replace("_", " ")) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { batchMenu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(selectedBatch?.let { "${medMap[it.medicineId]?.name} (B:${it.batchNumber}, Qty:${it.qtyRemaining})" } ?: "Select Batch *")
                        }
                        DropdownMenu(expanded = batchMenu, onDismissRequest = { batchMenu = false }) {
                            val selectable = batches.filter { type == "SALES_RETURN" || it.qtyRemaining > 0 }
                            if (selectable.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(if (strings.isBn) "কোনো স্টক ব্যাচ নেই" else "No batches with stock") },
                                    onClick = { batchMenu = false },
                                    enabled = false,
                                )
                            } else {
                                selectable.forEach { b ->
                                    DropdownMenuItem(
                                        text = { Text("${medMap[b.medicineId]?.name} • B:${b.batchNumber} (Qty:${b.qtyRemaining})") },
                                        onClick = { selectedBatch = b; batchMenu = false },
                                    )
                                }
                            }
                        }
                    }
                    if (type == "SALES_RETURN") {
                        OutlinedTextField(value = invoiceNo, onValueChange = { invoiceNo = it }, label = { Text("Original Invoice #") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = restock, onCheckedChange = { restock = it })
                            Text("Unexpired & safe to return to sellable stock", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = { Text("Quantity *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val b = selectedBatch ?: run { onFeedback("Select a batch."); return@Button }
                    onRecordReturn(type, invoiceNo.takeIf { it.isNotBlank() }, b.medicineId, b.id, qty.toIntOrNull() ?: 0, reason, restock) {
                        showReturnDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showReturnDialog = false }) { Text(strings.cancel) } },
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
                            val startLocal = FormatUtils.utcDateToLocalBoundary(minOf(s, e), endOfDay = false)
                            val endLocal = FormatUtils.utcDateToLocalBoundary(maxOf(s, e), endOfDay = true)
                            customStartMs = startLocal
                            customEndMs = endLocal
                            range = "CUSTOM"
                        }
                        showDateRangePicker = false
                    },
                    enabled = dateRangeState.selectedStartDateMillis != null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("report_confirm_date_range_btn"),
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
                        text = if (strings.isBn) "রিপোর্টের তারিখ নির্বাচন করুন" else "Select Report Date Range",
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    )
                },
                modifier = Modifier.heightIn(max = 500.dp),
            )
        }
    }
}
