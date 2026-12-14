package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

data class AuResultAnnouncement(
    val id: String,
    val title: String,
    val session: String,
    val declaredDate: String,
    val detailUrl: String,
    val isBaRelated: Boolean
)

sealed interface AuResultsFetchState {
    data object Loading : AuResultsFetchState
    data class Success(
        val announcements: List<AuResultAnnouncement>,
        val fetchedAtEpochMs: Long,
        val sourceUrl: String
    ) : AuResultsFetchState

    data class Error(
        val message: String,
        val sourceUrl: String
    ) : AuResultsFetchState
}

/**
 * Pure, unit-testable HTML parser and URL allowlist for official Allahabad University
 * examination results:
 * - Official Results Listing: https://coe.allduniv.ac.in/result/
 * - Official Student Result Portal: https://uoa.eighteenpixels.com/student/result/semester
 *
 * Strictly extracts only announcements actually returned by the official website.
 * Never fabricates or hardcodes result announcements.
 */
object AuResultsPortalConfig {
    const val OFFICIAL_RESULTS_LISTING_URL = "https://coe.allduniv.ac.in/result/"
    const val OFFICIAL_STUDENT_RESULT_PORTAL_URL = "https://uoa.eighteenpixels.com/student/result/semester"
    const val OFFICIAL_UNIVERSITY_URL = "https://allduniv.ac.in/"

    private val allowedHostSuffixes = listOf(
        "allduniv.ac.in",
        "eighteenpixels.com",
        "samarth.ac.in",
        "samarth.edu.in"
    )

    fun isOfficialAuResultUrl(rawUrl: String): Boolean {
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

    fun resolveUrl(href: String, baseUrl: String = OFFICIAL_RESULTS_LISTING_URL): String {
        val clean = href.trim()
        if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("javascript:", ignoreCase = true)) {
            return OFFICIAL_STUDENT_RESULT_PORTAL_URL
        }
        return runCatching {
            URI(baseUrl).resolve(clean).toString()
        }.getOrDefault(OFFICIAL_STUDENT_RESULT_PORTAL_URL)
    }
}

object AuResultsHtmlParser {
    private val SCRIPT_STYLE_REGEX = Regex(
        """<(script|style|noscript)[^>]*>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE
    )
    private val TR_REGEX = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<t[dh]\b[^>]*>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)
    private val LI_REGEX = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val ANCHOR_REGEX = Regex(
        """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE
    )
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val SESSION_REGEX = Regex("""\b(20\d{2}\s*[-–/]\s*(?:20)?\d{2})\b""")
    private val DATE_REGEX = Regex(
        """\b(?:\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}|\d{4}-\d{2}-\d{2}|(?:\d{1,2}\s+)?(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\.?\s+\d{1,2},?\s+\d{4}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\.?\s+\d{4})\b""",
        RegexOption.IGNORE_CASE
    )

