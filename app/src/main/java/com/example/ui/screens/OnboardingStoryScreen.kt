package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.OnboardingConfig
import com.example.ui.components.EduSangamLogoImage
import com.example.ui.theme.AzureSkyAccent
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBright
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class OnboardingMode {
    /** Shown before login on fresh install / reinstall. Primary CTA is LOGIN / SIGN UP NOW. */
    PRE_LOGIN,

    /** Shown once to already signed-in students when an app release bumps onboarding version. */
    VERSION_UPDATE,

    /** Re-opened anytime from Home ("App Guide"). Never logs out or resets completion state. */
    HOME_GUIDE
}

data class OnboardingFeaturePoint(
    val title: String,
    val subtitle: String,
    val isFreeTag: Boolean = false
)

data class OnboardingSlideSpec(
    val index: Int,
    val badge: String,
    val title: String,
    val description: String,
    val tagline: String,
    val points: List<OnboardingFeaturePoint> = emptyList()
)

/**
 * Pure catalog of the 4 EduSangam onboarding / App Guide slides.
 * Strictly focused on Allahabad University BA students only.
 */
object OnboardingSlideCatalog {
    val slides: List<OnboardingSlideSpec> = listOf(
        OnboardingSlideSpec(
            index = 0,
            badge = "ALLAHABAD UNIVERSITY • BA",
            title = "Our Series, Your Exam!",
            description = "Questions from our series have appeared in University Exams!",
            tagline = "Prepare Smart. Prepare with Confidence."
        ),
        OnboardingSlideSpec(
            index = 1,
            badge = "ALLAHABAD UNIVERSITY • BA",
            title = "Everything in One Place",
            description = "Every essential BA academic tool organised cleanly for Allahabad University students.",
            tagline = "No More Searching Everywhere!",
            points = listOf(
                OnboardingFeaturePoint("BA Study Resources", "Subject-wise study PDFs & notes built for AU BA"),
                OnboardingFeaturePoint("Semester-wise Syllabus", "Structured year & semester academic navigation"),
                OnboardingFeaturePoint("Allahabad University Results", "Quick access to the official university result portal"),
                OnboardingFeaturePoint("Important Updates and Notices", "Timely exam alerts and university announcements")
            )
        ),
        OnboardingSlideSpec(
            index = 2,
            badge = "100% FREE FOR BA STUDENTS",
            title = "Learn More, Pay Nothing!",
            description = "Access genuinely free Allahabad University BA study resources right inside EduSangam.",
            tagline = "Quality Study Material. Absolutely Free.",
            points = listOf(
                OnboardingFeaturePoint("Free Class Notes", "Cleanly formatted BA notes ready to read", isFreeTag = true),
                OnboardingFeaturePoint("Free Study Material", "Subject-wise BA library across all semesters", isFreeTag = true),
                OnboardingFeaturePoint("Special Revision Section", "Quick revision material before university exams", isFreeTag = true),
                OnboardingFeaturePoint("Free Previous Year Questions (PYQs)", "Past Allahabad University BA exam papers", isFreeTag = true)
            )
        ),
        OnboardingSlideSpec(
            index = 3,
            badge = "EDUSANGAM • BA COMPANION",
            title = "Your Academic Journey Starts Here!",
            description = "Built exclusively for Allahabad University BA students to study smarter every semester.",
            tagline = "Learn • Connect • Grow",
            points = listOf(
                OnboardingFeaturePoint("Complete Study Resources for BA Students", "All semesters and core BA subjects in one app"),
                OnboardingFeaturePoint("Quick & Easy Access", "Open, read, and highlight PDFs inside the app"),
                OnboardingFeaturePoint("Latest Notifications", "Stay updated on newly uploaded BA resources"),
                OnboardingFeaturePoint("Easy Academic Support", "Direct in-app support whenever you need help")
            )
        )
    )
}

/**
 * Full-screen 4-slide promotional Onboarding & App Guide screen styled like
 * WhatsApp Status / Instagram Stories using EduSangam's royal blue, white, and gold palette.
 */
