package com.example.frogreader.ui.library

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.frogreader.R
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.encodeMarkdownBundleAttachment
import com.example.frogreader.ui.reader.MarkdownBundleAttachment
import com.example.frogreader.ui.reader.MarkdownBundleAttachmentKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun markdownBundleNativeAttachmentFor(entry: MarkdownBundleFileEntry): MarkdownBundleAttachment? {
    val kind = when (entry.kind) {
        MarkdownBundleFileKind.PDF -> MarkdownBundleAttachmentKind.PDF
        MarkdownBundleFileKind.CANVAS -> MarkdownBundleAttachmentKind.CANVAS
        MarkdownBundleFileKind.BASE -> MarkdownBundleAttachmentKind.BASE
        else -> return null
    }
    val target = encodeMarkdownBundleAttachment(MarkdownBundleArchive.Destination(entry.path, ""))
    return MarkdownBundleAttachment(kind = kind, target = target)
}

internal fun resolveMarkdownBundleExternalMimeType(
    fileName: String,
    kind: MarkdownBundleFileKind,
): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val explicit = when (ext) {
        // Audio
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg", "oga" -> "audio/ogg"
        "flac" -> "audio/flac"
        "opus" -> "audio/opus"
        "wma" -> "audio/x-ms-wma"
        // Video
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "ogv" -> "video/ogg"
        // Images
        "png" -> "image/png"
        "jpg", "jpeg", "jpe" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "avif" -> "image/avif"
        "heic", "heif" -> "image/heic"
        "svg" -> "image/svg+xml"
        // Documents & common files
        "pdf" -> "application/pdf"
        "txt", "log", "csv" -> "text/plain"
        "json", "canvas" -> "application/json"
        "yaml", "yml", "base" -> "text/yaml"
        "html", "htm" -> "text/html"
        "xml" -> "application/xml"
        "zip" -> "application/zip"
        "epub" -> "application/epub+zip"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> null
    }
    if (explicit != null) return explicit

    val platform = if (ext.isNotEmpty()) {
        runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
    } else {
        null
    }
    if (!platform.isNullOrBlank()) return platform

    return when (kind) {
        MarkdownBundleFileKind.AUDIO -> "audio/*"
        MarkdownBundleFileKind.VIDEO -> "video/*"
        MarkdownBundleFileKind.IMAGE -> "image/*"
        MarkdownBundleFileKind.PDF -> "application/pdf"
        else -> "*/*"
    }
}

internal fun launchMarkdownBundleExternalApp(
    context: Context,
    prepared: BookRepository.PreparedBundleExternalFile,
): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.bookfiles", prepared.file)
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, prepared.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, prepared.displayName, uri)
    }
    val chooserTitle = context.getString(R.string.markdown_bundle_open_with_chooser, prepared.displayName)
    val chooser = Intent.createChooser(viewIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

internal suspend fun openMarkdownBundleExternalEntry(
    context: Context,
    repository: BookRepository,
    book: Book,
    path: String,
    kind: MarkdownBundleFileKind,
) {
    val fileName = path.substringAfterLast('/')
    val mimeType = resolveMarkdownBundleExternalMimeType(fileName, kind)
    try {
        val prepared = repository.prepareMarkdownBundleExternalFile(
            book = book,
            path = path,
            mimeType = mimeType,
        )
        withContext(Dispatchers.Main) {
            val launched = launchMarkdownBundleExternalApp(context, prepared)
            if (!launched) {
                Toast.makeText(context, R.string.markdown_bundle_no_app_for_file, Toast.LENGTH_SHORT).show()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, R.string.markdown_bundle_open_file_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
