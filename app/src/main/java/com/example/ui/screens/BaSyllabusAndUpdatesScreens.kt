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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AcademicYear
import com.example.model.AccessLevel
import com.example.model.EduSangamConstants
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.UiState
import com.example.model.UserNotification
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.LoadingScreenBox
import com.example.ui.components.PremiumPriceBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.BlueCanvasWhite
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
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

/**
 * Pure filter & classification helpers for BA Syllabus and Important Updates.
 */
enum class ImportantUpdateCategory(val label: String) {
    ALL("All"),
    UNIVERSITY("University"),
    EXAMS("Exams"),
    RESULTS("Results"),
    ADMIT_CARD("Admit Card"),
    ACADEMIC("Academic")
}

object ImportantUpdateClassifier {
    fun classify(title: String, message: String, destinationType: String = ""): ImportantUpdateCategory {
        val combined = "$title $message $destinationType".lowercase()
        return when {
            combined.contains("admit card") || combined.contains("hall ticket") || combined.contains("roll number") ->
                ImportantUpdateCategory.ADMIT_CARD
            combined.contains("result") || combined.contains("marksheet") || combined.contains("scorecard") || combined.contains("declared") ->
                ImportantUpdateCategory.RESULTS
            combined.contains("exam") || combined.contains("timetable") || combined.contains("time table") || combined.contains("date sheet") || combined.contains("datesheet") || combined.contains("schedule") ->
                ImportantUpdateCategory.EXAMS
            combined.contains("syllabus") || combined.contains("notes") || combined.contains("pyq") || combined.contains("revision") || combined.contains("study") || combined.contains("library") || destinationType.equals("PDF", true) || destinationType.equals("COURSE", true) ->
                ImportantUpdateCategory.ACADEMIC
            else -> ImportantUpdateCategory.UNIVERSITY
        }
    }
}

object BaAcademicFilterHelper {
    fun filterBaSyllabus(
        materials: List<StudyMaterial>,
        selectedYearId: String?,
        selectedSemesterId: String?,
        selectedSubjectId: String?,
        subjects: List<Subject>,
        query: String
    ): List<StudyMaterial> {
        val cleanQuery = query.trim()
        return materials.filter { mat ->
            val isBa = mat.programmeId == EduSangamConstants.PROG_BA_ID
            val isSyl = mat.isSyllabus && !mat.isOpenFreeLibrary
            val yearOk = selectedYearId == null || mat.academicYearId == selectedYearId
            val semOk = selectedSemesterId == null || mat.semesterId == selectedSemesterId
            val subOk = selectedSubjectId == null || mat.subjectId == selectedSubjectId
            val queryOk = if (cleanQuery.isBlank()) true else {
                val subName = subjects.firstOrNull { it.id == mat.subjectId }?.name.orEmpty()
                mat.title.contains(cleanQuery, ignoreCase = true) ||
                    mat.description.contains(cleanQuery, ignoreCase = true) ||
                    subName.contains(cleanQuery, ignoreCase = true)
            }
            isBa && isSyl && yearOk && semOk && subOk && queryOk
        }
    }
}

/**
 * Dedicated BA Syllabus screen (Allahabad University BA ONLY).
 * Organizes existing published BA syllabus PDFs by Academic Year, Semester, and Subject.
 * Opens syllabus PDFs through the existing in-app PDF reader. Never invents missing documents.
 */
