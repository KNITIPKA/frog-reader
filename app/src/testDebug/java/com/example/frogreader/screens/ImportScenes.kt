package com.example.frogreader.screens

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.LibraryViewMode
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment

private const val Authority = "com.example.frogreader.downloads"

private val app get() = RuntimeEnvironment.getApplication() as FrogReaderApp

private fun phoneFolder(covers: File) = PhoneFolder.register(covers, File(app.cacheDir, "downloads"))

/** A folder with real files: how it is read, what is ticked, and how the books come into the library. */
internal fun AppDriver.importFolder(covers: File) {
    val folder = phoneFolder(covers)
    click("Quick add")
    shot("54_a_menu")
    click("Scan device folder", settleMillis = 0)
    answerPicker(folder, settleMillis = 0)
    film("54_b_scan", 8, 48)
    settle(2_000)
    shot("54_c_scanned")
    click("Select all")
    shot("54_c1_all")
    drag(.5f, .7f, .1f)
    settle()
    shot("54_c2_end")
    click("Already in your library · 2", settleMillis = 0)
    film("54_c3_known", 5, 48)
    settle()
    shot("54_c4_known")
    type("pic")
    shot("54_c5_search")
    click("Clear search")
    click("Add 9 books", settleMillis = 0)
    film("54_d_adding", 14, 48)
    settle(2_000)
    shot("54_f_added")
}

