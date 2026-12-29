# Motion and touch

Rules for everything outside the reader. The reader keeps its own motion (`MotionScheme.expressive()`, set at its boundary in `MainActivity.kt`) and its own haptics.

The code is in `ui/motion/`: `FrogMotion` (springs and ready transitions), `FrogMotionScheme` (the same springs for Material parts), `pressScale`, `risingPage`, `Resort`, `FrogHaptics`, and small ready parts in `Parts.kt` (`Swap`, `Unfolding`, `turnedWhen`, `progressFill`).

## Principles

1. **The finger comes first.** Something answers on the very next frame. Never wait for an animation before accepting a tap, never disable a control while it moves.
2. **Springs only.** No `tween`, no fixed milliseconds, no delays for looks. A spring takes over from the current place and speed when it is interrupted. Exceptions: endless loops and values that follow a real clock.
3. **Direction means something.** Deeper and later come from the right, back and earlier from the left. A page that makes or edits something rises from the bottom edge and goes back down. A panel comes from below. A section unfolds from the row that opened it.
4. **Opaque pages do not fade.** Two texts never show through each other.
5. **Nothing jumps.** Whatever appears, disappears, grows or changes place in front of the user is animated. Whatever is already there when a screen opens is simply there: no entrance shows, no staggered lists, no numbers counting up.
6. **Only small things that land may overshoot** (`FrogMotion.pop`): a tick, a star, a new folder. Pages, panels, lists and the dock never bounce.

## Which spring

| Use | For |
|---|---|
| `move` | pages, panels, cards, the dock |
| `quick` | chevrons, pills, row heights |
| `fade` / `fadeAlpha` | color and opacity |
| `pop` | a tick, a star |
| `fill` | progress bars and charts when their value changes |
| `itemPlacement` | `Modifier.animateItem(FrogMotion.fadeAlpha, FrogMotion.itemPlacement, FrogMotion.fadeAlpha)` |
| `unfold()` / `fold()` | `AnimatedVisibility` in the flow of a page |
| `appear()` / `vanish()` | `AnimatedVisibility` for a small thing in its own place |
| `swap()` / `rememberStep()` | `AnimatedContent`: same place / next or previous step |
| `rememberResort(order)` | another sort or filter of a whole list: the new order is there in the very next frame, from its first row, and settles into place. The list is never empty on the way. Rows travel only when one or a few of them change |
| `scope.slideAway(sheetState) { … }` | closing a bottom panel before acting; never wait for `hide()` |
| `FrogMenu` | every small menu: it grows out of its button and never changes sides while open |
| `risingPage` with `rememberBackPeek` | full-screen editors inside a screen: the page gives a little while the back gesture is held; `DockPage` already does it |

## Pages

`ui/nav/PageStage.kt` moves the pages of the app and `AppPages` shows them: one push, its exact reverse for Back and for the back gesture, and the reader. The direction comes from the navigation history, and each page has one number, so a hurried gesture can turn a page around but never send it the wrong way. The library's `NavHost` could: do not go back to it. Do not give a destination its own transitions. Open a page with `navController.open(route)`: the second touch of a double tap is ignored.

A book grows out of the card or cover it was opened from (`ui/nav/BookOpening.kt`): one rounded sheet from that place to the whole screen, the text already on it. A swipe up on the card in the library bar does the same under the finger and can be let go back. The page is written while it still lies under its cover and takes off with its text (up to 160 ms; a book that needs longer flies as bare paper). The cover is gone before the sheet is half as wide as the screen: a cover stretched over the screen looks like a wrong page. To have the text in time `KeepBooksReady` holds the books in view ready, an open folder first. A new place that opens a book marks its picture with `bookOrigin` and its tap area with `preparesBook`. What is behind the book stays the library until the finger lets go.

A closing book goes back to its place on the page below: the card in the bar, else its cover, row or the cover on its page (`BookOpening.landingFor`). An open folder stays open. The book sets off at once towards where its place was last seen (`aimFor`), and the way bends to the real place when that is found a few frames later. The place is measured anew on every step, because the bar is still coming in. While the reader header is showing, the library is already built below the book. Where there is no picture (quotes, queue, search) the sheet dissolves on its way down. The button, the back gesture and the header of the reader pulled down (`BookPull`) all use this one way. The back gesture shows only a part of it, the pull keeps the top edge under the finger. A book whose cover is higher up stays a large page while it is pulled, and goes up into the cover in one move when it is let go: never a small cover hanging far from its place. The haptic threshold depends on the finger alone and has a shorter way back, so it answers once. A sheet turns into the bare surface of a card before anything is written on it, and into a cover that fills all of it: two texts never lie on each other. Check with `scripts/screens.sh book-opening,book-closing,book-places`, frame by frame.

