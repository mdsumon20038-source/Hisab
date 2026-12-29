package com.example.data.remote

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class BackupCloudSizeLimitException(message: String) : IllegalArgumentException(message)

/**
 * Transparently packs large JSON backups into GZIP-compressed Base64 and splits them
 * across multiple Firestore backup documents so the 800KB single-document limit is removed.
 *
 * Uses zero extra Firestore rules: chunks and manifests share `/users/{uid}/backups/{id}`,
 * and chunk docs are marked with `label = "__CHUNK__:<baseId>:<index>/<total>"`.
 */
@OptIn(ExperimentalEncodingApi::class)
object BackupChunkCodec {
    const val CHUNK_LABEL_PREFIX = "__CHUNK__:"
    const val MANIFEST_MARKER = "\"__chunked\":true"

    /** Below this UTF-8 byte count, keep plain single-document JSON (100% backwards-compatible). */
    const val MAX_SINGLE_DOC_BYTES = 500_000

    /** Safe per-chunk limit (pure ASCII Base64, so 1 char = 1 byte) well under Firestore's 1 MiB / 800k rule cap. */
    const val MAX_CHUNK_BYTES = 400_000

    /** Matches `firestore.rules` `data.sizeBytes <= 10000000` (compressed/stored size, ~50–70MB raw JSON). */
    const val MAX_RULE_SIZE_BYTES = 10_000_000

    /** Hard cap on chunks per snapshot to avoid runaway writes. */
    const val MAX_CHUNKS = 240

    const val CODEC_GZIP_B64 = "gzip_b64"
    const val CODEC_PLAIN = "plain"

    data class ChunkedManifest(
        val baseId: String,
        val codec: String,
        val chunkIds: List<String>,
        val inlineData: String,
        val rawBytes: Long,
        val encodedBytes: Long,
    ) {
        val isMultiPart: Boolean get() = chunkIds.isNotEmpty()
    }

    data class EncodedBackup(
        val isChunked: Boolean,
        val manifestOrPayload: String,
        val chunks: List<Pair<String, String>>,
        val reportedSizeBytes: Int,
        val rawBytes: Int,
    )

    fun isChunkDocLabel(label: String): Boolean = label.startsWith(CHUNK_LABEL_PREFIX)

    fun chunkDocLabel(baseId: String, index: Int, total: Int): String {
        val suffix = ":$index/$total"
        val maxBaseLen = (120 - CHUNK_LABEL_PREFIX.length - suffix.length).coerceAtLeast(1)
        return "$CHUNK_LABEL_PREFIX${baseId.take(maxBaseLen)}$suffix"
    }

    fun chunkBaseIdFromLabel(label: String): String? {
        if (!isChunkDocLabel(label)) return null
        val rest = label.removePrefix(CHUNK_LABEL_PREFIX)
        val idx = rest.indexOf(':')
        return if (idx > 0) rest.substring(0, idx) else null
    }

    fun isChunkedManifest(payloadJson: String): Boolean {
        if (payloadJson.length >= 790_000 || payloadJson.isEmpty()) return false
        val firstNonWs = payloadJson.firstOrNull { !it.isWhitespace() }
        return firstNonWs == '{' && payloadJson.contains(MANIFEST_MARKER)
    }

    fun encode(
        baseId: String,
        rawJson: String,
        singleDocLimitBytes: Int = MAX_SINGLE_DOC_BYTES,
        chunkSizeBytes: Int = MAX_CHUNK_BYTES,
    ): EncodedBackup {
        val rawBytesArr = rawJson.toByteArray(Charsets.UTF_8)
        val rawBytes = rawBytesArr.size
        if (rawBytes <= singleDocLimitBytes && rawJson.length <= singleDocLimitBytes) {
            return EncodedBackup(
                isChunked = false,
                manifestOrPayload = rawJson,
                chunks = emptyList(),
                reportedSizeBytes = rawBytes,
                rawBytes = rawBytes,
            )
        }

        val compressed = gzipCompress(rawBytesArr)
        val b64 = Base64.Default.encode(compressed)
        val encodedBytes = b64.length

        if (encodedBytes > MAX_RULE_SIZE_BYTES) {
            throw BackupCloudSizeLimitException(
                "Backup is too large for cloud storage (${encodedBytes / 1_000_000}MB compressed). Please use Export JSON.",
            )
        }

        // If compressed payload fits cleanly inside a single document, store inline (saves extra reads/writes).
        if (encodedBytes <= chunkSizeBytes) {
            val manifest = serializeManifest(
                ChunkedManifest(
                    baseId = baseId,
                    codec = CODEC_GZIP_B64,
                    chunkIds = emptyList(),
                    inlineData = b64,
                    rawBytes = rawBytes.toLong(),
                    encodedBytes = encodedBytes.toLong(),
                ),
            )
            if (manifest.length <= singleDocLimitBytes) {
                return EncodedBackup(
                    isChunked = true,
                    manifestOrPayload = manifest,
                    chunks = emptyList(),
                    reportedSizeBytes = encodedBytes,
                    rawBytes = rawBytes,
                )
            }
        }

        val safeBase = baseId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(110).ifBlank { "bk" }
        val chunks = mutableListOf<Pair<String, String>>()
        var offset = 0
        var part = 0
        while (offset < b64.length) {
            if (part >= MAX_CHUNKS) {
                throw BackupCloudSizeLimitException(
                    "Backup requires more than $MAX_CHUNKS cloud chunks. Please use Export JSON.",
                )
            }
            val end = (offset + chunkSizeBytes).coerceAtMost(b64.length)
            chunks.add("${safeBase}_p$part" to b64.substring(offset, end))
            offset = end
            part++
        }

        val manifest = serializeManifest(
            ChunkedManifest(
                baseId = safeBase,
                codec = CODEC_GZIP_B64,
                chunkIds = chunks.map { it.first },
                inlineData = "",
                rawBytes = rawBytes.toLong(),
                encodedBytes = encodedBytes.toLong(),
            ),
        )
        return EncodedBackup(
            isChunked = true,
            manifestOrPayload = manifest,
            chunks = chunks,
            reportedSizeBytes = encodedBytes,
            rawBytes = rawBytes,
        )
    }

