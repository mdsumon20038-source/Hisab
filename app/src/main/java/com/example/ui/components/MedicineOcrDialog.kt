package com.example.ui.components

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.data.remote.MedicineOcrResult
import com.example.ui.i18n.AppStrings
import com.example.ui.viewmodel.OcrUiState

@Composable
fun MedicineOcrDialog(
    ocrState: OcrUiState,
    strings: AppStrings,
    onImageSelected: (android.graphics.Bitmap) -> Unit,
    onConfirmed: (MedicineOcrResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var cameraNotice by remember { mutableStateOf<String?>(null) }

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
            cameraNotice = if (strings.isBn)
                "ক্যামেরা অনুমতি প্রয়োজন। অনুগ্রহ করে অনুমতি দিন অথবা গ্যালারি থেকে ছবি নির্বাচন করুন।"
            else
                "Camera permission is required. Please allow access or pick a photo from Gallery."
        } catch (_: ActivityNotFoundException) {
            cameraNotice = if (strings.isBn)
                "এই ডিভাইসে ক্যামেরা অ্যাপ পাওয়া যায়নি। গ্যালারি থেকে ছবি নির্বাচন করুন।"
            else
                "No camera app available on this device. Please select a photo from Gallery."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            launchCameraSafely()
        } else {
            cameraNotice = if (strings.isBn)
                "ক্যামেরা অনুমতি দেওয়া হয়নি। সেটিংস থেকে অনুমতি দিন অথবা গ্যালারি ব্যবহার করুন।"
            else
                "Camera permission denied. Enable it in Settings or choose a photo from Gallery."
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
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (strings.isBn) "ওষুধের পাতা OCR স্ক্যানার" else "Medicine Strip OCR Scanner",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = if (strings.isBn)
                        "ওষুধের পাতা বা বক্সের ছবি তুলুন। সংরক্ষণের আগে প্রতিটি তথ্য যাচাই করুন।"
                    else
                        "Capture or pick a medicine strip photo. Always verify extracted fields before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                launchCameraSafely()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ocr_camera_btn"),
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isBn) "ক্যামেরা" else "Camera")
                    }
                    OutlinedButton(
                        onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ocr_gallery_btn"),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isBn) "গ্যালারি" else "Gallery")
                    }
                }

                cameraNotice?.let { notice ->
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

                when (ocrState) {
                    is OcrUiState.Idle -> {}
                    is OcrUiState.Loading -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(if (strings.isBn) "ছবি বিশ্লেষণ করা হচ্ছে..." else "Reading medicine label...")
                        }
                    }
                    is OcrUiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                text = ocrState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    is OcrUiState.Success -> {
                        var name by remember(ocrState) { mutableStateOf(ocrState.result.medicineName) }
                        var generic by remember(ocrState) { mutableStateOf(ocrState.result.genericName) }
                        var strength by remember(ocrState) { mutableStateOf(ocrState.result.strength) }
                        var company by remember(ocrState) { mutableStateOf(ocrState.result.company) }
                        var batch by remember(ocrState) { mutableStateOf(ocrState.result.batchNumber) }
                        var mfg by remember(ocrState) { mutableStateOf(ocrState.result.mfgDate) }
                        var expiry by remember(ocrState) { mutableStateOf(ocrState.result.expiryDate) }
                        var barcode by remember(ocrState) { mutableStateOf(ocrState.result.barcode) }

                        if (ocrState.result.confidenceNote.isNotBlank()) {
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    text = ocrState.result.confidenceNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Medicine Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = generic, onValueChange = { generic = it }, label = { Text("Generic Name") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = strength, onValueChange = { strength = it }, label = { Text("Strength") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company") }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = batch, onValueChange = { batch = it }, label = { Text("Batch No") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = expiry, onValueChange = { expiry = it }, label = { Text("Expiry (YYYY-MM-DD)") }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = mfg, onValueChange = { mfg = it }, label = { Text("Mfg Date") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = barcode, onValueChange = { barcode = it }, label = { Text("Barcode") }, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                onConfirmed(
                                    MedicineOcrResult(name, generic, strength, company, batch, mfg, expiry, barcode, ocrState.result.confidenceNote),
                                )
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ocr_confirm_btn"),
                        ) {
                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isBn) "যাচাইকৃত তথ্য ব্যবহার করুন" else "Use Verified Details")
                        }
                    }
                }

                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(strings.close)
                }
            }
        }
    }
}
