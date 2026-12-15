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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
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
import com.example.model.AdminPresence
import com.example.model.AdminRecord
import com.example.model.DeviceResetRequest
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.Programme
import com.example.model.SecurityLog
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.SupportChatThread
import com.example.model.SupportContactConfig
import com.example.model.UiState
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
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningContainer
import com.example.model.FreeLibraryMaterial
import com.example.model.FreeLibrarySemester
import com.example.model.FreeLibrarySubject
import com.example.viewmodel.AdminActionState
import com.example.viewmodel.AdminViewModel
import com.example.viewmodel.FreeLibraryActionState
import com.example.viewmodel.FreeLibraryViewModel

/**
 * Screen 24: Super Admin Dashboard — Full Owner-Only Mobile CMS, Private PDF Vault Uploader,
 * Payment Verification & Gateway Config, Active Session Force Logout & Security Audit Logs.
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
    supportConfig: SupportContactConfig,
    adminViewModel: AdminViewModel,
    chatThreadsState: UiState<List<SupportChatThread>> = UiState.Success(emptyList()),
    adminPresence: AdminPresence = AdminPresence(),
    unreadChatCount: Int = 0,
    onToggleAdminOnline: (Boolean) -> Unit = {},
    onOpenChatThread: (SupportChatThread) -> Unit = {},
    onOpenBroadcastNotifications: () -> Unit = {},
    onPreviewPdfInReader: (String) -> Unit,
    freeLibrarySemesters: List<FreeLibrarySemester> = emptyList(),
    freeLibrarySubjects: List<FreeLibrarySubject> = emptyList(),
    freeLibraryMaterials: List<FreeLibraryMaterial> = emptyList(),
    freeLibraryActionState: FreeLibraryActionState = FreeLibraryActionState(),
    freeLibraryViewModel: FreeLibraryViewModel? = null,
    onPreviewFreeLibraryPdfInReader: (String) -> Unit = {},
    onBack: () -> Unit
) {
    if (!isSuperAdmin) {
        Scaffold(topBar = { EduTopAppBar("Restricted Area", onBack = onBack) }) { p ->
            Box(Modifier.fillMaxSize().padding(p).padding(20.dp), contentAlignment = Alignment.Center) {
                EmptyAcademicState(
                    icon = Icons.Default.AdminPanelSettings,
                    title = "Super Admin Authorization Required",
                    description = "Only verified owner accounts can access CMS, PDF upload, pricing, payment verification, and session security controls."
                )
            }
        }
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val chatTabTitle = if (unreadChatCount > 0) "Live Chat ($unreadChatCount)" else "Live Chat"
    val tabs = listOf("Overview", "Academic CMS", "PDF Vault", "Free Revision", "Free Library", "Payments", chatTabTitle, "Users & Security")

    // Modal state holders
    var showUnivDialog by remember { mutableStateOf(false) }
    var editingUniv by remember { mutableStateOf<University?>(null) }
    var showProgDialog by remember { mutableStateOf(false) }
    var editingProg by remember { mutableStateOf<Programme?>(null) }
    var showYearDialog by remember { mutableStateOf(false) }
    var editingYear by remember { mutableStateOf<AcademicYear?>(null) }
    var showSemDialog by remember { mutableStateOf(false) }
    var editingSemester by remember { mutableStateOf<Semester?>(null) }
    var preselectedProgId by remember { mutableStateOf<String?>(null) }
    var preselectedYearId by remember { mutableStateOf<String?>(null) }
    var showSubjectDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var showUploadPdfDialog by remember { mutableStateOf(false) }
    var uploadInitialIsPyq by remember { mutableStateOf(false) }
    var replacingPdf by remember { mutableStateOf<StudyMaterial?>(null) }
    var editingPdfMeta by remember { mutableStateOf<StudyMaterial?>(null) }
    var showGatewayConfigDialog by remember { mutableStateOf(false) }
    var showSupportConfigDialog by remember { mutableStateOf(false) }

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
            initialProgrammeId = preselectedProgId,
            initialYearId = preselectedYearId,
            programmes = programmes,
            years = years,
            onDismiss = { showSemDialog = false; editingSemester = null; preselectedProgId = null; preselectedYearId = null },
            onSave = { uid, pid, yid, name, num, vis ->
                adminViewModel.saveSemester(editingSemester?.id, uid, pid, yid, name, num, vis)
                showSemDialog = false; editingSemester = null; preselectedProgId = null; preselectedYearId = null
            }
        )
    }
    if (showSubjectDialog) {
        AdminSubjectDialog(
            existing = editingSubject,
            initialProgrammeId = preselectedProgId,
            initialYearId = preselectedYearId,
            programmes = programmes,
            years = years,
            semesters = semesters,
            onDismiss = { showSubjectDialog = false; editingSubject = null; preselectedProgId = null; preselectedYearId = null },
            onSave = { uid, pid, yid, sid, name, code, desc, vis ->
                adminViewModel.saveSubject(editingSubject?.id, uid, pid, yid, sid, name, code, desc, vis)
                showSubjectDialog = false; editingSubject = null; preselectedProgId = null; preselectedYearId = null
            }
        )
    }
    if (showUploadPdfDialog) {
        AdminPdfUploadDialog(
            replacingMaterial = replacingPdf,
            initialIsPyq = uploadInitialIsPyq,
            universities = universities,
            programmes = programmes,
            years = years,
            semesters = semesters,
            subjects = subjects,
            isBusy = actionState.isBusy,
            uploadProgressText = actionState.uploadProgressText,
            uploadProgressFraction = actionState.uploadProgressFraction,
            uploadErrorMessage = if (actionState.isError) actionState.message else null,
            onDismiss = {
                adminViewModel.cancelActivePdfUpload()
                showUploadPdfDialog = false
                replacingPdf = null
                uploadInitialIsPyq = false
            },
            onUpload = { uid, pid, yid, sid, subId, title, desc, price, pub, matType, isFree, examYear, category, bundle ->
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
                    materialType = matType,
                    isFree = isFree,
                    examYear = examYear,
                    category = category,
                    onComplete = { showUploadPdfDialog = false; replacingPdf = null; uploadInitialIsPyq = false }
                )
            }
        )
    }
    editingPdfMeta?.let { mat ->
        AdminEditPdfMetadataDialog(
            material = mat,
            onDismiss = { editingPdfMeta = null },
            onSave = { title, desc, price, pub, matType, isFree, examYear, category ->
                adminViewModel.updateMaterialInfo(mat.id, title, desc, price, pub, matType, isFree, examYear, category)
                editingPdfMeta = null
            }
        )
    }
    if (showGatewayConfigDialog) {
        AdminCashfreePaymentConfigDialog(
            current = gatewayConfig,
            onDismiss = { showGatewayConfigDialog = false },
            onSave = { merch, instructions, cfEnv, workerUrl, cfFunctionsUrl ->
                adminViewModel.saveCashfreePaymentConfig(
                    merchantName = merch,
                    paymentInstructions = instructions,
                    cashfreeEnvironment = cfEnv,
                    paymentWorkerBaseUrl = workerUrl,
                    cloudFunctionsBaseUrl = cfFunctionsUrl
                )
                showGatewayConfigDialog = false
            }
        )
    }
    if (showSupportConfigDialog) {
        AdminSupportContactDialog(
            current = supportConfig,
            onDismiss = { showSupportConfigDialog = false },
            onSave = { email, whatsapp, phone, telegram, hours, note ->
                adminViewModel.saveSupportContactConfig(email, whatsapp, phone, telegram, hours, note)
                showSupportConfigDialog = false
            }
        )
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Super Admin Dashboard",
                subtitle = "EDUSANGAM Owner CMS & Security Control",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = onOpenBroadcastNotifications,
                        modifier = Modifier.testTag("admin_notification_bell_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Broadcast Notifications Manager",
                            tint = RoyalBlueDeep
                        )
                    }
                }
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
                    materialsCount = materials.count { !it.isPyq && !it.isOpenFreeLibrary },
                    pyqCount = materials.count { (it.isPyq || it.isFreeAccess) && !it.isOpenFreeLibrary },
                    usersCount = users.size,
                    pendingPaymentsCount = transactions.count { it.status == "PENDING" || it.status == "VERIFICATION_SUBMITTED" },
                    activeSessionsCount = users.count { it.hasActiveSession },
                    isBusy = actionState.isBusy,
                    onInitializeUoA = { adminViewModel.initializeOfficialStructure() },
                    onQuickUploadPdf = { replacingPdf = null; uploadInitialIsPyq = false; showUploadPdfDialog = true },
                    onQuickUploadPyq = { replacingPdf = null; uploadInitialIsPyq = true; showUploadPdfDialog = true },
                    onQuickAddSubject = { editingSubject = null; preselectedProgId = null; preselectedYearId = null; showSubjectDialog = true },
                    onConfigureGateway = { showGatewayConfigDialog = true },
                    onConfigureSupport = { showSupportConfigDialog = true }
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
                    onSetYearMode = { prog, yr, semesterWise ->
                        adminViewModel.setAcademicYearMode(
                            universityId = prog.universityId,
                            programmeId = prog.id,
                            academicYear = yr,
                            semesterWise = semesterWise
                        )
                    },
                    onAddYear = { editingYear = null; showYearDialog = true },
                    onEditYear = { editingYear = it; showYearDialog = true },
                    onDeleteYear = { adminViewModel.deleteAcademicYear(it.id) },
                    onAddSemesterForYear = { progId, yearId ->
                        editingSemester = null
                        preselectedProgId = progId
                        preselectedYearId = yearId
                        showSemDialog = true
                    },
                    onEditSemester = { editingSemester = it; preselectedProgId = it.programmeId; preselectedYearId = it.academicYearId; showSemDialog = true },
                    onDeleteSemester = { adminViewModel.deleteSemester(it.id) },
                    onAddSubjectForYear = { progId, yearId ->
                        editingSubject = null
                        preselectedProgId = progId
                        preselectedYearId = yearId
                        showSubjectDialog = true
                    },
                    onEditSubject = { editingSubject = it; preselectedProgId = it.programmeId; preselectedYearId = it.academicYearId; showSubjectDialog = true },
                    onDeleteSubject = { adminViewModel.deleteSubject(it.id) }
                )

                2 -> AdminPdfVaultTab(
                    materials = materials.filterNot { it.isOpenFreeLibrary },
                    subjects = subjects,
                    programmes = programmes,
                    years = years,
                    onUploadNewNotes = { replacingPdf = null; uploadInitialIsPyq = false; showUploadPdfDialog = true },
                    onUploadNewPyq = { replacingPdf = null; uploadInitialIsPyq = true; showUploadPdfDialog = true },
                    onEditMeta = { editingPdfMeta = it },
                    onReplacePdf = { replacingPdf = it; uploadInitialIsPyq = it.isPyq; showUploadPdfDialog = true },
                    onPreviewPdf = { onPreviewPdfInReader(it.id) },
                    onDeletePdf = { adminViewModel.deleteMaterial(it.id) }
                )

                3 -> if (freeLibraryViewModel != null) {
                    AdminFreeLibraryTab(
                        semesters = freeLibrarySemesters,
                        subjects = freeLibrarySubjects,
                        materials = freeLibraryMaterials,
                        actionState = freeLibraryActionState,
                        freeLibraryViewModel = freeLibraryViewModel,
                        onPreviewFreePdf = onPreviewFreeLibraryPdfInReader
                    )
                }

                4 -> AdminOpenFreeLibraryTab(
                    materials = materials,
                    actionState = actionState,
                    adminViewModel = adminViewModel,
                    onPreviewPdf = onPreviewPdfInReader
                )

                5 -> AdminPaymentsTab(
                    transactions = transactions,
                    users = users,
                    gatewayConfig = gatewayConfig,
                    onConfigureGateway = { showGatewayConfigDialog = true },
                    onVerifyAndUnlock = { adminViewModel.verifyTransactionAndUnlock(it) },
                    onReject = { adminViewModel.rejectTransaction(it.id, "Payment reference could not be verified.") }
                )

                6 -> AdminLiveChatInboxTab(
                    threadsState = chatThreadsState,
                    adminPresence = adminPresence,
                    totalUnreadCount = unreadChatCount,
                    onToggleOnline = onToggleAdminOnline,
                    onOpenThread = onOpenChatThread
                )

                7 -> AdminUsersSecurityTab(
                    users = users,
                    resetRequests = resetRequests,
                    securityLogs = securityLogs,
                    admins = admins,
                    onForceLogoutUser = { adminViewModel.forceLogoutUser(it) },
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
    pyqCount: Int,
    usersCount: Int,
    pendingPaymentsCount: Int,
    activeSessionsCount: Int,
    isBusy: Boolean,
    onInitializeUoA: () -> Unit,
    onQuickUploadPdf: () -> Unit,
    onQuickUploadPyq: () -> Unit,
    onQuickAddSubject: () -> Unit,
    onConfigureGateway: () -> Unit,
    onConfigureSupport: () -> Unit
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
                        "Initialize University of Allahabad (Active) with BA & B.Sc. (Years 1–3) and Coming Soon universities. You can toggle any Year (e.g., BA Year 3) to Annual / No Semesters anytime in Academic CMS.",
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
                AdminMetricCard("Notes PDFs", "$materialsCount", Modifier.weight(1f))
                AdminMetricCard("Free PYQs", "$pyqCount", Modifier.weight(1f))
                AdminMetricCard("Subjects", "$subjectsCount", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Students", "$usersCount", Modifier.weight(1f))
                AdminMetricCard("Pending Pay", "$pendingPaymentsCount", Modifier.weight(1f))
                AdminMetricCard("Active Sess.", "$activeSessionsCount", Modifier.weight(1f))
            }
        }

        item { SectionHeader(title = "Quick Owner Actions") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onQuickUploadPyq,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("admin_quick_upload_pyq"),
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload FREE Previous Year Paper (PYQ)", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onQuickUploadPdf,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("admin_quick_upload_pdf"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Paid Study Notes PDF")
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
                    onClick = onConfigureSupport,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_quick_support_config")
                ) {
                    Icon(Icons.Default.SupportAgent, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Customer Support (Gmail, WhatsApp & Phone)")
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
    onSetYearMode: (Programme, AcademicYear, Boolean) -> Unit,
    onAddYear: () -> Unit,
    onEditYear: (AcademicYear) -> Unit,
    onDeleteYear: (AcademicYear) -> Unit,
    onAddSemesterForYear: (programmeId: String, yearId: String) -> Unit,
    onEditSemester: (Semester) -> Unit,
    onDeleteSemester: (Semester) -> Unit,
    onAddSubjectForYear: (programmeId: String, yearId: String?) -> Unit,
    onEditSubject: (Subject) -> Unit,
    onDeleteSubject: (Subject) -> Unit
) {
    val activeProgs = remember(programmes) { programmes.filter { it.active && !it.comingSoon } }
    var selectedProgId by remember(activeProgs) {
        mutableStateOf(activeProgs.firstOrNull()?.id ?: programmes.firstOrNull()?.id.orEmpty())
    }
    val selectedProg = programmes.firstOrNull { it.id == selectedProgId } ?: activeProgs.firstOrNull() ?: programmes.firstOrNull()
    val progYears = remember(years, selectedProg?.id) {
        years.filter { it.programmeId == selectedProg?.id }.sortedBy { it.yearNumber }
    }
    val progSubjects = remember(subjects, selectedProg?.id) {
        subjects.filter { it.programmeId == selectedProg?.id }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Simple Programme Selector
        if (programmes.isNotEmpty()) {
            item(key = "cms_prog_selector") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "1. Select Programme to Edit",
                        style = MaterialTheme.typography.titleSmall,
                        color = NavyDeep,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        programmes.forEach { prog ->
                            FilterChip(
                                selected = selectedProg?.id == prog.id,
                                onClick = { selectedProgId = prog.id },
                                label = {
                                    Text(
                                        prog.shortCode.ifBlank { prog.name },
                                        fontWeight = if (selectedProg?.id == prog.id) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Per-Year Simple Cards (Each Year independently supports Has Semesters vs No Semesters / Annual!)
        item(key = "header_years_simple") {
            SectionHeader(
                title = "${selectedProg?.shortCode ?: "Programme"} — Years & Semesters (${progYears.size})",
                subtitle = "Tap 'No Semesters (Annual)' on any year (e.g., Year 3) to skip semesters for that year",
                trailing = {
                    TextButton(onClick = onAddYear) { Text("+ Year") }
                }
            )
        }

        if (progYears.isEmpty()) {
            item(key = "empty_years") {
                EmptyAcademicState(
                    title = "No Academic Years Yet",
                    description = "Tap '+ Year' above or use Initialize Structure on the Overview tab.",
                    actionLabel = "Add Year",
                    onAction = onAddYear
                )
            }
        } else {
            itemsIndexed(progYears, key = { idx, y -> "year_card_${idx}_${y.id}" }) { _, yr ->
                val yearSemsAll = semesters.filter { it.academicYearId == yr.id }
                val visibleSems = yearSemsAll.filter { it.visible }
                val isAnnualYear = visibleSems.size == 1 && (
                    visibleSems.first().id.contains("_annual_", ignoreCase = true) ||
                        visibleSems.first().name.contains("Annual", ignoreCase = true)
                    )
                val yearSubjectCount = progSubjects.count { it.academicYearId == yr.id }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (isAnnualYear) SuccessGreen.copy(alpha = 0.55f) else GoldPrimary.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${selectedProg?.shortCode.orEmpty()} • ${yr.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "$yearSubjectCount Subject(s) • ${if (yr.visible) "Visible" else "Hidden"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = if (isAnnualYear) "NO SEMESTERS" else "${visibleSems.size} SEM(S)",
                                containerColor = if (isAnnualYear) SuccessContainer else GoldContainerLight,
                                contentColor = if (isAnnualYear) SuccessGreen else NavyDeep
                            )
                            IconButton(onClick = { onEditYear(yr) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit ${yr.name}", tint = NavyPrimary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDeleteYear(yr) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete ${yr.name}", tint = ErrorCrimson, modifier = Modifier.size(18.dp))
                            }
                        }

                        // 1-Tap Per-Year Toggle!
                        if (selectedProg != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onSetYearMode(selectedProg, yr, true) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    colors = if (!isAnnualYear) {
                                        ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                                    } else {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = NavyDeep)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text("Has Semesters", style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = { onSetYearMode(selectedProg, yr, false) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    colors = if (isAnnualYear) {
                                        ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                                    } else {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = NavyDeep)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text("No Semesters (Annual)", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        // Show Semesters inside this Year OR Direct Annual Notice
                        if (isAnnualYear) {
                            Surface(
                                color = SuccessContainer.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Students tapping ${yr.name} go straight to Subjects (no Semester screen).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SuccessGreen,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else {
                            visibleSems.sortedBy { it.semesterNumber }.forEach { sem ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            sem.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { onEditSemester(sem) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${sem.name}", tint = NavyPrimary, modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onDeleteSemester(sem) }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete ${sem.name}", tint = ErrorCrimson, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // Quick Add buttons for this Year
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!isAnnualYear && selectedProg != null) {
                                OutlinedButton(
                                    onClick = { onAddSemesterForYear(selectedProg.id, yr.id) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("+ Add Semester", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (selectedProg != null) {
                                OutlinedButton(
                                    onClick = { onAddSubjectForYear(selectedProg.id, yr.id) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("+ Add Subject", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Subjects for selected programme
        item(key = "header_subjects") {
            SectionHeader(
                title = "${selectedProg?.shortCode ?: "Programme"} Subjects (${progSubjects.size})",
                subtitle = "Real university subjects added by Owner",
                trailing = {
                    TextButton(
                        onClick = { onAddSubjectForYear(selectedProg?.id.orEmpty(), null) },
                        modifier = Modifier.testTag("admin_cms_add_subject")
                    ) { Text("+ Subject") }
                }
            )
        }
        if (progSubjects.isEmpty()) {
            item(key = "empty_subjects") {
                EmptyAcademicState(
                    title = "No Subjects Added Yet",
                    description = "Tap '+ Add Subject' on any Year card above to add real subjects.",
                    actionLabel = "Add First Subject",
                    onAction = { onAddSubjectForYear(selectedProg?.id.orEmpty(), null) }
                )
            }
        } else {
            itemsIndexed(progSubjects, key = { idx, sub -> "sub_${idx}_${sub.id}" }) { _, sub ->
                val yearName = years.firstOrNull { it.id == sub.academicYearId }?.name.orEmpty()
                val semName = semesters.firstOrNull { it.id == sub.semesterId }?.name.orEmpty()
                AdminListRowCard(
                    title = sub.name,
                    subtitle = listOf(yearName, semName, sub.subjectCode).filter { it.isNotBlank() }.joinToString(" • "),
                    onEdit = { onEditSubject(sub) },
                    onDelete = { onDeleteSubject(sub) }
                )
            }
        }

        // Universities & Programmes (clean management below)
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
    years: List<AcademicYear>,
    onUploadNewNotes: () -> Unit,
    onUploadNewPyq: () -> Unit,
    onEditMeta: (StudyMaterial) -> Unit,
    onReplacePdf: (StudyMaterial) -> Unit,
    onPreviewPdf: (StudyMaterial) -> Unit,
    onDeletePdf: (StudyMaterial) -> Unit
) {
    var filterMode by remember { mutableStateOf("ALL") }
    val filteredMaterials = remember(materials, filterMode) {
        when (filterMode) {
            "PYQ" -> materials.filter { it.isPyq || it.isFreeAccess }
            "NOTES" -> materials.filter { !it.isPyq && !it.isFreeAccess }
            else -> materials
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vault_upload_btns") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onUploadNewPyq,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("admin_vault_upload_pyq_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload FREE Previous Year Paper (PYQ)", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onUploadNewNotes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("admin_vault_upload_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Paid Study Notes PDF")
                }
            }
        }

        item(key = "vault_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filterMode == "ALL",
                    onClick = { filterMode = "ALL" },
                    label = { Text("All (${materials.size})") }
                )
                FilterChip(
                    selected = filterMode == "PYQ",
                    onClick = { filterMode = "PYQ" },
                    label = { Text("Free PYQs (${materials.count { it.isPyq || it.isFreeAccess }})") }
                )
                FilterChip(
                    selected = filterMode == "NOTES",
                    onClick = { filterMode = "NOTES" },
                    label = { Text("Paid Notes (${materials.count { !it.isPyq && !it.isFreeAccess }})") }
                )
            }
        }

        item(key = "vault_header") {
            SectionHeader("Upload History & Pricing", subtitle = "${filteredMaterials.size} PDF(s) shown")
        }

        if (filteredMaterials.isEmpty()) {
            item(key = "vault_empty") {
                EmptyAcademicState(
                    icon = Icons.Default.PictureAsPdf,
                    title = "No PDFs In This Section Yet",
                    description = "Upload a FREE Previous Year Question Paper (PYQ) or a Paid Study Notes PDF from your phone's file manager."
                )
            }
        } else {
            itemsIndexed(filteredMaterials, key = { idx, mat -> "mat_${idx}_${mat.id}" }) { _, mat ->
                val subName = subjects.firstOrNull { it.id == mat.subjectId }?.name
                    ?: if (mat.subjectId == "general_pyq") "General PYQ" else mat.subjectId
                val progCode = programmes.firstOrNull { it.id == mat.programmeId }?.shortCode.orEmpty()
                val yearName = years.firstOrNull { it.id == mat.academicYearId }?.name.orEmpty()
                val badgeLabel = buildString {
                    if (mat.isPyq) append("PYQ") else append("NOTES")
                    if (mat.examYear.isNotBlank()) append(" ${mat.examYear}")
                    append(" • ")
                    append(if (mat.isFreeAccess) "FREE" else "₹${mat.priceInr}")
                    if (!mat.published) append(" (HIDDEN)")
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (mat.isFreeAccess) SuccessGreen.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = badgeLabel,
                                containerColor = when {
                                    !mat.published -> WarningContainer
                                    mat.isFreeAccess -> SuccessContainer
                                    else -> GoldContainerLight
                                },
                                contentColor = when {
                                    !mat.published -> WarningAmber
                                    mat.isFreeAccess -> SuccessGreen
                                    else -> NavyDeep
                                }
                            )
                            Text("${mat.pageCount}p • ${formatFileSize(mat.fileSizeBytes)}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(mat.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOf(progCode, yearName, subName).filter { it.isNotBlank() }.joinToString(" • ") +
                                " • Uploaded ${formatTimestamp(mat.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onPreviewPdf(mat) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open")
                            }
                            OutlinedButton(onClick = { onEditMeta(mat) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit Info")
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
    var searchQuery by remember { mutableStateOf("") }
    var confirmingVerifyTxn by remember { mutableStateOf<PaymentTransaction?>(null) }
    var confirmingRejectTxn by remember { mutableStateOf<PaymentTransaction?>(null) }

    val usersByUid = remember(users) {
        users.associateBy { it.id.ifBlank { it.userId } }
    }

    // Revenue & Payment Analytics
    val successfulTxns = remember(transactions) { transactions.filter { it.isSuccessful } }
    val pendingTxns = remember(transactions) { transactions.filter { it.isPendingLike } }
    val failedTxns = remember(transactions) { transactions.filter { it.isFailedLike } }
    val totalRevenueInr = remember(successfulTxns) { successfulTxns.sumOf { it.amountInr } }

    val filteredTxns = remember(transactions, selectedFilter, searchQuery, usersByUid) {
        val statusFiltered = when (selectedFilter) {
            "UTR_SUBMITTED" -> transactions.filter { it.status == "VERIFICATION_SUBMITTED" }
            "PENDING" -> transactions.filter { it.status == "PENDING" }
            "SUCCESS" -> transactions.filter { it.isSuccessful }
            "FAILED" -> transactions.filter { it.isFailedLike }
            else -> transactions
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) statusFiltered
        else statusFiltered.filter { txn ->
            val name = usersByUid[txn.userId]?.fullName.orEmpty().lowercase()
            name.contains(q) ||
                txn.userEmail.lowercase().contains(q) ||
                txn.materialTitle.lowercase().contains(q) ||
                txn.id.lowercase().contains(q) ||
                txn.gatewayReference.lowercase().contains(q) ||
                txn.cfPaymentId.lowercase().contains(q) ||
                txn.cashfreeOrderId.lowercase().contains(q)
        }
    }

    confirmingVerifyTxn?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingVerifyTxn = null },
            title = { Text("Confirm Payment Verification") },
            text = {
                Text(
                    "Verify ₹${target.amountInr} payment for '${target.materialTitle}' (${target.userEmail})? This will unlock ONLY this PDF for the student."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onVerifyAndUnlock(target)
                        confirmingVerifyTxn = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                ) { Text("Verify & Unlock") }
            },
            dismissButton = { TextButton(onClick = { confirmingVerifyTxn = null }) { Text("Cancel") } }
        )
    }

    confirmingRejectTxn?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingRejectTxn = null },
            title = { Text("Mark Transaction Failed?") },
            text = {
                Text("Reject transaction ${target.id} for ${target.userEmail}? No PDF will be unlocked.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReject(target)
                        confirmingRejectTxn = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson, contentColor = PureWhite)
                ) { Text("Mark Failed") }
            },
            dismissButton = { TextButton(onClick = { confirmingRejectTxn = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Revenue & Transaction Analytics Summary
        item(key = "payments_analytics_row1") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Total Revenue", "₹$totalRevenueInr", Modifier.weight(1f))
                AdminMetricCard("Successful", "${successfulTxns.size}", Modifier.weight(1f))
            }
        }
        item(key = "payments_analytics_row2") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminMetricCard("Pending", "${pendingTxns.size}", Modifier.weight(1f))
                AdminMetricCard("Failed / Expired", "${failedTxns.size}", Modifier.weight(1f))
            }
        }

        item(key = "payments_cashfree_card") {
            val effectiveWorkerUrl = gatewayConfig.effectivePaymentWorkerUrl
            val isCashfreeReady = effectiveWorkerUrl.startsWith("https://")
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
                        Text("Cashfree Payment Gateway", style = MaterialTheme.typography.titleMedium, color = PureWhite)
                        StatusPill(
                            text = if (isCashfreeReady) "CASHFREE ${gatewayConfig.effectiveCashfreeEnvironment}" else "SETUP NEEDED",
                            containerColor = if (isCashfreeReady) SuccessContainer else GoldContainerLight,
                            contentColor = if (isCashfreeReady) SuccessGreen else NavyDeep
                        )
                    }
                    Text(
                        text = "Cashfree Worker: $effectiveWorkerUrl",
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldLight
                    )
                    Text(
                        text = "FCM Push Functions: ${gatewayConfig.cloudFunctionsBaseUrl.ifBlank { "Not configured yet (optional for FCM broadcasts)" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.9f)
                    )
                    Button(
                        onClick = onConfigureGateway,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("admin_edit_cashfree_config_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Configure Cashfree PG Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item(key = "payments_header") {
            SectionHeader("Complete Payment History", subtitle = "${filteredTxns.size} shown • ${transactions.size} total")
        }

        item(key = "payments_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search student, PDF, TXN ID, or UTR…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("admin_payments_search_input")
            )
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
                    "SUCCESS" to "Successful (${successfulTxns.size})",
                    "UTR_SUBMITTED" to "UTR Submitted (${transactions.count { it.status == "VERIFICATION_SUBMITTED" }})",
                    "PENDING" to "Pending (${transactions.count { it.status == "PENDING" }})",
                    "FAILED" to "Failed/Expired (${failedTxns.size})"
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
                    description = "Student Cashfree PG orders and UPI/UTR payment records will appear here in real time."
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

                        // Clear Student Identity Block
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Student: $studentName", style = MaterialTheme.typography.labelLarge, color = NavyDeep, fontWeight = FontWeight.SemiBold)
                                Text("Email: ${txn.userEmail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("UID: ${txn.userId.take(16)}…", style = MaterialTheme.typography.labelSmall, color = SlateTextSecondary)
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

                        // Highlighted Payment Reference / Gateway ID / UTR Box
                        val displayRef = txn.cfPaymentId.ifBlank { txn.gatewayReference }
                        if (displayRef.isNotBlank()) {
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
                                        Text(
                                            text = if (txn.cfPaymentId.isNotBlank()) "Cashfree Payment ID" else "UPI UTR / Reference Number",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GoldDark
                                        )
                                        Text(
                                            text = displayRef,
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
                                            clipboard.setText(AnnotatedString(displayRef))
                                            copiedUtrId = txn.id
                                        }
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Payment Ref", tint = NavyDeep)
                                    }
                                }
                            }
                        }

                        Text("Transaction ID: ${txn.id}", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                        if (txn.cashfreeOrderId.isNotBlank()) {
                            Text("Cashfree Order ID: ${txn.cashfreeOrderId}", style = MaterialTheme.typography.labelSmall, color = RoyalBluePrimary)
                        }
                        Text(
                            "${txn.gatewayProvider} • ${formatTimestamp(txn.verifiedAt ?: txn.updatedAt ?: txn.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (txn.status == "PENDING" || txn.status == "VERIFICATION_SUBMITTED") {
                            HorizontalDivider()
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { confirmingVerifyTxn = txn },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("admin_verify_txn_${txn.id}"),
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Verify & Unlock")
                                }
                                OutlinedButton(
                                    onClick = { confirmingRejectTxn = txn },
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
    onForceLogoutUser: (UserProfile) -> Unit,
    onToggleSuspend: (UserProfile) -> Unit,
    onGrantAdmin: (UserProfile) -> Unit,
    onRevokeAdmin: (AdminRecord) -> Unit
) {
    val adminUids = remember(admins) { admins.map { it.id }.toSet() }
    var confirmingForceLogoutUser by remember { mutableStateOf<UserProfile?>(null) }

    confirmingForceLogoutUser?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingForceLogoutUser = null },
            title = { Text("Force Logout Active Session?") },
            text = {
                Text(
                    "Immediately sign out ${target.fullName.ifBlank { target.email }} (${target.effectiveActiveDeviceName.ifBlank { "current device" }})? Their profile, payment history, and purchased PDFs will remain completely intact, and they can sign back in with Google anytime."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onForceLogoutUser(target)
                        confirmingForceLogoutUser = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorCrimson, contentColor = PureWhite),
                    modifier = Modifier.testTag("confirm_force_logout_button")
                ) { Text("Force Logout") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingForceLogoutUser = null }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Registered Users & Active Session Management
        item(key = "header_users") {
            SectionHeader(
                title = "Registered Users & Sessions (${users.size})",
                subtitle = "Single Active Session enforced for students • Super Admins exempt"
            )
        }
        if (users.isEmpty()) {
            item(key = "empty_users") {
                Text("No registered users yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            itemsIndexed(users, key = { idx, user -> "user_${idx}_${user.id.ifBlank { user.userId }}" }) { _, user ->
                val uid = user.id.ifBlank { user.userId }
                val hasAdminDoc = adminUids.contains(uid)
                val isAdminUser = user.role == "super_admin" || hasAdminDoc
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = when {
                                    isAdminUser -> "MULTI-DEVICE ADMIN"
                                    user.hasActiveSession -> "ACTIVE SESSION"
                                    else -> "SIGNED OUT"
                                },
                                containerColor = when {
                                    isAdminUser -> GoldContainerLight
                                    user.hasActiveSession -> SuccessContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = when {
                                    isAdminUser -> NavyDeep
                                    user.hasActiveSession -> SuccessGreen
                                    else -> SlateTextSecondary
                                }
                            )
                            Text(
                                text = if (user.hasActiveSession) {
                                    user.effectiveActiveDeviceName.ifBlank { "Android Device" }
                                } else {
                                    "Last: ${user.effectiveActiveDeviceName.ifBlank { "Not recorded" }}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (user.hasActiveSession) {
                                "Session started: ${formatTimestamp(user.sessionStartedAt ?: user.lastLoginAt)}"
                            } else {
                                "Last login: ${formatTimestamp(user.lastLoginAt)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateTextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { confirmingForceLogoutUser = user },
                                enabled = !isAdminUser,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_force_logout_$uid")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isAdminUser) "Admin Exempt" else "Force Logout")
                            }
                            OutlinedButton(
                                onClick = { onToggleSuspend(user) },
                                enabled = !isAdminUser,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (user.accountStatus == "suspended") "Reactivate" else "Suspend",
                                    color = if (isAdminUser) SlateTextSecondary else if (user.accountStatus == "suspended") SuccessGreen else ErrorCrimson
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

        // Legacy Device Reset History (Read-Only Archive — preserved with zero deletions)
        item(key = "header_legacy_resets") {
            SectionHeader(
                title = "Legacy Device Reset History (${resetRequests.size})",
                subtitle = "Read-only historical archive from the previous device-binding system"
            )
        }
        if (resetRequests.isEmpty()) {
            item(key = "empty_legacy_resets") {
                Text(
                    "No archived device reset records.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            itemsIndexed(resetRequests.take(25), key = { idx, req -> "legacy_reset_${idx}_${req.id}" }) { _, req ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, tint = SlateTextSecondary, modifier = Modifier.size(16.dp))
                                Text(req.userEmail, style = MaterialTheme.typography.titleSmall)
                            }
                            StatusPill(
                                text = req.status.ifBlank { "ARCHIVED" },
                                containerColor = when (req.status) {
                                    "APPROVED" -> SuccessContainer
                                    "REJECTED" -> ErrorContainerLight
                                    else -> WarningContainer
                                },
                                contentColor = when (req.status) {
                                    "APPROVED" -> SuccessGreen
                                    "REJECTED" -> ErrorCrimson
                                    else -> WarningAmber
                                }
                            )
                        }
                        Text("Requested Device: ${req.requestedDeviceName}", style = MaterialTheme.typography.bodySmall)
                        Text("Reason: ${req.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Archived: ${formatTimestamp(req.updatedAt ?: req.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateTextSecondary
                        )
                    }
                }
            }
        }

        // Immutable Security & Audit Logs
        item(key = "header_logs") { SectionHeader("Session & Security Audit Logs", subtitle = "Immutable backend audit trail") }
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
