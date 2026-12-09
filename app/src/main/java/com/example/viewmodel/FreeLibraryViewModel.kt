package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.FreeLibraryRepository
import com.example.data.PdfVaultManager
import com.example.data.ValidatedPdfBundle
import com.example.model.FreeLibraryMaterial
import com.example.model.FreeLibrarySemester
import com.example.model.FreeLibrarySubject
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FreeLibraryActionState(
    val isBusy: Boolean = false,
    val statusText: String = "",
    val progressPercent: Int = 0,
    val successMessage: String? = null,
    val errorMessage: String? = null
)

class FreeLibraryViewModel(
    private val repository: FreeLibraryRepository,
    private val forAdmin: Boolean,
    private val canReadFreeLibrary: Boolean
) : ViewModel() {

    private fun formatError(e: Throwable, fallback: String): String {
        val root = (e as? FirebaseFirestoreException) ?: (e.cause as? FirebaseFirestoreException)
        return when (root?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Free Study Material Library is available exclusively to BA students."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Unable to connect right now. Check your internet connection."
            else -> e.localizedMessage ?: fallback
        }
    }

    val semesters: StateFlow<UiState<List<FreeLibrarySemester>>> = if (canReadFreeLibrary) {
        repository.observeSemesters(forAdmin)
            .map<List<FreeLibrarySemester>, UiState<List<FreeLibrarySemester>>> { UiState.Success(it) }
            .catch { emit(UiState.Error(formatError(it, "Could not load semesters"))) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)
    } else {
        MutableStateFlow<UiState<List<FreeLibrarySemester>>>(UiState.Success(emptyList())).asStateFlow()
    }

    val subjects: StateFlow<UiState<List<FreeLibrarySubject>>> = if (canReadFreeLibrary) {
        repository.observeSubjects(forAdmin)
            .map<List<FreeLibrarySubject>, UiState<List<FreeLibrarySubject>>> { UiState.Success(it) }
            .catch { emit(UiState.Error(formatError(it, "Could not load subjects"))) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)
    } else {
        MutableStateFlow<UiState<List<FreeLibrarySubject>>>(UiState.Success(emptyList())).asStateFlow()
    }

    val materials: StateFlow<UiState<List<FreeLibraryMaterial>>> = if (canReadFreeLibrary) {
        repository.observeMaterials(forAdmin)
            .map<List<FreeLibraryMaterial>, UiState<List<FreeLibraryMaterial>>> { UiState.Success(it) }
            .catch { emit(UiState.Error(formatError(it, "Could not load study materials"))) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)
    } else {
        MutableStateFlow<UiState<List<FreeLibraryMaterial>>>(UiState.Success(emptyList())).asStateFlow()
    }

    private val _actionState = MutableStateFlow(FreeLibraryActionState())
    val actionState: StateFlow<FreeLibraryActionState> = _actionState.asStateFlow()

    private val _readerState = MutableStateFlow<PdfReaderState>(PdfReaderState.Idle)
    val readerState: StateFlow<PdfReaderState> = _readerState.asStateFlow()

    fun clearFeedback() {
        _actionState.value = _actionState.value.copy(successMessage = null, errorMessage = null)
    }

    // -------------------------------------------------------------------------
    // STUDENT / ADMIN FREE PDF READER
    // -------------------------------------------------------------------------

    fun openFreeLibraryPdf(context: Context, material: FreeLibraryMaterial) {
        val current = _readerState.value
        if (current is PdfReaderState.Ready && current.material.id == material.id && current.pdfFile.exists()) {
            return
        }
        viewModelScope.launch {
            _readerState.value = PdfReaderState.Loading("Preparing Free Study Material PDF…")
            val result = repository.fetchFreeLibraryPdfFile(
                context = context,
                material = material,
                onStatus = { status -> _readerState.value = PdfReaderState.Loading(status) }
            )
            result.fold(
                onSuccess = { file ->
                    _readerState.value = PdfReaderState.Ready(
                        pdfFile = file,
                        material = material.toReaderStudyMaterial()
                    )
                },
                onFailure = { err ->
                    _readerState.value = PdfReaderState.DeniedOrError(
                        err.localizedMessage ?: "Unable to open this free study material PDF right now."
                    )
                }
            )
        }
    }

    fun closeFreeLibraryPdf(context: Context) {
        val current = _readerState.value
        if (current is PdfReaderState.Ready) {
            runCatching { current.pdfFile.delete() }
        }
        PdfVaultManager.purgeSecureCache(context)
        _readerState.value = PdfReaderState.Idle
    }

    // -------------------------------------------------------------------------
    // ADMIN MANAGEMENT ACTIONS
    // -------------------------------------------------------------------------

    fun seedDefaultBaLibrary() {
        runAction("Seeding BA Semesters & 9 core subjects…") {
            repository.seedDefaultBaLibrary().map { created ->
                if (created == 0) {
                    "All default BA semesters and 9 subjects are already present."
                } else {
                    "Seeded $created default BA Free Library entries."
                }
            }
        }
    }

    fun saveSemester(
        existingId: String?,
        name: String,
        semesterNumber: Long,
        sortOrder: Long,
        enabled: Boolean
    ) {
        runAction("Saving semester…") {
            repository.saveSemester(existingId, name, semesterNumber, sortOrder, enabled)
                .map { if (existingId == null) "Semester \"$name\" added." else "Semester \"$name\" updated." }
        }
    }

    fun toggleSemesterEnabled(semester: FreeLibrarySemester, enabled: Boolean) {
        runAction(if (enabled) "Enabling semester…" else "Disabling semester…") {
            repository.toggleSemesterEnabled(semester, enabled)
                .map { "${semester.name} ${if (enabled) "enabled" else "disabled"}." }
        }
    }

    fun deleteSemester(semester: FreeLibrarySemester) {
        runAction("Deleting semester…") {
            repository.deleteSemester(semester.id)
                .map { "${semester.name} deleted." }
        }
    }

    fun saveSubject(
        existingId: String?,
        name: String,
        subtitle: String,
        description: String,
        medium: String,
        sortOrder: Long,
        enabled: Boolean
    ) {
        runAction("Saving subject…") {
            repository.saveSubject(existingId, name, subtitle, description, medium, sortOrder, enabled)
                .map { if (existingId == null) "Subject \"$name\" added." else "Subject \"$name\" updated." }
        }
    }

    fun toggleSubjectEnabled(subject: FreeLibrarySubject, enabled: Boolean) {
        runAction(if (enabled) "Enabling subject…" else "Disabling subject…") {
            repository.toggleSubjectEnabled(subject, enabled)
                .map { "${subject.name} ${if (enabled) "enabled" else "disabled"}." }
        }
    }

    fun deleteSubject(subject: FreeLibrarySubject) {
        runAction("Deleting subject…") {
            repository.deleteSubject(subject.id)
                .map { "${subject.name} deleted." }
        }
    }

    fun uploadOrReplaceMaterial(
        existingMaterialId: String?,
        subject: FreeLibrarySubject,
        semester: FreeLibrarySemester,
        title: String,
        description: String,
        enabled: Boolean,
        pdfBundle: ValidatedPdfBundle
    ) {
        if (_actionState.value.isBusy) return
        viewModelScope.launch {
            _actionState.value = FreeLibraryActionState(
                isBusy = true,
                statusText = "Starting PDF upload to Cloudflare R2…",
                progressPercent = 2
            )
            val result = repository.uploadOrReplaceMaterial(
                existingMaterialId = existingMaterialId,
                subject = subject,
                semester = semester,
                title = title,
                description = description,
                enabled = enabled,
                pdfBundle = pdfBundle,
                onProgress = { completed, total, status ->
                    val pct = if (total > 0) ((completed * 100) / total).coerceIn(0, 100) else 0
                    _actionState.value = _actionState.value.copy(
                        isBusy = true,
                        statusText = status,
                        progressPercent = pct
                    )
                }
            )
            result.fold(
                onSuccess = {
                    _actionState.value = FreeLibraryActionState(
                        isBusy = false,
                        progressPercent = 100,
                        successMessage = if (existingMaterialId == null) {
                            "\"${title.trim()}\" uploaded to Free Study Material Library."
                        } else {
                            "\"${title.trim()}\" PDF replaced successfully."
                        }
                    )
                },
                onFailure = { err ->
                    _actionState.value = FreeLibraryActionState(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "PDF upload failed."
                    )
                }
            )
        }
    }

    fun updateMaterialMetadata(
        materialId: String,
        subject: FreeLibrarySubject,
        semester: FreeLibrarySemester,
        title: String,
        description: String,
        enabled: Boolean
    ) {
        runAction("Updating material details…") {
            repository.updateMaterialMetadata(materialId, subject, semester, title, description, enabled)
                .map { "\"${title.trim()}\" updated." }
        }
    }

    fun toggleMaterialEnabled(material: FreeLibraryMaterial, enabled: Boolean) {
        runAction(if (enabled) "Enabling resource…" else "Disabling resource…") {
            repository.toggleMaterialEnabled(material, enabled)
                .map { "\"${material.title}\" ${if (enabled) "enabled" else "disabled"}." }
        }
    }

    fun deleteMaterial(material: FreeLibraryMaterial) {
        runAction("Deleting material & cleaning R2 file…") {
            repository.deleteMaterial(material)
                .map { "\"${material.title}\" deleted." }
        }
    }

    private fun runAction(statusText: String, block: suspend () -> Result<String>) {
        if (_actionState.value.isBusy) return
        viewModelScope.launch {
            _actionState.value = FreeLibraryActionState(isBusy = true, statusText = statusText)
            val result = block()
            result.fold(
                onSuccess = { msg ->
                    _actionState.value = FreeLibraryActionState(isBusy = false, successMessage = msg)
                },
                onFailure = { err ->
                    _actionState.value = FreeLibraryActionState(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "Operation failed."
                    )
                }
            )
        }
    }

    class Factory(
        private val repository: FreeLibraryRepository,
        private val forAdmin: Boolean,
        private val canReadFreeLibrary: Boolean
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FreeLibraryViewModel(repository, forAdmin, canReadFreeLibrary) as T
        }
    }
}
