package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.BuildConfig
import com.example.R
import com.example.data.AuthManager
import com.example.data.CommunicationRepository
import com.example.data.DeviceIdentity
import com.example.data.DeviceSecurityManager
import com.example.data.EduSangamRepository
import com.example.data.FreeLibraryRepository
import com.example.data.NotificationChannelHelper
import com.example.data.OnboardingStateStore
import com.example.data.PdfAnnotationRepository
import com.example.data.SessionPreferencesStore
import com.example.model.AccessLevel
import com.example.model.EduSangamConstants
import com.example.model.FreeLibraryAccessPolicy
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.payment.CashfreePaymentBridge
import com.example.payment.CashfreeSdkEvent
import com.example.ui.components.AppUpdateDialogHost
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.LoadingScreenBox
import com.example.ui.navigation.Routes
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.BlueCanvasWhite
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.update.AppUpdateRepository
import com.example.viewmodel.AdminViewModel
import com.example.viewmodel.AppUpdateViewModel
import com.example.viewmodel.CatalogViewModel
import com.example.viewmodel.CommunicationViewModel
import com.example.viewmodel.FreeLibraryViewModel
import com.example.viewmodel.PdfAnnotationViewModel
import com.example.viewmodel.SessionStatus
import com.example.viewmodel.SessionViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

private enum class UnauthView {
    LOGIN,
    REGISTRATION,
    FORGOT_PASSWORD,
    SUPER_ADMIN_LOGIN,
    GUEST_APP
}

data class PendingNotificationDestination(
    val destinationType: String,
    val destinationId: String
)

@Composable
fun EduSangamApp(
    auth: FirebaseAuth? = null,
    pendingNotificationDestination: PendingNotificationDestination? = null,
    onConsumeNotificationDestination: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceIdentity = remember(context) { DeviceSecurityManager.resolveDeviceIdentity(context) }
    val resolvedAuth = remember(auth, context) {
        auth ?: runCatching {
            if (AuthManager.ensureFirebaseInitialized(context)) Firebase.auth else null
        }.getOrNull()
    }

    val onboardingStore = remember(context) { OnboardingStateStore(context) }
    var splashDone by remember { mutableStateOf(false) }
    var showOnboardingOverlay by remember(onboardingStore) {
        mutableStateOf(onboardingStore.shouldShowOnboarding())
    }
    var unauthView by remember { mutableStateOf(UnauthView.LOGIN) }
    var currentUser by remember(resolvedAuth) { mutableStateOf(resolvedAuth?.currentUser) }
    var sessionNoticeMessage by remember { mutableStateOf<String?>(null) }
    var suppressAutoSignIn by remember { mutableStateOf(false) }
    var interactiveSignInNonce by remember { mutableIntStateOf(0) }

    DisposableEffect(resolvedAuth) {
        val authInstance = resolvedAuth ?: return@DisposableEffect onDispose {}
        val listener = FirebaseAuth.AuthStateListener { a ->
            currentUser = a.currentUser
        }
        authInstance.addAuthStateListener(listener)
        onDispose { authInstance.removeAuthStateListener(listener) }
    }

    val appUpdateViewModel: AppUpdateViewModel = viewModel(
        key = "edusangam_app_updater",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AppUpdateViewModel(AppUpdateRepository(app.applicationContext))
            }
        }
    )

    // Attempt silent Google auto-sign-in once during Splash (never after a forced/manual sign-out
    // and never while fresh-install pre-login onboarding is pending so new/reinstalled users always
    // see onboarding before login).
    LaunchedEffect(resolvedAuth, showOnboardingOverlay) {
        if (resolvedAuth != null && !suppressAutoSignIn && !showOnboardingOverlay && resolvedAuth.currentUser == null) {
            AuthManager.attemptAutoSignIn(
                context = context,
                onAuthSuccess = { currentUser = resolvedAuth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val appUpdateUiState by appUpdateViewModel.uiState.collectAsStateWithLifecycle()

    // Check GitHub Releases immediately on startup so blocking update gate activates right after splash
    LaunchedEffect(Unit) {
        appUpdateViewModel.checkOnStartupOnce()
    }

    // Re-check when returning to foreground (e.g., if opened offline earlier or a new release was published)
    DisposableEffect(lifecycleOwner, splashDone) {
        if (!splashDone) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appUpdateViewModel.checkOnResumeIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!splashDone) {
        SplashScreen(onFinished = { splashDone = true })
        return
    }

    // Hard lock: do not allow opening the app until the user completes the mandatory update from the popup
    if (appUpdateUiState.isBlockingAppAccess) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RoyalBlueBannerBrush)
                .testTag("mandatory_update_blocker")
        )
        AppUpdateDialogHost(updateViewModel = appUpdateViewModel)
        return
    }

    // Persistent, installation- & version-based 4-slide full-screen onboarding:
    // - Shows before Login on first install or reinstall.
    // - Shows once on future app updates that bump OnboardingConfig.CURRENT_ONBOARDING_VERSION
    //   without logging out existing users or affecting purchases/sessions.
    if (showOnboardingOverlay) {
        val onboardingMode = if (currentUser == null) {
            OnboardingMode.PRE_LOGIN
        } else {
            OnboardingMode.VERSION_UPDATE
        }
        val completeOnboarding: () -> Unit = {
            onboardingStore.markOnboardingCompleted(appVersionCode = BuildConfig.VERSION_CODE)
            showOnboardingOverlay = false
        }
        OnboardingStoryScreen(
            mode = onboardingMode,
            onFinish = completeOnboarding,
            onSkip = completeOnboarding
        )
        AppUpdateDialogHost(updateViewModel = appUpdateViewModel)
        return
    }

    val triggerManualUpdateCheck: () -> Unit = {
        appUpdateViewModel.checkForUpdates(isManualCheck = true)
    }

    val onInteractiveAuthSuccess: () -> Unit = {
        sessionNoticeMessage = null
        suppressAutoSignIn = false
        interactiveSignInNonce += 1
        currentUser = resolvedAuth?.currentUser
    }

    val user = currentUser
    if (user == null) {
        // Unauthenticated flow — ZERO Firestore listeners instantiated here!
        when (unauthView) {
            UnauthView.LOGIN -> LoginScreen(
                authErrorMessage = sessionNoticeMessage,
                onAuthSuccess = onInteractiveAuthSuccess,
                onContinueAsGuest = { unauthView = UnauthView.GUEST_APP },
                onNavigateToRegistration = { unauthView = UnauthView.REGISTRATION },
                onNavigateToForgotPassword = { unauthView = UnauthView.FORGOT_PASSWORD },
                onNavigateToSuperAdminLogin = { unauthView = UnauthView.SUPER_ADMIN_LOGIN }
            )

            UnauthView.REGISTRATION -> RegistrationScreen(
                isAlreadySignedInWithGoogle = false,
                deviceDisplayName = deviceIdentity.deviceDisplayName,
                onGoogleSignUpSuccess = onInteractiveAuthSuccess,
                onBack = { unauthView = UnauthView.LOGIN }
            )

            UnauthView.FORGOT_PASSWORD -> ForgotPasswordScreen(
                onBack = { unauthView = UnauthView.LOGIN }
            )

            UnauthView.SUPER_ADMIN_LOGIN -> SuperAdminLoginScreen(
                isSignedIn = false,
                isSuperAdmin = false,
                currentEmail = null,
                onAuthSuccess = onInteractiveAuthSuccess,
                onOpenAdminDashboard = {},
                onSignOut = {},
                onBack = { unauthView = UnauthView.LOGIN }
            )

            UnauthView.GUEST_APP -> GuestExplorerShell(
                deviceIdentity = deviceIdentity,
                onCheckForUpdates = triggerManualUpdateCheck,
                onRequestSignIn = { unauthView = UnauthView.LOGIN }
            )
        }
    } else {
        // Authenticated session keyed by UID + interactive sign-in nonce so switching accounts or fresh logins cleanly initialize SessionViewModel
        key(user.uid, interactiveSignInNonce) {
            AuthenticatedEduSangamShell(
                userId = user.uid,
                userEmail = user.email,
                emailVerified = user.isEmailVerified,
                deviceIdentity = deviceIdentity,
                isInteractiveFreshSignIn = interactiveSignInNonce > 0,
                signInNonce = interactiveSignInNonce,
                pendingNotificationDestination = pendingNotificationDestination,
                onConsumeNotificationDestination = onConsumeNotificationDestination,
                onCheckForUpdates = triggerManualUpdateCheck,
                onSignedOut = { notice ->
                    sessionNoticeMessage = notice
                    suppressAutoSignIn = true
                    interactiveSignInNonce = 0
                    currentUser = null
                    unauthView = UnauthView.LOGIN
                }
            )
        }
    }

    // Automatic & manual in-app update dialog overlay
    AppUpdateDialogHost(updateViewModel = appUpdateViewModel)
}

