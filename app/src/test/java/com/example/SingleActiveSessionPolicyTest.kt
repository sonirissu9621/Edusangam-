package com.example

import com.example.data.SessionDecisionPolicy
import com.example.model.EduSangamConstants
import com.example.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleActiveSessionPolicyTest {

    private fun legacyStudentProfile(
        registeredDeviceId: String = "dev_legacy_phone_a",
        registeredDeviceName: String = "Samsung Galaxy A52 (Android 13)",
        activeSessionId: String = "legacy_session_token_1234",
        accountStatus: String = "active"
    ): UserProfile = UserProfile(
        userId = "uid_existing_student",
        email = "student@example.com",
        fullName = "Existing Student",
        role = "student",
        registeredDeviceId = registeredDeviceId,
        registeredDeviceName = registeredDeviceName,
        deviceResetCount = 1,
        activeSessionId = activeSessionId,
        activeDeviceId = "",
        activeDeviceName = "",
        sessionMode = "",
        accountStatus = accountStatus
    )

    private fun migratedStudentProfile(
        activeSessionId: String = "sess_active_device_b_9999",
        activeDeviceId: String = "dev_phone_b",
        activeDeviceName: String = "OnePlus Nord CE 4 (Android 14)",
        accountStatus: String = "active"
    ): UserProfile = UserProfile(
        userId = "uid_migrated_student",
        email = "student2@example.com",
        fullName = "Migrated Student",
        role = "student",
        registeredDeviceId = "dev_legacy_phone_a",
        registeredDeviceName = "Samsung Galaxy A52 (Android 13)",
        deviceResetCount = 0,
        activeSessionId = activeSessionId,
        activeDeviceId = activeDeviceId,
        activeDeviceName = activeDeviceName,
        sessionMode = EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE,
        accountStatus = accountStatus
    )

    @Test
    fun legacyExistingStudent_onDifferentDevice_lazilyMigratesWithoutDeviceBlock() {
        val legacy = legacyStudentProfile()
        assertFalse(legacy.isSingleSessionMigrated)

        val decision = SessionDecisionPolicy.evaluateColdStartSession(
            profile = legacy,
            localSessionId = null,
            currentDeviceId = "dev_brand_new_phone_b",
            isAdminAccount = false,
            isInteractiveFreshSignIn = false
        )

        assertTrue(decision is SessionDecisionPolicy.ColdStartDecision.EstablishNewSession)
        val establish = decision as SessionDecisionPolicy.ColdStartDecision.EstablishNewSession
        assertTrue(establish.isLazyMigration)
        assertNull(establish.tookOverFromDeviceName)
    }

    @Test
    fun migratedStudent_coldStartSameSession_resumesExistingSession() {
        val profile = migratedStudentProfile()
        assertTrue(profile.isSingleSessionMigrated)

        val decision = SessionDecisionPolicy.evaluateColdStartSession(
            profile = profile,
            localSessionId = "sess_active_device_b_9999",
            currentDeviceId = "dev_phone_b",
            isAdminAccount = false,
            isInteractiveFreshSignIn = false
        )

        assertEquals(
            SessionDecisionPolicy.ColdStartDecision.ResumeExistingSession("sess_active_device_b_9999"),
            decision
        )
    }

    @Test
    fun migratedStudent_coldStartOnKilledOldDevice_detectsTakeoverAndForcesSignOut() {
        val profile = migratedStudentProfile(
            activeSessionId = "sess_phone_b_new",
            activeDeviceId = "dev_phone_b",
            activeDeviceName = "OnePlus Nord CE 4 (Android 14)"
        )

        val decision = SessionDecisionPolicy.evaluateColdStartSession(
            profile = profile,
            localSessionId = "sess_phone_a_old",
            currentDeviceId = "dev_phone_a",
            isAdminAccount = false,
            isInteractiveFreshSignIn = false
        )

        assertTrue(decision is SessionDecisionPolicy.ColdStartDecision.ForceSignOut)
        val forceOut = decision as SessionDecisionPolicy.ColdStartDecision.ForceSignOut
        assertEquals("OnePlus Nord CE 4 (Android 14)", forceOut.otherDeviceName)
        assertTrue(forceOut.reason.contains("OnePlus Nord CE 4 (Android 14)"))
    }

    @Test
    fun migratedStudent_coldStartAfterAdminForceLogout_returnsAdminForceLogoutReason() {
        val profile = migratedStudentProfile(
            activeSessionId = "",
            activeDeviceId = "",
            activeDeviceName = ""
        )

        val decision = SessionDecisionPolicy.evaluateColdStartSession(
            profile = profile,
            localSessionId = "sess_phone_a_old",
            currentDeviceId = "dev_phone_a",
            isAdminAccount = false,
            isInteractiveFreshSignIn = false
        )

        assertTrue(decision is SessionDecisionPolicy.ColdStartDecision.ForceSignOut)
        val forceOut = decision as SessionDecisionPolicy.ColdStartDecision.ForceSignOut
        assertEquals(SessionDecisionPolicy.ADMIN_FORCE_LOGOUT_MESSAGE, forceOut.reason)
        assertEquals("", forceOut.otherDeviceName)
    }

    @Test
    fun interactiveFreshSignInOnDeviceB_establishesNewSessionAndReportsTakeover() {
        val profile = migratedStudentProfile(
            activeSessionId = "sess_phone_a_active",
            activeDeviceId = "dev_phone_a",
            activeDeviceName = "Samsung Galaxy A52 (Android 13)"
        )

        val decision = SessionDecisionPolicy.evaluateColdStartSession(
            profile = profile,
            localSessionId = null,
            currentDeviceId = "dev_phone_b",
            isAdminAccount = false,
            isInteractiveFreshSignIn = true
        )

        assertTrue(decision is SessionDecisionPolicy.ColdStartDecision.EstablishNewSession)
        val establish = decision as SessionDecisionPolicy.ColdStartDecision.EstablishNewSession
        assertFalse(establish.isLazyMigration)
        assertEquals("Samsung Galaxy A52 (Android 13)", establish.tookOverFromDeviceName)
    }

    @Test
    fun realtimeSnapshot_whenAnotherDeviceReplacesActiveSession_immediatelyEvictsStudent() {
        val updatedProfile = migratedStudentProfile(
            activeSessionId = "sess_phone_b_new",
            activeDeviceId = "dev_phone_b",
            activeDeviceName = "Pixel 8a (Android 15)"
        )

        val decision = SessionDecisionPolicy.evaluateRealtimeProfileSnapshot(
            profile = updatedProfile,
            localSessionId = "sess_phone_a_old",
            isAdminAccount = false
        )

        assertTrue(decision is SessionDecisionPolicy.RealtimeSnapshotDecision.ForceSignOut)
        val forceOut = decision as SessionDecisionPolicy.RealtimeSnapshotDecision.ForceSignOut
        assertTrue(forceOut.triggeredByOtherDevice)
        assertEquals("Pixel 8a (Android 15)", forceOut.otherDeviceName)
        assertTrue(forceOut.reason.contains("Pixel 8a (Android 15)"))
    }

    @Test
    fun realtimeSnapshot_whenAdminClearsActiveSession_immediatelySignsOutStudent() {
        val clearedProfile = migratedStudentProfile(
            activeSessionId = "",
            activeDeviceId = "",
            activeDeviceName = ""
        )

        val decision = SessionDecisionPolicy.evaluateRealtimeProfileSnapshot(
            profile = clearedProfile,
            localSessionId = "sess_phone_a_old",
            isAdminAccount = false
        )

        assertTrue(decision is SessionDecisionPolicy.RealtimeSnapshotDecision.ForceSignOut)
        val forceOut = decision as SessionDecisionPolicy.RealtimeSnapshotDecision.ForceSignOut
        assertFalse(forceOut.triggeredByOtherDevice)
        assertEquals(SessionDecisionPolicy.ADMIN_FORCE_LOGOUT_MESSAGE, forceOut.reason)
    }

    @Test
    fun superAdmin_isExemptFromMultiDeviceEvictionOnColdStartAndRealtime() {
        val adminProfile = migratedStudentProfile(
            activeSessionId = "sess_admin_tablet",
            activeDeviceId = "dev_admin_tablet",
            activeDeviceName = "Galaxy Tab S9"
        ).copy(
            email = "rishabhsoni962@gmail.com",
            role = "super_admin"
        )

        val coldStart = SessionDecisionPolicy.evaluateColdStartSession(
            profile = adminProfile,
            localSessionId = "sess_admin_phone_different",
            currentDeviceId = "dev_admin_phone",
            isAdminAccount = true,
            isInteractiveFreshSignIn = false
        )
        assertEquals(
            SessionDecisionPolicy.ColdStartDecision.SuperAdminResume(needsLazyModeStamp = false),
            coldStart
        )

        val realtime = SessionDecisionPolicy.evaluateRealtimeProfileSnapshot(
            profile = adminProfile.copy(activeSessionId = ""),
            localSessionId = "sess_admin_phone_different",
            isAdminAccount = true
        )
        assertEquals(SessionDecisionPolicy.RealtimeSnapshotDecision.KeepActive, realtime)
    }

    @Test
    fun suspendedStudent_isBlockedOnColdStartAndRealtime() {
        val suspended = migratedStudentProfile(accountStatus = "suspended")

        val coldStart = SessionDecisionPolicy.evaluateColdStartSession(
            profile = suspended,
            localSessionId = suspended.activeSessionId,
            currentDeviceId = suspended.activeDeviceId,
            isAdminAccount = false,
            isInteractiveFreshSignIn = false
        )
        assertTrue(coldStart is SessionDecisionPolicy.ColdStartDecision.Suspended)

        val realtime = SessionDecisionPolicy.evaluateRealtimeProfileSnapshot(
            profile = suspended,
            localSessionId = suspended.activeSessionId,
            isAdminAccount = false
        )
        assertTrue(realtime is SessionDecisionPolicy.RealtimeSnapshotDecision.Suspended)
    }
}