    // Matches B.A. / BA / Bachelor of Arts while excluding MBA / BBA / BCA / B.Sc. / B.Com.
    private val BA_EXCLUDE_REGEX = Regex(
        """\b(?:m\.?\s*b\.?\s*a|b\.?\s*b\.?\s*a|b\.?\s*c\.?\s*a|b\.?\s*sc|b\.?\s*com|m\.?\s*sc|m\.?\s*com|ll\.?\s*b|b\.?\s*tech)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BA_INCLUDE_REGEX = Regex(
        """(?:\bbachelor\s+of\s+arts\b|\bb\.?\s*a\.?(?:\s|\(|-|/|$|,|\[))""",
        RegexOption.IGNORE_CASE
    )

    private val RESULT_HINT_REGEX = Regex(
        """\b(?:result|b\.?\s*a\.?|semester|annual|part\s*[iv1-3]+|nep|exam|declaration|marksheet|score|merit|declared)\b""",
        RegexOption.IGNORE_CASE
    )

    private val HEADER_NOISE_SET = setOf(
        "s.no", "s.no.", "sr.no", "sr.no.", "sl.no", "sl.no.", "serial no",
        "course", "course name", "examination", "exam name", "result", "results",
        "date", "declaration date", "declared on", "session", "action", "link", "view", "check result"
    )

    fun isBaAnnouncement(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return false
        val withoutExcluded = BA_EXCLUDE_REGEX.replace(cleaned, " ")
        return BA_INCLUDE_REGEX.containsMatchIn(withoutExcluded)
    }

    fun parseAnnouncements(
        html: String,
        baseUrl: String = AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL
    ): List<AuResultAnnouncement> {
        if (html.isBlank()) return emptyList()
        val sanitized = SCRIPT_STYLE_REGEX.replace(html, " ")
        val collected = LinkedHashMap<String, AuResultAnnouncement>()

        // Pass 1: Extract structured table rows (standard on coe.allduniv.ac.in/result/)
        for (rowMatch in TR_REGEX.findAll(sanitized)) {
            val rowHtml = rowMatch.groupValues[1]
            val cells = TD_REGEX.findAll(rowHtml).map { it.groupValues[1] }.toList()
            if (cells.isEmpty()) continue

            val plainCells = cells.map { cleanText(it) }.filter { it.isNotBlank() }
            if (plainCells.isEmpty()) continue
            if (plainCells.all { it.lowercase() in HEADER_NOISE_SET || it.all(Char::isDigit) }) continue

            var declaredDate = ""
            var session = ""
            var titleCandidate = ""

            for (cell in plainCells) {
                if (cell.length <= 4 && cell.all { it.isDigit() || it == '.' }) continue
                val dateMatch = DATE_REGEX.find(cell)
                if (declaredDate.isEmpty() && dateMatch != null) {
                    declaredDate = dateMatch.value.trim()
                    // If cell is purely a date, skip using it as the title
                    if (cell.length <= declaredDate.length + 4) continue
                }
                val sessionMatch = SESSION_REGEX.find(cell)
                if (session.isEmpty() && sessionMatch != null) {
                    session = sessionMatch.groupValues[1].replace(" ", "")
                    if (cell.length <= session.length + 10 && cell.lowercase().contains("session")) continue
                }
                if (cell.lowercase() in HEADER_NOISE_SET) continue
                if (cell.length > titleCandidate.length) {
                    titleCandidate = cell
                }
            }

            if (titleCandidate.length < 4) continue
            if (!RESULT_HINT_REGEX.containsMatchIn(titleCandidate) && declaredDate.isEmpty()) continue

            if (session.isEmpty()) {
                session = SESSION_REGEX.find(titleCandidate)?.groupValues?.get(1)?.replace(" ", "").orEmpty()
            }

            val anchorHref = ANCHOR_REGEX.find(rowHtml)?.groupValues?.get(1).orEmpty()
            val detailUrl = if (anchorHref.isNotBlank()) {
                AuResultsPortalConfig.resolveUrl(anchorHref, baseUrl)
            } else {
                AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL
            }

            val dedupKey = "${titleCandidate.lowercase()}|${declaredDate.lowercase()}"
            if (!collected.containsKey(dedupKey)) {
                collected[dedupKey] = AuResultAnnouncement(
                    id = "au_res_${collected.size}_${dedupKey.hashCode().toUInt()}",
                    title = titleCandidate,
                    session = session,
                    declaredDate = declaredDate,
                    detailUrl = detailUrl,
                    isBaRelated = isBaAnnouncement(titleCandidate)
                )
            }
        }

        // Pass 2: Extract list items / anchor notices if no table entries were found
        if (collected.isEmpty()) {
            for (liMatch in LI_REGEX.findAll(sanitized)) {
                val itemHtml = liMatch.groupValues[1]
                val text = cleanText(itemHtml)
                if (text.length < 8 || text.length > 260) continue
                if (!RESULT_HINT_REGEX.containsMatchIn(text)) continue
                if (text.lowercase() in HEADER_NOISE_SET) continue

                val date = DATE_REGEX.find(text)?.value?.trim().orEmpty()
                val session = SESSION_REGEX.find(text)?.groupValues?.get(1)?.replace(" ", "").orEmpty()
                val href = ANCHOR_REGEX.find(itemHtml)?.groupValues?.get(1).orEmpty()
                val detailUrl = if (href.isNotBlank()) {
                    AuResultsPortalConfig.resolveUrl(href, baseUrl)
                } else {
                    AuResultsPortalConfig.OFFICIAL_STUDENT_RESULT_PORTAL_URL
                }

                val dedupKey = "${text.lowercase()}|${date.lowercase()}"
                if (!collected.containsKey(dedupKey)) {
                    collected[dedupKey] = AuResultAnnouncement(
                        id = "au_li_${collected.size}_${dedupKey.hashCode().toUInt()}",
                        title = text,
                        session = session,
                        declaredDate = date,
                        detailUrl = detailUrl,
                        isBaRelated = isBaAnnouncement(text)
                    )
                }
            }
        }

        // Prioritize BA-related results first while preserving official declaration order within groups
        val all = collected.values.toList()
        return all.filter { it.isBaRelated } + all.filterNot { it.isBaRelated }
    }

    internal fun cleanText(fragment: String): String {
        val withoutTags = TAG_REGEX.replace(fragment, " ")
        val decoded = withoutTags
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&ndash;", "-")
            .replace("&mdash;", "-")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }
}

/**
 * Fetches live Allahabad University examination result announcements directly from the
 * official Controller of Examinations page (https://coe.allduniv.ac.in/result/).
 */
class AuResultsRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    suspend fun fetchLiveResultAnnouncements(
        sourceUrl: String = AuResultsPortalConfig.OFFICIAL_RESULTS_LISTING_URL
    ): AuResultsFetchState = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(sourceUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AuResultsFetchState.Error(
                        message = "The official Allahabad University results page returned HTTP ${response.code}. You can retry or open the official result portal directly.",
                        sourceUrl = sourceUrl
                    )
                }
                val finalUrl = response.request.url.toString()
                val parsed = AuResultsHtmlParser.parseAnnouncements(body, finalUrl)
                AuResultsFetchState.Success(
                    announcements = parsed,
                    fetchedAtEpochMs = System.currentTimeMillis(),
                    sourceUrl = finalUrl
                )
            }
        } catch (e: Exception) {
            AuResultsFetchState.Error(
                message = "Unable to connect to the official Allahabad University results website right now (${e.localizedMessage ?: "network error"}). Please check your internet connection, retry, or open the Student Result Portal.",
                sourceUrl = sourceUrl
            )
        }
    }
}
