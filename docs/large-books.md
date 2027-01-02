# Opening very large books

A small file can hold an enormous book. An EPUB of 9 MB may contain hundreds of spine
documents and 190,000 paragraphs, each with its own text layout. The reader therefore
never waits for the whole book before it shows a page.

## Opening

1. **The book is in the content cache.** `openIndexed` reads the list of chapters and the
   reader loads a few chapters around the saved place. Contents, progress and links use
   positions in the whole book, so they work before the rest is read.
2. **An EPUB whose parsed text was evicted.** A small separate index
   (`reader-source-index`) still knows where every document lies, so only the documents
   around the saved place are read from the book file.
3. **Nothing is prepared.** Rust writes TXT, Markdown and FB2 into the cache and the reader
   opens from it. An EPUB first shows the document with the saved place, while Rust
   prepares the whole book in the background.

`ReaderWarmup` prepares recent books and books under the finger in advance. The page a book
was left at is kept already cut (`ReaderResumePages`), so reopening draws it at once.

While the book is incomplete:

- The page cut follows the same rules as the finished layout. The last open page is held
  back, because text that is still coming may extend it.
- There is no total page count and no last page. Progress keeps the last known share of the
  book and saves the actual place.
- Going to a far place, a quote or a share of the book waits until that place is known.
  A single page turn past the end is remembered and done when the page appears.
- When the whole book arrives, the current place, selection and history stay. An older
  result can never replace a newer one.

The loading sign appears only after 180 ms, so a quick opening does not blink.

## Cache

Parsed books are stored in one Rust container, described in
[FRB_FORMAT.md](../rust/FRB_FORMAT.md). `content.frb` has the whole book, `opening.frb` a
short beginning for the next opening. A damaged or outdated file is thrown away and built
again from the book. There is no migration of old caches.

`ReaderCacheBudget` limits all derived files to 64 MiB, of which 32 MiB are parsed text.
The least recently used books go first, and an open book is never touched. An opening
snapshot is at most 8 MiB, a decoded block at most 64 MiB. Books, covers, fonts and
everything the reader has written are outside these folders.

## Keeping it fast

- Elements with the same styles share one computed CSS result. The cache is cleared between
  documents.
- Pages and chapters are found by binary search, including repeated anchors.
- Text without right-to-left parts skips the character maps in `BidiLayoutText`.
- Chapters, notes and page geometry are prepared only when they are needed.

Limits that remain: one giant document has to be mapped as a whole before its first page,
and notes or chapters from the unread part are unavailable until the book is ready.

## Measuring a book

```sh
FROGREADER_PROFILE_EPUB='/absolute/path/to/book.epub' \
FROGREADER_PROFILE_JFR='/tmp/frogreader-large-book.jfr' \
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' \
./gradlew :app:testDebugUnitTest --tests '*LargeEpubProfileTest'
```

The JFR path is optional. Times and element counts are in the test report. They cover
parsing on a computer, not opening on a phone. Never add private books to the repository.
