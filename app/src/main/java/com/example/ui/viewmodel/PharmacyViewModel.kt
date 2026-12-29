package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.remote.CloudBackupSnapshot
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.MedicineOcrRepository
import com.example.data.remote.MedicineOcrResult
import com.example.data.remote.PrescriptionScanRepository
import com.example.data.remote.PrescriptionScanResult
import com.example.data.repository.CartDraftCodec
import com.example.data.repository.CartItemDraft
import com.example.data.repository.DailyExpiryReport
import com.example.data.repository.HeldBillDraft
import com.example.data.repository.PharmacyRepository
import com.example.data.repository.ReturnLineRequest
import com.example.util.ExpiryAlarmScheduler
import com.example.util.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface OcrUiState {
    data object Idle : OcrUiState
    data object Loading : OcrUiState
    data class Success(val result: MedicineOcrResult) : OcrUiState
    data class Error(val message: String) : OcrUiState
}

sealed interface PrescriptionUiState {
    data object Idle : PrescriptionUiState
    data object Loading : PrescriptionUiState
    data class Success(val result: PrescriptionScanResult) : PrescriptionUiState
    data class Error(val message: String) : PrescriptionUiState
}

data class ActiveSession(
    val actorName: String = "Owner",
    val role: String = "OWNER", // OWNER or EMPLOYEE
)

