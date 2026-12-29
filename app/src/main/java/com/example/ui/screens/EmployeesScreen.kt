package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.example.data.local.AuditLogEntity
import com.example.data.local.EmployeeEntity
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.ui.viewmodel.ActiveSession
import com.example.util.FormatUtils

@Composable
fun EmployeesScreen(
    employees: List<EmployeeEntity>,
    auditLogs: List<AuditLogEntity>,
    session: ActiveSession,
    strings: AppStrings,
    onSaveEmployee: (EmployeeEntity, () -> Unit) -> Unit,
    onSwitchRole: (EmployeeEntity, String) -> Boolean,
) {
    val isOwner = session.role == "OWNER"
    var showAddDialog by remember { mutableStateOf(false) }
    var switchTarget by remember { mutableStateOf<EmployeeEntity?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isOwner) EmeraldContainer.copy(alpha = 0.6f) else AmberContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if (isOwner) Icons.Outlined.AdminPanelSettings else Icons.Outlined.Badge, null)
                        Column(Modifier.weight(1f)) {
                            Text("${session.actorName} • ${if (isOwner) strings.ownerMode else strings.employeeMode}", fontWeight = FontWeight.Bold)
                            Text(
                                if (isOwner) "Full access to reports, pricing, settings & backups" else "Restricted to sales, invoices & medicine search",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(title = strings.navEmployees) }
            items(employees, key = { it.id }) { emp ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = CardDefaults.outlinedCardBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(emp.name, fontWeight = FontWeight.Bold)
                            Text(emp.phone.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            StatusPill(
                                text = emp.role,
                                bg = if (emp.role == "OWNER") MintContainer else MaterialTheme.colorScheme.surfaceVariant,
                                fg = if (emp.role == "OWNER") OnMintContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = { switchTarget = emp },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(if (strings.isBn) "স্যুইচ" else "Switch") }
                    }
                }
            }

            item { SectionHeader(title = strings.auditLogs) }
            items(auditLogs.take(30), key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("${log.action} • ${log.performedBy} (${log.role})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        Text(log.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.dateTime(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (isOwner) {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Outlined.PersonAdd, null) },
                text = { Text(if (strings.isBn) "কর্মচারী যোগ" else "Add Staff") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add_employee_fab"),
            )
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (strings.isBn) "নতুন কর্মচারী" else "Add Employee Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = { if (it.length <= 6) pin = it.filter(Char::isDigit) }, label = { Text("4-Digit PIN *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveEmployee(EmployeeEntity(id = "", name = name, phone = phone, role = "EMPLOYEE", pinCode = pin.ifBlank { "0000" })) {
                            showAddDialog = false
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancel) } },
        )
    }

    switchTarget?.let { emp ->
        var pinInput by remember(emp.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { switchTarget = null },
            title = { Text("Switch to ${emp.name} (${emp.role})") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it.filter(Char::isDigit) },
                    label = { Text("Enter PIN (default owner PIN: 1234)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = { if (onSwitchRole(emp, pinInput)) switchTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(strings.confirm) }
            },
            dismissButton = { TextButton(onClick = { switchTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text(strings.cancel) } },
        )
    }
}
