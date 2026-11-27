package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.EduSangamRepository
import com.example.data.PdfVaultManager
import com.example.model.AcademicYear
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.Programme
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.SupportContactConfig
import com.example.model.UiState
import com.example.model.University
import com.example.model.UserPurchase
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class CheckoutUiState(
    val isProcessing: Boolean = false,
    val activeTransactionId: String? = null,
    val checkoutUrl: String? = null,
    val lastStatus: String? = null,
    val message: String? = null,
    val isError: Boolean = false
)

sealed interface PdfReaderState {
    data object Idle : PdfReaderState
    data class Loading(val progressMessage: String) : PdfReaderState
    data class Ready(val pdfFile: File, val material: StudyMaterial) : PdfReaderState
    data class DeniedOrError(val message: String) : PdfReaderState
}

class CatalogViewModel(
    private val repository: EduSangamRepository,
    private val currentUserId: String,
    private val isAdmin: Boolean
) : ViewModel() {

    private fun <T> Flow<List<T>>.toUiState(label: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("CatalogVM", "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val universities: StateFlow<UiState<List<University>>> =
        repository.observeUniversities(includeHiddenForAdmin = isAdmin).toUiState("universities")

    val programmes: StateFlow<UiState<List<Programme>>> =
        repository.observeProgrammes(includeHiddenForAdmin = isAdmin).toUiState("programmes")

    val academicYears: StateFlow<UiState<List<AcademicYear>>> =
        repository.observeAcademicYears(includeHiddenForAdmin = isAdmin).toUiState("academic years")

    val semesters: StateFlow<UiState<List<Semester>>> =
        repository.observeSemesters(includeHiddenForAdmin = isAdmin).toUiState("semesters")

    val subjects: StateFlow<UiState<List<Subject>>> =
        repository.observeSubjects(includeHiddenForAdmin = isAdmin).toUiState("subjects")

    val studyMaterials: StateFlow<UiState<List<StudyMaterial>>> =
        repository.observeStudyMaterials(includeUnpublishedForAdmin = isAdmin).toUiState("study materials")

    val myPurchases: StateFlow<UiState<List<UserPurchase>>> =
        repository.observeUserPurchases(currentUserId).toUiState("purchases")

    val myTransactions: StateFlow<UiState<List<PaymentTransaction>>> =
        repository.observeTransactions(forAdmin = false).toUiState("transactions")

    val gatewayConfig: StateFlow<PaymentGatewayConfig> =
        repository.observePaymentGatewayConfig()
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(PaymentGatewayConfig())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = PaymentGatewayConfig()
            )

    val supportConfig: StateFlow<SupportContactConfig> =
        repository.observeSupportContactConfig()
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(SupportContactConfig())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = SupportContactConfig()
            )

    private val _checkoutState = MutableStateFlow(CheckoutUiState())
    val checkoutState: StateFlow<CheckoutUiState> = _checkoutState.asStateFlow()

    private val _readerState = MutableStateFlow<PdfReaderState>(PdfReaderState.Idle)
    val readerState: StateFlow<PdfReaderState> = _readerState.asStateFlow()

    fun resetCheckoutState() {
        _checkoutState.value = CheckoutUiState()
    }

    /**
     * Initiates a unique individual PDF UPI / QR Scanner payment order.
     * Prevents duplicate payments, checks UPI/QR availability, and creates a real PENDING Firestore order.
     * Never fabricates a VERIFIED payment client-side!
     */
    fun initiatePdfCheckout(
        material: StudyMaterial,
        subjectName: String,
        programmeName: String,
        onNavigateToStatus: (transactionId: String) -> Unit
    ) {
        viewModelScope.launch {
            _checkoutState.update { it.copy(isProcessing = true, message = null, isError = false, checkoutUrl = null) }
            val cfg = gatewayConfig.value
            val hasUpiOrQr = cfg.upiMerchantHandle.isNotBlank() || cfg.qrImageBase64.isNotBlank()
            if (!cfg.enabled || !hasUpiOrQr) {
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        isError = true,
                        message = "UPI / QR Scanner payment is not active yet. Please contact EDUSANGAM Support or configure UPI ID / QR in Super Admin Settings."
                    )
                }
                return@launch
            }

            val orderResult = repository.createPendingTransaction(
                material = material,
                subjectName = subjectName,
                programmeName = programmeName,
                gatewayProvider = "UPI & QR Scanner"
            )
            orderResult.onFailure { e ->
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        isError = true,
                        message = e.localizedMessage ?: "Unable to create UPI payment order."
                    )
                }
                return@launch
            }
            val txnId = orderResult.getOrThrow()

            _checkoutState.update {
                it.copy(
                    isProcessing = false,
                    activeTransactionId = txnId,
                    lastStatus = "PENDING",
                    message = "Order $txnId generated. Scan the QR code or tap Pay via UPI App, then submit your 12-digit UTR number below.",
                    isError = false
                )
            }
        }
    }

    /**
     * Submits the student's 12-digit UPI UTR / Reference Number to Firestore for verification.
     * Never marks VERIFIED client-side!
     */
    fun submitPaymentReferenceForVerification(
        transactionId: String,
        materialId: String,
        gatewayReference: String,
        onNavigateToStatus: (String) -> Unit
    ) {
        viewModelScope.launch {
            _checkoutState.update { it.copy(isProcessing = true, message = null, isError = false) }
            val submitRes = repository.submitPaymentReferenceForVerification(transactionId, gatewayReference)
            submitRes.onFailure { e ->
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        isError = true,
                        message = e.localizedMessage ?: "Please enter a valid UPI UTR reference number."
                    )
                }
                return@launch
            }

            _checkoutState.update {
                it.copy(
                    isProcessing = false,
                    activeTransactionId = transactionId,
                    lastStatus = "VERIFICATION_SUBMITTED",
                    message = "UPI UTR reference submitted! Your PDF will unlock automatically in My Library once your UPI payment is verified.",
                    isError = false
                )
            }
            onNavigateToStatus(transactionId)
        }
    }

    /**
     * Loads an authorized PDF from the backend private vault into an ephemeral app-private cache file.
     * Backend Firestore rules strictly reject unauthorized chunk reads!
     */
    fun openProtectedPdf(context: Context, material: StudyMaterial) {
        viewModelScope.launch {
            _readerState.value = PdfReaderState.Loading("Verifying purchase entitlement with backend vault…")
            val chunksResult = repository.fetchAuthorizedPdfChunks(material.id, material.chunkCount)
            chunksResult.onFailure { err ->
                _readerState.value = PdfReaderState.DeniedOrError(
                    err.localizedMessage
                        ?: "Access denied. Purchase verification is required to view this protected study material."
                )
                return@launch
            }
            _readerState.value = PdfReaderState.Loading("Decrypting and preparing secure in-app reader…")
            val chunks = chunksResult.getOrThrow()
            PdfVaultManager.reassembleToPrivateCache(context, material.id, chunks)
                .onSuccess { file ->
                    _readerState.value = PdfReaderState.Ready(file, material)
                }
                .onFailure { err ->
                    _readerState.value = PdfReaderState.DeniedOrError(
                        err.localizedMessage ?: "Failed to prepare protected PDF for rendering."
                    )
                }
        }
    }

    fun closeProtectedPdf(context: Context) {
        val current = _readerState.value
        if (current is PdfReaderState.Ready) {
            runCatching { current.pdfFile.delete() }
        }
        PdfVaultManager.purgeSecureCache(context)
        _readerState.value = PdfReaderState.Idle
    }
}
