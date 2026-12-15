package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.data.PdfVaultManager
import com.example.data.ValidatedPdfBundle
import com.example.model.AccessLevel
import com.example.model.EduSangamConstants
import com.example.model.StudyMaterial
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WhiteBlueSubtleCanvasBrush
import com.example.viewmodel.AdminActionState
import com.example.viewmodel.AdminViewModel
import kotlinx.coroutines.launch

/**
 * Pure filter helper for the flat, searchable Free Library section.
 */
object OpenFreeLibraryFilterHelper {
    fun filterPdfs(materials: List<StudyMaterial>, query: String): List<StudyMaterial> {
        val cleanQuery = query.trim()
        val flatPdfs = materials.filter { it.isOpenFreeLibrary && it.published }
        val matched = if (cleanQuery.isBlank()) {
            flatPdfs
        } else {
            flatPdfs.filter { mat ->
                mat.title.contains(cleanQuery, ignoreCase = true) ||
                    mat.description.contains(cleanQuery, ignoreCase = true)
            }
        }
        return matched.sortedWith(
            compareByDescending<StudyMaterial> { it.createdAt?.seconds ?: 0L }
                .thenBy { it.title.lowercase() }
        )
    }
}

/**
 * Student Screen: Simple, flat, searchable "Free Library" section.
 * - No semester-wise, year-wise, course-wise, or category-wise folders.
 * - Live search bar by PDF name.
 * - Opens any PDF directly inside the existing in-app SecurePdfReaderScreen via Cloudflare R2.
 */
