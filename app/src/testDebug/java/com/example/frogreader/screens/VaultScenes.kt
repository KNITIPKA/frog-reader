package com.example.frogreader.screens

import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.data.model.DarkThemeDefault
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

/** Every kind of card, colors, a group, arrows and a name on one of them. */
private val SampleBoard = """{"nodes":[
{"id":"g","type":"group","x":-40,"y":-60,"width":620,"height":300,"label":"Reading now","color":"5"},
{"id":"a","type":"text","text":"# Dune\nPolitics, **ecology** and faith on one planet.","x":0,"y":0,"width":260,"height":160},
{"id":"b","type":"text","text":"Who owns the water?","x":300,"y":0,"width":240,"height":80,"color":"3"},
{"id":"c","type":"file","file":"Book Highlights/Dune novels/Dune.md","x":0,"y":330,"width":300,"height":200},
{"id":"d","type":"link","url":"https://www.example.org/essays/why-we-reread","x":340,"y":330,"width":250,"height":130},
{"id":"e","type":"file","file":"Attachments/Reading list.pdf","x":340,"y":490,"width":250,"height":130},
{"id":"f","type":"text","text":"- [x] Solaris\n- [ ] Piranesi\n\n| Book | Page |\n|---|---|\n| Dune | 412 |","x":0,"y":570,"width":300,"height":190,"color":"4"},
{"id":"h","type":"file","file":"Lost.md","x":340,"y":650,"width":250,"height":110,"color":"1"},
{"id":"i","type":"text","text":"Ask Anna","x":620,"y":0,"width":170,"height":70,"color":"6"},
{"id":"j","type":"text","text":"Next in the queue","x":620,"y":110,"width":170,"height":70,"color":"2"}],
"edges":[{"id":"1","fromNode":"a","fromSide":"bottom","toNode":"c","toSide":"top","label":"notes"},
{"id":"2","fromNode":"b","fromSide":"bottom","toNode":"d","toSide":"top","color":"3"},
{"id":"3","fromNode":"b","fromSide":"right","toNode":"i","toSide":"left"},
{"id":"4","fromNode":"c","fromSide":"bottom","toNode":"f","toSide":"top"}]}"""

/** A synced vault that is being read and a plain archive, both with real files. */
internal fun AppDriver.addVaults(app: FrogReaderApp, gallery: Boolean = false) = runBlocking {
    val now = System.currentTimeMillis()
    var added = now - 9_000_000
    fun add(id: String, title: String, origin: MarkdownBundleOrigin, files: List<String>, opened: Boolean) = runBlocking {
        val stored = File(app.filesDir, "books/$id.mdzip").apply { parentFile!!.mkdirs() }
        ZipOutputStream(stored.outputStream()).use { zip ->
            for (path in files) {
                zip.putNextEntry(ZipEntry("$title/$path"))
                zip.write((if (path.endsWith(".canvas")) SampleBoard else "# ${path.substringAfterLast('/').substringBeforeLast('.')}\n\nA few words about it.\n".repeat(20)).toByteArray())
                zip.closeEntry()
            }
        }
        val synced = origin == MarkdownBundleOrigin.VAULT
        app.bookRepository.addBookForRestore(Book(
            id = id, title = title, author = null, fileName = stored.name, format = BookFormat.MD, coverFileName = null,
            addedAtMillis = added++, lastOpenedAtMillis = (now - 60_000).takeIf { opened },
            status = if (opened) ReadingStatus.READING else ReadingStatus.NONE,
            progress = ReadingProgress(chapterIndex = if (opened) 6 else 0, fraction = if (opened) .4f else 0f),
            additionalMetadata = buildMap {
                put(MARKDOWN_BUNDLE_METADATA_KEY, "true")
                put(MARKDOWN_BUNDLE_ORIGIN_KEY, origin.wireValue)
                put(MARKDOWN_BUNDLE_NOTE_COUNT_KEY, files.count { it.endsWith(".md") }.toString())
                if (synced) {
                    put(MARKDOWN_BUNDLE_SOURCE_TREE_URI_KEY, "content://sample/tree/$id")
                    put(MARKDOWN_BUNDLE_SOURCE_DOC_ID_KEY, id)
                    put(MARKDOWN_BUNDLE_SYNCED_AT_KEY, (now - 7_200_000).toString())
                }
            },
        ))
    }
    if (gallery) {
        add("travel", "Travel Notes", MarkdownBundleOrigin.BUNDLE, listOf("Paris.md", "Oslo.md"), false)
        add("letters", "Letters", MarkdownBundleOrigin.MDZIP, listOf("April.md", "June.md", "Postcard.png"), false)
    }
    add("archive", "Study Archive", MarkdownBundleOrigin.MDZIP, ArchiveFiles, opened = false)
    if (gallery) {
        add("journal", "Journal", MarkdownBundleOrigin.VAULT, listOf("Monday.md", "Tuesday.md", "Friday.md"), false)
        add("notebook", "Notebook", MarkdownBundleOrigin.VAULT, listOf("Sonnets.md", "Poems.md", "Notes.pdf"), false)
    }
    add("vault", "Reading Notes", MarkdownBundleOrigin.VAULT, VaultFiles, opened = true)
}

