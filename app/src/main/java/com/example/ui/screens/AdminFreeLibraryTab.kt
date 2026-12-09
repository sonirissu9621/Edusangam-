package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.data.PdfVaultManager
import com.example.data.ValidatedPdfBundle
import com.example.model.FreeLibraryDefaults
import com.example.model.FreeLibraryMaterial
import com.example.model.FreeLibrarySemester
import com.example.model.FreeLibrarySubject
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.viewmodel.FreeLibraryActionState
import com.example.viewmodel.FreeLibraryViewModel
import kotlinx.coroutines.launch

/**
 * Super Admin Tab: Dedicated BA Free Study Material Library Management Console.
 * Completely isolated from paid `study_materials`, Cashfree orders, and `purchases`.
 */
@Composable
fun AdminFreeLibraryTab(
    semesters: List<FreeLibrarySemester>,
    subjects: List<FreeLibrarySubject>,
    materials: List<FreeLibraryMaterial>,
    actionState: FreeLibraryActionState,
    freeLibraryViewModel: FreeLibraryViewModel,
    onPreviewFreePdf: (String) -> Unit
) {
    var subSection by remember { mutableIntStateOf(0) } // 0 = Materials, 1 = Subjects, 2 = Semesters
    var filterSubjectId by remember { mutableStateOf("") }
    var filterSemesterId by remember { mutableStateOf("") }

    var showSemesterDialog by remember { mutableStateOf(false) }
    var editingSemester by remember { mutableStateOf<FreeLibrarySemester?>(null) }

    var showSubjectDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<FreeLibrarySubject?>(null) }

    var showUploadDialog by remember { mutableStateOf(false) }
    var replacingMaterial by remember { mutableStateOf<FreeLibraryMaterial?>(null) }
    var editingMaterial by remember { mutableStateOf<FreeLibraryMaterial?>(null) }

    var deleteConfirmTitle by remember { mutableStateOf<String?>(null) }
    var deleteConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Confirmation Dialog for deletions
    if (deleteConfirmTitle != null && deleteConfirmAction != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmTitle = null; deleteConfirmAction = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to permanently delete ${deleteConfirmTitle}? This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmAction?.invoke()
                        deleteConfirmTitle = null
                        deleteConfirmAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson, contentColor = PureWhite)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTitle = null; deleteConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSemesterDialog) {
        AdminFreeLibrarySemesterDialog(
            existing = editingSemester,
            nextSortOrder = (semesters.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
            onDismiss = { showSemesterDialog = false; editingSemester = null },
            onSave = { name, number, sortOrder, enabled ->
                freeLibraryViewModel.saveSemester(editingSemester?.id, name, number, sortOrder, enabled)
                showSemesterDialog = false
                editingSemester = null
            }
        )
    }

    if (showSubjectDialog) {
        AdminFreeLibrarySubjectDialog(
            existing = editingSubject,
            nextSortOrder = (subjects.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
            onDismiss = { showSubjectDialog = false; editingSubject = null },
            onSave = { name, subtitle, desc, medium, sortOrder, enabled ->
                freeLibraryViewModel.saveSubject(editingSubject?.id, name, subtitle, desc, medium, sortOrder, enabled)
                showSubjectDialog = false
                editingSubject = null
            }
        )
    }

    if (showUploadDialog) {
        AdminFreeLibraryPdfUploadDialog(
            replacing = replacingMaterial,
            semesters = semesters,
            subjects = subjects,
            actionState = actionState,
            onDismiss = {
                if (!actionState.isBusy) {
                    showUploadDialog = false
                    replacingMaterial = null
                }
            },
            onUpload = { subject, semester, title, desc, enabled, bundle ->
                freeLibraryViewModel.uploadOrReplaceMaterial(
                    existingMaterialId = replacingMaterial?.id,
                    subject = subject,
                    semester = semester,
                    title = title,
                    description = desc,
                    enabled = enabled,
                    pdfBundle = bundle
                )
                showUploadDialog = false
                replacingMaterial = null
            }
        )
    }

    editingMaterial?.let { mat ->
        AdminFreeLibraryMaterialEditDialog(
            material = mat,
            semesters = semesters,
            subjects = subjects,
            onDismiss = { editingMaterial = null },
            onSave = { subject, semester, title, desc, enabled ->
                freeLibraryViewModel.updateMaterialMetadata(mat.id, subject, semester, title, desc, enabled)
                editingMaterial = null
            }
        )
    }

    val filteredMaterials = remember(materials, filterSubjectId, filterSemesterId) {
        materials.filter { mat ->
            (filterSubjectId.isBlank() || mat.subjectId == filterSubjectId) &&
                (filterSemesterId.isBlank() || mat.semesterId == filterSemesterId)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_free_library_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary & Quick Bootstrap Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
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
                                text = "Free Study Material Library",
                                style = MaterialTheme.typography.titleMedium,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "BA – All Semesters • Separate from Paid Catalog",
                                style = MaterialTheme.typography.bodySmall,
                                color = PureWhite.copy(alpha = 0.88f)
                            )
                        }
                        StatusPill(
                            text = "FREE",
                            containerColor = SuccessContainer,
                            contentColor = SuccessGreen
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("${subjects.size} Subjects", PureWhite.copy(alpha = 0.16f), PureWhite)
                        StatusPill("${semesters.size} Semesters", PureWhite.copy(alpha = 0.16f), PureWhite)
                        StatusPill("${materials.size} PDFs", PureWhite.copy(alpha = 0.16f), PureWhite)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { replacingMaterial = null; showUploadDialog = true },
                            enabled = !actionState.isBusy && subjects.isNotEmpty() && semesters.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_fl_upload_pdf_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = RoyalBlueDeep)
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload Free PDF")
                        }
                        OutlinedButton(
                            onClick = { freeLibraryViewModel.seedDefaultBaLibrary() },
                            enabled = !actionState.isBusy,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("admin_fl_seed_defaults_button"),
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Seed BA Defaults")
                        }
                    }
                }
            }
        }

        // Live Progress / Action Feedback Banner
        if (actionState.isBusy) {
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
                            text = actionState.statusText.ifBlank { "Working…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = RoyalBlueDeep,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (actionState.progressPercent > 0) {
                            LinearProgressIndicator(
                                progress = { (actionState.progressPercent / 100f).coerceIn(0f, 1f) },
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

        if (!actionState.successMessage.isNullOrBlank() || !actionState.errorMessage.isNullOrBlank()) {
            val isErr = !actionState.errorMessage.isNullOrBlank()
            val msg = actionState.errorMessage ?: actionState.successMessage.orEmpty()
            item {
                Surface(
                    color = if (isErr) ErrorContainerLight else SuccessContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErr) ErrorCrimson else SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { freeLibraryViewModel.clearFeedback() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Sub-section switcher: Materials | Subjects | Semesters
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "PDFs (${materials.size})",
                    "Subjects (${subjects.size})",
                    "Semesters (${semesters.size})"
                ).forEachIndexed { idx, label ->
                    FilterChip(
                        selected = subSection == idx,
                        onClick = { subSection = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyBlueLight,
                            selectedLabelColor = RoyalBlueDeep
                        ),
                        modifier = Modifier.testTag("admin_fl_subtab_$idx")
                    )
                }
            }
        }

        when (subSection) {
            // 0: MATERIALS
            0 -> {
                if (subjects.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filterSubjectId.isBlank(),
                                    onClick = { filterSubjectId = "" },
                                    label = { Text("All Subjects") }
                                )
                            }
                            items(subjects, key = { it.id }) { subj ->
                                FilterChip(
                                    selected = filterSubjectId == subj.id,
                                    onClick = { filterSubjectId = if (filterSubjectId == subj.id) "" else subj.id },
                                    label = { Text(subj.name) }
                                )
                            }
                        }
                    }
                }
                if (semesters.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filterSemesterId.isBlank(),
                                    onClick = { filterSemesterId = "" },
                                    label = { Text("All Semesters") }
                                )
                            }
                            items(semesters, key = { it.id }) { sem ->
                                FilterChip(
                                    selected = filterSemesterId == sem.id,
                                    onClick = { filterSemesterId = if (filterSemesterId == sem.id) "" else sem.id },
                                    label = { Text(sem.name) }
                                )
                            }
                        }
                    }
                }

                if (filteredMaterials.isEmpty()) {
                    item {
                        EmptyAcademicState(
                            icon = Icons.Default.PictureAsPdf,
                            title = if (subjects.isEmpty() || semesters.isEmpty()) {
                                "Seed Default BA Subjects & Semesters First"
                            } else {
                                "No Free Library PDFs Yet"
                            },
                            description = if (subjects.isEmpty() || semesters.isEmpty()) {
                                "Tap \"Seed BA Defaults\" above to instantly create Semesters 1–6 and all 9 BA subjects, then upload your first free PDF."
                            } else {
                                "Tap \"Upload Free PDF\" to add a BA study material to Cloudflare R2."
                            }
                        )
                    }
                } else {
                    items(filteredMaterials, key = { it.id }) { mat ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = PureWhite),
                            border = BorderStroke(1.dp, BlueBorderSoft)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusPill(
                                            text = if (mat.enabled) "ENABLED" else "DISABLED",
                                            containerColor = if (mat.enabled) SuccessContainer else ErrorContainerLight,
                                            contentColor = if (mat.enabled) SuccessGreen else ErrorCrimson
                                        )
                                        StatusPill(mat.semesterName.ifBlank { "BA" }, SkyBlueLight, RoyalBlueDeep)
                                    }
                                    Switch(
                                        checked = mat.enabled,
                                        enabled = !actionState.isBusy,
                                        onCheckedChange = { freeLibraryViewModel.toggleMaterialEnabled(mat, it) }
                                    )
                                }

                                Text(mat.title, style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${mat.subjectName} • ${mat.pageCount} pg • ${formatFileSize(mat.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateTextSecondary
                                )
                                if (mat.description.isNotBlank()) {
                                    Text(mat.description, style = MaterialTheme.typography.bodySmall, color = SlateTextSecondary)
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onPreviewFreePdf(mat.id) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Preview, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Read", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { editingMaterial = mat },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Edit", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { replacingMaterial = mat; showUploadDialog = true },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Replace", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(
                                        onClick = {
                                            deleteConfirmTitle = "PDF \"${mat.title}\""
                                            deleteConfirmAction = { freeLibraryViewModel.deleteMaterial(mat) }
                                        }
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete ${mat.title}", tint = ErrorCrimson)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1: SUBJECTS
            1 -> {
                item {
                    Button(
                        onClick = { editingSubject = null; showSubjectDialog = true },
                        enabled = !actionState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_fl_add_subject_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add New BA Subject")
                    }
                }
                if (subjects.isEmpty()) {
                    item {
                        EmptyAcademicState(
                            icon = Icons.Default.AutoFixHigh,
                            title = "No Free Library Subjects Yet",
                            description = "Tap \"Seed BA Defaults\" to add all 9 initial BA subjects or add a custom subject above."
                        )
                    }
                } else {
                    items(subjects, key = { it.id }) { subj ->
                        val count = materials.count { it.subjectId == subj.id }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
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
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(subj.name, style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${subj.medium} • $count PDF(s) • Order #${subj.sortOrder}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateTextSecondary
                                    )
                                }
                                Switch(
                                    checked = subj.enabled,
                                    enabled = !actionState.isBusy,
                                    onCheckedChange = { freeLibraryViewModel.toggleSubjectEnabled(subj, it) }
                                )
                                IconButton(onClick = { editingSubject = subj; showSubjectDialog = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit ${subj.name}", tint = RoyalBluePrimary)
                                }
                                IconButton(
                                    onClick = {
                                        deleteConfirmTitle = "subject \"${subj.name}\""
                                        deleteConfirmAction = { freeLibraryViewModel.deleteSubject(subj) }
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete ${subj.name}", tint = ErrorCrimson)
                                }
                            }
                        }
                    }
                }
            }

            // 2: SEMESTERS
            2 -> {
                item {
                    Button(
                        onClick = { editingSemester = null; showSemesterDialog = true },
                        enabled = !actionState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_fl_add_semester_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add New BA Semester")
                    }
                }
                if (semesters.isEmpty()) {
                    item {
                        EmptyAcademicState(
                            icon = Icons.Default.AutoFixHigh,
                            title = "No Semesters Configured Yet",
                            description = "Tap \"Seed BA Defaults\" to create Semesters 1–6 or add a custom semester above."
                        )
                    }
                } else {
                    items(semesters, key = { it.id }) { sem ->
                        val count = materials.count { it.semesterId == sem.id }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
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
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(sem.name, style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Semester #${sem.semesterNumber} • $count PDF(s) • Sort #${sem.sortOrder}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateTextSecondary
                                    )
                                }
                                Switch(
                                    checked = sem.enabled,
                                    enabled = !actionState.isBusy,
                                    onCheckedChange = { freeLibraryViewModel.toggleSemesterEnabled(sem, it) }
                                )
                                IconButton(onClick = { editingSemester = sem; showSemesterDialog = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit ${sem.name}", tint = RoyalBluePrimary)
                                }
                                IconButton(
                                    onClick = {
                                        deleteConfirmTitle = "semester \"${sem.name}\""
                                        deleteConfirmAction = { freeLibraryViewModel.deleteSemester(sem) }
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete ${sem.name}", tint = ErrorCrimson)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminFreeLibrarySemesterDialog(
    existing: FreeLibrarySemester?,
    nextSortOrder: Long,
    onDismiss: () -> Unit,
    onSave: (name: String, semesterNumber: Long, sortOrder: Long, enabled: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "Semester $nextSortOrder") }
    var semNumber by remember { mutableStateOf((existing?.semesterNumber ?: nextSortOrder).toString()) }
    var sortOrder by remember { mutableStateOf((existing?.sortOrder ?: nextSortOrder).toString()) }
    var enabled by remember { mutableStateOf(existing?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add BA Semester" else "Edit BA Semester") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Semester Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = semNumber,
                    onValueChange = { semNumber = it.filter(Char::isDigit) },
                    label = { Text("Semester Number (1–20)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sortOrder,
                    onValueChange = { sortOrder = it.filter(Char::isDigit) },
                    label = { Text("Display Order") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enabled for BA Students", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        semNumber.toLongOrNull()?.coerceIn(1L, 20L) ?: 1L,
                        sortOrder.toLongOrNull()?.coerceIn(0L, 1000L) ?: nextSortOrder,
                        enabled
                    )
                },
                enabled = name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AdminFreeLibrarySubjectDialog(
    existing: FreeLibrarySubject?,
    nextSortOrder: Long,
    onDismiss: () -> Unit,
    onSave: (name: String, subtitle: String, description: String, medium: String, sortOrder: Long, enabled: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var subtitle by remember { mutableStateOf(existing?.subtitle ?: FreeLibraryDefaults.DEFAULT_SUBJECT_SUBTITLE) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var medium by remember { mutableStateOf(existing?.medium ?: FreeLibraryDefaults.DEFAULT_MEDIUM) }
    var sortOrder by remember { mutableStateOf((existing?.sortOrder ?: nextSortOrder).toString()) }
    var enabled by remember { mutableStateOf(existing?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add BA Subject" else "Edit BA Subject") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Row Subtitle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = medium,
                    onValueChange = { medium = it },
                    label = { Text("Medium (e.g., English Medium)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sortOrder,
                    onValueChange = { sortOrder = it.filter(Char::isDigit) },
                    label = { Text("Display Order") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enabled for BA Students", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        subtitle.trim(),
                        description.trim(),
                        medium.trim(),
                        sortOrder.toLongOrNull()?.coerceIn(0L, 1000L) ?: nextSortOrder,
                        enabled
                    )
                },
                enabled = name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AdminFreeLibraryPdfUploadDialog(
    replacing: FreeLibraryMaterial?,
    semesters: List<FreeLibrarySemester>,
    subjects: List<FreeLibrarySubject>,
    actionState: FreeLibraryActionState,
    onDismiss: () -> Unit,
    onUpload: (
        subject: FreeLibrarySubject,
        semester: FreeLibrarySemester,
        title: String,
        description: String,
        enabled: Boolean,
        bundle: ValidatedPdfBundle
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedSubject by remember {
        mutableStateOf(subjects.firstOrNull { it.id == replacing?.subjectId } ?: subjects.firstOrNull())
    }
    var selectedSemester by remember {
        mutableStateOf(semesters.firstOrNull { it.id == replacing?.semesterId } ?: semesters.firstOrNull())
    }
    var title by remember { mutableStateOf(replacing?.title.orEmpty()) }
    var description by remember { mutableStateOf(replacing?.description.orEmpty()) }
    var enabled by remember { mutableStateOf(replacing?.enabled ?: true) }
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
            val displayName = resolveFreeLibraryFileName(context, uri)
            PdfVaultManager.inspectAndPreparePdf(context, uri, displayName)
                .onSuccess { bundle ->
                    validatedBundle = bundle
                    if (title.isBlank()) {
                        title = displayName.substringBeforeLast(".").replace("_", " ").trim().take(120)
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
        properties = DialogProperties(dismissOnBackPress = !actionState.isBusy, dismissOnClickOutside = !actionState.isBusy),
        title = { Text(if (replacing == null) "Upload Free BA Study PDF" else "Replace Free Library PDF") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(color = SuccessContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "100% Free BA Library • Stored in Cloudflare R2 • Separate from paid products & purchases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                AdminDropdownSelector("Subject *", subjects, selectedSubject, { it.name }) { selectedSubject = it }
                AdminDropdownSelector("Semester *", semesters, selectedSemester, { it.name }) { selectedSemester = it }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Material Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description / Topics Covered") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    enabled = !inspecting && !actionState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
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
                    Surface(color = SkyBlueLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${bundle.fileName} • ${bundle.pageCount} pages • ${formatFileSize(bundle.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = RoyalBlueDeep,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!pdfError.isNullOrBlank()) {
                    Surface(color = ErrorContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(pdfError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.padding(10.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Visible to BA Students immediately", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val subj = selectedSubject
                    val sem = selectedSemester
                    val bundle = validatedBundle
                    if (subj != null && sem != null && bundle != null) {
                        onUpload(subj, sem, title.trim(), description.trim(), enabled, bundle)
                    }
                },
                enabled = !inspecting && !actionState.isBusy &&
                    selectedSubject != null && selectedSemester != null &&
                    validatedBundle != null && title.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text(if (replacing == null) "Upload Free PDF" else "Replace PDF") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !actionState.isBusy) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminFreeLibraryMaterialEditDialog(
    material: FreeLibraryMaterial,
    semesters: List<FreeLibrarySemester>,
    subjects: List<FreeLibrarySubject>,
    onDismiss: () -> Unit,
    onSave: (subject: FreeLibrarySubject, semester: FreeLibrarySemester, title: String, description: String, enabled: Boolean) -> Unit
) {
    var selectedSubject by remember {
        mutableStateOf(subjects.firstOrNull { it.id == material.subjectId } ?: subjects.firstOrNull())
    }
    var selectedSemester by remember {
        mutableStateOf(semesters.firstOrNull { it.id == material.semesterId } ?: semesters.firstOrNull())
    }
    var title by remember { mutableStateOf(material.title) }
    var description by remember { mutableStateOf(material.description) }
    var enabled by remember { mutableStateOf(material.enabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Free Study Material") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminDropdownSelector("Subject *", subjects, selectedSubject, { it.name }) { selectedSubject = it }
                AdminDropdownSelector("Semester *", semesters, selectedSemester, { it.name }) { selectedSemester = it }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Material Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enabled for BA Students", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val subj = selectedSubject
                    val sem = selectedSemester
                    if (subj != null && sem != null) {
                        onSave(subj, sem, title.trim(), description.trim(), enabled)
                    }
                },
                enabled = selectedSubject != null && selectedSemester != null && title.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save Changes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun resolveFreeLibraryFileName(context: android.content.Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val name = cursor.getString(idx)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    return "BA_Free_Study_Material.pdf"
}
