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
import com.example.payment.CashfreePaymentManager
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
    val checkoutUrl: String? = null,
    val awaitingBrowserReturn: Boolean = false,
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
     * Initiates a unique individual PDF Cashfree payment order via the Cloudflare Worker backend.
     * - Restores an existing active PENDING Cashfree order if the app closed mid-payment.
     * - Strictly calls Cloudflare Worker `POST /api/payments/create-order` (never falls back to manual UPI/QR).
     * - Surfaces clear error & retry state if backend order creation fails.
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
            val effectiveWorkerUrl = cfg.effectivePaymentWorkerUrl

            // Restore recent PENDING Cashfree order if app was closed mid-payment (unless retrying explicitly).
            // Strictly uses the order's own persisted cfEnvironment (never unrelated Admin config).
            if (!forceNewOrder) {
                val existingTxns = (myTransactions.value as? UiState.Success)?.data.orEmpty()
                val resumed = PendingOrderResumePolicy.resolveResumableOrder(
                    transactions = existingTxns,
                    materialId = material.id,
                    cashfreeEnabled = true
                )
                if (resumed != null) {
                    val resumable = resumed.transaction
                    val resumedCheckoutUrl = CashfreePaymentManager.buildHostedCheckoutUrl(
                        workerBaseUrl = effectiveWorkerUrl,
                        orderId = resumable.id,
                        paymentReference = resumable.paymentReference
                    )
                    _checkoutState.update {
                        it.copy(
                            isProcessing = false,
                            activeTransactionId = resumable.id,
                            paymentReference = resumable.paymentReference.ifBlank { null },
                            cashfreeOrderId = resumable.cashfreeOrderId.ifBlank { null },
                            paymentSessionId = resumable.paymentSessionId.ifBlank { null },
                            checkoutUrl = resumedCheckoutUrl,
                            awaitingBrowserReturn = false,
                            cfEnvironment = resumed.resolvedEnvironment.orEmpty(),
                            lastStatus = resumable.status,
                            isCashfreeOrder = true,
                            message = "Restored your active Cashfree payment order (${resumable.id}). Checking latest backend status…",
                            isError = false
                        )
                    }
                    // On app restart/resume, proactively verify if Cashfree already settled the payment
                    if (effectiveWorkerUrl.startsWith("https://")) {
                        verifyCashfreePaymentOnBackend(resumable.id)
                    }
                    return@launch
                }
            }

            // Cashfree PG via Cloudflare Worker is the ONLY payment flow (no manual UPI QR / UTR fallback)
            if (!effectiveWorkerUrl.startsWith("https://") || commRepository == null) {
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        activeTransactionId = null,
                        paymentSessionId = null,
                        checkoutUrl = null,
                        awaitingBrowserReturn = false,
                        isCashfreeOrder = false,
                        isError = true,
                        message = "Cashfree payment service is temporarily unavailable. Please try again in a moment."
                    )
                }
                return@launch
            }

            val cfRes = commRepository.createCashfreeOrder(
                paymentWorkerBaseUrl = effectiveWorkerUrl,
                materialId = material.id
            )
            cfRes.onSuccess { order ->
                val resolvedCheckoutUrl = CashfreePaymentManager.resolveSafeCheckoutUrl(
                    workerBaseUrl = effectiveWorkerUrl,
                    backendCheckoutUrl = order.checkoutUrl,
                    orderId = order.orderId,
                    paymentReference = order.paymentReference
                )
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        activeTransactionId = order.orderId,
                        paymentReference = order.paymentReference,
                        cashfreeOrderId = order.cfOrderId.ifBlank { null },
                        paymentSessionId = order.paymentSessionId,
                        checkoutUrl = resolvedCheckoutUrl,
                        awaitingBrowserReturn = false,
                        cfEnvironment = order.cfEnvironment,
                        lastStatus = "PENDING",
                        isCashfreeOrder = true,
                        message = "Cashfree order ${order.orderId} ready (₹${order.amountInr}). Tap Pay Now via Cashfree below to open secure Hosted Web Checkout — your PDF unlocks automatically after server-side verification.",
                        isError = false
                    )
                }
            }.onFailure { err ->
                _checkoutState.update {
                    it.copy(
                        isProcessing = false,
                        activeTransactionId = null,
                        paymentSessionId = null,
                        checkoutUrl = null,
                        awaitingBrowserReturn = false,
                        isCashfreeOrder = false,
                        isError = true,
                        message = err.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Unable to create Cashfree payment session right now. Please check your internet connection and tap Retry."
                    )
                }
            }
        }
    }

    fun markHostedCheckoutLaunched(orderId: String) {
        val cleanOrderId = orderId.trim()
        if (cleanOrderId.isBlank()) return
        _checkoutState.update {
            it.copy(
                activeTransactionId = it.activeTransactionId ?: cleanOrderId,
                awaitingBrowserReturn = true,
                isError = false,
                message = "Cashfree Hosted Web Checkout opened in your browser. Complete payment and return to EduSangam — verification runs automatically."
            )
        }
    }

    /**
     * Triggered after Cashfree Hosted Web Checkout returns via deep link / browser resume,
     * OR when the user taps "Verify Payment Status".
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
                    awaitingBrowserReturn = false,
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
                    awaitingBrowserReturn = false,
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
