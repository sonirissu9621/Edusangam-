package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FreeLibraryMaterial
import com.example.model.FreeLibrarySemester
import com.example.model.FreeLibrarySubject
import com.example.model.UiState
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

/**
 * Reusable Home / BA Programme entry banner for the BA-only Free Study Material Library.
 * Displayed ONLY for eligible BA students and Super Admins — never shown for B.Sc. students.
 */
@Composable
fun BaFreeLibraryEntryCard(
    subjectCount: Int,
    materialCount: Int,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, RoyalBluePrimary.copy(alpha = 0.35f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            NavyDeep,
                            RoyalBlueDeep,
                            RoyalBluePrimary
                        )
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PureWhite.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = "Free Study Material Library",
                    tint = PureWhite,
                    modifier = Modifier.size(26.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
                        text = "BA – All Semesters",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureWhite.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Free Study Material Library",
                    style = MaterialTheme.typography.titleMedium,
                    color = PureWhite,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (materialCount > 0) {
                        "$materialCount free BA PDF(s) across ${subjectCount.coerceAtLeast(1)} subject(s) • No payment required"
                    } else {
                        "English Medium • Subject-wise BA resources • 100% Free"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = PureWhite.copy(alpha = 0.88f)
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open Free Study Material Library",
                tint = PureWhite
            )
        }
    }
}

/**
 * Student Screen: BA-Only "Free Study Material Library" (Subject-wise directory).
 * Inspired by the reference layout ("EDUSANGAM / FREE STUDY MATERIAL LIBRARY / BA – All Semesters")
 * harmonized with EduSangam's clean Material 3 palette.
 */
