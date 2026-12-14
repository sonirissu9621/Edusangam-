package com.example

import com.example.data.OnboardingConfig
import com.example.data.OnboardingDecisionPolicy
import com.example.data.OnboardingFileStore
import com.example.data.OnboardingStateRecord
import com.example.ui.screens.AuResultsPortalConfig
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
        // Simulates Android uninstall wiping noBackupFilesDir while restored prefs still exist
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
    fun auResultsPortalConfig_allowsOfficialAuUrlsAndRejectsUntrustedSchemes() {
        assertTrue(AuResultsPortalConfig.isOfficialAuUrl(AuResultsPortalConfig.OFFICIAL_RESULTS_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuUrl(AuResultsPortalConfig.OFFICIAL_SAMARTH_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuUrl(AuResultsPortalConfig.OFFICIAL_UNIVERSITY_URL))
        assertTrue(AuResultsPortalConfig.isOfficialAuUrl("https://www.allduniv.ac.in/student/result"))

        assertFalse(AuResultsPortalConfig.isOfficialAuUrl("javascript:alert(1)"))
        assertFalse(AuResultsPortalConfig.isOfficialAuUrl("file:///etc/passwd"))
        assertFalse(AuResultsPortalConfig.isOfficialAuUrl("https://fake-allduniv.example.com/result"))
        assertFalse(AuResultsPortalConfig.isOfficialAuUrl(""))
    }

    @Test
    fun onboardingSlideCatalog_containsExactlyFourBaOnlySlides() {
        val slides = OnboardingSlideCatalog.slides
        assertEquals(4, slides.size)
        assertEquals("Our Series, Your Exam!", slides[0].title)
        assertEquals("Everything in One Place", slides[1].title)
        assertEquals("Learn More, Pay Nothing!", slides[2].title)
        assertEquals("Your Academic Journey Starts Here!", slides[3].title)

        // Strictly Allahabad University BA students only: never advertise BSc, BCom, or online classes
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
