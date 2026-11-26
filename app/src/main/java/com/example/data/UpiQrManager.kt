package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Generates NPCI/UPI-compliant payment URIs & scannable dynamic QR codes offline,
 * and handles zero-permission Photo Picker encoding/decoding of the owner's official QR scanner image.
 */
object UpiQrManager {

    private const val MAX_QR_DIMENSION_PX = 720
    private const val MAX_QR_BASE64_LENGTH = 330_000

    data class UpiIntentResult(
        val status: String?,
        val utrOrRef: String?
    )

    fun buildUpiPaymentUri(
        upiId: String,
        merchantName: String,
        amountInr: Long,
        transactionId: String,
        note: String
    ): Uri {
        val cleanUpi = upiId.trim()
        val cleanMerchant = merchantName.trim().ifBlank { "EDUSANGAM" }.take(60)
        val shortOrder = transactionId.replace(Regex("[^a-zA-Z0-9]"), "").takeLast(8)
        val rawNote = if (shortOrder.isNotBlank()) "$note $shortOrder" else note
        val cleanNote = rawNote.replace(Regex("[^a-zA-Z0-9 ._-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "EDUSANGAM Study Material" }
            .take(50)

        // Note: Passing standard pa, pn, am, cu=INR, tn without an unsigned `tr`
        // ensures GPay, PhonePe, Paytm & BHIM reliably pre-fill the exact PDF price.
        return Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", cleanUpi)
            .appendQueryParameter("pn", cleanMerchant)
            .appendQueryParameter("am", "$amountInr.00")
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", cleanNote)
            .build()
    }

    /**
     * Parses the key=value&... response string returned by Indian UPI apps via Activity Result,
     * extracting Status and ApprovalRefNo / txnRef (12-digit UTR when provided by the UPI app).
     */
    fun parseUpiActivityResponse(response: String?): UpiIntentResult {
        if (response.isNullOrBlank()) return UpiIntentResult(null, null)
        val params = response.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else pair.substring(0, idx).trim().lowercase() to Uri.decode(pair.substring(idx + 1).trim())
        }.toMap()

        val status = params["status"]?.uppercase()
        val approvalRef = params["approvalrefno"]?.takeIf { it.length >= 6 && !it.equals("null", true) }
        val txnRef = params["txnref"]?.takeIf { it.length >= 6 && !it.equals("null", true) }
        val txnId = params["txnid"]?.takeIf { it.length >= 6 && !it.equals("null", true) }
        return UpiIntentResult(
            status = status,
            utrOrRef = approvalRef ?: txnRef ?: txnId
        )
    }

    fun generateQrBitmap(content: String, sizePx: Int = 600): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }

    suspend fun encodeQrImageFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected QR image."))
            if (rawBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected QR image is empty."))
            }

            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return@withContext Result.failure(IllegalArgumentException("Selected file is not a valid image."))

            val maxSide = max(decoded.width, decoded.height)
            val scaled = if (maxSide > MAX_QR_DIMENSION_PX) {
                val scale = MAX_QR_DIMENSION_PX.toFloat() / maxSide.toFloat()
                val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(120)
                val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(120)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            var quality = 85
            var encodedBase64 = ""
            while (quality >= 45) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (b64.length <= MAX_QR_BASE64_LENGTH) {
                    encodedBase64 = b64
                    break
                }
                quality -= 10
            }
            scaled.recycle()

            if (encodedBase64.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("QR image is too large. Please crop closely around the QR code and try again."))
            }
            Result.success(encodedBase64)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
}
