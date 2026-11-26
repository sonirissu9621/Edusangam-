package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhonelinkErase
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AcademicYear
import com.example.model.AdminRecord
import com.example.model.DeviceResetRequest
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.Programme
import com.example.model.SecurityLog
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.University
import com.example.model.UserProfile
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TransactionStatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimestamp
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningContainer
import com.example.viewmodel.AdminActionState
import com.example.viewmodel.AdminViewModel

/**
 * Screen 24: Super Admin Dashboard — Full Owner-Only Mobile CMS, Private PDF Vault Uploader,
 * Payment Verification & Gateway Config, Single-Device Reset Authority & Security Logs.
 */
@Composable
fun SuperAdminDashboardScreen(
    isSuperAdmin: Boolean,
    actionState: AdminActionState,
    universities: List<University>,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    semesters: List<Semester>,
    subjects: List<Subject>,
    materials: List<StudyMaterial>,
    users: List<UserProfile>,
    transactions: List<PaymentTransaction>,
    resetRequests: List<DeviceResetRequest>,
    securityLogs: List<SecurityLog>,
    admins: List<AdminRecord>,
    gatewayConfig: PaymentGatewayConfig,
    adminViewModel: AdminViewModel,
    onPreviewPdfInReader: (String) -> Unit,
    onBack: () -> Unit
) {
    if (!isSuperAdmin) {
        Scaffold(topBar = { EduTopAppBar("Restricted Area", onBack = onBack) }) { p ->
            Box(Modifier.fillMaxSize().padding(p).padding(20.dp), contentAlignment = Alignment.Center) {
                EmptyAcademicState(
                    icon = Icons.Default.AdminPanelSettings,
                    title = "Super Admin Authorization Required",
                    description = "Only verified owner accounts can access CMS, PDF upload, pricing, payment verification, and device reset controls."
                )
            }
        }
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "Academic CMS", "PDF Vault", "Payments", "Users & Security")

    // Modal state holders
    var showUnivDialog by remember { mutableStateOf(false) }
    var editingUniv by remember { mutableStateOf<University?>(null) }
    var showProgDialog by remember { mutableStateOf(false) }
    var editingProg by remember { mutableStateOf<Programme?>(null) }
    var showYearDialog by remember { mutableStateOf(false) }
    var editingYear by remember { mutableStateOf<AcademicYear?>(null) }
    var showSemDialog by remember { mutableStateOf(false) }
    var editingSemester by remember { mutableStateOf<Semester?>(null) }
    var showSubjectDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var showUploadPdfDialog by remember { mutableStateOf(false) }
    var replacingPdf by remember { mutableStateOf<StudyMaterial?>(null) }
    var editingPdfMeta by remember { mutableStateOf<StudyMaterial?>(null) }
    var showGatewayConfigDialog by remember { mutableStateOf(false) }

    // Dialogs
    if (showUnivDialog) {
        AdminUniversityDialog(
            existing = editingUniv,
            onDismiss = { showUnivDialog = false; editingUniv = null },
            onSave = { name, loc, desc, active, cs, vis, order ->
                adminViewModel.saveUniversity(editingUniv?.id, name, loc, desc, active, cs, vis, order)
                showUnivDialog = false; editingUniv = null
            }
        )
    }
    if (showProgDialog) {
        AdminProgrammeDialog(
            existing = editingProg,
            universities = universities,
            onDismiss = { showProgDialog = false; editingProg = null },
            onSave = { uid, name, code, desc, active, cs, vis, order ->
                adminViewModel.saveProgramme(editingProg?.id, uid, name, code, desc, active, cs, vis, order)
                showProgDialog = false; editingProg = null
            }
        )
    }
    if (showYearDialog) {
        AdminAcademicYearDialog(
            existing = editingYear,
            programmes = programmes,
            onDismiss = { showYearDialog = false; editingYear = null },
            onSave = { uid, pid, name, num, vis ->
                adminViewModel.saveAcademicYear(editingYear?.id, uid, pid, name, num, vis)
                showYearDialog = false; editingYear = null
            }
        )
    }
    if (showSemDialog) {
        AdminSemesterDialog(
            existing = editingSemester,
            programmes = programmes,
            years = years,
            onDismiss = { showSemDialog = false; editingSemester = null },
            onSave = { uid, pid, yid, name, num, vis ->
                adminViewModel.saveSemester(editingSemester?.id, uid, pid, yid, name, num, vis)
                showSemDialog = false; editingSemester = null
            }
        )
    }
    if (showSubjectDialog) {
        AdminSubjectDialog(
            existing = editingSubject,
            programmes = programmes,
            years = years,
            semesters = semesters,
            onDismiss = { showSubjectDialog = false; editingSubject = null },
            onSave = { uid, pid, yid, sid, name, code, desc, vis ->
                adminViewModel.saveSubject(editingSubject?.id, uid, pid, yid, sid, name, code, desc, vis)
                showSubjectDialog = false; editingSubject = null
            }
        )
    }
    if (showUploadPdfDialog) {
        AdminPdfUploadDialog(
            replacingMaterial = replacingPdf,
            universities = universities,
            programmes = programmes,
            years = years,
            semesters = semesters,
            subjects = subjects,
            isBusy = actionState.isBusy,
            onDismiss = { showUploadPdfDialog = false; replacingPdf = null },
            onUpload = { uid, pid, yid, sid, subId, title, desc, price, pub, bundle ->
                adminViewModel.uploadOrReplacePdf(
                    existingMaterialId = replacingPdf?.id,
                    universityId = uid,
                    programmeId = pid,
                    academicYearId = yid,
                    semesterId = sid,
                    subjectId = subId,
                    title = title,
                    description = desc,
                    priceInr = price,
                    published = pub,
                    pdfBundle = bundle,
                    onComplete = { showUploadPdfDialog = false; replacingPdf = null }
                )
            }
        )
    }
    editingPdfMeta?.let { mat ->
        AdminEditPdfMetadataDialog(
            material = mat,
            onDismiss = { editingPdfMeta = null },
            onSave = { title, desc, price, pub ->
                adminViewModel.updateMaterialInfo(mat.id, title, desc, price, pub)
                editingPdfMeta = null
            }
        )
    }
    if (showGatewayConfigDialog) {
        AdminUpiPaymentConfigDialog(
            current = gatewayConfig,
            onDismiss = { showGatewayConfigDialog = false },
            onSave = { merch, upi, qrBase64, instructions, enabled ->
                adminViewModel.saveUpiPaymentConfig(merch, upi, qrBase64, instructions, enabled)
                showGatewayConfigDialog = false
            }
        )
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Super Admin Dashboard",
                subtitle = "EDUSANGAM Owner CMS & Security Control",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = PureWhite,
                contentColor = RoyalBluePrimary,
                edgePadding = 12.dp
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                color = if (selectedTab == index) RoyalBluePrimary else SlateTextSecondary,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier.testTag("admin_tab_$index")
                    )
                }
            }
            HorizontalDivider(color = BlueBorderSoft, thickness = 1.dp)

            // Live Action Feedback Banner
            if (!actionState.message.isNullOrBlank()) {
                Surface(
                    color = if (actionState.isError) ErrorContainerLight else SuccessContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = actionState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (actionState.isError) ErrorCrimson else SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { adminViewModel.clearMessage() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> AdminOverviewTab(
                    universitiesCount = universities.size,
                    programmesCount = programmes.size,
                    subjectsCount = subjects.size,
                    materialsCount = materials.size,
                    usersCount = users.size,
                    pendingPaymentsCount = transactions.count { it.status == "PENDING" || it.status == "VERIFICATION_SUBMITTED" },
                    pendingResetsCount = resetRequests.count { it.status == "PENDING" },
                    isBusy = actionState.isBusy,
                    onInitializeUoA = { adminViewModel.initializeOfficialStructure() },
                    onQuickUploadPdf = { replacingPdf = null; showUploadPdfDialog = true },
                    onQuickAddSubject = { editingSubject = null; showSubjectDialog = true },
                    onConfigureGateway = { showGatewayConfigDialog = true }
                )

                1 -> AdminAcademicCmsTab(
                    universities = universities,
                    programmes = programmes,
                    years = years,
                    semesters = semesters,
                    subjects = subjects,
                    isBusy = actionState.isBusy,
                    onAddUniversity = { editingUniv = null; showUnivDialog = true },
                    onEditUniversity = { editingUniv = it; showUnivDialog = true },
                    onDeleteUniversity = { adminViewModel.deleteUniversity(it.id) },
                    onAddProgramme = { editingProg = null; showProgDialog = true },
                    onEditProgramme = { editingProg = it; showProgDialog = true },
                    onDeleteProgramme = { adminViewModel.deleteProgramme(it.id) },
                    onApplyAcademicMode = { prog, semesterWise ->
                        adminViewModel.applyProgrammeAcademicMode(
                            universityId = prog.universityId,
                            programmeId = prog.id,
                            programmeLabel = prog.shortCode.ifBlank { prog.name },
                            semesterWise = semesterWise
                        )
                    },
                    onAddYear = { editingYear = null; showYearDialog = true },
                    onEditYear = { editingYear = it; showYearDialog = true },
                    onDeleteYear = { adminViewModel.deleteAcademicYear(it.id) },
                    onAddSemester = { editingSemester = null; showSemDialog = true },
                    onEditSemester = { editingSemester = it; showSemDialog = true },
                    onDeleteSemester = { adminViewModel.deleteSemester(it.id) },
                    onAddSubject = { editingSubject = null; showSubjectDialog = true },
                    onEditSubject = { editingSubject = it; showSubjectDialog = true },
                    onDeleteSubject = { adminViewModel.deleteSubject(it.id) }
                )

                2 -> AdminPdfVaultTab(
                    materials = materials,
                    subjects = subjects,
                    programmes = programmes,
                    onUploadNew = { replacingPdf = null; showUploadPdfDialog = true },
                    onEditMeta = { editingPdfMeta = it },
                    onReplacePdf = { replacingPdf = it; showUploadPdfDialog = true },
                    onPreviewPdf = { onPreviewPdfInReader(it.id) },
                    onDeletePdf = { adminViewModel.deleteMaterial(it.id) }
                )

                3 -> AdminPaymentsTab(
                    transactions = transactions,
                    users = users,
                    gatewayConfig = gatewayConfig,
                    onConfigureGateway = { showGatewayConfigDialog = true },
                    onVerifyAndUnlock = { adminViewModel.verifyTransactionAndUnlock(it) },
                    onReject = { adminViewModel.rejectTransaction(it.id, "Payment reference could not be verified.") }
                )

                4 -> AdminUsersSecurityTab(
                    users = users,
                    resetRequests = resetRequests,
                    securityLogs = securityLogs,
                    admins = admins,
                    onApproveReset = { req ->
                        val matchedUser = users.firstOrNull { it.id == req.userId || it.userId == req.userId }
                        if (matchedUser != null) {
                            adminViewModel.authorizeDeviceReset(matchedUser, req.id)
                        }
                    },
                    onRejectReset = { adminViewModel.rejectDeviceReset(it.id) },
                    onResetUserDevice = { adminViewModel.authorizeDeviceReset(it, null) },
                    onToggleSuspend = { adminViewModel.toggleUserSuspension(it) },
                    onGrantAdmin = { u -> adminViewModel.grantAdminRole(u.id.ifBlank { u.userId }, u.email, u.fullName) },
                    onRevokeAdmin = { a -> adminViewModel.revokeAdminRole(a.id, a.email) }
                )
            }
        }
    }
}

