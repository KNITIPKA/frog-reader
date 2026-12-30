package com.example.frogreader.data.backup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.frogreader.data.db.DatabaseBackupManager
import com.example.frogreader.data.ContentHash
import com.example.frogreader.data.db.DbJson
import com.example.frogreader.data.model.BackupManifest
import com.example.frogreader.data.model.BackupMode
import com.example.frogreader.data.model.BackupSettings
import com.example.frogreader.data.parser.MarkdownBundleArchive
import com.example.frogreader.data.parser.ResourceLimitException
import com.example.frogreader.data.parser.ThrowingBoundedInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A backup file was not one, used an unsupported format version, or was damaged. */
class BackupFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Reads and writes FrogReader SQLite backup archives (format v4).
 *
 * Layout:
 *
 *   manifest.json          written first, so a reader can decide before unpacking
 *   database/frogreader.db compacted single-file SQLite snapshot (`VACUUM INTO`)
 *   settings.json          reader and app settings (with portable `fonts/<name>` paths and avatar)
 *   fonts/<name>           user-imported custom fonts (both DATA and FULL modes)
 *   covers/<name>          Reading Log covers in every mode; book/queue covers in FULL mode
 *   books/<id>.<ext>       FULL mode only
 */
object BackupArchive {

    internal const val MANIFEST = "manifest.json"
    internal const val DATABASE = "database/frogreader.db"
    internal const val SETTINGS = "settings.json"
    internal const val BOOKS_DIR = "books/"
    internal const val COVERS_DIR = "covers/"
    internal const val FONTS_DIR = "fonts/"
    internal const val BACKUP_SNAPSHOT = "frogreader-backup-snapshot-"
    internal const val RESTORE_STAGE = "frogreader-restore-stage-"
    private val RESTORED_NAME = Regex("^(restore-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}-)+")
    private const val MAX_MANIFEST_BYTES = 64L * 1024
    private const val MAX_SETTINGS_BYTES = 8L * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /** Validated unpacked staging payload from [read]. */
    data class StagedContents(
        val manifest: BackupManifest,
        val stagedDbFile: File,
        val settings: BackupSettings?,
        /** Book/attachment ids whose file was unpacked into `stagingDir/books`, mapped to file name. */
        val restoredBookFiles: Map<String, String>,
        val restoredCovers: Set<String>,
        val restoredFonts: Set<String>,
    )

    /** Result of restoring an archive into a target `filesRoot` via [restore]. */
    data class RestoredArchive(
        val manifest: BackupManifest,
        val settings: BackupSettings?,
        val counts: DatabaseBackupManager.ReconciledRestoreCounts,
        val restoredBookFiles: Map<String, String>,
        val restoredCovers: Set<String>,
        val restoredFonts: Set<String>,
    )

    /** The library as it was at one moment: its database copied, its files only listed. */
    class Prepared internal constructor(
        internal val database: File,
        internal val export: DatabaseBackupManager.SnapshotExportResult,
        internal val fonts: List<File>,
    ) : Closeable {
        override fun close() {
            database.delete()
        }
    }

    /** The quick part of a backup, the only one the library has to stand still for. */
    suspend fun prepare(
        filesRoot: File,
        mode: BackupMode,
        booksDir: File? = File(filesRoot, "books"),
        fontsDir: File? = File(filesRoot, "fonts"),
    ): Prepared = withContext(Dispatchers.IO) {
        val snapshot = Files.createTempFile(BACKUP_SNAPSHOT, ".db").toFile()
        try {
            val export = DatabaseBackupManager.exportSnapshot(filesRoot, snapshot, fontsDir)
            if (mode == BackupMode.FULL) {
                for (asset in export.assets) {
                    val name = asset.fileName?.takeIf(::isBundleName) ?: continue
                    val file = booksDir?.let { root -> safeName(name)?.let { File(root, it) } }
                    if (file == null || !file.isFile) throw missingBundle(asset.id)
                    if (file.length() > MarkdownBundleArchive.MAX_ARCHIVE_BYTES) {
                        throw BackupFormatException("Markdown bundle for ${asset.id} exceeds the size limit.")
                    }
                }
            }
            Prepared(snapshot, export, fontsDir?.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty())
        } catch (failure: Throwable) {
            snapshot.delete()
            throw failure
        }
    }

