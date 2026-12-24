# FrogReader — Obsidian Flavored Markdown (OFM) Handoff: Stages 3, 4 & Deferred Stage 5

> **Краткая сводка (RU):**
> Этот документ — самодостаточный handoff для следующего AI-агента, продолжающего реализацию **Obsidian Flavored Markdown (OFM)** в FrogReader после успешного завершения **Stage 1** и **Stage 2** (оба вмержены в `main`, все Rust/JVM/NDK-тесты зелёные).
> - **Архитектура (Option C):** `comrak 1.3.0` в `rust/frogreader-core` + OFM-слой → существующий Rust `html5ever` + `css_engine` + `html_mapper` → бинарный кэш `.frb` (schema rev 9) → 100% нативный Jetpack Compose.
> - **Что уже готово:** 21 из 23 секций `Obsidian-Parity-Test.md` (или их core-части) уже работают — включая YAML Properties, коллапсируемые callouts/`<details>`, подсветку синтаксиса, горизонтально скроллируемые таблицы, инлайн-теги, задачи и `==highlight==`.
> - **Ваша следующая задача:**
>   1. **Stage 3 (§16):** Чистый Rust LaTeX → MathML (`pulldown-latex` или `latex2mathml`) + расширение `InlineMath` / `MathInline.kt` (матрицы, `aligned`, `cases`, `\underbrace`, `\boxed`, `\color`, `\tag{1}`).
>   2. **Stage 4 (§17):** Диаграммы Mermaid через offscreen headless `WebView` → SVG-кэш на диске (32 MB LRU) с `htmlLabels: false` + существующий Coil `CachedSvgDecoder` (`ContentElement.Image.mermaidSource` **уже проведён в FRB rev 9**!).
> - **Stage 5 отложен** (ZIP-бандлы, кросс-файловые трансклюзии, PDF/аудио/видео/Canvas/Bases) — **НЕ реализовывать**, если пользователь явно не попросит.
> - **Важно:** Не трогать и не коммитить 3 существующих untracked-файла (`docs/plans/user-feedback-roadmap.md`, `reading-log-preview.html`, `reading-log-preview.backup.html`) и Room DB.

---

## 1. Goal & Reference Spec

- **Goal:** Full Obsidian Flavored Markdown (OFM) parity in FrogReader, verified against the golden test fixture:
  - [`app/src/test/resources/markdown/Obsidian-Parity-Test.md`](../../app/src/test/resources/markdown/Obsidian-Parity-Test.md).
- **Chosen Architecture (Option C):**
  1. **Rust OFM Layer (`rust/frogreader-core/src/markdown/`):** `comrak 1.3.0` + `prepass.rs` + `frontmatter.rs` + `ofm_ast.rs` + `sanitize.rs` renders sanitized, semantic HTML.
  2. **Existing Rust HTML/CSS Engine (`chapter_markup` + `css_engine` + `html_mapper.rs`):** Maps semantic HTML + `data-frog-*` attributes into `FrbChapterContent` (`.frb` binary format, schema rev 9).
  3. **100% Native Jetpack Compose (`ui/reader/`):** Renders `BookContent` / `ContentElement` / `PublisherBoxSpan` / `InlineMath` with full pagination, selection, search, and theme support.

---

## 2. Project Rules & Build Environment (`AGENTS.md`)

Follow all rules in [`AGENTS.md`](../../AGENTS.md):

- **Android SDK:** `minSdk = 28` (Android 9.0+, required by AndroidX PDF), `compileSdk = 37`, `targetSdk = 36`. Guard newer platform calls with SDK/extension checks.
- **JDK on macOS:** Always set:
  ```bash
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  ```
- **Rust Toolchain:** Rust `1.90.0` (`rust-version = "1.90"` in `rust/Cargo.toml`). Release profile uses `panic = "unwind"`, `opt-level = "z"`, `lto = "thin"`, `codegen-units = 1` (with `opt-level = 3` for decompression/hashing crates).
- **R8 Keep Rule:** Any new `@Serializable` models MUST live in `com.example.frogreader.data.model` (`app/src/main/keepRules/rules.keep` covers that package only).
- **Theme & UI Color Consistency:**
  - Follow [`docs/light-theme.md`](../light-theme.md) for Light and [`docs/beige-theme.md`](../beige-theme.md) for **Beige** (`AppTheme.SEPIA`).
  - Keep palette literals in `ui/theme/Theme.kt`; consume Material color roles, `LocalFrogColors`, and `ReaderColors` Markdown tokens/helpers.
  - Any palette changes must pass `ThemePaletteTest` contrast checks and be inspected in native Compose previews.
