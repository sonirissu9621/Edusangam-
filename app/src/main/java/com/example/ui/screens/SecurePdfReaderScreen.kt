package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Point
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.PdfAnnotationGeometry
import com.example.model.AnnotationToolMode
import com.example.model.HighlightColor
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import com.example.model.StudyMaterial
import com.example.ui.components.ClearAllAnnotationsDialog
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.HighlightInspectorDialog
import com.example.ui.components.PdfFloatingAnnotationToolbar
import com.example.ui.components.PdfHighlightsCanvas
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.GoldLight
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.viewmodel.PdfAnnotationUiState
import com.example.viewmodel.PdfReaderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class ReaderPaperTone(val label: String, val bgColor: Color, val pageTint: Int) {
    DAY("Day", Color(0xFFEEF4FC), AndroidColor.WHITE),
    SEPIA("Sepia", Color(0xFFECE3D3), AndroidColor.rgb(250, 244, 232)),
    NIGHT("Night", Color(0xFF14243D), AndroidColor.rgb(235, 238, 245))
}

private tailrec fun Context.findOwnerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findOwnerActivity()
    else -> null
}

/**
 * Screen 15: Secure In-App PDF Reader with Landscape & Immersive Full-Screen Mode.
 * - Backend vault authorization verified prior to chunk decryption.
 * - Zero download, share, print, or external intent actions.
 * - Dynamic user-specific visible diagonal watermark on every rendered page.
 * - FLAG_SECURE applied while open & private temp cache purged immediately on exit.
 * - Orientation & system bars cleanly restored whenever leaving the reader.
 */