A new book comes to its place the same way (`ui/library/BookArrival.kt`). From its own page the cover sets off at the touch, towards the place the book is going to get (`NewBookSlot.kt`), while the book is still being written; when its tile or row is there, the way bends to it. It never hangs over the library waiting, and the light behind it goes out as it leaves. The cover is shrunk while the user looks at the page, and the + shows work only when adding itself takes long. With no place on screen the cover dissolves on the way. Books of a folder grow on the shelf one after another, 45 ms apart and never more than 360 ms for the last. Each group lies below the one before, so tiles make way once. The grid goes to new books only from its very top. Check with `scripts/screens.sh import-one,import-folder`.

Full pages inside one screen (Settings, a book in Quotes & Bookmarks) use `InnerPages`, which moves them on the same `PageStage`. Back follows the finger everywhere: a `BackHandler` that is always on takes the gesture away from the page, so keep it on only while there is something of the screen's own to close.

The end of a list melts away under the dock in `DockFade`, which `ScreenDock` draws on the page itself, so it leaves together with the page.

Rows are carried to another place only with `ListReorder` (`ui/components/ListReorder.kt`). The order changes once, on release; until then neighbours step aside. The held row stays under the finger even when the list has run its slot out of view, and a row taken near an edge does not start the list by itself.

Tabs in a pager jump with `rememberDirectPages(pager).goTo(page)` (`ui/components/DirectPages.kt`): a far tab arrives in one step, the ones between never fly by. Pages turn under a finger too: `TickOnSwipe(pager)` answers as the next page crosses the middle, and `rememberReadyPages(pager)` builds the neighbours in quiet moments. A page must not read which one is in front, or every swipe rebuilds them all. Use `pages.pageAt(slot)` for the content and the `key`, and `pages.current` / `pages.settled` instead of the pager's own numbers.

## Presses

A card, a tile or a wide button gives way: `Modifier.pressScale(source)` before its shape and background, with the same `MutableInteractionSource` passed to the click. The ripple stays. `indication = null` is only for controls with their own visible answer (the dock, sliding pills) and for scrims.

## Haptics

`LocalFrogHaptics.current` by meaning, never `LocalHapticFeedback`: it is silent when vibration is off in Settings, also inside panels and dialogs.

| Call | When |
|---|---|
| nothing | a tap that opens a page, a panel or a menu, or types |
| `tick()` | another option chosen: tab, filter, segment, day, theme, ticked book, star |
| `detent()` | one notch of a continuous drag: slider, chart, page of a calendar, neighbour stepping aside |
| `toggle(on)` | a switch |
| `hold()` | a long press opened something |
| `lift()` / `drop()` | picked up to reorder / put down |
| `threshold(passed)` | a swipe passed the point where letting go acts, or came back |
| `confirm()` | something finished: saved, added, imported, deleted. Once, at the moment it is true |
| `reject()` | it could not be done |

One gesture, one signal: never `tick()` and `confirm()` for the same tap. No signal when nothing changed (tapping the option already chosen).

## Smoothness at 120 Hz

A frame is 8.3 ms, so:

- Read an animated `State` only inside `graphicsLayer {}`, `drawBehind {}`, `layout {}` or `offset {}`, never in composition (`val x by animate...` used as a plain argument recomposes every frame).
- Animate a layer, not a size, when both look the same. `animateContentSize` and `unfold()` only on short content, never on something with a long list inside.
- No springs over pixels without a visibility threshold.
- The first frame of a screen has its data: start from the value the repository already holds, not from an empty list and a spinner. Show a spinner only for something really slow.
- No file, database, bitmap or date-formatting work in composition. `remember` sorted and grouped lists, give lazy lists a `key` and a `contentType`.
- Shadows, blurs and `alpha` layers over a whole screen are expensive while it moves.
- New screens are covered by `app/src/main/baseline-prof.txt` through the `ui/**` rule; nothing to add by hand.

Check motion frame by frame: `film(...)` in `ScreenGallery.kt`, see [ui-verification.md](ui-verification.md).
