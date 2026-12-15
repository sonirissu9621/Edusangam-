package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import com.example.model.IndianMobileValidator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AuthManager
import com.example.ui.components.EduSangamLogoImage
import com.example.ui.components.EduTopAppBar
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.ErrorContainerLight
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.WhiteBlueScreenBrush
import kotlinx.coroutines.delay

/**
 * Screen 1: Branded Splash Screen with EDUSANGAM official logo & navy-gold entrance animation.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val scale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        scale.animateTo(1f, animationSpec = tween(600, easing = FastOutSlowInEasing))
        alpha.animateTo(1f, animationSpec = tween(450))
        delay(850)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WhiteBlueScreenBrush)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.scale(scale.value)
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                SkyBlueLight.copy(alpha = 0.85f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                EduSangamLogoImage(size = 116.dp)
            }
            Text(
                text = stringResource(R.string.brand_wordmark),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 3.sp),
                color = NavyDeep
            )
            Surface(
                color = PureWhite,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, BlueBorderSoft),
                shadowElevation = 1.dp
            ) {
                Text(
                    text = stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = RoyalBluePrimary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.alpha(alpha.value)
            ) {
                Text(
                    text = "University of Allahabad • BA & B.Sc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateTextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = RoyalBluePrimary,
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

/**
 * Screen 2: Student Login Screen (Google Sign-In via Credential Manager + Guest & Super Admin portals).
 */
