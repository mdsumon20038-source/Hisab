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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.example.data.catalog.BdFullMedicineCatalog
import com.example.data.catalog.IndexedBdMedicine
import com.example.data.local.MedicineEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.SupplierEntity
import com.example.data.remote.MedicineOcrResult
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.OnEmeraldContainer
import com.example.ui.theme.TealPrimary
import com.example.util.FormatUtils

private val DEFAULT_PURCHASE_RACKS = listOf("A-01", "A-02", "B-01", "B-02", "C-01", "D-01", "Fridge")

@Composable
fun PurchasesScreen(
    medicines: List<MedicineEntity>,
    suppliers: List<SupplierEntity>,
    purchases: List<PurchaseEntity>,
    ocrPrefill: MedicineOcrResult?,
    scannedBarcode: String?,
    strings: AppStrings,
    onConsumeOcrPrefill: () -> Unit,
    onConsumeScannedBarcode: () -> Unit,
    onOpenBarcodeScan: () -> Unit,
    onOpenOcr: () -> Unit,
    onRecordPurchaseWithMedicine: (
        medicine: MedicineEntity,
        rackLocation: String,
        minStockQty: Int?,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        batchNumber: String,
        quantity: Int,
        unitPurchasePrice: Double,
        unitSellingPrice: Double,
        discountAmount: Double,
        otherCosts: Double,
        mfgDate: Long?,
        expiryDate: Long,
        paidAmount: Double,
        notes: String,
        onDone: () -> Unit,
    ) -> Unit,
    onUpdatePurchase: (
        purchaseId: String,
        rackLocation: String,
        minStockQty: Int?,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        batchNumber: String,
        quantity: Int,
        unitPurchasePrice: Double,
        unitSellingPrice: Double,
        discountAmount: Double,
        otherCosts: Double,
        mfgDate: Long?,
        expiryDate: Long,
        onDone: () -> Unit,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onDeletePurchase: (purchaseId: String, onDone: () -> Unit) -> Unit = { _, _ -> },
    onFeedback: (String) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }
    var deleteTargetPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }
    var selectedMed by remember { mutableStateOf<MedicineEntity?>(null) }
    var rackLocationText by remember { mutableStateOf("") }
    var minStockText by remember { mutableStateOf("") }
    var supplierName by remember { mutableStateOf("") }
    var supplierPhone by remember { mutableStateOf("") }
    var invoiceNo by remember { mutableStateOf("") }
    var batchNo by remember { mutableStateOf("") }
    var qtyText by remember { mutableStateOf("") }
    var buyPriceText by remember { mutableStateOf("") }
    var sellPriceText by remember { mutableStateOf("") }
    var discountText by remember { mutableStateOf("") }
    var otherCostText by remember { mutableStateOf("") }
    var mfgDateText by remember { mutableStateOf("") }
    var expiryDateText by remember { mutableStateOf("") }
    var purchaseUnitMode by remember { mutableStateOf("PIECE") } // PIECE, STRIP, BOX

    val medMap = remember(medicines) { medicines.associateBy { it.id } }
    val supMap = remember(suppliers) { suppliers.associateBy { it.id } }

    fun resetForm() {
        editingPurchase = null
        selectedMed = null
        rackLocationText = ""
        minStockText = ""
        supplierName = ""
        supplierPhone = ""
        invoiceNo = ""
        batchNo = ""
        qtyText = ""
        buyPriceText = ""
        sellPriceText = ""
        discountText = ""
        otherCostText = ""
        expiryDateText = ""
        mfgDateText = ""
        purchaseUnitMode = "PIECE"
    }

    val knownRacks = remember(medicines) {
        val existing = medicines
            .flatMap { it.rackLocation.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
        (DEFAULT_PURCHASE_RACKS + existing).distinct()
    }

    LaunchedEffect(scannedBarcode) {
        if (!scannedBarcode.isNullOrBlank()) {
            editingPurchase = null
            val match = medicines.firstOrNull { it.barcode.equals(scannedBarcode.trim(), ignoreCase = true) }
            if (match != null) {
                selectedMed = match
                rackLocationText = match.rackLocation
                minStockText = match.minStockQty.toString()
                if (supplierName.isBlank() && match.company.isNotBlank()) supplierName = match.company
                showAddDialog = true
            } else {
                onFeedback(
                    if (strings.isBn) "বারকোড $scannedBarcode এর ওষুধ পাওয়া যায়নি।"
                    else "No medicine found for barcode $scannedBarcode.",
                )
            }
            onConsumeScannedBarcode()
        }
    }

    LaunchedEffect(ocrPrefill) {
        if (ocrPrefill != null) {
            editingPurchase = null
            if (ocrPrefill.batchNumber.isNotBlank()) batchNo = ocrPrefill.batchNumber
            if (ocrPrefill.mfgDate.isNotBlank()) mfgDateText = ocrPrefill.mfgDate
            if (ocrPrefill.expiryDate.isNotBlank()) expiryDateText = ocrPrefill.expiryDate
            if (ocrPrefill.company.isNotBlank() && supplierName.isBlank()) supplierName = ocrPrefill.company
            val match = medicines.firstOrNull {
                ocrPrefill.medicineName.isNotBlank() &&
                    it.name.contains(ocrPrefill.medicineName, ignoreCase = true)
            }
            if (match != null) {
                selectedMed = match
                rackLocationText = match.rackLocation
                minStockText = match.minStockQty.toString()
            }
            showAddDialog = true
            onConsumeOcrPrefill()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${strings.navPurchases} (${purchases.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenBarcodeScan, modifier = Modifier.testTag("purchase_barcode_btn")) {
                        Icon(Icons.Outlined.QrCodeScanner, strings.liveScanBarcode, tint = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(
                        onClick = onOpenOcr,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("purchase_ocr_btn"),
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.scanStrip)
                    }
                }
            }

            if (purchases.isEmpty()) {
                EmptyStateView(
                    title = if (strings.isBn) "কোনো ক্রয় এন্ট্রি নেই" else "No Purchases Recorded",
                    subtitle = if (strings.isBn) "নতুন ব্যাচ, মেয়াদ এবং ক্রয়মূল্যসহ স্টক যোগ করুন।" else "Record supplier purchases to automatically create separate batches with expiry tracking.",
                    actionLabel = if (strings.isBn) "ক্রয় এন্ট্রি করুন" else "Add Purchase",
                    onAction = { showAddDialog = true },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(purchases, key = { it.id }) { p ->
                        val med = medMap[p.medicineId]
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth().testTag("purchase_card_${p.id}"),
                        ) {
                            Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    Modifier.fillMaxWidth().padding(end = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = med?.let { "${it.name} ${it.strength}".trim() } ?: p.medicineName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    Text(FormatUtils.money(p.totalCost), fontWeight = FontWeight.Bold, color = TealPrimary)
                                }
                                val rackLabel = med?.rackLocation?.takeIf { it.isNotBlank() }?.let { " • র‍্যাক: $it" }.orEmpty()
                                Text(
                                    text = "${p.supplierName} • Inv: ${p.invoiceNumber}$rackLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(end = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (strings.isBn) "ব্যাচ ${p.batchNumber} • ${p.quantity} পিস × ${FormatUtils.money(p.unitPurchasePrice)}"
                                        else "Batch ${p.batchNumber} • ${p.quantity} × ${FormatUtils.money(p.unitPurchasePrice)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ExpiryBadge(p.expiryDate, strings.isBn)
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        onClick = {
                                            editingPurchase = p
                                            selectedMed = med
                                            rackLocationText = med?.rackLocation.orEmpty()
                                            minStockText = med?.minStockQty?.toString().orEmpty()
                                            supplierName = p.supplierName
                                            supplierPhone = supMap[p.supplierId]?.phone.orEmpty()
                                            invoiceNo = p.invoiceNumber
                                            batchNo = p.batchNumber
                                            qtyText = p.quantity.toString()
                                            buyPriceText = p.unitPurchasePrice.toString()
                                            sellPriceText = p.unitSellingPrice.toString()
                                            discountText = if (p.discountAmount > 0) p.discountAmount.toString() else ""
                                            otherCostText = if (p.otherCosts > 0) p.otherCosts.toString() else ""
                                            mfgDateText = FormatUtils.inputDate(p.mfgDate)
                                            expiryDateText = FormatUtils.inputDate(p.expiryDate)
                                            purchaseUnitMode = "PIECE"
                                            showAddDialog = true
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("edit_purchase_btn_${p.id}"),
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (strings.isBn) "এডিট" else "Edit")
                                    }
                                    TextButton(
                                        onClick = { deleteTargetPurchase = p },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("delete_purchase_btn_${p.id}"),
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (strings.isBn) "ডিলিট" else "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                resetForm()
                showAddDialog = true
            },
            icon = { Icon(Icons.Outlined.AddShoppingCart, null) },
            text = { Text(if (strings.isBn) "ক্রয় এন্ট্রি" else "New Purchase") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_purchase_fab"),
        )
    }

    if (showAddDialog) {
        var showMedPicker by remember { mutableStateOf(false) }
        val ups = selectedMed?.unitsPerStrip?.coerceAtLeast(1) ?: 10
        val spb = selectedMed?.stripsPerBox?.coerceAtLeast(1) ?: 10
        val multiplier = when (purchaseUnitMode) {
            "STRIP" -> ups
            "BOX" -> FormatUtils.unitsPerBox(ups, spb)
            else -> 1
        }
        val modeLabel = when (purchaseUnitMode) {
            "STRIP" -> strings.stripUnit
            "BOX" -> strings.boxUnit
            else -> strings.pieceUnit
        }
        val rawQty = qtyText.toIntOrNull() ?: 0
        val rawBuy = buyPriceText.toDoubleOrNull() ?: 0.0
        val rawSell = sellPriceText.toDoubleOrNull() ?: 0.0
        val totalPiecesPreview = rawQty * multiplier
        val buyPerPiecePreview = if (multiplier > 0) rawBuy / multiplier else rawBuy
        val sellPerPiecePreview = if (multiplier > 0) rawSell / multiplier else rawSell

        val rawDiscount = discountText.toDoubleOrNull() ?: 0.0
        val rawOtherCost = otherCostText.toDoubleOrNull() ?: 0.0
        val previewTotalCost = (rawQty * rawBuy - rawDiscount + rawOtherCost).coerceAtLeast(0.0)

        val activeEdit = editingPurchase
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                editingPurchase = null
            },
            title = {
                Text(
                    if (activeEdit != null) {
                        if (strings.isBn) "ক্রয় এন্ট্রি সংশোধন (Edit)" else "Edit Purchase Entry"
                    } else {
                        if (strings.isBn) "নতুন ক্রয় এন্ট্রি" else "New Purchase Entry"
                    },
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { if (activeEdit == null) showMedPicker = true },
                        enabled = activeEdit == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("purchase_select_medicine_btn"),
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = selectedMed?.let { "${it.name} ${it.strength}".trim() }
                                ?: activeEdit?.medicineName
                                ?: (if (strings.isBn) "ওষুধ নির্বাচন করুন *" else "Select Medicine *"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (activeEdit == null) {
                            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
                        }
                    }

                    OutlinedTextField(
                        value = supplierName,
                        onValueChange = { supplierName = it },
                        label = { Text(if (strings.isBn) "সাপ্লায়ার / কোম্পানি *" else "Supplier / Company *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = supplierPhone,
                            onValueChange = { supplierPhone = it },
                            label = { Text(if (strings.isBn) "ফোন" else "Phone") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = invoiceNo,
                            onValueChange = { invoiceNo = it },
                            label = { Text(if (strings.isBn) "ইনভয়েস নম্বর" else "Invoice No") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = purchaseUnitMode == "PIECE",
                            onClick = { purchaseUnitMode = "PIECE" },
                            label = { Text(strings.pieceUnit) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        if (ups > 1) {
                            FilterChip(
                                selected = purchaseUnitMode == "STRIP",
                                onClick = { purchaseUnitMode = "STRIP" },
                                label = { Text("${strings.stripUnit} ($ups)") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                        if (spb > 1 && ups > 1) {
                            FilterChip(
                                selected = purchaseUnitMode == "BOX",
                                onClick = { purchaseUnitMode = "BOX" },
                                label = { Text("${strings.boxUnit} (${ups * spb})") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = batchNo,
                            onValueChange = { batchNo = it },
                            label = { Text(if (strings.isBn) "ব্যাচ নম্বর *" else "Batch No *") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it.filter(Char::isDigit) },
                            label = { Text(if (strings.isBn) "পরিমাণ ($modeLabel) *" else "Qty ($modeLabel) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("purchase_qty_input"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = buyPriceText,
                            onValueChange = { buyPriceText = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text(if (strings.isBn) "ক্রয়/$modeLabel (৳) *" else "Buy/$modeLabel (৳) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("purchase_buy_input"),
                        )
                        OutlinedTextField(
                            value = sellPriceText,
                            onValueChange = { sellPriceText = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text(if (strings.isBn) "বিক্রি/$modeLabel (৳) *" else "Sell/$modeLabel (৳) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("purchase_sell_input"),
                        )
                    }
                    if (multiplier > 1 && rawQty > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "= $totalPiecesPreview ${strings.pieceUnit} • ${if (strings.isBn) "ক্রয়" else "Buy"} ${FormatUtils.money(buyPerPiecePreview)}/${strings.pieceUnit} • ${if (strings.isBn) "বিক্রি" else "Sell"} ${FormatUtils.money(sellPerPiecePreview)}/${strings.pieceUnit}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = mfgDateText,
                            onValueChange = { mfgDateText = it },
                            label = { Text(if (strings.isBn) "তৈরির তারিখ" else "Mfg Date") },
                            placeholder = { Text(if (strings.isBn) "দিন/মাস/সাল" else "DD/MM/YYYY") },
                            supportingText = {
                                Text(
                                    if (strings.isBn) "যেমন: 15/01/2025" else "e.g. 15/01/2025",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = expiryDateText,
                            onValueChange = { expiryDateText = it },
                            label = { Text(if (strings.isBn) "মেয়াদ শেষ *" else "Expiry *") },
                            placeholder = { Text(if (strings.isBn) "দিন/মাস/সাল" else "DD/MM/YYYY") },
                            supportingText = {
                                Text(
                                    if (strings.isBn) "যেমন: 30/06/2028 বা 06/2028" else "e.g. 30/06/2028 or 06/2028",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("purchase_expiry_input"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { discountText = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text(if (strings.isBn) "ডিসকাউন্ট (৳)" else "Discount (৳)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = otherCostText,
                            onValueChange = { otherCostText = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text(if (strings.isBn) "অন্যান্য খরচ (৳)" else "Other Costs (৳)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    OutlinedTextField(
                        value = rackLocationText,
                        onValueChange = { rackLocationText = it },
                        label = { Text(if (strings.isBn) "র‍্যাক নম্বর (যেমন: A-01, B-02)" else "Rack No (e.g. A-01, B-02)") },
                        leadingIcon = { Icon(Icons.Outlined.LocationOn, null, Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("purchase_rack_input"),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(knownRacks.take(8)) { rack ->
                            val selectedRacks = rackLocationText.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            val isChosen = selectedRacks.any { it.equals(rack, ignoreCase = true) }
                            FilterChip(
                                selected = isChosen,
                                onClick = {
                                    rackLocationText = if (isChosen) {
                                        selectedRacks.filterNot { it.equals(rack, ignoreCase = true) }.joinToString(", ")
                                    } else {
                                        (selectedRacks + rack).joinToString(", ")
                                    }
                                },
                                label = { Text(rack, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = minStockText,
                        onValueChange = { minStockText = it.filter(Char::isDigit) },
                        label = { Text(if (strings.isBn) "স্টক লিমিট অ্যালার্ট (যেমন: 20)" else "Stock Limit Alert (e.g. 20)") },
                        leadingIcon = { Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(18.dp)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("purchase_stock_limit_input"),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (strings.isBn) "মোট বিল" else "Total Cost",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = FormatUtils.money(previewTotalCost),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TealPrimary,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val med = selectedMed
                        val expiry = FormatUtils.parseIsoDateOrNull(expiryDateText)
                        val enteredQty = qtyText.toIntOrNull() ?: 0
                        val enteredBuy = buyPriceText.toDoubleOrNull() ?: -1.0
                        val enteredSell = sellPriceText.toDoubleOrNull() ?: -1.0
                        if (activeEdit == null && med == null) {
                            onFeedback(if (strings.isBn) "দয়া করে একটি ওষুধ নির্বাচন করুন।" else "Please select a medicine.")
                            return@Button
                        }
                        if (supplierName.isBlank()) {
                            onFeedback(if (strings.isBn) "সাপ্লায়ার / কোম্পানির নাম লিখুন।" else "Supplier / company name is required.")
                            return@Button
                        }
                        if (batchNo.isBlank()) {
                            onFeedback(if (strings.isBn) "ব্যাচ নম্বর লিখুন।" else "Batch number is required.")
                            return@Button
                        }
                        if (expiry == null) {
                            onFeedback(
                                if (strings.isBn) "সঠিক মেয়াদ তারিখ দিন — দিন/মাস/সাল (যেমন: 30/06/2028) বা মাস/সাল (06/2028)।"
                                else "Enter a valid expiry date — DD/MM/YYYY (e.g. 30/06/2028) or MM/YYYY (06/2028).",
                            )
                            return@Button
                        }
                        val parsedMfg = if (mfgDateText.isBlank()) {
                            null
                        } else {
                            FormatUtils.parseIsoDateOrNull(mfgDateText) ?: run {
                                onFeedback(
                                    if (strings.isBn) "সঠিক তৈরির তারিখ দিন — দিন/মাস/সাল (যেমন: 15/01/2025) অথবা ফাঁকা রাখুন।"
                                    else "Enter a valid Mfg Date — DD/MM/YYYY (e.g. 15/01/2025) or leave blank.",
                                )
                                return@Button
                            }
                        }
                        if (enteredQty <= 0 || enteredBuy < 0 || enteredSell < 0) {
                            onFeedback(if (strings.isBn) "সঠিক পরিমাণ ও দাম দিন।" else "Enter valid quantity and prices.")
                            return@Button
                        }
                        val qtyInPieces = enteredQty * multiplier
                        val unitBuyPerPiece = enteredBuy / multiplier
                        val unitSellPerPiece = enteredSell / multiplier
                        val disc = discountText.toDoubleOrNull() ?: 0.0
                        val other = otherCostText.toDoubleOrNull() ?: 0.0
                        val totalCost = (qtyInPieces * unitBuyPerPiece - disc + other).coerceAtLeast(0.0)
                        val minStockLimit = minStockText.trim().toIntOrNull()
                        if (activeEdit != null) {
                            onUpdatePurchase(
                                activeEdit.id,
                                rackLocationText,
                                minStockLimit,
                                supplierName,
                                supplierPhone,
                                invoiceNo,
                                batchNo,
                                qtyInPieces,
                                unitBuyPerPiece,
                                unitSellPerPiece,
                                disc,
                                other,
                                parsedMfg,
                                expiry,
                            ) {
                                showAddDialog = false
                                resetForm()
                            }
                        } else if (med != null) {
                            onRecordPurchaseWithMedicine(
                                med,
                                rackLocationText,
                                minStockLimit,
                                supplierName,
                                supplierPhone,
                                invoiceNo,
                                batchNo,
                                qtyInPieces,
                                unitBuyPerPiece,
                                unitSellPerPiece,
                                disc,
                                other,
                                parsedMfg,
                                expiry,
                                totalCost,
                                "",
                            ) {
                                showAddDialog = false
                                resetForm()
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_purchase_btn"),
                ) { Text(if (activeEdit != null) (if (strings.isBn) "আপডেট" else "Update") else strings.save) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        editingPurchase = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.cancel) }
            },
        )

        if (showMedPicker) {
            PurchaseMedicinePickerDialog(
                medicines = medicines,
                selectedMed = selectedMed,
                strings = strings,
                onDismiss = { showMedPicker = false },
                onSelect = { m ->
                    selectedMed = m
                    purchaseUnitMode = "PIECE"
                    rackLocationText = m.rackLocation
                    minStockText = m.minStockQty.toString()
                    buyPriceText = if (m.defaultPurchasePrice > 0) m.defaultPurchasePrice.toString() else ""
                    sellPriceText = if (m.defaultSellingPrice > 0) m.defaultSellingPrice.toString() else ""
                    supplierName = m.company
                    showMedPicker = false
                },
            )
        }
    }

    val pendingDelete = deleteTargetPurchase
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTargetPurchase = null },
            title = { Text(if (strings.isBn) "ক্রয় এন্ট্রি ডিলিট করবেন?" else "Delete Purchase Entry?") },
            text = {
                Text(
                    if (strings.isBn) {
                        "${pendingDelete.medicineName} (ব্যাচ: ${pendingDelete.batchNumber}, পরিমাণ: ${pendingDelete.quantity} পিস, বিল: ${FormatUtils.money(pendingDelete.totalCost)}) ডিলিট করা হবে এবং স্টক থেকে বাদ যাবে।"
                    } else {
                        "${pendingDelete.medicineName} (Batch: ${pendingDelete.batchNumber}, Qty: ${pendingDelete.quantity}, Total: ${FormatUtils.money(pendingDelete.totalCost)}) will be deleted and removed from stock."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePurchase(pendingDelete.id) { deleteTargetPurchase = null }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_delete_purchase_btn"),
                ) { Text(if (strings.isBn) "ডিলিট করুন" else "Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTargetPurchase = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.cancel) }
            },
        )
    }
}

@Composable
private fun PurchaseMedicinePickerDialog(
    medicines: List<MedicineEntity>,
    selectedMed: MedicineEntity?,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onSelect: (MedicineEntity) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var fullEntries by remember { mutableStateOf<List<IndexedBdMedicine>?>(null) }
    var fullLoading by remember { mutableStateOf(false) }

    // Lazy-load 21,648 BD medicines from assets/bd_medicines.tsv on Dispatchers.IO when picker opens
    LaunchedEffect(Unit) {
        if (fullEntries == null && !fullLoading) {
            fullLoading = true
            runCatching {
                BdFullMedicineCatalog.load(context)
            }.onSuccess { loaded ->
                fullEntries = loaded
            }
            fullLoading = false
        }
    }

    val savedKeys = remember(medicines) {
        medicines.mapTo(HashSet()) {
            "${it.name.trim().lowercase()}|${it.strength.trim().lowercase()}|${it.dosageForm.trim().lowercase()}"
        }
    }

    val filteredSaved = remember(medicines, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) medicines.take(25)
        else medicines.filter { m ->
            m.name.lowercase().contains(q) ||
                m.strength.lowercase().contains(q) ||
                m.genericName.lowercase().contains(q) ||
                m.company.lowercase().contains(q) ||
                m.barcode.lowercase().contains(q) ||
                m.rackLocation.lowercase().contains(q)
        }.take(25)
    }

    var filteredCatalog by remember { mutableStateOf<List<IndexedBdMedicine>>(emptyList()) }
    LaunchedEffect(fullEntries, query, savedKeys) {
        val entries = fullEntries ?: run {
            filteredCatalog = emptyList()
            return@LaunchedEffect
        }
        if (query.isNotEmpty()) delay(60)
        val matches = withContext(Dispatchers.Default) {
            BdFullMedicineCatalog.search(entries, query, limit = 50)
                .filter { it.key !in savedKeys }
        }
        filteredCatalog = matches
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (strings.isBn) "ওষুধ নির্বাচন করুন" else "Select Medicine")
                val totalCount = fullEntries?.size ?: 21648
                Text(
                    text = if (strings.isBn) "বাংলাদেশের $totalCount+ ওষুধ থেকে সরাসরি খুঁজুন"
                    else "Search across $totalCount+ BD medicines",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = if (strings.isBn) "নাম, পাওয়ার, জেনেরিক বা কোম্পানি..." else "Search name, strength, generic or company...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Clear, contentDescription = strings.cancel)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("purchase_medicine_search_input"),
                )

                if (fullLoading && filteredSaved.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (filteredSaved.isEmpty() && filteredCatalog.isEmpty()) {
                    Text(
                        text = if (strings.isBn) "এই নামে কোনো ওষুধ পাওয়া যায়নি।" else "No matching medicine found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (filteredSaved.isNotEmpty()) {
                            item {
                                Text(
                                    text = if (strings.isBn) "আমার তালিকার ওষুধ" else "My Saved Medicines",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            items(filteredSaved, key = { "saved_${it.id}" }) { m ->
                                val isSelected = selectedMed?.id?.isNotBlank() == true && m.id == selectedMed.id
                                PickerMedicineOptionCard(
                                    name = "${m.name} ${m.strength}".trim(),
                                    meta = listOf(m.genericName, m.company, m.dosageForm).filter { it.isNotBlank() }.joinToString(" • "),
                                    rack = m.rackLocation,
                                    price = m.defaultSellingPrice,
                                    badgeText = if (strings.isBn) "সংরক্ষিত" else "Saved",
                                    isSelected = isSelected,
                                    strings = strings,
                                    testTag = "purchase_med_option_${m.id}",
                                    onClick = { onSelect(m) },
                                )
                            }
                        }

                        if (filteredCatalog.isNotEmpty()) {
                            item {
                                Text(
                                    text = if (strings.isBn) "বাংলাদেশের সকল ওষুধ (BD ক্যাটালগ)" else "All BD Medicines Catalog",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(top = if (filteredSaved.isNotEmpty()) 8.dp else 2.dp),
                                )
                            }
                            items(filteredCatalog, key = { "bd_${it.key}|${it.companyLower}" }) { entry ->
                                val tpl = entry.template
                                val isSelected = selectedMed?.id?.isBlank() == true &&
                                    selectedMed.name.equals(tpl.name, ignoreCase = true) &&
                                    selectedMed.strength.equals(tpl.strength, ignoreCase = true) &&
                                    selectedMed.dosageForm.equals(tpl.dosageForm, ignoreCase = true)
                                PickerMedicineOptionCard(
                                    name = "${tpl.name} ${tpl.strength}".trim(),
                                    meta = listOf(tpl.genericName, tpl.company, tpl.dosageForm).filter { it.isNotBlank() }.joinToString(" • "),
                                    rack = "",
                                    price = tpl.defaultSellingPrice,
                                    badgeText = if (strings.isBn) "BD ক্যাটালগ" else "BD Catalog",
                                    isSelected = isSelected,
                                    strings = strings,
                                    testTag = "purchase_bd_option_${entry.key}",
                                    onClick = { onSelect(tpl.toEntity()) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(strings.close)
            }
        },
    )
}

@Composable
private fun PickerMedicineOptionCard(
    name: String,
    meta: String,
    rack: String,
    price: Double,
    badgeText: String,
    isSelected: Boolean,
    strings: AppStrings,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (price > 0.0) {
                        Text(
                            text = FormatUtils.money(price),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (rack.isNotBlank()) {
                        Text(
                            text = if (strings.isBn) "র‍্যাক: $rack" else "Rack: $rack",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        text = badgeText,
                        bg = EmeraldContainer,
                        fg = OnEmeraldContainer,
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
