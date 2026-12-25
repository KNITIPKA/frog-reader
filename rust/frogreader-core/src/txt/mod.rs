//! Plain text books: raw bytes in, a complete book model out.
//!
//! A TXT file states neither its encoding nor its structure, so both are read
//! from the text itself: [`decode`] finds the encoding, [`layout`] decides what a
//! line means in this file, [`headings`] finds its chapters.

pub(crate) mod decode;
mod headings;
mod layout;

use crate::frb_model::{
    FrbAnnotatedString, FrbBlockStyle, FrbBookContent, FrbChapter, FrbContentElement,
    FrbNavigationEntry, FrbNavigationTarget, FrbParagraphStyle,
};
use layout::Block;
use std::path::Path;

/// The reader loads chapters around the open page, so a book without chapters is cut
/// into stretches of about a thousand pages that carry no title.
const MAX_CHAPTER_BYTES: usize = 1024 * 1024;

/// Reads the file here rather than in the JVM, whose heap is too small for the longest books.
fn read(path: &Path) -> Result<Vec<u8>, String> {
    let size = std::fs::metadata(path)
        .map_err(|error| error.to_string())?
        .len();
    if size > decode::MAX_TEXT_BYTES as u64 {
        return Err(decode::too_large());
    }
    std::fs::read(path).map_err(|error| error.to_string())
}

/// Parses a TXT file. `language` replaces the guess when the caller knows better.
fn parse(bytes: Vec<u8>, language: Option<&str>) -> Result<FrbBookContent, String> {
    let text = decode::decode_text(&bytes)?;
    drop(bytes);
    let blocks = layout::blocks(&text);
    drop(text);

    let mut sampler = crate::language::LanguageSampler::default();
    for block in &blocks {
        if sampler.is_full() {
            break;
        }
        if let Some(text) = block.text() {
            sampler.observe(text);
        }
    }
    let language = language
        .filter(|tag| !tag.is_empty())
        .or(sampler.finish())
        .map(str::to_owned);

    let mut chapters: Vec<FrbChapter> = Vec::new();
    let mut navigation = Vec::new();
    let mut after_heading = false;
    let mut chapter_bytes = 0;
    for block in blocks {
        let heading = match &block {
            Block::Heading { text, depth } => Some((text.clone(), *depth)),
            _ => None,
        };
        // A part and its first chapter share a page instead of leaving one almost empty.
        let starts = chapters.is_empty() || (heading.is_some() && !after_heading);
        let depth = match (&heading, chapters.last()) {
            (Some((_, depth)), _) => *depth,
            (None, chapter) => chapter.map_or(0, |it| it.depth),
        };
        if starts || (chapter_bytes > MAX_CHAPTER_BYTES && !matches!(block, Block::Gap)) {
            chapter_bytes = 0;
            chapters.push(FrbChapter {
                title: heading.as_ref().map(|(title, _)| title.clone()),
                elements: Vec::new(),
                depth,
                publisher_boxes: Vec::new(),
            });
        }
        let chapter_index = chapters.len() as i32 - 1;
        let chapter = chapters.last_mut().expect("a chapter was just added");
        after_heading = heading.is_some();
        chapter_bytes += block.text().map_or(0, str::len);
        if let Some((title, depth)) = heading {
            navigation.push(FrbNavigationEntry {
                title,
                depth,
                target: FrbNavigationTarget::ReadingOrder {
                    chapter_index,
                    element_index: chapter.elements.len() as i32,
                },
            });
        }
        chapter.elements.push(element(block));
    }
    Ok(FrbBookContent {
        chapters,
        navigation,
        language,
        ..FrbBookContent::default()
    })
}

fn element(block: Block) -> FrbContentElement {
    match block {
        Block::Heading { text, depth } => FrbContentElement::Heading {
            styled_text: FrbAnnotatedString::plain(text),
            level: depth + 2,
            block: None,
        },
        Block::Paragraph(text) => FrbContentElement::Paragraph {
            text: FrbAnnotatedString::plain(text),
            style: FrbParagraphStyle::Normal,
            block: None,
        },
        // Verse, lists and notes keep the line starts their author typed.
        Block::Lines(text) => FrbContentElement::Paragraph {
            text: FrbAnnotatedString::plain(text),
            style: FrbParagraphStyle::Normal,
            block: Some(Box::new(FrbBlockStyle {
                first_line_indent: Some(false),
                ..FrbBlockStyle::default()
            })),
        },
        Block::Gap => FrbContentElement::Spacer { height_em: 1.0 },
    }
}

/// An empty `TXT1` envelope when the file is readable text, or the reason it is not.
pub(crate) fn check_wire(source: &Path) -> Option<Vec<u8>> {
    match read(source).and_then(|bytes| decode::decode_text(&bytes)) {
        Ok(_) => crate::text_book::encode_ok_bytes(&[]),
        Err(message) => Some(crate::text_book::encode_error_wire(&message)),
    }
}

/// The parsed book, encoded for `FrbModelCodec` inside the `TXT1` envelope.
pub(crate) fn parse_wire(source: &Path) -> Option<Vec<u8>> {
    match read(source).and_then(|bytes| parse(bytes, None)) {
        Ok(content) => {
            crate::text_book::encode_ok_bytes(&crate::frb_model::encode_book_content(&content))
        }
        Err(message) => Some(crate::text_book::encode_error_wire(&message)),
    }
}

/// Parses a TXT file straight into a complete `.frb` container.
pub(crate) fn write_frb(
    source: &Path,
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
    let content = parse(read(source)?, language)?;
    if let Some(parent) = dest_path.parent().filter(|it| !it.as_os_str().is_empty()) {
        std::fs::create_dir_all(parent).map_err(|error| error.to_string())?;
    }
    crate::frb_model::write_book_frb(
        &content,
        dest_path,
        source_metadata,
        crate::frb::MAX_FILE_BYTES,
    )
    .inspect_err(|_| {
        let _ = std::fs::remove_file(dest_path);
    })
}

#[cfg(test)]
mod tests;
