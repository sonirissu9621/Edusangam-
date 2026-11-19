package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.StudyMaterial
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import androidx.compose.material3.HorizontalDivider
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.viewmodel.PdfReaderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
 * Screen 15: Secure In-App PDF Reader.
 * - Backend vault authorization verified prior to chunk decryption.
 * - Zero download, share, print, or external intent actions.
 * - Dynamic user-specific visible diagonal watermark on every rendered page.
 * - FLAG_SECURE applied while open & private temp cache purged immediately on exit.
 */
@Composable
fun SecurePdfReaderScreen(
    material: StudyMaterial?,
    readerState: PdfReaderState,
    watermarkIdentity: String,
    onLoadPdf: (Context, StudyMaterial) -> Unit,
    onClosePdf: (Context) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // Apply FLAG_SECURE while reader is active and purge private cache upon leaving
    DisposableEffect(Unit) {
        val window = context.findOwnerActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onClosePdf(context)
        }
    }

    LaunchedEffect(material?.id) {
        if (material != null) {
            onLoadPdf(context, material)
        }
    }

    var paperTone by remember { mutableStateOf(ReaderPaperTone.DAY) }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = material?.title ?: "Protected PDF Reader",
                subtitle = "In-App Only • Watermarked • No Download",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            val values = ReaderPaperTone.entries
                            paperTone = values[(paperTone.ordinal + 1) % values.size]
                        },
                        modifier = Modifier.testTag("reader_contrast_toggle")
                    ) {
                        Icon(Icons.Default.Contrast, contentDescription = "Toggle reading theme", tint = RoyalBluePrimary)
                    }
                }
            )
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
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = NavyDeep)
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
                        watermarkLine = watermarkIdentity,
                        paperTone = paperTone
                    )
                }
            }
        }
    }
}

@Composable
private fun ProtectedPdfPageCanvas(
    pdfFile: File,
    watermarkLine: String,
    paperTone: ReaderPaperTone
) {
    var pageCount by remember(pdfFile) { mutableIntStateOf(0) }
    var currentPage by remember(pdfFile) { mutableIntStateOf(0) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var renderError by remember { mutableStateOf<String?>(null) }
    val dateStamp = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date()) }
    val textMeasurer = rememberTextMeasurer()

    LaunchedEffect(pdfFile, currentPage, paperTone) {
        withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        pageCount = total
                        if (total > 0) {
                            val safeIndex = currentPage.coerceIn(0, total - 1)
                            renderer.openPage(safeIndex).use { page ->
                                val targetWidth = 1440
                                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                                val targetHeight = (page.height * scale).toInt().coerceIn(400, 2800)
                                val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Page viewport with pinch-zoom + visible user-specific watermark overlay
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (zoomScale * zoom).coerceIn(1f, 3.2f)
                        zoomScale = nextScale
                        panOffset = if (nextScale > 1.02f) panOffset + pan else Offset.Zero
                    }
                }
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (renderError != null) {
                Text(renderError!!, color = MaterialTheme.colorScheme.error)
            } else if (renderedBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = renderedBitmap!!.asImageBitmap(),
                        contentDescription = "Protected PDF page ${currentPage + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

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

        // Bottom Reader Controls (Page navigation & zoom — NO download/print/share controls)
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (pageCount > 1) {
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = {
                                currentPage = it.toInt().coerceIn(0, pageCount - 1)
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            },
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
                                onClick = {
                                    if (currentPage > 0) {
                                        currentPage--
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                                },
                                enabled = currentPage > 0,
                                modifier = Modifier.testTag("reader_prev_page")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page", tint = RoyalBlueDeep)
                            }
                            Text(
                                text = "Page ${if (pageCount == 0) 0 else currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = RoyalBlueDeep,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = {
                                    if (currentPage < pageCount - 1) {
                                        currentPage++
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                                },
                                enabled = currentPage < pageCount - 1,
                                modifier = Modifier.testTag("reader_next_page")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page", tint = RoyalBlueDeep)
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    zoomScale = (zoomScale - 0.35f).coerceAtLeast(1f)
                                    if (zoomScale <= 1.02f) panOffset = Offset.Zero
                                },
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
                                onClick = { zoomScale = (zoomScale + 0.35f).coerceAtMost(3.2f) },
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
                Text("PDF Preview • $fileName", style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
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