class PharmacyViewModel(
    private val appContext: Context,
    private val userId: String,
    private val userDisplayName: String,
    private val userEmail: String,
    private val repository: PharmacyRepository,
    private val cloudSync: FirestoreSyncRepository,
    private val ocrRepository: MedicineOcrRepository,
    private val prescriptionRepository: PrescriptionScanRepository = PrescriptionScanRepository(),
) : ViewModel() {

    private val posPrefs = appContext.getSharedPreferences("pharmacy_pos_prefs", Context.MODE_PRIVATE)

    private val activeCartKey = "active_cart_draft_$userId"
    private val heldBillsKey = "held_bills_$userId"
    private val autoBackupEnabledKey = "auto_cloud_backup_enabled_$userId"
    private val autoBackupDirtyKey = "auto_cloud_backup_dirty_$userId"

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val message: SharedFlow<String> = _message.asSharedFlow()

    private val _session = MutableStateFlow(ActiveSession(actorName = userDisplayName.ifBlank { "Owner" }, role = "OWNER"))
    val session: StateFlow<ActiveSession> = _session.asStateFlow()

    private val _cart = MutableStateFlow<List<CartItemDraft>>(
        CartDraftCodec.decodeCart(posPrefs.getString(activeCartKey, null)),
    )
    val cart: StateFlow<List<CartItemDraft>> = _cart.asStateFlow()

    private val _heldBills = MutableStateFlow<List<HeldBillDraft>>(
        CartDraftCodec.decodeHeldBills(posPrefs.getString(heldBillsKey, null)),
    )
    val heldBills: StateFlow<List<HeldBillDraft>> = _heldBills.asStateFlow()

    private val _fontScale = MutableStateFlow(
        posPrefs.getFloat("easy_read_font_scale", 1.0f).coerceIn(1.0f, 1.35f),
    )
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    private val _largeButtons = MutableStateFlow(
        posPrefs.getBoolean("easy_read_large_buttons", false),
    )
    val largeButtons: StateFlow<Boolean> = _largeButtons.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _ocrState = MutableStateFlow<OcrUiState>(OcrUiState.Idle)
    val ocrState: StateFlow<OcrUiState> = _ocrState.asStateFlow()

    private val _prescriptionState = MutableStateFlow<PrescriptionUiState>(PrescriptionUiState.Idle)
    val prescriptionState: StateFlow<PrescriptionUiState> = _prescriptionState.asStateFlow()

    private val _dailyExpiryReport = MutableStateFlow<DailyExpiryReport?>(null)
    val dailyExpiryReport: StateFlow<DailyExpiryReport?> = _dailyExpiryReport.asStateFlow()

    private val _lastCompletedInvoice = MutableStateFlow<SaleInvoiceEntity?>(null)
    val lastCompletedInvoice: StateFlow<SaleInvoiceEntity?> = _lastCompletedInvoice.asStateFlow()

    private val _autoNextSale = MutableStateFlow(
        posPrefs.getBoolean("auto_next_sale", false),
    )
    val autoNextSale: StateFlow<Boolean> = _autoNextSale.asStateFlow()

    private val _cloudBackupsError = MutableStateFlow<String?>(null)
    val cloudBackupsError: StateFlow<String?> = _cloudBackupsError.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(
        posPrefs.getBoolean(autoBackupEnabledKey, true),
    )
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _autoBackupPending = MutableStateFlow(
        posPrefs.getBoolean(autoBackupDirtyKey, false),
    )
    val autoBackupPending: StateFlow<Boolean> = _autoBackupPending.asStateFlow()

    private val _autoBackupLimitReached = MutableStateFlow(false)
    val autoBackupLimitReached: StateFlow<Boolean> = _autoBackupLimitReached.asStateFlow()

    @Volatile
    private var isCompletingSale = false

    @Volatile
    private var autoBackupRunning = false

    private var autoBackupJob: Job? = null
    private var networkCallbackRegistered = false
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (_autoBackupEnabled.value && _autoBackupPending.value) {
                scheduleAutoBackup(delayMs = 1500L)
            }
        }
    }

    val shopProfile: StateFlow<ShopProfileEntity?> = repository.observeShopProfile(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val medicines: StateFlow<List<MedicineEntity>> = repository.observeMedicines()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val batches: StateFlow<List<BatchEntity>> = repository.observeAllBatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val purchases: StateFlow<List<PurchaseEntity>> = repository.observePurchases()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val invoices: StateFlow<List<SaleInvoiceEntity>> = repository.observeInvoices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val saleItems: StateFlow<List<SaleItemEntity>> = repository.observeAllSaleItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = repository.observeCustomers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val customerPayments: StateFlow<List<CustomerPaymentEntity>> = repository.observeCustomerPayments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val suppliers: StateFlow<List<SupplierEntity>> = repository.observeSuppliers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supplierPayments: StateFlow<List<SupplierPaymentEntity>> = repository.observeSupplierPayments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val returnsList: StateFlow<List<ReturnDamageEntity>> = repository.observeReturns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val expenses: StateFlow<List<ExpenseEntity>> = repository.observeExpenses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val employees: StateFlow<List<EmployeeEntity>> = repository.observeEmployees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val reminderSettings: StateFlow<ReminderSettingsEntity> = repository.observeReminderSettings(userId)
        .map { it ?: ReminderSettingsEntity(ownerUid = userId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ReminderSettingsEntity(ownerUid = userId))

    val backupHistory: StateFlow<List<BackupHistoryEntity>> = repository.observeBackupHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repository.observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cloudBackups: StateFlow<List<CloudBackupSnapshot>> = cloudSync.observeCloudBackups()
        .onEach { _cloudBackupsError.value = null }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            _cloudBackupsError.value = (fsError ?: error).localizedMessage ?: "Cloud backup list unavailable offline."
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        viewModelScope.launch {
            _cart.drop(1).conflate().collect { items ->
                withContext(Dispatchers.IO) {
                    val encoded = CartDraftCodec.encodeCart(items)
                    posPrefs.edit().putString(activeCartKey, encoded).apply()
                }
            }
        }
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                pruneStaleCacheFiles("invoices", maxAgeMs = 86_400_000L)
                pruneStaleCacheFiles("reports", maxAgeMs = 86_400_000L)
            }
            repository.ensureDefaultsForUser(userId, userDisplayName, userEmail)
            val rs = repository.observeReminderSettings(userId).firstOrNull()
                ?: ReminderSettingsEntity(ownerUid = userId)
            ExpiryAlarmScheduler.scheduleDailyReport(appContext, rs.dailyReportHour, rs.dailyReportMinute)
            refreshDailyExpiryReport()
            if (_autoBackupEnabled.value) {
                val profile = repository.observeShopProfile(userId).firstOrNull()
                val neverBackedUp = (profile?.lastBackupAt ?: 0L) == 0L
                if (_autoBackupPending.value || neverBackedUp) {
                    scheduleAutoBackup(delayMs = 2500L, markDirty = _autoBackupPending.value)
                }
            }
        }
    }

    private fun pruneStaleCacheFiles(subDir: String, maxAgeMs: Long) {
        runCatching {
            val dir = java.io.File(appContext.cacheDir, subDir)
            if (!dir.exists()) return
            val cutoff = System.currentTimeMillis() - maxAgeMs
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) {
                    file.delete()
                }
            }
        }
    }

    override fun onCleared() {
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        super.onCleared()
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        _autoBackupEnabled.value = enabled
        posPrefs.edit().putBoolean(autoBackupEnabledKey, enabled).apply()
        if (enabled) {
            scheduleAutoBackup(delayMs = 800L, markDirty = true)
        } else {
            autoBackupJob?.cancel()
        }
    }

    private fun markAutoBackupDirty() {
        _autoBackupPending.value = true
        posPrefs.edit().putBoolean(autoBackupDirtyKey, true).apply()
    }

    private fun clearAutoBackupDirty() {
        _autoBackupPending.value = false
        _autoBackupLimitReached.value = false
        posPrefs.edit().putBoolean(autoBackupDirtyKey, false).apply()
    }

    private fun scheduleAutoBackup(delayMs: Long = 3500L, markDirty: Boolean = true) {
        if (markDirty) {
            markAutoBackupDirty()
        }
        if (!_autoBackupEnabled.value) return
        autoBackupJob?.cancel()
        autoBackupJob = viewModelScope.launch {
            delay(delayMs)
            runAutoCloudBackupNow()
        }
    }

    private suspend fun runAutoCloudBackupNow() {
        if (autoBackupRunning || _isSyncing.value || !_autoBackupEnabled.value) return
        autoBackupRunning = true
        try {
            val (json, totalItems, counts) = withContext(Dispatchers.IO) {
                repository.exportFullBackupJson(userId)
            }
            if (totalItems <= 0) {
                clearAutoBackupDirty()
                return
            }
            val p = shopProfile.value ?: repository.observeShopProfile(userId).firstOrNull()
            if (p != null && p.setupDone) {
                runCatching {
                    cloudSync.upsertShopProfile(
                        p.pharmacyName, p.ownerName, p.address, p.mobile, p.email, p.currency, p.language, p.openingDate, p.setupDone,
                    )
                }
            }
            val backupId = "auto_${System.currentTimeMillis()}"
            val res = cloudSync.uploadBackupSnapshot(
                backupId = backupId,
                label = "Auto Backup",
                itemCount = totalItems,
                medicineCount = counts.first,
                invoiceCount = counts.second,
                payloadJson = json,
            )
            if (res.isSuccess) {
                val bytes = json.toByteArray(Charsets.UTF_8).size.toLong()
                clearAutoBackupDirty()
                repository.recordBackupHistory(
                    type = "AUTO_BACKUP",
                    status = "SUCCESS",
                    itemCount = totalItems,
                    sizeBytes = bytes,
                    detail = "Auto backup ($totalItems records)",
                    uid = userId,
                )
                cloudSync.pruneOldAutoBackups(keepCount = 3)
            } else {
                if (res.exceptionOrNull() is com.example.data.remote.BackupCloudSizeLimitException) {
                    _autoBackupLimitReached.value = true
                }
                // Keep dirty flag true so it retries automatically on next edit / reconnect / app launch
                markAutoBackupDirty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            markAutoBackupDirty()
        } finally {
            autoBackupRunning = false
        }
    }

    fun emitMessage(msg: String) {
        _message.tryEmit(msg)
    }

    fun clearLastCompletedInvoice() {
        _lastCompletedInvoice.value = null
    }

    fun setAutoNextSale(enabled: Boolean) {
        _autoNextSale.value = enabled
        posPrefs.edit().putBoolean("auto_next_sale", enabled).apply()
    }

    fun setFontScale(scale: Float) {
        val clamped = scale.coerceIn(1.0f, 1.35f)
        _fontScale.value = clamped
        posPrefs.edit().putFloat("easy_read_font_scale", clamped).apply()
    }

    fun setLargeButtons(enabled: Boolean) {
        _largeButtons.value = enabled
        posPrefs.edit().putBoolean("easy_read_large_buttons", enabled).apply()
    }

    private fun saveHeldBills(list: List<HeldBillDraft>) {
        _heldBills.value = list
        viewModelScope.launch(Dispatchers.IO) {
            val encoded = CartDraftCodec.encodeHeldBills(list)
            posPrefs.edit().putString(heldBillsKey, encoded).apply()
        }
    }

    fun holdCurrentCart(label: String, isBn: Boolean) {
        val active = _cart.value
        if (active.isEmpty()) return
        val draft = HeldBillDraft(
            id = "draft_${UUID.randomUUID().toString().take(8)}",
            label = label.trim().ifBlank {
                if (isBn) "ড্রাফট #${_heldBills.value.size + 1}" else "Draft #${_heldBills.value.size + 1}"
            },
            createdAt = System.currentTimeMillis(),
            items = active,
        )
        saveHeldBills(listOf(draft) + _heldBills.value)
        _cart.value = emptyList()
        emitMessage(
            if (isBn) "বিল ড্রাফটে রাখা হয়েছে (${draft.label}) — নতুন বিল শুরু করুন!"
            else "Bill held as '${draft.label}' — ready for a new sale!",
        )
    }

    fun resumeHeldBill(draftId: String, isBn: Boolean) {
        val target = _heldBills.value.firstOrNull { it.id == draftId } ?: return
        val remaining = _heldBills.value.filterNot { it.id == draftId }.toMutableList()
        val current = _cart.value
        if (current.isNotEmpty()) {
            // Protect current active bill automatically so nothing is ever lost
            remaining.add(
                0,
                HeldBillDraft(
                    id = "draft_${UUID.randomUUID().toString().take(8)}",
                    label = if (isBn) "অটো-সেভড বিল" else "Auto-saved Bill",
                    createdAt = System.currentTimeMillis(),
                    items = current,
                ),
            )
        }
        saveHeldBills(remaining)
        _cart.value = target.items
        emitMessage(
            if (isBn) "'${target.label}' চালু করা হয়েছে।"
            else "Resumed '${target.label}'.",
        )
    }

    fun deleteHeldBill(draftId: String, isBn: Boolean) {
        saveHeldBills(_heldBills.value.filterNot { it.id == draftId })
        emitMessage(if (isBn) "ড্রাফট বিল মুছে ফেলা হয়েছে।" else "Held draft deleted.")
    }

    fun switchLanguage(lang: String) {
        viewModelScope.launch {
            repository.saveLanguage(userId, lang)
            val p = shopProfile.value
            if (p != null && p.setupDone) {
                cloudSync.upsertShopProfile(
                    p.pharmacyName, p.ownerName, p.address, p.mobile, p.email, p.currency, lang, p.openingDate, true,
                )
            }
        }
    }

    fun saveShopProfile(profile: ShopProfileEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveShopProfile(profile.copy(ownerUid = userId), _session.value.actorName)
            val syncRes = cloudSync.upsertShopProfile(
                profile.pharmacyName, profile.ownerName, profile.address, profile.mobile,
                profile.email, profile.currency, profile.language, profile.openingDate, profile.setupDone,
            )
            emitMessage(if (syncRes.isSuccess) "Shop profile saved & synced!" else "Shop profile saved locally (offline).")
            scheduleAutoBackup()
            onDone()
        }
    }

    fun saveMedicine(medicine: MedicineEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.saveMedicine(medicine, _session.value.actorName, _session.value.role)
            res.onSuccess {
                emitMessage("${it.name} saved.")
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Failed to save medicine.")
            }
        }
    }

    fun archiveMedicine(id: String) {
        if (_session.value.role != "OWNER") {
            emitMessage("Owner access required to delete medicines.")
            return
        }
        viewModelScope.launch {
            repository.archiveMedicine(id, _session.value.actorName, _session.value.role)
                .onSuccess {
                    emitMessage("Medicine removed from active list.")
                    scheduleAutoBackup()
                }
                .onFailure { emitMessage(it.message ?: "Failed to remove.") }
        }
    }

    fun importStarterMedicines(items: List<MedicineEntity>, isBn: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val (added, skipped) = repository.importStarterMedicines(
                items,
                _session.value.actorName,
                _session.value.role,
            )
            val msg = if (isBn) {
                if (skipped > 0) "$added টি ওষুধ যোগ হয়েছে ($skipped টি আগে থেকেই ছিল)।"
                else "$added টি ওষুধ যোগ হয়েছে! ক্রয় এন্ট্রি থেকে স্টক যোগ করুন।"
            } else {
                if (skipped > 0) "Added $added medicines ($skipped duplicates skipped)."
                else "Added $added medicines! Add stock via Purchases."
            }
            emitMessage(msg)
            if (added > 0) scheduleAutoBackup()
            onDone()
        }
    }

    fun recordPurchase(
        medicineId: String,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        batchNumber: String,
        quantity: Int,
        unitPurchasePrice: Double,
        unitSellingPrice: Double,
        discountAmount: Double,
        otherCosts: Double,
        mfgDate: Long?,
        expiryDate: Long,
        paidAmount: Double,
        notes: String,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.recordPurchase(
                medicineId, supplierName, supplierPhone, invoiceNumber, batchNumber,
                quantity, unitPurchasePrice, unitSellingPrice, discountAmount, otherCosts,
                mfgDate, expiryDate, paidAmount, notes, _session.value.actorName, _session.value.role,
            ).onSuccess {
                emitMessage("Purchase recorded & stock updated (${it.quantity} units, batch ${it.batchNumber}).")
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Purchase failed.")
            }
        }
    }

    fun recordPurchaseWithMedicine(
        medicine: MedicineEntity,
        rackLocation: String,
        minStockQty: Int?,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        batchNumber: String,
        quantity: Int,
        unitPurchasePrice: Double,
        unitSellingPrice: Double,
        discountAmount: Double,
        otherCosts: Double,
        mfgDate: Long?,
        expiryDate: Long,
        paidAmount: Double,
        notes: String,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val actor = _session.value.actorName
            val role = _session.value.role
            val medResult = repository.ensureMedicineForPurchase(medicine, rackLocation, minStockQty, actor, role)
            val savedMed = medResult.getOrElse {
                emitMessage(it.message ?: "Failed to save medicine.")
                return@launch
            }
            repository.recordPurchase(
                savedMed.id, supplierName, supplierPhone, invoiceNumber, batchNumber,
                quantity, unitPurchasePrice, unitSellingPrice, discountAmount, otherCosts,
                mfgDate, expiryDate, paidAmount, notes, actor, role,
            ).onSuccess {
                emitMessage("Purchase recorded & stock updated (${it.quantity} units, batch ${it.batchNumber}).")
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Purchase failed.")
            }
        }
    }

    fun updatePurchase(
        purchaseId: String,
        rackLocation: String,
        minStockQty: Int?,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        batchNumber: String,
        quantity: Int,
        unitPurchasePrice: Double,
        unitSellingPrice: Double,
        discountAmount: Double,
        otherCosts: Double,
        mfgDate: Long?,
        expiryDate: Long,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.updatePurchase(
                purchaseId = purchaseId,
                rackLocation = rackLocation,
                minStockQty = minStockQty,
                supplierName = supplierName,
                supplierPhone = supplierPhone,
                invoiceNumber = invoiceNumber,
                batchNumber = batchNumber,
                quantity = quantity,
                unitPurchasePrice = unitPurchasePrice,
                unitSellingPrice = unitSellingPrice,
                discountAmount = discountAmount,
                otherCosts = otherCosts,
                mfgDate = mfgDate,
                expiryDate = expiryDate,
                actor = _session.value.actorName,
                role = _session.value.role,
            ).onSuccess {
                emitMessage("ক্রয় এন্ট্রি আপডেট হয়েছে (${it.medicineName}, ${it.quantity} পিস)।")
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "আপডেট ব্যর্থ হয়েছে।")
            }
        }
    }

    fun deletePurchase(
        purchaseId: String,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.deletePurchase(
                purchaseId = purchaseId,
                actor = _session.value.actorName,
                role = _session.value.role,
            ).onSuccess {
                emitMessage("ক্রয় এন্ট্রি ডিলিট করা হয়েছে ও স্টক আপডেট হয়েছে।")
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "ডিলিট ব্যর্থ হয়েছে।")
            }
        }
    }

    fun addBatchMedicinesToCartFefo(
        items: List<Pair<MedicineEntity, Int>>,
        isBn: Boolean,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val current = _cart.value.toMutableList()
            var addedCount = 0
            val skippedNames = mutableListOf<String>()
            for ((medicine, reqQty) in items) {
                val validBatches = repository.getSellableBatchesFefo(medicine.id)
                if (validBatches.isEmpty()) {
                    skippedNames.add(medicine.name)
                    continue
                }
                var remaining = reqQty.coerceAtLeast(1)
                var tookAny = false
                for (batch in validBatches) {
                    if (remaining <= 0) break
                    val existingIdx = current.indexOfFirst { it.batchId == batch.id }
                    val alreadyInCart = if (existingIdx >= 0) current[existingIdx].quantity else 0
                    val freeInBatch = (batch.qtyRemaining - alreadyInCart).coerceAtLeast(0)
                    if (freeInBatch <= 0) continue
                    val take = minOf(remaining, freeInBatch)
                    val price = if (batch.sellingPrice > 0) batch.sellingPrice else medicine.defaultSellingPrice
                    if (existingIdx >= 0) {
                        current[existingIdx] = current[existingIdx].copy(quantity = alreadyInCart + take)
                    } else {
                        current.add(
                            CartItemDraft(
                                medicineId = medicine.id,
                                medicineName = "${medicine.name} ${medicine.strength}".trim(),
                                genericName = medicine.genericName,
                                batchId = batch.id,
                                batchNumber = batch.batchNumber,
                                expiryDate = batch.expiryDate,
                                availableQty = batch.qtyRemaining,
                                unitPrice = price,
                                unitPurchaseCost = batch.purchasePrice,
                                quantity = take,
                            ),
                        )
                    }
                    remaining -= take
                    tookAny = true
                }
                if (tookAny) addedCount++ else skippedNames.add(medicine.name)
            }
            _cart.value = current
            val msg = when {
                addedCount > 0 && skippedNames.isNotEmpty() -> {
                    if (isBn) "$addedCount টি ওষুধ বিলে যোগ হয়েছে (স্টক শেষ: ${skippedNames.joinToString(", ")})"
                    else "Added $addedCount item(s) to bill (skipped out-of-stock: ${skippedNames.joinToString(", ")})"
                }
                addedCount > 0 -> {
                    if (isBn) "$addedCount টি ওষুধ বিলে যোগ হয়েছে!"
                    else "Added $addedCount medicine(s) to bill!"
                }
                else -> {
                    if (isBn) "কোনো মেয়াদোত্তীর্ণ নয় এমন স্টক পাওয়া যায়নি।"
                    else "No unexpired sellable stock available."
                }
            }
            emitMessage(msg)
            if (addedCount > 0) onDone()
        }
    }

    fun addMedicineToCartFefo(medicine: MedicineEntity, requestedQty: Int = 1) {
        viewModelScope.launch {
            val validBatches = repository.getSellableBatchesFefo(medicine.id)
            if (validBatches.isEmpty()) {
                emitMessage("${medicine.name}: No unexpired sellable stock available!")
                return@launch
            }
            val current = _cart.value.toMutableList()
            var remaining = requestedQty.coerceAtLeast(1)
            for (batch in validBatches) {
                if (remaining <= 0) break
                val existingIdx = current.indexOfFirst { it.batchId == batch.id }
                val alreadyInCart = if (existingIdx >= 0) current[existingIdx].quantity else 0
                val freeInBatch = (batch.qtyRemaining - alreadyInCart).coerceAtLeast(0)
                if (freeInBatch <= 0) continue
                val take = minOf(remaining, freeInBatch)
                val price = if (batch.sellingPrice > 0) batch.sellingPrice else medicine.defaultSellingPrice
                if (existingIdx >= 0) {
                    current[existingIdx] = current[existingIdx].copy(quantity = alreadyInCart + take)
                } else {
                    current.add(
                        CartItemDraft(
                            medicineId = medicine.id,
                            medicineName = "${medicine.name} ${medicine.strength}".trim(),
                            genericName = medicine.genericName,
                            batchId = batch.id,
                            batchNumber = batch.batchNumber,
                            expiryDate = batch.expiryDate,
                            availableQty = batch.qtyRemaining,
                            unitPrice = price,
                            unitPurchaseCost = batch.purchasePrice,
                            quantity = take,
                        ),
                    )
                }
                remaining -= take
            }
            _cart.value = current
            if (remaining > 0) {
                emitMessage("Only ${requestedQty - remaining} unexpired units available for ${medicine.name}.")
            }
        }
    }

    fun addSpecificBatchToCart(medicine: MedicineEntity, batch: BatchEntity, qty: Int = 1) {
        if (FormatUtils.isExpired(batch.expiryDate)) {
            emitMessage("Blocked: Batch ${batch.batchNumber} is expired and cannot be sold!")
            return
        }
        if (batch.qtyRemaining <= 0) {
            emitMessage("Batch ${batch.batchNumber} has zero remaining stock.")
            return
        }
        val current = _cart.value.toMutableList()
        val idx = current.indexOfFirst { it.batchId == batch.id }
        val already = if (idx >= 0) current[idx].quantity else 0
        if (already + qty > batch.qtyRemaining) {
            emitMessage("Max available in batch ${batch.batchNumber}: ${batch.qtyRemaining}")
            return
        }
        val price = if (batch.sellingPrice > 0) batch.sellingPrice else medicine.defaultSellingPrice
        if (idx >= 0) {
            current[idx] = current[idx].copy(quantity = already + qty)
        } else {
            current.add(
                CartItemDraft(
                    medicineId = medicine.id,
                    medicineName = "${medicine.name} ${medicine.strength}".trim(),
                    genericName = medicine.genericName,
                    batchId = batch.id,
                    batchNumber = batch.batchNumber,
                    expiryDate = batch.expiryDate,
                    availableQty = batch.qtyRemaining,
                    unitPrice = price,
                    unitPurchaseCost = batch.purchasePrice,
                    quantity = qty,
                ),
            )
        }
        _cart.value = current
    }

    fun updateCartQuantity(batchId: String, newQty: Int) {
        val current = _cart.value.toMutableList()
        val idx = current.indexOfFirst { it.batchId == batchId }
        if (idx < 0) return
        if (newQty <= 0) {
            current.removeAt(idx)
        } else {
            val item = current[idx]
            if (newQty > item.availableQty) {
                emitMessage("Available stock in batch ${item.batchNumber}: ${item.availableQty}")
                current[idx] = item.copy(quantity = item.availableQty)
            } else {
                current[idx] = item.copy(quantity = newQty)
            }
        }
        _cart.value = current
    }

    fun updateCartLineDiscount(batchId: String, discount: Double) {
        _cart.value = _cart.value.map {
            if (it.batchId == batchId) it.copy(lineDiscount = discount.coerceIn(0.0, it.unitPrice * it.quantity)) else it
        }
    }

    fun removeFromCart(batchId: String) {
        _cart.value = _cart.value.filterNot { it.batchId == batchId }
    }

    fun clearCart() {
        _cart.value = emptyList()
    }

    fun handleBarcodeLookup(rawBarcode: String, onUnknownBarcode: (String) -> Unit) {
        val code = rawBarcode.trim()
        if (code.isBlank()) return
        viewModelScope.launch {
            val med = repository.findMedicineByBarcode(code)
            if (med != null) {
                addMedicineToCartFefo(med, 1)
                emitMessage("Added ${med.name} via barcode.")
            } else {
                onUnknownBarcode(code)
            }
        }
    }

    fun completeSale(
        invoiceDiscount: Double,
        paymentMethod: String,
        paidAmount: Double,
        customerId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
        onSuccess: (SaleInvoiceEntity) -> Unit = {},
    ) {
        if (isCompletingSale) return
        val currentCart = _cart.value
        if (currentCart.isEmpty()) {
            emitMessage("Add at least one medicine to complete the sale.")
            return
        }
        isCompletingSale = true
        viewModelScope.launch {
            try {
                repository.completeSaleAtomic(
                    cart = currentCart,
                    invoiceDiscount = invoiceDiscount,
                    paymentMethod = paymentMethod,
                    paidAmountInput = paidAmount,
                    customerId = customerId,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    notes = notes,
                    actor = _session.value.actorName,
                    role = _session.value.role,
                ).onSuccess { inv ->
                    _cart.value = emptyList()
                    _lastCompletedInvoice.value = inv
                    if (!_autoNextSale.value) {
                        emitMessage("Invoice ${inv.invoiceNumber} completed!")
                    }
                    refreshDailyExpiryReport()
                    scheduleAutoBackup()
                    onSuccess(inv)
                }.onFailure {
                    emitMessage(it.message ?: "Sale failed.")
                }
            } finally {
                isCompletingSale = false
            }
        }
    }

    fun cancelInvoice(invoiceId: String, reason: String) {
        viewModelScope.launch {
            repository.cancelInvoiceReversal(invoiceId, reason, _session.value.actorName, _session.value.role)
                .onSuccess {
                    emitMessage("Invoice reversed & valid stock restored.")
                    scheduleAutoBackup()
                }
                .onFailure { emitMessage(it.message ?: "Could not cancel invoice.") }
        }
    }

    fun processInvoiceReturn(
        invoiceId: String,
        requests: List<ReturnLineRequest>,
        reason: String,
        isBn: Boolean,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.processInvoiceReturnAtomic(
                invoiceId = invoiceId,
                requests = requests,
                reason = reason,
                actor = _session.value.actorName,
                role = _session.value.role,
            ).onSuccess { math ->
                val msg = if (isBn) {
                    if (math.dueReduction > 0 && math.cashRefund > 0) {
                        "রিফান্ড সম্পন্ন: বাকি কমেছে ${FormatUtils.money(math.dueReduction)}, নগদ ফেরত ${FormatUtils.money(math.cashRefund)}"
                    } else if (math.dueReduction > 0) {
                        "রিটার্ন সম্পন্ন: বাকি কমেছে ${FormatUtils.money(math.dueReduction)}"
                    } else {
                        "রিফান্ড সম্পন্ন: নগদ ফেরত ${FormatUtils.money(math.cashRefund)}"
                    }
                } else {
                    "Return saved: ৳${math.totalRefund} (Due -৳${math.dueReduction}, Cash refund ৳${math.cashRefund})"
                }
                emitMessage(msg)
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Return failed.")
            }
        }
    }

    fun addCustomer(name: String, phone: String, address: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.addCustomer(name, phone, address, _session.value.actorName)
                .onSuccess { emitMessage("Customer added."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Failed to add customer.") }
        }
    }

    fun recordCustomerPayment(customerId: String, amount: Double, method: String, note: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordCustomerDuePayment(customerId, amount, method, note, _session.value.actorName)
                .onSuccess { emitMessage("Customer payment recorded."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Payment failed.") }
        }
    }

    fun addSupplier(name: String, phone: String, address: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.addSupplier(name, phone, address, _session.value.actorName)
                .onSuccess { emitMessage("Supplier added."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Failed to add supplier.") }
        }
    }

    fun recordSupplierPayment(supplierId: String, amount: Double, method: String, note: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordSupplierPayment(supplierId, amount, method, note, _session.value.actorName)
                .onSuccess { emitMessage("Supplier payment recorded."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Payment failed.") }
        }
    }

    fun recordReturnOrDamage(
        type: String,
        invoiceNumber: String?,
        medicineId: String,
        batchId: String,
        quantity: Int,
        reason: String,
        restockIfSellable: Boolean,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.recordReturnOrDamage(
                type, invoiceNumber, medicineId, batchId, quantity, reason, restockIfSellable,
                _session.value.actorName, _session.value.role,
            ).onSuccess {
                emitMessage("Entry recorded with audit log.")
                refreshDailyExpiryReport()
                scheduleAutoBackup()
                onDone()
            }.onFailure {
                emitMessage(it.message ?: "Failed to record return/damage.")
            }
        }
    }

    fun addExpense(title: String, category: String, amount: Double, note: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.addExpense(title, category, amount, note, _session.value.actorName)
                .onSuccess { emitMessage("Expense saved."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Failed to save expense.") }
        }
    }

    fun saveEmployee(emp: EmployeeEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveEmployee(emp, _session.value.actorName)
                .onSuccess { emitMessage("Employee saved."); scheduleAutoBackup(); onDone() }
                .onFailure { emitMessage(it.message ?: "Failed to save employee.") }
        }
    }

    fun switchRole(targetEmployee: EmployeeEntity, pinInput: String): Boolean {
        if (targetEmployee.role == "OWNER") {
            val expectedPin = shopProfile.value?.ownerPin?.ifBlank { "1234" } ?: "1234"
            if (pinInput != expectedPin && pinInput != targetEmployee.pinCode) {
                emitMessage("Incorrect Owner PIN.")
                return false
            }
        } else if (targetEmployee.pinCode.isNotBlank() && targetEmployee.pinCode != pinInput) {
            emitMessage("Incorrect Employee PIN.")
            return false
        }
        _session.value = ActiveSession(actorName = targetEmployee.name, role = targetEmployee.role)
        emitMessage("Switched to ${targetEmployee.name} (${targetEmployee.role})")
        return true
    }

    fun saveReminderSettings(settings: ReminderSettingsEntity) {
        viewModelScope.launch {
            repository.saveReminderSettings(settings.copy(ownerUid = userId), _session.value.actorName)
            ExpiryAlarmScheduler.scheduleDailyReport(appContext, settings.dailyReportHour, settings.dailyReportMinute)
            scheduleAutoBackup()
            emitMessage("Reminder settings saved & rescheduled (${FormatUtils.formatTime12h(settings.dailyReportHour, settings.dailyReportMinute)}).")
        }
    }

    fun restoreDefaultReminders() {
        viewModelScope.launch {
            repository.restoreDefaultReminders(userId, _session.value.actorName)
            ExpiryAlarmScheduler.scheduleDailyReport(appContext, 9, 0)
            scheduleAutoBackup()
            emitMessage("Default reminders restored: 90, 60, 30, 7 days • Alarm ON • 09:00 AM")
        }
    }

    fun runExpiryCheckNow() {
        viewModelScope.launch {
            refreshDailyExpiryReport()
            val count = ExpiryAlarmScheduler.evaluateAndNotifyNow(appContext, userId)
            emitMessage(if (count > 0) "Sent $count new expiry notification(s)." else "Expiry report refreshed. No new duplicate alerts.")
        }
    }

    fun refreshDailyExpiryReport() {
        viewModelScope.launch {
            _dailyExpiryReport.value = repository.generateDailyExpiryReport()
        }
    }

    fun scanMedicineStrip(bitmap: Bitmap) {
        viewModelScope.launch {
            _ocrState.value = OcrUiState.Loading
            ocrRepository.extractFromImage(bitmap)
                .onSuccess { _ocrState.value = OcrUiState.Success(it) }
                .onFailure { _ocrState.value = OcrUiState.Error(it.localizedMessage ?: "OCR scan failed.") }
        }
    }

    fun resetOcrState() {
        _ocrState.value = OcrUiState.Idle
    }

    fun scanPrescription(bitmap: Bitmap, isBn: Boolean) {
        viewModelScope.launch {
            _prescriptionState.value = PrescriptionUiState.Loading
            val hints = medicines.value.map { "${it.name} ${it.strength}".trim() }
            prescriptionRepository.readPrescription(bitmap, hints, isBn)
                .onSuccess { _prescriptionState.value = PrescriptionUiState.Success(it) }
                .onFailure {
                    _prescriptionState.value = PrescriptionUiState.Error(
                        it.localizedMessage ?: if (isBn) "প্রেসক্রিপশন পড়া যায়নি।" else "Prescription scan failed.",
                    )
                }
        }
    }

    fun resetPrescriptionState() {
        _prescriptionState.value = PrescriptionUiState.Idle
    }

    fun performCloudBackup(label: String = "Manual Backup") {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val p = shopProfile.value
                if (p != null) {
                    cloudSync.upsertShopProfile(
                        p.pharmacyName, p.ownerName, p.address, p.mobile, p.email, p.currency, p.language, p.openingDate, p.setupDone,
                    )
                }
                val (json, totalItems, counts) = withContext(Dispatchers.IO) {
                    repository.exportFullBackupJson(userId)
                }
                val backupId = "bk_${System.currentTimeMillis()}"
                val res = cloudSync.uploadBackupSnapshot(
                    backupId = backupId,
                    label = label,
                    itemCount = totalItems,
                    medicineCount = counts.first,
                    invoiceCount = counts.second,
                    payloadJson = json,
                )
                val bytes = withContext(Dispatchers.Default) { json.toByteArray(Charsets.UTF_8).size.toLong() }
                if (res.isSuccess) {
                    clearAutoBackupDirty()
                    repository.recordBackupHistory("CLOUD_BACKUP", "SUCCESS", totalItems, bytes, "$label ($totalItems records)", userId)
                    emitMessage("Cloud backup succeeded ($totalItems records).")
                } else {
                    val err = res.exceptionOrNull()?.localizedMessage ?: "Cloud backup failed"
                    repository.recordBackupHistory("CLOUD_BACKUP", "FAILED", 0, 0L, err)
                    emitMessage("Backup failed: $err")
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun restoreFromCloudBackup(snapshot: CloudBackupSnapshot) {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val payloadResult = cloudSync.resolveBackupPayload(snapshot)
                val resolvedJson = payloadResult.getOrElse { err ->
                    emitMessage("Restore failed: ${err.localizedMessage ?: "Could not load backup parts."}")
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    repository.restoreFromBackupJson(userId, resolvedJson, _session.value.actorName)
                }
                    .onSuccess { count ->
                        refreshDailyExpiryReport()
                        emitMessage("Restored $count records from cloud backup.")
                    }
                    .onFailure { emitMessage("Restore failed: ${it.localizedMessage}") }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    suspend fun getLocalBackupJson(): Pair<String, Int> = withContext(Dispatchers.IO) {
        val (json, total, _) = repository.exportFullBackupJson(userId)
        val sizeBytes = json.toByteArray(Charsets.UTF_8).size.toLong()
        repository.recordBackupHistory("LOCAL_EXPORT", "SUCCESS", total, sizeBytes, "Exported $total records to JSON")
        json to total
    }

    fun restoreFromLocalJson(json: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.restoreFromBackupJson(userId, json, _session.value.actorName)
            }
                .onSuccess { count ->
                    refreshDailyExpiryReport()
                    scheduleAutoBackup()
                    emitMessage("Restored $count records from local file.")
                }
                .onFailure { emitMessage("Invalid backup file: ${it.localizedMessage}") }
        }
    }

    suspend fun getSaleItemsForInvoice(invoiceId: String): List<SaleItemEntity> {
        return saleItems.value.filter { it.invoiceId == invoiceId }
    }
}
