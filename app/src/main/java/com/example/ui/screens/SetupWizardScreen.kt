package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ShopProfileEntity
import com.example.ui.components.HeroBannerHeader
import com.example.ui.i18n.AppStrings
import com.example.util.FormatUtils

@Composable
fun SetupWizardScreen(
    existingProfile: ShopProfileEntity,
    strings: AppStrings,
    onLanguageChange: (String) -> Unit,
    onSave: (ShopProfileEntity) -> Unit,
) {
    var pharmacyName by remember(existingProfile) { mutableStateOf(existingProfile.pharmacyName) }
    var ownerName by remember(existingProfile) { mutableStateOf(existingProfile.ownerName) }
    var logoUri by remember(existingProfile) { mutableStateOf(existingProfile.logoUri) }
    var address by remember(existingProfile) { mutableStateOf(existingProfile.address) }
    var mobile by remember(existingProfile) { mutableStateOf(existingProfile.mobile) }
    var email by remember(existingProfile) { mutableStateOf(existingProfile.email) }
    var language by remember(existingProfile) { mutableStateOf(existingProfile.language.ifBlank { "bn" }) }
    var openingDate by remember(existingProfile) { mutableStateOf(existingProfile.openingDate.ifBlank { FormatUtils.isoDate(System.currentTimeMillis()) }) }
    var ownerPin by remember(existingProfile) { mutableStateOf(existingProfile.ownerPin.ifBlank { "1234" }) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) logoUri = uri.toString()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HeroBannerHeader(
                title = if (strings.isBn) "আপনার ফার্মেসি সেটআপ করুন" else "Set Up Your Pharmacy",
                subtitle = if (strings.isBn)
                    "এই তথ্যগুলো স্বয়ংক্রিয়ভাবে আপনার প্রতিটি ক্যাশ মেমো / ইনভয়েসে দেখাবে।"
                else
                    "These details automatically appear on every printed and shared invoice.",
                badgeText = "BDT (৳) • ${if (language == "bn") "বাংলা" else "English"}",
            )

            // Language selection
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (strings.isBn) "ভাষা:" else "Language:", style = MaterialTheme.typography.titleSmall)
                FilterChip(
                    selected = language == "bn",
                    onClick = { language = "bn"; onLanguageChange("bn") },
                    label = { Text("বাংলা") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = language == "en",
                    onClick = { language = "en"; onLanguageChange("en") },
                    label = { Text("English") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }

            // Logo picker
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(68.dp),
                ) {
                    if (logoUri.isNotBlank()) {
                        AsyncImage(
                            model = logoUri,
                            contentDescription = "Pharmacy Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.LocalPharmacy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        }
                    }
                }
                OutlinedButton(
                    onClick = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("pick_logo_btn"),
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (strings.isBn) "ফার্মেসির লোগো দিন" else "Upload Pharmacy Logo")
                }
            }

            OutlinedTextField(
                value = pharmacyName,
                onValueChange = { pharmacyName = it; validationError = null },
                label = { Text(if (strings.isBn) "ফার্মেসির নাম *" else "Pharmacy Name *") },
                leadingIcon = { Icon(Icons.Outlined.Storefront, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("setup_pharmacy_name"),
            )
            OutlinedTextField(
                value = ownerName,
                onValueChange = { ownerName = it; validationError = null },
                label = { Text(if (strings.isBn) "মালিকের নাম *" else "Owner Name *") },
                leadingIcon = { Icon(Icons.Outlined.Person, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("setup_owner_name"),
            )
            OutlinedTextField(
                value = mobile,
                onValueChange = { mobile = it },
                label = { Text(if (strings.isBn) "মোবাইল নম্বর" else "Mobile Number") },
                leadingIcon = { Icon(Icons.Outlined.Phone, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("setup_mobile"),
            )
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(if (strings.isBn) "ঠিকানা" else "Address") },
                leadingIcon = { Icon(Icons.Outlined.LocationOn, null) },
                modifier = Modifier.fillMaxWidth().testTag("setup_address"),
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(if (strings.isBn) "ইমেইল (ঐচ্ছিক)" else "Email (Optional)") },
                leadingIcon = { Icon(Icons.Outlined.Email, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = openingDate,
                    onValueChange = { openingDate = it },
                    label = { Text(if (strings.isBn) "শুরুর তারিখ" else "Opening Date") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = ownerPin,
                    onValueChange = { if (it.length <= 6) ownerPin = it.filter(Char::isDigit) },
                    label = { Text(if (strings.isBn) "মালিক PIN" else "Owner PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (strings.isBn)
                            "ডিফল্ট মেয়াদ রিমাইন্ডার স্বয়ংক্রিয়ভাবে চালু হবে: ৯০, ৬০, ৩০ ও ৭ দিন • অ্যালার্ম ON • দৈনিক রিপোর্ট সকাল ০৯:০০ AM।"
                        else
                            "Default Expiry Reminders configured automatically: 90, 60, 30 & 7 days • Alarm ON • Daily report 09:00 AM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            validationError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    if (pharmacyName.isBlank() || ownerName.isBlank()) {
                        validationError = if (strings.isBn) "ফার্মেসির নাম ও মালিকের নাম অবশ্যই দিন।" else "Pharmacy name and Owner name are required."
                    } else {
                        onSave(
                            existingProfile.copy(
                                pharmacyName = pharmacyName.trim(),
                                ownerName = ownerName.trim(),
                                logoUri = logoUri,
                                address = address.trim(),
                                mobile = mobile.trim(),
                                email = email.trim(),
                                currency = "BDT",
                                currencySymbol = "৳",
                                language = language,
                                openingDate = openingDate.trim(),
                                ownerPin = ownerPin.ifBlank { "1234" },
                                setupDone = true,
                            ),
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("complete_setup_btn"),
            ) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (strings.isBn) "সেটআপ সম্পন্ন করে শুরু করুন" else "Finish Setup & Open Dashboard")
            }
        }
    }
}