@Composable
fun OnboardingStoryScreen(
    mode: OnboardingMode,
    onFinish: () -> Unit,
    onSkip: () -> Unit = onFinish
) {
    val slides = OnboardingSlideCatalog.slides
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { slides.size })
    val scope = rememberCoroutineScope()

    var currentProgress by remember { mutableFloatStateOf(0f) }
    var isStoryPaused by remember { mutableStateOf(false) }

    // Story progress bar timer (auto-advances slides 0..2; holds calmly on final CTA slide)
    LaunchedEffect(pagerState.currentPage, isStoryPaused) {
        val page = pagerState.currentPage
        if (page >= slides.lastIndex) {
            currentProgress = 1f
            return@LaunchedEffect
        }
        val tickMs = 50L
        val step = tickMs.toFloat() / OnboardingConfig.STORY_SLIDE_DURATION_MS.toFloat()
        while (currentProgress < 1f) {
            if (!isStoryPaused) {
                currentProgress = (currentProgress + step).coerceAtMost(1f)
            }
            delay(tickMs)
        }
        if (pagerState.currentPage == page && page < slides.lastIndex) {
            currentProgress = 0f
            pagerState.animateScrollToPage(page + 1)
        }
    }

    // Reset bar progress whenever user manually navigates to a different slide
    LaunchedEffect(pagerState.currentPage) {
        currentProgress = if (pagerState.currentPage == slides.lastIndex) 1f else 0f
    }

    val goPrevious: () -> Unit = {
        if (pagerState.currentPage > 0) {
            scope.launch {
                currentProgress = 0f
                pagerState.animateScrollToPage(pagerState.currentPage - 1)
            }
        } else if (mode == OnboardingMode.HOME_GUIDE) {
            onSkip()
        }
    }

    val goNext: () -> Unit = {
        if (pagerState.currentPage < slides.lastIndex) {
            scope.launch {
                currentProgress = 0f
                pagerState.animateScrollToPage(pagerState.currentPage + 1)
            }
        }
    }

    BackHandler(enabled = true) {
        if (pagerState.currentPage > 0) {
            goPrevious()
        } else if (mode == OnboardingMode.HOME_GUIDE) {
            onSkip()
        }
    }

    val backgroundBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                RoyalBlueDeep,
                RoyalBluePrimary,
                Color(0xFF1A43A8),
                RoyalBlueDeep
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("onboarding_story_root")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.Center)
        ) {
            // Top segmented story progress indicators
            StoryProgressBarRow(
                totalSlides = slides.size,
                currentSlide = pagerState.currentPage,
                currentSlideProgress = currentProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

            // Header bar: Back + Brand + Slide counter + Skip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pagerState.currentPage > 0 || mode == OnboardingMode.HOME_GUIDE) {
                        IconButton(
                            onClick = goPrevious,
                            modifier = Modifier.testTag("onboarding_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (pagerState.currentPage > 0) "Previous slide" else "Close App Guide",
                                tint = PureWhite
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    EduSangamLogoImage(size = 34.dp)
                    Column {
                        Text(
                            text = if (mode == OnboardingMode.HOME_GUIDE) "EDUSANGAM • APP GUIDE" else "EDUSANGAM",
                            style = MaterialTheme.typography.labelLarge,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Slide ${pagerState.currentPage + 1} of ${slides.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldLight
                        )
                    }
                }

                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_skip_button"),
                    colors = ButtonDefaults.textButtonColors(contentColor = PureWhite)
                ) {
                    Text(
                        text = if (mode == OnboardingMode.HOME_GUIDE) "Close" else "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Story slides with swipe + WhatsApp/Instagram-style left/right tap & press-to-pause
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(pagerState.currentPage) {
                        detectTapGestures(
                            onPress = {
                                isStoryPaused = true
                                try {
                                    awaitRelease()
                                } finally {
                                    isStoryPaused = false
                                }
                            },
                            onTap = { offset ->
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                if (offset.x < width * 0.32f) {
                                    goPrevious()
                                } else if (pagerState.currentPage < slides.lastIndex) {
                                    goNext()
                                }
                            }
                        )
                    }
            ) { pageIndex ->
                val slide = slides[pageIndex]
                when (pageIndex) {
                    0 -> SlideOneSeriesMatchContent(slide = slide)
                    1 -> SlideTwoEverythingInOnePlaceContent(slide = slide)
                    2 -> SlideThreeFreeResourcesContent(slide = slide)
                    else -> SlideFourJourneyStartContent(
                        slide = slide,
                        mode = mode,
                        onPrimaryAction = onFinish
                    )
                }
            }

            // Bottom subtle navigation bar (Slides 1..3 have explicit Next button in addition to tap/swipe)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (pagerState.currentPage > 0) {
                    TextButton(
                        onClick = goPrevious,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_prev_text_button"),
                        colors = ButtonDefaults.textButtonColors(contentColor = SkyBlueLight)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Back", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text(
                        text = "Tap right or swipe",
                        style = MaterialTheme.typography.labelMedium,
                        color = SkyBlueLight.copy(alpha = 0.85f)
                    )
                }

                if (pagerState.currentPage < slides.lastIndex) {
                    Button(
                        onClick = goNext,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_next_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldPrimary,
                            contentColor = NavyDeep
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("Next", fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Allahabad University • BA",
                        style = MaterialTheme.typography.labelMedium,
                        color = GoldLight,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryProgressBarRow(
    totalSlides: Int,
    currentSlide: Int,
    currentSlideProgress: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.testTag("onboarding_progress_bars"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalSlides) { index ->
            val fill = when {
                index < currentSlide -> 1f
                index == currentSlide -> currentSlideProgress.coerceIn(0f, 1f)
                else -> 0f
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(PureWhite.copy(alpha = 0.28f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fill)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (index <= currentSlide) GoldLight else PureWhite)
                )
            }
        }
    }
}

@Composable
private fun SlideBadgePill(text: String, accentBg: Color = GoldPrimary, accentFg: Color = NavyDeep) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accentBg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accentFg,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/**
 * Slide 1 – Our Series, Your Exam!
 *
 * Displays actual EduSangam Series & University Exam Paper comparison images if bundled in
 * `res/drawable/` (`img_onboarding_series_question` & `img_onboarding_au_exam_paper`), with
 * highlighted matching-question markers. Never fabricates fake question paper text or
 * promises guaranteed future exam questions.
 */
@Composable
private fun SlideOneSeriesMatchContent(slide: OnboardingSlideSpec) {
    val context = LocalContext.current
    val seriesDrawableRes = remember(context) {
        context.resources.getIdentifier("img_onboarding_series_question", "drawable", context.packageName)
    }
    val examPaperDrawableRes = remember(context) {
        context.resources.getIdentifier("img_onboarding_au_exam_paper", "drawable", context.packageName)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("onboarding_slide_1"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SlideBadgePill(text = slide.badge)

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        // Side-by-side comparison visual card (EduSangam Series ↔ AU Question Paper)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = BorderStroke(1.5.dp, GoldPrimary)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Series vs. University Paper",
                        style = MaterialTheme.typography.titleSmall,
                        color = RoyalBlueDeep,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GoldContainerLight,
                        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CompareArrows,
                                contentDescription = null,
                                tint = GoldDark,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "MATCH HIGHLIGHTED",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EvidenceComparisonPanel(
                        panelTitle = "EduSangam Series",
                        panelBadge = "SERIES QUESTION",
                        drawableRes = seriesDrawableRes,
                        contentDescription = "EduSangam BA Series highlighted question",
                        highlightLabel = "Highlighted Series Question",
                        modifier = Modifier.weight(1f)
                    )
                    EvidenceComparisonPanel(
                        panelTitle = "AU Exam Paper",
                        panelBadge = "UNIVERSITY PAPER",
                        drawableRes = examPaperDrawableRes,
                        contentDescription = "Allahabad University BA exam paper highlighted matching question",
                        highlightLabel = "Matching Paper Question",
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = IceBlueMist,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Prepared around Allahabad University BA syllabus & exam trends. Past matches guide smart revision — future exam questions are never guaranteed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateTextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Text(
            text = slide.description,
            style = MaterialTheme.typography.titleMedium,
            color = PureWhite,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = PureWhite.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, GoldLight.copy(alpha = 0.65f))
        ) {
            Text(
                text = slide.tagline,
                style = MaterialTheme.typography.titleSmall,
                color = GoldLight,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun EvidenceComparisonPanel(
    panelTitle: String,
    panelBadge: String,
    drawableRes: Int,
    contentDescription: String,
    highlightLabel: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF7FAFF),
        border = BorderStroke(1.dp, RoyalBluePrimary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = RoyalBlueDeep
            ) {
                Text(
                    text = panelBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = PureWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
            Text(
                text = panelTitle,
                style = MaterialTheme.typography.labelLarge,
                color = NavyDeep,
                fontWeight = FontWeight.Bold
            )

            if (drawableRes != 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PureWhite)
                ) {
                    Image(
                        painter = painterResource(id = drawableRes),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Highlight callout frame over matching question band
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.92f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(GoldLight.copy(alpha = 0.36f))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = highlightLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp
                        )
                    }
                }
            } else {
                // Honest non-fabricated comparison preview frame showing exact highlight layout
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PureWhite)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(SkyBlueLight)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(IceBlueMist)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GoldLight.copy(alpha = 0.72f),
                        border = BorderStroke(1.2.dp, GoldPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = GoldDark,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = highlightLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 9.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(NavyDeep.copy(alpha = 0.25f))
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(IceBlueMist)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(SkyBlueLight.copy(alpha = 0.7f))
                    )
                }
            }
        }
    }
}

/**
 * Slide 2 – Everything in One Place
 */
@Composable
private fun SlideTwoEverythingInOnePlaceContent(slide: OnboardingSlideSpec) {
    val icons = listOf(
        Icons.AutoMirrored.Filled.MenuBook,
        Icons.Default.FactCheck,
        Icons.Default.Public,
        Icons.Default.NotificationsActive
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("onboarding_slide_2"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SlideBadgePill(text = slide.badge)

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        Text(
            text = slide.description,
            style = MaterialTheme.typography.bodyMedium,
            color = SkyBlueLight,
            textAlign = TextAlign.Center
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            slide.points.forEachIndexed { idx, point ->
                OnboardingFeatureCard(
                    icon = icons.getOrElse(idx) { Icons.Default.School },
                    title = point.title,
                    subtitle = point.subtitle,
                    iconBg = SkyBlueLight,
                    iconTint = RoyalBlueDeep
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = PureWhite.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, GoldLight.copy(alpha = 0.65f))
        ) {
            Text(
                text = slide.tagline,
                style = MaterialTheme.typography.titleSmall,
                color = GoldLight,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

/**
 * Slide 3 – Learn More, Pay Nothing!
 */
@Composable
private fun SlideThreeFreeResourcesContent(slide: OnboardingSlideSpec) {
    val icons = listOf(
        Icons.Default.Description,
        Icons.Default.LibraryBooks,
        Icons.Default.AutoAwesome,
        Icons.Default.AutoStories
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("onboarding_slide_3"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SlideBadgePill(
            text = slide.badge,
            accentBg = SuccessContainer,
            accentFg = SuccessGreen
        )

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        Text(
            text = slide.description,
            style = MaterialTheme.typography.bodyMedium,
            color = SkyBlueLight,
            textAlign = TextAlign.Center
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            slide.points.forEachIndexed { idx, point ->
                OnboardingFeatureCard(
                    icon = icons.getOrElse(idx) { Icons.Default.LibraryBooks },
                    title = point.title,
                    subtitle = point.subtitle,
                    iconBg = SuccessContainer,
                    iconTint = SuccessGreen,
                    trailingFreeBadge = point.isFreeTag
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = PureWhite.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, GoldLight.copy(alpha = 0.65f))
        ) {
            Text(
                text = slide.tagline,
                style = MaterialTheme.typography.titleSmall,
                color = GoldLight,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

/**
 * Slide 4 – Your Academic Journey Starts Here!
 */
@Composable
private fun SlideFourJourneyStartContent(
    slide: OnboardingSlideSpec,
    mode: OnboardingMode,
    onPrimaryAction: () -> Unit
) {
    val icons = listOf(
        Icons.Default.School,
        Icons.Default.CheckCircle,
        Icons.Default.NotificationsActive,
        Icons.Default.SupportAgent
    )

    val ctaLabel = when (mode) {
        OnboardingMode.PRE_LOGIN -> "LOGIN / SIGN UP NOW"
        OnboardingMode.VERSION_UPDATE -> "CONTINUE TO EDUSANGAM"
        OnboardingMode.HOME_GUIDE -> "BACK TO HOME"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("onboarding_slide_4"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SlideBadgePill(text = slide.badge)

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineMedium,
            color = PureWhite,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        Text(
            text = slide.description,
            style = MaterialTheme.typography.bodyMedium,
            color = SkyBlueLight,
            textAlign = TextAlign.Center
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            slide.points.forEachIndexed { idx, point ->
                OnboardingFeatureCard(
                    icon = icons.getOrElse(idx) { Icons.Default.CheckCircle },
                    title = point.title,
                    subtitle = point.subtitle,
                    iconBg = GoldContainerLight,
                    iconTint = GoldDark
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = onPrimaryAction,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("onboarding_primary_cta_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = NavyDeep
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
        ) {
            Text(
                text = ctaLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun OnboardingFeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconBg: Color,
    iconTint: Color,
    trailingFreeBadge: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, AzureSkyAccent.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NavyDeep,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateTextSecondary
                )
            }
            if (trailingFreeBadge) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = SuccessContainer
                ) {
                    Text(
                        text = "FREE",
                        style = MaterialTheme.typography.labelSmall,
                        color = SuccessGreen,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
