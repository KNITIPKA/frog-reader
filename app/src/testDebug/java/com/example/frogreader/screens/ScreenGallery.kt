package com.example.frogreader.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.frogreader.data.model.DarkThemeDefault
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.AppSettings
import com.example.frogreader.data.AppTheme
import com.example.frogreader.data.LibraryViewMode
import com.example.frogreader.R
import com.example.frogreader.ui.stats.PersonaCard
import com.example.frogreader.ui.stats.insights.Phrase
import com.example.frogreader.ui.theme.FrogReaderTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the running app to PNG on the host, without a phone.
 * `scripts/screens.sh` runs it and writes `app/build/screens`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = FrogReaderApp::class, qualifiers = "w411dp-h923dp-420dpi")
abstract class ScreenGallery(private val theme: AppTheme) {
    private val output = File(System.getProperty("frogreader.screensDir") ?: "build/screens", theme.name)
    private val covers = File(
        System.getProperty("frogreader.mockupDir")
            ?: (System.getProperty("user.home") + "/Desktop/FrogReader-Statistics-Redesign"),
        "assets/covers",
    )

    @Before fun onlyWhenRequested() = assumeTrue(System.getProperty("frogreader.screens") != null)

    /**
     * One launch walks every screen: Compose keeps process-wide state that a second
     * launch in the same JVM cannot reuse. A broken scenario does not hide the others.
     */
    @Test fun gallery() {
        runBlocking {
            app.settingsRepository.completeWelcome(AppSettings())
            SampleLibrary(app, covers).populate(theme)
        }
        val wanted = System.getProperty("frogreader.screens").orEmpty()
        val failures = mutableListOf<String>()
        // Scenes show the bars as they are every day; "line-hint" asks for its first time itself.
        readerHintSeen(app, true)
        AppDriver(output).use { driver ->
            scenarios.filterKeys { wanted == "all" || it in wanted.split(',') }.forEach { (name, scenario) ->
                runCatching {
                    driver.home()
                    driver.scenario()
                }.onFailure { failures += "$name: ${it.message}" }
            }
        }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private val scenarios: Map<String, AppDriver.() -> Unit> = linkedMapOf(
        "library" to {
            shot("01_library")
            click("Quick add")
            shot("12_quick_add")
            back()
        },
        "grid4" to {
            settings { it.copy(libraryColumns = 4) }
            shot("01_library_4")
            settings { it.copy(libraryColumns = 3) }
        },
        "folder" to {
            click("Recent")
            shot("13_library_sort")
            click("Recent")
            click("Classics & Sci-Fi")
            shot("13_folder")
            click("Recent", index = 1)
            shot("13_folder_sort")
            click("Author")
            click("More actions")
            shot("13_folder_more")
            click("Rose")
            shot("13_folder_more_color")
        },
        "menus" to {
            longClick("Classics & Sci-Fi")
            shot("15_folder_menu")
            click("Sort books")
            shot("15_folder_menu_sort")
            click("Back")
            click("Folder color")
            shot("15_folder_menu_color")
            click("Back")
            click("Delete folder & books")
            shot("15_folder_menu_delete")
            click("Close")
            longClick("Project Hail Mary")
            shot("15_book_menu")
            click("Close")
            longClick("Dune")
            shot("15_continue_card_menu")
        },
        "backup-problem" to { backupProblem(theme, app) },
        "updates" to { updates(theme) },
        "removed" to {
            fun open() {
                click("Profile")
                click("Settings")
                shot("16_settings")
                click("Removed books")
            }
            open()
            shot("16_removed_empty")
            val receipt = runBlocking { app.bookRepository.archive(setOf("solaris", "secrethistory", "neverletmego", "karamazov"), emptySet()) }
            settle()
            shot("16_removed")
            click("The Brothers Karamazov: A Novel in Four Parts with Epilogue (Annotated Edition)")
            shot("16_removed_book")
            click("Erase permanently")
            shot("16_removed_erase")
            click("Cancel")
            click("My reading")
            shot("16_removed_reading")
            back()
            click("The Brothers Karamazov: A Novel in Four Parts with Epilogue (Annotated Edition)")
            click("Quotes & bookmarks")
            shot("16_removed_passages")
            back()
            shot("16_removed_after")
            runBlocking { app.bookRepository.resolveRemoval(receipt, undo = true) }
            home()
            longClick("Project Hail Mary")
            click("Remove from library")
            shot("16_remove_question")
            click("Close")
            longClick("Project Hail Mary")
            click("Add to folder")
            shot("16_add_to_folder")
        },
        "file" to {
            val book = app.bookRepository.bookById("dune")!!
            val cover = app.bookRepository.coverFileFor(book)
            listOf("same", "edition", "another_book", "same_in_library", "edition_in_library").forEachIndexed { page, name ->
                show { BookFileDemo(theme, book, cover, page) }
                shot("17_file_$name")
            }
            restart()
        },
        "theme" to {
            for (columns in 3..5) {
                settings { it.copy(libraryColumns = columns, compactList = columns == 5) }
                click("Profile")
                click("Settings")
                click("Theme")
                shot("19_theme_$columns")
            }
            settings { it.copy(libraryColumns = 3, followSystemTheme = true, compactList = false) }
            click("Profile")
            click("Settings")
            click("Theme")
            shot("19_theme_system")
            settings { it.copy(dynamicColor = true, darkThemeDefault = DarkThemeDefault.MIDNIGHT) }
            click("Profile")
            click("Settings")
            click("Theme")
            shot("19_theme_wallpaper_system")
            settings { it.copy(followSystemTheme = false) }
            click("Profile")
            click("Settings")
            click("Theme")
            shot("19_theme_wallpaper")
            home()
            shot("19_theme_wallpaper_library")
            longClick("Project Hail Mary")
            shot("19_theme_wallpaper_menu")
            settings { it.copy(dynamicColor = false) }
        },
        "message" to {
            listOf("done", "undo", "problem").forEachIndexed { page, name ->
                show { MessageDemo(theme, page) }
                scroll(5_000f)
                shot("18_message_$name")
            }
            restart()
            click("Profile")
            click("Reading Log")
            longClick("Dune")
            click("Remove from log")
            click("Remove")
            shot("18_message_in_log")
            click("Undo")
            shot("18_message_undone")
        },
        "list" to {
            settings { it.copy(viewMode = LibraryViewMode.LIST) }
            shot("01_library_list")
            settings { it.copy(viewMode = LibraryViewMode.GRID) }
        },
        "profile" to {
            click("Profile")
            shot("02_profile")
        },
        // Every small menu that hangs under a button.
        "dropdowns" to {
            click("Profile")
            click("Profile options")
            shot("27_menu_profile")
            // Back would reach the activity, not the menu's own window: a choice closes it.
            click("Change name")
            click("Reading Log")
            click("Add a book")
            click("Add cover")
            shot("27_menu_log_cover")
            click("Gallery")
            back()
            home()
            longClick("Dune")
            click("Book info")
            click("More book actions")
            shot("27_menu_book")
            click("Edit")
            click("More book actions", index = 1)
            shot("27_menu_edit")
        },
        "dropdowns-reading" to {
            longClick("Dune")
            click("Book info")
            click("My reading")
            click("More book actions")
            shot("27_menu_reading")
            click("Edit reading")
        },
        "windows" to {
            longClick("Project Hail Mary")
            click("Add to folder")
            shot("30_window_folders")
            home()
            restart()
            longClick("Dune")
            click("Book info")
            click("More book actions")
            click("Edit")
            click("Error details")
            shot("30_window_error")
            click("Close")
            click("More book actions", index = 1)
            click("Saving & exporting")
            shot("30_window_saving")
            click("Close")
            click("Add genre")
            shot("30_window_genre")
            click("Close")
            click("English")
            shot("30_window_language")
            restart()
            click("Profile")
            click("Statistics")
            settle(2_500)
            click("How statistics work")
            shot("30_window_stats")
            click("Close")
            click("Activity")
            shot("30_window_activity")
            restart()
            click("Profile")
            click("Settings")
            scroll(3_000f)
            click("Frog Reader Debug")
            shot("30_window_about")
            restart()
        },
        "windows-parts" to {
            for (page in 0 until WindowCount) {
                show { WindowDemo(theme, page) }
                shot("31_window_$page")
            }
            restart()
        },
        "avatar-wide" to {
            fun open() {
                click("Profile")
                click("Profile options")
                click("Change avatar")
                pickPhoto(app.bookRepository.coverFileFor(app.bookRepository.bookById("dune")!!)!!)
            }
            open()
            shot("26_avatar_cover")
            back()
            val upright = android.content.res.Resources.getSystem().configuration
            RuntimeEnvironment.setQualifiers("+w${upright.screenHeightDp}dp-h${upright.screenWidthDp}dp-land")
            restart()
            open()
            shot("26_avatar_wide")
            RuntimeEnvironment.setQualifiers("+w${upright.screenWidthDp}dp-h${upright.screenHeightDp}dp-port")
            restart()
        },
        "avatar" to {
            fun photo(width: Int, height: Int) = File(app.cacheDir, "photo-$width.jpg").also { file ->
                val landscape = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(landscape)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                canvas.drawColor(0xFF9DB8C9.toInt())
                paint.color = 0xFFE9C46A.toInt(); canvas.drawCircle(width * .7f, height * .28f, height * .1f, paint)
                paint.color = 0xFF577A63.toInt(); canvas.drawCircle(width * .25f, height * 1.05f, height * .5f, paint)
                paint.color = 0xFF3D5A4B.toInt(); canvas.drawCircle(width * .75f, height * 1.2f, height * .55f, paint)
                file.outputStream().use { landscape.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            }
            fun open(file: File) {
                click("Profile options")
                click("Change avatar")
                pickPhoto(file)
            }
            click("Profile")
            click("Profile options")
            shot("26_profile_menu")
            click("Change avatar")
            pickPhoto(photo(1600, 1200))
            shot("26_avatar_landscape")
            drag(.5f, .3f, .45f, lift = false)
            shot("26_avatar_held")
            lift(.5f, .45f)
            back()
            open(photo(1200, 1600))
            drag(.5f, .3f, .4f)
            shot("26_avatar_portrait")
            click("Rotate")
            shot("26_avatar_rotated")
            click("Reset")
            shot("26_avatar_reset")
            doubleTap(.65f, .33f)
            shot("26_avatar_zoomed")
            back()
            open(File(app.cacheDir, "missing.jpg"))
            shot("26_avatar_problem")
            click("Choose another photo")
            pickPhoto(photo(900, 900))
            shot("26_avatar_square")
            click("Rotate")
            click("Save")
            shot("26_avatar_saved")
            click("Profile options")
            shot("26_profile_menu_photo")
            click("Change name")
            check(has("Your name")) { "The name is not being edited" }
            shot("26_name")
        },
        "quotes" to {
            click("Profile")
            click("Quotes & Bookmarks")
            shot("08_quotes")
            click("Dune")
            shot("08_quotes_book")
            drag(.5f, .8f, .45f)
            shot("08_quotes_book_scrolled")
            drag(.5f, .4f, .9f)
            click("More actions")
            shot("08_quotes_more")
            click("Edit note")
            awaitTypingPanel()
            shot("08_quotes_note")
            click("Close")
            click("More actions")
            click("Remove quote")
            shot("08_quotes_remove")
            click("Close")
            click("Bookmarks")
            shot("08_quotes_bookmarks")
            click("Search collection")
            shot("08_quotes_search")
        },
        "stats" to {
            click("Profile")
            click("Statistics")
            settle(2_500)
            shot("03_stats_overview")
            repeat(5) { page ->
                drag(.5f, .8f, .3f, steps = 20, lift = false)
                settle()
                lift(.5f, .3f)
                shot("03_stats_overview_$page")
            }
            click("Activity")
            shot("04_stats_activity")
            click("Timeline")
            shot("05_stats_timeline")
        },
        "queue" to {
            click("Profile")
            click("Reading Queue")
            shot("06_queue")
        },
        "queue-motion" to {
            click("Profile")
            click("Reading Queue")
            // Carry the large card below the third book and let go.
            drag(QueueGrip, .091f, .62f, steps = 14, lift = false)
            shot("16_queue_first_held")
            lift(QueueGrip, .62f, settleMillis = 0)
            film("16_queue_first_drop")
            settle(5_000)
            // Bring a row up to the first place.
            drag(QueueGrip, .62f, .15f, steps = 14, lift = false)
            shot("16_queue_row_held")
            lift(QueueGrip, .15f, settleMillis = 0)
            film("16_queue_row_drop")
            settle(5_000)
            // Let the large card go home.
            drag(QueueGrip, .091f, .2f, steps = 6, lift = false)
            film("16_queue_first_lift", frames = 4)
            touchCancel()
            film("16_queue_first_home", frames = 6)
        },
        "log" to {
            click("Profile")
            click("Reading Log")
            shot("07_reading_log")
        },
        // Everything a reading can be asked or told, with the direct way to a far filter.
        "log-edit" to {
            click("Profile")
            click("Reading Log")
            click("Sort readings: Finished · newest first")
            shot("22_log_a_sort")
            click("Finished · newest first")
            longClick("Dune")
            shot("22_log_b_menu")
            click("Remove from log")
            shot("22_log_c_remove")
            click("Cancel")
            click("Edit reading")
            shot("22_log_d_edit")
            click("Finished", index = 0)
            shot("22_log_e_finished")
            click("Started")
            shot("22_log_f_calendar")
            click("Month")
            shot("22_log_g_month")
            click("Year")
            shot("22_log_h_year")
            click("Cancel")
            scroll(1_500f)
            shot("22_log_i_edit_end")
            click("Back")
            shot("22_log_j_discard")
            click("Discard")
            click("Add a book")
            shot("22_log_k_add")
            scroll(1_500f)
            shot("22_log_l_add_end")
            click("Back")
            click("Abandoned, 1")
            longClick("Infinite Jest")
            click("Edit reading")
            shot("22_log_m_paper")
        },
        // A synced vault and an .md.zip: tile, folders, menu, book page and list.
        "vaults" to {
            vaults()
            show { DockPagesDemo(theme, null, page = 3) }
            settle(2_500)
            shot("42_k_scan")
            click("Separate files")
            shot("42_l_scan_files")
            restart()
        },
        // A page, the total and the percentage say the same thing, whichever is typed.
        "log-pages" to { logPages() },
        "log-motion" to {
            click("Profile")
            click("Reading Log")
            click("Sort readings: Finished · newest first", settleMillis = 0)
            film("24_a_sort_open", 6)
            settle()
            click("Started · oldest first", settleMillis = 0)
            film("24_b_sort_apply", 10)
            settle()
            click("Sort readings: Started · oldest first")
            click("Finished · newest first")
            longClick("Dune")
            click("Edit reading", settleMillis = 0)
            film("24_c_edit_open", 10)
            settle()
            click("Finished", index = 0, settleMillis = 0)
            film("24_d_to_finished", 10)
            settle()
            click("Abandoned", index = 0, settleMillis = 0)
            film("24_e_to_abandoned", 10)
            settle()
            click("Finished", index = 0, settleMillis = 0)
            film("24_f_interrupted_a", 3)
            click("Reading", index = 0, settleMillis = 0)
            film("24_f_interrupted_b", 8)
            settle()
            click("Back", settleMillis = 0)
            film("24_g_edit_close", 10)
        },
        "log-calendar" to {
            click("Profile")
            click("Reading Log")
            longClick("Dune")
            click("Edit reading")
            click("Started", settleMillis = 0)
            film("25_a_open", 8)
            settle()
            click("Month", settleMillis = 0)
            film("25_b_day_to_month", 8)
            settle()
            click("Year", settleMillis = 0)
            film("25_c_month_to_year", 8)
            settle()
            click("Day")
            repeat(4) { click("Previous month") }
            click("Today", settleMillis = 0)
            film("25_d_today", 10)
            settle()
            click("Cancel", settleMillis = 0)
            film("25_e_close", 8)
        },
        "log-filter" to {
            click("Profile")
            click("Reading Log")
            // The tabs are read out together with their counts.
            for (tab in listOf("Abandoned, 1", "All, 13", "Finished, 5", "Reading, 7")) {
                click(tab, settleMillis = 0)
                film("23_filter_to_${tab.substringBefore(',')}", 10)
                settle()
            }
            click("Abandoned, 1", settleMillis = 0)
            film("23_filter_interrupted_a", 3)
            click("All, 13", settleMillis = 0)
            film("23_filter_interrupted_b", 8)
        },
        "book" to {
            click("Profile")
            click("Reading Log")
            settle(1_500)
            click("Dune")
            settle(1_500)
            shot("10_my_reading")
            scroll(1_500f)
            shot("10_my_reading_end")
            click("Book info")
            shot("09_book_info")
            scroll(1_500f)
            shot("09_book_info_end")
            click("Edit book")
            shot("11_edit_book")
        },
        // My reading is one page, whether the book is in the library, was never there, is gone or has not been started.
        "my-reading" to { myReading() },
        // Pages over pages, frame by frame at 120 Hz steps of two.
        "motion-nav" to {
            click("Profile")
            click("Reading Log", settleMillis = 0)
            film("20_push_log", PageFrames, 33)
            settle()
            click("Dune", settleMillis = 0)
            film("20_push_book", PageFrames, 33)
            settle()
            back(0)
            film("20_pop_book", PageFrames, 33)
            settle()
            click("Add a book", settleMillis = 0)
            film("20_rise_editor", PageFrames, 33)
            settle()
            back(0)
            film("20_sink_editor", PageFrames, 33)
            settle()
            home()
            longClick("Project Hail Mary")
            click("Book info", settleMillis = 0)
            film("20_expand_book", PageFrames, 33)
            settle()
            back(0)
            film("20_leave_book", PageFrames, 33)
        },
        "far-drag" to { farDrag() },
        // Pages turned by a finger and by a tap, and an order that comes back to its first book.
        "stats-swipe" to {
            click("Profile")
            click("Statistics")
            swipe(.9f, .2f, .3f)
            film("34_stats_swipe", frames = 5)
            settle()
            swipe(.9f, .2f, .75f)
            settle()
            shot("34_stats_timeline")
            click("Overview", settleMillis = 0)
            film("34_stats_far", frames = 5)
        },
        "log-order" to {
            click("Profile")
            click("Reading Log")
            click("Finished, 5", settleMillis = 0)
            film("34_log_filter", frames = 5, stepMillis = 32)
            settle()
            click("All, 13")
            settle()
            drag(.4f, .8f, .25f)
            drag(.4f, .8f, .25f)
            shot("34_log_manual_before")
            click("Sort readings: Finished · newest first")
            click("Manual order", settleMillis = 0)
            film("34_log_manual", frames = 6, stepMillis = 32)
            settle()
            shot("34_log_manual_end")
        },
        // A book opens out of the library and fades back into it.
        "reader-door" to {
            longClick("Project Hail Mary")
            click("Continue reading", settleMillis = 0)
            film("35_book_open", frames = 6, stepMillis = 40)
            settle()
            backStart()
            backMove(.4f)
            shot("35_book_held", settleMillis = 40)
            backEnd(leave = true)
            film("35_book_close", frames = 6, stepMillis = 40)
            settle()
            check(has("Quick add")) { "not back in the library" }
        },
        // Every page that Back leaves gives way under the finger, also inside a screen and between the tabs.
        "back-follows" to { backFollows() },
        // A long list under the dock: on the way out its rows stay hidden behind the page's own fade.
        "back-dock" to { backDock() },
        "back-gesture" to { backGesture() },
        // The dock's own card: into the Add menu and back, and swiped away.
        "motion-dock" to {
            click("Quick add", settleMillis = 0)
            film("21_add_open", PageFrames, 33)
            settle()
            click("Close quick add menu", settleMillis = 0)
            film("21_add_close", PageFrames, 33)
            settle()
            swipe(.8f, .1f, .845f, steps = 6)
            film("21_card_away", PageFrames, 33)
        },
        "book-opening" to { bookOpening(app) },
        "camera-band" to { cameraBand(app) },
        "page-curl" to { pageCurl(app) },
        "reader-texture" to { readerTexture(app); readerWindows(app, theme) },
        "reader-settings" to { readerSettingsWhole(theme) },
        "pdf-reader" to { pdfReader(theme) },
        "pdf-handle" to { pdfHandle(theme) },
        "pdf-viewer" to { pdfViewer(theme) },
        "page-turn-pictures" to { pageTurnPictures(theme) },
        "reader-bars" to { readerBars(app) },
        "chapter-jumps" to { chapterJumps(app) },
        "reader-return" to { readerReturn(app) },
        "line-hint" to { lineHint(app) },
        "chapter-marks" to { chapterMarks(app); chapterMarksWhole(theme) },
        "read-again" to { readAgain(app) },
        "book-end" to { bookEnd(app); bookEndWhole(app, theme) },
        "reader-titles" to { readerTitles(theme); readerLongNames(app) },
        "reader-bookmarks" to { readerBookmarks(app); readerBookmarksWhole(theme) },
        "book-closing" to { bookClosing(app) },
        "book-places" to { bookPlaces(app) },
        "import-folder" to { importFolder(covers) },
        "import-progress" to { importProgress(covers) },
        "import-one" to { importOne(covers) },
        "import-problems" to { importProblems(covers) },
        "import-sizes" to { importSizes(covers) },
        "motion-library" to { motionLibrary() },
        "motion-vault" to { motionVault() },
        "motion-profile" to { motionProfile() },
        "motion-book" to { motionBook() },
        "motion-settings" to { motionSettings() },
        // Every change of the bottom dock, frame by frame.
        "dock-motion" to {
            click("Quick add")
            click("Add to queue", settleMillis = 0)
            film("17_dock_a_home_queue_editor", DockFrames)
            home()
            click("Profile")
            click("Reading Queue", settleMillis = 0)
            film("17_dock_b_profile_queue", DockFrames)
            settle()
            back(0)
            film("17_dock_c_queue_profile", DockFrames)
            settle()
            click("Reading Log", settleMillis = 0)
            film("17_dock_d_profile_log", DockFrames)
            settle()
            click("Add a book", settleMillis = 0)
            film("17_dock_e_log_editor", DockFrames)
            settle()
            back(0)
            film("17_dock_f_editor_log", DockFrames)
            settle()
            click("Dune", settleMillis = 0)
            film("17_dock_g_log_book", DockFrames)
            settle()
            click("Book info")
            click("Edit book", settleMillis = 0)
            film("17_dock_h_book_edit", DockFrames)
            settle()
            back(0)
            film("17_dock_i_edit_book", DockFrames)
        },
        // The same button at every single frame, where a small jump still shows.
        "dock-add" to {
            for (page in listOf("Reading Queue", "Reading Log")) {
                click("Profile")
                click(page, settleMillis = 0)
                film("19_add_${page.substringAfter(' ').lowercase()}", frames = 26, stepMillis = 16)
                settle()
                back()
            }
        },
        "dock-stats" to {
            click("Profile")
            click("Statistics", settleMillis = 0)
            film("17_dock_j_profile_stats", DockFrames)
            settle(2_500)
            click("Activity", settleMillis = 0)
            film("17_dock_k_stats_activity", DockFrames)
            settle()
            back(0)
            film("17_dock_l_stats_profile", DockFrames)
        },
        "dock-library" to {
            longClick("Project Hail Mary")
            click("Select", settleMillis = 0)
            film("17_dock_m_library_select", DockFrames)
            settle()
            back(0)
            film("17_dock_n_select_library", DockFrames)
            settle()
            click("Classics & Sci-Fi")
            click("Add books", settleMillis = 0)
            film("17_dock_o_folder_pick", DockFrames)
            settle()
            back(0)
            film("17_dock_p_pick_folder", DockFrames)
        },
        // Full pages whose buttons live in the dock.
        "dock-pages" to {
            show { DockPagesDemo(theme, coverBytes = File(covers, "dune.jpg").takeIf { it.exists() }?.readBytes(), page = 0) }
            settle(1_500)
            shot("18_import")
            show { DockPagesDemo(theme, coverBytes = File(covers, "dune.jpg").takeIf { it.exists() }?.readBytes(), page = 4) }
            settle(1_500)
            shot("18_import_pdf")
            show { DockPagesDemo(theme, null, page = 1) }
            settle(2_500)
            shot("18_scan")
            show { DockPagesDemo(theme, null, page = 2) }
            shot("18_update")
            restart()
            click("Profile")
            click("Reading Log")
            click("Add a book")
            shot("18_log_editor")
            back()
            back()
            click("Library")
            longClick("Project Hail Mary")
            click("Select")
            shot("18_selection")
            back()
            click("Classics & Sci-Fi")
            click("Add books")
            // Real touches with a finger that slips a little: a row, then the dock itself.
            drag(.4f, .19f, .192f, steps = 2)
            check(has("Add 1")) { "The page did not get the touch" }
            shot("18_pick_books")
            drag(.5f, .955f, .957f, steps = 2)
            check(!has("Add 1")) { "The dock did not get the touch" }
            settle()
            shot("18_picked")
        },
        // The pages that no other scenario opens, to compare their buttons, icons and cards.
        "settings-pages" to { settingsPages(theme) },
        "welcome" to { welcome(app, theme) },
        "welcome-sizes" to { welcomeHiddenTheme(); welcomeSizes(theme) },
        "corners" to { corners(theme) },
        "selection" to { selectionMenus(theme) },
        "book-quotes" to { bookQuotes(theme) },
        "footnotes" to { footnotes(theme) },
        "footnotes-book" to { footnotesInBook(app) },
        "figures" to { figures(app) },
        "genres" to { genreTags(theme) },
        "library-trouble" to { libraryTrouble(theme) },
        "canvas" to { canvasBoard(theme) },
        "insights" to { allInsights(theme) },
        "personas" to { personas(theme) },
    )
}

private val app get() = RuntimeEnvironment.getApplication() as FrogReaderApp

private const val QueueGrip = .9f
private const val DockFrames = 10
private const val PageFrames = 9

class LightScreensTest : ScreenGallery(AppTheme.WHITE)
class BeigeScreensTest : ScreenGallery(AppTheme.SEPIA)
class DuskScreensTest : ScreenGallery(AppTheme.DUSK)
class MidnightScreensTest : ScreenGallery(AppTheme.OLED)

internal fun AppDriver.settings(transform: (AppSettings) -> AppSettings) {
    runBlocking { app.settingsRepository.updateApp(transform) }
    restart()
}