- **Room Database:** Do **NOT** touch Room schema or `DatabaseManager` (`files/databases/frogreader.db`).
- **Untracked Files Policy:** **NEVER** commit, stage, or modify the 3 pre-existing untracked files in the repo root/`docs/`:
  - `docs/plans/user-feedback-roadmap.md`
  - `reading-log-preview.html`
  - `reading-log-preview.backup.html`
- **Release Signing:** Follow [`docs/signing-for-agents.md`](../signing-for-agents.md) if building release artifacts. Never read/print/leak keystore secrets.

---

## 3. Completed Work — Stages 1 & 2 (Landed on `main`, All Gates Green)

### 3.1 Landed Commits on `main` (Oldest → Newest)

| SHA | Summary |
|---|---|
| `eda1860` | `feat(markdown): stage 1.1 comrak dep, FRB rev 9 schema, and theme tokens` |
| `1f8fc4a` | `docs(licenses): add comrak 1.3.0 and 9 transitive Rust crate notices` |
| `c8e0115` | `feat(markdown): stage 1.2 inline styling, decorations, tap hooks, and box cards` |
| `f247d70` | `feat(markdown): stage 1 comrak OFM parser, prepass, sanitizer, and html_mapper semantic tags` |
| `d44918a` | `test(markdown): add Obsidian-Parity-Test.md golden test and update legacy MD test assertions for Stage 1 OFM` |
| `d4d5a83` | `feat(reader): stage 2 collapsible Markdown pagination, chrome accounting, and anchored fold toggle` |
| `25d0314` | `feat(markdown): stage 2 callouts, details, code blocks, and scrollable wide tables` |
| `b9effe7` | `feat(markdown): stage 2 callouts, details, code syntax highlighting, and wide tables` |
| `2155b3a` | `feat(markdown): stage 2 integration wiring, previews, and golden assertions` |

### 3.2 `Obsidian-Parity-Test.md` — Status of All 23 Sections

