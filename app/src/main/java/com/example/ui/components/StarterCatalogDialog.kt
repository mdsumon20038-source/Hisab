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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.example.data.catalog.BdFullMedicineCatalog
import com.example.data.catalog.BdMedicineCatalog
import com.example.data.catalog.IndexedBdMedicine
import com.example.data.catalog.StarterMedicineTemplate
import com.example.data.local.MedicineEntity
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.OnEmeraldContainer
import com.example.util.FormatUtils

private val FULL_CATALOG_CATEGORIES = listOf(
    "All",
    "Pain & Fever",
    "Gastric",
    "Antibiotic",
    "Syrup & Cold",
    "Vitamin",
    "Allergy",
    "Diabetes",
    "Pressure",
    "Drops & Spray",
    "Ointment & Cream",
    "Injection",
    "Inhaler",
    "General",
)

@Composable
fun StarterCatalogDialog(
    existingMedicines: List<MedicineEntity>,
    strings: AppStrings,
    onImport: (List<MedicineEntity>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val existingKeys = remember(existingMedicines) {
        existingMedicines.map {
            "${it.name.trim().lowercase()}|${it.strength.trim().lowercase()}|${it.dosageForm.trim().lowercase()}"
        }.toSet()
    }

    var activeTab by remember { mutableStateOf(0) } // 0 = Common pack, 1 = Full BD CSV (21,648)

    // Common pack state
    val commonTemplates = remember { BdMedicineCatalog.commonMedicines }
    val commonCategories = remember { listOf("All") + commonTemplates.map { it.category }.distinct() }
    var commonSearch by remember { mutableStateOf("") }
    var commonCategory by remember { mutableStateOf("All") }
    var commonSelectedKeys by remember {
        mutableStateOf(
            commonTemplates.filter { it.key() !in existingKeys }.map { it.key() }.toSet(),
        )
    }

    // Full BD catalog state (lazy loaded from assets/bd_medicines.tsv on Dispatchers.IO)
    var fullEntries by remember { mutableStateOf<List<IndexedBdMedicine>?>(null) }
    var fullLoading by remember { mutableStateOf(false) }
    var fullError by remember { mutableStateOf<String?>(null) }
    var fullSearch by remember { mutableStateOf("") }
    var fullCategory by remember { mutableStateOf("All") }
    var fullSelectedMap by remember { mutableStateOf<Map<String, StarterMedicineTemplate>>(emptyMap()) }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && fullEntries == null && !fullLoading) {
            fullLoading = true
            fullError = null
            runCatching {
                BdFullMedicineCatalog.load(context)
            }.onSuccess { loaded ->
                fullEntries = loaded
                fullLoading = false
            }.onFailure { err ->
                fullError = err.localizedMessage ?: "Failed to load catalog"
                fullLoading = false
            }
        }
    }

    val filteredCommon = remember(commonSearch, commonCategory) {
        val q = commonSearch.trim().lowercase()
        commonTemplates.filter { item ->
            val catOk = commonCategory == "All" || item.category == commonCategory
            val qOk = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.genericName.lowercase().contains(q) ||
                item.company.lowercase().contains(q) ||
                item.category.lowercase().contains(q)
            catOk && qOk
        }
    }

    val selectableCommon = remember(filteredCommon, existingKeys) {
        filteredCommon.filter { it.key() !in existingKeys }
    }

    var filteredFull by remember { mutableStateOf<List<IndexedBdMedicine>>(emptyList()) }
    LaunchedEffect(fullEntries, fullSearch, fullCategory) {
        val entries = fullEntries ?: run {
            filteredFull = emptyList()
            return@LaunchedEffect
        }
        if (fullSearch.isNotEmpty()) delay(60)
        filteredFull = withContext(Dispatchers.Default) {
            BdFullMedicineCatalog.search(entries, fullSearch, fullCategory, limit = 60)
        }
    }

    val selectableFull = remember(filteredFull, existingKeys) {
        filteredFull.filter { it.key !in existingKeys }
    }

    val importCount = if (activeTab == 0) {
        commonSelectedKeys.count { it !in existingKeys }
    } else {
        fullSelectedMap.keys.count { it !in existingKeys }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBn) "বাংলাদেশের ওষুধ ক্যাটালগ" else "BD Medicine Catalog",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = if (strings.isBn)
                                "স্টক ০ হিসেবে যোগ হবে — ক্রয় এন্ট্রি থেকে স্টক যোগ করুন।"
                            else
                                "Imports with 0 stock — add real stock via Purchases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, strings.close)
                    }
                }

                TabRow(selectedTabIndex = activeTab) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = {
                            Text(
                                if (strings.isBn) "কমন (${commonTemplates.size})" else "Common (${commonTemplates.size})",
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("catalog_tab_common"),
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = {
                            val totalLabel = fullEntries?.size?.toString() ?: "21,648"
                            Text(
                                if (strings.isBn) "সকল ওষুধ ($totalLabel)" else "All BD ($totalLabel)",
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("catalog_tab_all_bd"),
                    )
                }

                if (activeTab == 0) {
                    OutlinedTextField(
                        value = commonSearch,
                        onValueChange = { commonSearch = it },
                        placeholder = {
                            Text(
                                if (strings.isBn) "ব্র্যান্ড, জেনেরিক বা কোম্পানি খুঁজুন..." else "Search brand, generic or company...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = {
                            if (commonSearch.isNotEmpty()) {
                                IconButton(onClick = { commonSearch = "" }) {
                                    Icon(Icons.Outlined.Clear, strings.cancel)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("starter_catalog_search"),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(commonCategories) { cat ->
                            FilterChip(
                                selected = commonCategory == cat,
                                onClick = { commonCategory = cat },
                                label = { Text(if (cat == "All" && strings.isBn) "সব" else cat) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (strings.isBn) "নির্বাচিত: $importCount টি" else "Selected: $importCount",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { commonSelectedKeys = commonSelectedKeys + selectableCommon.map { it.key() } },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (strings.isBn) "সব নিন" else "Select All")
                            }
                            TextButton(
                                onClick = { commonSelectedKeys = commonSelectedKeys - filteredCommon.map { it.key() }.toSet() },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (strings.isBn) "বাদ দিন" else "Clear")
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filteredCommon, key = { it.key() }) { tpl ->
                            val k = tpl.key()
                            val alreadyAdded = k in existingKeys
                            val checked = !alreadyAdded && k in commonSelectedKeys
                            CatalogMedicineRow(
                                template = tpl,
                                alreadyAdded = alreadyAdded,
                                checked = checked,
                                strings = strings,
                                onToggle = { next ->
                                    if (!alreadyAdded) {
                                        commonSelectedKeys = if (next) commonSelectedKeys + k else commonSelectedKeys - k
                                    }
                                },
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = fullSearch,
                        onValueChange = { fullSearch = it },
                        placeholder = {
                            Text(
                                if (strings.isBn) "নাম, পাওয়ার, জেনেরিক বা কোম্পানি (যেমন: Napa 500)" else "Search name, strength, generic or company...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = {
                            if (fullSearch.isNotEmpty()) {
                                IconButton(onClick = { fullSearch = "" }) {
                                    Icon(Icons.Outlined.Clear, strings.cancel)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("full_catalog_search"),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(FULL_CATALOG_CATEGORIES) { cat ->
                            FilterChip(
                                selected = fullCategory == cat,
                                onClick = { fullCategory = cat },
                                label = { Text(if (cat == "All" && strings.isBn) "সব" else cat) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = if (strings.isBn) "নির্বাচিত: $importCount টি" else "Selected: $importCount",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (fullEntries != null) {
                                Text(
                                    text = if (strings.isBn) {
                                        "দেখানো হচ্ছে ${filteredFull.size} টি (সার্চ করলে সাথে সাথে ফিল্টার হবে)"
                                    } else {
                                        "Showing top ${filteredFull.size} matches"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = {
                                    val updated = fullSelectedMap.toMutableMap()
                                    for (entry in selectableFull) {
                                        updated[entry.key] = entry.template
                                    }
                                    fullSelectedMap = updated
                                },
                                enabled = selectableFull.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (strings.isBn) "সব নিন" else "Select All")
                            }
                            TextButton(
                                onClick = { fullSelectedMap = emptyMap() },
                                enabled = fullSelectedMap.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(if (strings.isBn) "বাদ দিন" else "Clear")
                            }
                        }
                    }

                    when {
                        fullLoading -> {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator()
                                    Text(
                                        text = if (strings.isBn) "বাংলাদেশের ২১,৬৪৮ টি ওষুধ লোড হচ্ছে..." else "Loading 21,648 BD medicines...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        fullError != null -> {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = fullError.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        filteredFull.isEmpty() -> {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (strings.isBn) "এই নামে কোনো ওষুধ পাওয়া যায়নি।" else "No matching medicine found.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(filteredFull, key = { "${it.key}|${it.companyLower}" }) { entry ->
                                    val k = entry.key
                                    val alreadyAdded = k in existingKeys
                                    val checked = !alreadyAdded && k in fullSelectedMap
                                    CatalogMedicineRow(
                                        template = entry.template,
                                        alreadyAdded = alreadyAdded,
                                        checked = checked,
                                        strings = strings,
                                        onToggle = { next ->
                                            if (!alreadyAdded) {
                                                fullSelectedMap = if (next) {
                                                    fullSelectedMap + (k to entry.template)
                                                } else {
                                                    fullSelectedMap - k
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(strings.cancel)
                    }
                    Button(
                        onClick = {
                            val toImport = if (activeTab == 0) {
                                commonTemplates
                                    .filter { it.key() in commonSelectedKeys && it.key() !in existingKeys }
                                    .map { it.toEntity() }
                            } else {
                                fullSelectedMap
                                    .filterKeys { it !in existingKeys }
                                    .values
                                    .map { it.toEntity() }
                            }
                            onImport(toImport)
                        },
                        enabled = importCount > 0,
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("starter_catalog_import_btn"),
                    ) {
                        Icon(Icons.Outlined.PlaylistAddCheck, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (strings.isBn) "যোগ করুন ($importCount)" else "Import ($importCount)",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogMedicineRow(
    template: StarterMedicineTemplate,
    alreadyAdded: Boolean,
    checked: Boolean,
    strings: AppStrings,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        onClick = { if (!alreadyAdded) onToggle(!checked) },
        shape = RoundedCornerShape(12.dp),
        color = when {
            alreadyAdded -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            checked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.surface
        },
        border = CardDefaults.outlinedCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Checkbox(
                checked = alreadyAdded || checked,
                enabled = !alreadyAdded,
                onCheckedChange = { if (!alreadyAdded) onToggle(it) },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${template.name} ${template.strength}".trim(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(template.genericName, template.company, template.dosageForm)
                        .filter { it.isNotBlank() }
                        .joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (template.suggestedRack.isNotBlank()) {
                        RackLocatorBadge(rackLocation = template.suggestedRack, isBn = strings.isBn)
                    }
                    if (template.defaultSellingPrice > 0.0) {
                        Text(
                            text = FormatUtils.money(template.defaultSellingPrice),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    val packInfo = buildList {
                        if (template.unitsPerStrip > 1) add("${template.unitsPerStrip}/${strings.stripUnit}")
                        if (template.stripsPerBox > 1) add("${template.stripsPerBox} ${strings.stripUnit}/${strings.boxUnit}")
                    }.joinToString(" • ")
                    if (packInfo.isNotEmpty()) {
                        Text(
                            text = packInfo,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (alreadyAdded) {
                StatusPill(
                    text = if (strings.isBn) "আগেই আছে" else "Added",
                    bg = EmeraldContainer,
                    fg = OnEmeraldContainer,
                )
            }
        }
    }
}
