package com.example

import com.example.data.FreeLibraryPayloadBuilder
import com.example.model.AccessLevel
import com.example.model.FreeLibraryAccessPolicy
import com.example.model.FreeLibraryDefaults
import com.example.model.FreeLibraryMaterial
import com.example.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLibraryPolicyAndPayloadTest {

    @Test
    fun `BA students and Super Admins are eligible while BSc, other, suspended, and guests are blocked`() {
        val baProfiles = listOf(
            UserProfile(userId = "u1", programmePref = "Bachelor of Arts (BA)", accountStatus = "active"),
            UserProfile(userId = "u2", programmePref = "BA", accountStatus = "active"),
            UserProfile(userId = "u3", programmePref = "B.A.", accountStatus = "active"),
            UserProfile(userId = "u4", programmePref = "BA Semester 4", accountStatus = "active")
        )
        baProfiles.forEach { profile ->
            assertTrue(
                "Expected BA eligible for '${profile.programmePref}'",
                FreeLibraryAccessPolicy.isEligibleForFreeLibrary(profile, AccessLevel.REGISTERED_USER)
            )
        }

        val blockedProfiles = listOf(
            UserProfile(userId = "s1", programmePref = "Bachelor of Science (B.Sc.)", accountStatus = "active"),
            UserProfile(userId = "s2", programmePref = "B.Sc.", accountStatus = "active"),
            UserProfile(userId = "s3", programmePref = "BSc Maths", accountStatus = "active"),
            UserProfile(userId = "s4", programmePref = "B.Com", accountStatus = "active"),
            UserProfile(userId = "s5", programmePref = "", accountStatus = "active"),
            UserProfile(userId = "s6", programmePref = "Bachelor of Arts (BA)", accountStatus = "suspended")
        )
        blockedProfiles.forEach { profile ->
            assertFalse(
                "Expected denied for '${profile.programmePref}' status='${profile.accountStatus}'",
                FreeLibraryAccessPolicy.isEligibleForFreeLibrary(profile, AccessLevel.REGISTERED_USER)
            )
        }

        // Guests are never eligible
        assertFalse(
            FreeLibraryAccessPolicy.isEligibleForFreeLibrary(baProfiles.first(), AccessLevel.GUEST)
        )

        // Super Admin is always eligible for preview and management
        assertTrue(
            FreeLibraryAccessPolicy.isEligibleForFreeLibrary(
                UserProfile(userId = "admin", programmePref = "", role = "super_admin", accountStatus = "active"),
                AccessLevel.SUPER_ADMIN
            )
        )
    }

    @Test
    fun `initial BA defaults contain all 9 required subjects and 6 semesters`() {
        val expectedSubjects = listOf(
            "Indian Economy",
            "Macroeconomics",
            "Microeconomics",
            "Political Science",
            "Geography",
            "History",
            "Sociology",
            "English Literature",
            "Education"
        )
        val actualNames = FreeLibraryDefaults.INITIAL_SUBJECTS.map { it.name }
        assertEquals(expectedSubjects, actualNames)
        assertEquals(9, FreeLibraryDefaults.INITIAL_SUBJECTS.map { it.id }.toSet().size)

        assertEquals(6, FreeLibraryDefaults.INITIAL_SEMESTERS.size)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), FreeLibraryDefaults.INITIAL_SEMESTERS.map { it.semesterNumber })
        assertEquals(6, FreeLibraryDefaults.INITIAL_SEMESTERS.map { it.id }.toSet().size)
    }

    @Test
    fun `Firestore payload builders match strict rules schema with zero id or shadow keys`() {
        val semPayload = FreeLibraryPayloadBuilder.buildSemesterCreatePayload(
            name = "Semester 1",
            semesterNumber = 1L,
            sortOrder = 1L,
            enabled = true,
            timestampValue = "TS"
        )
        assertEquals(
            setOf("name", "semesterNumber", "sortOrder", "enabled", "createdAt", "updatedAt"),
            semPayload.keys
        )
        assertFalse(semPayload.containsKey("id"))

        val subjPayload = FreeLibraryPayloadBuilder.buildSubjectCreatePayload(
            name = "Indian Economy",
            subtitle = "Study material • PDF / Online",
            description = "BA Indian Economy notes",
            medium = "English Medium",
            sortOrder = 1L,
            enabled = true,
            timestampValue = "TS"
        )
        assertEquals(
            setOf("name", "subtitle", "description", "medium", "sortOrder", "enabled", "createdAt", "updatedAt"),
            subjPayload.keys
        )
        assertFalse(subjPayload.containsKey("id"))
        assertFalse(subjPayload.containsKey("priceInr"))

        val matPayload = FreeLibraryPayloadBuilder.buildMaterialCreatePayload(
            subjectId = "fl_subj_indian_economy",
            semesterId = "fl_sem_1",
            subjectName = "Indian Economy",
            semesterName = "Semester 1",
            title = "Unit 1 – Growth & Development",
            description = "Free BA notes",
            storagePath = "r2://edusangam-pdfs/pdfs/fl_mat_01.pdf",
            fileSizeBytes = 120_000L,
            pageCount = 14L,
            sha256Checksum = "abcdef0123456789abcdef0123456789",
            enabled = true,
            uploadedBy = "admin_uid_1",
            timestampValue = "TS"
        )
        assertEquals(
            setOf(
                "subjectId", "semesterId", "subjectName", "semesterName",
                "title", "description", "storagePath", "fileSizeBytes", "pageCount",
                "sha256Checksum", "enabled", "uploadedBy", "createdAt", "updatedAt"
            ),
            matPayload.keys
        )
        assertFalse(matPayload.containsKey("id"))
        assertFalse(matPayload.containsKey("priceInr"))

        // Metadata update payload preserves createdAt by omitting it
        val metaUpdate = FreeLibraryPayloadBuilder.buildMaterialMetadataUpdatePayload(
            subjectId = "fl_subj_history",
            semesterId = "fl_sem_2",
            subjectName = "History",
            semesterName = "Semester 2",
            title = "Updated Title",
            description = "Updated description",
            enabled = false,
            timestampValue = "TS2"
        )
        assertFalse(metaUpdate.containsKey("createdAt"))
        assertEquals("Updated Title", metaUpdate["title"])
        assertEquals(false, metaUpdate["enabled"])
    }

    @Test
    fun `reader adapter marks material completely free and builds free_library R2 download URL`() {
        val freeMat = FreeLibraryMaterial(
            id = "fl_mat_econ_u1",
            subjectId = "fl_subj_indian_economy",
            semesterId = "fl_sem_1",
            subjectName = "Indian Economy",
            semesterName = "Semester 1",
            title = "Indian Economy Unit 1",
            description = "Complete revision PDF",
            storagePath = "r2://edusangam-pdfs/pdfs/fl_mat_econ_u1.pdf",
            fileSizeBytes = 250_000L,
            pageCount = 22L,
            sha256Checksum = "0123456789abcdef0123456789abcdef",
            enabled = true,
            uploadedBy = "admin_1"
        )
        val adapted = freeMat.toReaderStudyMaterial()
        assertEquals("fl_mat_econ_u1", adapted.id)
        assertEquals(0L, adapted.priceInr)
        assertTrue(adapted.isFree)
        assertEquals("FREE_LIBRARY", adapted.category)
        assertEquals("r2://edusangam-pdfs/pdfs/fl_mat_econ_u1.pdf", adapted.storagePath)

        val url = FreeLibraryDefaults.buildMaterialDownloadQueryUrl(
            "https://edusangam-payment.rishabhsoni962.workers.dev/",
            "fl_mat_econ_u1"
        )
        assertEquals(
            "https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=fl_mat_econ_u1&source=free_library",
            url
        )
    }
}
