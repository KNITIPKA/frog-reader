package com.example.frogreader.screens

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.parser.MarkdownBundleFileEntry
import com.example.frogreader.data.parser.MarkdownBundleFileKind
import com.example.frogreader.data.parser.MarkdownBundleInventory
import com.example.frogreader.ui.library.MarkdownBundlePanel
import com.example.frogreader.ui.library.MarkdownBundleFolder
import com.example.frogreader.ui.theme.FrogReaderTheme

private const val Folder = "Classics & Sci-Fi"

/** Movement of the library screens, frame by frame. */
internal fun AppDriver.motionLibrary() {
    lists()
    selection()
    folder()
    folderMenus()
    // Last: the card stays away until another book is opened.
    swipe(.8f, .1f, .845f, steps = 6)
    film("library_l_card_away", 10, 32)
    settle()
}

private fun AppDriver.lists() {
    click("List view", settleMillis = 0)
    film("library_a_to_list", 8, 32)
    settle()
    click("Grid view", settleMillis = 0)
    film("library_a_to_grid", 8, 32)
    settle()
    click("All", settleMillis = 0)
    film("library_b_filter_menu", 4, 32)
    settle()
    click("Folders", settleMillis = 0)
    film("library_b_filter", 8, 32)
    settle()
    click("Folders")
    click("All", settleMillis = 0)
    film("library_b_filter_back", 8, 32)
    settle()
    click("Recent")
    click("Title A–Z", settleMillis = 0)
    film("library_b_sort", 8, 32)
    settle()
    type("du")
    film("library_c_search", 8, 32)
    settle()
    type("zzzz")
    film("library_c_nothing", 6, 32)
    settle()
    click("Clear search", settleMillis = 0)
    film("library_c_clear", 8, 32)
    settle()
    home()
}

private fun AppDriver.selection() {
    longClick("Project Hail Mary")
    click("Select", settleMillis = 0)
    film("library_d_select", 10, 48)
    settle()
    click("Piranesi", settleMillis = 0)
    film("library_d_tick", 6, 32)
    settle()
    back(0)
    film("library_d_leave", 8, 32)
    settle()
}

private fun AppDriver.folder() {
    click(Folder, settleMillis = 0)
    film("library_e_open", 8, 32)
    settle()
    drag(.5f, .32f, .15f, lift = false)
    film("library_e_held", 1)
    lift(.5f, .15f, 0)
    film("library_e_full", 6, 32)
    settle()
    back(0)
    film("library_e_back", 8, 32)
    settle()
    home()
    click(Folder)
    click("Search", settleMillis = 0)
    film("library_f_search", 6, 32)
    settle()
    type("dune")
    film("library_f_found", 6, 32)
    settle()
    click("Cancel", settleMillis = 0)
    film("library_f_search_off", 6, 32)
    settle()
    click("More actions", settleMillis = 0)
    film("library_f_menu", 4, 32)
    settle()
    click("Blue", settleMillis = 0)
    film("library_f_menu_gone", 6, 32)
    settle()
    click("More actions")
    click("Select books", settleMillis = 0)
    film("library_f_select", 8, 32)
    settle()
    click("Close", settleMillis = 0)
    film("library_f_select_off", 6, 32)
    settle()
    click("Add books", settleMillis = 0)
    film("library_g_add", 6, 32)
    settle()
    click("Dune", settleMillis = 0)
    film("library_g_tick", 5, 32)
    settle()
    back(0)
    film("library_g_leave", 6, 32)
    settle()
    home()
}

private fun AppDriver.folderMenus() {
    longClick(Folder)
    for ((index, label) in listOf("Sort books", "Folder color", "Delete folder & books").withIndex()) {
        click(label, settleMillis = 0)
        film("library_h_menu_$index", 6, 32)
        settle()
        if (index == 2) break
        click("Back", settleMillis = 0)
        film("library_h_menu_back_$index", 5, 32)
        settle()
    }
    click("Close", settleMillis = 0)
    film("library_h_menu_gone", 6, 32)
    settle()
}

internal fun AppDriver.motionVault() {
    show { VaultDemo() }
    click("Vault", settleMillis = 0)
    film("vault_a", 8, 32)
    settle()
    drag(.5f, .42f, .56f, lift = false)
    film("vault_a_held", 1)
    lift(.5f, .56f, 0)
    film("vault_a_let_go", 6, 32)
    settle()
    show { VaultFilesDemo() }
    click("assets", settleMillis = 0)
    film("vault_b_in", 8, 32)
    settle()
    back(0)
    film("vault_b_out", 8, 32)
    settle()
    click("Search notes and files", settleMillis = 0)
    film("vault_b_search", 6, 32)
    settle()
    type("note")
    film("vault_b_found", 6, 32)
    show { DockPagesDemo(AppTheme.OLED, null, page = 1) }
    film("library_k_scan", 8, 48)
    restart()
}

private val DemoBook = Book(id = "vault", title = "Notebook", author = null, fileName = "missing.mdzip", format = BookFormat.MD,
    coverFileName = null, addedAtMillis = 0)

@Composable
private fun VaultDemo() = FrogReaderTheme(AppTheme.OLED) {
    var open by remember { mutableStateOf(false) }
    var mounted by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Surface(onClick = { open = true; mounted = true }, Modifier.padding(80.dp)) { androidx.compose.material3.Text("Vault") }
        BackHandler(open) { open = false }
        if (mounted) MarkdownBundlePanel(DemoBook, expanded = open, startExpanded = false, onOpenNote = {},
            onDismiss = { open = false }, onClosed = { mounted = false })
    }
}

@Composable
private fun VaultFilesDemo() = FrogReaderTheme(AppTheme.OLED) {
    val files = listOf(
        MarkdownBundleFileEntry("Notebook/First note.md", 2_480, MarkdownBundleFileKind.NOTE),
        MarkdownBundleFileEntry("Notebook/Second note.md", 28_600, MarkdownBundleFileKind.NOTE),
        MarkdownBundleFileEntry("Notebook/assets/reference.pdf", 1_450_000, MarkdownBundleFileKind.PDF),
        MarkdownBundleFileEntry("Notebook/assets/voice.m4a", 620_000, MarkdownBundleFileKind.AUDIO),
        MarkdownBundleFileEntry("Notebook/roadmap.canvas", 8_192, MarkdownBundleFileKind.CANVAS),
    )
    val inventory = remember { MarkdownBundleInventory(files.filter { it.kind == MarkdownBundleFileKind.NOTE }.map { it.path }, files) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        MarkdownBundleFolder(DemoBook, inventory, failed = false, expanded = true, startExpanded = true, onOpenNote = {}, onBundleMenu = {},
            onDismiss = {})
    }
}

/** Puts [text] into the topmost text field on screen. */
internal fun type(text: String) {
    fun views(view: View): List<RootForTest> = when (view) {
        is RootForTest -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
        else -> emptyList()
    }
    fun fields(node: SemanticsNode): List<SemanticsNode> =
        listOfNotNull(node.takeIf { SemanticsActions.SetText in it.config }) + node.children.flatMap(::fields)
    val field = android.view.inspector.WindowInspector.getGlobalWindowViews().asReversed().flatMap(::views)
        .flatMap { fields(it.semanticsOwner.rootSemanticsNode) }.last()
    field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text))
}
