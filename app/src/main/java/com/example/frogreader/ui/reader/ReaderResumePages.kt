package com.example.frogreader.ui.reader

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The page a book was left at with one neighbour on each side, already cut. Opening the book again draws these
 * pages without measuring the chapter up to them. They live next to the other page caches and under their limit.
 *
 * The key is that of the page index: the book's content, every setting that changes the layout and the screen.
 */
internal object ReaderResumePages {
    private const val Magic = 0x46525031
    private const val KeyBytes = 32
    private const val MaxBytes = 2 * 1024 * 1024
    /** Pages turned one after another are written once, when the reader stops at one of them. */
    private const val SettleMillis = 400L

    // Outlives the reader: closing a book right after a turn must not lose that turn.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun fileFor(dir: File, bookId: String): File = File(dir, "$bookId.resume")

    fun around(pages: List<BookPage>, page: Int): List<BookPage> =
        pages.subList((page - 1).coerceAtLeast(0), (page + 2).coerceAtMost(pages.size)).toList()

    fun saveSoon(file: File, pages: List<BookPage>, key: () -> ByteArray): Job = writer.launch {
        delay(SettleMillis)
        save(file, key(), pages)
    }

    fun save(file: File, key: ByteArray, pages: List<BookPage>): Boolean {
        require(key.size == KeyBytes)
        val parent = file.parentFile ?: return false
        val pending = File(parent, "${file.name}.tmp")
        return try {
            val batch = PaginationCache.encodeBatchBytes(pages)
            if (batch.size > MaxBytes || !parent.isDirectory && !parent.mkdirs()) return false
            DataOutputStream(pending.outputStream().buffered()).use {
                it.writeInt(Magic)
                it.write(key)
                it.writeInt(batch.size)
                it.write(batch)
            }
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        } finally {
            pending.delete()
        }
    }

    /** Null when the pages were cut for another layout or no longer fit the text. */
    fun load(file: File, key: ByteArray, items: List<ReaderItem>): List<BookPage>? = try {
        if (!file.isFile || file.length() > MaxBytes + 1024L) null
        else DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != Magic) return null
            val stored = ByteArray(KeyBytes).also(input::readFully)
            if (!stored.contentEquals(key)) return null
            val size = input.readInt()
            if (size !in 1..MaxBytes) return null
            val batch = ByteArray(size).also(input::readFully)
            PaginationCache.readBatch(batch, 0, size)?.restore(items)?.takeIf { it.isNotEmpty() }
        }
    } catch (_: IOException) {
        null
    }
}
