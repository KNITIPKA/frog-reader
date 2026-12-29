# Checking screens without a phone

`scripts/screens.sh` starts the real app on the computer, fills it with a sample library, walks through the screens and saves PNGs.

```sh
scripts/screens.sh all             # every screen, Midnight
scripts/screens.sh stats,log       # chosen scenarios
scripts/screens.sh book all        # one scenario, four themes in parallel
```

Images go to `app/build/screens/<OLED|WHITE|SEPIA|DUSK>/`. Scenarios: `welcome` (the first setup up to the library, with a film of its buttons turning into the dock, then Settings → Reading and About), `welcome-sizes` (its steps on a usual and a short phone, in large text, landscape and mirrored; a step that needs scrolling where it should not fails), `library`, `grid4`, `folder`, `menus`, `list`, `profile`, `avatar`, `avatar-wide`, `dropdowns`, `dropdowns-reading`, `windows`, `windows-parts`, `quotes`, `book-quotes`, `footnotes` (the card of a footnote, a note inside a note, a long one), `footnotes-book` (a number tapped on the first page of a real book), `line-hint` (the one-time hint over the page number, in both kinds of bars, large and mirrored), `figures` (pictures at the side of the text in both reading modes), `selection`, `genres`, `stats`, `insights` (every card the Overview can show, mirrored and in large text too), `queue`, `queue-motion`, `far-drag`, `back-gesture`, `back-follows`, `my-reading`, `back-dock`, `stats-swipe`, `log-order`, `log`, `log-edit`, `log-pages`, `vaults`, `canvas`, `book`, `book-opening` (a real book opened by tap, swipe up and cover), `camera-band` (the black band over a made-up camera), `book-closing` (button, back gesture and pulled header), `chapter-marks` (chapters on the line of the whole book), `read-again` (a finished book opened, read once more and taken back, an abandoned one), `book-places` (folder, covers without the card, book page, list), `page-curl` (paper page turns under a finger), `reader-texture` (grain on the reader menus, windows and PDF bars, and on the page), `reader-settings` (the whole reading panel in one picture: usual, style of a book in Scroll, large text on a narrow phone, mirrored, PDF), `reader-bars` (both bar styles, the panel opening, settings and contents, the line of the chapter and of the book in Pages and Scroll, a long book counted again after a setting), `chapter-jumps` (films of the arrows and the contents in Pages and Scroll), `reader-bookmarks` (the tabs of the panel changing, a bookmark put in, removed and brought back; the tab with large text, mirrored and in a vault), `reader-return` (the way back after a jump: comes, leaves over still text, returns with the bars, used), `reader-titles` (the bottom bar with chapter names from short to endless, with large text and mirrored), `book-end` (the last page in both reading modes, under a finger, with a keyboard, and by itself in unusual states), `pdf-reader` (the bars of a PDF over a page of print without a real file, a film of the panel opening and closing in Clear, Contents and Saved with their empty and failed states, large text, mirrored; the see-through blur of Clear needs a phone), `pdf-handle` (the scroll handle of a PDF opening under the finger and closing, on white and themed paper, and what a fingertip leaves of it), `pdf-viewer` (the real PDF viewer with a drawn document of 150 pages: the handle taken, moved and let go), `page-turn-pictures` (the drawings of page turns, each pressed), `dock-motion`, `dock-add`, `dock-stats`, `dock-library`, `dock-pages`, `import-folder` (a folder with real files read, ticked and added), `import-progress` (the ring, the Add menu while books come in, Stop, the last folder), `import-one` (the page of a book and its cover flying into the grid and the list), `import-problems` (files that are no books, Details), `import-sizes` (large text and mirrored), `file`, `theme`, `message`, `personas`, `settings-pages` (every settings page), `corners` (folder as a list, sessions, queue panels, lock, first launch), and films of movement: `motion-nav`, `motion-dock`, `motion-library`, `motion-vault`, `motion-profile`, `motion-book`, `motion-settings`, `log-motion`, `log-calendar`, `log-filter`.

## How it works

The code is in `app/src/testDebug/java/com/example/frogreader/screens/`.

- `SampleLibrary` writes the mockup's demo data through the real repositories. Covers are read from the mockup folder at run time; they are third-party artwork and must never be committed. Without that folder the app shows its fallback covers.
- `AppDriver` runs `MainActivity` under Robolectric with native graphics on virtual time and finds controls by their accessibility labels. If a scenario cannot find a button, check that its label still exists: a screen reader would miss it too.
- `ScreenGallery` lists the scenarios. Add a line there when you add a screen. Each theme needs its own process because Compose keeps process-wide state.

Motion can be checked frame by frame: `drag(...)` sends real touch events, `film(...)` saves a picture every 48 ms. See the `motion-*`, `queue-motion` and `dock-*` scenarios. Rules for what the frames should show are in [motion.md](motion.md). `click(..., settleMillis = 0)` and `back(0)` leave a transition at its first frame. Look for jumps between neighbouring frames, doubled covers and cut text.

## Limits

- Semi-bold text (600) looks lighter than on a phone, because the host fonts have no such weight. Do not make text bolder to compensate.
- Sample books are not real files (only the `book-opening`, `book-closing`, `book-places`, `page-curl`, `reader-texture`, `reader-bars`, `chapter-jumps`, `reader-bookmarks`, `reader-return`, `read-again`, `figures` and `book-end` scenes write some), so Edit book shows a file error and chapter names are missing.
- A row leaving a lazy list disappears at once in the pictures; its fade-out is probably only drawn by a real screen.
- Smoothness, vibration, system bars, the keyboard and TalkBack need a phone.

## Comparing with the mockup

Take a fresh screenshot of the mockup at the same content width. The images in its `screenshots/` folder may be older than its code. Compare spacing, weight, color and radius side by side, then the longest title, the empty state and large text.
