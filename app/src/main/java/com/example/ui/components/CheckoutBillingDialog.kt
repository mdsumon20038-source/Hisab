package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineEntity
import com.example.data.repository.CartItemDraft
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.FormatUtils

@Composable
fun CheckoutBillingDialog(
    cart: List<CartItemDraft>,
    medById: Map<String, MedicineEntity>,
    validStockByMed: Map<String, Int>,
    customers: List<CustomerEntity>,
    matchingCustomers: List<CustomerEntity>,
    subtotal: Double,
    invoiceDiscountText: String,
    paymentMethod: String,
    effectivePaymentMethod: String,
    grandTotal: Double,
    effectivePaid: Double,
    dueAmount: Double,
    bakiAmountText: String,
    expandCustomerDueSection: Boolean,
    selectedCustomer: CustomerEntity?,
    customerNameInput: String,
    customerPhoneInput: String,
    autoNextSale: Boolean,
    strings: AppStrings,
    onUpdateCartQty: (batchId: String, newQty: Int) -> Unit,
    onRemoveCartItem: (batchId: String) -> Unit,
    onDiscountChange: (String) -> Unit,
    onPaymentMethodSelect: (String) -> Unit,
    onToggleCustomerDueSection: () -> Unit,
    onOpenCustomerPicker: () -> Unit,
    onSelectCustomer: (CustomerEntity) -> Unit,
    onCustomerPhoneChange: (String) -> Unit,
    onCustomerNameChange: (String) -> Unit,
    onBakiAmountChange: (String) -> Unit,
    onFullBakiClick: () -> Unit,
    onConfirm: () -> Unit,
    onDeleteBill: () -> Unit,
    onSaveDraft: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val totalPieces = remember(cart) { cart.sumOf { it.quantity } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 560.dp)
                .heightIn(max = 780.dp)
                .testTag("checkout_billing_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (strings.isBn) "বিল যাচাই ও সম্পন্ন করুন" else "Review & Complete Sale",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = if (strings.isBn) {
                                "${cart.size} টি ওষুধ • মোট $totalPieces পিস"
                            } else {
                                "${cart.size} medicines • $totalPieces pieces total"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.close)
                    }
                }

                HorizontalDivider()

                // Scrollable Body: All added medicines + Payment + Optional Customer/Due + Totals
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (strings.isBn) "নির্বাচিত ওষুধের তালিকা" else "Selected Medicines",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )

                    cart.forEach { item ->
                        key(item.batchId) {
                            CheckoutCartItemCard(
                                item = item,
                                medicine = medById[item.medicineId],
                                totalValidStock = validStockByMed[item.medicineId] ?: item.availableQty,
                                strings = strings,
                                onUpdateCartQty = onUpdateCartQty,
                                onRemoveCartItem = onRemoveCartItem,
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    // Discount & Payment method
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.subtotal, style = MaterialTheme.typography.bodyMedium)
                        Text(FormatUtils.money(subtotal), fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedTextField(
                        value = invoiceDiscountText,
                        onValueChange = { onDiscountChange(FormatUtils.sanitizeDecimalInput(it)) },
                        label = { Text("${strings.discount} (৳)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("checkout_discount_input"),
                    )

                    // Collapsible Customer Name, Phone & Due (Baki) card
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (dueAmount > 0.009) AlertRedContainer.copy(alpha = 0.25f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = CardDefaults.outlinedCardBorder(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = onToggleCustomerDueSection,
                                color = Color.Transparent,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkout_customer_due_toggle"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PersonAddAlt,
                                            contentDescription = null,
                                            tint = if (dueAmount > 0.009) AlertRed else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column {
                                            Text(
                                                text = if (strings.isBn) "কাস্টমারের নাম, ফোন ও বাকি (ঐচ্ছিক)" else "Customer Name, Phone & Due (Optional)",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            )
                                            if (!expandCustomerDueSection && (selectedCustomer != null || customerNameInput.isNotBlank() || dueAmount > 0.009)) {
                                                Text(
                                                    text = buildString {
                                                        append(selectedCustomer?.name ?: customerNameInput.ifBlank { customerPhoneInput })
                                                        if (dueAmount > 0.009) {
                                                            append(" • ${if (strings.isBn) "বাকি" else "Due"}: ${FormatUtils.money(dueAmount)}")
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (dueAmount > 0.009) AlertRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = if (expandCustomerDueSection) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = null,
                                    )
                                }
                            }

                            if (expandCustomerDueSection) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onOpenCustomerPicker,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Outlined.PersonSearch, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            selectedCustomer?.let {
                                                "${it.name} (${if (strings.isBn) "আগের বাকি" else "Due"}: ${FormatUtils.money(it.outstandingDue)})"
                                            } ?: (if (strings.isBn) "পুরোনো ক্রেতা বাছুন" else "Pick Saved Customer"),
                                        )
                                    }

                                    OutlinedTextField(
                                        value = selectedCustomer?.phone ?: customerPhoneInput,
                                        onValueChange = onCustomerPhoneChange,
                                        label = { Text(if (strings.isBn) "মোবাইল নম্বর" else "Phone Number") },
                                        leadingIcon = { Icon(Icons.Outlined.Phone, null, Modifier.size(18.dp)) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("checkout_customer_phone_input"),
                                    )

                                    OutlinedTextField(
                                        value = selectedCustomer?.name ?: customerNameInput,
                                        onValueChange = onCustomerNameChange,
                                        label = { Text(if (strings.isBn) "কাস্টমারের নাম" else "Customer Name") },
                                        leadingIcon = { Icon(Icons.Outlined.Person, null, Modifier.size(18.dp)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("checkout_customer_name_input"),
                                    )

                                    if (selectedCustomer == null && matchingCustomers.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(matchingCustomers, key = { it.id }) { match ->
                                                AssistChip(
                                                    onClick = { onSelectCustomer(match) },
                                                    label = {
                                                        Text("${match.name} • ${if (strings.isBn) "বাকি" else "Due"} ${FormatUtils.money(match.outstandingDue)}")
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp),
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
                                            value = bakiAmountText,
                                            onValueChange = onBakiAmountChange,
                                            label = { Text(if (strings.isBn) "কত টাকা বাকি? (৳)" else "Due Amount (৳)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f).testTag("checkout_baki_amount_input"),
                                        )
                                        FilledTonalButton(
                                            onClick = onFullBakiClick,
                                            modifier = Modifier.heightIn(min = 48.dp).testTag("checkout_full_baki_btn"),
                                        ) {
                                            Text(if (strings.isBn) "পুরো বাকি" else "Full Due")
                                        }
                                    }

                                    Text(
                                        text = if (strings.isBn) {
                                            if (dueAmount > 0.009) {
                                                val prevDue = selectedCustomer?.outstandingDue ?: 0.0
                                                if (prevDue > 0.0)
                                                    "এই বিল শেষে মোট বাকি হবে ${FormatUtils.money(prevDue + dueAmount)} (বাকি খাতায় অটো যোগ হবে)"
                                                else
                                                    "বাকি ${FormatUtils.money(dueAmount)} এই নাম ও নম্বরে বাকি খাতায় অটো যোগ হবে।"
                                            } else {
                                                "বাকি থাকলে টাকা লিখুন — বাকি খাতায় অটো যোগ হবে।"
                                            }
                                        } else {
                                            if (dueAmount > 0.009) "Due ${FormatUtils.money(dueAmount)} will be added automatically to the Due list."
                                            else "Enter due amount to auto-save in the Customers Due list."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dueAmount > 0.009) AlertRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Final Total Summary (মোট হিসাব)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = TealPrimaryDark,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (strings.isBn) "মোট হিসাব (${strings.grandTotal})" else strings.grandTotal,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                                Text(
                                    text = FormatUtils.money(grandTotal),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(strings.paid, color = Color.White, style = MaterialTheme.typography.bodySmall)
                                Text(FormatUtils.money(effectivePaid), color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    strings.due,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    FormatUtils.money(dueAmount),
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    if (autoNextSale) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Outlined.Bolt, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = if (strings.isBn) "নেক্সট সেল চালু — ইনভয়েস পপআপ স্কিপ হবে"
                                    else "Next Sale ON — skips invoice popup",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Fixed bottom action bar: Delete entire bill | Save draft | Confirm bill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onDeleteBill,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = maxOf(48.dp, LocalEasyReadConfig.current.primaryButtonMinHeight))
                            .testTag("checkout_delete_bill_btn"),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (strings.isBn) "পুরো বিল ডিলিট" else "Delete Bill",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onSaveDraft,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(0.85f)
                            .heightIn(min = maxOf(48.dp, LocalEasyReadConfig.current.primaryButtonMinHeight))
                            .testTag("checkout_save_draft_btn"),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Outlined.PauseCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (strings.isBn) "ড্রাফট" else "Draft",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = maxOf(48.dp, LocalEasyReadConfig.current.primaryButtonMinHeight))
                            .testTag("checkout_confirm_sale_btn"),
                    ) {
                        Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = strings.confirm,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutCartItemCard(
    item: CartItemDraft,
    medicine: MedicineEntity?,
    totalValidStock: Int,
    strings: AppStrings,
    onUpdateCartQty: (String, Int) -> Unit,
    onRemoveCartItem: (String) -> Unit,
) {
    var qtyInputText by remember(item.batchId) {
        mutableStateOf(item.quantity.toString())
    }

    // Keep text field synced when qty changes via -/+ buttons or external updates
    LaunchedEffect(item.quantity) {
        val currentParsed = qtyInputText.toIntOrNull()
        if (qtyInputText.isNotEmpty() && currentParsed != item.quantity) {
            qtyInputText = item.quantity.toString()
        }
    }

    val rackLocation = medicine?.rackLocation.orEmpty()
    val companyName = medicine?.company.orEmpty()
    val infoParts = remember(rackLocation, companyName, item.availableQty, totalValidStock, item.unitPrice, strings.isBn) {
        buildList {
            if (rackLocation.isNotBlank()) add(if (strings.isBn) "র‍্যাক: $rackLocation" else "Rack: $rackLocation")
            if (companyName.isNotBlank()) add(companyName)
            add(if (strings.isBn) "স্টক: ${item.availableQty}" else "Stock: ${item.availableQty}")
            add("${FormatUtils.money(item.unitPrice)}/${strings.pieceUnit}")
        }.joinToString(" • ")
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = CardDefaults.outlinedCardBorder(),
        modifier = Modifier.fillMaxWidth().testTag("checkout_item_card_${item.batchId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Row 1: Medicine name | - [qty] + | Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.medicineName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 4.dp),
                )

                // Compact inline - [typed qty] + right before delete
                IconButton(
                    onClick = { onUpdateCartQty(item.batchId, item.quantity - 1) },
                    modifier = Modifier.testTag("checkout_qty_minus_${item.batchId}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RemoveCircleOutline,
                        contentDescription = "Decrease",
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .width(42.dp)
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                ) {
                    BasicTextField(
                        value = qtyInputText,
                        onValueChange = { raw ->
                            val digits = raw.filter(Char::isDigit)
                            qtyInputText = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed > 0) {
                                onUpdateCartQty(item.batchId, parsed)
                                if (parsed > item.availableQty) {
                                    qtyInputText = item.availableQty.toString()
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .testTag("checkout_qty_input_${item.batchId}"),
                    )
                }

                IconButton(
                    onClick = { onUpdateCartQty(item.batchId, item.quantity + 1) },
                    modifier = Modifier.testTag("checkout_qty_plus_${item.batchId}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddCircleOutline,
                        contentDescription = "Increase",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = { onRemoveCartItem(item.batchId) },
                    modifier = Modifier.testTag("checkout_remove_${item.batchId}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = strings.delete,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Row 2: Compact metadata (Rack • Company • Stock • Unit Price) & Line Total
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = infoParts,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                    text = FormatUtils.money(item.lineTotal),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