@Composable
fun LoginScreen(
    authErrorMessage: String? = null,
    onAuthSuccess: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onNavigateToRegistration: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    onNavigateToSuperAdminLogin: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember(authErrorMessage) { mutableStateOf(authErrorMessage) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WhiteBlueScreenBrush)
            .statusBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            EduSangamLogoImage(size = 88.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.brand_wordmark),
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 2.sp),
                    color = NavyDeep
                )
                Text(
                    text = stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                    color = RoyalBluePrimary
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, BlueBorderSoft),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Student Sign In",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NavyDeep
                    )
                    Text(
                        text = "Access your University of Allahabad BA & B.Sc. paid study library with Single Active Session security.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!errorText.isNullOrBlank()) {
                        Surface(
                            color = ErrorContainerLight,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorText!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorCrimson,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            isLoading = true
                            errorText = null
                            AuthManager.signInWithGoogle(
                                context = context,
                                scope = scope,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorText = msg
                                },
                                onAuthCancelled = { hint ->
                                    isLoading = false
                                    if (!hint.isNullOrBlank()) errorText = hint
                                }
                            )
                        },
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("google_sign_in_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoyalBluePrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = PureWhite,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, tint = PureWhite)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.sign_in_with_google),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Surface(
                        color = IceBlueMist,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BlueBorderSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.PhonelinkLock, contentDescription = null, tint = RoyalBluePrimary)
                            Text(
                                text = "Single Active Session policy: One active device at a time. Signing in on a new phone automatically signs out your previous device while keeping all purchased PDFs intact.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyDeep
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = onNavigateToRegistration,
                            modifier = Modifier.testTag("go_to_registration_button")
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Student?")
                        }
                        TextButton(
                            onClick = onNavigateToForgotPassword,
                            modifier = Modifier.testTag("go_to_forgot_password_button")
                        ) {
                            Icon(Icons.Default.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Account Help")
                        }
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = onContinueAsGuest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("continue_as_guest_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Explore, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Explore EDUSANGAM as Guest")
                    }
                }
            }

            TextButton(
                onClick = onNavigateToSuperAdminLogin,
                modifier = Modifier.testTag("open_super_admin_login_button")
            ) {
                Icon(
                    Icons.Default.AdminPanelSettings,
                    contentDescription = null,
                    tint = RoyalBlueDeep,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Owner / Super Admin Login", color = RoyalBlueDeep, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Screen 3: Student Registration & Single-Device Onboarding Screen.
 * Supports both pre-auth Google sign-up and post-auth student profile completion.
 */
@Composable
fun RegistrationScreen(
    isAlreadySignedInWithGoogle: Boolean,
    email: String = "",
    suggestedName: String = "",
    deviceDisplayName: String,
    isSubmitting: Boolean = false,
    feedbackMessage: String? = null,
    onGoogleSignUpSuccess: () -> Unit = {},
    onCompleteRegistration: (fullName: String, phone: String, programmePref: String) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fullName by remember(suggestedName) { mutableStateOf(suggestedName) }
    var phone by remember { mutableStateOf("") }
    var selectedProgramme by remember { mutableStateOf("Bachelor of Arts (BA)") }
    var authLoading by remember { mutableStateOf(false) }
    var localAuthError by remember { mutableStateOf<String?>(null) }
    val activeError = localAuthError ?: feedbackMessage

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = if (isAlreadySignedInWithGoogle) "Complete Registration" else "Student Sign Up",
                subtitle = "EDUSANGAM • University of Allahabad",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EduSangamLogoImage(size = 76.dp)
            Text(
                text = if (isAlreadySignedInWithGoogle) {
                    "Set Up Your Academic Profile"
                } else {
                    "Create Your Individual Student Account"
                },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )

            if (!activeError.isNullOrBlank()) {
                Surface(
                    color = ErrorContainerLight,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorCrimson,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!isAlreadySignedInWithGoogle) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Step 1: Verify Your Identity with Google",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "EDUSANGAM uses verified Google Identity to keep every individual PDF purchase tied securely to your personal student account.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                authLoading = true
                                localAuthError = null
                                AuthManager.signInWithGoogle(
                                    context = context,
                                    scope = scope,
                                    onAuthSuccess = {
                                        authLoading = false
                                        onGoogleSignUpSuccess()
                                    },
                                    onAuthError = { msg ->
                                        authLoading = false
                                        localAuthError = msg
                                    },
                                    onAuthCancelled = { hint ->
                                        authLoading = false
                                        if (!hint.isNullOrBlank()) localAuthError = hint
                                    }
                                )
                            },
                            enabled = !authLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("registration_google_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            if (authLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, tint = PureWhite)
                                Spacer(Modifier.width(8.dp))
                                Text("Sign Up with Google")
                            }
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Account Email: $email", style = MaterialTheme.typography.labelMedium, color = GoldDark)
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full Name *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("registration_name_input")
                        )
                        val phoneValidationError = remember(phone) {
                            if (phone.isEmpty()) null else IndianMobileValidator.validationErrorOrNull(phone)
                        }
                        val isPhoneValid = remember(phone) { IndianMobileValidator.isValid(phone) }
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { input ->
                                val digits = input.filter { it.isDigit() }
                                phone = if (digits.length > 10) {
                                    IndianMobileValidator.normalizeTenDigit(digits).take(10)
                                } else {
                                    digits
                                }
                                if (localAuthError != null) localAuthError = null
                            },
                            label = { Text("Mobile Number *") },
                            placeholder = { Text("10-digit Indian mobile number") },
                            prefix = { Text("+91 ", fontWeight = FontWeight.SemiBold) },
                            isError = phoneValidationError != null,
                            supportingText = {
                                Text(
                                    text = phoneValidationError
                                        ?: "Required • Enter your 10-digit Indian mobile number (no OTP needed)",
                                    color = if (phoneValidationError != null) ErrorCrimson else SlateTextSecondary
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("registration_phone_input")
                        )
                        Text("Select Active University of Allahabad Programme", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("Bachelor of Arts (BA)", "Bachelor of Science (B.Sc.)").forEach { prog ->
                                FilterChip(
                                    selected = selectedProgramme == prog,
                                    onClick = { selectedProgramme = prog },
                                    label = { Text(if (prog.contains("BA")) "BA" else "B.Sc.") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SkyBlueLight,
                                        selectedLabelColor = RoyalBlueDeep
                                    )
                                )
                            }
                        }
                        Surface(
                            color = IceBlueMist,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BlueBorderSoft),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Active Session Device", style = MaterialTheme.typography.labelMedium, color = RoyalBlueDeep)
                                Text(deviceDisplayName, style = MaterialTheme.typography.bodySmall, color = NavyDeep)
                                Text(
                                    "One active session is permitted at a time. You can switch devices anytime by signing in with Google — your previous device will sign out automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateTextSecondary
                                )
                            }
                        }
                        if (!activeError.isNullOrBlank()) {
                            Surface(
                                color = ErrorContainerLight,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = activeError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorCrimson,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val err = IndianMobileValidator.validationErrorOrNull(phone)
                                if (err != null) {
                                    localAuthError = err
                                } else {
                                    localAuthError = null
                                    onCompleteRegistration(
                                        fullName,
                                        IndianMobileValidator.normalizeTenDigit(phone),
                                        selectedProgramme
                                    )
                                }
                            },
                            enabled = !isSubmitting && fullName.trim().isNotBlank() && isPhoneValid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("complete_registration_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Creating Account & Session…")
                            } else {
                                Text("Confirm & Start Learning")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 4: Forgot Password & Account Recovery Screen.
 */
@Composable
fun ForgotPasswordScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Forgot Password & Recovery",
                subtitle = "Google Identity & Device Security",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.LockReset, contentDescription = null, tint = GoldDark, modifier = Modifier.size(32.dp))
                    Text("Google Account Password Recovery", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Your EDUSANGAM account is authenticated through Google Sign-In for stronger security. If you have forgotten your Google password or cannot sign into your Google account, use Google's official Account Recovery portal.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.google.com/signin/recovery"))
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_google_recovery_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = PureWhite)
                        Spacer(Modifier.width(8.dp))
                        Text("Open Google Account Recovery")
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.PhonelinkLock, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(30.dp))
                    Text("Changed or Lost Your Phone?", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "EDUSANGAM uses Single Active Session security. Simply sign in on your new phone using your original Google account — your old device will automatically sign out immediately, and all your purchased PDFs will remain intact.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Screen 23: Super Admin Login Portal (Owner Only).
 */
@Composable
fun SuperAdminLoginScreen(
    isSignedIn: Boolean,
    isSuperAdmin: Boolean,
    currentEmail: String?,
    onAuthSuccess: () -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WhiteBlueScreenBrush)
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .testTag("super_admin_login_back")
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = RoyalBlueDeep)
        }

        Card(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = BorderStroke(1.5.dp, GoldPrimary.copy(alpha = 0.7f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                EduSangamLogoImage(size = 76.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = GoldDark)
                    Text("SUPER ADMIN PORTAL", style = MaterialTheme.typography.labelLarge, color = GoldDark)
                }
                Text(
                    text = "Owner-Only Control Access",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NavyDeep,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "PDF uploads, academic CMS, pricing, payment verification, and session security controls (Force Logout & audit logs) are strictly verified on the backend for authorized Super Admin accounts only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (!errorMsg.isNullOrBlank()) {
                    Surface(color = ErrorContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson, modifier = Modifier.padding(10.dp))
                    }
                }

                when {
                    isSignedIn && isSuperAdmin -> {
                        Surface(color = GoldContainerLight, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Verified Owner: ${currentEmail.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NavyDeep,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Button(
                            onClick = onOpenAdminDashboard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("enter_super_admin_dashboard_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Enter Super Admin Dashboard")
                        }
                    }

                    isSignedIn && !isSuperAdmin -> {
                        Surface(color = ErrorContainerLight, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Access Denied: '${currentEmail.orEmpty()}' does not hold Super Admin privileges. Normal user accounts cannot access owner controls or upload PDFs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorCrimson,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Sign Out & Switch Account")
                        }
                    }

                    else -> {
                        Button(
                            onClick = {
                                isLoading = true
                                errorMsg = null
                                AuthManager.signInWithGoogle(
                                    context = context,
                                    scope = scope,
                                    onAuthSuccess = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isLoading = false
                                        errorMsg = msg
                                    },
                                    onAuthCancelled = { hint ->
                                        isLoading = false
                                        if (!hint.isNullOrBlank()) errorMsg = hint
                                    }
                                )
                            },
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("super_admin_google_sign_in_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Authenticate Owner Account")
                            }
                        }
                    }
                }
            }
        }
    }
}
