package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Separate data models for the BA-only "Free Study Material Library".
 * Stored in dedicated Firestore collections:
 * - /free_library_semesters/{semesterId}
 * - /free_library_subjects/{subjectId}
 * - /free_library_materials/{materialId}
 *
 * Completely isolated from paid `study_materials`, `transactions`, and `/users/{uid}/purchases`.
 */

@Keep
@IgnoreExtraProperties
data class FreeLibrarySemester(
    @DocumentId val id: String = "",
    val name: String = "",
    val semesterNumber: Long = 1L,
    val sortOrder: Long = 1L,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FreeLibrarySubject(
    @DocumentId val id: String = "",
    val name: String = "",
    val subtitle: String = FreeLibraryDefaults.DEFAULT_SUBJECT_SUBTITLE,
    val description: String = "",
    val medium: String = FreeLibraryDefaults.DEFAULT_MEDIUM,
    val sortOrder: Long = 1L,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FreeLibraryMaterial(
    @DocumentId val id: String = "",
    val subjectId: String = "",
    val semesterId: String = "",
    val subjectName: String = "",
    val semesterName: String = "",
    val title: String = "",
    val description: String = "",
    val storagePath: String = "",
    val fileSizeBytes: Long = 0L,
    val pageCount: Long = 1L,
    val sha256Checksum: String = "",
    val enabled: Boolean = true,
    val uploadedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /**
     * Lightweight read-only adapter so Free Study Material PDFs open directly inside
     * the existing in-app SecurePdfReaderScreen (with FLAG_SECURE, watermark, zoom/pan,
     * landscape/full-screen, and personal PDF Highlights & Annotations) without ever
     * touching paid `study_materials` or `purchases` collections.
     */
    fun toReaderStudyMaterial(): StudyMaterial = StudyMaterial(
        id = id,
        universityId = EduSangamConstants.UOA_UNIVERSITY_ID,
        programmeId = EduSangamConstants.PROG_BA_ID,
        academicYearId = "",
        semesterId = semesterId,
        subjectId = subjectId,
        productId = "",
        category = "FREE_LIBRARY",
        storagePath = storagePath,
        title = title,
        description = description.ifBlank { "$subjectName • $semesterName • Free Study Material" },
        priceInr = 0L,
        materialType = "FREE_LIBRARY",
        isFree = true,
        examYear = semesterName,
        pageCount = pageCount.coerceAtLeast(1L),
        fileSizeBytes = fileSizeBytes.coerceAtLeast(1L),
        chunkCount = 1L,
        sha256Checksum = sha256Checksum,
        published = enabled,
        uploadedBy = uploadedBy,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

/**
 * Pure access policy matching server-side Firestore Rules (`isBaStudent()`) and
 * Cloudflare Worker (`isBaStudentProgrammePref`) so BA-only access is enforced
 * identically across UI, Firestore, and Cloudflare R2.
 */
object FreeLibraryAccessPolicy {
    private val NON_BA_SCIENCE_REGEX = Regex("""(b\.?\s?sc|science)""", RegexOption.IGNORE_CASE)
    private val BA_PROGRAMME_REGEX = Regex(
        """(bachelor of arts|\(ba\)|^ba$|^ba[^a-z]|[^a-z]ba$|[^a-z]ba[^a-z]|b\.a\.?)""",
        RegexOption.IGNORE_CASE
    )

    fun isBaProgrammePref(programmePref: String?): Boolean {
        val normalized = programmePref?.trim().orEmpty()
        if (normalized.isBlank()) return false
        if (NON_BA_SCIENCE_REGEX.containsMatchIn(normalized)) return false
        return BA_PROGRAMME_REGEX.containsMatchIn(normalized)
    }

    fun isEligibleForFreeLibrary(
        profile: UserProfile?,
        accessLevel: AccessLevel
    ): Boolean {
        if (accessLevel == AccessLevel.SUPER_ADMIN) return true
        if (accessLevel != AccessLevel.REGISTERED_USER) return false
        val user = profile ?: return false
        if (!user.accountStatus.equals("active", ignoreCase = true)) return false
        return isBaProgrammePref(user.programmePref)
    }
}

/**
 * Initial BA Semesters (1–6) and the 9 core BA subjects for Free Study Material Library.
 * Admins can seed these with one click, edit/disable them, or add new subjects & semesters.
 */
object FreeLibraryDefaults {
    const val COLLECTION_SEMESTERS = "free_library_semesters"
    const val COLLECTION_SUBJECTS = "free_library_subjects"
    const val COLLECTION_MATERIALS = "free_library_materials"
    const val DEFAULT_MEDIUM = "English Medium"
    const val DEFAULT_SUBJECT_SUBTITLE = "Study material • PDF / Online"

    data class DefaultSemesterSpec(
        val id: String,
        val name: String,
        val semesterNumber: Long,
        val sortOrder: Long
    )

    data class DefaultSubjectSpec(
        val id: String,
        val name: String,
        val subtitle: String,
        val description: String,
        val medium: String,
        val sortOrder: Long
    )

    val INITIAL_SEMESTERS: List<DefaultSemesterSpec> = (1L..6L).map { num ->
        DefaultSemesterSpec(
            id = "fl_sem_$num",
            name = "Semester $num",
            semesterNumber = num,
            sortOrder = num
        )
    }

    val INITIAL_SUBJECTS: List<DefaultSubjectSpec> = listOf(
        DefaultSubjectSpec(
            id = "fl_subj_indian_economy",
            name = "Indian Economy",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Indian Economy free study notes, concepts, and unit-wise PDFs.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 1L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_macroeconomics",
            name = "Macroeconomics",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Macroeconomics free study notes, national income, monetary & fiscal policy PDFs.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 2L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_microeconomics",
            name = "Microeconomics",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Microeconomics free study notes, demand-supply, consumer & market theory PDFs.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 3L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_political_science",
            name = "Political Science",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Political Science free study notes covering political theory, constitution & governance.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 4L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_geography",
            name = "Geography",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Geography free study materials covering physical, human, and Indian geography.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 5L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_history",
            name = "History",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA History free study materials across Ancient, Medieval, and Modern Indian History.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 6L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_sociology",
            name = "Sociology",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Sociology free study materials on Indian society, thinkers, and social change.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 7L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_english_literature",
            name = "English Literature",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA English Literature free poetry, drama, prose summaries, and critical analyses.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 8L
        ),
        DefaultSubjectSpec(
            id = "fl_subj_education",
            name = "Education",
            subtitle = DEFAULT_SUBJECT_SUBTITLE,
            description = "BA Education free study notes on educational philosophy, psychology, and Indian education.",
            medium = DEFAULT_MEDIUM,
            sortOrder = 9L
        )
    )

    fun buildMaterialDownloadQueryUrl(workerBaseUrl: String, materialId: String): String {
        val cleanBase = workerBaseUrl.trim().trimEnd('/')
        val encodedId = java.net.URLEncoder.encode(materialId.trim(), "UTF-8")
        return "$cleanBase/api/pdfs/download?materialId=$encodedId&source=free_library"
    }
}
