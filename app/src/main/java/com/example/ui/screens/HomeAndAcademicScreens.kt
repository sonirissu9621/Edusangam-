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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FactCheck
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

data class HomeGridTileSpec(
    val id: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val gradientStart: Color,
    val gradientEnd: Color,
    val shadowColor: Color,
    val iconTint: Color = PureWhite,
    val badgeText: String? = null,
    val badgeBg: Color = GoldContainerLight,
    val badgeFg: Color = GoldDark,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Screen 5: Home Dashboard — Preserves the original upper EDUSANGAM Home Screen design
 * (header, Super Admin banner, University of Allahabad hero banner, Active Programmes + BA card)
 * with a modern Jio-style 3-column 3D-icon shortcut grid below the BA Programme card.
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
    onOpenBscProgramme: () -> Unit = {},
    onOpenFreePyqs: () -> Unit,
    showBaFreeLibrary: Boolean = true,
    freeLibrarySubjectCount: Int = 0,
    freeLibraryMaterialCount: Int = 0,
    onOpenBaFreeLibrary: () -> Unit = {},
    onOpenBaSyllabus: () -> Unit = {},
    onOpenImportantUpdates: () -> Unit = {},
    onOpenRevisionSeries: () -> Unit = {},
    onOpenAuResults: () -> Unit = {},
    onOpenAppGuide: () -> Unit = {},
    onOpenMyLibrary: () -> Unit,
    onOpenComingSoon: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenSuperAdmin: () -> Unit
) {
    val gridTiles = listOf(
        HomeGridTileSpec(
            id = "free_study_material",
            label = "Free Study Material",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            gradientStart = Color(0xFF22C55E),
            gradientEnd = Color(0xFF0E7A46),
            shadowColor = Color(0xFF15803D),
            badgeText = "FREE",
            badgeBg = SuccessContainer,
            badgeFg = SuccessGreen,
            testTag = "home_grid_free_study_material",
            onClick = onOpenBaFreeLibrary
        ),
        HomeGridTileSpec(
            id = "pyqs",
            label = "Previous Year Questions",
            icon = Icons.Default.AutoStories,
            gradientStart = Color(0xFF3B82F6),
            gradientEnd = Color(0xFF1D4ED8),
            shadowColor = RoyalBluePrimary,
            badgeText = "PYQs",
            badgeBg = SuccessContainer,
            badgeFg = SuccessGreen,
            testTag = "home_grid_pyqs",
            onClick = onOpenFreePyqs
        ),
        HomeGridTileSpec(
            id = "ba_syllabus",
            label = "Syllabus",
            icon = Icons.Default.FactCheck,
            gradientStart = Color(0xFFF5C542),
            gradientEnd = Color(0xFFC28E0E),
            shadowColor = GoldDark,
            iconTint = NavyDeep,
            badgeText = "BA",
            badgeBg = SkyBlueLight,
            badgeFg = RoyalBlueDeep,
            testTag = "home_grid_ba_syllabus",
            onClick = onOpenBaSyllabus
        ),
        HomeGridTileSpec(
            id = "au_results",
            label = "AU Results",
            icon = Icons.Default.Public,
            gradientStart = Color(0xFF2563EB),
            gradientEnd = Color(0xFF1E3A8A),
            shadowColor = RoyalBlueDeep,
            badgeText = "LIVE",
            badgeBg = GoldPrimary,
            badgeFg = NavyDeep,
            testTag = "home_grid_au_results",
            onClick = onOpenAuResults
        ),
        HomeGridTileSpec(
            id = "important_updates",
            label = "Important Updates",
            icon = Icons.Default.Campaign,
            gradientStart = Color(0xFFFBBF24),
            gradientEnd = Color(0xFFD97706),
            shadowColor = Color(0xFFB45309),
            iconTint = NavyDeep,
            badgeText = if (unreadNotificationCount > 0) {
                if (unreadNotificationCount > 99) "99+" else "$unreadNotificationCount"
            } else {
                "NEW"
            },
            badgeBg = if (unreadNotificationCount > 0) RoyalBluePrimary else GoldContainerLight,
            badgeFg = if (unreadNotificationCount > 0) PureWhite else GoldDark,
            testTag = "home_grid_important_updates",
            onClick = onOpenImportantUpdates
        ),
        HomeGridTileSpec(
            id = "revision_series",
            label = "Revision Series",
            icon = Icons.Default.AutoAwesome,
            gradientStart = Color(0xFF4F46E5),
            gradientEnd = Color(0xFF1E3A8A),
            shadowColor = RoyalBlueDeep,
            badgeText = "SERIES",
            badgeBg = GoldContainerLight,
            badgeFg = GoldDark,
            testTag = "home_grid_revision_series",
            onClick = onOpenRevisionSeries
        ),
        HomeGridTileSpec(
            id = "my_purchases",
            label = "My Purchases",
            icon = Icons.Default.ShoppingBag,
            gradientStart = Color(0xFFEAB308),
            gradientEnd = Color(0xFFB47B07),
            shadowColor = GoldDark,
            iconTint = NavyDeep,
            badgeText = if (purchases.isNotEmpty()) "${purchases.size}" else null,
            badgeBg = GoldPrimary,
            badgeFg = NavyDeep,
            testTag = "home_grid_my_purchases",
            onClick = onOpenMyPurchases
        ),
        HomeGridTileSpec(
            id = "protected_pdf_library",
            label = "Protected PDF Library",
            icon = Icons.Default.LibraryBooks,
            gradientStart = Color(0xFF2563EB),
            gradientEnd = Color(0xFF172F6E),
            shadowColor = RoyalBluePrimary,
            badgeText = "PDF",
            badgeBg = SkyBlueLight,
            badgeFg = RoyalBlueDeep,
            testTag = "home_grid_protected_library",
            onClick = onOpenMyLibrary
        ),
        HomeGridTileSpec(
            id = "app_guide",
            label = "App Guide",
            icon = Icons.Default.PlayCircleOutline,
            gradientStart = Color(0xFF38BDF8),
            gradientEnd = Color(0xFF1D4ED8),
            shadowColor = RoyalBluePrimary,
            badgeText = "GUIDE",
            badgeBg = GoldContainerLight,
            badgeFg = GoldDark,
            testTag = "home_grid_app_guide",
            onClick = onOpenAppGuide
        ),
        HomeGridTileSpec(
            id = "help_support",
            label = "Help & Support",
            icon = Icons.Default.SupportAgent,
            gradientStart = Color(0xFF1D4ED8),
            gradientEnd = Color(0xFF102A54),
            shadowColor = NavyDeep,
            testTag = "home_grid_help_support",
            onClick = onOpenSupport
        )
    )

    val gridRows = remember(gridTiles) { gridTiles.chunked(3) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WhiteBlueSubtleCanvasBrush)
            .testTag("home_dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Original Brand Greeting Header (Logo, EDUSANGAM, Welcome/Admin identity, Bell & Owner/Verified badge)
        item(key = "home_brand_header") {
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

        // 2. Original Super Admin Dashboard Banner (strictly visible ONLY to verified Super Admin)
        if (accessLevel == AccessLevel.SUPER_ADMIN) {
            item(key = "home_super_admin_banner") {
                SuperAdminBanner(onOpenDashboard = onOpenSuperAdmin)
            }
        }

        // 3. Original University of Allahabad Promotional Image Banner
        item(key = "home_uoa_hero_banner") {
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

        // 4. Original Active Programmes Heading & Subtitle
        item(key = "home_active_programmes_header") {
            SectionHeader(
                title = "Active Programmes",
                subtitle = "University of Allahabad • Individual Paid Subject PDFs"
            )
        }

        // 5. Original BA Programme Card (B.Sc. hidden from student-facing interface; Super Admin keeps full CMS & data intact)
        item(key = "home_ba_programme_card_row") {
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
                        .fillMaxWidth()
                        .testTag("home_ba_card"),
                    onClick = onOpenBaProgramme
                )
            }
        }

        // 6. Jio-Style 3-Column Feature Shortcut Grid (Strictly BELOW the BA Programme Card)
        item(key = "home_shortcuts_section_header") {
            SectionHeader(
                title = "Quick Access",
                subtitle = "Free Material, PYQs, Syllabus, Results & More"
            )
        }

        items(gridRows.size, key = { rowIdx -> "home_grid_row_$rowIdx" }) { rowIndex ->
            val rowItems = gridRows[rowIndex]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowItems.forEach { tile ->
                    HomeIconGridCard(
                        tile = tile,
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(3 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // Compact About Link Footer
        item(key = "home_about_footer") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = onOpenAbout,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_about_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = SlateTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "About EduSangam",
                        style = MaterialTheme.typography.labelLarge,
                        color = SlateTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeIconGridCard(
    tile: HomeGridTileSpec,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = tile.onClick,
        modifier = modifier
            .heightIn(min = 120.dp)
            .testTag(tile.testTag),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, BlueBorderSoft),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp, pressedElevation = 1.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            PureWhite,
                            Color(0xFFF6FAFF)
                        )
                    )
                )
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            if (!tile.badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = tile.badgeBg,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Text(
                        text = tile.badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = tile.badgeFg,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 8.5.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // 3D-style dimensional icon medallion with glossy top sheen and tinted shadow
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .shadow(
                            elevation = 6.dp,
                            shape = RoundedCornerShape(16.dp),
                            ambientColor = tile.shadowColor,
                            spotColor = tile.shadowColor
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    tile.gradientStart,
                                    tile.gradientEnd
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle top-half 3D specular highlight overlay
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        PureWhite.copy(alpha = 0.34f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Icon(
                        imageVector = tile.icon,
                        contentDescription = tile.label,
                        tint = tile.iconTint,
                        modifier = Modifier.size(27.dp)
                    )
                }

                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = NavyDeep,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.5.sp
                )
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
