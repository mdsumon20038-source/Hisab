package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.EmeraldSuccess
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

@Composable
fun BarcodeScannerDialog(
    strings: AppStrings,
    continuousMode: Boolean = false,
    onBarcodeScanned: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var lastScanned by remember { mutableStateOf<String?>(null) }
    var lastScanTimeMs by remember { mutableLongStateOf(0L) }
    var manualCode by remember { mutableStateOf("") }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionDenied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_QR_CODE,
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    val cameraController = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        }
    }

    DisposableEffect(barcodeScanner) {
        onDispose {
            try {
                cameraController.clearImageAnalysisAnalyzer()
                cameraController.unbind()
            } catch (_: Exception) {
            }
            try {
                barcodeScanner.close()
            } catch (_: Exception) {
            }
        }
    }

    val notifyBeep: () -> Unit = remember {
        {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                tone.release()
            } catch (_: Exception) {
            }
        }
    }

    val handleDetected: (String) -> Unit = { raw ->
        val code = raw.trim()
        val now = System.currentTimeMillis()
        if (code.isNotEmpty() && (code != lastScanned || now - lastScanTimeMs > 1800L)) {
            lastScanned = code
            lastScanTimeMs = now
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            notifyBeep()
            onBarcodeScanned(code)
            if (!continuousMode) {
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBn) "লাইভ বারকোড স্ক্যানার" else "Live Barcode Scanner",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = if (continuousMode) {
                                if (strings.isBn) "একটার পর একটা ওষুধের বারকোড ক্যামেরার সামনে ধরুন।"
                                else "Hold medicine barcodes in front of the camera to keep adding."
                            } else {
                                if (strings.isBn) "ফ্রেমের ভেতরে বারকোড ধরুন — অটো স্ক্যান হবে।"
                                else "Align barcode inside the box to scan automatically."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, strings.close)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(Color.Black, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (hasCameraPermission && cameraError == null) {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("barcode_camera_preview"),
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                    controller = cameraController
                                    try {
                                        val executor = ContextCompat.getMainExecutor(ctx)
                                        cameraController.setImageAnalysisAnalyzer(
                                            executor,
                                            MlKitAnalyzer(
                                                listOf(barcodeScanner),
                                                CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                                                executor,
                                            ) { result: MlKitAnalyzer.Result? ->
                                                val value = result?.getValue(barcodeScanner)
                                                val code = value?.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                                if (!code.isNullOrBlank()) {
                                                    handleDetected(code)
                                                }
                                            },
                                        )
                                        cameraController.bindToLifecycle(lifecycleOwner)
                                    } catch (e: Exception) {
                                        cameraError = e.localizedMessage ?: "Camera unavailable"
                                    }
                                }
                            },
                        )

                        // Scanning guide overlay
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val boxW = size.width * 0.72f
                            val boxH = size.height * 0.48f
                            val left = (size.width - boxW) / 2f
                            val top = (size.height - boxH) / 2f
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.85f),
                                topLeft = Offset(left, top),
                                size = Size(boxW, boxH),
                                cornerRadius = CornerRadius(24f, 24f),
                                style = Stroke(width = 5f),
                            )
                            drawLine(
                                color = EmeraldSuccess,
                                start = Offset(left + 20f, size.height / 2f),
                                end = Offset(left + boxW - 20f, size.height / 2f),
                                strokeWidth = 4f,
                                blendMode = BlendMode.SrcOver,
                            )
                        }

                        // Torch toggle
                        IconButton(
                            onClick = {
                                torchOn = !torchOn
                                try {
                                    cameraController.enableTorch(torchOn)
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .testTag("barcode_torch_btn"),
                        ) {
                            Icon(
                                imageVector = if (torchOn) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                                contentDescription = if (strings.isBn) "ফ্ল্যাশলাইট" else "Flashlight",
                                tint = if (torchOn) Color.Yellow else Color.White,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Outlined.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = when {
                                    cameraError != null -> if (strings.isBn)
                                        "এই ডিভাইসে ক্যামেরা চালু করা যায়নি।"
                                    else
                                        "Camera unavailable on this device."
                                    permissionDenied -> if (strings.isBn)
                                        "ক্যামেরা অনুমতি দেওয়া হয়নি। নিচে হাতে বারকোড লিখুন অথবা অনুমতি দিন।"
                                    else
                                        "Camera permission denied. Grant access or type the barcode below."
                                    else -> if (strings.isBn)
                                        "ক্যামেরা অনুমতি প্রয়োজন..."
                                    else
                                        "Camera permission required..."
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (cameraError == null) {
                                Button(
                                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(if (strings.isBn) "অনুমতি দিন" else "Allow Camera")
                                }
                            }
                        }
                    }
                }

                lastScanned?.let { code ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${if (strings.isBn) "স্ক্যান হয়েছে" else "Last scanned"}: $code",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        label = {
                            Text(if (strings.isBn) "বা হাতে বারকোড লিখুন" else "Or type barcode")
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("barcode_manual_input"),
                    )
                    Button(
                        onClick = {
                            if (manualCode.isNotBlank()) {
                                val submitted = manualCode.trim()
                                manualCode = ""
                                handleDetected(submitted)
                            }
                        },
                        enabled = manualCode.isNotBlank(),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("barcode_manual_submit"),
                    ) {
                        Text(if (strings.isBn) "যোগ" else "Use")
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
                ) {
                    Text(strings.close)
                }
            }
        }
    }
}