@Composable
private fun AdminOverviewTab(
    universitiesCount: Int,
    programmesCount: Int,
    subjectsCount: Int,
    materialsCount: Int,
    usersCount: Int,
    pendingPaymentsCount: Int,
    pendingResetsCount: Int,
    isBusy: Boolean,
    onInitializeUoA: () -> Unit,
    onQuickUploadPdf: () -> Unit,
    onQuickAddSubject: () -> Unit,
    onConfigureGateway: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("First-Release Academic Bootstrap", style = MaterialTheme.typography.titleMedium, color = GoldLight)
                    Text(
                        "Initialize University of Allahabad (Active) with BA & B.Sc. (Years 1–3, Semesters 1–6) and Coming Soon universities/programmes. Zero fake subjects are created.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PureWhite.copy(alpha = 0.92f)
                    )
                    Button(
                        onClick = onInitializeUoA,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_init_uoa_structure_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep)
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Initialize University of Allahabad Structure", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Universities", "$universitiesCount", Modifier.weight(1f))
                AdminMetricCard("Programmes", "$programmesCount", Modifier.weight(1f))
                AdminMetricCard("Subjects", "$subjectsCount", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Paid PDFs", "$materialsCount", Modifier.weight(1f))
                AdminMetricCard("Students", "$usersCount", Modifier.weight(1f))
                AdminMetricCard("Pending Pay", "$pendingPaymentsCount", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Device Reset Requests", "$pendingResetsCount", Modifier.weight(1f))
            }
        }

        item { SectionHeader(title = "Quick Owner Actions") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onQuickUploadPdf,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("admin_quick_upload_pdf"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Paid PDF from Phone File Manager")
                }
                OutlinedButton(
                    onClick = onQuickAddSubject,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_quick_add_subject")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add New Subject to BA / B.Sc.")
                }
                OutlinedButton(
                    onClick = onConfigureGateway,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_quick_gateway_config")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Configure UPI ID & QR Scanner")
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = NavyDeep, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = GoldDark)
        }
    }
}

