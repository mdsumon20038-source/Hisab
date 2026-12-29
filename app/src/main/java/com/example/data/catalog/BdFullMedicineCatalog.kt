package com.example.data.catalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

data class IndexedBdMedicine(
    val template: StarterMedicineTemplate,
    val nameLower: String,
    val genericLower: String,
    val companyLower: String,
    val strengthLower: String,
    val key: String,
)

/**
 * Lazy, offline-bundled loader for the full Bangladesh medicines dataset (assets/bd_medicines.tsv).
 * Parses once on Dispatchers.IO so app startup and Room queries stay completely unaffected.
 */
object BdFullMedicineCatalog {
    private const val ASSET_FILE = "bd_medicines.tsv"

    private val loadMutex = Mutex()

    @Volatile
    private var cachedEntries: List<IndexedBdMedicine>? = null

    val isLoaded: Boolean get() = cachedEntries != null

    val loadedCount: Int get() = cachedEntries?.size ?: 0

    suspend fun load(context: Context): List<IndexedBdMedicine> {
        cachedEntries?.let { return it }
        return loadMutex.withLock {
            cachedEntries?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val list = ArrayList<IndexedBdMedicine>(22_000)
                context.applicationContext.assets.open(ASSET_FILE).use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8), 32 * 1024).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isBlank()) continue
                            val parts = line.split('\t')
                            if (parts.size < 9) continue
                            val name = parts[0]
                            val generic = parts[1]
                            val company = parts[2]
                            val strength = parts[3]
                            val dosageForm = parts[4]
                            val category = parts[5]
                            val ups = parts[6].toIntOrNull()?.coerceAtLeast(1) ?: 1
                            val spb = parts[7].toIntOrNull()?.coerceAtLeast(1) ?: 1
                            val price = parts[8].toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

                            val tpl = StarterMedicineTemplate(
                                name = name,
                                genericName = generic,
                                company = company,
                                strength = strength,
                                dosageForm = dosageForm,
                                category = category,
                                unitsPerStrip = ups,
                                stripsPerBox = spb,
                                defaultSellingPrice = price,
                                suggestedRack = "",
                                minStockQty = if (ups > 1) 20 else 5,
                            )
                            val nameL = name.lowercase()
                            val strL = strength.lowercase()
                            list.add(
                                IndexedBdMedicine(
                                    template = tpl,
                                    nameLower = nameL,
                                    genericLower = generic.lowercase(),
                                    companyLower = company.lowercase(),
                                    strengthLower = strL,
                                    key = "$nameL|$strL|${dosageForm.lowercase()}",
                                ),
                            )
                        }
                    }
                }
                cachedEntries = list
                list
            }
        }
    }

    /**
     * Multi-token ranked search across brand name, strength, generic, and manufacturer.
     * Supports queries like "napa 500", "seclo 20", or "square omeprazole".
     */
    fun search(
        entries: List<IndexedBdMedicine>,
        rawQuery: String,
        category: String = "All",
        limit: Int = 60,
    ): List<IndexedBdMedicine> {
        val q = rawQuery.trim().lowercase()
        val filterCategory = category != "All"
        if (q.isEmpty()) {
            val out = ArrayList<IndexedBdMedicine>(limit)
            for (e in entries) {
                if (filterCategory && e.template.category != category) continue
                out.add(e)
                if (out.size >= limit) break
            }
            return out
        }

        val tokens = q.split(' ').filter { it.isNotEmpty() }
        val exact = ArrayList<IndexedBdMedicine>()
        val starts = ArrayList<IndexedBdMedicine>()
        val contains = ArrayList<IndexedBdMedicine>()
        val other = ArrayList<IndexedBdMedicine>()

        for (e in entries) {
            if (filterCategory && e.template.category != category) continue
            var allMatch = true
            for (t in tokens) {
                if (
                    !e.nameLower.contains(t) &&
                    !e.strengthLower.contains(t) &&
                    !e.genericLower.contains(t) &&
                    !e.companyLower.contains(t)
                ) {
                    allMatch = false
                    break
                }
            }
            if (!allMatch) continue

            val isExactNameStrength =
                e.nameLower.length + 1 + e.strengthLower.length == q.length &&
                    q.startsWith(e.nameLower) &&
                    q[e.nameLower.length] == ' ' &&
                    q.endsWith(e.strengthLower)
            when {
                e.nameLower == q || isExactNameStrength -> exact.add(e)
                e.nameLower.startsWith(tokens[0]) -> starts.add(e)
                e.nameLower.contains(tokens[0]) -> contains.add(e)
                else -> other.add(e)
            }
            // Early stop once we have way more top-tier matches than needed
            if (exact.size + starts.size >= limit * 2 && contains.size >= limit) break
        }

        val result = ArrayList<IndexedBdMedicine>(limit)
        for (bucket in listOf(exact, starts, contains, other)) {
            for (item in bucket) {
                result.add(item)
                if (result.size >= limit) return result
            }
        }
        return result
    }
}
