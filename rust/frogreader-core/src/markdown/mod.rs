//! Obsidian Flavored Markdown (OFM) parser and semantic HTML renderer
//! powered by `comrak 1.3.0`.

pub(crate) mod frontmatter;
pub(crate) mod ofm_ast;
pub(crate) mod prepass;
pub(crate) mod sanitize;

use comrak::{parse_document, Arena, Options};

pub(crate) const MAX_MERMAID_SOURCE_BYTES: usize = 128 * 1024;
pub(crate) const BUNDLE_IMAGE_PREFIX: &str = "frog-bundle-image:";

/// Builds the canonical `comrak 1.3.0` configuration for FrogReader Obsidian Markdown.
///
/// Explicitly enables GFM tables, strikethrough, tasklists (with relaxed symbol
/// matching for Obsidian custom states), autolinks, footnotes, YAML frontmatter,
/// dollar math, wikilinks (title after pipe), `==highlight==`, OFM block IDs,
/// escaped-char spans (so `\#` never triggers tag parsing), and `unsafe_ = true`
/// (paired with `sanitize::sanitize_html_fragment`).
///
/// Explicitly keeps OFF: `alerts`, `subscript`, `superscript`, `greentext`,
/// `spoiler`, `underline`, `insert`, `block_directive`, `description_lists`,
/// `math_latex`, `ofm_callouts` (Stage 2 hook).
pub(crate) fn comrak_options() -> Options<'static> {
    let mut options = Options::default();

    // Enabled Obsidian / GFM extensions.
    options.extension.table = true;
    options.extension.strikethrough = true;
    options.extension.tasklist = true;
    options.extension.autolink = true;
    options.extension.footnotes = true;
    options.extension.front_matter_delimiter = Some("---".to_owned());
    options.extension.math_dollars = true;
    options.extension.math_dollars_block = true;
    options.extension.wikilinks_title_after_pipe = true;
    options.extension.highlight = true;
    options.extension.ofm_block_ids = true;

    // Explicitly disabled extensions (matches Obsidian §21 negative probes).
    options.extension.alerts = false;
    options.extension.subscript = false;
    options.extension.superscript = false;
    options.extension.greentext = false;
    options.extension.spoiler = false;
    options.extension.underline = false;
    options.extension.insert = false;
    options.extension.block_directive = false;
    options.extension.description_lists = false;
    options.extension.math_latex = false;
    options.extension.ofm_callouts = false;
    options.extension.ofm_comments = false; // Handled by fence/math-aware `prepass`.
    options.extension.inline_footnotes = false; // Handled by balanced `prepass`.

    // Parser options.
    options.parse.relaxed_tasklist_matching = true;
    options.parse.escaped_char_spans = true;

    // Render options (sanitization runs in `sanitize.rs`).
    options.render.r#unsafe = true;

    options
}

/// Parses Obsidian Flavored Markdown and renders sanitized, semantic HTML for
/// FrogReader's `chapter_markup` + `html_mapper` pipeline.
pub(crate) fn render_markdown_html(markdown: &str) -> Result<String, String> {
    render_markdown(markdown, false)
}

pub(crate) fn render_markdown(markdown: &str, bundle_note: bool) -> Result<String, String> {
    let pre = prepass::run_prepass(markdown);
    let options = comrak_options();
    let arena = Arena::new();
    let root = parse_document(&arena, &pre.markdown, &options);
    ofm_ast::render_document(root, bundle_note)
}

