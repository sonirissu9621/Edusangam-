package com.example.data

import com.example.model.HighlightColor
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact screen-space rectangle of the fitted PDF page inside its Compose container.
 * Used to convert touch drags to resolution-independent normalized [0f..1f] page coordinates
 * and render highlights cleanly aligned over the exact original PDF text across portrait,
 * landscape, full-screen, zoom levels, and different device aspect ratios.
 */
data class FittedPageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val isValid: Boolean get() = width > 1f && height > 1f
}

/**
 * Pure, side-effect-free geometry, deduplication, and hit-testing engine for PDF highlights.
 */
object PdfAnnotationGeometry {
    private const val MIN_DRAG_WIDTH_NORM = 0.012f
    private const val MIN_DRAG_HEIGHT_NORM = 0.010f
    private const val SINGLE_LINE_SNAP_THRESHOLD = 0.022f
    private const val DEFAULT_TEXT_LINE_BAND = 0.026f
    private const val DUPLICATE_IOU_THRESHOLD = 0.85f

    /**
     * Computes the exact `ContentScale.Fit` bounds of a PDF bitmap inside its container.
     */
    fun computeFittedPageBounds(
        containerWidth: Float,
        containerHeight: Float,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): FittedPageRect {
        if (containerWidth <= 0f || containerHeight <= 0f || bitmapWidth <= 0 || bitmapHeight <= 0) {
            return FittedPageRect(0f, 0f, 0f, 0f)
        }
        val scale = min(
            containerWidth / bitmapWidth.toFloat(),
            containerHeight / bitmapHeight.toFloat()
        )
        val drawnW = bitmapWidth * scale
        val drawnH = bitmapHeight * scale
        val left = (containerWidth - drawnW) / 2f
        val top = (containerHeight - drawnH) / 2f
        return FittedPageRect(left = left, top = top, width = drawnW, height = drawnH)
    }

    /**
     * Converts a finger drag inside the page container into a normalized [NormalizedRect].
     * Applies smart single-line vertical snap when the user drags horizontally across a line of text
     * so mobile highlighting feels crisp and effortless.
     */
    fun containerDragToNormalizedRect(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        pageBounds: FittedPageRect
    ): NormalizedRect? {
        if (!pageBounds.isValid) return null

        val rawLeft = ((min(startX, endX) - pageBounds.left) / pageBounds.width).coerceIn(0f, 1f)
        val rawRight = ((max(startX, endX) - pageBounds.left) / pageBounds.width).coerceIn(0f, 1f)
        val rawTop = ((min(startY, endY) - pageBounds.top) / pageBounds.height).coerceIn(0f, 1f)
        val rawBottom = ((max(startY, endY) - pageBounds.top) / pageBounds.height).coerceIn(0f, 1f)

        val width = rawRight - rawLeft
        val height = rawBottom - rawTop

        // Reject accidental tiny taps
        if (width < MIN_DRAG_WIDTH_NORM && height < MIN_DRAG_HEIGHT_NORM) {
            return null
        }

        val finalLeft: Float
        val finalRight: Float
        val finalTop: Float
        val finalBottom: Float

        if (width >= MIN_DRAG_WIDTH_NORM && height < SINGLE_LINE_SNAP_THRESHOLD) {
            // Smart single-line highlight band centered around the drag vertical midpoint
            val midY = (rawTop + rawBottom) / 2f
            val halfBand = DEFAULT_TEXT_LINE_BAND / 2f
            finalTop = (midY - halfBand).coerceIn(0f, 1f - DEFAULT_TEXT_LINE_BAND)
            finalBottom = (finalTop + DEFAULT_TEXT_LINE_BAND).coerceAtMost(1f)
            finalLeft = rawLeft
            finalRight = rawRight.coerceAtLeast((finalLeft + 0.01f).coerceAtMost(1f))
        } else {
            finalLeft = rawLeft
            finalRight = rawRight.coerceAtLeast((finalLeft + 0.01f).coerceAtMost(1f))
            finalTop = rawTop
            finalBottom = rawBottom.coerceAtLeast((finalTop + 0.01f).coerceAtMost(1f))
        }

        if (finalRight <= finalLeft || finalBottom <= finalTop) return null
        return NormalizedRect(
            left = round4(finalLeft),
            top = round4(finalTop),
            right = round4(finalRight),
            bottom = round4(finalBottom)
        )
    }

    /**
     * Converts a container touch point into normalized [0f..1f] page coordinates, or null if outside page.
     */
    fun containerPointToNormalized(
        x: Float,
        y: Float,
        pageBounds: FittedPageRect
    ): Pair<Float, Float>? {
        if (!pageBounds.isValid) return null
        val nx = (x - pageBounds.left) / pageBounds.width
        val ny = (y - pageBounds.top) / pageBounds.height
        if (nx < -0.02f || nx > 1.02f || ny < -0.02f || ny > 1.02f) return null
        return nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
    }

    /**
     * Deterministic hash for deduplicating accidental double-highlights or offline replay retries.
     */
    fun computeClientHash(
        pageNumber: Int,
        rect: NormalizedRect,
        color: HighlightColor
    ): String {
        val l = (rect.left * 1000f).roundToInt()
        val t = (rect.top * 1000f).roundToInt()
        val r = (rect.right * 1000f).roundToInt()
        val b = (rect.bottom * 1000f).roundToInt()
        return String.format(Locale.US, "p%d_%d_%d_%d_%d_%s", pageNumber, l, t, r, b, color.firestoreValue)
    }

