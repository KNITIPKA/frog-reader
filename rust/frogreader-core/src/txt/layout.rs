//! Decides what the lines of a text file mean.
//!
//! Three habits cover nearly every file. Books from Project Gutenberg wrap each
//! paragraph at a fixed width and part paragraphs with blank lines. Web novels and
//! word processor exports put a whole paragraph on each line. Verse, lists and
//! notes are neither, and keep the lines their author typed.

use super::decode::is_blank;
use super::headings::{self, Kind};
use std::collections::HashSet;

#[derive(Debug, PartialEq, Eq)]
pub(super) enum Block {
    Heading {
        text: String,
        depth: i32,
    },
    Paragraph(String),
    /// Text whose own line breaks matter.
    Lines(String),
    /// A scene break: a blank line where paragraphs normally have none.
    Gap,
}

impl Block {
    pub(super) fn text(&self) -> Option<&str> {
        match self {
            Self::Heading { text, .. } | Self::Paragraph(text) | Self::Lines(text) => Some(text),
            Self::Gap => None,
        }
    }
}

/// A block is laid out and drawn whole, so none may grow with the book.
const MAX_PARAGRAPH: usize = 6_000;
const PIECE: usize = 1_800;
const MAX_LINES: usize = 40;
const MAX_LINES_CHARS: usize = 2_400;
const MAX_HEADINGS: usize = 20_000;

struct Line<'a> {
    /// As typed, without trailing white space.
    raw: &'a str,
    body: &'a str,
    width: usize,
    indent: usize,
    after_blank: bool,
    heading: Option<i32>,
}

#[derive(Clone, Copy)]
enum Habit {
    /// Lines are cut at `width` columns; `hyphens` says words are cut too.
    Wrapped {
        width: usize,
        hyphens: bool,
    },
    /// `gaps` says a blank line is rare enough to mean something.
    LinePerParagraph {
        gaps: bool,
    },
    AsTyped,
}

pub(super) fn blocks(text: &str) -> Vec<Block> {
    let mut lines = split_lines(text);
    let habit = habit(&lines);
    mark_headings(&mut lines, matches!(habit, Habit::Wrapped { .. }));

    let mut out = Vec::new();
    let mut start = 0;
    while start < lines.len() {
        let line = &lines[start];
        if let Some(depth) = line.heading {
            out.push(Block::Heading {
                text: line.body.to_owned(),
                depth,
            });
            start += 1;
            continue;
        }
        let mut end = start + 1;
        while end < lines.len() && !lines[end].after_blank && lines[end].heading.is_none() {
            end += 1;
        }
        if line.after_blank && needs_gap(habit, &out, &lines[start..end]) {
            out.push(Block::Gap);
        }
        group(&lines[start..end], habit, &mut out);
        start = end;
    }
    out
}

fn split_lines(text: &str) -> Vec<Line<'_>> {
    let mut lines = Vec::new();
    let mut after_blank = true;
    for line in text.split('\n') {
        let raw = line.trim_end_matches(is_blank);
        let body = raw.trim_start_matches(is_blank);
        if body.is_empty() {
            after_blank = true;
            continue;
        }
        lines.push(Line {
            raw,
            body,
            width: display_width(body),
            indent: display_width(&raw[..raw.len() - body.len()]),
            after_blank,
            heading: None,
        });
        after_blank = false;
    }
    lines
}

fn habit(lines: &[Line]) -> Habit {
    // A line that runs straight into the next one shows how this file breaks lines.
    let pairs = || lines.windows(2).filter(|pair| !pair[1].after_blank);
    let joined = pairs().count();
    if joined == 0 {
        return Habit::LinePerParagraph { gaps: false };
    }
    if let Some(wrapped) = wrapped(lines, joined) {
        return wrapped;
    }
    let complete = pairs()
        .filter(|pair| ends_sentence(pair[0].body) || pair[1].indent > 0)
        .count();
    if complete * 2 >= joined {
        let parted = lines.len() - 1 - joined;
        Habit::LinePerParagraph {
            gaps: parted * 4 <= lines.len(),
        }
    } else {
        Habit::AsTyped
    }
}