/// Extracts the document title from YAML frontmatter `title:` first, falling back
/// to the first heading's plain text (after enforcing `MAX_MARKDOWN_DEPTH`).
pub(crate) fn extract_markdown_title(markdown: &str) -> Result<Option<String>, String> {
    let pre = prepass::run_prepass(markdown);
    let options = comrak_options();
    let arena = Arena::new();
    let root = parse_document(&arena, &pre.markdown, &options);
    ofm_ast::check_ast_depth(root)?;

    if let Some(fm_title) = frontmatter::extract_frontmatter_title(markdown) {
        return Ok(Some(fm_title));
    }
    Ok(ofm_ast::extract_first_heading_text(root))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::frb_model::{
        color_argb_to_compose_ulong, FrbBlockAlign, FrbBookTextDirection, FrbContentElement,
        FrbMarkdownBoxKind, FrbTextAnnotation, FOOTNOTE_TAG, LINK_TAG, MARKDOWN_ABBR_TAG,
        MARKDOWN_HIGHLIGHT_TAG, MARKDOWN_KBD_TAG, MARKDOWN_METER_TAG, MARKDOWN_TAG_PILL_TAG,
        MARKDOWN_TASK_TAG, MARKDOWN_UNRESOLVED_LINK_TAG,
    };
    use crate::text_book::{
        parse_markdown_book_content, parse_markdown_title_wire, MarkdownParseOutcome,
    };

    fn parse_book(md: &str) -> crate::frb_model::FrbBookContent {
        match parse_markdown_book_content(md.as_bytes()) {
            MarkdownParseOutcome::Ok(book) => *book,
            MarkdownParseOutcome::Fallback => panic!("unexpected Fallback"),
            MarkdownParseOutcome::Err(e) => panic!("unexpected Err: {e}"),
        }
    }

    #[test]
    fn mermaid_fences_preserve_source_and_leave_other_markdown_literal() {
        let source = "flowchart TD\n  A[\"Так &amp; < 3\"] --> B\n";
        let long_fence = "x".repeat(MAX_MERMAID_SOURCE_BYTES);
        let markdown = format!(
            "# Diagrams\n\n- Nested under a list\n\n  ```Mermaid\n  {}  ```\n\n<div data-frog-mermaid=\"graph LR\">Literal HTML</div>\n\n```mermaid\n{long_fence}\n```\n",
            source.replace('\n', "\n  ").trim_end_matches("  "),
        );
        let book = parse_book(&markdown);
        let chapter = &book.chapters[0];
        let diagrams: Vec<_> = chapter
            .elements
            .iter()
            .filter_map(|element| match element {
                FrbContentElement::Image(image) => Some(image),
                _ => None,
            })
            .collect();
        assert_eq!(diagrams.len(), 1);
        assert_eq!(diagrams[0].mermaid_source.as_deref(), Some(source));
        assert!(diagrams[0].path.starts_with("mermaid://"));
        assert!(chapter.elements.iter().any(|element| matches!(element,
            FrbContentElement::Paragraph { text, .. } if text.text == "Literal HTML"
        )));
        assert!(chapter.publisher_boxes.iter().any(|span| matches!(span.box_meta.as_ref(),
            Some(meta) if meta.kind == FrbMarkdownBoxKind::CodeBlock && meta.code_language.as_deref() == Some("mermaid")
        )));
    }

    fn all_string_annotations<'a>(
        book: &'a crate::frb_model::FrbBookContent,
        tag: &str,
    ) -> Vec<(&'a str, String)> {
        let mut results = Vec::new();
        for ch in &book.chapters {
            for el in &ch.elements {
                let annotated = match el {
                    FrbContentElement::Paragraph { text, .. } => text,
                    FrbContentElement::Heading { styled_text, .. } => styled_text,
                    _ => continue,
                };
                for r in &annotated.ranges {
                    if r.tag == tag {
                        if let FrbTextAnnotation::String(ref val) = r.annotation {
                            let snippet: String = annotated
                                .text
                                .encode_utf16()
                                .skip(r.start as usize)
                                .take((r.end - r.start) as usize)
                                .collect::<Vec<u16>>()
                                .pipe_utf16_lossy();
                            results.push((val.as_str(), snippet));
                        }
                    }
                }
            }
        }
        results
    }

    trait Utf16Pipe {
        fn pipe_utf16_lossy(self) -> String;
    }

    impl Utf16Pipe for Vec<u16> {
        fn pipe_utf16_lossy(self) -> String {
            String::from_utf16_lossy(&self)
        }
    }

    #[test]
    fn frontmatter_title_precedence_and_properties_box_types() {
        let md = concat!(
            "---\n",
            "title: Frog Reader — Obsidian Markdown parity test\n",
            "aliases:\n",
            "  - Frog Markdown Test\n",
            "  - Renderer QA\n",
            "tags:\n",
            "  - frog-parity\n",
            "  - qa/markdown\n",
            "status: testing\n",
            "rating: 4.5\n",
            "completed: false\n",
            "created: 2026-12-04\n",
            "updated: 2026-12-04T14:21:00\n",
            "related: \"[[Companion Note]]\"\n",
            "cssclasses:\n",
            "  - frog-parity-test\n",
            "empty:\n",
            "---\n\n",
            "# Body Heading\n\nBody text.\n",
        );

        // Frontmatter title wins over H1.
        assert_eq!(
            extract_markdown_title(md).unwrap().as_deref(),
            Some("Frog Reader — Obsidian Markdown parity test")
        );
        let wire = parse_markdown_title_wire(md.as_bytes()).unwrap();
        assert_eq!(
            std::str::from_utf8(&wire[9..]).unwrap(),
            "Frog Reader — Obsidian Markdown parity test"
        );

        let book = parse_book(md);
        assert_eq!(
            book.chapters[0].title.as_deref(),
            Some("Frog Reader — Obsidian Markdown parity test")
        );

        let prop_box = book.chapters[0]
            .publisher_boxes
            .iter()
            .find(|b| {
                b.box_meta
                    .as_ref()
                    .is_some_and(|m| m.kind == FrbMarkdownBoxKind::Properties)
            })
            .expect("expected Properties box span");
        assert!(prop_box.start_element < prop_box.end_element_exclusive);
        let meta = prop_box.box_meta.as_ref().unwrap();
        assert!(meta.collapsible);
        assert!(!meta.default_folded);

        let by_key = |k: &str| {
            meta.properties
                .iter()
                .find(|p| p.key == k)
                .unwrap_or_else(|| panic!("missing property {k}"))
        };
        assert_eq!(
            by_key("title").value,
            "Frog Reader — Obsidian Markdown parity test"
        );
        assert_eq!(by_key("title").value_type, "text");
        assert_eq!(by_key("aliases").value, "Frog Markdown Test, Renderer QA");
        assert_eq!(by_key("aliases").value_type, "list");
        assert_eq!(by_key("tags").value, "frog-parity, qa/markdown");
        assert_eq!(by_key("tags").value_type, "tags");
        assert_eq!(by_key("status").value, "testing");
        assert_eq!(by_key("rating").value, "4.5");
        assert_eq!(by_key("rating").value_type, "number");
        assert_eq!(by_key("completed").value, "false");
        assert_eq!(by_key("completed").value_type, "boolean");
        assert_eq!(by_key("created").value, "2026-12-04");
        assert_eq!(by_key("created").value_type, "date");
        assert_eq!(by_key("updated").value, "2026-12-04T14:21:00");
        assert_eq!(by_key("updated").value_type, "date");
        assert_eq!(by_key("related").value, "Companion Note");
        assert_eq!(by_key("related").value_type, "link");
        assert_eq!(by_key("cssclasses").value, "frog-parity-test");
        assert_eq!(by_key("cssclasses").value_type, "list");
        assert_eq!(by_key("empty").value, "");
    }

    #[test]
    fn highlights_colored_and_nested_strip_emoji_and_map_to_hl_tag() {
        let md = concat!(
            "==Выделено.== ==**Жирное выделение**== **==Выделение внутри жирного==** ~~==Зачёркнутое выделение==~~.\n\n",
            "==🔴Красный== · ==🟠Оранжевый== · ==🟡Жёлтый== · ==🟢Зелёный== · ==🔵Синий== · ==🟣Фиолетовый==. Обычный ==цвет темы==.\n\n",
            "==[highlighted link](https://example.com)== and ==$x^2$==.\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(
            html.contains("<mark data-frog-hl=\"default\">Выделено.</mark>"),
            "html:\n{html}"
        );
        assert!(
            html.contains(
                "<mark data-frog-hl=\"default\"><strong>Жирное выделение</strong></mark>"
            ),
            "html:\n{html}"
        );
        assert!(
            html.contains(
                "<strong><mark data-frog-hl=\"default\">Выделение внутри жирного</mark></strong>"
            ),
            "html:\n{html}"
        );
        assert!(
            html.contains("<del><mark data-frog-hl=\"default\">Зачёркнутое выделение</mark></del>"),
            "html:\n{html}"
        );
        assert!(
            html.contains("<mark data-frog-hl=\"red\">Красный</mark>"),
            "html:\n{html}"
        );
        assert!(html.contains("<mark data-frog-hl=\"orange\">Оранжевый</mark>"));
        assert!(html.contains("<mark data-frog-hl=\"yellow\">Жёлтый</mark>"));
        assert!(html.contains("<mark data-frog-hl=\"green\">Зелёный</mark>"));
        assert!(html.contains("<mark data-frog-hl=\"blue\">Синий</mark>"));
        assert!(html.contains("<mark data-frog-hl=\"purple\">Фиолетовый</mark>"));
        // Colored circle emojis must be stripped!
        assert!(!html.contains('🔴'));
        assert!(!html.contains('🟠'));
        assert!(!html.contains('🟡'));
        assert!(!html.contains('🟢'));
        assert!(!html.contains('🔵'));
        assert!(!html.contains('🟣'));
        assert!(
            html.contains("<mark data-frog-hl=\"default\"><a rel=\"nofollow\" href=\"https://example.com\">highlighted link</a></mark>"),
            "html:\n{html}"
        );

        let book = parse_book(md);
        let hls = all_string_annotations(&book, MARKDOWN_HIGHLIGHT_TAG);
        assert!(
            hls.iter().any(|(c, t)| *c == "red" && t == "Красный"),
            "hls: {hls:?}"
        );
        assert!(hls.iter().any(|(c, t)| *c == "purple" && t == "Фиолетовый"));
        assert!(hls.iter().any(|(c, t)| *c == "default" && t == "цвет темы"));
    }

    #[test]
    fn comments_never_leak_and_code_math_preserved() {
        let md = concat!(
            "Видимый текст A. %%HIDDEN INLINE OBSIDIAN COMMENT%% Видимый текст B.\n\n",
            "%%\n",
            "HIDDEN MULTILINE OBSIDIAN COMMENT\n\n",
            "# HIDDEN HEADING\n",
            "- HIDDEN LIST\n",
            "%%\n\n",
            "<!-- HIDDEN HTML COMMENT -->\n\n",
            "Code stays intact: `%%keep_inline_code%%` and `$%%keep_math%%$`.\n\n",
            "```text\n",
            "%%keep_fenced_code%%\n",
            "^[not_a_footnote]\n",
            "H~2~O\n",
            "```\n\n",
            "$$\n",
            "x %%keep_block_math%%\n",
            "$$\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(!html.contains("HIDDEN"), "HIDDEN leaked into HTML:\n{html}");
        assert!(html.contains("Видимый текст A."));
        assert!(html.contains("Видимый текст B."));
        assert!(html.contains("<code>%%keep_inline_code%%</code>"));
        assert!(html.contains("%%keep_fenced_code%%"));
        assert!(html.contains("^[not_a_footnote]"));
        assert!(html.contains("x %%keep_block_math%%"));

        let book = parse_book(md);
        for el in &book.chapters[0].elements {
            if let FrbContentElement::Paragraph { text, .. } = el {
                assert!(
                    !text.text.contains("HIDDEN"),
                    "HIDDEN leaked: {}",
                    text.text
                );
            }
        }
    }

    #[test]
    fn custom_task_markers_unordered_and_ordered_emit_task_annotations() {
        let md = concat!(
            "- [ ] Не выполнено\n",
            "- [x] Выполнено\n",
            "- [X] Заглавный X\n",
            "- [-] Минус\n",
            "- [?] Вопрос\n",
            "- [/] Slash\n",
            "- [!] Восклицание\n\n",
            "1. [ ] Нумерованная задача\n",
            "2. [x] Нумерованная выполненная\n",
        );

        let html = render_markdown_html(md).unwrap();
        for marker in [" ", "x", "X", "-", "?", "/", "!"] {
            let needle = format!("<span data-frog-task=\"{marker}\"></span>");
            assert!(html.contains(&needle), "missing {needle} in:\n{html}");
        }
        assert!(!html.contains("[-]"));
        assert!(!html.contains("[?]"));

        let book = parse_book(md);
        let tasks = all_string_annotations(&book, MARKDOWN_TASK_TAG);
        let symbols: Vec<&str> = tasks.iter().map(|(s, _)| *s).collect();
        assert_eq!(symbols, vec![" ", "x", "X", "-", "?", "/", "!", " ", "x"]);

        // Ordered task items keep their numeric prefix ("1. ", "2. ").
        let ordered_first = book.chapters[0]
            .elements
            .iter()
            .find_map(|el| match el {
                FrbContentElement::Paragraph { text, .. }
                    if text.text.contains("Нумерованная задача") =>
                {
                    Some(text.text.as_str())
                }
                _ => None,
            })
            .unwrap();
        assert!(
            ordered_first.starts_with("1. "),
            "ordered_first={ordered_first:?}"
        );
    }

    #[test]
    fn footnotes_regular_multiline_rich_and_inline_populate_book_notes() {
        let md = concat!(
            "Обычная сноска[^1], именованная[^frog-note], повтор[^1], многострочная[^multi]. ",
            "Inline.^[Эта сноска с **жирным** и [ссылкой](https://obsidian.md).] ",
            "Богатая[^rich].\n\n",
            "[^1]: Первая сноска.\n",
            "[^frog-note]: Именованная сноска.\n",
            "[^multi]: Первая строка.\n",
            "  Продолжение.\n\n",
            "    Второй абзац сноски.\n",
            "[^rich]: **Жирный**, *курсив*, `code`.\n",
        );

        let pre = prepass::run_prepass(md);
        assert_eq!(pre.inline_footnote_count, 1);

        let book = parse_book(md);
        let fn_refs = all_string_annotations(&book, FOOTNOTE_TAG);
        assert!(
            fn_refs.len() >= 6,
            "expected >=6 footnote refs, got {fn_refs:?}"
        );
        for (target, _) in &fn_refs {
            assert!(
                book.notes.contains_key(*target),
                "note target {target} missing from book.notes: {:?}",
                book.notes.keys().collect::<Vec<_>>()
            );
        }
        assert!(book.notes.contains_key("#fn-1"));
        assert!(book.notes.contains_key("#fn-frog-note"));
        assert!(book.notes.contains_key("#fn-multi"));
        assert!(book.notes.contains_key("#fn-__inline_1"));
        assert!(book.notes.contains_key("#fn-rich"));
    }

    #[test]
    fn block_ids_heading_slugs_local_transclusion_and_cycle_guard() {
        let md = concat!(
            "[[#Target anchor|Jump within this file]] · [Markdown anchor](#target-anchor) · [[#^local-block|Local block link]].\n\n",
            "### Target anchor\n\n",
            "Это целевой абзац с **жирным текстом**. ^local-block\n\n",
            "- Отдельный пункт с ID ^list-item-id\n",
            "- Второй пункт\n\n",
            "> Целая цитата с ID.\n\n",
            "^quote-block\n\n",
            "![[#^local-block]]\n\n",
            "![[#^cycle-self]] ^cycle-self\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(html.contains("<h3 id=\"target-anchor\">Target anchor</h3>"));
        assert!(
            html.contains(
                "<p id=\"^local-block\">Это целевой абзац с <strong>жирным текстом</strong>.</p>"
            ),
            "html:\n{html}"
        );
        assert!(!html.contains(">^local-block<"));
        assert!(!html.contains(" ^local-block"));
        assert!(
            html.contains("<blockquote id=\"^quote-block\">"),
            "html:\n{html}"
        );
        assert!(!html.contains("<p>^quote-block</p>"));
        // Local transclusion rendered cloned content inside transclusion blockquote.
        assert!(
            html.contains("<blockquote data-frog-transclusion=\"1\">\n<p>Это целевой абзац с <strong>жирным текстом</strong>.</p>\n</blockquote>"),
            "html:\n{html}"
        );

        let book = parse_book(md);
        // Both GitHub-style slug AND Obsidian-style heading anchor registered!
        assert!(book.link_targets.contains_key("#target-anchor"));
        assert!(book.link_targets.contains_key("#Target anchor"));
        // Both #^block-id and ^block-id registered!
        assert!(book.link_targets.contains_key("#^local-block"));
        assert!(book.link_targets.contains_key("^local-block"));
        assert!(book.link_targets.contains_key("#^list-item-id"));
        assert!(book.link_targets.contains_key("#^quote-block"));

        let links = all_string_annotations(&book, LINK_TAG);
        assert!(links
            .iter()
            .any(|(k, t)| *k == "#target-anchor" && t == "Jump within this file"));
        assert!(links
            .iter()
            .any(|(k, t)| *k == "#target-anchor" && t == "Markdown anchor"));
        assert!(links
            .iter()
            .any(|(k, t)| *k == "#^local-block" && t == "Local block link"));
    }

    #[test]
    fn tags_unicode_nested_rejects_numeric_and_escaped() {
        let md = concat!(
            "#frog-parity #qa/markdown #qa/markdown/advanced #тест #українська #snake_case #kebab-case #2026test #1984 (числовой) #TAG #tag.\n\n",
            "Escaped \\#не тег and code `#not-a-tag` and link [x](https://example.com#not-a-tag).\n\n",
            "## #not-heading-tag\n",
        );

        let book = parse_book(md);
        let tags: Vec<&str> = all_string_annotations(&book, MARKDOWN_TAG_PILL_TAG)
            .into_iter()
            .map(|(v, _)| v)
            .collect();
        for expected in [
            "frog-parity",
            "qa/markdown",
            "qa/markdown/advanced",
            "тест",
            "українська",
            "snake_case",
            "kebab-case",
            "2026test",
            "TAG",
            "tag",
        ] {
            assert!(
                tags.contains(&expected),
                "missing tag {expected} in {tags:?}"
            );
        }
        assert!(
            !tags.contains(&"1984"),
            "pure-numeric #1984 must be rejected"
        );
        assert!(!tags.contains(&"не"), "escaped \\#не must be rejected");
        assert!(
            !tags.contains(&"not-a-tag"),
            "code/url tags must be rejected"
        );
        assert!(
            !tags.contains(&"not-heading-tag"),
            "heading tags must be rejected"
        );
    }

    #[test]
    fn tables_wikilink_escaped_pipes_images_and_embeds() {
        let md = concat!(
            "| Web | Wiki | Img |\n",
            "| :--- | :---: | ---: |\n",
            "| [Web](https://obsidian.md) | [[Companion Note\\|Alias]] | ![[assets/test.png\\|80]] |\n",
            "| ![SVG\\|140](assets/test.svg) | ![Dual\\|180x90](assets/Тест%20image.png) | [[Missing Note\\|Unresolved]] |\n\n",
            "![[Companion Note]]\n\n",
            "![[assets/sample.pdf#page=2]]\n\n",
            "![[assets/tone.mp3]]\n\n",
            "![[assets/clip.mp4]]\n\n",
            "![[assets/sample.canvas]]\n\n",
            "![[assets/sample.base]]\n\n",
            "```query\n",
            "tag:#frog-parity\n",
            "```\n\n",
            "```base\n",
            "views:\n",
            "  - name: QA notes\n",
            "```\n\n",
            "<iframe src=\"https://example.com\" width=\"100%\" height=\"180\" title=\"Example domain\"></iframe>\n\n",
            "![](https://www.youtube.com/watch?v=NnTvZWp5Q7o)\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(
            html.contains("<a data-frog-unresolved-link=\"Companion Note\">Alias</a>"),
            "html:\n{html}"
        );
        assert!(
            html.contains("<img src=\"assets/test.png\" alt=\"test\" width=\"80\" />"),
            "html:\n{html}"
        );
        assert!(
            html.contains("<img src=\"assets/test.svg\" alt=\"SVG\" width=\"140\" />"),
            "html:\n{html}"
        );
        assert!(
            html.contains(
                "<img src=\"assets/Тест image.png\" alt=\"Dual\" width=\"180\" height=\"90\" />"
            ),
            "html:\n{html}"
        );
        assert!(html.contains("<a data-frog-unresolved-link=\"Missing Note\">Unresolved</a>"));

        let book = parse_book(md);
        let embed_kinds: Vec<(&str, &str)> = book.chapters[0]
            .publisher_boxes
            .iter()
            .filter_map(|b| {
                let m = b.box_meta.as_ref()?;
                (m.kind == FrbMarkdownBoxKind::EmbedCard).then(|| {
                    (
                        m.embed_kind.as_deref().unwrap_or(""),
                        m.embed_target.as_deref().unwrap_or(""),
                    )
                })
            })
            .collect();
        assert!(
            embed_kinds.contains(&("note", "Companion Note")),
            "embeds: {embed_kinds:?}"
        );
        assert!(embed_kinds.contains(&("pdf", "assets/sample.pdf#page=2")));
        assert!(embed_kinds.contains(&("audio", "assets/tone.mp3")));
        assert!(embed_kinds.contains(&("video", "assets/clip.mp4")));
        assert!(embed_kinds.contains(&("canvas", "assets/sample.canvas")));
        assert!(embed_kinds.contains(&("base", "assets/sample.base")));
        assert!(embed_kinds.contains(&("query", "tag:#frog-parity")));
        assert!(embed_kinds.contains(&("base", "QA notes")));
        assert!(embed_kinds.contains(&("web", "https://example.com")));
        assert!(embed_kinds.contains(&("web", "https://www.youtube.com/watch?v=NnTvZWp5Q7o")));

        // Verify unresolved links inside table cells mapped cleanly too.
        let FrbContentElement::Table(ref tbl) = book.chapters[0].elements[0] else {
            panic!("expected Table element");
        };
        let wiki_cell = &tbl.rows[1].cells[1].text;
        assert_eq!(wiki_cell.text, "Alias");
        assert!(wiki_cell
            .ranges
            .iter()
            .any(|r| r.tag == MARKDOWN_UNRESOLVED_LINK_TAG));
    }

    #[test]
    fn html_inline_styles_kbd_abbr_progress_meter_dl_and_sanitization() {
        let md = concat!(
            "<span style=\"color:#e74c3c\">Красный</span> · ",
            "<span style=\"background-color:#f1c40f;color:#222222\">Фон</span> · ",
            "<span style=\"font-size:1.5em\">Большой</span> · ",
            "<span style=\"letter-spacing:0.2em\">SPACED</span> · ",
            "<kbd>Ctrl</kbd> · <abbr title=\"HyperText Markup Language\">HTML</abbr> · ",
            "<progress value=\"65\" max=\"100\">65%</progress> · ",
            "<meter value=\"0.7\">70%</meter>.\n\n",
            "<div style=\"text-align:center\">Centered</div>\n\n",
            "<div style=\"border:2px solid #3498db;border-radius:10px;padding:12px;background-color:#3498db20\"><strong>Card</strong></div>\n\n",
            "<dl><dt>Term</dt><dd>Definition one.</dd></dl>\n\n",
            "<div dir=\"rtl\">العربية 123</div>\n\n",
            "<script>evil()</script><style>body{display:none}</style>",
            "<span onclick=\"evil()\" style=\"color:#2980b9\">SafeSpan</span> ",
            "<a href=\"javascript:alert(1)\">BadLink</a>\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(!html.contains("evil()"));
        assert!(!html.contains("<script"));
        assert!(!html.contains("<style"));
        assert!(!html.contains("onclick"));
        assert!(!html.contains("javascript:"));

        let book = parse_book(md);

        // Inline CSS color resolved via ChapterCss!
        let first_p = match &book.chapters[0].elements[0] {
            FrbContentElement::Paragraph { text, .. } => text,
            other => panic!("expected Paragraph, got {other:?}"),
        };
        let red_compose = color_argb_to_compose_ulong(0xFFE7_4C3Cu32 as i32);
        assert!(
            first_p.ranges.iter().any(|r| matches!(
                r.annotation,
                FrbTextAnnotation::Span(ref s) if s.color == red_compose
            )),
            "expected inline style color:#e74c3c to resolve; ranges: {:?}",
            first_p.ranges
        );

        // <kbd>, <abbr>, <progress>, <meter> semantic annotations!
        let kbds = all_string_annotations(&book, MARKDOWN_KBD_TAG);
        assert!(kbds.iter().any(|(_, t)| t == "Ctrl"), "kbds: {kbds:?}");
        let abbrs = all_string_annotations(&book, MARKDOWN_ABBR_TAG);
        assert!(
            abbrs
                .iter()
                .any(|(item, t)| *item == "HyperText Markup Language" && t == "HTML"),
            "abbrs: {abbrs:?}"
        );
        let meters = all_string_annotations(&book, MARKDOWN_METER_TAG);
        assert!(
            meters.iter().any(|(item, t)| *item == "0.65" && t == "65%"),
            "meters: {meters:?}"
        );
        assert!(
            meters.iter().any(|(item, t)| *item == "0.7" && t == "70%"),
            "meters: {meters:?}"
        );

        // Centered div resolved via ChapterCss!
        assert!(book.chapters[0].elements.iter().any(|el| matches!(
            el,
            FrbContentElement::Paragraph { text, block: Some(b), .. }
                if text.text == "Centered" && b.align == Some(FrbBlockAlign::Center)
        )));

        // HTML card div produced a publisher box with border & background!
        assert!(
            book.chapters[0]
                .publisher_boxes
                .iter()
                .any(|b| b.style.border_top.is_some() && b.style.background_color_argb.is_some()),
            "expected styled card publisher box, got: {:?}",
            book.chapters[0].publisher_boxes
        );

        // <dl> / <dt> bold / <dd> indented!
        assert!(book.chapters[0].elements.iter().any(|el| matches!(
            el,
            FrbContentElement::Paragraph { text, block: Some(b), .. }
                if text.text == "Term" && b.bold == Some(true)
        )));
        assert!(book.chapters[0].elements.iter().any(|el| matches!(
            el,
            FrbContentElement::Paragraph { text, block: Some(b), .. }
                if text.text == "Definition one."
                    && (b.indent_start_em > 0.0 || b.indent_left_em > 0.0)
        )));

        // <div dir="rtl"> resolved!
        assert!(book.chapters[0].elements.iter().any(|el| matches!(
            el,
            FrbContentElement::Paragraph { text, block: Some(b), .. }
                if text.text.contains("العربية") && b.direction == Some(FrbBookTextDirection::Rtl)
        )));
    }

    #[test]
    fn negative_probes_section_21_stay_literal_and_end_of_test_survives() {
        let md = concat!(
            "Subscript H~2~O; superscript x^2^; insert ++inserted++; emoji shortcode :frog:; abbreviation HTML.\n\n",
            "::: note\n",
            "Generic fenced container.\n",
            ":::\n\n",
            "Text with a Pandoc citation [@example2026].\n\n",
            "Math alternate delimiters: \\(x^2\\), \\[x^2\\].\n\n",
            "Literal text after probes: **THIS MUST STILL RENDER**.\n\n",
            "**END OF TEST — if this is visible, earlier syntax did not swallow the rest of the document.**\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(html.contains("H~2~O"), "H~2~O was mangled:\n{html}");
        assert!(
            !html.contains("<del>2</del>"),
            "H~2~O turned into strikethrough:\n{html}"
        );
        assert!(
            !html.contains("<sub>2</sub>"),
            "H~2~O turned into subscript:\n{html}"
        );
        assert!(html.contains("x^2^"), "x^2^ was mangled:\n{html}");
        assert!(
            !html.contains("<sup>2</sup>"),
            "x^2^ turned into superscript:\n{html}"
        );
        assert!(
            html.contains("++inserted++"),
            "++inserted++ was mangled:\n{html}"
        );
        assert!(
            !html.contains("<ins>"),
            "++inserted++ turned into ins:\n{html}"
        );
        assert!(html.contains(":frog:"), ":frog: was mangled:\n{html}");
        assert!(html.contains("::: note"), "::: note was mangled:\n{html}");
        assert!(
            html.contains("[@example2026]"),
            "citation was mangled:\n{html}"
        );
        assert!(html.contains("<strong>THIS MUST STILL RENDER</strong>"));
        assert!(html.contains("<strong>END OF TEST"));
    }

    #[test]
    fn full_obsidian_parity_spec_parses_and_encodes_frb_cleanly_if_present() {
        let spec_path = std::path::Path::new(concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../app/src/test/resources/markdown/Obsidian-Parity-Test.md"
        ));
        let Ok(bytes) = std::fs::read(spec_path) else {
            return;
        };
        let MarkdownParseOutcome::Ok(book) = parse_markdown_book_content(&bytes) else {
            panic!("Obsidian-Parity-Test.md failed to parse into FrbBookContent");
        };
        assert_eq!(
            book.chapters[0].title.as_deref(),
            Some("Frog Reader — Obsidian Markdown parity test")
        );
        // Must NOT leak any HIDDEN comment text!
        for el in &book.chapters[0].elements {
            if let FrbContentElement::Paragraph { text, .. } = el {
                assert!(
                    !text.text.contains("HIDDEN INLINE")
                        && !text.text.contains("HIDDEN MULTILINE")
                        && !text.text.contains("HIDDEN HTML"),
                    "HIDDEN comment leaked into paragraph: {}",
                    text.text
                );
            }
        }
        // END OF TEST must survive at the end!
        assert!(
            book.chapters[0].elements.iter().any(|el| matches!(
                el,
                FrbContentElement::Paragraph { text, .. } if text.text.contains("END OF TEST")
            )),
            "END OF TEST missing from parsed book!"
        );
        // Must encode cleanly to FRB rev 9 wire bytes!
        let encoded = crate::frb_model::encode_book_content(&book);
        assert!(!encoded.is_empty());
    }

    #[test]
    fn false_positives_flex_colspan_rowspan_inline_prefixed_embeds_and_stress_combos() {
        let md = concat!(
            "foo_bar_baz, snake_case, a*b*c, 2 * 3 = 6, $20 и $30.\n\n",
            "WAV: ![[assets/tone.wav]]\n\n",
            "<div style=\"display:flex;gap:12px\"><div style=\"flex:1;border:1px solid;padding:8px\">Left column</div><div style=\"flex:1;border:1px solid;padding:8px\">Right column</div></div>\n\n",
            "<table><thead><tr><th colspan=\"2\">Merged header</th></tr></thead><tbody><tr><td rowspan=\"2\">Rowspan</td><td>A</td></tr><tr><td>B</td></tr></tbody></table>\n\n",
            "**[bold link](https://example.com)**, [*italic link*](https://example.com), ==[highlighted link](https://example.com)==, ~~[struck link](https://example.com)~~, **`bold code`**, **<u>bold underline</u>**, ==$x^2$==.\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(html.contains("foo_bar_baz, snake_case"));
        assert!(!html.contains("<em>bar</em>"));
        assert!(html.contains("$20 и $30."));

        let book = parse_book(md);
        // Inline-prefixed audio embed produces an EmbedCard without raw `![[` leak.
        assert!(book.chapters[0]
            .publisher_boxes
            .iter()
            .any(|b| b
                .box_meta
                .as_ref()
                .is_some_and(|m| m.kind == FrbMarkdownBoxKind::EmbedCard
                    && m.embed_kind.as_deref() == Some("audio")
                    && m.embed_target.as_deref() == Some("assets/tone.wav"))));

        // Flex columns preserved.
        let all_text: String = book.chapters[0]
            .elements
            .iter()
            .filter_map(|el| match el {
                FrbContentElement::Paragraph { text, .. } => Some(text.text.as_str()),
                FrbContentElement::Table(t) => Some(
                    t.rows
                        .first()
                        .and_then(|r| r.cells.first())
                        .map_or("", |c| c.text.text.as_str()),
                ),
                _ => None,
            })
            .collect::<Vec<_>>()
            .join(" ");
        assert!(all_text.contains("Left column") || book.chapters[0].elements.iter().any(|el| matches!(el, FrbContentElement::Table(t) if t.rows.iter().any(|r| r.cells.iter().any(|c| c.text.text.contains("Left column"))))));
        assert!(all_text.contains("Right column") || book.chapters[0].elements.iter().any(|el| matches!(el, FrbContentElement::Table(t) if t.rows.iter().any(|r| r.cells.iter().any(|c| c.text.text.contains("Right column"))))));

        // HTML table colspan=2 and rowspan=2 preserved.
        let html_table = book.chapters[0]
            .elements
            .iter()
            .find_map(|el| match el {
                FrbContentElement::Table(t)
                    if t.rows
                        .first()
                        .and_then(|r| r.cells.first())
                        .is_some_and(|c| c.text.text == "Merged header") =>
                {
                    Some(t)
                }
                _ => None,
            })
            .expect("expected HTML merged-header table");
        assert_eq!(html_table.rows[0].cells[0].col_span, 2);
        assert_eq!(html_table.rows[1].cells[0].row_span, 2);
    }
}
