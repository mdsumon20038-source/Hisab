package com.example

import com.example.data.remote.BackupChunkCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BackupChunkCodecTest {

    @Test
    fun smallJsonStaysPlainSingleDocument() {
        val json = """{"medicines":[{"name":"নাপা এক্সট্রা","price":25.0}]}"""
        val encoded = BackupChunkCodec.encode("auto_12345", json)
        assertFalse(encoded.isChunked)
        assertTrue(encoded.chunks.isEmpty())
        assertEquals(json, encoded.manifestOrPayload)
        assertNull(BackupChunkCodec.parseManifest(encoded.manifestOrPayload))
    }

    @Test
    fun largeBanglaJsonCompressesInlineAndRoundTripsExactly() {
        val sb = StringBuilder("{\"items\":[")
        repeat(8000) { i ->
            if (i > 0) sb.append(",")
            sb.append("{\"id\":\"med_$i\",\"name\":\"প্যারাসিটামল $i\",\"qty\":${i % 50},\"price\":12.5}")
        }
        sb.append("]}")
        val rawJson = sb.toString()
        assertTrue("Expected raw JSON > 500KB", rawJson.toByteArray(Charsets.UTF_8).size > BackupChunkCodec.MAX_SINGLE_DOC_BYTES)

        val encoded = BackupChunkCodec.encode("auto_99999", rawJson)
        assertTrue(encoded.isChunked)
        assertTrue("Expected strong gzip compression into inline manifest", encoded.chunks.isEmpty())

        val manifest = BackupChunkCodec.parseManifest(encoded.manifestOrPayload)
        assertNotNull(manifest)
        val decoded = BackupChunkCodec.decode(manifest!!, emptyList())
        assertEquals(rawJson, decoded)
    }

    @Test
    fun uncompressiblePayloadSplitsIntoMultipleChunksAndReconstructs() {
        val rng = Random(42)
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+/=!"
        val raw = buildString(1_100_000) {
            repeat(1_100_000) { append(chars[rng.nextInt(chars.length)]) }
        }
        val encoded = BackupChunkCodec.encode(
            baseId = "bk_big_1",
            rawJson = raw,
            singleDocLimitBytes = 500_000,
            chunkSizeBytes = 250_000,
        )
        assertTrue(encoded.isChunked)
        assertTrue("Expected multiple chunks, got ${encoded.chunks.size}", encoded.chunks.size >= 3)
        encoded.chunks.forEach { (id, part) ->
            assertTrue("Chunk id must match Firestore rule regex: $id", id.matches(Regex("^[a-zA-Z0-9_\\-]+$")))
            assertTrue("Chunk size must be <= 250k: ${part.length}", part.length <= 250_000)
        }

        val manifest = BackupChunkCodec.parseManifest(encoded.manifestOrPayload)
        assertNotNull(manifest)
        assertTrue(manifest!!.isMultiPart)
        assertEquals(encoded.chunks.map { it.first }, manifest.chunkIds)

        val decoded = BackupChunkCodec.decode(manifest, encoded.chunks.map { it.second })
        assertEquals(raw, decoded)
    }

    @Test
    fun chunkLabelRoundTripAndMaxLength() {
        val longBase = "auto_" + "1234567890".repeat(15)
        val label = BackupChunkCodec.chunkDocLabel(longBase, 12, 25)
        assertTrue(label.length <= 120)
        assertTrue(BackupChunkCodec.isChunkDocLabel(label))
        val parsedBase = BackupChunkCodec.chunkBaseIdFromLabel(label)
        assertNotNull(parsedBase)
        assertTrue(parsedBase!!.startsWith("auto_"))

        assertFalse(BackupChunkCodec.isChunkDocLabel("Auto Backup"))
        assertNull(BackupChunkCodec.chunkBaseIdFromLabel("Manual Backup"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingChunkThrowsClearError() {
        val encoded = BackupChunkCodec.encode(
            baseId = "bk_err",
            rawJson = buildString(10_000) {
                val rng = Random(7)
                repeat(10_000) { append(('a'..'z').random(rng)) }
            },
            singleDocLimitBytes = 100,
            chunkSizeBytes = 1_500,
        )
        assertTrue(encoded.chunks.size >= 2)
        val manifest = BackupChunkCodec.parseManifest(encoded.manifestOrPayload)!!
        BackupChunkCodec.decode(manifest, encoded.chunks.drop(1).map { it.second })
    }
}
