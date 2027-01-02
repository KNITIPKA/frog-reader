# Reading Log

One record per reading, including paper books and books read elsewhere. The log does not
depend on the library or the queue: removing a book or its file leaves the history and its
cover. How the screens look is in [design-system.md](design-system.md).

## When records appear and change

- Opening a new library book creates an **In progress** record. Its end is the last opening,
  not a claim that the book was finished.
- Going past the last page opens the completion page. Time spent there is not reading time.
  Its button and Back both save the rating and review. The finish counts even without them.
- Opening a book never asks anything, whatever its status. What the reader does next decides
  (`EarlierReading`):
  - A finished book opens on its last page. The place it was left at is one tap away in the
    return button. Looking through it adds no time and changes nothing. A PDF opens at its
    place with the menus shown.
  - **Read again** starts from page 1 at once, and a message with **Undo** follows. Undo
    removes the new record and restores the place, dates, time, rating and review.
  - A finished book that is plainly being read from the beginning (a minute there, moving
    forward) brings up "Reading this book again?". On **Yes** that time belongs to the new
    reading.
  - An abandoned book goes on with the same record after a minute of reading. **Start over**
    begins a separate reading.
  - A saved quote or bookmark opens straight at its passage.
- A new reading is a separate record with its own dates and time. The earlier one stays as it
  was. Statistics add up both, and each finish counts once.
- Records can be marked **Finished**, **In progress** or **Abandoned**. Changing the active
  record changes the book's status; changing an older one does not touch the current reading.
- Removing the latest reading of a library book resets its place, time, dates and status.
  Quotes, bookmarks, notes, ratings and reviews stay. Removing an older record resets nothing.
- **Undo** restores a removed record with its place and time. If another reading has already
  started, only the history comes back.

## Dates, ratings, order

- A date is an exact day, a month and year, a year, or unknown, and is shown with exactly that
  precision. The earliest possible day is used only for sorting.
- The end date can be changed for every record. Choosing one finishes a reading in progress;
  an abandoned one stays abandoned. The last opening is never used as a finish date.
- Ratings are optional, 1 to 5 stars in half steps. A review belongs to its own reading.
- Records are sorted by end or start date, either way, or by hand. Newest end first is the
  default, and unknown dates go last. Readings of the same day follow the time of the event.
- In a date order only records with the same month or the same year alone can be dragged,
  within their group. The order by hand has no such limit. These orders are kept separately,
  and the chosen one is saved and backed up.
- Filters count readings, including repeated ones, and never change the order.

## Identity and covers

A record of a book read in FrogReader keeps the title, author and cover of that book, and
they cannot be edited in the log. Records added by hand have their own title, author, source
and optional cover from the gallery or the camera. The camera frame is 2:3 and the picture is
saved upright as JPEG. Camera permission is asked only when the camera is opened.

## Storage and backup

- Records are in the `reading_log` table, written through `BookRepository`. `manual_order`
  keeps the order made by hand.
- Only the active record stands for the current reading. Saves of place, time and completion
  carry the id of their reading, so a late save cannot revive a removed record or overwrite a
  newer one.
- `progressFraction` keeps the place where an abandoned or removed book stopped. For the
  active reading the live place of the book is shown instead.
- Both backup modes keep the whole log with its covers, including photographs of paper books.
  A full backup adds the book files.

Tests: `ReadingLogSynchronizationTest`, `ReaderRereadTest` and the presentation tests in
`ui/profile`.
