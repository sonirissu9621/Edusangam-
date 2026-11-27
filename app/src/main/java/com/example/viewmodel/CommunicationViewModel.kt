package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CommunicationRepository
import com.example.model.AdminPresence
import com.example.model.BroadcastNotification
import com.example.model.ChatMessage
import com.example.model.SupportChatThread
import com.example.model.UiState
import com.example.model.UserNotification
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CommFeedbackState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationViewModel(
    private val repository: CommunicationRepository,
    private val currentUserId: String,
    private val isAdmin: Boolean
) : ViewModel() {

    private fun <T> Flow<List<T>>.toListUiState(label: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("CommVM", "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val adminPresence: StateFlow<AdminPresence> =
        repository.observeAdminPresence()
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(AdminPresence())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdminPresence())

    // Student notifications inbox (real-time)
    val myNotifications: StateFlow<UiState<List<UserNotification>>> =
        repository.observeStudentNotifications(currentUserId).toListUiState("notifications")

    val unreadNotificationCount: StateFlow<Int> =
        myNotifications.map { state ->
            (state as? UiState.Success)?.data?.count { !it.read } ?: 0
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    // Student own live chat thread & messages
    val ownChatThread: StateFlow<SupportChatThread?> =
        repository.observeOwnSupportThread(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val unreadChatForStudent: StateFlow<Int> =
        ownChatThread.map { (it?.unreadByStudent ?: 0L).toInt().coerceAtLeast(0) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val ownChatMessages: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeChatMessages(currentUserId).toListUiState("support messages")

    // Admin-only streams (never instantiated for students!)
    val allChatThreadsForAdmin: StateFlow<UiState<List<SupportChatThread>>> =
        if (isAdmin) repository.observeAllSupportThreadsForAdmin().toListUiState("admin support chats")
        else MutableStateFlow(UiState.Success(emptyList()))

    val totalUnreadAdminChats: StateFlow<Int> =
        allChatThreadsForAdmin.map { state ->
            (state as? UiState.Success)?.data?.sumOf { it.unreadByAdmin }?.toInt() ?: 0
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val adminBroadcastHistory: StateFlow<UiState<List<BroadcastNotification>>> =
        if (isAdmin) repository.observeAdminBroadcastHistory().toListUiState("broadcast history")
        else MutableStateFlow(UiState.Success(emptyList()))

    private val _selectedAdminChatStudentUid = MutableStateFlow<String?>(null)
    val activeAdminChatMessages: StateFlow<UiState<List<ChatMessage>>> =
        _selectedAdminChatStudentUid.flatMapLatest { studentUid ->
            if (!isAdmin || studentUid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeChatMessages(studentUid)
        }.toListUiState("admin chat thread")

    private val _feedback = MutableStateFlow(CommFeedbackState())
    val feedback: StateFlow<CommFeedbackState> = _feedback.asStateFlow()

    fun clearFeedback() {
        _feedback.update { it.copy(message = null, isError = false) }
    }

    fun selectAdminChatStudent(studentUid: String) {
        _selectedAdminChatStudentUid.value = studentUid
        if (isAdmin && studentUid.isNotBlank()) {
            viewModelScope.launch {
                repository.markConversationRead(studentUid, viewerIsAdmin = true)
            }
        }
    }

    fun setAdminOnline(online: Boolean) {
        if (!isAdmin) return
        viewModelScope.launch {
            repository.setAdminPresence(online)
                .onSuccess {
                    _feedback.update {
                        it.copy(
                            isBusy = false,
                            message = if (online) "Support status set to ONLINE." else "Support status set to OFFLINE.",
                            isError = false
                        )
                    }
                }
                .onFailure { e ->
                    _feedback.update { it.copy(isBusy = false, message = e.localizedMessage, isError = true) }
                }
        }
    }

    fun sendStudentChatMessage(profile: UserProfile, text: String, onSent: () -> Unit = {}) {
        viewModelScope.launch {
            _feedback.update { it.copy(isBusy = true, message = null, isError = false) }
            repository.sendStudentMessage(profile, text)
                .onSuccess {
                    _feedback.update { it.copy(isBusy = false) }
                    onSent()
                }
                .onFailure { e ->
                    _feedback.update {
                        it.copy(isBusy = false, message = e.localizedMessage ?: "Message failed to send.", isError = true)
                    }
                }
        }
    }

    fun sendAdminChatReply(
        studentUid: String,
        studentName: String,
        studentEmail: String,
        adminName: String,
        text: String,
        onSent: () -> Unit = {}
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _feedback.update { it.copy(isBusy = true, message = null, isError = false) }
            repository.sendAdminReply(studentUid, studentName, studentEmail, adminName, text)
                .onSuccess {
                    _feedback.update { it.copy(isBusy = false) }
                    onSent()
                }
                .onFailure { e ->
                    _feedback.update {
                        it.copy(isBusy = false, message = e.localizedMessage ?: "Reply failed to send.", isError = true)
                    }
                }
        }
    }

    fun markOwnChatRead() {
        viewModelScope.launch {
            repository.markConversationRead(currentUserId, viewerIsAdmin = false)
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(currentUserId, notificationId)
        }
    }

    fun markAllNotificationsRead(notifications: List<UserNotification>) {
        viewModelScope.launch {
            repository.markAllNotificationsRead(currentUserId, notifications)
        }
    }

    fun sendAdminBroadcast(
        title: String,
        message: String,
        audienceType: String,
        targetUids: List<String>,
        targetGroup: String,
        destinationType: String,
        destinationId: String,
        destinationLabel: String,
        allRegisteredUsers: List<UserProfile>,
        cloudFunctionsBaseUrl: String,
        onSuccessDone: () -> Unit = {}
    ) {
        if (!isAdmin) return
        viewModelScope.launch {
            _feedback.update { it.copy(isBusy = true, message = null, isError = false) }
            repository.sendAdminBroadcastNotification(
                title = title,
                message = message,
                audienceType = audienceType,
                targetUids = targetUids,
                targetGroup = targetGroup,
                destinationType = destinationType,
                destinationId = destinationId,
                destinationLabel = destinationLabel,
                allRegisteredUsers = allRegisteredUsers,
                cloudFunctionsBaseUrl = cloudFunctionsBaseUrl
            ).onSuccess { result ->
                _feedback.update {
                    it.copy(
                        isBusy = false,
                        message = result.pushNote,
                        isError = false
                    )
                }
                onSuccessDone()
            }.onFailure { e ->
                _feedback.update {
                    it.copy(
                        isBusy = false,
                        message = e.localizedMessage ?: "Failed to send broadcast notification.",
                        isError = true
                    )
                }
            }
        }
    }

    fun toggleArchiveBroadcast(notificationId: String, archived: Boolean) {
        if (!isAdmin) return
        viewModelScope.launch {
            repository.archiveBroadcastNotification(notificationId, archived)
        }
    }

    fun deleteBroadcast(notificationId: String) {
        if (!isAdmin) return
        viewModelScope.launch {
            repository.deleteBroadcastNotification(notificationId)
                .onSuccess {
                    _feedback.update { it.copy(message = "Notification deleted.", isError = false) }
                }
        }
    }
}
