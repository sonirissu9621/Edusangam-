package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PdfAnnotationGeometry
import com.example.model.AnnotationSyncStatus
import com.example.model.AnnotationToolMode
import com.example.model.HighlightColor
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PdfHighlightAnnotation
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldLight
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningContainer
import com.example.viewmodel.PdfAnnotationUiState

/**
 * Renders saved highlights and any active in-progress highlight drag preview precisely aligned
 * over the fitted PDF page bitmap coordinates inside the reader's zoomed/panned page layer.
 */
@Composable
fun PdfHighlightsCanvas(
    annotations: List<PdfHighlightAnnotation>,
    bitmapWidth: Int,
    bitmapHeight: Int,
    previewRect: NormalizedRect?,
    previewColor: HighlightColor,
    isEraserActive: Boolean,
    modifier: Modifier = Modifier,
    activePenPoints: List<NormalizedPoint> = emptyList()
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val pageBounds = PdfAnnotationGeometry.computeFittedPageBounds(
            containerWidth = size.width,
            containerHeight = size.height,
            bitmapWidth = bitmapWidth,
            bitmapHeight = bitmapHeight
        )
        if (!pageBounds.isValid) return@Canvas

        val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val strokeWidth = 1.dp.toPx()
        val penWidthPx = (pageBounds.width * 0.0052f).coerceIn(2.2.dp.toPx(), 4.8.dp.toPx())

        fun buildSmoothPenPath(points: List<NormalizedPoint>): Path {
            val path = Path()
            if (points.isEmpty()) return path
            val firstX = pageBounds.left + points[0].x * pageBounds.width
            val firstY = pageBounds.top + points[0].y * pageBounds.height
            path.moveTo(firstX, firstY)
            if (points.size == 1) {
                path.lineTo(firstX + 0.5f, firstY + 0.5f)
                return path
            }
            for (i in 1 until points.size) {
                val prevX = pageBounds.left + points[i - 1].x * pageBounds.width
                val prevY = pageBounds.top + points[i - 1].y * pageBounds.height
                val currX = pageBounds.left + points[i].x * pageBounds.width
                val currY = pageBounds.top + points[i].y * pageBounds.height
                val midX = (prevX + currX) / 2f
                val midY = (prevY + currY) / 2f
                if (i == 1) {
                    path.lineTo(midX, midY)
                } else {
                    path.quadraticTo(prevX, prevY, midX, midY)
                }
            }
            val lastX = pageBounds.left + points.last().x * pageBounds.width
            val lastY = pageBounds.top + points.last().y * pageBounds.height
            path.lineTo(lastX, lastY)
            return path
        }

        // Layer 1: Rectangular highlights
        annotations.forEach { ann ->
            if (ann.isPenStroke) return@forEach
            val rect = ann.toNormalizedRect()
            val colorDef = ann.resolvedColor()
            val topLeft = Offset(
                x = pageBounds.left + rect.left * pageBounds.width,
                y = pageBounds.top + rect.top * pageBounds.height
            )
            val rectSize = Size(
                width = (rect.width * pageBounds.width).coerceAtLeast(2f),
                height = (rect.height * pageBounds.height).coerceAtLeast(2f)
            )
            drawRoundRect(
                color = Color(colorDef.fillColorLong),
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = corner
            )
            if (isEraserActive) {
                drawRoundRect(
                    color = ErrorCrimson.copy(alpha = 0.65f),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner,
                    style = Stroke(width = strokeWidth)
                )
            } else if (ann.selectedText.isNotBlank()) {
                drawRoundRect(
                    color = Color(colorDef.borderColorLong),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner,
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }
        }

        // Layer 2: Saved freehand pen underline strokes
        annotations.forEach { ann ->
            if (!ann.isPenStroke) return@forEach
            val pts = PdfAnnotationGeometry.decodeStrokePoints(ann.strokePath)
            if (pts.size < 2) return@forEach
            val path = buildSmoothPenPath(pts)
            val colorDef = ann.resolvedColor()
            if (isEraserActive) {
                drawPath(
                    path = path,
                    color = ErrorCrimson.copy(alpha = 0.28f),
                    style = Stroke(
                        width = penWidthPx + 4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            drawPath(
                path = path,
                color = Color(colorDef.penStrokeColorLong),
                style = Stroke(
                    width = penWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Layer 3: Live drag highlight preview
        if (previewRect != null) {
            val topLeft = Offset(
                x = pageBounds.left + previewRect.left * pageBounds.width,
                y = pageBounds.top + previewRect.top * pageBounds.height
            )
            val rectSize = Size(
                width = (previewRect.width * pageBounds.width).coerceAtLeast(2f),
                height = (previewRect.height * pageBounds.height).coerceAtLeast(2f)
            )
            drawRoundRect(
                color = Color(previewColor.fillColorLong),
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = corner
            )
            drawRoundRect(
                color = Color(previewColor.borderColorLong),
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = corner,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        // Layer 4: Live freehand pen stroke preview while finger is dragging
        if (activePenPoints.size >= 2) {
            val livePath = buildSmoothPenPath(activePenPoints)
            drawPath(
                path = livePath,
                color = Color(previewColor.penStrokeColorLong),
                style = Stroke(
                    width = penWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

/**
 * Clean, compact floating annotation toolbar adhering to the EduSangam White-Blue-Gold theme.
 * Collapses to a tiny floating highlighter pill so normal PDF reading is never disturbed.
 */
@Composable
fun PdfFloatingAnnotationToolbar(
    uiState: PdfAnnotationUiState,
    isDarkSurface: Boolean,
    onToggleExpanded: () -> Unit,
    onSetToolMode: (AnnotationToolMode) -> Unit,
    onSelectColor: (HighlightColor) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRequestClearAll: () -> Unit,
    onRetrySync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isDarkSurface) NavyDeep.copy(alpha = 0.92f) else PureWhite.copy(alpha = 0.96f)
    val borderColor = if (isDarkSurface) GoldLight.copy(alpha = 0.35f) else BlueBorderSoft
    val primaryTextColor = if (isDarkSurface) PureWhite else NavyDeep
    val secondaryTextColor = if (isDarkSurface) PureWhite.copy(alpha = 0.78f) else SlateTextSecondary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!uiState.toolbarExpanded) {
            // Compact unobtrusive floating trigger pill
            Surface(
                onClick = onToggleExpanded,
                color = containerColor,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("annotation_toolbar_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(uiState.selectedColor.swatchColorLong))
                            .border(1.dp, primaryTextColor.copy(alpha = 0.25f), CircleShape)
                    )
                    Icon(
                        imageVector = Icons.Default.BorderColor,
                        contentDescription = "Open PDF highlight tools",
                        tint = if (isDarkSurface) GoldLight else RoyalBluePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (uiState.currentPageAnnotations.isNotEmpty()) {
                            "Highlight (${uiState.currentPageAnnotations.size})"
                        } else {
                            "Highlight"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryTextColor
                    )
                    CompactSyncDot(
                        syncStatus = uiState.syncStatus,
                        isDarkSurface = isDarkSurface
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.toolbarExpanded,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
        ) {
            Surface(
                color = containerColor,
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 356.dp)
                    .testTag("annotation_floating_toolbar")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Row 1: Mode buttons (Read, Highlight, Pen, Erase) + Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ModePillButton(
                                selected = uiState.toolMode == AnnotationToolMode.READ,
                                activeColor = RoyalBluePrimary,
                                isDarkSurface = isDarkSurface,
                                icon = Icons.Default.PanTool,
                                label = "Read",
                                contentDescription = "Switch to reading and zoom mode",
                                testTag = "annotation_mode_read",
                                onClick = { onSetToolMode(AnnotationToolMode.READ) }
                            )
                            ModePillButton(
                                selected = uiState.toolMode == AnnotationToolMode.HIGHLIGHT,
                                activeColor = RoyalBluePrimary,
                                isDarkSurface = isDarkSurface,
                                icon = Icons.Default.BorderColor,
                                label = "Highlight",
                                contentDescription = "Activate text highlighter tool",
                                testTag = "annotation_mode_highlight",
                                onClick = { onSetToolMode(AnnotationToolMode.HIGHLIGHT) }
                            )
                            ModePillButton(
                                selected = uiState.toolMode == AnnotationToolMode.PEN,
                                activeColor = RoyalBlueDeep,
                                isDarkSurface = isDarkSurface,
                                icon = Icons.Default.Edit,
                                label = "Pen",
                                contentDescription = "Activate freehand underline pen tool",
                                testTag = "annotation_mode_pen",
                                onClick = { onSetToolMode(AnnotationToolMode.PEN) }
                            )
                            ModePillButton(
                                selected = uiState.toolMode == AnnotationToolMode.ERASE,
                                activeColor = ErrorCrimson,
                                isDarkSurface = isDarkSurface,
                                icon = Icons.Default.AutoFixNormal,
                                label = "Erase",
                                contentDescription = "Activate highlight and pen eraser tool",
                                testTag = "annotation_mode_eraser",
                                onClick = { onSetToolMode(AnnotationToolMode.ERASE) }
                            )
                        }

                        IconButton(
                            onClick = onToggleExpanded,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("annotation_toolbar_collapse")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close annotation toolbar",
                                tint = secondaryTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Row 2: 4 Colors (Yellow, Green, Pink, Blue) for Highlight & Pen + Undo / Redo / Clear All
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HighlightColor.entries.forEach { color ->
                                val isSelected = uiState.selectedColor == color &&
                                    (uiState.toolMode == AnnotationToolMode.HIGHLIGHT ||
                                        uiState.toolMode == AnnotationToolMode.PEN)
                                val swatchBg = if (uiState.toolMode == AnnotationToolMode.PEN) {
                                    Color(color.penStrokeColorLong)
                                } else {
                                    Color(color.swatchColorLong)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatchBg)
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) {
                                                if (isDarkSurface) PureWhite else NavyDeep
                                            } else {
                                                primaryTextColor.copy(alpha = 0.25f)
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = "Select ${color.label} highlighter"
                                        ) { onSelectColor(color) }
                                        .testTag("annotation_color_${color.firestoreValue.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "${color.label} selected",
                                            tint = NavyDeep,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            IconButton(
                                onClick = onUndo,
                                enabled = uiState.canUndo,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("annotation_undo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Undo last annotation action",
                                    tint = if (uiState.canUndo) primaryTextColor else secondaryTextColor.copy(alpha = 0.35f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onRedo,
                                enabled = uiState.canRedo,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("annotation_redo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = "Redo annotation action",
                                    tint = if (uiState.canRedo) primaryTextColor else secondaryTextColor.copy(alpha = 0.35f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onRequestClearAll,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("annotation_clear_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = "Clear all highlights on this PDF",
                                    tint = ErrorCrimson,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = borderColor.copy(alpha = 0.65f),
                        thickness = 0.75.dp
                    )

                    // Row 3: Contextual hint + Live Cloud Sync Status badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when (uiState.toolMode) {
                                AnnotationToolMode.HIGHLIGHT -> "Drag over text • 2 fingers to zoom"
                                AnnotationToolMode.PEN -> "Draw freehand underline • 2 fingers to zoom"
                                AnnotationToolMode.ERASE -> "Tap or swipe highlight / pen stroke"
                                AnnotationToolMode.READ -> "Tap a highlight to edit or add note"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        SyncStatusBadge(
                            syncStatus = uiState.syncStatus,
                            isDarkSurface = isDarkSurface,
                            onRetry = onRetrySync
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePillButton(
    selected: Boolean,
    activeColor: Color,
    isDarkSurface: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit
) {
    val bg = when {
        selected -> activeColor
        isDarkSurface -> PureWhite.copy(alpha = 0.10f)
        else -> IceBlueMist
    }
    val fg = when {
        selected -> PureWhite
        isDarkSurface -> PureWhite
        else -> RoyalBlueDeep
    }
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg
            )
        }
    }
}

@Composable
private fun CompactSyncDot(
    syncStatus: AnnotationSyncStatus,
    isDarkSurface: Boolean
) {
    when (syncStatus) {
        is AnnotationSyncStatus.Syncing,
        is AnnotationSyncStatus.Loading -> {
            CircularProgressIndicator(
                strokeWidth = 1.8.dp,
                color = if (isDarkSurface) GoldLight else RoyalBluePrimary,
                modifier = Modifier.size(12.dp)
            )
        }
        is AnnotationSyncStatus.OfflinePending -> {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = "Offline changes queued",
                tint = WarningAmber,
                modifier = Modifier.size(14.dp)
            )
        }
        is AnnotationSyncStatus.Error -> {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = "Sync error",
                tint = ErrorCrimson,
                modifier = Modifier.size(14.dp)
            )
        }
        is AnnotationSyncStatus.Saved -> {
            Icon(
                imageVector = Icons.Default.CloudDone,
                contentDescription = "Highlights synced",
                tint = SuccessGreen,
                modifier = Modifier.size(14.dp)
            )
        }
        AnnotationSyncStatus.Idle -> Unit
    }
}

@Composable
private fun SyncStatusBadge(
    syncStatus: AnnotationSyncStatus,
    isDarkSurface: Boolean,
    onRetry: () -> Unit
) {
    when (syncStatus) {
        AnnotationSyncStatus.Idle -> Unit
        AnnotationSyncStatus.Loading -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CircularProgressIndicator(
                    strokeWidth = 1.6.dp,
                    color = if (isDarkSurface) GoldLight else RoyalBluePrimary,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = "Loading…",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDarkSurface) GoldLight else RoyalBluePrimary
                )
            }
        }
        AnnotationSyncStatus.Syncing -> {
            Surface(
                color = if (isDarkSurface) PureWhite.copy(alpha = 0.14f) else SkyBlueLight,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("annotation_sync_status_syncing")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = "Saving highlights to cloud",
                        tint = if (isDarkSurface) GoldLight else RoyalBluePrimary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Saving…",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDarkSurface) GoldLight else RoyalBluePrimary
                    )
                }
            }
        }
        AnnotationSyncStatus.Saved -> {
            Surface(
                color = if (isDarkSurface) SuccessGreen.copy(alpha = 0.25f) else SuccessContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("annotation_sync_status_saved")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = "Highlights saved to cloud",
                        tint = if (isDarkSurface) Color(0xFF86EFAC) else SuccessGreen,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Saved",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDarkSurface) Color(0xFF86EFAC) else SuccessGreen
                    )
                }
            }
        }
        is AnnotationSyncStatus.OfflinePending -> {
            Surface(
                color = if (isDarkSurface) WarningAmber.copy(alpha = 0.28f) else WarningContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("annotation_sync_status_offline")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = "Saved offline, will sync automatically",
                        tint = if (isDarkSurface) GoldLight else WarningAmber,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Offline • Queued",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDarkSurface) GoldLight else WarningAmber
                    )
                }
            }
        }
        is AnnotationSyncStatus.Error -> {
            Surface(
                onClick = onRetry,
                color = if (isDarkSurface) ErrorCrimson.copy(alpha = 0.3f) else ErrorContainerLight,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("annotation_sync_status_retry")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = "Retry highlight cloud sync",
                        tint = if (isDarkSurface) Color(0xFFFFB4AB) else ErrorCrimson,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Retry Sync",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDarkSurface) Color(0xFFFFB4AB) else ErrorCrimson
                    )
                }
            }
        }
    }
}

/**
 * Confirmation dialog for Clear All personal highlights on the current PDF.
 */
@Composable
fun ClearAllAnnotationsDialog(
    pdfTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteSweep,
                contentDescription = "Clear all highlights",
                tint = ErrorCrimson
            )
        },
        title = {
            Text(
                text = "Clear All Annotations?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "This removes all of your personal highlights and pen strokes from \"${pdfTitle.ifBlank { "this PDF" }}\". The original PDF file and your annotations on other PDFs will not be affected.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson),
                modifier = Modifier.testTag("annotation_clear_all_confirm")
            ) {
                Text("Clear All", color = PureWhite)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("annotation_clear_all_cancel")
            ) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Compact dialog shown when tapping an existing highlight in Reading mode to change its color,
 * inspect/edit its selected text or study note, or delete the single highlight.
 */
@Composable
fun HighlightInspectorDialog(
    annotation: PdfHighlightAnnotation,
    onSave: (HighlightColor, String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var chosenColor by remember(annotation.id) { mutableStateOf(annotation.resolvedColor()) }
    var noteText by remember(annotation.id) { mutableStateOf(annotation.selectedText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Highlight • Page ${annotation.pageNumber + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("annotation_inspector_delete")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove this highlight",
                        tint = ErrorCrimson
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Highlight Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateTextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HighlightColor.entries.forEach { color ->
                        val selected = chosenColor == color
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(color.swatchColorLong))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) NavyDeep else BlueBorderSoft,
                                    shape = CircleShape
                                )
                                .clickable { chosenColor = color }
                                .testTag("annotation_inspector_color_${color.firestoreValue.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "${color.label} selected",
                                    tint = NavyDeep,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(500) },
                    label = { Text("Highlighted text or short note (optional)") },
                    placeholder = { Text("Add a quick exam reminder or excerpt…") },
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("annotation_inspector_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(chosenColor, noteText) },
                modifier = Modifier.testTag("annotation_inspector_save")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
