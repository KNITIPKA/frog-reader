package com.example.frogreader.data.pdf

import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * The size of every page of a document, kept between openings, so that a long PDF is laid out at
 * once and opens at any page as fast as at the first. Disposable: a missing or damaged record only
 * means that the sizes are read again. Sizes are width and height of page 0, of page 1 and so on.
 */
internal class PdfPageSizeCache(
    private val root: File,
    private val maxEntries: Int = 256,
) {
    constructor(context: Context) : this(File(context.cacheDir, "pdf-page-sizes"))

    /** Names one version of [file]; null when there is nothing to name. */
    fun keyOf(file: File): String? {
        val length = file.length()
        val modified = file.lastModified()
        if (length <= 0L || modified <= 0L) return null
        return MessageDigest.getInstance("SHA-256")
            .digest("$VERSION\n${file.absoluteFile.normalize().path}\n$length\n$modified".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun read(key: String): IntArray? = try {
        val record = File(root, key)
        if (!record.isFile) null
        else DataInputStream(record.inputStream().buffered()).use { input ->
            val count = input.readInt()
            require(count > 0 && record.length() == 4L + count * 4L)
            IntArray(count) { input.readInt() }
        }.also { record.setLastModified(System.currentTimeMillis()) }
    } catch (_: Exception) { null }

    fun write(key: String, sizes: IntArray) {
        if (sizes.isEmpty()) return
        var draft: File? = null
        try {
            root.mkdirs()
            // Two openings of one document may write at once; each has its own draft.
            draft = File.createTempFile("draft", null, root)
            DataOutputStream(draft.outputStream().buffered()).use { output ->
                output.writeInt(sizes.size)
                sizes.forEach(output::writeInt)
            }
            draft.renameTo(File(root, key))
            root.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(maxEntries).forEach { it.delete() }
        } catch (_: Exception) {
            // Reading never depends on this record.
        } finally {
            draft?.delete()
        }
    }

    private companion object {
        const val VERSION = 1
    }
}
