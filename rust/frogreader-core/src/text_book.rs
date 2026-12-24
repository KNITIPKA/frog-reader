//! Native TXT/MD text decoding, control/empty validation, line normalization,
//! TXT paragraph splitting, and Markdown heading slug generation (M4.1).

use encoding_rs::WINDOWS_1251;
use std::collections::{HashMap, HashSet};
use std::io;
use std::path::Path;

pub(crate) const MAX_TEXT_BYTES: usize = 64 * 1024 * 1024;
pub(crate) const MAX_MARKDOWN_DEPTH: usize = 128;
const MAX_HEADING_COUNT: usize = 100_000;
const MAX_WIRE_BYTES: usize = 128 * 1024 * 1024;
const FRB_MODEL_DICTIONARY_LIMIT: usize = 4096;
const FRB_MODEL_SHORT_STRING_BYTES: usize = 128;
const PARAGRAPH_TYPE_NAME: &str = "com.example.frogreader.data.model.ContentElement.Paragraph";

pub(crate) const TEXT_MAGIC: u32 = 0x3154_5854; // TXT1
pub(crate) const SLUG_MAGIC: u32 = 0x3147_4C53; // SLG1
const STATUS_OK: u8 = 0;
const STATUS_ERR: u8 = 1;
const STATUS_FALLBACK: u8 = 2;

pub(crate) const MD_FRB_STATUS_OK: i32 = 0;
pub(crate) const MD_FRB_STATUS_ERR: i32 = 1;
pub(crate) const MD_FRB_STATUS_FALLBACK: i32 = 2;

const ERR_UTF32: &str = "UTF-32 text is not supported. Save the file as UTF-8.";
const ERR_BINARY: &str = "The file contains binary data, not readable text.";
const ERR_EMPTY: &str = "The text document is empty.";
const ERR_MD_NO_CONTENT: &str = "The Markdown document has no readable content.";

/// Decodes raw document bytes with strict BOM/UTF-8/UTF-16 validation and
/// un-BOMed Windows-1251 fallback, rejecting UTF-32, binary control bytes,
/// and blank text, then normalizes `\r\n`, `\r`, and `\u{000c}` to `\n`.
pub(crate) fn decode_text(bytes: &[u8]) -> Result<String, String> {
    if bytes.len() > MAX_TEXT_BYTES {
        return Err(format!("Text document exceeds {MAX_TEXT_BYTES} bytes"));
    }

    let decoded =
        if bytes.starts_with(b"\xff\xfe\x00\x00") || bytes.starts_with(b"\x00\x00\xfe\xff") {
            return Err(ERR_UTF32.into());
        } else if let Some(rest) = bytes.strip_prefix(b"\xef\xbb\xbf") {
            std::str::from_utf8(rest)
                .map(str::to_owned)
                .map_err(|_| "Invalid UTF-8 text".to_owned())?
        } else if let Some(rest) = bytes.strip_prefix(b"\xff\xfe") {
            decode_utf16_strict(rest, true).ok_or_else(|| "Invalid UTF-16LE text".to_owned())?
        } else if let Some(rest) = bytes.strip_prefix(b"\xfe\xff") {
            decode_utf16_strict(rest, false).ok_or_else(|| "Invalid UTF-16BE text".to_owned())?
        } else if let Ok(utf8) = std::str::from_utf8(bytes) {
            utf8.to_owned()
        } else {
            let (cow, had_errors) = WINDOWS_1251.decode_without_bom_handling(bytes);
            if had_errors {
                return Err("Invalid windows-1251 text".into());
            }
            cow.into_owned()
        };

    if decoded.chars().any(is_binary_control) {
        return Err(ERR_BINARY.into());
    }
    if decoded.chars().all(char::is_whitespace) {
        return Err(ERR_EMPTY.into());
    }

    Ok(normalize_line_endings(decoded))
}

/// Decodes raw TXT bytes and splits non-blank line groups into paragraph strings.
pub(crate) fn split_txt_paragraphs(bytes: &[u8]) -> Result<Vec<String>, String> {
    let text = decode_text(bytes)?;
    let mut paragraphs = Vec::new();
    let mut current = String::new();

    for line in text.split('\n') {
        if line.chars().all(char::is_whitespace) {
            if !current.is_empty() {
                paragraphs.push(std::mem::take(&mut current));
            }
        } else {
            if !current.is_empty() {
                current.push('\n');
            }
            current.push_str(line);
        }
    }
    if !current.is_empty() {
        paragraphs.push(current);
    }
    Ok(paragraphs)
}

/// Computes unique Markdown heading anchor slugs matching `TextBookParser`.
pub(crate) fn heading_slugs(headings: &[String]) -> Vec<String> {
    let mut used = HashSet::with_capacity(headings.len());
    let mut result = Vec::with_capacity(headings.len());
    for heading in headings {
        let base = heading_slug(heading);
        let mut id = base.clone();
        let mut suffix = 0_usize;
        while !used.insert(id.clone()) {
            suffix += 1;
            id = format!("{base}-{suffix}");
        }
        result.push(id);
    }
    result
}

pub(crate) fn heading_slug(raw: &str) -> String {
    let lower = raw.to_lowercase();
    let mut filtered = String::with_capacity(lower.len());
    for ch in lower.chars() {
        if is_slug_kept(ch) {
            filtered.push(ch);
        }
    }
    let trimmed = filtered.trim();
    let mut slug = String::with_capacity(trimmed.len());
    for ch in trimmed.chars() {
        if is_java_regex_whitespace(ch) {
            slug.push('-');
        } else {
            slug.push(ch);
        }
    }
    slug
}

pub(crate) fn decode_text_wire(bytes: &[u8]) -> Option<Vec<u8>> {
    match decode_text(bytes) {
        Ok(text) => {
            if text.len() > MAX_WIRE_BYTES - 9 {
                return None;
            }
            let mut out = Vec::with_capacity(9 + text.len());
            out.extend_from_slice(&TEXT_MAGIC.to_le_bytes());
            out.push(STATUS_OK);
            write_string(&mut out, &text);
            Some(out)
        }
        Err(msg) => Some(encode_error_wire(&msg)),
    }
}

pub(crate) fn parse_txt_paragraphs_wire(bytes: &[u8]) -> Option<Vec<u8>> {
    match split_txt_paragraphs(bytes) {
        Ok(paragraphs) => {
            let total_payload = paragraphs
                .iter()
                .try_fold(0_usize, |acc, p| acc.checked_add(4)?.checked_add(p.len()))?;
            if 9 + total_payload > MAX_WIRE_BYTES {
                return None;
            }
            let mut out = Vec::with_capacity(9 + total_payload);
            out.extend_from_slice(&TEXT_MAGIC.to_le_bytes());
            out.push(STATUS_OK);
            out.extend_from_slice(&(paragraphs.len() as u32).to_le_bytes());
            for paragraph in &paragraphs {
                write_string(&mut out, paragraph);
            }
            Some(out)
        }
        Err(msg) => Some(encode_error_wire(&msg)),
    }
}

pub(crate) fn heading_slugs_wire(input: &[u8]) -> Option<Vec<u8>> {
    let headings = decode_string_list(input)?;
    let slugs = heading_slugs(&headings);
    let total_payload = slugs
        .iter()
        .try_fold(0_usize, |acc, s| acc.checked_add(4)?.checked_add(s.len()))?;
    if 8 + total_payload > MAX_WIRE_BYTES {
        return None;
    }
    let mut out = Vec::with_capacity(8 + total_payload);
    out.extend_from_slice(&SLUG_MAGIC.to_le_bytes());
    out.extend_from_slice(&(slugs.len() as u32).to_le_bytes());
    for slug in &slugs {
        write_string(&mut out, slug);
    }
    Some(out)
}

pub(crate) fn render_markdown_html_wire(bytes: &[u8]) -> Option<Vec<u8>> {
    if bytes.len() > MAX_TEXT_BYTES {
        return None;
    }
    let Ok(markdown) = std::str::from_utf8(bytes) else {
        return Some(encode_error_wire("Invalid UTF-8 text"));
    };
    match render_markdown_html(markdown) {
        Ok(html) => encode_ok_bytes(html.as_bytes()),
        Err(msg) => Some(encode_error_wire(&msg)),
    }
}

/// Decodes raw Markdown file bytes, validates structure/depth, and returns the
/// first heading's plain text (or an empty string when no non-blank first heading
/// exists) wrapped in the `TXT1` wire envelope.
pub(crate) fn parse_markdown_title_wire(raw_bytes: &[u8]) -> Option<Vec<u8>> {
    let text = match decode_text(raw_bytes) {
        Ok(text) => text,
        Err(msg) => return Some(encode_error_wire(&msg)),
    };
    match crate::markdown::extract_markdown_title(&text) {
        Ok(Some(title)) => encode_ok_bytes(title.as_bytes()),
        Ok(None) => encode_ok_bytes(&[]),
        Err(msg) => Some(encode_error_wire(&msg)),
    }
}

/// Decodes raw Markdown file bytes, renders HTML, parses into `chapter_markup`
/// (`html_only = true`), and returns the `MRK2` snapshot wrapped in the `TXT1`
/// wire envelope (or an empty 0-byte payload when rendered HTML is blank).
pub(crate) fn parse_markdown_markup_wire(raw_bytes: &[u8]) -> Option<Vec<u8>> {
    let text = match decode_text(raw_bytes) {
        Ok(text) => text,
        Err(msg) => return Some(encode_error_wire(&msg)),
    };
    let html = match render_markdown_html(&text) {
        Ok(html) => html,
        Err(msg) => return Some(encode_error_wire(&msg)),
    };
    if html.chars().all(char::is_whitespace) {
        return encode_ok_bytes(&[]);
    }
    let doc = crate::chapter_markup::parse(&html, true)?;
    let mrk2 = crate::chapter_markup_jni::chapter_bytes(&doc)?;
    encode_ok_bytes(&mrk2)
}

/// Outcome of native Rust Markdown -> `html_mapper` -> `FrbBookContent` parsing.
pub(crate) enum MarkdownParseOutcome {
    Ok(Box<crate::frb_model::FrbBookContent>),
    Fallback,
    Err(String),
}

struct MarkdownCallbacks {
    bundle_note: bool,
}

impl crate::chapter_markup::mapper::ResourceCallbacks for MarkdownCallbacks {
    fn resolve_image(&mut self, src: &str) -> Option<String> {
        (self.bundle_note && src.starts_with(crate::markdown::BUNDLE_IMAGE_PREFIX))
            .then(|| src.to_owned())
    }

    fn resolve_link(&mut self, href: &str) -> Option<String> {
        resolve_markdown_fragment_link(href)
    }
}

/// Matches `TextBookParser.kt`:
/// `if (href.startsWith('#')) runCatching { "#" + java.net.URI(href).fragment }.getOrDefault(href) else null`
fn resolve_markdown_fragment_link(href: &str) -> Option<String> {
    let raw_frag = href.strip_prefix('#')?;
    let bytes = raw_frag.as_bytes();
    let mut out = String::with_capacity(href.len());
    out.push('#');
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' {
            let mut pct_bytes = Vec::new();
            while i < bytes.len() && bytes[i] == b'%' {
                if i + 2 >= bytes.len() {
                    return Some(href.to_owned());
                }
                let Some(hi) = ascii_hex_nibble(bytes[i + 1]) else {
                    return Some(href.to_owned());
                };
                let Some(lo) = ascii_hex_nibble(bytes[i + 2]) else {
                    return Some(href.to_owned());
                };
                pct_bytes.push((hi << 4) | lo);
                i += 3;
            }
            out.push_str(&String::from_utf8_lossy(&pct_bytes));
        } else if bytes[i] < 0x80 {
            let b = bytes[i];
            if !is_java_uri_fragment_ascii(b) {
                return Some(href.to_owned());
            }
            out.push(b as char);
            i += 1;
        } else {
            let ch = raw_frag[i..].chars().next()?;
            if ch.is_control() || ch.is_whitespace() {
                return Some(href.to_owned());
            }
            out.push(ch);
            i += ch.len_utf8();
        }
    }
    Some(out)
}

#[inline]
fn ascii_hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

#[inline]
fn is_java_uri_fragment_ascii(b: u8) -> bool {
    b.is_ascii_alphanumeric()
        || matches!(
            b,
            b'-' | b'_'
                | b'.'
                | b'!'
                | b'~'
                | b'*'
                | b'\''
                | b'('
                | b')'
                | b';'
                | b'/'
                | b'?'
                | b':'
                | b'@'
                | b'&'
                | b'='
                | b'+'
                | b'$'
                | b','
        )
}