| Section | Title | Status | Notes |
|---|---|---|---|
| `§01` | Headings and typography `[CORE]` | **DONE** | H1–H6, `#id` slugs, `==highlight==`, bold/italic/strike |
| `§02` | Paragraphs, whitespace and escapes `[CORE]` | **DONE** | Soft/hard breaks, escapes, `\#` non-tag |
| `§03` | Horizontal rules `[CORE]` | **DONE** | `---`, `***`, `___` |
| `§04` | Lists `[CORE]` | **DONE** | Nested ordered/unordered, tight/loose |
| `§05` | Task lists `[CORE + APP]` | **DONE** | Relaxed Obsidian task states (`[x]`, `[/]`, `[-]`, `[>]`, `[?]`, `[!]`, etc.) |
| `§06` | Blockquotes `[CORE]` | **DONE** | Nested blockquotes |
| `§07` | Callouts: all types and aliases `[CORE]` | **DONE** | All types/aliases, `[!type]+` / `[!type]-` collapsible, nested callouts |
| `§08` | Tables `[CORE]` | **DONE** | Alignments, inline formatting, `allowHorizontalScroll` for wide tables |
| `§09` | Code `[CORE]` | **DONE** | Inline code, fenced code blocks, syntax highlighting (`code_highlight.rs`), copy raw text |
| `§10` | Links, anchors and tags `[CORE + APP]` | **DONE** | External, `#heading`, `^block-id`, `[[wikilinks]]`, `#tag` pills, unresolved link styling |
| `§11` | Footnotes and comments `[CORE]` | **DONE** | Standard + inline `^[...]` footnotes, `%%comments%%` stripped outside code/math |
| `§12` | HTML inline styling `[CORE + PROBE]` | **DONE** | `<mark>`, `<kbd>`, `<abbr>`, `<meter>`, `<sub>`, `<sup>`, sanitized inline HTML |
| `§13` | HTML block layout `[CORE + PROBE]` | **DONE** | `<details>`/`<summary>` collapsible cards, sanitized block HTML |
| `§14` | Images and dimensions `[CORE + APP]` | **DONE (core)** | Local/remote image sizing & alt; ZIP/Unicode local assets deferred to Stage 5 |
| `§15` | Transclusion and attachments `[APP]` | **PARTIAL / STAGE 5** | Local `![[#^block-id]]` done; cross-file/PDF/audio/video/canvas deferred to Stage 5 |
| `§16` | MathJax / LaTeX `[CORE]` | **STAGE 3** | Currently `<span/div data-math-style="...">` literal fallback (`ofm_ast.rs:809-826`) |
| `§17` | Mermaid diagrams `[CORE, subtypes]` | **STAGE 4** | Currently `try_render_mermaid_fence` returns `false` → code block fallback (`ofm_ast.rs:798`) |
| `§18` | Properties, embedded queries and Bases `[APP]` | **DONE (cards)** | YAML Properties card + `query`/`base` embed summary cards (`showMarkdownProperties`) |
| `§19` | Web embeds `[APP + PROBE]` | **DONE (cards)** | `<iframe>` / YouTube → safe `EMBED_CARD` summary |
| `§20` | Parser stress and mobile layout `[CORE + PROBE]` | **DONE** | Depth guard `MAX_MARKDOWN_DEPTH`, wide tables, mobile wrapping |
| `§21` | Other Markdown dialects: negative tests `[PROBE]` | **DONE** | `alerts`, `subscript`, `superscript`, `greentext`, `spoiler`, etc. kept OFF in `mod.rs:39-51` |
| `§22` | Optional community plugins `[PLUGIN]` | **N/A / DEFERRED** | Treated as literal/unsupported plugin fences |
| `§23` | QA checklist / sources | **DONE** | Reference checklist |

### 3.3 Verified Build & Test Baseline (at `HEAD` `2155b3a`)

- **Rust unit tests:** `257/257` passing (`cargo test` in `rust/`).
- **JVM unit tests:** `./gradlew test` passing (includes `ObsidianMarkdownParityTest`, `MarkdownFrbSchemaRoundTripTest`, `CollapsiblePaginationTest`, `MarkdownInlineUiTest`, `PaginationFastPathTest`, `ThemePaletteTest`, `RustFb2TxtTest`).
- **Native Android build:** `./gradlew :app:cargoNdkBuild :app:compileDebugKotlin` passing; Stage 1 debug APK verified.

---

## 4. Locked Cross-Stage Contracts Already in Code (DO NOT Break or Duplicate)

