package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceIdentity
import com.example.data.EduSangamRepository
import com.example.data.SessionDecisionPolicy
import com.example.data.SessionPreferencesStore
import com.example.data.SessionVerificationOutcome
import com.example.model.AccessLevel
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SessionStatus {
    data object Checking : SessionStatus
    data class NeedsRegistration(val email: String, val suggestedName: String) : SessionStatus
    data class Active(
        val profile: UserProfile,
        val accessLevel: AccessLevel,
        val sessionId: String
    ) : SessionStatus
    data class ForceSignedOut(val reason: String) : SessionStatus
    data class Suspended(val profile: UserProfile) : SessionStatus
    data class Error(val message: String) : SessionStatus
}

data class SessionUiState(
    val status: SessionStatus = SessionStatus.Checking,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null
)

class SessionViewModel(
    private val repository: EduSangamRepository,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val currentUserId: String,
    private val currentEmail: String?,
    private val emailVerified: Boolean,
    private val deviceIdentity: DeviceIdentity,
    private val isInteractiveFreshSignIn: Boolean
) : ViewModel() {

    private val _uiState = MutableStateFlow(SessionUiState())
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    private var activeSessionId: String? = null
    private var isVerifiedAdmin: Boolean = false
    private var verificationJob: Job? = null
    private var profileWatcherJob: Job? = null

    init {
        verifySession()
    }

    fun verifySession() {
        verificationJob?.cancel()
        verificationJob = viewModelScope.launch {
            _uiState.update { it.copy(status = SessionStatus.Checking, feedbackMessage = null) }
            val outcomeResult = withTimeoutOrNull(15_000L) {
                val adminFlag = repository.checkIsSuperAdmin(currentUserId, currentEmail, emailVerified)
                isVerifiedAdmin = adminFlag
                val storedSessionId = sessionPreferencesStore.getLocalSessionId(currentUserId)
                repository.verifyOrEstablishSession(
                    device = deviceIdentity,
                    isAdminAccount = adminFlag,
                    localSessionId = storedSessionId,
                    isInteractiveFreshSignIn = isInteractiveFreshSignIn
                )
            }
            if (outcomeResult == null) {
                _uiState.update {
                    it.copy(
                        status = SessionStatus.Error(
                            "Verification timed out due to slow or unstable internet. Please check your connection and tap Retry."
                        )
                    )
                }
                return@launch
            }
            outcomeResult
                .onSuccess { outcome ->
                    when (outcome) {
                        is SessionVerificationOutcome.NeedsOnboarding -> {
                            _uiState.update {
                                it.copy(
                                    status = SessionStatus.NeedsRegistration(
                                        email = outcome.email,
                                        suggestedName = outcome.suggestedName
                                    )
                                )
                            }
                        }
                        is SessionVerificationOutcome.AccountSuspended -> {
                            _uiState.update {
                                it.copy(status = SessionStatus.Suspended(outcome.profile))
                            }
                        }
                        is SessionVerificationOutcome.SessionSuperseded -> {
                            activeSessionId = null
                            sessionPreferencesStore.clearLocalSessionId(currentUserId)
                            _uiState.update {
                                it.copy(status = SessionStatus.ForceSignedOut(outcome.reason))
                            }
                        }
                        is SessionVerificationOutcome.Verified -> {
                            activeSessionId = outcome.sessionId
                            if (!isVerifiedAdmin) {
                                sessionPreferencesStore.saveLocalSessionId(currentUserId, outcome.sessionId)
                            }
                            val accessLevel = if (isVerifiedAdmin) AccessLevel.SUPER_ADMIN else AccessLevel.REGISTERED_USER
                            _uiState.update {
                                it.copy(
                                    status = SessionStatus.Active(
                                        profile = outcome.profile,
                                        accessLevel = accessLevel,
                                        sessionId = outcome.sessionId
                                    )
                                )
                            }
                            startContinuousSessionWatch()
                        }
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(status = SessionStatus.Error(e.localizedMessage ?: "Failed to verify active session."))
                    }
                }
        }
    }

    fun completeRegistration(fullName: String, phone: String, programmePref: String) {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, feedbackMessage = null) }
            try {
                val result = withTimeoutOrNull(20_000L) {
                    repository.completeStudentRegistration(
                        fullName = fullName,
                        phone = phone,
                        programmePref = programmePref,
                        device = deviceIdentity,
                        isAdminAccount = isVerifiedAdmin
                    )
                }
                if (result == null) {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = "Registration timed out while contacting the server. Please check your internet connection and tap Confirm again."
                        )
                    }
                    return@launch
                }
                result.onSuccess { verified ->
                    activeSessionId = verified.sessionId
                    if (!isVerifiedAdmin) {
                        sessionPreferencesStore.saveLocalSessionId(currentUserId, verified.sessionId)
                    }
                    val accessLevel = if (isVerifiedAdmin) AccessLevel.SUPER_ADMIN else AccessLevel.REGISTERED_USER
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = null,
                            status = SessionStatus.Active(
                                profile = verified.profile,
                                accessLevel = accessLevel,
                                sessionId = verified.sessionId
                            )
                        )
                    }
                    startContinuousSessionWatch()
                }.onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = e.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Registration failed. Please check your internet and try again."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isSubmitting = false) }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        feedbackMessage = e.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Registration failed. Please try again."
                    )
                }
            }
        }
    }

    fun updateProfile(fullName: String, phone: String, programmePref: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, feedbackMessage = null) }
            repository.updateOwnProfile(fullName, phone, programmePref)
                .onSuccess {
                    _uiState.update {
                        it.copy(isSubmitting = false, feedbackMessage = "Profile updated successfully.")
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(isSubmitting = false, feedbackMessage = e.localizedMessage ?: "Profile update failed.")
                    }
                }
        }
    }

    suspend fun clearLocalSessionForSignOut() {
        profileWatcherJob?.cancel()
        activeSessionId = null
        sessionPreferencesStore.clearLocalSessionId(currentUserId)
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    /**
     * Continuously monitors the user's Firestore profile to immediately sign out the student's
     * old device if another device logs in or if Super Admin triggers Force Logout.
     * Super Admins are exempt so they can manage EduSangam across multiple devices simultaneously.
     */
    private fun startContinuousSessionWatch() {
        profileWatcherJob?.cancel()
        profileWatcherJob = viewModelScope.launch {
            repository.observeUserProfile(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w("SessionVM", "Profile watch interrupted", firestoreError ?: error)
                }
                .collect { profile ->
                    if (profile == null) return@collect
                    val expectedSession = activeSessionId
                    when (
                        val decision = SessionDecisionPolicy.evaluateRealtimeProfileSnapshot(
                            profile = profile,
                            localSessionId = expectedSession,
                            isAdminAccount = isVerifiedAdmin
                        )
                    ) {
                        is SessionDecisionPolicy.RealtimeSnapshotDecision.Suspended -> {
                            _uiState.update { it.copy(status = SessionStatus.Suspended(decision.profile)) }
                        }
                        is SessionDecisionPolicy.RealtimeSnapshotDecision.ForceSignOut -> {
                            if (decision.triggeredByOtherDevice) {
                                repository.logSessionRevokedByOtherDeviceBestEffort(
                                    userId = currentUserId,
                                    userEmail = currentEmail.orEmpty().ifBlank { profile.email },
                                    device = deviceIdentity,
                                    otherDeviceName = decision.otherDeviceName
                                )
                            }
                            activeSessionId = null
                            sessionPreferencesStore.clearLocalSessionId(currentUserId)
                            _uiState.update {
                                it.copy(status = SessionStatus.ForceSignedOut(decision.reason))
                            }
                            profileWatcherJob?.cancel()
                        }
                        SessionDecisionPolicy.RealtimeSnapshotDecision.KeepActive -> {
                            val accessLevel = if (isVerifiedAdmin) AccessLevel.SUPER_ADMIN else AccessLevel.REGISTERED_USER
                            _uiState.update {
                                it.copy(
                                    status = SessionStatus.Active(
                                        profile = profile,
                                        accessLevel = accessLevel,
                                        sessionId = expectedSession ?: profile.activeSessionId
                                    )
                                )
                            }
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        verificationJob?.cancel()
        profileWatcherJob?.cancel()
    }
}
