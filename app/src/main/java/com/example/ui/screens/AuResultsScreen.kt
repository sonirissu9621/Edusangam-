package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.ui.components.EduTopAppBar
import com.example.ui.theme.BlueBorderSoft
import com.example.ui.theme.BlueCanvasWhite
import com.example.ui.theme.GoldContainerLight
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.IceBlueMist
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalBlueDeep
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateTextSecondary
import java.net.URI

data class OfficialAuPortalOption(
    val id: String,
    val label: String,
    val url: String
)

/**
 * Verified official University of Allahabad examination result portal URLs & host allowlist.
 * Never displays fabricated results — loads only official university portals directly.
 */
object AuResultsPortalConfig {
    const val OFFICIAL_RESULTS_URL = "https://coe.allduniv.ac.in/result/"
    const val OFFICIAL_SAMARTH_URL = "https://allduniv.samarth.ac.in/"
    const val OFFICIAL_UNIVERSITY_URL = "https://allduniv.ac.in/"

    val portalOptions: List<OfficialAuPortalOption> = listOf(
        OfficialAuPortalOption(
            id = "coe_results",
            label = "Exam Results Portal",
            url = OFFICIAL_RESULTS_URL
        ),
        OfficialAuPortalOption(
            id = "samarth_portal",
            label = "AU Samarth Portal",
            url = OFFICIAL_SAMARTH_URL
        )
    )

    private val allowedHostSuffixes = listOf(
        "allduniv.ac.in",
        "samarth.ac.in",
        "samarth.edu.in"
    )

    fun isOfficialAuUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = parsed.host?.lowercase()?.trimEnd('.') ?: return false
        return allowedHostSuffixes.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }
}

/**
 * Dedicated Allahabad University Results screen (separate from paid study materials).
 * Opens the verified official University of Allahabad result portal inside an in-app
 * WebView with progress bar, retry state, and external browser fallback.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AllahabadUniversityResultsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var selectedPortal by remember { mutableStateOf(AuResultsPortalConfig.portalOptions.first()) }
    var currentUrl by remember { mutableStateOf(selectedPortal.url) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var pageErrorMessage by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val openInExternalBrowser: (String) -> Unit = { targetUrl ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    BackHandler(enabled = true) {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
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
                subtitle = "Official University Portal",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            pageErrorMessage = null
                            isLoading = true
                            webViewRef?.reload()
                        },
                        modifier = Modifier.testTag("au_results_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Results Portal"
                        )
                    }
                    IconButton(
                        onClick = { openInExternalBrowser(currentUrl) },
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
            // Verified official URL bar + portal switcher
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
                            tint = RoyalBluePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalBlueDeep,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GoldContainerLight
                        ) {
                            Text(
                                text = "OFFICIAL",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldDark,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuResultsPortalConfig.portalOptions.forEach { option ->
                            val isSelected = selectedPortal.id == option.id
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedPortal = option
                                    currentUrl = option.url
                                    pageErrorMessage = null
                                    isLoading = true
                                    webViewRef?.loadUrl(option.url)
                                },
                                label = {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (option.id == "coe_results") Icons.Default.Public else Icons.Default.School,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyBlueLight,
                                    selectedLabelColor = RoyalBlueDeep,
                                    selectedLeadingIconColor = RoyalBluePrimary
                                ),
                                modifier = Modifier.testTag("au_portal_chip_${option.id}")
                            )
                        }
                    }

                    Text(
                        text = "Official University of Allahabad portal • Keep your Enrolment No. & Roll No. ready.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateTextSecondary
                    )
                }
            }

            if (isLoading && loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = RoyalBluePrimary,
                    trackColor = IceBlueMist
                )
            } else if (isLoading) {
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
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.setSupportMultipleWindows(false)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                    isLoading = newProgress < 100
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    pageErrorMessage = null
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    loadProgress = 100
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (target.isBlank()) return true
                                    val lower = target.lowercase()
                                    // Direct PDF marksheets open cleanly in external browser/viewer
                                    if (lower.endsWith(".pdf")) {
                                        openInExternalBrowser(target)
                                        return true
                                    }
                                    if (AuResultsPortalConfig.isOfficialAuUrl(target)) {
                                        return false
                                    }
                                    if (lower.startsWith("https://") || lower.startsWith("http://")) {
                                        openInExternalBrowser(target)
                                    }
                                    return true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isLoading = false
                                        pageErrorMessage =
                                            "Could not load the official Allahabad University portal right now. Check your internet connection or open it in your browser."
                                    }
                                }
                            }

                            loadUrl(selectedPortal.url)
                            webViewRef = this
                        }
                    }
                )

                val errorMsg = pageErrorMessage
                if (errorMsg != null) {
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
                            text = "Portal Temporarily Unavailable",
                            style = MaterialTheme.typography.titleLarge,
                            color = NavyDeep,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMsg,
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
                                onClick = {
                                    pageErrorMessage = null
                                    isLoading = true
                                    webViewRef?.loadUrl(selectedPortal.url)
                                },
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
                                onClick = { openInExternalBrowser(selectedPortal.url) },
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
}