/// Decodes raw Markdown bytes, renders HTML, parses into `chapter_markup`, and
/// maps directly into `FrbBookContent` via `html_mapper` without Jsoup.
/// Returns `Fallback` when the native mapper cannot handle the rendered markup.
pub(crate) fn parse_markdown_book_content(raw_bytes: &[u8]) -> MarkdownParseOutcome {
    parse_markdown_book(raw_bytes, false)
}

fn parse_markdown_book(raw_bytes: &[u8], bundle_note: bool) -> MarkdownParseOutcome {
    let text = match decode_text(raw_bytes) {
        Ok(text) => text,
        Err(msg) => return MarkdownParseOutcome::Err(msg),
    };
    let html = match crate::markdown::render_markdown(&text, bundle_note) {
        Ok(html) => html,
        Err(msg) => return MarkdownParseOutcome::Err(msg),
    };
    if html
        .chars()
        .all(crate::chapter_markup::kotlin_is_whitespace)
    {
        return MarkdownParseOutcome::Err(ERR_MD_NO_CONTENT.to_owned());
    }
    let Some(doc) = crate::chapter_markup::parse(&html, true) else {
        return MarkdownParseOutcome::Fallback;
    };
    let Some(body_node) = doc.preindex.body_node else {
        return MarkdownParseOutcome::Err(ERR_MD_NO_CONTENT.to_owned());
    };
    static MARKDOWN_UA_STYLESHEETS: std::sync::OnceLock<
        std::sync::Arc<crate::css_engine::CompiledStylesheets>,
    > = std::sync::OnceLock::new();
    const MARKDOWN_UA_CSS: &str = "dt { font-weight: bold; } dd { margin-left: 1.5em; }";
    let compiled_css = MARKDOWN_UA_STYLESHEETS
        .get_or_init(|| {
            crate::css_engine::CompiledStylesheets::compile(
                &[crate::css_engine::SheetInput::new(MARKDOWN_UA_CSS, "")],
                None,
            )
        })
        .clone();
    let mut md_css = crate::css_engine::ChapterCss::standalone(compiled_css, &doc);
    let mut callbacks = MarkdownCallbacks { bundle_note };
    let options = crate::chapter_markup::mapper::MapOptions {
        markdown_mermaid: true,
        markdown_bundle_blocks: bundle_note,
        ..Default::default()
    };
    let mapped = match crate::chapter_markup::mapper::map_document(
        &doc,
        body_node,
        Some(&mut md_css),
        &mut callbacks,
        &options,
    ) {
        Ok(mapped) => mapped,
        Err(crate::chapter_markup::mapper::MapError::ComplexMarkup(_))
        | Err(crate::chapter_markup::mapper::MapError::Internal(_)) => {
            return MarkdownParseOutcome::Fallback;
        }
    };
    if mapped.elements.is_empty() {
        return MarkdownParseOutcome::Err(ERR_MD_NO_CONTENT.to_owned());
    }
    let title = crate::markdown::frontmatter::extract_frontmatter_title(&text).or_else(|| {
        mapped.elements.iter().find_map(|el| match el {
            crate::frb_model::FrbContentElement::Heading { styled_text, .. } => {
                Some(styled_text.text.clone())
            }
            _ => None,
        })
    });
    let mut navigation = Vec::new();
    for (index, element) in mapped.elements.iter().enumerate() {
        if let crate::frb_model::FrbContentElement::Heading {
            styled_text, level, ..
        } = element
        {
            navigation.push(crate::frb_model::FrbNavigationEntry {
                title: styled_text.text.clone(),
                depth: level - 1,
                target: crate::frb_model::FrbNavigationTarget::ReadingOrder {
                    chapter_index: 0,
                    element_index: index as i32,
                },
            });
        }
    }
    let elem_len = mapped.elements.len();
    let mut link_targets = std::collections::BTreeMap::new();
    for (id, index) in mapped.anchors {
        if index >= 0 && (index as usize) < elem_len {
            link_targets.insert(format!("#{id}"), (0, index));
            if id.starts_with('^') {
                link_targets.entry(id).or_insert((0, index));
            }
        }
    }
    // Bundle assembly consumes the exclusive ends before persisting its globals.
    for (id, (start, end)) in mapped.markdown_block_ranges {
        link_targets.insert(format!("#{id}"), (0, start));
        link_targets.insert(format!("frog-bundle-block-end:{id}"), (0, end));
        link_targets.insert(id, (0, start));
    }
    for (index, element) in mapped.elements.iter().enumerate() {
        if let crate::frb_model::FrbContentElement::Heading { styled_text, .. } = element {
            let heading_name = styled_text.text.trim();
            if !heading_name.is_empty() {
                link_targets
                    .entry(format!("#{heading_name}"))
                    .or_insert((0, index as i32));
                let lower = heading_name.to_lowercase();
                link_targets
                    .entry(format!("#{lower}"))
                    .or_insert((0, index as i32));
            }
        }
    }
    let mut notes = std::collections::BTreeMap::new();
    for (id, note_doc) in mapped.note_documents {
        notes.insert(format!("#{id}"), note_doc);
    }
    let language = detect_language_from_elements(&mapped.elements).map(str::to_owned);
    let chapter = crate::frb_model::FrbChapter {
        title,
        elements: mapped.elements,
        depth: 0,
        publisher_boxes: mapped.publisher_boxes,
    };
    MarkdownParseOutcome::Ok(Box::new(crate::frb_model::FrbBookContent {
        chapters: vec![chapter],
        notes,
        navigation,
        link_targets,
        language,
        ..crate::frb_model::FrbBookContent::default()
    }))
}

/// Parses Markdown directly into `FrbModelCodec`-encoded `BookContent` bytes
/// wrapped in the `TXT1` wire envelope (`STATUS_OK`, `STATUS_ERR`, or
/// `STATUS_FALLBACK` when complex markup requires Kotlin fallback).
pub(crate) fn parse_markdown_content_wire(raw_bytes: &[u8]) -> Option<Vec<u8>> {
    encode_markdown_book_wire(parse_markdown_book_content(raw_bytes))
}

pub(crate) fn parse_markdown_bundle_note_wire(raw_bytes: &[u8]) -> Option<Vec<u8>> {
    encode_markdown_book_wire(parse_markdown_book(raw_bytes, true))
}

fn encode_markdown_book_wire(outcome: MarkdownParseOutcome) -> Option<Vec<u8>> {
    match outcome {
        MarkdownParseOutcome::Ok(content) => {
            let payload = crate::frb_model::encode_book_content(&content);
            encode_ok_bytes(&payload)
        }
        MarkdownParseOutcome::Fallback => Some(encode_fallback_wire()),
        MarkdownParseOutcome::Err(msg) => Some(encode_error_wire(&msg)),
    }
}

/// Parses Markdown directly in Rust and writes a complete, CRC-checked `.frb` v2
/// container via `frb_model::write_book_frb` with zero JVM `BookContent` allocation.
/// Returns `MD_FRB_STATUS_OK` (0), `MD_FRB_STATUS_ERR` (1), or `MD_FRB_STATUS_FALLBACK` (2).
pub(crate) fn write_md_frb(source_bytes: &[u8], dest_path: &Path, source_metadata: &[u8]) -> i32 {
    if dest_path.as_os_str().is_empty() || dest_path.exists() {
        return MD_FRB_STATUS_ERR;
    }
    let content = match parse_markdown_book_content(source_bytes) {
        MarkdownParseOutcome::Ok(content) => content,
        MarkdownParseOutcome::Fallback => return MD_FRB_STATUS_FALLBACK,
        MarkdownParseOutcome::Err(_) => return MD_FRB_STATUS_ERR,
    };
    if let Some(parent) = dest_path.parent() {
        if !parent.as_os_str().is_empty() && std::fs::create_dir_all(parent).is_err() {
            return MD_FRB_STATUS_ERR;
        }
    }
    match crate::frb_model::write_book_frb(
        &content,
        dest_path,
        source_metadata,
        crate::frb::MAX_FILE_BYTES,
    ) {
        Ok(()) => MD_FRB_STATUS_OK,
        Err(_) => {
            let _ = std::fs::remove_file(dest_path);
            MD_FRB_STATUS_ERR
        }
    }
}

fn encode_fallback_wire() -> Vec<u8> {
    let mut out = Vec::with_capacity(5);
    out.extend_from_slice(&TEXT_MAGIC.to_le_bytes());
    out.push(STATUS_FALLBACK);
    out
}

fn detect_language_from_elements(
    elements: &[crate::frb_model::FrbContentElement],
) -> Option<&'static str> {
    let mut sample_u16_len = 0_usize;
    let mut letters = 0_usize;
    let mut cyrillic = 0_usize;
    let mut arabic = 0_usize;
    let mut hebrew = 0_usize;
    let mut ukrainian = 0_usize;

    for element in elements {
        let text = match element {
            crate::frb_model::FrbContentElement::Paragraph { text, .. } => text.text.as_str(),
            crate::frb_model::FrbContentElement::Heading { styled_text, .. } => {
                styled_text.text.as_str()
            }
            _ => continue,
        };
        for ch in text.chars() {
            sample_u16_len += ch.len_utf16();
            if (ch as u32) <= 0xFFFF && ch.is_alphabetic() {
                letters += 1;
                if ('\u{0400}'..='\u{04FF}').contains(&ch) {
                    cyrillic += 1;
                }
                if ('\u{0600}'..='\u{06FF}').contains(&ch)
                    || ('\u{0750}'..='\u{077F}').contains(&ch)
                    || ('\u{08A0}'..='\u{08FF}').contains(&ch)
                    || ('\u{FB50}'..='\u{FDFF}').contains(&ch)
                    || ('\u{FE70}'..='\u{FEFF}').contains(&ch)
                {
                    arabic += 1;
                }
                if ('\u{0590}'..='\u{05FF}').contains(&ch)
                    || ('\u{FB1D}'..='\u{FB4F}').contains(&ch)
                {
                    hebrew += 1;
                }
                if matches!(ch, 'і' | 'ї' | 'є' | 'ґ' | 'І' | 'Ї' | 'Є' | 'Ґ') {
                    ukrainian += 1;
                }
            }
        }
        sample_u16_len += 1;
        if sample_u16_len >= 2000 {
            break;
        }
    }

    if letters < 40 {
        return None;
    }
    let threshold = letters * 6;
    if arabic * 10 >= threshold && arabic >= hebrew && arabic >= cyrillic {
        Some("ar")
    } else if hebrew * 10 >= threshold && hebrew >= arabic && hebrew >= cyrillic {
        Some("he")
    } else if cyrillic * 10 >= threshold {
        Some(if ukrainian >= 3 { "uk" } else { "ru" })
    } else {
        None
    }
}

fn encode_ok_bytes(payload: &[u8]) -> Option<Vec<u8>> {
    if payload.len() > MAX_WIRE_BYTES - 9 {
        return None;
    }
    let mut out = Vec::with_capacity(9 + payload.len());
    out.extend_from_slice(&TEXT_MAGIC.to_le_bytes());
    out.push(STATUS_OK);
    out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    out.extend_from_slice(payload);
    Some(out)
}

/// Parses CommonMark + GFM tables + strikethrough in pure Rust and renders HTML
/// matching `TextBookParser`'s configuration (`MAX_MARKDOWN_DEPTH = 128`, HTML
/// escaping, URL scheme sanitization, image-to-alt rendering, and heading slugs).
pub(crate) fn render_markdown_html(markdown: &str) -> Result<String, String> {
    crate::markdown::render_markdown_html(markdown)
}

/// Decodes raw TXT bytes, splits paragraphs, and writes a complete, CRC-checked
/// `.frb` v2 (revision 5) container directly via `crate::frb::Writer` without
/// materializing `ContentElement.Paragraph` lists in JVM.
pub(crate) fn write_txt_frb(
    source_bytes: &[u8],
    dest_path: &Path,
    source_metadata: &[u8],
    language: Option<&str>,
) -> Result<(), String> {
    if dest_path.as_os_str().is_empty() {
        return Err("Destination path is empty".into());
    }
    if dest_path.exists() {
        return Err("Destination FRB path already exists".into());
    }
    let paragraphs = split_txt_paragraphs(source_bytes)?;
    let count = i32::try_from(paragraphs.len())
        .map_err(|_| "TXT paragraph count exceeds i32::MAX".to_owned())?;
    let detected_lang = if language.is_none() {
        detect_language_from_paragraphs(&paragraphs)
    } else {
        None
    };
    let effective_lang = language.filter(|s| !s.is_empty()).or(detected_lang);

    let block0 = encode_txt_book_index_frb(count, effective_lang);
    if block0.len() as u64 > crate::frb::MAX_INDEX_BYTES {
        return Err("TXT BookIndex block exceeds limit".into());
    }
    let block1 = encode_txt_book_globals_frb(effective_lang);
    let block2 = encode_txt_chapter_frb(&paragraphs)?;

    if let Some(parent) = dest_path.parent() {
        if !parent.as_os_str().is_empty() {
            std::fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }
    }

    let mut writer = crate::frb::Writer::begin(
        dest_path,
        source_metadata,
        &[count],
        crate::frb::MAX_FILE_BYTES,
    )
    .map_err(|e| e.to_string())?;

    let write_res = (|| -> io::Result<()> {
        for (idx, payload) in [&block0, &block1, &block2].into_iter().enumerate() {
            writer.write_block_bytes(idx, payload)?;
        }
        writer.finish()
    })();

    if let Err(err) = write_res {
        let _ = std::fs::remove_file(dest_path);
        return Err(err.to_string());
    }
    Ok(())
}

