package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "shop_profile")
data class ShopProfileEntity(
    @PrimaryKey val ownerUid: String,
    val pharmacyName: String = "",
    val ownerName: String = "",
    val logoUri: String = "",
    val address: String = "",
    val mobile: String = "",
    val email: String = "",
    val currency: String = "BDT",
    val currencySymbol: String = "৳",
    val language: String = "bn",
    val openingDate: String = "",
    val setupDone: Boolean = false,
    val ownerPin: String = "1234",
    val lastSyncAt: Long = 0L,
    val lastBackupAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "medicines",
    indices = [Index("name"), Index("genericName"), Index("company"), Index("barcode")],
)
data class MedicineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val genericName: String = "",
    val company: String = "",
    val strength: String = "",
    val dosageForm: String = "Tablet",
    val barcode: String = "",
    val category: String = "General",
    val unit: String = "Piece",
    val unitsPerStrip: Int = 10,
    val stripsPerBox: Int = 10,
    val rackLocation: String = "",
    val defaultPurchasePrice: Double = 0.0,
    val defaultSellingPrice: Double = 0.0,
    val minStockQty: Int = 10,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "batches",
    indices = [Index("medicineId"), Index("expiryDate"), Index("batchNumber")],
)
data class BatchEntity(
    @PrimaryKey val id: String,
    val medicineId: String,
    val batchNumber: String,
    val purchaseDate: Long = System.currentTimeMillis(),
    val purchasePrice: Double,
    val sellingPrice: Double,
    val qtyPurchased: Int,
    val qtyRemaining: Int,
    val mfgDate: Long? = null,
    val expiryDate: Long,
    val supplierId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "purchases", indices = [Index("medicineId"), Index("supplierId"), Index("purchaseDate")])
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val supplierId: String? = null,
    val supplierName: String,
    val medicineId: String,
    val medicineName: String,
    val batchId: String,
    val batchNumber: String,
    val quantity: Int,
    val unitPurchasePrice: Double,
    val unitSellingPrice: Double,
    val discountAmount: Double = 0.0,
    val otherCosts: Double = 0.0,
    val totalCost: Double,
    val mfgDate: Long? = null,
    val expiryDate: Long,
    val purchaseDate: Long = System.currentTimeMillis(),
    val performedBy: String = "Owner",
    val notes: String = "",
)

@Entity(
    tableName = "sale_invoices",
    indices = [Index(value = ["invoiceNumber"], unique = true), Index("createdAt"), Index("customerId")],
)
data class SaleInvoiceEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val customerId: String? = null,
    val customerName: String = "",
    val customerPhone: String = "",
    val subtotal: Double,
    val discountAmount: Double = 0.0,
    val grandTotal: Double,
    val paidAmount: Double,
    val dueAmount: Double,
    val paymentMethod: String, // CASH, BKASH, NAGAD, BANK, DUE, PARTIAL
    val totalCostOfGoods: Double,
    val grossProfit: Double,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED, CANCELLED
    val performedBy: String = "Owner",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val syncStatus: String = "LOCAL", // LOCAL, SYNCED
)

@Entity(tableName = "sale_items", indices = [Index("invoiceId"), Index("medicineId"), Index("batchId")])
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val invoiceId: String,
    val medicineId: String,
    val medicineName: String,
    val genericName: String = "",
    val batchId: String,
    val batchNumber: String,
    val expiryDate: Long,
    val quantity: Int,
    val unitPrice: Double,
    val unitPurchaseCost: Double,
    val lineDiscount: Double = 0.0,
    val lineTotal: Double,
    val lineProfit: Double,
)

@Entity(tableName = "customers", indices = [Index("name"), Index("phone")])
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val totalPurchases: Double = 0.0,
    val totalPayments: Double = 0.0,
    val outstandingDue: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "customer_payments", indices = [Index("customerId"), Index("createdAt")])
data class CustomerPaymentEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val customerName: String,
    val amount: Double,
    val paymentMethod: String,
    val invoiceId: String? = null,
    val note: String = "",
    val performedBy: String = "Owner",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "suppliers", indices = [Index("name")])
data class SupplierEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val totalPurchases: Double = 0.0,
    val totalPaid: Double = 0.0,
    val outstandingDue: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "supplier_payments", indices = [Index("supplierId"), Index("createdAt")])
data class SupplierPaymentEntity(
    @PrimaryKey val id: String,
    val supplierId: String,
    val supplierName: String,
    val amount: Double,
    val paymentMethod: String,
    val purchaseId: String? = null,
    val note: String = "",
    val performedBy: String = "Owner",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "returns_damage", indices = [Index("createdAt"), Index("batchId")])
data class ReturnDamageEntity(
    @PrimaryKey val id: String,
    val type: String, // SALES_RETURN, DAMAGED, EXPIRED_WRITEOFF, SUPPLIER_RETURN
    val invoiceId: String? = null,
    val invoiceNumber: String? = null,
    val medicineId: String,
    val medicineName: String,
    val batchId: String,
    val batchNumber: String,
    val quantity: Int,
    val unitValue: Double,
    val totalValue: Double,
    val restocked: Boolean = false,
    val reason: String = "",
    val performedBy: String = "Owner",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "expenses", indices = [Index("date")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String = "Shop",
    val amount: Double,
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
    val performedBy: String = "Owner",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String = "",
    val role: String = "EMPLOYEE", // OWNER, EMPLOYEE
    val pinCode: String = "0000",
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reminder_settings")
data class ReminderSettingsEntity(
    @PrimaryKey val ownerUid: String,
    // Format: "90:1,60:1,30:1,7:1" (days:enabled)
    val intervalsSpec: String = DEFAULT_INTERVALS_SPEC,
    val alarmSoundEnabled: Boolean = true,
    val dailyReportHour: Int = 9,
    val dailyReportMinute: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val DEFAULT_INTERVALS_SPEC = "90:1,60:1,30:1,7:1"
    }
}

@Entity(
    tableName = "sent_reminder_logs",
    primaryKeys = ["batchId", "intervalDays"],
)
data class SentReminderLogEntity(
    val batchId: String,
    val intervalDays: Int,
    val sentAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "backup_history")
data class BackupHistoryEntity(
    @PrimaryKey val id: String,
    val type: String, // CLOUD_BACKUP, LOCAL_EXPORT, RESTORE
    val status: String, // SUCCESS, FAILED
    val itemCount: Int,
    val sizeBytes: Long,
    val detail: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "audit_logs", indices = [Index("createdAt")])
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val description: String,
    val performedBy: String,
    val role: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class ReminderInterval(
    val days: Int,
    val enabled: Boolean,
)

fun parseReminderIntervals(spec: String): List<ReminderInterval> {
    if (spec.isBlank()) return emptyList()
    return spec.split(",")
        .mapNotNull { token ->
            val parts = token.trim().split(":")
            if (parts.size != 2) return@mapNotNull null
            val days = parts[0].toIntOrNull() ?: return@mapNotNull null
            if (days <= 0) return@mapNotNull null
            ReminderInterval(days = days, enabled = parts[1] == "1")
        }
        .distinctBy { it.days }
        .sortedByDescending { it.days }
}

fun encodeReminderIntervals(list: List<ReminderInterval>): String =
    list.distinctBy { it.days }
        .sortedByDescending { it.days }
        .joinToString(",") { "${it.days}:${if (it.enabled) "1" else "0"}" }
