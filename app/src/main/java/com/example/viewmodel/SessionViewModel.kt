package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceIdentity
import com.example.data.DeviceRegistrationOutcome
import com.example.data.EduSangamRepository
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
    data class DeviceBlocked(
        val registeredDeviceName: String,
        val registeredDeviceId: String,
        val profile: UserProfile
    ) : SessionStatus
    data class SessionRevoked(val reason: String) : SessionStatus
    data class Suspended(val profile: UserProfile) : SessionStatus
    data class Error(val message: String) : SessionStatus
}

data class SessionUiState(
    val status: SessionStatus = SessionStatus.Checking,
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
    val resetRequestSubmitted: Boolean = false
)

class SessionViewModel(
    private val repository: EduSangamRepository,
    private val currentUserId: String,
    private val currentEmail: String?,
    private val emailVerified: Boolean,
    private val deviceIdentity: DeviceIdentity
) : ViewModel() {

    private val _uiState = MutableStateFlow(SessionUiState())
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    private var activeSessionId: String? = null
    private var isVerifiedAdmin: Boolean = false
    private var verificationJob: Job? = null
    private var profileWatcherJob: Job? = null

    init {
        verifySessionAndDevice()
    }

    fun verifySessionAndDevice() {
        verificationJob?.cancel()
        verificationJob = viewModelScope.launch {
            _uiState.update { it.copy(status = SessionStatus.Checking, feedbackMessage = null) }
            val outcomeResult = withTimeoutOrNull(15_000L) {
                val adminFlag = repository.checkIsSuperAdmin(currentUserId, currentEmail, emailVerified)
                isVerifiedAdmin = adminFlag
                repository.verifyOrInspectUserDevice(deviceIdentity, adminFlag)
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
                        is DeviceRegistrationOutcome.NeedsOnboarding -> {
                            _uiState.update {
                                it.copy(
                                    status = SessionStatus.NeedsRegistration(
                                        email = outcome.email,
                                        suggestedName = outcome.suggestedName
                                    )
                                )
                            }
                        }
                        is DeviceRegistrationOutcome.DeviceMismatch -> {
                            _uiState.update {
                                it.copy(
                                    status = SessionStatus.DeviceBlocked(
                                        registeredDeviceName = outcome.registeredDeviceName,
                                        registeredDeviceId = outcome.registeredDeviceId,
                                        profile = outcome.profile
                                    )
                                )
                            }
                        }
                        is DeviceRegistrationOutcome.AccountSuspended -> {
                            _uiState.update {
                                it.copy(status = SessionStatus.Suspended(outcome.profile))
                            }
                        }
                        is DeviceRegistrationOutcome.Verified -> {
                            activeSessionId = outcome.sessionId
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
                        it.copy(status = SessionStatus.Error(e.localizedMessage ?: "Failed to verify device session."))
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

    fun submitDeviceResetRequest(currentRegisteredDeviceId: String, reason: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, feedbackMessage = null) }
            repository.submitDeviceResetRequest(
                currentDeviceId = currentRegisteredDeviceId,
                requestedDevice = deviceIdentity,
                reason = reason
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        resetRequestSubmitted = true,
                        feedbackMessage = "Device reset request submitted to Super Admin for authorization."
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(isSubmitting = false, feedbackMessage = e.localizedMessage ?: "Failed to submit request.")
                }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    /**
     * Continuously monitors the user's Firestore profile to immediately revoke access
     * if Super Admin resets the device, suspends the account, or another session supersedes this one.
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
                    if (profile.accountStatus == "suspended" && !isVerifiedAdmin) {
                        _uiState.update { it.copy(status = SessionStatus.Suspended(profile)) }
                        return@collect
                    }
                    if (profile.registeredDeviceId.isBlank()) {
                        _uiState.update {
                            it.copy(
                                status = SessionStatus.SessionRevoked(
                                    "Your device registration was reset by the Super Admin. Please sign in again to bind your authorized device."
                                )
                            )
                        }
                        return@collect
                    }
                    if (profile.registeredDeviceId != deviceIdentity.deviceIdHash) {
                        _uiState.update {
                            it.copy(
                                status = SessionStatus.DeviceBlocked(
                                    registeredDeviceName = profile.registeredDeviceName,
                                    registeredDeviceId = profile.registeredDeviceId,
                                    profile = profile
                                )
                            )
                        }
                        return@collect
                    }
                    val expectedSession = activeSessionId
                    if (expectedSession != null && profile.activeSessionId.isNotBlank() && profile.activeSessionId != expectedSession) {
                        _uiState.update {
                            it.copy(
                                status = SessionStatus.SessionRevoked(
                                    "A newer login session was verified on your registered device. Please refresh to continue."
                                )
                            )
                        }
                        return@collect
                    }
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

    override fun onCleared() {
        super.onCleared()
        verificationJob?.cancel()
        profileWatcherJob?.cancel()
    }
}
