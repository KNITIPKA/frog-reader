# Reader fonts

Fonts are part of the app; reading and choosing a font never download anything.

## Literata

- Author: TypeTogether / The Literata Project Authors.
- Release: [3.103](https://github.com/googlefonts/literata/releases/tag/3.103), published 2023-05-19.
- Archive: [3.103.zip](https://github.com/googlefonts/literata/releases/download/3.103/3.103.zip).
- Complete upstream variable TTF files, copied without modification:
  - `fonts/variable/Literata[opsz,wght].ttf` → `app/src/main/res/font/literata.ttf`.
  - `fonts/variable/Literata-Italic[opsz,wght].ttf` → `app/src/main/res/font/literata_italic.ttf`.
- Internal font version: 3.103. Weights: 200–900. Optical size supports 7–72 (font default 12); the reader adapts it to the effective text size.
- License: SIL OFL 1.1, included verbatim in `app/src/main/assets/licenses/literata-OFL.txt`.

## IBM Plex Sans

- Author: IBM.
- Variable release: [@ibm/plex-sans-variable@0.2.0](https://github.com/IBM/plex/releases/tag/%40ibm%2Fplex-sans-variable%400.2.0), published 2025-06-25.
- Archive: [plex-sans-variable.zip](https://github.com/IBM/plex/releases/download/%40ibm/plex-sans-variable%400.2.0/plex-sans-variable.zip).
- Complete upstream TTF files, copied without modification (not Latin-only web subsets):
  - `fonts/complete/ttf/IBM Plex Sans Var-Roman.ttf` → `app/src/main/res/font/ibm_plex_sans.ttf`.
  - `fonts/complete/ttf/IBM Plex Sans Var-Italic.ttf` → `app/src/main/res/font/ibm_plex_sans_italic.ttf`.
- Internal font version: 3.000 (distinct from the package release number). Weights: 100–700. Width supports 85–100% (font default 100) and follows explicit publisher CSS or selected instance coordinates.
- License: SIL OFL 1.1, included verbatim in `app/src/main/assets/licenses/ibm-plex-OFL.txt`.

## Liberation

- Release: [Liberation 2.1.5](https://github.com/liberationfonts/liberation-fonts/releases/tag/2.1.5),
  archive [liberation-fonts-ttf-2.1.5.tar.gz](https://github.com/liberationfonts/liberation-fonts/files/7261482/liberation-fonts-ttf-2.1.5.tar.gz).
- Twelve TTF files copied without modification into `app/src/main/res/font/`: Serif, Sans and Mono,
  each in Regular, Italic, Bold and Bold Italic.
- They stand in for Times New Roman, Arial and Courier New, whose letter widths they share. They are
  also used for a font name in the font list when that font lacks the letters of its own name.
- License: SIL OFL 1.1, in `app/src/main/assets/licenses/liberation-OFL.txt`.

## Which font a book is set in

While publisher's formatting is on, the font of each piece of text is chosen in this order
(`css_font_families.rs` and its twin `CssFontFamilies.kt`, then `PublisherFonts.kt`):

1. The `font-family` list is read from the left, in stylesheets and in `style` attributes alike.
   The first font that exists wins: a file of the book, or a family the app has itself.
2. A file of the book counts only if it is really there. Of a `src` list the first file that exists
   is taken; `.eot` and `.svg` are passed over. TTF, OTF, TTC, WOFF and WOFF2 work. Fonts scrambled
   the IDPF or Adobe way are restored with any identifier of the book that fits.
3. Times New Roman, Arial and Courier New without a file are drawn with Liberation Serif, Sans and
   Mono: letters of the same widths, with Cyrillic, bold and italic.
4. When nothing in the list exists, a well-known name keeps its kind: Georgia is a serif, Verdana a
   sans-serif, Consolas a font for code. An unknown name leaves the font of the reader.
5. "Any serif" is Literata and "any sans-serif" is IBM Plex Sans, the same on every phone. Text in a
   script they do not have (Hebrew, Arabic, Chinese) uses the system font of that kind. Handwriting
   is the system one, and only for Latin letters.
6. A damaged file is left out, and the text stays in the font of the reader.

A font chosen over the book's replaces all of this except code and handwriting inside other text;
a font the book ships for code stays (`ReplacedBookFonts`). A letter that a font does not have is
drawn by the system. A `font-family` given through `var()` is taken by its first name only, and fonts
written into the stylesheet itself (`data:` addresses) are not read.

## Reader choices

Literata is the default. IBM Plex Sans is the **Sans** choice. The saved names are `LITERATA`, `SERIF`,
`SANS` and `CUSTOM` and must stay. Paragraphs, headings, tables and pagination get their font from
the same function, `fontFamilyFor`.

## Custom font library

The file picker accepts multiple TTF, OTF or TTC files in one operation. The
library shows family names first; tapping a family opens Auto followed by its
imported styles (Regular, Medium, Bold, Italic, and so on). Choosing Auto or a
style applies it to the reader. Adding files or opening a family keeps the base
selection; a newly imported matching face can extend its available formatting.
Family names and style labels are shown in their own font. Auto matches the styles of the whole
family to the book.

Family and style labels come from the OpenType naming table, preferring the
typographic family/subfamily (name IDs 16/17) over legacy names (1/2). Fonts
without usable names fall back to their filenames. The
chosen file continues to supply the reader's base face in manual mode. TTC files retain the
existing first-face behavior. Variable files expose their named instances from
the OpenType `fvar` table, including their exact weight, width, optical size and
other coordinates. A file without named instances offers standard hundred-weight
steps when its visible `wght` axis supports them, plus its default instance.
The selected coordinates are saved with the book, applied to previews and reader
text, and included in pagination cache identity and settings backups. Settings
without coordinates use the file's default instance.

Long-press a family to delete all its imported files, or a style to delete just
that file. Variable instances share one file; remove it through the family menu.
Deleting a manual base file returns the reader to Literata; Auto keeps the
remaining family files when possible and falls back when the family is empty. Files
inside a book use the same family navigation and remain available for adoption.
Font copies are validated and moved into place through a temporary file;
imports and family discovery run off the main thread.

## Auto, manual styles and numeric weights

Auto registers the genuine imported files at their actual weight and style.
Variable files retain their supported `fvar` ranges, separately from named
instances. Each supported integral `wght` value has a lightweight descriptor;
only the weights text actually requests load native typefaces. `ital` and `slnt`
axes provide genuine styles when supported, with coordinates clamped to their
ranges. Separate italic files are preferred over synthetic styling. Auto uses
the designer's default width and other non-style coordinates, while optical size adapts to text size when supported.

Manual selection fixes the normal reading face: Thin supplies physical weight
100 for a normal (logical 400) request. Explicit numeric formatting and bold
resolve the family's other real weights, while italic base text uses the closest
available genuine italic at the chosen base weight. Selected width and explicitly chosen nondefault optical size remain consistent
across those styles; a named instance at the default optical size can adapt automatically. If a style or weight is missing,
Compose selects the nearest available face within the same family using its CSS
matching rules; synthetic bold/italic remains the final style fallback.

CSS weights 1–1000 survive inheritance, inline overrides, normal resets,
headings, tables, generated content and drop caps. `bolder`/`lighter` follow the
CSS relative-weight table. Fractional weights round to Compose's integral scale.
Static and variable-range `@font-face` declarations preserve their numeric
weights through EPUB/KF8 extraction and publisher font loading. Publisher font
selection still follows `bookStyles`; semantic strong/emphasis remains available
with that setting off. Measurement and both reading modes use the same styles.

`customFontAuto` and `customFontFamilyPaths` are optional fields of the settings. Importing or
deleting a font updates the active family and drops cached pages.

Actual deferred file loading uses an `AndroidFont` loader with
`Typeface.Builder` inside `runCatching`. Missing or
malformed metadata is ignored; an unusable custom selection falls back to
Literata, and a deferred native-load failure safely permits platform fallback.
Family plans, previews and native typefaces have bounded caches. No font
resolution downloads data or preloads every variable instance.

## Automatic typography and publisher CSS

Typography works automatically without a reader settings entry or separate dialog.
Optical sizing follows the effective text size when the font supports it; normal
width is the reader default. Explicit publisher CSS and manually selected font
instance coordinates retain their meanings.

The old manual fields `fontOpticalSizing` and `fontStretchPercent` can still be read from old settings
and backups, but the reader ignores their values.

The engine resolves these inherited CSS properties through paragraphs, headings,
inline runs, tables, generated content, ruby and decorated initials:

- `font-variation-settings`: arbitrary four-character axis tags, with case retained,
  signed/fractional values, list replacement and explicit `normal` resets.
- `font-optical-sizing`: `auto` follows effective text size; `none` uses the font's
  default optical size. Explicit `opsz` coordinates take precedence over both.
- `font-stretch` and its `font-width` alias: percentage/keyword widths; `@font-face`
  width ranges survive extraction, selection and font cache signatures. Static
  imported Condensed/Expanded files also use their actual OS/2 width class.
- `font-kerning` and `font-variant-ligatures`: OpenType features, composed with caps,
  numeric variants and explicit `font-feature-settings`, which has final precedence.

All supported axes are read from the actual font's `fvar` ranges, clamped
individually and applied after high-level weight/style/width selection. Unsupported
axes are ignored independently. Font shorthand resets the inherited settings.
Publications can explicitly name Literata or IBM Plex Sans without embedding
another copy; their own embedded face with the same name still takes priority.

A shared reader plan resolves the final family after block and nested inline size
changes, including system font scaling. The same plan drives text measurement and
painting in paginated/scrolling modes, ruby, inline text boxes and native math
sizes. Source characters, links and selection offsets stay unchanged. Lazy native
loading and bounded family/typeface caches avoid preloading variable matrices.

## Fonts that come with a book

Every weight and style shipped with a book is available in the font list, as Auto and one by one.
Choosing either copies the whole family, so headings and emphasis keep their real Bold and Italic
after publisher's formatting is switched off. A saved copy of a book's font is shown in the book's
row, not twice, and the technical `Subset-` prefix is hidden in names.

Book fonts are often cut down to the letters used, each style to its own set. Therefore:

- All files of the same width, weight and style stay available. Where they overlap, the one declared
  later in the CSS wins.
- `unicode-range` is kept. What a file can draw is that range together with the letters it really has.
- A missing letter is taken from another suitable file of the same family, then from the system font
  of the same kind. Whole words are never replaced for one letter.
- Artificial bold and slant are added only when the family has no real one.
- Measuring and painting use the same plan, so the text, links, colors and positions stay the same.

After changing any of this raise `LAYOUT_ENGINE_VERSION`, or books keep pages cut for other letters.

## SHA-256

| Bundled file | SHA-256 |
| --- | --- |
| `literata.ttf` | `b41138c9373112f32abb589cc22e8674b06ed4048b0c513be922bdd26f274440` |
| `literata_italic.ttf` | `d483dfaeba9cbf4ce71d32a52ee65df82f7e35b15fff8d1011cdb242d1fcd465` |
| `ibm_plex_sans.ttf` | `3ed3ea3b1b3854afdf3306e9ab60773ec03cd7466bf0017131c166d943408713` |
| `ibm_plex_sans_italic.ttf` | `ad691c8be9352a5c024e3d158856b3a073841280347c25bfba2ce75cc349b7ad` |
