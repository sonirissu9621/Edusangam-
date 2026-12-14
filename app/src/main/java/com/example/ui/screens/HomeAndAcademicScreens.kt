package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AcademicYear
import com.example.model.AccessLevel
import com.example.model.EduSangamConstants
import com.example.model.Programme
import com.example.model.Semester
import com.example.model.StudyMaterial
import com.example.model.Subject
import com.example.model.University
import com.example.model.UserPurchase
import com.example.ui.components.ComingSoonNoticeCard
import com.example.ui.components.EduSangamLogoImage
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.EmptyAcademicState
import com.example.ui.components.PremiumPriceBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.SuperAdminBanner
import com.example.ui.components.formatFileSize
import com.example.ui.theme.BlueBorderSoft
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
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WhiteBlueCardBrush
import com.example.ui.theme.WhiteBlueSubtleCanvasBrush

/**
 * Screen 5: Home Dashboard — Premium EdTech mobile hub.
 */
@Composable
fun HomeDashboardScreen(
    accessLevel: AccessLevel,
    userName: String?,
    purchases: List<UserPurchase>,
    materialsCount: Int,
    pyqCount: Int = 0,
    unreadNotificationCount: Int = 0,
    onOpenNotifications: () -> Unit = {},
    onOpenMyPurchases: () -> Unit = {},
    onOpenUniversityOfAllahabad: () -> Unit,
    onOpenBaProgramme: () -> Unit,
    onOpenBscProgramme: () -> Unit,
    onOpenFreePyqs: () -> Unit,
    showBaFreeLibrary: Boolean = false,
    freeLibrarySubjectCount: Int = 0,
    freeLibraryMaterialCount: Int = 0,
    onOpenBaFreeLibrary: () -> Unit = {},
    onOpenAuResults: () -> Unit = {},
    onOpenAppGuide: () -> Unit = {},
    onOpenMyLibrary: () -> Unit,
    onOpenComingSoon: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenSuperAdmin: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WhiteBlueSubtleCanvasBrush),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Greeting Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EduSangamLogoImage(size = 48.dp)
                    Column {
                        Text(
                            text = stringResource(R.string.brand_wordmark),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = when (accessLevel) {
                                AccessLevel.SUPER_ADMIN -> "Welcome, ${userName ?: "Owner"} • Super Admin"
                                AccessLevel.REGISTERED_USER -> "Welcome back, ${userName ?: "Scholar"}"
                                AccessLevel.GUEST -> "Guest Explorer • Learn • Connect • Grow"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (accessLevel == AccessLevel.GUEST) {
                    Button(
                        onClick = onOpenSignIn,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("home_sign_in_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary, contentColor = PureWhite),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Sign In")
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.testTag("student_notification_bell_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadNotificationCount > 0) {
                                        Badge {
                                            Text(
                                                text = if (unreadNotificationCount > 99) "99+" else "$unreadNotificationCount"
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = "Notifications",
                                    tint = RoyalBlueDeep
                                )
                            }
                        }
                        StatusPill(
                            text = if (accessLevel == AccessLevel.SUPER_ADMIN) "OWNER" else "VERIFIED",
                            containerColor = SkyBlueLight,
                            contentColor = RoyalBlueDeep,
                            icon = Icons.Default.Verified
                        )
                    }
                }
            }
        }

        // Super Admin quick banner (strictly visible ONLY to verified Super Admin)
        if (accessLevel == AccessLevel.SUPER_ADMIN) {
            item {
                SuperAdminBanner(onOpenDashboard = onOpenSuperAdmin)
            }
        }

        // Hero Banner: University of Allahabad
        item {
            Card(
                onClick = onOpenUniversityOfAllahabad,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .testTag("hero_uoa_card"),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.5.dp, GoldPrimary.copy(alpha = 0.65f))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_campus_1795113950292),
                        contentDescription = stringResource(R.string.content_desc_campus_hero),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        RoyalBlueDeep.copy(alpha = 0.88f),
                                        RoyalBluePrimary.copy(alpha = 0.62f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(
                            text = "FIRST RELEASE • ACTIVE",
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep,
                            icon = Icons.Default.AccountBalance
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.uoa_name),
                                style = MaterialTheme.typography.headlineMedium,
                                color = PureWhite
                            )
                            Text(
                                text = stringResource(R.string.uoa_location),
                                style = MaterialTheme.typography.bodySmall,
                                color = GoldLight
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Browse BA & B.Sc. Programmes",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PureWhite
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = GoldLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Active Programmes: ONLY BA & B.Sc.
        item {
            SectionHeader(
                title = "Active Programmes",
                subtitle = "University of Allahabad • Individual Paid Subject PDFs"
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProgrammeQuickCard(
                    badge = "BA",
                    title = "Bachelor of Arts",
                    subtitle = "Years • Semesters • Subjects",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_ba_card"),
                    onClick = onOpenBaProgramme
                )
                ProgrammeQuickCard(
                    badge = "B.Sc.",
                    title = "Bachelor of Science",
                    subtitle = "Years • Semesters • Subjects",
                    icon = Icons.Default.Biotech,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_bsc_card"),
                    onClick = onOpenBscProgramme
                )
            }
        }

        // BA-Only Free Study Material Library Card (strictly hidden from B.Sc. students)
        if (showBaFreeLibrary) {
            item {
                BaFreeLibraryEntryCard(
                    subjectCount = freeLibrarySubjectCount,
                    materialCount = freeLibraryMaterialCount,
                    testTag = "home_ba_free_library_card",
                    onClick = onOpenBaFreeLibrary
                )
            }
        }

        // 100% FREE Previous Year Question Papers (PYQ) Banner Card
        item {
            Card(
                onClick = onOpenFreePyqs,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_free_pyq_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.2.dp, SuccessGreen.copy(alpha = 0.55f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFF0A5C36), Color(0xFF15803D))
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
                            .background(PureWhite.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AutoStories, contentDescription = null, tint = PureWhite)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusPill(
                            text = "100% FREE • PYQ",
                            containerColor = PureWhite,
                            contentColor = SuccessGreen
                        )
                        Text(
                            text = "Previous Year Question Papers",
                            style = MaterialTheme.typography.titleMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (pyqCount > 0) "$pyqCount free past exam paper(s) ready to read" else "BA & B.Sc. past exam papers — completely free",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = PureWhite)
                }
            }
        }

        // Dedicated Allahabad University Results Section (Separate from paid materials)
        item {
            Card(
                onClick = onOpenAuResults,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_au_results_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.3.dp, GoldPrimary.copy(alpha = 0.75f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(GoldPrimary.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = stringResource(R.string.home_au_results_title),
                            tint = GoldLight
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusPill(
                            text = "OFFICIAL PORTAL • AU",
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep
                        )
                        Text(
                            text = stringResource(R.string.home_au_results_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.home_au_results_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = GoldLight)
                }
            }
        }

        // App Guide / How to Use EduSangam Card (Reopens the 4-slide Story guide without logging out)
        item {
            Card(
                onClick = onOpenAppGuide,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_app_guide_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, RoyalBluePrimary.copy(alpha = 0.35f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SkyBlueLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = stringResource(R.string.home_app_guide_title),
                            tint = RoyalBlueDeep
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        StatusPill(
                            text = "APP GUIDE • 4 SLIDES",
                            containerColor = GoldContainerLight,
                            contentColor = GoldDark
                        )
                        Text(
                            text = stringResource(R.string.home_app_guide_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.home_app_guide_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateTextSecondary
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = RoyalBluePrimary)
                }
            }
        }

        // My Library & My Purchases Snapshot Cards
        item {
            Card(
                onClick = onOpenMyPurchases,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_my_purchases_card"),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(GoldContainerLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.ShoppingBag, contentDescription = null, tint = GoldDark)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("My Purchases", style = MaterialTheme.typography.titleMedium, color = NavyDeep, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (accessLevel == AccessLevel.GUEST) {
                                "Sign in to view your purchased study PDFs & payment receipts."
                            } else if (purchases.isEmpty()) {
                                "No purchased PDFs yet • Only verified purchases appear here"
                            } else {
                                "${purchases.size} verified PDF purchase(s) • Tap to open or view receipts"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = GoldDark)
                }
            }
        }

        item {
            Card(
                onClick = onOpenMyLibrary,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_library_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SkyBlueLight),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.LibraryBooks, contentDescription = null, tint = RoyalBluePrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("My Protected PDF Library", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (accessLevel == AccessLevel.GUEST) {
                                "Sign in to purchase & read individual protected study PDFs inside EDUSANGAM."
                            } else {
                                "${purchases.size} unlocked PDF(s) ready • $materialsCount published in catalog"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }

        // Coming Soon Banner
        item {
            SectionHeader(
                title = "More Universities & Programmes",
                trailing = {
                    TextButton(
                        onClick = onOpenComingSoon,
                        modifier = Modifier.testTag("home_view_coming_soon_button")
                    ) {
                        Text("View All")
                    }
                }
            )
            ComingSoonNoticeCard(
                title = "B.Com., LL.B., M.A., M.Sc. & Other Universities",
                subtitle = "Expanding across Uttar Pradesh & India"
            )
        }

        // Quick Links: About & Support
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAbout,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_about_button")
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("About Us")
                }
                OutlinedButton(
                    onClick = onOpenSupport,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_support_button")
                ) {
                    Icon(Icons.Default.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Support")
                }
            }
        }
    }
}

