package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.core.content.ContextCompat
import com.example.data.local.BatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.remote.MatchedPrescriptionLine
import com.example.data.remote.PrescriptionLineItem
import com.example.data.remote.PrescriptionMatcher
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.ui.viewmodel.PrescriptionUiState
import com.example.util.FormatUtils
import java.util.UUID

private data class PrescriptionDraftRow(
    val rowId: String,
    val aiLine: PrescriptionLineItem,
    val medicine: MedicineEntity?,
    val alternatives: List<MedicineEntity>,
    val availableQty: Int,
    val unitPrice: Double,
    val qty: Int,
    val checked: Boolean,
    val isManual: Boolean,
)

@Composable
fun PrescriptionReaderDialog(
    state: PrescriptionUiState,
    medicines: List<MedicineEntity>,
    batches: List<BatchEntity>,
    strings: AppStrings,
    onImageSelected: (Bitmap) -> Unit,
    onAddItemsToBill: (List<Pair<MedicineEntity, Int>>) -> Unit,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isBn = strings.isBn
    var cameraNotice by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<PrescriptionDraftRow>>(emptyList()) }
    var unreadableCount by remember { mutableIntStateOf(0) }
    var warningNote by remember { mutableStateOf("") }
    var manualQuery by remember { mutableStateOf("") }
    var replaceTargetRowId by remember { mutableStateOf<String?>(null) }

    val todayStart = remember { FormatUtils.startOfToday() }
    val (validStockByMed, priceByMed) = remember(batches, todayStart) {
        val stockMap = HashMap<String, Int>()
        val earliestExpMap = HashMap<String, Long>()
        val priceMap = HashMap<String, Double>()
        for (b in batches) {
            if (b.qtyRemaining <= 0 || FormatUtils.isExpiredAt(b.expiryDate, todayStart)) continue
            stockMap[b.medicineId] = (stockMap[b.medicineId] ?: 0) + b.qtyRemaining
            val prevExp = earliestExpMap[b.medicineId]
            if (prevExp == null || b.expiryDate < prevExp) {
                earliestExpMap[b.medicineId] = b.expiryDate
                priceMap[b.medicineId] = b.sellingPrice
            }
        }
        stockMap to priceMap
    }

    // Populate editable review list whenever a new AI scan succeeds
    LaunchedEffect(state) {
        if (state is PrescriptionUiState.Success) {
            val matched: List<MatchedPrescriptionLine> = PrescriptionMatcher.matchAll(
                scanResult = state.result,
                medicines = medicines,
                validStockByMed = validStockByMed,
                priceByMed = priceByMed,
            )
            rows = matched.map { m ->
                val rawQty = m.aiLine.suggestedQty
                val initialQty = when {
                    rawQty > 0 && m.availableQty > 0 -> rawQty.coerceAtMost(m.availableQty)
                    rawQty > 0 -> rawQty
                    else -> 1
                }
                PrescriptionDraftRow(
                    rowId = m.id,
                    aiLine = m.aiLine,
                    medicine = m.matchedMedicine,
                    alternatives = m.alternatives,
                    availableQty = m.availableQty,
                    unitPrice = m.displayPrice,
                    qty = initialQty.coerceAtLeast(1),
                    checked = m.defaultChecked,
                    isManual = false,
                )
            }
            unreadableCount = state.result.unreadableCount
            warningNote = state.result.warningNote
            replaceTargetRowId = null
        } else if (state is PrescriptionUiState.Loading) {
            rows = emptyList()
            unreadableCount = 0
            warningNote = ""
            replaceTargetRowId = null
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            cameraNotice = null
            onImageSelected(bitmap)
        }
    }

    val launchCameraSafely = {
        try {
            cameraNotice = null
            cameraLauncher.launch(null)
        } catch (_: SecurityException) {
            cameraNotice = if (isBn)
                "ক্যামেরা অনুমতি প্রয়োজন। অনুমতি দিন অথবা গ্যালারি থেকে প্রেসক্রিপশনের ছবি নিন।"
            else
                "Camera permission is required. Please allow access or pick a photo from Gallery."
        } catch (_: ActivityNotFoundException) {
            cameraNotice = if (isBn)
                "এই ডিভাইসে ক্যামেরা পাওয়া যায়নি। গ্যালারি ব্যবহার করুন।"
            else
                "No camera app available. Please pick a photo from Gallery."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCameraSafely()
        } else {
            cameraNotice = if (isBn)
                "ক্যামেরা অনুমতি দেওয়া হয়নি। সেটিংস থেকে অনুমতি দিন অথবা গ্যালারি ব্যবহার করুন।"
            else
                "Camera permission denied. Enable it in Settings or choose from Gallery."
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            cameraNotice = null
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { onImageSelected(it) }
                }
            } catch (_: Exception) {
                cameraNotice = if (isBn) "ছবি খোলা যায়নি। অন্য ছবি চেষ্টা করুন।" else "Could not open image. Please try another photo."
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) manualQuery = spoken
        }
    }

    val manualMatches = remember(manualQuery, medicines) {
        val q = manualQuery.trim().lowercase()
        if (q.isBlank()) emptyList()
        else medicines.filter {
            it.name.lowercase().contains(q) ||
                it.genericName.lowercase().contains(q) ||
                it.company.lowercase().contains(q) ||
                it.barcode.lowercase().contains(q) ||
                it.rackLocation.lowercase().contains(q)
        }.take(6)
    }

    val readyRows = rows.filter { it.checked && it.medicine != null && it.availableQty > 0 }
    val estimatedTotal = readyRows.sumOf { it.unitPrice * it.qty }

    val assignMedicineToRow: (String, MedicineEntity) -> Unit = { targetId, med ->
        val stock = validStockByMed[med.id] ?: 0
        val price = priceByMed[med.id]?.takeIf { it > 0.0 } ?: med.defaultSellingPrice
        rows = rows.map { r ->
            if (r.rowId == targetId) {
                r.copy(
                    medicine = med,
                    availableQty = stock,
                    unitPrice = price,
                    qty = if (stock > 0) r.qty.coerceIn(1, stock) else r.qty,
                    checked = stock > 0,
                )
            } else {
                r
            }
        }
    }

    val addOrMergeManualMedicine: (MedicineEntity) -> Unit = { med ->
        val targetId = replaceTargetRowId
        if (targetId != null) {
            assignMedicineToRow(targetId, med)
            replaceTargetRowId = null
            manualQuery = ""
        } else {
            val stock = validStockByMed[med.id] ?: 0
            val price = priceByMed[med.id]?.takeIf { it > 0.0 } ?: med.defaultSellingPrice
            val existing = rows.firstOrNull { it.medicine?.id == med.id }
            if (existing != null) {
                rows = rows.map { r ->
                    if (r.rowId == existing.rowId) {
                        val nextQty = if (stock > 0) (r.qty + 1).coerceAtMost(stock) else r.qty + 1
                        r.copy(qty = nextQty, checked = stock > 0)
                    } else {
                        r
                    }
                }
            } else {
                rows = rows + PrescriptionDraftRow(
                    rowId = "man_${UUID.randomUUID().toString().take(8)}",
                    aiLine = PrescriptionLineItem(
                        rawText = med.name,
                        medicineName = med.name,
                        strength = med.strength,
                        dosageForm = med.dosageForm,
                        suggestedQty = 1,
                        confidence = "HIGH",
                    ),
                    medicine = med,
                    alternatives = emptyList(),
                    availableQty = stock,
                    unitPrice = price,
                    qty = 1,
                    checked = stock > 0,
                    isManual = true,
                )
            }
            manualQuery = ""
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = if (isBn) "AI প্রেসক্রিপশন রিডার" else "AI Prescription Reader",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            )
                            Text(
                                text = if (isBn) "যেটুকু বোঝা যাবে + বাকি ম্যানুয়ালি যোগ করুন" else "Auto-read legible items + add rest manually",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("rx_close_btn")) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.close)
                    }
                }
                HorizontalDivider()

                // Scrollable Body
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Honest BD handwriting notice
                    item {
                        Surface(
                            color = AmberContainer.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = OnAmberContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (isBn)
                                        "ডাক্তারের হাতের লেখা প্যাঁচানো বা ঝাপসা হলে AI আন্দাজ করবে না। যেটুকু সঠিক বোঝা যাবে তা মিলিয়ে নিন, আর বাকি ওষুধগুলো নিচ থেকে ম্যানুয়ালি যোগ করুন।"
                                    else
                                        "AI won't guess illegible handwriting. Review matched medicines below and manually add any remaining items right here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnAmberContainer,
                                )
                            }
                        }
                    }

                    // Camera + Gallery buttons
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) launchCameraSafely()
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("rx_camera_btn"),
                            ) {
                                Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isBn) "ছবি তুলুন" else "Camera")
                            }
                            OutlinedButton(
                                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("rx_gallery_btn"),
                            ) {
                                Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isBn) "গ্যালারি" else "Gallery")
                            }
                        }
                    }

                    // Camera permission/error notice
                    cameraNotice?.let { notice ->
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = notice,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }

                    // AI State Feedback
                    when (state) {
                        is PrescriptionUiState.Loading -> {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = if (isBn) "প্রেসক্রিপশন পড়া হচ্ছে..." else "Reading prescription...",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        )
                                    }
                                }
                            }
                        }
                        is PrescriptionUiState.Error -> {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = state.message,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                        else -> {}
                    }

                    // Unreadable lines notice + AI warning note
                    if (unreadableCount > 0 || warningNote.isNotBlank()) {
                        item {
                            Surface(
                                color = AlertRedContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (unreadableCount > 0) {
                                        Text(
                                            text = if (isBn)
                                                "⚠️ আরও $unreadableCount টি ওষুধের লেখা অস্পষ্ট — নিচ থেকে ম্যানুয়ালি যোগ করুন।"
                                            else
                                                "⚠️ $unreadableCount more line(s) looked unreadable — please add them manually below.",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                            color = OnAlertRedContainer,
                                        )
                                    }
                                    if (warningNote.isNotBlank()) {
                                        Text(
                                            text = warningNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OnAlertRedContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Manual search & add remaining medicines RIGHT HERE
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (replaceTargetRowId != null) {
                                        if (isBn) "কোন ওষুধটি বসাবেন সার্চ করুন:" else "Search replacement medicine:"
                                    } else {
                                        if (isBn) "বাকি ওষুধ ম্যানুয়ালি যোগ করুন" else "Add remaining medicines manually"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                                if (replaceTargetRowId != null) {
                                    TextButton(
                                        onClick = { replaceTargetRowId = null },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(strings.cancel)
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = manualQuery,
                                onValueChange = { manualQuery = it },
                                placeholder = {
                                    Text(
                                        text = if (isBn) "ওষুধের নাম, জেনেরিক বা র‍্যাক..." else "Search name, generic or rack...",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (manualQuery.isNotBlank()) {
                                            IconButton(onClick = { manualQuery = "" }) {
                                                Icon(Icons.Outlined.Clear, strings.cancel)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                runCatching {
                                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isBn) "bn-BD" else "en-US")
                                                        putExtra(RecognizerIntent.EXTRA_PROMPT, if (isBn) "ওষুধের নাম বলুন" else "Speak medicine name")
                                                    }
                                                    voiceLauncher.launch(intent)
                                                }.onFailure {
                                                    onFeedback(if (isBn) "ভয়েস সার্চ চালু নেই" else "Voice search unavailable")
                                                }
                                            },
                                            modifier = Modifier.testTag("rx_manual_voice_btn"),
                                        ) {
                                            Icon(Icons.Outlined.Mic, contentDescription = strings.voiceSearch)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().testTag("rx_manual_search_input"),
                            )

                            if (manualQuery.isNotBlank()) {
                                if (manualMatches.isEmpty()) {
                                    Text(
                                        text = if (isBn) "এই নামে কোনো ওষুধ পাওয়া যায়নি।" else "No matching medicine found.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    manualMatches.forEach { med ->
                                        val stk = validStockByMed[med.id] ?: 0
                                        val prc = priceByMed[med.id]?.takeIf { it > 0.0 } ?: med.defaultSellingPrice
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Text(
                                                        text = "${med.name} ${med.strength}".trim(),
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (med.rackLocation.isNotBlank()) {
                                                        RackLocatorBadge(rackLocation = med.rackLocation, isBn = isBn)
                                                    }
                                                    Text(
                                                        text = if (stk > 0) "${FormatUtils.money(prc)} • ${if (isBn) "স্টক: $stk" else "Stock: $stk"}"
                                                        else "${FormatUtils.money(prc)} • ${if (isBn) "স্টক শেষ" else "Out of stock"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (stk > 0) MaterialTheme.colorScheme.onSurfaceVariant else AlertRed,
                                                    )
                                                }
                                                FilledTonalButton(
                                                    onClick = { addOrMergeManualMedicine(med) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp).testTag("rx_manual_add_${med.id}"),
                                                ) {
                                                    Text(
                                                        text = if (replaceTargetRowId != null) {
                                                            if (isBn) "বসান" else "Pick"
                                                        } else {
                                                            if (isBn) "+যোগ" else "+Add"
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Draft list header
                    if (rows.isNotEmpty()) {
                        item {
                            Text(
                                text = if (isBn) "শনাক্ত ও যোগ করা ওষুধ (${rows.size})" else "Matched & Added Medicines (${rows.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    // Detected & Manually added rows
                    items(rows, key = { it.rowId }) { row ->
                        val med = row.medicine
                        val (badgeText, badgeBg, badgeFg) = when {
                            row.isManual -> Triple(
                                if (isBn) "ম্যানুয়াল" else "MANUAL",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            row.aiLine.confidence == "HIGH" -> Triple(
                                if (isBn) "নিশ্চিত" else "CLEAR",
                                EmeraldContainer,
                                OnEmeraldContainer,
                            )
                            row.aiLine.confidence == "MEDIUM" -> Triple(
                                if (isBn) "যাচাই করুন" else "CHECK",
                                AmberContainer,
                                OnAmberContainer,
                            )
                            else -> Triple(
                                if (isBn) "অস্পষ্ট" else "UNCLEAR",
                                AlertRedContainer,
                                OnAlertRedContainer,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (replaceTargetRowId == row.rowId)
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            else MaterialTheme.colorScheme.surface,
                            border = CardDefaults.outlinedCardBorder(),
                            modifier = Modifier.fillMaxWidth().testTag("rx_row_${row.rowId}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Checkbox(
                                        checked = row.checked && med != null && row.availableQty > 0,
                                        enabled = med != null && row.availableQty > 0,
                                        onCheckedChange = { isChecked ->
                                            rows = rows.map { r ->
                                                if (r.rowId == row.rowId) r.copy(checked = isChecked) else r
                                            }
                                        },
                                        modifier = Modifier.testTag("rx_check_${row.rowId}"),
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            StatusPill(text = badgeText, bg = badgeBg, fg = badgeFg)
                                            if (row.aiLine.dosageNote.isNotBlank()) {
                                                Text(
                                                    text = row.aiLine.dosageNote,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (med != null) {
                                            Text(
                                                text = "${med.name} ${med.strength}".trim(),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            )
                                            if (med.rackLocation.isNotBlank()) {
                                                RackLocatorBadge(rackLocation = med.rackLocation, isBn = isBn)
                                            }
                                            Text(
                                                text = if (row.availableQty > 0) {
                                                    "${FormatUtils.money(row.unitPrice)} • ${if (isBn) "স্টক: ${row.availableQty}" else "Stock: ${row.availableQty}"}"
                                                } else {
                                                    "${FormatUtils.money(row.unitPrice)} • ${if (isBn) "স্টক শেষ (বিল থেকে বাদ)" else "Out of stock"}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (row.availableQty > 0) MaterialTheme.colorScheme.onSurfaceVariant else AlertRed,
                                            )
                                        } else {
                                            Text(
                                                text = row.aiLine.medicineName.ifBlank { row.aiLine.rawText },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            )
                                            Text(
                                                text = if (isBn) "দোকানের তালিকায় মেলেনি — ম্যানুয়ালি বাছুন" else "Not matched in stock — pick manually",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AlertRed,
                                            )
                                        }
                                        if (!row.isManual && row.aiLine.rawText.isNotBlank() && row.aiLine.rawText != med?.name) {
                                            Text(
                                                text = if (isBn) "লেখা: ${row.aiLine.rawText}" else "Written: ${row.aiLine.rawText}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { rows = rows.filterNot { it.rowId == row.rowId } },
                                        modifier = Modifier.testTag("rx_remove_${row.rowId}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = if (isBn) "বাদ দিন" else "Remove",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                // Alternative suggestions chips
                                if (row.alternatives.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(row.alternatives, key = { it.id }) { alt ->
                                            AssistChip(
                                                onClick = { assignMedicineToRow(row.rowId, alt) },
                                                label = { Text("${alt.name} ${alt.strength}".trim(), maxLines = 1) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            )
                                        }
                                    }
                                }

                                // Stepper + Change Medicine action
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TextButton(
                                        onClick = {
                                            replaceTargetRowId = row.rowId
                                            manualQuery = row.aiLine.medicineName.takeIf { it.isNotBlank() } ?: ""
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("rx_replace_${row.rowId}"),
                                    ) {
                                        Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (med != null) {
                                                if (isBn) "বদলান" else "Change"
                                            } else {
                                                if (isBn) "খুঁজে বসান" else "Match"
                                            },
                                        )
                                    }
                                    if (med != null && row.availableQty > 0) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    rows = rows.map { r ->
                                                        if (r.rowId == row.rowId) r.copy(qty = (r.qty - 1).coerceAtLeast(1)) else r
                                                    }
                                                },
                                            ) {
                                                Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "-")
                                            }
                                            Text(
                                                text = "${row.qty}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.padding(horizontal = 4.dp),
                                            )
                                            IconButton(
                                                onClick = {
                                                    rows = rows.map { r ->
                                                        if (r.rowId == row.rowId) r.copy(qty = (r.qty + 1).coerceAtMost(r.availableQty)) else r
                                                    }
                                                },
                                            ) {
                                                Icon(Icons.Outlined.AddCircleOutline, contentDescription = "+")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state is PrescriptionUiState.Idle && rows.isEmpty()) {
                        item {
                            Text(
                                text = if (isBn)
                                    "প্রেসক্রিপশনের ছবি তুলুন অথবা সরাসরি উপরের সার্চ বার থেকে ওষুধ যোগ করুন।"
                                else
                                    "Snap a prescription photo or search medicines manually above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }

                // Sticky bottom bar
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "${readyRows.size} টি ওষুধ নির্বাচিত" else "${readyRows.size} selected",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = FormatUtils.money(estimatedTotal),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Button(
                        onClick = {
                            val itemsToAdd = readyRows.mapNotNull { r ->
                                val m = r.medicine ?: return@mapNotNull null
                                m to r.qty
                            }
                            if (itemsToAdd.isNotEmpty()) {
                                onAddItemsToBill(itemsToAdd)
                            }
                        },
                        enabled = readyRows.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 50.dp).testTag("rx_add_all_to_bill_btn"),
                    ) {
                        Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "বিলে যোগ করুন" else "Add to Bill",
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
