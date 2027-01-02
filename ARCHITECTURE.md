# Architecture

FrogReader is an offline Android e-book reader: one app module, a forked PDF viewer module and a Rust engine.

```
app/          Kotlin and Compose application
pdf-viewer/   AndroidX PDF viewer fork, see pdf-viewer/UPSTREAM.md
rust/         frogreader-core: archive, parsing, cache and search code called over JNI
```

`minSdk` 28, `targetSdk` 36, `compileSdk` 37. Library versions are in `gradle/libs.versions.toml`.

## Layers

```
ui/      Compose screens and their ViewModels
data/    repositories, database, parsers, backup, updates
engine/  Kotlin side of the JNI bridge
rust/    native implementation
```

Screens observe `StateFlow`s from ViewModels. ViewModels call repositories owned by `FrogReaderApp`. There is no dependency injection framework.

## Interface

- `MainActivity.kt` handles launch, incoming files, the app lock and the navigation graph. Routes are in `ui/nav/Routes.kt`. `AppPages` shows the page in front and `PageStage` moves pages; history, saved state and view models stay with Navigation Compose.
- `ui/dock/` is the single bottom dock of the app. A screen describes its actions with `ScreenDock(DockSpec(...))`; `DockHost` keeps them per navigation entry, `DockMotion.kt` matches old tiles to new ones and moves them, `DockBar.kt` draws them. `DockPage` is a full-screen page that shares the dock. A route that always has actions is listed in `hasDock()` (`AppTransitions.kt`), so the dock waits for it instead of leaving.
- `ui/motion/` holds everything that moves or vibrates outside the reader: `FrogMotion` (springs and ready transitions), `FrogMotionScheme` for Material parts, `pressScale`, `risingPage` with `rememberBackPeek`, `slideAway` for bottom panels, `FrogHaptics`. Pages of the app are moved only by `ui/nav/PageStage.kt`. Rules: [docs/motion.md](docs/motion.md).
- `ui/nav/MainScaffold.kt` hosts the dock, adds the library tabs, the continue-reading card and the Add menu (`DockHero.kt`, `DockActions.kt`).
- `ui/theme/` is the only place with palette literals. `ColorSchemes.kt` has the four fixed Material schemes, `SurfaceRoles.kt` has surfaces and state colors derived from a scheme, `FrogColors.kt` has roles Material lacks, `MarkdownPalettes.kt` has reading-page colors for Markdown.
- `FrogTypography` styles the app. The reader restores `MaterialTypography`, so app styling cannot shift reader controls.

Settled design decisions are in [docs/design-system.md](docs/design-system.md).

## Data

Everything about the library lives in one SQLite database, `files/databases/frogreader.db`: books, progress, folders, quotes, bookmarks, the queue, the reading log, daily statistics, reading intervals, reading traces and search indexes. It uses Room 3 with `BundledSQLiteDriver`, WAL and foreign keys. Schemas are exported to `app/schemas/`.

- Every new book goes through `ImportQueue` (`data/importing/`), which lives as long as the app, not a screen. It reads two files at a time, writes up to eight in one transaction and asks about familiar books last. A folder is listed by `BookInspector.kt`, which reads titles and covers in place without copying; adding a book still copies and checks all of it. The work itself is in two halves: `BookStaging` copies the file in and finds out what it is, `BookImporter` puts it in its place and takes it back if the library cannot be written. Both reach the library only through `ImportStore`; the database is still written by `BookRepository` alone, which keeps short entries (`stageImport`, `commitImport` and others) for the rest of the app. `ui/nav/ImportHost.kt` connects the queue to pickers, pages and questions. If the system kills the app, books already added are safe and the rest has to be picked again.
- `BookRepository` exposes whole `Book` objects. It compares old and new values and writes only the changed rows in a transaction.
- Searchable tables have `doc_id INTEGER PRIMARY KEY AUTOINCREMENT` and a separate text `id`. FTS5 indexes point at `doc_id`, which `VACUUM` does not change.
- `ReadingTracer` (`ui/reader/`) notices how text is read: time per page, turning back, jumps, stops, look-ups. It keeps traces in memory and `ReadingTraceRepository` writes them when reading pauses, or every 40. They are never sent anywhere. `TextMix.kt` tells dialogue from the author's words by quotation marks and dashes; it runs with the write, off the main thread, because a page costs 0.03-0.07 ms warm but 7 ms the first time. Rust was measured for this and not used: there is nothing left to win.
- `ui/stats/insights/` turns intervals, traces and the log into Overview cards. Every detector returns one checked fact or null; `InsightFinder.kt` picks up to six by strength, topic and how recently each was seen. A new card is a detector, an `InsightKind`, its text in `stats_insights.xml`, its own `Figure` (put together in `InsightScene.kt`, drawn in `InsightDrawings.kt`, large scenes in `InsightPanoramas.kt` and `InsightLandscapes.kt`), and a test that random data does not trigger it.
- App settings are in DataStore through `SettingsRepository`.
- `AtomicJsonFile` remains only for first-launch state and the PDF outline cache. New user data does not go there.
- Book files, covers and fonts are private files. Parsed content and page caches are in the cache directory and can be rebuilt from the book.