    fun parseManifest(payloadJson: String): ChunkedManifest? {
        if (!isChunkedManifest(payloadJson)) return null
        val baseId = extractStringField(payloadJson, "baseId") ?: return null
        val codec = extractStringField(payloadJson, "codec") ?: CODEC_GZIP_B64
        val inlineData = extractStringField(payloadJson, "inlineData").orEmpty()
        val chunkIds = extractStringArray(payloadJson, "chunkIds")
        val rawBytes = extractLongField(payloadJson, "rawBytes") ?: 0L
        val encodedBytes = extractLongField(payloadJson, "encodedBytes") ?: 0L
        if (inlineData.isEmpty() && chunkIds.isEmpty()) return null
        return ChunkedManifest(
            baseId = baseId,
            codec = codec,
            chunkIds = chunkIds,
            inlineData = inlineData,
            rawBytes = rawBytes,
            encodedBytes = encodedBytes,
        )
    }

    fun decode(manifest: ChunkedManifest, chunkPayloads: List<String>): String {
        val combined = if (manifest.inlineData.isNotEmpty()) {
            manifest.inlineData
        } else {
            require(chunkPayloads.size == manifest.chunkIds.size) {
                "Backup is incomplete (${chunkPayloads.size}/${manifest.chunkIds.size} parts found)."
            }
            buildString(manifest.encodedBytes.toInt().coerceAtLeast(0)) {
                chunkPayloads.forEach { append(it) }
            }
        }
        return when (manifest.codec) {
            CODEC_GZIP_B64 -> {
                val compressed = Base64.Default.decode(combined)
                gzipDecompress(compressed).toString(Charsets.UTF_8)
            }
            CODEC_PLAIN -> combined
            else -> throw IllegalArgumentException("Unsupported backup codec: ${manifest.codec}")
        }
    }

    private fun serializeManifest(m: ChunkedManifest): String = buildString {
        append("{")
        append(MANIFEST_MARKER)
        append(",\"version\":1")
        append(",\"baseId\":\"").append(m.baseId).append("\"")
        append(",\"codec\":\"").append(m.codec).append("\"")
        append(",\"chunkCount\":").append(m.chunkIds.size)
        append(",\"chunkIds\":[")
        m.chunkIds.forEachIndexed { idx, id ->
            if (idx > 0) append(",")
            append("\"").append(id).append("\"")
        }
        append("]")
        if (m.inlineData.isNotEmpty()) {
            append(",\"inlineData\":\"").append(m.inlineData).append("\"")
        }
        append(",\"rawBytes\":").append(m.rawBytes)
        append(",\"encodedBytes\":").append(m.encodedBytes)
        append("}")
    }

    private fun extractStringField(json: String, key: String): String? {
        val regex = Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"")
        return regex.find(json)?.groupValues?.get(1)
    }

    private fun extractLongField(json: String, key: String): Long? {
        val regex = Regex("\"$key\"\\s*:\\s*(\\d+)")
        return regex.find(json)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun extractStringArray(json: String, key: String): List<String> {
        val arrRegex = Regex("\"$key\"\\s*:\\s*\\[(.*?)]")
        val content = arrRegex.find(json)?.groupValues?.get(1)?.trim().orEmpty()
        if (content.isEmpty()) return emptyList()
        return Regex("\"([^\"]+)\"").findAll(content).map { it.groupValues[1] }.toList()
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun gzipDecompress(data: ByteArray): ByteArray {
        val bis = ByteArrayInputStream(data)
        return GZIPInputStream(bis).use { it.readBytes() }
    }
}
