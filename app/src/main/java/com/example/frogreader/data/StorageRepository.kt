package com.example.frogreader.data

import android.content.Context
import com.example.frogreader.data.db.DatabaseManager
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.parser.BookParsers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

data class StorageBreakdown(
    val booksBytes: Long = 0L,
    val booksCount: Int = 0,
    val coversBytes: Long = 0L,
    val coversCount: Int = 0,
    val fontsBytes: Long = 0L,
    val fontsCount: Int = 0,
    val readerCacheBytes: Long = 0L,
    val databaseBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = booksBytes + coversBytes + fontsBytes + readerCacheBytes + databaseBytes
}

data class StorageOptimizationOpportunity(
    val plainFb2Count: Int = 0,
    val plainFb2Bytes: Long = 0L,
    val oversizedCoverCount: Int = 0,
    val oversizedCoverBytes: Long = 0L,
) {
    val totalItems: Int
        get() = plainFb2Count + oversizedCoverCount

    val hasWork: Boolean
        get() = totalItems > 0
}

data class StorageSnapshot(
    val breakdown: StorageBreakdown = StorageBreakdown(),
    val optimization: StorageOptimizationOpportunity = StorageOptimizationOpportunity(),
)

data class StorageClearResult(
    val freedBytes: Long,
    val snapshot: StorageSnapshot,
)

data class StorageOptimizationResult(
    val fb2Compressed: Int,
    val coversOptimized: Int,
    val freedBytes: Long,
    val snapshot: StorageSnapshot,
)

/**
 * Measures app-private storage usage, clears regenerable reader caches safely without affecting
 * user data or pinned active readers, and compacts legacy plain `.fb2` files and oversized covers.
 */