fn wrapped(lines: &[Line], joined: usize) -> Option<Habit> {
    let mut widths: Vec<usize> = lines.iter().map(|line| line.width).collect();
    widths.sort_unstable();
    let width = widths[widths.len() * 9 / 10];
    let overlong = widths
        .iter()
        .rev()
        .take_while(|&&it| it * 10 > width * 13)
        .count();
    if joined < 3 || !(30..=160).contains(&width) || overlong * 50 > lines.len() {
        return None;
    }
    let mut full = 0_usize;
    let mut unfinished = 0_usize;
    let mut cased = 0_usize;
    let mut lower = 0_usize;
    let mut cut_words = 0_usize;
    for pair in lines.windows(2).filter(|pair| !pair[1].after_blank) {
        if pair[0].width * 4 < width * 3 {
            continue;
        }
        full += 1;
        unfinished += usize::from(!ends_sentence(pair[0].body));
        cut_words += usize::from(cuts_word(pair[0].body, pair[1].body));
        if let Some(first) = pair[1].body.chars().find(|ch| ch.is_alphabetic()) {
            cased += usize::from(first.is_lowercase() || first.is_uppercase());
            lower += usize::from(first.is_lowercase());
        }
    }
    // Each line of verse starts with a capital; a wrapped sentence rarely does.
    let is_prose = lower * 2 >= cased;
    (full * 10 >= joined * 6 && unfinished * 10 >= full * 6 && is_prose).then_some(Habit::Wrapped {
        width,
        hyphens: cut_words * 25 >= full,
    })
}

fn group(lines: &[Line], habit: Habit, out: &mut Vec<Block>) {
    match habit {
        Habit::LinePerParagraph { .. } => {
            for line in lines {
                push_paragraph(line.body, out);
            }
        }
        Habit::Wrapped { width, hyphens } if lines.len() > 1 => {
            let short = lines[..lines.len() - 1]
                .iter()
                .filter(|line| line.width * 10 < width * 7)
                .count();
            if short * 2 > lines.len() - 1 {
                push_lines(lines, out);
            } else {
                unwrap(lines, width, hyphens, out);
            }
        }
        _ if lines.len() == 1 => push_paragraph(lines[0].raw, out),
        _ => {
            let chars: usize = lines.iter().map(|line| line.width).sum();
            // Long unpunctuated lines by the hundred are still paragraphs.
            if lines.len() > MAX_LINES && chars / lines.len() > 60 {
                for line in lines {
                    push_paragraph(line.body, out);
                }
            } else {
                push_lines(lines, out);
            }
        }
    }
}

/// Joins wrapped lines back into the paragraphs they were cut from.
fn unwrap(lines: &[Line], width: usize, hyphens: bool, out: &mut Vec<Block>) {
    let margin = lines.iter().map(|line| line.indent).min().unwrap_or(0);
    let mut paragraph = String::new();
    for (index, line) in lines.iter().enumerate() {
        if index > 0 {
            let previous = &lines[index - 1];
            let finished = ends_sentence(previous.body);
            let starts = line.indent > margin
                || (finished && (previous.width * 4 < width * 3 || starts_speech(line.body)));
            if starts {
                push_paragraph(&paragraph, out);
                paragraph.clear();
            } else if hyphens && cuts_word(previous.body, line.body) {
                paragraph.pop();
            } else if needs_space(previous.body, line.body) {
                paragraph.push(' ');
            }
        }
        paragraph.push_str(line.body);
    }
    push_paragraph(&paragraph, out);
}

fn push_paragraph(text: &str, out: &mut Vec<Block>) {
    let mut rest = text;
    while rest.len() > MAX_PARAGRAPH && rest.chars().count() > MAX_PARAGRAPH / 2 {
        let cut = break_point(rest);
        out.push(Block::Paragraph(rest[..cut].trim_end().to_owned()));
        rest = rest[cut..].trim_start();
    }
    if !rest.is_empty() {
        out.push(Block::Paragraph(rest.to_owned()));
    }
}

/// The end of a sentence near [`PIECE`] characters, or else of a word.
fn break_point(text: &str) -> usize {
    let mut word = None;
    let mut after_sentence = false;
    for (count, (at, ch)) in text.char_indices().enumerate() {
        if count >= PIECE * 2 {
            return word.unwrap_or(at);
        }
        if count >= PIECE {
            if after_sentence && !is_closing(ch) && (ch.is_whitespace() || is_wide(ch)) {
                return at;
            }
            if ch.is_whitespace() {
                word = Some(at);
            }
        }
        after_sentence = is_terminal(ch) || (after_sentence && is_closing(ch));
    }
    text.len()
}

fn push_lines(lines: &[Line], out: &mut Vec<Block>) {
    let mut text = String::new();
    let mut count = 0;
    for line in lines {
        if count > 0 && (count == MAX_LINES || text.len() + line.raw.len() > MAX_LINES_CHARS) {
            out.push(Block::Lines(std::mem::take(&mut text)));
            count = 0;
        }
        if line.raw.len() > MAX_PARAGRAPH {
            push_paragraph(line.body, out);
            continue;
        }
        if count > 0 {
            text.push('\n');
        }
        text.push_str(line.raw);
        count += 1;
    }
    if count > 0 {
        out.push(Block::Lines(text));
    }
}

