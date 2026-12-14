package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.AuResultAnnouncement
import com.example.data.AuResultsFetchState
import com.example.data.AuResultsPortalConfig
import com.example.data.AuResultsRepository
import com.example.ui.components.EduTopAppBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.BlueCanvasWhite
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldLight
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueBannerBrush
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.SuccessContainer
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AuResultsTab {
    LIVE_LISTING,
    RESULT_PORTAL
}

/**
 * Allahabad University Results screen (Priority Fix):
 * 1. Tab 1 ("Result Updates"): Fetches live examination result announcements directly from
 *    https://coe.allduniv.ac.in/result/ (never fabricated or hardcoded), highlights BA results,
 *    shows session & declaration date when provided by the official website, and offers a direct
 *    "Check Result" button.
 * 2. Tab 2 ("Check Result Portal"): Opens the official Student Result Portal
 *    (https://uoa.eighteenpixels.com/student/result/semester) or official COE listing inside a
 *    full-featured WebView supporting JavaScript, cookies, redirects, loading bar, retry state,
 *    and external browser fallback.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AllahabadUniversityResultsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { AuResultsRepository() }

    var activeTab by remember { mutableStateOf(AuResultsTab.LIVE_LISTING) }
    var fetchState by remember { mutableStateOf<AuResultsFetchState>(AuResultsFetchState.Loading) }
    var baOnlyFilter by remember { mutableStateOf(false) }

    // WebView portal state
    var portalTargetUrl by remember { mutableStateOf(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL) }
    var currentWebUrl by remember { mutableStateOf(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isWebLoading by remember { mutableStateOf(true) }
    var webErrorMessage by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val refreshLiveResults: () -> Unit = {
        scope.launch {
            fetchState = AuResultsFetchState.Loading
            fetchState = repository.fetchLiveResultAnnouncements()
        }
    }

    LaunchedEffect(Unit) {
        fetchState = repository.fetchLiveResultAnnouncements()
    }

    val openInExternalBrowser: (String) -> Unit = { targetUrl ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val openInAppPortal: (String) -> Unit = { url ->
        val safeUrl = if (AuResultsPortalConfig.isOfficialAuResultUrl(url)) {
            url
        } else {
            AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL
        }
        portalTargetUrl = safeUrl
        currentWebUrl = safeUrl
        webErrorMessage = null
        isWebLoading = true
        activeTab = AuResultsTab.RESULT_PORTAL
        webViewRef?.loadUrl(safeUrl)
    }

    BackHandler(enabled = true) {
        if (activeTab == AuResultsTab.RESULT_PORTAL) {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                activeTab = AuResultsTab.LIVE_LISTING
            }
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        containerColor = BlueCanvasWhite,
        topBar = {
            EduTopAppBar(
                title = "Allahabad University Results",
                subtitle = "Official Examination Result Portal",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            if (activeTab == AuResultsTab.LIVE_LISTING) {
                                refreshLiveResults()
                            } else {
                                webErrorMessage = null
                                isWebLoading = true
                                webViewRef?.reload()
                            }
                        },
                        modifier = Modifier.testTag("au_results_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Results"
                        )
                    }
                    IconButton(
                        onClick = {
                            val target = if (activeTab == AuResultsTab.RESULT_PORTAL) {
                                currentWebUrl
                            } else {
                                AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL
                            }
                            openInExternalBrowser(target)
                        },
                        modifier = Modifier.testTag("au_results_open_browser_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in External Browser"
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
                .testTag("au_results_screen")
        ) {
            TabRow(
                selectedTabIndex = activeTab.ordinal,
                containerColor = PureWhite,
                contentColor = RoyalBluePrimary
            ) {
                Tab(
                    selected = activeTab == AuResultsTab.LIVE_LISTING,
                    onClick = { activeTab = AuResultsTab.LIVE_LISTING },
                    text = { Text("Result Announcements", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("au_results_tab_announcements")
                )
                Tab(
                    selected = activeTab == AuResultsTab.RESULT_PORTAL,
                    onClick = { activeTab = AuResultsTab.RESULT_PORTAL },
                    text = { Text("Check Result Portal", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("au_results_tab_portal")
                )
            }

            when (activeTab) {
                AuResultsTab.LIVE_LISTING -> {
                    LiveResultAnnouncementsPane(
                        fetchState = fetchState,
                        baOnlyFilter = baOnlyFilter,
                        onToggleBaOnly = { baOnlyFilter = it },
                        onRefresh = refreshLiveResults,
                        onCheckStudentResult = {
                            openInAppPortal(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL)
                        },
                        onOpenOfficialListingInApp = {
                            openInAppPortal(AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL)
                        },
                        onOpenAnnouncement = { item ->
                            openInAppPortal(item.detailUrl)
                        },
                        onOpenExternalBrowser = openInExternalBrowser
                    )
                }

                AuResultsTab.RESULT_PORTAL -> {
                    ResultPortalWebViewPane(
                        portalTargetUrl = portalTargetUrl,
                        currentWebUrl = currentWebUrl,
                        loadProgress = loadProgress,
                        isWebLoading = isWebLoading,
                        webErrorMessage = webErrorMessage,
                        onSwitchPortal = { url -> openInAppPortal(url) },
                        onRetry = {
                            webErrorMessage = null
                            isWebLoading = true
                            webViewRef?.loadUrl(portalTargetUrl)
                        },
                        onOpenExternal = { openInExternalBrowser(currentWebUrl) },
                        onBindWebView = { wv -> webViewRef = wv },
                        onProgress = { progress ->
                            loadProgress = progress
                            isWebLoading = progress < 100
                        },
                        onPageStarted = { url ->
                            isWebLoading = true
                            webErrorMessage = null
                            if (!url.isNullOrBlank()) currentWebUrl = url
                        },
                        onPageFinished = { url ->
                            isWebLoading = false
                            loadProgress = 100
                            if (!url.isNullOrBlank()) currentWebUrl = url
                        },
                        onWebError = { msg ->
                            isWebLoading = false
                            webErrorMessage = msg
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveResultAnnouncementsPane(
    fetchState: AuResultsFetchState,
    baOnlyFilter: Boolean,
    onToggleBaOnly: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onCheckStudentResult: () -> Unit,
    onOpenOfficialListingInApp: () -> Unit,
    onOpenAnnouncement: (AuResultAnnouncement) -> Unit,
    onOpenExternalBrowser: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("au_results_announcements_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Primary Check Result Action Banner (Official Student Portal)
        item(key = "check_result_hero") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.2.dp, GoldPrimary.copy(alpha = 0.7f)),
                colors = CardDefaults.cardColors(containerColor = PureWhite)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RoyalBlueBannerBrush)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatusPill(
                        text = "OFFICIAL AU PORTAL",
                        containerColor = GoldPrimary,
                        contentColor = NavyDeep,
                        icon = Icons.Default.School
                    )
                    Text(
                        text = "Check Your BA / Semester Result",
                        style = MaterialTheme.typography.titleLarge,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Open the official Allahabad University student result portal with your Enrolment Number & Roll Number.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PureWhite.copy(alpha = 0.92f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onCheckStudentResult,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("au_check_result_primary_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldPrimary,
                                contentColor = NavyDeep
                            )
                        ) {
                            Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check Result", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = { onOpenExternalBrowser(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("au_check_result_browser_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open in Browser", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Source verification strip + BA filter
        item(key = "source_and_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Official Announcements",
                        style = MaterialTheme.typography.titleMedium,
                        color = NavyDeep,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !baOnlyFilter,
                            onClick = { onToggleBaOnly(false) },
                            label = { Text("All") },
                            modifier = Modifier.testTag("au_filter_all")
                        )
                        FilterChip(
                            selected = baOnlyFilter,
                            onClick = { onToggleBaOnly(true) },
                            label = { Text("BA Only") },
                            modifier = Modifier.testTag("au_filter_ba")
                        )
                    }
                }
                Text(
                    text = "Source: coe.allduniv.ac.in/result/ • Only verified live announcements are shown.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateTextSecondary
                )
            }
        }

        when (fetchState) {
            is AuResultsFetchState.Loading -> {
                item(key = "loading_state") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, BlueBorderSoft)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = RoyalBluePrimary)
                            Text(
                                text = "Fetching live results from coe.allduniv.ac.in/result/…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateTextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            is AuResultsFetchState.Error -> {
                item(key = "error_state") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = RoyalBluePrimary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Official Listing Temporarily Unavailable",
                                style = MaterialTheme.typography.titleMedium,
                                color = NavyDeep,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = fetchState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onRefresh,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("au_results_retry_fetch_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RoyalBluePrimary,
                                        contentColor = PureWhite
                                    )
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                                OutlinedButton(
                                    onClick = onOpenOfficialListingInApp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("au_results_open_official_webview_button")
                                ) {
                                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Portal")
                                }
                            }
                        }
                    }
                }
            }

            is AuResultsFetchState.Success -> {
                val filtered = if (baOnlyFilter) {
                    fetchState.announcements.filter { it.isBaRelated }
                } else {
                    fetchState.announcements
                }

                item(key = "fetched_timestamp") {
                    val formattedTime = remember(fetchState.fetchedAtEpochMs) {
                        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                            .format(Date(fetchState.fetchedAtEpochMs))
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = IceBlueMist,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Updated: $formattedTime",
                                style = MaterialTheme.typography.labelSmall,
                                color = RoyalBlueDeep,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${filtered.size} item(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateTextSecondary
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "empty_live_listing") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = PureWhite),
                            border = BorderStroke(1.dp, BlueBorderSoft)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = RoyalBluePrimary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = if (baOnlyFilter && fetchState.announcements.isNotEmpty()) {
                                        "No BA Result Matched Filter"
                                    } else {
                                        "View Live Official Result Portal"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (baOnlyFilter && fetchState.announcements.isNotEmpty()) {
                                        "Switch to 'All' announcements or open the official Allahabad University student portal directly to check your semester result."
                                    } else {
                                        "The official Allahabad University portal loads interactive session/course dropdowns. Tap below to open the live COE results page or Check Result portal directly."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = onOpenOfficialListingInApp,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("au_open_coe_page_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = RoyalBluePrimary,
                                            contentColor = PureWhite
                                        )
                                    ) {
                                        Text("COE Results Page")
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenExternalBrowser(AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Open Browser")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        ResultAnnouncementCard(
                            item = item,
                            onCheckResult = { onOpenAnnouncement(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultAnnouncementCard(
    item: AuResultAnnouncement,
    onCheckResult: () -> Unit
) {
    Card(
        onClick = onCheckResult,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("au_result_item_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(
            width = if (item.isBaRelated) 1.3.dp else 1.dp,
            color = if (item.isBaRelated) RoyalBluePrimary.copy(alpha = 0.55f) else BlueBorderSoft
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.isBaRelated) {
                        StatusPill(
                            text = "BA RESULT",
                            containerColor = SkyBlueLight,
                            contentColor = RoyalBlueDeep,
                            icon = Icons.Default.CheckCircle
                        )
                    }
                    if (item.session.isNotBlank()) {
                        StatusPill(
                            text = "Session ${item.session}",
                            containerColor = GoldContainerLight,
                            contentColor = GoldDark
                        )
                    }
                }
                if (item.declaredDate.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = SlateTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = item.declaredDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateTextSecondary
                        )
                    }
                }
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = NavyDeep,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onCheckResult,
                    modifier = Modifier.heightIn(min = 40.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoyalBluePrimary,
                        contentColor = PureWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("Check Result", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ResultPortalWebViewPane(
    portalTargetUrl: String,
    currentWebUrl: String,
    loadProgress: Int,
    isWebLoading: Boolean,
    webErrorMessage: String?,
    onSwitchPortal: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenExternal: () -> Unit,
    onBindWebView: (WebView) -> Unit,
    onProgress: (Int) -> Unit,
    onPageStarted: (String?) -> Unit,
    onPageFinished: (String?) -> Unit,
    onWebError: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Portal URL switcher bar (Student Portal vs COE Results Listing)
        Surface(
            color = PureWhite,
            border = BorderStroke(1.dp, BlueBorderSoft),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Official HTTPS portal",
                        tint = SuccessGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = currentWebUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = RoyalBlueDeep,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SuccessContainer
                    ) {
                        Text(
                            text = "OFFICIAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isStudentPortal = portalTargetUrl.contains("eighteenpixels.com", ignoreCase = true)
                    FilterChip(
                        selected = isStudentPortal,
                        onClick = { onSwitchPortal(AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL) },
                        label = { Text("Student Result Portal") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyBlueLight,
                            selectedLabelColor = RoyalBlueDeep
                        ),
                        modifier = Modifier.testTag("au_portal_chip_student")
                    )
                    FilterChip(
                        selected = !isStudentPortal,
                        onClick = { onSwitchPortal(AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL) },
                        label = { Text("COE Listing") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyBlueLight,
                            selectedLabelColor = RoyalBlueDeep
                        ),
                        modifier = Modifier.testTag("au_portal_chip_coe")
                    )
                }
            }
        }

        if (isWebLoading && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = RoyalBluePrimary,
                trackColor = IceBlueMist
            )
        } else if (isWebLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = RoyalBluePrimary,
                trackColor = IceBlueMist
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("au_results_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                onProgress(newProgress)
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                onPageStarted(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                onPageFinished(url)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                if (target.isBlank()) return true
                                val lower = target.lowercase()
                                if (lower.endsWith(".pdf")) {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                    return true
                                }
                                if (AuResultsPortalConfig.isOfficialAuResultUrl(target)) {
                                    return false
                                }
                                if (lower.startsWith("https://") || lower.startsWith("http://")) {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                                return true
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    onWebError(
                                        "Could not load the official Allahabad University result portal right now. Check your internet connection, tap Retry, or open it in your mobile browser."
                                    )
                                }
                            }
                        }

                        setDownloadListener { downloadUrl, _, _, _, _ ->
                            if (!downloadUrl.isNullOrBlank()) {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            }
                        }

                        tag = portalTargetUrl
                        loadUrl(portalTargetUrl)
                        onBindWebView(this)
                    }
                },
                update = { wv ->
                    if (wv.tag != portalTargetUrl) {
                        wv.tag = portalTargetUrl
                        wv.loadUrl(portalTargetUrl)
                    }
                }
            )

            if (webErrorMessage != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BlueCanvasWhite)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = RoyalBluePrimary,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Result Portal Temporarily Unavailable",
                        style = MaterialTheme.typography.titleLarge,
                        color = NavyDeep,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = webErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateTextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("au_results_retry_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RoyalBluePrimary,
                                contentColor = PureWhite
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry")
                        }
                        OutlinedButton(
                            onClick = onOpenExternal,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("au_results_external_fallback_button"),
                            border = BorderStroke(1.2.dp, GoldPrimary),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Browser")
                        }
                    }
                }
            }
        }
    }
}
