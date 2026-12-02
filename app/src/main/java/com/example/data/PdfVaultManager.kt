package com.example.data

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ValidatedPdfBundle(
    val fileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val sha256Checksum: String,
    val base64Chunks: List<String> = emptyList(),
    val previewFile: File
)

object PdfVaultManager {
    private const val MAX_PDF_SIZE_BYTES = 25 * 1024 * 1024 // 25 MB safety bound

    /**
     * Streams a PDF selected via Android SAF (zero storage permissions) directly into app-private cache,
     * validates the %PDF magic header and native PdfRenderer page count, and computes SHA-256
     * without duplicating the file in RAM.
     */
    suspend fun inspectAndPreparePdf(
        context: Context,
        uri: Uri,
        displayFileName: String
    ): Result<ValidatedPdfBundle> = withContext(Dispatchers.IO) {
        var previewFile: File? = null
        try {
            val secureDir = File(context.cacheDir, "secure_reader").apply { mkdirs() }
            // Remove older admin preview files so repeated uploads never accumulate cache storage
            secureDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("admin_preview_")) {
                    runCatching { file.delete() }
                }
            }
            val targetFile = File(secureDir, "admin_preview_${System.currentTimeMillis()}.pdf")
            previewFile = targetFile

            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerFilled = 0
            var totalBytes = 0L

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        if (headerFilled < 4) {
                            val toCopy = minOf(4 - headerFilled, read)
                            System.arraycopy(buf, 0, header, headerFilled, toCopy)
                            headerFilled += toCopy
                        }
                        totalBytes += read
                        if (totalBytes > MAX_PDF_SIZE_BYTES) {
                            runCatching { targetFile.delete() }
                            return@withContext Result.failure(
                                IllegalArgumentException("PDF exceeds the 25 MB maximum upload limit.")
                            )
                        }
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected PDF file."))

            if (totalBytes < 8L ||
                headerFilled < 4 ||
                header[0] != '%'.code.toByte() ||
                header[1] != 'P'.code.toByte() ||
                header[2] != 'D'.code.toByte() ||
                header[3] != 'F'.code.toByte()
            ) {
                runCatching { targetFile.delete() }
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid file format: Selected file is not a genuine PDF document.")
                )
            }

            val pageCount = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
            if (pageCount <= 0) {
                runCatching { targetFile.delete() }
                return@withContext Result.failure(IllegalArgumentException("PDF contains 0 readable pages."))
            }

            val checksum = digest.digest().joinToString("") { "%02x".format(it) }

            Result.success(
                ValidatedPdfBundle(
                    fileName = displayFileName,
                    fileSizeBytes = totalBytes,
                    pageCount = pageCount,
                    sha256Checksum = checksum,
                    base64Chunks = emptyList(),
                    previewFile = targetFile
                )
            )
        } catch (e: Exception) {
            previewFile?.let { runCatching { it.delete() } }
            Result.failure(e)
        }
    }

    /**
     * Creates a unique app-private ephemeral cache file for streaming an authorized R2 PDF directly to disk.
     * Caller MUST delete the returned file when leaving the reader screen.
     */
    fun createSecureReaderOutputFile(context: Context, materialId: String): File {
        val secureDir = File(context.cacheDir, "secure_reader").apply { mkdirs() }
        val safeId = materialId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64).ifBlank { "doc" }
        return File(secureDir, "session_${safeId}_${System.currentTimeMillis()}.tmp")
    }

    /**
     * Reassembles legacy Firestore Base64 PDF chunks into an app-private cache file strictly for in-app PdfRenderer.
     * Caller MUST delete the returned file when leaving the reader screen.
     */
    suspend fun reassembleToPrivateCache(
        context: Context,
        materialId: String,
        orderedBase64Chunks: List<String>
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val outFile = createSecureReaderOutputFile(context, materialId)
            FileOutputStream(outFile).use { fos ->
                for (chunk in orderedBase64Chunks) {
                    val bytes = Base64.decode(chunk, Base64.DEFAULT)
                    fos.write(bytes)
                }
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun purgeSecureCache(context: Context) {
        runCatching {
            val secureDir = File(context.cacheDir, "secure_reader")
            secureDir.listFiles()?.forEach { it.delete() }
        }
    }
}
