package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.ShopProfileEntity
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.AlertRed
import com.example.ui.theme.MonoFontFamily
import com.example.util.FormatUtils
import com.example.util.InvoiceFormat
import com.example.util.InvoiceGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InvoicePreviewDialog(
    profile: ShopProfileEntity,
    invoice: SaleInvoiceEntity,
    items: List<SaleItemEntity>,
    strings: AppStrings,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf(InvoiceFormat.THERMAL_80MM) }
    var isExporting by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (strings.isBn) "ক্যাশ মেমো / ইনভয়েস" else "Cash Memo / Invoice",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_invoice_dialog")) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.close)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = format == InvoiceFormat.THERMAL_80MM,
                        onClick = { format = InvoiceFormat.THERMAL_80MM },
                        label = { Text("Thermal 80mm") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = format == InvoiceFormat.A4,
                        onClick = { format = InvoiceFormat.A4 },
                        label = { Text("A4 Invoice") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }

                // Paper receipt preview
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = profile.pharmacyName.ifBlank { "Pharmacy Smart Manager" },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFF0B6E69),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (profile.address.isNotBlank()) {
                        Text(
                            text = profile.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF49605E),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (profile.mobile.isNotBlank()) {
                        Text(
                            text = "Mob: ${profile.mobile}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF49605E),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    HorizontalDivider(color = Color(0xFFCBD5E1), modifier = Modifier.padding(vertical = 4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(invoice.invoiceNumber, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFF0F1F1E), style = MaterialTheme.typography.bodySmall)
                        Text(FormatUtils.dateTime(invoice.createdAt), color = Color(0xFF49605E), style = MaterialTheme.typography.bodySmall)
                    }
                    if (invoice.customerName.isNotBlank()) {
                        Text(
                            "${if (strings.isBn) "ক্রেতা" else "Customer"}: ${invoice.customerName} ${invoice.customerPhone}".trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF0F1F1E),
                        )
                    }
                    HorizontalDivider(color = Color(0xFFCBD5E1), modifier = Modifier.padding(vertical = 4.dp))
                    items.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(item.medicineName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFF0F1F1E))
                                Text("B:${item.batchNumber} • ${item.quantity} × ${FormatUtils.money(item.unitPrice)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF49605E))
                            }
                            Text(FormatUtils.money(item.lineTotal), fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F1F1E))
                        }
                    }
                    HorizontalDivider(color = Color(0xFFCBD5E1), modifier = Modifier.padding(vertical = 4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.subtotal, color = Color(0xFF49605E), style = MaterialTheme.typography.bodySmall)
                        Text(FormatUtils.money(invoice.subtotal), fontFamily = MonoFontFamily, color = Color(0xFF0F1F1E), style = MaterialTheme.typography.bodySmall)
                    }
                    if (invoice.discountAmount > 0.0) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(strings.discount, color = Color(0xFF49605E), style = MaterialTheme.typography.bodySmall)
                            Text("-${FormatUtils.money(invoice.discountAmount)}", fontFamily = MonoFontFamily, color = Color(0xFF0F1F1E), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.grandTotal, fontWeight = FontWeight.Bold, color = Color(0xFF0B6E69), style = MaterialTheme.typography.titleMedium)
                        Text(FormatUtils.money(invoice.grandTotal), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = Color(0xFF0B6E69), style = MaterialTheme.typography.titleMedium)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.paid, color = Color(0xFF15803D), style = MaterialTheme.typography.bodySmall)
                        Text(FormatUtils.money(invoice.paidAmount), fontFamily = MonoFontFamily, color = Color(0xFF15803D), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.due, color = if (invoice.dueAmount > 0) AlertRed else Color(0xFF49605E), style = MaterialTheme.typography.bodySmall)
                        Text(FormatUtils.money(invoice.dueAmount), fontFamily = MonoFontFamily, color = if (invoice.dueAmount > 0) AlertRed else Color(0xFF49605E), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "${strings.paymentMethod}: ${FormatUtils.paymentMethodLabel(invoice.paymentMethod, strings.isBn)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF49605E),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (strings.isBn) "ধন্যবাদ! সুস্থ থাকুন, আবার আসবেন।" else "Thank you for your purchase!",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF49605E),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Action buttons row 1
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isExporting,
                        onClick = {
                            if (isExporting) return@OutlinedButton
                            isExporting = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        InvoiceGenerator.savePngToGallery(context, profile, invoice, items, format, strings.isBn)
                                    }
                                    result
                                        .onSuccess { onFeedback(it) }
                                        .onFailure { onFeedback(it.localizedMessage ?: "PNG save failed") }
                                } finally {
                                    isExporting = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_invoice_png"),
                    ) {
                        Icon(Icons.Outlined.Image, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.savePng, maxLines = 1)
                    }
                    OutlinedButton(
                        enabled = !isExporting,
                        onClick = {
                            if (isExporting) return@OutlinedButton
                            isExporting = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        InvoiceGenerator.savePdfToDownloads(context, profile, invoice, items, format, strings.isBn)
                                    }
                                    result
                                        .onSuccess { onFeedback(it) }
                                        .onFailure { onFeedback(it.localizedMessage ?: "PDF save failed") }
                                } finally {
                                    isExporting = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_invoice_pdf"),
                    ) {
                        Icon(Icons.Outlined.PictureAsPdf, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.downloadPdf, maxLines = 1)
                    }
                }
                // Action buttons row 2
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            InvoiceGenerator.shareViaWhatsApp(context, profile, invoice, items, format, strings.isBn)
                                .onFailure { onFeedback(it.localizedMessage ?: "Share failed") }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("share_invoice_whatsapp"),
                    ) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.shareWhatsApp, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            InvoiceGenerator.printInvoice(context, profile, invoice, items, format, strings.isBn)
                                .onFailure { onFeedback(it.localizedMessage ?: "Print failed") }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("print_invoice_btn"),
                    ) {
                        Icon(Icons.Outlined.Print, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.printInvoice, maxLines = 1)
                    }
                }
            }
        }
    }
}
