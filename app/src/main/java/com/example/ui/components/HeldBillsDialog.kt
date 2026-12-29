package com.example.ui.components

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.repository.HeldBillDraft
import com.example.ui.i18n.AppStrings
import com.example.util.FormatUtils

@Composable
fun HeldBillsDialog(
    hasActiveCart: Boolean,
    activeCartCount: Int,
    activeCartTotal: Double,
    heldBills: List<HeldBillDraft>,
    strings: AppStrings,
    onHoldCurrent: (String) -> Unit,
    onResumeBill: (String) -> Unit,
    onDeleteBill: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isBn = strings.isBn
    var draftNote by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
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
                    ) {
                        Icon(Icons.Outlined.PauseCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = if (isBn) "হোল্ড / ড্রাফট বিল" else "Held / Draft Bills",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            )
                            Text(
                                text = if (isBn) "অ্যাপ বন্ধ হলেও সব ড্রাফট নিরাপদ থাকে" else "Saved locally even if app closes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.close)
                    }
                }
                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (hasActiveCart) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                border = CardDefaults.outlinedCardBorder(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (isBn)
                                            "বর্তমান বিল ($activeCartCount টি • ${FormatUtils.money(activeCartTotal)}) ড্রাফট রাখুন"
                                        else
                                            "Hold current bill ($activeCartCount items • ${FormatUtils.money(activeCartTotal)})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    )
                                    OutlinedTextField(
                                        value = draftNote,
                                        onValueChange = { draftNote = it },
                                        placeholder = {
                                            Text(if (isBn) "কাস্টমারের নাম/নোট (ঐচ্ছিক)" else "Customer name/note (optional)")
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("hold_bill_label_input"),
                                    )
                                    Button(
                                        onClick = {
                                            onHoldCurrent(draftNote.trim())
                                            draftNote = ""
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("confirm_hold_bill_btn"),
                                    ) {
                                        Icon(Icons.Outlined.PauseCircleOutline, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isBn) "ড্রাফট রেখে নতুন বিল শুরু করুন" else "Hold & Start New Sale")
                                    }
                                }
                            }
                        }
                    }

                    if (heldBills.isEmpty()) {
                        item {
                            Text(
                                text = if (isBn)
                                    "এখনো কোনো ড্রাফট বিল জমা নেই।"
                                else
                                    "No held draft bills right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        }
                    } else {
                        items(heldBills, key = { it.id }) { draft ->
                            val previewNames = draft.items.take(3).joinToString(", ") { it.medicineName }
                            val moreCount = (draft.items.size - 3).coerceAtLeast(0)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = CardDefaults.outlinedCardBorder(),
                                modifier = Modifier.fillMaxWidth().testTag("held_bill_card_${draft.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = draft.label.ifBlank {
                                                    if (isBn) "ড্রাফট বিল" else "Draft Bill"
                                                },
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${FormatUtils.dateTime(draft.createdAt)} • ${draft.itemCount} ${if (isBn) "টি আইটেম" else "items"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = FormatUtils.money(draft.totalAmount),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(
                                        text = if (moreCount > 0) "$previewNames +$moreCount" else previewNames,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Button(
                                            onClick = { onResumeBill(draft.id) },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("resume_held_${draft.id}"),
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isBn) "বিল চালু করুন" else "Resume Bill")
                                        }
                                        IconButton(
                                            onClick = { onDeleteBill(draft.id) },
                                            modifier = Modifier.testTag("delete_held_${draft.id}"),
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = strings.delete,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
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
}
