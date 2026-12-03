package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.UserProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.edusangamSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "edusangam_session_prefs"
)

/**
 * Device-local DataStore persistence for the current Single Active Session token per Firebase UID.
 * Storing this locally ensures that if the app is killed or offline while another device logs in
 * (or Super Admin executes Force Logout), the stale device detects the mismatch on next launch
 * instead of silently hijacking the newer session.
 */
class SessionPreferencesStore(context: Context) {
    private val appContext = context.applicationContext

    private fun keyForUid(uid: String): Preferences.Key<String> {
        val safeUid = uid.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        return stringPreferencesKey("local_session_$safeUid")
    }

    suspend fun getLocalSessionId(uid: String): String? {
        if (uid.isBlank()) return null
        val key = keyForUid(uid)
        return runCatching {
            appContext.edusangamSessionDataStore.data
                .map { prefs -> prefs[key]?.takeIf { it.isNotBlank() } }
                .first()
        }.getOrNull()
    }

    suspend fun saveLocalSessionId(uid: String, sessionId: String) {
        if (uid.isBlank() || sessionId.isBlank()) return
        val key = keyForUid(uid)
        runCatching {
            appContext.edusangamSessionDataStore.edit { prefs ->
                prefs[key] = sessionId
            }
        }
    }

    suspend fun clearLocalSessionId(uid: String) {
        if (uid.isBlank()) return
        val key = keyForUid(uid)
        runCatching {
            appContext.edusangamSessionDataStore.edit { prefs ->
                prefs.remove(key)
            }
        }
    }
}

/**
 * Pure, side-effect-free decision engine for the Single Active Session policy.
 * Handles backward-compatible lazy migration for existing EduSangam users, immediate eviction
 * of older student sessions, Admin Force Logout detection, and Super Admin multi-device exemption.
 */
object SessionDecisionPolicy {

    const val ADMIN_FORCE_LOGOUT_MESSAGE =
        "Your session was signed out by the administrator. Please sign in again with Google."

    fun buildOtherDeviceSignOutMessage(otherDeviceName: String): String {
        val cleanDevice = otherDeviceName.trim()
        return if (cleanDevice.isNotBlank()) {
            "You were signed out because your account was logged in on another device ($cleanDevice). Only one active session is allowed at a time."
        } else {
            "You were signed out because your account was logged in on another device. Only one active session is allowed at a time."
        }
    }

    sealed interface ColdStartDecision {
        data class Suspended(val profile: UserProfile) : ColdStartDecision
        data class SuperAdminResume(val needsLazyModeStamp: Boolean) : ColdStartDecision
        data class ResumeExistingSession(val sessionId: String) : ColdStartDecision
        data class EstablishNewSession(
            val isLazyMigration: Boolean,
            val tookOverFromDeviceName: String?
        ) : ColdStartDecision
        data class ForceSignOut(
            val reason: String,
            val otherDeviceName: String
        ) : ColdStartDecision
    }

    sealed interface RealtimeSnapshotDecision {
        data object KeepActive : RealtimeSnapshotDecision
        data class Suspended(val profile: UserProfile) : RealtimeSnapshotDecision
        data class ForceSignOut(
            val reason: String,
            val triggeredByOtherDevice: Boolean,
            val otherDeviceName: String
        ) : RealtimeSnapshotDecision
    }

