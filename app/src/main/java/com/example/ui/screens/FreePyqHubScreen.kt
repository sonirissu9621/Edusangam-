package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AcademicYear
import com.example.model.AccessLevel
import com.example.model.EduSangamConstants
import com.example.model.Programme
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.theme.GoldLight
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen

/**
 * Dedicated Hub for 100% FREE Previous Year Question Papers (PYQ).
 * Students can filter by Programme (BA / B.Sc.), Academic Year, or search by Subject / Exam Year,
 * and open any PYQ PDF directly inside EDUSANGAM with zero payment required.
 */
@Composable
fun FreePyqHubScreen(
    accessLevel: AccessLevel,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    subjects: List<Subject>,
    materials: List<StudyMaterial>,
    onReadFreePdf: (StudyMaterial) -> Unit,
    onSignIn: () -> Unit,
    onOpenAdminUploadPyq: () -> Unit,
    onBack: () -> Unit
) {
    val pyqMaterials = remember(materials) {
        materials.filter { (it.isPyq || it.isFreeAccess) && !it.isOpenFreeLibrary }
    }
    val activeProgs = remember(programmes) {
        programmes.filter { it.active && !it.comingSoon }
    }

    var selectedProgId by remember { mutableStateOf("ALL") }
    var selectedYearNum by remember { mutableStateOf<Long?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredPyqs = remember(pyqMaterials, selectedProgId, selectedYearNum, searchQuery, subjects, years) {
        pyqMaterials.filter { mat ->
            val progOk = selectedProgId == "ALL" || mat.programmeId == selectedProgId
            val yrObj = years.firstOrNull { it.id == mat.academicYearId }
            val yearOk = selectedYearNum == null || yrObj?.yearNumber == selectedYearNum
            val q = searchQuery.trim()
            val queryOk = if (q.isBlank()) true else {
                val subName = subjects.firstOrNull { it.id == mat.subjectId }?.name.orEmpty()
                mat.title.contains(q, ignoreCase = true) ||
                    mat.description.contains(q, ignoreCase = true) ||
                    mat.examYear.contains(q, ignoreCase = true) ||
                    subName.contains(q, ignoreCase = true)
            }
            progOk && yearOk && queryOk
        }
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Previous Year Papers (PYQ)",
                subtitle = "100% Free University of Allahabad Question Papers",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Emerald Hero Banner
            item(key = "pyq_hero") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0A5C36), Color(0xFF15803D))
                                )
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = "100% FREE • NO PAYMENT REQUIRED",
                            containerColor = PureWhite,
                            contentColor = SuccessGreen,
                            icon = Icons.Default.Verified
                        )
                        Text(
                            text = "Previous Year Question Papers",
                            style = MaterialTheme.typography.headlineSmall,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Practice real past exam papers for BA & B.Sc. (University of Allahabad) completely free inside EDUSANGAM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            if (accessLevel == AccessLevel.GUEST) {
                item(key = "pyq_guest_gate") {
                    EmptyAcademicState(
                        icon = Icons.Default.AutoStories,
                        title = "Sign In to Read Free PYQs",
                        description = "All Previous Year Question Papers are 100% free! Sign in with Google once to open and read every PYQ PDF.",
                        actionLabel = "Sign In with Google",
                        onAction = onSignIn
                    )
                }
                return@LazyColumn
            }

            // Search box
            item(key = "pyq_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search by subject, title, or exam year (e.g. 2024)") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pyq_search_input")
                )
            }

            // Programme filter row
            item(key = "pyq_prog_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedProgId == "ALL",
                        onClick = { selectedProgId = "ALL" },
                        label = { Text("All Programmes (${pyqMaterials.size})") }
                    )
                    activeProgs.forEach { prog ->
                        val count = pyqMaterials.count { it.programmeId == prog.id }
                        FilterChip(
                            selected = selectedProgId == prog.id,
                            onClick = { selectedProgId = prog.id },
                            label = { Text("${prog.shortCode.ifBlank { prog.name }} ($count)") }
                        )
                    }
                }
            }

            // Academic Year filter row
            item(key = "pyq_year_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedYearNum == null,
                        onClick = { selectedYearNum = null },
                        label = { Text("All Years") }
                    )
                    listOf(1L, 2L, 3L).forEach { yr ->
                        FilterChip(
                            selected = selectedYearNum == yr,
                            onClick = { selectedYearNum = if (selectedYearNum == yr) null else yr },
                            label = { Text("Year $yr") }
                        )
                    }
                }
            }

            if (filteredPyqs.isEmpty()) {
                item(key = "pyq_empty") {
                    EmptyAcademicState(
                        icon = Icons.Default.PictureAsPdf,
                        title = if (pyqMaterials.isEmpty()) "No Free PYQs Uploaded Yet" else "No Matching PYQs Found",
                        description = if (accessLevel == AccessLevel.SUPER_ADMIN) {
                            "Upload your Previous Year Question Paper PDFs from Super Admin → PDF Vault → Upload Free PYQ."
                        } else {
                            "Previous Year Question Papers for this filter will appear here as soon as they are uploaded."
                        },
                        actionLabel = if (accessLevel == AccessLevel.SUPER_ADMIN) "Upload Free PYQ Now" else null,
                        onAction = if (accessLevel == AccessLevel.SUPER_ADMIN) onOpenAdminUploadPyq else null
                    )
                }
            } else {
                items(filteredPyqs, key = { "pyq_${it.id}" }) { mat ->
                    val progCode = programmes.firstOrNull { it.id == mat.programmeId }?.shortCode.orEmpty()
                    val yearName = years.firstOrNull { it.id == mat.academicYearId }?.name.orEmpty()
                    val subName = if (mat.subjectId == EduSangamConstants.GENERAL_PYQ_SUBJECT_ID) {
                        "General Paper"
                    } else {
                        subjects.firstOrNull { it.id == mat.subjectId }?.name.orEmpty()
                    }
                    val metaLine = listOf(progCode, yearName, subName)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pyq_card_${mat.id}"),
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(
                                        text = "FREE PYQ",
                                        containerColor = SuccessContainer,
                                        contentColor = SuccessGreen
                                    )
                                    if (mat.examYear.isNotBlank()) {
                                        Surface(
                                            color = GoldLight.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "Exam ${mat.examYear}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NavyDeep,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${mat.pageCount}p • ${formatFileSize(mat.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = mat.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold
                            )

                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (mat.description.isNotBlank()) {
                                Text(
                                    text = mat.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = { onReadFreePdf(mat) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("open_free_pyq_${mat.id}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SuccessGreen,
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Open Free Question Paper", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
