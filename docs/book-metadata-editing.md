# Book metadata editing

**Edit book** opens from a book’s page and its menu. How the page and the editor look is in [design-system.md](design-system.md). Drafts survive rotation, and Back asks before dropping unsaved edits. A failed save keeps the draft and says what went wrong.

Editable fields: title, multiple authors, description, genres, series and number, publisher, publication year, ISBN, translators, language, and cover (replace/remove/restore). Names and genres use one entry per line, so commas within a name are not treated as separators.

## Files and search

FrogReader keeps its own copy of every imported book. Saving rewrites that copy and never touches the file originally picked. The rating and review are kept in the library database, so changing only them leaves the book file as it is. If the file is saved but the review is not, a retry writes only the review. **Export a copy** writes the current book to a place chosen in the system picker.

**Share** prepares an independent copy of the saved book in `cache/shared-books/`, with a readable title-based filename and the native extension/MIME type. It sends that file through `ACTION_SEND` with `EXTRA_STREAM`, `ClipData`, and a temporary read-only URI grant, following [Android’s file sharing flow](https://developer.android.com/develop/ui/compose/sharing/send). The non-exported `BookFileProvider` exposes only this cache subdirectory. Quotes, reading history and other application records are not included. A subsequent edit does not change an already prepared attachment. Snapshots older than seven days are reclaimed on the next share; opening the chooser does not claim a completed delivery.

A save writes a new file, syncs it, reads it back and checks every edited field and the cover. Only then the library database is switched to it and the old file is removed. If anything fails, the old book stays and the new file is deleted. An editor opened on an older version of the file is refused.

The library uses the metadata re-read from the saved book, including the description. Search sees the new values immediately; clearing the description removes its old matches. Content hashes and sizes change with the file. Covers and parsed content use generation-specific paths/keys. Quotes, bookmarks, progress, ratings, reviews and reading settings are retained; editing metadata does not re-anchor or reset them.

## Format handling

| Format | Storage |
| --- | --- |
| EPUB 2 / 3 | Native OPF Dublin Core fields, creator roles, series metadata/refinements, and cover manifest/resources. Other archive entries are streamed unchanged, except for intentionally replaced artwork or re-keyed obfuscated fonts. |
| FB2 / imported FB2 ZIP | Native `title-info`, `publish-info`, annotation and cover binary. The description is edited separately; the book body, notes and unrelated binaries are streamed through an XML serializer. Input encodings including Windows-1251 and UTF-16 are written as UTF-8. Valid decimal and hexadecimal XML character references are supported, including characters outside the original encoding; unresolved named entities and invalid XML characters are rejected. |
| MOBI6 / AZW / PRC / AZW3 / combined MOBI + KF8 | Standard EXTH metadata, cover resources, full-name header and rebuilt PDB byte offsets. Both headers of combined files are updated. Compressed text, indexes and unrelated resource records retain their bytes and record numbers. |
| Plain PalmDOC (`TEXtREAd`) | Native short title only: up to 31 Latin-1 characters. Other fields and covers require conversion to EPUB or MOBI. The screen explains this format limit. |

MOBI has no standard series/translator fields. These are stored **inside the book**, as UTF-8 JSON in private EXTH record `0x46524701`; FrogReader reads them on import. Other readers may ignore them. This record never substitutes for the standard title/author/description/cover fields. EXTH record meanings and PDB conventions can also be inspected in [Calibre’s metadata implementation](https://github.com/kovidgoyal/calibre/blob/master/src/calibre/ebooks/metadata/mobi.py).

Legacy MOBI encodings are preserved because changing the text encoding would invalidate byte-based links and indexes. Characters the encoding cannot represent produce an explicit error rather than lossy replacement. The screen displays the actual legacy encoding.

EPUB ISBN edits preserve working embedded-font obfuscation by re-keying affected fonts when the package identity changes. Replacing a standalone SVG cover also updates its artwork while retaining the viewport. EPUB requires a language; a cleared language is stored as `und` (undetermined).

Copy-protected, digitally signed, malformed, multi-rendition EPUB, chained Palm database, or unsupported internal XML entity cases fail without replacing the stored book. The editor deliberately refuses a rewrite it cannot verify.

PDF files are never rewritten by this editor: their fields and cover are changed only in the library. See [pdf-support.md](pdf-support.md).

## Tests

`BookInfoAndMetadataTest` covers the editor and `Fb2MetadataEntityTest` the character references of FB2. Set `FROGREADER_METADATA_TEST_BOOK` to a local FB2 file to check a full rewrite against the original; the original is not changed.
