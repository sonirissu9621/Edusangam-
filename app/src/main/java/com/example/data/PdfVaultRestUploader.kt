package com.example.data

import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Uploads encrypted/chunked PDF vault documents and study_materials metadata directly
 * via the authenticated Firestore REST API (`documents:commit`).
 *
 * Why REST instead of the Firestore Android SDK for large PDF chunks:
 * - Bypasses the SDK's 100 MB local SQLite persistence cache and single FIFO mutation queue,
 *   preventing cache bloat or stalled gRPC write streams after uploading many PDFs in a row.
 * - Enforces strict per-chunk HTTP timeouts, automatic retry with backoff, live chunk-by-chunk
 *   progress reporting, immediate coroutine cancellation, and clear server error diagnostics.
 * - Evaluates the exact same `firestore.rules` server-side via the Super Admin's Firebase ID token.
 */
class PdfVaultRestUploader(
    private val auth: FirebaseAuth,
    private val projectId: String,
    private val databaseId: String
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val isConfigured: Boolean
        get() = PROJECT_ID_REGEX.matches(projectId.trim()) &&
            DATABASE_ID_REGEX.matches(databaseId.trim())

    private fun documentsBaseUrl(): String =
        "https://firestore.googleapis.com/v1/projects/${projectId.trim()}/databases/${databaseId.trim()}/documents"

    private fun commitUrl(): String = "${documentsBaseUrl()}:commit"

    private fun fullDocumentName(relativePath: String): String =
        "projects/${projectId.trim()}/databases/${databaseId.trim()}/documents/$relativePath"

    suspend fun uploadStudyMaterialWithChunks(
        materialId: String,
        isReplacingExisting: Boolean,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        semesterId: String,
        subjectId: String,
        title: String,
        description: String,
        priceInr: Long,
        published: Boolean,
        pdfBundle: ValidatedPdfBundle,
        materialType: String,
        isFree: Boolean,
        examYear: String,
        adminUid: String,
        onProgress: (uploadedSteps: Int, totalSteps: Int, statusText: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Firestore upload configuration is incomplete (missing project or database ID).")
            )
        }
        if (!DOC_ID_REGEX.matches(materialId)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid material identifier."))
        }

        val totalChunks = pdfBundle.base64Chunks.size
        if (totalChunks <= 0 || totalChunks > 120) {
            return@withContext Result.failure(
                IllegalArgumentException("PDF chunk count ($totalChunks) exceeds allowed vault limit (1–120 chunks).")
            )
        }

        val totalSteps = totalChunks + 1
        val uploadedChunkIndices = mutableListOf<Int>()

        try {
            var idToken = fetchFreshIdToken(forceRefresh = false)

            // Step 1: Upload each PDF chunk directly to Firestore REST API with retry & timeout
            for (idx in 0 until totalChunks) {
                currentCoroutineContext().ensureActive()
                onProgress(
                    idx,
                    totalSteps,
                    "Uploading PDF chunk ${idx + 1} of $totalChunks…"
                )
                val chunkPayload = buildPdfChunkCommitBody(
                    documentName = fullDocumentName("pdf_vault/$materialId/chunks/chunk_$idx"),
                    materialId = materialId,
                    chunkIndex = idx.toLong(),
                    payloadBase64 = pdfBundle.base64Chunks[idx]
                )
                idToken = executeCommitWithRetry(
                    jsonBody = chunkPayload,
                    initialToken = idToken,
                    stepLabel = "chunk ${idx + 1}/$totalChunks"
                )
                uploadedChunkIndices.add(idx)
            }

            // Step 2: Commit study_materials metadata document atomically after all chunks succeed
            currentCoroutineContext().ensureActive()
            onProgress(totalChunks, totalSteps, "Publishing study material metadata…")

            val normalizedType = if (materialType.equals("PYQ", ignoreCase = true)) "PYQ" else "NOTES"
            val effectiveFree = isFree || priceInr <= 0L
            val effectivePrice = if (effectiveFree) 0L else priceInr.coerceIn(1L, 100000L)
            val cleanExamYear = examYear.trim().take(40)
            val generatedProductId = "PROD_${materialId.uppercase().take(24)}"
            val storagePath = "protected_pdfs/$materialId/document.pdf"

            val metadataPayload = buildStudyMaterialCommitBody(
                documentName = fullDocumentName("study_materials/$materialId"),
                isReplacingExisting = isReplacingExisting,
                universityId = universityId,
                programmeId = programmeId,
                academicYearId = academicYearId,
                semesterId = semesterId,
                subjectId = subjectId,
                productId = generatedProductId,
                category = normalizedType,
                storagePath = storagePath,
                title = title.trim().take(200),
                description = description.trim().take(1000),
                priceInr = effectivePrice,
                materialType = normalizedType,
                isFree = effectiveFree,
                examYear = cleanExamYear,
                pageCount = pdfBundle.pageCount.toLong().coerceAtLeast(1L),
                fileSizeBytes = pdfBundle.fileSizeBytes.coerceAtLeast(1L),
                chunkCount = totalChunks.toLong(),
                sha256Checksum = pdfBundle.sha256Checksum,
                published = published,
                uploadedBy = adminUid
            )

            idToken = executeCommitWithRetry(
                jsonBody = metadataPayload,
                initialToken = idToken,
                stepLabel = "material metadata"
            )

            // Step 3: If replacing an existing PDF with fewer chunks, best-effort prune trailing old chunks
            if (isReplacingExisting) {
                runCatching {
                    pruneSurplusChunksBestEffort(
                        materialId = materialId,
                        keepCount = totalChunks,
                        idToken = idToken
                    )
                }
            }

            onProgress(totalSteps, totalSteps, "Upload complete!")
            Result.success(materialId)
        } catch (e: CancellationException) {
            if (!isReplacingExisting && uploadedChunkIndices.isNotEmpty()) {
                runCatching {
                    val token = auth.currentUser?.getIdToken(false)?.await()?.token
                    if (!token.isNullOrBlank()) {
                        deleteUploadedChunksBestEffort(materialId, uploadedChunkIndices, token)
                    }
                }
            }
            throw e
        } catch (e: Exception) {
            if (!isReplacingExisting && uploadedChunkIndices.isNotEmpty()) {
                runCatching {
                    val token = auth.currentUser?.getIdToken(false)?.await()?.token
                    if (!token.isNullOrBlank()) {
                        deleteUploadedChunksBestEffort(materialId, uploadedChunkIndices, token)
                    }
                }
            }
            Result.failure(e)
        }
    }

    private suspend fun fetchFreshIdToken(forceRefresh: Boolean): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Super Admin session expired. Please sign in again.")
        val tokenResult = user.getIdToken(forceRefresh).await()
        val token = tokenResult.token?.trim().orEmpty()
        if (token.length < 20) {
            throw IllegalStateException("Unable to obtain a valid authentication token. Please sign in again.")
        }
        return token
    }

    private suspend fun executeCommitWithRetry(
        jsonBody: String,
        initialToken: String,
        stepLabel: String
    ): String {
        var currentToken = initialToken
        var refreshedAuthOnce = false
        var lastError: Exception? = null

        for (attempt in 1..MAX_ATTEMPTS_PER_STEP) {
            currentCoroutineContext().ensureActive()
            try {
                val request = Request.Builder()
                    .url(commitUrl())
                    .header("Authorization", "Bearer $currentToken")
                    .header("Accept", "application/json")
                    .post(jsonBody.toRequestBody(jsonMediaType))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (response.isSuccessful) {
                        return currentToken
                    }

                    val bodyText = response.body?.string().orEmpty()
                    val parsedError = parseFirestoreErrorMessage(code, bodyText)

                    if (code == 401 && !refreshedAuthOnce) {
                        refreshedAuthOnce = true
                        currentToken = fetchFreshIdToken(forceRefresh = true)
                        return@use
                    }

                    // Non-retryable client/permission/validation errors: fail immediately with clear message
                    if (code in 400..499 && code != 408 && code != 429) {
                        throw IllegalStateException("Upload rejected at $stepLabel: $parsedError")
                    }

                    // Retryable 408/429/5xx errors
                    lastError = IOException("Server busy at $stepLabel ($parsedError)")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: SocketTimeoutException) {
                lastError = IOException("Network timed out while uploading $stepLabel. Check your internet speed and retry.", e)
            } catch (e: IOException) {
                lastError = IOException("Network connection interrupted while uploading $stepLabel. Please retry.", e)
            } catch (e: Exception) {
                lastError = e
            }

            if (attempt < MAX_ATTEMPTS_PER_STEP) {
                delay(attempt * 1_500L)
            }
        }

        throw lastError ?: IOException("Failed to upload $stepLabel after $MAX_ATTEMPTS_PER_STEP attempts.")
    }

    private fun deleteUploadedChunksBestEffort(
        materialId: String,
        chunkIndices: List<Int>,
        idToken: String
    ) {
        if (chunkIndices.isEmpty()) return
        val writes = chunkIndices.map { idx ->
            mapOf("delete" to fullDocumentName("pdf_vault/$materialId/chunks/chunk_$idx"))
        }
        val body = mapAdapter.toJson(mapOf("writes" to writes))
        val request = Request.Builder()
            .url(commitUrl())
            .header("Authorization", "Bearer $idToken")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        runCatching { httpClient.newCall(request).execute().close() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun pruneSurplusChunksBestEffort(
        materialId: String,
        keepCount: Int,
        idToken: String
    ) {
        val listUrl = "${documentsBaseUrl()}/pdf_vault/$materialId/chunks?pageSize=200&mask.fieldPaths=chunkIndex"
        val listRequest = Request.Builder()
            .url(listUrl)
            .header("Authorization", "Bearer $idToken")
            .get()
            .build()

        val surplusDocNames = mutableListOf<String>()
        httpClient.newCall(listRequest).execute().use { resp ->
            if (!resp.isSuccessful) return
            val json = resp.body?.string().orEmpty()
            val root = runCatching { mapAdapter.fromJson(json) }.getOrNull() ?: return
            val docs = root["documents"] as? List<*> ?: return
            for (item in docs) {
                val doc = item as? Map<String, Any?> ?: continue
                val name = doc["name"] as? String ?: continue
                val docId = name.substringAfterLast('/')
                val idx = docId.removePrefix("chunk_").toIntOrNull()
                if (idx != null && idx >= keepCount) {
                    surplusDocNames.add(name)
                }
            }
        }

        if (surplusDocNames.isEmpty()) return
        val deleteWrites = surplusDocNames.map { mapOf("delete" to it) }
        val commitBody = mapAdapter.toJson(mapOf("writes" to deleteWrites))
        val commitRequest = Request.Builder()
            .url(commitUrl())
            .header("Authorization", "Bearer $idToken")
            .post(commitBody.toRequestBody(jsonMediaType))
            .build()
        runCatching { httpClient.newCall(commitRequest).execute().close() }
    }

    private fun parseFirestoreErrorMessage(httpCode: Int, rawBody: String): String {
        val parsed = runCatching { mapAdapter.fromJson(rawBody) }.getOrNull()
        @Suppress("UNCHECKED_CAST")
        val errorObj = parsed?.get("error") as? Map<String, Any?>
        val status = (errorObj?.get("status") as? String).orEmpty()
        val message = (errorObj?.get("message") as? String).orEmpty()

        return when {
            status == "RESOURCE_EXHAUSTED" || httpCode == 429 ->
                "Firebase Firestore daily quota or storage limit reached (HTTP 429). Please check your Firebase Spark/Blaze usage in Firebase Console."
            status == "PERMISSION_DENIED" || httpCode == 403 ->
                "Permission denied by Firestore security rules ($message). Verify you are signed in as Super Admin."
            message.isNotBlank() ->
                "HTTP $httpCode ($status): ${message.take(180)}"
            else ->
                "HTTP $httpCode"
        }
    }

    companion object {
        private const val MAX_ATTEMPTS_PER_STEP = 3
        private val PROJECT_ID_REGEX = Regex("^[a-z0-9][a-z0-9-]{3,62}$")
        private val DATABASE_ID_REGEX = Regex("^(\\(default\\)|[a-zA-Z0-9_-]{4,128})$")
        private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-:.]{1,160}$")

        private val moshi = Moshi.Builder().build()
        private val mapAdapter = moshi.adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )

        private fun strField(value: String): Map<String, String> = mapOf("stringValue" to value)
        private fun intField(value: Long): Map<String, String> = mapOf("integerValue" to value.toString())
        private fun boolField(value: Boolean): Map<String, Boolean> = mapOf("booleanValue" to value)

        internal fun buildPdfChunkCommitBody(
            documentName: String,
            materialId: String,
            chunkIndex: Long,
            payloadBase64: String
        ): String {
            val fields = linkedMapOf<String, Any>(
                "materialId" to strField(materialId),
                "chunkIndex" to intField(chunkIndex),
                "payloadBase64" to strField(payloadBase64)
            )
            val write = linkedMapOf<String, Any>(
                "update" to linkedMapOf(
                    "name" to documentName,
                    "fields" to fields
                ),
                "updateTransforms" to listOf(
                    linkedMapOf(
                        "fieldPath" to "updatedAt",
                        "setToServerValue" to "REQUEST_TIME"
                    )
                )
            )
            return mapAdapter.toJson(mapOf("writes" to listOf(write)))
        }

        internal fun buildStudyMaterialCommitBody(
            documentName: String,
            isReplacingExisting: Boolean,
            universityId: String,
            programmeId: String,
            academicYearId: String,
            semesterId: String,
            subjectId: String,
            productId: String,
            category: String,
            storagePath: String,
            title: String,
            description: String,
            priceInr: Long,
            materialType: String,
            isFree: Boolean,
            examYear: String,
            pageCount: Long,
            fileSizeBytes: Long,
            chunkCount: Long,
            sha256Checksum: String,
            published: Boolean,
            uploadedBy: String
        ): String {
            val write = if (!isReplacingExisting) {
                val fields = linkedMapOf<String, Any>(
                    "universityId" to strField(universityId),
                    "programmeId" to strField(programmeId),
                    "academicYearId" to strField(academicYearId),
                    "semesterId" to strField(semesterId),
                    "subjectId" to strField(subjectId),
                    "productId" to strField(productId),
                    "category" to strField(category),
                    "storagePath" to strField(storagePath),
                    "title" to strField(title),
                    "description" to strField(description),
                    "priceInr" to intField(priceInr),
                    "materialType" to strField(materialType),
                    "isFree" to boolField(isFree),
                    "examYear" to strField(examYear),
                    "pageCount" to intField(pageCount),
                    "fileSizeBytes" to intField(fileSizeBytes),
                    "chunkCount" to intField(chunkCount),
                    "sha256Checksum" to strField(sha256Checksum),
                    "published" to boolField(published),
                    "uploadedBy" to strField(uploadedBy)
                )
                linkedMapOf<String, Any>(
                    "update" to linkedMapOf(
                        "name" to documentName,
                        "fields" to fields
                    ),
                    "updateTransforms" to listOf(
                        linkedMapOf("fieldPath" to "createdAt", "setToServerValue" to "REQUEST_TIME"),
                        linkedMapOf("fieldPath" to "updatedAt", "setToServerValue" to "REQUEST_TIME")
                    )
                )
            } else {
                val fields = linkedMapOf<String, Any>(
                    "category" to strField(category),
                    "storagePath" to strField(storagePath),
                    "title" to strField(title),
                    "description" to strField(description),
                    "priceInr" to intField(priceInr),
                    "materialType" to strField(materialType),
                    "isFree" to boolField(isFree),
                    "examYear" to strField(examYear),
                    "pageCount" to intField(pageCount),
                    "fileSizeBytes" to intField(fileSizeBytes),
                    "chunkCount" to intField(chunkCount),
                    "sha256Checksum" to strField(sha256Checksum),
                    "published" to boolField(published),
                    "uploadedBy" to strField(uploadedBy)
                )
                linkedMapOf<String, Any>(
                    "update" to linkedMapOf(
                        "name" to documentName,
                        "fields" to fields
                    ),
                    "updateMask" to linkedMapOf(
                        "fieldPaths" to fields.keys.toList()
                    ),
                    "currentDocument" to linkedMapOf("exists" to true),
                    "updateTransforms" to listOf(
                        linkedMapOf("fieldPath" to "updatedAt", "setToServerValue" to "REQUEST_TIME")
                    )
                )
            }
            return mapAdapter.toJson(mapOf("writes" to listOf(write)))
        }
    }
}
