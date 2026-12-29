package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.BatchEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineEntity
import com.example.data.repository.CartItemDraft
import com.example.ui.components.CheckoutBillingDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.RackLocatorBadge
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun PosSaleScreen(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    customers: List<CustomerEntity>,
    cart: List<CartItemDraft>,
    heldBillsCount: Int,
    autoNextSale: Boolean,
    strings: AppStrings,
    onToggleAutoNextSale: (Boolean) -> Unit,
    onOpenHeldBills: () -> Unit,
    onQuickHoldBill: () -> Unit,
    onSaveDraftNow: () -> Unit = onQuickHoldBill,
    onAddMedicineFefo: (MedicineEntity, Int) -> Unit,
    onAddSpecificBatch: (MedicineEntity, BatchEntity, Int) -> Unit,
    onUpdateCartQty: (String, Int) -> Unit,
    onUpdateLineDiscount: (String, Double) -> Unit,
    onRemoveCartItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onBarcodeEnter: (String, (String) -> Unit) -> Unit,
    onOpenBarcodeScan: () -> Unit,
    onOpenOcrScan: () -> Unit,
    onOpenPrescriptionScan: () -> Unit,
    onCompleteSale: (
        discount: Double,
        paymentMethod: String,
        paidAmount: Double,
        customerId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
    ) -> Unit,
    onGoToMedicines: (String) -> Unit,
    onFeedback: (String) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("CASH") }
    var invoiceDiscountText by remember { mutableStateOf("") }
    var paidAmountText by remember { mutableStateOf("") }
    var bakiAmountText by remember { mutableStateOf("") }
    var expandCustomerDueSection by remember { mutableStateOf(false) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var customerNameInput by remember { mutableStateOf("") }
    var customerPhoneInput by remember { mutableStateOf("") }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var batchPickerMed by remember { mutableStateOf<MedicineEntity?>(null) }
    var unknownBarcodeDialog by remember { mutableStateOf<String?>(null) }
    var showCheckoutSheet by remember { mutableStateOf(false) }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) searchQuery = spoken
        }
    }

    val purchasedMedIds = remember(batches) {
        batches.mapTo(HashSet()) { it.medicineId }
    }
    val purchasedMedicines = remember(medicines, purchasedMedIds) {
        medicines.filter { it.id in purchasedMedIds }
    }

    val filteredMedicines = remember(purchasedMedicines, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) purchasedMedicines
        else purchasedMedicines.filter {
            it.name.lowercase().contains(q) ||
                it.genericName.lowercase().contains(q) ||
                it.company.lowercase().contains(q) ||
                it.barcode.lowercase().contains(q) ||
                it.strength.lowercase().contains(q) ||
                it.rackLocation.lowercase().contains(q)
        }
    }

    val todayStart = remember { FormatUtils.startOfToday() }
    val batchSummary = remember(batches, todayStart) {
        val valid = HashMap<String, Int>()
        val expired = HashMap<String, Int>()
        val fefoExpiry = HashMap<String, Long>()
        val fefoPrice = HashMap<String, Double>()
        for (b in batches) {
            if (b.qtyRemaining <= 0) continue
            if (FormatUtils.isExpiredAt(b.expiryDate, todayStart)) {
                expired[b.medicineId] = (expired[b.medicineId] ?: 0) + b.qtyRemaining
            } else {
                valid[b.medicineId] = (valid[b.medicineId] ?: 0) + b.qtyRemaining
                val prevExp = fefoExpiry[b.medicineId]
                if (prevExp == null || b.expiryDate < prevExp) {
                    fefoExpiry[b.medicineId] = b.expiryDate
                    fefoPrice[b.medicineId] = b.sellingPrice
                }
            }
        }
        Triple(valid, expired, fefoPrice)
    }
    val validStockByMed = batchSummary.first
    val expiredStockByMed = batchSummary.second
    val fefoPriceByMed = batchSummary.third
    val medById = remember(medicines) {
        medicines.associateBy { it.id }
    }
    val inCartCountByMed = remember(cart) {
        cart.groupBy { it.medicineId }.mapValues { e -> e.value.sumOf { it.quantity } }
    }

    LaunchedEffect(cart.isEmpty()) {
        if (cart.isEmpty() && showCheckoutSheet) {
            showCheckoutSheet = false
        }
    }

    val subtotal = remember(cart) { cart.sumOf { it.lineTotal } }
    val invoiceDiscount = invoiceDiscountText.toDoubleOrNull()?.coerceIn(0.0, subtotal) ?: 0.0
    val grandTotal = (subtotal - invoiceDiscount).coerceAtLeast(0.0)
    val typedBaki = bakiAmountText.toDoubleOrNull()?.coerceIn(0.0, grandTotal)
    val dueAmount = when {
        typedBaki != null && bakiAmountText.isNotBlank() -> typedBaki
        paymentMethod == "DUE" -> grandTotal
        paymentMethod == "PARTIAL" -> {
            val paid = paidAmountText.toDoubleOrNull()?.coerceIn(0.0, grandTotal) ?: 0.0
            (grandTotal - paid).coerceAtLeast(0.0)
        }
        else -> 0.0
    }
    val effectivePaid = (grandTotal - dueAmount).coerceAtLeast(0.0)
    val effectivePaymentMethod = when {
        dueAmount >= grandTotal && grandTotal > 0.0 -> "DUE"
        dueAmount > 0.009 -> "PARTIAL"
        paymentMethod in listOf("DUE", "PARTIAL") -> "CASH"
        else -> paymentMethod
    }

    val matchingCustomers = remember(customerPhoneInput, customerNameInput, customers) {
        val phoneQ = customerPhoneInput.filter { it.isDigit() }
        val nameQ = customerNameInput.trim().lowercase()
        if (phoneQ.length < 3 && nameQ.length < 2) emptyList()
        else customers.filter { c ->
            (phoneQ.length >= 3 && c.phone.filter { it.isDigit() }.contains(phoneQ)) ||
                (nameQ.length >= 2 && c.name.lowercase().contains(nameQ))
        }.take(3)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search Bar + Voice + OCR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchHint, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Clear, strings.cancel)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (searchQuery.all { it.isDigit() } && searchQuery.length >= 4) {
                            onBarcodeEnter(searchQuery) { unknown -> unknownBarcodeDialog = unknown }
                            searchQuery = ""
                        }
                    }),
                    modifier = Modifier.weight(1f).testTag("pos_search_input"),
                )
                IconButton(
                    onClick = {
                        try {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, if (strings.isBn) "ওষুধের নাম বলুন (যেমন: Napa 500)" else "Say medicine name (e.g., Napa 500)")
                            }
                            voiceLauncher.launch(intent)
                        } catch (_: Exception) {
                            onFeedback("Voice search is unavailable on this device.")
                        }
                    },
                    modifier = Modifier.testTag("pos_voice_search_btn"),
                ) {
                    Icon(Icons.Outlined.Mic, contentDescription = strings.voiceSearch, tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onOpenBarcodeScan, modifier = Modifier.testTag("pos_live_barcode_btn")) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = strings.liveScanBarcode, tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onOpenOcrScan, modifier = Modifier.testTag("pos_ocr_btn")) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = strings.scanStrip, tint = MaterialTheme.colorScheme.secondary)
                }
            }
            LazyRow(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    StatusPill(
                        text = strings.fefoBadge,
                        bg = MaterialTheme.colorScheme.primaryContainer,
                        fg = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                item {
                    FilterChip(
                        selected = autoNextSale,
                        onClick = { onToggleAutoNextSale(!autoNextSale) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(strings.autoNextSale) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("pos_auto_next_sale_toggle"),
                    )
                }
                item {
                    AssistChip(
                        onClick = onOpenPrescriptionScan,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.MedicalInformation,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        label = { Text(if (strings.isBn) "প্রেসক্রিপশন" else "Rx Scan") },
                        modifier = Modifier.heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight).testTag("pos_prescription_scan_chip"),
                    )
                }
                item {
                    AssistChip(
                        onClick = onOpenHeldBills,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.PauseCircleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (heldBillsCount > 0) AmberBright else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        label = {
                            Text(
                                text = if (strings.isBn) {
                                    if (heldBillsCount > 0) "ড্রাফট ($heldBillsCount)" else "ড্রাফট"
                                } else {
                                    if (heldBillsCount > 0) "Drafts ($heldBillsCount)" else "Drafts"
                                },
                            )
                        },
                        modifier = Modifier.heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight).testTag("pos_held_bills_chip"),
                    )
                }
                item {
                    val hasDueAttached = dueAmount > 0.009 || selectedCustomer != null || customerNameInput.isNotBlank() || customerPhoneInput.isNotBlank()
                    AssistChip(
                        onClick = {
                            expandCustomerDueSection = true
                            showCheckoutSheet = true
                        },
                        enabled = cart.isNotEmpty(),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.PersonAddAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (dueAmount > 0.009) AlertRed else MaterialTheme.colorScheme.primary,
                            )
                        },
                        label = {
                            Text(
                                text = when {
                                    dueAmount > 0.009 && strings.isBn -> "বাকি: ${FormatUtils.money(dueAmount)}"
                                    dueAmount > 0.009 -> "Due: ${FormatUtils.money(dueAmount)}"
                                    hasDueAttached -> selectedCustomer?.name ?: customerNameInput.ifBlank { customerPhoneInput }
                                    strings.isBn -> "ক্রেতা/বাকি"
                                    else -> "Customer/Due"
                                },
                            )
                        },
                        modifier = Modifier.heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight).testTag("pos_customer_due_chip"),
                    )
                }
                if (cart.isNotEmpty()) {
                    item {
                        StatusPill(
                            text = "${cart.size} ${if (strings.isBn) "টি আইটেম" else "items"} • ${FormatUtils.money(grandTotal)}",
                            bg = EmeraldContainer,
                            fg = OnEmeraldContainer,
                        )
                    }
                }
            }
        }

        // Main scrolling list: Medicine picker + Current multi-item cart
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Compact Selected Bill Bar (full list & qty editing opens on Complete Sale)
            if (cart.isNotEmpty()) {
                item {
                    Surface(
                        onClick = { showCheckoutSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth().testTag("pos_selected_bill_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (strings.isBn) "নির্বাচিত ওষুধ: ${cart.size} টি" else "Selected: ${cart.size} medicines",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                                Text(
                                    text = if (strings.isBn) "পিস/পাতা লিখতে ও হিসাব দেখতে ট্যাপ করুন" else "Tap to set piece/strip qty & total",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = onQuickHoldBill,
                                    modifier = Modifier.heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight).testTag("pos_quick_hold_btn"),
                                ) {
                                    Icon(Icons.Outlined.PauseCircleOutline, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (strings.isBn) "ড্রাফট" else "Hold")
                                }
                                TextButton(
                                    onClick = onClearCart,
                                    modifier = Modifier.heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight),
                                ) {
                                    Text(if (strings.isBn) "মুছুন" else "Clear", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            // Medicine selection list (purchased medicines only)
            if (filteredMedicines.isEmpty()) {
                item {
                    EmptyStateView(
                        title = if (purchasedMedicines.isEmpty()) {
                            if (strings.isBn) "ক্রয় এন্ট্রি করা কোনো ওষুধ নেই" else "No Purchased Medicines"
                        } else {
                            if (strings.isBn) "কোনো ওষুধ পাওয়া যায়নি" else "No medicines found"
                        },
                        subtitle = if (purchasedMedicines.isEmpty()) {
                            if (strings.isBn) "বিক্রি শুরু করতে আগে নতুন ক্রয় এন্ট্রি থেকে ওষুধ যোগ করুন।"
                            else "Record a purchase entry first so medicines appear in New Sale."
                        } else {
                            if (strings.isBn) "ক্রয়কৃত ওষুধের মধ্যে অন্য নাম বা বারকোড দিয়ে খুঁজুন।"
                            else "Try another search term among your purchased medicines."
                        },
                        actionLabel = strings.navMedicines,
                        onAction = { onGoToMedicines(searchQuery) },
                    )
                }
            } else {
                items(filteredMedicines, key = { it.id }) { med ->
                    val sellable = validStockByMed[med.id] ?: 0
                    val expired = expiredStockByMed[med.id] ?: 0
                    val inCartQty = inCartCountByMed[med.id] ?: 0
                    val isAdded = inCartQty > 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isAdded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.surface,
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "${med.name} ${med.strength}".trim(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                if (med.rackLocation.isNotBlank()) {
                                    RackLocatorBadge(
                                        rackLocation = med.rackLocation,
                                        isBn = strings.isBn,
                                    )
                                }
                                Text(
                                    text = listOfNotNull(
                                        med.genericName.takeIf { it.isNotBlank() },
                                        med.company.takeIf { it.isNotBlank() },
                                        med.dosageForm,
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val displayPrice = fefoPriceByMed[med.id]?.takeIf { it > 0.0 } ?: med.defaultSellingPrice
                                Text(
                                    text = "${FormatUtils.money(displayPrice)}/${strings.pieceUnit}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        text = if (sellable > 0) {
                                            "${if (strings.isBn) "স্টক" else "Stock"}: $sellable"
                                        } else {
                                            if (strings.isBn) "স্টক শেষ" else "Out of stock"
                                        },
                                        bg = if (sellable > 0) EmeraldContainer else AlertRedContainer,
                                        fg = if (sellable > 0) OnEmeraldContainer else OnAlertRedContainer,
                                    )
                                    if (expired > 0) {
                                        StatusPill(
                                            text = "Exp: $expired",
                                            bg = AlertRedContainer,
                                            fg = OnAlertRedContainer,
                                        )
                                    }
                                    if (isAdded) {
                                        StatusPill(
                                            text = if (strings.isBn) "যোগ হয়েছে" else "Added",
                                            bg = MaterialTheme.colorScheme.primaryContainer,
                                            fg = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Button(
                                    onClick = { onAddMedicineFefo(med, 1) },
                                    enabled = sellable > 0,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = LocalEasyReadConfig.current.primaryButtonMinHeight)
                                        .testTag("pos_add_${med.id}"),
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (strings.isBn) "যোগ" else "Add",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                TextButton(
                                    onClick = { batchPickerMed = med },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(if (strings.isBn) "ব্যাচ" else "Batch", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Bottom Checkout Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(strings.grandTotal, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        FormatUtils.money(grandTotal),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(
                    onClick = {
                        if (cart.isEmpty()) onFeedback(strings.cartEmpty)
                        else showCheckoutSheet = true
                    },
                    enabled = cart.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 50.dp).testTag("pos_proceed_checkout"),
                ) {
                    Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${strings.completeSale} (${cart.size})")
                }
            }
        }
    }

    // Batch selector dialog (shows expired as BLOCKED!)
    batchPickerMed?.let { med ->
        val medBatches = remember(med.id, batches) {
            batches.filter { it.medicineId == med.id && it.qtyRemaining > 0 }.sortedBy { it.expiryDate }
        }
        AlertDialog(
            onDismissRequest = { batchPickerMed = null },
            title = { Text("${med.name} — ${if (strings.isBn) "ব্যাচ নির্বাচন" else "Select Batch"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (medBatches.isEmpty()) {
                        Text(if (strings.isBn) "কোনো ব্যাচ নেই।" else "No batches available.")
                    } else {
                        medBatches.forEach { batch ->
                            val isExpired = FormatUtils.isExpiredAt(batch.expiryDate, todayStart)
                            Surface(
                                onClick = {
                                    onAddSpecificBatch(med, batch, 1)
                                    if (!isExpired) batchPickerMed = null
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isExpired) AlertRedContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Batch: ${batch.batchNumber}", fontWeight = FontWeight.Bold)
                                        Text("Qty: ${batch.qtyRemaining} • Sell: ${FormatUtils.money(batch.sellingPrice)}", style = MaterialTheme.typography.bodySmall)
                                        if (isExpired) {
                                            Text(strings.expiredBlocked, color = AlertRed, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    ExpiryBadge(batch.expiryDate, strings.isBn)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { batchPickerMed = null }) { Text(strings.close) }
            },
        )
    }

    // Checkout Review & Payment Dialog (all selected medicines with -/type/+ qty, unit switcher, rack, company, stock, totals)
    if (showCheckoutSheet) {
        CheckoutBillingDialog(
            cart = cart,
            medById = medById,
            validStockByMed = validStockByMed,
            customers = customers,
            matchingCustomers = matchingCustomers,
            subtotal = subtotal,
            invoiceDiscountText = invoiceDiscountText,
            paymentMethod = paymentMethod,
            effectivePaymentMethod = effectivePaymentMethod,
            grandTotal = grandTotal,
            effectivePaid = effectivePaid,
            dueAmount = dueAmount,
            bakiAmountText = bakiAmountText,
            expandCustomerDueSection = expandCustomerDueSection,
            selectedCustomer = selectedCustomer,
            customerNameInput = customerNameInput,
            customerPhoneInput = customerPhoneInput,
            autoNextSale = autoNextSale,
            strings = strings,
            onUpdateCartQty = onUpdateCartQty,
            onRemoveCartItem = onRemoveCartItem,
            onDiscountChange = { invoiceDiscountText = it },
            onPaymentMethodSelect = { method ->
                paymentMethod = method
                when (method) {
                    "DUE" -> {
                        bakiAmountText = if (grandTotal % 1.0 == 0.0) grandTotal.toLong().toString() else grandTotal.toString()
                        paidAmountText = ""
                        expandCustomerDueSection = true
                    }
                    "PARTIAL" -> {
                        paidAmountText = ""
                        expandCustomerDueSection = true
                    }
                    else -> {
                        bakiAmountText = ""
                        paidAmountText = ""
                    }
                }
            },
            onToggleCustomerDueSection = { expandCustomerDueSection = !expandCustomerDueSection },
            onOpenCustomerPicker = { showCustomerPicker = true },
            onSelectCustomer = { match ->
                selectedCustomer = match
                customerNameInput = match.name
                customerPhoneInput = match.phone
            },
            onCustomerPhoneChange = {
                selectedCustomer = null
                customerPhoneInput = it
            },
            onCustomerNameChange = {
                selectedCustomer = null
                customerNameInput = it
            },
            onBakiAmountChange = { raw ->
                bakiAmountText = FormatUtils.sanitizeDecimalInput(raw)
                val parsed = bakiAmountText.toDoubleOrNull() ?: 0.0
                paymentMethod = when {
                    parsed >= grandTotal && grandTotal > 0.0 -> "DUE"
                    parsed > 0.009 -> "PARTIAL"
                    else -> "CASH"
                }
            },
            onFullBakiClick = {
                bakiAmountText = if (grandTotal % 1.0 == 0.0) grandTotal.toLong().toString() else grandTotal.toString()
                paymentMethod = "DUE"
            },
            onConfirm = {
                val finalName = selectedCustomer?.name ?: customerNameInput.trim()
                val finalPhone = selectedCustomer?.phone ?: customerPhoneInput.trim()
                if (dueAmount > 0.009 && finalName.isBlank() && finalPhone.isBlank()) {
                    expandCustomerDueSection = true
                    onFeedback(
                        if (strings.isBn) "বাকির জন্য কাস্টমারের নাম বা মোবাইল নম্বর লিখুন!"
                        else "Please enter customer name or phone for due sale!",
                    )
                    return@CheckoutBillingDialog
                }
                onCompleteSale(
                    invoiceDiscount,
                    effectivePaymentMethod,
                    effectivePaid,
                    selectedCustomer?.id,
                    finalName,
                    finalPhone,
                    "",
                )
                showCheckoutSheet = false
                expandCustomerDueSection = false
                invoiceDiscountText = ""
                paidAmountText = ""
                bakiAmountText = ""
                selectedCustomer = null
                customerNameInput = ""
                customerPhoneInput = ""
                paymentMethod = "CASH"
            },
            onDeleteBill = {
                onClearCart()
                showCheckoutSheet = false
                expandCustomerDueSection = false
                invoiceDiscountText = ""
                paidAmountText = ""
                bakiAmountText = ""
                selectedCustomer = null
                customerNameInput = ""
                customerPhoneInput = ""
                paymentMethod = "CASH"
                onFeedback(if (strings.isBn) "পুরো বিল ডিলিট করা হয়েছে।" else "Entire bill deleted.")
            },
            onSaveDraft = {
                onSaveDraftNow()
                showCheckoutSheet = false
                expandCustomerDueSection = false
                invoiceDiscountText = ""
                paidAmountText = ""
                bakiAmountText = ""
                selectedCustomer = null
                customerNameInput = ""
                customerPhoneInput = ""
                paymentMethod = "CASH"
            },
            onDismiss = { showCheckoutSheet = false },
        )
    }

    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text(strings.navCustomers) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (customers.isEmpty()) {
                        Text(if (strings.isBn) "কোনো ক্রেতা সংরক্ষিত নেই। নিচে নাম লিখুন।" else "No saved customers yet.")
                    } else {
                        customers.forEach { c ->
                            TextButton(
                                onClick = {
                                    selectedCustomer = c
                                    customerNameInput = c.name
                                    customerPhoneInput = c.phone
                                    showCustomerPicker = false
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("${c.name} (${c.phone}) • Due: ${FormatUtils.money(c.outstandingDue)}")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedCustomer = null; showCustomerPicker = false }) { Text(strings.close) }
            },
        )
    }

    unknownBarcodeDialog?.let { code ->
        AlertDialog(
            onDismissRequest = { unknownBarcodeDialog = null },
            title = { Text(if (strings.isBn) "অজানা বারকোড" else "Unknown Barcode") },
            text = { Text("Barcode $code is not registered yet. Would you like to add this medicine now?") },
            confirmButton = {
                Button(onClick = { unknownBarcodeDialog = null; onGoToMedicines(code) }) {
                    Text(strings.add)
                }
            },
            dismissButton = {
                TextButton(onClick = { unknownBarcodeDialog = null }) { Text(strings.cancel) }
            },
        )
    }
}
