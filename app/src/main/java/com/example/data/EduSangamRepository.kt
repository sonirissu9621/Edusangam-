package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AcademicYear
import com.example.model.AdminRecord
import com.example.model.DeviceResetRequest
import com.example.model.EduSangamConstants
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.Programme
import com.example.model.SecurityLog
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.SupportContactConfig
import com.example.model.University
import com.example.model.UserProfile
import com.example.model.UserPurchase
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

sealed interface SessionVerificationOutcome {
    data class Verified(
        val profile: UserProfile,
        val sessionId: String,
        val migratedFromLegacy: Boolean = false
    ) : SessionVerificationOutcome
    data class NeedsOnboarding(val email: String, val suggestedName: String) : SessionVerificationOutcome
    data class AccountSuspended(val profile: UserProfile) : SessionVerificationOutcome
    data class SessionSuperseded(
        val reason: String,
        val otherDeviceName: String
    ) : SessionVerificationOutcome
}

class EduSangamRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val databaseId: String = ""
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        databaseId = context.applicationContext.getString(R.string.firestore_database_id)
    )

    private val pdfRestUploader: PdfVaultRestUploader? by lazy {
        val projectId = runCatching { db.app.options.projectId.orEmpty().trim() }.getOrDefault("")
        val resolvedDbId = databaseId.trim()
        if (projectId.isNotBlank() && resolvedDbId.isNotBlank()) {
            PdfVaultRestUploader(auth = auth, projectId = projectId, databaseId = resolvedDbId)
        } else {
            null
        }
    }

    private suspend fun resolveEffectivePdfWorkerUrl(): String {
        val cachedUrl = runCatching {
            db.collection("app_config").document("payment_gateway")
                .get(Source.CACHE).await()
                .getString("paymentWorkerBaseUrl")
                ?.trim()
                .orEmpty()
        }.getOrDefault("")
        val candidate = cachedUrl.trimEnd('/')
        return if (candidate.startsWith("https://")) {
            candidate
        } else {
            EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL
        }
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96).ifBlank { "id_${UUID.randomUUID().toString().take(8)}" }

    private fun <T> Flow<T>.logAndRethrow(op: OperationType, path: String, expectedUid: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == expectedUid) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    // -------------------------------------------------------------------------
    // ADMIN VERIFICATION & ROLE MANAGEMENT
    // -------------------------------------------------------------------------
    suspend fun checkIsSuperAdmin(uid: String, email: String?, emailVerified: Boolean): Boolean {
        if (emailVerified && email.equals(EduSangamConstants.BOOTSTRAPPED_SUPER_ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            val adminDocRef = db.collection("admins").document(uid)
            val snap = withTimeoutOrNull(6_000L) {
                adminDocRef.get().await()
            } ?: runCatching { adminDocRef.get(Source.CACHE).await() }.getOrNull()
            snap?.exists() == true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admins/$uid")
            false
        }
    }

    fun observeAdmins(): Flow<List<AdminRecord>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("admins").snapshots()
                .map { snap -> snap.toObjects(AdminRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logAndRethrow(OperationType.LIST, "admins", uid)
        )
    }

    suspend fun grantAdminRole(targetUid: String, targetEmail: String, displayName: String): Result<Unit> {
        val cleanUid = sanitizeId(targetUid)
        val path = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            val payload = mapOf(
                "email" to targetEmail.trim().take(200),
                "displayName" to displayName.trim().ifBlank { targetEmail }.take(120),
                "grantedBy" to actorUid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("admins").document(cleanUid).set(payload).await()
            // Sync user role field if user doc exists
            val userDoc = db.collection("users").document(cleanUid).get().await()
            if (userDoc.exists()) {
                db.collection("users").document(cleanUid).update(
                    mapOf("role" to "super_admin", "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
            logSecurityEvent(
                userId = cleanUid,
                userEmail = targetEmail,
                eventType = "ADMIN_ROLE_CHANGED",
                deviceId = "admin_console",
                deviceName = "Super Admin Console",
                details = "Super Admin role granted by $actorUid"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeAdminRole(targetUid: String, targetEmail: String): Result<Unit> {
        val cleanUid = sanitizeId(targetUid)
        val path = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            db.collection("admins").document(cleanUid).delete().await()
            val userDoc = db.collection("users").document(cleanUid).get().await()
            if (userDoc.exists()) {
                db.collection("users").document(cleanUid).update(
                    mapOf("role" to "student", "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
            logSecurityEvent(
                userId = cleanUid,
                userEmail = targetEmail,
                eventType = "ADMIN_ROLE_CHANGED",
                deviceId = "admin_console",
                deviceName = "Super Admin Console",
                details = "Admin role revoked by $actorUid"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // USER PROFILE & BACKWARD-COMPATIBLE SINGLE ACTIVE SESSION ENFORCEMENT
    // -------------------------------------------------------------------------
    suspend fun verifyOrEstablishSession(
        device: DeviceIdentity,
        isAdminAccount: Boolean,
        localSessionId: String?,
        isInteractiveFreshSignIn: Boolean
    ): Result<SessionVerificationOutcome> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val uid = currentUser.uid
        val email = currentUser.email.orEmpty().ifBlank { "$uid@edusangam.user" }
        val docRef = db.collection("users").document(uid)

        return try {
            // Bounded server fetch first; fall back to local Firestore cache if network is slow or offline
            val snap = withTimeoutOrNull(8_000L) {
                runCatching { docRef.get(Source.SERVER).await() }.getOrNull()
            } ?: runCatching {
                docRef.get(Source.CACHE).await()
            }.getOrNull() ?: withTimeoutOrNull(5_000L) {
                docRef.get().await()
            } ?: return Result.failure(
                IllegalStateException(
                    "Unable to reach EduSangam servers right now. Please check your internet connection and tap Retry."
                )
            )

            if (!snap.exists()) {
                return Result.success(
                    SessionVerificationOutcome.NeedsOnboarding(
                        email = email,
                        suggestedName = currentUser.displayName.orEmpty().ifBlank { email.substringBefore("@") }
                    )
                )
            }
            val profile = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Unable to read user profile."))

            val decision = SessionDecisionPolicy.evaluateColdStartSession(
                profile = profile,
                localSessionId = localSessionId,
                currentDeviceId = device.deviceIdHash,
                isAdminAccount = isAdminAccount,
                isInteractiveFreshSignIn = isInteractiveFreshSignIn
            )

            when (decision) {
                is SessionDecisionPolicy.ColdStartDecision.Suspended -> {
                    Result.success(SessionVerificationOutcome.AccountSuspended(decision.profile))
                }

                is SessionDecisionPolicy.ColdStartDecision.ForceSignOut -> {
                    Result.success(
                        SessionVerificationOutcome.SessionSuperseded(
                            reason = decision.reason,
                            otherDeviceName = decision.otherDeviceName
                        )
                    )
                }

                is SessionDecisionPolicy.ColdStartDecision.SuperAdminResume -> {
                    // Super Admins are exempt from multi-device eviction.
                    // Never overwrite activeSessionId if another admin device is already active.
                    val sessionId = profile.activeSessionId.ifBlank {
                        "sess_${UUID.randomUUID().toString().replace("-", "").take(24)}"
                    }
                    val adminPatch = linkedMapOf<String, Any>(
                        "lastLoginAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (profile.activeSessionId.isBlank()) {
                        adminPatch["activeSessionId"] = sessionId
                        adminPatch["activeDeviceId"] = device.deviceIdHash
                        adminPatch["activeDeviceName"] = device.deviceDisplayName
                        adminPatch["sessionStartedAt"] = FieldValue.serverTimestamp()
                    }
                    if (decision.needsLazyModeStamp) {
                        adminPatch["sessionMode"] = EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE
                    }
                    val updateTask = docRef.update(adminPatch)
                    withTimeoutOrNull(4_000L) { updateTask.await() }
                    logSecurityEventAsync(
                        userId = uid,
                        userEmail = email,
                        eventType = if (decision.needsLazyModeStamp) "SESSION_MIGRATED" else "LOGIN_VERIFIED",
                        deviceId = device.deviceIdHash,
                        deviceName = device.deviceDisplayName,
                        details = "Super Admin multi-device session verified"
                    )
                    Result.success(
                        SessionVerificationOutcome.Verified(
                            profile = profile.copy(
                                activeSessionId = sessionId,
                                sessionMode = EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE
                            ),
                            sessionId = sessionId,
                            migratedFromLegacy = decision.needsLazyModeStamp
                        )
                    )
                }

                is SessionDecisionPolicy.ColdStartDecision.ResumeExistingSession -> {
                    // Current device already holds the active session -> lightweight login timestamp refresh only
                    val touchTask = docRef.update(
                        mapOf(
                            "lastLoginAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    withTimeoutOrNull(4_000L) { touchTask.await() }
                    logSecurityEventAsync(
                        userId = uid,
                        userEmail = email,
                        eventType = "LOGIN_VERIFIED",
                        deviceId = device.deviceIdHash,
                        deviceName = device.deviceDisplayName,
                        details = "Single active session resumed on authorized device"
                    )
                    Result.success(
                        SessionVerificationOutcome.Verified(
                            profile = profile,
                            sessionId = decision.sessionId,
                            migratedFromLegacy = false
                        )
                    )
                }

                is SessionDecisionPolicy.ColdStartDecision.EstablishNewSession -> {
                    // Partial update ONLY: preserves ALL existing user fields, legacy device fields,
                    // purchases subcollection, transactions, support chats, and roles untouched!
                    val newSessionId = "sess_${UUID.randomUUID().toString().replace("-", "").take(24)}"
                    val sessionUpdateTask = docRef.update(
                        mapOf(
                            "activeSessionId" to newSessionId,
                            "activeDeviceId" to device.deviceIdHash,
                            "activeDeviceName" to device.deviceDisplayName,
                            "sessionStartedAt" to FieldValue.serverTimestamp(),
                            "sessionMode" to EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE,
                            "lastLoginAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    withTimeoutOrNull(6_000L) { sessionUpdateTask.await() }

                    val eventType = when {
                        decision.isLazyMigration -> "SESSION_MIGRATED"
                        !decision.tookOverFromDeviceName.isNullOrBlank() -> "SESSION_TAKEN_OVER"
                        else -> "SESSION_STARTED"
                    }
                    val details = when {
                        decision.isLazyMigration && !decision.tookOverFromDeviceName.isNullOrBlank() ->
                            "Migrated legacy user to Single Active Session and took over from ${decision.tookOverFromDeviceName}"
                        decision.isLazyMigration ->
                            "Lazily migrated legacy user to Single Active Session without modifying existing data"
                        !decision.tookOverFromDeviceName.isNullOrBlank() ->
                            "New device session replaced previous active session on ${decision.tookOverFromDeviceName}"
                        else ->
                            "Single Active Session established"
                    }
                    logSecurityEventAsync(
                        userId = uid,
                        userEmail = email,
                        eventType = eventType,
                        deviceId = device.deviceIdHash,
                        deviceName = device.deviceDisplayName,
                        details = details.take(490)
                    )
                    Result.success(
                        SessionVerificationOutcome.Verified(
                            profile = profile.copy(
                                activeSessionId = newSessionId,
                                activeDeviceId = device.deviceIdHash,
                                activeDeviceName = device.deviceDisplayName,
                                sessionMode = EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE
                            ),
                            sessionId = newSessionId,
                            migratedFromLegacy = decision.isLazyMigration
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun completeStudentRegistration(
        fullName: String,
        phone: String,
        programmePref: String,
        device: DeviceIdentity,
        isAdminAccount: Boolean
    ): Result<SessionVerificationOutcome.Verified> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val uid = currentUser.uid
        val email = currentUser.email.orEmpty().ifBlank { "$uid@edusangam.user" }
        val cleanName = fullName.trim().take(120)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Full name is required."))
        }
        val sessionId = "sess_${UUID.randomUUID().toString().replace("-", "").take(24)}"
        val role = if (isAdminAccount) "super_admin" else "student"

        val cleanPhone = if (isAdminAccount) {
            val normalized = com.example.model.IndianMobileValidator.normalizeTenDigit(phone)
            if (com.example.model.IndianMobileValidator.isValid(normalized)) normalized else phone.trim().take(30)
        } else {
            val mobileError = com.example.model.IndianMobileValidator.validationErrorOrNull(phone)
            if (mobileError != null) {
                return Result.failure(IllegalArgumentException(mobileError))
            }
            com.example.model.IndianMobileValidator.normalizeTenDigit(phone)
        }
        val cleanProgramme = programmePref.trim().take(60)

        return try {
            val restUploader = pdfRestUploader
            if (restUploader != null && restUploader.isConfigured) {
                val commitRes = restUploader.createUserProfileViaRest(
                    uid = uid,
                    email = email,
                    fullName = cleanName,
                    phone = cleanPhone,
                    programmePref = cleanProgramme,
                    role = role,
                    registeredDeviceId = device.deviceIdHash,
                    registeredDeviceName = device.deviceDisplayName,
                    activeSessionId = sessionId
                )
                val outcome = commitRes.getOrElse { err ->
                    return Result.failure(err)
                }
                if (outcome == PdfVaultRestUploader.UserProfileCommitResult.ALREADY_EXISTS) {
                    // Profile already exists on server (e.g. prior retry) -> establish active session safely
                    val existingCheck = verifyOrEstablishSession(
                        device = device,
                        isAdminAccount = isAdminAccount,
                        localSessionId = null,
                        isInteractiveFreshSignIn = true
                    )
                    return existingCheck.fold(
                        onSuccess = { inspected ->
                            when (inspected) {
                                is SessionVerificationOutcome.Verified -> Result.success(inspected)
                                is SessionVerificationOutcome.AccountSuspended -> Result.failure(
                                    IllegalStateException("This account has been suspended by the administrator.")
                                )
                                is SessionVerificationOutcome.SessionSuperseded -> Result.failure(
                                    IllegalStateException(inspected.reason)
                                )
                                is SessionVerificationOutcome.NeedsOnboarding -> Result.failure(
                                    IllegalStateException("Unable to verify existing profile. Please tap Confirm again.")
                                )
                            }
                        },
                        onFailure = { err -> Result.failure(err) }
                    )
                }
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to email.take(200),
                    "fullName" to cleanName,
                    "phone" to cleanPhone.takeIf { it.isNotBlank() },
                    "programmePref" to cleanProgramme.takeIf { it.isNotBlank() },
                    "role" to role,
                    "accountStatus" to "active",
                    "registeredDeviceId" to device.deviceIdHash,
                    "registeredDeviceName" to device.deviceDisplayName,
                    "activeSessionId" to sessionId,
                    "activeDeviceId" to device.deviceIdHash,
                    "activeDeviceName" to device.deviceDisplayName,
                    "sessionStartedAt" to FieldValue.serverTimestamp(),
                    "sessionMode" to EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE,
                    "deviceResetCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }

                val written = withTimeoutOrNull(12_000L) {
                    db.collection("users").document(uid).set(payload).await()
                    true
                } ?: return Result.failure(
                    IllegalStateException(
                        "Registration timed out while contacting the server. Please check your internet connection and tap Confirm again."
                    )
                )
                if (!written) {
                    return Result.failure(IllegalStateException("Registration failed. Please retry."))
                }
            }

            logSecurityEventAsync(
                userId = uid,
                userEmail = email,
                eventType = "SESSION_STARTED",
                deviceId = device.deviceIdHash,
                deviceName = device.deviceDisplayName,
                details = "Initial account registration and Single Active Session initialized"
            )
            val createdProfile = UserProfile(
                id = uid,
                userId = uid,
                email = email,
                fullName = cleanName,
                phone = cleanPhone,
                programmePref = cleanProgramme,
                role = role,
                accountStatus = "active",
                registeredDeviceId = device.deviceIdHash,
                registeredDeviceName = device.deviceDisplayName,
                activeSessionId = sessionId,
                activeDeviceId = device.deviceIdHash,
                activeDeviceName = device.deviceDisplayName,
                sessionMode = EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE,
                deviceResetCount = 0L
            )
            Result.success(SessionVerificationOutcome.Verified(createdProfile, sessionId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid")
            Result.failure(e)
        }
    }

    /**
     * Super Admin Force Logout: clears the user's active session token and stamps `sessionRevokedAt`
     * so both the real-time Android session listener and Cloudflare Worker immediately terminate
     * active access without deleting or altering any profile data, purchases, or payment records.
     */
    suspend fun forceLogoutUserSession(
        targetUid: String,
        targetEmail: String
    ): Result<Unit> {
        val cleanUid = sanitizeId(targetUid)
        return try {
            val adminUid = requireUserId()
            db.collection("users").document(cleanUid).update(
                mapOf(
                    "activeSessionId" to "",
                    "activeDeviceId" to "",
                    "activeDeviceName" to "",
                    "sessionRevokedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logSecurityEvent(
                userId = cleanUid,
                userEmail = targetEmail.ifBlank { "$cleanUid@edusangam.user" },
                eventType = "SESSION_FORCE_LOGGED_OUT",
                deviceId = "admin_console",
                deviceName = "Super Admin Console",
                details = "Super Admin $adminUid forced immediate session sign-out"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$cleanUid")
            Result.failure(e)
        }
    }

    fun logSessionRevokedByOtherDeviceBestEffort(
        userId: String,
        userEmail: String,
        device: DeviceIdentity,
        otherDeviceName: String
    ) {
        val details = if (otherDeviceName.isNotBlank()) {
            "Automatically signed out after login on $otherDeviceName"
        } else {
            "Automatically signed out after login on another device"
        }
        logSecurityEventAsync(
            userId = userId,
            userEmail = userEmail,
            eventType = "SESSION_REVOKED_BY_OTHER_DEVICE",
            deviceId = device.deviceIdHash,
            deviceName = device.deviceDisplayName,
            details = details.take(490)
        )
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(userId).snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    else null
                }
                .logAndRethrow(OperationType.GET, "users/$userId", uid)
        )
    }

    suspend fun updateOwnProfile(fullName: String, phone: String, programmePref: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = fullName.trim().take(120)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Name cannot be empty."))
        return try {
            val updated = withTimeoutOrNull(12_000L) {
                db.collection("users").document(uid).update(
                    mapOf(
                        "fullName" to cleanName,
                        "phone" to phone.trim().take(30),
                        "programmePref" to programmePref.trim().take(60),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                true
            } ?: return Result.failure(
                IllegalStateException("Profile update timed out. Please check your internet connection and retry.")
            )
            if (updated) Result.success(Unit) else Result.failure(IllegalStateException("Profile update failed."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    fun observeAllUsersForAdmin(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "users", uid)
        )
    }

    suspend fun setUserAccountStatus(targetUid: String, status: String): Result<Unit> {
        val cleanUid = sanitizeId(targetUid)
        return try {
            requireUserId()
            db.collection("users").document(cleanUid).update(
                mapOf(
                    "accountStatus" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$cleanUid")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // DEVICE RESET REQUESTS & SECURITY LOGS
    // -------------------------------------------------------------------------
    suspend fun submitDeviceResetRequest(
        currentDeviceId: String,
        requestedDevice: DeviceIdentity,
        reason: String
    ): Result<Unit> {
        val currentUser = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanReason = reason.trim().take(400)
        if (cleanReason.length < 3) return Result.failure(IllegalArgumentException("Please enter a brief reason (at least 3 characters)."))
        val reqId = "drr_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val email = currentUser.email.orEmpty().ifBlank { "${currentUser.uid}@edusangam.user" }
        val payload = mapOf(
            "userId" to currentUser.uid,
            "userEmail" to email.take(200),
            "currentDeviceId" to currentDeviceId.take(128).takeIf { it.isNotBlank() },
            "requestedDeviceId" to requestedDevice.deviceIdHash,
            "requestedDeviceName" to requestedDevice.deviceDisplayName,
            "reason" to cleanReason,
            "status" to "PENDING",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        return try {
            val saved = withTimeoutOrNull(12_000L) {
                db.collection("device_reset_requests").document(reqId).set(payload).await()
                true
            } ?: return Result.failure(
                IllegalStateException("Request timed out due to slow network or busy server. Please retry.")
            )
            if (!saved) {
                return Result.failure(IllegalStateException("Failed to submit device reset request."))
            }
            logSecurityEventAsync(
                userId = currentUser.uid,
                userEmail = email,
                eventType = "DEVICE_RESET_REQUESTED",
                deviceId = requestedDevice.deviceIdHash,
                deviceName = requestedDevice.deviceDisplayName,
                details = "Requested device reset: $cleanReason".take(490)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "device_reset_requests/$reqId")
            Result.failure(e)
        }
    }

    fun observeAllDeviceResetRequests(): Flow<List<DeviceResetRequest>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("device_reset_requests").snapshots()
                .map { snap ->
                    snap.toObjects(DeviceResetRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "device_reset_requests", uid)
        )
    }

    suspend fun authorizeDeviceReset(
        targetUid: String,
        targetEmail: String,
        currentResetCount: Long,
        requestId: String? = null
    ): Result<Unit> {
        val cleanUid = sanitizeId(targetUid)
        return try {
            val adminUid = requireUserId()
            val batch = db.batch()
            val userRef = db.collection("users").document(cleanUid)
            batch.update(
                userRef,
                mapOf(
                    "registeredDeviceId" to "",
                    "registeredDeviceName" to "",
                    "activeSessionId" to "",
                    "deviceResetCount" to (currentResetCount + 1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (!requestId.isNullOrBlank()) {
                val reqRef = db.collection("device_reset_requests").document(requestId)
                batch.update(
                    reqRef,
                    mapOf(
                        "status" to "APPROVED",
                        "reviewedBy" to adminUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            logSecurityEvent(
                userId = cleanUid,
                userEmail = targetEmail.ifBlank { "$cleanUid@edusangam.user" },
                eventType = "DEVICE_RESET_AUTHORIZED",
                deviceId = "admin_reset",
                deviceName = "Super Admin Console",
                details = "Super Admin $adminUid authorized single-device reset"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$cleanUid")
            Result.failure(e)
        }
    }

    suspend fun rejectDeviceResetRequest(requestId: String): Result<Unit> {
        val cleanId = sanitizeId(requestId)
        return try {
            val adminUid = requireUserId()
            db.collection("device_reset_requests").document(cleanId).update(
                mapOf(
                    "status" to "REJECTED",
                    "reviewedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "device_reset_requests/$cleanId")
            Result.failure(e)
        }
    }

    private fun logSecurityEventAsync(
        userId: String,
        userEmail: String,
        eventType: String,
        deviceId: String,
        deviceName: String,
        details: String
    ) {
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val payload = mapOf(
            "userId" to sanitizeId(userId),
            "userEmail" to userEmail.ifBlank { "user@edusangam.app" }.take(200),
            "eventType" to eventType,
            "deviceId" to deviceId.take(128),
            "deviceName" to deviceName.take(120),
            "details" to details.take(500),
            "createdAt" to FieldValue.serverTimestamp()
        )
        runCatching {
            db.collection("security_logs").document(logId)
                .set(payload)
                .addOnFailureListener { e ->
                    handleFirestoreError(e, OperationType.CREATE, "security_logs/$logId")
                }
        }
    }

    suspend fun logSecurityEvent(
        userId: String,
        userEmail: String,
        eventType: String,
        deviceId: String,
        deviceName: String,
        details: String
    ) {
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val payload = mapOf(
            "userId" to sanitizeId(userId),
            "userEmail" to userEmail.ifBlank { "user@edusangam.app" }.take(200),
            "eventType" to eventType,
            "deviceId" to deviceId.take(128),
            "deviceName" to deviceName.take(120),
            "details" to details.take(500),
            "createdAt" to FieldValue.serverTimestamp()
        )
        runCatching {
            withTimeoutOrNull(4_000L) {
                db.collection("security_logs").document(logId).set(payload).await()
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.CREATE, "security_logs/$logId")
        }
    }

    fun observeSecurityLogs(forAdmin: Boolean): Flow<List<SecurityLog>> = flow {
        val uid = requireUserId()
        val query = if (forAdmin) {
            db.collection("security_logs")
        } else {
            db.collection("security_logs").whereEqualTo("userId", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(SecurityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                        .take(100)
                }
                .logAndRethrow(OperationType.LIST, "security_logs", uid)
        )
    }

    // -------------------------------------------------------------------------
    // ACADEMIC CATALOG OBSERVATION (RULES-ALIGNED QUERIES)
    // -------------------------------------------------------------------------
    fun observeUniversities(includeHiddenForAdmin: Boolean): Flow<List<University>> = flow {
        val uid = requireUserId()
        val query = if (includeHiddenForAdmin) db.collection("universities")
        else db.collection("universities").whereEqualTo("visible", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(University::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sortOrder }
                }
                .logAndRethrow(OperationType.LIST, "universities", uid)
        )
    }

    fun observeProgrammes(includeHiddenForAdmin: Boolean): Flow<List<Programme>> = flow {
        val uid = requireUserId()
        val query = if (includeHiddenForAdmin) db.collection("programmes")
        else db.collection("programmes").whereEqualTo("visible", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(Programme::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sortOrder }
                }
                .logAndRethrow(OperationType.LIST, "programmes", uid)
        )
    }

    fun observeAcademicYears(includeHiddenForAdmin: Boolean): Flow<List<AcademicYear>> = flow {
        val uid = requireUserId()
        val query = if (includeHiddenForAdmin) db.collection("academic_years")
        else db.collection("academic_years").whereEqualTo("visible", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(AcademicYear::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.yearNumber }
                }
                .logAndRethrow(OperationType.LIST, "academic_years", uid)
        )
    }

    fun observeSemesters(includeHiddenForAdmin: Boolean): Flow<List<Semester>> = flow {
        val uid = requireUserId()
        val query = if (includeHiddenForAdmin) db.collection("semesters")
        else db.collection("semesters").whereEqualTo("visible", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(Semester::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.semesterNumber }
                }
                .logAndRethrow(OperationType.LIST, "semesters", uid)
        )
    }

    fun observeSubjects(includeHiddenForAdmin: Boolean): Flow<List<Subject>> = flow {
        val uid = requireUserId()
        val query = if (includeHiddenForAdmin) db.collection("subjects")
        else db.collection("subjects").whereEqualTo("visible", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(Subject::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .logAndRethrow(OperationType.LIST, "subjects", uid)
        )
    }

    fun observeStudyMaterials(includeUnpublishedForAdmin: Boolean): Flow<List<StudyMaterial>> = flow {
        val uid = requireUserId()
        val query = if (includeUnpublishedForAdmin) db.collection("study_materials")
        else db.collection("study_materials").whereEqualTo("published", true)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(StudyMaterial::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "study_materials", uid)
        )
    }

    // -------------------------------------------------------------------------
    // SUPER ADMIN ACADEMIC STRUCTURE INITIALIZER & CMS CRUD
    // (Seeds ONLY University of Allahabad, BA & B.Sc. Years/Semesters + Coming Soon placeholders;
    //  ZERO invented subjects or fake syllabus PDFs!)
    // -------------------------------------------------------------------------
    suspend fun initializeFirstReleaseStructure(): Result<Unit> {
        return try {
            requireUserId()
            // 1. Universities (ONLY University of Allahabad active!)
            val uoaData = mapOf(
                "name" to "University of Allahabad",
                "location" to "Prayagraj, Uttar Pradesh, India",
                "description" to "First-release official partner syllabus structure for Bachelor of Arts (BA) and Bachelor of Science (B.Sc.) students.",
                "active" to true,
                "comingSoon" to false,
                "visible" to true,
                "sortOrder" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("universities").document(EduSangamConstants.UOA_UNIVERSITY_ID).set(uoaData).await()

            val comingSoonUniversities = listOf(
                Triple("univ_bhu", "Banaras Hindu University (BHU)", "Varanasi, Uttar Pradesh, India"),
                Triple("univ_lu", "University of Lucknow", "Lucknow, Uttar Pradesh, India"),
                Triple("univ_du", "University of Delhi", "New Delhi, India")
            )
            comingSoonUniversities.forEachIndexed { idx, (id, name, loc) ->
                db.collection("universities").document(id).set(
                    mapOf(
                        "name" to name,
                        "location" to loc,
                        "description" to EduSangamConstants.COMING_SOON_TEXT,
                        "active" to false,
                        "comingSoon" to true,
                        "visible" to true,
                        "sortOrder" to (idx + 2L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 2. Programmes under University of Allahabad (ONLY BA & B.Sc. active!)
            val programmes = listOf(
                mapOf(
                    "id" to EduSangamConstants.PROG_BA_ID,
                    "name" to "Bachelor of Arts (BA)",
                    "shortCode" to "BA",
                    "description" to "Undergraduate Humanities, Social Sciences & Languages programme at University of Allahabad.",
                    "active" to true,
                    "comingSoon" to false,
                    "sortOrder" to 1L
                ),
                mapOf(
                    "id" to EduSangamConstants.PROG_BSC_ID,
                    "name" to "Bachelor of Science (B.Sc.)",
                    "shortCode" to "B.Sc.",
                    "description" to "Undergraduate Physical, Mathematical & Life Sciences programme at University of Allahabad.",
                    "active" to true,
                    "comingSoon" to false,
                    "sortOrder" to 2L
                ),
                mapOf(
                    "id" to "prog_uoa_bcom",
                    "name" to "Bachelor of Commerce (B.Com.)",
                    "shortCode" to "B.Com.",
                    "description" to EduSangamConstants.COMING_SOON_TEXT,
                    "active" to false,
                    "comingSoon" to true,
                    "sortOrder" to 3L
                ),
                mapOf(
                    "id" to "prog_uoa_llb",
                    "name" to "Bachelor of Laws (LL.B.)",
                    "shortCode" to "LL.B.",
                    "description" to EduSangamConstants.COMING_SOON_TEXT,
                    "active" to false,
                    "comingSoon" to true,
                    "sortOrder" to 4L
                )
            )
            for (p in programmes) {
                val progId = p["id"] as String
                db.collection("programmes").document(progId).set(
                    mapOf(
                        "universityId" to EduSangamConstants.UOA_UNIVERSITY_ID,
                        "name" to p["name"]!!,
                        "shortCode" to p["shortCode"]!!,
                        "description" to p["description"]!!,
                        "active" to p["active"]!!,
                        "comingSoon" to p["comingSoon"]!!,
                        "visible" to true,
                        "sortOrder" to p["sortOrder"]!!,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 3. Separate Academic Years & Semesters for BA and B.Sc. (No subjects invented!)
            val activeProgs = listOf(
                EduSangamConstants.PROG_BA_ID to "ba",
                EduSangamConstants.PROG_BSC_ID to "bsc"
            )
            for ((progId, prefix) in activeProgs) {
                for (year in 1L..3L) {
                    val yearId = "yr_${prefix}_$year"
                    db.collection("academic_years").document(yearId).set(
                        mapOf(
                            "universityId" to EduSangamConstants.UOA_UNIVERSITY_ID,
                            "programmeId" to progId,
                            "name" to "Year $year",
                            "yearNumber" to year,
                            "visible" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()

                    val semStart = (year - 1) * 2 + 1
                    for (semOffset in 0L..1L) {
                        val semNum = semStart + semOffset
                        val semId = "sem_${prefix}_$semNum"
                        db.collection("semesters").document(semId).set(
                            mapOf(
                                "universityId" to EduSangamConstants.UOA_UNIVERSITY_ID,
                                "programmeId" to progId,
                                "academicYearId" to yearId,
                                "name" to "Semester $semNum",
                                "semesterNumber" to semNum,
                                "visible" to true,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "universities")
            Result.failure(e)
        }
    }

    suspend fun saveUniversity(
        existingId: String?,
        name: String,
        location: String,
        description: String,
        active: Boolean,
        comingSoon: Boolean,
        visible: Boolean,
        sortOrder: Long
    ): Result<Unit> {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "univ_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            requireUserId()
            val ref = db.collection("universities").document(id)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "name" to name.trim().take(160),
                        "location" to location.trim().take(160),
                        "description" to description.trim().take(600),
                        "active" to active,
                        "comingSoon" to comingSoon,
                        "visible" to visible,
                        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "name" to name.trim().take(160),
                        "location" to location.trim().take(160),
                        "description" to description.trim().take(600),
                        "active" to active,
                        "comingSoon" to comingSoon,
                        "visible" to visible,
                        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "universities/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteUniversity(universityId: String): Result<Unit> = safeDelete("universities", universityId)

    suspend fun saveProgramme(
        existingId: String?,
        universityId: String,
        name: String,
        shortCode: String,
        description: String,
        active: Boolean,
        comingSoon: Boolean,
        visible: Boolean,
        sortOrder: Long
    ): Result<Unit> {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "prog_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            requireUserId()
            val ref = db.collection("programmes").document(id)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "universityId" to universityId,
                        "name" to name.trim().take(160),
                        "shortCode" to shortCode.trim().take(24),
                        "description" to description.trim().take(600),
                        "active" to active,
                        "comingSoon" to comingSoon,
                        "visible" to visible,
                        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "universityId" to universityId,
                        "name" to name.trim().take(160),
                        "shortCode" to shortCode.trim().take(24),
                        "description" to description.trim().take(600),
                        "active" to active,
                        "comingSoon" to comingSoon,
                        "visible" to visible,
                        "sortOrder" to sortOrder.coerceIn(0L, 1000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "programmes/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteProgramme(programmeId: String): Result<Unit> = safeDelete("programmes", programmeId)

    suspend fun saveAcademicYear(
        existingId: String?,
        universityId: String,
        programmeId: String,
        name: String,
        yearNumber: Long,
        visible: Boolean
    ): Result<Unit> {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "yr_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            requireUserId()
            val ref = db.collection("academic_years").document(id)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "universityId" to universityId,
                        "programmeId" to programmeId,
                        "name" to name.trim().take(80),
                        "yearNumber" to yearNumber.coerceIn(1L, 10L),
                        "visible" to visible,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "universityId" to universityId,
                        "programmeId" to programmeId,
                        "name" to name.trim().take(80),
                        "yearNumber" to yearNumber.coerceIn(1L, 10L),
                        "visible" to visible,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "academic_years/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteAcademicYear(yearId: String): Result<Unit> = safeDelete("academic_years", yearId)

    suspend fun saveSemester(
        existingId: String?,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        name: String,
        semesterNumber: Long,
        visible: Boolean
    ): Result<Unit> {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "sem_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            requireUserId()
            val ref = db.collection("semesters").document(id)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "universityId" to universityId,
                        "programmeId" to programmeId,
                        "academicYearId" to academicYearId,
                        "name" to name.trim().take(80),
                        "semesterNumber" to semesterNumber.coerceIn(1L, 20L),
                        "visible" to visible,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "universityId" to universityId,
                        "programmeId" to programmeId,
                        "academicYearId" to academicYearId,
                        "name" to name.trim().take(80),
                        "semesterNumber" to semesterNumber.coerceIn(1L, 20L),
                        "visible" to visible,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "semesters/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteSemester(semesterId: String): Result<Unit> = safeDelete("semesters", semesterId)

    /**
     * Switches a programme between Semester-Wise (Semesters 1–6) and Annual / Year-Wise (1 term per year)
     * without deleting any previously uploaded subjects or study materials.
     */
    suspend fun applyProgrammeAcademicMode(
        universityId: String,
        programmeId: String,
        semesterWise: Boolean
    ): Result<Unit> {
        return try {
            requireUserId()
            val prefix = when (programmeId) {
                EduSangamConstants.PROG_BA_ID -> "ba"
                EduSangamConstants.PROG_BSC_ID -> "bsc"
                else -> programmeId.takeLast(8)
            }
            for (year in 1L..3L) {
                val yearId = "yr_${prefix}_$year"
                val yearRef = db.collection("academic_years").document(yearId)
                val existingYear = yearRef.get().await()
                if (!existingYear.exists()) {
                    yearRef.set(
                        mapOf(
                            "universityId" to universityId,
                            "programmeId" to programmeId,
                            "name" to "Year $year",
                            "yearNumber" to year,
                            "visible" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    yearRef.update(
                        mapOf("visible" to true, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }

                // Toggle standard 2-per-year Semesters (Sem 1..6)
                val semStart = (year - 1) * 2 + 1
                for (semOffset in 0L..1L) {
                    val semNum = semStart + semOffset
                    val semId = "sem_${prefix}_$semNum"
                    val semRef = db.collection("semesters").document(semId)
                    val snap = semRef.get().await()
                    if (snap.exists()) {
                        semRef.update(
                            mapOf("visible" to semesterWise, "updatedAt" to FieldValue.serverTimestamp())
                        ).await()
                    } else if (semesterWise) {
                        semRef.set(
                            mapOf(
                                "universityId" to universityId,
                                "programmeId" to programmeId,
                                "academicYearId" to yearId,
                                "name" to "Semester $semNum",
                                "semesterNumber" to semNum,
                                "visible" to true,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }

                // Toggle Annual / Full-Year single term per year
                val annualId = "sem_${prefix}_annual_$year"
                val annualRef = db.collection("semesters").document(annualId)
                val annualSnap = annualRef.get().await()
                if (annualSnap.exists()) {
                    annualRef.update(
                        mapOf("visible" to !semesterWise, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                } else if (!semesterWise) {
                    annualRef.set(
                        mapOf(
                            "universityId" to universityId,
                            "programmeId" to programmeId,
                            "academicYearId" to yearId,
                            "name" to "Year $year (Annual)",
                            "semesterNumber" to year,
                            "visible" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "semesters")
            Result.failure(e)
        }
    }

    /**
     * Switches ONE specific Academic Year (e.g., BA 3rd Year only!) between:
     * - semesterWise = true  -> Has Semesters (shows/creates Semesters for that year, hides Annual term)
     * - semesterWise = false -> No Semesters / Annual (hides all Semesters for that year, ensures 1 Annual container so subjects open directly!)
     */
    suspend fun setAcademicYearMode(
        universityId: String,
        programmeId: String,
        academicYear: AcademicYear,
        semesterWise: Boolean
    ): Result<Unit> {
        return try {
            requireUserId()
            val existingSems = db.collection("semesters")
                .whereEqualTo("academicYearId", academicYear.id)
                .get()
                .await()
                .documents

            val annualDocs = existingSems.filter { doc ->
                val docName = doc.getString("name").orEmpty()
                doc.id.contains("_annual_", ignoreCase = true) ||
                    docName.contains("annual", ignoreCase = true)
            }
            val regularDocs = existingSems.filter { doc ->
                annualDocs.none { it.id == doc.id }
            }

            if (!semesterWise) {
                // Switch THIS year to No Semesters (Annual / Direct Subjects)
                for (doc in regularDocs) {
                    doc.reference.update(
                        mapOf("visible" to false, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
                if (annualDocs.isNotEmpty()) {
                    annualDocs.forEachIndexed { idx, doc ->
                        doc.reference.update(
                            mapOf("visible" to (idx == 0), "updatedAt" to FieldValue.serverTimestamp())
                        ).await()
                    }
                } else {
                    val annualId = "sem_annual_${sanitizeId(academicYear.id)}"
                    db.collection("semesters").document(annualId).set(
                        mapOf(
                            "universityId" to universityId,
                            "programmeId" to programmeId,
                            "academicYearId" to academicYear.id,
                            "name" to "${academicYear.name} (Annual)".take(80),
                            "semesterNumber" to academicYear.yearNumber.coerceIn(1L, 20L),
                            "visible" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                // Switch THIS year to Semester-Wise
                for (doc in annualDocs) {
                    doc.reference.update(
                        mapOf("visible" to false, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
                if (regularDocs.isNotEmpty()) {
                    for (doc in regularDocs) {
                        doc.reference.update(
                            mapOf("visible" to true, "updatedAt" to FieldValue.serverTimestamp())
                        ).await()
                    }
                } else {
                    val semStart = ((academicYear.yearNumber - 1L).coerceAtLeast(0L) * 2L + 1L).coerceIn(1L, 19L)
                    for (offset in 0L..1L) {
                        val semNum = (semStart + offset).coerceIn(1L, 20L)
                        val semId = "sem_${sanitizeId(academicYear.id)}_$semNum"
                        db.collection("semesters").document(semId).set(
                            mapOf(
                                "universityId" to universityId,
                                "programmeId" to programmeId,
                                "academicYearId" to academicYear.id,
                                "name" to "Semester $semNum",
                                "semesterNumber" to semNum,
                                "visible" to true,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "semesters")
            Result.failure(e)
        }
    }

    suspend fun saveSubject(
        existingId: String?,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        semesterId: String,
        name: String,
        subjectCode: String,
        description: String,
        visible: Boolean
    ): Result<Unit> {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "sub_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            requireUserId()
            val ref = db.collection("subjects").document(id)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "universityId" to universityId,
                        "programmeId" to programmeId,
                        "academicYearId" to academicYearId,
                        "semesterId" to semesterId,
                        "name" to name.trim().take(160),
                        "subjectCode" to subjectCode.trim().take(40),
                        "description" to description.trim().take(600),
                        "visible" to visible,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "name" to name.trim().take(160),
                        "subjectCode" to subjectCode.trim().take(40),
                        "description" to description.trim().take(600),
                        "visible" to visible,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "subjects/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteSubject(subjectId: String): Result<Unit> = safeDelete("subjects", subjectId)

    // -------------------------------------------------------------------------
    // SUPER ADMIN PRIVATE PDF VAULT UPLOAD, REPLACE, EDIT & DELETE
    // -------------------------------------------------------------------------
    suspend fun uploadOrReplaceStudyMaterialPdf(
        existingMaterialId: String?,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        semesterId: String,
        subjectId: String,
        title: String,
        description: String,
        priceInr: Long,
        published: Boolean,
        pdfBundle: ValidatedPdfBundle,
        materialType: String = "NOTES",
        isFree: Boolean = false,
        examYear: String = "",
        category: String = "",
        onProgress: (uploadedSteps: Int, totalSteps: Int, statusText: String) -> Unit = { _, _, _ -> }
    ): Result<String> {
        val materialId = existingMaterialId?.takeIf { it.isNotBlank() }
            ?: "mat_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val normalizedType = if (materialType.equals("PYQ", ignoreCase = true)) "PYQ" else "NOTES"
        val normalizedCategory = category.trim().uppercase().take(80).ifBlank { normalizedType }
        val effectiveFree = isFree || priceInr <= 0L
        val effectivePrice = if (effectiveFree) 0L else priceInr.coerceIn(1L, 100000L)
        val cleanExamYear = examYear.trim().take(40)

        return try {
            val adminUid = requireUserId()
            val adminEmail = auth.currentUser?.email.orEmpty().ifBlank { "admin@edusangam.app" }

            val restUploader = pdfRestUploader
            if (restUploader == null || !restUploader.isConfigured) {
                return Result.failure(
                    IllegalStateException("Cloudflare R2 upload configuration is incomplete. Please restart the app and retry.")
                )
            }

            val workerUrl = resolveEffectivePdfWorkerUrl()
            val r2Result = restUploader.uploadStudyMaterialToR2(
                workerBaseUrl = workerUrl,
                materialId = materialId,
                isReplacingExisting = !existingMaterialId.isNullOrBlank(),
                universityId = universityId,
                programmeId = programmeId,
                academicYearId = academicYearId,
                semesterId = semesterId,
                subjectId = subjectId,
                title = title,
                description = description,
                priceInr = effectivePrice,
                published = published,
                pdfBundle = pdfBundle,
                materialType = normalizedType,
                isFree = effectiveFree,
                examYear = cleanExamYear,
                adminUid = adminUid,
                category = normalizedCategory,
                onProgress = onProgress
            )
            if (r2Result.isSuccess) {
                logSecurityEventAsync(
                    userId = adminUid,
                    userEmail = adminEmail,
                    eventType = "PDF_UPLOADED",
                    deviceId = "admin_console",
                    deviceName = "Super Admin Console",
                    details = "${if (existingMaterialId == null) "Uploaded" else "Replaced"} $normalizedType '$title' to Cloudflare R2 (${if (effectiveFree) "FREE" else "₹$effectivePrice"}, ${pdfBundle.pageCount} pages)"
                )
            }
            r2Result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "study_materials/$materialId")
            Result.failure(e)
        }
    }

    suspend fun updateStudyMaterialMetadata(
        materialId: String,
        title: String,
        description: String,
        priceInr: Long,
        published: Boolean,
        materialType: String = "NOTES",
        isFree: Boolean = false,
        examYear: String = "",
        category: String = ""
    ): Result<Unit> {
        val cleanId = sanitizeId(materialId)
        val normalizedType = if (materialType.equals("PYQ", ignoreCase = true)) "PYQ" else "NOTES"
        val normalizedCategory = category.trim().uppercase().take(80).ifBlank { normalizedType }
        val effectiveFree = isFree || priceInr <= 0L
        val effectivePrice = if (effectiveFree) 0L else priceInr.coerceIn(1L, 100000L)
        return try {
            requireUserId()
            db.collection("study_materials").document(cleanId).update(
                mapOf(
                    "title" to title.trim().take(200),
                    "description" to description.trim().take(1000),
                    "priceInr" to effectivePrice,
                    "materialType" to normalizedType,
                    "category" to normalizedCategory,
                    "isFree" to effectiveFree,
                    "examYear" to examYear.trim().take(40),
                    "published" to published,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "study_materials/$cleanId")
            Result.failure(e)
        }
    }

    suspend fun deleteStudyMaterialAndVault(materialId: String): Result<Unit> {
        val cleanId = sanitizeId(materialId)
        return try {
            requireUserId()
            // Best-effort cleanup from Cloudflare R2 vault (safe no-op for legacy Firestore-only PDFs)
            runCatching {
                pdfRestUploader?.deletePdfFromR2BestEffort(resolveEffectivePdfWorkerUrl(), cleanId)
            }
            // Cleanup any legacy Firestore chunks if present
            val chunks = runCatching {
                db.collection("pdf_vault").document(cleanId).collection("chunks").get().await()
            }.getOrNull()
            if (chunks != null) {
                for (doc in chunks.documents) {
                    doc.reference.delete().await()
                }
            }
            db.collection("study_materials").document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "study_materials/$cleanId")
            Result.failure(e)
        }
    }

    /**
     * Unified zero-trust PDF fetcher for the in-app secure reader:
     * - New PDFs (`storagePath` starting with `r2://`): Streams directly from Cloudflare R2 via the
     *   entitlement-gated Worker (`GET /api/pdfs/download`) into an ephemeral app-private cache file.
     * - Legacy PDFs (existing 44 Firestore-stored PDFs): Reads authorized chunks from `pdf_vault`
     *   and reassembles them into private cache with 100% backward compatibility.
     */
    suspend fun fetchAuthorizedPdfFile(
        context: Context,
        material: StudyMaterial,
        onStatus: (String) -> Unit = {}
    ): Result<File> {
        return try {
            requireUserId()
            if (PdfVaultRestUploader.isR2StoragePath(material.storagePath)) {
                val uploader = pdfRestUploader
                    ?: return Result.failure(IllegalStateException("Secure PDF vault client is unavailable."))
                onStatus("Verifying entitlement & loading PDF from secure vault…")
                val outFile = PdfVaultManager.createSecureReaderOutputFile(context, material.id)
                uploader.downloadAuthorizedPdfFromR2(
                    workerBaseUrl = resolveEffectivePdfWorkerUrl(),
                    materialId = material.id,
                    outputFile = outFile
                )
            } else {
                onStatus("Verifying purchase entitlement with backend vault…")
                val chunksResult = fetchAuthorizedPdfChunks(material.id, material.chunkCount)
                chunksResult.fold(
                    onSuccess = { chunks ->
                        onStatus("Decrypting and preparing secure in-app reader…")
                        PdfVaultManager.reassembleToPrivateCache(context, material.id, chunks)
                    },
                    onFailure = { err -> Result.failure(err) }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches legacy authorized PDF chunks via deterministic single-document get() calls.
     * Backend firestore.rules strictly verifies that the caller is Super Admin OR holds
     * a VERIFIED purchase specifically for this materialId!
     */
    suspend fun fetchAuthorizedPdfChunks(materialId: String, chunkCount: Long): Result<List<String>> {
        val cleanId = sanitizeId(materialId)
        return try {
            requireUserId()
            val chunks = mutableListOf<String>()
            val count = chunkCount.coerceIn(1L, 120L).toInt()
            for (i in 0 until count) {
                val doc = db.collection("pdf_vault").document(cleanId)
                    .collection("chunks").document("chunk_$i")
                    .get().await()
                if (!doc.exists()) {
                    return Result.failure(IllegalStateException("Protected PDF chunk #$i is missing from vault."))
                }
                val payload = doc.getString("payloadBase64")
                    ?: return Result.failure(IllegalStateException("Corrupted PDF payload chunk #$i."))
                chunks.add(payload)
            }
            Result.success(chunks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "pdf_vault/$cleanId/chunks")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // INDIVIDUAL PURCHASES, TRANSACTIONS & GATEWAY CONFIGURATION
    // -------------------------------------------------------------------------
    fun observeUserPurchases(userId: String): Flow<List<UserPurchase>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(userId).collection("purchases")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserPurchase::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.isVerifiedPurchase }
                        .sortedByDescending { it.verifiedAt ?: it.purchasedAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "users/$userId/purchases", uid)
        )
    }

    fun observeTransactions(forAdmin: Boolean): Flow<List<PaymentTransaction>> = flow {
        val uid = requireUserId()
        val query = if (forAdmin) {
            db.collection("transactions")
        } else {
            db.collection("transactions").whereEqualTo("userId", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(PaymentTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "transactions", uid)
        )
    }

    fun observePaymentGatewayConfig(): Flow<PaymentGatewayConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("app_config").document(EduSangamConstants.PAYMENT_CONFIG_DOC_ID)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PaymentGatewayConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: PaymentGatewayConfig()
                    } else {
                        PaymentGatewayConfig()
                    }
                }
                .logAndRethrow(OperationType.GET, "app_config/${EduSangamConstants.PAYMENT_CONFIG_DOC_ID}", uid)
        )
    }

    suspend fun savePaymentGatewayConfig(
        merchantName: String,
        paymentInstructions: String,
        cashfreeEnvironment: String = EduSangamConstants.DEFAULT_CASHFREE_ENVIRONMENT,
        paymentWorkerBaseUrl: String = EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
        cloudFunctionsBaseUrl: String = ""
    ): Result<Unit> {
        val path = "app_config/${EduSangamConstants.PAYMENT_CONFIG_DOC_ID}"
        return try {
            requireUserId()
            val normalizedEnv = if (cashfreeEnvironment.equals("SANDBOX", ignoreCase = true)) {
                "SANDBOX"
            } else {
                "PRODUCTION"
            }
            val cleanedWorkerUrl = paymentWorkerBaseUrl.trim().trimEnd('/').take(400)
                .ifBlank { EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL }
            val payload = mapOf(
                "providerName" to "Cashfree PG",
                "merchantName" to merchantName.trim().ifBlank { "EDUSANGAM" }.take(120),
                "publicKeyId" to "",
                "orderCreationUrl" to "",
                "verificationApiUrl" to "",
                "upiMerchantHandle" to "",
                "qrImageBase64" to "",
                "paymentInstructions" to paymentInstructions.trim().take(400),
                "cashfreeEnabled" to true,
                "cashfreeEnvironment" to normalizedEnv,
                "paymentWorkerBaseUrl" to cleanedWorkerUrl,
                "cloudFunctionsBaseUrl" to cloudFunctionsBaseUrl.trim().trimEnd('/').take(400),
                "currency" to "INR",
                "enabled" to false,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document(EduSangamConstants.PAYMENT_CONFIG_DOC_ID).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSupportContactConfig(): Flow<SupportContactConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("app_config").document(EduSangamConstants.SUPPORT_CONFIG_DOC_ID)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(SupportContactConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: SupportContactConfig()
                    } else {
                        SupportContactConfig()
                    }
                }
                .logAndRethrow(OperationType.GET, "app_config/${EduSangamConstants.SUPPORT_CONFIG_DOC_ID}", uid)
        )
    }

    suspend fun saveSupportContactConfig(
        supportEmail: String,
        whatsappNumber: String,
        phoneNumber: String,
        telegramLink: String,
        supportHours: String,
        supportNote: String
    ): Result<Unit> {
        val path = "app_config/${EduSangamConstants.SUPPORT_CONFIG_DOC_ID}"
        return try {
            requireUserId()
            val payload = mapOf(
                "supportEmail" to supportEmail.trim().take(160),
                "whatsappNumber" to whatsappNumber.trim().take(40),
                "phoneNumber" to phoneNumber.trim().take(40),
                "telegramLink" to telegramLink.trim().take(240),
                "supportHours" to supportHours.trim().take(120),
                "supportNote" to supportNote.trim().take(600),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document(EduSangamConstants.SUPPORT_CONFIG_DOC_ID).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }


    suspend fun cancelPendingTransaction(transactionId: String, reason: String): Result<Unit> {
        val cleanTxn = sanitizeId(transactionId)
        return try {
            requireUserId()
            db.collection("transactions").document(cleanTxn).update(
                mapOf(
                    "status" to "CANCELLED",
                    "failureReason" to reason.take(400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "transactions/$cleanTxn")
            Result.failure(e)
        }
    }

    /**
     * Super Admin verifies settled payment and unlocks ONLY the single purchased PDF for that user.
     */
    suspend fun adminVerifyTransactionAndUnlockPdf(txn: PaymentTransaction): Result<Unit> {
        return try {
            val adminUid = requireUserId()
            val batch = db.batch()
            val txnRef = db.collection("transactions").document(txn.id)
            batch.update(
                txnRef,
                mapOf(
                    "status" to "SUCCESS",
                    "verifiedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val purchaseRef = db.collection("users").document(txn.userId)
                .collection("purchases").document(txn.materialId)
            val purchaseId = "PUR_${txn.id}"
            batch.set(
                purchaseRef,
                mapOf(
                    "purchaseId" to purchaseId.take(128),
                    "userId" to txn.userId,
                    "studentUid" to txn.userId,
                    "productId" to txn.productId.ifBlank { txn.materialId }.take(128),
                    "materialId" to txn.materialId,
                    "pdfId" to txn.materialId,
                    "materialTitle" to txn.materialTitle.take(200),
                    "subjectName" to txn.subjectName.take(160),
                    "programmeName" to txn.programmeName.take(160),
                    "transactionId" to txn.id,
                    "gatewayPaymentId" to txn.gatewayReference.ifBlank { txn.cfPaymentId }.take(160),
                    "amountInr" to txn.amountInr,
                    "amount" to txn.amountInr,
                    "currency" to txn.currency.ifBlank { "INR" },
                    "paymentStatus" to "SUCCESS",
                    "verifiedBy" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "verifiedAt" to FieldValue.serverTimestamp(),
                    "purchasedAt" to FieldValue.serverTimestamp()
                )
            )
            val notifId = "pay_verified_${txn.id}".take(120)
            val notifRef = db.collection("users").document(txn.userId)
                .collection("notifications").document(notifId)
            batch.set(
                notifRef,
                mapOf(
                    "notificationId" to notifId,
                    "userId" to txn.userId,
                    "title" to "Payment Verified & PDF Unlocked",
                    "message" to "Your payment of ₹${txn.amountInr} for '${txn.materialTitle}' has been verified. Open it anytime in My Purchases or My Library.",
                    "audienceType" to "PAYMENT",
                    "destinationType" to "PDF",
                    "destinationId" to txn.materialId,
                    "destinationLabel" to txn.materialTitle.take(160),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            logSecurityEvent(
                userId = txn.userId,
                userEmail = txn.userEmail,
                eventType = "PAYMENT_VERIFIED",
                deviceId = "admin_console",
                deviceName = "Super Admin Console",
                details = "Verified ${txn.id} (₹${txn.amountInr}) and unlocked PDF ${txn.materialId}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "transactions/${txn.id}")
            Result.failure(e)
        }
    }

    suspend fun adminRejectTransaction(transactionId: String, reason: String): Result<Unit> {
        val cleanId = sanitizeId(transactionId)
        return try {
            requireUserId()
            db.collection("transactions").document(cleanId).update(
                mapOf(
                    "status" to "FAILED",
                    "failureReason" to reason.trim().ifBlank { "Payment verification failed." }.take(400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "transactions/$cleanId")
            Result.failure(e)
        }
    }

    private suspend fun safeDelete(collection: String, docId: String): Result<Unit> {
        val cleanId = sanitizeId(docId)
        return try {
            requireUserId()
            db.collection(collection).document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "$collection/$cleanId")
            Result.failure(e)
        }
    }
}
