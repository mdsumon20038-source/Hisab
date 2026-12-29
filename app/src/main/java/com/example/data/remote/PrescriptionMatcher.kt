package com.example.data.remote

import com.example.data.local.MedicineEntity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class MatchedPrescriptionLine(
    val id: String,
    val aiLine: PrescriptionLineItem,
    val matchedMedicine: MedicineEntity? = null,
    val alternatives: List<MedicineEntity> = emptyList(),
    val availableQty: Int = 0,
    val displayPrice: Double = 0.0,
    val defaultChecked: Boolean = false,
    val isManual: Boolean = false,
)

object PrescriptionMatcher {
    private val FORM_PREFIXES = setOf(
        "tab", "tablet", "tabs", "cap", "capsule", "caps",
        "syp", "syrup", "susp", "suspension", "inj", "injection",
        "drop", "drops", "cream", "oint", "ointment", "gel", "spray", "inhaler",
    )

    private fun normalizeTokens(input: String): List<String> {
        return input
            .lowercase()
            .replace(Regex("[^a-z0-9+]+"), " ")
            .trim()
            .split(" ")
            .filter { it.isNotBlank() && it !in FORM_PREFIXES }
    }

    private fun cleanStrength(input: String): String {
        return input.lowercase().replace(Regex("[^a-z0-9]+"), "")
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length >= 3 && b.startsWith(a)) return 0.88
        if (b.length >= 3 && a.startsWith(b)) return 0.85
        val maxLen = max(a.length, b.length)
        if (maxLen < 3) return 0.0
        if (abs(a.length - b.length) > 3) return 0.0
        val dist = levenshtein(a, b)
        val ratio = 1.0 - (dist.toDouble() / maxLen.toDouble())
        return if (ratio >= 0.65) ratio else 0.0
    }

    private fun scoreMedicine(line: PrescriptionLineItem, med: MedicineEntity): Double {
        val targetName = line.medicineName.ifBlank { line.rawText }
        val queryTokens = normalizeTokens(targetName)
        if (queryTokens.isEmpty()) return 0.0

        val medNameTokens = normalizeTokens(med.name)
        val genericTokens = normalizeTokens(med.genericName)
        val primaryQuery = queryTokens.first()

        var bestNameScore = 0.0
        if (medNameTokens.isNotEmpty()) {
            val firstWordSim = tokenSimilarity(primaryQuery, medNameTokens.first())
            val fullQueryClean = queryTokens.joinToString("")
            val fullMedClean = medNameTokens.joinToString("")
            val exactBonus = if (fullQueryClean == fullMedClean) 1.1 else 0.0
            val overlap = queryTokens.count { qt -> medNameTokens.any { tokenSimilarity(qt, it) >= 0.78 } }
            val overlapScore = overlap.toDouble() / queryTokens.size.toDouble()
            bestNameScore = max(exactBonus, firstWordSim * 0.7 + overlapScore * 0.3)
        }

        var genericScore = 0.0
        if (genericTokens.isNotEmpty()) {
            val firstGenSim = tokenSimilarity(primaryQuery, genericTokens.first())
            if (firstGenSim >= 0.85) {
                genericScore = firstGenSim * 0.78
            }
        }

        var score = max(bestNameScore, genericScore)
        if (score < 0.55) return 0.0

        // Strength bonus / mild penalty when both sides specify strength
        val qStrength = cleanStrength(line.strength)
        val mStrength = cleanStrength(med.strength)
        if (qStrength.isNotBlank() && mStrength.isNotBlank()) {
            score += if (qStrength == mStrength || mStrength.contains(qStrength) || qStrength.contains(mStrength)) {
                0.20
            } else {
                -0.18
            }
        }

        return score
    }

    fun matchAll(
        scanResult: PrescriptionScanResult,
        medicines: List<MedicineEntity>,
        validStockByMed: Map<String, Int>,
        priceByMed: Map<String, Double>,
    ): List<MatchedPrescriptionLine> {
        return scanResult.items.mapIndexed { idx, line ->
            val ranked = medicines
                .map { med -> med to scoreMedicine(line, med) }
                .filter { it.second >= 0.62 }
                .sortedWith(
                    compareByDescending<Pair<MedicineEntity, Double>> { it.second }
                        .thenByDescending { (validStockByMed[it.first.id] ?: 0) > 0 },
                )

            val best = ranked.firstOrNull()?.first
            val alts = ranked.drop(1).take(3).map { it.first }
            val stock = best?.let { validStockByMed[it.id] ?: 0 } ?: 0
            val price = best?.let { priceByMed[it.id]?.takeIf { p -> p > 0.0 } ?: it.defaultSellingPrice } ?: 0.0
            val canAutoCheck = best != null && stock > 0 && line.confidence in setOf("HIGH", "MEDIUM")

            MatchedPrescriptionLine(
                id = "rx_${idx}_${line.medicineName.hashCode()}",
                aiLine = line,
                matchedMedicine = best,
                alternatives = alts,
                availableQty = stock,
                displayPrice = price,
                defaultChecked = canAutoCheck,
                isManual = false,
            )
        }
    }
}
