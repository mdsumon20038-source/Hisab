package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.BatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.remote.MedicineOcrResult
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

import androidx.compose.foundation.lazy.LazyRow
import com.example.ui.components.RackLocatorBadge
import com.example.ui.components.StarterCatalogDialog

private val DOSAGE_FORMS = listOf("Tablet", "Capsule", "Syrup", "Suspension", "Injection", "Drop", "Ointment", "Inhaler", "Saline", "Other")
private val DEFAULT_RACKS = listOf("A-01", "A-02", "B-01", "B-02", "C-01", "D-01", "Fridge")

@Composable
fun MedicinesScreen(
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    isOwner: Boolean,
    prefillSearchOrBarcode: String,
    scannedBarcodeForForm: String?,
    ocrPrefill: MedicineOcrResult?,
    strings: AppStrings,
    onConsumeOcrPrefill: () -> Unit,
    onConsumeScannedBarcode: () -> Unit,
    onOpenOcr: () -> Unit,
    onOpenBarcodeScan: (forSearch: Boolean) -> Unit,
    onImportStarter: (List<MedicineEntity>, () -> Unit) -> Unit,
    onSaveMedicine: (MedicineEntity, () -> Unit) -> Unit,
    onArchiveMedicine: (String) -> Unit,
    onOpenPurchases: () -> Unit,
) {
    var search by remember(prefillSearchOrBarcode) { mutableStateOf(prefillSearchOrBarcode) }
    var editingMedicine by remember { mutableStateOf<MedicineEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var showStarterDialog by remember { mutableStateOf(false) }
    var expandedMedId by remember { mutableStateOf<String?>(null) }
    var archiveTarget by remember { mutableStateOf<MedicineEntity?>(null) }

    LaunchedEffect(ocrPrefill) {
        if (ocrPrefill != null) {
            editingMedicine = MedicineEntity(
                id = "",
                name = ocrPrefill.medicineName,
                genericName = ocrPrefill.genericName,
                company = ocrPrefill.company,
                strength = ocrPrefill.strength,
                barcode = ocrPrefill.barcode,
            )
            showForm = true
            onConsumeOcrPrefill()
        }
    }

    val filtered = remember(medicines, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) medicines
        else medicines.filter {
            it.name.lowercase().contains(q) ||
                it.genericName.lowercase().contains(q) ||
                it.company.lowercase().contains(q) ||
                it.barcode.lowercase().contains(q) ||
                it.rackLocation.lowercase().contains(q)
        }
    }

    val allKnownRacks = remember(medicines) {
        val existing = medicines
            .flatMap { it.rackLocation.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
        (DEFAULT_RACKS + existing).distinct()
    }

    val todayStart = remember { FormatUtils.startOfToday() }
    val (batchesByMed, validQtyByMed) = remember(batches, todayStart) {
        val byMed = batches.asSequence()
            .filter { it.qtyRemaining > 0 }
            .sortedBy { it.expiryDate }
            .groupBy { it.medicineId }
        val validQty = HashMap<String, Int>()
        for ((medId, list) in byMed) {
            var sum = 0
            for (b in list) {
                if (!FormatUtils.isExpiredAt(b.expiryDate, todayStart)) {
                    sum += b.qtyRemaining
                }
            }
            validQty[medId] = sum
        }
        byMed to validQty
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(strings.searchHint, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("medicines_search"),
                )
                IconButton(onClick = { onOpenBarcodeScan(true) }, modifier = Modifier.testTag("medicines_live_barcode_btn")) {
                    Icon(Icons.Outlined.QrCodeScanner, strings.liveScanBarcode, tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onOpenOcr, modifier = Modifier.testTag("medicines_ocr_btn")) {
                    Icon(Icons.Outlined.DocumentScanner, strings.scanStrip, tint = MaterialTheme.colorScheme.secondary)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${strings.navMedicines} (${filtered.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onOpenPurchases,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("medicines_open_purchases_btn"),
                    ) {
                        Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isBn) "ক্রয় এন্ট্রি" else "Purchase", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showStarterDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("open_starter_catalog_btn"),
                    ) {
                        Icon(Icons.Outlined.LibraryAdd, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isBn) "ক্যাটালগ" else "Catalog", maxLines = 1)
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateView(
                    title = if (strings.isBn) "কোনো ওষুধ যোগ করা হয়নি" else "No Medicines Yet",
                    subtitle = if (strings.isBn) "বাংলাদেশের ২১,৬৪৮+ ওষুধের ক্যাটালগ থেকে সার্চ করে সহজে যোগ করুন অথবা নতুন ওষুধ লিখুন।" else "Search & import from 21,648+ BD medicines or add a medicine manually.",
                    actionLabel = if (strings.isBn) "বাংলাদেশের ওষুধ ক্যাটালগ" else "Open BD Medicine Catalog",
                    onAction = { showStarterDialog = true },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { med ->
                        val medBatches = batchesByMed[med.id].orEmpty()
                        val validQty = validQtyByMed[med.id] ?: 0
                        val low = validQty < med.minStockQty
                        val expanded = expandedMedId == med.id

                        Surface(
                            onClick = { expandedMedId = if (expanded) null else med.id },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${med.name} ${med.strength}".trim(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        RackLocatorBadge(
                                            rackLocation = med.rackLocation,
                                            isBn = strings.isBn,
                                            onClick = { editingMedicine = med; showForm = true },
                                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                                        )
                                        Text(
                                            listOfNotNull(med.genericName.takeIf { it.isNotBlank() }, med.company.takeIf { it.isNotBlank() }, med.dosageForm).joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (med.unitsPerStrip > 1) {
                                            Text(
                                                "${med.unitsPerStrip}/${strings.stripUnit}" +
                                                    if (med.stripsPerBox > 1) " • ${med.stripsPerBox}/${strings.boxUnit}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (med.barcode.isNotBlank()) {
                                            Text("Barcode: ${med.barcode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    StatusPill(
                                        text = if (med.unitsPerStrip > 1 && validQty > 0) {
                                            "${FormatUtils.formatStockBreakdown(validQty, med.unitsPerStrip, med.stripsPerBox, strings.isBn)}"
                                        } else {
                                            "${if (strings.isBn) "স্টক" else "Qty"}: $validQty"
                                        },
                                        bg = if (low) AmberContainer else EmeraldContainer,
                                        fg = if (low) OnAmberContainer else OnEmeraldContainer,
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Buy: ${FormatUtils.money(med.defaultPurchasePrice)}  •  Sell: ${FormatUtils.money(med.defaultSellingPrice)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Row {
                                        IconButton(onClick = { editingMedicine = med; showForm = true }) {
                                            Icon(Icons.Outlined.Edit, strings.edit, modifier = Modifier.size(20.dp))
                                        }
                                        if (isOwner) {
                                            IconButton(onClick = { archiveTarget = med }) {
                                                Icon(Icons.Outlined.DeleteOutline, strings.delete, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                                if (expanded) {
                                    HorizontalDivider()
                                    if (medBatches.isEmpty()) {
                                        Text(
                                            if (strings.isBn) "কোনো সক্রিয় ব্যাচ নেই। ক্রয় এন্ট্রি থেকে স্টক যোগ করুন।" else "No active batches. Record a purchase to add stock.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        medBatches.forEach { b ->
                                            Row(
                                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text("Batch ${b.batchNumber} • Qty ${b.qtyRemaining}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                                    Text("Buy ${FormatUtils.money(b.purchasePrice)} / Sell ${FormatUtils.money(b.sellingPrice)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                ExpiryBadge(b.expiryDate, strings.isBn)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { editingMedicine = null; showForm = true },
            icon = { Icon(Icons.Outlined.Add, null) },
            text = { Text(if (strings.isBn) "ওষুধ যোগ" else "Add Medicine") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_medicine_fab"),
        )
    }

    if (showStarterDialog) {
        StarterCatalogDialog(
            existingMedicines = medicines,
            strings = strings,
            onImport = { selected ->
                onImportStarter(selected) { showStarterDialog = false }
            },
            onDismiss = { showStarterDialog = false },
        )
    }

    if (showForm) {
        val base = editingMedicine ?: MedicineEntity(id = "", name = "")
        var name by remember(base) { mutableStateOf(base.name) }
        var generic by remember(base) { mutableStateOf(base.genericName) }
        var company by remember(base) { mutableStateOf(base.company) }
        var strength by remember(base) { mutableStateOf(base.strength) }
        var form by remember(base) { mutableStateOf(base.dosageForm.ifBlank { "Tablet" }) }
        var barcode by remember(base) { mutableStateOf(base.barcode) }
        var rack by remember(base) { mutableStateOf(base.rackLocation) }
        var category by remember(base) { mutableStateOf(base.category.ifBlank { "General" }) }
        var unit by remember(base) { mutableStateOf(base.unit.ifBlank { "Piece" }) }
        var unitsPerStrip by remember(base) { mutableStateOf(base.unitsPerStrip.coerceAtLeast(1).toString()) }
        var stripsPerBox by remember(base) { mutableStateOf(base.stripsPerBox.coerceAtLeast(1).toString()) }
        var buyPrice by remember(base) { mutableStateOf(if (base.defaultPurchasePrice > 0) base.defaultPurchasePrice.toString() else "") }
        var sellPrice by remember(base) { mutableStateOf(if (base.defaultSellingPrice > 0) base.defaultSellingPrice.toString() else "") }
        var minStock by remember(base) { mutableStateOf(base.minStockQty.toString()) }

        LaunchedEffect(scannedBarcodeForForm) {
            if (!scannedBarcodeForForm.isNullOrBlank()) {
                barcode = scannedBarcodeForForm
                onConsumeScannedBarcode()
            }
        }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (base.id.isBlank()) (if (strings.isBn) "নতুন ওষুধ যোগ করুন" else "Add New Medicine") else (if (strings.isBn) "ওষুধ সম্পাদনা" else "Edit Medicine")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Brand Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("med_name_input"))
                    OutlinedTextField(value = generic, onValueChange = { generic = it }, label = { Text("Generic Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = strength, onValueChange = { strength = it }, label = { Text("Strength (500mg)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text("Barcode") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { onOpenBarcodeScan(false) },
                                modifier = Modifier.testTag("med_form_scan_barcode_btn"),
                            ) {
                                Icon(Icons.Outlined.QrCodeScanner, strings.liveScanBarcode, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = rack,
                        onValueChange = { rack = it },
                        label = {
                            Text(
                                if (strings.isBn) "মেডিসিন লোকেটর — র‍্যাক (যেমন: A-02, B-01)"
                                else "Medicine Locator — Rack (e.g. A-02, B-01)",
                            )
                        },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.LocationOn, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.fillMaxWidth().testTag("med_rack_input"),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allKnownRacks) { r ->
                            val tokens = rack.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            val isSelected = tokens.any { it.equals(r, ignoreCase = true) }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    rack = if (isSelected) {
                                        tokens.filterNot { it.equals(r, ignoreCase = true) }.joinToString(", ")
                                    } else {
                                        (tokens + r).joinToString(", ")
                                    }
                                },
                                label = { Text(r) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Text("Dosage Form", style = MaterialTheme.typography.labelSmall)
                    var formExpanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { formExpanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(form)
                        }
                        DropdownMenu(expanded = formExpanded, onDismissRequest = { formExpanded = false }) {
                            DOSAGE_FORMS.forEach { d ->
                                DropdownMenuItem(
                                    text = { Text(d) },
                                    onClick = {
                                        form = d
                                        if (d in listOf("Syrup", "Suspension", "Drop", "Ointment", "Inhaler", "Injection", "Saline")) {
                                            unitsPerStrip = "1"
                                            stripsPerBox = "1"
                                        } else if (unitsPerStrip == "1" && base.id.isBlank()) {
                                            unitsPerStrip = "10"
                                            stripsPerBox = "10"
                                        }
                                        formExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = unitsPerStrip,
                            onValueChange = { unitsPerStrip = it.filter(Char::isDigit) },
                            label = { Text(if (strings.isBn) "পিস/পাতা" else "Pcs / Strip") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("med_units_per_strip_input"),
                        )
                        OutlinedTextField(
                            value = stripsPerBox,
                            onValueChange = { stripsPerBox = it.filter(Char::isDigit) },
                            label = { Text(if (strings.isBn) "পাতা/বক্স" else "Strips / Box") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("med_strips_per_box_input"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = buyPrice, onValueChange = { buyPrice = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text("Purchase/Pc (৳)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true, modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = sellPrice, onValueChange = { sellPrice = FormatUtils.sanitizeDecimalInput(it) },
                            label = { Text("Selling/Pc (৳)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true, modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = minStock, onValueChange = { minStock = it.filter(Char::isDigit) },
                        label = { Text("Minimum Stock Alert Qty (pcs)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMedicine(
                            base.copy(
                                name = name,
                                genericName = generic,
                                company = company,
                                strength = strength,
                                dosageForm = form,
                                barcode = barcode,
                                rackLocation = rack.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", "),
                                category = category,
                                unit = unit,
                                unitsPerStrip = unitsPerStrip.toIntOrNull()?.coerceAtLeast(1) ?: 10,
                                stripsPerBox = stripsPerBox.toIntOrNull()?.coerceAtLeast(1) ?: 10,
                                defaultPurchasePrice = buyPrice.toDoubleOrNull() ?: 0.0,
                                defaultSellingPrice = sellPrice.toDoubleOrNull() ?: 0.0,
                                minStockQty = minStock.toIntOrNull() ?: 10,
                            ),
                        ) { showForm = false }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_medicine_btn"),
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showForm = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancel) }
            },
        )
    }

    archiveTarget?.let { med ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            title = { Text(if (strings.isBn) "ওষুধ বাদ দেবেন?" else "Remove Medicine?") },
            text = {
                Text(
                    if (strings.isBn) "${med.name} ${med.strength} সক্রিয় তালিকা থেকে সরিয়ে ফেলা হবে। পুরোনো বিল ও হিসাব অক্ষুণ্ণ থাকবে।"
                    else "${med.name} ${med.strength} will be archived from the active list. Past invoices remain intact.",
                )
            },
            confirmButton = {
                Button(
                    onClick = { onArchiveMedicine(med.id); archiveTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { archiveTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancel) }
            },
        )
    }
}