## Reading engine

Supported formats: EPUB 2/3, FB2, MOBI/KF8 (AZW3), TXT, Markdown (single files and vaults) and PDF.

TXT is read whole by `rust/frogreader-core/src/txt`: `decode.rs` finds the encoding, `layout.rs` the author's habit of parting paragraphs, `headings.rs` the chapters. Files are capped at 64 MB and paragraphs at about 6000 bytes, because a scrolled block is laid out in one piece. Changing how a file is split moves saved places: raise `TXT_PARSER_VERSION` and `TXT_LAYOUT`, and extend `TxtPositions`.

- Reflowable formats become one `BookContent` model of chapters and elements, so pagination, scrolling, search, quotes and settings work the same for all of them.
- Rust reads archives and packages, maps EPUB, FB2, TXT and Markdown to the model, unpacks MOBI, decodes WOFF2, stores the chunked FRB cache, searches text and makes the background grain. Kotlin has a second EPUB path (`EpubParser`, `HtmlMapper`, `CssResolver`) for the first page of a book that is still being prepared and for books the native path refuses; it also maps MOBI. The two must agree. See [rust/README.md](rust/README.md).
- Footnotes in EPUB and FB2 are found by `rust/frogreader-core/src/note_links.rs`: a link is judged by the place it leads to, because most books mark notes in no way at all. The verdict is `Plain` (follow the link), `Linked` (words that open the card) or `Reference` (a raised mark that opens the card), and the length of the note comes with it. It depends only on the two documents involved, so the opening page, a window of chapters and the finished book agree; `epub_note_index.rs` does the reading, `EpubNoteIndex.kt` carries it to the Kotlin path. After changing a rule raise `ChunkedContentCache.NOTES_VERSION`, or opened books keep the old verdicts.
- `Pagination.kt` measures pages in the background and `PaginationCache.kt` keeps the result. Raise its format version when page geometry changes, or readers will see old page breaks. A page is cut at a line of the whole paragraph; `ContinuedText.kt` draws the piece so that its lines stay the same.
- PDF uses the forked viewer. A separate `:pdf_text` process does text work, so a malformed file cannot take the app down. See [docs/pdf-support.md](docs/pdf-support.md).

`ui/reader/ReaderScreen.kt` connects the pieces: `PagedReader.kt` and `ScrollReader.kt` are the two reading modes, `RenderPart.kt` draws one element, `ReaderBars.kt` is the bottom bar with its panel (`ReaderSettingsControls.kt` for settings, `ReaderSheets.kt` for contents), `ReaderTopBar.kt` the top one, `ReaderNotes.kt` follows links and `FootnoteSheet.kt` shows a footnote.

Text selection is in `ui/reader/selection/` for books and in `pdf-viewer/` for PDF. Both keep it as places in the text, not on the screen, and share `SelectionDrag`, which decides how an edge follows the finger. In books ask `TextGeometry` where a letter is, never `TextLayoutResult`: Android answers for a justified line as if its spaces were not stretched.

## Backup

A backup is a zip with a compact database snapshot made by `VACUUM INTO`, `settings.json`, fonts and covers, plus the book files in full mode. Restore checks the staged snapshot with `quick_check`, `foreign_key_check` and Room before swapping it in, and keeps a rollback copy. The code is in `data/backup/`; the format version is `BackupManifest.FORMAT_VERSION`.

The library stands still only while the database is copied and the files are listed. Files that stop being needed during the rest of a backup are deleted after it (`AssetHold`), so always delete library files through `BookRepository`. An automatic backup that fails for good is remembered (`FailedBackup` in `SettingsRepository`) and shown in the library, in Settings and on the Backup page until a backup is made there or the folder changes. A restore refuses a database with triggers or views it did not write. A book whose file got a new name after the backup keeps the newest one.

## Hostile files

Books come from anywhere, so size, depth and repetition are bounded: `ReaderResourceBudget`, the depth limits in `rust/frogreader-core` (240 nested elements), `SvgWeight.kt` (a picture is drawn for 15 seconds of processor time and no longer), `PdfTextService` (its own process with a time limit). `WarmupMarks` stops preparing a book that has closed the app twice. New parsers need such limits too.

## Tests

- `app/src/test`: unit tests on the JVM with the real SQLite driver and the real Rust library. They run in parallel processes, so files go through `testWorkspace(...)`.
- `app/src/testDebug/.../screens`: renders the running app to images, see [docs/ui-verification.md](docs/ui-verification.md).
- `app/src/androidTest`: checks that need a device.
- `app/src/debug`: Compose previews and debug-only screens.
