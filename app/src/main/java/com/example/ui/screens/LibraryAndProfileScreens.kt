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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import com.example.BuildConfig
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AccessLevel
import com.example.model.PaymentTransaction
import com.example.model.SupportContactConfig
import com.example.model.UserProfile
import com.example.model.UserPurchase
import com.example.ui.components.EduSangamLogoImage
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TransactionStatusPill
import com.example.ui.components.formatTimestamp
import androidx.compose.ui.graphics.Color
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
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen

/**
 * Screen 16: My Library — Displays strictly the user's individually verified purchased PDFs.
 */
@Composable
fun MyLibraryScreen(
    accessLevel: AccessLevel,
    purchases: List<UserPurchase>,
    onReadPdf: (materialId: String) -> Unit,
    onBrowseCatalog: () -> Unit,
    onSignIn: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "My Library",
                subtitle = "Verified individual PDFs readable strictly inside EDUSANGAM"
            )
        }

        if (accessLevel == AccessLevel.GUEST) {
            item {
                EmptyAcademicState(
                    icon = Icons.Default.LibraryBooks,
                    title = "Sign In to Access My Library",
                    description = "Your purchased University of Allahabad study PDFs remain securely tied to your individual account.",
                    actionLabel = "Sign In with Google",
                    onAction = onSignIn
                )
            }
        } else if (purchases.isEmpty()) {
            item {
                EmptyAcademicState(
                    icon = Icons.Default.LibraryBooks,
                    title = "Your Study Library Is Empty",
                    description = "Purchase any individual BA or B.Sc. subject PDF to unlock it immediately inside EDUSANGAM's secure reader.",
                    actionLabel = "Browse University of Allahabad",
                    onAction = onBrowseCatalog
                )
            }
        } else {
            items(purchases, key = { it.id.ifBlank { it.materialId } }) { purchase ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_item_${purchase.materialId}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f))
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
                            StatusPill("VERIFIED LICENSE", SuccessContainer, SuccessGreen)
                            Text("₹${purchase.amountInr}", style = MaterialTheme.typography.labelMedium, color = GoldDark)
                        }
                        Text(purchase.materialTitle, style = MaterialTheme.typography.titleMedium)
                        if (purchase.subjectName.isNotBlank() || purchase.programmeName.isNotBlank()) {
                            Text(
                                text = listOf(purchase.programmeName, purchase.subjectName).filter { it.isNotBlank() }.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Unlocked on ${formatTimestamp(purchase.purchasedAt)} • TXN: ${purchase.transactionId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onReadPdf(purchase.materialId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("library_read_button_${purchase.materialId}"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            Icon(Icons.Default.MenuBook, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Read Inside EDUSANGAM")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 17: My Purchases — Detailed verified entitlement records per individual PDF.
 * Strictly shows ONLY PDFs purchased and verified for the signed-in student.
 */
@Composable
fun MyPurchasesScreen(
    purchases: List<UserPurchase>,
    onReadPdf: (String) -> Unit,
    onBack: () -> Unit
) {
    val verifiedPurchases = remember(purchases) { purchases.filter { it.isVerifiedPurchase } }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "My Purchases",
                subtitle = "${verifiedPurchases.size} Verified PDF Purchase(s)",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (verifiedPurchases.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.ShoppingBag,
                        title = "No Purchases Yet",
                        description = "Only individual BA or B.Sc. study PDFs you have successfully purchased and verified will appear here."
                    )
                }
            } else {
                items(verifiedPurchases, key = { it.id.ifBlank { it.effectivePdfId } }) { p ->
                    val paidAmount = p.effectiveAmount
                    val refId = p.gatewayPaymentId.ifBlank { p.transactionId }
                    val displayStatus = p.paymentStatus.ifBlank { "SUCCESS" }
                    val purchaseDate = p.verifiedAt ?: p.purchasedAt ?: p.createdAt

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("purchase_card_${p.effectivePdfId}"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f))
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
                                TransactionStatusPill(displayStatus)
                                Text(
                                    text = "₹$paidAmount ${p.currency.ifBlank { "INR" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = GoldDark, modifier = Modifier.size(22.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = p.materialTitle.ifBlank { "Study Material PDF" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = NavyDeep,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val academicLine = listOf(p.programmeName, p.subjectName)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    if (academicLine.isNotBlank()) {
                                        Text(
                                            text = academicLine,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Purchase Date: ${formatTimestamp(purchaseDate)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NavyDeep
                                    )
                                    Text(
                                        text = "Transaction Ref: ${refId.ifBlank { p.id }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldDark
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Default.Security, contentDescription = null, tint = RoyalBluePrimary, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = "Protected In-App Access Only (External download restricted)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoyalBluePrimary
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { onReadPdf(p.effectivePdfId) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("purchase_view_pdf_${p.effectivePdfId}"),
                                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                            ) {
                                Icon(Icons.Default.MenuBook, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("View PDF")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 18: Payment History — Full transaction ledger with unique TXN IDs & verification statuses.
 */
@Composable
fun PaymentHistoryScreen(
    transactions: List<PaymentTransaction>,
    onInspectTransaction: (String) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Payment History",
                subtitle = "${transactions.size} Transaction Record(s)",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (transactions.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.ReceiptLong,
                        title = "No Payment Transactions",
                        description = "Your individual PDF checkout receipts and verification statuses will appear here."
                    )
                }
            } else {
                items(transactions, key = { it.id }) { txn ->
                    Card(
                        onClick = { onInspectTransaction(txn.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("txn_row_${txn.id}"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("₹${txn.amountInr} ${txn.currency}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                TransactionStatusPill(txn.status)
                            }
                            Text(txn.materialTitle, style = MaterialTheme.typography.titleSmall)
                            Text("Transaction ID: ${txn.id}", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                            if (txn.gatewayReference.isNotBlank()) {
                                Text("Reference / UTR: ${txn.gatewayReference}", style = MaterialTheme.typography.labelSmall)
                            }
                            Text(
                                text = "${txn.gatewayProvider} • ${formatTimestamp(txn.updatedAt ?: txn.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 19: My Profile Screen.
 */
@Composable
fun MyProfileScreen(
    accessLevel: AccessLevel,
    profile: UserProfile?,
    currentDeviceName: String,
    isUpdating: Boolean,
    feedbackMessage: String?,
    onUpdateProfile: (fullName: String, phone: String, programmePref: String) -> Unit,
    onOpenPurchases: () -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onCheckForUpdates: (() -> Unit)? = null,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    var editMode by remember { mutableStateOf(false) }
    var nameInput by remember(profile?.fullName) { mutableStateOf(profile?.fullName.orEmpty()) }
    var phoneInput by remember(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }
    var progInput by remember(profile?.programmePref) { mutableStateOf(profile?.programmePref.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (accessLevel == AccessLevel.GUEST || profile == null) {
            EmptyAcademicState(
                icon = Icons.Default.Person,
                title = "Guest Profile",
                description = "Sign in with Google to manage your personal EDUSANGAM profile, view individual purchases, and read unlocked PDFs.",
                actionLabel = "Sign In with Google",
                onAction = onSignIn
            )
            if (onCheckForUpdates != null) {
                ProfileNavRow(
                    Icons.Default.SystemUpdate,
                    "Check for App Updates",
                    "Installed: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                    onCheckForUpdates
                )
            }
            ProfileNavRow(Icons.Default.Info, "About EDUSANGAM", "Learn • Connect • Grow", onOpenAbout)
            ProfileNavRow(Icons.Default.SupportAgent, "Contact & Support", "Help, device resets & queries", onOpenSupport)
            return@Column
        }

        // User Identity Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(RoyalBlueBannerBrush)
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(PureWhite),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = profile.fullName.take(1).uppercase().ifBlank { "E" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = RoyalBlueDeep,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(profile.fullName, style = MaterialTheme.typography.titleLarge, color = PureWhite)
                    Text(profile.email, style = MaterialTheme.typography.bodySmall, color = GoldLight)
                    if (profile.programmePref.isNotBlank()) {
                        Text(profile.programmePref, style = MaterialTheme.typography.labelSmall, color = PureWhite.copy(alpha = 0.9f))
                    }
                }
            }
        }

        // Registered Single Device Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.PhonelinkLock, contentDescription = null, tint = GoldDark)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Registered Single Device", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = profile.registeredDeviceName.ifBlank { currentDeviceName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Resets authorized: ${profile.deviceResetCount} • Account Status: ${profile.accountStatus.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SuccessGreen
                    )
                }
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(feedbackMessage, style = MaterialTheme.typography.bodySmall, color = NavyDeep, modifier = Modifier.padding(12.dp))
            }
        }

        // Inline Edit Profile Section
        if (editMode) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, GoldPrimary)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Edit Personal Details", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text("Phone Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = progInput,
                        onValueChange = { progInput = it },
                        label = { Text("Programme (BA / B.Sc.)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { editMode = false }, modifier = Modifier.weight(1f)) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                onUpdateProfile(nameInput, phoneInput, progInput)
                                editMode = false
                            },
                            enabled = !isUpdating && nameInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        } else {
            OutlinedButton(
                onClick = { editMode = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("edit_profile_button")
            ) {
                Text("Edit Profile Details")
            }
        }

        if (accessLevel == AccessLevel.SUPER_ADMIN) {
            ProfileNavRow(
                Icons.Default.AdminPanelSettings,
                "Super Admin Dashboard",
                "Owner CMS, PDF Vault Uploads, Payments & Device Resets",
                onOpenSuperAdmin
            )
        }

        ProfileNavRow(Icons.Default.ShoppingBag, "My Purchases", "View unlocked individual PDF licenses", onOpenPurchases)
        ProfileNavRow(Icons.Default.ReceiptLong, "Payment History", "Unique Transaction IDs & verification logs", onOpenPaymentHistory)
        if (onCheckForUpdates != null) {
            ProfileNavRow(
                Icons.Default.SystemUpdate,
                "Check for App Updates",
                "Installed: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                onCheckForUpdates
            )
        }
        ProfileNavRow(Icons.Default.Info, "About EDUSANGAM", "Mission, branding & content protection", onOpenAbout)
        ProfileNavRow(Icons.Default.SupportAgent, "Contact & Support", "Device reset help & merchant support", onOpenSupport)

        HorizontalDivider()

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("profile_sign_out_button"),
            border = BorderStroke(1.dp, ErrorCrimson)
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = ErrorCrimson)
            Spacer(Modifier.width(8.dp))
            Text("Sign Out", color = ErrorCrimson)
        }
    }
}

@Composable
private fun ProfileNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = NavyPrimary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}

/**
 * Screen 21: About EDUSANGAM Screen.
 */
@Composable
fun AboutEduSangamScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "About EDUSANGAM",
                subtitle = stringResource(R.string.brand_tagline),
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
            EduSangamLogoImage(size = 92.dp)
            Text(stringResource(R.string.brand_wordmark), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.brand_tagline), style = MaterialTheme.typography.labelMedium, color = GoldDark)

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Our Mission", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "EDUSANGAM is a dedicated higher-education learning platform launched exclusively for University of Allahabad (Prayagraj, Uttar Pradesh, India) Bachelor of Arts (BA) and Bachelor of Science (B.Sc.) scholars.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Every study material PDF is individually curated, independently priced, and delivered inside EDUSANGAM's protected in-app reader with visible user watermarking and single-device session verification.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = GoldDark)
                        Text("Content Protection Notice", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = "PDFs are stored in a private backend vault gated per verified individual purchase, with no public download URLs or external export. While EDUSANGAM applies in-app watermarks and Android display-security controls to deter unauthorized sharing, no software system can technically guarantee prevention of all external photography or copying.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Screen 22: Contact & Support Screen with Admin-Configurable Gmail, WhatsApp, Call & Telegram.
 */
@Composable
fun ContactSupportScreen(
    isSignedIn: Boolean,
    isSuperAdmin: Boolean = false,
    supportConfig: SupportContactConfig = SupportContactConfig(),
    currentDeviceId: String,
    isSubmitting: Boolean,
    feedbackMessage: String?,
    onEditSupportConfig: (() -> Unit)? = null,
    onSubmitDeviceResetRequest: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var resetReason by remember { mutableStateOf("") }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    val hasAnyContact = supportConfig.supportEmail.isNotBlank() ||
        supportConfig.whatsappNumber.isNotBlank() ||
        supportConfig.phoneNumber.isNotBlank() ||
        supportConfig.telegramLink.isNotBlank()

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Contact & Support",
                subtitle = "EDUSANGAM Helpdesk",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isSuperAdmin && onEditSupportConfig != null) {
                Button(
                    onClick = onEditSupportConfig,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("support_admin_edit_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Gmail, WhatsApp & Support Contacts (Admin)", fontWeight = FontWeight.Bold)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.SupportAgent, contentDescription = null, tint = GoldDark)
                        Text("Official EDUSANGAM Support", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("University of Allahabad • Prayagraj, Uttar Pradesh, India", style = MaterialTheme.typography.bodySmall, color = GoldDark)

                    if (supportConfig.supportHours.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = RoyalBluePrimary, modifier = Modifier.size(16.dp))
                            Text(supportConfig.supportHours, style = MaterialTheme.typography.labelMedium, color = NavyDeep)
                        }
                    }

                    Text(
                        text = supportConfig.supportNote.ifBlank {
                            "For payment verification queries, include your unique Transaction ID (TXN_EDS_...) and UTR reference number from Payment History."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (copiedLabel != null) {
                        Surface(color = SuccessContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Copied $copiedLabel!",
                                style = MaterialTheme.typography.labelMedium,
                                color = SuccessGreen,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    if (!hasAnyContact) {
                        Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isSuperAdmin) {
                                    "Tap 'Edit Gmail, WhatsApp & Support Contacts' above to add your WhatsApp number, Gmail, or Phone so students can contact you directly."
                                } else {
                                    "Direct support contact details will appear here once updated by EDUSANGAM."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyDeep,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // WhatsApp Contact Card
                    if (supportConfig.whatsappNumber.isNotBlank()) {
                        SupportChannelRow(
                            icon = Icons.Default.Chat,
                            tint = SuccessGreen,
                            title = "WhatsApp Support",
                            value = supportConfig.whatsappNumber,
                            actionLabel = "Chat",
                            onAction = {
                                val digits = supportConfig.whatsappNumber.filter { it.isDigit() }
                                val waNum = if (digits.length == 10) "91$digits" else digits
                                val uri = Uri.parse("https://wa.me/$waNum?text=${Uri.encode("Hello EDUSANGAM Support, I need help with:")}")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(supportConfig.whatsappNumber))
                                copiedLabel = "WhatsApp number"
                            }
                        )
                    }

                    // Gmail / Email Contact Card
                    if (supportConfig.supportEmail.isNotBlank()) {
                        SupportChannelRow(
                            icon = Icons.Default.Email,
                            tint = RoyalBluePrimary,
                            title = "Email / Gmail Support",
                            value = supportConfig.supportEmail,
                            actionLabel = "Email",
                            onAction = {
                                val uri = Uri.parse("mailto:${supportConfig.supportEmail}?subject=${Uri.encode("EDUSANGAM Support Query")}")
                                runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(supportConfig.supportEmail))
                                copiedLabel = "support email"
                            }
                        )
                    }

                    // Phone Call Contact Card
                    if (supportConfig.phoneNumber.isNotBlank()) {
                        SupportChannelRow(
                            icon = Icons.Default.Call,
                            tint = NavyPrimary,
                            title = "Phone Support",
                            value = supportConfig.phoneNumber,
                            actionLabel = "Call",
                            onAction = {
                                val uri = Uri.parse("tel:${supportConfig.phoneNumber}")
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri)) }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(supportConfig.phoneNumber))
                                copiedLabel = "phone number"
                            }
                        )
                    }

                    // Telegram Contact Card
                    if (supportConfig.telegramLink.isNotBlank()) {
                        SupportChannelRow(
                            icon = Icons.Default.Send,
                            tint = RoyalBluePrimary,
                            title = "Telegram Community / Help",
                            value = supportConfig.telegramLink,
                            actionLabel = "Open",
                            onAction = {
                                val link = supportConfig.telegramLink.trim()
                                val normalized = if (link.startsWith("http", ignoreCase = true)) link
                                else "https://t.me/${link.removePrefix("@")}"
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized))) }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(supportConfig.telegramLink))
                                copiedLabel = "Telegram link"
                            }
                        )
                    }
                }
            }

            if (isSignedIn) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Request Single-Device Reset", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Planning to switch to a new Android phone? Submit a request here. Only the EDUSANGAM Super Admin can authorize device resets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!feedbackMessage.isNullOrBlank()) {
                            Surface(color = GoldContainerLight, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(feedbackMessage, style = MaterialTheme.typography.bodySmall, color = NavyDeep, modifier = Modifier.padding(10.dp))
                            }
                        }
                        OutlinedTextField(
                            value = resetReason,
                            onValueChange = { resetReason = it },
                            label = { Text("Reason for device reset") },
                            placeholder = { Text("e.g., Switching to a new smartphone") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("support_reset_reason_input")
                        )
                        Button(
                            onClick = {
                                onSubmitDeviceResetRequest(resetReason)
                                resetReason = ""
                            },
                            enabled = !isSubmitting && resetReason.trim().length >= 3,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("support_submit_reset_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            Text("Submit Device Reset Request")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportChannelRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    value: String,
    actionLabel: String,
    onAction: () -> Unit,
    onCopy: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = NavyDeep, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy $title", tint = NavyPrimary, modifier = Modifier.size(18.dp))
            }
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = PureWhite),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
