package com.example

import com.example.data.repository.CartDraftCodec
import com.example.data.repository.CartItemDraft
import com.example.data.repository.HeldBillDraft
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CartDraftCodecTest {

    @Test
    fun cartDraftCodec_roundTripsActiveCartAndHeldBills() {
        val sampleItem = CartItemDraft(
            medicineId = "m1",
            medicineName = "Napa 500mg",
            genericName = "Paracetamol",
            batchId = "b1",
            batchNumber = "B-101",
            expiryDate = 1893456000000L,
            availableQty = 50,
            unitPrice = 1.25,
            unitPurchaseCost = 0.90,
            quantity = 12,
            lineDiscount = 2.0,
        )
        val encodedCart = CartDraftCodec.encodeCart(listOf(sampleItem))
        val decodedCart = CartDraftCodec.decodeCart(encodedCart)
        assertEquals(1, decodedCart.size)
        assertEquals("Napa 500mg", decodedCart[0].medicineName)
        assertEquals(12, decodedCart[0].quantity)
        assertEquals(2.0, decodedCart[0].lineDiscount, 0.001)
        assertEquals(13.0, decodedCart[0].lineTotal, 0.001)

        val draft = HeldBillDraft(
            id = "d1",
            label = "রহিম ভাই",
            createdAt = 1700000000000L,
            items = listOf(sampleItem),
        )
        val decodedDrafts = CartDraftCodec.decodeHeldBills(CartDraftCodec.encodeHeldBills(listOf(draft)))
        assertEquals(1, decodedDrafts.size)
        assertEquals("রহিম ভাই", decodedDrafts[0].label)
        assertEquals(13.0, decodedDrafts[0].totalAmount, 0.001)
    }
}
