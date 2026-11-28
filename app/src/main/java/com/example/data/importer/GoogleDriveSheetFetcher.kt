package com.example.data.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class DownloadCandidate(
    val url: String,
    val defaultFileName: String,
    val allowHtmlSpreadsheet: Boolean = false
)

data class ResolvedDriveSheet(
    val primaryDownloadUrl: String,
    val fallbackDownloadUrl: String?,
    val defaultFileName: String,
    val tertiaryDownloadUrl: String? = null,
    val candidates: List<DownloadCandidate> = emptyList()
)

data class DownloadedSpreadsheet(
    val bytes: ByteArray,
    val fileName: String
)

class GoogleDriveSheetFetcher(
    private val client: OkHttpClient = defaultClient()
) {
    companion object {
        private const val MAX_DOWNLOAD_BYTES = 20 * 1024 * 1024
        private const val MAX_REDIRECTS = 5

        private val FILE_ID_REGEX = Regex("^[A-Za-z0-9_-]{10,160}$")
        private val GID_REGEX = Regex("^\\d{1,20}$")

        private val SHEETS_PUBLISHED_REGEX = Regex("/spreadsheets/(?:u/\\d+/)?d/e/([A-Za-z0-9_-]{10,160})")
        private val SHEETS_ID_REGEX = Regex("/spreadsheets/(?:u/\\d+/)?d/([A-Za-z0-9_-]{10,160})")
        private val DRIVE_FILE_ID_REGEX = Regex("/file/(?:u/\\d+/)?d/([A-Za-z0-9_-]{10,160})")
        private val FRAGMENT_GID_REGEX = Regex("(?:^|&)gid=(\\d{1,20})(?:&|$)")

        private val ALLOWED_INPUT_HOSTS = setOf(
            "docs.google.com",
            "sheets.google.com",
            "drive.google.com",
            "drive.usercontent.google.com"
        )

        private const val PRIVATE_SHEET_MESSAGE =
            "This Google Drive file is private. In Google Sheets or Drive, tap Share → General access → change to \"Anyone with the link\" (Viewer), then sync again."

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        fun isAllowedGoogleRedirectHost(host: String): Boolean {
            val lower = host.lowercase()
            return lower == "google.com" ||
                lower.endsWith(".google.com") ||
                lower == "googleusercontent.com" ||
                lower.endsWith(".googleusercontent.com")
        }

        fun resolveShareUrl(rawInput: String): ResolvedDriveSheet {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) {
                throw IllegalArgumentException("Please paste a Google Sheets or Google Drive link.")
            }

            val withScheme = when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
                trimmed.contains("://") -> throw IllegalArgumentException("Only secure https:// Google Drive or Google Sheets links are supported.")
                else -> "https://$trimmed"
            }

            val parsed = withScheme.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("That doesn't look like a valid Google Drive or Google Sheets URL.")

            val host = parsed.host.lowercase()
            if (host !in ALLOWED_INPUT_HOSTS) {
                throw IllegalArgumentException(
                    "Only Google Sheets (docs.google.com) and Google Drive (drive.google.com) share links are supported."
                )
            }

            val path = parsed.encodedPath
            val gid = extractGid(parsed)

            // 1. Published Google Sheet (/spreadsheets/d/e/{PUB_ID}/pub...)
            // Fetch published HTML first because Google Sheets preserves EVERY inline rich-text
            // hyperlink per cell in HTML (<a href="...">), whereas .xlsx only supports 1 hyperlink
            // per cell and .ods drops inline rich-text hyperlinks.
            val pubMatch = SHEETS_PUBLISHED_REGEX.find(path)
            if (host == "docs.google.com" && pubMatch != null) {
                val pubId = pubMatch.groupValues[1]
                val gidParams = if (gid != null) "&gid=$gid&single=true" else ""
                val htmlUrl = if (gid != null) {
                    "https://docs.google.com/spreadsheets/d/e/$pubId/pubhtml?gid=$gid&single=true"
                } else {
                    "https://docs.google.com/spreadsheets/d/e/$pubId/pubhtml"
                }
                val xlsxUrl = "https://docs.google.com/spreadsheets/d/e/$pubId/pub?output=xlsx$gidParams"
                val csvUrl = "https://docs.google.com/spreadsheets/d/e/$pubId/pub?output=csv$gidParams"
                return ResolvedDriveSheet(
                    primaryDownloadUrl = htmlUrl,
                    fallbackDownloadUrl = xlsxUrl,
                    defaultFileName = "Google_Sheet.html",
                    tertiaryDownloadUrl = csvUrl,
                    candidates = listOf(
                        DownloadCandidate(htmlUrl, "Google_Sheet.html", allowHtmlSpreadsheet = true),
                        DownloadCandidate(xlsxUrl, "Google_Sheet.xlsx", allowHtmlSpreadsheet = false),
                        DownloadCandidate(csvUrl, "Google_Sheet.csv", allowHtmlSpreadsheet = false)
                    )
                )
            }

            // 2. Standard Google Sheet (/spreadsheets/d/{FILE_ID}/edit...)
            // Google Sheets HTML exports (htmlview/sheet for a specific gid, or export?format=zip
            // "Web page .html zipped") preserve ALL inline rich-text hyperlinks inside a cell!
            val sheetMatch = SHEETS_ID_REGEX.find(path)
            if ((host == "docs.google.com" || host == "sheets.google.com") && sheetMatch != null) {
                val fileId = sheetMatch.groupValues[1]
                val gidParam = if (gid != null) "&gid=$gid" else ""
                val zipUrl = "https://docs.google.com/spreadsheets/d/$fileId/export?format=zip"
                val htmlViewUrl = if (gid != null) {
                    "https://docs.google.com/spreadsheets/d/$fileId/htmlview/sheet?gid=$gid"
                } else {
                    "https://docs.google.com/spreadsheets/d/$fileId/htmlview"
                }
                val xlsxUrl = "https://docs.google.com/spreadsheets/d/$fileId/export?format=xlsx$gidParam"
                val csvUrl = "https://docs.google.com/spreadsheets/d/$fileId/export?format=csv$gidParam"

                val candidates = if (gid != null) {
                    listOf(
                        DownloadCandidate(htmlViewUrl, "Google_Sheet.html", allowHtmlSpreadsheet = true),
                        DownloadCandidate(zipUrl, "Google_Sheet.zip", allowHtmlSpreadsheet = false),
                        DownloadCandidate(xlsxUrl, "Google_Sheet.xlsx", allowHtmlSpreadsheet = false),
                        DownloadCandidate(csvUrl, "Google_Sheet.csv", allowHtmlSpreadsheet = false)
                    )
                } else {
                    listOf(
                        DownloadCandidate(zipUrl, "Google_Sheet.zip", allowHtmlSpreadsheet = false),
                        DownloadCandidate(htmlViewUrl, "Google_Sheet.html", allowHtmlSpreadsheet = true),
                        DownloadCandidate(xlsxUrl, "Google_Sheet.xlsx", allowHtmlSpreadsheet = false),
                        DownloadCandidate(csvUrl, "Google_Sheet.csv", allowHtmlSpreadsheet = false)
                    )
                }
                return ResolvedDriveSheet(
                    primaryDownloadUrl = candidates[0].url,
                    fallbackDownloadUrl = candidates[1].url,
                    defaultFileName = candidates[0].defaultFileName,
                    tertiaryDownloadUrl = xlsxUrl,
                    candidates = candidates
                )
            }

            // 3. Google Drive uploaded spreadsheet (/file/d/{ID}/view, /open?id={ID}, /uc?id={ID}, /download?id={ID})
            val driveFileId = DRIVE_FILE_ID_REGEX.find(path)?.groupValues?.get(1)
                ?: parsed.queryParameter("id")?.trim()?.takeIf { FILE_ID_REGEX.matches(it) }

            if (driveFileId != null) {
                val primary = "https://drive.usercontent.google.com/download?id=$driveFileId&export=download&confirm=t"
                val fallback = "https://drive.google.com/uc?export=download&id=$driveFileId"
                return ResolvedDriveSheet(
                    primaryDownloadUrl = primary,
                    fallbackDownloadUrl = fallback,
                    defaultFileName = "Drive_Sheet.xlsx",
                    candidates = listOf(
                        DownloadCandidate(primary, "Drive_Sheet.xlsx", allowHtmlSpreadsheet = false),
                        DownloadCandidate(fallback, "Drive_Sheet.xlsx", allowHtmlSpreadsheet = false)
                    )
                )
            }

            throw IllegalArgumentException(
                "Could not find a Google Sheet or Drive file ID in that link. Copy the full share link from Google Sheets or Google Drive."
            )
        }

        private fun extractGid(url: HttpUrl): String? {
            val queryGid = url.queryParameter("gid")?.trim()
            if (queryGid != null && GID_REGEX.matches(queryGid)) return queryGid
            val fragment = url.fragment.orEmpty()
            val fragMatch = FRAGMENT_GID_REGEX.find(fragment)
            return fragMatch?.groupValues?.get(1)?.takeIf { GID_REGEX.matches(it) }
        }

        internal fun extractFileNameFromHeader(contentDisposition: String?, fallback: String): String {
            if (contentDisposition.isNullOrBlank()) return fallback

            // RFC 5987 filename*=UTF-8''...
            val extMatch = Regex("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')([^;]+)", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (extMatch != null) {
                val decoded = runCatching {
                    URLDecoder.decode(extMatch.groupValues[1].trim().trim('"'), StandardCharsets.UTF_8.name())
                }.getOrNull()
                val clean = sanitizeFileName(decoded)
                if (clean.isNotBlank()) return clean
            }

            // Standard filename="..."
            val stdMatch = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (stdMatch != null) {
                val clean = sanitizeFileName(stdMatch.groupValues[1])
                if (clean.isNotBlank()) return clean
            }

            return fallback
        }

        private fun sanitizeFileName(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.trim()
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("[\\r\\n\\t\\u0000-\\u001F]"), "")
                .take(120)
                .trim()
        }

        internal fun looksLikeHtmlResponse(contentType: String?, bytes: ByteArray): Boolean {
            if (contentType != null && contentType.lowercase().contains("text/html")) {
                return true
            }
            if (bytes.isEmpty()) return false
            val headLen = minOf(bytes.size, 256)
            val head = String(bytes, 0, headLen, StandardCharsets.UTF_8).trimStart().lowercase()
            return head.startsWith("<!doctype html") || head.startsWith("<html") || head.startsWith("<head")
        }

        internal fun looksLikeGoogleLoginHtml(bytes: ByteArray): Boolean {
            if (bytes.isEmpty()) return false
            val sampleLen = minOf(bytes.size, 8192)
            val sample = String(bytes, 0, sampleLen, StandardCharsets.UTF_8).lowercase()
            return sample.contains("accounts.google.com/servicelogin") ||
                sample.contains("accounts.google.com/v3/signin") ||
                sample.contains("sign in - google accounts") ||
                sample.contains("you need access") ||
                sample.contains("request access")
        }

        internal fun looksLikeGoogleSheetHtml(bytes: ByteArray): Boolean {
            if (bytes.isEmpty() || looksLikeGoogleLoginHtml(bytes)) return false
            val text = String(bytes, StandardCharsets.UTF_8)
            val lower = text.lowercase()
            val hasTable = lower.contains("<table") && lower.contains("<td")
            val isSheetMarkup = lower.contains("waffle") ||
                lower.contains("grid-container") ||
                lower.contains("row-headers-background") ||
                (lower.contains("<tr") && lower.contains("</td>"))
            return hasTable && isSheetMarkup
        }
    }

    suspend fun fetchSpreadsheet(rawShareUrl: String): DownloadedSpreadsheet = withContext(Dispatchers.IO) {
        val resolved = resolveShareUrl(rawShareUrl)
        val candidates = resolved.candidates.ifEmpty {
            buildList {
                add(DownloadCandidate(resolved.primaryDownloadUrl, resolved.defaultFileName))
                resolved.fallbackDownloadUrl?.let { add(DownloadCandidate(it, resolved.defaultFileName)) }
                resolved.tertiaryDownloadUrl?.let { add(DownloadCandidate(it, resolved.defaultFileName)) }
            }
        }

        var firstError: Exception? = null
        for ((index, candidate) in candidates.withIndex()) {
            try {
                return@withContext downloadWithSafeRedirects(
                    startUrl = candidate.url,
                    defaultFileName = candidate.defaultFileName,
                    allowHtmlSpreadsheet = candidate.allowHtmlSpreadsheet
                )
            } catch (err: Exception) {
                if (firstError == null) firstError = err
                val isAuthError = err.message?.contains("private", ignoreCase = true) == true
                if (isAuthError || index == candidates.lastIndex) {
                    throw firstError
                }
            }
        }
        throw firstError ?: IOException("Unable to download spreadsheet from Google Drive.")
    }

    suspend fun <T> fetchAndParseSpreadsheet(
        rawShareUrl: String,
        parse: (DownloadedSpreadsheet) -> T,
        hasHyperlinks: (T) -> Boolean,
        needsSupplement: (T) -> Boolean = { false },
        merge: (primary: T, supplement: T) -> T = { primary, _ -> primary }
    ): Pair<DownloadedSpreadsheet, T> = withContext(Dispatchers.IO) {
        val resolved = resolveShareUrl(rawShareUrl)
        val candidates = resolved.candidates.ifEmpty {
            buildList {
                add(DownloadCandidate(resolved.primaryDownloadUrl, resolved.defaultFileName))
                resolved.fallbackDownloadUrl?.let { add(DownloadCandidate(it, resolved.defaultFileName)) }
                resolved.tertiaryDownloadUrl?.let { add(DownloadCandidate(it, resolved.defaultFileName)) }
            }
        }

        var firstError: Exception? = null
        var bestPlainFallback: Pair<DownloadedSpreadsheet, T>? = null

        for ((index, candidate) in candidates.withIndex()) {
            // Skip plain CSV if we already have a valid parsed spreadsheet from an earlier richer format
            val isCsvCandidate = candidate.defaultFileName.endsWith(".csv", ignoreCase = true)
            if (isCsvCandidate && bestPlainFallback != null) {
                return@withContext bestPlainFallback
            }

            try {
                val downloaded = downloadWithSafeRedirects(
                    startUrl = candidate.url,
                    defaultFileName = candidate.defaultFileName,
                    allowHtmlSpreadsheet = candidate.allowHtmlSpreadsheet
                )
                var parsed = parse(downloaded)

                // Google Sheets HTML/ZIP exports preserve multiple inline hyperlinks per cell,
                // whereas Google Drive Smart Chips (e.g. PDF chips) can lose their href in HTML
                // while XLSX converts Smart Chips into real OOXML <hyperlink> URLs.
                // When we parsed an HTML/ZIP export and still have unlinked TEXT materials, also
                // fetch the XLSX export (if available) and merge its links into the HTML result.
                val isHtmlOrZip = candidate.allowHtmlSpreadsheet ||
                    candidate.defaultFileName.endsWith(".zip", ignoreCase = true) ||
                    candidate.defaultFileName.endsWith(".html", ignoreCase = true)
                if (isHtmlOrZip && needsSupplement(parsed)) {
                    val xlsxCandidate = candidates
                        .drop(index + 1)
                        .firstOrNull { it.defaultFileName.endsWith(".xlsx", ignoreCase = true) }
                    if (xlsxCandidate != null) {
                        runCatching {
                            val xlsxDownloaded = downloadWithSafeRedirects(
                                startUrl = xlsxCandidate.url,
                                defaultFileName = xlsxCandidate.defaultFileName,
                                allowHtmlSpreadsheet = false
                            )
                            val xlsxParsed = parse(xlsxDownloaded)
                            parsed = merge(parsed, xlsxParsed)
                        }
                    }
                }

                if (hasHyperlinks(parsed) || index == candidates.lastIndex) {
                    return@withContext downloaded to parsed
                }
                // Keep first valid non-link result, but check the next rich format in case it preserves links
                if (bestPlainFallback == null) {
                    bestPlainFallback = downloaded to parsed
                }
            } catch (err: Exception) {
                if (firstError == null) firstError = err
                val isAuthError = err.message?.contains("private", ignoreCase = true) == true
                if (isAuthError) {
                    throw err
                }
                if (index == candidates.lastIndex) {
                    if (bestPlainFallback != null) return@withContext bestPlainFallback
                    throw firstError
                }
            }
        }

        if (bestPlainFallback != null) return@withContext bestPlainFallback
        throw firstError ?: IOException("Unable to download spreadsheet from Google Drive.")
    }

    private fun downloadWithSafeRedirects(
        startUrl: String,
        defaultFileName: String,
        allowHtmlSpreadsheet: Boolean = false
    ): DownloadedSpreadsheet {
        var currentUrl = startUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid download URL.")

        var hops = 0
        while (hops <= MAX_REDIRECTS) {
            if (!currentUrl.isHttps || !isAllowedGoogleRedirectHost(currentUrl.host)) {
                throw IllegalStateException("Blocked redirect to an untrusted host.")
            }
            if (currentUrl.host.equals("accounts.google.com", ignoreCase = true)) {
                throw IllegalStateException(PRIVATE_SHEET_MESSAGE)
            }

            val request = Request.Builder()
                .url(currentUrl)
                .header(
                    "Accept",
                    "text/html, application/zip, application/vnd.openxmlformats-officedocument.spreadsheetml.sheet, text/csv, */*"
                )
                .header("User-Agent", "BlockTracker-Android/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                val code = response.code
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location")
                        ?: throw IOException("Google Drive returned an incomplete redirect.")
                    val nextUrl = currentUrl.resolve(location)
                        ?: throw IllegalStateException("Google Drive returned an invalid redirect URL.")
                    if (nextUrl.host.equals("accounts.google.com", ignoreCase = true)) {
                        throw IllegalStateException(PRIVATE_SHEET_MESSAGE)
                    }
                    if (!nextUrl.isHttps || !isAllowedGoogleRedirectHost(nextUrl.host)) {
                        throw IllegalStateException("Blocked redirect to an untrusted host.")
                    }
                    currentUrl = nextUrl
                    hops++
                    return@use
                }

                when (code) {
                    401, 403 -> throw IllegalStateException(PRIVATE_SHEET_MESSAGE)
                    404 -> throw IllegalStateException(
                        "Spreadsheet not found on Google Drive. Double-check that the share link is correct."
                    )
                }

                if (!response.isSuccessful) {
                    throw IOException("Google Drive returned HTTP $code. Please try again.")
                }

                val body = response.body ?: throw IOException("Empty response from Google Drive.")
                val bytes = readBounded(body.byteStream(), MAX_DOWNLOAD_BYTES)
                val contentType = response.header("Content-Type")

                if (looksLikeHtmlResponse(contentType, bytes)) {
                    if (allowHtmlSpreadsheet && looksLikeGoogleSheetHtml(bytes)) {
                        val fileName = extractFileNameFromHeader(
                            response.header("Content-Disposition"),
                            defaultFileName
                        ).let { name ->
                            if (name.endsWith(".html", true) || name.endsWith(".htm", true)) name else "$name.html"
                        }
                        return DownloadedSpreadsheet(bytes = bytes, fileName = fileName)
                    }
                    if (looksLikeGoogleLoginHtml(bytes) || !allowHtmlSpreadsheet) {
                        throw IllegalStateException(PRIVATE_SHEET_MESSAGE)
                    }
                    throw IOException("Google Sheets HTML view did not contain a readable table.")
                }

                val fileName = extractFileNameFromHeader(
                    response.header("Content-Disposition"),
                    defaultFileName
                )
                return DownloadedSpreadsheet(bytes = bytes, fileName = fileName)
            }
        }

        throw IOException("Too many redirects while fetching from Google Drive.")
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Google Drive file exceeds the 20 MB limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