@Composable
fun BaSyllabusScreen(
    accessLevel: AccessLevel,
    years: List<AcademicYear>,
    semesters: List<Semester>,
    subjects: List<Subject>,
    materials: List<StudyMaterial>,
    ownedMaterialIds: Set<String>,
    onReadFreePdf: (StudyMaterial) -> Unit,
    onOpenPaidMaterial: (StudyMaterial) -> Unit,
    onSignIn: () -> Unit,
    onOpenAdminUploadSyllabus: () -> Unit,
    onBack: () -> Unit
) {
    val isSuperAdmin = accessLevel == AccessLevel.SUPER_ADMIN
    val baYears = remember(years, isSuperAdmin) {
        years.filter { it.programmeId == EduSangamConstants.PROG_BA_ID && (it.visible || isSuperAdmin) }
            .sortedBy { it.yearNumber }
    }
    val baSemesters = remember(semesters, isSuperAdmin) {
        semesters.filter { it.programmeId == EduSangamConstants.PROG_BA_ID && (it.visible || isSuperAdmin) }
            .sortedBy { it.semesterNumber }
    }
    val baSubjects = remember(subjects, isSuperAdmin) {
        subjects.filter { it.programmeId == EduSangamConstants.PROG_BA_ID && (it.visible || isSuperAdmin) }
            .sortedBy { it.name.lowercase() }
    }

    var selectedYearId by remember { mutableStateOf<String?>(null) }
    var selectedSemesterId by remember { mutableStateOf<String?>(null) }
    var selectedSubjectId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val availableSemesters = remember(baSemesters, selectedYearId) {
        if (selectedYearId == null) baSemesters
        else baSemesters.filter { it.academicYearId == selectedYearId }
    }
    val availableSubjects = remember(baSubjects, selectedYearId, selectedSemesterId) {
        baSubjects.filter { sub ->
            (selectedYearId == null || sub.academicYearId == selectedYearId) &&
                (selectedSemesterId == null || sub.semesterId == selectedSemesterId)
        }
    }

    val filteredSyllabus = remember(
        materials,
        selectedYearId,
        selectedSemesterId,
        selectedSubjectId,
        baSubjects,
        searchQuery
    ) {
        BaAcademicFilterHelper.filterBaSyllabus(
            materials = materials,
            selectedYearId = selectedYearId,
            selectedSemesterId = selectedSemesterId,
            selectedSubjectId = selectedSubjectId,
            subjects = baSubjects,
            query = searchQuery
        )
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "BA Syllabus",
                subtitle = "Allahabad University • Year, Semester & Subject",
                onBack = onBack,
                actions = {
                    if (isSuperAdmin) {
                        TextButton(
                            onClick = onOpenAdminUploadSyllabus,
                            modifier = Modifier.testTag("ba_syllabus_admin_upload_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Manage")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("ba_syllabus_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "syllabus_banner") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.7f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(
                            text = "ALLAHABAD UNIVERSITY • BA ONLY",
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep,
                            icon = Icons.Default.School
                        )
                        Text(
                            text = "Official BA Syllabus Directory",
                            style = MaterialTheme.typography.titleLarge,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Filter by Academic Year, Semester, and Subject to read published BA syllabus PDFs directly in EduSangam.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            if (accessLevel == AccessLevel.GUEST) {
                item(key = "syllabus_guest_notice") {
                    EmptyAcademicState(
                        icon = Icons.Default.FactCheck,
                        title = "Sign In to View BA Syllabus PDFs",
                        description = "Sign in with your EduSangam student account to access Allahabad University BA syllabus documents organized by year, semester, and subject.",
                        actionLabel = "Sign In",
                        onAction = onSignIn
                    )
                }
            } else {
                item(key = "syllabus_search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search BA subject or syllabus title") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ba_syllabus_search_input")
                    )
                }

                // Academic Year Filter Row
                if (baYears.isNotEmpty()) {
                    item(key = "syllabus_year_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Academic Year", style = MaterialTheme.typography.labelLarge, color = NavyDeep, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedYearId == null,
                                    onClick = {
                                        selectedYearId = null
                                        selectedSemesterId = null
                                        selectedSubjectId = null
                                    },
                                    label = { Text("All Years") }
                                )
                                baYears.forEach { yr ->
                                    FilterChip(
                                        selected = selectedYearId == yr.id,
                                        onClick = {
                                            selectedYearId = yr.id
                                            selectedSemesterId = null
                                            selectedSubjectId = null
                                        },
                                        label = { Text(yr.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Semester Filter Row
                if (availableSemesters.isNotEmpty()) {
                    item(key = "syllabus_semester_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Semester", style = MaterialTheme.typography.labelLarge, color = NavyDeep, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSemesterId == null,
                                    onClick = {
                                        selectedSemesterId = null
                                        selectedSubjectId = null
                                    },
                                    label = { Text("All Semesters") }
                                )
                                availableSemesters.forEach { sem ->
                                    FilterChip(
                                        selected = selectedSemesterId == sem.id,
                                        onClick = {
                                            selectedSemesterId = sem.id
                                            selectedSubjectId = null
                                        },
                                        label = { Text(sem.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Subject Filter Row
                if (availableSubjects.isNotEmpty()) {
                    item(key = "syllabus_subject_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Subject", style = MaterialTheme.typography.labelLarge, color = NavyDeep, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSubjectId == null,
                                    onClick = { selectedSubjectId = null },
                                    label = { Text("All Subjects") }
                                )
                                availableSubjects.forEach { sub ->
                                    FilterChip(
                                        selected = selectedSubjectId == sub.id,
                                        onClick = { selectedSubjectId = sub.id },
                                        label = { Text(sub.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredSyllabus.isEmpty()) {
                    item(key = "empty_syllabus") {
                        EmptyAcademicState(
                            icon = Icons.Default.FactCheck,
                            title = "No BA Syllabus PDFs Found",
                            description = if (selectedYearId != null || selectedSemesterId != null || selectedSubjectId != null || searchQuery.isNotBlank()) {
                                "No syllabus document matches your selected Year, Semester, or Subject filter yet. Clear filters to see all available BA syllabus PDFs."
                            } else {
                                "Allahabad University BA syllabus PDFs will appear here as soon as they are uploaded by the EduSangam Admin."
                            },
                            actionLabel = if (isSuperAdmin) "Upload BA Syllabus in Admin CMS" else null,
                            onAction = if (isSuperAdmin) onOpenAdminUploadSyllabus else null
                        )
                    }
                } else {
                    items(filteredSyllabus, key = { it.id }) { mat ->
                        val yrLabel = baYears.firstOrNull { it.id == mat.academicYearId }?.name.orEmpty()
                        val semLabel = baSemesters.firstOrNull { it.id == mat.semesterId }?.name.orEmpty()
                        val subLabel = baSubjects.firstOrNull { it.id == mat.subjectId }?.name.orEmpty()
                        val metaLine = listOf(yrLabel, semLabel, subLabel).filter { it.isNotBlank() }.joinToString(" • ")
                        val canOpenDirectly = mat.isFreeAccess || ownedMaterialIds.contains(mat.id) || isSuperAdmin

                        Card(
                            onClick = {
                                if (canOpenDirectly) onReadFreePdf(mat) else onOpenPaidMaterial(mat)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ba_syllabus_item_${mat.id}"),
                            shape = RoundedCornerShape(16.dp),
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
                                    StatusPill(
                                        text = if (mat.isFreeAccess) "FREE • SYLLABUS" else "BA SYLLABUS",
                                        containerColor = if (mat.isFreeAccess) SuccessContainer else SkyBlueLight,
                                        contentColor = if (mat.isFreeAccess) SuccessGreen else RoyalBlueDeep,
                                        icon = Icons.Default.PictureAsPdf
                                    )
                                    Text(
                                        text = "${mat.pageCount} pg • ${formatFileSize(mat.fileSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateTextSecondary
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
                                        style = MaterialTheme.typography.labelMedium,
                                        color = RoyalBluePrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (mat.description.isNotBlank()) {
                                    Text(
                                        text = mat.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateTextSecondary
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (canOpenDirectly) onReadFreePdf(mat) else onOpenPaidMaterial(mat)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RoyalBluePrimary,
                                        contentColor = PureWhite
                                    )
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (canOpenDirectly) "Open Syllabus PDF" else "View Syllabus Details")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Important Updates screen reusing the existing Admin Broadcast & Student Notification
 * system with category filters (University, Exams, Results, Admit Card, Academic).
 */
@Composable
fun ImportantUpdatesScreen(
    accessLevel: AccessLevel,
    notificationsState: UiState<List<UserNotification>>,
    unreadCount: Int,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: (List<UserNotification>) -> Unit,
    onOpenDestination: (destinationType: String, destinationId: String) -> Unit,
    onOpenAuResults: () -> Unit,
    onOpenAdminPublishUpdates: () -> Unit,
    onSignIn: () -> Unit,
    onBack: () -> Unit
) {
    val isSuperAdmin = accessLevel == AccessLevel.SUPER_ADMIN
    var selectedCategory by remember { mutableStateOf(ImportantUpdateCategory.ALL) }
    val allNotifications = (notificationsState as? UiState.Success)?.data.orEmpty()
    val filteredNotifications = remember(allNotifications, selectedCategory) {
        if (selectedCategory == ImportantUpdateCategory.ALL) {
            allNotifications
        } else {
            allNotifications.filter { notif ->
                ImportantUpdateClassifier.classify(notif.title, notif.message, notif.destinationType) == selectedCategory
            }
        }
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "Important Updates",
                subtitle = "Notices, Exams, Results & Admit Cards",
                onBack = onBack,
                actions = {
                    if (isSuperAdmin) {
                        TextButton(
                            onClick = onOpenAdminPublishUpdates,
                            modifier = Modifier.testTag("important_updates_admin_publish_button")
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Publish")
                        }
                    } else if (unreadCount > 0 && accessLevel != AccessLevel.GUEST) {
                        TextButton(
                            onClick = { onMarkAllRead(allNotifications) },
                            modifier = Modifier.testTag("important_updates_mark_all_read")
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Read All")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("important_updates_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick Banner with AU Results Portal Link
            item(key = "updates_header_banner") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.7f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = "UNIVERSITY & EXAM ALERTS",
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep,
                            icon = Icons.Default.Campaign
                        )
                        Text(
                            text = "Allahabad University Important Updates",
                            style = MaterialTheme.typography.titleLarge,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Stay updated with examination notices, result declarations, admit card alerts, and official academic announcements.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenAuResults,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("updates_quick_au_results_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoldPrimary,
                                    contentColor = NavyDeep
                                )
                            ) {
                                Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check Live Results", fontWeight = FontWeight.Bold)
                            }
                            if (isSuperAdmin) {
                                OutlinedButton(
                                    onClick = onOpenAdminPublishUpdates,
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                                ) {
                                    Text("Admin Post")
                                }
                            }
                        }
                    }
                }
            }

            if (accessLevel == AccessLevel.GUEST) {
                item(key = "updates_guest_state") {
                    EmptyAcademicState(
                        icon = Icons.Default.Notifications,
                        title = "Sign In for Real-Time Updates",
                        description = "Sign in with your EduSangam student account to receive official Allahabad University exam notices, admit card alerts, and academic announcements.",
                        actionLabel = "Sign In",
                        onAction = onSignIn
                    )
                }
            } else {
                // Category Filter Chips
                item(key = "updates_category_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImportantUpdateCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep
                                ),
                                modifier = Modifier.testTag("updates_chip_${cat.name.lowercase()}")
                            )
                        }
                    }
                }

                when (notificationsState) {
                    is UiState.Loading -> {
                        item(key = "updates_loading") {
                            LoadingScreenBox("Loading important updates…")
                        }
                    }

                    is UiState.Error -> {
                        item(key = "updates_error") {
                            EmptyAcademicState(
                                icon = Icons.Default.Notifications,
                                title = "Unable to Load Updates",
                                description = notificationsState.message
                            )
                        }
                    }

                    is UiState.Success -> {
                        if (filteredNotifications.isEmpty()) {
                            item(key = "updates_empty") {
                                EmptyAcademicState(
                                    icon = Icons.Default.EventNote,
                                    title = if (selectedCategory == ImportantUpdateCategory.ALL) {
                                        "No Important Updates Yet"
                                    } else {
                                        "No ${selectedCategory.label} Updates Yet"
                                    },
                                    description = "Verified university notifications, exam notices, admit card updates, and academic announcements published by EduSangam Admins will appear here.",
                                    actionLabel = if (isSuperAdmin) "Publish Announcement" else null,
                                    onAction = if (isSuperAdmin) onOpenAdminPublishUpdates else null
                                )
                            }
                        } else {
                            itemsIndexed(
                                filteredNotifications,
                                key = { idx, item -> "upd_${idx}_${item.id}" }
                            ) { _, notif ->
                                val category = ImportantUpdateClassifier.classify(
                                    notif.title,
                                    notif.message,
                                    notif.destinationType
                                )
                                val hasDestination = notif.destinationType != "NONE" && notif.destinationType.isNotBlank()
                                val categoryIcon = when (category) {
                                    ImportantUpdateCategory.ADMIT_CARD -> Icons.Default.Badge
                                    ImportantUpdateCategory.RESULTS -> Icons.Default.Public
                                    ImportantUpdateCategory.EXAMS -> Icons.Default.EventNote
                                    ImportantUpdateCategory.ACADEMIC -> Icons.AutoMirrored.Filled.MenuBook
                                    else -> if (!notif.read) Icons.Default.NotificationsActive else Icons.Default.Campaign
                                }

                                Card(
                                    onClick = {
                                        if (!notif.read) onMarkRead(notif.id)
                                        if (hasDestination) {
                                            onOpenDestination(notif.destinationType, notif.destinationId)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("important_update_item_${notif.id}"),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (!notif.read) IceBlueMist else PureWhite
                                    ),
                                    border = BorderStroke(
                                        width = if (!notif.read) 1.5.dp else 1.dp,
                                        color = if (!notif.read) RoyalBluePrimary else BlueBorderSoft
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(if (!notif.read) RoyalBluePrimary else SkyBlueLight),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = categoryIcon,
                                                    contentDescription = null,
                                                    tint = if (!notif.read) PureWhite else RoyalBlueDeep,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = notif.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = NavyDeep,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = formatTimestamp(notif.createdAt),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SlateTextSecondary
                                                )
                                            }
                                            StatusPill(
                                                text = if (!notif.read) "NEW" else category.label.uppercase(),
                                                containerColor = if (!notif.read) RoyalBluePrimary else GoldContainerLight,
                                                contentColor = if (!notif.read) PureWhite else GoldDark
                                            )
                                        }

                                        Text(
                                            text = notif.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = NavyDeep.copy(alpha = 0.92f)
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (hasDestination) {
                                                StatusPill(
                                                    text = notif.destinationLabel.ifBlank { "Open ${notif.destinationType}" },
                                                    containerColor = GoldContainerLight,
                                                    contentColor = NavyDeep,
                                                    icon = Icons.AutoMirrored.Filled.OpenInNew
                                                )
                                            } else {
                                                StatusPill(
                                                    text = category.label,
                                                    containerColor = SkyBlueLight,
                                                    contentColor = RoyalBlueDeep
                                                )
                                            }
                                            if (!notif.read) {
                                                TextButton(onClick = { onMarkRead(notif.id) }) {
                                                    Text("Mark Read")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Revision Series screen for Allahabad University BA students.
 * Shows Revision Series & BA exam-focused study PDFs; opens free/owned PDFs directly in
 * SecurePdfReaderScreen and paid PDFs via the existing PremiumPdfDetails/Cashfree checkout flow.
 */
@Composable
fun RevisionSeriesScreen(
    accessLevel: AccessLevel,
    years: List<AcademicYear>,
    subjects: List<Subject>,
    materials: List<StudyMaterial>,
    ownedMaterialIds: Set<String>,
    onReadPdf: (StudyMaterial) -> Unit,
    onOpenMaterialDetails: (StudyMaterial) -> Unit,
    onBrowseAllBaResources: () -> Unit,
    onSignIn: () -> Unit,
    onOpenAdminUpload: () -> Unit,
    onBack: () -> Unit
) {
    val isSuperAdmin = accessLevel == AccessLevel.SUPER_ADMIN
    var showAllBaNotes by remember { mutableStateOf(false) }

    val baMaterials = remember(materials) {
        materials.filter { it.programmeId == EduSangamConstants.PROG_BA_ID && !it.isPyq && !it.isSyllabus }
    }
    val seriesMaterials = remember(baMaterials) {
        baMaterials.filter { it.isRevisionSeries }
    }
    val displayed = if (showAllBaNotes || seriesMaterials.isEmpty()) baMaterials else seriesMaterials

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "Revision Series",
                subtitle = "Allahabad University BA Exam Preparation",
                onBack = onBack,
                actions = {
                    if (isSuperAdmin) {
                        TextButton(
                            onClick = onOpenAdminUpload,
                            modifier = Modifier.testTag("revision_series_admin_upload")
                        ) {
                            Text("Manage")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("revision_series_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "revision_banner") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.7f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = "EDUSANGAM BA SERIES",
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep,
                            icon = Icons.Default.AutoAwesome
                        )
                        Text(
                            text = "Special BA Revision Series",
                            style = MaterialTheme.typography.titleLarge,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Focused exam revision notes & question series prepared for Allahabad University BA students.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                        OutlinedButton(
                            onClick = onBrowseAllBaResources,
                            modifier = Modifier.heightIn(min = 42.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GoldLight),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                        ) {
                            Text("Browse BA Years & Subjects")
                        }
                    }
                }
            }

            if (accessLevel == AccessLevel.GUEST) {
                item(key = "revision_guest") {
                    EmptyAcademicState(
                        icon = Icons.Default.AutoAwesome,
                        title = "Sign In to Access Revision Series",
                        description = "Sign in with your EduSangam account to explore Allahabad University BA Revision Series PDFs and exam-focused study notes.",
                        actionLabel = "Sign In",
                        onAction = onSignIn
                    )
                }
            } else {
                if (seriesMaterials.isNotEmpty() && baMaterials.size > seriesMaterials.size) {
                    item(key = "revision_toggle") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !showAllBaNotes,
                                onClick = { showAllBaNotes = false },
                                label = { Text("Revision Series (${seriesMaterials.size})") }
                            )
                            FilterChip(
                                selected = showAllBaNotes,
                                onClick = { showAllBaNotes = true },
                                label = { Text("All BA Study PDFs (${baMaterials.size})") }
                            )
                        }
                    }
                }

                if (displayed.isEmpty()) {
                    item(key = "revision_empty") {
                        EmptyAcademicState(
                            icon = Icons.Default.AutoAwesome,
                            title = "Revision Series Coming Soon",
                            description = "BA Revision Series PDFs uploaded by the EduSangam Admin will appear here automatically.",
                            actionLabel = if (isSuperAdmin) "Upload Revision Series PDF" else "Browse BA Programme",
                            onAction = if (isSuperAdmin) onOpenAdminUpload else onBrowseAllBaResources
                        )
                    }
                } else {
                    items(displayed, key = { it.id }) { mat ->
                        val isUnlocked = mat.isFreeAccess || ownedMaterialIds.contains(mat.id) || isSuperAdmin
                        val yearName = years.firstOrNull { it.id == mat.academicYearId }?.name.orEmpty()
                        val subName = subjects.firstOrNull { it.id == mat.subjectId }?.name.orEmpty()
                        val meta = listOf(yearName, subName).filter { it.isNotBlank() }.joinToString(" • ")

                        Card(
                            onClick = {
                                if (isUnlocked) onReadPdf(mat) else onOpenMaterialDetails(mat)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("revision_series_item_${mat.id}"),
                            shape = RoundedCornerShape(16.dp),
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
                                    StatusPill(
                                        text = if (mat.isFreeAccess) "FREE" else if (isUnlocked) "UNLOCKED" else "REVISION SERIES",
                                        containerColor = if (isUnlocked) SuccessContainer else GoldContainerLight,
                                        contentColor = if (isUnlocked) SuccessGreen else GoldDark,
                                        icon = if (isUnlocked) Icons.Default.Verified else Icons.Default.Lock
                                    )
                                    if (!mat.isFreeAccess) {
                                        PremiumPriceBadge(priceInr = mat.priceInr, unlocked = isUnlocked)
                                    }
                                }
                                Text(
                                    text = mat.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.Bold
                                )
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = RoyalBluePrimary
                                    )
                                }
                                if (mat.description.isNotBlank()) {
                                    Text(
                                        text = mat.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SlateTextSecondary
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (isUnlocked) onReadPdf(mat) else onOpenMaterialDetails(mat)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isUnlocked) RoyalBluePrimary else GoldPrimary,
                                        contentColor = if (isUnlocked) PureWhite else NavyDeep
                                    )
                                ) {
                                    Text(
                                        text = if (isUnlocked) "Open in Reader" else "View & Unlock",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