    /**
     * Returns true if [candidate] duplicates an existing highlight on the same page with the same
     * color (exact clientHash or >= 85% Intersection-over-Union overlap).
     */
    fun isDuplicateHighlight(
        candidate: PdfHighlightAnnotation,
        existingOnPage: List<PdfHighlightAnnotation>
    ): Boolean {
        val candRect = candidate.toNormalizedRect()
        return existingOnPage.any { existing ->
            if (existing.id == candidate.id) return@any false
            if (existing.pageNumber != candidate.pageNumber) return@any false
            if (!existing.color.equals(candidate.color, ignoreCase = true)) return@any false
            if (existing.clientHash.isNotBlank() && existing.clientHash == candidate.clientHash) {
                return@any true
            }
            intersectionOverUnion(candRect, existing.toNormalizedRect()) >= DUPLICATE_IOU_THRESHOLD
        }
    }

    fun intersectionOverUnion(a: NormalizedRect, b: NormalizedRect): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0f)
        val interH = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val areaA = a.width * a.height
        val areaB = b.width * b.height
        val union = areaA + areaB - interArea
        return if (union <= 0f) 0f else interArea / union
    }

    /**
     * Finds the topmost highlight intersecting a normalized touch point (with finger-friendly hit slop).
     */
    fun hitTestAnnotation(
        normalizedX: Float,
        normalizedY: Float,
        annotationsOnPage: List<PdfHighlightAnnotation>,
        hitSlop: Float = 0.015f
    ): PdfHighlightAnnotation? {
        return annotationsOnPage.lastOrNull { ann ->
            val rect = ann.toNormalizedRect()
            normalizedX >= rect.left - hitSlop &&
                normalizedX <= rect.right + hitSlop &&
                normalizedY >= rect.top - hitSlop &&
                normalizedY <= rect.bottom + hitSlop
        }
    }

    private fun round4(value: Float): Float {
        val clamped = value.coerceIn(0f, 1f)
        return (clamped * 10_000f).roundToInt() / 10_000f
    }
}

/**
 * Reversible annotation command for Undo / Redo.
 */
sealed interface AnnotationCommand {
    data class Add(val annotation: PdfHighlightAnnotation) : AnnotationCommand
    data class Remove(val annotation: PdfHighlightAnnotation) : AnnotationCommand
    data class Update(
        val before: PdfHighlightAnnotation,
        val after: PdfHighlightAnnotation
    ) : AnnotationCommand
    data class ClearAll(val removedAnnotations: List<PdfHighlightAnnotation>) : AnnotationCommand
}

data class HistoryDelta(
    val upserts: List<PdfHighlightAnnotation> = emptyList(),
    val deleteIds: List<String> = emptyList()
)

/**
 * Bounded Undo / Redo command stack scoped to the currently open PDF.
 */
class AnnotationHistoryManager(private val maxHistory: Int = 50) {
    private val undoStack = ArrayDeque<AnnotationCommand>()
    private val redoStack = ArrayDeque<AnnotationCommand>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(command: AnnotationCommand) {
        if (undoStack.size >= maxHistory) {
            undoStack.removeFirst()
        }
        undoStack.addLast(command)
        redoStack.clear()
    }

    fun undo(): HistoryDelta? {
        val cmd = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(cmd)
        return when (cmd) {
            is AnnotationCommand.Add -> HistoryDelta(deleteIds = listOf(cmd.annotation.id))
            is AnnotationCommand.Remove -> HistoryDelta(upserts = listOf(cmd.annotation))
            is AnnotationCommand.Update -> HistoryDelta(upserts = listOf(cmd.before))
            is AnnotationCommand.ClearAll -> HistoryDelta(upserts = cmd.removedAnnotations)
        }
    }

    fun redo(): HistoryDelta? {
        val cmd = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(cmd)
        return when (cmd) {
            is AnnotationCommand.Add -> HistoryDelta(upserts = listOf(cmd.annotation))
            is AnnotationCommand.Remove -> HistoryDelta(deleteIds = listOf(cmd.annotation.id))
            is AnnotationCommand.Update -> HistoryDelta(upserts = listOf(cmd.after))
            is AnnotationCommand.ClearAll -> HistoryDelta(deleteIds = cmd.removedAnnotations.map { it.id })
        }
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

/**
 * Coalesces rapid local edits before the debounced Firestore batch write executes.
 * Avoids redundant writes when the user adds & deletes (or edits repeatedly) within the debounce window.
 */
class PendingAnnotationSyncQueue {
    private val upserts = linkedMapOf<String, PdfHighlightAnnotation>()
    private val deletes = linkedSetOf<String>()

    val pendingCount: Int get() = upserts.size + deletes.size
    val isEmpty: Boolean get() = upserts.isEmpty() && deletes.isEmpty()

    fun enqueueUpsert(annotation: PdfHighlightAnnotation) {
        if (annotation.id.isBlank()) return
        deletes.remove(annotation.id)
        upserts[annotation.id] = annotation
    }

    fun enqueueDelete(annotationId: String, existsOnServer: Boolean) {
        if (annotationId.isBlank()) return
        val wasOnlyLocal = upserts.remove(annotationId) != null && !existsOnServer
        if (!wasOnlyLocal) {
            deletes.add(annotationId)
        }
    }

    fun drainBatch(): HistoryDelta {
        val drained = HistoryDelta(
            upserts = upserts.values.toList(),
            deleteIds = deletes.toList()
        )
        upserts.clear()
        deletes.clear()
        return drained
    }

    fun requeueOnFailure(batch: HistoryDelta) {
        batch.upserts.forEach { ann ->
            if (!deletes.contains(ann.id) && !upserts.containsKey(ann.id)) {
                upserts[ann.id] = ann
            }
        }
        batch.deleteIds.forEach { id ->
            if (!upserts.containsKey(id)) {
                deletes.add(id)
            }
        }
    }

    fun clear() {
        upserts.clear()
        deletes.clear()
    }
}