open class StorageRepository(
    private val context: Context?,
    private val bookRepository: BookRepository,
    private val filesRootOverride: File? = null,
    private val cacheRootOverride: File? = null,
) {
    private val operationMutex = Mutex()

    private val filesRoot: File
        get() = filesRootOverride ?: context?.filesDir ?: bookRepository.filesRoot

    private val readerCacheRoot: File
        get() = cacheRootOverride ?: context?.cacheDir ?: bookRepository.readerCacheRoot

    private val auxiliaryCacheRoot: File
        get() = cacheRootOverride ?: context?.cacheDir ?: File(filesRoot, "cache")

    open suspend fun measure(): StorageSnapshot = withContext(Dispatchers.IO) {
        val booksDir = File(filesRoot, "books")
        val coversDir = File(filesRoot, "covers")
        val fontsDir = File(filesRoot, "fonts")

        val booksStats = measureTree(booksDir)
        val coversStats = measureTree(coversDir)
        val fontsStats = measureTree(fontsDir)
        val databaseBytes = measureDatabaseBytes()
        val readerCacheBytes = measureReaderCacheBytes()

        val optimization = measureOptimizationOpportunity(booksDir, coversDir)

        StorageSnapshot(
            breakdown = StorageBreakdown(
                booksBytes = booksStats.bytes,
                booksCount = booksStats.count,
                coversBytes = coversStats.bytes,
                coversCount = coversStats.count,
                fontsBytes = fontsStats.bytes,
                fontsCount = fontsStats.count,
                readerCacheBytes = readerCacheBytes,
                databaseBytes = databaseBytes,
            ),
            optimization = optimization,
        )
    }

    open suspend fun clearReaderCache(): StorageClearResult = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            val beforeBytes = measureReaderCacheBytes()

            bookRepository.clearAllReaderCaches()

            val auxiliaryRoots = distinctCanonicalDirs(listOf(auxiliaryCacheRoot, readerCacheRoot))
            for (root in auxiliaryRoots) {
                for (dirName in AUXILIARY_CACHE_DIRS) {
                    deleteTreeNoFollow(File(root, dirName))
                }
            }

            val afterSnapshot = measure()
            val freed = (beforeBytes - afterSnapshot.breakdown.readerCacheBytes).coerceAtLeast(0L)
            StorageClearResult(
                freedBytes = freed,
                snapshot = afterSnapshot,
            )
        }
    }

    open suspend fun optimizeExistingLibrary(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): StorageOptimizationResult = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            val booksDir = File(filesRoot, "books")
            val coversDir = File(filesRoot, "covers")

            if (!canMutateLibrarySafely()) {
                return@withContext StorageOptimizationResult(
                    fb2Compressed = 0,
                    coversOptimized = 0,
                    freedBytes = 0L,
                    snapshot = measure(),
                )
            }

            val candidates = collectOptimizationCandidates(booksDir, coversDir)
            val total = candidates.plainFb2BookIds.size + candidates.oversizedCoverFileNames.size
            if (total == 0) {
                return@withContext StorageOptimizationResult(
                    fb2Compressed = 0,
                    coversOptimized = 0,
                    freedBytes = 0L,
                    snapshot = measure(),
                )
            }

            var done = 0
            var fb2Compressed = 0
            var coversOptimized = 0
            var freedBytes = 0L

            for (bookId in candidates.plainFb2BookIds) {
                currentCoroutineContext().ensureActive()
                try {
                    val saved = bookRepository.optimizeLegacyFb2File(bookId)
                    if (saved != null) {
                        fb2Compressed++
                        freedBytes = freedBytes.plusCapped(saved)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // The book itself is untouched. Offering it again would fail the same way.
                    unpackable += bookId
                }
                done++
                onProgress(done, total)
            }

            for (coverName in candidates.oversizedCoverFileNames) {
                currentCoroutineContext().ensureActive()
                try {
                    val cover = File(coversDir, coverName)
                    val key = coverKey(coverName, cover.length())
                    val saved = bookRepository.optimizeCoverFile(coverName)
                    // Not reached by the time-limited check: find out now, so it is not offered again for nothing.
                    if (saved == null) shrinkable.computeIfAbsent(key) { bookRepository.canShrinkCover(cover) }
                    if (saved != null) {
                        coversOptimized++
                        freedBytes = freedBytes.plusCapped(saved)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Per-item failure skips cleanly without corrupting other covers.
                }
                done++
                onProgress(done, total)
            }

            saveShrinkable()
            StorageOptimizationResult(
                fb2Compressed = fb2Compressed,
                coversOptimized = coversOptimized,
                freedBytes = freedBytes,
                snapshot = measure(),
            )
        }
    }

    private suspend fun canMutateLibrarySafely(): Boolean {
        val loaded = try {
            bookRepository.awaitLoaded()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
        return loaded && bookRepository.canMutateStorage() &&
            !DatabaseManager.hasPendingRestoreArtifacts(filesRoot)
    }

    private data class OptimizationCandidates(
        val plainFb2BookIds: List<String> = emptyList(),
        val plainFb2Bytes: Long = 0L,
        val oversizedCoverFileNames: List<String> = emptyList(),
        val oversizedCoverBytes: Long = 0L,
    )

    private suspend fun measureOptimizationOpportunity(
        booksDir: File,
        coversDir: File,
    ): StorageOptimizationOpportunity {
        if (!canMutateLibrarySafely()) return StorageOptimizationOpportunity()
        val candidates = collectOptimizationCandidates(booksDir, coversDir)
        return StorageOptimizationOpportunity(
            plainFb2Count = candidates.plainFb2BookIds.size,
            plainFb2Bytes = candidates.plainFb2Bytes,
            oversizedCoverCount = candidates.oversizedCoverFileNames.size,
            oversizedCoverBytes = candidates.oversizedCoverBytes,
        )
    }

    private suspend fun collectOptimizationCandidates(
        booksDir: File,
        coversDir: File,
    ): OptimizationCandidates {
        val plainFb2BookIds = ArrayList<String>()
        var plainFb2Bytes = 0L
        val books = try {
            bookRepository.books.value
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            emptyList()
        }

        for (book in books) {
            if (book.format != BookFormat.FB2 || book.id in unpackable) continue
            val name = book.fileName?.takeIf(::isSafeFileName) ?: continue
            val file = File(booksDir, name)
            val size = regularFileSizeNoFollow(file) ?: continue
            if (size <= 0L) continue
            // A damaged file cannot be packed, so it is not offered.
            if (!BookParsers.isZippedFb2(file) && BookParsers.looksLikePlainFb2(file)) {
                plainFb2BookIds += book.id
                plainFb2Bytes = plainFb2Bytes.plusCapped(size)
            }
        }

        val oversizedCoverNames = ArrayList<String>()
        var oversizedCoverBytes = 0L
        var checked = false
        val referencedCovers = try {
            bookRepository.referencedCoverFileNames()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            emptySet()
        }

        val checksUntil = System.nanoTime() + COVER_CHECK_NANOS
        for (coverName in referencedCovers.sorted()) {
            currentCoroutineContext().ensureActive()
            if (!isSafeFileName(coverName)) continue
            val file = File(coversDir, coverName)
            val size = regularFileSizeNoFollow(file) ?: continue
            if (size <= BookCoverOptimizer.SKIP_REENCODE_BELOW_BYTES) continue
            val prefix = runCatching {
                file.inputStream().use { BookParsers.readPrefix(it, 512) }
            }.getOrNull() ?: continue
            if (BookCoverOptimizer.isAnimatedGif(prefix) ||
                BookCoverOptimizer.looksLikeSvg(prefix) ||
                BookCoverOptimizer.isAlreadyBoundedWebp(prefix)
            ) continue
            // Size alone does not tell: many covers are as small as they can be. Offering those would
            // make a button that does nothing, so each one is tried once and the answer is remembered.
            val key = coverKey(coverName, size)
            if (!shrinkable.containsKey(key) && System.nanoTime() < checksUntil) {
                shrinkable[key] = runCatching { bookRepository.canShrinkCover(file) }.getOrDefault(false)
                checked = true
            }
            if (shrinkable[key] == false) continue
            oversizedCoverNames += coverName
            oversizedCoverBytes = oversizedCoverBytes.plusCapped(size)
        }

        if (checked) saveShrinkable()

        return OptimizationCandidates(
            plainFb2BookIds = plainFb2BookIds,
            plainFb2Bytes = plainFb2Bytes,
            oversizedCoverFileNames = oversizedCoverNames,
            oversizedCoverBytes = oversizedCoverBytes,
        )
    }

    /** Books that failed to be packed. Only until the next start: the reason may have been a full disk. */
    private val unpackable: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun coverKey(name: String, size: Long) = "$size $name"

    /** Cover by size and name: can it become smaller. Kept in the cache, because it can always be found out again. */
    private val shrinkable: ConcurrentHashMap<String, Boolean> by lazy {
        val known = ConcurrentHashMap<String, Boolean>()
        runCatching {
            File(auxiliaryCacheRoot, COVER_CHECKS_FILE).takeIf { it.isFile }?.forEachLine {
                if (it.length > 2) known[it.drop(2)] = it.startsWith("+")
            }
        }
        known
    }

    private fun saveShrinkable() {
        runCatching {
            auxiliaryCacheRoot.mkdirs()
            File(auxiliaryCacheRoot, COVER_CHECKS_FILE)
                .writeText(shrinkable.entries.joinToString("\n") { (key, can) -> (if (can) "+ " else "- ") + key })
        }
    }

    private fun measureDatabaseBytes(): Long {
        val dbDir = File(filesRoot, DatabaseManager.DATABASES_SUBDIR)
        if (!dbDir.isDirectory || Files.isSymbolicLink(dbDir.toPath())) return 0L
        var total = 0L
        for (name in DATABASE_FILES) {
            val size = regularFileSizeNoFollow(File(dbDir, name)) ?: continue
            total = total.plusCapped(size)
        }
        return total
    }

    private fun measureReaderCacheBytes(): Long {
        val candidateDirs = LinkedHashMap<Path, File>()
        fun addDir(dir: File) {
            val path = dir.toPath()
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path)) return
            val key = canonicalPathOrNormalized(dir)
            candidateDirs.putIfAbsent(key, dir)
        }

        for (root in distinctCanonicalDirs(listOf(readerCacheRoot, filesRoot))) {
            for (name in READER_CACHE_DIRS) {
                addDir(File(root, name))
            }
        }
        for (root in distinctCanonicalDirs(listOf(auxiliaryCacheRoot, readerCacheRoot))) {
            for (name in AUXILIARY_CACHE_DIRS) {
                addDir(File(root, name))
            }
        }
        addDir(File(filesRoot, STAGING_DIR))

        var total = 0L
        for (dir in candidateDirs.values) {
            total = total.plusCapped(measureTree(dir).bytes)
        }
        return total
    }

    private data class TreeStats(val bytes: Long, val count: Int)

    private fun measureTree(root: File): TreeStats {
        val rootPath = root.toPath()
        if (!Files.exists(rootPath, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(rootPath)) {
            return TreeStats(0L, 0)
        }
        var bytes = 0L
        var count = 0
        runCatching {
            // Walk without FOLLOW_LINKS so symlinks can never escape or be double-counted.
            Files.walkFileTree(rootPath, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile && !attrs.isSymbolicLink) {
                        bytes = bytes.plusCapped(attrs.size())
                        count++
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            })
        }
        return TreeStats(bytes, count)
    }

    private fun regularFileSizeNoFollow(file: File): Long? {
        val path = file.toPath()
        return runCatching {
            val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (attrs.isRegularFile && !attrs.isSymbolicLink) attrs.size() else null
        }.getOrNull()
    }

    private fun deleteTreeNoFollow(root: File) {
        val path = root.toPath()
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path)) return
        runCatching {
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc == null) Files.deleteIfExists(dir)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            })
        }
    }

    private fun distinctCanonicalDirs(dirs: List<File>): List<File> {
        val seen = LinkedHashMap<Path, File>()
        for (dir in dirs) {
            val path = dir.toPath()
            if (Files.isSymbolicLink(path)) continue
            seen.putIfAbsent(canonicalPathOrNormalized(dir), dir)
        }
        return seen.values.toList()
    }

    private fun canonicalPathOrNormalized(file: File): Path =
        runCatching { file.toPath().toRealPath() }
            .getOrElse { file.toPath().toAbsolutePath().normalize() }

    private fun isSafeFileName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && name == File(name).name

    private fun Long.plusCapped(other: Long): Long =
        if (other <= 0L) this
        else if (Long.MAX_VALUE - this < other) Long.MAX_VALUE
        else this + other

    companion object {
        private const val COVER_CHECKS_FILE = "cover-checks"
        /** A big old library is not tried in one go: what was not reached yet is offered by size. */
        private const val COVER_CHECK_NANOS = 1_500_000_000L
        private val DATABASE_FILES = listOf(
            DatabaseManager.DATABASE_FILE_NAME,
            "${DatabaseManager.DATABASE_FILE_NAME}-wal",
            "${DatabaseManager.DATABASE_FILE_NAME}-shm",
            "${DatabaseManager.DATABASE_FILE_NAME}-journal",
        )

        private val READER_CACHE_DIRS = listOf(
            "images",
            "reader-content",
            "pagination",
            "reader-source-index",
            "reader-cache-usage",
            "reader-cache-trash",
        )

        private val AUXILIARY_CACHE_DIRS = listOf(
            "svg_raster_cache",
            "pdf-outlines",
            "scan-covers",
            "shared-books",
            "reading-log-camera",
        )

        private const val STAGING_DIR = "staging"
    }
}
