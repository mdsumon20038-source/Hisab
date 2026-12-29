package com.example

import com.example.data.catalog.BdMedicineCatalog
import com.example.data.local.MedicineEntity
import com.example.data.local.ReminderSettingsEntity
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.encodeReminderIntervals
import com.example.data.local.parseReminderIntervals
import com.example.data.remote.PrescriptionLineItem
import com.example.data.remote.PrescriptionMatcher
import com.example.data.remote.PrescriptionScanResult
import com.example.data.repository.CartItemDraft
import com.example.data.repository.ReturnLineRequest
import com.example.data.repository.computeInvoiceReturnMath
import com.example.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PharmacyBusinessRulesTest {

    @Test
    fun defaultReminderIntervals_matchRequiredSpec() {
        val parsed = parseReminderIntervals(ReminderSettingsEntity.DEFAULT_INTERVALS_SPEC)
        assertEquals(listOf(90, 60, 30, 7), parsed.map { it.days })
        assertTrue(parsed.all { it.enabled })
    }

    @Test
    fun encodeAndParseReminderIntervals_preservesCustomValues() {
        val custom = parseReminderIntervals("120:1,45:0,15:1,5:1,2:1,1:1")
        val encoded = encodeReminderIntervals(custom)
        val roundTrip = parseReminderIntervals(encoded)
        assertEquals(listOf(120, 45, 15, 5, 2, 1), roundTrip.map { it.days })
        assertFalse(roundTrip.first { it.days == 45 }.enabled)
        assertTrue(roundTrip.first { it.days == 15 }.enabled)
    }

    @Test
    fun expiryHelpers_detectExpiredAndRemainingDaysAccurately() {
        val now = FormatUtils.startOfToday()
        val expiredYesterday = now - 86_400_000L
        val in30Days = now + (30L * 86_400_000L)

        assertTrue(FormatUtils.isExpired(expiredYesterday, now))
        assertFalse(FormatUtils.isExpired(in30Days, now))
        assertEquals(30, FormatUtils.daysUntilExpiry(in30Days, now))
    }

    @Test
    fun cartItemDraft_calculatesExactLineTotalAndBatchProfit() {
        val item = CartItemDraft(
            medicineId = "m1",
            medicineName = "Napa 500mg",
            genericName = "Paracetamol",
            batchId = "b1",
            batchNumber = "B-2026",
            expiryDate = FormatUtils.startOfToday() + (180L * 86_400_000L),
            availableQty = 100,
            unitPrice = 1.50,
            unitPurchaseCost = 1.10,
            quantity = 10,
            lineDiscount = 1.0,
        )
        assertEquals(14.0, item.lineTotal, 0.001)
        assertEquals(3.0, item.lineProfit, 0.001)
    }

    @Test
    fun parseIsoDate_supportsStandardAndMonthYearFormats() {
        assertNotNull(FormatUtils.parseIsoDateOrNull("2028-06-30"))
        assertNotNull(FormatUtils.parseIsoDateOrNull("06/2028"))
        assertNotNull(FormatUtils.parseIsoDateOrNull("30/06/2028"))
    }

    @Test
    fun unitBreakdown_convertsBoxesStripsAndPiecesAccurately() {
        assertEquals(100, FormatUtils.unitsPerBox(10, 10))
        assertEquals("1 box 2 strip 5 pc", FormatUtils.formatStockBreakdown(125, 10, 10, isBn = false))
        assertEquals("2 পাতা 5 পিস", FormatUtils.formatStockBreakdown(25, 10, 10, isBn = true))
        assertEquals("3 pc", FormatUtils.formatStockBreakdown(3, 1, 1, isBn = false))
        assertEquals("0", FormatUtils.formatStockBreakdown(0, 10, 10, isBn = true))
    }

    @Test
    fun starterCatalog_hasNoDuplicateEntriesAndValidMetadata() {
        val list = BdMedicineCatalog.commonMedicines
        assertTrue(list.size >= 40)
        assertEquals(list.size, list.map { it.key() }.distinct().size)
        assertTrue(list.all { it.unitsPerStrip >= 1 && it.stripsPerBox >= 1 })
    }

    @Test
    fun computeInvoiceReturnMath_appliesDiscountProrationAndDueFirstRefund() {
        val invoice = SaleInvoiceEntity(
            id = "inv1",
            invoiceNumber = "INV-20261227-001",
            subtotal = 200.0,
            discountAmount = 20.0, // 10% invoice discount
            grandTotal = 180.0,
            paidAmount = 130.0,
            dueAmount = 50.0,
            paymentMethod = "PARTIAL",
            totalCostOfGoods = 120.0,
            grossProfit = 60.0,
        )
        val itemA = SaleItemEntity(
            id = "si1", invoiceId = "inv1", medicineId = "m1", medicineName = "Seclo 20mg",
            batchId = "b1", batchNumber = "B1", expiryDate = FormatUtils.startOfToday() + 100L * 86_400_000L,
            quantity = 10, unitPrice = 10.0, unitPurchaseCost = 6.0, lineTotal = 100.0, lineProfit = 40.0,
        )
        val itemB = SaleItemEntity(
            id = "si2", invoiceId = "inv1", medicineId = "m2", medicineName = "Napa 500mg",
            batchId = "b2", batchNumber = "B2", expiryDate = FormatUtils.startOfToday() + 100L * 86_400_000L,
            quantity = 10, unitPrice = 10.0, unitPurchaseCost = 6.0, lineTotal = 100.0, lineProfit = 40.0,
        )

        // Return 7 of itemA: net value after 10% invoice discount = 7 * 9 = 63.0
        // Reduces due 50.0 first, then cash refund = 13.0
        val partial = computeInvoiceReturnMath(
            invoice = invoice,
            invoiceItems = listOf(itemA, itemB),
            priorReturnedByBatch = emptyMap(),
            requests = listOf(ReturnLineRequest(saleItemId = "si1", quantity = 7)),
        )
        assertEquals(63.0, partial.totalRefund, 0.001)
        assertEquals(50.0, partial.dueReduction, 0.001)
        assertEquals(13.0, partial.cashRefund, 0.001)
        assertEquals(117.0, partial.newGrandTotal, 0.001)
        assertEquals(0.0, partial.newDueAmount, 0.001)
        assertEquals(117.0, partial.newPaidAmount, 0.001)
        assertEquals(42.0, partial.cogsReversed, 0.001)
        assertEquals(39.0, partial.newGrossProfit, 0.001)
        assertEquals("PARTIAL_RETURN", partial.newStatus)

        // Prevent over-return: if 7 already returned on b1, requesting 5 clamps to 3
        val remaining = computeInvoiceReturnMath(
            invoice = invoice.copy(
                grandTotal = partial.newGrandTotal,
                paidAmount = partial.newPaidAmount,
                dueAmount = partial.newDueAmount,
                totalCostOfGoods = partial.newCostOfGoods,
                grossProfit = partial.newGrossProfit,
            ),
            invoiceItems = listOf(itemA, itemB),
            priorReturnedByBatch = mapOf("b1" to 7),
            requests = listOf(
                ReturnLineRequest(saleItemId = "si1", quantity = 5), // clamped to 3
                ReturnLineRequest(saleItemId = "si2", quantity = 10),
            ),
        )
        assertEquals(3, remaining.lines.first { it.saleItem.id == "si1" }.returnQty)
        assertEquals("RETURNED", remaining.newStatus)
        assertEquals(0.0, remaining.newGrandTotal, 0.001)
    }

    @Test
    fun prescriptionMatcher_handlesFuzzyMatchAndConservativeAutoCheck() {
        val sergel = MedicineEntity(id = "m1", name = "Sergel", genericName = "Esomeprazole", strength = "20mg", rackLocation = "A-02", defaultSellingPrice = 7.0)
        val napa = MedicineEntity(id = "m2", name = "Napa Extend", genericName = "Paracetamol", strength = "665mg", rackLocation = "B-01", defaultSellingPrice = 2.0)
        val fexo = MedicineEntity(id = "m3", name = "Fexo", genericName = "Fexofenadine", strength = "120mg", rackLocation = "C-03", defaultSellingPrice = 10.0)

        val scan = PrescriptionScanResult(
            items = listOf(
                // Handwritten typo "Sargel" + HIGH confidence + in stock -> matches Sergel & auto-checked
                PrescriptionLineItem(rawText = "Cap Sargel 20", medicineName = "Sargel", strength = "20mg", dosageForm = "Capsule", suggestedQty = 14, confidence = "HIGH"),
                // Clear match but LOW confidence -> matched, NOT auto-checked
                PrescriptionLineItem(rawText = "Napa?", medicineName = "Napa", strength = "665mg", confidence = "LOW"),
                // Clear match but out of stock -> matched, NOT auto-checked
                PrescriptionLineItem(rawText = "Tab Fexo 120", medicineName = "Fexo", strength = "120mg", confidence = "HIGH"),
            ),
            unreadableCount = 1,
        )

        val stock = mapOf("m1" to 40, "m2" to 100, "m3" to 0)
        val prices = mapOf("m1" to 7.5, "m2" to 2.0, "m3" to 10.0)
        val matched = PrescriptionMatcher.matchAll(scan, listOf(sergel, napa, fexo), stock, prices)

        assertEquals("m1", matched[0].matchedMedicine?.id)
        assertEquals(7.5, matched[0].displayPrice, 0.001)
        assertTrue(matched[0].defaultChecked)

        assertEquals("m2", matched[1].matchedMedicine?.id)
        assertFalse(matched[1].defaultChecked)

        assertEquals("m3", matched[2].matchedMedicine?.id)
        assertFalse(matched[2].defaultChecked)
    }
}
