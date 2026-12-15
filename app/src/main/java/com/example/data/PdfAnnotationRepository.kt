package com.example.data

import com.example.model.AnnotationPageWindowSnapshot
import com.example.model.HighlightColor
import com.example.model.PdfHighlightAnnotation
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Private per-user PDF annotation repository backed by Firebase Firestore.
 *
 * Collection path (strictly owner-isolated in `firestore.rules`):
 * `/users/{userId}/pdf_annotations/{pdfId}/items/{annotationId}`
 *
 * - Never touches Cloudflare R2 or original PDF files.
 * - Loads annotations page-wise (current page + adjacent pages) using a single-field index only.
 * - Uses batched atomic writes with exact schema parity against `isValidPdfAnnotation`.
 * - Relies on Firestore persistent offline cache so offline annotations save immediately and
 *   automatically synchronize once connectivity returns.
 */
class PdfAnnotationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Authentication required to access personal PDF annotations.")
        }
        if (!expectedUserId.isNullOrBlank() && uid != expectedUserId) {
            throw SecurityException("Authenticated user mismatch for PDF annotations.")
        }
        return uid
    }

    private fun sanitizeId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-:.]"), "_").take(150).ifBlank { "invalid_id" }

    private fun itemsCollection(userId: String, pdfId: String) =
        db.collection("users")
            .document(sanitizeId(userId))
            .collection("pdf_annotations")
            .document(sanitizeId(pdfId))
            .collection("items")

    /**
     * Real-time page-wise listener for the active page window (e.g., [currentPage - 1, currentPage, currentPage + 1]).
     * Uses `MetadataChanges.INCLUDE` so the UI accurately displays offline pending vs cloud-synced status.
     */
    fun observePageWindow(
        userId: String,
        pdfId: String,
        pageNumbers: List<Int>
    ): Flow<AnnotationPageWindowSnapshot> = flow {
        val uid = requireUserId(userId)
        val cleanPdfId = sanitizeId(pdfId)
        val distinctPages = pageNumbers
            .filter { it in 0..10_000 }
            .distinct()
            .take(10)
        if (distinctPages.isEmpty()) {
            emit(
                AnnotationPageWindowSnapshot(
                    pageNumbers = emptyList(),
                    itemsByPage = emptyMap(),
                    serverKnownIds = emptySet(),
                    hasPendingWrites = false,
                    isFromCache = false
                )
            )
            return@flow
        }

        val path = "users/$uid/pdf_annotations/$cleanPdfId/items"
        val query = if (distinctPages.size == 1) {
            itemsCollection(uid, cleanPdfId).whereEqualTo("pageNumber", distinctPages.first())
        } else {
            itemsCollection(uid, cleanPdfId).whereIn("pageNumber", distinctPages)
        }

        emitAll(
            query.snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val grouped = linkedMapOf<Int, MutableList<PdfHighlightAnnotation>>()
                    val serverIds = linkedSetOf<String>()
                    distinctPages.forEach { grouped[it] = mutableListOf() }

                    snapshot.documents.forEach { doc ->
                        val item = runCatching {
                            doc.toObject(
                                PdfHighlightAnnotation::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }.getOrNull() ?: return@forEach

                        if (item.right > item.left && item.bottom > item.top) {
                            grouped.getOrPut(item.pageNumber) { mutableListOf() }.add(item)
                            if (!doc.metadata.hasPendingWrites()) {
                                serverIds.add(doc.id)
                            }
                        }
                    }

                    // Stable deterministic rendering order (oldest first so newer highlights stack cleanly)
                    val sortedMap = grouped.mapValues { (_, list) ->
                        list.sortedWith(
                            compareBy<PdfHighlightAnnotation>(
                                { it.createdAt?.seconds ?: Long.MAX_VALUE },
                                { it.createdAt?.nanoseconds ?: Int.MAX_VALUE },
                                { it.id }
                            )
                        )
                    }

                    AnnotationPageWindowSnapshot(
                        pageNumbers = distinctPages,
                        itemsByPage = sortedMap,
                        serverKnownIds = serverIds,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        isFromCache = snapshot.metadata.isFromCache()
                    )
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    /**
     * Fetches all personal annotations across all pages of the current PDF (used by "Clear All").
     */
    suspend fun fetchAllAnnotationsForPdf(
        userId: String,
        pdfId: String
    ): Result<List<PdfHighlightAnnotation>> {
        val cleanPdfId = sanitizeId(pdfId)
        val path = "users/$userId/pdf_annotations/$cleanPdfId/items"
        return try {
            val uid = requireUserId(userId)
            val snap = withTimeoutOrNull(8_000L) {
                itemsCollection(uid, cleanPdfId).get().await()
            } ?: return Result.failure(IllegalStateException("Timed out fetching annotations."))
            val items = snap.documents.mapNotNull { doc ->
                runCatching {
                    doc.toObject(
                        PdfHighlightAnnotation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.getOrNull()
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    /**
     * Commits coalesced annotation upserts and deletes in atomic Firestore batches (max 450 ops/batch).
     * Returns `CommitOutcome.SYNCED_CLOUD` if acknowledged by server within timeout, or
     * `CommitOutcome.QUEUED_OFFLINE` if persisted in Firestore local cache awaiting connectivity.
     */
    suspend fun commitBatchChanges(
        userId: String,
        pdfId: String,
        upserts: List<PdfHighlightAnnotation>,
        deleteIds: List<String>,
        knownServerIds: Set<String>
    ): Result<CommitOutcome> {
        if (upserts.isEmpty() && deleteIds.isEmpty()) {
            return Result.success(CommitOutcome.SYNCED_CLOUD)
        }
        val cleanPdfId = sanitizeId(pdfId)
        val path = "users/$userId/pdf_annotations/$cleanPdfId/items"
        return try {
            val uid = requireUserId(userId)
            val col = itemsCollection(uid, cleanPdfId)

            val ops = mutableListOf<BatchOp>()
            upserts.forEach { ann ->
                val cleanId = sanitizeId(ann.id)
                val validated = sanitizeForRules(ann, uid, cleanPdfId) ?: return@forEach
                if (knownServerIds.contains(cleanId)) {
                    ops.add(BatchOp.Update(cleanId, buildUpdatePayload(validated)))
                } else {
                    ops.add(BatchOp.Create(cleanId, buildCreatePayload(validated)))
                }
            }
            deleteIds.distinct().forEach { delId ->
                val cleanId = sanitizeId(delId)
                if (cleanId != "invalid_id") {
                    ops.add(BatchOp.Delete(cleanId))
                }
            }

            if (ops.isEmpty()) return Result.success(CommitOutcome.SYNCED_CLOUD)

            var allSyncedOnline = true
            ops.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op ->
                    val ref = col.document(op.docId)
                    when (op) {
                        is BatchOp.Create -> batch.set(ref, op.payload)
                        is BatchOp.Update -> batch.update(ref, op.payload)
                        is BatchOp.Delete -> batch.delete(ref)
                    }
                }
                val commitTask = batch.commit()
                val completed = withTimeoutOrNull(4_500L) {
                    commitTask.await()
                    true
                }
                if (completed != true) {
                    // Task remains queued in Firestore persistent offline cache and will sync on reconnect
                    allSyncedOnline = false
                }
            }

            Result.success(
                if (allSyncedOnline) CommitOutcome.SYNCED_CLOUD else CommitOutcome.QUEUED_OFFLINE
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    enum class CommitOutcome {
        SYNCED_CLOUD,
        QUEUED_OFFLINE
    }

    private sealed interface BatchOp {
        val docId: String
        data class Create(override val docId: String, val payload: Map<String, Any>) : BatchOp
        data class Update(override val docId: String, val payload: Map<String, Any>) : BatchOp
        data class Delete(override val docId: String) : BatchOp
    }

    companion object {
        /**
         * Validates & clamps annotation fields strictly to match `isValidPdfAnnotation` in `firestore.rules`.
         */
        fun sanitizeForRules(
            annotation: PdfHighlightAnnotation,
            uid: String,
            pdfId: String
        ): PdfHighlightAnnotation? {
            val left = annotation.left.coerceIn(0.0, 0.998)
            val top = annotation.top.coerceIn(0.0, 0.998)
            val right = annotation.right.coerceIn(left + 0.001, 1.0)
            val bottom = annotation.bottom.coerceIn(top + 0.001, 1.0)
            if (right <= left || bottom <= top) return null

            val safePage = annotation.pageNumber.coerceIn(0, 10_000)
            val safeColor = HighlightColor.fromFirestore(annotation.color)
            val safeKind = annotation.resolvedKind()
            val safeStrokePath = if (safeKind == com.example.model.AnnotationKind.PEN) {
                annotation.strokePath.trim().take(8_000)
            } else {
                ""
            }
            if (safeKind == com.example.model.AnnotationKind.PEN && safeStrokePath.isBlank()) {
                return null
            }
            val safeText = annotation.selectedText.trim().take(500)
            val safeHash = annotation.clientHash
                .trim()
                .take(128)
                .ifBlank {
                    if (safeKind == com.example.model.AnnotationKind.PEN) {
                        PdfAnnotationGeometry.computePenStrokeHash(
                            pageNumber = safePage,
                            strokePath = safeStrokePath,
                            color = safeColor
                        )
                    } else {
                        PdfAnnotationGeometry.computeClientHash(
                            pageNumber = safePage,
                            rect = annotation.toNormalizedRect(),
                            color = safeColor
                        )
                    }
                }
            val finalHash = if (safeHash.length < 4) "h_$safeHash" else safeHash

            return annotation.copy(
                userId = uid,
                pdfId = pdfId,
                pageNumber = safePage,
                color = safeColor.firestoreValue,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                selectedText = safeText,
                kind = safeKind.firestoreValue,
                strokePath = safeStrokePath,
                clientHash = finalHash
            )
        }

        /**
         * Exact `allow create` payload matching `isValidPdfAnnotation` (NO `@DocumentId` `id` key,
         * `null` optional keys omitted, `FieldValue.serverTimestamp()` for timestamps).
         */
        fun buildCreatePayload(annotation: PdfHighlightAnnotation): Map<String, Any> {
            val map = linkedMapOf<String, Any?>(
                "userId" to annotation.userId,
                "pdfId" to annotation.pdfId,
                "pageNumber" to annotation.pageNumber,
                "color" to annotation.color,
                "left" to annotation.left,
                "top" to annotation.top,
                "right" to annotation.right,
                "bottom" to annotation.bottom,
                "selectedText" to annotation.selectedText.takeIf { it.isNotBlank() },
                "kind" to annotation.resolvedKind().firestoreValue,
                "strokePath" to annotation.strokePath.takeIf { it.isNotBlank() },
                "clientHash" to annotation.clientHash,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            return map.filterValues { it != null } as Map<String, Any>
        }

        /**
         * Exact `allow update` payload modifying ONLY allowlisted mutable keys while preserving
         * immutable `userId`, `pdfId`, `pageNumber`, and `createdAt`.
         */
        fun buildUpdatePayload(annotation: PdfHighlightAnnotation): Map<String, Any> {
            val map = linkedMapOf<String, Any?>(
                "color" to annotation.color,
                "left" to annotation.left,
                "top" to annotation.top,
                "right" to annotation.right,
                "bottom" to annotation.bottom,
                "selectedText" to annotation.selectedText,
                "kind" to annotation.resolvedKind().firestoreValue,
                "strokePath" to annotation.strokePath.takeIf { it.isNotBlank() },
                "clientHash" to annotation.clientHash,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            return map.filterValues { it != null } as Map<String, Any>
        }
    }
}
