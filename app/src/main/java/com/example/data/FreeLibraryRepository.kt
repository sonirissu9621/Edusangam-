package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.EduSangamConstants
import com.example.model.FreeLibraryDefaults
import com.example.model.FreeLibraryMaterial
import com.example.model.FreeLibrarySemester
import com.example.model.FreeLibrarySubject
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

/**
 * Pure payload builders for Free Study Material Library Firestore documents.
 * Tested directly in unit tests to guarantee 1:1 parity with `firestore.rules`
 * (`hasAll` / `hasOnly` / field types / zero shadow keys / zero `"id"` key).
 */
object FreeLibraryPayloadBuilder {

    fun buildSemesterCreatePayload(
        name: String,
        semesterNumber: Long,
        sortOrder: Long,
        enabled: Boolean,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "name" to name.trim().take(80),
        "semesterNumber" to semesterNumber.coerceIn(1L, 20L),
        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
        "enabled" to enabled,
        "createdAt" to timestampValue,
        "updatedAt" to timestampValue
    )

    fun buildSemesterUpdatePayload(
        name: String,
        semesterNumber: Long,
        sortOrder: Long,
        enabled: Boolean,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "name" to name.trim().take(80),
        "semesterNumber" to semesterNumber.coerceIn(1L, 20L),
        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
        "enabled" to enabled,
        "updatedAt" to timestampValue
    )