1. **Unified FRB Schema Rev 9:**
   - `ChunkedContentCache.MODEL_VERSION = 10` ([`ChunkedContentCache.kt:775`](../../app/src/main/java/com/example/frogreader/data/ChunkedContentCache.kt#L775))
   - `FrbModelCodec.SCHEMA_REVISION = 9` ([`FrbModelCodec.kt:32`](../../app/src/main/java/com/example/frogreader/data/FrbModelCodec.kt#L32))
   - `FRB_MODEL_SCHEMA_REVISION = 9` ([`frb_model.rs:19`](../../rust/frogreader-core/src/frb_model.rs#L19))
   - `FrbPublisherBoxSpan.box_meta` ([`frb_model.rs:1018`](../../rust/frogreader-core/src/frb_model.rs#L1018)) ↔ `PublisherBoxSpan.boxMeta: MarkdownBoxMeta?` ([`PublisherLayout.kt:159`](../../app/src/main/java/com/example/frogreader/data/model/PublisherLayout.kt#L159))
   - `FrbTableElement.allow_horizontal_scroll` ([`frb_model.rs:1164`](../../rust/frogreader-core/src/frb_model.rs#L1164)) ↔ `ContentElement.Table.allowHorizontalScroll` ([`BookContent.kt:312`](../../app/src/main/java/com/example/frogreader/data/model/BookContent.kt#L312))
   - `FrbImageElement.mermaid_source` ([`frb_model.rs:1106`](../../rust/frogreader-core/src/frb_model.rs#L1106)) ↔ `ContentElement.Image.mermaidSource` ([`BookContent.kt:289`](../../app/src/main/java/com/example/frogreader/data/model/BookContent.kt#L289)) — **already wired end-to-end in Rust, Kotlin, `FrbModelCodec`, and `book_search.rs` for Stage 4!**

2. **Shared Semantic Annotation Tags (`MarkdownAnnotationTags`):**
   - Defined in [`BookContent.kt:433-451`](../../app/src/main/java/com/example/frogreader/data/model/BookContent.kt#L433-L451) and mirrored in [`frb_model.rs:50`](../../rust/frogreader-core/src/frb_model.rs#L50):
     `frogreader:hl`, `frogreader:syntax`, `frogreader:tag`, `frogreader:task`, `frogreader:kbd`, `frogreader:abbr`, `frogreader:meter`, `frogreader:unresolvedLink`.
   - Math uses `INLINE_MATH_TAG = "frogreader:math"` ([`InlineMath.kt:10`](../../app/src/main/java/com/example/frogreader/data/model/InlineMath.kt#L10), [`mathml.rs:20`](../../rust/frogreader-core/src/mathml.rs#L20)).

3. **Reader Theme Tokens & Helpers:**
   - `ReaderColors` Markdown tokens and helpers (`markdownHighlights`, `markdownCallouts`, `markdownSyntax`, `markdownHighlight()`, `markdownCallout()`, `markdownSyntaxColor()`, etc.) in [`ReaderColors.kt:56-214`](../../app/src/main/java/com/example/frogreader/ui/reader/ReaderColors.kt#L56-L214), backed by `markdownReaderPaletteFor()` in `Theme.kt` and tested by `ThemePaletteTest` ([`ThemePaletteTest.kt:22`](../../app/src/test/java/com/example/frogreader/ui/theme/ThemePaletteTest.kt#L22)).

4. **Collapsible Pagination & Chrome Accounting:**
   - `LAYOUT_ENGINE_VERSION = 25` ([`Pagination.kt:73`](../../app/src/main/java/com/example/frogreader/ui/reader/Pagination.kt#L73)) — **bump to `26` in Stage 3** when `InlineMath` rendering changes layout!
   - `PaginationSpec` tracks `toggledCollapsibleIds` and `showMarkdownProperties` ([`Pagination.kt:89-91`](../../app/src/main/java/com/example/frogreader/ui/reader/Pagination.kt#L89-L91)).
   - `startElement` header convention for `PROPERTIES` / `CALLOUT` / `DETAILS`: `span.startElement` is the dedicated header slot and `(span.startElement + 1) until span.endElementExclusive` are the body elements ([`Pagination.kt:121-122`](../../app/src/main/java/com/example/frogreader/ui/reader/Pagination.kt#L121-L122)).
   - `ReaderViewModel.toggleMarkdownCollapsible(boxId: String, anchorItemIndex: Int)` ([`ReaderViewModel.kt:664`](../../app/src/main/java/com/example/frogreader/ui/reader/ReaderViewModel.kt#L664)).

5. **Prepared Stage 3 & Stage 4 Extension Hooks in Rust:**
   - [`ofm_ast.rs:798`](../../rust/frogreader-core/src/markdown/ofm_ast.rs#L798): `fn try_render_mermaid_fence(&mut self, _literal: &str) -> bool` (called from `render_code_block` at `ofm_ast.rs:842`).
   - [`ofm_ast.rs:809`](../../rust/frogreader-core/src/markdown/ofm_ast.rs#L809): `fn render_inline_math(&mut self, literal: &str, display: bool)` (called from `NodeValue::Math` at `ofm_ast.rs:1120`).
   - [`ofm_ast.rs:819`](../../rust/frogreader-core/src/markdown/ofm_ast.rs#L819): `fn render_block_math(&mut self, literal: &str, block_id: Option<&str>)` (called from `NodeValue::MathBlock` at `ofm_ast.rs:556`).
   - [`html_mapper.rs:3328`](../../rust/frogreader-core/src/html_mapper.rs#L3328) & [`html_mapper.rs:3535`](../../rust/frogreader-core/src/html_mapper.rs#L3535): `mermaid_source: None` placeholders on `FrbImageElement`.

---

## 5. Next Task — Stage 3: Native Pure-Rust LaTeX → MathML & Extended `MathInline.kt` (§16)

### 5.1 Crate Selection & Licensing

- Add a pure-Rust LaTeX → MathML crate to `rust/frogreader-core/Cargo.toml`:
  - **`pulldown-latex`** (preferred if clean with Rust `1.90.0`, MIT/Apache-2.0) or **`latex2mathml`** (MIT, zero/minimal deps).
  - Verify MSRV ≤ `1.90`, `default-features = false` where possible, and pin exact `=x.y.z` version in `rust/frogreader-core/Cargo.toml`.
  - Update `rust/Cargo.lock`, [`app/src/main/assets/licenses/rust-third-party-notices.txt`](../../app/src/main/assets/licenses/rust-third-party-notices.txt), and [`THIRD_PARTY_NOTICES.md`](../../THIRD_PARTY_NOTICES.md).

### 5.2 Exact File Plan

- **`[NEW]`** `rust/frogreader-core/src/latex_math.rs` — Pure-Rust LaTeX → Presentation MathML converter/wrapper + normalization for `\begin{aligned}`, `\begin{cases}`, `\begin{pmatrix}`, `\underbrace`, `\boxed`, `\color{...}{...}`, `\tag{1}`, `\text{...}`, `\mathrm{...}`, fallback handling on malformed LaTeX.
- **`[NEW]`** `app/src/test/java/com/example/frogreader/ui/reader/LatexMathParityTest.kt` — Unit tests for `InlineMathCodec` new node kinds/fields and `NativeMathTypesetter` layout geometry for §16 constructs.
- **`[MODIFY]`** `rust/frogreader-core/Cargo.toml`, `rust/Cargo.lock` — Add chosen LaTeX crate.
- **`[MODIFY]`** `rust/frogreader-core/src/lib.rs` — Declare `mod latex_math;`.
- **`[MODIFY]`** `rust/frogreader-core/src/markdown/ofm_ast.rs` — Implement `render_inline_math` (`ofm_ast.rs:809`) and `render_block_math` (`ofm_ast.rs:819`) to emit Presentation `<math>` (inline or `display="block"`) so the existing `html_mapper` + `mathml.rs` pipeline converts it to `frogreader:math` annotations.
- **`[MODIFY]`** `rust/frogreader-core/src/mathml.rs` — Extend `InlineMath` / `InlineMathNode` / `InlineMathStyle` / validator & JSON codec (`MAX_NODES`: `256` → `512`).
- **`[MODIFY]`** `app/src/main/java/com/example/frogreader/data/model/InlineMath.kt` — Mirror all `mathml.rs` schema extensions bit-for-bit (`MAX_NODES = 512`).
- **`[MODIFY]`** `app/src/main/java/com/example/frogreader/ui/reader/MathInline.kt` — Extend `NativeMathTypesetter` & `MathInlinePlacement` to measure and draw `table`/`tr`/`td` (+ `align`), `under`/`over`/`underover`, `enclose` (+ `notation`), root `display: Boolean`, `tag: String?`, `InlineMathStyle.color` (or `colorArgb`), and stretchy vertical delimiters (`pmatrix` parens, `cases` left brace).
- **`[MODIFY]`** `app/src/main/java/com/example/frogreader/ui/reader/Pagination.kt` — Bump `LAYOUT_ENGINE_VERSION` from `25` → `26` (`Pagination.kt:73`).
- **`[MODIFY]`** `app/src/test/java/com/example/frogreader/reader/PaginationFastPathTest.kt` — Update `assertEquals(26, LAYOUT_ENGINE_VERSION)` (`PaginationFastPathTest.kt:85`).
- **`[MODIFY]`** `app/src/test/java/com/example/frogreader/data/parser/ObsidianMarkdownParityTest.kt` — Add §16 assertions (inline math, block math, `frogreader:math` payloads, literal `\$5.00`, literal `` `$x^2$` ``).
- **`[MODIFY]`** `app/src/main/assets/licenses/rust-third-party-notices.txt` & `THIRD_PARTY_NOTICES.md`.

### 5.3 `InlineMath` Schema Extensions & §16 Parity Requirements

1. **Schema Extensions (keep `mathml.rs` and `InlineMath.kt` 1:1):**
   - `MAX_NODES`: `256` → `512` (`mathml.rs:23`, `InlineMath.kt:49`).
   - New `InlineMath` root fields:
     - `display: Boolean = false` (block/display math centering / display-style sizing)
     - `tag: String? = null` (right-aligned equation number such as `(1)` from `\tag{1}`)
   - New `InlineMathNode` fields & `kind` values:
     - `align: String? = null` (e.g., `"left"`, `"center"`, `"right"` for `td` / `mtable`)
     - `notation: String? = null` (e.g., `"box"` for `menclose` / `\boxed{...}`)
     - New `kind` arities:
       - `"table"`: `children.isNotEmpty()` (all `"tr"`)
       - `"tr"`: `children.isNotEmpty()` (all `"td"`)
       - `"td"`: `children` (0 or more; empty cell allowed for alignment placeholders)
       - `"under"`, `"over"`: `children.size == 2` (base, script)
       - `"underover"`: `children.size == 3` (base, under, over)
       - `"enclose"`: `children.isNotEmpty()` (e.g., `\boxed{42}`)
   - `InlineMathStyle`: `colorArgb: Int? = null` is already present (`InlineMath.kt:40`, `mathml.rs:96`); ensure `\color{blue}{...}` maps cleanly to `colorArgb` (or `color` if named/hex mapping is added). Note: keep backward-compatible JSON keys (`encodeDefaults = false`).
2. **All §16 Formulas (`Obsidian-Parity-Test.md:584-625`) Must Render Cleanly:**
   - Inline: `$E=mc^2$`, `\frac{a}{b}`, `\sqrt{x^2+1}`, `\alpha+\beta\to\gamma`, `\text{frog}`, `\mathrm{d}x`.
   - Display integral & sum: `\int_0^1 x^2\,dx=\frac{1}{3}`, `\sum_{k=1}^{n} k = \frac{n(n+1)}{2}`.
   - Environments: `\begin{pmatrix} ... \end{pmatrix}`, `\begin{aligned} ... \end{aligned}`, `\begin{cases} ... \end{cases}` (with stretchy delimiters!).
   - Decorations & tags: `\underbrace{a+a+\dots+a}_{n\text{ terms}}=na`, `\boxed{42}`, `\color{blue}{x^2}`, `a^2+b^2=c^2\tag{1}`.
   - Negative / literal invariants: escaped `\$5.00` and `\$10.00` stay literal text; inline code `` `$x^2$` `` stays literal code, never parsed as math.

### 5.4 Stage 3 Verification & Pitfalls

- **Pitfalls:**
  - `InlineMathCodec` rejects any `fallback` containing `'\n'` (`InlineMath.kt:73`, `mathml.rs:147`) — ensure multi-line block math (`pmatrix`, `aligned`, `cases`) normalizes `fallback` to single-line spaces!
  - `completeMathInlineMarks` (`InlineMath.kt:133-139`) requires `text.text.substring(range.start, range.end) == math.fallback` — Rust `mathml.rs` and `AnnotatedString` text must match bit-for-bit.
  - Keep `FRB_MODEL_SCHEMA_REVISION = 9` unchanged (math travels inside `INLINE_MATH_TAG` string annotations, no FRB binary schema change needed).
- **Commands:**
  ```bash
  cargo test --manifest-path rust/Cargo.toml
  JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew test
  JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:cargoNdkBuild :app:compileDebugKotlin
  ```

---

## 6. Next Task — Stage 4: Mermaid Diagrams via Offscreen Headless WebView → Disk-Cached SVG (§17)

### 6.1 Exact File Plan

- **`[NEW]`** `app/src/main/assets/mermaid/mermaid.min.js` — Vendored Mermaid.js bundle (check license: MIT; record exact version).
- **`[NEW]`** `app/src/main/assets/mermaid/mermaid_render.html` — Minimal offline HTML harness that initializes Mermaid and exposes a JS bridge returning SVG string or error.
- **`[NEW]`** `app/src/main/java/com/example/frogreader/ui/reader/MermaidSvgRenderer.kt` — Offscreen headless `WebView` renderer + 32 MB LRU disk cache (`mermaid_svg/<sha256>_<themeBucket>.svg`) + timeout/error fallback.
- **`[NEW]`** `app/src/test/java/com/example/frogreader/ui/reader/MermaidSvgCacheTest.kt` — Unit tests for cache key hashing (`sha256` + `themeBucket`), 32 MB LRU eviction, and graceful fallback when `WebView` is unavailable (JVM unit test environment).
- **`[MODIFY]`** `rust/frogreader-core/src/markdown/ofm_ast.rs` — Implement `try_render_mermaid_fence(&mut self, literal: &str) -> bool` (`ofm_ast.rs:798`) to emit a dedicated marker element (e.g. `<div data-frog-mermaid="1">...</div>` or `<img data-frog-mermaid-src="..." />`) instead of falling back to `<pre><code class="language-mermaid">`.
- **`[MODIFY]`** `rust/frogreader-core/src/html_mapper.rs` — Map the Mermaid marker into `FrbContentElement::Image` with `path = "mermaid://<sha256>"` (or synthetic key) and `mermaid_source: Some(source)` (replacing `mermaid_source: None` at `html_mapper.rs:3328` / `3535` or in a dedicated Mermaid handler).
- **`[MODIFY]`** `app/src/main/java/com/example/frogreader/ui/reader/ReaderImages.kt` & `ReaderScreen.kt` — When `ContentElement.Image.mermaidSource != null`:
  - Render via `MermaidSvgRenderer` → cached `.svg` file → existing Coil `CachedSvgDecoder` + `SvgRasterDiskCache` (`FrogReaderApp.kt:132`).
  - Tap-to-zoom / pinch-zoom viewer support.
  - On timeout, JS syntax error, or headless/JVM environment: degrade cleanly to a styled code block card showing `mermaidSource`.
- **`[MODIFY]`** `app/src/main/java/com/example/frogreader/FrogReaderApp.kt` — Wire/manage `MermaidSvgRenderer` cache lifecycle if needed (`cacheDir/mermaid_svg`).
- **`[MODIFY]`** `app/src/test/java/com/example/frogreader/data/parser/ObsidianMarkdownParityTest.kt` — Add §17 assertions verifying `ContentElement.Image` with non-null `mermaidSource` for §17 Mermaid blocks.
- **`[MODIFY]`** `THIRD_PARTY_NOTICES.md` & `app/src/main/assets/licenses/` — Add Mermaid.js MIT notice.

### 6.2 Locked Architecture & Critical WebView Configuration

- **FRB Contract Already Done:** `ContentElement.Image.mermaidSource` (`BookContent.kt:289`) and `FrbImageElement.mermaid_source` (`frb_model.rs:1106`) are **already in FRB rev 9** — do **NOT** bump `FRB_MODEL_SCHEMA_REVISION` or `MODEL_VERSION`.
- **ZERO `AndroidManifest.xml` Permission Changes:** Do **NOT** add `INTERNET` or any new permissions.
- **Hardened Offline `WebView` Settings:**
  - `settings.javaScriptEnabled = true` (required for `mermaid.min.js`)
  - `settings.blockNetworkLoads = true`
  - `settings.allowFileAccess = false`
  - `settings.allowContentAccess = false`
  - `settings.domStorageEnabled = false`
  - Serve `mermaid_render.html` / `mermaid.min.js` via `WebViewAssetLoader` (or `loadDataWithBaseURL` with `https://appassets.androidplatform.net/...` + `WebViewAssetLoader.AssetsPathHandler`) so no `file://` access is needed.
- **Mermaid Initialization Config (CRITICAL):**
  ```js
  mermaid.initialize({
    startOnLoad: false,
    securityLevel: 'strict',
    htmlLabels: false,
    flowchart: { htmlLabels: false },
    theme: themeBucket // mapped from ReaderColors / AppTheme
  });
  ```
  > [!IMPORTANT]
  > **`htmlLabels: false` and `flowchart: { htmlLabels: false }` are MANDATORY.** Without them, Mermaid emits `<foreignObject>` HTML inside `<svg>`, which AndroidSVG / `coil-svg` (`CachedSvgDecoder`) drops, leaving blank boxes with no text!
- **Disk Cache & Reuse:**
  - Cache directory: `File(context.cacheDir, "mermaid_svg")`, key `<sha256>_<themeBucket>.svg`, max size **32 MB** LRU.
  - Reuse existing Coil `CachedSvgDecoder.Factory(cacheDirProvider = { File(cacheDir, "svg_raster_cache") })` (`FrogReaderApp.kt:132`).

### 6.3 §17 Subtypes & Fallback

- Test against all §17 core subtypes (`Obsidian-Parity-Test.md:626-835`): `flowchart`, `graph LR`, `sequenceDiagram`, `classDiagram`, `stateDiagram-v2`, `erDiagram`, `gantt`, `pie`, `timeline`, `gitGraph`, `journey`, `mindmap`, plus `[PROBE]` subtypes (`quadrantChart`, `xychart-beta`, `sankey-beta`, `requirementDiagram`, `block-beta`, `kanban`, `architecture-beta`).
- Any unsupported `[PROBE]` subtype or render timeout must gracefully fall back to displaying the raw Mermaid source in a styled code card (never crash or hang pagination).

---

## 7. Deferred Scope — Stage 5 (DO NOT Implement Unless Explicitly Requested)

Leave all of the following **out of scope** for Stages 3 and 4:
- Markdown **ZIP bundle import** (`assets/`, companion notes, Zip Slip path traversal protection).
- **Cross-file transclusions** (`![[Companion Note#Heading]]`).
- Local non-URL image formats & Unicode relative paths inside Markdown bundles.
- **PDF page preview** via `pdfium` (`![[assets/sample.pdf]]`).
- **Audio** (`WAV`/`MP3`/`OGG`) and **Video** (`MP4`) attachment cards / players.
- Interactive `.canvas` and `.base` views, and live remote web embed previews.

---

## 8. Verification Gate Commands & Critical Pitfalls Checklist

### 8.1 Verification Commands (Run After Every Stage)

```bash
# 1. Rust unit tests (from repo root)
cargo test --manifest-path rust/Cargo.toml

# 2. JVM unit tests (includes ObsidianMarkdownParityTest, ThemePaletteTest, PaginationFastPathTest)
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew test

# 3. Native NDK + Kotlin compile check
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:cargoNdkBuild :app:compileDebugKotlin

# 4. Verify git status only touches intended files (never stage the 3 pre-existing untracked files!)
git status --short
```

### 8.2 Critical Pitfalls Checklist

- [ ] **Never** touch or commit `docs/plans/user-feedback-roadmap.md`, `reading-log-preview.html`, `reading-log-preview.backup.html`.
- [ ] **Never** add `INTERNET` or other permissions to `AndroidManifest.xml`.
- [ ] **Never** leave `htmlLabels: true` in Mermaid config — always set `htmlLabels: false` and `flowchart: { htmlLabels: false }` so AndroidSVG renders labels.
- [ ] **Always** keep `rust/frogreader-core/src/mathml.rs` and `app/src/main/java/com/example/frogreader/data/model/InlineMath.kt` 1:1 in sync (`MAX_NODES`, field names, JSON keys, single-line `fallback` matching `AnnotatedString` substring).
- [ ] **Always** bump `LAYOUT_ENGINE_VERSION` (`Pagination.kt:73`) when layout/typesetting output changes (`25` → `26` in Stage 3), and update `PaginationFastPathTest.kt:85`.
- [ ] **Always** keep new `@Serializable` models in `com.example.frogreader.data.model` (R8 keep rule).
- [ ] **Always** update `rust-third-party-notices.txt`, `THIRD_PARTY_NOTICES.md`, and `app/src/main/assets/licenses/` when adding Rust crates or JS assets.
- [ ] **Always** check `rust/Cargo.toml` MSRV (`1.90`) and `opt-level = "z"` compatibility for any new Rust dependency.