@Composable
private fun AdminAcademicCmsTab(
    universities: List<University>,
    programmes: List<Programme>,
    years: List<AcademicYear>,
    semesters: List<Semester>,
    subjects: List<Subject>,
    isBusy: Boolean,
    onAddUniversity: () -> Unit,
    onEditUniversity: (University) -> Unit,
    onDeleteUniversity: (University) -> Unit,
    onAddProgramme: () -> Unit,
    onEditProgramme: (Programme) -> Unit,
    onDeleteProgramme: (Programme) -> Unit,
    onApplyAcademicMode: (Programme, Boolean) -> Unit,
    onAddYear: () -> Unit,
    onEditYear: (AcademicYear) -> Unit,
    onDeleteYear: (AcademicYear) -> Unit,
    onAddSemester: () -> Unit,
    onEditSemester: (Semester) -> Unit,
    onDeleteSemester: (Semester) -> Unit,
    onAddSubject: () -> Unit,
    onEditSubject: (Subject) -> Unit,
    onDeleteSubject: (Subject) -> Unit
) {
    val activeProgs = remember(programmes) { programmes.filter { it.active && !it.comingSoon } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Structure Mode Switcher (Semester-Wise vs Annual / Year-Wise)
        if (activeProgs.isNotEmpty()) {
            item(key = "header_structure_mode") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Academic Structure Mode (Semester-Wise / Annual)",
                            style = MaterialTheme.typography.titleSmall,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Switch BA or B.Sc. between Semester-Wise (Sem 1–6) and Annual / Year-Wise (Year 1–3 direct subjects) anytime, or edit individual Years & Semesters below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        activeProgs.forEach { prog ->
                            val visibleSems = semesters.filter { it.programmeId == prog.id && it.visible }
                            val isAnnualMode = visibleSems.isNotEmpty() && visibleSems.all {
                                it.id.contains("_annual_") || it.name.contains("Annual", ignoreCase = true)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${prog.shortCode.ifBlank { prog.name }} Mode",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = NavyDeep
                                    )
                                    StatusPill(
                                        text = if (isAnnualMode) "ANNUAL (YEAR-WISE)" else "SEMESTER-WISE",
                                        containerColor = GoldContainerLight,
                                        contentColor = NavyDeep
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onApplyAcademicMode(prog, true) },
                                        enabled = !isBusy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Semester-Wise", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { onApplyAcademicMode(prog, false) },
                                        enabled = !isBusy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Annual (Year-Wise)", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Universities
        item(key = "header_universities") {
            SectionHeader("Universities (${universities.size})", trailing = {
                TextButton(onClick = onAddUniversity) { Text("+ Add") }
            })
        }
        itemsIndexed(universities, key = { idx, u -> "univ_${idx}_${u.id}" }) { _, u ->
            AdminListRowCard(
                title = u.name,
                subtitle = "${u.location} • ${if (u.active) "ACTIVE" else "COMING SOON"}",
                onEdit = { onEditUniversity(u) },
                onDelete = { onDeleteUniversity(u) }
            )
        }

        // Programmes
        item(key = "header_programmes") {
            SectionHeader("Programmes (${programmes.size})", trailing = {
                TextButton(onClick = onAddProgramme) { Text("+ Add") }
            })
        }
        itemsIndexed(programmes, key = { idx, p -> "prog_${idx}_${p.id}" }) { _, p ->
            AdminListRowCard(
                title = "${p.name} (${p.shortCode})",
                subtitle = if (p.active) "ACTIVE" else "COMING SOON",
                onEdit = { onEditProgramme(p) },
                onDelete = { onDeleteProgramme(p) }
            )
        }

        // Academic Years (Editable & Deletable!)
        item(key = "header_years") {
            SectionHeader("Academic Years (${years.size})", subtitle = "Tap Edit to rename, reorder or hide/show", trailing = {
                TextButton(onClick = onAddYear) { Text("+ Year") }
            })
        }
        itemsIndexed(years, key = { idx, y -> "year_${idx}_${y.id}" }) { _, y ->
            val progCode = programmes.firstOrNull { it.id == y.programmeId }?.shortCode ?: y.programmeId
            AdminListRowCard(
                title = "${y.name} ($progCode)",
                subtitle = "Order #${y.yearNumber} • ${if (y.visible) "VISIBLE" else "HIDDEN"}",
                onEdit = { onEditYear(y) },
                onDelete = { onDeleteYear(y) }
            )
        }

        // Semesters / Terms (Editable & Deletable!)
        item(key = "header_semesters") {
            SectionHeader("Semesters / Terms (${semesters.size})", subtitle = "Edit labels, hide extra semesters or add custom terms", trailing = {
                TextButton(onClick = onAddSemester) { Text("+ Sem") }
            })
        }
        itemsIndexed(semesters, key = { idx, s -> "sem_${idx}_${s.id}" }) { _, s ->
            val progCode = programmes.firstOrNull { it.id == s.programmeId }?.shortCode ?: s.programmeId
            val yearName = years.firstOrNull { it.id == s.academicYearId }?.name ?: s.academicYearId
            AdminListRowCard(
                title = "${s.name} ($progCode)",
                subtitle = "$yearName • Order #${s.semesterNumber} • ${if (s.visible) "VISIBLE" else "HIDDEN"}",
                onEdit = { onEditSemester(s) },
                onDelete = { onDeleteSemester(s) }
            )
        }

        // Subjects
        item(key = "header_subjects") {
            SectionHeader("Subjects (${subjects.size})", subtitle = "Real university subjects added by Owner", trailing = {
                TextButton(onClick = onAddSubject, modifier = Modifier.testTag("admin_cms_add_subject")) { Text("+ Subject") }
            })
        }
        if (subjects.isEmpty()) {
            item(key = "empty_subjects") {
                EmptyAcademicState(
                    title = "No Subjects Added Yet",
                    description = "Tap '+ Subject' above to add real University of Allahabad BA or B.Sc. subjects.",
                    actionLabel = "Add First Subject",
                    onAction = onAddSubject
                )
            }
        } else {
            itemsIndexed(subjects, key = { idx, sub -> "sub_${idx}_${sub.id}" }) { _, sub ->
                val progCode = programmes.firstOrNull { it.id == sub.programmeId }?.shortCode.orEmpty()
                val semName = semesters.firstOrNull { it.id == sub.semesterId }?.name.orEmpty()
                AdminListRowCard(
                    title = sub.name,
                    subtitle = listOf(progCode, semName, sub.subjectCode).filter { it.isNotBlank() }.joinToString(" • "),
                    onEdit = { onEditSubject(sub) },
                    onDelete = { onDeleteSubject(sub) }
                )
            }
        }
    }
}

@Composable
private fun AdminListRowCard(
    title: String,
    subtitle: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Edit $title", tint = NavyPrimary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete $title", tint = ErrorCrimson)
            }
        }
    }
}

