package com.example.data.local

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredFileInfo(
    val absolutePath: String,
    val displayName: String
)

class FileStorageHelper(private val context: Context) {

    fun getDisplayName(uri: Uri, fallback: String): String {
        val resolver = context.contentResolver
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    suspend fun copyUriToInternalStorage(
        uri: Uri,
        subFolder: String,
        defaultExtension: String
    ): StoredFileInfo = withContext(Dispatchers.IO) {
        val displayName = getDisplayName(uri, "study_file.$defaultExtension")
        val mimeExt = context.contentResolver.getType(uri)?.let {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(it)
        }
        val nameExt = displayName.substringAfterLast('.', "").lowercase()
            .takeIf { it.length in 1..6 && it.all { ch -> ch.isLetterOrDigit() } }
        val ext = nameExt ?: mimeExt ?: defaultExtension

        val dir = File(File(context.filesDir, "materials"), subFolder)
        if (!dir.exists()) {
            dir.mkdirs()
        }

        val targetFile = File(dir, "${UUID.randomUUID()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(targetFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Could not open selected file.")

        StoredFileInfo(
            absolutePath = targetFile.absolutePath,
            displayName = displayName
        )
    }

    suspend fun deleteLocalFile(path: String?) = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext
        try {
            val file = File(path)
            val baseDir = File(context.filesDir, "materials").canonicalFile
            if (file.exists() && file.canonicalFile.path.startsWith(baseDir.path)) {
                file.delete()
            }
        } catch (_: Exception) {
            // Ignore cleanup failure
        }
    }

    fun openFileExternally(path: String, mimeType: String): Boolean {
        val file = File(path)
        if (!file.exists()) return false
        return try {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeAndValidateUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = Uri.parse(withScheme)
        val scheme = parsed.scheme?.lowercase()
        val host = parsed.host
        return if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && host.contains('.')) {
            withScheme
        } else {
            null
        }
    }

    fun openWebLink(url: String): Boolean {
        val validUrl = normalizeAndValidateUrl(url) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(validUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