    /**
     * Exports a complete `DATA` or `FULL` backup archive from [filesRoot] into [out].
     */
    suspend fun write(
        out: OutputStream,
        filesRoot: File,
        settings: BackupSettings,
        mode: BackupMode,
        appVersion: String,
        createdAtMillis: Long,
        booksDir: File? = File(filesRoot, "books"),
        coversDir: File? = File(filesRoot, "covers"),
        fontsDir: File? = File(filesRoot, "fonts"),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) = prepare(filesRoot, mode, booksDir, fontsDir).use { prepared ->
        write(out, prepared, settings, mode, appVersion, createdAtMillis, booksDir, coversDir, fontsDir, onProgress)
    }

    /** The library files [write] is going to copy. Fonts are not deleted through the library. */
    internal fun files(prepared: Prepared, mode: BackupMode, booksDir: File, coversDir: File): Set<File> = buildSet {
        val export = prepared.export
        fun add(dir: File, name: String?) { name?.let(::safeName)?.let { add(File(dir, it)) } }
        export.logCoverFileNames.forEach { add(coversDir, it) }
        if (mode == BackupMode.FULL) export.assets.forEach {
            add(booksDir, it.fileName)
            add(coversDir, it.coverFileName)
        }
    }

    /** Copies what [prepare] listed. The files must be kept from deletion until this ends. */
    suspend fun write(
        out: OutputStream,
        prepared: Prepared,
        settings: BackupSettings,
        mode: BackupMode,
        appVersion: String,
        createdAtMillis: Long,
        booksDir: File?,
        coversDir: File?,
        fontsDir: File?,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        val export = prepared.export
        val portableSettings = settings.copy(
            reader = settings.reader.relativizeCustomFontPaths(fontsDir),
        )
        val manifest = BackupManifest(
            formatVersion = BackupManifest.FORMAT_VERSION,
            appVersion = appVersion,
            createdAtMillis = createdAtMillis,
            mode = mode,
            bookCount = export.bookCount,
            quoteCount = export.quoteCount,
            readingQueueCount = export.readingQueueCount,
            readingLogCount = export.readingLogCount,
        )

        ZipOutputStream(out.buffered()).use { zip ->
            // Manifest first so `readManifest` inspects large archives in O(1) without unpacking.
            zip.putText(MANIFEST, json.encodeToString(BackupManifest.serializer(), manifest))
            zip.putFile(DATABASE, prepared.database)
            zip.putText(SETTINGS, json.encodeToString(BackupSettings.serializer(), portableSettings))

            // User-imported custom fonts are small and irreplaceable: pack in both DATA and FULL modes.
            val writtenFonts = HashSet<String>()
            prepared.fonts.forEach { fontFile ->
                val safe = safeName(fontFile.name) ?: return@forEach
                // A font removed since is one the user no longer wants.
                if (fontFile.isFile && writtenFonts.add(safe)) {
                    zip.putFile("$FONTS_DIR$safe", fontFile)
                }
            }

            // Reading Log art includes irreplaceable photos, so DATA archives retain it too.
            val writtenCovers = HashSet<String>()
            if (coversDir != null) {
                for (coverName in export.logCoverFileNames) {
                    val safe = safeName(coverName) ?: continue
                    val file = File(coversDir, safe)
                    if (file.isFile && writtenCovers.add(safe)) {
                        zip.putFile("$COVERS_DIR$safe", file)
                    }
                }
            }

            if (mode != BackupMode.FULL) {
                onProgress(export.bookCount, export.bookCount)
                return@use
            }

            export.assets.forEachIndexed { index, asset ->
                asset.fileName?.let(::safeName)?.let { safeBookName ->
                    val file = booksDir?.let { File(it, safeBookName) }
                    if (file != null && file.isFile) {
                        val ext = file.extension.takeIf { it.isNotBlank() }
                        val entryFileName = if (ext != null) "${asset.id}.$ext" else asset.id
                        zip.putFile("$BOOKS_DIR$entryFileName", file)
                    }
                }
                asset.coverFileName?.let(::safeName)?.let { safeCoverName ->
                    val file = coversDir?.let { File(it, safeCoverName) }
                    if (file != null && file.isFile && writtenCovers.add(safeCoverName)) {
                        zip.putFile("$COVERS_DIR$safeCoverName", file)
                    }
                }
                onProgress(index + 1, export.assets.size)
            }
        }
    }

