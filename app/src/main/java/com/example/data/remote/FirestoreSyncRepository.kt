package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@Keep
@IgnoreExtraProperties
data class CloudShopProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val pharmacyName: String = "",
    val ownerName: String = "",
    val address: String = "",
    val mobile: String = "",
    val email: String = "",
    val currency: String = "BDT",
    val language: String = "bn",
    val openingDate: String = "",
    val setupDone: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudBackupSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val itemCount: Long = 0L,
    val medicineCount: Long = 0L,
    val invoiceCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val payloadJson: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudSyncRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val entityType: String = "",
    val localId: String = "",
    val title: String = "",
    val dataJson: String = "",
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

class FirestoreSyncRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to use cloud sync and backup.")

    suspend fun upsertShopProfile(
        pharmacyName: String,
        ownerName: String,
        address: String,
        mobile: String,
        email: String,
        currency: String,
        language: String,
        openingDate: String,
        setupDone: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            val safeName = pharmacyName.trim().ifBlank { "My Pharmacy" }.take(120)
            val safeOwner = ownerName.trim().ifBlank { "Owner" }.take(120)
            val safeLang = if (language == "en") "en" else "bn"
            if (existing.exists()) {
                val updates = mapOf<String, Any>(
                    "pharmacyName" to safeName,
                    "ownerName" to safeOwner,
                    "address" to address.trim().take(300),
                    "mobile" to mobile.trim().take(30),
                    "email" to email.trim().take(120),
                    "currency" to currency.trim().ifBlank { "BDT" }.take(10),
                    "language" to safeLang,
                    "openingDate" to openingDate.trim().take(20),
                    "setupDone" to setupDone,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updates).await()
            } else {
                val payload = mapOf<String, Any>(
                    "userId" to uid,
                    "pharmacyName" to safeName,
                    "ownerName" to safeOwner,
                    "address" to address.trim().take(300),
                    "mobile" to mobile.trim().take(30),
                    "email" to email.trim().take(120),
                    "currency" to currency.trim().ifBlank { "BDT" }.take(10),
                    "language" to safeLang,
                    "openingDate" to openingDate.trim().take(20),
                    "setupDone" to setupDone,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchShopProfile(): Result<CloudShopProfile?> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                Result.success(snap.toObject(CloudShopProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun uploadBackupSnapshot(
        backupId: String,
        label: String,
        itemCount: Int,
        medicineCount: Int,
        invoiceCount: Int,
        payloadJson: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        val cleanId = backupId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(110).ifBlank { "backup_${System.currentTimeMillis()}" }
        var docPath = "users/${uid ?: "unauthenticated"}/backups/$cleanId"
        val uploadedChunkIds = mutableListOf<String>()
        return try {
            val activeUid = requireUserId()
            val backupsCol = db.collection("users").document(activeUid).collection("backups")
            val encoded = withContext(Dispatchers.Default) {
                BackupChunkCodec.encode(cleanId, payloadJson)
            }
            val safeSizeBytes = encoded.reportedSizeBytes.coerceIn(0, BackupChunkCodec.MAX_RULE_SIZE_BYTES)
            val totalChunks = encoded.chunks.size

            // Upload all chunks first so the manifest doc only appears once every part is safely stored.
            encoded.chunks.forEachIndexed { idx, (chunkId, chunkPayload) ->
                val chunkRef = backupsCol.document(chunkId)
                docPath = chunkRef.path
                val chunkDoc = mapOf<String, Any>(
                    "userId" to activeUid,
                    "label" to BackupChunkCodec.chunkDocLabel(cleanId, idx, totalChunks),
                    "itemCount" to itemCount.coerceAtLeast(0),
                    "medicineCount" to medicineCount.coerceAtLeast(0),
                    "invoiceCount" to invoiceCount.coerceAtLeast(0),
                    "sizeBytes" to chunkPayload.length.coerceAtLeast(0),
                    "payloadJson" to chunkPayload,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                chunkRef.set(chunkDoc).await()
                uploadedChunkIds.add(chunkId)
            }

            val docRef = backupsCol.document(cleanId)
            docPath = docRef.path
            val payload = mapOf<String, Any>(
                "userId" to activeUid,
                "label" to label.trim().ifBlank { "Manual Backup" }.take(120),
                "itemCount" to itemCount.coerceAtLeast(0),
                "medicineCount" to medicineCount.coerceAtLeast(0),
                "invoiceCount" to invoiceCount.coerceAtLeast(0),
                "sizeBytes" to safeSizeBytes,
                "payloadJson" to encoded.manifestOrPayload,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best-effort cleanup of any chunks uploaded before the failure to avoid orphan data.
            if (uploadedChunkIds.isNotEmpty() && uid != null) {
                val backupsCol = db.collection("users").document(uid).collection("backups")
                uploadedChunkIds.forEach { chunkId ->
                    runCatching { backupsCol.document(chunkId).delete().await() }
                }
            }
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeCloudBackups(): Flow<List<CloudBackupSnapshot>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/backups"
        emitAll(
            db.collection("users").document(uid).collection("backups")
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .filterNot { doc ->
                            BackupChunkCodec.isChunkDocLabel(doc.getString("label").orEmpty())
                        }
                        .mapNotNull { doc ->
                            doc.toObject(CloudBackupSnapshot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .flowOn(Dispatchers.IO)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun upsertSyncRecord(
        recordId: String,
        entityType: String,
        localId: String,
        title: String,
        dataJson: String,
        deleted: Boolean = false,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/records/$recordId"
        return try {
            val uid = requireUserId()
            val cleanId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            val docRef = db.collection("users").document(uid).collection("records").document(cleanId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf<String, Any>(
                        "title" to title.take(200),
                        "dataJson" to dataJson.take(195_000),
                        "deleted" to deleted,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                docRef.set(
                    mapOf<String, Any>(
                        "userId" to uid,
                        "entityType" to entityType,
                        "localId" to localId.take(128),
                        "title" to title.take(200),
                        "dataJson" to dataJson.take(195_000),
                        "deleted" to deleted,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchLatestBackup(backupId: String): Result<CloudBackupSnapshot?> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/backups/$backupId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("backups").document(backupId)
            docPath = docRef.path
            val snap = docRef.get().await()
            Result.success(snap.toObject(CloudBackupSnapshot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun resolveBackupPayload(snapshot: CloudBackupSnapshot): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/backups/${snapshot.id}"
        return try {
            val uid = requireUserId()
            val backupsCol = db.collection("users").document(uid).collection("backups")
            val rawPayload = if (snapshot.payloadJson.isNotBlank()) {
                snapshot.payloadJson
            } else {
                val docRef = backupsCol.document(snapshot.id)
                docPath = docRef.path
                docRef.get().await().getString("payloadJson").orEmpty()
            }
            if (rawPayload.isBlank()) {
                return Result.failure(IllegalStateException("Backup snapshot payload is empty."))
            }

            val manifest = BackupChunkCodec.parseManifest(rawPayload)
                ?: return Result.success(rawPayload) // Legacy single-document plain JSON backup

            if (manifest.inlineData.isNotEmpty()) {
                val decoded = withContext(Dispatchers.Default) {
                    BackupChunkCodec.decode(manifest, emptyList())
                }
                return Result.success(decoded)
            }

            val chunkPayloads = mutableListOf<String>()
            for (chunkId in manifest.chunkIds) {
                val chunkRef = backupsCol.document(chunkId)
                docPath = chunkRef.path
                val snap = chunkRef.get().await()
                val part = snap.getString("payloadJson")
                if (part.isNullOrEmpty()) {
                    return Result.failure(IllegalStateException("Missing backup part ($chunkId). Please try another snapshot."))
                }
                chunkPayloads.add(part)
            }
            val decoded = withContext(Dispatchers.Default) {
                BackupChunkCodec.decode(manifest, chunkPayloads)
            }
            Result.success(decoded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun pruneOldAutoBackups(keepCount: Int = 3) {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            val col = db.collection("users").document(uid).collection("backups")
            val snap = col.get().await()
            val allDocs = snap.documents

            val autoManifests = allDocs
                .filter { doc ->
                    val label = doc.getString("label").orEmpty()
                    doc.id.startsWith("auto_") && !BackupChunkCodec.isChunkDocLabel(label)
                }
                .sortedByDescending { it.id }

            val keptManifests = autoManifests.take(keepCount)
            val keptBaseIds = keptManifests.map { it.id }.toSet()
            val keptChunkIds = mutableSetOf<String>()
            keptManifests.forEach { doc ->
                val payload = doc.getString("payloadJson").orEmpty()
                BackupChunkCodec.parseManifest(payload)?.chunkIds?.let { keptChunkIds.addAll(it) }
            }

            // Delete older auto backups along with all their chunk documents
            if (autoManifests.size > keepCount) {
                autoManifests.drop(keepCount).forEach { doc ->
                    val payload = doc.getString("payloadJson").orEmpty()
                    val chunkIds = BackupChunkCodec.parseManifest(payload)?.chunkIds.orEmpty()
                    chunkIds.forEach { chunkId ->
                        runCatching { col.document(chunkId).delete().await() }
                    }
                    runCatching { doc.reference.delete().await() }
                }
            }

            // Clean up any orphaned auto chunk documents older than 15 minutes
            val cutoffMs = System.currentTimeMillis() - 900_000L
            allDocs.forEach { doc ->
                val label = doc.getString("label").orEmpty()
                if (!BackupChunkCodec.isChunkDocLabel(label)) return@forEach
                val baseId = BackupChunkCodec.chunkBaseIdFromLabel(label) ?: return@forEach
                if (!baseId.startsWith("auto_") || baseId in keptBaseIds || doc.id in keptChunkIds) return@forEach
                val ts = baseId.removePrefix("auto_").toLongOrNull() ?: return@forEach
                if (ts < cutoffMs) {
                    runCatching { doc.reference.delete().await() }
                }
            }
        }
    }
}