/** The Add menu while books are coming in, stopping them, and the folder it remembers. */
internal fun AppDriver.importProgress(covers: File) {
    val folder = phoneFolder(covers)
    PhoneFolder.pause = 60_000
    app.importQueue.addFiles(listOf("Ubik.epub", "Hyperion.epub", "Damaged.epub").map { file(folder, it) })
    settle(800)
    shot("54_e_ring")
    click("Quick add", settleMillis = 0)
    film("54_e_menu", 6, 48)
    settle()
    shot("54_e_progress")
    click("Stop", settleMillis = 0)
    film("54_e_stop", 6, 48)
    PhoneFolder.pause = 0
    settle()
    back()
    app.contentResolver.takePersistableUriPermission(folder, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    app.scanFolder.remember(folder)
    settle()
    click("Quick add")
    shot("54_g_last_folder")
    back()
}

/** One book: its page, and the cover flying to its place in the grid and in a list scrolled away from it. */
internal fun AppDriver.importOne(covers: File) {
    val folder = phoneFolder(covers)
    one(folder, "Piranesi's Halls.epub", "54_h_grid")
    settings { it.copy(viewMode = LibraryViewMode.LIST) }
    scroll(900f)
    one(folder, "The Wind's Twelve Quarters.epub", "54_i_list")
    settings { it.copy(viewMode = LibraryViewMode.GRID) }
}

/** A file that is no book, and a pile of which only a part got in. */
internal fun AppDriver.importProblems(covers: File) {
    val folder = phoneFolder(covers)
    click("Quick add")
    click("Import book", settleMillis = 0)
    answerPicker(file(folder, "Damaged.epub"), settleMillis = 1_200)
    shot("54_j_damaged")
    // A message stays for real seconds, whatever the clock of the test says.
    Thread.sleep(4_000)
    settle()
    app.importQueue.addFiles(listOf("Damaged.epub", "Gone.epub", "Ubik.epub").map { file(folder, it) })
    settle(1_500)
    shot("54_k_partly")
    click("Details")
    shot("54_l_details")
    click("Close")
}

/** The same pages with large text on a narrow phone, and mirrored. */
internal fun AppDriver.importSizes(covers: File) {
    val folder = phoneFolder(covers)
    fun pages(name: String, screen: String, fontScale: Float) {
        RuntimeEnvironment.setQualifiers(screen)
        RuntimeEnvironment.setFontScale(fontScale)
        restart()
        PhoneFolder.pause = 60_000
        app.importQueue.addFiles(listOf("Ubik.epub", "Hyperion.epub").map { file(folder, it) })
        // The menu shows only work that lasts, and it counts in real time.
        settle()
        Thread.sleep(400)
        settle()
        click("Quick add")
        shot("54_m_${name}_menu")
        click("Stop")
        PhoneFolder.pause = 0
        click("Scan device folder", settleMillis = 0)
        answerPicker(folder, settleMillis = 3_000)
        click("Select all")
        shot("54_m_${name}_scan")
        drag(.5f, .7f, .1f)
        settle()
        click("Already in your library · 2")
        shot("54_m_${name}_known")
        restart()
    }
    try {
        pages("large", "+w320dp-h640dp", 1.5f)
        pages("rtl", "+ar-ldrtl-w411dp-h923dp", 1f)
    } finally {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("+en-ldltr-w411dp-h923dp")
        restart()
    }
}

private fun file(folder: Uri, name: String) = DocumentsContract.buildDocumentUriUsingTree(folder, name)

private fun AppDriver.one(folder: Uri, name: String, shot: String) {
    click("Quick add")
    click("Import book", settleMillis = 0)
    answerPicker(file(folder, name), settleMillis = 1_500)
    shot("${shot}_a_preview")
    click("Add to library", settleMillis = 0)
    film("${shot}_b_flight", 14, 32)
    settle(1_000)
    shot("${shot}_c_landed")
}

/** Downloads of a phone: real books, two that the sample library has, one that is damaged. */
private class PhoneFolder : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?) =
        MatrixCursor(projection ?: Columns).apply {
            val listed = if (uri.lastPathSegment == "children") files.listFiles().orEmpty().filter { it.name !in Unlisted }.sortedBy { it.name }
                else listOf(File(files, uri.lastPathSegment.orEmpty()))
            listed.forEach { file ->
                addRow(columnNames.map { column ->
                    when (column) {
                        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME -> file.name
                        Document.COLUMN_MIME_TYPE -> if ('.' in file.name) "application/octet-stream" else Document.MIME_TYPE_DIR
                        Document.COLUMN_SIZE -> file.length()
                        else -> 1_700_000_000_000L
                    }
                })
            }
        }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val until = System.nanoTime() + pause * 1_000_000
        while (System.nanoTime() < until && pause > 0) Thread.sleep(20)
        return ParcelFileDescriptor.open(File(files, uri.lastPathSegment!!), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "application/octet-stream"
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        /** For how long a file does not answer, as from a slow cloud. */
        @Volatile var pause = 0L
        private lateinit var files: File
        private val Unlisted = setOf("Piranesi's Halls.epub", "The Wind's Twelve Quarters.epub", "Ubik.epub")
        private val Columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        private val Books = listOf(
            "Roadside Picnic" to "Arkady and Boris Strugatsky", "The Dispossessed" to "Ursula K. Le Guin", "Hyperion" to "Dan Simmons",
            "The Left Hand of Darkness" to "Ursula K. Le Guin", "Snow Crash" to "Neal Stephenson", "Blindsight" to "Peter Watts",
            "A Fire Upon the Deep" to "Vernor Vinge", "Neuromancer" to "William Gibson", "Annihilation" to "Jeff VanderMeer",
            "Solaris" to "Stanisław Lem", "Project Hail Mary" to "Andy Weir",
            "Piranesi's Halls" to "Susanna Clarke", "The Wind's Twelve Quarters" to "Ursula K. Le Guin", "Ubik" to "Philip K. Dick",
        )

        fun register(covers: File, into: File): Uri {
            files = into.apply { deleteRecursively(); mkdirs() }
            val pictures = covers.listFiles().orEmpty().filter { it.extension == "jpg" }.sortedBy { it.name }
            Books.forEachIndexed { index, (title, author) ->
                epub(File(files, "$title.epub"), title, author, pictures.getOrNull((index * 5 + 2) % pictures.size.coerceAtLeast(1)).takeIf { index != 4 })
            }
            File(files, "Damaged.epub").writeBytes(ByteArray(4_000) { it.toByte() })
            Robolectric.buildContentProvider(PhoneFolder::class.java).create(ProviderInfo().apply { authority = Authority; exported = true })
            return DocumentsContract.buildTreeDocumentUri(Authority, "Books")
        }

        private fun epub(file: File, title: String, author: String, cover: File?) = ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put("mimetype", "application/epub+zip".toByteArray())
            put("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                <rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray())
            put("book.opf", """<?xml version="1.0"?><package version="3.0" xmlns="http://www.idpf.org/2007/opf" unique-identifier="i">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="i">$title</dc:identifier><dc:title>$title</dc:title>
                <dc:creator>$author</dc:creator><dc:language>en</dc:language><dc:publisher>Gollancz</dc:publisher><dc:date>1999</dc:date>
                <dc:description>A book to look at before it is kept, with a few words on the back of it.</dc:description>
                ${if (cover != null) "<meta name=\"cover\" content=\"c\"/>" else ""}</metadata>
                <manifest>${if (cover != null) "<item id=\"c\" href=\"c.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>" else ""}
                <item id="t" href="t.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="t"/></spine></package>""".toByteArray())
            put("t.xhtml", """<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title></head>
                <body><h1>One</h1><p>${"A sentence of the book. ".repeat(200)}</p></body></html>""".toByteArray())
            cover?.let { put("c.jpg", it.readBytes()) }
        }
    }
}
