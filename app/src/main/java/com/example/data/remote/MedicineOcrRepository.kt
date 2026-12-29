package com.example.data.remote

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "MedicineOcrRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
)

data class MedicineOcrResult(
    val medicineName: String = "",
    val genericName: String = "",
    val strength: String = "",
    val company: String = "",
    val batchNumber: String = "",
    val mfgDate: String = "",
    val expiryDate: String = "",
    val barcode: String = "",
    val confidenceNote: String = "",
)

class MedicineOcrRepository {
    private val ocrSchema = Schema.obj(
        properties = mapOf(
            "medicineName" to Schema.string(description = "Brand name printed on the medicine strip or box"),
            "genericName" to Schema.string(description = "Generic ingredient name if visible, else empty string"),
            "strength" to Schema.string(description = "Dosage strength such as 500mg or 20mg, else empty string"),
            "company" to Schema.string(description = "Manufacturer/company name such as Square, Beximco, Incepta, else empty string"),
            "batchNumber" to Schema.string(description = "Batch or Lot number if printed, else empty string"),
            "mfgDate" to Schema.string(description = "Manufacturing date formatted as YYYY-MM-DD or MM/YYYY if visible, else empty string"),
            "expiryDate" to Schema.string(description = "Expiry date formatted as YYYY-MM-DD or MM/YYYY if visible, else empty string"),
            "barcode" to Schema.string(description = "Numeric barcode digits if clearly printed, else empty string"),
            "confidenceNote" to Schema.string(description = "Short note describing unclear or missing fields for human review"),
        ),
    )

    private fun ocrConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = ocrSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = ocrConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = ocrConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary OCR model timed out; trying fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary OCR model transient failure; trying fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractFromImage(bitmap: Bitmap): Result<MedicineOcrResult> {
        return try {
            val prompt = content {
                image(bitmap)
                text(
                    "Extract medicine label information from this photo for a Bangladeshi pharmacy inventory app. " +
                        "Return exact text printed on the package for medicineName, genericName, strength, company, " +
                        "batchNumber, mfgDate, expiryDate, and numeric barcode if visible. Leave unreadable fields empty. " +
                        "Never invent an expiry date or batch number. Mention unclear areas in confidenceNote.",
                )
            }
            val jsonString = runWithFallback { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("OCR returned an empty response. Please try a clearer photo."))
            }
            val json = JSONObject(jsonString)
            Result.success(
                MedicineOcrResult(
                    medicineName = json.optString("medicineName", ""),
                    genericName = json.optString("genericName", ""),
                    strength = json.optString("strength", ""),
                    company = json.optString("company", ""),
                    batchNumber = json.optString("batchNumber", ""),
                    mfgDate = json.optString("mfgDate", ""),
                    expiryDate = json.optString("expiryDate", ""),
                    barcode = json.optString("barcode", ""),
                    confidenceNote = json.optString("confidenceNote", ""),
                ),
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "OCR timed out", e)
            Result.failure(IllegalStateException("Scanning timed out. Please try again with a clearer photo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "OCR extraction failed", e)
            Result.failure(e)
        }
    }
}