@Composable
private fun AdminPdfVaultTab(
    materials: List<StudyMaterial>,
    subjects: List<Subject>,
    programmes: List<Programme>,
    onUploadNew: () -> Unit,
    onEditMeta: (StudyMaterial) -> Unit,
    onReplacePdf: (StudyMaterial) -> Unit,
    onPreviewPdf: (StudyMaterial) -> Unit,
    onDeletePdf: (StudyMaterial) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vault_upload_btn") {
            Button(
                onClick = onUploadNew,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("admin_vault_upload_button"),
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Upload New Study Material PDF")
            }
        }

        item(key = "vault_header") {
            SectionHeader("Upload History & Individual Pricing", subtitle = "${materials.size} PDF(s) in private vault")
        }

        if (materials.isEmpty()) {
            item(key = "vault_empty") {
                EmptyAcademicState(
                    icon = Icons.Default.PictureAsPdf,
                    title = "Private PDF Vault Is Empty",
                    description = "Select any PDF from your Android phone's file manager, assign it to a Subject, set its individual ₹ price, preview it, and publish."
                )
            }
        } else {
            itemsIndexed(materials, key = { idx, mat -> "mat_${idx}_${mat.id}" }) { _, mat ->
                val subName = subjects.firstOrNull { it.id == mat.subjectId }?.name ?: mat.subjectId
                val progCode = programmes.firstOrNull { it.id == mat.programmeId }?.shortCode.orEmpty()
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = if (mat.published) "PUBLISHED • ₹${mat.priceInr}" else "UNPUBLISHED • ₹${mat.priceInr}",
                                containerColor = if (mat.published) SuccessContainer else WarningContainer,
                                contentColor = if (mat.published) SuccessGreen else WarningAmber
                            )
                            Text("${mat.pageCount}p • ${formatFileSize(mat.fileSizeBytes)}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(mat.title, style = MaterialTheme.typography.titleMedium)
                        Text("$progCode • $subName • Uploaded ${formatTimestamp(mat.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onPreviewPdf(mat) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open")
                            }
                            OutlinedButton(onClick = { onEditMeta(mat) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Price/Info")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onReplacePdf(mat) }, modifier = Modifier.weight(1f)) {
                                Text("Replace PDF File")
                            }
                            TextButton(onClick = { onDeletePdf(mat) }, modifier = Modifier.weight(1f)) {
                                Text("Delete PDF", color = ErrorCrimson)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPaymentsTab(
    transactions: List<PaymentTransaction>,
    users: List<UserProfile>,
    gatewayConfig: PaymentGatewayConfig,
    onConfigureGateway: () -> Unit,
    onVerifyAndUnlock: (PaymentTransaction) -> Unit,
    onReject: (PaymentTransaction) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedUtrId by remember { mutableStateOf<String?>(null) }
    var selectedFilter by remember { mutableStateOf("ALL") }

    val usersByUid = remember(users) {
        users.associateBy { it.id.ifBlank { it.userId } }
    }
    val filteredTxns = remember(transactions, selectedFilter) {
        when (selectedFilter) {
            "UTR_SUBMITTED" -> transactions.filter { it.status == "VERIFICATION_SUBMITTED" }
            "PENDING" -> transactions.filter { it.status == "PENDING" }
            "VERIFIED" -> transactions.filter { it.status == "VERIFIED" }
            "FAILED" -> transactions.filter { it.status == "FAILED" || it.status == "CANCELLED" }
            else -> transactions
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "payments_upi_card") {
            val isReady = gatewayConfig.enabled && (gatewayConfig.upiMerchantHandle.isNotBlank() || gatewayConfig.qrImageBase64.isNotBlank())
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("UPI & QR Scanner Only", style = MaterialTheme.typography.titleMedium, color = PureWhite)
                        StatusPill(
                            text = if (isReady) "UPI ACTIVE" else "SETUP NEEDED",
                            containerColor = if (isReady) SuccessContainer else GoldContainerLight,
                            contentColor = if (isReady) SuccessGreen else NavyDeep
                        )
                    }
                    Text(
                        text = "Payee: ${gatewayConfig.merchantName.ifBlank { "EDUSANGAM" }} • UPI ID: ${gatewayConfig.upiMerchantHandle.ifBlank { "Not set" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldLight
                    )
                    Text(
                        text = buildString {
                            append("QR Mode: ")
                            if (gatewayConfig.upiMerchantHandle.isNotBlank()) append("Auto Exact-₹ QR + 1-Tap UPI")
                            if (gatewayConfig.qrImageBase64.isNotBlank() && gatewayConfig.upiMerchantHandle.isNotBlank()) append(" + ")
                            if (gatewayConfig.qrImageBase64.isNotBlank()) append("Uploaded Merchant QR")
                            if (gatewayConfig.qrImageBase64.isBlank() && gatewayConfig.upiMerchantHandle.isBlank()) append("None configured")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.9f)
                    )
                    Button(
                        onClick = onConfigureGateway,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("admin_edit_upi_qr_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Edit UPI ID & QR Scanner", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item(key = "payments_header") {
            SectionHeader("Student UPI Transactions", subtitle = "${filteredTxns.size} shown • ${transactions.size} total")
        }

        item(key = "payments_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filterItems = listOf(
                    "ALL" to "All (${transactions.size})",
                    "UTR_SUBMITTED" to "UTR Submitted (${transactions.count { it.status == "VERIFICATION_SUBMITTED" }})",
                    "PENDING" to "Awaiting UTR (${transactions.count { it.status == "PENDING" }})",
                    "VERIFIED" to "Verified (${transactions.count { it.status == "VERIFIED" }})",
                    "FAILED" to "Rejected (${transactions.count { it.status == "FAILED" || it.status == "CANCELLED" }})"
                )
                filterItems.forEach { (code, label) ->
                    FilterChip(
                        selected = selectedFilter == code,
                        onClick = { selectedFilter = code },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (filteredTxns.isEmpty()) {
            item(key = "payments_empty") {
                EmptyAcademicState(
                    title = "No Transactions in This Filter",
                    description = "Student PDF UPI/QR orders and 12-digit UTR verification requests will appear here in real time."
                )
            }
        } else {
            itemsIndexed(filteredTxns, key = { idx, txn -> "txn_${idx}_${txn.id}" }) { _, txn ->
                val studentProfile = usersByUid[txn.userId]
                val studentName = studentProfile?.fullName?.takeIf { it.isNotBlank() } ?: "Student"
                val studentPhone = studentProfile?.phone?.takeIf { it.isNotBlank() }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (txn.status == "VERIFICATION_SUBMITTED") 1.5.dp else 1.dp,
                        color = if (txn.status == "VERIFICATION_SUBMITTED") RoyalBluePrimary else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("₹${txn.amountInr} • ${txn.materialTitle}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TransactionStatusPill(txn.status)
                        }

                        // Clear Student Identity Block so Admin knows EXACTLY who paid
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Student: $studentName", style = MaterialTheme.typography.labelLarge, color = NavyDeep, fontWeight = FontWeight.SemiBold)
                                Text("Email: ${txn.userEmail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (studentPhone != null) {
                                    Text("Phone: $studentPhone", style = MaterialTheme.typography.bodySmall, color = NavyPrimary)
                                }
                                if (txn.programmeName.isNotBlank() || txn.subjectName.isNotBlank()) {
                                    Text(
                                        listOf(txn.programmeName, txn.subjectName).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateTextSecondary
                                    )
                                }
                            }
                        }

                        // Prominent Highlighted UPI UTR Box with One-Tap Copy
                        if (txn.gatewayReference.isNotBlank()) {
                            Surface(
                                color = GoldContainerLight,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, GoldPrimary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("UPI UTR / Reference Number", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                                        Text(
                                            text = txn.gatewayReference,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = NavyDeep,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (copiedUtrId == txn.id) {
                                            Text("Copied!", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(txn.gatewayReference))
                                            copiedUtrId = txn.id
                                        }
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy UTR", tint = NavyDeep)
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = WarningContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "UTR Not Submitted Yet — Student opened checkout but has not submitted their 12-digit UTR number yet.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NavyDeep,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Text("Order ID: ${txn.id}", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                        Text(formatTimestamp(txn.updatedAt ?: txn.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        if (txn.status == "PENDING" || txn.status == "VERIFICATION_SUBMITTED") {
                            HorizontalDivider()
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onVerifyAndUnlock(txn) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("admin_verify_txn_${txn.id}"),
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Verify & Unlock")
                                }
                                OutlinedButton(
                                    onClick = { onReject(txn) },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Text("Reject", color = ErrorCrimson)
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
private fun AdminUsersSecurityTab(
    users: List<UserProfile>,
    resetRequests: List<DeviceResetRequest>,
    securityLogs: List<SecurityLog>,
    admins: List<AdminRecord>,
    onApproveReset: (DeviceResetRequest) -> Unit,
    onRejectReset: (DeviceResetRequest) -> Unit,
    onResetUserDevice: (UserProfile) -> Unit,
    onToggleSuspend: (UserProfile) -> Unit,
    onGrantAdmin: (UserProfile) -> Unit,
    onRevokeAdmin: (AdminRecord) -> Unit
) {
    val pendingResets = remember(resetRequests) { resetRequests.filter { it.status == "PENDING" } }
    val adminUids = remember(admins) { admins.map { it.id }.toSet() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pending Device Reset Requests
        item(key = "header_resets") { SectionHeader("Device Reset Requests (${pendingResets.size} Pending)") }
        if (pendingResets.isEmpty()) {
            item(key = "empty_resets") {
                Text("No pending device reset requests.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            itemsIndexed(pendingResets, key = { idx, req -> "reset_${idx}_${req.id}" }) { _, req ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = WarningContainer.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, WarningAmber)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(req.userEmail, style = MaterialTheme.typography.titleSmall)
                        Text("New Device: ${req.requestedDeviceName}", style = MaterialTheme.typography.bodySmall)
                        Text("Reason: ${req.reason}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onApproveReset(req) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                            ) { Text("Authorize Reset") }
                            OutlinedButton(onClick = { onRejectReset(req) }, modifier = Modifier.weight(1f)) {
                                Text("Reject", color = ErrorCrimson)
                            }
                        }
                    }
                }
            }
        }

        // Registered Users Management
        item(key = "header_users") { SectionHeader("Registered Users (${users.size})") }
        if (users.isEmpty()) {
            item(key = "empty_users") {
                Text("No registered users yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            itemsIndexed(users, key = { idx, user -> "user_${idx}_${user.id.ifBlank { user.userId }}" }) { _, user ->
                val uid = user.id.ifBlank { user.userId }
                val hasAdminDoc = adminUids.contains(uid)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(user.fullName.ifBlank { "EDUSANGAM User" }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            StatusPill(
                                text = "${user.role.uppercase()} • ${user.accountStatus.uppercase()}",
                                containerColor = if (user.accountStatus == "active") SuccessContainer else ErrorContainerLight,
                                contentColor = if (user.accountStatus == "active") SuccessGreen else ErrorCrimson
                            )
                        }
                        Text(user.email, style = MaterialTheme.typography.bodySmall)
                        if (user.phone.isNotBlank()) {
                            Text("Phone: ${user.phone}", style = MaterialTheme.typography.bodySmall, color = NavyPrimary)
                        }
                        Text(
                            text = "Bound Device: ${user.registeredDeviceName.ifBlank { "Cleared (Ready to bind)" }} • Resets: ${user.deviceResetCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onResetUserDevice(user) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PhonelinkErase, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset Device")
                            }
                            OutlinedButton(
                                onClick = { onToggleSuspend(user) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (user.accountStatus == "suspended") "Reactivate" else "Suspend",
                                    color = if (user.accountStatus == "suspended") SuccessGreen else ErrorCrimson
                                )
                            }
                        }
                        if (!hasAdminDoc) {
                            TextButton(onClick = { onGrantAdmin(user) }) {
                                Text("Grant Super Admin Role")
                            }
                        }
                    }
                }
            }
        }

        // Assigned Admin Roles (Unique key prefix prevents LazyColumn crash when UID also exists in users!)
        if (admins.isNotEmpty()) {
            item(key = "header_admins") { SectionHeader("Assigned Admin Accounts (${admins.size})") }
            itemsIndexed(admins, key = { idx, admin -> "admin_${idx}_${admin.id}" }) { _, admin ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(admin.displayName.ifBlank { "Admin" }, style = MaterialTheme.typography.titleSmall)
                            Text(admin.email, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onRevokeAdmin(admin) }) {
                            Text("Revoke", color = ErrorCrimson)
                        }
                    }
                }
            }
        }

        // Immutable Security & Audit Logs
        item(key = "header_logs") { SectionHeader("Login & Device Security Logs", subtitle = "Immutable backend audit trail") }
        itemsIndexed(securityLogs.take(40), key = { idx, log -> "log_${idx}_${log.id}" }) { _, log ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(log.eventType, style = MaterialTheme.typography.labelSmall, color = NavyDeep, fontWeight = FontWeight.Bold)
                        Text(formatTimestamp(log.createdAt), style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${log.userEmail} • ${log.deviceName}", style = MaterialTheme.typography.bodySmall)
                    Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
