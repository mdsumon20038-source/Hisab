package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PharmacyDao {
    // Shop Profile
    @Query("SELECT * FROM shop_profile WHERE ownerUid = :uid LIMIT 1")
    fun observeShopProfile(uid: String): Flow<ShopProfileEntity?>

    @Query("SELECT * FROM shop_profile WHERE ownerUid = :uid LIMIT 1")
    suspend fun getShopProfile(uid: String): ShopProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShopProfile(profile: ShopProfileEntity)

    // Medicines
    @Query("SELECT * FROM medicines WHERE active = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeMedicines(): Flow<List<MedicineEntity>>

    @Query("SELECT * FROM medicines WHERE active = 1")
    suspend fun getAllMedicines(): List<MedicineEntity>

    @Query("SELECT * FROM medicines WHERE id = :id LIMIT 1")
    suspend fun getMedicineById(id: String): MedicineEntity?

    @Query("SELECT * FROM medicines WHERE active = 1 AND barcode = :barcode AND barcode != '' LIMIT 1")
    suspend fun getMedicineByBarcode(barcode: String): MedicineEntity?

    @Query(
        "SELECT * FROM medicines WHERE active = 1 " +
            "AND LOWER(name) = LOWER(:name) AND LOWER(strength) = LOWER(:strength) " +
            "AND LOWER(dosageForm) = LOWER(:form) AND id != :excludeId LIMIT 1"
    )
    suspend fun findDuplicateMedicine(name: String, strength: String, form: String, excludeId: String = ""): MedicineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedicine(medicine: MedicineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicines(medicines: List<MedicineEntity>)

    // Batches
    @Query("SELECT * FROM batches ORDER BY expiryDate ASC")
    fun observeAllBatches(): Flow<List<BatchEntity>>

    @Query("SELECT * FROM batches")
    suspend fun getAllBatches(): List<BatchEntity>

    @Query("SELECT * FROM batches WHERE id = :id LIMIT 1")
    suspend fun getBatchById(id: String): BatchEntity?

    @Query(
        "SELECT * FROM batches WHERE medicineId = :medicineId AND qtyRemaining > 0 " +
            "AND expiryDate >= :todayStart ORDER BY expiryDate ASC"
    )
    suspend fun getSellableBatchesFefo(medicineId: String, todayStart: Long): List<BatchEntity>

    @Query(
        "SELECT * FROM batches WHERE medicineId = :medicineId AND batchNumber = :batchNo " +
            "AND purchasePrice = :purchasePrice AND expiryDate = :expiryDate LIMIT 1"
    )
    suspend fun findMatchingBatch(medicineId: String, batchNo: String, purchasePrice: Double, expiryDate: Long): BatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBatch(batch: BatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatches(batches: List<BatchEntity>)

    @Update
    suspend fun updateBatch(batch: BatchEntity)

    @Query("DELETE FROM batches WHERE id = :id")
    suspend fun deleteBatchById(id: String)

    // Purchases
    @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC")
    fun observePurchases(): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchases")
    suspend fun getAllPurchases(): List<PurchaseEntity>

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: String): PurchaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchase(purchase: PurchaseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchases(purchases: List<PurchaseEntity>)

    @Query("DELETE FROM purchases WHERE id = :id")
    suspend fun deletePurchaseById(id: String)

    // Sales & Invoices
    @Query("SELECT * FROM sale_invoices ORDER BY createdAt DESC")
    fun observeInvoices(): Flow<List<SaleInvoiceEntity>>

    @Query("SELECT * FROM sale_invoices")
    suspend fun getAllInvoices(): List<SaleInvoiceEntity>

    @Query("SELECT * FROM sale_invoices WHERE id = :id LIMIT 1")
    suspend fun getInvoiceById(id: String): SaleInvoiceEntity?

    @Query("SELECT COUNT(*) FROM sale_invoices WHERE invoiceNumber LIKE :prefix")
    suspend fun countInvoicesWithPrefix(prefix: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInvoice(invoice: SaleInvoiceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInvoices(invoices: List<SaleInvoiceEntity>)

    @Update
    suspend fun updateInvoice(invoice: SaleInvoiceEntity)

    @Query("SELECT * FROM sale_items ORDER BY id ASC")
    fun observeAllSaleItems(): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items WHERE invoiceId = :invoiceId")
    suspend fun getSaleItemsForInvoice(invoiceId: String): List<SaleItemEntity>

    @Query("SELECT * FROM sale_items")
    suspend fun getAllSaleItems(): List<SaleItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItemEntity>)

    // Customers
    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE ASC")
    fun observeCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomers(customers: List<CustomerEntity>)

    @Query("SELECT * FROM customer_payments ORDER BY createdAt DESC")
    fun observeCustomerPayments(): Flow<List<CustomerPaymentEntity>>

    @Query("SELECT * FROM customer_payments")
    suspend fun getAllCustomerPayments(): List<CustomerPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomerPayment(payment: CustomerPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomerPayments(payments: List<CustomerPaymentEntity>)

    // Suppliers
    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE ASC")
    fun observeSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers")
    suspend fun getAllSuppliers(): List<SupplierEntity>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: String): SupplierEntity?

    @Query("SELECT * FROM suppliers WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getSupplierByName(name: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupplier(supplier: SupplierEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuppliers(suppliers: List<SupplierEntity>)

    @Query("SELECT * FROM supplier_payments ORDER BY createdAt DESC")
    fun observeSupplierPayments(): Flow<List<SupplierPaymentEntity>>

    @Query("SELECT * FROM supplier_payments")
    suspend fun getAllSupplierPayments(): List<SupplierPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplierPayment(payment: SupplierPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplierPayments(payments: List<SupplierPaymentEntity>)

    // Returns & Damage
    @Query("SELECT * FROM returns_damage ORDER BY createdAt DESC")
    fun observeReturns(): Flow<List<ReturnDamageEntity>>

    @Query("SELECT * FROM returns_damage WHERE type = 'SALES_RETURN' AND invoiceId = :invoiceId")
    suspend fun getSalesReturnsForInvoice(invoiceId: String): List<ReturnDamageEntity>

    @Query("SELECT * FROM returns_damage")
    suspend fun getAllReturns(): List<ReturnDamageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReturn(entry: ReturnDamageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReturns(entries: List<ReturnDamageEntity>)

    // Expenses
    @Query("SELECT * FROM expenses ORDER BY date DESC")
    fun observeExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses")
    suspend fun getAllExpenses(): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenses(expenses: List<ExpenseEntity>)

    // Employees
    @Query("SELECT * FROM employees ORDER BY role DESC, name COLLATE NOCASE ASC")
    fun observeEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees")
    suspend fun getAllEmployees(): List<EmployeeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployee(employee: EmployeeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployees(employees: List<EmployeeEntity>)

    // Reminders
    @Query("SELECT * FROM reminder_settings WHERE ownerUid = :uid LIMIT 1")
    fun observeReminderSettings(uid: String): Flow<ReminderSettingsEntity?>

    @Query("SELECT * FROM reminder_settings WHERE ownerUid = :uid LIMIT 1")
    suspend fun getReminderSettings(uid: String): ReminderSettingsEntity?

    @Query("SELECT * FROM reminder_settings LIMIT 1")
    suspend fun getAnyReminderSettings(): ReminderSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminderSettings(settings: ReminderSettingsEntity)

    @Query("SELECT * FROM sent_reminder_logs WHERE batchId = :batchId AND intervalDays = :days LIMIT 1")
    suspend fun getSentReminder(batchId: String, days: Int): SentReminderLogEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSentReminder(log: SentReminderLogEntity)

    // Backup history
    @Query("SELECT * FROM backup_history ORDER BY createdAt DESC")
    fun observeBackupHistory(): Flow<List<BackupHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackupHistory(entry: BackupHistoryEntity)

    // Audit Logs
    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC LIMIT 200")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLogEntity)
}
