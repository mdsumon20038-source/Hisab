package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.PharmacyDatabase
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.ShopProfileEntity
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.MedicineOcrRepository
import com.example.data.remote.MedicineOcrResult
import com.example.data.remote.PrescriptionScanRepository
import com.example.data.remote.configureAppCheck
import com.example.data.repository.PharmacyRepository
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.HeldBillsDialog
import com.example.ui.components.InvoicePreviewDialog
import com.example.ui.components.MedicineOcrDialog
import com.example.ui.components.PrescriptionReaderDialog
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.Strings
import com.example.ui.screens.*
import com.example.ui.theme.PharmacySmartTheme
import com.example.ui.viewmodel.PharmacyViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

data class NavItem(
    val route: String,
    val label: (AppStrings) -> String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val ALL_NAV_ITEMS = listOf(
    NavItem("pos", { it.navNewSale }, Icons.Outlined.PointOfSale, Icons.Filled.PointOfSale),
    NavItem("purchases", { it.navPurchases }, Icons.Outlined.AddShoppingCart, Icons.Filled.AddShoppingCart),
    NavItem("dashboard", { it.navDashboard }, Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    NavItem("expiry", { it.navExpiry }, Icons.Outlined.NotificationsActive, Icons.Filled.NotificationsActive),
    NavItem("medicines", { it.navMedicines }, Icons.Outlined.Medication, Icons.Filled.Medication),
    NavItem("stock", { it.navStock }, Icons.Outlined.Inventory2, Icons.Filled.Inventory2),
    NavItem("customers", { it.navCustomers }, Icons.Outlined.Groups, Icons.Filled.Groups),
    NavItem("suppliers", { it.navSuppliers }, Icons.Outlined.LocalShipping, Icons.Filled.LocalShipping),
    NavItem("history", { it.navHistory }, Icons.Outlined.ReceiptLong, Icons.Filled.ReceiptLong),
    NavItem("reports", { it.navReports }, Icons.Outlined.BarChart, Icons.Filled.BarChart),
    NavItem("employees", { it.navEmployees }, Icons.Outlined.AdminPanelSettings, Icons.Filled.AdminPanelSettings),
    NavItem("settings", { it.navSettings }, Icons.Outlined.Settings, Icons.Filled.Settings),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Step 1: Configure App Check with launch intent before UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            PharmacyAppRoot()
        }
    }
}