@Composable
fun SecurePdfReaderScreen(
    material: StudyMaterial?,
    readerState: PdfReaderState,
    watermarkIdentity: String,
    onLoadPdf: (Context, StudyMaterial) -> Unit,
    onClosePdf: (Context) -> Unit,
    onBack: () -> Unit,
    annotationUiState: PdfAnnotationUiState? = null,
    onBindAnnotationPage: (pdfId: String, pageNumber: Int, pageCount: Int) -> Unit = { _, _, _ -> },
    onToggleAnnotationToolbar: () -> Unit = {},
    onSetAnnotationToolMode: (AnnotationToolMode) -> Unit = {},
    onSelectHighlightColor: (HighlightColor) -> Unit = {},
    onAddHighlight: (pageNumber: Int, rect: NormalizedRect, selectedText: String) -> Unit = { _, _, _ -> },
    onAddPenStroke: (pageNumber: Int, points: List<NormalizedPoint>) -> Unit = { _, _ -> },
    onEraseHighlight: (PdfHighlightAnnotation) -> Unit = {},
    onUpdateHighlight: (PdfHighlightAnnotation, HighlightColor, String) -> Unit = { _, _, _ -> },
    onUndoAnnotation: () -> Unit = {},
    onRedoAnnotation: () -> Unit = {},
    onClearAllAnnotations: () -> Unit = {},
    onRetryAnnotationSync: () -> Unit = {},
    onDismissAnnotationNotice: () -> Unit = {},
    onFlushAnnotations: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findOwnerActivity() }
    val initialOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    var paperToneOrdinal by rememberSaveable { mutableIntStateOf(ReaderPaperTone.DAY.ordinal) }
    val paperTone = ReaderPaperTone.entries[paperToneOrdinal.coerceIn(0, ReaderPaperTone.entries.lastIndex)]
    var isLandscape by rememberSaveable { mutableStateOf(false) }
    var isFullScreen by rememberSaveable { mutableStateOf(false) }
    var showFullScreenHud by remember { mutableStateOf(true) }

    // Apply FLAG_SECURE while reader is active; flush pending annotations, restore orientation & purge cache on exit
    DisposableEffect(activity, view) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            onFlushAnnotations()
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (window != null) {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = initialOrientation
            onClosePdf(context)
        }
    }

    // Apply requested orientation scoped strictly to the PDF Reader
    LaunchedEffect(isLandscape, activity) {
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            initialOrientation
        }
    }

    // Hide/show system bars cleanly in full-screen reading mode
    LaunchedEffect(isFullScreen, activity, view) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (isFullScreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            showFullScreenHud = false
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            showFullScreenHud = true
        }
    }

    // Pressing Back while in Full-Screen exits Full-Screen cleanly first
    BackHandler(enabled = isFullScreen) {
        isFullScreen = false
    }

    LaunchedEffect(material?.id) {
        if (material != null) {
            onLoadPdf(context, material)
        }
    }

    val cyclePaperTone: () -> Unit = {
        paperToneOrdinal = (paperToneOrdinal + 1) % ReaderPaperTone.entries.size
    }

    val toggleLandscape: () -> Unit = {
        isLandscape = !isLandscape
    }

    val toggleFullScreen: () -> Unit = {
        isFullScreen = !isFullScreen
    }

    Scaffold(
        contentWindowInsets = if (isFullScreen) WindowInsets(0, 0, 0, 0) else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!isFullScreen) {
                EduTopAppBar(
                    title = material?.title ?: "Protected PDF Reader",
                    subtitle = "In-App Only • Watermarked • No Download",
                    onBack = onBack,
                    actions = {
                        IconButton(
                            onClick = toggleLandscape,
                            modifier = Modifier.testTag("reader_orientation_toggle")
                        ) {
                            Icon(
                                imageVector = if (isLandscape) {
                                    Icons.Default.StayCurrentPortrait
                                } else {
                                    Icons.Default.StayCurrentLandscape
                                },
                                contentDescription = if (isLandscape) "Switch to portrait mode" else "Switch to landscape mode",
                                tint = RoyalBluePrimary
                            )
                        }
                        IconButton(
                            onClick = toggleFullScreen,
                            modifier = Modifier.testTag("reader_fullscreen_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Enter full-screen reading mode",
                                tint = RoyalBluePrimary
                            )
                        }
                        IconButton(
                            onClick = cyclePaperTone,
                            modifier = Modifier.testTag("reader_contrast_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Contrast,
                                contentDescription = "Toggle reading theme",
                                tint = RoyalBluePrimary
                            )
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(paperTone.bgColor)
        ) {
            when (readerState) {
                is PdfReaderState.Idle,
                is PdfReaderState.Loading -> {
                    val msg = (readerState as? PdfReaderState.Loading)?.progressMessage
                        ?: "Authorizing secure reading session…"
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = RoyalBluePrimary)
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (paperTone == ReaderPaperTone.NIGHT) PureWhite else NavyDeep
                        )
                    }
                }

                is PdfReaderState.DeniedOrError -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyAcademicState(
                            icon = Icons.Default.Lock,
                            title = "Protected Study Material Locked",
                            description = readerState.message,
                            actionLabel = "Go Back",
                            onAction = onBack
                        )
                    }
                }

                is PdfReaderState.Ready -> {
                    ProtectedPdfPageCanvas(
                        pdfFile = readerState.pdfFile,
                        pdfId = material?.id.orEmpty(),
                        title = material?.title ?: "Protected PDF",
                        watermarkLine = watermarkIdentity,
                        paperTone = paperTone,
                        isFullScreen = isFullScreen,
                        isLandscape = isLandscape,
                        showFullScreenHud = showFullScreenHud,
                        onToggleFullScreenHud = { showFullScreenHud = !showFullScreenHud },
                        onToggleLandscape = toggleLandscape,
                        onToggleFullScreen = toggleFullScreen,
                        onCyclePaperTone = cyclePaperTone,
                        onBack = onBack,
                        annotationUiState = annotationUiState,
                        onBindAnnotationPage = onBindAnnotationPage,
                        onToggleAnnotationToolbar = onToggleAnnotationToolbar,
                        onSetAnnotationToolMode = onSetAnnotationToolMode,
                        onSelectHighlightColor = onSelectHighlightColor,
                        onAddHighlight = onAddHighlight,
                        onAddPenStroke = onAddPenStroke,
                        onEraseHighlight = onEraseHighlight,
                        onUpdateHighlight = onUpdateHighlight,
                        onUndoAnnotation = onUndoAnnotation,
                        onRedoAnnotation = onRedoAnnotation,
                        onClearAllAnnotations = onClearAllAnnotations,
                        onRetryAnnotationSync = onRetryAnnotationSync,
                        onDismissAnnotationNotice = onDismissAnnotationNotice
                    )
                }
            }
        }
    }
}

