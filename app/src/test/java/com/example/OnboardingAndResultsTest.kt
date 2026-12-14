package com.example

import com.example.data.AuResultsHtmlParser
import com.example.data.AuResultsPortalConfig
import com.example.data.OnboardingConfig
import com.example.data.OnboardingDecisionPolicy
import com.example.data.OnboardingFileStore
import com.example.data.OnboardingStateRecord
import com.example.model.EduSangamConstants
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.ui.screens.BaAcademicFilterHelper
import com.example.ui.screens.ImportantUpdateCategory
import com.example.ui.screens.ImportantUpdateClassifier
import com.example.ui.screens.OnboardingSlideCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OnboardingAndResultsTest {

    @Test
    fun firstLaunch_withNoMarker_mustShowOnboarding() {
        assertTrue(
            OnboardingDecisionPolicy.shouldShowOnboarding(
                markerRecord = null,
                prefsInstallId = null,
                prefsCompletedVersion = null,
                currentOnboardingVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION
            )
        )
    }

    @Test
    fun subsequentLaunch_sameInstallAndCurrentVersion_skipsOnboarding() {
        val record = OnboardingStateRecord(
            installId = "install-abc-123",
            completedOnboardingVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION,
            completedAppVersionCode = 14,
            completedAtEpochMs = 1_700_000_000_000L
        )
        assertFalse(
            OnboardingDecisionPolicy.shouldShowOnboarding(
                markerRecord = record,
                prefsInstallId = "install-abc-123",
                prefsCompletedVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION,
                currentOnboardingVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION
            )
        )
    }

    @Test
    fun reinstallAfterUninstall_evenIfSharedPrefsRestored_mustShowOnboarding() {
        assertTrue(
            OnboardingDecisionPolicy.shouldShowOnboarding(
                markerRecord = null,
                prefsInstallId = "old-install-id",
                prefsCompletedVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION,
                currentOnboardingVersion = OnboardingConfig.CURRENT_ONBOARDING_VERSION
            )
        )
    }

    @Test
    fun appVersionUpdate_withHigherOnboardingVersion_triggersOnboardingOnceAgain() {
        val oldRecord = OnboardingStateRecord(
            installId = "install-xyz-789",
            completedOnboardingVersion = 1,
            completedAppVersionCode = 14,
            completedAtEpochMs = 1_700_000_000_000L
        )
        assertTrue(
            OnboardingDecisionPolicy.shouldShowOnboarding(
                markerRecord = oldRecord,
                prefsInstallId = "install-xyz-789",
                prefsCompletedVersion = 1,
                currentOnboardingVersion = 2
            )
        )

        val upgradedRecord = oldRecord.copy(completedOnboardingVersion = 2, completedAppVersionCode = 15)
        assertFalse(
            OnboardingDecisionPolicy.shouldShowOnboarding(
                markerRecord = upgradedRecord,
                prefsInstallId = "install-xyz-789",
                prefsCompletedVersion = 2,
                currentOnboardingVersion = 2
            )
        )
    }

    @Test
    fun fileStore_persistsCompletenessAndDetectsWipeOnReinstall() {
        val tempDir = Files.createTempDirectory("edusangam_onboarding_test").toFile()
        try {
            val store = OnboardingFileStore(tempDir)
            assertNull(store.readRecord())

            val saved = OnboardingStateRecord(
                installId = "inst-001",
                completedOnboardingVersion = 1,
                completedAppVersionCode = 14,
                completedAtEpochMs = 1_735_000_000_000L
            )
            store.writeRecord(saved)

            val loaded = store.readRecord()
            assertNotNull(loaded)
            assertEquals("inst-001", loaded?.installId)
            assertEquals(1, loaded?.completedOnboardingVersion)
            assertEquals(14, loaded?.completedAppVersionCode)

            // Simulate uninstall wiping noBackupFilesDir
            tempDir.listFiles()?.forEach { it.delete() }
            assertNull(store.readRecord())
            assertTrue(
                OnboardingDecisionPolicy.shouldShowOnboarding(
                    markerRecord = store.readRecord(),
                    prefsInstallId = "inst-001",
                    prefsCompletedVersion = 1,
                    currentOnboardingVersion = 1
                )
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun auResultsPortalConfig_allowsOfficialAuAndEighteenPixelsUrlsAndRejectsUntrusted() {
        assertTrue(AuResultsPortalConfig.isOfficialAuResultUrl(AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuResultUrl(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuResultUrl(AuResultsPortalConfig.OFFICIAL_UNIVERSITY_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuResultUrl("https://uoa.eighteenpixels.com/student/result/marksheet"))

        assertFalse(AuResultsPortalConfig.isOfficialAuResultUrl("javascript:alert(1)"))
        assertFalse(AuResultsPortalConfig.isOfficialAuResultUrl("file:///etc/passwd"))
        assertFalse(AuResultsPortalConfig.isOfficialAuResultUrl("https://fake-allduniv.example.com/result"))
        assertFalse(AuResultsPortalConfig.isOfficialAuResultUrl(""))
    }

    @Test
    fun auResultsHtmlParser_parsesLiveTableRowsAndPrioritizesBaWithoutFabricating() {
        val sampleOfficialHtml = """
            <html>
              <body>
                <table>
                  <tr><th>S.No.</th><th>Examination</th><th>Session</th><th>Declaration Date</th><th>Action</th></tr>
                  <tr>
                    <td>1</td>
                    <td>M.B.A. II Semester Examination Result</td>
                    <td>2025-26</td>
                    <td>10-07-2026</td>
                    <td><a href="https://uoa.eighteenpixels.com/student/result/semester">Check</a></td>
                  </tr>
                  <tr>
                    <td>2</td>
                    <td>B.A. II Semester (NEP) Examination Result</td>
                    <td>2025-26</td>
                    <td>12-07-2026</td>
                    <td><a href="https://uoa.eighteenpixels.com/student/result/semester">View Result</a></td>
                  </tr>
                  <tr>
                    <td>3</td>
                    <td>B.Sc. Part II Annual Result</td>
                    <td>2025-26</td>
                    <td>08-07-2026</td>
                    <td><a href="/result/view">View</a></td>
                  </tr>
                </table>
              </body>
            </html>
        """.trimIndent()

        val parsed = AuResultsHtmlParser.parseAnnouncements(sampleOfficialHtml)
        assertEquals(3, parsed.size)
        // BA result must be prioritized first
        assertTrue(parsed[0].isBaRelated)
        assertTrue(parsed[0].title.contains("B.A. II Semester"))
        assertEquals("2025-26", parsed[0].session)
        assertEquals("12-07-2026", parsed[0].declaredDate)
        assertEquals("https://uoa.eighteenpixels.com/student/result/semester", parsed[0].detailUrl)

        // M.B.A. and B.Sc. must NOT be misclassified as BA
        assertFalse(parsed[1].isBaRelated)
        assertFalse(parsed[2].isBaRelated)

        // Blank HTML returns empty list (never fabricates)
        assertTrue(AuResultsHtmlParser.parseAnnouncements("").isEmpty())
    }

    @Test
    fun baSyllabusFilter_returnsOnlyBaSyllabusMatchingHierarchy() {
        val subjects = listOf(
            Subject(id = "sub_hist", programmeId = EduSangamConstants.PROG_BA_ID, academicYearId = "y1", semesterId = "s1", name = "Ancient History"),
            Subject(id = "sub_pol", programmeId = EduSangamConstants.PROG_BA_ID, academicYearId = "y1", semesterId = "s2", name = "Political Science")
        )
        val materials = listOf(
            StudyMaterial(
                id = "m1",
                programmeId = EduSangamConstants.PROG_BA_ID,
                academicYearId = "y1",
                semesterId = "s1",
                subjectId = "sub_hist",
                category = "SYLLABUS",
                title = "Ancient History Sem 1 Official Syllabus",
                isFree = true,
                priceInr = 0L
            ),
            StudyMaterial(
                id = "m2",
                programmeId = EduSangamConstants.PROG_BA_ID,
                academicYearId = "y1",
                semesterId = "s2",
                subjectId = "sub_pol",
                category = "NOTES",
                title = "Political Science Unit 1 Notes",
                isFree = false,
                priceInr = 49L
            ),
            StudyMaterial(
                id = "m3",
                programmeId = EduSangamConstants.PROG_BSC_ID,
                academicYearId = "y1_bsc",
                semesterId = "s1_bsc",
                subjectId = "sub_phy",
                category = "SYLLABUS",
                title = "Physics B.Sc. Syllabus",
                isFree = true,
                priceInr = 0L
            )
        )

        val allBaSyllabus = BaAcademicFilterHelper.filterBaSyllabus(
            materials = materials,
            selectedYearId = null,
            selectedSemesterId = null,
            selectedSubjectId = null,
            subjects = subjects,
            query = ""
        )
        assertEquals(1, allBaSyllabus.size)
        assertEquals("m1", allBaSyllabus.first().id)

        val filteredMismatch = BaAcademicFilterHelper.filterBaSyllabus(
            materials = materials,
            selectedYearId = "y1",
            selectedSemesterId = "s2",
            selectedSubjectId = null,
            subjects = subjects,
            query = ""
        )
        assertTrue(filteredMismatch.isEmpty())
    }

    @Test
    fun importantUpdateClassifier_categorizesNoticesAccurately() {
        assertEquals(
            ImportantUpdateCategory.ADMIT_CARD,
            ImportantUpdateClassifier.classify("BA Semester Admit Card Released", "Download your hall ticket now")
        )
        assertEquals(
            ImportantUpdateCategory.RESULTS,
            ImportantUpdateClassifier.classify("BA Part II Result Declared", "Check marksheet on AU portal")
        )
        assertEquals(
            ImportantUpdateCategory.EXAMS,
            ImportantUpdateClassifier.classify("BA Examination Time Table 2026", "Updated exam schedule attached")
        )
        assertEquals(
            ImportantUpdateCategory.ACADEMIC,
            ImportantUpdateClassifier.classify("New BA History Notes Published", "Revised syllabus and study notes", "PDF")
        )
        assertEquals(
            ImportantUpdateCategory.UNIVERSITY,
            ImportantUpdateClassifier.classify("University Holiday Notice", "Campus offices closed on Monday")
        )
    }

    @Test
    fun onboardingSlideCatalog_containsExactlyFourBaOnlySlides() {
        val slides = OnboardingSlideCatalog.slides
        assertEquals(4, slides.size)
        assertEquals("Our Series, Your Exam!", slides[0].title)
        assertEquals("Everything in One Place", slides[1].title)
        assertEquals("Learn More, Pay Nothing!", slides[2].title)
        assertEquals("Your Academic Journey Starts Here!", slides[3].title)

        val allText = slides.joinToString(" ") { s ->
            listOf(s.badge, s.title, s.description, s.tagline)
                .plus(s.points.flatMap { listOf(it.title, it.subtitle) })
                .joinToString(" ")
        }.lowercase()

        assertFalse("Onboarding must not advertise B.Sc.", allText.contains("b.sc") || allText.contains("bsc"))
        assertFalse("Onboarding must not advertise B.Com.", allText.contains("b.com") || allText.contains("bcom"))
        assertFalse("Onboarding must not advertise online classes", allText.contains("online class"))
    }
}
