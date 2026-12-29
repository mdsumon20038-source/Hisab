package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import com.example.data.local.BackupHistoryEntity
import com.example.data.local.ShopProfileEntity
import com.example.data.remote.BackupChunkCodec
import com.example.data.remote.CloudBackupSnapshot
import com.example.ui.components.SectionHeader
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.TealPrimary
import com.example.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    profile: ShopProfileEntity?,
    userEmail: String,
    isOwner: Boolean,
    isSyncing: Boolean,
    autoBackupEnabled: Boolean = true,
    autoBackupPending: Boolean = false,
    autoBackupLimitReached: Boolean = false,
    cloudBackups: List<CloudBackupSnapshot>,
    cloudError: String?,
    backupHistory: List<BackupHistoryEntity>,
    fontScale: Float,
    largeButtons: Boolean,
    strings: AppStrings,
    onLanguageChange: (String) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onLargeButtonsChange: (Boolean) -> Unit,
    onSaveProfile: (ShopProfileEntity) -> Unit,
    onAutoBackupToggle: (Boolean) -> Unit = {},
    onCloudBackup: () -> Unit,
    onRestoreCloudBackup: (CloudBackupSnapshot) -> Unit,
    onExportLocalJson: suspend () -> Pair<String, Int>,
    onImportLocalJson: (String) -> Unit,
    onOpenReminderSettings: () -> Unit,
    onSignOut: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showEditProfile by remember { mutableStateOf(false) }

    val saveJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val (json, count) = onExportLocalJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    onFeedback("Exported $count records to local backup file.")
                } catch (e: Exception) {
                    onFeedback("Export failed: ${e.localizedMessage}")
                }
            }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!json.isNullOrBlank()) onImportLocalJson(json)
            } catch (e: Exception) {
                onFeedback("Could not read file: ${e.localizedMessage}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Language Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isBn) "ভাষা (Language)" else "Language (ভাষা)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = profile?.language != "en",
                            onClick = { onLanguageChange("bn") },
                            label = { Text("বাংলা (Default)") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_lang_bn"),
                        )
                        FilterChip(
                            selected = profile?.language == "en",
                            onClick = { onLanguageChange("en") },
                            label = { Text("English") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_lang_en"),
                        )
                    }
                }
            }
        }

        // Custom Easy-Read / Large Text & Button Mode Card
        item {
            val pct = (fontScale * 100).toInt()
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder(),
                modifier = Modifier.fillMaxWidth().testTag("settings_easy_read_card"),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.FormatSize, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (strings.isBn) "বড় লেখা ও সহজ পড়া মোড" else "Easy Read & Large Text",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        text = if (strings.isBn)
                            "কম আলোয় বা বয়স্ক দোকানদারদের জন্য লেখার সাইজ নিজের মতো বড় করুন।"
                        else
                            "Customize text size and button height for comfortable reading.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val presets = listOf(
                            1.00f to (if (strings.isBn) "স্বাভাবিক" else "Normal"),
                            1.12f to (if (strings.isBn) "বড়" else "Large"),
                            1.25f to (if (strings.isBn) "আরও বড়" else "XL"),
                            1.35f to (if (strings.isBn) "সর্বোচ্চ" else "Max"),
                        )
                        presets.forEach { (value, label) ->
                            FilterChip(
                                selected = kotlin.math.abs(fontScale - value) < 0.04f,
                                onClick = { onFontScaleChange(value) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("settings_font_preset_$value"),
                            )
                        }
                    }

                    Slider(
                        value = fontScale,
                        onValueChange = onFontScaleChange,
                        valueRange = 1.00f..1.35f,
                        steps = 6,
                        modifier = Modifier.fillMaxWidth().testTag("settings_font_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (strings.isBn) "বড় বাটন মোড" else "Large Button Mode",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = if (strings.isBn) "বিলিং ও অ্যাকশন বাটন আরও উঁচু ও সহজ হবে" else "Taller touch-friendly action buttons",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = largeButtons,
                            onCheckedChange = onLargeButtonsChange,
                            modifier = Modifier.testTag("settings_large_buttons_switch"),
                        )
                    }

                    // Live preview box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Napa Extend 665mg", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    text = if (strings.isBn) "র‍্যাক: A-02 • ৳২.০০" else "Rack: A-02 • ৳2.00",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = {},
                                modifier = Modifier.heightIn(min = if (largeButtons) 58.dp else 48.dp),
                            ) {
                                Text(if (strings.isBn) "+যোগ" else "+Add")
                            }
                        }
                    }
                }
            }
        }

        // Pharmacy Profile Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(profile?.pharmacyName?.ifBlank { strings.appName } ?: strings.appName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        if (isOwner) {
                            TextButton(onClick = { showEditProfile = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(strings.edit)
                            }
                        }
                    }
                    Text("Owner: ${profile?.ownerName ?: "—"} • Mobile: ${profile?.mobile ?: "—"}")
                    Text("Address: ${profile?.address ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Account: $userEmail • Currency: BDT (৳)", style = MaterialTheme.typography.bodySmall, color = TealPrimary)
                }
            }
        }

        // Expiry Reminders Shortcut
        item {
            Surface(
                onClick = onOpenReminderSettings,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(if (strings.isBn) "কাস্টম মেয়াদ রিমাইন্ডার সেটিংস" else "Custom Expiry Reminders", fontWeight = FontWeight.Bold)
                            Text("90, 60, 30, 7d • Alarm • Daily report time", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
        }

        // Sync, Cloud Backup & Local Export/Import
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val statusText = when {
                        isSyncing -> if (strings.isBn) "সিঙ্ক হচ্ছে..." else "Syncing..."
                        autoBackupLimitReached -> if (strings.isBn) "ক্লাউড সীমা পার" else "Size Limit"
                        autoBackupEnabled && autoBackupPending -> if (strings.isBn) "অপেক্ষমাণ" else "Pending"
                        (profile?.lastBackupAt ?: 0L) > 0L -> if (strings.isBn) "সুরক্ষিত" else "Synced"
                        else -> if (strings.isBn) "শুধু ফোন" else "Local Only"
                    }
                    val statusColor = when {
                        autoBackupLimitReached -> MaterialTheme.colorScheme.error
                        autoBackupEnabled && autoBackupPending -> MaterialTheme.colorScheme.tertiary
                        (profile?.lastBackupAt ?: 0L) > 0L -> EmeraldSuccess
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isBn) "ব্যাকআপ ও ক্লাউড সিঙ্ক" else "Backup & Cloud Sync", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (autoBackupEnabled) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                    contentDescription = null,
                                    tint = if (autoBackupEnabled) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column {
                                    Text(
                                        text = if (strings.isBn) "অটো ক্লাউড ব্যাকআপ" else "Auto Cloud Backup",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    val subText = when {
                                        !autoBackupEnabled -> if (strings.isBn) "বন্ধ আছে — চালু করলে প্রতিটি পরিবর্তনের পর অটো ব্যাকআপ নেবে" else "Off — enable for automatic backup after every change"
                                        autoBackupLimitReached -> if (strings.isBn) "ডাটা ক্লাউড সীমা পার হয়েছে — নিচে Export JSON নিন" else "Data exceeded cloud storage limit — use Export JSON below"
                                        isSyncing -> if (strings.isBn) "ক্লাউডে ব্যাকআপ আপলোড হচ্ছে..." else "Uploading backup to cloud..."
                                        autoBackupPending -> if (strings.isBn) "অপেক্ষমাণ — ইন্টারনেট পেলেই অটো আপলোড হবে" else "Pending — uploads automatically when online"
                                        else -> if (strings.isBn) "বড় ডাটা অটো ভেঙে ও কম্প্রেস করে সেভ হয় (সর্বশেষ ৩টি)" else "Auto-compresses & splits large backups (keeps latest 3)"
                                    }
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (autoBackupLimitReached) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = autoBackupEnabled,
                                onCheckedChange = onAutoBackupToggle,
                                enabled = isOwner,
                                modifier = Modifier.testTag("auto_cloud_backup_switch"),
                            )
                        }
                    }
                    val lastBackupAt = profile?.lastBackupAt ?: 0L
                    if (lastBackupAt > 0L) {
                        Text(
                            text = if (strings.isBn) "সর্বশেষ সফল ব্যাকআপ: ${FormatUtils.dateTime(lastBackupAt)}" else "Last successful backup: ${FormatUtils.dateTime(lastBackupAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    cloudError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = onCloudBackup,
                        enabled = !isSyncing && isOwner,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cloud_backup_now_btn"),
                    ) {
                        if (isSyncing) CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.backupNow)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { saveJsonLauncher.launch("pharmacy_backup_${FormatUtils.isoDate(System.currentTimeMillis())}.json") },
                            enabled = isOwner,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_local_backup_btn"),
                        ) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { openJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                            enabled = isOwner,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("import_local_backup_btn"),
                        ) {
                            Icon(Icons.Outlined.UploadFile, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore File")
                        }
                    }
                }
            }
        }

        if (cloudBackups.isNotEmpty()) {
            item { SectionHeader(title = "Cloud Snapshots") }
            items(cloudBackups, key = { it.id }) { snap ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = CardDefaults.outlinedCardBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        val manifest = remember(snap.payloadJson) { BackupChunkCodec.parseManifest(snap.payloadJson) }
                        val partHint = when {
                            manifest != null && manifest.isMultiPart -> if (strings.isBn) " • ${manifest.chunkIds.size} অংশ" else " • ${manifest.chunkIds.size} parts"
                            manifest != null -> if (strings.isBn) " • কম্প্রেসড" else " • compressed"
                            else -> ""
                        }
                        Column(Modifier.weight(1f)) {
                            Text(snap.label, fontWeight = FontWeight.SemiBold)
                            Text("${snap.itemCount} records • ${snap.medicineCount} meds • ${snap.invoiceCount} inv$partHint", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = { onRestoreCloudBackup(snap) }, enabled = isOwner && !isSyncing, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(strings.restore)
                        }
                    }
                }
            }
        }

        if (backupHistory.isNotEmpty()) {
            item { SectionHeader(title = "Backup History") }
            items(backupHistory.take(10), key = { it.id }) { entry ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${entry.type} • ${entry.status}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                            Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(FormatUtils.date(entry.createdAt), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("sign_out_btn"),
            ) {
                Icon(Icons.Outlined.Logout, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.signOut)
            }
        }
    }

    if (showEditProfile && profile != null) {
        var name by remember { mutableStateOf(profile.pharmacyName) }
        var owner by remember { mutableStateOf(profile.ownerName) }
        var mobile by remember { mutableStateOf(profile.mobile) }
        var address by remember { mutableStateOf(profile.address) }
        var pin by remember { mutableStateOf(profile.ownerPin) }
        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("Edit Shop Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Pharmacy Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = owner, onValueChange = { owner = it }, label = { Text("Owner Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = mobile, onValueChange = { mobile = it }, label = { Text("Mobile") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(6) }, label = { Text("Owner PIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveProfile(profile.copy(pharmacyName = name.trim(), ownerName = owner.trim(), mobile = mobile.trim(), address = address.trim(), ownerPin = pin.ifBlank { "1234" }))
                    showEditProfile = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showEditProfile = false }) { Text(strings.cancel) } },
        )
    }
}