@Composable
private fun ProtectedPdfPageCanvas(
    pdfFile: File,
    pdfId: String = "",
    title: String = "",
    watermarkLine: String,
    paperTone: ReaderPaperTone,
    isFullScreen: Boolean = false,
    isLandscape: Boolean = false,
    showFullScreenHud: Boolean = true,
    onToggleFullScreenHud: () -> Unit = {},
    onToggleLandscape: () -> Unit = {},
    onToggleFullScreen: () -> Unit = {},
    onCyclePaperTone: () -> Unit = {},
    onBack: () -> Unit = {},
    annotationUiState: PdfAnnotationUiState? = null,
    onBindAnnotationPage: (pdfId: String, pageNumber: Int, pageCount: Int) -> Unit = { _, _, _ -> },
    onToggleAnnotationToolbar: () -> Unit = {},
    onSetAnnotationToolMode: (AnnotationToolMode) -> Unit = {},
    onSelectHighlightColor: (HighlightColor) -> Unit = {},
    onAddHighlight: (pageNumber: Int, rect: NormalizedRect, selectedText: String) -> Unit = { _, _, _ -> },
    onAddPenStroke: (pageNumber: Int, points: List<NormalizedPoint>) -> Unit = { _, _ -> },
    onEraseHighlight: (PdfHighlightAnnotation) -> Unit = {},
    onUpdateHighlight: (PdfHighlightAnnotation, HighlightColor, String) -> Unit = { _, _, _ -> },
    onUndoAnnotation: () -> Unit = {},
    onRedoAnnotation: () -> Unit = {},
    onClearAllAnnotations: () -> Unit = {},
    onRetryAnnotationSync: () -> Unit = {},
    onDismissAnnotationNotice: () -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val isCurrentlyLandscape = isLandscape || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val coroutineScope = rememberCoroutineScope()

    var pageCount by rememberSaveable(pdfFile.absolutePath) { mutableIntStateOf(0) }
    var currentPage by rememberSaveable(pdfFile.absolutePath) { mutableIntStateOf(0) }
    var zoomScale by rememberSaveable(pdfFile.absolutePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(pdfFile.absolutePath) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var pageBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var activePreviewRect by remember { mutableStateOf<NormalizedRect?>(null) }
    var activePenPoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var inspectingAnnotation by remember { mutableStateOf<PdfHighlightAnnotation?>(null) }
    val dateStamp = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date()) }
    val textMeasurer = rememberTextMeasurer()

    val annotationsEnabled = annotationUiState != null && pdfId.isNotBlank()
    val activeToolMode = if (annotationsEnabled) annotationUiState!!.toolMode else AnnotationToolMode.READ
    val selectedHighlightColor = annotationUiState?.selectedColor ?: HighlightColor.YELLOW
    val pageAnnotations = if (annotationsEnabled) {
        annotationUiState!!.annotationsByPage[currentPage].orEmpty()
    } else {
        emptyList()
    }

    val latestAnnotations by rememberUpdatedState(pageAnnotations)
    val latestBitmap by rememberUpdatedState(renderedBitmap)
    val latestPageBoxSize by rememberUpdatedState(pageBoxSize)
    val latestCurrentPage by rememberUpdatedState(currentPage)
    val latestToolMode by rememberUpdatedState(activeToolMode)
    val latestIsFullScreen by rememberUpdatedState(isFullScreen)
    val latestOnAddHighlight by rememberUpdatedState(onAddHighlight)
    val latestOnAddPenStroke by rememberUpdatedState(onAddPenStroke)
    val latestOnEraseHighlight by rememberUpdatedState(onEraseHighlight)

    // Bind page-wise Firestore annotation listener whenever PDF or currentPage changes
    LaunchedEffect(pdfId, currentPage, pageCount, annotationsEnabled) {
        if (annotationsEnabled && pdfId.isNotBlank()) {
            onBindAnnotationPage(pdfId, currentPage, pageCount)
        }
    }

    // Auto-dismiss brief annotation feedback pill
    LaunchedEffect(annotationUiState?.userNotice) {
        if (!annotationUiState?.userNotice.isNullOrBlank()) {
            delay(2_200L)
            onDismissAnnotationNotice()
        }
    }

    val renderWidthPx = if (isCurrentlyLandscape) 1920 else 1440

    LaunchedEffect(pdfFile.absolutePath, currentPage, paperTone, renderWidthPx) {
        withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        pageCount = total
                        if (total > 0) {
                            val safeIndex = currentPage.coerceIn(0, total - 1)
                            if (safeIndex != currentPage) {
                                currentPage = safeIndex
                            }
                            renderer.openPage(safeIndex).use { page ->
                                val scale = renderWidthPx.toFloat() / page.width.coerceAtLeast(1)
                                val targetHeight = (page.height * scale).toInt().coerceIn(400, 3200)
                                val bmp = Bitmap.createBitmap(renderWidthPx, targetHeight, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(paperTone.pageTint)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                renderedBitmap = bmp
                                renderError = null
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                renderError = e.localizedMessage ?: "Unable to render PDF page."
            }
        }
    }

    val clampPanOffset: (Offset, Float) -> Offset = { candidate, scale ->
        if (scale <= 1.02f || viewportSize.width == 0 || viewportSize.height == 0) {
            Offset.Zero
        } else {
            val maxX = (viewportSize.width * (scale - 1f)) / 2f
            val maxY = (viewportSize.height * (scale - 1f)) / 2f
            Offset(
                x = candidate.x.coerceIn(-maxX, maxX),
                y = candidate.y.coerceIn(-maxY, maxY)
            )
        }
    }

    val goToPage: (Int) -> Unit = { target ->
        if (pageCount > 0) {
            currentPage = target.coerceIn(0, pageCount - 1)
            panOffset = Offset.Zero
        }
    }

    val adjustZoom: (Float) -> Unit = { delta ->
        val next = (zoomScale + delta).coerceIn(1f, 3.5f)
        zoomScale = next
        panOffset = clampPanOffset(panOffset, next)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Page viewport with pinch-zoom, smooth clamped panning, double-tap zoom & annotation overlay
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { newSize ->
                        viewportSize = newSize
                        panOffset = clampPanOffset(panOffset, zoomScale)
                    }
                    .pointerInput(activeToolMode) {
                        if (activeToolMode == AnnotationToolMode.READ) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                zoomScale = nextScale
                                panOffset = if (nextScale > 1.02f) {
                                    clampPanOffset(panOffset + pan, nextScale)
                                } else {
                                    Offset.Zero
                                }
                            }
                        } else {
                            // Keep 2-finger pinch-zoom & pan responsive even while Highlight/Eraser is active
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.5f)
                                        zoomScale = nextScale
                                        panOffset = if (nextScale > 1.02f) {
                                            clampPanOffset(panOffset + panChange, nextScale)
                                        } else {
                                            Offset.Zero
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    }
                    .padding(if (isFullScreen) 2.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (renderError != null) {
                    Text(renderError!!, color = MaterialTheme.colorScheme.error)
                } else if (renderedBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(if (isFullScreen) 4.dp else 12.dp))
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                            .onSizeChanged { newSize -> pageBoxSize = newSize }
                            .pointerInput(annotationsEnabled, activeToolMode) {
                                if (activeToolMode == AnnotationToolMode.READ) {
                                    detectTapGestures(
                                        onTap = { tapPos ->
                                            val bmp = latestBitmap
                                            if (annotationsEnabled && bmp != null && !latestIsFullScreen) {
                                                val bounds = PdfAnnotationGeometry.computeFittedPageBounds(
                                                    containerWidth = latestPageBoxSize.width.toFloat(),
                                                    containerHeight = latestPageBoxSize.height.toFloat(),
                                                    bitmapWidth = bmp.width,
                                                    bitmapHeight = bmp.height
                                                )
                                                val norm = PdfAnnotationGeometry.containerPointToNormalized(
                                                    x = tapPos.x,
                                                    y = tapPos.y,
                                                    pageBounds = bounds
                                                )
                                                val hit = norm?.let { (nx, ny) ->
                                                    PdfAnnotationGeometry.hitTestAnnotation(
                                                        normalizedX = nx,
                                                        normalizedY = ny,
                                                        annotationsOnPage = latestAnnotations.filterNot { it.isPenStroke }
                                                    )
                                                }
                                                if (hit != null) {
                                                    inspectingAnnotation = hit
                                                    return@detectTapGestures
                                                }
                                            }
                                            if (latestIsFullScreen) onToggleFullScreenHud()
                                        },
                                        onDoubleTap = {
                                            val nextScale = if (zoomScale > 1.25f) 1f else 2.1f
                                            zoomScale = nextScale
                                            panOffset = if (nextScale <= 1.02f) {
                                                Offset.Zero
                                            } else {
                                                clampPanOffset(panOffset, nextScale)
                                            }
                                        }
                                    )
                                } else if (activeToolMode == AnnotationToolMode.HIGHLIGHT && annotationsEnabled) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val start = down.position
                                        var end = start
                                        var canceledByMultiTouch = false
                                        val bmp = latestBitmap
                                        val bounds = if (bmp != null) {
                                            PdfAnnotationGeometry.computeFittedPageBounds(
                                                containerWidth = latestPageBoxSize.width.toFloat(),
                                                containerHeight = latestPageBoxSize.height.toFloat(),
                                                bitmapWidth = bmp.width,
                                                bitmapHeight = bmp.height
                                            )
                                        } else null

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.size >= 2) {
                                                canceledByMultiTouch = true
                                                activePreviewRect = null
                                                break
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) {
                                                if (change != null) end = change.position
                                                break
                                            }
                                            end = change.position
                                            if (bounds != null && bounds.isValid) {
                                                activePreviewRect = PdfAnnotationGeometry.containerDragToNormalizedRect(
                                                    startX = start.x,
                                                    startY = start.y,
                                                    endX = end.x,
                                                    endY = end.y,
                                                    pageBounds = bounds
                                                )
                                            }
                                            change.consume()
                                        }

                                        if (!canceledByMultiTouch && bounds != null && bounds.isValid) {
                                            val finalRect = PdfAnnotationGeometry.containerDragToNormalizedRect(
                                                startX = start.x,
                                                startY = start.y,
                                                endX = end.x,
                                                endY = end.y,
                                                pageBounds = bounds
                                            )
                                            if (finalRect != null) {
                                                val capturedPage = latestCurrentPage
                                                coroutineScope.launch {
                                                    val extracted = extractPdfSelectedTextBestEffort(
                                                        pdfFile = pdfFile,
                                                        pageIndex = capturedPage,
                                                        rect = finalRect
                                                    )
                                                    latestOnAddHighlight(capturedPage, finalRect, extracted)
                                                    activePreviewRect = null
                                                }
                                            } else {
                                                activePreviewRect = null
                                            }
                                        } else {
                                            activePreviewRect = null
                                        }
                                    }
                                } else if (activeToolMode == AnnotationToolMode.PEN && annotationsEnabled) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val bmp = latestBitmap
                                        val bounds = if (bmp != null) {
                                            PdfAnnotationGeometry.computeFittedPageBounds(
                                                containerWidth = latestPageBoxSize.width.toFloat(),
                                                containerHeight = latestPageBoxSize.height.toFloat(),
                                                bitmapWidth = bmp.width,
                                                bitmapHeight = bmp.height
                                            )
                                        } else null

                                        val collected = ArrayList<NormalizedPoint>(64)
                                        var canceledByMultiTouch = false

                                        fun appendPoint(pos: Offset) {
                                            if (bounds == null || !bounds.isValid) return
                                            val norm = PdfAnnotationGeometry.containerPointToNormalized(
                                                x = pos.x,
                                                y = pos.y,
                                                pageBounds = bounds
                                            ) ?: return
                                            val pt = NormalizedPoint(norm.first, norm.second)
                                            val prev = collected.lastOrNull()
                                            if (prev == null) {
                                                collected.add(pt)
                                                activePenPoints = collected.toList()
                                            } else {
                                                val dx = pt.x - prev.x
                                                val dy = pt.y - prev.y
                                                if (dx * dx + dy * dy >= 0.00000225f) { // >= 0.0015 normalized distance
                                                    collected.add(pt)
                                                    activePenPoints = collected.toList()
                                                }
                                            }
                                        }

                                        appendPoint(down.position)
                                        down.consume()

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.size >= 2) {
                                                canceledByMultiTouch = true
                                                activePenPoints = emptyList()
                                                break
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) {
                                                if (change != null) appendPoint(change.position)
                                                break
                                            }
                                            appendPoint(change.position)
                                            change.consume()
                                        }

                                        val capturedPoints = collected.toList()
                                        activePenPoints = emptyList()
                                        if (!canceledByMultiTouch && capturedPoints.size >= 2) {
                                            latestOnAddPenStroke(latestCurrentPage, capturedPoints)
                                        }
                                    }
                                } else if (activeToolMode == AnnotationToolMode.ERASE && annotationsEnabled) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val erasedThisGesture = hashSetOf<String>()

                                        fun eraseAt(position: Offset) {
                                            val bmp = latestBitmap ?: return
                                            val bounds = PdfAnnotationGeometry.computeFittedPageBounds(
                                                containerWidth = latestPageBoxSize.width.toFloat(),
                                                containerHeight = latestPageBoxSize.height.toFloat(),
                                                bitmapWidth = bmp.width,
                                                bitmapHeight = bmp.height
                                            )
                                            val norm = PdfAnnotationGeometry.containerPointToNormalized(
                                                x = position.x,
                                                y = position.y,
                                                pageBounds = bounds
                                            ) ?: return
                                            val hit = PdfAnnotationGeometry.hitTestAnnotation(
                                                normalizedX = norm.first,
                                                normalizedY = norm.second,
                                                annotationsOnPage = latestAnnotations
                                            )
                                            if (hit != null && erasedThisGesture.add(hit.id)) {
                                                latestOnEraseHighlight(hit)
                                            }
                                        }

                                        eraseAt(down.position)
                                        down.consume()

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.size >= 2) break
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) break
                                            eraseAt(change.position)
                                            change.consume()
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = renderedBitmap!!.asImageBitmap(),
                            contentDescription = "Protected PDF page ${currentPage + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Private per-user PDF highlights & pen strokes layer (pixel-locked to fitted page bounds)
                        if (annotationsEnabled && renderedBitmap != null) {
                            PdfHighlightsCanvas(
                                annotations = pageAnnotations,
                                bitmapWidth = renderedBitmap!!.width,
                                bitmapHeight = renderedBitmap!!.height,
                                previewRect = activePreviewRect,
                                previewColor = selectedHighlightColor,
                                isEraserActive = activeToolMode == AnnotationToolMode.ERASE,
                                activePenPoints = activePenPoints,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Dynamic visible user-specific diagonal watermark overlay
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stamp = "EDUSANGAM • $watermarkLine • $dateStamp"
                            val style = TextStyle(
                                color = NavyDeep.copy(alpha = 0.14f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val measured = textMeasurer.measure(stamp, style)
                            val rows = 4
                            for (row in 0 until rows) {
                                val y = size.height * (row + 0.5f) / rows
                                rotate(degrees = -28f, pivot = Offset(size.width / 2f, y)) {
                                    drawText(
                                        textLayoutResult = measured,
                                        topLeft = Offset(
                                            x = (size.width - measured.size.width) / 2f,
                                            y = y - measured.size.height / 2f
                                        )
                                    )
                                }
                            }
                        }
                    }
                } else {
                    CircularProgressIndicator(color = RoyalBluePrimary)
                }
            }

            // Standard Bottom Reader Controls (shown when NOT in full-screen)
            if (!isFullScreen) {
                Surface(
                    color = PureWhite,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column {
                        HorizontalDivider(color = BlueBorderSoft, thickness = 1.dp)
                        Column(
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = if (isCurrentlyLandscape) 4.dp else 8.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (pageCount > 1) {
                                Slider(
                                    value = currentPage.toFloat(),
                                    onValueChange = { goToPage(it.toInt()) },
                                    valueRange = 0f..(pageCount - 1).toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = RoyalBluePrimary,
                                        activeTrackColor = RoyalBluePrimary,
                                        inactiveTrackColor = SkyBlueLight
                                    )
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { goToPage(currentPage - 1) },
                                        enabled = currentPage > 0,
                                        modifier = Modifier.testTag("reader_prev_page")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.NavigateBefore,
                                            contentDescription = "Previous page",
                                            tint = RoyalBlueDeep
                                        )
                                    }
                                    Text(
                                        text = "Page ${if (pageCount == 0) 0 else currentPage + 1} / $pageCount",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = RoyalBlueDeep,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    IconButton(
                                        onClick = { goToPage(currentPage + 1) },
                                        enabled = currentPage < pageCount - 1,
                                        modifier = Modifier.testTag("reader_next_page")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.NavigateNext,
                                            contentDescription = "Next page",
                                            tint = RoyalBlueDeep
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { adjustZoom(-0.35f) },
                                        modifier = Modifier.testTag("reader_zoom_out")
                                    ) {
                                        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = RoyalBlueDeep)
                                    }
                                    Text(
                                        text = "${(zoomScale * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NavyDeep,
                                        fontWeight = FontWeight.Medium
                                    )
                                    IconButton(
                                        onClick = { adjustZoom(0.35f) },
                                        modifier = Modifier.testTag("reader_zoom_in")
                                    ) {
                                        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = RoyalBlueDeep)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Always-accessible subtle floating Exit Full-Screen pill when HUD is hidden
        if (isFullScreen && !showFullScreenHud) {
            Surface(
                color = NavyDeep.copy(alpha = 0.62f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
            ) {
                IconButton(
                    onClick = onToggleFullScreen,
                    modifier = Modifier.testTag("reader_exit_fullscreen_pill")
                ) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit full-screen mode",
                        tint = PureWhite
                    )
                }
            }
        }

        // Translucent Full-Screen Overlay HUD (tap page to show/hide)
        AnimatedVisibility(
            visible = isFullScreen && showFullScreenHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = NavyDeep.copy(alpha = 0.86f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = PureWhite
                        )
                    }
                    Text(
                        text = title.ifBlank { "Protected PDF" },
                        style = MaterialTheme.typography.titleSmall,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onToggleLandscape,
                        modifier = Modifier.testTag("reader_hud_orientation_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ScreenRotation,
                            contentDescription = if (isLandscape) "Switch to portrait" else "Switch to landscape",
                            tint = GoldLight
                        )
                    }
                    IconButton(onClick = onCyclePaperTone) {
                        Icon(
                            imageVector = Icons.Default.Contrast,
                            contentDescription = "Toggle reading theme",
                            tint = PureWhite
                        )
                    }
                    IconButton(
                        onClick = onToggleFullScreen,
                        modifier = Modifier.testTag("reader_hud_exit_fullscreen")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FullscreenExit,
                            contentDescription = "Exit full-screen mode",
                            tint = GoldLight
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isFullScreen && showFullScreenHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Surface(
                color = NavyDeep.copy(alpha = 0.88f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (pageCount > 1) {
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { goToPage(it.toInt()) },
                            valueRange = 0f..(pageCount - 1).toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = GoldLight,
                                activeTrackColor = GoldLight,
                                inactiveTrackColor = PureWhite.copy(alpha = 0.3f)
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { goToPage(currentPage - 1) },
                                enabled = currentPage > 0
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.NavigateBefore,
                                    contentDescription = "Previous page",
                                    tint = PureWhite
                                )
                            }
                            Text(
                                text = "${if (pageCount == 0) 0 else currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = PureWhite,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = { goToPage(currentPage + 1) },
                                enabled = currentPage < pageCount - 1
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.NavigateNext,
                                    contentDescription = "Next page",
                                    tint = PureWhite
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { adjustZoom(-0.35f) }) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = PureWhite)
                            }
                            Text(
                                text = "${(zoomScale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldLight,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = { adjustZoom(0.35f) }) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = PureWhite)
                            }
                        }
                    }
                }
            }
        }

        // Compact Floating Annotation Toolbar (shown in normal mode or when full-screen HUD/toolbar is visible)
        if (annotationsEnabled && annotationUiState != null &&
            (!isFullScreen || showFullScreenHud || annotationUiState.toolbarExpanded)
        ) {
            PdfFloatingAnnotationToolbar(
                uiState = annotationUiState,
                isDarkSurface = isFullScreen || paperTone == ReaderPaperTone.NIGHT,
                onToggleExpanded = onToggleAnnotationToolbar,
                onSetToolMode = onSetAnnotationToolMode,
                onSelectColor = onSelectHighlightColor,
                onUndo = onUndoAnnotation,
                onRedo = onRedoAnnotation,
                onRequestClearAll = { showClearAllDialog = true },
                onRetrySync = onRetryAnnotationSync,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = if (isFullScreen) 64.dp else 10.dp,
                        end = 10.dp
                    )
            )
        }

        // Subtle auto-dismissing feedback toast for annotation actions
        val notice = annotationUiState?.userNotice
        AnimatedVisibility(
            visible = annotationsEnabled && !notice.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isFullScreen) 96.dp else 112.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                color = NavyDeep.copy(alpha = 0.90f),
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 4.dp
            ) {
                Text(
                    text = notice.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = PureWhite,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        if (showClearAllDialog) {
            ClearAllAnnotationsDialog(
                pdfTitle = title,
                onConfirm = {
                    showClearAllDialog = false
                    onClearAllAnnotations()
                },
                onDismiss = { showClearAllDialog = false }
            )
        }

        inspectingAnnotation?.let { selected ->
            HighlightInspectorDialog(
                annotation = selected,
                onSave = { newColor, newNote ->
                    onUpdateHighlight(selected, newColor, newNote)
                    inspectingAnnotation = null
                },
                onDelete = {
                    onEraseHighlight(selected)
                    inspectingAnnotation = null
                },
                onDismiss = { inspectingAnnotation = null }
            )
        }
    }
}

