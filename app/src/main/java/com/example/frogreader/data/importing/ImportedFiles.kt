package com.example.frogreader.data.importing

import android.content.Context
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.BookMetadata
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_LINK_PREFIX
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_ORIGIN_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SYNCED_AT_KEY
import com.example.frogreader.data.model.TXT_LAYOUT_KEY
import com.example.frogreader.data.pdf.PdfOutlineCache
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** Fills in what the file says about itself. What the user has already set stays. */
internal fun Book.withParsedMetadata(
    metadata: BookMetadata,
    format: BookFormat,
    fileName: String,
    coverFileName: String?,
    contentHash: String?,
    sizeBytes: Long,
): Book = copy(
    author = author ?: metadata.authors.takeIf { it.isNotEmpty() }?.joinToString(", ")
        ?: metadata.author,
    format = format,
    fileName = fileName,
    coverFileName = coverFileName,
    contentHash = contentHash,
    sizeBytes = sizeBytes,
    genres = genres.ifEmpty { metadata.genres },
    series = series ?: metadata.series,
    seriesNumber = seriesNumber ?: metadata.seriesNumber,
    publisher = publisher ?: metadata.publisher,
    year = year ?: metadata.year,
    isbn = isbn ?: metadata.isbn,
    translators = translators.ifEmpty { metadata.translators },
    description = description ?: metadata.description,
    language = language ?: metadata.language,
    additionalMetadata = when {
        format == BookFormat.MD && fileName.endsWith(".mdzip", ignoreCase = true) ->
            additionalMetadata.filterKeys {
                it.startsWith(MARKDOWN_BUNDLE_LINK_PREFIX) ||
                    it == MARKDOWN_BUNDLE_ORIGIN_KEY ||
                    it == MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY ||
                    it == MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY ||
                    it == MARKDOWN_BUNDLE_INCLUDE_PDFS_KEY ||
                    it == MARKDOWN_BUNDLE_SYNCED_AT_KEY
            } + metadata.additionalMetadata + (MARKDOWN_BUNDLE_METADATA_KEY to "1")
        format == BookFormat.PDF -> additionalMetadata + metadata.additionalMetadata
        // Attaching the file again does not move the places that were saved in it.
        format == BookFormat.TXT -> metadata.additionalMetadata - TXT_LAYOUT_KEY +
            additionalMetadata.filterKeys { it == TXT_LAYOUT_KEY }
        else -> metadata.additionalMetadata
    },
)

internal fun importCoverId(id: String, format: BookFormat): String =
    if (format == BookFormat.PDF) "$id-pdf-${UUID.randomUUID()}" else id

internal fun moveBookFile(source: File, target: File) {
    if (!source.renameTo(target)) {
        try {
            source.copyTo(target, overwrite = true)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        source.delete()
    }
    // A book may lie in staging for an hour while its page is open. Its age counts from here, or
    // a cleanup running this very moment would take it for something forgotten long ago.
    target.setLastModified(System.currentTimeMillis())
}

internal suspend fun cachePdfOutline(context: Context?, file: File, hash: String?, metadata: BookMetadata) {
    val outline = metadata.pdfOutline ?: return
    val owner = context ?: return
    try {
        PdfOutlineCache(owner).write(file, hash, outline)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
    }
}
