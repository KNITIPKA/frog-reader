package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_METADATA_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_NOTE_COUNT_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_ORIGIN_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY
import com.example.frogreader.data.model.MARKDOWN_BUNDLE_SYNCED_AT_KEY
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.ReadingStatus
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

private val VaultFiles = listOf(
    "Welcome.md", "Reading plan.md", "Dune, politics and ecology.md", "Map of ideas.canvas",
    "Book Highlights/Piranesi.md", "Book Highlights/Solaris.md", "Book Highlights/Dune novels/Dune.md",
    "Book Highlights/Dune novels/Dune Messiah.md", "Book Highlights/Dune novels/Arrakis.png",
    "Daily/2026-12-20.md", "Daily/2026-12-21.md", "Daily/2026-12-22.md", "Daily/2026-12-23.md",
    "Essays/Worldbuilding in Piranesi.md", "Essays/Why we reread.md", "Attachments/Reading list.pdf",
    "Attachments/Interview.mp3", "Attachments/Library.jpg",
)
private val ArchiveFiles = listOf("Modernist narrators.md", "Latin and Greek terms.md", "Week 09 outline.md", "Handout.pdf")

/** A synced vault that is being read and a plain archive, both with real files. */
internal fun AppDriver.addVaults(app: FrogReaderApp) = runBlocking {
    val now = System.currentTimeMillis()
    fun add(id: String, title: String, origin: MarkdownBundleOrigin, files: List<String>, opened: Boolean) = runBlocking {
        val stored = File(app.filesDir, "books/$id.mdzip").apply { parentFile!!.mkdirs() }
        ZipOutputStream(stored.outputStream()).use { zip ->
            for (path in files) {
                zip.putNextEntry(ZipEntry("$title/$path"))
                zip.write("# ${path.substringAfterLast('/').substringBeforeLast('.')}\n\nA few words about it.\n".repeat(20).toByteArray())
                zip.closeEntry()
            }
        }
        val synced = origin == MarkdownBundleOrigin.VAULT
        app.bookRepository.addBookForRestore(Book(
            id = id, title = title, author = null, fileName = stored.name, format = BookFormat.MD, coverFileName = null,
            addedAtMillis = now - 9_000_000, lastOpenedAtMillis = (now - 60_000).takeIf { opened },
            status = if (opened) ReadingStatus.READING else ReadingStatus.NONE,
            progress = ReadingProgress(chapterIndex = if (opened) 6 else 0, fraction = if (opened) .4f else 0f),
            additionalMetadata = buildMap {
                put(MARKDOWN_BUNDLE_METADATA_KEY, "true")
                put(MARKDOWN_BUNDLE_ORIGIN_KEY, origin.wireValue)
                put(MARKDOWN_BUNDLE_NOTE_COUNT_KEY, files.count { it.endsWith(".md") }.toString())
                if (synced) {
                    put(MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY, "content://sample/tree/vault")
                    put(MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY, "vault")
                    put(MARKDOWN_BUNDLE_SYNCED_AT_KEY, (now - 7_200_000).toString())
                }
            },
        ))
    }
    add("archive", "Study Archive", MarkdownBundleOrigin.MDZIP, ArchiveFiles, opened = false)
    add("vault", "Reading Notes", MarkdownBundleOrigin.VAULT, VaultFiles, opened = true)
}

internal fun AppDriver.vaults() {
    val app = RuntimeEnvironment.getApplication() as FrogReaderApp
    addVaults(app)
    settle()
    shot("42_a_library")
    click("Reading Notes")
    shot("42_b_vault")
    click("Daily")
    shot("42_b1_reading")
    back()
    click("Search notes and files")
    type("read")
    settle()
    shot("42_b2_search")
    back()
    click("Book Highlights")
    shot("42_c_folder")
    click("Dune novels")
    shot("42_d_deep")
    back()
    back()
    back()
    click("Study Archive")
    shot("42_f_archive")
    back()
    longClick("Study Archive")
    shot("42_g_menu")
    back()
    longClick("Study Archive")
    click("Book info")
    shot("42_h_info")
    scroll(2_000f)
    shot("42_i_info_end")
    back()
    longClick("Reading Notes")
    click("Book info")
    shot("42_i2_info_vault")
    back()
    settings { it.copy(viewMode = LibraryViewMode.LIST) }
    shot("42_j_list")
}
