# Reading Queue

Profile → Reading Queue is a list of books to read, in the reader's own order. New books go
to the end and the first one is **Up next**. The queue is separate from the library: a book
without a file can wait in it. How the screens look is in [design-system.md](design-system.md).

## Behavior

- Title is required (200 characters), author (160) and note (100) are optional. Longer notes
  from older versions stay whole until they are edited.
- Dragging the handle changes the order, and only the released order is saved. Holding at an
  edge scrolls the list. The accessibility actions can move a book too.
- A swipe towards the start edge (left in English) removes a book. **Undo** brings it back
  with its file and its place. A swipe towards the end edge starts reading, or asks for a
  file if there is none; the book then stays in the queue.
- **Add a file** copies a supported book into private storage. Text already typed is kept; an
  empty title and author can be filled from the file.
- **Start reading** puts the book into the library, removes it from the queue and opens it.
  If the same file is already in the library, that book and its progress are used. The note
  moves to the book (`Book.readingQueueNote`) and is shown on its page.
- Unsaved changes are asked about before they are dropped. A failed save keeps the draft; a
  failed move or removal returns the list to what is stored.

## Storage and backup

Entries are in the `reading_queue` table and are written through `BookRepository`. An
attached file belongs to the queue alone until reading starts: preparing it does not create
a library book.

Both backup modes keep the entries, notes and order. Only a full backup has the attached
files and covers, so after restoring data alone the queue offers **Add a file** again. In the
backup manifest the count is still stored as `readingListCount`.
