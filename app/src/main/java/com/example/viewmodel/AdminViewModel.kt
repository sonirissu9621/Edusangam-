package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.EduSangamRepository
import com.example.data.ValidatedPdfBundle
import com.example.model.AcademicYear
import com.example.model.AdminRecord
import com.example.model.DeviceResetRequest
import com.example.model.PaymentTransaction
import com.example.model.SecurityLog
import com.example.model.UiState
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

data class AdminActionState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val uploadProgressText: String? = null,
    val uploadProgressFraction: Float? = null
)

class AdminViewModel(
    private val repository: EduSangamRepository
) : ViewModel() {

    private fun <T> Flow<List<T>>.toUiState(label: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("AdminVM", "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val allUsers: StateFlow<UiState<List<UserProfile>>> =
        repository.observeAllUsersForAdmin().toUiState("users")

    val allTransactions: StateFlow<UiState<List<PaymentTransaction>>> =
        repository.observeTransactions(forAdmin = true).toUiState("transactions")

    val deviceResetRequests: StateFlow<UiState<List<DeviceResetRequest>>> =
        repository.observeAllDeviceResetRequests().toUiState("device reset requests")

    val securityLogs: StateFlow<UiState<List<SecurityLog>>> =
        repository.observeSecurityLogs(forAdmin = true).toUiState("security logs")

    val adminRecords: StateFlow<UiState<List<AdminRecord>>> =
        repository.observeAdmins().toUiState("admins")

    private val _actionState = MutableStateFlow(AdminActionState())
    val actionState: StateFlow<AdminActionState> = _actionState.asStateFlow()

    private var activePdfUploadJob: Job? = null

    fun clearMessage() {
        _actionState.update { it.copy(message = null, isError = false) }
    }

    fun cancelActivePdfUpload() {
        val hadActive = activePdfUploadJob?.isActive == true
        activePdfUploadJob?.cancel()
        activePdfUploadJob = null
        if (hadActive || _actionState.value.isBusy) {
            _actionState.update {
                it.copy(
                    isBusy = false,
                    uploadProgressText = null,
                    uploadProgressFraction = null,
                    message = if (hadActive) "PDF upload cancelled." else it.message,
                    isError = false
                )
            }
        }
    }

    private fun runAdminTask(successMsg: String, block: suspend () -> Result<*>) {
        viewModelScope.launch {
            _actionState.update { it.copy(isBusy = true, message = null, isError = false) }
            block()
                .onSuccess {
                    _actionState.update { it.copy(isBusy = false, message = successMsg, isError = false) }
                }
                .onFailure { e ->
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            message = e.localizedMessage ?: "Admin operation failed.",
                            isError = true
                        )
                    }
                }
        }
    }

    fun initializeOfficialStructure() = runAdminTask(
        "Initialized University of Allahabad (BA & B.Sc.) structure & Coming Soon entries."
    ) {
        repository.initializeFirstReleaseStructure()
    }

    fun saveUniversity(
        existingId: String?,
        name: String,
        location: String,
        description: String,
        active: Boolean,
        comingSoon: Boolean,
        visible: Boolean,
        sortOrder: Long
    ) = runAdminTask("University saved.") {
        repository.saveUniversity(existingId, name, location, description, active, comingSoon, visible, sortOrder)
    }

    fun deleteUniversity(id: String) = runAdminTask("University deleted.") {
        repository.deleteUniversity(id)
    }

    fun saveProgramme(
        existingId: String?,
        universityId: String,
        name: String,
        shortCode: String,
        description: String,
        active: Boolean,
        comingSoon: Boolean,
        visible: Boolean,
        sortOrder: Long
    ) = runAdminTask("Programme saved.") {
        repository.saveProgramme(existingId, universityId, name, shortCode, description, active, comingSoon, visible, sortOrder)
    }

    fun deleteProgramme(id: String) = runAdminTask("Programme deleted.") {
        repository.deleteProgramme(id)
    }

    fun saveAcademicYear(
        existingId: String?,
        universityId: String,
        programmeId: String,
        name: String,
        yearNumber: Long,
        visible: Boolean
    ) = runAdminTask("Academic Year saved.") {
        repository.saveAcademicYear(existingId, universityId, programmeId, name, yearNumber, visible)
    }

    fun deleteAcademicYear(id: String) = runAdminTask("Academic Year deleted.") {
        repository.deleteAcademicYear(id)
    }

    fun saveSemester(
        existingId: String?,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        name: String,
        semesterNumber: Long,
        visible: Boolean
    ) = runAdminTask("Semester saved.") {
        repository.saveSemester(existingId, universityId, programmeId, academicYearId, name, semesterNumber, visible)
    }

    fun deleteSemester(id: String) = runAdminTask("Semester deleted.") {
        repository.deleteSemester(id)
    }

    fun applyProgrammeAcademicMode(
        universityId: String,
        programmeId: String,
        programmeLabel: String,
        semesterWise: Boolean
    ) = runAdminTask(
        if (semesterWise) "$programmeLabel switched to Semester-Wise (Sem 1–6) mode."
        else "$programmeLabel switched to Annual / Year-Wise mode."
    ) {
        repository.applyProgrammeAcademicMode(universityId, programmeId, semesterWise)
    }

    fun setAcademicYearMode(
        universityId: String,
        programmeId: String,
        academicYear: AcademicYear,
        semesterWise: Boolean
    ) = runAdminTask(
        if (semesterWise) "${academicYear.name} set to Semester-Wise."
        else "${academicYear.name} set to Annual (No Semesters) — subjects will open directly."
    ) {
        repository.setAcademicYearMode(universityId, programmeId, academicYear, semesterWise)
    }

    fun saveSubject(
        existingId: String?,
        universityId: String,
        programmeId: String,
        academicYearId: String,
        semesterId: String,
        name: String,
        subjectCode: String,
        description: String,
        visible: Boolean
    ) = runAdminTask("Subject saved.") {
        repository.saveSubject(existingId, universityId, programmeId, academicYearId, semesterId, name, subjectCode, description, visible)
    }

    fun deleteSubject(id: String) = runAdminTask("Subject deleted.") {
        repository.deleteSubject(id)
    }

    fun uploadOrReplacePdf(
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
        onComplete: () -> Unit
    ) {
        if (activePdfUploadJob?.isActive == true) return
        activePdfUploadJob = viewModelScope.launch {
            _actionState.update {
                it.copy(
                    isBusy = true,
                    message = "Uploading PDF to Cloudflare R2…",
                    isError = false,
                    uploadProgressText = "Connecting to Cloudflare R2 vault…",
                    uploadProgressFraction = 0f
                )
            }
            try {
                repository.uploadOrReplaceStudyMaterialPdf(
                    existingMaterialId = existingMaterialId,
                    universityId = universityId,
                    programmeId = programmeId,
                    academicYearId = academicYearId,
                    semesterId = semesterId,
                    subjectId = subjectId,
                    title = title,
                    description = description,
                    priceInr = priceInr,
                    published = published,
                    pdfBundle = pdfBundle,
                    materialType = materialType,
                    isFree = isFree,
                    examYear = examYear,
                    category = category,
                    onProgress = { doneSteps, totalSteps, statusText ->
                        val fraction = if (totalSteps > 0) {
                            (doneSteps.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
                        } else null
                        _actionState.update {
                            it.copy(
                                isBusy = true,
                                message = statusText,
                                isError = false,
                                uploadProgressText = statusText,
                                uploadProgressFraction = fraction
                            )
                        }
                    }
                ).onSuccess {
                    runCatching { pdfBundle.previewFile.delete() }
                    val label = if (materialType.equals("PYQ", ignoreCase = true)) "Free PYQ" else "PDF"
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            message = if (existingMaterialId == null) "$label published successfully." else "$label replaced successfully.",
                            isError = false,
                            uploadProgressText = null,
                            uploadProgressFraction = null
                        )
                    }
                    onComplete()
                }.onFailure { e ->
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            message = e.localizedMessage ?: "PDF upload failed. Please check your internet connection and retry.",
                            isError = true,
                            uploadProgressText = null,
                            uploadProgressFraction = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                _actionState.update {
                    it.copy(
                        isBusy = false,
                        uploadProgressText = null,
                        uploadProgressFraction = null
                    )
                }
                throw e
            } finally {
                activePdfUploadJob = null
            }
        }
    }

    fun updateMaterialInfo(
        materialId: String,
        title: String,
        description: String,
        priceInr: Long,
        published: Boolean,
        materialType: String = "NOTES",
        isFree: Boolean = false,
        examYear: String = "",
        category: String = ""
    ) = runAdminTask("Study material updated.") {
        repository.updateStudyMaterialMetadata(materialId, title, description, priceInr, published, materialType, isFree, examYear, category)
    }

    fun deleteMaterial(materialId: String) = runAdminTask("Study material & private vault deleted.") {
        repository.deleteStudyMaterialAndVault(materialId)
    }

    fun verifyTransactionAndUnlock(txn: PaymentTransaction) = runAdminTask(
        "Payment verified & PDF '${txn.materialTitle}' unlocked for ${txn.userEmail}."
    ) {
        repository.adminVerifyTransactionAndUnlockPdf(txn)
    }

    fun rejectTransaction(transactionId: String, reason: String) = runAdminTask("Transaction marked FAILED.") {
        repository.adminRejectTransaction(transactionId, reason)
    }

    fun saveCashfreePaymentConfig(
        merchantName: String,
        paymentInstructions: String,
        cashfreeEnvironment: String = com.example.model.EduSangamConstants.DEFAULT_CASHFREE_ENVIRONMENT,
        paymentWorkerBaseUrl: String = com.example.model.EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
        cloudFunctionsBaseUrl: String = ""
    ) = runAdminTask("Cashfree Payment Gateway settings saved.") {
        repository.savePaymentGatewayConfig(
            merchantName = merchantName,
            paymentInstructions = paymentInstructions,
            cashfreeEnvironment = cashfreeEnvironment,
            paymentWorkerBaseUrl = paymentWorkerBaseUrl,
            cloudFunctionsBaseUrl = cloudFunctionsBaseUrl
        )
    }

    fun saveSupportContactConfig(
        supportEmail: String,
        whatsappNumber: String,
        phoneNumber: String,
        telegramLink: String,
        supportHours: String,
        supportNote: String
    ) = runAdminTask("Customer Support contact details saved!") {
        repository.saveSupportContactConfig(
            supportEmail = supportEmail,
            whatsappNumber = whatsappNumber,
            phoneNumber = phoneNumber,
            telegramLink = telegramLink,
            supportHours = supportHours,
            supportNote = supportNote
        )
    }

    fun forceLogoutUser(user: UserProfile) = runAdminTask(
        "Active session terminated for ${user.email}. Their profile and purchased PDFs remain intact."
    ) {
        repository.forceLogoutUserSession(
            targetUid = user.id.ifBlank { user.userId },
            targetEmail = user.email
        )
    }

    fun authorizeDeviceReset(user: UserProfile, requestId: String? = null) = runAdminTask(
        "Device reset authorized for ${user.email}. User may bind a new device on next login."
    ) {
        repository.authorizeDeviceReset(
            targetUid = user.id.ifBlank { user.userId },
            targetEmail = user.email,
            currentResetCount = user.deviceResetCount,
            requestId = requestId
        )
    }

    fun rejectDeviceReset(requestId: String) = runAdminTask("Device reset request rejected.") {
        repository.rejectDeviceResetRequest(requestId)
    }

    fun toggleUserSuspension(user: UserProfile) {
        val nextStatus = if (user.accountStatus == "suspended") "active" else "suspended"
        runAdminTask("User account set to $nextStatus.") {
            repository.setUserAccountStatus(user.id.ifBlank { user.userId }, nextStatus)
        }
    }

    fun grantAdminRole(targetUid: String, targetEmail: String, displayName: String) = runAdminTask(
        "Super Admin role granted to $targetEmail."
    ) {
        repository.grantAdminRole(targetUid, targetEmail, displayName)
    }

    fun revokeAdminRole(targetUid: String, targetEmail: String) = runAdminTask(
        "Admin role revoked for $targetEmail."
    ) {
        repository.revokeAdminRole(targetUid, targetEmail)
    }
}