/// Matches `LanguageTag.detectFromChapters` for standalone TXT paragraphs.
pub(crate) fn detect_language_from_paragraphs(paragraphs: &[String]) -> Option<&'static str> {
    let mut sample_u16_len = 0_usize;
    let mut letters = 0_usize;
    let mut cyrillic = 0_usize;
    let mut arabic = 0_usize;
    let mut hebrew = 0_usize;
    let mut ukrainian = 0_usize;

    for paragraph in paragraphs {
        for ch in paragraph.chars() {
            sample_u16_len += ch.len_utf16();
            if (ch as u32) <= 0xFFFF && ch.is_alphabetic() {
                letters += 1;
                if ('\u{0400}'..='\u{04FF}').contains(&ch) {
                    cyrillic += 1;
                }
                if ('\u{0600}'..='\u{06FF}').contains(&ch)
                    || ('\u{0750}'..='\u{077F}').contains(&ch)
                    || ('\u{08A0}'..='\u{08FF}').contains(&ch)
                    || ('\u{FB50}'..='\u{FDFF}').contains(&ch)
                    || ('\u{FE70}'..='\u{FEFF}').contains(&ch)
                {
                    arabic += 1;
                }
                if ('\u{0590}'..='\u{05FF}').contains(&ch)
                    || ('\u{FB1D}'..='\u{FB4F}').contains(&ch)
                {
                    hebrew += 1;
                }
                if matches!(ch, 'і' | 'ї' | 'є' | 'ґ' | 'І' | 'Ї' | 'Є' | 'Ґ') {
                    ukrainian += 1;
                }
            }
        }
        sample_u16_len += 1; // space appended between paragraphs
        if sample_u16_len >= 2000 {
            break;
        }
    }

    if letters < 40 {
        return None;
    }
    let threshold = letters * 6;
    if arabic * 10 >= threshold && arabic >= hebrew && arabic >= cyrillic {
        Some("ar")
    } else if hebrew * 10 >= threshold && hebrew >= arabic && hebrew >= cyrillic {
        Some("he")
    } else if cyrillic * 10 >= threshold {
        Some(if ukrainian >= 3 { "uk" } else { "ru" })
    } else {
        None
    }
}

struct FrbBlockEncoder<'a> {
    out: Vec<u8>,
    strings: HashMap<&'a str, usize>,
}

impl<'a> FrbBlockEncoder<'a> {
    fn with_capacity(capacity: usize) -> Self {
        Self {
            out: Vec::with_capacity(capacity),
            strings: HashMap::new(),
        }
    }

    #[inline]
    fn write_unsigned(&mut self, mut bits: u64) {
        while (bits >> 7) != 0 {
            self.out.push(((bits as u8) & 0x7f) | 0x80);
            bits >>= 7;
        }
        self.out.push(bits as u8);
    }

    #[inline]
    fn write_i32(&mut self, value: i32) {
        let v = i64::from(value);
        let zigzag = ((v << 1) ^ (v >> 63)) as u64;
        self.write_unsigned(zigzag);
    }

    #[inline]
    fn write_string(&mut self, value: &'a str) {
        let bytes = value.as_bytes();
        if (1..=FRB_MODEL_SHORT_STRING_BYTES).contains(&bytes.len()) {
            if let Some(&existing) = self.strings.get(value) {
                self.write_unsigned(((existing as u64) << 1) | 1);
                return;
            }
        }
        self.write_unsigned((bytes.len() as u64) << 1);
        self.out.extend_from_slice(bytes);
        if (1..=FRB_MODEL_SHORT_STRING_BYTES).contains(&bytes.len())
            && self.strings.len() < FRB_MODEL_DICTIONARY_LIMIT
        {
            let next_idx = self.strings.len();
            self.strings.insert(value, next_idx);
        }
    }
}

fn encode_txt_book_index_frb(element_count: i32, language: Option<&str>) -> Vec<u8> {
    let mut enc = FrbBlockEncoder::with_capacity(64);
    // field 1: chapters: List<BookChapterIndex> (size = 1)
    enc.write_unsigned(1);
    enc.write_unsigned(1);
    // BookChapterIndex(title = null, depth = 0, elementCount = element_count, startElement = 0)
    enc.write_unsigned(1); // title
    enc.out.push(0); // null
    enc.write_unsigned(2); // depth
    enc.write_i32(0);
    enc.write_unsigned(3); // elementCount
    enc.write_i32(element_count);
    enc.write_unsigned(4); // startElement
    enc.write_i32(0);
    enc.out.push(0); // end BookChapterIndex
                     // field 2: navigation = emptyList()
    enc.write_unsigned(2);
    enc.write_unsigned(0);
    // field 3: linkTargets = emptyMap()
    enc.write_unsigned(3);
    enc.write_unsigned(0);
    // field 4: linkedDocumentTargets = emptyMap()
    enc.write_unsigned(4);
    enc.write_unsigned(0);
    // field 5: fonts = emptyList()
    enc.write_unsigned(5);
    enc.write_unsigned(0);
    // field 6: language: String?
    enc.write_unsigned(6);
    match language {
        Some(lang) => {
            enc.out.push(1);
            enc.write_string(lang);
        }
        None => enc.out.push(0),
    }
    // field 7: pageProgression = PageProgression.DEFAULT (ordinal 0)
    enc.write_unsigned(7);
    enc.write_unsigned(0);
    // field 8: totalElements = element_count
    enc.write_unsigned(8);
    enc.write_i32(element_count);
    // field 9: resourcePaths = emptyList()
    enc.write_unsigned(9);
    enc.write_unsigned(0);
    // field 10 (publisherStyle = null) & field 11 (epubSourceRanges = emptyList()) omitted
    enc.out.push(0); // end BookIndex
    enc.out
}

fn encode_txt_book_globals_frb(language: Option<&str>) -> Vec<u8> {
    let mut enc = FrbBlockEncoder::with_capacity(32);
    // field 1: chapters: List<Chapter> (emptyList())
    enc.write_unsigned(1);
    enc.write_unsigned(0);
    // field 5: language: String? = null (only encoded when Some)
    if let Some(lang) = language {
        enc.write_unsigned(5);
        enc.out.push(1);
        enc.write_string(lang);
    }
    enc.out.push(0); // end BookContent
    enc.out
}

fn encode_txt_chapter_frb(paragraphs: &[String]) -> Result<Vec<u8>, String> {
    let estimated = paragraphs.iter().map(|p| p.len() + 12).sum::<usize>() + 96;
    let mut enc = FrbBlockEncoder::with_capacity(estimated.min(16 * 1024 * 1024));
    // field 1: title: String? (null)
    enc.write_unsigned(1);
    enc.out.push(0);
    // field 2: elements: List<ContentElement>
    enc.write_unsigned(2);
    enc.write_unsigned(paragraphs.len() as u64);
    for paragraph in paragraphs {
        // Polymorphic ContentElement record
        enc.write_unsigned(1); // type name tag
        enc.write_string(PARAGRAPH_TYPE_NAME);
        enc.write_unsigned(2); // typed value tag (ContentElement.Paragraph)
        enc.write_unsigned(1); // Paragraph.text tag (ParsedText)
        enc.write_unsigned(1); // ParsedText.text tag
        enc.write_string(paragraph);
        enc.out.push(0); // end ParsedText
        enc.out.push(0); // end ContentElement.Paragraph
        enc.out.push(0); // end Polymorphic ContentElement
        if enc.out.len() as u64 > crate::frb::MAX_BLOCK_BYTES {
            return Err("TXT chapter block exceeds FRB block size limit".into());
        }
    }
    enc.out.push(0); // end Chapter
    if enc.out.len() as u64 > crate::frb::MAX_BLOCK_BYTES {
        return Err("TXT chapter block exceeds FRB block size limit".into());
    }
    Ok(enc.out)
}

fn encode_error_wire(message: &str) -> Vec<u8> {
    let mut out = Vec::with_capacity(9 + message.len());
    out.extend_from_slice(&TEXT_MAGIC.to_le_bytes());
    out.push(STATUS_ERR);
    write_string(&mut out, message);
    out
}

fn write_string(out: &mut Vec<u8>, value: &str) {
    out.extend_from_slice(&(value.len() as u32).to_le_bytes());
    out.extend_from_slice(value.as_bytes());
}

fn decode_string_list(mut input: &[u8]) -> Option<Vec<String>> {
    if input.len() < 4 {
        return None;
    }
    let count = u32::from_le_bytes(input[..4].try_into().ok()?) as usize;
    input = &input[4..];
    if count > MAX_HEADING_COUNT || count > input.len() / 4 {
        return None;
    }
    let mut list = Vec::with_capacity(count);
    for _ in 0..count {
        if input.len() < 4 {
            return None;
        }
        let len = u32::from_le_bytes(input[..4].try_into().ok()?) as usize;
        input = &input[4..];
        if len > input.len() {
            return None;
        }
        let s = std::str::from_utf8(&input[..len]).ok()?.to_owned();
        input = &input[len..];
        list.push(s);
    }
    if !input.is_empty() {
        return None;
    }
    Some(list)
}

fn decode_utf16_strict(bytes: &[u8], little_endian: bool) -> Option<String> {
    let chunks = bytes.chunks_exact(2);
    if !chunks.remainder().is_empty() {
        return None;
    }
    let code_units = chunks.map(|pair| {
        let pair = [pair[0], pair[1]];
        if little_endian {
            u16::from_le_bytes(pair)
        } else {
            u16::from_be_bytes(pair)
        }
    });
    let mut out = String::with_capacity(bytes.len() / 2);
    for ch in char::decode_utf16(code_units) {
        out.push(ch.ok()?);
    }
    Some(out)
}

#[inline]
fn is_binary_control(ch: char) -> bool {
    (ch < ' ' && !matches!(ch, '\n' | '\r' | '\t' | '\u{000c}'))
        || ('\u{007f}'..='\u{009f}').contains(&ch)
}

fn normalize_line_endings(input: String) -> String {
    let bytes = input.as_bytes();
    let Some(first) = memchr::memchr2(b'\r', 0x0c, bytes) else {
        return input;
    };
    let mut out = Vec::with_capacity(bytes.len());
    out.extend_from_slice(&bytes[..first]);
    let mut pos = first;
    while pos < bytes.len() {
        let slice = &bytes[pos..];
        if let Some(rel) = memchr::memchr2(b'\r', 0x0c, slice) {
            out.extend_from_slice(&slice[..rel]);
            let idx = pos + rel;
            if bytes[idx] == b'\r' {
                out.push(b'\n');
                pos = if bytes.get(idx + 1) == Some(&b'\n') {
                    idx + 2
                } else {
                    idx + 1
                };
            } else {
                out.push(b'\n');
                pos = idx + 1;
            }
        } else {
            out.extend_from_slice(slice);
            break;
        }
    }
    // Replacing ASCII `\r` and `\x0c` with ASCII `\n` preserves UTF-8 validity.
    String::from_utf8(out).unwrap_or(input)
}

#[inline]
fn is_java_regex_whitespace(ch: char) -> bool {
    matches!(ch, ' ' | '\t' | '\n' | '\x0b' | '\x0c' | '\r')
}

#[inline]
fn is_slug_kept(ch: char) -> bool {
    if ch.is_ascii() {
        return ch.is_ascii_alphanumeric()
            || matches!(ch, '_' | '-')
            || is_java_regex_whitespace(ch);
    }
    let cp = ch as u32;
    NON_ASCII_LNM_RANGES
        .binary_search_by(|&(start, end)| {
            if cp < start {
                std::cmp::Ordering::Greater
            } else if cp > end {
                std::cmp::Ordering::Less
            } else {
                std::cmp::Ordering::Equal
            }
        })
        .is_ok()
}

