//! Finds the encoding of a text file and turns it into clean Unicode.

use chardetng::{EncodingDetector, Iso2022JpDetection, Utf8Detection};
use encoding_rs::{Encoding, UTF_16BE, UTF_16LE, WINDOWS_1251};

pub(crate) const MAX_TEXT_BYTES: usize = 64 * 1024 * 1024;
/// The file is judged by stretches of this size, so one damaged spot spoils one vote.
const STRETCH_BYTES: usize = 16 * 1024;
/// Enough votes to tell encodings apart without scoring every byte of a long novel.
const MAX_VOTES: usize = 24;
const UTF16_SAMPLE_BYTES: usize = 64 * 1024;
/// Below this many non-ASCII bytes the statistics are too thin to overrule Cyrillic.
const THIN_SAMPLE: usize = 48;

pub(crate) const ERR_BINARY: &str = "The file contains binary data, not readable text.";
pub(crate) const ERR_EMPTY: &str = "The text document is empty.";

pub(super) fn too_large() -> String {
    format!("The text file is larger than {} MB.", MAX_TEXT_BYTES >> 20)
}

/// Decodes a text file of any common encoding. Damaged spots become replacement
/// characters instead of refusing the whole book; only files that are not text at
/// all, or hold nothing to read, are rejected.
pub(crate) fn decode_text(bytes: &[u8]) -> Result<String, String> {
    if bytes.len() > MAX_TEXT_BYTES {
        return Err(too_large());
    }
    clean(decode(bytes))
}

fn decode(bytes: &[u8]) -> String {
    // UTF-32LE and UTF-16LE share their first two bytes.
    if let Some(rest) = bytes.strip_prefix(b"\xff\xfe\x00\x00") {
        return crate::chapter_charset::decode_utf32(rest, true);
    }
    if let Some(rest) = bytes.strip_prefix(b"\x00\x00\xfe\xff") {
        return crate::chapter_charset::decode_utf32(rest, false);
    }
    if let Some((encoding, size)) = Encoding::for_bom(bytes) {
        return decode_as(encoding, &bytes[size..]);
    }
    if let Ok(text) = std::str::from_utf8(bytes) {
        // ASCII with NULs is UTF-16 whose byte order mark was lost.
        if let Some(encoding) = unmarked_utf16(bytes) {
            return decode_as(encoding, bytes);
        }
        if !bytes.contains(&0x1b) {
            return text.to_owned();
        }
    }
    if let Some(encoding) = unmarked_utf16(bytes) {
        return decode_as(encoding, bytes);
    }
    if is_damaged_utf8(bytes) {
        return String::from_utf8_lossy(bytes).into_owned();
    }
    decode_as(legacy_encoding(bytes), bytes)
}

fn decode_as(encoding: &'static Encoding, bytes: &[u8]) -> String {
    encoding.decode_without_bom_handling(bytes).0.into_owned()
}

/// Spaces and line ends show which half of each pair comes first.
fn unmarked_utf16(bytes: &[u8]) -> Option<&'static Encoding> {
    let sample = &bytes[..bytes.len().min(UTF16_SAMPLE_BYTES) & !1];
    let mut little = 0_usize;
    let mut big = 0_usize;
    let mut plain = 0_usize;
    for pair in sample.chunks_exact(2) {
        match pair {
            [b' ' | b'\n' | b'\r', 0] => little += 1,
            [0, b' ' | b'\n' | b'\r'] => big += 1,
            _ => plain += usize::from(pair.iter().all(|byte| (b' '..=b'~').contains(byte))),
        }
    }
    let (found, other, encoding) = if little > big {
        (little, big, UTF_16LE)
    } else {
        (big, little, UTF_16BE)
    };
    // Pairs of printable ASCII are ordinary text with a stray NUL in it.
    if found == 0 || other * 4 > found || plain * 20 > sample.len() / 2 * 13 {
        return None;
    }
    let (text, _) = encoding.decode_without_bom_handling(sample);
    let broken = text
        .chars()
        .filter(|&ch| is_control(ch) || ch == '\u{fffd}')
        .count();
    (broken * 100 <= text.chars().count()).then_some(encoding)
}

/// UTF-8 with a few bad bytes: a cut download or two files glued together.
/// In legacy text multibyte UTF-8 sequences appear only by accident.
fn is_damaged_utf8(bytes: &[u8]) -> bool {
    let mut good = 0_usize;
    let mut bad = 0_usize;
    for chunk in bytes.utf8_chunks() {
        good += chunk.valid().chars().filter(|ch| !ch.is_ascii()).count();
        bad += usize::from(!chunk.invalid().is_empty());
    }
    good > bad * 20
}

