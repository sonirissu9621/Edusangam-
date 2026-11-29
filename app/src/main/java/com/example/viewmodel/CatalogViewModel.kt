package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CommunicationRepository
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
import com.example.payment.PendingOrderResumePolicy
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
    val isVerifyingBackend: Boolean = false,
    val activeTransactionId: String? = null,
    val paymentReference: String? = null,
    val cashfreeOrderId: String? = null,
    val paymentSessionId: String? = null,
    val cfEnvironment: String = "",
    val lastStatus: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
    val isCashfreeOrder: Boolean = false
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
    private val isAdmin: Boolean,
    private val commRepository: CommunicationRepository? = null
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
     * Initiates a unique individual PDF payment order.
     * - Restores an existing active PENDING order if the app closed mid-payment.
     * - Uses Cloudflare Worker Cashfree PG backend when Cashfree automation is configured.
     * - Otherwise uses live UPI / QR Scanner order tracking if enabled.
     * - NEVER fabricates or simulates a successful payment client-side!
     */
    fun initiatePdfCheckout(
        material: StudyMaterial,
        subjectName: String,
        programmeName: String,
        forceNewOrder: Boolean = false,
        onNavigateToStatus: (transactionId: String) -> Unit
    ) {
        viewModelScope.launch {
            _checkoutState.update {
                it.copy(
                    isProcessing = true,
                    isVerifyingBackend = false,
                    message = null,
                    isError = false
                )
            }

            val cfg = gatewayConfig.value

            // Restore recent PENDING order if app was closed mid-payment (unless retrying explicitly).
            // Strictly uses the order's own persisted cfEnvironment (never unrelated Admin config).
            if (!forceNewOrder) {
                val existingTxns = (myTransactions.value as? UiState.Success)?.data.orEmpty()
                val resumed = PendingOrderResumePolicy.resolveResumableOrder(
                    transactions = existingTxns,
                    materialId = material.id,
                    cashfreeEnabled = cfg.cashfreeEnabled
                )
                if (resumed != null) {
                    val resumable = resumed.transaction
                    _checkoutState.update {
                        it.copy(
                            isProcessing = false,
                            activeTransactionId = resumable.id,
                            paymentReference = resumable.paymentReference.ifBlank { null },
                            cashfreeOrderId = resumable.cashfreeOrderId.ifBlank { null },
                            paymentSessionId = resumable.paymentSessionId.ifBlank { null },
                            cfEnvironment = resumed.resolvedEnvironment.orEmpty(),
                            lastStatus = resumable.status,
                            isCashfreeOrder = resumed.isCashfreeOrder,
                            message = "Restored your active payment order (${resumable.id}). Checking latest backend status…",
                            isError = false
                        )
                    }
                    // On app restart/resume, proactively verify if Cashfree already settled the payment
                    if (resumed.isCashfreeOrder && cfg.effectivePaymentWorkerUrl.startsWith("https://")) {
                        verifyCashfreePaymentOnBackend(resumable.id)
                    }
                    return@launch
                }
            }

            // Cashfree PG via Cloudflare Worker (strictly backend-created orders & backend verification)
            val effectiveWorkerUrl = cfg.effectivePaymentWorkerUrl
            if (cfg.cashfreeEnabled && effectiveWorkerUrl.startsWith("https://") && commRepository != null) {
                val cfRes = commRepository.createCashfreeOrder(
                    paymentWorkerBaseUrl = effectiveWorkerUrl,
                    materialId = material.id
                )
                cfRes.onSuccess { order ->
                    _checkoutState.update {
                        it.copy(
                            isProcessing = false,
                            activeTransactionId = order.orderId,
                            paymentReference = order.paymentReference,
                            cashfreeOrderId = order.cfOrderId.ifBlank { null },
                            paymentSessionId = order.paymentSessionId,
                            cfEnvironment = order.cfEnvironment,
                            lastStatus = "PENDING",
                            isCashfreeOrder = true,
                            message = "Cashfree order ${order.orderId} ready (₹${order.amountInr}). Tap Pay Securely via Cashfree below — your PDF unlocks automatically after server-side verification.",
                            isError = false
                        )
                    }
                    return@launch
                }.onFailure { err ->
                    // If manual UPI fallback is NOT configured, surface exact backend error (zero fake success!)
                    val hasUpiFallback = cfg.enabled && (cfg.upiMerchantHandle.isNotBlank() || cfg.qrImageBase64.isNotBlank())
                    if (!hasUpiFallback) {
                        _checkoutState.update {
                            it.copy(
                                isProcessing = false,
                                isError = true,
                                message = err.localizedMessage ?: "Cashfree payment backend is not active yet."
                            )
                        }
                        return@launch
                    }
                }
            }

            val hasUpiOrQr = cfg.upiMerchantHandle.isNotBlank() || cfg.qrImageBase64.isNotBlank()
            if (!cfg.enabled || !hasUpiOrQr) {
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        isError = true,
                        message = "Payment checkout is not activated yet. Configure Cashfree Cloudflare Worker or UPI ID / QR in Super Admin Settings."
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
                    isCashfreeOrder = false,
                    message = "Order $txnId generated. Scan the QR code or tap Pay via UPI App, then submit your 12-digit UTR number below.",
                    isError = false
                )
            }
        }
    }

    /**
     * Triggered after Cashfree Android SDK invokes `onPaymentVerify(orderId)` OR when the user
     * taps "Verify Payment Status".
     * NEVER unlocks the PDF locally! Calls Cloudflare Worker `/api/payments/verify-order`,
     * which independently queries Cashfree's server API and writes the Firestore purchase entitlement.
     */
    fun verifyCashfreePaymentOnBackend(orderId: String) {
        val cleanOrderId = orderId.trim()
        if (cleanOrderId.isBlank()) return
        val workerUrl = gatewayConfig.value.effectivePaymentWorkerUrl
        if (!workerUrl.startsWith("https://") || commRepository == null) {
            _checkoutState.update {
                it.copy(
                    isVerifyingBackend = false,
                    isError = true,
                    message = "Payment backend URL is not configured. Waiting for server webhook confirmation."
                )
            }
            return
        }

        viewModelScope.launch {
            _checkoutState.update {
                it.copy(
                    isVerifyingBackend = true,
                    activeTransactionId = it.activeTransactionId ?: cleanOrderId,
                    isError = false,
                    message = "Confirming payment with Cashfree backend server…"
                )
            }
            commRepository.verifyCashfreeOrder(workerUrl, cleanOrderId)
                .onSuccess { result ->
                    _checkoutState.update {
                        it.copy(
                            isVerifyingBackend = false,
                            lastStatus = result.status,
                            isError = result.status == "FAILED" || result.status == "EXPIRED",
                            message = result.message.ifBlank {
                                if (result.verified) {
                                    "Payment verified on backend! Unlocking your PDF…"
                                } else {
                                    "Payment status: ${result.status}. Waiting for final backend confirmation."
                                }
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _checkoutState.update {
                        it.copy(
                            isVerifyingBackend = false,
                            isError = true,
                            message = err.localizedMessage
                                ?: "Could not reach payment backend right now. If money was debited, tap Verify Payment Status again."
                        )
                    }
                }
        }
    }

    /**
     * Records a client-side Cashfree SDK failure or user cancellation cleanly without unlocking any PDF.
     */
    fun onCashfreeSdkFailure(orderId: String, errorMessage: String) {
        val cleanMsg = errorMessage.trim()
        val isCancelled = cleanMsg.contains("cancel", ignoreCase = true) ||
            cleanMsg.contains("dropped", ignoreCase = true) ||
            cleanMsg.contains("aborted", ignoreCase = true)
        _checkoutState.update {
            it.copy(
                isProcessing = false,
                isVerifyingBackend = false,
                activeTransactionId = it.activeTransactionId ?: orderId.ifBlank { null },
                lastStatus = if (isCancelled) "CANCELLED" else it.lastStatus,
                isError = true,
                message = if (isCancelled) {
                    "Cashfree checkout was cancelled. No PDF was unlocked. You can retry payment or tap Verify Payment Status if money was debited."
                } else {
                    "Cashfree checkout did not complete: ${cleanMsg.ifBlank { "Payment interrupted" }}. No PDF was unlocked. You can retry or tap Verify Payment Status if money was debited."
                }
            )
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
