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
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "PrescriptionScanRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_DIM = 1600
private const val MAX_CATALOG_HINTS = 200

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
)

data class PrescriptionLineItem(
    val rawText: String = "",
    val medicineName: String = "",
    val strength: String = "",
    val dosageForm: String = "",
    val suggestedQty: Int = 0,
    val dosageNote: String = "",
    val confidence: String = "LOW", // HIGH, MEDIUM, LOW
)

data class PrescriptionScanResult(
    val items: List<PrescriptionLineItem> = emptyList(),
    val unreadableCount: Int = 0,
    val warningNote: String = "",
)

class PrescriptionScanRepository {
    private val lineItemSchema = Schema.obj(
        properties = mapOf(
            "rawText" to Schema.string(description = "Exact text or partial text seen on that prescription line"),
            "medicineName" to Schema.string(description = "Best-read brand or generic medicine name; leave empty if unreadable"),
            "strength" to Schema.string(description = "Strength such as 500mg, 20mg, 120mg, 60ml; else empty string"),
            "dosageForm" to Schema.string(description = "Form like Tablet, Capsule, Syrup, Drop, Injection; else empty string"),
            "suggestedQty" to Schema.integer(description = "Estimated total piece count if clearly calculable from dose x days (e.g. 1+0+1 x 7 days = 14); else 0"),
            "dosageNote" to Schema.string(description = "Short written schedule such as 1+0+1 (7 days) if visible; else empty string"),
            "confidence" to Schema.enumeration(
                values = listOf("HIGH", "MEDIUM", "LOW"),
                description = "HIGH if clearly legible, MEDIUM if likely correct, LOW if messy/uncertain",
            ),
        ),
    )

    private val prescriptionSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = lineItemSchema,
                description = "Readable or partially readable medicine lines from the prescription",
            ),
            "unreadableCount" to Schema.integer(
                description = "Approximate number of additional written medicine lines that are completely unreadable or too scribbled to safely identify",
            ),
            "warningNote" to Schema.string(
                description = "Short practical note about messy handwriting, faded ink, or items the pharmacist must verify",
            ),
        ),
    )

    private fun scanConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = prescriptionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = scanConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = scanConfig(ThinkingLevel.MINIMAL),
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
            Log.w(TAG, "Primary prescription model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary prescription model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun downscaleForUpload(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_IMAGE_DIM || longest <= 0) return bitmap
        val scale = MAX_IMAGE_DIM.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    suspend fun readPrescription(
        bitmap: Bitmap,
        shopMedicineHints: List<String>,
        isBn: Boolean,
    ): Result<PrescriptionScanResult> {
        return try {
            val prepared = downscaleForUpload(bitmap)
            val hintsText = shopMedicineHints
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(MAX_CATALOG_HINTS)
                .joinToString(", ")

            val catalogGuidance = if (hintsText.isNotBlank()) {
                "Here are some medicine names stocked in this Bangladeshi pharmacy to help recognize scribbled handwriting (ONLY match if the ink genuinely resembles the word): $hintsText."
            } else {
                ""
            }

            val languageHint = if (isBn) {
                "Write warningNote briefly in simple Bangla."
            } else {
                "Write warningNote briefly in simple English."
            }

            val prompt = content {
                image(prepared)
                text(
                    "You are assisting a Bangladeshi pharmacist reading a handwritten or printed doctor's prescription. " +
                        "Extract ONLY the medicine lines you can read or partially read into items. " +
                        "CRITICAL SAFETY RULE: Never guess or invent an unreadable medicine name. " +
                        "If a medicine line is too scribbled/illegible to identify safely, do NOT add a fake name — " +
                        "instead increment unreadableCount so the pharmacist adds it manually. " +
                        "Ignore doctor name, clinic address, patient info, complaints, and lab tests. " +
                        "Mark confidence accurately: HIGH only if clearly readable, MEDIUM if likely right but needs quick check, LOW if uncertain. " +
                        "Set suggestedQty to total pieces only if schedule and duration are clear (e.g. 1+0+1 for 7 days = 14); otherwise 0. " +
                        "$catalogGuidance $languageHint",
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
                return Result.failure(
                    IllegalStateException(
                        if (isBn) "প্রেসক্রিপশন থেকে কোনো তথ্য পাওয়া যায়নি। পরিষ্কার ছবি তুলে আবার চেষ্টা করুন।"
                        else "No readable content returned. Please try a clearer photo.",
                    ),
                )
            }

            val json = JSONObject(jsonString)
            val arr = json.optJSONArray("items")
            val parsedItems = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val raw = obj.optString("rawText", "").trim()
                        val name = obj.optString("medicineName", "").trim()
                        if (raw.isBlank() && name.isBlank()) continue
                        add(
                            PrescriptionLineItem(
                                rawText = raw,
                                medicineName = name,
                                strength = obj.optString("strength", "").trim(),
                                dosageForm = obj.optString("dosageForm", "").trim(),
                                suggestedQty = obj.optInt("suggestedQty", 0).coerceIn(0, 500),
                                dosageNote = obj.optString("dosageNote", "").trim(),
                                confidence = obj.optString("confidence", "LOW").uppercase()
                                    .let { if (it in setOf("HIGH", "MEDIUM", "LOW")) it else "LOW" },
                            ),
                        )
                    }
                }
            }

            Result.success(
                PrescriptionScanResult(
                    items = parsedItems,
                    unreadableCount = json.optInt("unreadableCount", 0).coerceAtLeast(0),
                    warningNote = json.optString("warningNote", "").trim(),
                ),
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Prescription scan timed out", e)
            Result.failure(
                IllegalStateException(
                    if (isBn) "স্ক্যান করতে বেশি সময় লেগেছে। ইন্টারনেট চেক করে আবার চেষ্টা করুন।"
                    else "Prescription scan timed out. Please check your connection and try again.",
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Prescription scan failed", e)
            Result.failure(e)
        }
    }
}
