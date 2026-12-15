package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnnotationCommand
import com.example.data.AnnotationHistoryManager
import com.example.data.HistoryDelta
import com.example.data.PdfAnnotationGeometry
import com.example.data.PdfAnnotationRepository
import com.example.data.PendingAnnotationSyncQueue
import com.example.model.AnnotationKind
import com.example.model.AnnotationSyncStatus
import com.example.model.AnnotationToolMode
import com.example.model.HighlightColor
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class PdfAnnotationUiState(
    val pdfId: String = "",
    val currentPage: Int = 0,
    val pageCount: Int = 0,
    val toolMode: AnnotationToolMode = AnnotationToolMode.READ,
    val selectedColor: HighlightColor = HighlightColor.YELLOW,
    val toolbarExpanded: Boolean = false,
    val annotationsByPage: Map<Int, List<PdfHighlightAnnotation>> = emptyMap(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val syncStatus: AnnotationSyncStatus = AnnotationSyncStatus.Idle,
    val userNotice: String? = null
) {
    val currentPageAnnotations: List<PdfHighlightAnnotation>
        get() = annotationsByPage[currentPage].orEmpty()

    val loadedAnnotationCount: Int
        get() = annotationsByPage.values.sumOf { it.size }
}

/**
 * ViewModel managing per-user PDF highlights & annotations for a single authenticated UID.
 *
 * Key engineering invariants:
 * - Page-wise Firestore listeners (`currentPage - 1..currentPage + 1`) minimize read bandwidth.
 * - Debounced auto-save (`600ms`) coalesces rapid edits into atomic Firestore batches.
 * - Optimistic local state prevents UI lag/flicker and survives brief offline intervals.
 * - Strict user isolation: scoped strictly to `userId` and cleared on session switch.
 */
class PdfAnnotationViewModel(
    private val repository: PdfAnnotationRepository,
    private val userId: String,
    private val debounceMillis: Long = 600L,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfAnnotationUiState())
    val uiState: StateFlow<PdfAnnotationUiState> = _uiState.asStateFlow()

    private val historyManager = AnnotationHistoryManager()
    private val pendingQueue = PendingAnnotationSyncQueue()

    // Authoritative server/cached snapshots per page (keyed by pageNumber)
    private val serverAnnotationsByPage = mutableMapOf<Int, List<PdfHighlightAnnotation>>()
    // Track IDs confirmed present on server so edits use `.update()` and new/re-added items use `.set()`
    private val knownServerIds = mutableSetOf<String>()
    // Local optimistic overrides not yet reflected by snapshot listener
    private val localUpsertOverrides = linkedMapOf<String, PdfHighlightAnnotation>()
    private val localDeleteTombstones = linkedSetOf<String>()

    private var activePdfId: String = ""
    private var observedWindowPages: List<Int> = emptyList()
    private var pageListenerJob: Job? = null
    private var debounceSyncJob: Job? = null

    /**
     * Attaches the annotation session to an opened PDF and current page.
     * Calling again when turning pages shifts the page-wise listener window smoothly.
     */
    fun bindPdfPage(pdfId: String, pageNumber: Int, pageCount: Int) {
        val cleanPdfId = pdfId.trim()
        if (cleanPdfId.isBlank() || userId.isBlank()) return

        val safePage = pageNumber.coerceAtLeast(0)
        val safeTotal = pageCount.coerceAtLeast(0)

        if (activePdfId != cleanPdfId) {
            if (activePdfId.isNotBlank()) {
                flushPendingChangesNow()
            }
            resetInMemoryStateForNewPdf(cleanPdfId, safePage, safeTotal)
        } else {
            _uiState.update {
                it.copy(
                    currentPage = safePage,
                    pageCount = maxOf(it.pageCount, safeTotal)
                )
            }
        }

        val targetWindow = computePageWindow(safePage, safeTotal)
        if (targetWindow != observedWindowPages || pageListenerJob == null) {
            startPageWindowListener(cleanPdfId, targetWindow)
        }
    }

    private fun resetInMemoryStateForNewPdf(pdfId: String, pageNumber: Int, pageCount: Int) {
        pageListenerJob?.cancel()
        pageListenerJob = null
        debounceSyncJob?.cancel()
        debounceSyncJob = null

        activePdfId = pdfId
        observedWindowPages = emptyList()
        historyManager.clear()
        pendingQueue.clear()
        serverAnnotationsByPage.clear()
        knownServerIds.clear()
        localUpsertOverrides.clear()
        localDeleteTombstones.clear()

        _uiState.value = PdfAnnotationUiState(
            pdfId = pdfId,
            currentPage = pageNumber,
            pageCount = pageCount,
            toolMode = AnnotationToolMode.READ,
            selectedColor = HighlightColor.YELLOW,
            toolbarExpanded = false,
            syncStatus = AnnotationSyncStatus.Loading
        )
    }

    private fun computePageWindow(currentPage: Int, pageCount: Int): List<Int> {
        val pages = mutableListOf<Int>()
        if (currentPage > 0) pages.add(currentPage - 1)
        pages.add(currentPage)
        if (pageCount <= 0 || currentPage + 1 < pageCount) {
            pages.add(currentPage + 1)
        }
        return pages.distinct().sorted()
    }

    private fun startPageWindowListener(pdfId: String, windowPages: List<Int>) {
        observedWindowPages = windowPages
        pageListenerJob?.cancel()
        pageListenerJob = viewModelScope.launch {
            repository.observePageWindow(userId, pdfId, windowPages)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (error is CancellationException && firestoreError == null) {
                        throw error
                    }
                    val message = firestoreError?.localizedMessage
                        ?: error.localizedMessage
                        ?: "Unable to sync highlights right now."
                    _uiState.update {
                        it.copy(syncStatus = AnnotationSyncStatus.Error(message))
                    }
                }
                .collect { snapshot ->
                    if (pdfId != activePdfId) return@collect

                    snapshot.pageNumbers.forEach { page ->
                        val items = snapshot.itemsByPage[page].orEmpty()
                        serverAnnotationsByPage[page] = items
                        items.forEach { ann ->
                            // Once snapshot reflects our upsert (same hash/text), clear local override
                            val local = localUpsertOverrides[ann.id]
                            if (local != null &&
                                local.clientHash == ann.clientHash &&
                                local.selectedText == ann.selectedText
                            ) {
                                localUpsertOverrides.remove(ann.id)
                            }
                        }
                        // Remove tombstones for IDs that are no longer in snapshot for this page
                        val snapshotIdsOnPage = items.mapTo(hashSetOf()) { it.id }
                        val iterator = localDeleteTombstones.iterator()
                        while (iterator.hasNext()) {
                            val delId = iterator.next()
                            if (!snapshotIdsOnPage.contains(delId) && pendingQueue.isEmpty) {
                                iterator.remove()
                            }
                        }
                    }

                    // Keep track of confirmed server IDs for accurate set() vs update()
                    knownServerIds.addAll(snapshot.serverKnownIds)

                    val resolvedSync = when {
                        !pendingQueue.isEmpty -> AnnotationSyncStatus.Syncing
                        snapshot.hasPendingWrites -> AnnotationSyncStatus.OfflinePending(
                            pendingCount = maxOf(1, pendingQueue.pendingCount)
                        )
                        else -> AnnotationSyncStatus.Saved
                    }
                    publishMergedState(resolvedSync)
                }
        }
    }

    fun toggleToolbarExpanded() {
        _uiState.update { state ->
            val nextExpanded = !state.toolbarExpanded
            state.copy(
                toolbarExpanded = nextExpanded,
                toolMode = if (!nextExpanded) AnnotationToolMode.READ else state.toolMode
            )
        }
    }

    fun setToolMode(mode: AnnotationToolMode) {
        _uiState.update { state ->
            val resolved = if (state.toolMode == mode && mode != AnnotationToolMode.READ) {
                AnnotationToolMode.READ
            } else {
                mode
            }
            state.copy(
                toolMode = resolved,
                toolbarExpanded = if (resolved != AnnotationToolMode.READ) true else state.toolbarExpanded
            )
        }
    }

    fun selectColor(color: HighlightColor) {
        _uiState.update { state ->
            val nextMode = if (state.toolMode == AnnotationToolMode.PEN) {
                AnnotationToolMode.PEN
            } else {
                AnnotationToolMode.HIGHLIGHT
            }
            state.copy(
                selectedColor = color,
                toolMode = nextMode,
                toolbarExpanded = true
            )
        }
    }

    /**
     * Adds a new highlight on [pageNumber] if it does not duplicate an existing highlight.
     * Immediately updates UI optimistically and schedules debounced Firestore batch sync.
     */
    fun addHighlight(
        pageNumber: Int,
        rect: NormalizedRect,
        selectedText: String = ""
    ): Boolean {
        val pdfId = activePdfId
        if (pdfId.isBlank() || userId.isBlank()) return false

        val color = _uiState.value.selectedColor
        val cleanText = selectedText.trim().take(500)
        val hash = PdfAnnotationGeometry.computeClientHash(pageNumber, rect, color)
        val candidate = PdfHighlightAnnotation(
            id = "ann_${UUID.randomUUID().toString().replace("-", "").take(20)}",
            userId = userId,
            pdfId = pdfId,
            pageNumber = pageNumber,
            color = color.firestoreValue,
            left = rect.left.toDouble(),
            top = rect.top.toDouble(),
            right = rect.right.toDouble(),
            bottom = rect.bottom.toDouble(),
            selectedText = cleanText,
            kind = AnnotationKind.HIGHLIGHT.firestoreValue,
            strokePath = "",
            clientHash = hash
        )

        val existingOnPage = _uiState.value.annotationsByPage[pageNumber].orEmpty()
        if (PdfAnnotationGeometry.isDuplicateHighlight(candidate, existingOnPage)) {
            _uiState.update { it.copy(userNotice = "Already highlighted") }
            return false
        }

        historyManager.record(AnnotationCommand.Add(candidate))
        applyDeltaLocallyAndEnqueue(HistoryDelta(upserts = listOf(candidate)))
        return true
    }

    /**
     * Adds a new freehand pen stroke on [pageNumber] inside the existing per-user annotation storage.
     * Simplifies points with Douglas-Peucker so strokes remain crisp and lightweight in Firestore.
     */
    fun addPenStroke(
        pageNumber: Int,
        rawPoints: List<NormalizedPoint>
    ): Boolean {
        val pdfId = activePdfId
        if (pdfId.isBlank() || userId.isBlank() || rawPoints.size < 2) return false

        val simplified = PdfAnnotationGeometry.simplifyStrokePoints(rawPoints)
        val bounds = PdfAnnotationGeometry.computeStrokeBounds(simplified) ?: return false
        val encodedPath = PdfAnnotationGeometry.encodeStrokePoints(simplified)
        if (encodedPath.isBlank()) return false

        val color = _uiState.value.selectedColor
        val hash = PdfAnnotationGeometry.computePenStrokeHash(pageNumber, encodedPath, color)
        val candidate = PdfHighlightAnnotation(
            id = "pen_${UUID.randomUUID().toString().replace("-", "").take(20)}",
            userId = userId,
            pdfId = pdfId,
            pageNumber = pageNumber,
            color = color.firestoreValue,
            left = bounds.left.toDouble(),
            top = bounds.top.toDouble(),
            right = bounds.right.toDouble(),
            bottom = bounds.bottom.toDouble(),
            selectedText = "",
            kind = AnnotationKind.PEN.firestoreValue,
            strokePath = encodedPath,
            clientHash = hash
        )

        val existingOnPage = _uiState.value.annotationsByPage[pageNumber].orEmpty()
        if (PdfAnnotationGeometry.isDuplicateHighlight(candidate, existingOnPage)) {
            return false
        }

        historyManager.record(AnnotationCommand.Add(candidate))
        applyDeltaLocallyAndEnqueue(HistoryDelta(upserts = listOf(candidate)))
        return true
    }

    /**
     * Removes a single highlight or pen stroke via the Eraser tool (or inspector delete action).
     */
    fun eraseHighlight(annotation: PdfHighlightAnnotation) {
        if (activePdfId.isBlank() || annotation.id.isBlank()) return
        historyManager.record(AnnotationCommand.Remove(annotation))
        applyDeltaLocallyAndEnqueue(HistoryDelta(deleteIds = listOf(annotation.id)))
    }

    /**
     * Updates color and/or optional selectedText note on an existing highlight.
     */
    fun updateHighlightDetails(
        existing: PdfHighlightAnnotation,
        newColor: HighlightColor,
        newSelectedText: String
    ) {
        if (activePdfId.isBlank() || existing.id.isBlank()) return
        val cleanText = newSelectedText.trim().take(500)
        val newHash = PdfAnnotationGeometry.computeClientHash(
            pageNumber = existing.pageNumber,
            rect = existing.toNormalizedRect(),
            color = newColor
        )
        val updated = existing.copy(
            color = newColor.firestoreValue,
            selectedText = cleanText,
            clientHash = newHash
        )
        if (updated.color == existing.color && updated.selectedText == existing.selectedText) {
            return
        }
        historyManager.record(AnnotationCommand.Update(before = existing, after = updated))
        applyDeltaLocallyAndEnqueue(HistoryDelta(upserts = listOf(updated)))
    }

    fun undo() {
        val delta = historyManager.undo() ?: return
        applyDeltaLocallyAndEnqueue(delta)
    }

    fun redo() {
        val delta = historyManager.redo() ?: return
        applyDeltaLocallyAndEnqueue(delta)
    }

    /**
     * Clears ALL of the current user's personal annotations across all pages of the current PDF.
     * Should only be invoked after explicit user confirmation via the confirmation dialog.
     */
    fun clearAllAnnotationsForCurrentPdf() {
        val pdfId = activePdfId
        if (pdfId.isBlank() || userId.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(syncStatus = AnnotationSyncStatus.Syncing) }

            val allMap = linkedMapOf<String, PdfHighlightAnnotation>()
            // Collect everything currently loaded locally
            _uiState.value.annotationsByPage.values.flatten().forEach { allMap[it.id] = it }
            localUpsertOverrides.values.forEach { allMap[it.id] = it }

            // Also fetch any annotations on other pages of the same PDF from Firestore/cache
            val remoteResult = withContext(ioDispatcher) {
                repository.fetchAllAnnotationsForPdf(userId, pdfId)
            }
            remoteResult.getOrNull()?.forEach { ann ->
                if (!localDeleteTombstones.contains(ann.id)) {
                    allMap.putIfAbsent(ann.id, ann)
                    knownServerIds.add(ann.id)
                }
            }

            val allToRemove = allMap.values.toList()
            if (allToRemove.isEmpty()) {
                _uiState.update {
                    it.copy(
                        syncStatus = AnnotationSyncStatus.Saved,
                        userNotice = "No annotations to clear on this PDF."
                    )
                }
                return@launch
            }

            historyManager.record(AnnotationCommand.ClearAll(allToRemove))
            applyDeltaLocallyAndEnqueue(
                delta = HistoryDelta(deleteIds = allToRemove.map { it.id }),
                immediateFlush = true
            )
            _uiState.update {
                it.copy(userNotice = "Cleared ${allToRemove.size} annotation${if (allToRemove.size == 1) "" else "s"} from this PDF.")
            }
        }
    }

    fun retryPendingSync() {
        if (activePdfId.isBlank()) return
        scheduleDebouncedSync(immediate = true)
    }

    fun clearUserNotice() {
        _uiState.update { it.copy(userNotice = null) }
    }

    private fun applyDeltaLocallyAndEnqueue(
        delta: HistoryDelta,
        immediateFlush: Boolean = false
    ) {
        delta.upserts.forEach { ann ->
            localDeleteTombstones.remove(ann.id)
            localUpsertOverrides[ann.id] = ann
            pendingQueue.enqueueUpsert(ann)
        }
        delta.deleteIds.forEach { id ->
            localUpsertOverrides.remove(id)
            localDeleteTombstones.add(id)
            pendingQueue.enqueueDelete(id, existsOnServer = knownServerIds.contains(id))
        }

        val status = if (pendingQueue.isEmpty) {
            AnnotationSyncStatus.Saved
        } else {
            AnnotationSyncStatus.Syncing
        }
        publishMergedState(status)

        if (!pendingQueue.isEmpty) {
            scheduleDebouncedSync(immediate = immediateFlush)
        }
    }

    private fun publishMergedState(syncStatus: AnnotationSyncStatus) {
        val mergedByPage = linkedMapOf<Int, MutableList<PdfHighlightAnnotation>>()

        // Start from server/cached snapshots minus local tombstones
        serverAnnotationsByPage.forEach { (page, list) ->
            val filtered = list.filterNot { localDeleteTombstones.contains(it.id) }.toMutableList()
            mergedByPage[page] = filtered
        }

        // Apply local optimistic upserts
        localUpsertOverrides.values.forEach { ann ->
            val pageList = mergedByPage.getOrPut(ann.pageNumber) { mutableListOf() }
            val idx = pageList.indexOfFirst { it.id == ann.id }
            if (idx >= 0) {
                pageList[idx] = ann
            } else {
                pageList.add(ann)
            }
        }

        _uiState.update { state ->
            state.copy(
                annotationsByPage = mergedByPage.mapValues { it.value.toList() },
                canUndo = historyManager.canUndo,
                canRedo = historyManager.canRedo,
                syncStatus = syncStatus
            )
        }
    }

    private fun scheduleDebouncedSync(immediate: Boolean) {
        debounceSyncJob?.cancel()
        debounceSyncJob = viewModelScope.launch {
            if (!immediate) {
                delay(debounceMillis)
            }
            flushBatchInternal(targetPdfId = activePdfId)
        }
    }

    /**
     * Immediately flushes any pending debounced edits (e.g., when closing the PDF reader)
     * inside `NonCancellable` so edits made right before exiting are never dropped.
     */
    fun flushPendingChangesNow() {
        val pdfToFlush = activePdfId
        if (pdfToFlush.isBlank() || pendingQueue.isEmpty) return
        debounceSyncJob?.cancel()
        viewModelScope.launch {
            withContext(NonCancellable) {
                flushBatchInternal(targetPdfId = pdfToFlush)
            }
        }
    }

    private suspend fun flushBatchInternal(targetPdfId: String) {
        if (targetPdfId.isBlank() || pendingQueue.isEmpty) return
        val batch = pendingQueue.drainBatch()
        if (batch.upserts.isEmpty() && batch.deleteIds.isEmpty()) return

        _uiState.update { it.copy(syncStatus = AnnotationSyncStatus.Syncing) }

        val serverIdsSnapshot = knownServerIds.toSet()
        val result = withContext(ioDispatcher) {
            repository.commitBatchChanges(
                userId = userId,
                pdfId = targetPdfId,
                upserts = batch.upserts,
                deleteIds = batch.deleteIds,
                knownServerIds = serverIdsSnapshot
            )
        }

        result.fold(
            onSuccess = { outcome ->
                // Update known server IDs for accurate future set() vs update()
                batch.deleteIds.forEach { knownServerIds.remove(it) }
                if (outcome == PdfAnnotationRepository.CommitOutcome.SYNCED_CLOUD) {
                    batch.upserts.forEach { knownServerIds.add(it.id) }
                }

                // If more changes arrived while committing, flush them on next debounce cycle
                if (!pendingQueue.isEmpty) {
                    scheduleDebouncedSync(immediate = false)
                } else {
                    val nextStatus = when (outcome) {
                        PdfAnnotationRepository.CommitOutcome.SYNCED_CLOUD -> AnnotationSyncStatus.Saved
                        PdfAnnotationRepository.CommitOutcome.QUEUED_OFFLINE ->
                            AnnotationSyncStatus.OfflinePending(batch.upserts.size + batch.deleteIds.size)
                    }
                    _uiState.update { it.copy(syncStatus = nextStatus) }
                }
            },
            onFailure = { error ->
                // Re-queue unsent edits so retry or next edit syncs cleanly without data loss
                pendingQueue.requeueOnFailure(batch)
                _uiState.update {
                    it.copy(
                        syncStatus = AnnotationSyncStatus.Error(
                            error.localizedMessage ?: "Sync paused. Tap to retry."
                        )
                    )
                }
            }
        )
    }

    override fun onCleared() {
        pageListenerJob?.cancel()
        debounceSyncJob?.cancel()
        super.onCleared()
    }
}