@Composable
private fun ProgrammeQuickCard(
    badge: String,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, BlueBorderSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(WhiteBlueCardBrush)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = RoyalBluePrimary, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Icon(icon, contentDescription = null, tint = RoyalBluePrimary)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = NavyDeep)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SlateTextSecondary)
        }
    }
}

/**
 * Screen 6: University of Allahabad Detail Screen.
 */
@Composable
fun UniversityOfAllahabadScreen(
    programmes: List<Programme>,
    onOpenProgramme: (Programme) -> Unit,
    onOpenBaDefault: () -> Unit,
    onOpenBscDefault: () -> Unit,
    onOpenComingSoon: () -> Unit,
    onBack: () -> Unit
) {
    val uoaProgs = programmes.filter { it.universityId == EduSangamConstants.UOA_UNIVERSITY_ID }
    val activeProgs = uoaProgs.filter { it.active && !it.comingSoon }
    val upcomingProgs = uoaProgs.filter { it.comingSoon || !it.active }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = stringResource(R.string.uoa_name),
                subtitle = stringResource(R.string.uoa_location),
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
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill("ACTIVE • FIRST RELEASE", PureWhite, RoyalBlueDeep, Icons.Default.Verified)
                        Text(
                            text = "University of Allahabad",
                            style = MaterialTheme.typography.headlineMedium,
                            color = PureWhite
                        )
                        Text(
                            text = "Prayagraj, Uttar Pradesh, India",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GoldLight
                        )
                        Text(
                            text = "First release activates Bachelor of Arts (BA) and Bachelor of Science (B.Sc.) with separate academic structures, admin-managed subjects, and individual paid study material PDFs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Active Degree Programmes",
                    subtitle = "Select your programme to browse Years, Semesters & Subjects"
                )
            }

            if (activeProgs.isEmpty()) {
                item {
                    ProgrammeRowCard(
                        code = "BA",
                        title = "Bachelor of Arts (BA)",
                        description = "Academic Years → Semesters → Subjects → Individual Paid PDFs",
                        onClick = onOpenBaDefault,
                        tag = "uoa_prog_ba"
                    )
                }
                item {
                    ProgrammeRowCard(
                        code = "B.Sc.",
                        title = "Bachelor of Science (B.Sc.)",
                        description = "Academic Years → Semesters → Subjects → Individual Paid PDFs",
                        onClick = onOpenBscDefault,
                        tag = "uoa_prog_bsc"
                    )
                }
            } else {
                items(activeProgs, key = { it.id }) { prog ->
                    ProgrammeRowCard(
                        code = prog.shortCode,
                        title = prog.name,
                        description = prog.description.ifBlank { "Browse academic years, semesters and subjects" },
                        onClick = { onOpenProgramme(prog) },
                        tag = "uoa_prog_${prog.id}"
                    )
                }
            }

            item {
                SectionHeader(title = "Other Programmes at University of Allahabad")
            }

            if (upcomingProgs.isEmpty()) {
                item { ComingSoonNoticeCard("Bachelor of Commerce (B.Com.)", "University of Allahabad") }
                item { ComingSoonNoticeCard("Bachelor of Laws (LL.B.)", "University of Allahabad") }
                item { ComingSoonNoticeCard("Postgraduate (M.A. / M.Sc.)", "University of Allahabad") }
            } else {
                items(upcomingProgs, key = { it.id }) { prog ->
                    ComingSoonNoticeCard(prog.name, "${prog.shortCode} • University of Allahabad")
                }
            }

            item {
                OutlinedButton(
                    onClick = onOpenComingSoon,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("View All Upcoming Universities")
                }
            }
        }
    }
}