    /**
     * Reads just the manifest without unpacking the database or book files.
     */
    fun readManifest(input: InputStream): BackupManifest {
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == MANIFEST) {
                    return decodeManifest(zip.readTextEntry(entry, MAX_MANIFEST_BYTES))
                }
                entry = zip.nextEntry
            }
        }
        throw BackupFormatException("This file has no backup manifest — is it a FrogReader backup?")
    }

    /**
     * Unpacks [input] into [stagingDir] and validates the staged SQLite database (`PRAGMA quick_check`
     * + `PRAGMA foreign_key_check` + Room schema check) before returning.
     */
    fun read(
        input: InputStream,
        stagingDir: File,
        unpackBooks: Boolean = true,
        unpackCovers: Boolean = true,
        unpackFonts: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): StagedContents {
        stagingDir.mkdirs()
        val stagedDbFile = File(stagingDir, "frogreader.db")
        val stagedBooksDir = File(stagingDir, "books")
        val stagedCoversDir = File(stagingDir, "covers")
        val stagedFontsDir = File(stagingDir, "fonts")

        var manifest: BackupManifest? = null
        var hasDatabase = false
        var settings: BackupSettings? = null
        val bookFiles = LinkedHashMap<String, String>()
        val covers = LinkedHashSet<String>()
        val fonts = LinkedHashSet<String>()

        val seenEntries = HashSet<String>()
        val seenAssetNames = HashSet<String>()
        val checkedInput = BackupZipInputStream(input.buffered())
        ZipInputStream(checkedInput).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                if (!seenEntries.add(name)) throw BackupFormatException("Duplicate ZIP entry: $name")
                for (prefix in listOf(BOOKS_DIR, COVERS_DIR, FONTS_DIR)) {
                    if (name.startsWith(prefix)) {
                        val leaf = safeName(name.removePrefix(prefix)) ?: continue
                        if (!seenAssetNames.add(prefix + leaf)) {
                            throw BackupFormatException("Ambiguous asset name: $name")
                        }
                    }
                }
                val expected = manifest?.bookCount ?: 0
                when {
                    name == MANIFEST -> {
                        manifest = decodeManifest(zip.readTextEntry(entry, MAX_MANIFEST_BYTES))
                    }

                    name == DATABASE -> {
                        zip.stageEntry(entry, stagedDbFile)
                        hasDatabase = true
                    }

                    // An absent settings file is supported; a present damaged file is rejected.
                    name == SETTINGS -> {
                        val text = zip.readTextEntry(entry, MAX_SETTINGS_BYTES)
                        settings = try { decodeSettings(text) } catch (e: Exception) {
                            throw BackupFormatException("settings.json inside the backup is damaged.", e)
                        }
                    }

                    name.startsWith(BOOKS_DIR) && unpackBooks -> {
                        val safe = safeName(name.removePrefix(BOOKS_DIR)) ?: continue
                        val bookFile = File(stagedBooksDir, safe)
                        if (isBundleName(safe)) {
                            zip.stageEntry(entry, bookFile, MarkdownBundleArchive.MAX_ARCHIVE_BYTES)
                            verifyBundle(bookFile, name)
                        } else {
                            zip.stageEntry(entry, bookFile)
                        }
                        val idKey = if ('.' in safe) safe.substringBeforeLast('.') else safe
                        if (bookFiles.put(idKey, safe) != null) {
                            throw BackupFormatException("Duplicate book asset id: $idKey")
                        }
                        onProgress(bookFiles.size, expected)
                    }

                    name.startsWith(COVERS_DIR) && unpackCovers -> {
                        val safe = safeName(name.removePrefix(COVERS_DIR)) ?: continue
                        zip.stageEntry(entry, File(stagedCoversDir, safe))
                        covers += safe
                    }

                    name.startsWith(FONTS_DIR) && unpackFonts -> {
                        val safe = safeName(name.removePrefix(FONTS_DIR)) ?: continue
                        zip.stageEntry(entry, File(stagedFontsDir, safe))
                        fonts += safe
                    }
                }
            }
            checkedInput.requireCompleteArchive()
        }

        val readManifest = manifest
            ?: throw BackupFormatException("This file has no backup manifest — is it a FrogReader backup?")
        if (!hasDatabase || !stagedDbFile.exists()) {
            throw BackupFormatException("This backup has no SQLite database in it.")
        }

        DatabaseBackupManager.validateStagedOrThrow(stagedDbFile)
        if (readManifest.mode == BackupMode.FULL && unpackBooks) {
            checkBundleReferences(stagedDbFile, bookFiles)
        }

        return StagedContents(
            manifest = readManifest,
            stagedDbFile = stagedDbFile,
            settings = settings,
            restoredBookFiles = bookFiles,
            restoredCovers = covers,
            restoredFonts = fonts,
        )
    }

    /**
     * Unpacks into an isolated temporary staging directory, validates the SQLite database BEFORE
     * touching any live files, copies unpacked assets (`books/`, `covers/`, `fonts/`), reconciles
     * file/font paths, and atomically swaps `database/frogreader.db` into [targetFilesRoot] with
     * `.pre_restore_bak` rollback protection.
     */
    suspend fun restore(
        input: InputStream,
        targetFilesRoot: File,
        booksDir: File? = File(targetFilesRoot, "books"),
        coversDir: File? = File(targetFilesRoot, "covers"),
        fontsDir: File? = File(targetFilesRoot, "fonts"),
        reconcileFiles: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        beforeCommit: suspend (BackupSettings?) -> Unit = {},
    ): RestoredArchive = withContext(Dispatchers.IO) {
        val stagingDir = Files.createTempDirectory(RESTORE_STAGE).toFile()
        val created = ArrayList<File>()
        var committed = false
        try {
            val staged = read(
                input = input,
                stagingDir = stagingDir,
                unpackBooks = booksDir != null,
                unpackCovers = coversDir != null,
                unpackFonts = fontsDir != null,
                onProgress = onProgress,
            )

            // Never overwrite live assets. A failed or interrupted restore leaves all previous
            // bytes intact; colliding names are rebased in the staged database and settings.
            val bookNames = moveFiles(File(stagingDir, "books"), booksDir, created)
            val coverNames = moveFiles(File(stagingDir, "covers"), coversDir, created)
            val fontNames = moveFiles(File(stagingDir, "fonts"), fontsDir, created)
            val restoredBookFiles = staged.restoredBookFiles.mapValues { (_, name) -> bookNames[name] ?: name }
            val rebasedSettings = staged.settings?.let { raw ->
                raw.copy(reader = raw.reader.rebaseCustomFontPaths(fontsDir, fontNames))
            }

            ensureActive()
            // From here on a cancellation could no longer tell whether the new library is in place.
            val counts = withContext(NonCancellable) {
                DatabaseBackupManager.restoreStagedIntoLive(
                    targetFilesRoot = targetFilesRoot,
                    stagedDbFile = staged.stagedDbFile,
                    booksDir = booksDir,
                    coversDir = coversDir,
                    fontsDir = fontsDir,
                    restoredBookFiles = restoredBookFiles,
                    restoredCoverFiles = coverNames,
                    restoredFontFiles = fontNames,
                    reconcileFiles = reconcileFiles,
                    beforeCommit = { beforeCommit(rebasedSettings) },
                )
            }
            committed = true

            RestoredArchive(
                manifest = staged.manifest,
                settings = rebasedSettings,
                counts = counts,
                restoredBookFiles = restoredBookFiles,
                restoredCovers = staged.restoredCovers.mapTo(linkedSetOf()) { coverNames[it] ?: it },
                restoredFonts = staged.restoredFonts.mapTo(linkedSetOf()) { fontNames[it] ?: it },
            )
        } finally {
            if (!committed) created.forEach { it.delete() }
            stagingDir.deleteRecursively()
        }
    }

    /** Moves, so that restoring needs room for the library once. [created] gets every new file. */
    private fun moveFiles(fromDir: File, toDir: File?, created: MutableList<File>): Map<String, String> {
        if (toDir == null || !fromDir.isDirectory) return emptyMap()
        val files = fromDir.listFiles()?.filter { it.isFile } ?: return emptyMap()
        toDir.mkdirs()
        return files.associate { file ->
            val present = File(toDir, file.name)
            if (present.isFile && present.length() == file.length() && ContentHash.of(present) == ContentHash.of(file)) {
                return@associate file.name to present.name
            }
            // Restoring again must not make the name longer each time.
            val plain = file.name.replace(RESTORED_NAME, "")
            val target = if (present.exists()) File(toDir, "restore-${UUID.randomUUID()}-$plain") else present
            FileOutputStream(file, true).use { it.fd.sync() }
            created += target
            // Without REPLACE_EXISTING a racing writer keeps its file.
            try {
                Files.move(file.toPath(), target.toPath())
            } catch (taken: FileAlreadyExistsException) {
                created -= target
                throw taken
            }
            file.name to target.name
        }
    }

    private fun validateEntrySize(entry: ZipEntry, maxBytes: Long) {
        if (entry.size > maxBytes) {
            throw BackupFormatException("${entry.name} inside the backup exceeds its size limit.")
        }
    }

    private fun ZipInputStream.readTextEntry(entry: ZipEntry, maxBytes: Long): String {
        validateEntrySize(entry, maxBytes)
        return try {
            ThrowingBoundedInputStream(this, maxBytes, entry.name).readBytes().decodeToString()
        } catch (e: ResourceLimitException) {
            throw BackupFormatException("${entry.name} inside the backup exceeds its size limit.", e)
        }
    }

    private fun ZipInputStream.stageEntry(entry: ZipEntry, file: File, maxBytes: Long = Long.MAX_VALUE) {
        val parent = checkNotNull(file.parentFile)
        parent.mkdirs()
        // Large existing books and databases remain limited by the available staging storage.
        val limit = minOf(maxBytes, parent.usableSpace)
        validateEntrySize(entry, limit)
        try {
            file.outputStream().use { output ->
                ThrowingBoundedInputStream(this, limit, entry.name).copyTo(output)
            }
        } catch (e: ResourceLimitException) {
            file.delete()
            throw BackupFormatException("${entry.name} exceeds the file size or available staging storage.", e)
        }
    }

    private fun isBundleName(name: String): Boolean =
        name.endsWith(".${MarkdownBundleArchive.EXTENSION}", ignoreCase = true)

    private fun missingBundle(id: String): BackupFormatException =
        BackupFormatException("This full backup is missing the Markdown bundle for $id.")

    private fun verifyBundle(file: File, entryName: String) {
        try {
            MarkdownBundleArchive(file).use { it.verifyContents() }
        } catch (e: IOException) {
            throw BackupFormatException("$entryName inside the backup is a damaged Markdown bundle.", e)
        }
    }

    private fun checkBundleReferences(database: File, restoredBooks: Map<String, String>) {
        fun requireBundle(id: String) {
            if (restoredBooks[id]?.let(::isBundleName) != true) throw missingBundle(id)
        }
        BundledSQLiteDriver().open(database.absolutePath).use { connection ->
            connection.prepare("SELECT id FROM books WHERE lower(file_name) LIKE ?").use { query ->
                query.bindText(1, "%.${MarkdownBundleArchive.EXTENSION}")
                while (query.step()) requireBundle(query.getText(0))
            }
            connection.prepare(
                "SELECT private_attachment_json FROM reading_queue WHERE private_attachment_json IS NOT NULL"
            ).use { query ->
                while (query.step()) {
                    val attachment = DbJson.decodePrivateAttachment(query.getText(0)) ?: continue
                    if (attachment.fileName?.let(::isBundleName) == true) requireBundle(attachment.id)
                }
            }
        }
    }

    /** Missing fields in `settings.json` fall back cleanly to current [BackupSettings] defaults. */
    private fun decodeSettings(text: String): BackupSettings {
        val saved = json.parseToJsonElement(text).jsonObject
        val defaultsRoot = json.encodeToJsonElement(
            BackupSettings.serializer(),
            BackupSettings(),
        ).jsonObject
        fun withMissingDefaults(key: String): JsonObject {
            val defaults = defaultsRoot.getValue(key).jsonObject
            val stored = saved[key] ?: return defaults
            return JsonObject(defaults + stored.jsonObject)
        }
        val restored = JsonObject(saved + mapOf(
            "reader" to withMissingDefaults("reader"),
            "app" to withMissingDefaults("app"),
        ))
        return json.decodeFromJsonElement(BackupSettings.serializer(), restored)
    }

    private fun decodeManifest(text: String): BackupManifest {
        if ("formatVersion" !in json.parseToJsonElement(text).jsonObject) {
            throw BackupFormatException("Backup manifest has no formatVersion.")
        }
        val manifest = decode(BackupManifest.serializer(), text, MANIFEST)
        if (manifest.formatVersion > BackupManifest.FORMAT_VERSION) {
            throw BackupFormatException(
                "This backup was written by a newer version of FrogReader (format " +
                    "${manifest.formatVersion}). Update the app and try again.",
            )
        }
        if (manifest.formatVersion < BackupManifest.FORMAT_VERSION) {
            throw BackupFormatException(
                "This backup uses an obsolete pre-SQLite format (format " +
                    "${manifest.formatVersion}) that is no longer supported.",
            )
        }
        return manifest
    }

    private fun <T> decode(
        serializer: kotlinx.serialization.KSerializer<T>,
        text: String,
        what: String,
    ): T = try {
        json.decodeFromString(serializer, text)
    } catch (e: Exception) {
        throw BackupFormatException("$what inside the backup is damaged.", e)
    }

    /**
     * Zip entries carry whatever path the writer put in them, and a crafted
     * `../../` would let an archive write outside the app's own directories.
     * Only a plain file name is ever accepted.
     */
    private fun safeName(raw: String): String? {
        val name = raw.substringAfterLast('/').substringAfterLast('\\')
        if (name.isBlank() || name == "." || name == "..") return null
        return name
    }

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.putFile(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }
}
