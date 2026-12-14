package com.example.data

import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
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

    private val r2HttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val registrationHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val pdfMediaType = "application/pdf".toMediaType()

    val isConfigured: Boolean
        get() = PROJECT_ID_REGEX.matches(projectId.trim()) &&
            DATABASE_ID_REGEX.matches(databaseId.trim())

    private fun documentsBaseUrl(): String =
        "https://firestore.googleapis.com/v1/projects/${projectId.trim()}/databases/${databaseId.trim()}/documents"

    private fun commitUrl(): String = "${documentsBaseUrl()}:commit"

    private fun fullDocumentName(relativePath: String): String =
        "projects/${projectId.trim()}/databases/${databaseId.trim()}/documents/$relativePath"

    /**
     * Uploads the raw PDF binary directly to Cloudflare R2 (10 GB Free) via the authenticated
     * EduSangam Cloudflare Worker (`POST /api/pdfs/upload`), consuming ZERO Firestore write units
     * for the PDF file itself, and then commits only the tiny (~0.8 KB) `study_materials` metadata doc.
     */
    suspend fun uploadStudyMaterialToR2(
        workerBaseUrl: String,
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
        category: String = "",
        onProgress: (uploadedSteps: Int, totalSteps: Int, statusText: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Firestore metadata configuration is incomplete (missing project or database ID).")
            )
        }
        val cleanWorkerUrl = workerBaseUrl.trim().trimEnd('/')
        if (!cleanWorkerUrl.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalStateException("Cloudflare R2 backend URL must use HTTPS.")
            )
        }
        if (!DOC_ID_REGEX.matches(materialId)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid material identifier."))
        }
        val sourceFile = pdfBundle.previewFile
        if (!sourceFile.exists() || sourceFile.length() < 8L) {
            return@withContext Result.failure(
                IllegalStateException("Selected PDF file is no longer available in cache. Please select the PDF again.")
            )
        }
        if (sourceFile.length() > MAX_R2_PDF_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("PDF exceeds the 25 MB maximum upload limit.")
            )
        }

        var uploadedToR2 = false
        try {
            var idToken = fetchFreshIdToken(forceRefresh = false)
            onProgress(2, 100, "Connecting to Cloudflare R2 vault…")

            // Step 1: Stream raw PDF binary directly to Cloudflare R2 via Worker
            val (r2StoragePath, refreshedToken) = uploadRawPdfToR2WithRetry(
                cleanWorkerUrl = cleanWorkerUrl,
                materialId = materialId,
                pdfFile = sourceFile,
                initialToken = idToken,
                onPercent = { pct ->
                    val scaled = (5 + (pct * 85) / 100).coerceIn(5, 90)
                    onProgress(scaled, 100, "Uploading PDF to Cloudflare R2… $pct%")
                }
            )
            idToken = refreshedToken
            uploadedToR2 = true

            // Step 2: Commit ONLY the tiny ~0.8 KB study_materials metadata doc (1 Firestore write unit!)
            currentCoroutineContext().ensureActive()
            onProgress(93, 100, "Publishing study material metadata…")

            val normalizedType = if (materialType.equals("PYQ", ignoreCase = true)) "PYQ" else "NOTES"
            val normalizedCategory = category.trim().uppercase().take(80).ifBlank { normalizedType }
            val effectiveFree = isFree || priceInr <= 0L
            val effectivePrice = if (effectiveFree) 0L else priceInr.coerceIn(1L, 100000L)
            val cleanExamYear = examYear.trim().take(40)
            val generatedProductId = "PROD_${materialId.uppercase().take(24)}"

            val metadataPayload = buildStudyMaterialCommitBody(
                documentName = fullDocumentName("study_materials/$materialId"),
                isReplacingExisting = isReplacingExisting,
                universityId = universityId,
                programmeId = programmeId,
                academicYearId = academicYearId,
                semesterId = semesterId,
                subjectId = subjectId,
                productId = generatedProductId,
                category = normalizedCategory,
                storagePath = r2StoragePath,
                title = title.trim().take(200),
                description = description.trim().take(1000),
                priceInr = effectivePrice,
                materialType = normalizedType,
                isFree = effectiveFree,
                examYear = cleanExamYear,
                pageCount = pdfBundle.pageCount.toLong().coerceAtLeast(1L),
                fileSizeBytes = pdfBundle.fileSizeBytes.coerceAtLeast(1L),
                chunkCount = 1L,
                sha256Checksum = pdfBundle.sha256Checksum,
                published = published,
                uploadedBy = adminUid
            )

            idToken = executeCommitWithRetry(
                jsonBody = metadataPayload,
                initialToken = idToken,
                stepLabel = "material metadata"
            )

            // Step 3: If replacing a legacy Firestore-chunked PDF with R2, best-effort prune old chunks
            if (isReplacingExisting) {
                runCatching {
                    pruneSurplusChunksBestEffort(
                        materialId = materialId,
                        keepCount = 0,
                        idToken = idToken
                    )
                }
            }

            onProgress(100, 100, "Upload complete!")
            Result.success(materialId)
        } catch (e: CancellationException) {
            if (!isReplacingExisting && uploadedToR2) {
                runCatching { deletePdfFromR2BestEffort(cleanWorkerUrl, materialId) }
            }
            throw e
        } catch (e: Exception) {
            if (!isReplacingExisting && uploadedToR2) {
                runCatching { deletePdfFromR2BestEffort(cleanWorkerUrl, materialId) }
            }
            Result.failure(e)
        }
    }

    /**
     * Streams a Free Study Material Library PDF binary directly to Cloudflare R2 (`env.PDF_BUCKET`)
     * via the existing Admin-authenticated Worker endpoint (`POST /api/pdfs/upload?materialId=...`).
     * Metadata is persisted separately to `free_library_materials/{materialId}` by FreeLibraryRepository
     * (never touches `study_materials` or `purchases`).
     */
    suspend fun uploadFreeLibraryPdfBinaryToR2(
        workerBaseUrl: String,
        materialId: String,
        pdfFile: File,
        onProgress: (completed: Int, total: Int, status: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanWorkerUrl = workerBaseUrl.trim().trimEnd('/')
        if (!cleanWorkerUrl.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalStateException("Cloudflare R2 backend URL is not configured.")
            )
        }
        if (!DOC_ID_REGEX.matches(materialId)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid material identifier."))
        }
        if (!pdfFile.exists() || pdfFile.length() <= 0L) {
            return@withContext Result.failure(IllegalStateException("Selected PDF file is unavailable."))
        }
        try {
            onProgress(5, 100, "Authorizing secure R2 upload…")
            val idToken = fetchFreshIdToken(forceRefresh = false)
            val (r2StoragePath, _) = uploadRawPdfToR2WithRetry(
                cleanWorkerUrl = cleanWorkerUrl,
                materialId = materialId,
                pdfFile = pdfFile,
                initialToken = idToken,
                onPercent = { pct ->
                    val scaled = (5 + (pct * 85) / 100).coerceIn(5, 90)
                    onProgress(scaled, 100, "Uploading Free Library PDF to R2… $pct%")
                }
            )
            Result.success(r2StoragePath)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads an authorized PDF binary directly from Cloudflare R2 via the Worker's zero-trust
     * entitlement endpoint (`GET /api/pdfs/download?materialId=...[&source=free_library]`) into an
     * app-private cache file.
     */
    suspend fun downloadAuthorizedPdfFromR2(
        workerBaseUrl: String,
        materialId: String,
        outputFile: File,
        source: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanWorkerUrl = workerBaseUrl.trim().trimEnd('/')
        if (!cleanWorkerUrl.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalStateException("Cloudflare R2 backend URL is not configured.")
            )
        }
        if (!DOC_ID_REGEX.matches(materialId)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid material identifier."))
        }

        val encodedId = URLEncoder.encode(materialId, "UTF-8")
        val cleanSource = source?.trim()?.takeIf { it.isNotEmpty() }
        val downloadUrl = if (cleanSource != null) {
            "$cleanWorkerUrl/api/pdfs/download?materialId=$encodedId&source=${URLEncoder.encode(cleanSource, "UTF-8")}"
        } else {
            "$cleanWorkerUrl/api/pdfs/download?materialId=$encodedId"
        }

        try {
            var currentToken = fetchFreshIdToken(forceRefresh = false)
            var refreshedAuthOnce = false
            var lastError: Exception? = null

            for (attempt in 1..MAX_ATTEMPTS_PER_STEP) {
                currentCoroutineContext().ensureActive()
                try {
                    val request = Request.Builder()
                        .url(downloadUrl)
                        .header("Authorization", "Bearer $currentToken")
                        .header("Accept", "application/pdf, application/json")
                        .get()
                        .build()

                    r2HttpClient.newCall(request).execute().use { response ->
                        val code = response.code
                        if (response.isSuccessful) {
                            val body = response.body
                                ?: throw IOException("Empty PDF response from secure vault.")
                            val header = ByteArray(4)
                            var headerFilled = 0
                            var totalBytes = 0L

                            body.byteStream().use { input ->
                                FileOutputStream(outputFile).use { output ->
                                    val buf = ByteArray(16 * 1024)
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = input.read(buf)
                                        if (read <= 0) break
                                        if (headerFilled < 4) {
                                            val toCopy = minOf(4 - headerFilled, read)
                                            System.arraycopy(buf, 0, header, headerFilled, toCopy)
                                            headerFilled += toCopy
                                        }
                                        totalBytes += read
                                        if (totalBytes > MAX_R2_PDF_BYTES + 1024 * 1024) {
                                            throw IOException("Downloaded PDF exceeded allowed size limit.")
                                        }
                                        output.write(buf, 0, read)
                                    }
                                }
                            }

                            if (totalBytes < 8L ||
                                headerFilled < 4 ||
                                header[0] != '%'.code.toByte() ||
                                header[1] != 'P'.code.toByte() ||
                                header[2] != 'D'.code.toByte() ||
                                header[3] != 'F'.code.toByte()
                            ) {
                                runCatching { outputFile.delete() }
                                throw IOException("Corrupted or invalid PDF received from secure vault.")
                            }

                            return@withContext Result.success(outputFile)
                        }

                        val rawError = response.body?.string().orEmpty()
                        if (code == 401 && !refreshedAuthOnce) {
                            refreshedAuthOnce = true
                            currentToken = fetchFreshIdToken(forceRefresh = true)
                            return@use
                        }

                        val parsed = parseWorkerErrorMessage(code, rawError)
                        if (code in 400..499 && code != 408 && code != 429) {
                            throw IllegalStateException(parsed)
                        }
                        if (code == 503 && rawError.contains("R2_NOT_CONFIGURED", ignoreCase = true)) {
                            throw IllegalStateException(parsed)
                        }
                        lastError = IOException(parsed)
                    }
                } catch (e: CancellationException) {
                    runCatching { outputFile.delete() }
                    throw e
                } catch (e: IllegalStateException) {
                    runCatching { outputFile.delete() }
                    return@withContext Result.failure(e)
                } catch (e: SocketTimeoutException) {
                    runCatching { outputFile.delete() }
                    lastError = IOException("Network timed out while opening PDF. Please check your internet and retry.", e)
                } catch (e: IOException) {
                    runCatching { outputFile.delete() }
                    lastError = e
                }

                if (attempt < MAX_ATTEMPTS_PER_STEP) {
                    delay(attempt * 1_200L)
                }
            }

            Result.failure(lastError ?: IOException("Unable to load PDF from secure vault. Please retry."))
        } catch (e: CancellationException) {
            runCatching { outputFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { outputFile.delete() }
            Result.failure(e)
        }
    }

    /**
     * Best-effort admin deletion of a PDF object from Cloudflare R2 (`DELETE /api/pdfs/delete`).
     */
    suspend fun deletePdfFromR2BestEffort(workerBaseUrl: String, materialId: String) = withContext(Dispatchers.IO) {
        val cleanWorkerUrl = workerBaseUrl.trim().trimEnd('/')
        if (!cleanWorkerUrl.startsWith("https://") || !DOC_ID_REGEX.matches(materialId)) return@withContext
        runCatching {
            val token = auth.currentUser?.getIdToken(false)?.await()?.token?.trim().orEmpty()
            if (token.length < 20) return@runCatching
            val encodedId = URLEncoder.encode(materialId, "UTF-8")
            val request = Request.Builder()
                .url("$cleanWorkerUrl/api/pdfs/delete?materialId=$encodedId")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            r2HttpClient.newCall(request).execute().close()
        }
    }

    private suspend fun uploadRawPdfToR2WithRetry(
        cleanWorkerUrl: String,
        materialId: String,
        pdfFile: File,
        initialToken: String,
        onPercent: (Int) -> Unit
    ): Pair<String, String> {
        val encodedId = URLEncoder.encode(materialId, "UTF-8")
        val uploadUrl = "$cleanWorkerUrl/api/pdfs/upload?materialId=$encodedId"
        var currentToken = initialToken
        var refreshedAuthOnce = false
        var lastError: Exception? = null
        val ctx = currentCoroutineContext()

        for (attempt in 1..MAX_ATTEMPTS_PER_STEP) {
            ctx.ensureActive()
            try {
                val fileLength = pdfFile.length()
                val streamingBody = object : RequestBody() {
                    override fun contentType(): MediaType = pdfMediaType
                    override fun contentLength(): Long = fileLength
                    override fun writeTo(sink: BufferedSink) {
                        var uploaded = 0L
                        var lastReportedPct = -1
                        FileInputStream(pdfFile).use { input ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                if (!ctx.isActive) {
                                    throw IOException("Upload cancelled by admin.")
                                }
                                val read = input.read(buf)
                                if (read <= 0) break
                                sink.write(buf, 0, read)
                                uploaded += read
                                val pct = if (fileLength > 0L) ((uploaded * 100L) / fileLength).toInt().coerceIn(0, 100) else 100
                                if (pct != lastReportedPct && (pct == 100 || pct - lastReportedPct >= 3)) {
                                    lastReportedPct = pct
                                    onPercent(pct)
                                }
                            }
                        }
                    }
                }

                val request = Request.Builder()
                    .url(uploadUrl)
                    .header("Authorization", "Bearer $currentToken")
                    .header("Accept", "application/json")
                    .post(streamingBody)
                    .build()

                r2HttpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    val bodyText = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val parsed = runCatching { mapAdapter.fromJson(bodyText) }.getOrNull()
                        val returnedPath = (parsed?.get("storagePath") as? String)?.trim().orEmpty()
                        val resolvedPath = if (isR2StoragePath(returnedPath)) {
                            returnedPath
                        } else {
                            "r2://edusangam-pdfs/pdfs/$materialId.pdf"
                        }
                        return resolvedPath to currentToken
                    }

                    if (code == 401 && !refreshedAuthOnce) {
                        refreshedAuthOnce = true
                        currentToken = fetchFreshIdToken(forceRefresh = true)
                        return@use
                    }

                    val parsedError = parseWorkerErrorMessage(code, bodyText)
                    if (code in 400..499 && code != 408 && code != 429) {
                        throw IllegalStateException("Cloudflare R2 upload rejected: $parsedError")
                    }
                    if (code == 503 && bodyText.contains("R2_NOT_CONFIGURED", ignoreCase = true)) {
                        throw IllegalStateException(parsedError)
                    }
                    lastError = IOException("Cloudflare R2 upload failed ($parsedError)")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: SocketTimeoutException) {
                lastError = IOException("Network timed out while uploading PDF to Cloudflare R2. Please retry.", e)
            } catch (e: IOException) {
                if (!ctx.isActive) throw CancellationException("PDF upload cancelled.")
                lastError = IOException("Network interrupted while uploading PDF to Cloudflare R2: ${e.message.orEmpty()}", e)
            } catch (e: Exception) {
                lastError = e
            }

            if (attempt < MAX_ATTEMPTS_PER_STEP) {
                delay(attempt * 1_500L)
            }
        }

        throw lastError ?: IOException("Failed to upload PDF to Cloudflare R2 after $MAX_ATTEMPTS_PER_STEP attempts.")
    }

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

    enum class UserProfileCommitResult {
        CREATED,
        ALREADY_EXISTS
    }

    /**
     * Creates a new student's `users/{uid}` profile via Firestore REST API (`documents:commit`)
     * with a strict bounded HTTP timeout so registration NEVER hangs indefinitely on Firestore SDK
     * offline write-queue retries (e.g. during transient mobile networks or HTTP 429 quota limits).
     */
    suspend fun createUserProfileViaRest(
        uid: String,
        email: String,
        fullName: String,
        phone: String,
        programmePref: String,
        role: String,
        registeredDeviceId: String,
        registeredDeviceName: String,
        activeSessionId: String
    ): Result<UserProfileCommitResult> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Database configuration is incomplete. Please restart the app.")
            )
        }
        if (!DOC_ID_REGEX.matches(uid)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid user account identifier."))
        }

        val jsonBody = buildUserProfileCreateCommitBody(
            documentName = fullDocumentName("users/$uid"),
            uid = uid,
            email = email,
            fullName = fullName,
            phone = phone,
            programmePref = programmePref,
            role = role,
            registeredDeviceId = registeredDeviceId,
            registeredDeviceName = registeredDeviceName,
            activeSessionId = activeSessionId
        )

        try {
            var currentToken = fetchFreshIdToken(forceRefresh = false)
            var refreshedAuthOnce = false
            var lastError: Exception? = null

            for (attempt in 1..2) {
                currentCoroutineContext().ensureActive()
                try {
                    val request = Request.Builder()
                        .url(commitUrl())
                        .header("Authorization", "Bearer $currentToken")
                        .header("Accept", "application/json")
                        .post(jsonBody.toRequestBody(jsonMediaType))
                        .build()

                    registrationHttpClient.newCall(request).execute().use { response ->
                        val code = response.code
                        if (response.isSuccessful) {
                            return@withContext Result.success(UserProfileCommitResult.CREATED)
                        }

                        val rawBody = response.body?.string().orEmpty()
                        val parsed = runCatching { mapAdapter.fromJson(rawBody) }.getOrNull()
                        @Suppress("UNCHECKED_CAST")
                        val errorObj = parsed?.get("error") as? Map<String, Any?>
                        val status = (errorObj?.get("status") as? String).orEmpty()
                        val message = (errorObj?.get("message") as? String).orEmpty()

                        // Document already exists (e.g. previous attempt succeeded on server) -> caller can verify & proceed
                        if (code == 409 ||
                            status == "ALREADY_EXISTS" ||
                            (code == 400 && (status == "FAILED_PRECONDITION" || message.contains("already exists", ignoreCase = true)))
                        ) {
                            return@withContext Result.success(UserProfileCommitResult.ALREADY_EXISTS)
                        }

                        if (code == 401 && !refreshedAuthOnce) {
                            refreshedAuthOnce = true
                            currentToken = fetchFreshIdToken(forceRefresh = true)
                            return@use
                        }

                        if (code == 429 || status == "RESOURCE_EXHAUSTED") {
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Server database daily write quota is temporarily full. Registration will work automatically once the daily limit resets — please try again shortly."
                                )
                            )
                        }

                        if (code == 403 || status == "PERMISSION_DENIED") {
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Registration could not be authorized by server security rules. Please sign out and sign in with Google again."
                                )
                            )
                        }

                        if (code in 400..499 && code != 408) {
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Registration rejected (${message.ifBlank { "HTTP $code" }}). Please verify your details and retry."
                                )
                            )
                        }

                        lastError = IOException("Server temporarily busy (HTTP $code). Please tap Confirm again.")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SocketTimeoutException) {
                    lastError = IOException("Connection timed out while completing registration. Check your internet and tap Confirm again.", e)
                } catch (e: IOException) {
                    lastError = IOException("Network interrupted during registration. Please check your internet and retry.", e)
                }

                if (attempt < 2) {
                    delay(1_000L)
                }
            }

            Result.failure(lastError ?: IOException("Unable to reach EduSangam servers right now. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val MAX_ATTEMPTS_PER_STEP = 3
        private const val MAX_R2_PDF_BYTES = 25L * 1024L * 1024L
        private val PROJECT_ID_REGEX = Regex("^[a-z0-9][a-z0-9-]{3,62}$")
        private val DATABASE_ID_REGEX = Regex("^(\\(default\\)|[a-zA-Z0-9_-]{4,128})$")
        private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-:.]{1,160}$")

        private val moshi = Moshi.Builder().build()
        private val mapAdapter = moshi.adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )

        fun isR2StoragePath(storagePath: String?): Boolean =
            storagePath?.trim()?.startsWith("r2://", ignoreCase = true) == true

        internal fun parseWorkerErrorMessage(httpCode: Int, rawBody: String): String {
            val parsed = runCatching { mapAdapter.fromJson(rawBody) }.getOrNull()
            val code = (parsed?.get("code") as? String).orEmpty()
            val message = (parsed?.get("error") as? String).orEmpty()
            return when {
                code == "R2_NOT_CONFIGURED" ->
                    "Cloudflare R2 bucket 'edusangam-pdfs' is not connected yet. Create the R2 bucket in Cloudflare Dashboard and redeploy your Worker."
                code == "PURCHASE_REQUIRED" ->
                    "Access denied. Purchase verification is required to view this protected study material."
                code == "ADMIN_REQUIRED" ->
                    "Super Admin authorization required to upload or delete PDFs."
                code == "PDF_NOT_FOUND" || httpCode == 404 ->
                    "PDF file not found in Cloudflare R2 vault."
                code == "PAYLOAD_TOO_LARGE" || httpCode == 413 ->
                    "PDF exceeds the 25 MB upload limit."
                message.isNotBlank() ->
                    "$message (HTTP $httpCode)"
                else ->
                    "Vault server returned HTTP $httpCode"
            }
        }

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

        internal fun buildUserProfileCreateCommitBody(
            documentName: String,
            uid: String,
            email: String,
            fullName: String,
            phone: String,
            programmePref: String,
            role: String,
            registeredDeviceId: String,
            registeredDeviceName: String,
            activeSessionId: String
        ): String {
            val fields = linkedMapOf<String, Any>(
                "userId" to strField(uid),
                "email" to strField(email.take(200)),
                "fullName" to strField(fullName.trim().take(120)),
                "role" to strField(role),
                "accountStatus" to strField("active"),
                "registeredDeviceId" to strField(registeredDeviceId.take(128)),
                "registeredDeviceName" to strField(registeredDeviceName.take(120)),
                "activeSessionId" to strField(activeSessionId.take(128)),
                "activeDeviceId" to strField(registeredDeviceId.take(128)),
                "activeDeviceName" to strField(registeredDeviceName.take(120)),
                "sessionMode" to strField("single_active_session"),
                "deviceResetCount" to intField(0L)
            )
            val cleanPhone = phone.trim().take(30)
            if (cleanPhone.isNotBlank()) {
                fields["phone"] = strField(cleanPhone)
            }
            val cleanProgramme = programmePref.trim().take(60)
            if (cleanProgramme.isNotBlank()) {
                fields["programmePref"] = strField(cleanProgramme)
            }
            val write = linkedMapOf<String, Any>(
                "update" to linkedMapOf(
                    "name" to documentName,
                    "fields" to fields
                ),
                "currentDocument" to linkedMapOf("exists" to false),
                "updateTransforms" to listOf(
                    linkedMapOf("fieldPath" to "sessionStartedAt", "setToServerValue" to "REQUEST_TIME"),
                    linkedMapOf("fieldPath" to "createdAt", "setToServerValue" to "REQUEST_TIME"),
                    linkedMapOf("fieldPath" to "updatedAt", "setToServerValue" to "REQUEST_TIME"),
                    linkedMapOf("fieldPath" to "lastLoginAt", "setToServerValue" to "REQUEST_TIME")
                )
            )
            return mapAdapter.toJson(mapOf("writes" to listOf(write)))
        }
    }
}
