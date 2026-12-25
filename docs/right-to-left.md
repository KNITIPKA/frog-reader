# Right-to-left books and phones

Two independent cases: an Arabic or Hebrew **book** on any phone, and any book on an Arabic, Persian or Hebrew **phone**. The interface has English strings only, so on such a phone it is mirrored but stays in English.

## Books

- Page direction: `page-progression-direction` of the EPUB, otherwise the book's language (`ReaderProgression`).
- The declared language gives way to the text when they are plainly in different scripts: converters leave `en` in Arabic books. One rule for all formats, written twice: `LanguageTag.resolve` and `resolve_language` in `language.rs`. Change both, and raise `ChunkedContentCache.MODEL_VERSION`.
- `text-align: left` without a direction of its own means the normal side, so right-to-left text goes right (`ReaderMetrics.leftAlign`).
- A table stands at the side its text begins from. Markdown callouts and details are drawn mirrored when the book's language is right-to-left; the insets in `markdownFrameContentInsets` are shared by pagination and drawing.
- The page surface itself is always laid out left to right, whatever the phone's language is.

## Interface

- Text runs by its own letters (`Typography.sided()`), and stands at the side the layout begins from. A value across the row uses `farEdge`, not `TextAlign.End`. Long text of a book (a quote, a description) uses `TextAlign.Start` and stands at the side of its own language; a note stays beside its bar. A `TextStyle` made from scratch, as in text fields, ends with `.sided()`.
- One phrase made of several `Text`s goes in `OnePhrase`, otherwise its pieces swap places.
- Numbers are always 0-9 (`latinDigits`), like the English words around them.
- Sideways movement comes from `FrogMotion.rememberStep()`; pages mirror in `Modifier.onStage`. A new swipe or a drawing made with coordinates has to ask for `LocalLayoutDirection`.
- Arrows and chevrons have `android:autoMirrored`.

## Checking

Add `@Config(qualifiers = "ar-ldrtl-w411dp-h923dp-420dpi")` to a subclass of `ScreenGallery` and run it with `-Pscreens=all`.
