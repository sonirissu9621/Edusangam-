package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.data.UpiQrManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.PdfVaultManager
import com.example.data.ValidatedPdfBundle
import com.example.model.AcademicYear
import com.example.model.EduSangamConstants
import com.example.model.PaymentGatewayConfig
import com.example.model.Programme
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.SupportContactConfig
import com.example.model.University
import com.example.ui.components.formatFileSize
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.launch

@Composable
fun <T> AdminDropdownSelector(
    label: String,
    items: List<T>,
    selectedItem: T?,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedItem?.let(itemLabel) ?: "Select $label",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )
        Surface(
            onClick = { if (items.isNotEmpty()) expanded = true },
            color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.matchParentSize()
        ) {}
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(itemLabel(item)) },
                    onClick = {
                        onSelect(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun AdminUniversityDialog(
    existing: University?,
    onDismiss: () -> Unit,
    onSave: (name: String, location: String, description: String, active: Boolean, comingSoon: Boolean, visible: Boolean, sortOrder: Long) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var location by remember { mutableStateOf(existing?.location.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var active by remember { mutableStateOf(existing?.active ?: false) }
    var comingSoon by remember { mutableStateOf(existing?.comingSoon ?: true) }
    var visible by remember { mutableStateOf(existing?.visible ?: true) }
    var sortOrder by remember { mutableStateOf((existing?.sortOrder ?: 10L).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add University" else "Edit University") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("University Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Location (City, State) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = sortOrder, onValueChange = { sortOrder = it.filter(Char::isDigit) }, label = { Text("Sort Order") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchRow("Active Programme Access", active) { active = it; if (it) comingSoon = false }
                SwitchRow("Mark as Coming Soon", comingSoon) { comingSoon = it; if (it) active = false }
                SwitchRow("Visible in App", visible) { visible = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, location, description, active, comingSoon, visible, sortOrder.toLongOrNull() ?: 1L) },
                enabled = name.trim().length >= 2 && location.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminProgrammeDialog(
    existing: Programme?,
    universities: List<University>,
    onDismiss: () -> Unit,
    onSave: (universityId: String, name: String, shortCode: String, description: String, active: Boolean, comingSoon: Boolean, visible: Boolean, sortOrder: Long) -> Unit
) {
    var selectedUniv by remember { mutableStateOf(universities.firstOrNull { it.id == existing?.universityId } ?: universities.firstOrNull()) }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var shortCode by remember { mutableStateOf(existing?.shortCode.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var active by remember { mutableStateOf(existing?.active ?: false) }
    var comingSoon by remember { mutableStateOf(existing?.comingSoon ?: true) }
    var visible by remember { mutableStateOf(existing?.visible ?: true) }
    var sortOrder by remember { mutableStateOf((existing?.sortOrder ?: 1L).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Programme" else "Edit Programme") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminDropdownSelector("University", universities, selectedUniv, { it.name }) { selectedUniv = it }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Programme Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = shortCode, onValueChange = { shortCode = it }, label = { Text("Short Code (e.g., BA, B.Sc.) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = sortOrder, onValueChange = { sortOrder = it.filter(Char::isDigit) }, label = { Text("Sort Order") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchRow("Active Programme", active) { active = it; if (it) comingSoon = false }
                SwitchRow("Mark as Coming Soon", comingSoon) { comingSoon = it; if (it) active = false }
                SwitchRow("Visible in App", visible) { visible = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    selectedUniv?.let { u ->
                        onSave(u.id, name, shortCode, description, active, comingSoon, visible, sortOrder.toLongOrNull() ?: 1L)
                    }
                },
                enabled = selectedUniv != null && name.trim().length >= 2 && shortCode.trim().isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminAcademicYearDialog(
    existing: AcademicYear? = null,
    programmes: List<Programme>,
    onDismiss: () -> Unit,
    onSave: (universityId: String, programmeId: String, name: String, yearNumber: Long, visible: Boolean) -> Unit
) {
    var selectedProg by remember {
        mutableStateOf(
            programmes.firstOrNull { it.id == existing?.programmeId }
                ?: programmes.firstOrNull { it.active }
                ?: programmes.firstOrNull()
        )
    }
    var name by remember { mutableStateOf(existing?.name ?: "Year 1") }
    var yearNum by remember { mutableStateOf((existing?.yearNumber ?: 1L).toString()) }
    var visible by remember { mutableStateOf(existing?.visible ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Academic Year" else "Edit Academic Year") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminDropdownSelector("Programme", programmes, selectedProg, { "${it.name} (${it.shortCode})" }) { selectedProg = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Year Label (e.g., Year 1 / Part I) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = yearNum,
                    onValueChange = { yearNum = it.filter(Char::isDigit) },
                    label = { Text("Year Number (1–10)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SwitchRow("Visible in App", visible) { visible = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { selectedProg?.let { p -> onSave(p.universityId, p.id, name, yearNum.toLongOrNull() ?: 1L, visible) } },
                enabled = selectedProg != null && name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminSemesterDialog(
    existing: Semester? = null,
    initialProgrammeId: String? = null,
    initialYearId: String? = null,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    onDismiss: () -> Unit,
    onSave: (universityId: String, programmeId: String, yearId: String, name: String, semesterNumber: Long, visible: Boolean) -> Unit
) {
    var selectedProg by remember {
        mutableStateOf(
            programmes.firstOrNull { it.id == (existing?.programmeId ?: initialProgrammeId) }
                ?: programmes.firstOrNull { it.active }
                ?: programmes.firstOrNull()
        )
    }
    val filteredYears = years.filter { it.programmeId == selectedProg?.id }
    var selectedYear by remember(selectedProg?.id) {
        mutableStateOf(
            filteredYears.firstOrNull { it.id == (existing?.academicYearId ?: initialYearId) }
                ?: filteredYears.firstOrNull()
        )
    }
    var name by remember { mutableStateOf(existing?.name ?: "Semester 1") }
    var semNum by remember { mutableStateOf((existing?.semesterNumber ?: 1L).toString()) }
    var visible by remember { mutableStateOf(existing?.visible ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Semester / Term" else "Edit Semester / Term") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminDropdownSelector("Programme", programmes, selectedProg, { "${it.name} (${it.shortCode})" }) { selectedProg = it }
                AdminDropdownSelector("Academic Year", filteredYears, selectedYear, { it.name }) { selectedYear = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Semester / Term Label (e.g., Semester 1 or Annual) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = semNum,
                    onValueChange = { semNum = it.filter(Char::isDigit) },
                    label = { Text("Order / Number (1–20)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SwitchRow("Visible to Students", visible) { visible = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = selectedProg
                    val y = selectedYear
                    if (p != null && y != null) onSave(p.universityId, p.id, y.id, name, semNum.toLongOrNull() ?: 1L, visible)
                },
                enabled = selectedProg != null && selectedYear != null && name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminSubjectDialog(
    existing: Subject?,
    initialProgrammeId: String? = null,
    initialYearId: String? = null,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    semesters: List<Semester>,
    onDismiss: () -> Unit,
    onSave: (universityId: String, programmeId: String, yearId: String, semesterId: String, name: String, code: String, description: String, visible: Boolean) -> Unit
) {
    var selectedProg by remember {
        mutableStateOf(
            programmes.firstOrNull { it.id == (existing?.programmeId ?: initialProgrammeId) }
                ?: programmes.firstOrNull { it.active }
                ?: programmes.firstOrNull()
        )
    }
    val progYears = years.filter { it.programmeId == selectedProg?.id }
    var selectedYear by remember(selectedProg?.id) {
        mutableStateOf(
            progYears.firstOrNull { it.id == (existing?.academicYearId ?: initialYearId) }
                ?: progYears.firstOrNull()
        )
    }
    val allYearSems = semesters.filter { it.academicYearId == selectedYear?.id }
    val yearSems = allYearSems.filter { it.visible }.ifEmpty { allYearSems }
    val isSingleAnnualTerm = yearSems.size == 1 && (
        yearSems.first().id.contains("_annual_", ignoreCase = true) ||
            yearSems.first().name.contains("Annual", ignoreCase = true)
        )
    var selectedSem by remember(selectedYear?.id, yearSems.size) {
        mutableStateOf(yearSems.firstOrNull { it.id == existing?.semesterId } ?: yearSems.firstOrNull())
    }

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var code by remember { mutableStateOf(existing?.subjectCode.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var visible by remember { mutableStateOf(existing?.visible ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Subject" else "Edit Subject") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminDropdownSelector("Programme", programmes, selectedProg, { it.name }) { selectedProg = it }
                AdminDropdownSelector("Academic Year", progYears, selectedYear, { it.name }) { selectedYear = it }
                if (isSingleAnnualTerm) {
                    Surface(color = SuccessContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Annual Year (No Semesters) — This subject will open directly when students tap ${selectedYear?.name ?: "this Year"}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    AdminDropdownSelector("Semester", yearSems, selectedSem, { it.name }) { selectedSem = it }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Actual Subject Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("admin_subject_name_input"))
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Subject / Paper Code (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Notes / Syllabus Summary") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                SwitchRow("Visible to Students", visible) { visible = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = selectedProg; val y = selectedYear; val s = selectedSem
                    if (p != null && y != null && s != null) {
                        onSave(p.universityId, p.id, y.id, s.id, name, code, description, visible)
                    }
                },
                enabled = selectedProg != null && selectedYear != null && selectedSem != null && name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save Subject") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * Super Admin Direct Android File Manager PDF Upload / Replace Dialog with Pre-Publish Preview.
 */
@Composable
fun AdminPdfUploadDialog(
    replacingMaterial: StudyMaterial?,
    initialIsPyq: Boolean = false,
    universities: List<University>,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    semesters: List<Semester>,
    subjects: List<Subject>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onUpload: (
        universityId: String,
        programmeId: String,
        yearId: String,
        semesterId: String,
        subjectId: String,
        title: String,
        description: String,
        priceInr: Long,
        published: Boolean,
        materialType: String,
        isFree: Boolean,
        examYear: String,
        bundle: ValidatedPdfBundle
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isPyq by remember { mutableStateOf(replacingMaterial?.isPyq ?: initialIsPyq) }
    var isFree by remember { mutableStateOf(replacingMaterial?.isFreeAccess ?: initialIsPyq) }
    var examYear by remember { mutableStateOf(replacingMaterial?.examYear.orEmpty()) }

    var selectedUniv by remember {
        mutableStateOf(universities.firstOrNull { it.id == replacingMaterial?.universityId } ?: universities.firstOrNull { it.active } ?: universities.firstOrNull())
    }
    val univProgs = programmes.filter { it.universityId == selectedUniv?.id }
    var selectedProg by remember(selectedUniv?.id) {
        mutableStateOf(univProgs.firstOrNull { it.id == replacingMaterial?.programmeId } ?: univProgs.firstOrNull { it.active } ?: univProgs.firstOrNull())
    }
    val progYears = years.filter { it.programmeId == selectedProg?.id }
    var selectedYear by remember(selectedProg?.id) {
        mutableStateOf(progYears.firstOrNull { it.id == replacingMaterial?.academicYearId } ?: progYears.firstOrNull())
    }
    val allYearSems = semesters.filter { it.academicYearId == selectedYear?.id }
    val yearSems = allYearSems.filter { it.visible }.ifEmpty { allYearSems }
    val isSingleAnnualTerm = yearSems.size == 1 && (
        yearSems.first().id.contains("_annual_", ignoreCase = true) ||
            yearSems.first().name.contains("Annual", ignoreCase = true)
        )
    var selectedSem by remember(selectedYear?.id, yearSems.size) {
        mutableStateOf(yearSems.firstOrNull { it.id == replacingMaterial?.semesterId } ?: yearSems.firstOrNull())
    }

    val generalPyqSubject = remember {
        Subject(
            id = EduSangamConstants.GENERAL_PYQ_SUBJECT_ID,
            name = "General / All Subjects (PYQ)"
        )
    }
    val rawSemSubjects = subjects.filter { it.semesterId == selectedSem?.id }
    val selectableSubjects = remember(rawSemSubjects, isPyq) {
        if (isPyq) listOf(generalPyqSubject) + rawSemSubjects else rawSemSubjects
    }
    var selectedSubject by remember(selectedSem?.id, isPyq) {
        mutableStateOf(
            selectableSubjects.firstOrNull { it.id == replacingMaterial?.subjectId }
                ?: selectableSubjects.firstOrNull()
        )
    }

    var title by remember { mutableStateOf(replacingMaterial?.title.orEmpty()) }
    var description by remember { mutableStateOf(replacingMaterial?.description.orEmpty()) }
    var priceInput by remember {
        mutableStateOf(
            if (replacingMaterial != null) {
                if (replacingMaterial.isFreeAccess) "0" else replacingMaterial.priceInr.toString()
            } else if (initialIsPyq) "0" else "49"
        )
    }
    var published by remember { mutableStateOf(replacingMaterial?.published ?: true) }
    var inspecting by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    var validatedBundle by remember { mutableStateOf<ValidatedPdfBundle?>(null) }
    var showPreview by remember { mutableStateOf(false) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            inspecting = true
            pdfError = null
            val displayName = resolveFileName(context, uri)
            PdfVaultManager.inspectAndPreparePdf(context, uri, displayName)
                .onSuccess { bundle ->
                    validatedBundle = bundle
                    if (title.isBlank()) {
                        title = displayName.removeSuffix(".pdf").removeSuffix(".PDF")
                    }
                    inspecting = false
                }
                .onFailure { err ->
                    validatedBundle = null
                    pdfError = err.localizedMessage ?: "Selected file is not a valid PDF."
                    inspecting = false
                }
        }
    }

    if (showPreview && validatedBundle != null) {
        AdminLocalPdfPreviewDialog(
            pdfFile = validatedBundle!!.previewFile,
            fileName = validatedBundle!!.fileName,
            onDismiss = { showPreview = false }
        )
    }

    AlertDialog(
        onDismissRequest = {
            validatedBundle?.previewFile?.delete()
            onDismiss()
        },
        title = {
            Text(
                when {
                    replacingMaterial != null -> "Replace PDF File"
                    isPyq -> "Upload Free Previous Year Paper (PYQ)"
                    else -> "Upload Study Material PDF"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Category switcher: Paid Notes vs Free PYQ
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            isPyq = false
                            if (priceInput == "0" || priceInput.isBlank()) priceInput = "49"
                            isFree = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = if (!isPyq) ButtonDefaults.outlinedButtonColors(containerColor = GoldContainerLight) else ButtonDefaults.outlinedButtonColors()
                    ) {
                        Text("Study Notes", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            isPyq = true
                            isFree = true
                            priceInput = "0"
                        },
                        modifier = Modifier.weight(1f),
                        colors = if (isPyq) ButtonDefaults.outlinedButtonColors(containerColor = SuccessContainer) else ButtonDefaults.outlinedButtonColors()
                    ) {
                        Text("Free PYQ", style = MaterialTheme.typography.labelMedium, color = SuccessGreen)
                    }
                }

                AdminDropdownSelector("University", universities, selectedUniv, { it.name }) { selectedUniv = it }
                AdminDropdownSelector("Programme", univProgs, selectedProg, { it.name }) { selectedProg = it }
                AdminDropdownSelector("Academic Year", progYears, selectedYear, { it.name }) { selectedYear = it }
                if (isSingleAnnualTerm) {
                    Surface(color = SuccessContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Annual Year (No Semesters) — Linked directly to ${selectedYear?.name ?: "Year"}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                } else {
                    AdminDropdownSelector("Semester", yearSems, selectedSem, { it.name }) { selectedSem = it }
                }
                AdminDropdownSelector("Subject", selectableSubjects, selectedSubject, { it.name }) { selectedSubject = it }

                if (!isPyq && rawSemSubjects.isEmpty()) {
                    Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Add a Subject under this Year/Semester in the Academic CMS tab first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Android File Manager PDF Picker (SAF OpenDocument - zero storage permission needed!)
                OutlinedButton(
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    enabled = !inspecting && !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_pick_pdf_file_button")
                ) {
                    if (inspecting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Validating PDF…")
                    } else {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (validatedBundle == null) "Select PDF from Android File Manager" else "Change Selected PDF")
                    }
                }

                if (pdfError != null) {
                    Surface(color = ErrorContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(pdfError!!, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.padding(10.dp))
                    }
                }

                validatedBundle?.let { bundle ->
                    Surface(
                        color = SuccessContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = SuccessGreen)
                                Text(bundle.fileName, style = MaterialTheme.typography.titleSmall, color = NavyDeep)
                            }
                            Text(
                                "${bundle.pageCount} pages • ${formatFileSize(bundle.fileSizeBytes)} • ${bundle.base64Chunks.size} vault chunk(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = SuccessGreen
                            )
                            TextButton(
                                onClick = { showPreview = true },
                                modifier = Modifier.testTag("admin_preview_pdf_before_publish")
                            ) {
                                Icon(Icons.Default.Preview, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview PDF Before Publishing")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isPyq) "PYQ Title (e.g., Ancient History 2024 Paper) *" else "PDF Display Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isPyq) {
                    OutlinedTextField(
                        value = examYear,
                        onValueChange = { examYear = it },
                        label = { Text("Exam Year (e.g., 2024 or 2021–2024)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description / Papers Covered") }, maxLines = 3, modifier = Modifier.fillMaxWidth())

                SwitchRow("Completely FREE (₹0 — No Payment)", isFree) { checked ->
                    isFree = checked
                    if (checked) priceInput = "0" else if (priceInput == "0" || priceInput.isBlank()) priceInput = "49"
                }

                if (!isFree) {
                    OutlinedTextField(
                        value = priceInput,
                        onValueChange = { priceInput = it.filter(Char::isDigit) },
                        label = { Text("Individual Price (INR ₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_pdf_price_input")
                    )
                }
                SwitchRow("Publish Immediately", published) { published = it }
            }
        },
        confirmButton = {
            val price = if (isFree) 0L else (priceInput.toLongOrNull() ?: 0L)
            val priceValid = isFree || price >= 1L
            Button(
                onClick = {
                    val u = selectedUniv; val p = selectedProg; val y = selectedYear; val s = selectedSem; val sub = selectedSubject; val b = validatedBundle
                    if (u != null && p != null && y != null && s != null && sub != null && b != null) {
                        onUpload(
                            u.id,
                            p.id,
                            y.id,
                            s.id,
                            sub.id,
                            title,
                            description,
                            price,
                            published,
                            if (isPyq) "PYQ" else "NOTES",
                            isFree,
                            examYear,
                            b
                        )
                    }
                },
                enabled = !isBusy && !inspecting && selectedSubject != null && selectedSem != null && validatedBundle != null && title.trim().length >= 2 && priceValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPyq || isFree) SuccessGreen else RoyalBluePrimary,
                    contentColor = PureWhite
                )
            ) {
                if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                else Text(
                    when {
                        replacingMaterial != null -> "Replace PDF"
                        isPyq -> "Upload Free PYQ"
                        else -> "Upload & Publish"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = {
                validatedBundle?.previewFile?.delete()
                onDismiss()
            }) { Text("Cancel") }
        }
    )
}

@Composable
fun AdminEditPdfMetadataDialog(
    material: StudyMaterial,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, priceInr: Long, published: Boolean, materialType: String, isFree: Boolean, examYear: String) -> Unit
) {
    var title by remember { mutableStateOf(material.title) }
    var description by remember { mutableStateOf(material.description) }
    var isPyq by remember { mutableStateOf(material.isPyq) }
    var isFree by remember { mutableStateOf(material.isFreeAccess) }
    var examYear by remember { mutableStateOf(material.examYear) }
    var priceInput by remember { mutableStateOf(if (material.isFreeAccess) "0" else material.priceInr.toString()) }
    var published by remember { mutableStateOf(material.published) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit PDF Info & Price") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SwitchRow("Previous Year Paper (PYQ)", isPyq) { checked ->
                    isPyq = checked
                    if (checked) {
                        isFree = true
                        priceInput = "0"
                    }
                }
                SwitchRow("Completely FREE (₹0)", isFree) { checked ->
                    isFree = checked
                    if (checked) priceInput = "0" else if (priceInput == "0" || priceInput.isBlank()) priceInput = "49"
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (isPyq) {
                    OutlinedTextField(value = examYear, onValueChange = { examYear = it }, label = { Text("Exam Year (e.g., 2024)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                if (!isFree) {
                    OutlinedTextField(
                        value = priceInput,
                        onValueChange = { priceInput = it.filter(Char::isDigit) },
                        label = { Text("Individual Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                SwitchRow("Published to Students", published) { published = it }
            }
        },
        confirmButton = {
            val price = if (isFree) 0L else (priceInput.toLongOrNull() ?: 0L)
            Button(
                onClick = { onSave(title, description, price, published, if (isPyq) "PYQ" else "NOTES", isFree, examYear) },
                enabled = title.trim().length >= 2 && (isFree || price >= 1L),
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminUpiPaymentConfigDialog(
    current: PaymentGatewayConfig,
    onDismiss: () -> Unit,
    onSave: (
        merchantName: String,
        upiHandle: String,
        qrImageBase64: String,
        instructions: String,
        enabled: Boolean,
        cashfreeEnabled: Boolean,
        cashfreeEnvironment: String,
        paymentWorkerBaseUrl: String,
        cloudFunctionsBaseUrl: String
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var merchant by remember { mutableStateOf(current.merchantName.ifBlank { "EDUSANGAM" }) }
    var upiHandle by remember { mutableStateOf(current.upiMerchantHandle) }
    var qrBase64 by remember { mutableStateOf(current.qrImageBase64) }
    var instructions by remember {
        mutableStateOf(
            current.paymentInstructions.ifBlank {
                "Complete your payment securely via Cashfree Payment Gateway. Your PDF unlocks automatically after backend verification."
            }
        )
    }
    var enabled by remember { mutableStateOf(current.enabled) }
    var cashfreeEnabled by remember { mutableStateOf(current.cashfreeEnabled) }
    var cashfreeEnvironment by remember {
        mutableStateOf(current.effectiveCashfreeEnvironment)
    }
    var paymentWorkerBaseUrl by remember { mutableStateOf(current.effectivePaymentWorkerUrl) }
    var cloudFunctionsBaseUrl by remember { mutableStateOf(current.cloudFunctionsBaseUrl) }
    var processingQr by remember { mutableStateOf(false) }
    var qrError by remember { mutableStateOf<String?>(null) }

    val qrPreviewBitmap = remember(qrBase64) {
        UpiQrManager.decodeBase64ToBitmap(qrBase64)
    }

    // Zero-permission Android Photo Picker (100% Google Play Policy compliant)
    val qrPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            processingQr = true
            qrError = null
            UpiQrManager.encodeQrImageFromUri(context, uri)
                .onSuccess { encoded ->
                    qrBase64 = encoded
                    processingQr = false
                }
                .onFailure { err ->
                    qrError = err.localizedMessage ?: "Unable to process QR image."
                    processingQr = false
                }
        }
    }

    val hasValidWorkerUrl = paymentWorkerBaseUrl.trim().startsWith("https://")
    val canSave = !processingQr &&
        (!enabled || upiHandle.trim().contains("@") || qrBase64.isNotBlank()) &&
        (!cashfreeEnabled || hasValidWorkerUrl)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Payment & Cashfree PG Setup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Configure automated Cashfree Payment Gateway via Cloudflare Worker (recommended, server-verified) below, or enter your official UPI ID / QR scanner photo for manual admin-verified UPI payments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NavyDeep,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Surface(color = SuccessContainer.copy(alpha = 0.55f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Cashfree Payment Gateway (Cloudflare Worker)",
                            style = MaterialTheme.typography.titleSmall,
                            color = NavyDeep
                        )
                        Text(
                            text = "Keep CASHFREE_APP_ID & CASHFREE_SECRET_KEY ONLY inside Cloudflare Worker Secrets (`wrangler secret put`) — never enter credentials in this app.\n\nCashfree Dashboard Webhook URL:\n${paymentWorkerBaseUrl.trim().trimEnd('/').ifBlank { com.example.model.EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL }}/api/payments/webhook\nRequired Events:\n• PAYMENT_SUCCESS_WEBHOOK\n• PAYMENT_FAILED_WEBHOOK\n• PAYMENT_USER_DROPPED_WEBHOOK",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                        SwitchRow("Enable Cashfree Payment Gateway", cashfreeEnabled) { cashfreeEnabled = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = cashfreeEnvironment == "SANDBOX",
                                onClick = { cashfreeEnvironment = "SANDBOX" },
                                label = { Text("SANDBOX (Test)") }
                            )
                            FilterChip(
                                selected = cashfreeEnvironment == "PRODUCTION",
                                onClick = { cashfreeEnvironment = "PRODUCTION" },
                                label = { Text("PRODUCTION") }
                            )
                        }
                        OutlinedTextField(
                            value = paymentWorkerBaseUrl,
                            onValueChange = { paymentWorkerBaseUrl = it },
                            label = { Text("Cloudflare Worker Payment Base URL") },
                            placeholder = { Text(com.example.model.EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("admin_payment_worker_url_input")
                        )
                    }
                }

                if (cashfreeEnabled && !hasValidWorkerUrl) {
                    Text(
                        text = "Enter your deployed HTTPS Cloudflare Worker Base URL (starting with https://) before enabling Cashfree Payment Gateway.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorCrimson
                    )
                }

                OutlinedTextField(
                    value = cloudFunctionsBaseUrl,
                    onValueChange = { cloudFunctionsBaseUrl = it },
                    label = { Text("Firebase Cloud Functions URL (FCM Push)") },
                    placeholder = { Text("https://asia-south1-gen-lang-client-0346979795.cloudfunctions.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_cloud_functions_url_input")
                )

                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("Payee / Brand Name *") },
                    placeholder = { Text("e.g., EDUSANGAM") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = upiHandle,
                    onValueChange = { upiHandle = it },
                    label = { Text("Manual Fallback UPI ID (Optional)") },
                    placeholder = { Text("e.g., rishabhsoni@okaxis or edusangam@ybl") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_upi_id_input")
                )

                // Upload Official Merchant QR Scanner Photo via zero-permission Photo Picker
                OutlinedButton(
                    onClick = {
                        qrPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !processingQr,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_pick_qr_photo_button")
                ) {
                    if (processingQr) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Processing QR Photo…")
                    } else {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (qrBase64.isBlank()) "Upload Fallback QR Image (Optional)" else "Change Fallback QR Image")
                    }
                }

                if (qrError != null) {
                    Surface(color = ErrorContainerLight, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(qrError!!, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.padding(8.dp))
                    }
                }

                if (qrPreviewBitmap != null) {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Image(
                                bitmap = qrPreviewBitmap.asImageBitmap(),
                                contentDescription = "Uploaded Merchant QR Scanner Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(150.dp)
                            )
                            TextButton(onClick = { qrBase64 = "" }) {
                                Text("Remove Uploaded QR Image", color = ErrorCrimson)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Student Payment Instructions") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                SwitchRow("Activate Manual UPI & QR Fallback", enabled) { enabled = it }

                if (enabled && !upiHandle.trim().contains("@") && qrBase64.isBlank()) {
                    Text(
                        text = "Enter a valid UPI ID (with @) or upload a QR scanner photo to activate manual UPI fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorCrimson
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        merchant,
                        upiHandle,
                        qrBase64,
                        instructions,
                        enabled,
                        cashfreeEnabled,
                        cashfreeEnvironment,
                        paymentWorkerBaseUrl,
                        cloudFunctionsBaseUrl
                    )
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save Payment Settings") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdminSupportContactDialog(
    current: SupportContactConfig,
    onDismiss: () -> Unit,
    onSave: (
        supportEmail: String,
        whatsappNumber: String,
        phoneNumber: String,
        telegramLink: String,
        supportHours: String,
        supportNote: String
    ) -> Unit
) {
    var email by remember { mutableStateOf(current.supportEmail) }
    var whatsapp by remember { mutableStateOf(current.whatsappNumber) }
    var phone by remember { mutableStateOf(current.phoneNumber) }
    var telegram by remember { mutableStateOf(current.telegramLink) }
    var hours by remember { mutableStateOf(current.supportHours.ifBlank { "Mon–Sat, 10:00 AM – 7:00 PM IST" }) }
    var note by remember {
        mutableStateOf(
            current.supportNote.ifBlank {
                "For payment verification queries, share your Transaction ID and 12-digit UTR number."
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Customer Support Contacts") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Add your Gmail, WhatsApp number, Phone, or Telegram link here. Students can tap to message or email you directly from the Support page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NavyDeep,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Support Gmail / Email") },
                    placeholder = { Text("e.g., rishabhsoni962@gmail.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_support_email_input")
                )
                OutlinedTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it },
                    label = { Text("WhatsApp Number (with +91)") },
                    placeholder = { Text("e.g., +91 9876543210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_support_whatsapp_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Calling Phone Number (Optional)") },
                    placeholder = { Text("e.g., +91 9876543210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = telegram,
                    onValueChange = { telegram = it },
                    label = { Text("Telegram Channel / Username (Optional)") },
                    placeholder = { Text("e.g., https://t.me/edusangam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hours,
                    onValueChange = { hours = it },
                    label = { Text("Support Timings") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Helpdesk Message / Instructions") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(email, whatsapp, phone, telegram, hours, note) },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) { Text("Save Support Info") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun resolveFileName(context: android.content.Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return cursor.getString(idx) ?: "study_material.pdf"
        }
    }
    return uri.lastPathSegment?.substringAfterLast("/") ?: "study_material.pdf"
}
