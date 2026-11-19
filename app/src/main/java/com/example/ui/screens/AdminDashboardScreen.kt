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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.platform.testTag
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
    var showSemDialog by remember { mutableStateOf(false) }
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
            programmes = programmes,
            onDismiss = { showYearDialog = false },
            onSave = { uid, pid, name, num, vis ->
                adminViewModel.saveAcademicYear(null, uid, pid, name, num, vis)
                showYearDialog = false
            }
        )
    }
    if (showSemDialog) {
        AdminSemesterDialog(
            programmes = programmes,
            years = years,
            onDismiss = { showSemDialog = false },
            onSave = { uid, pid, yid, name, num, vis ->
                adminViewModel.saveSemester(null, uid, pid, yid, name, num, vis)
                showSemDialog = false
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
                    onAddUniversity = { editingUniv = null; showUnivDialog = true },
                    onEditUniversity = { editingUniv = it; showUnivDialog = true },
                    onDeleteUniversity = { adminViewModel.deleteUniversity(it.id) },
                    onAddProgramme = { editingProg = null; showProgDialog = true },
                    onEditProgramme = { editingProg = it; showProgDialog = true },
                    onDeleteProgramme = { adminViewModel.deleteProgramme(it.id) },
                    onAddYear = { showYearDialog = true },
                    onAddSemester = { showSemDialog = true },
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
    onAddUniversity: () -> Unit,
    onEditUniversity: (University) -> Unit,
    onDeleteUniversity: (University) -> Unit,
    onAddProgramme: () -> Unit,
    onEditProgramme: (Programme) -> Unit,
    onDeleteProgramme: (Programme) -> Unit,
    onAddYear: () -> Unit,
    onAddSemester: () -> Unit,
    onAddSubject: () -> Unit,
    onEditSubject: (Subject) -> Unit,
    onDeleteSubject: (Subject) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Universities
        item {
            SectionHeader("Universities (${universities.size})", trailing = {
                TextButton(onClick = onAddUniversity) { Text("+ Add") }
            })
        }
        items(universities, key = { it.id }) { u ->
            AdminListRowCard(
                title = u.name,
                subtitle = "${u.location} • ${if (u.active) "ACTIVE" else "COMING SOON"}",
                onEdit = { onEditUniversity(u) },
                onDelete = { onDeleteUniversity(u) }
            )
        }

        // Programmes
        item {
            SectionHeader("Programmes (${programmes.size})", trailing = {
                TextButton(onClick = onAddProgramme) { Text("+ Add") }
            })
        }
        items(programmes, key = { it.id }) { p ->
            AdminListRowCard(
                title = "${p.name} (${p.shortCode})",
                subtitle = if (p.active) "ACTIVE" else "COMING SOON",
                onEdit = { onEditProgramme(p) },
                onDelete = { onDeleteProgramme(p) }
            )
        }

        // Academic Years & Semesters Quick Add
        item {
            SectionHeader("Years (${years.size}) & Semesters (${semesters.size})", trailing = {
                Row {
                    TextButton(onClick = onAddYear) { Text("+ Year") }
                    TextButton(onClick = onAddSemester) { Text("+ Sem") }
                }
            })
        }

        // Subjects
        item {
            SectionHeader("Subjects (${subjects.size})", subtitle = "Real university subjects added by Owner", trailing = {
                TextButton(onClick = onAddSubject, modifier = Modifier.testTag("admin_cms_add_subject")) { Text("+ Subject") }
            })
        }
        if (subjects.isEmpty()) {
            item {
                EmptyAcademicState(
                    title = "No Subjects Added Yet",
                    description = "Tap '+ Subject' above to add real University of Allahabad BA or B.Sc. subjects.",
                    actionLabel = "Add First Subject",
                    onAction = onAddSubject
                )
            }
        } else {
            items(subjects, key = { it.id }) { sub ->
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
        item {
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

        item {
            SectionHeader("Upload History & Individual Pricing", subtitle = "${materials.size} PDF(s) in private vault")
        }

        if (materials.isEmpty()) {
            item {
                EmptyAcademicState(
                    icon = Icons.Default.PictureAsPdf,
                    title = "Private PDF Vault Is Empty",
                    description = "Select any PDF from your Android phone's file manager, assign it to a Subject, set its individual ₹ price, preview it, and publish."
                )
            }
        } else {
            items(materials, key = { it.id }) { mat ->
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
    gatewayConfig: PaymentGatewayConfig,
    onConfigureGateway: () -> Unit,
    onVerifyAndUnlock: (PaymentTransaction) -> Unit,
    onReject: (PaymentTransaction) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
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
                            if (gatewayConfig.qrImageBase64.isNotBlank()) append("Uploaded Merchant QR")
                            if (gatewayConfig.qrImageBase64.isNotBlank() && gatewayConfig.upiMerchantHandle.isNotBlank()) append(" + ")
                            if (gatewayConfig.upiMerchantHandle.isNotBlank()) append("Auto Dynamic Exact-₹ QR")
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

        item { SectionHeader("All Student UPI Transactions", subtitle = "${transactions.size} total orders") }

        if (transactions.isEmpty()) {
            item {
                EmptyAcademicState(
                    title = "No UPI Transactions Yet",
                    description = "Student PDF UPI/QR orders and 12-digit UTR verification requests will appear here in real time."
                )
            }
        } else {
            items(transactions, key = { it.id }) { txn ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("₹${txn.amountInr} • ${txn.materialTitle}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TransactionStatusPill(txn.status)
                        }
                        Text("Student: ${txn.userEmail}", style = MaterialTheme.typography.bodySmall)
                        Text("Order ID: ${txn.id}", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                        if (txn.gatewayReference.isNotBlank()) {
                            Text("UPI UTR Number: ${txn.gatewayReference}", style = MaterialTheme.typography.labelMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                        }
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
    val pendingResets = resetRequests.filter { it.status == "PENDING" }
    val adminUids = admins.map { it.id }.toSet()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pending Device Reset Requests
        item { SectionHeader("Device Reset Requests (${pendingResets.size} Pending)") }
        if (pendingResets.isEmpty()) {
            item {
                Text("No pending device reset requests.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(pendingResets, key = { it.id }) { req ->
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
        item { SectionHeader("Registered Users (${users.size})") }
        items(users, key = { it.id.ifBlank { it.userId } }) { user ->
            val uid = user.id.ifBlank { user.userId }
            val hasAdminDoc = adminUids.contains(uid)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(user.fullName, style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = "${user.role.uppercase()} • ${user.accountStatus.uppercase()}",
                            containerColor = if (user.accountStatus == "active") SuccessContainer else ErrorContainerLight,
                            contentColor = if (user.accountStatus == "active") SuccessGreen else ErrorCrimson
                        )
                    }
                    Text(user.email, style = MaterialTheme.typography.bodySmall)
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

        // Assigned Admin Roles
        if (admins.isNotEmpty()) {
            item { SectionHeader("Assigned Admin Accounts (${admins.size})") }
            items(admins, key = { it.id }) { admin ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(admin.displayName, style = MaterialTheme.typography.titleSmall)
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
        item { SectionHeader("Login & Device Security Logs", subtitle = "Immutable backend audit trail") }
        items(securityLogs.take(40), key = { it.id }) { log ->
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
