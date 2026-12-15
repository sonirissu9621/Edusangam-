package com.example

import com.example.data.AnnotationCommand
import com.example.data.AnnotationHistoryManager
import com.example.data.PdfAnnotationGeometry
import com.example.data.PdfAnnotationRepository
import com.example.data.PendingAnnotationSyncQueue
import com.example.model.HighlightColor
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfAnnotationEngineTest {

    private fun sampleAnnotation(
        id: String = "ann_1",
        pageNumber: Int = 0,
        color: HighlightColor = HighlightColor.YELLOW,
        left: Double = 0.10,
        top: Double = 0.20,
        right: Double = 0.70,
        bottom: Double = 0.24,
        selectedText: String = "Key constitutional provision"
    ): PdfHighlightAnnotation {
        val rect = NormalizedRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        return PdfHighlightAnnotation(
            id = id,
            userId = "uid_student_a",
            pdfId = "mat_ba_hist_01",
            pageNumber = pageNumber,
            color = color.firestoreValue,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            selectedText = selectedText,
            clientHash = PdfAnnotationGeometry.computeClientHash(pageNumber, rect, color)
        )
    }

    @Test
    fun fittedPageBounds_preservesExactAspectRatioInPortraitAndLandscape() {
        // Portrait A4-ish bitmap (1000 x 1400) inside wider landscape container (2000 x 1000)
        val landscapeBounds = PdfAnnotationGeometry.computeFittedPageBounds(
            containerWidth = 2000f,
            containerHeight = 1000f,
            bitmapWidth = 1000,
            bitmapHeight = 1400
        )
        assertTrue(landscapeBounds.isValid)
        assertEquals(1000f, landscapeBounds.height, 0.01f)
        assertEquals(1000f * (1000f / 1400f), landscapeBounds.width, 0.1f)
        assertEquals((2000f - landscapeBounds.width) / 2f, landscapeBounds.left, 0.1f)
        assertEquals(0f, landscapeBounds.top, 0.01f)

        // Same bitmap inside taller narrow portrait container (1000 x 2000)
        val portraitBounds = PdfAnnotationGeometry.computeFittedPageBounds(
            containerWidth = 1000f,
            containerHeight = 2000f,
            bitmapWidth = 1000,
            bitmapHeight = 1400
        )
        assertEquals(1000f, portraitBounds.width, 0.01f)
        assertEquals(1400f, portraitBounds.height, 0.01f)
        assertEquals(0f, portraitBounds.left, 0.01f)
        assertEquals(300f, portraitBounds.top, 0.01f)
    }

    @Test
    fun dragToNormalizedRect_snapsSingleLineAndRejectsTinyTaps() {
        val bounds = PdfAnnotationGeometry.computeFittedPageBounds(1000f, 1400f, 1000, 1400)

        // Accidental tiny tap (< 1.2% width & < 1% height) -> ignored
        val tap = PdfAnnotationGeometry.containerDragToNormalizedRect(
            startX = 200f, startY = 300f, endX = 205f, endY = 304f, pageBounds = bounds
        )
        assertNull(tap)

        // Horizontal single-line swipe -> smartly snaps vertical band to ~2.6% height
        val singleLine = PdfAnnotationGeometry.containerDragToNormalizedRect(
            startX = 100f, startY = 420f, endX = 750f, endY = 423f, pageBounds = bounds
        )
        assertNotNull(singleLine)
        assertEquals(0.10f, singleLine!!.left, 0.002f)
        assertEquals(0.75f, singleLine.right, 0.002f)
        assertTrue(singleLine.height >= 0.025f && singleLine.height <= 0.027f)

        // Multi-line diagonal block selection preserves full vertical span
        val multiLine = PdfAnnotationGeometry.containerDragToNormalizedRect(
            startX = 120f, startY = 280f, endX = 820f, endY = 560f, pageBounds = bounds
        )
        assertNotNull(multiLine)
        assertEquals(0.12f, multiLine!!.left, 0.002f)
        assertEquals(0.20f, multiLine.top, 0.002f)
        assertEquals(0.82f, multiLine.right, 0.002f)
        assertEquals(0.40f, multiLine.bottom, 0.002f)
    }

    @Test
    fun duplicateDetection_blocksIdenticalOrNearIdenticalSameColorHighlights() {
        val existing = sampleAnnotation(id = "ann_existing", color = HighlightColor.YELLOW)
        val exactDup = sampleAnnotation(id = "ann_dup", color = HighlightColor.YELLOW)
        val nearDup = sampleAnnotation(
            id = "ann_near_dup",
            color = HighlightColor.YELLOW,
            left = 0.102,
            top = 0.201,
            right = 0.698,
            bottom = 0.239
        )
        val differentColor = sampleAnnotation(id = "ann_green", color = HighlightColor.GREEN)
        val differentLine = sampleAnnotation(id = "ann_line2", top = 0.30, bottom = 0.34)

        assertTrue(PdfAnnotationGeometry.isDuplicateHighlight(exactDup, listOf(existing)))
        assertTrue(PdfAnnotationGeometry.isDuplicateHighlight(nearDup, listOf(existing)))
        assertFalse(PdfAnnotationGeometry.isDuplicateHighlight(differentColor, listOf(existing)))
        assertFalse(PdfAnnotationGeometry.isDuplicateHighlight(differentLine, listOf(existing)))
    }

    @Test
    fun hitTestAnnotation_findsTopmostHighlightWithFingerFriendlySlop() {
        val bottom = sampleAnnotation(id = "ann_bottom", left = 0.1, top = 0.2, right = 0.6, bottom = 0.25)
        val top = sampleAnnotation(id = "ann_top", left = 0.2, top = 0.2, right = 0.7, bottom = 0.25)

        val hitOverlap = PdfAnnotationGeometry.hitTestAnnotation(0.35f, 0.22f, listOf(bottom, top))
        assertEquals("ann_top", hitOverlap?.id)

        // Slight edge tap within hitSlop still hits highlight cleanly
        val edgeHit = PdfAnnotationGeometry.hitTestAnnotation(0.092f, 0.22f, listOf(bottom, top))
        assertEquals("ann_bottom", edgeHit?.id)

        val miss = PdfAnnotationGeometry.hitTestAnnotation(0.90f, 0.90f, listOf(bottom, top))
        assertNull(miss)
    }

    @Test
    fun historyManager_supportsUndoAndRedoAcrossAddUpdateRemoveAndClearAll() {
        val history = AnnotationHistoryManager()
        val a1 = sampleAnnotation(id = "ann_1", color = HighlightColor.YELLOW)
        val a1Updated = a1.copy(color = HighlightColor.PINK.firestoreValue, selectedText = "Exam important")
        val a2 = sampleAnnotation(id = "ann_2", pageNumber = 2, color = HighlightColor.BLUE)

        history.record(AnnotationCommand.Add(a1))
        history.record(AnnotationCommand.Update(before = a1, after = a1Updated))
        history.record(AnnotationCommand.ClearAll(listOf(a1Updated, a2)))

        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        // Undo ClearAll -> restores both annotations
        val undoClear = history.undo()!!
        assertEquals(2, undoClear.upserts.size)
        assertTrue(undoClear.deleteIds.isEmpty())
        assertTrue(history.canRedo)

        // Undo Update -> restores YELLOW a1
        val undoUpdate = history.undo()!!
        assertEquals(listOf(a1), undoUpdate.upserts)

        // Undo Add -> deletes a1
        val undoAdd = history.undo()!!
        assertEquals(listOf("ann_1"), undoAdd.deleteIds)
        assertFalse(history.canUndo)

        // Redo Add -> re-adds a1
        val redoAdd = history.redo()!!
        assertEquals(listOf(a1), redoAdd.upserts)

        // New edit clears redo stack cleanly
        history.record(AnnotationCommand.Remove(a1))
        assertFalse(history.canRedo)
    }

    @Test
    fun pendingSyncQueue_coalescesRapidEditsAndPreservesOfflineFailures() {
        val queue = PendingAnnotationSyncQueue()
        val a1 = sampleAnnotation(id = "ann_local_1")
        val a1Edited = a1.copy(color = HighlightColor.GREEN.firestoreValue)
        val aServer = sampleAnnotation(id = "ann_server_2")

        // Add then immediately delete an unsaved local annotation -> cancels out (0 writes!)
        queue.enqueueUpsert(a1)
        queue.enqueueDelete(a1.id, existsOnServer = false)
        assertTrue(queue.isEmpty)

        // Add then edit -> coalesces into single latest upsert
        queue.enqueueUpsert(a1)
        queue.enqueueUpsert(a1Edited)
        // Delete existing server annotation -> queued for delete
        queue.enqueueDelete(aServer.id, existsOnServer = true)
        assertEquals(2, queue.pendingCount)

        val drained = queue.drainBatch()
        assertTrue(queue.isEmpty)
        assertEquals(listOf(a1Edited), drained.upserts)
        assertEquals(listOf("ann_server_2"), drained.deleteIds)

        // Offline failure re-queues cleanly without clobbering newer edits
        val newerEdit = a1Edited.copy(color = HighlightColor.BLUE.firestoreValue)
        queue.enqueueUpsert(newerEdit)
        queue.requeueOnFailure(drained)

        val retried = queue.drainBatch()
        assertEquals(listOf(newerEdit), retried.upserts)
        assertEquals(listOf("ann_server_2"), retried.deleteIds)
    }

    @Test
    fun repositoryPayloads_matchFirestoreSecurityRulesSchemaStrictly() {
        val raw = sampleAnnotation(id = "ann_rule_check", selectedText = "")
        val sanitized = PdfAnnotationRepository.sanitizeForRules(raw, "uid_student_a", "mat_ba_hist_01")
        assertNotNull(sanitized)

        val createMap = PdfAnnotationRepository.buildCreatePayload(sanitized!!)
        assertFalse(createMap.containsKey("id"))
        assertFalse(createMap.containsKey("selectedText")) // blank optional text omitted cleanly
        assertEquals(
            setOf(
                "userId", "pdfId", "pageNumber", "color", "kind",
                "left", "top", "right", "bottom",
                "clientHash", "createdAt", "updatedAt"
            ),
            createMap.keys
        )

        val withText = sanitized.copy(selectedText = "Important theorem")
        val createWithText = PdfAnnotationRepository.buildCreatePayload(withText)
        assertEquals("Important theorem", createWithText["selectedText"])

        // Update map MUST ONLY contain allowlisted mutable keys (never userId/pdfId/pageNumber/createdAt)
        val updateMap = PdfAnnotationRepository.buildUpdatePayload(withText)
        assertEquals(
            setOf("color", "kind", "left", "top", "right", "bottom", "selectedText", "clientHash", "updatedAt"),
            updateMap.keys
        )
        assertFalse(updateMap.containsKey("createdAt"))
        assertFalse(updateMap.containsKey("userId"))
        assertFalse(updateMap.containsKey("pdfId"))
        assertFalse(updateMap.containsKey("pageNumber"))
    }

    @Test
    fun highlightColorEnum_deserializesSafelyWithoutThrowing() {
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromFirestore("YELLOW"))
        assertEquals(HighlightColor.GREEN, HighlightColor.fromFirestore("green"))
        assertEquals(HighlightColor.PINK, HighlightColor.fromFirestore("PINK"))
        assertEquals(HighlightColor.BLUE, HighlightColor.fromFirestore("BLUE"))
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromFirestore("UNKNOWN_COLOR"))
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromFirestore(null))
    }
}