internal fun AppDriver.vaults() {
    val app = RuntimeEnvironment.getApplication() as FrogReaderApp
    addVaults(app, gallery = true)
    settle()
    shot("42_a_library")
    for (columns in 4..5) {
        settings { it.copy(libraryColumns = columns) }
        shot("42_a_grid$columns")
    }
    try {
        RuntimeEnvironment.setQualifiers("w320dp-h720dp-420dpi")
        RuntimeEnvironment.setFontScale(1.5f)
        restart()
        shot("42_a_narrow")
    } finally {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("w411dp-h923dp-port-420dpi")
        settings { it.copy(libraryColumns = 3) }
    }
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
    settings { it.copy(compactList = true) }
    shot("42_j_compact")
    settings { it.copy(compactList = false) }
}

/** The board of a vault, its panels, and the app following the system while another theme is stored. */
internal fun AppDriver.canvasBoard(theme: AppTheme) {
    addVaults(RuntimeEnvironment.getApplication() as FrogReaderApp)
    settle()
    fun open() {
        click("Reading Notes")
        click("Map of ideas.canvas")
        settle(1_500)
    }
    open()
    shot("54_canvas")
    click("Zoom in")
    click("Zoom in")
    shot("54_canvas_close")
    click("Search canvas cards")
    awaitTypingPanel()
    shot("54_canvas_search")
    click("Dune")
    settle(1_500)
    shot("54_canvas_found")
    fun card(name: String, label: String) {
        click("Search canvas cards")
        awaitTypingPanel()
        // The search field scrolls too and comes first.
        if (!has(label)) scroll(2_000f, index = 1)
        click(label)
        settle(1_500)
        // The chosen card stands in the middle of the board, which waits a real moment for a second tap.
        drag(.5f, .5f, .5f, steps = 1)
        awaitTypingPanel()
        shot("54_canvas_card_$name")
        click("Close")
    }
    card("text", "Who owns the water?")
    card("link", "example.org")
    card("pdf", "Reading list.pdf")
    card("note", "Book Highlights/Dune novels")
    card("lost", "Lost")
    click("Back")
    // A light theme stays stored while the system asks for a dark one, and the other way round.
    home()
    val stored = if (theme == AppTheme.OLED || theme == AppTheme.DUSK) AppTheme.SEPIA else AppTheme.OLED
    settings { it.copy(theme = stored, followSystemTheme = true, darkThemeDefault = if (theme == AppTheme.OLED) DarkThemeDefault.MIDNIGHT else DarkThemeDefault.DUSK) }
    RuntimeEnvironment.setQualifiers(if (stored == AppTheme.SEPIA) "+night" else "+notnight")
    restart()
    open()
    shot("54_canvas_follows_system")
}
