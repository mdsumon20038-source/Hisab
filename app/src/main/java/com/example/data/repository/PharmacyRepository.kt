package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import com.example.util.FormatUtils
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CartItemDraft(
    val medicineId: String,
    val medicineName: String,
    val genericName: String,
    val batchId: String,
    val batchNumber: String,
    val expiryDate: Long,
    val availableQty: Int,
    val unitPrice: Double,
    val unitPurchaseCost: Double,
    val quantity: Int,
    val lineDiscount: Double = 0.0,
) {
    val lineTotal: Double get() = ((unitPrice * quantity) - lineDiscount).coerceAtLeast(0.0)
    val lineProfit: Double get() = lineTotal - (unitPurchaseCost * quantity)
}

data class DailyExpiryReport(
    val generatedAt: Long,
    val expired: List<Pair<MedicineEntity, BatchEntity>>,
    val within7Days: List<Pair<MedicineEntity, BatchEntity>>,
    val within30Days: List<Pair<MedicineEntity, BatchEntity>>,
    val within60Days: List<Pair<MedicineEntity, BatchEntity>>,
    val within90Days: List<Pair<MedicineEntity, BatchEntity>>,
)

data class ReturnLineRequest(
    val saleItemId: String,
    val quantity: Int,
    val restockIfSellable: Boolean = true,
)

data class ReturnLineComputed(
    val saleItem: SaleItemEntity,
    val returnQty: Int,
    val refundValue: Double,
    val cogsReversed: Double,
    val restockRequested: Boolean,
)

data class ReturnMathSummary(
    val lines: List<ReturnLineComputed>,
    val totalRefund: Double,
    val dueReduction: Double,
    val cashRefund: Double,
    val cogsReversed: Double,
    val newGrandTotal: Double,
    val newPaidAmount: Double,
    val newDueAmount: Double,
    val newCostOfGoods: Double,
    val newGrossProfit: Double,
    val newStatus: String,
)

fun computeInvoiceReturnMath(
    invoice: SaleInvoiceEntity,
    invoiceItems: List<SaleItemEntity>,
    priorReturnedByBatch: Map<String, Int>,
    requests: List<ReturnLineRequest>,
): ReturnMathSummary {
    fun r2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0

    val computedLines = mutableListOf<ReturnLineComputed>()
    val subtotal = invoice.subtotal.takeIf { it > 0.0 } ?: invoiceItems.sumOf { it.lineTotal }

    for (req in requests) {
        if (req.quantity <= 0) continue
        val item = invoiceItems.firstOrNull { it.id == req.saleItemId } ?: continue
        val already = priorReturnedByBatch[item.batchId] ?: 0
        val maxQty = (item.quantity - already).coerceAtLeast(0)
        val safeQty = req.quantity.coerceIn(0, maxQty)
        if (safeQty <= 0) continue

        val shareRatio = if (subtotal > 0.0) item.lineTotal / subtotal else 0.0
        val netLineAfterInvoiceDiscount = (item.lineTotal - (invoice.discountAmount * shareRatio)).coerceAtLeast(0.0)
        val unitRefund = if (item.quantity > 0) netLineAfterInvoiceDiscount / item.quantity else 0.0
        val refundValue = r2(unitRefund * safeQty)
        val cogsReversed = r2(item.unitPurchaseCost * safeQty)
        computedLines += ReturnLineComputed(
            saleItem = item,
            returnQty = safeQty,
            refundValue = refundValue,
            cogsReversed = cogsReversed,
            restockRequested = req.restockIfSellable,
        )
    }

    val totalRefund = r2(computedLines.sumOf { it.refundValue }.coerceIn(0.0, invoice.grandTotal))
    val dueReduction = r2(minOf(totalRefund, invoice.dueAmount))
    val cashRefund = r2((totalRefund - dueReduction).coerceAtLeast(0.0))
    val totalCogsReversed = r2(computedLines.sumOf { it.cogsReversed }.coerceIn(0.0, invoice.totalCostOfGoods))

    val newGrandTotal = r2((invoice.grandTotal - totalRefund).coerceAtLeast(0.0))
    val newDueAmount = r2((invoice.dueAmount - dueReduction).coerceAtLeast(0.0))
    val newPaidAmount = r2((invoice.paidAmount - cashRefund).coerceAtLeast(0.0))
    val newCostOfGoods = r2((invoice.totalCostOfGoods - totalCogsReversed).coerceAtLeast(0.0))
    val newGrossProfit = r2(newGrandTotal - newCostOfGoods)

    val allSoldQty = invoiceItems.sumOf { it.quantity }
    val previouslyReturnedQty = priorReturnedByBatch.values.sum()
    val newlyReturnedQty = computedLines.sumOf { it.returnQty }
    val newStatus = when {
        allSoldQty > 0 && previouslyReturnedQty + newlyReturnedQty >= allSoldQty -> "RETURNED"
        newlyReturnedQty > 0 -> "PARTIAL_RETURN"
        else -> invoice.status
    }

    return ReturnMathSummary(
        lines = computedLines,
        totalRefund = totalRefund,
        dueReduction = dueReduction,
        cashRefund = cashRefund,
        cogsReversed = totalCogsReversed,
        newGrandTotal = newGrandTotal,
        newPaidAmount = newPaidAmount,
        newDueAmount = newDueAmount,
        newCostOfGoods = newCostOfGoods,
        newGrossProfit = newGrossProfit,
        newStatus = newStatus,
    )
}

