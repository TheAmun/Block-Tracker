package com.example

import com.example.data.importer.GoogleDriveSheetFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleDriveSheetFetcherTest {

    @Test
    fun resolvesGoogleSheetsShareLinkWithFragmentGid() {
        val url = "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit#gid=123456"
        val resolved = GoogleDriveSheetFetcher.resolveShareUrl(url)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/htmlview/sheet?gid=123456",
            resolved.primaryDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/export?format=zip",
            resolved.fallbackDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/export?format=xlsx&gid=123456",
            resolved.tertiaryDownloadUrl
        )
        assertEquals(4, resolved.candidates.size)
        assertTrue(resolved.candidates[0].allowHtmlSpreadsheet)
        assertFalse(resolved.candidates[1].allowHtmlSpreadsheet)
    }

    @Test
    fun resolvesGoogleSheetsLinkWithoutGidUsingZipFirst() {
        val url = "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit?usp=sharing"
        val resolved = GoogleDriveSheetFetcher.resolveShareUrl(url)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/export?format=zip",
            resolved.primaryDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/htmlview",
            resolved.fallbackDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/export?format=xlsx",
            resolved.tertiaryDownloadUrl
        )
    }

    @Test
    fun resolvesGoogleSheetsLinkWithAccountIndexAndQueryGid() {
        val url = "https://docs.google.com/spreadsheets/u/1/d/1AbCdEfGhIjKlMnOpQrStUvWxYz012345/edit?gid=999&usp=sharing"
        val resolved = GoogleDriveSheetFetcher.resolveShareUrl(url)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz012345/htmlview/sheet?gid=999",
            resolved.primaryDownloadUrl
        )
    }

    @Test
    fun resolvesPublishedGoogleSheetsLink() {
        val url = "https://docs.google.com/spreadsheets/d/e/2PACX-1vQSamplePublishedKey123456789/pubhtml"
        val resolved = GoogleDriveSheetFetcher.resolveShareUrl(url)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/e/2PACX-1vQSamplePublishedKey123456789/pubhtml",
            resolved.primaryDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/e/2PACX-1vQSamplePublishedKey123456789/pub?output=xlsx",
            resolved.fallbackDownloadUrl
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/e/2PACX-1vQSamplePublishedKey123456789/pub?output=csv",
            resolved.tertiaryDownloadUrl
        )
    }

    @Test
    fun resolvesGoogleDriveFileShareLink() {
        val url = "https://drive.google.com/file/d/1a2B3c4D5e6F7g8H9i0J_kLmNoPqRsTuV/view?usp=sharing"
        val resolved = GoogleDriveSheetFetcher.resolveShareUrl(url)
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1a2B3c4D5e6F7g8H9i0J_kLmNoPqRsTuV&export=download&confirm=t",
            resolved.primaryDownloadUrl
        )
    }

    @Test
    fun rejectsNonGoogleAndUnsafeUrls() {
        val unsafeUrls = listOf(
            "https://example.com/sheet.xlsx",
            "http://127.0.0.1/spreadsheets/d/123456789012/edit",
            "http://169.254.169.254/latest/meta-data/",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "https://docs.google.com.evil.com/spreadsheets/d/123456789012/edit"
        )
        for (bad in unsafeUrls) {
            var threw = false
            try {
                GoogleDriveSheetFetcher.resolveShareUrl(bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected URL to be rejected: $bad", threw)
        }
    }

    @Test
    fun validatesRedirectHostsStrictly() {
        assertTrue(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("docs.google.com"))
        assertTrue(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("drive.usercontent.google.com"))
        assertTrue(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("doc-04-8s-sheets.googleusercontent.com"))
        assertFalse(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("evil-google.com"))
        assertFalse(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("google.com.attacker.net"))
        assertFalse(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("127.0.0.1"))
        assertFalse(GoogleDriveSheetFetcher.isAllowedGoogleRedirectHost("localhost"))
    }

    @Test
    fun extractsAndSanitizesFilenameFromContentDisposition() {
        assertEquals(
            "Block 2 Guide.xlsx",
            GoogleDriveSheetFetcher.extractFileNameFromHeader(
                "attachment; filename=\"Block_2.xlsx\"; filename*=UTF-8''Block%202%20Guide.xlsx",
                "fallback.xlsx"
            )
        )
        assertEquals(
            "evil.xlsx",
            GoogleDriveSheetFetcher.extractFileNameFromHeader(
                "attachment; filename=\"../../etc/evil.xlsx\"",
                "fallback.xlsx"
            )
        )
    }

    @Test
    fun detectsHtmlLoginResponsesVsGoogleSheetHtml() {
        assertTrue(
            GoogleDriveSheetFetcher.looksLikeHtmlResponse(
                "text/html; charset=utf-8",
                "hello".toByteArray()
            )
        )
        assertTrue(
            GoogleDriveSheetFetcher.looksLikeHtmlResponse(
                null,
                "  <!DOCTYPE html><html><body>Sign in</body></html>".toByteArray()
            )
        )
        assertFalse(
            GoogleDriveSheetFetcher.looksLikeHtmlResponse(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                byteArrayOf(0x50, 0x4B, 0x03, 0x04)
            )
        )

        val sheetHtml = "<!DOCTYPE html><html><body><table class=\"waffle\"><tbody><tr><td>Anatomy</td></tr></tbody></table></body></html>"
        assertTrue(GoogleDriveSheetFetcher.looksLikeGoogleSheetHtml(sheetHtml.toByteArray()))
        assertFalse(GoogleDriveSheetFetcher.looksLikeGoogleLoginHtml(sheetHtml.toByteArray()))

        val loginHtml = "<!DOCTYPE html><html><head><title>Sign in - Google Accounts</title></head><body><a href=\"https://accounts.google.com/ServiceLogin\">Sign in</a></body></html>"
        assertTrue(GoogleDriveSheetFetcher.looksLikeGoogleLoginHtml(loginHtml.toByteArray()))
        assertFalse(GoogleDriveSheetFetcher.looksLikeGoogleSheetHtml(loginHtml.toByteArray()))
    }
}