@Composable
fun StudentOpenFreeLibraryScreen(
    accessLevel: AccessLevel,
    materials: List<StudyMaterial>,
    onReadPdf: (StudyMaterial) -> Unit,
    onSignIn: () -> Unit,
    onOpenAdminUpload: () -> Unit,
    onBack: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val allFreeLibraryPdfs = remember(materials) {
        OpenFreeLibraryFilterHelper.filterPdfs(materials, "")
    }
    val filteredPdfs = remember(materials, searchQuery) {
        OpenFreeLibraryFilterHelper.filterPdfs(materials, searchQuery)
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Free Library",
                subtitle = "EDUSANGAM • Search & Read Free PDFs",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(WhiteBlueSubtleCanvasBrush)
                .padding(innerPadding)
                .testTag("open_free_library_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EDUSANGAM • FREE LIBRARY",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.1.sp,
                                color = PureWhite.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                color = SuccessContainer,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "FREE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = "Open PDF Library",
                            style = MaterialTheme.typography.headlineSmall,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Search any PDF by name and start reading instantly inside EduSangam — no folders, no semester selection, completely free.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                        StatusPill(
                            text = "${allFreeLibraryPdfs.size} Free PDF${if (allFreeLibraryPdfs.size == 1) "" else "s"} Available",
                            containerColor = PureWhite.copy(alpha = 0.16f),
                            contentColor = PureWhite
                        )
                    }
                }
            }

            if (accessLevel == AccessLevel.SUPER_ADMIN) {
                item {
                    OutlinedButton(
                        onClick = onOpenAdminUpload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_free_library_admin_manage_button")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Upload or Manage Free Library PDFs")
                    }
                }
            }

            if (accessLevel == AccessLevel.GUEST) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.Lock,
                        title = "Sign In to Access Free Library",
                        description = "Sign in with Google to search and read all PDFs in the EduSangam Free Library completely free.",
                        actionLabel = "Sign In with Google",
                        onAction = onSignIn
                    )
                }
            } else {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search PDFs by name…") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search PDFs") },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_free_library_search_input")
                    )
                }

                if (filteredPdfs.isEmpty()) {
                    item {
                        EmptyAcademicState(
                            icon = Icons.Default.MenuBook,
                            title = if (searchQuery.isNotBlank()) {
                                "No PDFs Matching \"$searchQuery\""
                            } else {
                                "Free Library PDFs Coming Soon"
                            },
                            description = if (searchQuery.isNotBlank()) {
                                "Try a shorter keyword or clear your search to see all available Free Library PDFs."
                            } else {
                                "Free PDFs uploaded by the EduSangam team will appear here automatically."
                            },
                            actionLabel = if (searchQuery.isNotBlank()) "Clear Search" else null,
                            onAction = if (searchQuery.isNotBlank()) ({ searchQuery = "" }) else null
                        )
                    }
                } else {
                    items(filteredPdfs, key = { it.id }) { pdf ->
                        OpenFreeLibraryStudentPdfCard(
                            material = pdf,
                            onClick = { onReadPdf(pdf) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenFreeLibraryStudentPdfCard(
    material: StudyMaterial,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("open_free_library_pdf_${material.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, BlueBorderSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(IceBlueMist),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = material.title,
                    tint = RoyalBluePrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = material.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NavyDeep,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = "FREE",
                        containerColor = SuccessContainer,
                        contentColor = SuccessGreen
                    )
                    Text(
                        text = "${material.pageCount} pg • ${formatFileSize(material.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateTextSecondary
                    )
                }
            }
            Surface(
                color = SkyBlueLight,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelMedium,
                    color = RoyalBlueDeep,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/**
 * Super Admin Tab: Flat "Free Library" Management using existing Cloudflare R2 storage.
 * Admins can directly upload PDFs with a custom title, edit uploaded PDF names, preview, and delete.
 */
@Composable
fun AdminOpenFreeLibraryTab(
    materials: List<StudyMaterial>,
    actionState: AdminActionState,
    adminViewModel: AdminViewModel,
    onPreviewPdf: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showUploadDialog by remember { mutableStateOf(false) }
    var renamingPdf by remember { mutableStateOf<StudyMaterial?>(null) }
    var deletingPdf by remember { mutableStateOf<StudyMaterial?>(null) }

    val openLibraryPdfs = remember(materials, searchQuery) {
        val all = materials.filter { it.isOpenFreeLibrary }
            .sortedWith(
                compareByDescending<StudyMaterial> { it.createdAt?.seconds ?: 0L }
                    .thenBy { it.title.lowercase() }
            )
        val q = searchQuery.trim()
        if (q.isBlank()) all else all.filter { it.title.contains(q, ignoreCase = true) }
    }

    if (showUploadDialog) {
        AdminOpenFreeLibraryUploadDialog(
            actionState = actionState,
            onDismiss = { if (!actionState.isBusy) showUploadDialog = false },
            onUpload = { customTitle, bundle ->
                adminViewModel.uploadOrReplacePdf(
                    existingMaterialId = null,
                    universityId = EduSangamConstants.UOA_UNIVERSITY_ID,
                    programmeId = EduSangamConstants.PROG_BA_ID,
                    academicYearId = EduSangamConstants.OPEN_FREE_LIBRARY_SUBJECT_ID,
                    semesterId = EduSangamConstants.OPEN_FREE_LIBRARY_SUBJECT_ID,
                    subjectId = EduSangamConstants.OPEN_FREE_LIBRARY_SUBJECT_ID,
                    title = customTitle,
                    description = "",
                    priceInr = 0L,
                    published = true,
                    pdfBundle = bundle,
                    materialType = "NOTES",
                    isFree = true,
                    examYear = "",
                    category = EduSangamConstants.OPEN_FREE_LIBRARY_CATEGORY,
                    onComplete = { showUploadDialog = false }
                )
            }
        )
    }

    renamingPdf?.let { target ->
        AdminOpenFreeLibraryRenameDialog(
            material = target,
            isBusy = actionState.isBusy,
            onDismiss = { renamingPdf = null },
            onSaveName = { newTitle ->
                adminViewModel.updateMaterialInfo(
                    materialId = target.id,
                    title = newTitle,
                    description = target.description,
                    priceInr = 0L,
                    published = true,
                    materialType = "NOTES",
                    isFree = true,
                    examYear = "",
                    category = EduSangamConstants.OPEN_FREE_LIBRARY_CATEGORY
                )
                renamingPdf = null
            }
        )
    }

    deletingPdf?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPdf = null },
            title = { Text("Delete Free Library PDF?") },
            text = {
                Text("Are you sure you want to permanently delete \"${target.title}\" from Free Library and Cloudflare R2 storage?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        adminViewModel.deleteMaterial(target.id)
                        deletingPdf = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson, contentColor = PureWhite),
                    modifier = Modifier.testTag("admin_open_fl_confirm_delete")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPdf = null }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_open_free_library_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Free Library (Flat Searchable PDFs)",
                                style = MaterialTheme.typography.titleMedium,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Direct PDF upload to Cloudflare R2 • No folders required",
                                style = MaterialTheme.typography.bodySmall,
                                color = PureWhite.copy(alpha = 0.88f)
                            )
                        }
                        StatusPill(
                            text = "${materials.count { it.isOpenFreeLibrary }} PDFs",
                            containerColor = PureWhite.copy(alpha = 0.18f),
                            contentColor = PureWhite
                        )
                    }

                    Button(
                        onClick = { showUploadDialog = true },
                        enabled = !actionState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_open_fl_upload_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = RoyalBlueDeep)
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Upload PDF to Free Library", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (actionState.isBusy && !actionState.uploadProgressText.isNullOrBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SkyBlueLight),
                    border = BorderStroke(1.dp, RoyalBluePrimary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = actionState.uploadProgressText,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoyalBlueDeep,
                            fontWeight = FontWeight.SemiBold
                        )
                        val frac = actionState.uploadProgressFraction
                        if (frac != null) {
                            LinearProgressIndicator(
                                progress = { frac.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = RoyalBluePrimary
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = RoyalBluePrimary)
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search uploaded Free Library PDFs…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_open_fl_search_input")
            )
        }

        if (openLibraryPdfs.isEmpty()) {
            item {
                EmptyAcademicState(
                    icon = Icons.Default.Description,
                    title = if (searchQuery.isNotBlank()) "No Matching Free Library PDFs" else "No Free Library PDFs Uploaded Yet",
                    description = "Tap \"Upload PDF to Free Library\" to upload a PDF directly to Cloudflare R2 with a custom title."
                )
            }
        } else {
            items(openLibraryPdfs, key = { it.id }) { pdf ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_open_fl_item_${pdf.id}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, BlueBorderSoft)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(IceBlueMist),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = pdf.title,
                                tint = RoyalBluePrimary
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = pdf.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pdf.pageCount} pg • ${formatFileSize(pdf.fileSizeBytes)} • Cloudflare R2",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateTextSecondary
                            )
                        }
                        IconButton(
                            onClick = { onPreviewPdf(pdf.id) },
                            modifier = Modifier.testTag("admin_open_fl_preview_${pdf.id}")
                        ) {
                            Icon(Icons.Default.Preview, contentDescription = "Open PDF", tint = RoyalBluePrimary)
                        }
                        IconButton(
                            onClick = { renamingPdf = pdf },
                            modifier = Modifier.testTag("admin_open_fl_edit_${pdf.id}")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit PDF name", tint = RoyalBlueDeep)
                        }
                        IconButton(
                            onClick = { deletingPdf = pdf },
                            modifier = Modifier.testTag("admin_open_fl_delete_${pdf.id}")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete PDF", tint = ErrorCrimson)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOpenFreeLibraryUploadDialog(
    actionState: AdminActionState,
    onDismiss: () -> Unit,
    onUpload: (title: String, bundle: ValidatedPdfBundle) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var inspecting by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    var validatedBundle by remember { mutableStateOf<ValidatedPdfBundle?>(null) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            inspecting = true
            pdfError = null
            val displayName = resolveOpenLibraryDisplayName(context, uri)
            PdfVaultManager.inspectAndPreparePdf(context, uri, displayName)
                .onSuccess { bundle ->
                    validatedBundle = bundle
                    if (title.isBlank()) {
                        title = displayName.substringBeforeLast(".").replace("_", " ").trim().take(160)
                    }
                }
                .onFailure { err ->
                    validatedBundle = null
                    pdfError = err.localizedMessage ?: "Selected file is not a valid PDF."
                }
            inspecting = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = !actionState.isBusy,
            dismissOnClickOutside = !actionState.isBusy
        ),
        title = { Text("Upload PDF to Free Library") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = SuccessContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Direct upload to Cloudflare R2 • Appears immediately in the student Free Library search list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(200) },
                    label = { Text("PDF Title / Name *") },
                    placeholder = { Text("e.g., Ancient History Complete Notes") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_open_fl_title_input")
                )

                OutlinedButton(
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    enabled = !inspecting && !actionState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_open_fl_pick_pdf_button")
                ) {
                    if (inspecting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Inspecting PDF…")
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (validatedBundle == null) "Choose PDF File from Device *" else "Change Selected PDF")
                    }
                }

                validatedBundle?.let { bundle ->
                    Surface(
                        color = IceBlueMist,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BlueBorderSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = bundle.fileName,
                                style = MaterialTheme.typography.labelMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${bundle.pageCount} pages • ${formatFileSize(bundle.fileSizeBytes)} • Verified PDF",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateTextSecondary
                            )
                        }
                    }
                }

                if (!pdfError.isNullOrBlank()) {
                    Surface(
                        color = ErrorContainerLight,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pdfError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorCrimson,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (actionState.isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = actionState.uploadProgressText ?: "Uploading to Cloudflare R2…",
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalBlueDeep
                        )
                        val frac = actionState.uploadProgressFraction
                        if (frac != null) {
                            LinearProgressIndicator(
                                progress = { frac.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bundle = validatedBundle ?: return@Button
                    val cleanTitle = title.trim()
                    if (cleanTitle.length >= 2) {
                        onUpload(cleanTitle, bundle)
                    }
                },
                enabled = !actionState.isBusy && !inspecting && validatedBundle != null && title.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                modifier = Modifier.testTag("admin_open_fl_confirm_upload")
            ) {
                Text(if (actionState.isBusy) "Uploading…" else "Upload PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !actionState.isBusy) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AdminOpenFreeLibraryRenameDialog(
    material: StudyMaterial,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit
) {
    var title by remember(material.id) { mutableStateOf(material.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit PDF Name") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(200) },
                label = { Text("PDF Title / Name *") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_open_fl_rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onSaveName(title.trim()) },
                enabled = !isBusy && title.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                modifier = Modifier.testTag("admin_open_fl_rename_save")
            ) {
                Text("Save Name")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun resolveOpenLibraryDisplayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "FreeLibrary.pdf" } ?: "FreeLibrary.pdf"
}