fn needs_gap(habit: Habit, out: &[Block], lines: &[Line]) -> bool {
    match (out.last(), habit) {
        (None | Some(Block::Heading { .. } | Block::Gap), _) => false,
        (_, Habit::LinePerParagraph { gaps }) => gaps,
        // Stanzas run together without a blank line between them.
        (Some(Block::Lines(_)), Habit::AsTyped) => lines.len() > 1,
        _ => false,
    }
}

fn mark_headings(lines: &mut [Line], alone: bool) {
    let mut found: Vec<(usize, Kind)> = Vec::new();
    for index in 0..lines.len() {
        let stands_alone =
            lines[index].after_blank && lines.get(index + 1).is_none_or(|next| next.after_blank);
        if alone && !stands_alone {
            continue;
        }
        if let Some(kind) = headings::classify(lines[index].body) {
            found.push((index, kind));
        }
    }
    drop_contents_lists(lines, &mut found);
    let numbered = found
        .iter()
        .filter(|(_, kind)| *kind != Kind::Unnumbered)
        .count();
    if numbered < 2 || found.len() * 3 > lines.len() || found.len() > MAX_HEADINGS {
        return;
    }
    let nested = found.iter().any(|(_, kind)| *kind == Kind::Part)
        && found.iter().any(|(_, kind)| *kind == Kind::Chapter);
    for (index, kind) in found {
        lines[index].heading = Some(i32::from(nested && kind != Kind::Part));
    }
}

/// Titles in a row with no text between them are a table of contents. The real first
/// chapter may follow it directly, and is then recognized as a repeat.
fn drop_contents_lists(lines: &[Line], found: &mut Vec<(usize, Kind)>) {
    let mut kept = Vec::with_capacity(found.len());
    for run in found.chunk_by(|a, b| b.0 == a.0 + 1) {
        if run.len() < 4 {
            kept.extend_from_slice(run);
            continue;
        }
        let mut seen = HashSet::new();
        let repeats: Vec<bool> = run
            .iter()
            .map(|(index, _)| !seen.insert(headings::title(lines[*index].body)))
            .collect();
        let real = repeats.iter().rev().take_while(|&&it| it).count();
        kept.extend_from_slice(&run[run.len() - real.min(3)..]);
    }
    *found = kept;
}

fn cuts_word(line: &str, next: &str) -> bool {
    let mut end = line.chars().rev();
    end.next() == Some('-')
        && end.next().is_some_and(char::is_alphabetic)
        && next.starts_with(char::is_lowercase)
}

fn needs_space(line: &str, next: &str) -> bool {
    let (Some(last), Some(first)) = (line.chars().next_back(), next.chars().next()) else {
        return false;
    };
    let dash = last == '-' && !line.ends_with(" -");
    !dash && !runs_together(last) && !runs_together(first)
}

fn starts_speech(line: &str) -> bool {
    line.starts_with(['—', '–', '―', '“', '"', '«', '„', '「', '『']) || line.starts_with("- ")
}

fn ends_sentence(line: &str) -> bool {
    line.trim_end_matches(is_closing).ends_with(is_terminal)
        || line.ends_with(['”', '"', '」', '』', '»'])
}

fn is_terminal(ch: char) -> bool {
    matches!(
        ch,
        '.' | '!' | '?' | '…' | ':' | '。' | '！' | '？' | '：' | '．' | '؟' | '۔' | '।'
    )
}

fn is_closing(ch: char) -> bool {
    matches!(
        ch,
        '”' | '’'
            | '"'
            | '\''
            | '»'
            | '“'
            | ')'
            | ']'
            | '」'
            | '』'
            | '）'
            | '】'
            | '》'
            | '*'
            | '_'
    )
}

fn is_hangul(ch: char) -> bool {
    matches!(ch, '\u{1100}'..='\u{11FF}' | '\u{3130}'..='\u{318F}' | '\u{AC00}'..='\u{D7AF}')
}

/// Chinese and Japanese put no spaces between words; Korean does.
fn runs_together(ch: char) -> bool {
    is_wide(ch) && !is_hangul(ch)
}

/// East Asian characters take two columns.
fn is_wide(ch: char) -> bool {
    matches!(ch, '\u{2E80}'..='\u{9FFF}' | '\u{AC00}'..='\u{D7AF}' | '\u{F900}'..='\u{FAFF}'
        | '\u{FE30}'..='\u{FE4F}' | '\u{FF00}'..='\u{FF60}' | '\u{20000}'..='\u{3FFFF}')
}

pub(super) fn display_width(text: &str) -> usize {
    text.chars()
        .map(|ch| {
            if ch == '\t' {
                4
            } else {
                1 + usize::from(is_wide(ch))
            }
        })
        .sum()
}
