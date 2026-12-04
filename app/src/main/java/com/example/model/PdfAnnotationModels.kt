package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Supported highlight palette matching Firestore `isValidPdfAnnotation` enum values.
 */
enum class HighlightColor(
    val firestoreValue: String,
    val label: String,
    val swatchColorLong: Long,
    val fillColorLong: Long,
    val borderColorLong: Long
) {
    YELLOW(
        firestoreValue = "YELLOW",
        label = "Yellow",
        swatchColorLong = 0xFFFACC15,
        fillColorLong = 0x66FDE047,
        borderColorLong = 0xB3CA8A04
    ),
    GREEN(
        firestoreValue = "GREEN",
        label = "Green",
        swatchColorLong = 0xFF4ADE80,
        fillColorLong = 0x5C4ADE80,
        borderColorLong = 0xB315803D
    ),
    PINK(
        firestoreValue = "PINK",
        label = "Pink",
        swatchColorLong = 0xFFF472B6,
        fillColorLong = 0x5CF472B6,
        borderColorLong = 0xB3BE185D
    ),
    BLUE(
        firestoreValue = "BLUE",
        label = "Blue",
        swatchColorLong = 0xFF60A5FA,
        fillColorLong = 0x5C60A5FA,
        borderColorLong = 0xB31D4ED8
    );

    companion object {
        fun fromFirestore(raw: String?): HighlightColor {
            if (raw.isNullOrBlank()) return YELLOW
            return entries.firstOrNull { it.firestoreValue.equals(raw.trim(), ignoreCase = true) }
                ?: YELLOW
        }
    }
}

/**
 * Active interaction mode inside the existing Secure PDF Reader.
 * READ is default so normal reading, pinch-zoom, pan, and HUD behavior remain completely unchanged.
 */
enum class AnnotationToolMode {
    READ,
    HIGHLIGHT,
    ERASE
}

/**
 * Resolution-independent normalized rectangle in PDF page space [0f..1f].
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/**
 * Private per-user PDF highlight document stored under:
 * `/users/{userId}/pdf_annotations/{pdfId}/items/{annotationId}`
 */
@Keep
@IgnoreExtraProperties
data class PdfHighlightAnnotation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val pdfId: String = "",
    val pageNumber: Int = 0,
    val color: String = HighlightColor.YELLOW.firestoreValue,
    val left: Double = 0.0,
    val top: Double = 0.0,
    val right: Double = 0.0,
    val bottom: Double = 0.0,
    val selectedText: String = "",
    val clientHash: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedColor(): HighlightColor = HighlightColor.fromFirestore(color)

    fun toNormalizedRect(): NormalizedRect = NormalizedRect(
        left = left.toFloat().coerceIn(0f, 0.999f),
        top = top.toFloat().coerceIn(0f, 0.999f),
        right = right.toFloat().coerceIn(0.001f, 1f),
        bottom = bottom.toFloat().coerceIn(0.001f, 1f)
    )
}

/**
 * Real-time visual sync indicator for the floating annotation toolbar.
 */
sealed interface AnnotationSyncStatus {
    data object Idle : AnnotationSyncStatus
    data object Loading : AnnotationSyncStatus
    data object Syncing : AnnotationSyncStatus
    data object Saved : AnnotationSyncStatus
    data class OfflinePending(val pendingCount: Int) : AnnotationSyncStatus
    data class Error(val message: String) : AnnotationSyncStatus
}

/**
 * Page-window real-time snapshot emitted by [com.example.data.PdfAnnotationRepository].
 */
data class AnnotationPageWindowSnapshot(
    val pageNumbers: List<Int>,
    val itemsByPage: Map<Int, List<PdfHighlightAnnotation>>,
    val serverKnownIds: Set<String>,
    val hasPendingWrites: Boolean,
    val isFromCache: Boolean
)
