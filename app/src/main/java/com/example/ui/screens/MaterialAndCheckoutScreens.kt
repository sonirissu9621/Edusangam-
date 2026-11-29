package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.UpiQrManager
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.StudyMaterial
import com.example.payment.CashfreePaymentManager
import com.example.payment.findActivity
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.PremiumPriceBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.TransactionStatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimestamp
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
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningContainer
import com.example.viewmodel.CheckoutUiState

/**
 * Screen 12: Premium PDF Details Screen (Individual Paid Product).
 */
@Composable
fun PremiumPdfDetailsScreen(
    material: StudyMaterial?,
    subjectName: String,
    programmeName: String,
    isUnlocked: Boolean,
    isSuperAdmin: Boolean,
    onBuyNow: () -> Unit,
    onReadInApp: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Study Material Details",
                subtitle = programmeName,
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (material == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp)) {
                EmptyAcademicState(
                    title = "Study Material Not Found",
                    description = "This PDF may have been unpublished or removed by the Super Admin."
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Premium Header Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                material.isPyq && material.examYear.isNotBlank() -> "${subjectName.ifBlank { "PYQ" }} • Exam ${material.examYear}"
                                material.isPyq -> "${subjectName.ifBlank { "Previous Year Paper" }} • PYQ"
                                else -> subjectName.ifBlank { "Individual Paid PDF" }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = GoldLight
                        )
                        if (material.isFreeAccess) {
                            StatusPill(
                                text = if (material.isPyq) "100% FREE PYQ" else "FREE",
                                containerColor = PureWhite,
                                contentColor = SuccessGreen
                            )
                        } else {
                            PremiumPriceBadge(priceInr = material.priceInr, unlocked = isUnlocked)
                        }
                    }
                    Text(
                        text = material.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PureWhite
                    )
                    if (material.description.isNotBlank()) {
                        Text(
                            text = material.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                    HorizontalDivider(color = PureWhite.copy(alpha = 0.25f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetaMetric("Pages", "${material.pageCount}")
                        MetaMetric("File Size", formatFileSize(material.fileSizeBytes))
                        MetaMetric(
                            if (material.isFreeAccess) "Access" else "Individual Price",
                            if (material.isFreeAccess) "FREE (₹0)" else "₹${material.priceInr}"
                        )
                    }
                }
            }

            // Protection & Licensing Notice
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (material.isFreeAccess) "Free Previous Year Question Paper" else "Protected In-App Reading License",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (material.isFreeAccess) {
                        LicenseBullet(Icons.Default.CheckCircle, "100% Free for all University of Allahabad students — no UPI payment needed.")
                        LicenseBullet(Icons.Default.MenuBook, "Tap below to open and read cleanly inside EDUSANGAM.")
                    } else {
                        LicenseBullet(Icons.Default.Lock, "Individual PDF purchase: Buying this PDF unlocks ONLY this specific study material.")
                        LicenseBullet(Icons.Default.QrCodeScanner, "Secure Cashfree Payment Gateway checkout (UPI, QR, and supported payment methods) verified on the backend.")
                        LicenseBullet(Icons.Default.Security, "Secure in-app reader only: Stored in private backend vault with no public URL or download/print export.")
                        LicenseBullet(Icons.Default.VerifiedUser, "User-specific visible watermark applied dynamically to every page.")
                        LicenseBullet(Icons.Default.PhonelinkLock, "Bound to your single registered Android device.")
                    }
                }
            }

            // Primary Action CTA
            if (material.isFreeAccess || isUnlocked || isSuperAdmin) {
                Button(
                    onClick = onReadInApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("read_pdf_now_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = when {
                            material.isFreeAccess -> "Open Free PDF Inside EDUSANGAM"
                            isSuperAdmin && !isUnlocked -> "Preview in Secure Reader (Super Admin)"
                            else -> "Read Inside EDUSANGAM"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
                Button(
                    onClick = onBuyNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("buy_now_pdf_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.ShoppingCart, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Buy Now • ₹${material.priceInr}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaMetric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = GoldLight.copy(alpha = 0.8f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = PureWhite, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LicenseBullet(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = GoldDark, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Screen 13: Buy Now / Individual PDF Checkout Screen — Cashfree PG (Cloudflare Worker verified)
 * with optional manual UPI/QR fallback. Never simulates fake payment success!
 */
@Composable
fun CheckoutScreen(
    material: StudyMaterial?,
    subjectName: String,
    programmeName: String,
    alreadyOwned: Boolean,
    gatewayConfig: PaymentGatewayConfig,
    checkoutState: CheckoutUiState,
    activeTransaction: PaymentTransaction? = null,
    onCreateOrder: () -> Unit,
    onRetryOrder: () -> Unit = onCreateOrder,
    onVerifyCashfreeOrder: (orderId: String) -> Unit = {},
    onCashfreeLaunchError: (orderId: String, message: String) -> Unit = { _, _ -> },
    onSubmitReference: (transactionId: String, reference: String) -> Unit,
    onOpenPdfReader: (String) -> Unit = {},
    onOpenLibrary: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var utrInput by remember { mutableStateOf("") }
    var copiedUpi by remember { mutableStateOf(false) }
    var upiLaunchFeedback by remember { mutableStateOf<String?>(null) }

    val hasUpiId = gatewayConfig.upiMerchantHandle.isNotBlank()
    val hasCustomQr = gatewayConfig.qrImageBase64.isNotBlank()
    val isCashfreeActive = gatewayConfig.cashfreeEnabled && gatewayConfig.effectivePaymentWorkerUrl.startsWith("https://")
    val isCheckoutReady = isCashfreeActive || (gatewayConfig.enabled && (hasUpiId || hasCustomQr))

    // Default to Exact-Amount Dynamic UPI QR whenever UPI ID is set so exact ₹ price auto-fills on scan!
    var preferCustomQr by remember(hasCustomQr, hasUpiId) {
        mutableStateOf(!hasUpiId && hasCustomQr)
    }

    val customQrBitmap = remember(gatewayConfig.qrImageBase64) {
        UpiQrManager.decodeBase64ToBitmap(gatewayConfig.qrImageBase64)
    }

    // Auto-create or restore pending order immediately when checkout opens
    LaunchedEffect(material?.id, isCheckoutReady, alreadyOwned) {
        if (material != null && isCheckoutReady && !alreadyOwned &&
            checkoutState.activeTransactionId == null && !checkoutState.isProcessing
        ) {
            onCreateOrder()
        }
    }

    // Launch UPI app via ActivityResult so any returned ApprovalRefNo/UTR is auto-filled in the UTR box!
    val upiAppLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val rawResponse = result.data?.getStringExtra("response")
            ?: result.data?.getStringExtra("Status")
        val parsed = UpiQrManager.parseUpiActivityResponse(rawResponse)
        if (!parsed.utrOrRef.isNullOrBlank() && utrInput.isBlank()) {
            utrInput = parsed.utrOrRef
            upiLaunchFeedback = "UPI Ref/UTR detected (${parsed.utrOrRef}). Please tap 'Submit UTR for Verification' below."
        } else if (parsed.status == "SUCCESS") {
            upiLaunchFeedback = "Payment completed! Please paste your 12-digit UTR number from your UPI receipt below and tap Submit."
        } else {
            upiLaunchFeedback = "Returned from UPI app. If you completed the ₹${material?.priceInr ?: 0} payment, enter your 12-digit UTR number below."
        }
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = if (isCashfreeActive) "Cashfree Checkout" else "UPI & QR Checkout",
                subtitle = "Individual PDF Purchase",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (material == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(20.dp)) {
                EmptyAcademicState(title = "Product Unavailable", description = "Selected PDF could not be found.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Order Summary Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f))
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
                        Text("Order Summary", style = MaterialTheme.typography.titleMedium)
                        StatusPill(
                            text = if (isCashfreeActive) "CASHFREE PG" else "UPI / QR",
                            containerColor = GoldContainerLight,
                            contentColor = NavyDeep,
                            icon = Icons.Default.Security
                        )
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = NavyPrimary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(material.title, style = MaterialTheme.typography.titleSmall)
                            Text("$programmeName • $subjectName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("₹${material.priceInr}", style = MaterialTheme.typography.titleLarge, color = NavyDeep, fontWeight = FontWeight.Bold)
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Payable (INR)", style = MaterialTheme.typography.titleSmall)
                        Text("₹${material.priceInr}", style = MaterialTheme.typography.titleLarge, color = GoldDark, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (alreadyOwned) {
                Surface(color = SuccessContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (activeTransaction?.isSuccessful == true) "Payment Successful & PDF Unlocked!" else "Already Purchased & Unlocked",
                            style = MaterialTheme.typography.titleMedium,
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Your purchase of '${material.title}' is verified on the backend and recorded in Firestore. Tap below to open it immediately inside EDUSANGAM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                        Button(
                            onClick = { onOpenPdfReader(material.id) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkout_open_unlocked_pdf_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                        ) {
                            Icon(Icons.Default.MenuBook, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("View Unlocked PDF Now")
                        }
                        OutlinedButton(
                            onClick = onOpenLibrary,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text("Go to My Library")
                        }
                    }
                }
                return@Column
            }

            if (activeTransaction?.isSuccessful == true) {
                Surface(color = IceBlueMist, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = RoyalBluePrimary, strokeWidth = 2.dp)
                            Text(
                                text = "Payment Verified — Syncing Library Access…",
                                style = MaterialTheme.typography.titleMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Backend payment verification succeeded. Waiting for your Firestore purchase entitlement to sync before unlocking '${material.title}'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                        OutlinedButton(
                            onClick = { onVerifyCashfreeOrder(activeTransaction.id) },
                            enabled = !checkoutState.isVerifyingBackend,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("Refresh Verification Status")
                        }
                    }
                }
                return@Column
            }

            if (activeTransaction?.isFailedLike == true) {
                Surface(color = ErrorContainerLight, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (activeTransaction.status == "EXPIRED") "Payment Order Expired" else "Payment Failed",
                            style = MaterialTheme.typography.titleMedium,
                            color = ErrorCrimson,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeTransaction.failureReason.ifBlank {
                                "Your payment could not be confirmed on the backend. No PDF was unlocked. You can safely retry below."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyDeep
                        )
                        Button(
                            onClick = onRetryOrder,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkout_retry_payment_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            Text("Retry Payment • ₹${material.priceInr}")
                        }
                    }
                }
                return@Column
            }

            // Accepted Payment Mode Banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (isCashfreeActive) Icons.Default.VerifiedUser else Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = GoldDark
                        )
                        Text(
                            if (isCashfreeActive) "Cashfree Secure Payment Gateway" else "UPI & QR Scanner Payment",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text(
                        text = if (isCheckoutReady) {
                            gatewayConfig.paymentInstructions.ifBlank {
                                if (isCashfreeActive) {
                                    "Pay securely through Cashfree Checkout (UPI, QR, Cards, NetBanking). Your PDF unlocks automatically once verified on the backend."
                                } else {
                                    "Scan the official QR code or pay via any UPI app (GPay, PhonePe, Paytm, BHIM), then submit your 12-digit UTR number below."
                                }
                            }
                        } else {
                            "Payment checkout has not been activated yet by the EDUSANGAM Super Admin. Please check back shortly."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = IceBlueMist,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BlueBorderSoft),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isCashfreeActive) {
                                "Backend-Verified Unlock: Orders are created & verified strictly on EduSangam's Cloudflare Worker + Cashfree PG server (${gatewayConfig.effectiveCashfreeEnvironment})."
                            } else {
                                "Supported Apps: GPay • PhonePe • Paytm • BHIM • Any UPI App"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalBlueDeep,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            if (!checkoutState.message.isNullOrBlank()) {
                Surface(
                    color = if (checkoutState.isError) ErrorContainerLight else IceBlueMist,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = checkoutState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (checkoutState.isError) ErrorCrimson else NavyDeep,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Step 1: Create Unique Order ID
            if (checkoutState.activeTransactionId == null) {
                Button(
                    onClick = onCreateOrder,
                    enabled = !checkoutState.isProcessing && isCheckoutReady,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("checkout_initiate_payment_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (checkoutState.isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                    } else {
                        Icon(if (isCashfreeActive) Icons.Default.ShoppingCart else Icons.Default.QrCode2, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                !isCheckoutReady -> "Payment Gateway Not Configured Yet"
                                isCashfreeActive -> "Create Cashfree Order • ₹${material.priceInr}"
                                else -> "Proceed to UPI / QR Scanner • ₹${material.priceInr}"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (checkoutState.isCashfreeOrder) {
                val orderId = checkoutState.activeTransactionId
                val sessionId = checkoutState.paymentSessionId ?: activeTransaction?.paymentSessionId.orEmpty()
                val cfEnv = checkoutState.cfEnvironment.ifBlank { activeTransaction?.cfEnvironment.orEmpty() }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.5.dp, RoyalBluePrimary)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StatusPill(
                            text = if (checkoutState.isVerifyingBackend) "VERIFYING ON SERVER…" else "CASHFREE PG • $cfEnv",
                            containerColor = WarningContainer,
                            contentColor = WarningAmber
                        )
                        Text(
                            text = "Pay Securely via Cashfree • ₹${material.priceInr}",
                            style = MaterialTheme.typography.titleMedium,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Order: $orderId • Ref: ${checkoutState.paymentReference ?: activeTransaction?.paymentReference.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldDark,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                val hostActivity = context.findActivity()
                                if (hostActivity == null) {
                                    onCashfreeLaunchError(orderId, "Unable to access Activity context for Cashfree checkout.")
                                } else {
                                    CashfreePaymentManager.launchWebCheckout(
                                        activity = hostActivity,
                                        orderId = orderId,
                                        paymentSessionId = sessionId,
                                        environment = cfEnv
                                    ).onFailure { err ->
                                        onCashfreeLaunchError(
                                            orderId,
                                            err.localizedMessage ?: "Failed to launch Cashfree SDK."
                                        )
                                    }
                                }
                            },
                            enabled = !checkoutState.isProcessing && !checkoutState.isVerifyingBackend && sessionId.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("launch_cashfree_sdk_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (checkoutState.isVerifyingBackend) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Verifying Payment on Server…")
                            } else {
                                Icon(Icons.Default.Security, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Pay Now via Cashfree • ₹${material.priceInr}", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = { onVerifyCashfreeOrder(orderId) },
                            enabled = !checkoutState.isVerifyingBackend,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("verify_cashfree_order_button")
                        ) {
                            Text("Verify Payment Status")
                        }

                        Surface(
                            color = IceBlueMist,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Your PDF unlocks strictly after server-side Cashfree verification or signed webhook confirmation — never from an unverified client callback.",
                                style = MaterialTheme.typography.bodySmall,
                                color = RoyalBlueDeep,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onRetryOrder,
                            enabled = !checkoutState.isProcessing && !checkoutState.isVerifyingBackend,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text("Create Fresh Payment Order")
                        }
                    }
                }
            } else {
                // Step 2: Live UPI QR Scanner + Direct UPI App Pay + 12-Digit UTR Submission
                val txnId = checkoutState.activeTransactionId
                val upiPaymentUri = remember(gatewayConfig.upiMerchantHandle, gatewayConfig.merchantName, material.priceInr, txnId) {
                    if (hasUpiId) {
                        UpiQrManager.buildUpiPaymentUri(
                            upiId = gatewayConfig.upiMerchantHandle,
                            merchantName = gatewayConfig.merchantName,
                            amountInr = material.priceInr,
                            transactionId = txnId,
                            note = "EDUSANGAM ${material.title}"
                        )
                    } else null
                }
                val dynamicQrBitmap = remember(upiPaymentUri) {
                    upiPaymentUri?.let { UpiQrManager.generateQrBitmap(it.toString(), sizePx = 600) }
                }

                // QR Scanner Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.5.dp, GoldPrimary)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Step 1: Scan QR or Pay via UPI",
                            style = MaterialTheme.typography.titleMedium,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Order ID: $txnId",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldDark
                        )

                        // If Admin provided both Custom QR photo AND UPI ID, allow switching between them
                        if (hasCustomQr && hasUpiId) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = preferCustomQr,
                                    onClick = { preferCustomQr = true },
                                    label = { Text("Merchant QR") }
                                )
                                FilterChip(
                                    selected = !preferCustomQr,
                                    onClick = { preferCustomQr = false },
                                    label = { Text("Exact ₹${material.priceInr} QR") }
                                )
                            }
                        }

                        val activeQrBitmap = if (preferCustomQr && customQrBitmap != null) customQrBitmap else (dynamicQrBitmap ?: customQrBitmap)
                        if (activeQrBitmap != null) {
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(2.dp, NavyDeep.copy(alpha = 0.15f)),
                                shadowElevation = 2.dp
                            ) {
                                Image(
                                    bitmap = activeQrBitmap.asImageBitmap(),
                                    contentDescription = "Official EDUSANGAM UPI QR Scanner Code",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(230.dp)
                                        .padding(10.dp)
                                        .testTag("upi_qr_code_image")
                                )
                            }
                            Text(
                                text = "Payee: ${gatewayConfig.merchantName} • Amount: ₹${material.priceInr}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }

                        // Official UPI ID with One-Tap Copy
                        if (hasUpiId) {
                            Surface(
                                color = GoldContainerLight,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Official UPI ID", style = MaterialTheme.typography.labelSmall, color = GoldDark)
                                        Text(
                                            text = gatewayConfig.upiMerchantHandle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = NavyDeep,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(gatewayConfig.upiMerchantHandle))
                                            copiedUpi = true
                                        },
                                        modifier = Modifier.testTag("copy_upi_id_button")
                                    ) {
                                        Icon(
                                            imageVector = if (copiedUpi) Icons.Default.CheckCircle else Icons.Default.ContentCopy,
                                            contentDescription = "Copy Official UPI ID",
                                            tint = if (copiedUpi) SuccessGreen else NavyDeep
                                        )
                                    }
                                }
                            }
                            if (copiedUpi) {
                                Text("UPI ID copied to clipboard!", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                            }
                        }

                        // One-Tap Open Installed UPI App with EXACT ₹ Price Pre-Filled
                        if (upiPaymentUri != null) {
                            val launchUpi: (String?) -> Unit = { targetPkg ->
                                val baseIntent = Intent(Intent.ACTION_VIEW, upiPaymentUri)
                                if (targetPkg != null) {
                                    baseIntent.setPackage(targetPkg)
                                    val launchedDirect = runCatching {
                                        upiAppLauncher.launch(baseIntent)
                                        true
                                    }.getOrDefault(false)
                                    if (!launchedDirect) {
                                        val chooser = Intent.createChooser(
                                            Intent(Intent.ACTION_VIEW, upiPaymentUri),
                                            "Pay ₹${material.priceInr} with UPI App"
                                        )
                                        runCatching {
                                            upiAppLauncher.launch(chooser)
                                            upiLaunchFeedback = "Selected app not found; opened available UPI apps with ₹${material.priceInr} pre-filled."
                                        }.onFailure {
                                            upiLaunchFeedback = "No UPI app found on this phone. Please scan the QR code above or pay ₹${material.priceInr} to ${gatewayConfig.upiMerchantHandle}."
                                        }
                                    } else {
                                        upiLaunchFeedback = "Opened UPI app with ₹${material.priceInr} pre-filled. After paying, submit your 12-digit UTR below."
                                    }
                                } else {
                                    val chooser = Intent.createChooser(baseIntent, "Pay ₹${material.priceInr} with UPI App")
                                    runCatching {
                                        upiAppLauncher.launch(chooser)
                                        upiLaunchFeedback = "Opened UPI app with ₹${material.priceInr} pre-filled. After paying, submit your 12-digit UTR below."
                                    }.onFailure {
                                        upiLaunchFeedback = "No UPI app found on this device. Please scan the QR code above or pay ₹${material.priceInr} to ${gatewayConfig.upiMerchantHandle}."
                                    }
                                }
                            }

                            Button(
                                onClick = { launchUpi(null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("launch_upi_app_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Pay Exact ₹${material.priceInr} via Any UPI App", fontWeight = FontWeight.Bold)
                            }

                            // Quick 1-Tap Direct UPI App Buttons (Exact ₹ Pre-Filled)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { launchUpi("com.phonepe.app") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("PhonePe", style = MaterialTheme.typography.labelMedium) }
                                OutlinedButton(
                                    onClick = { launchUpi("com.google.android.apps.nbu.paisa.user") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("GPay", style = MaterialTheme.typography.labelMedium) }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { launchUpi("net.one97.paytm") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("Paytm", style = MaterialTheme.typography.labelMedium) }
                                OutlinedButton(
                                    onClick = { launchUpi("in.org.npci.upiapp") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("BHIM", style = MaterialTheme.typography.labelMedium) }
                            }
                        }

                        if (!upiLaunchFeedback.isNullOrBlank()) {
                            Text(
                                text = upiLaunchFeedback!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Step 3: Submit 12-Digit UPI UTR Reference for Verification
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, RoyalBluePrimary)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Step 2: Submit 12-Digit UPI UTR Number (Required)", style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                        Text(
                            text = "After paying ₹${material.priceInr}, copy the 12-digit UTR / UPI Transaction ID from your GPay, PhonePe, Paytm, or BHIM receipt and paste it below so Admin can verify & unlock your PDF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = utrInput,
                            onValueChange = { utrInput = it },
                            label = { Text("12-Digit UPI UTR / Reference Number *") },
                            placeholder = { Text("e.g., 432189765432") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotBlank()) utrInput = pasted
                                    }
                                ) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste UTR from clipboard", tint = RoyalBluePrimary)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("payment_reference_input")
                        )
                        Button(
                            onClick = { onSubmitReference(txnId, utrInput) },
                            enabled = !checkoutState.isProcessing && utrInput.trim().length >= 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("submit_payment_verification_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            if (checkoutState.isProcessing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text("I Have Paid ₹${material.priceInr} • Submit UTR")
                            }
                        }
                        Text(
                            text = "Security Policy: Your PDF unlocks immediately in My Library once your UPI UTR is verified by EDUSANGAM Admin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Screen 14: Payment Status Screen (Live synced with Firestore transaction record).
 */
@Composable
fun PaymentStatusScreen(
    transactionId: String,
    transaction: PaymentTransaction?,
    isPurchaseUnlocked: Boolean = false,
    isSubmittingUtr: Boolean = false,
    utrErrorMessage: String? = null,
    onSubmitPendingUtr: ((String) -> Unit)? = null,
    onVerifyCashfreeStatus: ((orderId: String) -> Unit)? = null,
    onRetryPayment: ((materialId: String) -> Unit)? = null,
    onOpenPdfReader: (materialId: String) -> Unit,
    onOpenMyLibrary: () -> Unit,
    onOpenPaymentHistory: () -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var pendingUtrInput by remember(transactionId) { mutableStateOf("") }
    val status = transaction?.status ?: "PENDING"
    val isCashfreeTxn = transaction?.cashfreeOrderId?.isNotBlank() == true ||
        transaction?.paymentSessionId?.isNotBlank() == true ||
        transaction?.gatewayProvider?.contains("Cashfree", ignoreCase = true) == true
    val (icon, bg, fg, heading, subtitle) = when (status) {
        "VERIFIED", "SUCCESS" -> if (isPurchaseUnlocked) {
            StatusVisuals(
                Icons.Default.CheckCircle,
                SuccessContainer,
                SuccessGreen,
                "Payment Successful & PDF Unlocked!",
                "Your individual PDF license has been verified on the backend and added to My Purchases & My Library."
            )
        } else {
            StatusVisuals(
                Icons.Default.HourglassTop,
                IceBlueMist,
                RoyalBluePrimary,
                "Payment Verified — Syncing Purchase Access",
                "Backend verification succeeded. Waiting for Firestore purchase entitlement confirmation before unlocking this PDF."
            )
        }
        "EXPIRED" -> StatusVisuals(
            Icons.Default.Error,
            WarningContainer,
            ErrorCrimson,
            "Payment Order Expired",
            transaction?.failureReason?.ifBlank { "This payment session expired before payment was completed. Please retry to generate a new order." }
                ?: "Payment session expired."
        )
        "FAILED", "CANCELLED" -> StatusVisuals(
            Icons.Default.Error,
            ErrorContainerLight,
            ErrorCrimson,
            "Payment Not Verified",
            transaction?.failureReason?.ifBlank { "Payment could not be verified or was cancelled. No PDF was unlocked. You may retry below." }
                ?: "Payment failed or was cancelled."
        )
        "PENDING" -> StatusVisuals(
            Icons.Default.HourglassTop,
            WarningContainer,
            WarningAmber,
            if (isCashfreeTxn) "Awaiting Backend Cashfree Confirmation" else "Submit Your 12-Digit UPI UTR",
            if (isCashfreeTxn) {
                "Order $transactionId is waiting for server-side Cashfree verification. Once confirmed, your PDF unlocks automatically."
            } else {
                "Order $transactionId is waiting for your 12-digit UPI UTR / Reference Number. Submit it below so Admin can verify your payment and unlock the PDF."
            }
        )
        else -> StatusVisuals(
            Icons.Default.HourglassTop,
            WarningContainer,
            WarningAmber,
            "Awaiting Payment Verification",
            "Your payment reference has been recorded under $transactionId. Once verified, this PDF unlocks automatically in My Library."
        )
    }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Payment Status",
                subtitle = transactionId,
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
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = status, tint = fg, modifier = Modifier.size(44.dp))
            }
            Text(heading, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (status == "PENDING" && isCashfreeTxn && onVerifyCashfreeStatus != null) {
                Button(
                    onClick = { onVerifyCashfreeStatus(transactionId) },
                    enabled = !isSubmittingUtr,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("status_verify_cashfree_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                ) {
                    Text("Refresh / Verify Cashfree Status")
                }
            }

            // Allow submitting UTR directly here ONLY for manual UPI orders (never for Cashfree PG orders!)
            if (status == "PENDING" && !isCashfreeTxn && onSubmitPendingUtr != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, RoyalBluePrimary)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Enter Your 12-Digit UPI UTR Number", style = MaterialTheme.typography.titleSmall, color = NavyDeep, fontWeight = FontWeight.Bold)
                        if (!utrErrorMessage.isNullOrBlank()) {
                            Text(utrErrorMessage, style = MaterialTheme.typography.bodySmall, color = ErrorCrimson)
                        }
                        OutlinedTextField(
                            value = pendingUtrInput,
                            onValueChange = { pendingUtrInput = it },
                            label = { Text("12-Digit UPI UTR / Reference *") },
                            placeholder = { Text("e.g., 432189765432") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotBlank()) pendingUtrInput = pasted
                                    }
                                ) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste UTR", tint = RoyalBluePrimary)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onSubmitPendingUtr(pendingUtrInput) },
                            enabled = !isSubmittingUtr && pendingUtrInput.trim().length >= 6,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
                        ) {
                            if (isSubmittingUtr) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text("Submit UTR for Verification")
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Status", style = MaterialTheme.typography.bodySmall)
                        TransactionStatusPill(status)
                    }
                    ReceiptLine("Order / TXN ID", transactionId)
                    if (transaction != null) {
                        ReceiptLine("Study Material", transaction.materialTitle)
                        ReceiptLine("Amount", "₹${transaction.amountInr} (${transaction.currency})")
                        ReceiptLine("Payment Mode", transaction.gatewayProvider.ifBlank { "Cashfree PG" })
                        if (transaction.cfPaymentId.isNotBlank()) {
                            ReceiptLine("Cashfree Payment ID", transaction.cfPaymentId)
                        }
                        if (transaction.gatewayReference.isNotBlank()) {
                            ReceiptLine("Bank / UTR Reference", transaction.gatewayReference)
                        }
                        ReceiptLine("Timestamp", formatTimestamp(transaction.updatedAt ?: transaction.createdAt))
                    }
                }
            }

            if ((status == "VERIFIED" || status == "SUCCESS") && transaction != null && isPurchaseUnlocked) {
                Button(
                    onClick = { onOpenPdfReader(transaction.materialId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("status_read_unlocked_pdf_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen, contentColor = PureWhite)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Unlocked PDF Now")
                }
            } else if ((status == "VERIFIED" || status == "SUCCESS") && transaction != null && isCashfreeTxn && onVerifyCashfreeStatus != null) {
                OutlinedButton(
                    onClick = { onVerifyCashfreeStatus(transactionId) },
                    enabled = !isSubmittingUtr,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Refresh Purchase Entitlement")
                }
            } else if ((status == "FAILED" || status == "EXPIRED" || status == "CANCELLED") &&
                transaction != null && onRetryPayment != null
            ) {
                Button(
                    onClick = { onRetryPayment(transaction.materialId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("status_retry_payment_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDeep)
                ) {
                    Text("Retry Payment • ₹${transaction.amountInr}", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = onOpenMyLibrary,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite)
            ) {
                Text("Go to My Library")
            }
            OutlinedButton(
                onClick = onOpenPaymentHistory,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text("View Payment History")
            }
        }
    }
}

private data class StatusVisuals(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val heading: String,
    val subtitle: String
)

@Composable
private fun ReceiptLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
    }
}