@Composable
private fun PharmacyAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var preAuthLanguage by remember { mutableStateOf("bn") } // Bangla default

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        PharmacySmartTheme(language = preAuthLanguage) {
            AuthScreen(
                language = preAuthLanguage,
                onLanguageChange = { preAuthLanguage = it },
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            )
        }
    } else {
        val user = currentUser!!
        val uid = user.uid
        key(uid) {
            AuthenticatedPharmacyApp(
                uid = uid,
                displayName = user.displayName ?: "Owner",
                email = user.email ?: "",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedPharmacyApp(
    uid: String,
    displayName: String,
    email: String,
) {
    val context = LocalContext.current
    val credentialManager = remember { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()

    val viewModel: PharmacyViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            addInitializer(PharmacyViewModel::class) {
                val appCtx = context.applicationContext
                val db = PharmacyDatabase.getInstance(appCtx)
                PharmacyViewModel(
                    appContext = appCtx,
                    userId = uid,
                    userDisplayName = displayName,
                    userEmail = email,
                    repository = PharmacyRepository(db),
                    cloudSync = FirestoreSyncRepository(appCtx),
                    ocrRepository = MedicineOcrRepository(),
                    prescriptionRepository = PrescriptionScanRepository(),
                )
            }
        },
    )

    val shopProfile by viewModel.shopProfile.collectAsStateWithLifecycle()
    val medicines by viewModel.medicines.collectAsStateWithLifecycle()
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val invoices by viewModel.invoices.collectAsStateWithLifecycle()
    val saleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val customerPayments by viewModel.customerPayments.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val supplierPayments by viewModel.supplierPayments.collectAsStateWithLifecycle()
    val returnsList by viewModel.returnsList.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val employees by viewModel.employees.collectAsStateWithLifecycle()
    val reminderSettings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val backupHistory by viewModel.backupHistory.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val cloudBackups by viewModel.cloudBackups.collectAsStateWithLifecycle()
    val cloudError by viewModel.cloudBackupsError.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val heldBills by viewModel.heldBills.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val largeButtons by viewModel.largeButtons.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()
    val autoBackupPending by viewModel.autoBackupPending.collectAsStateWithLifecycle()
    val autoBackupLimitReached by viewModel.autoBackupLimitReached.collectAsStateWithLifecycle()
    val ocrState by viewModel.ocrState.collectAsStateWithLifecycle()
    val prescriptionState by viewModel.prescriptionState.collectAsStateWithLifecycle()
    val lastCompletedInvoice by viewModel.lastCompletedInvoice.collectAsStateWithLifecycle()
    val autoNextSale by viewModel.autoNextSale.collectAsStateWithLifecycle()

    val language = shopProfile?.language?.ifBlank { "bn" } ?: "bn"
    val strings = Strings.forLang(language)
    val isOwner = session.role == "OWNER"

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.message.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    var currentRoute by remember { mutableStateOf("pos") }
    var prefillMedicineSearch by remember { mutableStateOf("") }
    var previewInvoice by remember { mutableStateOf<SaleInvoiceEntity?>(null) }
    var showOcrDialog by remember { mutableStateOf(false) }
    var showPrescriptionDialog by remember { mutableStateOf(false) }
    var showHeldBillsDialog by remember { mutableStateOf(false) }
    var ocrTargetRoute by remember { mutableStateOf("medicines") }
    var ocrPrefillResult by remember { mutableStateOf<MedicineOcrResult?>(null) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var barcodeMode by remember { mutableStateOf("pos") } // "pos", "med_search", "med_form", "purchase"
    var scannedBarcodeForMedForm by remember { mutableStateOf<String?>(null) }
    var scannedBarcodeForPurchase by remember { mutableStateOf<String?>(null) }
    var showMoreSheet by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)

    // Auto-open invoice preview right after completing a POS sale unless Auto Next Sale mode is ON
    LaunchedEffect(lastCompletedInvoice) {
        val completed = lastCompletedInvoice ?: return@LaunchedEffect
        viewModel.clearLastCompletedInvoice()
        if (autoNextSale) {
            scope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = if (strings.isBn)
                        "বিল ${completed.invoiceNumber} সম্পন্ন! পরের বিল শুরু করুন।"
                    else
                        "Invoice ${completed.invoiceNumber} saved! Ready for next sale.",
                    actionLabel = if (strings.isBn) "দেখুন" else "View",
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    previewInvoice = completed
                }
            }
        } else {
            previewInvoice = completed
        }
    }

    if (currentRoute != "pos") {
        BackHandler { currentRoute = "pos" }
    }
    if (drawerState.isOpen) {
        BackHandler { scope.launch { drawerState.close() } }
    }

    PharmacySmartTheme(
        language = language,
        fontScale = fontScale,
        largeButtons = largeButtons,
    ) {
        val loadedProfile = shopProfile
        if (loadedProfile != null && !loadedProfile.setupDone) {
            SetupWizardScreen(
                existingProfile = loadedProfile,
                strings = strings,
                onLanguageChange = viewModel::switchLanguage,
                onSave = { updated -> viewModel.saveShopProfile(updated) },
            )
            return@PharmacySmartTheme
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp
            val currentNav = ALL_NAV_ITEMS.firstOrNull { it.route == currentRoute } ?: ALL_NAV_ITEMS.first()

            val mainBody: @Composable () -> Unit = {
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        text = currentNav.label(strings),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Text(
                                        text = loadedProfile?.pharmacyName?.ifBlank { strings.appName } ?: strings.appName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            navigationIcon = {
                                if (!isExpanded) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("open_drawer_btn"),
                                    ) {
                                        Icon(Icons.Outlined.Menu, contentDescription = "Menu")
                                    }
                                }
                            },
                            actions = {
                                StatusPill(
                                    text = if (isOwner) "OWNER" else "STAFF",
                                    bg = MaterialTheme.colorScheme.primaryContainer,
                                    fg = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                IconButton(
                                    onClick = { viewModel.switchLanguage(if (language == "bn") "en" else "bn") },
                                    modifier = Modifier.testTag("topbar_lang_toggle"),
                                ) {
                                    Text(
                                        if (language == "bn") "EN" else "বাং",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                    },
                    bottomBar = {
                        if (!isExpanded) {
                            NavigationBar {
                                val bottomItems = listOf("pos", "purchases", "dashboard", "expiry")
                                bottomItems.forEach { route ->
                                    val item = ALL_NAV_ITEMS.first { it.route == route }
                                    val selected = currentRoute == route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentRoute = route },
                                        icon = {
                                            if (route == "pos" && cart.isNotEmpty()) {
                                                BadgedBox(badge = { Badge { Text("${cart.size}") } }) {
                                                    Icon(if (selected) item.selectedIcon else item.icon, item.label(strings))
                                                }
                                            } else {
                                                Icon(if (selected) item.selectedIcon else item.icon, item.label(strings))
                                            }
                                        },
                                        label = { Text(item.label(strings), maxLines = 1) },
                                        modifier = Modifier.testTag("nav_$route"),
                                    )
                                }
                                NavigationBarItem(
                                    selected = currentRoute !in bottomItems,
                                    onClick = { showMoreSheet = true },
                                    icon = { Icon(Icons.Outlined.Apps, strings.navMore) },
                                    label = { Text(strings.navMore, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_more"),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (isExpanded) {
                            LazyColumn(
                                modifier = Modifier
                                    .width(220.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(ALL_NAV_ITEMS, key = { it.route }) { item ->
                                    NavigationDrawerItem(
                                        selected = currentRoute == item.route,
                                        onClick = { currentRoute = item.route },
                                        icon = { Icon(if (currentRoute == item.route) item.selectedIcon else item.icon, null) },
                                        label = { Text(item.label(strings), maxLines = 1) },
                                    )
                                }
                            }
                            VerticalDivider()
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (currentRoute) {
                                "dashboard" -> DashboardScreen(
                                    profile = loadedProfile,
                                    medicines = medicines,
                                    batches = batches,
                                    invoices = invoices,
                                    purchases = purchases,
                                    customers = customers,
                                    suppliers = suppliers,
                                    cartCount = cart.size,
                                    heldBillsCount = heldBills.size,
                                    strings = strings,
                                    onNavigate = { currentRoute = it },
                                    onOpenHeldBills = { showHeldBillsDialog = true },
                                    onQuickAddToCart = viewModel::addMedicineToCartFefo,
                                    onOpenBarcodeScan = {
                                        barcodeMode = "pos"
                                        showBarcodeScanner = true
                                    },
                                    onOpenPrescriptionScan = {
                                        viewModel.resetPrescriptionState()
                                        showPrescriptionDialog = true
                                    },
                                    onFeedback = viewModel::emitMessage,
                                )
                                "pos" -> PosSaleScreen(
                                    medicines = medicines,
                                    batches = batches,
                                    customers = customers,
                                    cart = cart,
                                    heldBillsCount = heldBills.size,
                                    autoNextSale = autoNextSale,
                                    strings = strings,
                                    onToggleAutoNextSale = { enabled ->
                                        viewModel.setAutoNextSale(enabled)
                                        viewModel.emitMessage(
                                            if (enabled) {
                                                if (strings.isBn) "অটো নেক্সট সেল চালু — বিলের পর প্রিভিউ পপআপ আসবে না।"
                                                else "Auto Next Sale ON — skips invoice popup after checkout."
                                            } else {
                                                if (strings.isBn) "অটো নেক্সট সেল বন্ধ — বিলের পর ইনভয়েস দেখাবে।"
                                                else "Auto Next Sale OFF — shows invoice after checkout."
                                            },
                                        )
                                    },
                                    onOpenHeldBills = { showHeldBillsDialog = true },
                                    onQuickHoldBill = { showHeldBillsDialog = true },
                                    onSaveDraftNow = { viewModel.holdCurrentCart("", strings.isBn) },
                                    onAddMedicineFefo = viewModel::addMedicineToCartFefo,
                                    onAddSpecificBatch = viewModel::addSpecificBatchToCart,
                                    onUpdateCartQty = viewModel::updateCartQuantity,
                                    onUpdateLineDiscount = viewModel::updateCartLineDiscount,
                                    onRemoveCartItem = viewModel::removeFromCart,
                                    onClearCart = viewModel::clearCart,
                                    onBarcodeEnter = viewModel::handleBarcodeLookup,
                                    onOpenBarcodeScan = {
                                        barcodeMode = "pos"
                                        showBarcodeScanner = true
                                    },
                                    onOpenOcrScan = { ocrTargetRoute = "medicines"; showOcrDialog = true },
                                    onOpenPrescriptionScan = {
                                        viewModel.resetPrescriptionState()
                                        showPrescriptionDialog = true
                                    },
                                    onCompleteSale = { disc, method, paid, cId, cName, cPhone, notes ->
                                        viewModel.completeSale(disc, method, paid, cId, cName, cPhone, notes)
                                    },
                                    onGoToMedicines = { query ->
                                        prefillMedicineSearch = query
                                        currentRoute = "medicines"
                                    },
                                    onFeedback = viewModel::emitMessage,
                                )
                                "medicines" -> MedicinesScreen(
                                    medicines = medicines,
                                    batches = batches,
                                    isOwner = isOwner,
                                    prefillSearchOrBarcode = prefillMedicineSearch,
                                    scannedBarcodeForForm = scannedBarcodeForMedForm,
                                    ocrPrefill = if (ocrTargetRoute == "medicines") ocrPrefillResult else null,
                                    strings = strings,
                                    onConsumeOcrPrefill = { ocrPrefillResult = null },
                                    onConsumeScannedBarcode = { scannedBarcodeForMedForm = null },
                                    onOpenOcr = { ocrTargetRoute = "medicines"; showOcrDialog = true },
                                    onOpenBarcodeScan = { forSearch ->
                                        barcodeMode = if (forSearch) "med_search" else "med_form"
                                        showBarcodeScanner = true
                                    },
                                    onImportStarter = { items, onDone ->
                                        viewModel.importStarterMedicines(items, strings.isBn, onDone)
                                    },
                                    onSaveMedicine = viewModel::saveMedicine,
                                    onArchiveMedicine = viewModel::archiveMedicine,
                                    onOpenPurchases = { currentRoute = "purchases" },
                                )
                                "purchases" -> PurchasesScreen(
                                    medicines = medicines,
                                    suppliers = suppliers,
                                    purchases = purchases,
                                    ocrPrefill = if (ocrTargetRoute == "purchases") ocrPrefillResult else null,
                                    scannedBarcode = scannedBarcodeForPurchase,
                                    strings = strings,
                                    onConsumeOcrPrefill = { ocrPrefillResult = null },
                                    onConsumeScannedBarcode = { scannedBarcodeForPurchase = null },
                                    onOpenBarcodeScan = {
                                        barcodeMode = "purchase"
                                        showBarcodeScanner = true
                                    },
                                    onOpenOcr = { ocrTargetRoute = "purchases"; showOcrDialog = true },
                                    onRecordPurchaseWithMedicine = viewModel::recordPurchaseWithMedicine,
                                    onUpdatePurchase = viewModel::updatePurchase,
                                    onDeletePurchase = viewModel::deletePurchase,
                                    onFeedback = viewModel::emitMessage,
                                )
                                "stock" -> StockScreen(
                                    medicines = medicines,
                                    batches = batches,
                                    strings = strings,
                                    onFeedback = viewModel::emitMessage,
                                )
                                "expiry" -> ExpiryAlertsScreen(
                                    medicines = medicines,
                                    batches = batches,
                                    reminderSettings = reminderSettings,
                                    isOwner = isOwner,
                                    strings = strings,
                                    onSaveReminderSettings = viewModel::saveReminderSettings,
                                    onRestoreDefaults = viewModel::restoreDefaultReminders,
                                    onRunCheckNow = viewModel::runExpiryCheckNow,
                                    onRecordReturnOrDamage = viewModel::recordReturnOrDamage,
                                    onFeedback = viewModel::emitMessage,
                                )
                                "customers" -> CustomersScreen(
                                    customers = customers,
                                    payments = customerPayments,
                                    invoices = invoices,
                                    strings = strings,
                                    onAddCustomer = viewModel::addCustomer,
                                    onRecordPayment = viewModel::recordCustomerPayment,
                                )
                                "suppliers" -> SuppliersScreen(
                                    suppliers = suppliers,
                                    purchases = purchases,
                                    payments = supplierPayments,
                                    strings = strings,
                                    onAddSupplier = viewModel::addSupplier,
                                    onRecordPayment = viewModel::recordSupplierPayment,
                                )
                                "history" -> BillingHistoryScreen(
                                    invoices = invoices,
                                    saleItems = saleItems,
                                    returnsList = returnsList,
                                    isOwner = isOwner,
                                    strings = strings,
                                    onViewInvoice = { previewInvoice = it },
                                    onReturnInvoice = { invId, reqs, reason, onDone ->
                                        viewModel.processInvoiceReturn(invId, reqs, reason, strings.isBn, onDone)
                                    },
                                    onCancelInvoice = viewModel::cancelInvoice,
                                )
                                "reports" -> ReportsScreen(
                                    medicines = medicines,
                                    batches = batches,
                                    invoices = invoices,
                                    saleItems = saleItems,
                                    purchases = purchases,
                                    customers = customers,
                                    suppliers = suppliers,
                                    expenses = expenses,
                                    returnsList = returnsList,
                                    isOwner = isOwner,
                                    pharmacyName = loadedProfile?.pharmacyName.orEmpty(),
                                    strings = strings,
                                    onAddExpense = viewModel::addExpense,
                                    onRecordReturn = viewModel::recordReturnOrDamage,
                                    onFeedback = viewModel::emitMessage,
                                )
                                "employees" -> EmployeesScreen(
                                    employees = employees,
                                    auditLogs = auditLogs,
                                    session = session,
                                    strings = strings,
                                    onSaveEmployee = viewModel::saveEmployee,
                                    onSwitchRole = viewModel::switchRole,
                                )
                                "settings" -> SettingsScreen(
                                    profile = loadedProfile,
                                    userEmail = email,
                                    isOwner = isOwner,
                                    isSyncing = isSyncing,
                                    autoBackupEnabled = autoBackupEnabled,
                                    autoBackupPending = autoBackupPending,
                                    autoBackupLimitReached = autoBackupLimitReached,
                                    cloudBackups = cloudBackups,
                                    cloudError = cloudError,
                                    backupHistory = backupHistory,
                                    fontScale = fontScale,
                                    largeButtons = largeButtons,
                                    strings = strings,
                                    onLanguageChange = viewModel::switchLanguage,
                                    onFontScaleChange = viewModel::setFontScale,
                                    onLargeButtonsChange = viewModel::setLargeButtons,
                                    onSaveProfile = { viewModel.saveShopProfile(it) },
                                    onAutoBackupToggle = viewModel::setAutoBackupEnabled,
                                    onCloudBackup = { viewModel.performCloudBackup() },
                                    onRestoreCloudBackup = viewModel::restoreFromCloudBackup,
                                    onExportLocalJson = viewModel::getLocalBackupJson,
                                    onImportLocalJson = viewModel::restoreFromLocalJson,
                                    onOpenReminderSettings = { currentRoute = "expiry" },
                                    onSignOut = { performSignOut(credentialManager, scope) },
                                    onFeedback = viewModel::emitMessage,
                                )
                            }
                        }
                    }
                }
            }

            if (isExpanded) {
                mainBody()
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    loadedProfile?.pharmacyName?.ifBlank { strings.appName } ?: strings.appName,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider()
                            LazyColumn(contentPadding = PaddingValues(8.dp)) {
                                items(ALL_NAV_ITEMS, key = { it.route }) { item ->
                                    NavigationDrawerItem(
                                        selected = currentRoute == item.route,
                                        onClick = {
                                            currentRoute = item.route
                                            scope.launch { drawerState.close() }
                                        },
                                        icon = { Icon(if (currentRoute == item.route) item.selectedIcon else item.icon, null) },
                                        label = { Text(item.label(strings)) },
                                    )
                                }
                            }
                        }
                    },
                    content = mainBody,
                )
            }
        }

        // More Modules Modal Bottom Sheet
        if (showMoreSheet) {
            ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(strings.navMore, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 6.dp))
                    val moreItems = ALL_NAV_ITEMS.filter { it.route !in listOf("pos", "purchases", "dashboard", "expiry") }
                    moreItems.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { item ->
                                Surface(
                                    onClick = { currentRoute = item.route; showMoreSheet = false },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (currentRoute == item.route) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                                ) {
                                    Row(
                                        Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(item.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                        Text(item.label(strings), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        // Invoice Preview Dialog
        previewInvoice?.let { inv ->
            val itemsForInv = remember(inv, saleItems) { saleItems.filter { it.invoiceId == inv.id } }
            InvoicePreviewDialog(
                profile = loadedProfile ?: ShopProfileEntity(ownerUid = uid),
                invoice = inv,
                items = itemsForInv,
                strings = strings,
                onFeedback = viewModel::emitMessage,
                onDismiss = { previewInvoice = null },
            )
        }

        // OCR Dialog
        if (showOcrDialog) {
            MedicineOcrDialog(
                ocrState = ocrState,
                strings = strings,
                onImageSelected = { bmp -> viewModel.scanMedicineStrip(bmp) },
                onConfirmed = { verified ->
                    ocrPrefillResult = verified
                    showOcrDialog = false
                    viewModel.resetOcrState()
                    currentRoute = ocrTargetRoute
                },
                onDismiss = {
                    showOcrDialog = false
                    viewModel.resetOcrState()
                },
            )
        }

        // AI Prescription Reader Dialog
        if (showPrescriptionDialog) {
            PrescriptionReaderDialog(
                state = prescriptionState,
                medicines = medicines,
                batches = batches,
                strings = strings,
                onImageSelected = { bmp -> viewModel.scanPrescription(bmp, strings.isBn) },
                onAddItemsToBill = { itemsToAdd ->
                    viewModel.addBatchMedicinesToCartFefo(itemsToAdd, strings.isBn) {
                        showPrescriptionDialog = false
                        viewModel.resetPrescriptionState()
                        currentRoute = "pos"
                    }
                },
                onFeedback = viewModel::emitMessage,
                onDismiss = {
                    showPrescriptionDialog = false
                    viewModel.resetPrescriptionState()
                },
            )
        }

        // Held / Draft Bills Dialog
        if (showHeldBillsDialog) {
            HeldBillsDialog(
                hasActiveCart = cart.isNotEmpty(),
                activeCartCount = cart.size,
                activeCartTotal = cart.sumOf { it.lineTotal },
                heldBills = heldBills,
                strings = strings,
                onHoldCurrent = { label ->
                    viewModel.holdCurrentCart(label, strings.isBn)
                    showHeldBillsDialog = false
                },
                onResumeBill = { draftId ->
                    viewModel.resumeHeldBill(draftId, strings.isBn)
                    showHeldBillsDialog = false
                    currentRoute = "pos"
                },
                onDeleteBill = { draftId ->
                    viewModel.deleteHeldBill(draftId, strings.isBn)
                },
                onDismiss = { showHeldBillsDialog = false },
            )
        }

        // Live Barcode Scanner Dialog
        if (showBarcodeScanner) {
            BarcodeScannerDialog(
                strings = strings,
                continuousMode = barcodeMode == "pos",
                onBarcodeScanned = { code ->
                    when (barcodeMode) {
                        "pos" -> {
                            val matched = medicines.any {
                                it.barcode.isNotBlank() && it.barcode.equals(code.trim(), ignoreCase = true)
                            }
                            viewModel.handleBarcodeLookup(code) { unknown ->
                                viewModel.emitMessage(
                                    if (strings.isBn) "অজানা বারকোড: $unknown — ওষুধ তালিকায় যোগ করুন।"
                                    else "Unknown barcode: $unknown — add it in Medicines.",
                                )
                                prefillMedicineSearch = unknown
                            }
                            if (matched && currentRoute != "pos") {
                                currentRoute = "pos"
                            }
                        }
                        "med_search" -> {
                            prefillMedicineSearch = code
                            currentRoute = "medicines"
                        }
                        "med_form" -> scannedBarcodeForMedForm = code
                        "purchase" -> scannedBarcodeForPurchase = code
                    }
                },
                onDismiss = { showBarcodeScanner = false },
            )
        }
    }
}