/**
 * Guest Mode Shell: Lets prospective students explore University of Allahabad, BA/B.Sc. overview,
 * Coming Soon universities/programmes, About, and Support with ZERO unauthenticated Firestore queries.
 */
@Composable
private fun GuestExplorerShell(
    deviceIdentity: DeviceIdentity,
    onCheckForUpdates: () -> Unit,
    onRequestSignIn: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val destinations = remember {
        listOf(
            TopLevelDestination(Routes.HOME, "Home", Icons.Default.Home, "nav_home"),
            TopLevelDestination(Routes.UNIVERSITY_UOA, "Explore", Icons.Default.AccountBalance, "nav_explore"),
            TopLevelDestination(Routes.MY_LIBRARY, "Library", Icons.Default.LibraryBooks, "nav_library"),
            TopLevelDestination(Routes.MY_PROFILE, "Profile", Icons.Default.Person, "nav_profile")
        )
    }

    val showGuestChromeNav = currentRoute != Routes.APP_GUIDE && currentRoute != Routes.AU_RESULTS

    AdaptiveShellScaffold(
        destinations = if (showGuestChromeNav) destinations else emptyList(),
        currentRoute = currentRoute,
        onNavigateTab = { route ->
            if (route == Routes.HOME) {
                val popped = navController.popBackStack(Routes.HOME, inclusive = false)
                if (!popped) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            } else {
                navController.navigate(route) {
                    popUpTo(Routes.HOME) {
                        saveState = false
                        inclusive = false
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            }
        }
    ) { contentPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
        ) {
            composable(Routes.HOME) {
                HomeDashboardScreen(
                    accessLevel = AccessLevel.GUEST,
                    userName = null,
                    purchases = emptyList(),
                    materialsCount = 0,
                    pyqCount = 0,
                    onOpenUniversityOfAllahabad = { navController.navigate(Routes.UNIVERSITY_UOA) },
                    onOpenBaProgramme = { navController.navigate(Routes.PROGRAMME_BA) },
                    onOpenBscProgramme = { navController.navigate(Routes.PROGRAMME_BSC) },
                    onOpenFreePyqs = { navController.navigate(Routes.FREE_PYQS) },
                    onOpenBaFreeLibrary = onRequestSignIn,
                    onOpenBaSyllabus = { navController.navigate(Routes.BA_SYLLABUS) },
                    onOpenImportantUpdates = { navController.navigate(Routes.IMPORTANT_UPDATES) },
                    onOpenRevisionSeries = { navController.navigate(Routes.REVISION_SERIES) },
                    onOpenMyPurchases = onRequestSignIn,
                    onOpenAuResults = { navController.navigate(Routes.AU_RESULTS) },
                    onOpenAppGuide = { navController.navigate(Routes.APP_GUIDE) },
                    onOpenMyLibrary = { navController.navigate(Routes.MY_LIBRARY) },
                    onOpenComingSoon = { navController.navigate(Routes.COMING_SOON) },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenSupport = { navController.navigate(Routes.CONTACT_SUPPORT) },
                    onOpenSignIn = onRequestSignIn,
                    onOpenSuperAdmin = onRequestSignIn
                )
            }
            composable(Routes.UNIVERSITY_UOA) {
                UniversityOfAllahabadScreen(
                    programmes = emptyList(),
                    onOpenProgramme = { prog ->
                        if (prog.shortCode.equals("BA", true)) navController.navigate(Routes.PROGRAMME_BA)
                        else navController.navigate(Routes.PROGRAMME_BSC)
                    },
                    onOpenBaDefault = { navController.navigate(Routes.PROGRAMME_BA) },
                    onOpenBscDefault = { navController.navigate(Routes.PROGRAMME_BSC) },
                    onOpenComingSoon = { navController.navigate(Routes.COMING_SOON) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.PROGRAMME_BA) {
                ProgrammeOverviewScreen(
                    programmeId = EduSangamConstants.PROG_BA_ID,
                    programmeTitle = "Bachelor of Arts (BA)",
                    programmeCode = "BA",
                    years = emptyList(),
                    accessLevel = AccessLevel.GUEST,
                    onSelectYear = {},
                    onViewAllYears = {},
                    onSignIn = onRequestSignIn,
                    onOpenAdmin = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.PROGRAMME_BSC) {
                ProgrammeOverviewScreen(
                    programmeId = EduSangamConstants.PROG_BSC_ID,
                    programmeTitle = "Bachelor of Science (B.Sc.)",
                    programmeCode = "B.Sc.",
                    years = emptyList(),
                    accessLevel = AccessLevel.GUEST,
                    onSelectYear = {},
                    onViewAllYears = {},
                    onSignIn = onRequestSignIn,
                    onOpenAdmin = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.FREE_PYQS) {
                FreePyqHubScreen(
                    accessLevel = AccessLevel.GUEST,
                    programmes = emptyList(),
                    years = emptyList(),
                    subjects = emptyList(),
                    materials = emptyList(),
                    onReadFreePdf = {},
                    onSignIn = onRequestSignIn,
                    onOpenAdminUploadPyq = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.MY_LIBRARY) {
                MyLibraryScreen(
                    accessLevel = AccessLevel.GUEST,
                    purchases = emptyList(),
                    onReadPdf = {},
                    onBrowseCatalog = { navController.navigate(Routes.UNIVERSITY_UOA) },
                    onSignIn = onRequestSignIn
                )
            }
            composable(Routes.MY_PROFILE) {
                MyProfileScreen(
                    accessLevel = AccessLevel.GUEST,
                    profile = null,
                    currentDeviceName = deviceIdentity.deviceDisplayName,
                    isUpdating = false,
                    feedbackMessage = null,
                    onUpdateProfile = { _, _, _ -> },
                    onOpenPurchases = onRequestSignIn,
                    onOpenPaymentHistory = onRequestSignIn,
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenSupport = { navController.navigate(Routes.CONTACT_SUPPORT) },
                    onOpenSuperAdmin = onRequestSignIn,
                    onCheckForUpdates = onCheckForUpdates,
                    onSignIn = onRequestSignIn,
                    onSignOut = onRequestSignIn
                )
            }
            composable(Routes.COMING_SOON) {
                ComingSoonScreen(universities = emptyList(), programmes = emptyList(), onBack = { navController.popBackStack() })
            }
            composable(Routes.ABOUT) {
                AboutEduSangamScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.CONTACT_SUPPORT) {
                ContactSupportScreen(
                    isSignedIn = false,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.APP_GUIDE) {
                OnboardingStoryScreen(
                    mode = OnboardingMode.HOME_GUIDE,
                    onFinish = { navController.popBackStack() },
                    onSkip = { navController.popBackStack() }
                )
            }
            composable(Routes.AU_RESULTS) {
                AllahabadUniversityResultsScreen(
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.BA_SYLLABUS) {
                BaSyllabusScreen(
                    accessLevel = AccessLevel.GUEST,
                    years = emptyList(),
                    semesters = emptyList(),
                    subjects = emptyList(),
                    materials = emptyList(),
                    ownedMaterialIds = emptySet(),
                    onReadFreePdf = {},
                    onOpenPaidMaterial = {},
                    onSignIn = onRequestSignIn,
                    onOpenAdminUploadSyllabus = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.IMPORTANT_UPDATES) {
                ImportantUpdatesScreen(
                    accessLevel = AccessLevel.GUEST,
                    notificationsState = UiState.Success(emptyList()),
                    unreadCount = 0,
                    onMarkRead = {},
                    onMarkAllRead = {},
                    onOpenDestination = { _, _ -> },
                    onOpenAuResults = { navController.navigate(Routes.AU_RESULTS) },
                    onOpenAdminPublishUpdates = onRequestSignIn,
                    onSignIn = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.REVISION_SERIES) {
                RevisionSeriesScreen(
                    accessLevel = AccessLevel.GUEST,
                    years = emptyList(),
                    subjects = emptyList(),
                    materials = emptyList(),
                    ownedMaterialIds = emptySet(),
                    onReadPdf = {},
                    onOpenMaterialDetails = {},
                    onBrowseAllBaResources = { navController.navigate(Routes.PROGRAMME_BA) },
                    onSignIn = onRequestSignIn,
                    onOpenAdminUpload = onRequestSignIn,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

/**
 * Authenticated Shell: Enforces backward-compatible Single Active Session validation
 * (with automatic old-device sign-out for students and multi-device exemption for Super Admins)
 * before composing any catalog, checkout, reader, or Super Admin screens.
 */
@Composable
private fun AuthenticatedEduSangamShell(
    userId: String,
    userEmail: String?,
    emailVerified: Boolean,
    deviceIdentity: DeviceIdentity,
    isInteractiveFreshSignIn: Boolean,
    signInNonce: Int,
    pendingNotificationDestination: PendingNotificationDestination?,
    onConsumeNotificationDestination: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onSignedOut: (noticeMessage: String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val sessionViewModel: SessionViewModel = viewModel(
        key = "session_${userId}_$signInNonce",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SessionViewModel(
                    repository = EduSangamRepository(db, databaseId = databaseId),
                    sessionPreferencesStore = SessionPreferencesStore(app.applicationContext),
                    currentUserId = userId,
                    currentEmail = userEmail,
                    emailVerified = emailVerified,
                    deviceIdentity = deviceIdentity,
                    isInteractiveFreshSignIn = isInteractiveFreshSignIn
                )
            }
        }
    )

    val sessionUi by sessionViewModel.uiState.collectAsStateWithLifecycle()

    val performSignOut: (String?) -> Unit = { notice ->
        scope.launch {
            sessionViewModel.clearLocalSessionForSignOut()
            AuthManager.signOut(context, scope) {
                onSignedOut(notice)
            }
        }
    }

    when (val status = sessionUi.status) {
        is SessionStatus.Checking -> {
            LoadingScreenBox("Verifying your active session…")
        }

        is SessionStatus.NeedsRegistration -> {
            RegistrationScreen(
                isAlreadySignedInWithGoogle = true,
                email = status.email,
                suggestedName = status.suggestedName,
                deviceDisplayName = deviceIdentity.deviceDisplayName,
                isSubmitting = sessionUi.isSubmitting,
                feedbackMessage = sessionUi.feedbackMessage,
                onCompleteRegistration = { name, phone, prog ->
                    sessionViewModel.completeRegistration(name, phone, prog)
                },
                onBack = { performSignOut(null) }
            )
        }

        is SessionStatus.ForceSignedOut -> {
            LoadingScreenBox("Signing out this device…")
            LaunchedEffect(status.reason) {
                sessionViewModel.clearLocalSessionForSignOut()
                AuthManager.signOut(context, scope) {
                    onSignedOut(status.reason)
                }
            }
        }

        is SessionStatus.Suspended -> {
            Box(Modifier.fillMaxSize().padding(20.dp)) {
                EmptyAcademicState(
                    title = "Account Suspended",
                    description = "Your EDUSANGAM account (${status.profile.email}) has been suspended by the administrator. Please contact support for assistance.",
                    actionLabel = "Sign Out",
                    onAction = { performSignOut(null) }
                )
            }
        }

        is SessionStatus.Error -> {
            Box(Modifier.fillMaxSize().padding(20.dp)) {
                EmptyAcademicState(
                    title = "Session Verification Error",
                    description = status.message,
                    actionLabel = "Retry",
                    onAction = { sessionViewModel.verifySession() }
                )
            }
        }

        is SessionStatus.Active -> {
            VerifiedMainAppNavigation(
                userId = userId,
                profile = status.profile,
                accessLevel = status.accessLevel,
                deviceIdentity = deviceIdentity,
                sessionViewModel = sessionViewModel,
                pendingNotificationDestination = pendingNotificationDestination,
                onConsumeNotificationDestination = onConsumeNotificationDestination,
                onCheckForUpdates = onCheckForUpdates,
                onSignOut = { performSignOut(null) }
            )
        }
    }
}

@Composable
private fun VerifiedMainAppNavigation(
    userId: String,
    profile: UserProfile,
    accessLevel: AccessLevel,
    deviceIdentity: DeviceIdentity,
    sessionViewModel: SessionViewModel,
    pendingNotificationDestination: PendingNotificationDestination?,
    onConsumeNotificationDestination: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val isSuperAdmin = accessLevel == AccessLevel.SUPER_ADMIN

    val catalogViewModel: CatalogViewModel = viewModel(
        key = "catalog_${userId}_$isSuperAdmin",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CatalogViewModel(EduSangamRepository(db, databaseId = databaseId), userId, isSuperAdmin, CommunicationRepository(db))
            }
        }
    )

    val commViewModel: CommunicationViewModel = viewModel(
        key = "comm_${userId}_$isSuperAdmin",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                CommunicationViewModel(CommunicationRepository(db), userId, isSuperAdmin)
            }
        }
    )

    val pdfAnnotationViewModel: PdfAnnotationViewModel = viewModel(
        key = "pdf_annotations_$userId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                PdfAnnotationViewModel(PdfAnnotationRepository(db), userId)
            }
        }
    )

    val isBaFreeLibraryEligible = remember(profile.programmePref, profile.accountStatus, accessLevel) {
        FreeLibraryAccessPolicy.isEligibleForFreeLibrary(profile, accessLevel)
    }

    val freeLibraryViewModel: FreeLibraryViewModel = viewModel(
        key = "free_library_${userId}_${isSuperAdmin}_$isBaFreeLibraryEligible",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FreeLibraryViewModel(
                    repository = FreeLibraryRepository(db = db, databaseId = databaseId),
                    forAdmin = isSuperAdmin,
                    canReadFreeLibrary = isSuperAdmin || isBaFreeLibraryEligible
                )
            }
        }
    )

    val adminViewModel: AdminViewModel? = if (isSuperAdmin) {
        viewModel(
            key = "admin_$userId",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    AdminViewModel(EduSangamRepository(db, databaseId = databaseId))
                }
            }
        )
    } else null

    // Android 13+ runtime notification permission + FCM token sync (in-app notifications still work if denied!)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(userId) {
        NotificationChannelHelper.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationChannelHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        runCatching {
            NotificationChannelHelper.syncCurrentFcmToken(context, userId, deviceIdentity)
        }
    }

    val universitiesState by catalogViewModel.universities.collectAsStateWithLifecycle()
    val programmesState by catalogViewModel.programmes.collectAsStateWithLifecycle()
    val yearsState by catalogViewModel.academicYears.collectAsStateWithLifecycle()
    val semestersState by catalogViewModel.semesters.collectAsStateWithLifecycle()
    val subjectsState by catalogViewModel.subjects.collectAsStateWithLifecycle()
    val materialsState by catalogViewModel.studyMaterials.collectAsStateWithLifecycle()
    val purchasesState by catalogViewModel.myPurchases.collectAsStateWithLifecycle()
    val transactionsState by catalogViewModel.myTransactions.collectAsStateWithLifecycle()
    val gatewayConfig by catalogViewModel.gatewayConfig.collectAsStateWithLifecycle()
    val supportConfig by catalogViewModel.supportConfig.collectAsStateWithLifecycle()
    val checkoutState by catalogViewModel.checkoutState.collectAsStateWithLifecycle()
    val readerState by catalogViewModel.readerState.collectAsStateWithLifecycle()
    val sessionUi by sessionViewModel.uiState.collectAsStateWithLifecycle()

    val unreadNotificationCount by commViewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val unreadChatForStudent by commViewModel.unreadChatForStudent.collectAsStateWithLifecycle()
    val adminPresence by commViewModel.adminPresence.collectAsStateWithLifecycle()
    val myNotificationsState by commViewModel.myNotifications.collectAsStateWithLifecycle()
    val ownChatMessagesState by commViewModel.ownChatMessages.collectAsStateWithLifecycle()
    val commFeedback by commViewModel.feedback.collectAsStateWithLifecycle()

    val freeLibSemestersState by freeLibraryViewModel.semesters.collectAsStateWithLifecycle()
    val freeLibSubjectsState by freeLibraryViewModel.subjects.collectAsStateWithLifecycle()
    val freeLibMaterialsState by freeLibraryViewModel.materials.collectAsStateWithLifecycle()
    val freeLibActionState by freeLibraryViewModel.actionState.collectAsStateWithLifecycle()
    val freeLibReaderState by freeLibraryViewModel.readerState.collectAsStateWithLifecycle()

    // Show newly arrived unread notifications in the Android notification bar immediately when app is open
    // (initial snapshot seeds seen IDs so old notifications are never re-alerted; notificationKey deduplicates with FCM)
    val seenNotificationIds = remember(userId) { mutableSetOf<String>() }
    var notificationsSeeded by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(myNotificationsState) {
        val list = (myNotificationsState as? UiState.Success)?.data ?: return@LaunchedEffect
        if (!notificationsSeeded) {
            list.forEach { n ->
                val key = n.notificationId.ifBlank { n.id }
                if (key.isNotBlank()) seenNotificationIds.add(key)
            }
            notificationsSeeded = true
            return@LaunchedEffect
        }
        val newlyArrived = list.filter { n ->
            val key = n.notificationId.ifBlank { n.id }
            !n.read && key.isNotBlank() && seenNotificationIds.add(key)
        }
        for (notif in newlyArrived.take(3)) {
            val key = notif.notificationId.ifBlank { notif.id }
            NotificationChannelHelper.showLocalNotification(
                context = context,
                title = notif.title,
                body = notif.message,
                destinationType = notif.destinationType,
                destinationId = notif.destinationId,
                notificationKey = key
            )
        }
    }

    // Collect official Cashfree Android SDK callbacks and verify strictly on the Cloudflare Worker backend
    LaunchedEffect(catalogViewModel) {
        CashfreePaymentBridge.events.collect { event ->
            when (event) {
                is CashfreeSdkEvent.PaymentVerify -> {
                    catalogViewModel.verifyCashfreePaymentOnBackend(event.orderId)
                }
                is CashfreeSdkEvent.PaymentFailure -> {
                    catalogViewModel.onCashfreeSdkFailure(event.orderId, event.message)
                }
            }
        }
    }

    var showInlineSupportEdit by remember { mutableStateOf(false) }

    if (showInlineSupportEdit && adminViewModel != null) {
        AdminSupportContactDialog(
            current = supportConfig,
            onDismiss = { showInlineSupportEdit = false },
            onSave = { email, whatsapp, phone, telegram, hours, note ->
                adminViewModel.saveSupportContactConfig(
                    supportEmail = email,
                    whatsappNumber = whatsapp,
                    phoneNumber = phone,
                    telegramLink = telegram,
                    supportHours = hours,
                    supportNote = note
                )
                showInlineSupportEdit = false
            }
        )
    }

    val universities = (universitiesState as? UiState.Success)?.data.orEmpty()
    val programmes = (programmesState as? UiState.Success)?.data.orEmpty()
    val years = (yearsState as? UiState.Success)?.data.orEmpty()
    val semesters = (semestersState as? UiState.Success)?.data.orEmpty()
    val subjects = (subjectsState as? UiState.Success)?.data.orEmpty()
    val materials = (materialsState as? UiState.Success)?.data.orEmpty()
    val purchases = (purchasesState as? UiState.Success)?.data.orEmpty()
    val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()
    val ownedMaterialIds = remember(purchases) { purchases.map { it.effectivePdfId }.toSet() }
    val freeLibSemesters = (freeLibSemestersState as? UiState.Success)?.data.orEmpty()
    val freeLibSubjects = (freeLibSubjectsState as? UiState.Success)?.data.orEmpty()
    val freeLibMaterials = (freeLibMaterialsState as? UiState.Success)?.data.orEmpty()
    val enabledFreeLibSubjectCount = remember(freeLibSubjects) { freeLibSubjects.count { it.enabled } }
    val enabledFreeLibMaterialCount = remember(freeLibMaterials) { freeLibMaterials.count { it.enabled } }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Handle push notification tap deep-linking once authenticated session is active
    LaunchedEffect(pendingNotificationDestination, isSuperAdmin) {
        val dest = pendingNotificationDestination ?: return@LaunchedEffect
        val type = dest.destinationType.uppercase()
        val id = dest.destinationId
        when (type) {
            "PDF" -> if (id.isNotBlank()) navController.navigate(Routes.pdfDetails(id))
            "COURSE" -> when (id.uppercase()) {
                "BA" -> navController.navigate(Routes.PROGRAMME_BA)
                "BSC" -> navController.navigate(Routes.PROGRAMME_BSC)
                "PYQ" -> navController.navigate(Routes.FREE_PYQS)
                else -> navController.navigate(Routes.UNIVERSITY_UOA)
            }
            "PAGE" -> when {
                id.startsWith("admin_chat:", ignoreCase = true) && isSuperAdmin -> {
                    val studentUid = id.substringAfter(":").trim()
                    if (studentUid.isNotBlank()) {
                        commViewModel.selectAdminChatStudent(studentUid)
                        navController.navigate(Routes.adminChatThread(studentUid))
                    }
                }
                id.equals("MY_PURCHASES", ignoreCase = true) -> navController.navigate(Routes.MY_PURCHASES)
                id.equals("LIVE_CHAT", ignoreCase = true) -> navController.navigate(Routes.LIVE_CHAT)
                id.equals("HOME", ignoreCase = true) -> navController.popBackStack(Routes.HOME, false)
                else -> navController.navigate(Routes.NOTIFICATIONS)
            }
            "ANNOUNCEMENT" -> navController.navigate(Routes.NOTIFICATIONS)
            else -> Unit
        }
        onConsumeNotificationDestination()
    }

    val destinations = remember(isSuperAdmin) {
        buildList {
            add(TopLevelDestination(Routes.HOME, "Home", Icons.Default.Home, "nav_home"))
            add(TopLevelDestination(Routes.UNIVERSITY_UOA, "Explore", Icons.Default.AccountBalance, "nav_explore"))
            add(TopLevelDestination(Routes.MY_LIBRARY, "Library", Icons.Default.LibraryBooks, "nav_library"))
            add(TopLevelDestination(Routes.MY_PROFILE, "Profile", Icons.Default.Person, "nav_profile"))
            if (isSuperAdmin) {
                add(TopLevelDestination(Routes.SUPER_ADMIN_DASHBOARD, "Admin", Icons.Default.AdminPanelSettings, "nav_admin"))
            }
        }
    }

    val showChromeNav = currentRoute != null &&
        !currentRoute.startsWith("pdf_reader/") &&
        !currentRoute.startsWith("free_library_pdf_reader/") &&
        currentRoute != Routes.LIVE_CHAT &&
        currentRoute != Routes.APP_GUIDE &&
        currentRoute != Routes.AU_RESULTS &&
        !currentRoute.startsWith("admin_chat_thread/")

    // Floating Live Chat Support button visible across Student screens
    val showStudentChatFab = currentRoute != null &&
        !currentRoute.startsWith("pdf_reader/") &&
        !currentRoute.startsWith("free_library_pdf_reader/") &&
        !currentRoute.startsWith("super_admin") &&
        !currentRoute.startsWith("admin_") &&
        currentRoute != Routes.LIVE_CHAT &&
        currentRoute != Routes.APP_GUIDE &&
        currentRoute != Routes.AU_RESULTS

    val openYearOrSingleTerm: (String, String) -> Unit = { progId, yearId ->
        val visibleTerms = semesters.filter { it.academicYearId == yearId && it.visible }
        if (visibleTerms.size == 1) {
            navController.navigate(Routes.subjects(progId, yearId, visibleTerms.first().id))
        } else {
            navController.navigate(Routes.semesters(progId, yearId))
        }
    }

    AdaptiveShellScaffold(
        destinations = if (showChromeNav) destinations else emptyList(),
        currentRoute = currentRoute,
        floatingActionButton = {
            if (showStudentChatFab) {
                FloatingActionButton(
                    onClick = { navController.navigate(Routes.LIVE_CHAT) },
                    containerColor = RoyalBluePrimary,
                    contentColor = PureWhite,
                    modifier = Modifier.testTag("student_live_chat_fab")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadChatForStudent > 0) {
                                Badge {
                                    Text(if (unreadChatForStudent > 99) "99+" else "$unreadChatForStudent")
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupportAgent,
                            contentDescription = "Open Live Chat Support"
                        )
                    }
                }
            }
        },
        onNavigateTab = { route ->
            if (route == Routes.HOME) {
                val popped = navController.popBackStack(Routes.HOME, inclusive = false)
                if (!popped) {
                    navController.navigate(Routes.HOME) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            } else {
                navController.navigate(route) {
                    popUpTo(Routes.HOME) {
                        saveState = false
                        inclusive = false
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            }
        }
    ) { contentPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
        ) {
            // 5. Home Dashboard
            composable(Routes.HOME) {
                HomeDashboardScreen(
                    accessLevel = accessLevel,
                    userName = profile.fullName,
                    purchases = purchases,
                    materialsCount = materials.size,
                    pyqCount = materials.count { it.isPyq || it.isFreeAccess },
                    unreadNotificationCount = unreadNotificationCount,
                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                    onOpenMyPurchases = { navController.navigate(Routes.MY_PURCHASES) },
                    onOpenUniversityOfAllahabad = { navController.navigate(Routes.UNIVERSITY_UOA) },
                    onOpenBaProgramme = { navController.navigate(Routes.PROGRAMME_BA) },
                    onOpenBscProgramme = { navController.navigate(Routes.PROGRAMME_BSC) },
                    onOpenFreePyqs = { navController.navigate(Routes.FREE_PYQS) },
                    showBaFreeLibrary = isBaFreeLibraryEligible,
                    freeLibrarySubjectCount = enabledFreeLibSubjectCount,
                    freeLibraryMaterialCount = enabledFreeLibMaterialCount,
                    onOpenBaFreeLibrary = { navController.navigate(Routes.FREE_STUDY_LIBRARY) },
                    onOpenBaSyllabus = { navController.navigate(Routes.BA_SYLLABUS) },
                    onOpenImportantUpdates = { navController.navigate(Routes.IMPORTANT_UPDATES) },
                    onOpenRevisionSeries = { navController.navigate(Routes.REVISION_SERIES) },
                    onOpenAuResults = { navController.navigate(Routes.AU_RESULTS) },
                    onOpenAppGuide = { navController.navigate(Routes.APP_GUIDE) },
                    onOpenMyLibrary = { navController.navigate(Routes.MY_LIBRARY) },
                    onOpenComingSoon = { navController.navigate(Routes.COMING_SOON) },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenSupport = { navController.navigate(Routes.CONTACT_SUPPORT) },
                    onOpenSignIn = {},
                    onOpenSuperAdmin = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) }
                )
            }

            // 6. University of Allahabad
            composable(Routes.UNIVERSITY_UOA) {
                UniversityOfAllahabadScreen(
                    programmes = programmes,
                    onOpenProgramme = { prog ->
                        when (prog.id) {
                            EduSangamConstants.PROG_BA_ID -> navController.navigate(Routes.PROGRAMME_BA)
                            EduSangamConstants.PROG_BSC_ID -> navController.navigate(Routes.PROGRAMME_BSC)
                            else -> navController.navigate(Routes.academicYears(prog.id))
                        }
                    },
                    onOpenBaDefault = { navController.navigate(Routes.PROGRAMME_BA) },
                    onOpenBscDefault = { navController.navigate(Routes.PROGRAMME_BSC) },
                    onOpenComingSoon = { navController.navigate(Routes.COMING_SOON) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 7. BA Programme
            composable(Routes.PROGRAMME_BA) {
                ProgrammeOverviewScreen(
                    programmeId = EduSangamConstants.PROG_BA_ID,
                    programmeTitle = "Bachelor of Arts (BA)",
                    programmeCode = "BA",
                    years = years.filter { it.visible || isSuperAdmin },
                    semesters = semesters,
                    accessLevel = accessLevel,
                    onSelectYear = { yr -> openYearOrSingleTerm(EduSangamConstants.PROG_BA_ID, yr.id) },
                    onViewAllYears = { navController.navigate(Routes.academicYears(EduSangamConstants.PROG_BA_ID)) },
                    showBaFreeLibrary = isBaFreeLibraryEligible,
                    freeLibrarySubjectCount = enabledFreeLibSubjectCount,
                    freeLibraryMaterialCount = enabledFreeLibMaterialCount,
                    onOpenBaFreeLibrary = { navController.navigate(Routes.FREE_STUDY_LIBRARY) },
                    onSignIn = {},
                    onOpenAdmin = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 8. B.Sc. Programme
            composable(Routes.PROGRAMME_BSC) {
                ProgrammeOverviewScreen(
                    programmeId = EduSangamConstants.PROG_BSC_ID,
                    programmeTitle = "Bachelor of Science (B.Sc.)",
                    programmeCode = "B.Sc.",
                    years = years.filter { it.visible || isSuperAdmin },
                    semesters = semesters,
                    accessLevel = accessLevel,
                    onSelectYear = { yr -> openYearOrSingleTerm(EduSangamConstants.PROG_BSC_ID, yr.id) },
                    onViewAllYears = { navController.navigate(Routes.academicYears(EduSangamConstants.PROG_BSC_ID)) },
                    onSignIn = {},
                    onOpenAdmin = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 8B. Free Previous Year Question Papers (PYQ) Hub
            composable(Routes.FREE_PYQS) {
                FreePyqHubScreen(
                    accessLevel = accessLevel,
                    programmes = programmes,
                    years = years,
                    subjects = subjects,
                    materials = materials,
                    onReadFreePdf = { mat -> navController.navigate(Routes.pdfReader(mat.id)) },
                    onSignIn = {},
                    onOpenAdminUploadPyq = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 9. Academic Year Selection
            composable(
                route = Routes.ACADEMIC_YEARS,
                arguments = listOf(navArgument("programmeId") { type = NavType.StringType })
            ) { entry ->
                val progId = entry.arguments?.getString("programmeId").orEmpty()
                val progName = programmes.firstOrNull { it.id == progId }?.name ?: progId
                AcademicYearSelectionScreen(
                    programmeName = progName,
                    years = years.filter { it.programmeId == progId && (it.visible || isSuperAdmin) },
                    onSelectYear = { yr -> openYearOrSingleTerm(progId, yr.id) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 10. Semester Selection
            composable(
                route = Routes.SEMESTERS,
                arguments = listOf(
                    navArgument("programmeId") { type = NavType.StringType },
                    navArgument("yearId") { type = NavType.StringType }
                )
            ) { entry ->
                val progId = entry.arguments?.getString("programmeId").orEmpty()
                val yearId = entry.arguments?.getString("yearId").orEmpty()
                val progName = programmes.firstOrNull { it.id == progId }?.name ?: "Programme"
                val yearName = years.firstOrNull { it.id == yearId }?.name ?: "Academic Year"
                SemesterSelectionScreen(
                    programmeName = progName,
                    yearName = yearName,
                    semesters = semesters.filter { it.academicYearId == yearId && it.visible }
                        .ifEmpty { semesters.filter { it.academicYearId == yearId } },
                    onSelectSemester = { sem -> navController.navigate(Routes.subjects(progId, yearId, sem.id)) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 11. Subject Listing
            composable(
                route = Routes.SUBJECTS,
                arguments = listOf(
                    navArgument("programmeId") { type = NavType.StringType },
                    navArgument("yearId") { type = NavType.StringType },
                    navArgument("semesterId") { type = NavType.StringType }
                )
            ) { entry ->
                val progId = entry.arguments?.getString("programmeId").orEmpty()
                val yearId = entry.arguments?.getString("yearId").orEmpty()
                val semId = entry.arguments?.getString("semesterId").orEmpty()
                val progName = programmes.firstOrNull { it.id == progId }?.name ?: "Programme"
                val yearName = years.firstOrNull { it.id == yearId }?.name ?: "Academic Year"
                val semName = semesters.firstOrNull { it.id == semId }?.name ?: "Semester"
                SubjectListingScreen(
                    programmeName = progName,
                    yearName = yearName,
                    semesterName = semName,
                    subjects = subjects.filter { it.semesterId == semId },
                    materials = materials.filter { it.semesterId == semId },
                    ownedMaterialIds = ownedMaterialIds,
                    isSuperAdmin = isSuperAdmin,
                    onOpenMaterial = { mat -> navController.navigate(Routes.pdfDetails(mat.id)) },
                    onOpenAdmin = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 12. Premium PDF Details
            composable(
                route = Routes.PDF_DETAILS,
                arguments = listOf(navArgument("materialId") { type = NavType.StringType })
            ) { entry ->
                val matId = entry.arguments?.getString("materialId").orEmpty()
                val mat = materials.firstOrNull { it.id == matId }
                val subName = subjects.firstOrNull { it.id == mat?.subjectId }?.name.orEmpty()
                val progName = programmes.firstOrNull { it.id == mat?.programmeId }?.name ?: "University of Allahabad"
                PremiumPdfDetailsScreen(
                    material = mat,
                    subjectName = subName,
                    programmeName = progName,
                    isUnlocked = ownedMaterialIds.contains(matId),
                    isSuperAdmin = isSuperAdmin,
                    onBuyNow = {
                        catalogViewModel.resetCheckoutState()
                        navController.navigate(Routes.checkout(matId))
                    },
                    onReadInApp = { navController.navigate(Routes.pdfReader(matId)) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 13. Buy Now / Checkout
            composable(
                route = Routes.CHECKOUT,
                arguments = listOf(navArgument("materialId") { type = NavType.StringType })
            ) { entry ->
                val matId = entry.arguments?.getString("materialId").orEmpty()
                val mat = materials.firstOrNull { it.id == matId }
                val subName = subjects.firstOrNull { it.id == mat?.subjectId }?.name.orEmpty()
                val progName = programmes.firstOrNull { it.id == mat?.programmeId }?.name ?: "University of Allahabad"
                val liveActiveTxn = transactions.firstOrNull { it.id == checkoutState.activeTransactionId }
                CheckoutScreen(
                    material = mat,
                    subjectName = subName,
                    programmeName = progName,
                    alreadyOwned = ownedMaterialIds.contains(matId),
                    gatewayConfig = gatewayConfig,
                    checkoutState = checkoutState,
                    activeTransaction = liveActiveTxn,
                    onCreateOrder = {
                        if (mat != null) {
                            catalogViewModel.initiatePdfCheckout(mat, subName, progName, forceNewOrder = false) { txnId ->
                                navController.navigate(Routes.paymentStatus(txnId))
                            }
                        }
                    },
                    onRetryOrder = {
                        if (mat != null) {
                            catalogViewModel.resetCheckoutState()
                            catalogViewModel.initiatePdfCheckout(mat, subName, progName, forceNewOrder = true) { txnId ->
                                navController.navigate(Routes.paymentStatus(txnId))
                            }
                        }
                    },
                    onHostedCheckoutLaunched = { orderId ->
                        catalogViewModel.markHostedCheckoutLaunched(orderId)
                    },
                    onVerifyCashfreeOrder = { orderId ->
                        catalogViewModel.verifyCashfreePaymentOnBackend(orderId)
                    },
                    onCashfreeLaunchError = { orderId, errMsg ->
                        catalogViewModel.onCashfreeSdkFailure(orderId, errMsg)
                    },
                    onOpenPdfReader = { id -> navController.navigate(Routes.pdfReader(id)) },
                    onOpenLibrary = { navController.navigate(Routes.MY_LIBRARY) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 14. Payment Status
            composable(
                route = Routes.PAYMENT_STATUS,
                arguments = listOf(navArgument("transactionId") { type = NavType.StringType })
            ) { entry ->
                val txnId = entry.arguments?.getString("transactionId").orEmpty()
                val txn = transactions.firstOrNull { it.id == txnId }
                val isPurchaseUnlocked = txn != null && ownedMaterialIds.contains(txn.materialId)
                PaymentStatusScreen(
                    transactionId = txnId,
                    transaction = txn,
                    isPurchaseUnlocked = isPurchaseUnlocked,
                    isVerifyingStatus = checkoutState.isProcessing || checkoutState.isVerifyingBackend,
                    statusErrorMessage = if (checkoutState.isError) checkoutState.message else null,
                    onVerifyCashfreeStatus = { orderId ->
                        catalogViewModel.verifyCashfreePaymentOnBackend(orderId)
                    },
                    onRetryPayment = { matId ->
                        catalogViewModel.resetCheckoutState()
                        navController.navigate(Routes.checkout(matId))
                    },
                    onOpenPdfReader = { matId -> navController.navigate(Routes.pdfReader(matId)) },
                    onOpenMyLibrary = { navController.navigate(Routes.MY_LIBRARY) },
                    onOpenPaymentHistory = { navController.navigate(Routes.PAYMENT_HISTORY) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 15. Secure In-App PDF Reader
            composable(
                route = Routes.PDF_READER,
                arguments = listOf(navArgument("materialId") { type = NavType.StringType })
            ) { entry ->
                val matId = entry.arguments?.getString("materialId").orEmpty()
                val mat = materials.firstOrNull { it.id == matId }
                val annotationUiState by pdfAnnotationViewModel.uiState.collectAsStateWithLifecycle()
                SecurePdfReaderScreen(
                    material = mat,
                    readerState = readerState,
                    watermarkIdentity = "${profile.email} • ${deviceIdentity.shortFingerprint}",
                    onLoadPdf = { ctx, m -> catalogViewModel.openProtectedPdf(ctx, m) },
                    onClosePdf = { ctx -> catalogViewModel.closeProtectedPdf(ctx) },
                    onBack = { navController.popBackStack() },
                    annotationUiState = annotationUiState,
                    onBindAnnotationPage = { pdfId, page, count ->
                        pdfAnnotationViewModel.bindPdfPage(pdfId, page, count)
                    },
                    onToggleAnnotationToolbar = { pdfAnnotationViewModel.toggleToolbarExpanded() },
                    onSetAnnotationToolMode = { mode -> pdfAnnotationViewModel.setToolMode(mode) },
                    onSelectHighlightColor = { color -> pdfAnnotationViewModel.selectColor(color) },
                    onAddHighlight = { page, rect, text ->
                        pdfAnnotationViewModel.addHighlight(page, rect, text)
                    },
                    onEraseHighlight = { ann -> pdfAnnotationViewModel.eraseHighlight(ann) },
                    onUpdateHighlight = { ann, color, note ->
                        pdfAnnotationViewModel.updateHighlightDetails(ann, color, note)
                    },
                    onUndoAnnotation = { pdfAnnotationViewModel.undo() },
                    onRedoAnnotation = { pdfAnnotationViewModel.redo() },
                    onClearAllAnnotations = { pdfAnnotationViewModel.clearAllAnnotationsForCurrentPdf() },
                    onRetryAnnotationSync = { pdfAnnotationViewModel.retryPendingSync() },
                    onDismissAnnotationNotice = { pdfAnnotationViewModel.clearUserNotice() },
                    onFlushAnnotations = { pdfAnnotationViewModel.flushPendingChangesNow() }
                )
            }

            // 15B. BA-Only Free Study Material Library (Subject Directory)
            composable(Routes.FREE_STUDY_LIBRARY) {
                FreeStudyMaterialLibraryScreen(
                    isBaEligible = isBaFreeLibraryEligible,
                    isSuperAdmin = isSuperAdmin,
                    semestersState = freeLibSemestersState,
                    subjectsState = freeLibSubjectsState,
                    materialsState = freeLibMaterialsState,
                    onOpenSubject = { subj -> navController.navigate(Routes.freeLibrarySubject(subj.id)) },
                    onOpenAdminManager = if (isSuperAdmin) {
                        { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) }
                    } else null,
                    onBack = { navController.popBackStack() }
                )
            }

            // 15C. BA-Only Free Study Material Library (Subject PDFs by Semester)
            composable(
                route = Routes.FREE_LIBRARY_SUBJECT,
                arguments = listOf(navArgument("subjectId") { type = NavType.StringType })
            ) { entry ->
                val subjId = entry.arguments?.getString("subjectId").orEmpty()
                val subject = freeLibSubjects.firstOrNull { it.id == subjId }
                FreeLibrarySubjectMaterialsScreen(
                    isBaEligible = isBaFreeLibraryEligible,
                    subject = subject,
                    semesters = freeLibSemesters,
                    materials = freeLibMaterials,
                    onReadFreePdf = { mat -> navController.navigate(Routes.freeLibraryPdfReader(mat.id)) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 15D. BA-Only Free Study Material In-App Secure PDF Reader (Zero Payment / Zero Purchase Record)
            composable(
                route = Routes.FREE_LIBRARY_PDF_READER,
                arguments = listOf(navArgument("materialId") { type = NavType.StringType })
            ) { entry ->
                val matId = entry.arguments?.getString("materialId").orEmpty()
                val freeMat = freeLibMaterials.firstOrNull { it.id == matId }
                val annotationUiState by pdfAnnotationViewModel.uiState.collectAsStateWithLifecycle()
                SecurePdfReaderScreen(
                    material = freeMat?.toReaderStudyMaterial(),
                    readerState = freeLibReaderState,
                    watermarkIdentity = "${profile.email} • ${deviceIdentity.shortFingerprint}",
                    onLoadPdf = { ctx, _ ->
                        if (freeMat != null) {
                            freeLibraryViewModel.openFreeLibraryPdf(ctx, freeMat)
                        }
                    },
                    onClosePdf = { ctx -> freeLibraryViewModel.closeFreeLibraryPdf(ctx) },
                    onBack = { navController.popBackStack() },
                    annotationUiState = annotationUiState,
                    onBindAnnotationPage = { pdfId, page, count ->
                        pdfAnnotationViewModel.bindPdfPage(pdfId, page, count)
                    },
                    onToggleAnnotationToolbar = { pdfAnnotationViewModel.toggleToolbarExpanded() },
                    onSetAnnotationToolMode = { mode -> pdfAnnotationViewModel.setToolMode(mode) },
                    onSelectHighlightColor = { color -> pdfAnnotationViewModel.selectColor(color) },
                    onAddHighlight = { page, rect, text ->
                        pdfAnnotationViewModel.addHighlight(page, rect, text)
                    },
                    onEraseHighlight = { ann -> pdfAnnotationViewModel.eraseHighlight(ann) },
                    onUpdateHighlight = { ann, color, note ->
                        pdfAnnotationViewModel.updateHighlightDetails(ann, color, note)
                    },
                    onUndoAnnotation = { pdfAnnotationViewModel.undo() },
                    onRedoAnnotation = { pdfAnnotationViewModel.redo() },
                    onClearAllAnnotations = { pdfAnnotationViewModel.clearAllAnnotationsForCurrentPdf() },
                    onRetryAnnotationSync = { pdfAnnotationViewModel.retryPendingSync() },
                    onDismissAnnotationNotice = { pdfAnnotationViewModel.clearUserNotice() },
                    onFlushAnnotations = { pdfAnnotationViewModel.flushPendingChangesNow() }
                )
            }

            // 16. My Library
            composable(Routes.MY_LIBRARY) {
                MyLibraryScreen(
                    accessLevel = accessLevel,
                    purchases = purchases,
                    onReadPdf = { matId -> navController.navigate(Routes.pdfReader(matId)) },
                    onBrowseCatalog = { navController.navigate(Routes.UNIVERSITY_UOA) },
                    onSignIn = {}
                )
            }

            // 17. My Purchases
            composable(Routes.MY_PURCHASES) {
                MyPurchasesScreen(
                    purchases = purchases,
                    onReadPdf = { matId -> navController.navigate(Routes.pdfReader(matId)) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 18. Payment History
            composable(Routes.PAYMENT_HISTORY) {
                PaymentHistoryScreen(
                    transactions = transactions,
                    onInspectTransaction = { txnId -> navController.navigate(Routes.paymentStatus(txnId)) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 19. My Profile
            composable(Routes.MY_PROFILE) {
                MyProfileScreen(
                    accessLevel = accessLevel,
                    profile = profile,
                    currentDeviceName = deviceIdentity.deviceDisplayName,
                    isUpdating = sessionUi.isSubmitting,
                    feedbackMessage = sessionUi.feedbackMessage,
                    onUpdateProfile = { name, phone, prog -> sessionViewModel.updateProfile(name, phone, prog) },
                    onOpenPurchases = { navController.navigate(Routes.MY_PURCHASES) },
                    onOpenPaymentHistory = { navController.navigate(Routes.PAYMENT_HISTORY) },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenSupport = { navController.navigate(Routes.CONTACT_SUPPORT) },
                    onOpenSuperAdmin = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onCheckForUpdates = onCheckForUpdates,
                    onSignIn = {},
                    onSignOut = onSignOut
                )
            }

            // 20. Coming Soon
            composable(Routes.COMING_SOON) {
                ComingSoonScreen(
                    universities = universities,
                    programmes = programmes,
                    onBack = { navController.popBackStack() }
                )
            }

            // 21. About EDUSANGAM
            composable(Routes.ABOUT) {
                AboutEduSangamScreen(onBack = { navController.popBackStack() })
            }

            // 22. Contact & Support
            composable(Routes.CONTACT_SUPPORT) {
                ContactSupportScreen(
                    isSignedIn = true,
                    isSuperAdmin = isSuperAdmin,
                    supportConfig = supportConfig,
                    onEditSupportConfig = if (isSuperAdmin && adminViewModel != null) {
                        { showInlineSupportEdit = true }
                    } else null,
                    onBack = { navController.popBackStack() }
                )
            }

            // 22B. App Guide (Reopens the exact 4 onboarding slides without logging out or resetting state)
            composable(Routes.APP_GUIDE) {
                OnboardingStoryScreen(
                    mode = OnboardingMode.HOME_GUIDE,
                    onFinish = { navController.popBackStack() },
                    onSkip = { navController.popBackStack() }
                )
            }

            // 22C. Official Allahabad University Results Portal
            composable(Routes.AU_RESULTS) {
                AllahabadUniversityResultsScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            // 22D. BA Syllabus Directory (Allahabad University BA Only)
            composable(Routes.BA_SYLLABUS) {
                BaSyllabusScreen(
                    accessLevel = accessLevel,
                    years = years,
                    semesters = semesters,
                    subjects = subjects,
                    materials = materials,
                    ownedMaterialIds = ownedMaterialIds,
                    onReadFreePdf = { mat -> navController.navigate(Routes.pdfReader(mat.id)) },
                    onOpenPaidMaterial = { mat -> navController.navigate(Routes.pdfDetails(mat.id)) },
                    onSignIn = {},
                    onOpenAdminUploadSyllabus = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 22E. Important Updates (Reusing Existing Notification & Admin Broadcast System)
            composable(Routes.IMPORTANT_UPDATES) {
                ImportantUpdatesScreen(
                    accessLevel = accessLevel,
                    notificationsState = myNotificationsState,
                    unreadCount = unreadNotificationCount,
                    onMarkRead = { notifId -> commViewModel.markNotificationRead(notifId) },
                    onMarkAllRead = { list -> commViewModel.markAllNotificationsRead(list) },
                    onOpenDestination = { destType, destId ->
                        when (destType.uppercase()) {
                            "PDF" -> if (destId.isNotBlank()) navController.navigate(Routes.pdfDetails(destId))
                            "COURSE" -> when (destId.uppercase()) {
                                "BA" -> navController.navigate(Routes.PROGRAMME_BA)
                                "BSC" -> navController.navigate(Routes.PROGRAMME_BSC)
                                "PYQ" -> navController.navigate(Routes.FREE_PYQS)
                                else -> navController.navigate(Routes.UNIVERSITY_UOA)
                            }
                            "PAGE" -> when (destId.uppercase()) {
                                "MY_PURCHASES" -> navController.navigate(Routes.MY_PURCHASES)
                                "LIVE_CHAT" -> navController.navigate(Routes.LIVE_CHAT)
                                "HOME" -> navController.popBackStack(Routes.HOME, false)
                                else -> navController.navigate(Routes.MY_LIBRARY)
                            }
                            else -> Unit
                        }
                    },
                    onOpenAuResults = { navController.navigate(Routes.AU_RESULTS) },
                    onOpenAdminPublishUpdates = { navController.navigate(Routes.ADMIN_BROADCAST_NOTIFICATIONS) },
                    onSignIn = {},
                    onBack = { navController.popBackStack() }
                )
            }

            // 22F. BA Revision Series
            composable(Routes.REVISION_SERIES) {
                RevisionSeriesScreen(
                    accessLevel = accessLevel,
                    years = years,
                    subjects = subjects,
                    materials = materials,
                    ownedMaterialIds = ownedMaterialIds,
                    onReadPdf = { mat -> navController.navigate(Routes.pdfReader(mat.id)) },
                    onOpenMaterialDetails = { mat -> navController.navigate(Routes.pdfDetails(mat.id)) },
                    onBrowseAllBaResources = { navController.navigate(Routes.PROGRAMME_BA) },
                    onSignIn = {},
                    onOpenAdminUpload = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onBack = { navController.popBackStack() }
                )
            }

            // 23. Super Admin Login (in-session check)
            composable(Routes.SUPER_ADMIN_LOGIN) {
                SuperAdminLoginScreen(
                    isSignedIn = true,
                    isSuperAdmin = isSuperAdmin,
                    currentEmail = profile.email,
                    onAuthSuccess = {},
                    onOpenAdminDashboard = { navController.navigate(Routes.SUPER_ADMIN_DASHBOARD) },
                    onSignOut = onSignOut,
                    onBack = { navController.popBackStack() }
                )
            }

            // 24. Super Admin Dashboard
            composable(Routes.SUPER_ADMIN_DASHBOARD) {
                if (adminViewModel != null) {
                    val adminAction by adminViewModel.actionState.collectAsStateWithLifecycle()
                    val allUsersState by adminViewModel.allUsers.collectAsStateWithLifecycle()
                    val allTxnsState by adminViewModel.allTransactions.collectAsStateWithLifecycle()
                    val resetsState by adminViewModel.deviceResetRequests.collectAsStateWithLifecycle()
                    val logsState by adminViewModel.securityLogs.collectAsStateWithLifecycle()
                    val adminsState by adminViewModel.adminRecords.collectAsStateWithLifecycle()
                    val chatThreadsState by commViewModel.allChatThreadsForAdmin.collectAsStateWithLifecycle()
                    val unreadAdminChats by commViewModel.totalUnreadAdminChats.collectAsStateWithLifecycle()

                    SuperAdminDashboardScreen(
                        isSuperAdmin = true,
                        actionState = adminAction,
                        universities = universities,
                        programmes = programmes,
                        years = years,
                        semesters = semesters,
                        subjects = subjects,
                        materials = materials,
                        users = (allUsersState as? UiState.Success)?.data.orEmpty(),
                        transactions = (allTxnsState as? UiState.Success)?.data.orEmpty(),
                        resetRequests = (resetsState as? UiState.Success)?.data.orEmpty(),
                        securityLogs = (logsState as? UiState.Success)?.data.orEmpty(),
                        admins = (adminsState as? UiState.Success)?.data.orEmpty(),
                        gatewayConfig = gatewayConfig,
                        supportConfig = supportConfig,
                        adminViewModel = adminViewModel,
                        chatThreadsState = chatThreadsState,
                        adminPresence = adminPresence,
                        unreadChatCount = unreadAdminChats,
                        onToggleAdminOnline = { online -> commViewModel.setAdminOnline(online) },
                        onOpenChatThread = { thread ->
                            val targetUid = thread.studentUid.ifBlank { thread.id }
                            commViewModel.selectAdminChatStudent(targetUid)
                            navController.navigate(Routes.adminChatThread(targetUid))
                        },
                        onOpenBroadcastNotifications = { navController.navigate(Routes.ADMIN_BROADCAST_NOTIFICATIONS) },
                        onPreviewPdfInReader = { matId -> navController.navigate(Routes.pdfReader(matId)) },
                        freeLibrarySemesters = freeLibSemesters,
                        freeLibrarySubjects = freeLibSubjects,
                        freeLibraryMaterials = freeLibMaterials,
                        freeLibraryActionState = freeLibActionState,
                        freeLibraryViewModel = freeLibraryViewModel,
                        onPreviewFreeLibraryPdfInReader = { matId ->
                            navController.navigate(Routes.freeLibraryPdfReader(matId))
                        },
                        onBack = { navController.popBackStack() }
                    )
                } else {
                    SuperAdminLoginScreen(
                        isSignedIn = true,
                        isSuperAdmin = false,
                        currentEmail = profile.email,
                        onAuthSuccess = {},
                        onOpenAdminDashboard = {},
                        onSignOut = onSignOut,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // 25. Student Live Chat Support
            composable(Routes.LIVE_CHAT) {
                StudentLiveChatScreen(
                    profile = profile,
                    adminPresence = adminPresence,
                    messagesState = ownChatMessagesState,
                    feedback = commFeedback,
                    onSendMessage = { text -> commViewModel.sendStudentChatMessage(profile, text) },
                    onMarkRead = { commViewModel.markOwnChatRead() },
                    onDismissFeedback = { commViewModel.clearFeedback() },
                    onBack = { navController.popBackStack() }
                )
            }

            // 26. Student Notification Center
            composable(Routes.NOTIFICATIONS) {
                StudentNotificationCenterScreen(
                    notificationsState = myNotificationsState,
                    unreadCount = unreadNotificationCount,
                    onMarkRead = { notifId -> commViewModel.markNotificationRead(notifId) },
                    onMarkAllRead = { list -> commViewModel.markAllNotificationsRead(list) },
                    onOpenDestination = { destType, destId ->
                        when (destType.uppercase()) {
                            "PDF" -> if (destId.isNotBlank()) navController.navigate(Routes.pdfDetails(destId))
                            "COURSE" -> when (destId.uppercase()) {
                                "BA" -> navController.navigate(Routes.PROGRAMME_BA)
                                "BSC" -> navController.navigate(Routes.PROGRAMME_BSC)
                                "PYQ" -> navController.navigate(Routes.FREE_PYQS)
                                else -> navController.navigate(Routes.UNIVERSITY_UOA)
                            }
                            "PAGE" -> when (destId.uppercase()) {
                                "MY_PURCHASES" -> navController.navigate(Routes.MY_PURCHASES)
                                "LIVE_CHAT" -> navController.navigate(Routes.LIVE_CHAT)
                                "HOME" -> navController.popBackStack(Routes.HOME, false)
                                else -> navController.navigate(Routes.MY_LIBRARY)
                            }
                            else -> Unit
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            // 27. Admin Broadcast Notifications Manager
            composable(Routes.ADMIN_BROADCAST_NOTIFICATIONS) {
                val allUsersForAdmin = if (adminViewModel != null) {
                    val state by adminViewModel.allUsers.collectAsStateWithLifecycle()
                    (state as? UiState.Success)?.data.orEmpty()
                } else emptyList()
                val historyState by commViewModel.adminBroadcastHistory.collectAsStateWithLifecycle()
                AdminBroadcastNotificationsScreen(
                    isSuperAdmin = isSuperAdmin,
                    allUsers = allUsersForAdmin,
                    materials = materials,
                    historyState = historyState,
                    feedback = commFeedback,
                    cloudFunctionsBaseUrl = gatewayConfig.effectivePushBackendUrl,
                    onSendBroadcast = { title, message, audienceType, targetUids, targetGroup, destType, destId, destLabel ->
                        commViewModel.sendAdminBroadcast(
                            title = title,
                            message = message,
                            audienceType = audienceType,
                            targetUids = targetUids,
                            targetGroup = targetGroup,
                            destinationType = destType,
                            destinationId = destId,
                            destinationLabel = destLabel,
                            allRegisteredUsers = allUsersForAdmin,
                            cloudFunctionsBaseUrl = gatewayConfig.effectivePushBackendUrl
                        )
                    },
                    onToggleArchive = { id, archived -> commViewModel.toggleArchiveBroadcast(id, archived) },
                    onDeleteBroadcast = { id -> commViewModel.deleteBroadcast(id) },
                    onDismissFeedback = { commViewModel.clearFeedback() },
                    onBack = { navController.popBackStack() }
                )
            }

            // 28. Admin Real-Time Chat Thread
            composable(
                route = Routes.ADMIN_CHAT_THREAD,
                arguments = listOf(navArgument("studentUid") { type = NavType.StringType })
            ) { entry ->
                val targetStudentUid = entry.arguments?.getString("studentUid").orEmpty()
                val allThreadsState by commViewModel.allChatThreadsForAdmin.collectAsStateWithLifecycle()
                val activeMessagesState by commViewModel.activeAdminChatMessages.collectAsStateWithLifecycle()
                val allUsersForAdmin = if (adminViewModel != null) {
                    val state by adminViewModel.allUsers.collectAsStateWithLifecycle()
                    (state as? UiState.Success)?.data.orEmpty()
                } else emptyList()

                LaunchedEffect(targetStudentUid) {
                    commViewModel.selectAdminChatStudent(targetStudentUid)
                }

                val thread = (allThreadsState as? UiState.Success)?.data?.firstOrNull {
                    it.studentUid == targetStudentUid || it.id == targetStudentUid
                }
                val studentProfile = allUsersForAdmin.firstOrNull {
                    it.id == targetStudentUid || it.userId == targetStudentUid
                }

                AdminChatThreadScreen(
                    studentUid = targetStudentUid,
                    thread = thread,
                    studentProfile = studentProfile,
                    messagesState = activeMessagesState,
                    feedback = commFeedback,
                    onSendReply = { sName, sEmail, text ->
                        commViewModel.sendAdminChatReply(
                            studentUid = targetStudentUid,
                            studentName = sName,
                            studentEmail = sEmail,
                            adminName = profile.fullName.ifBlank { "EDUSANGAM Admin" },
                            text = text
                        )
                    },
                    onMarkRead = { commViewModel.selectAdminChatStudent(targetStudentUid) },
                    onDismissFeedback = { commViewModel.clearFeedback() },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun AdaptiveShellScaffold(
    destinations: List<TopLevelDestination>,
    currentRoute: String?,
    floatingActionButton: @Composable () -> Unit = {},
    onNavigateTab: (String) -> Unit,
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && destinations.isNotEmpty()
        val shellInsets = if (destinations.isEmpty()) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing
        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(containerColor = PureWhite, contentColor = RoyalBluePrimary) {
                    destinations.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onNavigateTab(dest.route) },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = RoyalBluePrimary,
                                selectedTextColor = RoyalBlueDeep,
                                indicatorColor = SkyBlueLight,
                                unselectedIconColor = SlateTextSecondary,
                                unselectedTextColor = SlateTextSecondary
                            ),
                            modifier = Modifier.testTag(dest.tag)
                        )
                    }
                }
                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = BlueCanvasWhite,
                    contentWindowInsets = shellInsets,
                    floatingActionButton = floatingActionButton
                ) { innerPadding ->
                    content(innerPadding)
                }
            }
        } else {
            Scaffold(
                containerColor = BlueCanvasWhite,
                contentWindowInsets = shellInsets,
                floatingActionButton = floatingActionButton,
                bottomBar = {
                    if (destinations.isNotEmpty()) {
                        Column {
                            HorizontalDivider(color = BlueBorderSoft, thickness = 1.dp)
                            NavigationBar(
                                containerColor = PureWhite,
                                tonalElevation = 0.dp
                            ) {
                                destinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { onNavigateTab(dest.route) },
                                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                                        label = { Text(dest.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = RoyalBluePrimary,
                                            selectedTextColor = RoyalBlueDeep,
                                            indicatorColor = SkyBlueLight,
                                            unselectedIconColor = SlateTextSecondary,
                                            unselectedTextColor = SlateTextSecondary
                                        ),
                                        modifier = Modifier.testTag(dest.tag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                content(innerPadding)
            }
        }
    }
}