// Unicode General Categories L (Letter), N (Number), M (Mark) for U+0080..=U+10FFFF.
// Matches Java regex `\p{L}\p{N}\p{M}` across all Unicode scalar values.
const NON_ASCII_LNM_RANGES: &[(u32, u32)] = &[
    (0x00AA, 0x00AA),
    (0x00B2, 0x00B3),
    (0x00B5, 0x00B5),
    (0x00B9, 0x00BA),
    (0x00BC, 0x00BE),
    (0x00C0, 0x00D6),
    (0x00D8, 0x00F6),
    (0x00F8, 0x02C1),
    (0x02C6, 0x02D1),
    (0x02E0, 0x02E4),
    (0x02EC, 0x02EC),
    (0x02EE, 0x02EE),
    (0x0300, 0x0374),
    (0x0376, 0x0377),
    (0x037A, 0x037D),
    (0x037F, 0x037F),
    (0x0386, 0x0386),
    (0x0388, 0x038A),
    (0x038C, 0x038C),
    (0x038E, 0x03A1),
    (0x03A3, 0x03F5),
    (0x03F7, 0x0481),
    (0x0483, 0x052F),
    (0x0531, 0x0556),
    (0x0559, 0x0559),
    (0x0560, 0x0588),
    (0x0591, 0x05BD),
    (0x05BF, 0x05BF),
    (0x05C1, 0x05C2),
    (0x05C4, 0x05C5),
    (0x05C7, 0x05C7),
    (0x05D0, 0x05EA),
    (0x05EF, 0x05F2),
    (0x0610, 0x061A),
    (0x0620, 0x0669),
    (0x066E, 0x06D3),
    (0x06D5, 0x06DC),
    (0x06DF, 0x06E8),
    (0x06EA, 0x06FC),
    (0x06FF, 0x06FF),
    (0x0710, 0x074A),
    (0x074D, 0x07B1),
    (0x07C0, 0x07F5),
    (0x07FA, 0x07FA),
    (0x07FD, 0x07FD),
    (0x0800, 0x082D),
    (0x0840, 0x085B),
    (0x0860, 0x086A),
    (0x0870, 0x0887),
    (0x0889, 0x088E),
    (0x0897, 0x08E1),
    (0x08E3, 0x0963),
    (0x0966, 0x096F),
    (0x0971, 0x0983),
    (0x0985, 0x098C),
    (0x098F, 0x0990),
    (0x0993, 0x09A8),
    (0x09AA, 0x09B0),
    (0x09B2, 0x09B2),
    (0x09B6, 0x09B9),
    (0x09BC, 0x09C4),
    (0x09C7, 0x09C8),
    (0x09CB, 0x09CE),
    (0x09D7, 0x09D7),
    (0x09DC, 0x09DD),
    (0x09DF, 0x09E3),
    (0x09E6, 0x09F1),
    (0x09F4, 0x09F9),
    (0x09FC, 0x09FC),
    (0x09FE, 0x09FE),
    (0x0A01, 0x0A03),
    (0x0A05, 0x0A0A),
    (0x0A0F, 0x0A10),
    (0x0A13, 0x0A28),
    (0x0A2A, 0x0A30),
    (0x0A32, 0x0A33),
    (0x0A35, 0x0A36),
    (0x0A38, 0x0A39),
    (0x0A3C, 0x0A3C),
    (0x0A3E, 0x0A42),
    (0x0A47, 0x0A48),
    (0x0A4B, 0x0A4D),
    (0x0A51, 0x0A51),
    (0x0A59, 0x0A5C),
    (0x0A5E, 0x0A5E),
    (0x0A66, 0x0A75),
    (0x0A81, 0x0A83),
    (0x0A85, 0x0A8D),
    (0x0A8F, 0x0A91),
    (0x0A93, 0x0AA8),
    (0x0AAA, 0x0AB0),
    (0x0AB2, 0x0AB3),
    (0x0AB5, 0x0AB9),
    (0x0ABC, 0x0AC5),
    (0x0AC7, 0x0AC9),
    (0x0ACB, 0x0ACD),
    (0x0AD0, 0x0AD0),
    (0x0AE0, 0x0AE3),
    (0x0AE6, 0x0AEF),
    (0x0AF9, 0x0AFF),
    (0x0B01, 0x0B03),
    (0x0B05, 0x0B0C),
    (0x0B0F, 0x0B10),
    (0x0B13, 0x0B28),
    (0x0B2A, 0x0B30),
    (0x0B32, 0x0B33),
    (0x0B35, 0x0B39),
    (0x0B3C, 0x0B44),
    (0x0B47, 0x0B48),
    (0x0B4B, 0x0B4D),
    (0x0B55, 0x0B57),
    (0x0B5C, 0x0B5D),
    (0x0B5F, 0x0B63),
    (0x0B66, 0x0B6F),
    (0x0B71, 0x0B77),
    (0x0B82, 0x0B83),
    (0x0B85, 0x0B8A),
    (0x0B8E, 0x0B90),
    (0x0B92, 0x0B95),
    (0x0B99, 0x0B9A),
    (0x0B9C, 0x0B9C),
    (0x0B9E, 0x0B9F),
    (0x0BA3, 0x0BA4),
    (0x0BA8, 0x0BAA),
    (0x0BAE, 0x0BB9),
    (0x0BBE, 0x0BC2),
    (0x0BC6, 0x0BC8),
    (0x0BCA, 0x0BCD),
    (0x0BD0, 0x0BD0),
    (0x0BD7, 0x0BD7),
    (0x0BE6, 0x0BF2),
    (0x0C00, 0x0C0C),
    (0x0C0E, 0x0C10),
    (0x0C12, 0x0C28),
    (0x0C2A, 0x0C39),
    (0x0C3C, 0x0C44),
    (0x0C46, 0x0C48),
    (0x0C4A, 0x0C4D),
    (0x0C55, 0x0C56),
    (0x0C58, 0x0C5A),
    (0x0C5D, 0x0C5D),
    (0x0C60, 0x0C63),
    (0x0C66, 0x0C6F),
    (0x0C78, 0x0C7E),
    (0x0C80, 0x0C83),
    (0x0C85, 0x0C8C),
    (0x0C8E, 0x0C90),
    (0x0C92, 0x0CA8),
    (0x0CAA, 0x0CB3),
    (0x0CB5, 0x0CB9),
    (0x0CBC, 0x0CC4),
    (0x0CC6, 0x0CC8),
    (0x0CCA, 0x0CCD),
    (0x0CD5, 0x0CD6),
    (0x0CDD, 0x0CDE),
    (0x0CE0, 0x0CE3),
    (0x0CE6, 0x0CEF),
    (0x0CF1, 0x0CF3),
    (0x0D00, 0x0D0C),
    (0x0D0E, 0x0D10),
    (0x0D12, 0x0D44),
    (0x0D46, 0x0D48),
    (0x0D4A, 0x0D4E),
    (0x0D54, 0x0D63),
    (0x0D66, 0x0D78),
    (0x0D7A, 0x0D7F),
    (0x0D81, 0x0D83),
    (0x0D85, 0x0D96),
    (0x0D9A, 0x0DB1),
    (0x0DB3, 0x0DBB),
    (0x0DBD, 0x0DBD),
    (0x0DC0, 0x0DC6),
    (0x0DCA, 0x0DCA),
    (0x0DCF, 0x0DD4),
    (0x0DD6, 0x0DD6),
    (0x0DD8, 0x0DDF),
    (0x0DE6, 0x0DEF),
    (0x0DF2, 0x0DF3),
    (0x0E01, 0x0E3A),
    (0x0E40, 0x0E4E),
    (0x0E50, 0x0E59),
    (0x0E81, 0x0E82),
    (0x0E84, 0x0E84),
    (0x0E86, 0x0E8A),
    (0x0E8C, 0x0EA3),
    (0x0EA5, 0x0EA5),
    (0x0EA7, 0x0EBD),
    (0x0EC0, 0x0EC4),
    (0x0EC6, 0x0EC6),
    (0x0EC8, 0x0ECE),
    (0x0ED0, 0x0ED9),
    (0x0EDC, 0x0EDF),
    (0x0F00, 0x0F00),
    (0x0F18, 0x0F19),
    (0x0F20, 0x0F33),
    (0x0F35, 0x0F35),
    (0x0F37, 0x0F37),
    (0x0F39, 0x0F39),
    (0x0F3E, 0x0F47),
    (0x0F49, 0x0F6C),
    (0x0F71, 0x0F84),
    (0x0F86, 0x0F97),
    (0x0F99, 0x0FBC),
    (0x0FC6, 0x0FC6),
    (0x1000, 0x1049),
    (0x1050, 0x109D),
    (0x10A0, 0x10C5),
    (0x10C7, 0x10C7),
    (0x10CD, 0x10CD),
    (0x10D0, 0x10FA),
    (0x10FC, 0x1248),
    (0x124A, 0x124D),
    (0x1250, 0x1256),
    (0x1258, 0x1258),
    (0x125A, 0x125D),
    (0x1260, 0x1288),
    (0x128A, 0x128D),
    (0x1290, 0x12B0),
    (0x12B2, 0x12B5),
    (0x12B8, 0x12BE),
    (0x12C0, 0x12C0),
    (0x12C2, 0x12C5),
    (0x12C8, 0x12D6),
    (0x12D8, 0x1310),
    (0x1312, 0x1315),
    (0x1318, 0x135A),
    (0x135D, 0x135F),
    (0x1369, 0x137C),
    (0x1380, 0x138F),
    (0x13A0, 0x13F5),
    (0x13F8, 0x13FD),
    (0x1401, 0x166C),
    (0x166F, 0x167F),
    (0x1681, 0x169A),
    (0x16A0, 0x16EA),
    (0x16EE, 0x16F8),
    (0x1700, 0x1715),
    (0x171F, 0x1734),
    (0x1740, 0x1753),
    (0x1760, 0x176C),
    (0x176E, 0x1770),
    (0x1772, 0x1773),
    (0x1780, 0x17D3),
    (0x17D7, 0x17D7),
    (0x17DC, 0x17DD),
    (0x17E0, 0x17E9),
    (0x17F0, 0x17F9),
    (0x180B, 0x180D),
    (0x180F, 0x1819),
    (0x1820, 0x1878),
    (0x1880, 0x18AA),
    (0x18B0, 0x18F5),
    (0x1900, 0x191E),
    (0x1920, 0x192B),
    (0x1930, 0x193B),
    (0x1946, 0x196D),
    (0x1970, 0x1974),
    (0x1980, 0x19AB),
    (0x19B0, 0x19C9),
    (0x19D0, 0x19DA),
    (0x1A00, 0x1A1B),
    (0x1A20, 0x1A5E),
    (0x1A60, 0x1A7C),
    (0x1A7F, 0x1A89),
    (0x1A90, 0x1A99),
    (0x1AA7, 0x1AA7),
    (0x1AB0, 0x1ACE),
    (0x1B00, 0x1B4C),
    (0x1B50, 0x1B59),
    (0x1B6B, 0x1B73),
    (0x1B80, 0x1BF3),
    (0x1C00, 0x1C37),
    (0x1C40, 0x1C49),
    (0x1C4D, 0x1C7D),
    (0x1C80, 0x1C8A),
    (0x1C90, 0x1CBA),
    (0x1CBD, 0x1CBF),
    (0x1CD0, 0x1CD2),
    (0x1CD4, 0x1CFA),
    (0x1D00, 0x1F15),
    (0x1F18, 0x1F1D),
    (0x1F20, 0x1F45),
    (0x1F48, 0x1F4D),
    (0x1F50, 0x1F57),
    (0x1F59, 0x1F59),
    (0x1F5B, 0x1F5B),
    (0x1F5D, 0x1F5D),
    (0x1F5F, 0x1F7D),
    (0x1F80, 0x1FB4),
    (0x1FB6, 0x1FBC),
    (0x1FBE, 0x1FBE),
    (0x1FC2, 0x1FC4),
    (0x1FC6, 0x1FCC),
    (0x1FD0, 0x1FD3),
    (0x1FD6, 0x1FDB),
    (0x1FE0, 0x1FEC),
    (0x1FF2, 0x1FF4),
    (0x1FF6, 0x1FFC),
    (0x2070, 0x2071),
    (0x2074, 0x2079),
    (0x207F, 0x2089),
    (0x2090, 0x209C),
    (0x20D0, 0x20F0),
    (0x2102, 0x2102),
    (0x2107, 0x2107),
    (0x210A, 0x2113),
    (0x2115, 0x2115),
    (0x2119, 0x211D),
    (0x2124, 0x2124),
    (0x2126, 0x2126),
    (0x2128, 0x2128),
    (0x212A, 0x212D),
    (0x212F, 0x2139),
    (0x213C, 0x213F),
    (0x2145, 0x2149),
    (0x214E, 0x214E),
    (0x2150, 0x2189),
    (0x2460, 0x249B),
    (0x24EA, 0x24FF),
    (0x2776, 0x2793),
    (0x2C00, 0x2CE4),
    (0x2CEB, 0x2CF3),
    (0x2CFD, 0x2CFD),
    (0x2D00, 0x2D25),
    (0x2D27, 0x2D27),
    (0x2D2D, 0x2D2D),
    (0x2D30, 0x2D67),
    (0x2D6F, 0x2D6F),
    (0x2D7F, 0x2D96),
    (0x2DA0, 0x2DA6),
    (0x2DA8, 0x2DAE),
    (0x2DB0, 0x2DB6),
    (0x2DB8, 0x2DBE),
    (0x2DC0, 0x2DC6),
    (0x2DC8, 0x2DCE),
    (0x2DD0, 0x2DD6),
    (0x2DD8, 0x2DDE),
    (0x2DE0, 0x2DFF),
    (0x2E2F, 0x2E2F),
    (0x3005, 0x3007),
    (0x3021, 0x302F),
    (0x3031, 0x3035),
    (0x3038, 0x303C),
    (0x3041, 0x3096),
    (0x3099, 0x309A),
    (0x309D, 0x309F),
    (0x30A1, 0x30FA),
    (0x30FC, 0x30FF),
    (0x3105, 0x312F),
    (0x3131, 0x318E),
    (0x3192, 0x3195),
    (0x31A0, 0x31BF),
    (0x31F0, 0x31FF),
    (0x3220, 0x3229),
    (0x3248, 0x324F),
    (0x3251, 0x325F),
    (0x3280, 0x3289),
    (0x32B1, 0x32BF),
    (0x3400, 0x4DBF),
    (0x4E00, 0xA48C),
    (0xA4D0, 0xA4FD),
    (0xA500, 0xA60C),
    (0xA610, 0xA62B),
    (0xA640, 0xA672),
    (0xA674, 0xA67D),
    (0xA67F, 0xA6F1),
    (0xA717, 0xA71F),
    (0xA722, 0xA788),
    (0xA78B, 0xA7CD),
    (0xA7D0, 0xA7D1),
    (0xA7D3, 0xA7D3),
    (0xA7D5, 0xA7DC),
    (0xA7F2, 0xA827),
    (0xA82C, 0xA82C),
    (0xA830, 0xA835),
    (0xA840, 0xA873),
    (0xA880, 0xA8C5),
    (0xA8D0, 0xA8D9),
    (0xA8E0, 0xA8F7),
    (0xA8FB, 0xA8FB),
    (0xA8FD, 0xA92D),
    (0xA930, 0xA953),
    (0xA960, 0xA97C),
    (0xA980, 0xA9C0),
    (0xA9CF, 0xA9D9),
    (0xA9E0, 0xA9FE),
    (0xAA00, 0xAA36),
    (0xAA40, 0xAA4D),
    (0xAA50, 0xAA59),
    (0xAA60, 0xAA76),
    (0xAA7A, 0xAAC2),
    (0xAADB, 0xAADD),
    (0xAAE0, 0xAAEF),
    (0xAAF2, 0xAAF6),
    (0xAB01, 0xAB06),
    (0xAB09, 0xAB0E),
    (0xAB11, 0xAB16),
    (0xAB20, 0xAB26),
    (0xAB28, 0xAB2E),
    (0xAB30, 0xAB5A),
    (0xAB5C, 0xAB69),
    (0xAB70, 0xABEA),
    (0xABEC, 0xABED),
    (0xABF0, 0xABF9),
    (0xAC00, 0xD7A3),
    (0xD7B0, 0xD7C6),
    (0xD7CB, 0xD7FB),
    (0xF900, 0xFA6D),
    (0xFA70, 0xFAD9),
    (0xFB00, 0xFB06),
    (0xFB13, 0xFB17),
    (0xFB1D, 0xFB28),
    (0xFB2A, 0xFB36),
    (0xFB38, 0xFB3C),
    (0xFB3E, 0xFB3E),
    (0xFB40, 0xFB41),
    (0xFB43, 0xFB44),
    (0xFB46, 0xFBB1),
    (0xFBD3, 0xFD3D),
    (0xFD50, 0xFD8F),
    (0xFD92, 0xFDC7),
    (0xFDF0, 0xFDFB),
    (0xFE00, 0xFE0F),
    (0xFE20, 0xFE2F),
    (0xFE70, 0xFE74),
    (0xFE76, 0xFEFC),
    (0xFF10, 0xFF19),
    (0xFF21, 0xFF3A),
    (0xFF41, 0xFF5A),
    (0xFF66, 0xFFBE),
    (0xFFC2, 0xFFC7),
    (0xFFCA, 0xFFCF),
    (0xFFD2, 0xFFD7),
    (0xFFDA, 0xFFDC),
    (0x10000, 0x1000B),
    (0x1000D, 0x10026),
    (0x10028, 0x1003A),
    (0x1003C, 0x1003D),
    (0x1003F, 0x1004D),
    (0x10050, 0x1005D),
    (0x10080, 0x100FA),
    (0x10107, 0x10133),
    (0x10140, 0x10178),
    (0x1018A, 0x1018B),
    (0x101FD, 0x101FD),
    (0x10280, 0x1029C),
    (0x102A0, 0x102D0),
    (0x102E0, 0x102FB),
    (0x10300, 0x10323),
    (0x1032D, 0x1034A),
    (0x10350, 0x1037A),
    (0x10380, 0x1039D),
    (0x103A0, 0x103C3),
    (0x103C8, 0x103CF),
    (0x103D1, 0x103D5),
    (0x10400, 0x1049D),
    (0x104A0, 0x104A9),
    (0x104B0, 0x104D3),
    (0x104D8, 0x104FB),
    (0x10500, 0x10527),
    (0x10530, 0x10563),
    (0x10570, 0x1057A),
    (0x1057C, 0x1058A),
    (0x1058C, 0x10592),
    (0x10594, 0x10595),
    (0x10597, 0x105A1),
    (0x105A3, 0x105B1),
    (0x105B3, 0x105B9),
    (0x105BB, 0x105BC),
    (0x105C0, 0x105F3),
    (0x10600, 0x10736),
    (0x10740, 0x10755),
    (0x10760, 0x10767),
    (0x10780, 0x10785),
    (0x10787, 0x107B0),
    (0x107B2, 0x107BA),
    (0x10800, 0x10805),
    (0x10808, 0x10808),
    (0x1080A, 0x10835),
    (0x10837, 0x10838),
    (0x1083C, 0x1083C),
    (0x1083F, 0x10855),
    (0x10858, 0x10876),
    (0x10879, 0x1089E),
    (0x108A7, 0x108AF),
    (0x108E0, 0x108F2),
    (0x108F4, 0x108F5),
    (0x108FB, 0x1091B),
    (0x10920, 0x10939),
    (0x10980, 0x109B7),
    (0x109BC, 0x109CF),
    (0x109D2, 0x10A03),
    (0x10A05, 0x10A06),
    (0x10A0C, 0x10A13),
    (0x10A15, 0x10A17),
    (0x10A19, 0x10A35),
    (0x10A38, 0x10A3A),
    (0x10A3F, 0x10A48),
    (0x10A60, 0x10A7E),
    (0x10A80, 0x10A9F),
    (0x10AC0, 0x10AC7),
    (0x10AC9, 0x10AE6),
    (0x10AEB, 0x10AEF),
    (0x10B00, 0x10B35),
    (0x10B40, 0x10B55),
    (0x10B58, 0x10B72),
    (0x10B78, 0x10B91),
    (0x10BA9, 0x10BAF),
    (0x10C00, 0x10C48),
    (0x10C80, 0x10CB2),
    (0x10CC0, 0x10CF2),
    (0x10CFA, 0x10D27),
    (0x10D30, 0x10D39),
    (0x10D40, 0x10D65),
    (0x10D69, 0x10D6D),
    (0x10D6F, 0x10D85),
    (0x10E60, 0x10E7E),
    (0x10E80, 0x10EA9),
    (0x10EAB, 0x10EAC),
    (0x10EB0, 0x10EB1),
    (0x10EC2, 0x10EC4),
    (0x10EFC, 0x10F27),
    (0x10F30, 0x10F54),
    (0x10F70, 0x10F85),
    (0x10FB0, 0x10FCB),
    (0x10FE0, 0x10FF6),
    (0x11000, 0x11046),
    (0x11052, 0x11075),
    (0x1107F, 0x110BA),
    (0x110C2, 0x110C2),
    (0x110D0, 0x110E8),
    (0x110F0, 0x110F9),
    (0x11100, 0x11134),
    (0x11136, 0x1113F),
    (0x11144, 0x11147),
    (0x11150, 0x11173),
    (0x11176, 0x11176),
    (0x11180, 0x111C4),
    (0x111C9, 0x111CC),
    (0x111CE, 0x111DA),
    (0x111DC, 0x111DC),
    (0x111E1, 0x111F4),
    (0x11200, 0x11211),
    (0x11213, 0x11237),
    (0x1123E, 0x11241),
    (0x11280, 0x11286),
    (0x11288, 0x11288),
    (0x1128A, 0x1128D),
    (0x1128F, 0x1129D),
    (0x1129F, 0x112A8),
    (0x112B0, 0x112EA),
    (0x112F0, 0x112F9),
    (0x11300, 0x11303),
    (0x11305, 0x1130C),
    (0x1130F, 0x11310),
    (0x11313, 0x11328),
    (0x1132A, 0x11330),
    (0x11332, 0x11333),
    (0x11335, 0x11339),
    (0x1133B, 0x11344),
    (0x11347, 0x11348),
    (0x1134B, 0x1134D),
    (0x11350, 0x11350),
    (0x11357, 0x11357),
    (0x1135D, 0x11363),
    (0x11366, 0x1136C),
    (0x11370, 0x11374),
    (0x11380, 0x11389),
    (0x1138B, 0x1138B),
    (0x1138E, 0x1138E),
    (0x11390, 0x113B5),
    (0x113B7, 0x113C0),
    (0x113C2, 0x113C2),
    (0x113C5, 0x113C5),
    (0x113C7, 0x113CA),
    (0x113CC, 0x113D3),
    (0x113E1, 0x113E2),
    (0x11400, 0x1144A),
    (0x11450, 0x11459),
    (0x1145E, 0x11461),
    (0x11480, 0x114C5),
    (0x114C7, 0x114C7),
    (0x114D0, 0x114D9),
    (0x11580, 0x115B5),
    (0x115B8, 0x115C0),
    (0x115D8, 0x115DD),
    (0x11600, 0x11640),
    (0x11644, 0x11644),
    (0x11650, 0x11659),
    (0x11680, 0x116B8),
    (0x116C0, 0x116C9),
    (0x116D0, 0x116E3),
    (0x11700, 0x1171A),
    (0x1171D, 0x1172B),
    (0x11730, 0x1173B),
    (0x11740, 0x11746),
    (0x11800, 0x1183A),
    (0x118A0, 0x118F2),
    (0x118FF, 0x11906),
    (0x11909, 0x11909),
    (0x1190C, 0x11913),
    (0x11915, 0x11916),
    (0x11918, 0x11935),
    (0x11937, 0x11938),
    (0x1193B, 0x11943),
    (0x11950, 0x11959),
    (0x119A0, 0x119A7),
    (0x119AA, 0x119D7),
    (0x119DA, 0x119E1),
    (0x119E3, 0x119E4),
    (0x11A00, 0x11A3E),
    (0x11A47, 0x11A47),
    (0x11A50, 0x11A99),
    (0x11A9D, 0x11A9D),
    (0x11AB0, 0x11AF8),
    (0x11BC0, 0x11BE0),
    (0x11BF0, 0x11BF9),
    (0x11C00, 0x11C08),
    (0x11C0A, 0x11C36),
    (0x11C38, 0x11C40),
    (0x11C50, 0x11C6C),
    (0x11C72, 0x11C8F),
    (0x11C92, 0x11CA7),
    (0x11CA9, 0x11CB6),
    (0x11D00, 0x11D06),
    (0x11D08, 0x11D09),
    (0x11D0B, 0x11D36),
    (0x11D3A, 0x11D3A),
    (0x11D3C, 0x11D3D),
    (0x11D3F, 0x11D47),
    (0x11D50, 0x11D59),
    (0x11D60, 0x11D65),
    (0x11D67, 0x11D68),
    (0x11D6A, 0x11D8E),
    (0x11D90, 0x11D91),
    (0x11D93, 0x11D98),
    (0x11DA0, 0x11DA9),
    (0x11EE0, 0x11EF6),
    (0x11F00, 0x11F10),
    (0x11F12, 0x11F3A),
    (0x11F3E, 0x11F42),
    (0x11F50, 0x11F5A),
    (0x11FB0, 0x11FB0),
    (0x11FC0, 0x11FD4),
    (0x12000, 0x12399),
    (0x12400, 0x1246E),
    (0x12480, 0x12543),
    (0x12F90, 0x12FF0),
    (0x13000, 0x1342F),
    (0x13440, 0x13455),
    (0x13460, 0x143FA),
    (0x14400, 0x14646),
    (0x16100, 0x16139),
    (0x16800, 0x16A38),
    (0x16A40, 0x16A5E),
    (0x16A60, 0x16A69),
    (0x16A70, 0x16ABE),
    (0x16AC0, 0x16AC9),
    (0x16AD0, 0x16AED),
    (0x16AF0, 0x16AF4),
    (0x16B00, 0x16B36),
    (0x16B40, 0x16B43),
    (0x16B50, 0x16B59),
    (0x16B5B, 0x16B61),
    (0x16B63, 0x16B77),
    (0x16B7D, 0x16B8F),
    (0x16D40, 0x16D6C),
    (0x16D70, 0x16D79),
    (0x16E40, 0x16E96),
    (0x16F00, 0x16F4A),
    (0x16F4F, 0x16F87),
    (0x16F8F, 0x16F9F),
    (0x16FE0, 0x16FE1),
    (0x16FE3, 0x16FE4),
    (0x16FF0, 0x16FF1),
    (0x17000, 0x187F7),
    (0x18800, 0x18CD5),
    (0x18CFF, 0x18D08),
    (0x1AFF0, 0x1AFF3),
    (0x1AFF5, 0x1AFFB),
    (0x1AFFD, 0x1AFFE),
    (0x1B000, 0x1B122),
    (0x1B132, 0x1B132),
    (0x1B150, 0x1B152),
    (0x1B155, 0x1B155),
    (0x1B164, 0x1B167),
    (0x1B170, 0x1B2FB),
    (0x1BC00, 0x1BC6A),
    (0x1BC70, 0x1BC7C),
    (0x1BC80, 0x1BC88),
    (0x1BC90, 0x1BC99),
    (0x1BC9D, 0x1BC9E),
    (0x1CCF0, 0x1CCF9),
    (0x1CF00, 0x1CF2D),
    (0x1CF30, 0x1CF46),
    (0x1D165, 0x1D169),
    (0x1D16D, 0x1D172),
    (0x1D17B, 0x1D182),
    (0x1D185, 0x1D18B),
    (0x1D1AA, 0x1D1AD),
    (0x1D242, 0x1D244),
    (0x1D2C0, 0x1D2D3),
    (0x1D2E0, 0x1D2F3),
    (0x1D360, 0x1D378),
    (0x1D400, 0x1D454),
    (0x1D456, 0x1D49C),
    (0x1D49E, 0x1D49F),
    (0x1D4A2, 0x1D4A2),
    (0x1D4A5, 0x1D4A6),
    (0x1D4A9, 0x1D4AC),
    (0x1D4AE, 0x1D4B9),
    (0x1D4BB, 0x1D4BB),
    (0x1D4BD, 0x1D4C3),
    (0x1D4C5, 0x1D505),
    (0x1D507, 0x1D50A),
    (0x1D50D, 0x1D514),
    (0x1D516, 0x1D51C),
    (0x1D51E, 0x1D539),
    (0x1D53B, 0x1D53E),
    (0x1D540, 0x1D544),
    (0x1D546, 0x1D546),
    (0x1D54A, 0x1D550),
    (0x1D552, 0x1D6A5),
    (0x1D6A8, 0x1D6C0),
    (0x1D6C2, 0x1D6DA),
    (0x1D6DC, 0x1D6FA),
    (0x1D6FC, 0x1D714),
    (0x1D716, 0x1D734),
    (0x1D736, 0x1D74E),
    (0x1D750, 0x1D76E),
    (0x1D770, 0x1D788),
    (0x1D78A, 0x1D7A8),
    (0x1D7AA, 0x1D7C2),
    (0x1D7C4, 0x1D7CB),
    (0x1D7CE, 0x1D7FF),
    (0x1DA00, 0x1DA36),
    (0x1DA3B, 0x1DA6C),
    (0x1DA75, 0x1DA75),
    (0x1DA84, 0x1DA84),
    (0x1DA9B, 0x1DA9F),
    (0x1DAA1, 0x1DAAF),
    (0x1DF00, 0x1DF1E),
    (0x1DF25, 0x1DF2A),
    (0x1E000, 0x1E006),
    (0x1E008, 0x1E018),
    (0x1E01B, 0x1E021),
    (0x1E023, 0x1E024),
    (0x1E026, 0x1E02A),
    (0x1E030, 0x1E06D),
    (0x1E08F, 0x1E08F),
    (0x1E100, 0x1E12C),
    (0x1E130, 0x1E13D),
    (0x1E140, 0x1E149),
    (0x1E14E, 0x1E14E),
    (0x1E290, 0x1E2AE),
    (0x1E2C0, 0x1E2F9),
    (0x1E4D0, 0x1E4F9),
    (0x1E5D0, 0x1E5FA),
    (0x1E7E0, 0x1E7E6),
    (0x1E7E8, 0x1E7EB),
    (0x1E7ED, 0x1E7EE),
    (0x1E7F0, 0x1E7FE),
    (0x1E800, 0x1E8C4),
    (0x1E8C7, 0x1E8D6),
    (0x1E900, 0x1E94B),
    (0x1E950, 0x1E959),
    (0x1EC71, 0x1ECAB),
    (0x1ECAD, 0x1ECAF),
    (0x1ECB1, 0x1ECB4),
    (0x1ED01, 0x1ED2D),
    (0x1ED2F, 0x1ED3D),
    (0x1EE00, 0x1EE03),
    (0x1EE05, 0x1EE1F),
    (0x1EE21, 0x1EE22),
    (0x1EE24, 0x1EE24),
    (0x1EE27, 0x1EE27),
    (0x1EE29, 0x1EE32),
    (0x1EE34, 0x1EE37),
    (0x1EE39, 0x1EE39),
    (0x1EE3B, 0x1EE3B),
    (0x1EE42, 0x1EE42),
    (0x1EE47, 0x1EE47),
    (0x1EE49, 0x1EE49),
    (0x1EE4B, 0x1EE4B),
    (0x1EE4D, 0x1EE4F),
    (0x1EE51, 0x1EE52),
    (0x1EE54, 0x1EE54),
    (0x1EE57, 0x1EE57),
    (0x1EE59, 0x1EE59),
    (0x1EE5B, 0x1EE5B),
    (0x1EE5D, 0x1EE5D),
    (0x1EE5F, 0x1EE5F),
    (0x1EE61, 0x1EE62),
    (0x1EE64, 0x1EE64),
    (0x1EE67, 0x1EE6A),
    (0x1EE6C, 0x1EE72),
    (0x1EE74, 0x1EE77),
    (0x1EE79, 0x1EE7C),
    (0x1EE7E, 0x1EE7E),
    (0x1EE80, 0x1EE89),
    (0x1EE8B, 0x1EE9B),
    (0x1EEA1, 0x1EEA3),
    (0x1EEA5, 0x1EEA9),
    (0x1EEAB, 0x1EEBB),
    (0x1F100, 0x1F10C),
    (0x1FBF0, 0x1FBF9),
    (0x20000, 0x2A6DF),
    (0x2A700, 0x2B739),
    (0x2B740, 0x2B81D),
    (0x2B820, 0x2CEA1),
    (0x2CEB0, 0x2EBE0),
    (0x2EBF0, 0x2EE5D),
    (0x2F800, 0x2FA1D),
    (0x30000, 0x3134A),
    (0x31350, 0x323AF),
    (0xE0100, 0xE01EF),
];

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicU64, Ordering};

    #[test]
    fn decodes_boms_and_windows_1251_and_normalizes_line_endings() {
        let sample = "Українська книжка — їжак і ґанок";

        assert_eq!(decode_text(sample.as_bytes()).as_deref(), Ok(sample));

        let mut utf8_bom = b"\xef\xbb\xbf".to_vec();
        utf8_bom.extend_from_slice(sample.as_bytes());
        assert_eq!(decode_text(&utf8_bom).as_deref(), Ok(sample));

        let mut utf16le = b"\xff\xfe".to_vec();
        utf16le.extend(sample.encode_utf16().flat_map(u16::to_le_bytes));
        assert_eq!(decode_text(&utf16le).as_deref(), Ok(sample));

        let mut utf16be = b"\xfe\xff".to_vec();
        utf16be.extend(sample.encode_utf16().flat_map(u16::to_be_bytes));
        assert_eq!(decode_text(&utf16be).as_deref(), Ok(sample));

        // "Привет" in Windows-1251 (not valid UTF-8).
        let cp1251 = b"\xcf\xf0\xe8\xe2\xe5\xf2";
        assert_eq!(decode_text(cp1251).as_deref(), Ok("Привет"));

        assert_eq!(decode_text(b"a\r\nb\rc\x0cd").as_deref(), Ok("a\nb\nc\nd"));
    }

    #[test]
    fn rejects_utf32_binary_blank_and_malformed_bom_inputs() {
        assert_eq!(
            decode_text(b"\xff\xfe\x00\x00A\x00\x00\x00"),
            Err(ERR_UTF32.into())
        );
        assert_eq!(
            decode_text(b"\x00\x00\xfe\xff\x00\x00\x00A"),
            Err(ERR_UTF32.into())
        );
        assert_eq!(decode_text(b"hello\x00world"), Err(ERR_BINARY.into()));
        assert_eq!(decode_text(b"hello\x7fworld"), Err(ERR_BINARY.into()));
        assert_eq!(decode_text(b" \n\t\x0c\r "), Err(ERR_EMPTY.into()));
        assert_eq!(decode_text(b""), Err(ERR_EMPTY.into()));
        assert!(decode_text(b"\xff\xfeA").is_err());
        assert!(decode_text(b"\xef\xbb\xbf\xff").is_err());
        // Unmapped byte 0x98 in Windows-1251 (with invalid UTF-8 lead to trigger CP1251 fallback).
        assert!(decode_text(b"\xcf\xff\x98").is_err());
    }

    #[test]
    fn splits_txt_paragraphs_preserving_indentation_and_single_linebreaks() {
        let src =
            b"  <b>Literal & text</b>\r\n# Not a heading\r\n   \r\n**Not bold**\rLast line\x0cNext";
        let paragraphs = split_txt_paragraphs(src).unwrap();
        assert_eq!(
            paragraphs,
            vec![
                "  <b>Literal & text</b>\n# Not a heading",
                "**Not bold**\nLast line\nNext",
            ]
        );
    }

    #[test]
    fn generates_unicode_and_deduplicated_heading_slugs() {
        let headings = vec![
            "Книжка!".into(),
            "MD-40. Финиш".into(),
            "Repeat".into(),
            "Repeat".into(),
            "Repeat".into(),
            "A  B\tC".into(),
            "Їжак\u{0301} & Ґанок".into(),
            "ΣΟΦΟΣ".into(),
            "İstanbul".into(),
        ];
        assert_eq!(
            heading_slugs(&headings),
            vec![
                "книжка",
                "md-40-финиш",
                "repeat",
                "repeat-1",
                "repeat-2",
                "a--b-c",
                "їжак\u{0301}--ґанок",
                "σοφος",
                "i\u{0307}stanbul",
            ]
        );
    }

    #[test]
    fn write_txt_frb_produces_valid_frb_v2_revision_5_container() {
        static NEXT_DIR: AtomicU64 = AtomicU64::new(0);
        let dir = std::env::temp_dir().join(format!(
            "txt-frb-test-{}-{}",
            std::process::id(),
            NEXT_DIR.fetch_add(1, Ordering::Relaxed)
        ));
        std::fs::create_dir_all(&dir).unwrap();
        let dest = dir.join("book.frb");
        let meta = b"test-txt-source-identity";
        let raw_txt = concat!(
            "Перший абзац українською мовою про їжака, ґанок та єнота в лісі.\r\n",
            "Другий рядок першого абзацу з додатковим українським текстом про їжаків.\r\n",
            "\r\n",
            "Повторюваний короткий абзац.\n\n",
            "Повторюваний короткий абзац.\n\n",
            "Довгий абзац українською мовою понад сто двадцять вісім байтів для перевірки прямого запису рядка без словника: 01234567890123456789"
        );

        write_txt_frb(raw_txt.as_bytes(), &dest, meta, None).unwrap();
        // Existing path must be refused without truncating it.
        assert!(write_txt_frb(b"other", &dest, meta, None).is_err());

        let mut reader = crate::frb::Reader::open(&dest, meta).unwrap();
        let idx = reader.index();
        assert_eq!(idx.len(), 5);
        assert_eq!(idx[3], 4); // 4 paragraphs
        assert_eq!(idx[4], 0); // startElement = 0

        let block0 = reader.read_block_bytes(0).unwrap();
        let block1 = reader.read_block_bytes(1).unwrap();
        let block2 = reader.read_block_bytes(2).unwrap();
        assert_eq!(block0, encode_txt_book_index_frb(4, Some("uk")));
        assert_eq!(block1, encode_txt_book_globals_frb(Some("uk")));

        // Verify Block 2 decodes cleanly with FrbChapterDecoder in book_search.
        let search = crate::book_search::search_frb_chapter_payload(
            &block2,
            0,
            0,
            Some(4),
            "Повторюваний",
            false,
            10,
        )
        .unwrap();
        assert_eq!(search.total_count, 2);
        assert_eq!(search.matches[0].item_index, 1);
        assert_eq!(search.matches[1].item_index, 2);

        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn renders_markdown_headings_emphasis_strikethrough_code_and_blocks() {
        let md = concat!(
            "# Книжка! #\n",
            "## Repeat\n",
            "Repeat\n",
            "------\n\n",
            "Setext H1\n",
            "=========\n\n",
            "Paragraph with *em*, **strong**, _under_, __strong2__, ~~strike~~, and `code <b>`.\n",
            "Line with hard break  \n",
            "and backslash\\\n",
            "next line.\n\n",
            "```kotlin info\n",
            "val x = 1 < 2 && 3 > 1\n",
            "```\n\n",
            "    indented <code & block>\n",
            "    line 2\n\n",
            "> Quoted *line*\n",
            "> lazy continuation\n\n",
            "---\n\n",
            "- tight 1\n",
            "  - nested 1\n",
            "    - nested 2\n",
            "  - nested back\n",
            "- tight 2\n\n",
            "3. loose 1\n\n",
            "4. loose 2\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(html.contains("<h1 id=\"книжка\">Книжка!</h1>\n"));
        assert!(html.contains("<h2 id=\"repeat\">Repeat</h2>\n"));
        assert!(html.contains("<h2 id=\"repeat-1\">Repeat</h2>\n"));
        assert!(html.contains("<h1 id=\"setext-h1\">Setext H1</h1>\n"));
        assert!(html.contains("<em>em</em>, <strong>strong</strong>, <em>under</em>, <strong>strong2</strong>, <del>strike</del>, and <code>code &lt;b&gt;</code>."));
        assert!(html.contains("Line with hard break<br />\nand backslash<br />\nnext line."));
        assert!(html.contains("<pre><code class=\"language-kotlin\">val x = 1 &lt; 2 &amp;&amp; 3 &gt; 1\n</code></pre>\n"));
        assert!(
            html.contains("<pre><code>indented &lt;code &amp; block&gt;\nline 2\n</code></pre>\n")
        );
        assert!(html.contains(
            "<blockquote>\n<p>Quoted <em>line</em>\nlazy continuation</p>\n</blockquote>\n"
        ));
        assert!(html.contains("<hr />\n"));
        assert!(html.contains(
            "<ul>\n<li>tight 1\n<ul>\n<li>nested 1\n<ul>\n<li>nested 2</li>\n</ul>\n</li>\n<li>nested back</li>\n</ul>\n</li>\n<li>tight 2</li>\n</ul>\n"
        ));
        assert!(html.contains(
            "<ol start=\"3\">\n<li>\n<p>loose 1</p>\n</li>\n<li>\n<p>loose 2</p>\n</li>\n</ol>\n"
        ));
    }

    #[test]
    fn renders_gfm_tables_links_autolinks_images_entities_and_sanitizes_html_and_urls() {
        let md = concat!(
            "| Left | Center | Right | Default |\n",
            "| :--- | :---: | ---: | --- |\n",
            "| a \\| b | *c* | `d` | e |\n\n",
            "[inline](https://example.com \"Title & <tag>\") and [bad](javascript:alert(1)) and [frag](#sec-1) and [mail](mailto:a@b.c)\n\n",
            "[ref][id1], [Collapsed][], [shortcut]\n\n",
            "[id1]: https://frog.example/path (Ref Title)\n",
            "[collapsed]: /local/path\n",
            "[shortcut]: #anchor\n\n",
            "Autolinks: <https://example.org/test?a=1&b=2> and <reader@example.org>\n\n",
            "Image: ![Alt *text* & a < b](https://example.com/pic.png \"ignored\")\n\n",
            "Entities: &mdash; &laquo;Frog&raquo; &#160; &#x2014;\n\n",
            "<script>alert('xss')</script>\n\n",
            "Inline <b>raw</b> html.\n",
        );

        let html = render_markdown_html(md).unwrap();
        assert!(
            html.contains(concat!(
                "<table>\n<thead>\n<tr>\n",
                "<th align=\"left\">Left</th>\n",
                "<th align=\"center\">Center</th>\n",
                "<th align=\"right\">Right</th>\n",
                "<th>Default</th>\n",
                "</tr>\n</thead>\n<tbody>\n<tr>\n",
                "<td align=\"left\">a | b</td>\n",
                "<td align=\"center\"><em>c</em></td>\n",
                "<td align=\"right\"><code>d</code></td>\n",
                "<td>e</td>\n",
                "</tr>\n</tbody>\n</table>\n"
            )),
            "Actual HTML:\n{html}"
        );
        assert!(html.contains("<a rel=\"nofollow\" href=\"https://example.com\" title=\"Title &amp; &lt;tag&gt;\">inline</a>"));
        assert!(html.contains("<a rel=\"nofollow\" href=\"\">bad</a>"));
        assert!(html.contains("<a rel=\"nofollow\" href=\"#sec-1\">frag</a>"));
        assert!(html.contains("<a rel=\"nofollow\" href=\"mailto:a@b.c\">mail</a>"));
        assert!(html.contains(
            "<a rel=\"nofollow\" href=\"https://frog.example/path\" title=\"Ref Title\">ref</a>"
        ));
        assert!(html.contains("<a rel=\"nofollow\" href=\"/local/path\">Collapsed</a>"));
        assert!(html.contains("<a rel=\"nofollow\" href=\"#anchor\">shortcut</a>"));
        assert!(html.contains("<a rel=\"nofollow\" href=\"https://example.org/test?a=1&amp;b=2\">https://example.org/test?a=1&amp;b=2</a>"));
        assert!(html.contains(
            "<a rel=\"nofollow\" href=\"mailto:reader@example.org\">reader@example.org</a>"
        ));
        assert!(html.contains(
            "<img src=\"https://example.com/pic.png\" alt=\"Alt text &amp; a &lt; b\" title=\"ignored\" />"
        ));
        assert!(html.contains("Entities: — «Frog» \u{00a0} —"));
        assert!(!html.contains("<script"));
        assert!(!html.contains("alert('xss')"));
        assert!(html.contains("Inline <b>raw</b> html."));
    }

    #[test]
    fn enforces_max_markdown_depth_and_encodes_wire_format() {
        let ok_quotes = format!("{}ok", "> ".repeat(110));
        let ok_html = render_markdown_html(&ok_quotes).unwrap();
        assert!(ok_html.contains("<p>ok</p>"));

        let deep_quotes = format!("{}deep", "> ".repeat(140));
        assert_eq!(
            render_markdown_html(&deep_quotes),
            Err("Markdown nesting is too deep.".to_owned())
        );

        let deep_inlines = format!("{}x{}", "*".repeat(280), "*".repeat(280));
        assert_eq!(
            render_markdown_html(&deep_inlines),
            Err("Markdown nesting is too deep.".to_owned())
        );

        let wire_ok = render_markdown_html_wire(b"# Hello").unwrap();
        assert_eq!(&wire_ok[0..4], &TEXT_MAGIC.to_le_bytes());
        assert_eq!(wire_ok[4], STATUS_OK);

        let wire_err = render_markdown_html_wire(deep_quotes.as_bytes()).unwrap();
        assert_eq!(&wire_err[0..4], &TEXT_MAGIC.to_le_bytes());
        assert_eq!(wire_err[4], STATUS_ERR);
    }

    fn decode_wire_result(wire: &[u8]) -> Result<&[u8], &str> {
        assert!(wire.len() >= 9);
        assert_eq!(&wire[0..4], &TEXT_MAGIC.to_le_bytes());
        let len = u32::from_le_bytes(wire[5..9].try_into().unwrap()) as usize;
        assert_eq!(wire.len(), 9 + len);
        match wire[4] {
            STATUS_OK => Ok(&wire[9..]),
            STATUS_ERR => Err(std::str::from_utf8(&wire[9..]).unwrap()),
            other => panic!("unexpected wire status {other}"),
        }
    }

    #[test]
    fn parse_markdown_title_wire_handles_encodings_formatting_entities_and_edge_cases() {
        // Formatting, inline code, HTML entities, images, and raw HTML in heading.
        let md = "Intro paragraph.\n\n## *Tom* &amp; **Jerry** `code` &#x2605; ![alt](x.png) <b>tag</b>\n\n### Later";
        let wire = parse_markdown_title_wire(md.as_bytes()).unwrap();
        let title = std::str::from_utf8(decode_wire_result(&wire).unwrap()).unwrap();
        assert_eq!(title, "Tom & Jerry code ★ alt <b>tag</b>");

        // UTF-16LE with BOM.
        let utf16_src = "# Привіт, *світ*!\r\n\r\nТекст.";
        let mut utf16_le = vec![0xff, 0xfe];
        for unit in utf16_src.encode_utf16() {
            utf16_le.extend_from_slice(&unit.to_le_bytes());
        }
        let wire_u16 = parse_markdown_title_wire(&utf16_le).unwrap();
        assert_eq!(
            std::str::from_utf8(decode_wire_result(&wire_u16).unwrap()).unwrap(),
            "Привіт, світ!"
        );

        // Windows-1251 encoded Markdown.
        let (cp1251_bytes, _, had_errors) = WINDOWS_1251.encode("# Заголовок — *тест*\n\nАбзац.");
        assert!(!had_errors);
        let wire_cp1251 = parse_markdown_title_wire(&cp1251_bytes).unwrap();
        assert_eq!(
            std::str::from_utf8(decode_wire_result(&wire_cp1251).unwrap()).unwrap(),
            "Заголовок — тест"
        );

        // Setext multiline heading collapses soft break to single space.
        let setext = "Line one\n  Line   two  \n=========\n";
        let wire_setext = parse_markdown_title_wire(setext.as_bytes()).unwrap();
        assert_eq!(
            std::str::from_utf8(decode_wire_result(&wire_setext).unwrap()).unwrap(),
            "Line one Line two"
        );

        // Heading nested inside blockquote is found in document order.
        let quoted = "> ### Quoted Heading\n\n# Later Heading";
        let wire_quoted = parse_markdown_title_wire(quoted.as_bytes()).unwrap();
        assert_eq!(
            std::str::from_utf8(decode_wire_result(&wire_quoted).unwrap()).unwrap(),
            "Quoted Heading"
        );

        // Empty first heading returns empty string (matching selectFirst("h1..h6").text().takeIf { isNotBlank() }).
        let empty_first = "# \n\n## Second";
        let wire_empty_first = parse_markdown_title_wire(empty_first.as_bytes()).unwrap();
        assert_eq!(decode_wire_result(&wire_empty_first).unwrap(), b"");

        // No headings returns empty string.
        let no_heading = "Just a plain paragraph.";
        let wire_none = parse_markdown_title_wire(no_heading.as_bytes()).unwrap();
        assert_eq!(decode_wire_result(&wire_none).unwrap(), b"");

        // Blank document returns empty error.
        let wire_blank = parse_markdown_title_wire(b"   \n\t  ").unwrap();
        assert_eq!(decode_wire_result(&wire_blank), Err(ERR_EMPTY));

        // Deep nesting returns depth error.
        let deep = format!("{}x", "> ".repeat(140));
        let wire_deep = parse_markdown_title_wire(deep.as_bytes()).unwrap();
        assert_eq!(
            decode_wire_result(&wire_deep),
            Err("Markdown nesting is too deep.")
        );
    }

    #[test]
    fn parse_markdown_markup_wire_matches_multi_step_mrk2_and_handles_blank_and_errors() {
        let (cp1251_bytes, _, had_errors) =
            WINDOWS_1251.encode("# Глава 1\r\n\r\nТекст с *курсивом* и `кодом`.\r\n");
        assert!(!had_errors);

        let wire = parse_markdown_markup_wire(&cp1251_bytes).unwrap();
        let mrk2 = decode_wire_result(&wire).unwrap();
        assert_eq!(&mrk2[0..4], &0x324b_524d_i32.to_le_bytes()); // MRK2

        // Must match the 3-step pipeline byte-for-byte.
        let decoded = decode_text(&cp1251_bytes).unwrap();
        let html = render_markdown_html(&decoded).unwrap();
        let doc = crate::chapter_markup::parse(&html, true).unwrap();
        let expected_mrk2 = crate::chapter_markup_jni::chapter_bytes(&doc).unwrap();
        assert_eq!(mrk2, expected_mrk2.as_slice());

        // Link-definition-only Markdown renders to blank HTML -> 0-byte STATUS_OK payload.
        let link_def_only = b"[ref]: https://example.com\n";
        let wire_empty_html = parse_markdown_markup_wire(link_def_only).unwrap();
        assert_eq!(decode_wire_result(&wire_empty_html).unwrap(), b"");

        // Blank Markdown returns STATUS_ERR.
        let wire_blank = parse_markdown_markup_wire(b" \r\n\t ").unwrap();
        assert_eq!(decode_wire_result(&wire_blank), Err(ERR_EMPTY));

        // Deep nesting returns STATUS_ERR.
        let deep = format!("{}x{}", "*".repeat(280), "*".repeat(280));
        let wire_deep = parse_markdown_markup_wire(deep.as_bytes()).unwrap();
        assert_eq!(
            decode_wire_result(&wire_deep),
            Err("Markdown nesting is too deep.")
        );
    }

    #[test]
    fn markdown_bundle_note_preserves_destinations_and_local_targets() {
        use crate::frb_model::{
            FrbContentElement, FrbMarkdownBoxKind, FrbTextAnnotation, INLINE_IMAGE_TAG, LINK_TAG,
            MARKDOWN_UNRESOLVED_LINK_TAG,
        };

        let md = concat!(
            "---\ntitle: Bundle note\n---\n\n",
            "# Local Heading\n\n",
            "[MD](../Notes/Тест%2520%20Note.md#Some%20Heading) ",
            "[[Notes/Тест%2520 Note#^id|Wiki]] ",
            "[[ #Local Heading | anchor ]] [block](#^id) ",
            "[remote](https://example.org/note.md) ",
            "[reference][companion].\n\n",
            "[companion]: Other%20Note.markdown\n\n",
            "Local definition. ^id\n\n",
            "![Cover](assets/Обкладинка%2520%20large.png)\n\n",
            "![[assets/Обкладинка%2520 small.png|180x90]]\n\n",
            "Inline ![Alt](assets/icon%2Epng) and ![[assets/raw%25.svg|SVG icon]].\n\n",
            "![Remote image](https://example.org/photo.png)\n\n",
            "![[Notes/Тест%2520 Note#Some Heading|Summary]]\n\n",
            "![[#Local Heading]]\n\n",
            "![[#^id]]\n\n",
            "Text[^ref].\n\n[^ref]: Note definition.\n",
        );
        let MarkdownParseOutcome::Ok(book) = parse_markdown_book(md.as_bytes(), true) else {
            panic!("expected a bundle note");
        };
        let chapter = &book.chapters[0];
        assert_eq!(chapter.title.as_deref(), Some("Bundle note"));
        assert!(book.notes.contains_key("#fn-ref"));
        assert!(book.link_targets.contains_key("#local-heading"));
        assert!(book.link_targets.contains_key("#^id"));

        let mut annotations = Vec::new();
        let mut images = Vec::new();
        for element in &chapter.elements {
            match element {
                FrbContentElement::Paragraph { text, .. } => {
                    for range in &text.ranges {
                        if let FrbTextAnnotation::String(payload) = &range.annotation {
                            annotations.push((range.tag.as_str(), payload.as_str()));
                        }
                    }
                }
                FrbContentElement::Image(image) => images.push(image.path.as_str()),
                _ => {}
            }
        }
        let unresolved: Vec<_> = annotations
            .iter()
            .filter_map(|(tag, key)| (*tag == MARKDOWN_UNRESOLVED_LINK_TAG).then_some(*key))
            .collect();
        assert_eq!(
            unresolved,
            [
                "md:../Notes/Тест%2520%20Note.md#Some%20Heading",
                "wiki:Notes/Тест%2520 Note#^id",
                "md:Other%20Note.markdown",
            ]
        );
        assert!(annotations.contains(&(LINK_TAG, "#local-heading")));
        assert!(annotations.contains(&(LINK_TAG, "#^id")));
        assert_eq!(
            images,
            [
                "frog-bundle-image:md:assets/Обкладинка%2520%20large.png",
                "frog-bundle-image:wiki:assets/Обкладинка%2520 small.png",
            ]
        );
        for tag in [
            INLINE_IMAGE_TAG,
            "androidx.compose.foundation.text.inlineContent",
        ] {
            assert!(annotations.contains(&(tag, "frog-bundle-image:md:assets/icon%2Epng")));
            assert!(annotations.contains(&(tag, "frog-bundle-image:wiki:assets/raw%25.svg")));
        }

        let mut embed_targets = Vec::new();
        for span in &chapter.publisher_boxes {
            let Some(meta) = &span.box_meta else {
                continue;
            };
            if meta.kind == FrbMarkdownBoxKind::EmbedCard {
                assert_eq!(meta.embed_kind.as_deref(), Some("bundle-embed"));
                embed_targets.extend(meta.embed_target.as_deref());
            }
        }
        assert_eq!(
            embed_targets,
            [
                "wiki:Notes/Тест%2520 Note#Some Heading",
                "wiki:#Local Heading"
            ]
        );
        assert_eq!(
            chapter
                .elements
                .iter()
                .filter(|element| matches!(element, FrbContentElement::Paragraph { text, .. } if text.text == "Local definition."))
                .count(),
            2
        );

        let wire = parse_markdown_bundle_note_wire(md.as_bytes()).unwrap();
        assert_eq!(wire[4], STATUS_OK);
        let standalone = render_markdown_html(md).unwrap();
        assert!(!standalone.contains("frog-bundle-image:"));
        assert!(!standalone.contains("bundle-embed"));
        assert!(!standalone.contains("data-frog-unresolved-link=\"md:"));
    }

    #[test]
    fn markdown_bundle_note_records_full_rich_block_ranges() {
        use crate::frb_model::FrbContentElement;

        let md = concat!(
            "# Ranges\n\n",
            "> First quoted paragraph.\n>\n> **Second quoted paragraph.**\n\n",
            "^quote-span\n\n",
            "Text after the quote.\n\n",
            "- First item ^item-span\n",
            "  - Nested item\n",
            "- Second item\n\n",
            "^list-span\n",
        );
        let MarkdownParseOutcome::Ok(book) = parse_markdown_book(md.as_bytes(), true) else {
            panic!("expected a bundle note");
        };
        let chapter = &book.chapters[0];
        let content = |id: &str| -> Vec<&str> {
            let start = book.link_targets[&format!("#{id}")].1 as usize;
            let end = book.link_targets[&format!("frog-bundle-block-end:{id}")].1 as usize;
            chapter.elements[start..end]
                .iter()
                .filter_map(|element| match element {
                    FrbContentElement::Paragraph { text, .. } => Some(text.text.as_str()),
                    _ => None,
                })
                .collect()
        };
        assert_eq!(
            content("^quote-span"),
            ["First quoted paragraph.", "Second quoted paragraph."]
        );
        let list = content("^list-span");
        assert_eq!(list.len(), 3);
        assert!(list[0].contains("First item"));
        assert!(list[1].contains("Nested item"));
        assert!(list[2].contains("Second item"));
        assert_eq!(content("^item-span"), &list[..2]);
        assert_eq!(
            book.link_targets["frog-bundle-block-end:^list-span"].1 as usize,
            chapter.elements.len()
        );

        let MarkdownParseOutcome::Ok(standalone) = parse_markdown_book_content(md.as_bytes())
        else {
            panic!("expected standalone Markdown");
        };
        assert!(!standalone
            .link_targets
            .contains_key("frog-bundle-block-end:^list-span"));
    }

    #[test]
    fn parse_markdown_content_wire_and_write_md_frb_handle_standard_and_table_fallback() {
        let md = "# Книга 🐸\n\nТекст з **жирним**, *курсивом*, ~~закресленим~~, `кодом`, та [посиланням](#%D0%BA%D0%BD%D0%B8%D0%B3%D0%B0-).\n\n> Цитата\n\n- Пункт 1\n- Пункт 2\n\n---\n";
        let wire = parse_markdown_content_wire(md.as_bytes()).unwrap();
        assert_eq!(&wire[0..4], &TEXT_MAGIC.to_le_bytes());
        assert_eq!(wire[4], STATUS_OK);
        let payload = decode_wire_result(&wire).unwrap();
        assert!(!payload.is_empty());

        // Fragment link resolution matches java.net.URI(href).fragment
        assert_eq!(
            resolve_markdown_fragment_link("#%D0%BA%D0%BD%D0%B8%D0%B3%D0%B0").as_deref(),
            Some("#книга")
        );
        assert_eq!(resolve_markdown_fragment_link("#").as_deref(), Some("#"));
        assert_eq!(
            resolve_markdown_fragment_link("#bad space").as_deref(),
            Some("#bad space")
        );
        assert_eq!(
            resolve_markdown_fragment_link("#bad%ZZ").as_deref(),
            Some("#bad%ZZ")
        );
        assert_eq!(resolve_markdown_fragment_link("https://example.com"), None);

        // GFM table now runs natively via html_mapper with STATUS_OK (0)
        let with_table = "# Table\n\n| A | B |\n| :--- | ---: |\n| **1** | 2 |\n";
        let tbl_wire = parse_markdown_content_wire(with_table.as_bytes()).unwrap();
        assert_eq!(&tbl_wire[0..4], &TEXT_MAGIC.to_le_bytes());
        assert_eq!(tbl_wire[4], STATUS_OK);
        let tbl_payload = decode_wire_result(&tbl_wire).unwrap();
        assert!(!tbl_payload.is_empty());
        let MarkdownParseOutcome::Ok(tbl_book) = parse_markdown_book_content(with_table.as_bytes())
        else {
            panic!("expected native MarkdownParseOutcome::Ok for GFM table");
        };
        assert_eq!(tbl_book.chapters.len(), 1);
        assert_eq!(tbl_book.chapters[0].elements.len(), 2);
        let crate::frb_model::FrbContentElement::Table(ref tbl) = tbl_book.chapters[0].elements[1]
        else {
            panic!("expected Table element");
        };
        assert_eq!(tbl.rows.len(), 2);
        assert!(tbl.rows[0].is_header);
        assert_eq!(tbl.rows[0].cells[0].text.text, "A");
        assert_eq!(tbl.rows[0].cells[1].text.text, "B");
        assert_eq!(tbl.rows[1].cells[0].text.text, "1");
        assert_eq!(tbl.rows[1].cells[1].text.text, "2");
        assert_eq!(
            tbl.rows[1].cells[1].align,
            Some(crate::frb_model::FrbBlockAlign::Right)
        );

        // Link-definition-only Markdown returns ERR_MD_NO_CONTENT
        let empty_html_wire = parse_markdown_content_wire(b"[ref]: https://example.com\n").unwrap();
        assert_eq!(decode_wire_result(&empty_html_wire), Err(ERR_MD_NO_CONTENT));

        // Direct write_md_frb writes valid .frb for both standard docs and GFM tables, and refuses overwrite
        let tmp_dir =
            std::env::temp_dir().join(format!("frogreader-md-frb-test-{}", std::process::id()));
        let _ = std::fs::create_dir_all(&tmp_dir);
        let ok_path = tmp_dir.join("ok.frb");
        let _ = std::fs::remove_file(&ok_path);
        let meta = b"test-md-meta";
        assert_eq!(
            write_md_frb(md.as_bytes(), &ok_path, meta),
            MD_FRB_STATUS_OK
        );
        assert!(ok_path.is_file());
        // Must refuse existing file
        assert_eq!(
            write_md_frb(md.as_bytes(), &ok_path, meta),
            MD_FRB_STATUS_ERR
        );
        // Verify FRB container opens cleanly
        let mut reader = crate::frb::Reader::open(&ok_path, meta).unwrap();
        assert_eq!(reader.index().len(), 5);
        assert!(!reader.read_block_bytes(0).unwrap().is_empty());
        assert!(!reader.read_block_bytes(1).unwrap().is_empty());
        assert!(!reader.read_block_bytes(2).unwrap().is_empty());

        let tbl_path = tmp_dir.join("table.frb");
        let _ = std::fs::remove_file(&tbl_path);
        assert_eq!(
            write_md_frb(with_table.as_bytes(), &tbl_path, meta),
            MD_FRB_STATUS_OK
        );
        assert!(tbl_path.is_file());
        let mut tbl_reader = crate::frb::Reader::open(&tbl_path, meta).unwrap();
        assert_eq!(tbl_reader.index().len(), 5);
        assert!(!tbl_reader.read_block_bytes(2).unwrap().is_empty());
        let _ = std::fs::remove_dir_all(&tmp_dir);
    }
}