/**
 * Best-effort extraction of underlying PDF text inside the highlighted normalized rectangle.
 * Uses Android 15+ (`API 35+`) `PdfRenderer.Page.selectContent` when available; safely returns ""
 * on Android 7–14 or scanned image PDFs without ever blocking or throwing.
 */
private suspend fun extractPdfSelectedTextBestEffort(
    pdfFile: File,
    pageIndex: Int,
    rect: NormalizedRect
): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        return ""
    }
    return withTimeoutOrNull(180L) {
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) return@runCatching ""
                        renderer.openPage(pageIndex).use { page ->
                            val startPt = Point(
                                (rect.left * page.width).roundToInt().coerceIn(0, page.width),
                                (rect.top * page.height).roundToInt().coerceIn(0, page.height)
                            )
                            val endPt = Point(
                                (rect.right * page.width).roundToInt().coerceIn(0, page.width),
                                (rect.bottom * page.height).roundToInt().coerceIn(0, page.height)
                            )
                            val selection = page.selectContent(
                                SelectionBoundary(startPt),
                                SelectionBoundary(endPt)
                            )
                            selection?.selectedTextContents
                                ?.joinToString(" ") { it.text.trim() }
                                ?.replace(Regex("\\s+"), " ")
                                ?.trim()
                                ?.take(500)
                                .orEmpty()
                        }
                    }
                }
            }.getOrDefault("")
        }
    }.orEmpty()
}

/**
 * Super Admin pre-publish PDF preview dialog using native PdfRenderer.
 */
@Composable
fun AdminLocalPdfPreviewDialog(
    pdfFile: File,
    fileName: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "PDF Preview • $fileName",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close preview")
                }
            }
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
                ProtectedPdfPageCanvas(
                    pdfFile = pdfFile,
                    watermarkLine = "SUPER ADMIN PRE-PUBLISH PREVIEW",
                    paperTone = ReaderPaperTone.DAY
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close Preview") }
        }
    )
}
