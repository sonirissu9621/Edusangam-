package com.example

import com.example.data.PdfAnnotationGeometry
import com.example.data.PdfAnnotationRepository
import com.example.model.AnnotationKind
import com.example.model.EduSangamConstants
import com.example.model.HighlightColor
import com.example.model.IndianMobileValidator
import com.example.model.NormalizedPoint
import com.example.model.PdfHighlightAnnotation
import com.example.model.StudyMaterial
import com.example.ui.screens.BaAcademicFilterHelper
import com.example.ui.screens.OpenFreeLibraryFilterHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification tests for the strictly limited 5-feature update:
 * 1. PDF Pen & Eraser polyline simplification, serialization, bounds, and exact hit-testing.
 * 2. Flat searchable Free Library filtering & isolation from BA Syllabus / Free PYQs.
 * 3. Mandatory 10-digit Indian mobile number validation and normalization.
 */
class LimitedUpdateFeaturesTest {

    @Test
    fun `pen stroke simplifies, encodes, decodes, and computes valid bounding box`() {
        val denseLine = (0..40).map { i ->
            NormalizedPoint(x = 0.10f + i * 0.015f, y = 0.42f)
        }
        val simplified = PdfAnnotationGeometry.simplifyStrokePoints(denseLine)
        assertTrue("Straight underline should simplify compactly", simplified.size <= 4)

        val encoded = PdfAnnotationGeometry.encodeStrokePoints(simplified)
        assertTrue(encoded.isNotBlank())

        val decoded = PdfAnnotationGeometry.decodeStrokePoints(encoded)
        assertEquals(simplified.size, decoded.size)
        assertEquals(0.10f, decoded.first().x, 0.001f)
        assertEquals(0.42f, decoded.first().y, 0.001f)

        val bounds = PdfAnnotationGeometry.computeStrokeBounds(decoded)
        assertNotNull(bounds)
        assertTrue("Flat horizontal pen stroke must still satisfy right > left & bottom > top",
            bounds!!.right > bounds.left && bounds.bottom > bounds.top)
    }

    @Test
    fun `eraser hit-tests pen stroke along polyline and ignores empty bounding-box corners`() {
        // Diagonal stroke from (0.10, 0.20) to (0.60, 0.70)
        val pts = listOf(NormalizedPoint(0.10f, 0.20f), NormalizedPoint(0.60f, 0.70f))
        val encoded = PdfAnnotationGeometry.encodeStrokePoints(pts)
        val bounds = PdfAnnotationGeometry.computeStrokeBounds(pts)!!
        val strokeAnn = PdfHighlightAnnotation(
            id = "pen_diag_1",
            userId = "u1",
            pdfId = "pdf_1",
            pageNumber = 0,
            color = HighlightColor.BLUE.firestoreValue,
            left = bounds.left.toDouble(),
            top = bounds.top.toDouble(),
            right = bounds.right.toDouble(),
            bottom = bounds.bottom.toDouble(),
            kind = AnnotationKind.PEN.firestoreValue,
            strokePath = encoded,
            clientHash = PdfAnnotationGeometry.computePenStrokeHash(0, encoded, HighlightColor.BLUE)
        )

        // Touch directly on midpoint (0.35, 0.45) -> hits stroke
        val hitOnLine = PdfAnnotationGeometry.hitTestAnnotation(0.35f, 0.45f, listOf(strokeAnn))
        assertEquals("pen_diag_1", hitOnLine?.id)

        // Touch in empty top-right corner of bounding box (0.58, 0.22) -> must NOT hit stroke
        val missCorner = PdfAnnotationGeometry.hitTestAnnotation(0.58f, 0.22f, listOf(strokeAnn))
        assertNull(missCorner)

        // Sanitized Firestore payload contains kind=PEN & strokePath matching firestore.rules
        val sanitized = PdfAnnotationRepository.sanitizeForRules(strokeAnn, "u1", "pdf_1")
        assertNotNull(sanitized)
        val payload = PdfAnnotationRepository.buildCreatePayload(sanitized!!)
        assertEquals("PEN", payload["kind"])
        assertEquals(encoded, payload["strokePath"])
    }

    @Test
    fun `open free library filters by search query and stays isolated from BA syllabus`() {
        val flatPdf = StudyMaterial(
            id = "open_1",
            programmeId = EduSangamConstants.PROG_BA_ID,
            subjectId = EduSangamConstants.OPEN_FREE_LIBRARY_SUBJECT_ID,
            category = EduSangamConstants.OPEN_FREE_LIBRARY_CATEGORY,
            title = "Constitutional Law Quick Notes Syllabus Summary",
            priceInr = 0L,
            isFree = true,
            published = true
        )
        val syllabusPdf = StudyMaterial(
            id = "syl_1",
            programmeId = EduSangamConstants.PROG_BA_ID,
            subjectId = "subj_polity",
            category = "SYLLABUS",
            title = "BA Political Science Official Syllabus",
            priceInr = 0L,
            isFree = true,
            published = true
        )
        val unpublishedFlat = flatPdf.copy(id = "open_draft", published = false)

        val all = listOf(flatPdf, syllabusPdf, unpublishedFlat)
        assertTrue(flatPdf.isOpenFreeLibrary)
        assertFalse(syllabusPdf.isOpenFreeLibrary)

        val flatAll = OpenFreeLibraryFilterHelper.filterPdfs(all, "")
        assertEquals(listOf("open_1"), flatAll.map { it.id })

        val flatSearch = OpenFreeLibraryFilterHelper.filterPdfs(all, "constitutional")
        assertEquals(listOf("open_1"), flatSearch.map { it.id })

        val flatMiss = OpenFreeLibraryFilterHelper.filterPdfs(all, "physics")
        assertTrue(flatMiss.isEmpty())

        val syllabusOnly = BaAcademicFilterHelper.filterBaSyllabus(
            materials = all,
            selectedYearId = null,
            selectedSemesterId = null,
            selectedSubjectId = null,
            subjects = emptyList(),
            query = ""
        )
        assertEquals(listOf("syl_1"), syllabusOnly.map { it.id })
    }

    @Test
    fun `indian mobile validator accepts valid 10-digit numbers and rejects invalid formats`() {
        assertTrue(IndianMobileValidator.isValid("9876543210"))
        assertTrue(IndianMobileValidator.isValid("6000012345"))
        assertTrue(IndianMobileValidator.isValid("7890123456"))
        assertTrue(IndianMobileValidator.isValid("8123456789"))
        assertTrue(IndianMobileValidator.isValid("+91 98765-43210"))
        assertTrue(IndianMobileValidator.isValid("09876543210"))
        assertEquals("9876543210", IndianMobileValidator.normalizeTenDigit("+91 98765 43210"))

        assertFalse(IndianMobileValidator.isValid(""))
        assertFalse(IndianMobileValidator.isValid("1234567890"))
        assertFalse(IndianMobileValidator.isValid("5876543210"))
        assertFalse(IndianMobileValidator.isValid("987654321"))
        assertFalse(IndianMobileValidator.isValid("98765432101"))
        assertFalse(IndianMobileValidator.isValid("abcdefghij"))
        assertNotNull(IndianMobileValidator.validationErrorOrNull("5123456789"))
        assertNull(IndianMobileValidator.validationErrorOrNull("9123456789"))
    }
}