fn legacy_encoding(bytes: &[u8]) -> &'static Encoding {
    let stretches: Vec<&[u8]> = stretches(bytes).filter(|it| !is_plain_ascii(it)).collect();
    let mut votes: Vec<(&'static Encoding, usize)> = Vec::new();
    for stretch in stretches.iter().step_by(stretches.len() / MAX_VOTES + 1) {
        let mut detector = EncodingDetector::new(Iso2022JpDetection::Allow);
        // Never the "last" chunk: a character cut by the end of the file is no evidence.
        detector.feed(stretch, false);
        let guess = detector.guess(None, Utf8Detection::Deny);
        match votes.iter_mut().find(|(encoding, _)| *encoding == guess) {
            Some((_, count)) => *count += 1,
            None => votes.push((guess, 1)),
        }
    }
    let high = bytes
        .iter()
        .filter(|byte| !byte.is_ascii())
        .take(THIN_SAMPLE + 1)
        .count();
    if high <= THIN_SAMPLE && reads_as_cyrillic(bytes) {
        return WINDOWS_1251;
    }
    votes
        .into_iter()
        .max_by_key(|(_, count)| *count)
        .map_or(WINDOWS_1251, |(encoding, _)| encoding)
}

/// Pieces that end with a line, because a multibyte character never spans two lines.
fn stretches(bytes: &[u8]) -> impl Iterator<Item = &[u8]> {
    let mut rest = bytes;
    std::iter::from_fn(move || {
        if rest.is_empty() {
            return None;
        }
        let from = rest.len().min(STRETCH_BYTES);
        let search = &rest[from..rest.len().min(STRETCH_BYTES * 2)];
        let end = from + memchr::memchr(b'\n', search).map_or(search.len(), |at| at + 1);
        let (stretch, tail) = rest.split_at(end);
        rest = tail;
        Some(stretch)
    })
}

fn is_plain_ascii(bytes: &[u8]) -> bool {
    bytes.is_ascii() && !bytes.contains(&0x1b)
}

/// Short Russian notes: lowercase Windows-1251 words with an optional capital first.
fn reads_as_cyrillic(sample: &[u8]) -> bool {
    let (text, had_errors) = WINDOWS_1251.decode_without_bom_handling(sample);
    let mut words = 0_usize;
    let mut odd = 0_usize;
    for word in text.split(|ch: char| !ch.is_alphabetic()) {
        if word.is_ascii() {
            continue;
        }
        words += 1;
        let natural = word
            .chars()
            .all(|ch| ('А'..='ё').contains(&ch) || "ІіЇїЄєҐґЁ".contains(ch))
            && (word.chars().skip(1).all(char::is_lowercase)
                || word.chars().all(char::is_uppercase));
        odd += usize::from(!natural);
    }
    !had_errors && words > 0 && odd * 5 <= words
}

fn is_control(ch: char) -> bool {
    ch.is_control()
        && !matches!(
            ch,
            '\n' | '\r' | '\t' | '\u{000b}' | '\u{000c}' | '\u{0085}'
        )
}

/// Rejects binary files, drops stray control characters and leaves `\n` as the only line end.
fn clean(input: String) -> Result<String, String> {
    let mut total = 0_usize;
    let mut controls = 0_usize;
    let mut blank = true;
    let mut plain = true;
    for ch in input.chars() {
        total += 1;
        // Ctrl+Z closes DOS files.
        if is_control(ch) && ch != '\u{001a}' {
            controls += 1;
        }
        blank &= is_blank(ch);
        plain &= (!ch.is_control() || matches!(ch, '\n' | '\t'))
            && !matches!(ch, '\u{feff}' | '\u{2028}' | '\u{2029}');
    }
    if controls * 100 > total {
        return Err(ERR_BINARY.into());
    }
    if blank {
        return Err(ERR_EMPTY.into());
    }
    if plain {
        return Ok(input);
    }
    let mut out = String::with_capacity(input.len());
    let mut chars = input.chars().peekable();
    while let Some(ch) = chars.next() {
        match ch {
            '\r' => {
                chars.next_if_eq(&'\n');
                out.push('\n');
            }
            '\u{000b}' | '\u{000c}' | '\u{0085}' | '\u{2028}' | '\u{2029}' => out.push('\n'),
            '\u{feff}' => {}
            _ if is_control(ch) => {}
            _ => out.push(ch),
        }
    }
    Ok(out)
}

/// Nothing to see: white space, and the invisible marks files carry around it.
pub(super) fn is_blank(ch: char) -> bool {
    ch.is_whitespace() || ch.is_control() || matches!(ch, '\u{feff}' | '\u{200b}' | '\u{2060}')
}