    fun buildSubjectCreatePayload(
        name: String,
        subtitle: String,
        description: String,
        medium: String,
        sortOrder: Long,
        enabled: Boolean,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> {
        val map = linkedMapOf<String, Any>(
            "name" to name.trim().take(120),
            "subtitle" to subtitle.trim().ifBlank { FreeLibraryDefaults.DEFAULT_SUBJECT_SUBTITLE }.take(160),
            "medium" to medium.trim().ifBlank { FreeLibraryDefaults.DEFAULT_MEDIUM }.take(60),
            "sortOrder" to sortOrder.coerceIn(0L, 1000L),
            "enabled" to enabled,
            "createdAt" to timestampValue,
            "updatedAt" to timestampValue
        )
        val cleanDesc = description.trim().take(600)
        if (cleanDesc.isNotEmpty()) {
            map["description"] = cleanDesc
        }
        return map
    }

    fun buildSubjectUpdatePayload(
        name: String,
        subtitle: String,
        description: String,
        medium: String,
        sortOrder: Long,
        enabled: Boolean,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "name" to name.trim().take(120),
        "subtitle" to subtitle.trim().ifBlank { FreeLibraryDefaults.DEFAULT_SUBJECT_SUBTITLE }.take(160),
        "description" to description.trim().take(600),
        "medium" to medium.trim().ifBlank { FreeLibraryDefaults.DEFAULT_MEDIUM }.take(60),
        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
        "enabled" to enabled,
        "updatedAt" to timestampValue
    )

    fun buildMaterialCreatePayload(
        subjectId: String,
        semesterId: String,
        subjectName: String,
        semesterName: String,
        title: String,
        description: String,
        storagePath: String,
        fileSizeBytes: Long,
        pageCount: Long,
        sha256Checksum: String,
        enabled: Boolean,
        uploadedBy: String,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> {
        val map = linkedMapOf<String, Any>(
            "subjectId" to subjectId.trim(),
            "semesterId" to semesterId.trim(),
            "subjectName" to subjectName.trim().take(120),
            "semesterName" to semesterName.trim().take(80),
            "title" to title.trim().take(200),
            "storagePath" to storagePath.trim().take(300),
            "fileSizeBytes" to fileSizeBytes.coerceIn(1L, 52428800L),
            "pageCount" to pageCount.coerceIn(1L, 5000L),
            "sha256Checksum" to sha256Checksum.trim().take(128),
            "enabled" to enabled,
            "uploadedBy" to uploadedBy.trim().take(128),
            "createdAt" to timestampValue,
            "updatedAt" to timestampValue
        )
        val cleanDesc = description.trim().take(1000)
        if (cleanDesc.isNotEmpty()) {
            map["description"] = cleanDesc
        }
        return map
    }

    fun buildMaterialMetadataUpdatePayload(
        subjectId: String,
        semesterId: String,
        subjectName: String,
        semesterName: String,
        title: String,
        description: String,
        enabled: Boolean,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "subjectId" to subjectId.trim(),
        "semesterId" to semesterId.trim(),
        "subjectName" to subjectName.trim().take(120),
        "semesterName" to semesterName.trim().take(80),
        "title" to title.trim().take(200),
        "description" to description.trim().take(1000),
        "enabled" to enabled,
        "updatedAt" to timestampValue
    )

    fun buildMaterialReplaceUpdatePayload(
        subjectId: String,
        semesterId: String,
        subjectName: String,
        semesterName: String,
        title: String,
        description: String,
        storagePath: String,
        fileSizeBytes: Long,
        pageCount: Long,
        sha256Checksum: String,
        enabled: Boolean,
        uploadedBy: String,
        timestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> = mapOf(
        "subjectId" to subjectId.trim(),
        "semesterId" to semesterId.trim(),
        "subjectName" to subjectName.trim().take(120),
        "semesterName" to semesterName.trim().take(80),
        "title" to title.trim().take(200),
        "description" to description.trim().take(1000),
        "storagePath" to storagePath.trim().take(300),
        "fileSizeBytes" to fileSizeBytes.coerceIn(1L, 52428800L),
        "pageCount" to pageCount.coerceIn(1L, 5000L),
        "sha256Checksum" to sha256Checksum.trim().take(128),
        "enabled" to enabled,
        "uploadedBy" to uploadedBy.trim().take(128),
        "updatedAt" to timestampValue
    )
}

/**
 * Repository for the BA-only Free Study Material Library.
 * - Uses dedicated Firestore collections (`free_library_semesters`, `free_library_subjects`, `free_library_materials`).
 * - Streams PDF binaries to/from Cloudflare R2 via the existing Worker (`POST /api/pdfs/upload`,
 *   `GET /api/pdfs/download?materialId=...&source=free_library`, `DELETE /api/pdfs/delete`).
 * - NEVER reads or writes `study_materials`, `transactions`, or `/users/{uid}/purchases`.
 */
class FreeLibraryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val databaseId: String = "",
    private val pdfRestUploaderOverride: PdfVaultRestUploader? = null
) {
    private val safeIdRegex = Regex("[^a-zA-Z0-9_\\-:.]")

    private val pdfRestUploader: PdfVaultRestUploader? by lazy {
        pdfRestUploaderOverride ?: run {
            val projectId = runCatching { db.app.options.projectId.orEmpty().trim() }.getOrDefault("")
            val resolvedDbId = databaseId.trim()
            if (projectId.isNotBlank() && resolvedDbId.isNotBlank()) {
                PdfVaultRestUploader(auth = auth, projectId = projectId, databaseId = resolvedDbId)
            } else {
                null
            }
        }
    }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().replace(safeIdRegex, "_").take(140)
        return cleaned.ifBlank { "fl_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
    }

    private suspend fun resolveEffectivePdfWorkerUrl(): String {
        return try {
            val doc = db.collection("app_config").document(EduSangamConstants.PAYMENT_CONFIG_DOC_ID)
                .get().await()
            val configured = doc.getString("paymentWorkerBaseUrl")?.trim().orEmpty()
                .ifBlank { doc.getString("cloudFunctionsBaseUrl")?.trim().orEmpty() }
            if (configured.startsWith("https://")) {
                configured.trimEnd('/')
            } else {
                EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL
        }
    }

    private fun <T> Flow<T>.logAndRethrow(path: String, uid: String): Flow<T> = catch { error ->
        if (error is CancellationException) throw error
        Log.e(
            "FreeLibraryRepo",
            "Firestore stream failed at $path for uid=$uid: ${error.message}",
            error
        )
        throw error
    }

    // -------------------------------------------------------------------------
    // REAL-TIME OBSERVERS (STRICTLY ALIGNED WITH firestore.rules)
    // -------------------------------------------------------------------------

    fun observeSemesters(forAdmin: Boolean): Flow<List<FreeLibrarySemester>> = flow {
        val uid = requireUid()
        val query = if (forAdmin) {
            db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS)
        } else {
            db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS).whereEqualTo("enabled", true)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(FreeLibrarySemester::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy<FreeLibrarySemester> { it.sortOrder }.thenBy { it.semesterNumber }.thenBy { it.name })
                }
                .logAndRethrow(FreeLibraryDefaults.COLLECTION_SEMESTERS, uid)
        )
    }