class PharmacyRepository(
    private val db: PharmacyDatabase,
) {
    private val dao = db.pharmacyDao()

    fun observeShopProfile(uid: String): Flow<ShopProfileEntity?> = dao.observeShopProfile(uid)
    fun observeMedicines(): Flow<List<MedicineEntity>> = dao.observeMedicines()
    fun observeAllBatches(): Flow<List<BatchEntity>> = dao.observeAllBatches()
    fun observePurchases(): Flow<List<PurchaseEntity>> = dao.observePurchases()
    fun observeInvoices(): Flow<List<SaleInvoiceEntity>> = dao.observeInvoices()
    fun observeAllSaleItems(): Flow<List<SaleItemEntity>> = dao.observeAllSaleItems()
    fun observeCustomers(): Flow<List<CustomerEntity>> = dao.observeCustomers()
    fun observeCustomerPayments(): Flow<List<CustomerPaymentEntity>> = dao.observeCustomerPayments()
    fun observeSuppliers(): Flow<List<SupplierEntity>> = dao.observeSuppliers()
    fun observeSupplierPayments(): Flow<List<SupplierPaymentEntity>> = dao.observeSupplierPayments()
    fun observeReturns(): Flow<List<ReturnDamageEntity>> = dao.observeReturns()
    fun observeExpenses(): Flow<List<ExpenseEntity>> = dao.observeExpenses()
    fun observeEmployees(): Flow<List<EmployeeEntity>> = dao.observeEmployees()
    fun observeReminderSettings(uid: String): Flow<ReminderSettingsEntity?> = dao.observeReminderSettings(uid)
    fun observeBackupHistory(): Flow<List<BackupHistoryEntity>> = dao.observeBackupHistory()
    fun observeAuditLogs(): Flow<List<AuditLogEntity>> = dao.observeAuditLogs()

    suspend fun ensureDefaultsForUser(uid: String, defaultOwnerName: String, defaultEmail: String) {
        if (dao.getReminderSettings(uid) == null) {
            dao.upsertReminderSettings(
                ReminderSettingsEntity(
                    ownerUid = uid,
                    intervalsSpec = ReminderSettingsEntity.DEFAULT_INTERVALS_SPEC,
                    alarmSoundEnabled = true,
                    dailyReportHour = 9,
                    dailyReportMinute = 0,
                ),
            )
        }
        val employees = dao.getAllEmployees()
        if (employees.isEmpty()) {
            dao.upsertEmployee(
                EmployeeEntity(
                    id = "owner_${uid.take(12)}",
                    name = defaultOwnerName.ifBlank { "Owner" },
                    phone = "",
                    role = "OWNER",
                    pinCode = "1234",
                ),
            )
        }
        if (dao.getShopProfile(uid) == null) {
            dao.upsertShopProfile(
                ShopProfileEntity(
                    ownerUid = uid,
                    ownerName = defaultOwnerName,
                    email = defaultEmail,
                    language = "bn",
                    setupDone = false,
                    openingDate = FormatUtils.isoDate(System.currentTimeMillis()),
                ),
            )
        }
    }

    suspend fun saveShopProfile(profile: ShopProfileEntity, actor: String) {
        dao.upsertShopProfile(profile.copy(updatedAt = System.currentTimeMillis()))
        val employees = dao.getAllEmployees()
        val ownerEmp = employees.firstOrNull { it.role == "OWNER" }
        if (ownerEmp != null) {
            dao.upsertEmployee(ownerEmp.copy(name = profile.ownerName.ifBlank { ownerEmp.name }, phone = profile.mobile, pinCode = profile.ownerPin))
        }
        logAudit("UPDATE_PROFILE", "ShopProfile", profile.ownerUid, "Updated pharmacy profile: ${profile.pharmacyName}", actor, "OWNER")
    }

    suspend fun saveLanguage(uid: String, language: String) {
        val current = dao.getShopProfile(uid) ?: ShopProfileEntity(ownerUid = uid, language = language)
        dao.upsertShopProfile(current.copy(language = language, updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveMedicine(medicine: MedicineEntity, actor: String, role: String): Result<MedicineEntity> {
        val cleanName = medicine.name.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Medicine name is required."))
        if (medicine.defaultPurchasePrice < 0 || medicine.defaultSellingPrice < 0) {
            return Result.failure(IllegalArgumentException("Prices cannot be negative."))
        }
        val dup = dao.findDuplicateMedicine(cleanName, medicine.strength.trim(), medicine.dosageForm.trim(), medicine.id)
        if (dup != null) {
            return Result.failure(IllegalArgumentException("Duplicate medicine: ${dup.name} ${dup.strength} (${dup.dosageForm}) already exists."))
        }
        if (medicine.barcode.isNotBlank()) {
            val existingBarcode = dao.getMedicineByBarcode(medicine.barcode.trim())
            if (existingBarcode != null && existingBarcode.id != medicine.id) {
                return Result.failure(IllegalArgumentException("Barcode already assigned to ${existingBarcode.name}."))
            }
        }
        val saved = medicine.copy(
            id = medicine.id.ifBlank { UUID.randomUUID().toString() },
            name = cleanName,
            genericName = medicine.genericName.trim(),
            company = medicine.company.trim(),
            strength = medicine.strength.trim(),
            barcode = medicine.barcode.trim(),
            unitsPerStrip = medicine.unitsPerStrip.coerceAtLeast(1),
            stripsPerBox = medicine.stripsPerBox.coerceAtLeast(1),
            rackLocation = medicine.rackLocation.trim(),
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertMedicine(saved)
        logAudit(
            if (medicine.id.isBlank()) "ADD_MEDICINE" else "EDIT_MEDICINE",
            "Medicine",
            saved.id,
            "${saved.name} ${saved.strength} (${saved.company})",
            actor,
            role,
        )
        return Result.success(saved)
    }

    suspend fun ensureMedicineForPurchase(
        medicine: MedicineEntity,
        rackLocation: String,
        minStockQty: Int? = null,
        actor: String,
        role: String,
    ): Result<MedicineEntity> {
        val cleanRack = rackLocation.trim()
        val safeMinStock = minStockQty?.coerceAtLeast(0)
        val now = System.currentTimeMillis()
        if (medicine.id.isNotBlank()) {
            val existing = dao.getMedicineById(medicine.id)
                ?: return Result.failure(IllegalArgumentException("Selected medicine not found."))
            val newRack = if (cleanRack.isNotBlank() || rackLocation.isNotEmpty()) cleanRack else existing.rackLocation
            val newMinStock = safeMinStock ?: existing.minStockQty
            val rackChanged = newRack != existing.rackLocation.trim()
            val minChanged = newMinStock != existing.minStockQty
            return if (rackChanged || minChanged) {
                val updated = existing.copy(
                    rackLocation = newRack,
                    minStockQty = newMinStock,
                    updatedAt = now,
                )
                dao.upsertMedicine(updated)
                logAudit(
                    "EDIT_MEDICINE",
                    "Medicine",
                    updated.id,
                    "Updated rack ($newRack) / stock limit ($newMinStock) for ${updated.name}",
                    actor,
                    role,
                )
                Result.success(updated)
            } else {
                Result.success(existing)
            }
        }
        val cleanName = medicine.name.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Medicine name is required."))
        val dup = dao.findDuplicateMedicine(cleanName, medicine.strength.trim(), medicine.dosageForm.trim(), "")
        if (dup != null) {
            val newRack = if (cleanRack.isNotBlank()) cleanRack else dup.rackLocation
            val newMinStock = safeMinStock ?: dup.minStockQty
            return if (newRack != dup.rackLocation.trim() || newMinStock != dup.minStockQty) {
                val updated = dup.copy(
                    rackLocation = newRack,
                    minStockQty = newMinStock,
                    updatedAt = now,
                )
                dao.upsertMedicine(updated)
                Result.success(updated)
            } else {
                Result.success(dup)
            }
        }
        val created = medicine.copy(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            genericName = medicine.genericName.trim(),
            company = medicine.company.trim(),
            strength = medicine.strength.trim(),
            barcode = medicine.barcode.trim(),
            unitsPerStrip = medicine.unitsPerStrip.coerceAtLeast(1),
            stripsPerBox = medicine.stripsPerBox.coerceAtLeast(1),
            rackLocation = cleanRack,
            minStockQty = safeMinStock ?: medicine.minStockQty.coerceAtLeast(0),
            active = true,
            updatedAt = now,
        )
        dao.upsertMedicine(created)
        logAudit("ADD_MEDICINE", "Medicine", created.id, "Added from BD catalog via purchase: ${created.name} ${created.strength}", actor, role)
        return Result.success(created)
    }

    suspend fun importStarterMedicines(
        items: List<MedicineEntity>,
        actor: String,
        role: String,
    ): Pair<Int, Int> {
        var added = 0
        var skipped = 0
        val toInsert = mutableListOf<MedicineEntity>()
        val now = System.currentTimeMillis()
        for (med in items) {
            val cleanName = med.name.trim()
            if (cleanName.isBlank()) {
                skipped++
                continue
            }
            val dup = dao.findDuplicateMedicine(cleanName, med.strength.trim(), med.dosageForm.trim(), "")
            if (dup != null) {
                skipped++
                continue
            }
            toInsert += med.copy(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                genericName = med.genericName.trim(),
                company = med.company.trim(),
                strength = med.strength.trim(),
                dosageForm = med.dosageForm.trim().ifBlank { "Tablet" },
                unitsPerStrip = med.unitsPerStrip.coerceAtLeast(1),
                stripsPerBox = med.stripsPerBox.coerceAtLeast(1),
                rackLocation = med.rackLocation.trim(),
                active = true,
                createdAt = now,
                updatedAt = now,
            )
            added++
        }
        if (toInsert.isNotEmpty()) {
            dao.insertMedicines(toInsert)
            logAudit(
                "IMPORT_STARTER_CATALOG",
                "Medicine",
                "starter_bd",
                "Imported $added BD starter medicines ($skipped duplicates skipped)",
                actor,
                role,
            )
        }
        return added to skipped
    }

    suspend fun archiveMedicine(medicineId: String, actor: String, role: String): Result<Unit> {
        val existing = dao.getMedicineById(medicineId) ?: return Result.failure(IllegalArgumentException("Medicine not found."))
        dao.upsertMedicine(existing.copy(active = false, updatedAt = System.currentTimeMillis()))
        logAudit("ARCHIVE_MEDICINE", "Medicine", medicineId, "Archived ${existing.name}", actor, role)
        return Result.success(Unit)
    }

    suspend fun findMedicineByBarcode(barcode: String): MedicineEntity? =
        dao.getMedicineByBarcode(barcode.trim())

    suspend fun getBestFefoBatch(medicineId: String): BatchEntity? {
        val today = FormatUtils.startOfToday()
        return dao.getSellableBatchesFefo(medicineId, today).firstOrNull()
    }

    suspend fun getSellableBatchesFefo(medicineId: String): List<BatchEntity> =
        dao.getSellableBatchesFefo(medicineId, FormatUtils.startOfToday())

    suspend fun recordPurchase(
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
        actor: String,
        role: String,
    ): Result<PurchaseEntity> {
        if (quantity <= 0) return Result.failure(IllegalArgumentException("Quantity must be greater than zero."))
        if (unitPurchasePrice < 0 || unitSellingPrice < 0) return Result.failure(IllegalArgumentException("Prices cannot be negative."))
        if (batchNumber.isBlank()) return Result.failure(IllegalArgumentException("Batch number is required."))
        if (supplierName.isBlank()) return Result.failure(IllegalArgumentException("Supplier name is required."))

        return try {
            val savedPurchase = db.withTransaction {
                val medicine = dao.getMedicineById(medicineId)
                    ?: throw IllegalArgumentException("Selected medicine does not exist.")
                val now = System.currentTimeMillis()
                val cleanSupplierName = supplierName.trim()
                val existingSupplier = dao.getSupplierByName(cleanSupplierName)
                val supplier = existingSupplier ?: SupplierEntity(
                    id = UUID.randomUUID().toString(),
                    name = cleanSupplierName,
                    phone = supplierPhone.trim(),
                )
                val gross = quantity * unitPurchasePrice
                val totalCost = (gross - discountAmount + otherCosts).coerceAtLeast(0.0)
                val safePaid = paidAmount.coerceIn(0.0, totalCost)
                val due = (totalCost - safePaid).coerceAtLeast(0.0)

                dao.upsertSupplier(
                    supplier.copy(
                        phone = if (supplierPhone.isNotBlank()) supplierPhone.trim() else supplier.phone,
                        totalPurchases = supplier.totalPurchases + totalCost,
                        totalPaid = supplier.totalPaid + safePaid,
                        outstandingDue = supplier.outstandingDue + due,
                    ),
                )

                // Never overwrite an existing batch's purchase price: only merge if exact same batchNo + purchasePrice + expiryDate
                val matchingBatch = dao.findMatchingBatch(medicineId, batchNumber.trim(), unitPurchasePrice, expiryDate)
                val batch = if (matchingBatch != null) {
                    val updated = matchingBatch.copy(
                        qtyPurchased = matchingBatch.qtyPurchased + quantity,
                        qtyRemaining = matchingBatch.qtyRemaining + quantity,
                        sellingPrice = unitSellingPrice,
                    )
                    dao.upsertBatch(updated)
                    updated
                } else {
                    val created = BatchEntity(
                        id = UUID.randomUUID().toString(),
                        medicineId = medicineId,
                        batchNumber = batchNumber.trim(),
                        purchaseDate = now,
                        purchasePrice = unitPurchasePrice,
                        sellingPrice = unitSellingPrice,
                        qtyPurchased = quantity,
                        qtyRemaining = quantity,
                        mfgDate = mfgDate,
                        expiryDate = expiryDate,
                        supplierId = supplier.id,
                    )
                    dao.upsertBatch(created)
                    created
                }

                // Update default selling price hint on medicine only if higher/new, never erasing batch cost history
                dao.upsertMedicine(
                    medicine.copy(
                        defaultPurchasePrice = if (medicine.defaultPurchasePrice == 0.0) unitPurchasePrice else medicine.defaultPurchasePrice,
                        defaultSellingPrice = if (unitSellingPrice > 0) unitSellingPrice else medicine.defaultSellingPrice,
                        updatedAt = now,
                    ),
                )

                val purchase = PurchaseEntity(
                    id = UUID.randomUUID().toString(),
                    invoiceNumber = invoiceNumber.trim().ifBlank { "PO-${now.toString().takeLast(6)}" },
                    supplierId = supplier.id,
                    supplierName = supplier.name,
                    medicineId = medicine.id,
                    medicineName = medicine.name,
                    batchId = batch.id,
                    batchNumber = batch.batchNumber,
                    quantity = quantity,
                    unitPurchasePrice = unitPurchasePrice,
                    unitSellingPrice = unitSellingPrice,
                    discountAmount = discountAmount,
                    otherCosts = otherCosts,
                    totalCost = totalCost,
                    mfgDate = mfgDate,
                    expiryDate = expiryDate,
                    purchaseDate = now,
                    performedBy = actor,
                    notes = notes.trim(),
                )
                dao.insertPurchase(purchase)

                if (safePaid > 0.0) {
                    dao.insertSupplierPayment(
                        SupplierPaymentEntity(
                            id = UUID.randomUUID().toString(),
                            supplierId = supplier.id,
                            supplierName = supplier.name,
                            amount = safePaid,
                            paymentMethod = "CASH",
                            purchaseId = purchase.id,
                            note = "Initial payment on ${purchase.invoiceNumber}",
                            performedBy = actor,
                            createdAt = now,
                        ),
                    )
                }

                logAudit(
                    "RECORD_PURCHASE",
                    "Purchase",
                    purchase.id,
                    "Purchased $quantity of ${medicine.name} (Batch ${batch.batchNumber}) from ${supplier.name}",
                    actor,
                    role,
                )
                purchase
            }
            Result.success(savedPurchase)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updatePurchase(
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
        actor: String,
        role: String,
    ): Result<PurchaseEntity> {
        if (quantity <= 0) return Result.failure(IllegalArgumentException("পরিমাণ ০ এর বেশি হতে হবে।"))
        if (unitPurchasePrice < 0 || unitSellingPrice < 0) return Result.failure(IllegalArgumentException("দাম নেগেটিভ হতে পারবে না।"))
        if (batchNumber.isBlank()) return Result.failure(IllegalArgumentException("ব্যাচ নম্বর লিখুন।"))
        if (supplierName.isBlank()) return Result.failure(IllegalArgumentException("সাপ্লায়ার / কোম্পানির নাম লিখুন।"))

        return try {
            val updatedPurchase = db.withTransaction {
                val old = dao.getPurchaseById(purchaseId)
                    ?: throw IllegalArgumentException("ক্রয় এন্ট্রি পাওয়া যায়নি।")
                val batch = dao.getBatchById(old.batchId)
                val qtyDelta = quantity - old.quantity

                if (batch != null && batch.qtyRemaining + qtyDelta < 0) {
                    val soldCount = (batch.qtyPurchased - batch.qtyRemaining).coerceAtLeast(0)
                    throw IllegalStateException("এই ব্যাচের $soldCount পিস ইতিমধ্যে বিক্রি হয়েছে; পরিমাণ এর চেয়ে কম করা যাবে না।")
                }

                val now = System.currentTimeMillis()
                val newTotalCost = (quantity * unitPurchasePrice - discountAmount + otherCosts).coerceAtLeast(0.0)
                val costDelta = newTotalCost - old.totalCost

                val cleanSupplierName = supplierName.trim()
                val oldSupplier = old.supplierId?.let { dao.getSupplierById(it) }
                val targetSupplier = if (oldSupplier != null && oldSupplier.name.equals(cleanSupplierName, ignoreCase = true)) {
                    val updatedSup = oldSupplier.copy(
                        phone = if (supplierPhone.isNotBlank()) supplierPhone.trim() else oldSupplier.phone,
                        totalPurchases = (oldSupplier.totalPurchases + costDelta).coerceAtLeast(0.0),
                        totalPaid = (oldSupplier.totalPaid + costDelta).coerceAtLeast(0.0),
                    )
                    dao.upsertSupplier(updatedSup)
                    updatedSup
                } else {
                    if (oldSupplier != null) {
                        dao.upsertSupplier(
                            oldSupplier.copy(
                                totalPurchases = (oldSupplier.totalPurchases - old.totalCost).coerceAtLeast(0.0),
                                totalPaid = (oldSupplier.totalPaid - old.totalCost).coerceAtLeast(0.0),
                            ),
                        )
                    }
                    val existingNew = dao.getSupplierByName(cleanSupplierName)
                    val newSup = (existingNew ?: SupplierEntity(
                        id = UUID.randomUUID().toString(),
                        name = cleanSupplierName,
                        phone = supplierPhone.trim(),
                    )).let {
                        it.copy(
                            phone = if (supplierPhone.isNotBlank()) supplierPhone.trim() else it.phone,
                            totalPurchases = it.totalPurchases + newTotalCost,
                            totalPaid = it.totalPaid + newTotalCost,
                        )
                    }
                    dao.upsertSupplier(newSup)
                    newSup
                }

                if (batch != null) {
                    dao.updateBatch(
                        batch.copy(
                            batchNumber = batchNumber.trim(),
                            purchasePrice = unitPurchasePrice,
                            sellingPrice = unitSellingPrice,
                            qtyPurchased = (batch.qtyPurchased + qtyDelta).coerceAtLeast(0),
                            qtyRemaining = (batch.qtyRemaining + qtyDelta).coerceAtLeast(0),
                            mfgDate = mfgDate,
                            expiryDate = expiryDate,
                            supplierId = targetSupplier.id,
                        ),
                    )
                }

                val med = dao.getMedicineById(old.medicineId)
                if (med != null) {
                    dao.upsertMedicine(
                        med.copy(
                            rackLocation = rackLocation.trim(),
                            minStockQty = minStockQty?.coerceAtLeast(0) ?: med.minStockQty,
                            defaultSellingPrice = if (unitSellingPrice > 0) unitSellingPrice else med.defaultSellingPrice,
                            updatedAt = now,
                        ),
                    )
                }

                val saved = old.copy(
                    invoiceNumber = invoiceNumber.trim().ifBlank { old.invoiceNumber },
                    supplierId = targetSupplier.id,
                    supplierName = targetSupplier.name,
                    batchNumber = batchNumber.trim(),
                    quantity = quantity,
                    unitPurchasePrice = unitPurchasePrice,
                    unitSellingPrice = unitSellingPrice,
                    discountAmount = discountAmount,
                    otherCosts = otherCosts,
                    totalCost = newTotalCost,
                    mfgDate = mfgDate,
                    expiryDate = expiryDate,
                )
                dao.insertPurchase(saved)
                logAudit(
                    "EDIT_PURCHASE",
                    "Purchase",
                    saved.id,
                    "Edited purchase for ${saved.medicineName} (Batch ${saved.batchNumber}, Qty ${old.quantity}→$quantity)",
                    actor,
                    role,
                )
                saved
            }
            Result.success(updatedPurchase)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePurchase(
        purchaseId: String,
        actor: String,
        role: String,
    ): Result<Unit> {
        return try {
            db.withTransaction {
                val old = dao.getPurchaseById(purchaseId)
                    ?: throw IllegalArgumentException("ক্রয় এন্ট্রি পাওয়া যায়নি।")
                val batch = dao.getBatchById(old.batchId)
                if (batch != null) {
                    if (batch.qtyRemaining < old.quantity) {
                        throw IllegalStateException("এই ব্যাচের কিছু ওষুধ ইতিমধ্যে বিক্রি হয়েছে, তাই এটি ডিলিট করা যাবে না।")
                    }
                    if (batch.qtyPurchased <= old.quantity) {
                        dao.deleteBatchById(batch.id)
                    } else {
                        dao.updateBatch(
                            batch.copy(
                                qtyPurchased = batch.qtyPurchased - old.quantity,
                                qtyRemaining = batch.qtyRemaining - old.quantity,
                            ),
                        )
                    }
                }
                val oldSupplier = old.supplierId?.let { dao.getSupplierById(it) }
                if (oldSupplier != null) {
                    dao.upsertSupplier(
                        oldSupplier.copy(
                            totalPurchases = (oldSupplier.totalPurchases - old.totalCost).coerceAtLeast(0.0),
                            totalPaid = (oldSupplier.totalPaid - old.totalCost).coerceAtLeast(0.0),
                        ),
                    )
                }
                dao.deletePurchaseById(old.id)
                logAudit(
                    "DELETE_PURCHASE",
                    "Purchase",
                    old.id,
                    "Deleted purchase for ${old.medicineName} (Batch ${old.batchNumber}, Qty ${old.quantity})",
                    actor,
                    role,
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun completeSaleAtomic(
        cart: List<CartItemDraft>,
        invoiceDiscount: Double,
        paymentMethod: String,
        paidAmountInput: Double,
        customerId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
        actor: String,
        role: String,
    ): Result<SaleInvoiceEntity> {
        if (cart.isEmpty()) return Result.failure(IllegalArgumentException("Cart is empty."))
        if (invoiceDiscount < 0) return Result.failure(IllegalArgumentException("Discount cannot be negative."))

        return try {
            val invoice = db.withTransaction {
                val now = System.currentTimeMillis()
                val todayStart = FormatUtils.startOfToday(now)

                // Consolidate per-batch checks to guarantee no duplicate stock deduction or negative inventory
                val qtyByBatch = cart.groupBy { it.batchId }.mapValues { entry -> entry.value.sumOf { it.quantity } }
                val verifiedBatches = mutableMapOf<String, BatchEntity>()

                for ((batchId, totalQtyNeeded) in qtyByBatch) {
                    if (totalQtyNeeded <= 0) throw IllegalArgumentException("Item quantity must be positive.")
                    val batch = dao.getBatchById(batchId)
                        ?: throw IllegalStateException("Batch not found. Please refresh cart.")
                    if (batch.expiryDate < todayStart) {
                        throw IllegalStateException("Batch ${batch.batchNumber} is EXPIRED and blocked from sale!")
                    }
                    if (batch.qtyRemaining < totalQtyNeeded) {
                        throw IllegalStateException("Insufficient stock for batch ${batch.batchNumber} (available: ${batch.qtyRemaining}).")
                    }
                    verifiedBatches[batchId] = batch
                }

                val subtotal = cart.sumOf { it.lineTotal }
                val safeDiscount = invoiceDiscount.coerceIn(0.0, subtotal)
                val grandTotal = (subtotal - safeDiscount).coerceAtLeast(0.0)
                val paidAmount = when (paymentMethod.uppercase()) {
                    "DUE" -> 0.0
                    "PARTIAL" -> paidAmountInput.coerceIn(0.0, grandTotal)
                    else -> paidAmountInput.coerceIn(0.0, grandTotal)
                }
                val dueAmount = (grandTotal - paidAmount).coerceAtLeast(0.0)
                val resolvedPaymentMethod = when {
                    paymentMethod.uppercase() == "DUE" || paidAmount == 0.0 -> "DUE"
                    dueAmount > 0.009 -> "PARTIAL"
                    else -> paymentMethod.uppercase()
                }

                val cleanName = customerName.trim()
                val cleanPhone = customerPhone.trim()
                val normPhone = cleanPhone.filter { it.isDigit() }

                val existingMatchedCustomer = when {
                    !customerId.isNullOrBlank() -> dao.getCustomerById(customerId)
                    normPhone.length >= 6 || cleanName.isNotBlank() -> {
                        val allCustomers = dao.getAllCustomers()
                        (if (normPhone.length >= 6) {
                            allCustomers.firstOrNull { it.phone.filter { c -> c.isDigit() } == normPhone }
                        } else null) ?: (if (cleanName.isNotBlank()) {
                            allCustomers.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }
                        } else null)
                    }
                    else -> null
                }

                val resolvedCustomer = when {
                    existingMatchedCustomer != null -> {
                        if (existingMatchedCustomer.phone.isBlank() && cleanPhone.isNotBlank()) {
                            existingMatchedCustomer.copy(phone = cleanPhone)
                        } else {
                            existingMatchedCustomer
                        }
                    }
                    dueAmount > 0.009 && (cleanName.isNotBlank() || cleanPhone.isNotBlank()) -> CustomerEntity(
                        id = UUID.randomUUID().toString(),
                        name = cleanName.ifBlank { cleanPhone },
                        phone = cleanPhone,
                    )
                    else -> null
                }

                if (dueAmount > 0.009 && resolvedCustomer == null) {
                    throw IllegalArgumentException("বাকির জন্য কাস্টমারের নাম বা মোবাইল নম্বর লিখুন। (Enter customer name or phone for due sale.)")
                }

                // Deduct stock atomically
                for ((batchId, qty) in qtyByBatch) {
                    val b = verifiedBatches.getValue(batchId)
                    dao.updateBatch(b.copy(qtyRemaining = b.qtyRemaining - qty))
                }

                val invoiceId = UUID.randomUUID().toString()
                val prefix = FormatUtils.invoicePrefix(now)
                val seq = dao.countInvoicesWithPrefix("$prefix%") + 1
                val invoiceNumber = "$prefix${seq.toString().padStart(4, '0')}"

                val saleItems = cart.map { item ->
                    val batch = verifiedBatches.getValue(item.batchId)
                    val lineTotal = item.lineTotal
                    val lineCost = batch.purchasePrice * item.quantity
                    SaleItemEntity(
                        id = UUID.randomUUID().toString(),
                        invoiceId = invoiceId,
                        medicineId = item.medicineId,
                        medicineName = item.medicineName,
                        genericName = item.genericName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        expiryDate = batch.expiryDate,
                        quantity = item.quantity,
                        unitPrice = item.unitPrice,
                        unitPurchaseCost = batch.purchasePrice,
                        lineDiscount = item.lineDiscount,
                        lineTotal = lineTotal,
                        lineProfit = lineTotal - lineCost,
                    )
                }

                val totalCostOfGoods = saleItems.sumOf { it.unitPurchaseCost * it.quantity }
                val grossProfit = grandTotal - totalCostOfGoods

                val savedInvoice = SaleInvoiceEntity(
                    id = invoiceId,
                    invoiceNumber = invoiceNumber,
                    customerId = resolvedCustomer?.id,
                    customerName = resolvedCustomer?.name ?: customerName.trim(),
                    customerPhone = resolvedCustomer?.phone ?: customerPhone.trim(),
                    subtotal = subtotal,
                    discountAmount = safeDiscount,
                    grandTotal = grandTotal,
                    paidAmount = paidAmount,
                    dueAmount = dueAmount,
                    paymentMethod = resolvedPaymentMethod,
                    totalCostOfGoods = totalCostOfGoods,
                    grossProfit = grossProfit,
                    status = "COMPLETED",
                    performedBy = actor,
                    notes = notes.trim(),
                    createdAt = now,
                )
                dao.insertInvoice(savedInvoice)
                dao.insertSaleItems(saleItems)

                if (resolvedCustomer != null) {
                    dao.upsertCustomer(
                        resolvedCustomer.copy(
                            totalPurchases = resolvedCustomer.totalPurchases + grandTotal,
                            totalPayments = resolvedCustomer.totalPayments + paidAmount,
                            outstandingDue = resolvedCustomer.outstandingDue + dueAmount,
                        ),
                    )
                    if (paidAmount > 0.0) {
                        dao.insertCustomerPayment(
                            CustomerPaymentEntity(
                                id = UUID.randomUUID().toString(),
                                customerId = resolvedCustomer.id,
                                customerName = resolvedCustomer.name,
                                amount = paidAmount,
                                paymentMethod = if (paymentMethod == "PARTIAL") "CASH" else paymentMethod,
                                invoiceId = invoiceId,
                                note = "Sale $invoiceNumber",
                                performedBy = actor,
                                createdAt = now,
                            ),
                        )
                    }
                }

                logAudit(
                    "COMPLETE_SALE",
                    "SaleInvoice",
                    invoiceId,
                    "Invoice $invoiceNumber • ${cart.size} items • Total ৳$grandTotal (Paid ৳$paidAmount, Due ৳$dueAmount)",
                    actor,
                    role,
                )
                savedInvoice
            }
            Result.success(invoice)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelInvoiceReversal(invoiceId: String, reason: String, actor: String, role: String): Result<Unit> {
        if (role != "OWNER") return Result.failure(SecurityException("Owner authorization required to cancel invoices."))
        return try {
            db.withTransaction {
                val invoice = dao.getInvoiceById(invoiceId) ?: throw IllegalArgumentException("Invoice not found.")
                if (invoice.status == "CANCELLED") throw IllegalStateException("Invoice is already cancelled.")
                val items = dao.getSaleItemsForInvoice(invoiceId)
                val today = FormatUtils.startOfToday()
                for (item in items) {
                    val batch = dao.getBatchById(item.batchId)
                    if (batch != null && batch.expiryDate >= today) {
                        dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining + item.quantity))
                    }
                }
                if (invoice.customerId != null && invoice.dueAmount > 0) {
                    val cust = dao.getCustomerById(invoice.customerId)
                    if (cust != null) {
                        dao.upsertCustomer(
                            cust.copy(outstandingDue = (cust.outstandingDue - invoice.dueAmount).coerceAtLeast(0.0)),
                        )
                    }
                }
                dao.updateInvoice(invoice.copy(status = "CANCELLED", notes = "${invoice.notes} | Cancelled: $reason".trim()))
                logAudit("CANCEL_INVOICE", "SaleInvoice", invoiceId, "Reversed ${invoice.invoiceNumber}: $reason", actor, role)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun processInvoiceReturnAtomic(
        invoiceId: String,
        requests: List<ReturnLineRequest>,
        reason: String,
        actor: String,
        role: String,
    ): Result<ReturnMathSummary> {
        if (requests.none { it.quantity > 0 }) {
            return Result.failure(IllegalArgumentException("Select at least 1 unit to return."))
        }
        return try {
            val summary = db.withTransaction {
                val invoice = dao.getInvoiceById(invoiceId)
                    ?: throw IllegalArgumentException("Invoice not found.")
                if (invoice.status == "CANCELLED") {
                    throw IllegalStateException("Cancelled invoices cannot accept returns.")
                }
                if (invoice.status == "RETURNED") {
                    throw IllegalStateException("This invoice has already been fully returned.")
                }
                val invoiceItems = dao.getSaleItemsForInvoice(invoiceId)
                if (invoiceItems.isEmpty()) {
                    throw IllegalStateException("No line items found for this invoice.")
                }
                val priorReturns = dao.getSalesReturnsForInvoice(invoiceId)
                val priorReturnedByBatch = priorReturns
                    .groupBy { it.batchId }
                    .mapValues { e -> e.value.sumOf { it.quantity } }

                val math = computeInvoiceReturnMath(invoice, invoiceItems, priorReturnedByBatch, requests)
                if (math.lines.isEmpty()) {
                    throw IllegalArgumentException("Selected quantities exceed remaining returnable units.")
                }

                val now = System.currentTimeMillis()
                var restockedUnits = 0
                val cleanReason = reason.trim().ifBlank { "Customer return" }

                for (line in math.lines) {
                    val item = line.saleItem
                    val batch = dao.getBatchById(item.batchId)
                    val expired = if (batch != null) FormatUtils.isExpired(batch.expiryDate, now) else FormatUtils.isExpired(item.expiryDate, now)
                    val willRestock = line.restockRequested && batch != null && !expired
                    if (willRestock && batch != null) {
                        dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining + line.returnQty))
                        restockedUnits += line.returnQty
                    }
                    val entry = ReturnDamageEntity(
                        id = UUID.randomUUID().toString(),
                        type = "SALES_RETURN",
                        invoiceId = invoice.id,
                        invoiceNumber = invoice.invoiceNumber,
                        medicineId = item.medicineId,
                        medicineName = item.medicineName,
                        batchId = item.batchId,
                        batchNumber = item.batchNumber,
                        quantity = line.returnQty,
                        unitValue = if (line.returnQty > 0) line.refundValue / line.returnQty else 0.0,
                        totalValue = line.refundValue,
                        restocked = willRestock,
                        reason = cleanReason,
                        performedBy = actor,
                        createdAt = now,
                    )
                    dao.insertReturn(entry)
                }

                if (invoice.customerId != null) {
                    val cust = dao.getCustomerById(invoice.customerId)
                    if (cust != null) {
                        dao.upsertCustomer(
                            cust.copy(
                                totalPurchases = (cust.totalPurchases - math.totalRefund).coerceAtLeast(0.0),
                                totalPayments = (cust.totalPayments - math.cashRefund).coerceAtLeast(0.0),
                                outstandingDue = (cust.outstandingDue - math.dueReduction).coerceAtLeast(0.0),
                            ),
                        )
                    }
                }

                val returnNote = "Return ৳${math.totalRefund} (Due -৳${math.dueReduction}, Cash Refund ৳${math.cashRefund}): $cleanReason"
                val mergedNotes = listOf(invoice.notes, returnNote).filter { it.isNotBlank() }.joinToString(" | ")
                dao.updateInvoice(
                    invoice.copy(
                        grandTotal = math.newGrandTotal,
                        paidAmount = math.newPaidAmount,
                        dueAmount = math.newDueAmount,
                        totalCostOfGoods = math.newCostOfGoods,
                        grossProfit = math.newGrossProfit,
                        status = math.newStatus,
                        notes = mergedNotes,
                    ),
                )

                logAudit(
                    "INVOICE_RETURN",
                    "SaleInvoice",
                    invoice.id,
                    "Return on ${invoice.invoiceNumber}: ৳${math.totalRefund} (Due -৳${math.dueReduction}, Cash ৳${math.cashRefund}, Restocked $restockedUnits pcs) • $cleanReason",
                    actor,
                    role,
                )
                math
            }
            Result.success(summary)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addCustomer(name: String, phone: String, address: String, actor: String): Result<CustomerEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Customer name is required."))
        val cust = CustomerEntity(id = UUID.randomUUID().toString(), name = name.trim(), phone = phone.trim(), address = address.trim())
        dao.upsertCustomer(cust)
        logAudit("ADD_CUSTOMER", "Customer", cust.id, "Added customer ${cust.name}", actor, "USER")
        return Result.success(cust)
    }

    suspend fun recordCustomerDuePayment(
        customerId: String,
        amount: Double,
        paymentMethod: String,
        note: String,
        actor: String,
    ): Result<Unit> {
        if (amount <= 0) return Result.failure(IllegalArgumentException("Payment amount must be positive."))
        return try {
            db.withTransaction {
                val cust = dao.getCustomerById(customerId) ?: throw IllegalArgumentException("Customer not found.")
                val pay = amount.coerceAtMost(cust.outstandingDue.coerceAtLeast(amount))
                dao.upsertCustomer(
                    cust.copy(
                        totalPayments = cust.totalPayments + pay,
                        outstandingDue = (cust.outstandingDue - pay).coerceAtLeast(0.0),
                    ),
                )
                dao.insertCustomerPayment(
                    CustomerPaymentEntity(
                        id = UUID.randomUUID().toString(),
                        customerId = cust.id,
                        customerName = cust.name,
                        amount = pay,
                        paymentMethod = paymentMethod,
                        note = note.trim(),
                        performedBy = actor,
                    ),
                )
                logAudit("CUSTOMER_PAYMENT", "Customer", cust.id, "Collected ৳$pay from ${cust.name}", actor, "USER")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addSupplier(name: String, phone: String, address: String, actor: String): Result<SupplierEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Supplier name is required."))
        val existing = dao.getSupplierByName(name.trim())
        if (existing != null) return Result.failure(IllegalArgumentException("Supplier already exists."))
        val sup = SupplierEntity(id = UUID.randomUUID().toString(), name = name.trim(), phone = phone.trim(), address = address.trim())
        dao.upsertSupplier(sup)
        logAudit("ADD_SUPPLIER", "Supplier", sup.id, "Added supplier ${sup.name}", actor, "OWNER")
        return Result.success(sup)
    }

    suspend fun recordSupplierPayment(
        supplierId: String,
        amount: Double,
        paymentMethod: String,
        note: String,
        actor: String,
    ): Result<Unit> {
        if (amount <= 0) return Result.failure(IllegalArgumentException("Payment amount must be positive."))
        return try {
            db.withTransaction {
                val sup = dao.getSupplierById(supplierId) ?: throw IllegalArgumentException("Supplier not found.")
                dao.upsertSupplier(
                    sup.copy(
                        totalPaid = sup.totalPaid + amount,
                        outstandingDue = (sup.outstandingDue - amount).coerceAtLeast(0.0),
                    ),
                )
                dao.insertSupplierPayment(
                    SupplierPaymentEntity(
                        id = UUID.randomUUID().toString(),
                        supplierId = sup.id,
                        supplierName = sup.name,
                        amount = amount,
                        paymentMethod = paymentMethod,
                        note = note.trim(),
                        performedBy = actor,
                    ),
                )
                logAudit("SUPPLIER_PAYMENT", "Supplier", sup.id, "Paid ৳$amount to ${sup.name}", actor, "OWNER")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordReturnOrDamage(
        type: String,
        invoiceNumber: String?,
        medicineId: String,
        batchId: String,
        quantity: Int,
        reason: String,
        restockIfSellable: Boolean,
        actor: String,
        role: String,
    ): Result<Unit> {
        if (quantity <= 0) return Result.failure(IllegalArgumentException("Quantity must be positive."))
        return try {
            db.withTransaction {
                val med = dao.getMedicineById(medicineId) ?: throw IllegalArgumentException("Medicine not found.")
                val batch = dao.getBatchById(batchId) ?: throw IllegalArgumentException("Batch not found.")
                val expired = FormatUtils.isExpired(batch.expiryDate)
                val willRestock = type == "SALES_RETURN" && restockIfSellable && !expired

                if (type == "SALES_RETURN") {
                    if (willRestock) {
                        dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining + quantity))
                    }
                } else {
                    if (batch.qtyRemaining < quantity) {
                        throw IllegalStateException("Cannot remove $quantity units; only ${batch.qtyRemaining} remaining.")
                    }
                    dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining - quantity))
                }

                val value = if (type == "SALES_RETURN") batch.sellingPrice else batch.purchasePrice
                val entry = ReturnDamageEntity(
                    id = UUID.randomUUID().toString(),
                    type = type,
                    invoiceNumber = invoiceNumber?.trim()?.takeIf { it.isNotBlank() },
                    medicineId = med.id,
                    medicineName = med.name,
                    batchId = batch.id,
                    batchNumber = batch.batchNumber,
                    quantity = quantity,
                    unitValue = value,
                    totalValue = value * quantity,
                    restocked = willRestock,
                    reason = reason.trim(),
                    performedBy = actor,
                )
                dao.insertReturn(entry)
                logAudit("RETURN_DAMAGE", "ReturnDamage", entry.id, "$type: $quantity of ${med.name} (${batch.batchNumber}) restocked=$willRestock", actor, role)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addExpense(title: String, category: String, amount: Double, note: String, actor: String): Result<Unit> {
        if (title.isBlank() || amount <= 0) return Result.failure(IllegalArgumentException("Enter valid expense title and amount."))
        val expense = ExpenseEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            category = category.trim().ifBlank { "Shop" },
            amount = amount,
            note = note.trim(),
            performedBy = actor,
        )
        dao.insertExpense(expense)
        logAudit("ADD_EXPENSE", "Expense", expense.id, "${expense.title}: ৳${expense.amount}", actor, "OWNER")
        return Result.success(Unit)
    }

    suspend fun saveEmployee(emp: EmployeeEntity, actor: String): Result<Unit> {
        if (emp.name.isBlank()) return Result.failure(IllegalArgumentException("Employee name is required."))
        val clean = emp.copy(id = emp.id.ifBlank { UUID.randomUUID().toString() }, name = emp.name.trim(), phone = emp.phone.trim())
        dao.upsertEmployee(clean)
        logAudit("SAVE_EMPLOYEE", "Employee", clean.id, "${clean.role}: ${clean.name} (active=${clean.active})", actor, "OWNER")
        return Result.success(Unit)
    }

    suspend fun saveReminderSettings(settings: ReminderSettingsEntity, actor: String) {
        dao.upsertReminderSettings(settings.copy(updatedAt = System.currentTimeMillis()))
        logAudit(
            "UPDATE_REMINDERS",
            "ReminderSettings",
            settings.ownerUid,
            "Intervals=${settings.intervalsSpec}, Alarm=${settings.alarmSoundEnabled}, Daily=${settings.dailyReportHour}:${settings.dailyReportMinute}",
            actor,
            "OWNER",
        )
    }

    suspend fun restoreDefaultReminders(uid: String, actor: String) {
        saveReminderSettings(
            ReminderSettingsEntity(
                ownerUid = uid,
                intervalsSpec = ReminderSettingsEntity.DEFAULT_INTERVALS_SPEC,
                alarmSoundEnabled = true,
                dailyReportHour = 9,
                dailyReportMinute = 0,
            ),
            actor,
        )
    }

    suspend fun generateDailyExpiryReport(nowMillis: Long = System.currentTimeMillis()): DailyExpiryReport {
        val medMap = dao.getAllMedicines().associateBy { it.id }
        val activeBatches = dao.getAllBatches().filter { it.qtyRemaining > 0 }
        val expired = mutableListOf<Pair<MedicineEntity, BatchEntity>>()
        val d7 = mutableListOf<Pair<MedicineEntity, BatchEntity>>()
        val d30 = mutableListOf<Pair<MedicineEntity, BatchEntity>>()
        val d60 = mutableListOf<Pair<MedicineEntity, BatchEntity>>()
        val d90 = mutableListOf<Pair<MedicineEntity, BatchEntity>>()

        for (b in activeBatches.sortedBy { it.expiryDate }) {
            val med = medMap[b.medicineId] ?: continue
            val days = FormatUtils.daysUntilExpiry(b.expiryDate, nowMillis)
            when {
                days < 0 -> expired.add(med to b)
                days <= 7 -> d7.add(med to b)
                days <= 30 -> d30.add(med to b)
                days <= 60 -> d60.add(med to b)
                days <= 90 -> d90.add(med to b)
            }
        }
        return DailyExpiryReport(nowMillis, expired, d7, d30, d60, d90)
    }

    suspend fun exportFullBackupJson(uid: String): Triple<String, Int, Pair<Int, Int>> {
        val medicines = dao.getAllMedicines()
        val batches = dao.getAllBatches()
        val purchases = dao.getAllPurchases()
        val invoices = dao.getAllInvoices()
        val saleItems = dao.getAllSaleItems()
        val customers = dao.getAllCustomers()
        val custPayments = dao.getAllCustomerPayments()
        val suppliers = dao.getAllSuppliers()
        val supPayments = dao.getAllSupplierPayments()
        val returns = dao.getAllReturns()
        val expenses = dao.getAllExpenses()
        val employees = dao.getAllEmployees()
        val profile = dao.getShopProfile(uid)
        val reminders = dao.getReminderSettings(uid)

        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            profile?.let { p ->
                put("profile", JSONObject().apply {
                    put("pharmacyName", p.pharmacyName); put("ownerName", p.ownerName)
                    put("address", p.address); put("mobile", p.mobile); put("email", p.email)
                    put("currency", p.currency); put("language", p.language); put("openingDate", p.openingDate)
                    put("setupDone", p.setupDone); put("ownerPin", p.ownerPin)
                })
            }
            reminders?.let { r ->
                put("reminders", JSONObject().apply {
                    put("intervalsSpec", r.intervalsSpec); put("alarmSoundEnabled", r.alarmSoundEnabled)
                    put("dailyReportHour", r.dailyReportHour); put("dailyReportMinute", r.dailyReportMinute)
                })
            }
            put("medicines", JSONArray(medicines.map { m ->
                JSONObject().apply {
                    put("id", m.id); put("name", m.name); put("genericName", m.genericName)
                    put("company", m.company); put("strength", m.strength); put("dosageForm", m.dosageForm)
                    put("barcode", m.barcode); put("category", m.category); put("unit", m.unit)
                    put("unitsPerStrip", m.unitsPerStrip); put("stripsPerBox", m.stripsPerBox)
                    put("rackLocation", m.rackLocation)
                    put("defaultPurchasePrice", m.defaultPurchasePrice); put("defaultSellingPrice", m.defaultSellingPrice)
                    put("minStockQty", m.minStockQty); put("active", m.active)
                }
            }))
            put("batches", JSONArray(batches.map { b ->
                JSONObject().apply {
                    put("id", b.id); put("medicineId", b.medicineId); put("batchNumber", b.batchNumber)
                    put("purchaseDate", b.purchaseDate); put("purchasePrice", b.purchasePrice)
                    put("sellingPrice", b.sellingPrice); put("qtyPurchased", b.qtyPurchased)
                    put("qtyRemaining", b.qtyRemaining); put("mfgDate", b.mfgDate ?: 0L); put("expiryDate", b.expiryDate)
                    put("supplierId", b.supplierId ?: "")
                }
            }))
            put("purchases", JSONArray(purchases.map { p ->
                JSONObject().apply {
                    put("id", p.id); put("invoiceNumber", p.invoiceNumber); put("supplierId", p.supplierId ?: "")
                    put("supplierName", p.supplierName); put("medicineId", p.medicineId); put("medicineName", p.medicineName)
                    put("batchId", p.batchId); put("batchNumber", p.batchNumber); put("quantity", p.quantity)
                    put("unitPurchasePrice", p.unitPurchasePrice); put("unitSellingPrice", p.unitSellingPrice)
                    put("discountAmount", p.discountAmount); put("otherCosts", p.otherCosts)
                    put("totalCost", p.totalCost); put("mfgDate", p.mfgDate ?: 0L)
                    put("expiryDate", p.expiryDate); put("purchaseDate", p.purchaseDate)
                    put("performedBy", p.performedBy); put("notes", p.notes)
                }
            }))
            put("invoices", JSONArray(invoices.map { i ->
                JSONObject().apply {
                    put("id", i.id); put("invoiceNumber", i.invoiceNumber); put("customerId", i.customerId ?: "")
                    put("customerName", i.customerName); put("customerPhone", i.customerPhone)
                    put("subtotal", i.subtotal); put("discountAmount", i.discountAmount); put("grandTotal", i.grandTotal)
                    put("paidAmount", i.paidAmount); put("dueAmount", i.dueAmount); put("paymentMethod", i.paymentMethod)
                    put("totalCostOfGoods", i.totalCostOfGoods); put("grossProfit", i.grossProfit)
                    put("status", i.status); put("performedBy", i.performedBy); put("notes", i.notes); put("createdAt", i.createdAt)
                }
            }))
            put("saleItems", JSONArray(saleItems.map { s ->
                JSONObject().apply {
                    put("id", s.id); put("invoiceId", s.invoiceId); put("medicineId", s.medicineId)
                    put("medicineName", s.medicineName); put("genericName", s.genericName)
                    put("batchId", s.batchId); put("batchNumber", s.batchNumber); put("expiryDate", s.expiryDate)
                    put("quantity", s.quantity); put("unitPrice", s.unitPrice); put("unitPurchaseCost", s.unitPurchaseCost)
                    put("lineDiscount", s.lineDiscount); put("lineTotal", s.lineTotal); put("lineProfit", s.lineProfit)
                }
            }))
            put("customers", JSONArray(customers.map { c ->
                JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("phone", c.phone); put("address", c.address)
                    put("totalPurchases", c.totalPurchases); put("totalPayments", c.totalPayments); put("outstandingDue", c.outstandingDue)
                }
            }))
            put("customerPayments", JSONArray(custPayments.map { c ->
                JSONObject().apply {
                    put("id", c.id); put("customerId", c.customerId); put("customerName", c.customerName)
                    put("amount", c.amount); put("paymentMethod", c.paymentMethod); put("invoiceId", c.invoiceId ?: "")
                    put("note", c.note); put("performedBy", c.performedBy); put("createdAt", c.createdAt)
                }
            }))
            put("suppliers", JSONArray(suppliers.map { s ->
                JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("phone", s.phone); put("address", s.address)
                    put("totalPurchases", s.totalPurchases); put("totalPaid", s.totalPaid); put("outstandingDue", s.outstandingDue)
                }
            }))
            put("supplierPayments", JSONArray(supPayments.map { s ->
                JSONObject().apply {
                    put("id", s.id); put("supplierId", s.supplierId); put("supplierName", s.supplierName)
                    put("amount", s.amount); put("paymentMethod", s.paymentMethod); put("purchaseId", s.purchaseId ?: "")
                    put("note", s.note); put("performedBy", s.performedBy); put("createdAt", s.createdAt)
                }
            }))
            put("returns", JSONArray(returns.map { r ->
                JSONObject().apply {
                    put("id", r.id); put("type", r.type)
                    put("invoiceId", r.invoiceId ?: "")
                    put("invoiceNumber", r.invoiceNumber ?: "")
                    put("medicineId", r.medicineId); put("medicineName", r.medicineName)
                    put("batchId", r.batchId); put("batchNumber", r.batchNumber); put("quantity", r.quantity)
                    put("unitValue", r.unitValue); put("totalValue", r.totalValue); put("restocked", r.restocked)
                    put("reason", r.reason); put("performedBy", r.performedBy); put("createdAt", r.createdAt)
                }
            }))
            put("expenses", JSONArray(expenses.map { e ->
                JSONObject().apply {
                    put("id", e.id); put("title", e.title); put("category", e.category)
                    put("amount", e.amount); put("date", e.date); put("note", e.note); put("performedBy", e.performedBy)
                }
            }))
            put("employees", JSONArray(employees.map { e ->
                JSONObject().apply {
                    put("id", e.id); put("name", e.name); put("phone", e.phone)
                    put("role", e.role); put("pinCode", e.pinCode); put("active", e.active)
                }
            }))
        }
        val total = medicines.size + batches.size + purchases.size + invoices.size + customers.size + suppliers.size + expenses.size + returns.size
        return Triple(root.toString(), total, Pair(medicines.size, invoices.size))
    }

    suspend fun restoreFromBackupJson(uid: String, jsonStr: String, actor: String): Result<Int> {
        return try {
            val root = JSONObject(jsonStr)
            var restored = 0
            db.withTransaction {
                root.optJSONObject("profile")?.let { p ->
                    val existing = dao.getShopProfile(uid) ?: ShopProfileEntity(ownerUid = uid)
                    dao.upsertShopProfile(
                        existing.copy(
                            pharmacyName = p.optString("pharmacyName", existing.pharmacyName),
                            ownerName = p.optString("ownerName", existing.ownerName),
                            address = p.optString("address", existing.address),
                            mobile = p.optString("mobile", existing.mobile),
                            email = p.optString("email", existing.email),
                            currency = p.optString("currency", "BDT"),
                            language = p.optString("language", "bn"),
                            openingDate = p.optString("openingDate", existing.openingDate),
                            setupDone = p.optBoolean("setupDone", true),
                            ownerPin = p.optString("ownerPin", existing.ownerPin),
                        ),
                    )
                }
                root.optJSONObject("reminders")?.let { r ->
                    dao.upsertReminderSettings(
                        ReminderSettingsEntity(
                            ownerUid = uid,
                            intervalsSpec = r.optString("intervalsSpec", ReminderSettingsEntity.DEFAULT_INTERVALS_SPEC),
                            alarmSoundEnabled = r.optBoolean("alarmSoundEnabled", true),
                            dailyReportHour = r.optInt("dailyReportHour", 9),
                            dailyReportMinute = r.optInt("dailyReportMinute", 0),
                        ),
                    )
                }
                root.optJSONArray("medicines")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        MedicineEntity(
                            id = o.getString("id"), name = o.getString("name"),
                            genericName = o.optString("genericName"), company = o.optString("company"),
                            strength = o.optString("strength"), dosageForm = o.optString("dosageForm", "Tablet"),
                            barcode = o.optString("barcode"), category = o.optString("category", "General"),
                            unit = o.optString("unit", "Piece"),
                            unitsPerStrip = o.optInt("unitsPerStrip", 10).coerceAtLeast(1),
                            stripsPerBox = o.optInt("stripsPerBox", 10).coerceAtLeast(1),
                            rackLocation = o.optString("rackLocation", ""),
                            defaultPurchasePrice = o.optDouble("defaultPurchasePrice"),
                            defaultSellingPrice = o.optDouble("defaultSellingPrice"),
                            minStockQty = o.optInt("minStockQty", 10), active = o.optBoolean("active", true),
                        )
                    }
                    dao.insertMedicines(list); restored += list.size
                }
                root.optJSONArray("batches")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        BatchEntity(
                            id = o.getString("id"), medicineId = o.getString("medicineId"),
                            batchNumber = o.getString("batchNumber"), purchaseDate = o.optLong("purchaseDate"),
                            purchasePrice = o.optDouble("purchasePrice"), sellingPrice = o.optDouble("sellingPrice"),
                            qtyPurchased = o.optInt("qtyPurchased"), qtyRemaining = o.optInt("qtyRemaining"),
                            mfgDate = o.optLong("mfgDate").takeIf { it > 0L }, expiryDate = o.getLong("expiryDate"),
                            supplierId = o.optString("supplierId").takeIf { it.isNotBlank() },
                        )
                    }
                    dao.insertBatches(list); restored += list.size
                }
                root.optJSONArray("purchases")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        PurchaseEntity(
                            id = o.getString("id"), invoiceNumber = o.optString("invoiceNumber"),
                            supplierId = o.optString("supplierId").takeIf { it.isNotBlank() },
                            supplierName = o.optString("supplierName"), medicineId = o.getString("medicineId"),
                            medicineName = o.optString("medicineName"), batchId = o.getString("batchId"),
                            batchNumber = o.optString("batchNumber"), quantity = o.optInt("quantity"),
                            unitPurchasePrice = o.optDouble("unitPurchasePrice"), unitSellingPrice = o.optDouble("unitSellingPrice"),
                            discountAmount = o.optDouble("discountAmount"), otherCosts = o.optDouble("otherCosts"),
                            totalCost = o.optDouble("totalCost"),
                            mfgDate = o.optLong("mfgDate").takeIf { it > 0L },
                            expiryDate = o.getLong("expiryDate"),
                            purchaseDate = o.optLong("purchaseDate"), performedBy = o.optString("performedBy", "Owner"),
                            notes = o.optString("notes"),
                        )
                    }
                    dao.insertPurchases(list); restored += list.size
                }
                root.optJSONArray("invoices")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        SaleInvoiceEntity(
                            id = o.getString("id"), invoiceNumber = o.getString("invoiceNumber"),
                            customerId = o.optString("customerId").takeIf { it.isNotBlank() },
                            customerName = o.optString("customerName"), customerPhone = o.optString("customerPhone"),
                            subtotal = o.optDouble("subtotal"), discountAmount = o.optDouble("discountAmount"),
                            grandTotal = o.optDouble("grandTotal"), paidAmount = o.optDouble("paidAmount"),
                            dueAmount = o.optDouble("dueAmount"), paymentMethod = o.optString("paymentMethod", "CASH"),
                            totalCostOfGoods = o.optDouble("totalCostOfGoods"), grossProfit = o.optDouble("grossProfit"),
                            status = o.optString("status", "COMPLETED"), performedBy = o.optString("performedBy", "Owner"),
                            notes = o.optString("notes"), createdAt = o.optLong("createdAt"),
                        )
                    }
                    dao.insertInvoices(list); restored += list.size
                }
                root.optJSONArray("saleItems")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        SaleItemEntity(
                            id = o.getString("id"), invoiceId = o.getString("invoiceId"),
                            medicineId = o.getString("medicineId"), medicineName = o.optString("medicineName"),
                            genericName = o.optString("genericName"), batchId = o.getString("batchId"),
                            batchNumber = o.optString("batchNumber"), expiryDate = o.optLong("expiryDate"),
                            quantity = o.optInt("quantity"), unitPrice = o.optDouble("unitPrice"),
                            unitPurchaseCost = o.optDouble("unitPurchaseCost"), lineDiscount = o.optDouble("lineDiscount"),
                            lineTotal = o.optDouble("lineTotal"), lineProfit = o.optDouble("lineProfit"),
                        )
                    }
                    dao.insertSaleItems(list)
                }
                root.optJSONArray("customers")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        CustomerEntity(
                            id = o.getString("id"), name = o.getString("name"),
                            phone = o.optString("phone"), address = o.optString("address"),
                            totalPurchases = o.optDouble("totalPurchases"), totalPayments = o.optDouble("totalPayments"),
                            outstandingDue = o.optDouble("outstandingDue"),
                        )
                    }
                    dao.insertCustomers(list); restored += list.size
                }
                root.optJSONArray("customerPayments")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        CustomerPaymentEntity(
                            id = o.getString("id"), customerId = o.getString("customerId"),
                            customerName = o.optString("customerName"), amount = o.optDouble("amount"),
                            paymentMethod = o.optString("paymentMethod", "CASH"),
                            invoiceId = o.optString("invoiceId").takeIf { it.isNotBlank() },
                            note = o.optString("note"), performedBy = o.optString("performedBy", "Owner"),
                            createdAt = o.optLong("createdAt"),
                        )
                    }
                    dao.insertCustomerPayments(list)
                }
                root.optJSONArray("suppliers")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        SupplierEntity(
                            id = o.getString("id"), name = o.getString("name"),
                            phone = o.optString("phone"), address = o.optString("address"),
                            totalPurchases = o.optDouble("totalPurchases"), totalPaid = o.optDouble("totalPaid"),
                            outstandingDue = o.optDouble("outstandingDue"),
                        )
                    }
                    dao.insertSuppliers(list); restored += list.size
                }
                root.optJSONArray("supplierPayments")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        SupplierPaymentEntity(
                            id = o.getString("id"), supplierId = o.getString("supplierId"),
                            supplierName = o.optString("supplierName"), amount = o.optDouble("amount"),
                            paymentMethod = o.optString("paymentMethod", "CASH"),
                            purchaseId = o.optString("purchaseId").takeIf { it.isNotBlank() },
                            note = o.optString("note"), performedBy = o.optString("performedBy", "Owner"),
                            createdAt = o.optLong("createdAt"),
                        )
                    }
                    dao.insertSupplierPayments(list)
                }
                root.optJSONArray("returns")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        ReturnDamageEntity(
                            id = o.getString("id"), type = o.getString("type"),
                            invoiceId = o.optString("invoiceId").takeIf { it.isNotBlank() },
                            invoiceNumber = o.optString("invoiceNumber").takeIf { it.isNotBlank() },
                            medicineId = o.getString("medicineId"), medicineName = o.optString("medicineName"),
                            batchId = o.getString("batchId"), batchNumber = o.optString("batchNumber"),
                            quantity = o.optInt("quantity"), unitValue = o.optDouble("unitValue"),
                            totalValue = o.optDouble("totalValue"), restocked = o.optBoolean("restocked"),
                            reason = o.optString("reason"), performedBy = o.optString("performedBy", "Owner"),
                            createdAt = o.optLong("createdAt"),
                        )
                    }
                    dao.insertReturns(list); restored += list.size
                }
                root.optJSONArray("expenses")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        ExpenseEntity(
                            id = o.getString("id"), title = o.getString("title"),
                            category = o.optString("category", "Shop"), amount = o.optDouble("amount"),
                            date = o.optLong("date"), note = o.optString("note"),
                            performedBy = o.optString("performedBy", "Owner"),
                        )
                    }
                    dao.insertExpenses(list); restored += list.size
                }
                root.optJSONArray("employees")?.let { arr ->
                    val list = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        EmployeeEntity(
                            id = o.getString("id"), name = o.getString("name"),
                            phone = o.optString("phone"), role = o.optString("role", "EMPLOYEE"),
                            pinCode = o.optString("pinCode", "0000"), active = o.optBoolean("active", true),
                        )
                    }
                    dao.insertEmployees(list)
                }
                dao.insertBackupHistory(
                    BackupHistoryEntity(
                        id = UUID.randomUUID().toString(),
                        type = "RESTORE",
                        status = "SUCCESS",
                        itemCount = restored,
                        sizeBytes = jsonStr.toByteArray(Charsets.UTF_8).size.toLong(),
                        detail = "Restored $restored records",
                    ),
                )
                logAudit("RESTORE_BACKUP", "Backup", uid, "Restored $restored records from backup", actor, "OWNER")
            }
            Result.success(restored)
        } catch (e: Exception) {
            dao.insertBackupHistory(
                BackupHistoryEntity(
                    id = UUID.randomUUID().toString(),
                    type = "RESTORE",
                    status = "FAILED",
                    itemCount = 0,
                    sizeBytes = jsonStr.length.toLong(),
                    detail = e.localizedMessage ?: "Restore failed",
                ),
            )
            Result.failure(e)
        }
    }

    suspend fun recordBackupHistory(type: String, status: String, itemCount: Int, sizeBytes: Long, detail: String, uid: String? = null) {
        dao.insertBackupHistory(
            BackupHistoryEntity(
                id = UUID.randomUUID().toString(),
                type = type,
                status = status,
                itemCount = itemCount,
                sizeBytes = sizeBytes,
                detail = detail,
            ),
        )
        if (uid != null && status == "SUCCESS") {
            val profile = dao.getShopProfile(uid)
            if (profile != null) {
                dao.upsertShopProfile(profile.copy(lastBackupAt = System.currentTimeMillis(), lastSyncAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun logAudit(action: String, entityType: String, entityId: String, description: String, actor: String, role: String) {
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                action = action,
                entityType = entityType,
                entityId = entityId,
                description = description,
                performedBy = actor,
                role = role,
            ),
        )
    }
}
