package com.example.data

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class ValidatedPdfBundle(
    val fileName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val sha256Checksum: String,
    val base64Chunks: List<String>,
    val previewFile: File
)

object PdfVaultManager {
    // 300 KB raw bytes => ~400 KB Base64 string per Firestore document (faster on mobile networks & <= 86 chunks for 25 MB)
    private const val RAW_CHUNK_SIZE_BYTES = 300 * 1024
    private const val MAX_PDF_SIZE_BYTES = 25 * 1024 * 1024 // 25 MB safety bound

    /**
     * Reads a PDF selected via Android SAF (zero storage permissions), validates the %PDF header
     * and native PdfRenderer page count, computes SHA-256, and splits into private vault chunks.
     */
    suspend fun inspectAndPreparePdf(
        context: Context,
        uri: Uri,
        displayFileName: String
    ): Result<ValidatedPdfBundle> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_PDF_SIZE_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException("PDF exceeds the 25 MB maximum upload limit.")
                        )
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected PDF file."))

            if (rawBytes.size < 8 ||
                rawBytes[0] != '%'.code.toByte() ||
                rawBytes[1] != 'P'.code.toByte() ||
                rawBytes[2] != 'D'.code.toByte() ||
                rawBytes[3] != 'F'.code.toByte()
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid file format: Selected file is not a genuine PDF document.")
                )
            }

            val secureDir = File(context.cacheDir, "secure_reader").apply { mkdirs() }
            // Remove older admin preview files so repeated uploads never accumulate cache storage
            secureDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("admin_preview_")) {
                    runCatching { file.delete() }
                }
            }
            val previewFile = File(secureDir, "admin_preview_${System.currentTimeMillis()}.pdf")
            FileOutputStream(previewFile).use { it.write(rawBytes) }

            val pageCount = ParcelFileDescriptor.open(previewFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
            if (pageCount <= 0) {
                previewFile.delete()
                return@withContext Result.failure(IllegalArgumentException("PDF contains 0 readable pages."))
            }

            val checksum = DeviceSecurityManager.sha256Hex(rawBytes)
            val chunks = mutableListOf<String>()
            var offset = 0
            while (offset < rawBytes.size) {
                val len = minOf(RAW_CHUNK_SIZE_BYTES, rawBytes.size - offset)
                val encoded = Base64.encodeToString(rawBytes, offset, len, Base64.NO_WRAP)
                chunks.add(encoded)
                offset += len
            }

            Result.success(
                ValidatedPdfBundle(
                    fileName = displayFileName,
                    fileSizeBytes = rawBytes.size.toLong(),
                    pageCount = pageCount,
                    sha256Checksum = checksum,
                    base64Chunks = chunks,
                    previewFile = previewFile
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reassembles authorized Base64 PDF chunks into an app-private cache file strictly for in-app PdfRenderer.
     * Caller MUST delete the returned file when leaving the reader screen.
     */
    suspend fun reassembleToPrivateCache(
        context: Context,
        materialId: String,
        orderedBase64Chunks: List<String>
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val secureDir = File(context.cacheDir, "secure_reader").apply { mkdirs() }
            val outFile = File(secureDir, "session_${materialId}_${System.currentTimeMillis()}.tmp")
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