    fun observeSubjects(forAdmin: Boolean): Flow<List<FreeLibrarySubject>> = flow {
        val uid = requireUid()
        val query = if (forAdmin) {
            db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS)
        } else {
            db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS).whereEqualTo("enabled", true)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(FreeLibrarySubject::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy<FreeLibrarySubject> { it.sortOrder }.thenBy { it.name })
                }
                .logAndRethrow(FreeLibraryDefaults.COLLECTION_SUBJECTS, uid)
        )
    }

    fun observeMaterials(forAdmin: Boolean): Flow<List<FreeLibraryMaterial>> = flow {
        val uid = requireUid()
        val query = if (forAdmin) {
            db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS)
        } else {
            db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS).whereEqualTo("enabled", true)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(FreeLibraryMaterial::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(FreeLibraryDefaults.COLLECTION_MATERIALS, uid)
        )
    }

    // -------------------------------------------------------------------------
    // STUDENT & ADMIN FREE PDF READER DOWNLOAD (ZERO PURCHASE CHECK!)
    // -------------------------------------------------------------------------

    suspend fun fetchFreeLibraryPdfFile(
        context: Context,
        material: FreeLibraryMaterial,
        onStatus: (String) -> Unit = {}
    ): Result<File> {
        return try {
            requireUid()
            val uploader = pdfRestUploader
                ?: return Result.failure(IllegalStateException("PDF vault client is unavailable."))
            if (!PdfVaultRestUploader.isR2StoragePath(material.storagePath)) {
                return Result.failure(
                    IllegalStateException("This free study material is missing a valid Cloudflare R2 PDF file.")
                )
            }
            onStatus("Loading free study material into secure in-app reader…")
            val outFile = PdfVaultManager.createSecureReaderOutputFile(context, material.id)
            uploader.downloadAuthorizedPdfFromR2(
                workerBaseUrl = resolveEffectivePdfWorkerUrl(),
                materialId = material.id,
                outputFile = outFile,
                source = "free_library"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // ADMIN MANAGEMENT — ONE-CLICK SEED, SEMESTERS, SUBJECTS, MATERIALS
    // -------------------------------------------------------------------------

    /**
     * Idempotently seeds BA Semesters 1–6 and the 9 initial BA subjects
     * without overwriting any existing customizations.
     */
    suspend fun seedDefaultBaLibrary(): Result<Int> {
        return try {
            requireUid()
            val existingSemIds = db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS)
                .get().await().documents.map { it.id }.toSet()
            val existingSubjIds = db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS)
                .get().await().documents.map { it.id }.toSet()

            val batch = db.batch()
            var createdCount = 0

            FreeLibraryDefaults.INITIAL_SEMESTERS.forEach { sem ->
                if (sem.id !in existingSemIds) {
                    val ref = db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS).document(sem.id)
                    batch.set(
                        ref,
                        FreeLibraryPayloadBuilder.buildSemesterCreatePayload(
                            name = sem.name,
                            semesterNumber = sem.semesterNumber,
                            sortOrder = sem.sortOrder,
                            enabled = true
                        )
                    )
                    createdCount++
                }
            }

            FreeLibraryDefaults.INITIAL_SUBJECTS.forEach { subj ->
                if (subj.id !in existingSubjIds) {
                    val ref = db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS).document(subj.id)
                    batch.set(
                        ref,
                        FreeLibraryPayloadBuilder.buildSubjectCreatePayload(
                            name = subj.name,
                            subtitle = subj.subtitle,
                            description = subj.description,
                            medium = subj.medium,
                            sortOrder = subj.sortOrder,
                            enabled = true
                        )
                    )
                    createdCount++
                }
            }

            if (createdCount > 0) {
                batch.commit().await()
            }
            Result.success(createdCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to seed BA Free Library defaults"))
        }
    }

    suspend fun saveSemester(
        existingId: String?,
        name: String,
        semesterNumber: Long,
        sortOrder: Long,
        enabled: Boolean
    ): Result<String> {
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Semester name must be at least 2 characters."))
        }
        return try {
            requireUid()
            val docId = existingId?.takeIf { it.isNotBlank() }?.let(::sanitizeId)
                ?: sanitizeId("fl_sem_${semesterNumber}_${UUID.randomUUID().toString().take(6)}")
            val ref = db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS).document(docId)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    FreeLibraryPayloadBuilder.buildSemesterCreatePayload(
                        name = cleanName,
                        semesterNumber = semesterNumber,
                        sortOrder = sortOrder,
                        enabled = enabled
                    )
                ).await()
            } else {
                ref.set(
                    FreeLibraryPayloadBuilder.buildSemesterUpdatePayload(
                        name = cleanName,
                        semesterNumber = semesterNumber,
                        sortOrder = sortOrder,
                        enabled = enabled
                    ),
                    SetOptions.merge()
                ).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to save semester"))
        }
    }

    suspend fun toggleSemesterEnabled(semester: FreeLibrarySemester, enabled: Boolean): Result<Unit> {
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS)
                .document(sanitizeId(semester.id))
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to update semester visibility"))
        }
    }

    suspend fun deleteSemester(semesterId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_SEMESTERS)
                .document(sanitizeId(semesterId))
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to delete semester"))
        }
    }

    suspend fun saveSubject(
        existingId: String?,
        name: String,
        subtitle: String,
        description: String,
        medium: String,
        sortOrder: Long,
        enabled: Boolean
    ): Result<String> {
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Subject name must be at least 2 characters."))
        }
        return try {
            requireUid()
            val slug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)
            val docId = existingId?.takeIf { it.isNotBlank() }?.let(::sanitizeId)
                ?: sanitizeId("fl_subj_${slug}_${UUID.randomUUID().toString().take(6)}")
            val ref = db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS).document(docId)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    FreeLibraryPayloadBuilder.buildSubjectCreatePayload(
                        name = cleanName,
                        subtitle = subtitle,
                        description = description,
                        medium = medium,
                        sortOrder = sortOrder,
                        enabled = enabled
                    )
                ).await()
            } else {
                ref.set(
                    FreeLibraryPayloadBuilder.buildSubjectUpdatePayload(
                        name = cleanName,
                        subtitle = subtitle,
                        description = description,
                        medium = medium,
                        sortOrder = sortOrder,
                        enabled = enabled
                    ),
                    SetOptions.merge()
                ).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to save subject"))
        }
    }

    suspend fun toggleSubjectEnabled(subject: FreeLibrarySubject, enabled: Boolean): Result<Unit> {
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS)
                .document(sanitizeId(subject.id))
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to update subject visibility"))
        }
    }

    suspend fun deleteSubject(subjectId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_SUBJECTS)
                .document(sanitizeId(subjectId))
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to delete subject"))
        }
    }

    /**
     * Uploads a new Free Study Material PDF or replaces an existing PDF binary in Cloudflare R2,
     * then commits metadata strictly to `free_library_materials/{materialId}`.
     */
    suspend fun uploadOrReplaceMaterial(
        existingMaterialId: String?,
        subject: FreeLibrarySubject,
        semester: FreeLibrarySemester,
        title: String,
        description: String,
        enabled: Boolean,
        pdfBundle: ValidatedPdfBundle,
        onProgress: (completed: Int, total: Int, status: String) -> Unit
    ): Result<String> {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2) {
            return Result.failure(IllegalArgumentException("Material title must be at least 2 characters."))
        }
        val sourceFile = pdfBundle.previewFile
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Selected PDF file is unavailable. Please select it again."))
        }
        val uploader = pdfRestUploader
            ?: return Result.failure(IllegalStateException("Cloudflare R2 uploader is unavailable."))

        val isReplacing = !existingMaterialId.isNullOrBlank()
        val materialId = existingMaterialId?.takeIf { it.isNotBlank() }?.let(::sanitizeId)
            ?: sanitizeId("fl_mat_${UUID.randomUUID().toString().replace("-", "").take(16)}")

        val workerUrl = resolveEffectivePdfWorkerUrl()
        var uploadedBinary = false

        return try {
            val adminUid = requireUid()
            val uploadResult = uploader.uploadFreeLibraryPdfBinaryToR2(
                workerBaseUrl = workerUrl,
                materialId = materialId,
                pdfFile = sourceFile,
                onProgress = onProgress
            )
            val r2StoragePath = uploadResult.getOrElse { err ->
                return Result.failure(err)
            }
            uploadedBinary = true

            onProgress(94, 100, "Saving Free Library study material metadata…")
            val ref = db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS).document(materialId)
            if (isReplacing) {
                ref.set(
                    FreeLibraryPayloadBuilder.buildMaterialReplaceUpdatePayload(
                        subjectId = subject.id,
                        semesterId = semester.id,
                        subjectName = subject.name,
                        semesterName = semester.name,
                        title = cleanTitle,
                        description = description,
                        storagePath = r2StoragePath,
                        fileSizeBytes = pdfBundle.fileSizeBytes,
                        pageCount = pdfBundle.pageCount.toLong(),
                        sha256Checksum = pdfBundle.sha256Checksum,
                        enabled = enabled,
                        uploadedBy = adminUid
                    ),
                    SetOptions.merge()
                ).await()
            } else {
                ref.set(
                    FreeLibraryPayloadBuilder.buildMaterialCreatePayload(
                        subjectId = subject.id,
                        semesterId = semester.id,
                        subjectName = subject.name,
                        semesterName = semester.name,
                        title = cleanTitle,
                        description = description,
                        storagePath = r2StoragePath,
                        fileSizeBytes = pdfBundle.fileSizeBytes,
                        pageCount = pdfBundle.pageCount.toLong(),
                        sha256Checksum = pdfBundle.sha256Checksum,
                        enabled = enabled,
                        uploadedBy = adminUid
                    )
                ).await()
            }

            onProgress(100, 100, "Free study material published!")
            Result.success(materialId)
        } catch (e: CancellationException) {
            if (!isReplacing && uploadedBinary) {
                runCatching { uploader.deletePdfFromR2BestEffort(workerUrl, materialId) }
            }
            throw e
        } catch (e: Exception) {
            if (!isReplacing && uploadedBinary) {
                runCatching { uploader.deletePdfFromR2BestEffort(workerUrl, materialId) }
            }
            Result.failure(friendlyError(e, "Failed to upload Free Library PDF"))
        } finally {
            runCatching { sourceFile.delete() }
            Unit
        }
    }

    suspend fun updateMaterialMetadata(
        materialId: String,
        subject: FreeLibrarySubject,
        semester: FreeLibrarySemester,
        title: String,
        description: String,
        enabled: Boolean
    ): Result<Unit> {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2) {
            return Result.failure(IllegalArgumentException("Material title must be at least 2 characters."))
        }
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS)
                .document(sanitizeId(materialId))
                .set(
                    FreeLibraryPayloadBuilder.buildMaterialMetadataUpdatePayload(
                        subjectId = subject.id,
                        semesterId = semester.id,
                        subjectName = subject.name,
                        semesterName = semester.name,
                        title = cleanTitle,
                        description = description,
                        enabled = enabled
                    ),
                    SetOptions.merge()
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to update material details"))
        }
    }

    suspend fun toggleMaterialEnabled(material: FreeLibraryMaterial, enabled: Boolean): Result<Unit> {
        return try {
            requireUid()
            db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS)
                .document(sanitizeId(material.id))
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to update material status"))
        }
    }

    suspend fun deleteMaterial(material: FreeLibraryMaterial): Result<Unit> {
        return try {
            requireUid()
            val cleanId = sanitizeId(material.id)
            db.collection(FreeLibraryDefaults.COLLECTION_MATERIALS)
                .document(cleanId)
                .delete().await()
            if (PdfVaultRestUploader.isR2StoragePath(material.storagePath)) {
                val workerUrl = resolveEffectivePdfWorkerUrl()
                runCatching { pdfRestUploader?.deletePdfFromR2BestEffort(workerUrl, cleanId) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(friendlyError(e, "Failed to delete material"))
        }
    }

    private fun friendlyError(e: Exception, fallback: String): Exception {
        val msg = when (e) {
            is FirebaseFirestoreException -> when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Permission denied. Authorized Super Admin access is required."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Network unavailable. Please check your internet connection."
                else -> e.localizedMessage ?: fallback
            }
            else -> e.localizedMessage ?: fallback
        }
        return IllegalStateException(msg, e)
    }
}
