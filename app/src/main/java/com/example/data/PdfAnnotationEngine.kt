package com.example.data

import com.example.model.HighlightColor
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact screen-space rectangle of the fitted PDF page inside its Compose container.
 * Used to convert touch drags to resolution-independent normalized [0f..1f] page coordinates
 * and render highlights & pen strokes cleanly aligned over the exact original PDF text across
 * portrait, landscape, full-screen, zoom levels, and different device aspect ratios.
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
 * Pure, side-effect-free geometry, polyline simplification, deduplication, and hit-testing engine
 * for PDF highlights and freehand pen strokes.
 */
object PdfAnnotationGeometry {
    private const val MIN_DRAG_WIDTH_NORM = 0.012f
    private const val MIN_DRAG_HEIGHT_NORM = 0.010f
    private const val SINGLE_LINE_SNAP_THRESHOLD = 0.022f
    private const val DEFAULT_TEXT_LINE_BAND = 0.026f
    private const val DUPLICATE_IOU_THRESHOLD = 0.85f
    private const val MIN_PEN_STROKE_LENGTH = 0.008f
    private const val MIN_STROKE_BBOX_SPAN = 0.002f
    private const val MAX_STROKE_PATH_CHARS = 7800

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
     * Total path length of a normalized polyline; filters out accidental single-pixel taps.
     */
    fun computeStrokeLength(points: List<NormalizedPoint>): Float {
        if (points.size < 2) return 0f
        var total = 0f
        for (i in 1 until points.size) {
            total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        return total
    }

    /**
     * Simplifies a freehand finger stroke using Douglas-Peucker reduction so lines stay smooth
     * while consuming minimal Firestore document storage.
     */
    fun simplifyStrokePoints(
        points: List<NormalizedPoint>,
        epsilon: Float = 0.0018f,
        maxPoints: Int = 180
    ): List<NormalizedPoint> {
        if (points.size <= 2) {
            return points.map { NormalizedPoint(round4(it.x), round4(it.y)) }
        }
        val clamped = points.map { NormalizedPoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
        var currentEps = epsilon.coerceAtLeast(0.0005f)
        var simplified = douglasPeucker(clamped, currentEps)
        while (simplified.size > maxPoints && currentEps < 0.03f) {
            currentEps *= 1.45f
            simplified = douglasPeucker(clamped, currentEps)
        }
        if (simplified.size > maxPoints) {
            val step = (simplified.size - 1).toFloat() / (maxPoints - 1).toFloat()
            val resampled = ArrayList<NormalizedPoint>(maxPoints)
            for (i in 0 until maxPoints) {
                val idx = (i * step).roundToInt().coerceIn(0, simplified.lastIndex)
                resampled.add(simplified[idx])
            }
            simplified = resampled
        }
        return simplified.map { NormalizedPoint(round4(it.x), round4(it.y)) }
    }

    private fun douglasPeucker(
        pts: List<NormalizedPoint>,
        epsilon: Float
    ): List<NormalizedPoint> {
        if (pts.size <= 2) return pts
        val start = pts.first()
        val end = pts.last()
        var maxDist = -1f
        var splitIndex = 0
        for (i in 1 until pts.lastIndex) {
            val d = distancePointToSegment(pts[i].x, pts[i].y, start.x, start.y, end.x, end.y)
            if (d > maxDist) {
                maxDist = d
                splitIndex = i
            }
        }
        return if (maxDist > epsilon && splitIndex in 1 until pts.lastIndex) {
            val left = douglasPeucker(pts.subList(0, splitIndex + 1), epsilon)
            val right = douglasPeucker(pts.subList(splitIndex, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    /**
     * Compact, deterministic serialization of normalized stroke points (`"0.1234,0.5678;..."`).
     */
    fun encodeStrokePoints(points: List<NormalizedPoint>): String {
        if (points.size < 2) return ""
        val sb = StringBuilder(points.size * 14)
        for (i in points.indices) {
            val pt = points[i]
            val token = String.format(Locale.US, "%.4f,%.4f", round4(pt.x), round4(pt.y))
            if (i > 0) {
                if (sb.length + 1 + token.length > MAX_STROKE_PATH_CHARS) break
                sb.append(';')
            }
            sb.append(token)
        }
        return sb.toString()
    }

    /**
     * Parses a serialized polyline back into normalized page coordinates.
     */
    fun decodeStrokePoints(encoded: String): List<NormalizedPoint> {
        if (encoded.isBlank()) return emptyList()
        val result = ArrayList<NormalizedPoint>(32)
        encoded.split(';').forEach { segment ->
            val comma = segment.indexOf(',')
            if (comma > 0 && comma < segment.lastIndex) {
                val x = segment.substring(0, comma).toFloatOrNull()
                val y = segment.substring(comma + 1).toFloatOrNull()
                if (x != null && y != null && x.isFinite() && y.isFinite()) {
                    result.add(NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)))
                }
            }
        }
        return result
    }

    /**
     * Computes a strictly valid normalized bounding box (`right > left` and `bottom > top`)
     * for a pen stroke so it satisfies `isValidPdfAnnotation` rules even for perfectly flat lines.
     */
    fun computeStrokeBounds(points: List<NormalizedPoint>): NormalizedRect? {
        if (points.size < 2 || computeStrokeLength(points) < MIN_PEN_STROKE_LENGTH) return null
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f
        points.forEach { pt ->
            val x = pt.x.coerceIn(0f, 1f)
            val y = pt.y.coerceIn(0f, 1f)
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        var left = round4(minX).coerceIn(0f, 1f - MIN_STROKE_BBOX_SPAN)
        var top = round4(minY).coerceIn(0f, 1f - MIN_STROKE_BBOX_SPAN)
        var right = round4(maxX).coerceIn(0f, 1f)
        var bottom = round4(maxY).coerceIn(0f, 1f)
        if (right - left < MIN_STROKE_BBOX_SPAN) {
            right = (left + MIN_STROKE_BBOX_SPAN).coerceAtMost(1f)
            left = (right - MIN_STROKE_BBOX_SPAN).coerceAtLeast(0f)
        }
        if (bottom - top < MIN_STROKE_BBOX_SPAN) {
            bottom = (top + MIN_STROKE_BBOX_SPAN).coerceAtMost(1f)
            top = (bottom - MIN_STROKE_BBOX_SPAN).coerceAtLeast(0f)
        }
        if (right <= left || bottom <= top) return null
        return NormalizedRect(
            left = round4(left),
            top = round4(top),
            right = round4(right),
            bottom = round4(bottom)
        )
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
     * Deterministic hash for freehand pen strokes (prevents replay duplicates while allowing
     * students to draw multiple nearby underlines).
     */
    fun computePenStrokeHash(
        pageNumber: Int,
        strokePath: String,
        color: HighlightColor
    ): String {
        val pathDigest = strokePath.hashCode().toUInt().toString(16)
        return String.format(
            Locale.US,
            "pen_p%d_%s_%d_%s",
            pageNumber,
            pathDigest,
            strokePath.length,
            color.firestoreValue
        )
    }

    /**
     * Returns true if [candidate] duplicates an existing annotation on the same page with the same
     * color. Highlights check exact hash or >= 85% IoU overlap; pen strokes check exact hash only
     * so students can freely draw multiple underlines near one another.
     */
    fun isDuplicateHighlight(
        candidate: PdfHighlightAnnotation,
        existingOnPage: List<PdfHighlightAnnotation>
    ): Boolean {
        val candRect = candidate.toNormalizedRect()
        return existingOnPage.any { existing ->
            if (existing.id == candidate.id) return@any false
            if (existing.pageNumber != candidate.pageNumber) return@any false
            if (existing.isPenStroke != candidate.isPenStroke) return@any false
            if (!existing.color.equals(candidate.color, ignoreCase = true)) return@any false
            if (existing.clientHash.isNotBlank() && existing.clientHash == candidate.clientHash) {
                return@any true
            }
            if (candidate.isPenStroke) {
                false
            } else {
                intersectionOverUnion(candRect, existing.toNormalizedRect()) >= DUPLICATE_IOU_THRESHOLD
            }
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
     * Finds the topmost annotation (highlight OR pen stroke) intersecting a normalized touch point.
     * Uses exact point-to-segment polyline distance for pen strokes and bounding-box hit-testing
     * for rectangular highlights.
     */
    fun hitTestAnnotation(
        normalizedX: Float,
        normalizedY: Float,
        annotationsOnPage: List<PdfHighlightAnnotation>,
        hitSlop: Float = 0.015f,
        penHitSlop: Float = 0.022f
    ): PdfHighlightAnnotation? {
        return annotationsOnPage.lastOrNull { ann ->
            if (ann.isPenStroke) {
                val rect = ann.toNormalizedRect()
                val withinBroadBox = normalizedX >= rect.left - penHitSlop &&
                    normalizedX <= rect.right + penHitSlop &&
                    normalizedY >= rect.top - penHitSlop &&
                    normalizedY <= rect.bottom + penHitSlop
                if (!withinBroadBox) {
                    false
                } else {
                    val points = decodeStrokePoints(ann.strokePath)
                    if (points.size < 2) {
                        true
                    } else {
                        distancePointToPolyline(normalizedX, normalizedY, points) <= penHitSlop
                    }
                }
            } else {
                val rect = ann.toNormalizedRect()
                normalizedX >= rect.left - hitSlop &&
                    normalizedX <= rect.right + hitSlop &&
                    normalizedY >= rect.top - hitSlop &&
                    normalizedY <= rect.bottom + hitSlop
            }
        }
    }

    fun distancePointToPolyline(
        px: Float,
        py: Float,
        points: List<NormalizedPoint>
    ): Float {
        if (points.isEmpty()) return Float.MAX_VALUE
        if (points.size == 1) return hypot(px - points[0].x, py - points[0].y)
        var minDist = Float.MAX_VALUE
        for (i in 1 until points.size) {
            val d = distancePointToSegment(
                px, py,
                points[i - 1].x, points[i - 1].y,
                points[i].x, points[i].y
            )
            if (d < minDist) minDist = d
        }
        return minDist
    }

    private fun distancePointToSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-10f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = ax + t * dx
        val projY = ay + t * dy
        return hypot(px - projX, py - projY)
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
