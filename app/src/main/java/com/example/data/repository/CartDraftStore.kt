package com.example.data.repository

import org.json.JSONArray
import org.json.JSONObject

data class HeldBillDraft(
    val id: String,
    val label: String,
    val createdAt: Long,
    val items: List<CartItemDraft>,
) {
    val itemCount: Int get() = items.size
    val totalAmount: Double get() = items.sumOf { it.lineTotal }
}

object CartDraftCodec {
    fun encodeCart(items: List<CartItemDraft>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("medicineId", item.medicineId)
                    put("medicineName", item.medicineName)
                    put("genericName", item.genericName)
                    put("batchId", item.batchId)
                    put("batchNumber", item.batchNumber)
                    put("expiryDate", item.expiryDate)
                    put("availableQty", item.availableQty)
                    put("unitPrice", item.unitPrice)
                    put("unitPurchaseCost", item.unitPurchaseCost)
                    put("quantity", item.quantity)
                    put("lineDiscount", item.lineDiscount)
                },
            )
        }
        return arr.toString()
    }

    fun decodeCart(raw: String?): List<CartItemDraft> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val qty = o.optInt("quantity", 0)
                    val medId = o.optString("medicineId", "")
                    val batchId = o.optString("batchId", "")
                    if (medId.isBlank() || batchId.isBlank() || qty <= 0) continue
                    add(
                        CartItemDraft(
                            medicineId = medId,
                            medicineName = o.optString("medicineName", ""),
                            genericName = o.optString("genericName", ""),
                            batchId = batchId,
                            batchNumber = o.optString("batchNumber", ""),
                            expiryDate = o.optLong("expiryDate", 0L),
                            availableQty = o.optInt("availableQty", qty),
                            unitPrice = o.optDouble("unitPrice", 0.0),
                            unitPurchaseCost = o.optDouble("unitPurchaseCost", 0.0),
                            quantity = qty,
                            lineDiscount = o.optDouble("lineDiscount", 0.0),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeHeldBills(bills: List<HeldBillDraft>): String {
        val arr = JSONArray()
        for (bill in bills) {
            arr.put(
                JSONObject().apply {
                    put("id", bill.id)
                    put("label", bill.label)
                    put("createdAt", bill.createdAt)
                    put("items", JSONArray(encodeCart(bill.items)))
                },
            )
        }
        return arr.toString()
    }

    fun decodeHeldBills(raw: String?): List<HeldBillDraft> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "")
                    val itemsArr = o.optJSONArray("items") ?: continue
                    val items = decodeCart(itemsArr.toString())
                    if (id.isBlank() || items.isEmpty()) continue
                    add(
                        HeldBillDraft(
                            id = id,
                            label = o.optString("label", ""),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            items = items,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