    fun evaluateColdStartSession(
        profile: UserProfile,
        localSessionId: String?,
        currentDeviceId: String,
        isAdminAccount: Boolean,
        isInteractiveFreshSignIn: Boolean
    ): ColdStartDecision {
        if (profile.accountStatus == "suspended" && !isAdminAccount) {
            return ColdStartDecision.Suspended(profile)
        }

        // Super Admins are exempt from Single Active Session eviction for multi-device management
        if (isAdminAccount) {
            return ColdStartDecision.SuperAdminResume(
                needsLazyModeStamp = !profile.isSingleSessionMigrated
            )
        }

        // Explicit interactive Google Sign-In always establishes a new active session on this device
        // (automatically evicting any previously active student device via Firestore real-time listener).
        if (isInteractiveFreshSignIn) {
            val previousDevice = resolveTakenOverDeviceName(profile, currentDeviceId)
            return ColdStartDecision.EstablishNewSession(
                isLazyMigration = !profile.isSingleSessionMigrated,
                tookOverFromDeviceName = previousDevice
            )
        }

        // Non-interactive startup / resume (cached FirebaseAuth user on app launch)
        if (!localSessionId.isNullOrBlank()) {
            if (profile.activeSessionId.isBlank()) {
                return ColdStartDecision.ForceSignOut(
                    reason = ADMIN_FORCE_LOGOUT_MESSAGE,
                    otherDeviceName = ""
                )
            }
            if (profile.activeSessionId != localSessionId) {
                val otherDevice = profile.effectiveActiveDeviceName
                return ColdStartDecision.ForceSignOut(
                    reason = buildOtherDeviceSignOutMessage(otherDevice),
                    otherDeviceName = otherDevice
                )
            }
            return if (profile.isSingleSessionMigrated) {
                ColdStartDecision.ResumeExistingSession(sessionId = localSessionId)
            } else {
                ColdStartDecision.EstablishNewSession(
                    isLazyMigration = true,
                    tookOverFromDeviceName = null
                )
            }
        }

        // localSessionId is null on non-interactive launch:
        // 1) Legacy user upgrading from old device-binding version -> silently lazily migrate in place!
        if (!profile.isSingleSessionMigrated) {
            return ColdStartDecision.EstablishNewSession(
                isLazyMigration = true,
                tookOverFromDeviceName = null
            )
        }

        // 2) Already migrated account whose activeSessionId was cleared by Admin Force Logout -> sign out
        if (profile.activeSessionId.isBlank()) {
            return ColdStartDecision.ForceSignOut(
                reason = ADMIN_FORCE_LOGOUT_MESSAGE,
                otherDeviceName = ""
            )
        }

        // 3) Already migrated account active on a DIFFERENT device -> do not silently hijack on cold start
        if (profile.activeDeviceId.isNotBlank() && profile.activeDeviceId != currentDeviceId) {
            val otherDevice = profile.effectiveActiveDeviceName
            return ColdStartDecision.ForceSignOut(
                reason = buildOtherDeviceSignOutMessage(otherDevice),
                otherDeviceName = otherDevice
            )
        }

        // 4) Same active device after local app-data clear -> re-establish session cleanly
        return ColdStartDecision.EstablishNewSession(
            isLazyMigration = false,
            tookOverFromDeviceName = null
        )
    }

    fun evaluateRealtimeProfileSnapshot(
        profile: UserProfile,
        localSessionId: String?,
        isAdminAccount: Boolean
    ): RealtimeSnapshotDecision {
        // Super Admins are exempt from multi-device eviction
        if (isAdminAccount) {
            return RealtimeSnapshotDecision.KeepActive
        }

        if (profile.accountStatus == "suspended") {
            return RealtimeSnapshotDecision.Suspended(profile)
        }

        if (profile.activeSessionId.isBlank()) {
            return RealtimeSnapshotDecision.ForceSignOut(
                reason = ADMIN_FORCE_LOGOUT_MESSAGE,
                triggeredByOtherDevice = false,
                otherDeviceName = ""
            )
        }

        if (!localSessionId.isNullOrBlank() && profile.activeSessionId != localSessionId) {
            val otherDevice = profile.effectiveActiveDeviceName
            return RealtimeSnapshotDecision.ForceSignOut(
                reason = buildOtherDeviceSignOutMessage(otherDevice),
                triggeredByOtherDevice = true,
                otherDeviceName = otherDevice
            )
        }

        return RealtimeSnapshotDecision.KeepActive
    }

    private fun resolveTakenOverDeviceName(profile: UserProfile, currentDeviceId: String): String? {
        if (profile.activeSessionId.isBlank()) return null
        if (profile.activeDeviceId.isNotBlank() && profile.activeDeviceId != currentDeviceId) {
            return profile.effectiveActiveDeviceName.ifBlank { "another device" }
        }
        if (!profile.isSingleSessionMigrated &&
            profile.registeredDeviceId.isNotBlank() &&
            profile.registeredDeviceId != currentDeviceId
        ) {
            return profile.registeredDeviceName.ifBlank { "previous device" }
        }
        return null
    }
}