@Composable
private fun ProgrammeRowCard(
    code: String,
    title: String,
    description: String,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, BlueBorderSoft)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SkyBlueLight),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.titleMedium,
                    color = RoyalBlueDeep,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = RoyalBluePrimary)
        }
    }
}

/**
 * Screens 7 & 8: Dedicated BA Programme / B.Sc. Programme Screen with Academic Year launcher.
 */
@Composable
fun ProgrammeOverviewScreen(
    programmeId: String,
    programmeTitle: String,
    programmeCode: String,
    years: List<AcademicYear>,
    semesters: List<Semester> = emptyList(),
    accessLevel: AccessLevel,
    onSelectYear: (AcademicYear) -> Unit,
    onViewAllYears: () -> Unit,
    showBaFreeLibrary: Boolean = false,
    freeLibrarySubjectCount: Int = 0,
    freeLibraryMaterialCount: Int = 0,
    onOpenBaFreeLibrary: () -> Unit = {},
    onSignIn: () -> Unit,
    onOpenAdmin: () -> Unit,
    onBack: () -> Unit
) {
    val progYears = years.filter { it.programmeId == programmeId }.sortedBy { it.yearNumber }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = programmeTitle,
                subtitle = "University of Allahabad • $programmeCode",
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
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill("ACTIVE PROGRAMME • $programmeCode", PureWhite, RoyalBlueDeep, Icons.Default.School)
                        Text(programmeTitle, style = MaterialTheme.typography.headlineMedium, color = PureWhite)
                        Text(
                            text = "Select an Academic Year → Semester → Subject to inspect individually priced study material PDFs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            if (programmeId == EduSangamConstants.PROG_BA_ID && showBaFreeLibrary) {
                item {
                    BaFreeLibraryEntryCard(
                        subjectCount = freeLibrarySubjectCount,
                        materialCount = freeLibraryMaterialCount,
                        testTag = "ba_programme_free_library_card",
                        onClick = onOpenBaFreeLibrary
                    )
                }
            }

            item {
                SectionHeader(
                    title = "Academic Years",
                    trailing = {
                        if (progYears.isNotEmpty()) {
                            TextButton(onClick = onViewAllYears) { Text("Year Picker") }
                        }
                    }
                )
            }

            if (accessLevel == AccessLevel.GUEST) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.Lock,
                        title = "Sign In to Browse Live $programmeCode Syllabus & PDF Pricing",
                        description = "University of Allahabad $programmeTitle subjects and individual PDF study materials are dynamically published by EDUSANGAM. Sign in with Google to view live academic years, subjects, and prices.",
                        actionLabel = "Sign In with Google",
                        onAction = onSignIn
                    )
                }
            } else if (progYears.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.CalendarMonth,
                        title = "Academic Years Not Initialized Yet",
                        description = if (accessLevel == AccessLevel.SUPER_ADMIN) {
                            "Use the Super Admin Dashboard to initialize Year 1–3 and Semesters 1–6 for BA & B.Sc., or add custom academic years."
                        } else {
                            "Academic years for $programmeTitle will appear here as soon as they are published by EDUSANGAM."
                        },
                        actionLabel = if (accessLevel == AccessLevel.SUPER_ADMIN) "Open Super Admin CMS" else null,
                        onAction = if (accessLevel == AccessLevel.SUPER_ADMIN) onOpenAdmin else null
                    )
                }
            } else {
                items(progYears, key = { it.id }) { year ->
                    Card(
                        onClick = { onSelectYear(year) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("year_card_${year.id}"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SkyBlueLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Y${year.yearNumber}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = RoyalBlueDeep,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                val visibleTerms = semesters.filter { it.academicYearId == year.id && it.visible }
                                val isAnnual = visibleTerms.size == 1 && (
                                    visibleTerms.first().id.contains("_annual_", ignoreCase = true) ||
                                        visibleTerms.first().name.contains("Annual", ignoreCase = true)
                                    )
                                Text(year.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (isAnnual) "$programmeCode • Annual (No Semesters) — Tap for Subjects"
                                    else "$programmeCode • Tap to choose Semester",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 9: Academic Year Selection Screen.
 */
@Composable
fun AcademicYearSelectionScreen(
    programmeName: String,
    years: List<AcademicYear>,
    onSelectYear: (AcademicYear) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Select Academic Year",
                subtitle = programmeName,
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
            if (years.isEmpty()) {
                item {
                    EmptyAcademicState(
                        title = "No Academic Years Published",
                        description = "The Super Admin has not published academic years for $programmeName yet."
                    )
                }
            } else {
                items(years, key = { it.id }) { year ->
                    Card(
                        onClick = { onSelectYear(year) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("select_year_${year.id}"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = GoldDark)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(year.name, style = MaterialTheme.typography.titleMedium)
                                Text("University of Allahabad • $programmeName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 10: Semester Selection Screen.
 */
@Composable
fun SemesterSelectionScreen(
    programmeName: String,
    yearName: String,
    semesters: List<Semester>,
    onSelectSemester: (Semester) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Select Semester",
                subtitle = "$programmeName • $yearName",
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
            if (semesters.isEmpty()) {
                item {
                    EmptyAcademicState(
                        title = "No Semesters Configured",
                        description = "Semesters for $programmeName ($yearName) can be added from the Super Admin Dashboard."
                    )
                }
            } else {
                items(semesters, key = { it.id }) { sem ->
                    Card(
                        onClick = { onSelectSemester(sem) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("select_semester_${sem.id}"),
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, BlueBorderSoft)
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SkyBlueLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("S${sem.semesterNumber}", style = MaterialTheme.typography.labelLarge, color = RoyalBlueDeep, fontWeight = FontWeight.Bold)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sem.name, style = MaterialTheme.typography.titleMedium)
                                Text("$programmeName • $yearName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 11: Subject Listing & Individual Study Material PDFs Screen.
 * Zero fake/invented subjects — renders strictly what the Super Admin has created & published.
 */
@Composable
fun SubjectListingScreen(
    programmeName: String,
    yearName: String,
    semesterName: String,
    subjects: List<Subject>,
    materials: List<StudyMaterial>,
    ownedMaterialIds: Set<String>,
    isSuperAdmin: Boolean,
    onOpenMaterial: (StudyMaterial) -> Unit,
    onOpenAdmin: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            EduTopAppBar(
                title = semesterName,
                subtitle = "$programmeName • $yearName",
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
            if (subjects.isEmpty()) {
                item {
                    EmptyAcademicState(
                        icon = Icons.Default.Description,
                        title = "No Subjects Added for $semesterName Yet",
                        description = if (isSuperAdmin) {
                            "Add actual University of Allahabad subjects and upload individual paid study PDFs for $programmeName → $yearName → $semesterName directly from your Super Admin Dashboard."
                        } else {
                            "Official subjects and study material PDFs for $semesterName will appear here as soon as they are published by EDUSANGAM."
                        },
                        actionLabel = if (isSuperAdmin) "Add Subject in Super Admin" else null,
                        onAction = if (isSuperAdmin) onOpenAdmin else null
                    )
                }
            } else {
                items(subjects, key = { it.id }) { subject ->
                    val subjectMaterials = materials.filter { it.subjectId == subject.id }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subject_card_${subject.id}"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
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
                                Column(modifier = Modifier.weight(1f)) {
                                    if (subject.subjectCode.isNotBlank()) {
                                        Text(
                                            text = subject.subjectCode,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GoldDark
                                        )
                                    }
                                    Text(subject.name, style = MaterialTheme.typography.titleMedium)
                                }
                                StatusPill(
                                    text = "${subjectMaterials.size} PDF(s)",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = NavyPrimary
                                )
                            }
                            if (subject.description.isNotBlank()) {
                                Text(
                                    text = subject.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (subjectMaterials.isEmpty()) {
                                Text(
                                    text = "Study material PDFs coming soon for this subject.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                subjectMaterials.forEach { pdf ->
                                    val unlocked = isSuperAdmin || pdf.isFreeAccess || ownedMaterialIds.contains(pdf.id)
                                    Surface(
                                        onClick = { onOpenMaterial(pdf) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (unlocked) SuccessContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (unlocked) SuccessGreen.copy(alpha = 0.35f) else GoldPrimary.copy(alpha = 0.4f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("material_row_${pdf.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Description,
                                                contentDescription = null,
                                                tint = if (unlocked) SuccessGreen else NavyPrimary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(pdf.title, style = MaterialTheme.typography.titleSmall)
                                                val extra = buildString {
                                                    if (pdf.isPyq) {
                                                        append("PYQ")
                                                        if (pdf.examYear.isNotBlank()) append(" ${pdf.examYear}")
                                                        append(" • ")
                                                    }
                                                    append("${pdf.pageCount} pages • ${formatFileSize(pdf.fileSizeBytes)}")
                                                }
                                                Text(
                                                    text = extra,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (pdf.isFreeAccess) {
                                                StatusPill(
                                                    text = if (pdf.isPyq) "FREE PYQ" else "FREE",
                                                    containerColor = SuccessContainer,
                                                    contentColor = SuccessGreen
                                                )
                                            } else {
                                                PremiumPriceBadge(priceInr = pdf.priceInr, unlocked = unlocked)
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
 * Screen 20: Coming Soon Screen displaying all upcoming universities & programmes with the exact required message.
 */
@Composable
fun ComingSoonScreen(
    universities: List<University>,
    programmes: List<Programme>,
    onBack: () -> Unit
) {
    val upcomingUniversities = universities.filter { it.comingSoon || !it.active }
    val upcomingProgrammes = programmes.filter { it.comingSoon || !it.active }

    Scaffold(
        topBar = {
            EduTopAppBar(
                title = "Coming Soon",
                subtitle = "Expanding EDUSANGAM Across India",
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
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RoyalBlueBannerBrush)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("First Release Scope", style = MaterialTheme.typography.titleMedium, color = GoldLight)
                        Text(
                            text = "Currently active: University of Allahabad (Prayagraj, Uttar Pradesh, India) — Bachelor of Arts (BA) & Bachelor of Science (B.Sc.).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PureWhite
                        )
                        Text(
                            text = EduSangamConstants.COMING_SOON_TEXT,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            item { SectionHeader(title = "Upcoming Programmes") }
            if (upcomingProgrammes.isEmpty()) {
                item { ComingSoonNoticeCard("Bachelor of Commerce (B.Com.)", "University of Allahabad") }
                item { ComingSoonNoticeCard("Bachelor of Laws (LL.B.)", "University of Allahabad") }
                item { ComingSoonNoticeCard("Master of Arts (M.A.) & Master of Science (M.Sc.)", "University of Allahabad") }
            } else {
                items(upcomingProgrammes, key = { it.id }) { p ->
                    ComingSoonNoticeCard(p.name, p.shortCode)
                }
            }

            item { SectionHeader(title = "Upcoming Universities") }
            if (upcomingUniversities.isEmpty()) {
                item { ComingSoonNoticeCard("Banaras Hindu University (BHU)", "Varanasi, Uttar Pradesh, India") }
                item { ComingSoonNoticeCard("University of Lucknow", "Lucknow, Uttar Pradesh, India") }
                item { ComingSoonNoticeCard("University of Delhi", "New Delhi, India") }
            } else {
                items(upcomingUniversities, key = { it.id }) { u ->
                    ComingSoonNoticeCard(u.name, u.location)
                }
            }
        }
    }
}
