# In-app notifications

All app-owned transient messages use `ui/components/FrogSnackbar.kt`, including
library imports, settings/backup results, Reading Queue, Reading Log (list and
editor), saved quotes/bookmarks, profile-save errors and reader/translation errors.
Screen owners retain `SnackbarHostState`, event handling and Undo results.

- Show one with `SnackbarHostState.showMessage(text, tone, action)`, not with
  Material's `showSnackbar`. The tone picks the icon: `DONE`, `READING`, `REMOVED`,
  `NOTE`, `PROBLEM`. `DONE` is only for messages without an action: a check beside a button looked like "confirm". An action returns `true` when pressed and makes the message stay 10 s.
- The text must say what really happened, in as few words as it takes. If nothing changed, say so with `NOTE`.
- Adding books ends with one message, however many there were. If some files did not become books,
  it says how many, and Details opens a panel with their names and reasons, in the order they were picked.
- The card is as wide as its text, up to 560 dp, with a 20 dp radius, 16 dp side
  margins, `floatingSurface` and a soft shadow, without an outline. The icon lies on
  a 34 dp chip in `highlightSurface`, or in `error` colors for a problem.
- An action such as Undo is a pill on the same line, in `highlightSurface`. There is no
  close button: a swipe to either side or the accessibility dismissal closes it.
- Messages wrap without truncation. Screen owners place the host above their dock,
  save button or reader controls.
- It rises 24 dp with a fade on `FrogMotion` springs. The next message takes over
  in place. Outgoing messages lose actions and semantics.
- Durations are 4 s and 10 s and extend through
  `LocalAccessibilityManager.calculateRecommendedTimeoutMillis`. The message is
  a polite live region with a pane title.

To look at it: `scripts/screens.sh message all`, or `FrogSnackbarPreviews.kt` for large
text, RTL and Material You. Platform messages, such as the clipboard one, stay Android's.