@Composable
fun FreeStudyMaterialLibraryScreen(
    isBaEligible: Boolean,
    isSuperAdmin: Boolean,
    semestersState: UiState<List<FreeLibrarySemester>>,
    subjectsState: UiState<List<FreeLibrarySubject>>,
    materialsState: UiState<List<FreeLibraryMaterial>>,
    onOpenSubject: (FreeLibrarySubject) -> Unit,
    onOpenAdminManager: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    var selectedSemesterId by rememberSaveable { mutableStateOf("") }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Free Study Material Library",
                subtitle = "EDUSANGAM • BA – All Semesters",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (!isBaEligible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WhiteBlueSubtleCanvasBrush)
                    .padding(innerPadding)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 500.dp)
                        .testTag("free_library_ba_only_guard"),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, BlueBorderSoft)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SkyBlueLight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "BA students only",
                                tint = RoyalBluePrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "Exclusive to BA Students",
                            style = MaterialTheme.typography.titleLarge,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "The Free Study Material Library (BA – All Semesters) is available exclusively to Bachelor of Arts (BA) students. Your existing B.Sc. and purchased study materials remain unchanged.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateTextSecondary
                        )
                        Button(
                            onClick = onBack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RoyalBluePrimary,
                                contentColor = PureWhite
                            )
                        ) {
                            Text("Go Back")
                        }
                    }
                }
            }
            return@Scaffold
        }

        val semesters = (semestersState as? UiState.Success)?.data
            ?.filter { it.enabled }
            .orEmpty()
        val allSubjects = (subjectsState as? UiState.Success)?.data
            ?.filter { it.enabled }
            .orEmpty()
        val allMaterials = (materialsState as? UiState.Success)?.data
            ?.filter { it.enabled }
            .orEmpty()

        val materialsFilteredBySem = remember(allMaterials, selectedSemesterId) {
            if (selectedSemesterId.isBlank()) allMaterials
            else allMaterials.filter { it.semesterId == selectedSemesterId }
        }

        val countBySubject = remember(materialsFilteredBySem) {
            materialsFilteredBySem.groupingBy { it.subjectId }.eachCount()
        }

        val visibleSubjects = remember(allSubjects, searchQuery, selectedSemesterId, countBySubject) {
            val query = searchQuery.trim()
            allSubjects.filter { subj ->
                val matchesSearch = query.isBlank() ||
                    subj.name.contains(query, ignoreCase = true) ||
                    subj.description.contains(query, ignoreCase = true)
                val matchesSemester = selectedSemesterId.isBlank() ||
                    (countBySubject[subj.id] ?: 0) > 0
                matchesSearch && matchesSemester
            }
        }

        val isLoading = subjectsState is UiState.Loading || materialsState is UiState.Loading
        val errorMessage = (subjectsState as? UiState.Error)?.message
            ?: (materialsState as? UiState.Error)?.message

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(WhiteBlueSubtleCanvasBrush)
                .padding(innerPadding)
                .testTag("free_study_library_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Branded Hero Section Card matching reference screenshot
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("free_library_hero_card"),
                    shape = RoundedCornerShape(20.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "EDUSANGAM • FREE STUDY MATERIAL LIBRARY",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.1.sp,
                            color = PureWhite.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BA – All Semesters",
                                style = MaterialTheme.typography.headlineSmall,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = SuccessContainer,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Free",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Text(
                            text = "English Medium • Subject-wise Resources",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = "${allSubjects.size} Subjects",
                                containerColor = PureWhite.copy(alpha = 0.16f),
                                contentColor = PureWhite
                            )
                            StatusPill(
                                text = "${allMaterials.size} Free PDFs",
                                containerColor = PureWhite.copy(alpha = 0.16f),
                                contentColor = PureWhite
                            )
                            StatusPill(
                                text = "No Payment Needed",
                                containerColor = PureWhite.copy(alpha = 0.16f),
                                contentColor = PureWhite
                            )
                        }
                    }
                }
            }

            // Admin quick shortcut when Super Admin previews the library
            if (isSuperAdmin && onOpenAdminManager != null) {
                item {
                    OutlinedButton(
                        onClick = onOpenAdminManager,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("free_library_open_admin_button")
                    ) {
                        Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Manage Subjects, Semesters & Free PDFs in Admin Console")
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search BA subjects (e.g., History, Polity, Economy)…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("free_library_search_input")
                )
            }

            // Semester filter chips (All Semesters + active semesters)
            if (semesters.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
                            FilterChip(
                                selected = selectedSemesterId.isBlank(),
                                onClick = { selectedSemesterId = "" },
                                label = { Text("All Semesters") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep
                                ),
                                modifier = Modifier.testTag("free_library_sem_all")
                            )
                        }
                        items(semesters, key = { it.id }) { sem ->
                            FilterChip(
                                selected = selectedSemesterId == sem.id,
                                onClick = {
                                    selectedSemesterId = if (selectedSemesterId == sem.id) "" else sem.id
                                },
                                label = { Text(sem.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep
                                ),
                                modifier = Modifier.testTag("free_library_sem_${sem.id}")
                            )
                        }
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Surface(
                        color = ErrorContainerLight,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorCrimson,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (isLoading && allSubjects.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = RoyalBluePrimary)
                    }
                }
            } else if (visibleSubjects.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.MenuBook,
                        title = if (selectedSemesterId.isNotBlank()) {
                            "No Free PDFs in Selected Semester Yet"
                        } else {
                            "Free Study Materials Coming Soon"
                        },
                        description = if (selectedSemesterId.isNotBlank()) {
                            "Tap \"All Semesters\" to browse all BA subjects, or check back as new semester PDFs are added."
                        } else {
                            "Your BA subject-wise free study materials will appear here as soon as the EduSangam team publishes them."
                        },
                        actionLabel = if (selectedSemesterId.isNotBlank()) "Show All Semesters" else null,
                        onAction = if (selectedSemesterId.isNotBlank()) {
                            { selectedSemesterId = "" }
                        } else null
                    )
                }
            } else {
                items(visibleSubjects, key = { it.id }) { subject ->
                    val pdfCount = countBySubject[subject.id] ?: 0
                    FreeLibrarySubjectRowCard(
                        subject = subject,
                        pdfCount = pdfCount,
                        onClick = { onOpenSubject(subject) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FreeLibrarySubjectRowCard(
    subject: FreeLibrarySubject,
    pdfCount: Int,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .testTag("free_library_subject_${subject.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, BlueBorderSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Rounded blue document icon badge matching the reference screenshot
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(IceBlueMist),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = subject.name,
                    tint = RoyalBluePrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = subject.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = NavyDeep,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = subject.subtitle.ifBlank { "Study material • PDF / Online" },
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (pdfCount > 0) {
                        Surface(
                            color = SuccessContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "$pdfCount PDF${if (pdfCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SuccessGreen,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open ${subject.name}",
                tint = SlateTextSecondary
            )
        }
    }
}

/**
 * Student Screen: Subject-level Free Study Material PDF list with semester-wise filtering.
 * Opens any PDF directly inside the in-app SecurePdfReaderScreen with ZERO payment flow.
 */
@Composable
fun FreeLibrarySubjectMaterialsScreen(
    isBaEligible: Boolean,
    subject: FreeLibrarySubject?,
    semesters: List<FreeLibrarySemester>,
    materials: List<FreeLibraryMaterial>,
    onReadFreePdf: (FreeLibraryMaterial) -> Unit,
    onBack: () -> Unit
) {
    var selectedSemesterId by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = subject?.name ?: "Free Study Materials",
                subtitle = "BA – All Semesters • Free Library",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (!isBaEligible || subject == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WhiteBlueSubtleCanvasBrush)
                    .padding(innerPadding)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyAcademicState(
                    icon = if (!isBaEligible) Icons.Default.Lock else Icons.Default.MenuBook,
                    title = if (!isBaEligible) "BA Students Only" else "Subject Not Found",
                    description = if (!isBaEligible) {
                        "Free Study Material Library is exclusively for BA students."
                    } else {
                        "This subject may have been disabled or removed."
                    },
                    actionLabel = "Go Back",
                    onAction = onBack
                )
            }
            return@Scaffold
        }

        val enabledSemesters = remember(semesters) {
            semesters.filter { it.enabled }.sortedWith(compareBy<FreeLibrarySemester> { it.sortOrder }.thenBy { it.semesterNumber })
        }
        val subjectMaterials = remember(materials, subject.id) {
            materials.filter { it.enabled && it.subjectId == subject.id }
        }
        val filteredMaterials = remember(subjectMaterials, selectedSemesterId) {
            if (selectedSemesterId.isBlank()) subjectMaterials
            else subjectMaterials.filter { it.semesterId == selectedSemesterId }
        }
        val groupedBySemester = remember(filteredMaterials, enabledSemesters) {
            val orderMap = enabledSemesters.associate { it.id to it.sortOrder }
            filteredMaterials
                .groupBy { it.semesterId }
                .entries
                .sortedBy { orderMap[it.key] ?: 999L }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(WhiteBlueSubtleCanvasBrush)
                .padding(innerPadding)
                .testTag("free_library_subject_materials_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Subject Header Banner
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, BlueBorderSoft)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = "FREE • ${subject.medium.ifBlank { "English Medium" }}",
                                containerColor = SuccessContainer,
                                contentColor = SuccessGreen
                            )
                            StatusPill(
                                text = "${subjectMaterials.size} Resource${if (subjectMaterials.size == 1) "" else "s"}",
                                containerColor = SkyBlueLight,
                                contentColor = RoyalBlueDeep
                            )
                        }
                        Text(
                            text = subject.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        if (subject.description.isNotBlank()) {
                            Text(
                                text = subject.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateTextSecondary
                            )
                        }
                    }
                }
            }

            // Semester filter chips
            if (enabledSemesters.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
                            FilterChip(
                                selected = selectedSemesterId.isBlank(),
                                onClick = { selectedSemesterId = "" },
                                label = { Text("All Semesters (${subjectMaterials.size})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep
                                )
                            )
                        }
                        items(enabledSemesters, key = { it.id }) { sem ->
                            val semCount = subjectMaterials.count { it.semesterId == sem.id }
                            FilterChip(
                                selected = selectedSemesterId == sem.id,
                                onClick = {
                                    selectedSemesterId = if (selectedSemesterId == sem.id) "" else sem.id
                                },
                                label = { Text("${sem.name}${if (semCount > 0) " ($semCount)" else ""}") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep
                                )
                            )
                        }
                    }
                }
            }

            if (filteredMaterials.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.Description,
                        title = "No Free PDFs Uploaded Yet",
                        description = if (selectedSemesterId.isNotBlank()) {
                            "No free PDFs have been added for this semester yet. Try selecting All Semesters."
                        } else {
                            "Study materials for ${subject.name} will appear here as soon as they are uploaded."
                        },
                        actionLabel = if (selectedSemesterId.isNotBlank()) "Show All Semesters" else null,
                        onAction = if (selectedSemesterId.isNotBlank()) {
                            { selectedSemesterId = "" }
                        } else null
                    )
                }
            } else {
                groupedBySemester.forEach { (semId, semMaterials) ->
                    val semTitle = enabledSemesters.firstOrNull { it.id == semId }?.name
                        ?: semMaterials.firstOrNull()?.semesterName.orEmpty().ifBlank { "BA Study Material" }
                    item(key = "sem_header_$semId") {
                        Text(
                            text = semTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = RoyalBlueDeep,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    items(semMaterials, key = { it.id }) { material ->
                        FreeLibraryPdfCard(
                            material = material,
                            onReadClick = { onReadFreePdf(material) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeLibraryPdfCard(
    material: FreeLibraryMaterial,
    onReadClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("free_library_material_${material.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, BlueBorderSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        text = "FREE",
                        containerColor = SuccessContainer,
                        contentColor = SuccessGreen
                    )
                    if (material.semesterName.isNotBlank()) {
                        StatusPill(
                            text = material.semesterName,
                            containerColor = SkyBlueLight,
                            contentColor = RoyalBlueDeep
                        )
                    }
                }
                Text(
                    text = "${material.pageCount} pg • ${formatFileSize(material.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateTextSecondary
                )
            }

            Text(
                text = material.title,
                style = MaterialTheme.typography.titleMedium,
                color = NavyDeep,
                fontWeight = FontWeight.Bold
            )

            if (material.description.isNotBlank()) {
                Text(
                    text = material.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateTextSecondary
                )
            }

            Button(
                onClick = onReadClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("free_library_read_${material.id}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RoyalBluePrimary,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Read Free PDF")
            }
        }
    }
}
