//! Fence-, inline-code-, and math-aware Markdown prepass for Obsidian Flavored Markdown.
//!
//! Runs before `comrak::parse_document` to:
//! 1. Leave YAML frontmatter, fenced code blocks, inline code spans, and `$`/`$$`
//!    math untouched.
//! 2. Strip Obsidian inline (`%%...%%`) and multiline (`%%\n...\n%%`) comments.
//! 3. Desugar Obsidian inline footnotes (`^[footnote text]`) with balanced
//!    bracket/code tracking into standard `[^__inline_N]` references + appended
//!    definitions so `comrak`'s footnotes engine handles them natively.
//! 4. Escape isolated single tildes (`H~2~O` -> `H\~2\~O`) so GFM strikethrough
//!    only matches Obsidian's double-tilde `~~strike~~`.
//! 5. Preserve escaped pipes inside wikilinks in tables (`[[Note\|Alias]]`) while
//!    normalizing stray `\|` inside non-table wikilinks.

use std::collections::HashSet;

/// Result of running the OFM prepass on a Markdown document.
#[derive(Debug, Clone)]
pub(crate) struct PrepassOutput {
    pub markdown: String,
    #[allow(dead_code)]
    pub inline_footnote_count: usize,
}

#[derive(Clone, Copy, Debug)]
struct FenceState {
    ch: u8,
    len: usize,
}

/// Runs the Obsidian Markdown prepass on normalized (`\n`) Markdown text.
pub(crate) fn run_prepass(input: &str) -> PrepassOutput {
    prepass(input, false)
}

/// A footnote inside a footnote stays plain text, as in Obsidian: following it any deeper would
/// let a few kilobytes of `^[^[^[` exhaust the stack.
fn prepass(input: &str, in_footnote: bool) -> PrepassOutput {
    let mut out = String::with_capacity(input.len());
    let mut inline_footnotes: Vec<String> = Vec::new();

    let bytes = input.as_bytes();
    let len = bytes.len();
    let mut i = 0usize;

    // 1. Pass leading YAML frontmatter verbatim.
    if let Some(fm_end) = leading_frontmatter_end(input) {
        out.push_str(&input[..fm_end]);
        i = fm_end;
    }

    let mut fence: Option<FenceState> = None;
    let mut in_math_block = false;
    let mut at_line_start = true;
    let mut open_brackets = OpenBrackets::default();
    // No wikilink that begins before this place has an end.
    let mut no_wikilink_before = 0usize;

    while i < len {
        // Handle line-start constructs: fenced code, display math blocks, multiline `%%`.
        if at_line_start {
            let line_end = find_line_end(bytes, i);
            let line = &input[i..line_end];
            let has_nl = line_end < len && bytes[line_end] == b'\n';
            let next_line_pos = if has_nl { line_end + 1 } else { line_end };

            if let Some(f) = fence {
                out.push_str(line);
                if has_nl {
                    out.push('\n');
                }
                if is_closing_fence(line, f) {
                    fence = None;
                }
                i = next_line_pos;
                at_line_start = true;
                continue;
            }

            if in_math_block {
                out.push_str(line);
                if has_nl {
                    out.push('\n');
                }
                if is_standalone_math_fence(line) {
                    in_math_block = false;
                }
                i = next_line_pos;
                at_line_start = true;
                continue;
            }

            if let Some(opened) = parse_opening_fence(line) {
                fence = Some(opened);
                out.push_str(line);
                if has_nl {
                    out.push('\n');
                }
                i = next_line_pos;
                at_line_start = true;
                continue;
            }

            if is_standalone_math_fence(line) {
                in_math_block = true;
                out.push_str(line);
                if has_nl {
                    out.push('\n');
                }
                i = next_line_pos;
                at_line_start = true;
                continue;
            }

            // Standalone block comment starting on this line (`%%` with only optional ws).
            let trimmed_line = strip_blockquote_prefixes(line).trim();
            if trimmed_line == "%%" {
                // Skip until matching closing `%%` (or EOF).
                if let Some(close_pos) = find_closing_ofm_comment(input, next_line_pos) {
                    let after_close = close_pos + 2;
                    // Consume trailing spaces and single newline after closing `%%` if it ends the line.
                    let close_line_end = find_line_end(bytes, after_close);
                    if input[after_close..close_line_end].trim().is_empty() {
                        i = if close_line_end < len && bytes[close_line_end] == b'\n' {
                            close_line_end + 1
                        } else {
                            close_line_end
                        };
                    } else {
                        i = after_close;
                    }
                    at_line_start = true;
                    continue;
                } else {
                    // Unclosed comment swallows to EOF (Obsidian behavior).
                    break;
                }
            }
        }

        // Inline scanning within a normal (non-fenced, non-math-block) line.
        let b = bytes[i];

        if b == b'\n' {
            out.push('\n');
            i += 1;
            at_line_start = true;
            continue;
        }

        at_line_start = false;

        // Backslash escape: keep `\x` intact (except handle `\|` only when needed).
        if b == b'\\' && i + 1 < len {
            let next_ch = input[i + 1..].chars().next().unwrap();
            out.push('\\');
            out.push(next_ch);
            i += 1 + next_ch.len_utf8();
            if next_ch == '\n' {
                at_line_start = true;
            }
            continue;
        }

        // Inline code span: `` `+ ... `+ `` copied verbatim.
        if b == b'`' {
            let tick_len = count_consecutive(bytes, i, b'`');
            if let Some(close_end) = find_inline_code_end(bytes, i + tick_len, tick_len) {
                let slice = &input[i..close_end];
                out.push_str(slice);
                at_line_start = slice.ends_with('\n');
                i = close_end;
            } else {
                out.push_str(&input[i..i + tick_len]);
                i += tick_len;
            }
            continue;
        }

        // Inline display math `$$...$$` or inline math `$...$` copied verbatim.
        if b == b'$' {
            if i + 1 < len && bytes[i + 1] == b'$' {
                if let Some(close_end) = find_inline_double_dollar_end(bytes, i + 2) {
                    let slice = &input[i..close_end];
                    out.push_str(slice);
                    at_line_start = slice.ends_with('\n');
                    i = close_end;
                    continue;
                }
            } else if let Some(close_end) = find_inline_single_dollar_end(input, i) {
                out.push_str(&input[i..close_end]);
                i = close_end;
                continue;
            }
            out.push('$');
            i += 1;
            continue;
        }

        // Obsidian comment `%%...%%` (inline or spanning lines).
        if b == b'%' && i + 1 < len && bytes[i + 1] == b'%' {
            if let Some(close_pos) = find_closing_ofm_comment(input, i + 2) {
                i = close_pos + 2;
                // If closing `%%` was immediately followed by newline after a multiline skip,
                // keep `at_line_start` false so following text stays on its line.
                continue;
            } else {
                break;
            }
        }

        // Obsidian inline footnote `^[...]`.
        if b == b'^' && !in_footnote && i + 1 < len && bytes[i + 1] == b'[' {
            // Ensure this is NOT `[^ref]` (where `[` immediately precedes `^`).
            let preceded_by_bracket = i > 0 && bytes[i - 1] == b'[';
            if !preceded_by_bracket {
                if let Some((content, end_pos)) =
                    scan_inline_footnote(input, i + 2, &mut open_brackets)
                {
                    let idx = inline_footnotes.len() + 1;
                    // The text of a footnote has comments and single tildes of its own.
                    let cleaned = prepass(&content, true).markdown;
                    inline_footnotes.push(cleaned);
                    out.push_str("[^__inline_");
                    out.push_str(&idx.to_string());
                    out.push(']');
                    i = end_pos;
                    continue;
                }
            }
            out.push('^');
            i += 1;
            continue;
        }

        // Wikilink / embed `[[...]]`: protect interior from single-tilde escaping,
        // and keep `\|` intact on table lines (so comrak's table parser splits cells
        // accurately and unescapes `\|` -> `|`).
        if b == b'[' && i + 1 < len && bytes[i + 1] == b'[' && i + 2 >= no_wikilink_before {
            match find_wikilink_end(input, i + 2) {
                Ok(close_end) => {
                    out.push_str(&input[i..close_end]);
                    i = close_end;
                    continue;
                }
                Err(gave_up) => no_wikilink_before = gave_up,
            }
        }

        // Lone single tilde `~` (not `~~`): escape to `\~` so `H~2~O` stays literal
        // when GFM `strikethrough` is enabled.
        if b == b'~' {
            let tilde_len = count_consecutive(bytes, i, b'~');
            if tilde_len == 1 {
                out.push_str("\\~");
                i += 1;
            } else {
                out.push_str(&input[i..i + tilde_len]);
                i += tilde_len;
            }
            continue;
        }

        // Regular UTF-8 character.
        let ch = input[i..].chars().next().unwrap();
        out.push(ch);
        i += ch.len_utf8();
    }

    // Append desugared inline footnote definitions so comrak handles them natively.
    if !inline_footnotes.is_empty() {
        if !out.ends_with('\n') {
            out.push('\n');
        }
        out.push('\n');
        for (idx, body) in inline_footnotes.iter().enumerate() {
            out.push_str("[^__inline_");
            out.push_str(&(idx + 1).to_string());
            out.push_str("]: ");
            let mut first = true;
            for line in body.split('\n') {
                if !first {
                    out.push_str("\n    ");
                }
                out.push_str(line);
                first = false;
            }
            out.push('\n');
        }
    }

    PrepassOutput {
        markdown: out,
        inline_footnote_count: inline_footnotes.len(),
    }
}

fn leading_frontmatter_end(input: &str) -> Option<usize> {
    let first_nl = input.find('\n')?;
    if input[..first_nl].trim_end_matches('\r') != "---" {
        return None;
    }
    let mut pos = first_nl + 1;
    while pos <= input.len() {
        let rest = &input[pos..];
        let nl = rest.find('\n');
        let line = match nl {
            Some(rel) => &rest[..rel],
            None => rest,
        };
        let trimmed = line.trim_end_matches('\r');
        if trimmed == "---" || trimmed == "..." {
            return Some(match nl {
                Some(rel) => pos + rel + 1,
                None => input.len(),
            });
        }
        match nl {
            Some(rel) => pos += rel + 1,
            None => break,
        }
    }
    None
}

fn find_line_end(bytes: &[u8], start: usize) -> usize {
    let mut i = start;
    while i < bytes.len() && bytes[i] != b'\n' {
        i += 1;
    }
    i
}

fn strip_blockquote_prefixes(mut line: &str) -> &str {
    loop {
        let trimmed = line.trim_start_matches([' ', '\t']);
        if let Some(after_gt) = trimmed.strip_prefix('>') {
            line = after_gt;
        } else {
            return trimmed;
        }
    }
}

fn parse_opening_fence(line: &str) -> Option<FenceState> {
    let rest = strip_blockquote_prefixes(line);
    let bytes = rest.as_bytes();
    let first = *bytes.first()?;
    if first != b'`' && first != b'~' {
        return None;
    }
    let run = count_consecutive(bytes, 0, first);
    if run < 3 {
        return None;
    }
    let info = &rest[run..];
    // Backtick fence info strings cannot contain backticks per CommonMark.
    if first == b'`' && info.contains('`') {
        return None;
    }
    Some(FenceState {
        ch: first,
        len: run,
    })
}

fn is_closing_fence(line: &str, state: FenceState) -> bool {
    let rest = strip_blockquote_prefixes(line);
    let bytes = rest.as_bytes();
    if bytes.first() != Some(&state.ch) {
        return false;
    }
    let run = count_consecutive(bytes, 0, state.ch);
    run >= state.len && rest[run..].trim().is_empty()
}

fn is_standalone_math_fence(line: &str) -> bool {
    strip_blockquote_prefixes(line).trim() == "$$"
}

fn count_consecutive(bytes: &[u8], start: usize, target: u8) -> usize {
    let mut n = 0;
    while start + n < bytes.len() && bytes[start + n] == target {
        n += 1;
    }
    n
}

fn find_inline_code_end(bytes: &[u8], start: usize, tick_len: usize) -> Option<usize> {
    let mut i = start;
    while i < bytes.len() {
        // Inline code spans cannot cross a blank line.
        if bytes[i] == b'\n' && i + 1 < bytes.len() && bytes[i + 1] == b'\n' {
            return None;
        }
        if bytes[i] == b'`' {
            let run = count_consecutive(bytes, i, b'`');
            if run == tick_len {
                return Some(i + run);
            }
            i += run;
        } else {
            i += 1;
        }
    }
    None
}

fn find_inline_double_dollar_end(bytes: &[u8], start: usize) -> Option<usize> {
    let mut i = start;
    while i + 1 < bytes.len() {
        if bytes[i] == b'\\' {
            i += 2;
            continue;
        }
        if bytes[i] == b'$' && bytes[i + 1] == b'$' {
            return Some(i + 2);
        }
        i += 1;
    }
    None
}

fn find_inline_single_dollar_end(input: &str, dollar_pos: usize) -> Option<usize> {
    let bytes = input.as_bytes();
    let len = bytes.len();
    if dollar_pos + 2 >= len {
        return None;
    }
    // Pandoc/Obsidian rule: opening `$` must not be followed by space/tab/newline.
    if matches!(bytes[dollar_pos + 1], b' ' | b'\t' | b'\n' | b'$') {
        return None;
    }
    let mut i = dollar_pos + 1;
    while i < len {
        let b = bytes[i];
        if b == b'\n' {
            // Inline single-dollar math does not span blank lines; stop on newline for safety.
            if i + 1 < len && bytes[i + 1] == b'\n' {
                return None;
            }
            i += 1;
            continue;
        }
        if b == b'\\' && i + 1 < len {
            i += 2;
            continue;
        }
        if b == b'$' {
            // Closing `$` must not be preceded by space/tab, and must not be followed by a digit (`$20 и $30`).
            if matches!(bytes[i - 1], b' ' | b'\t') {
                return None;
            }
            if i + 1 < len && bytes[i + 1].is_ascii_digit() {
                return None;
            }
            return Some(i + 1);
        }
        i += 1;
    }
    None
}

fn find_closing_ofm_comment(input: &str, start: usize) -> Option<usize> {
    let bytes = input.as_bytes();
    let mut i = start;
    while i + 1 < bytes.len() {
        if bytes[i] == b'\\' {
            i += 2;
            continue;
        }
        if bytes[i] == b'%' && bytes[i + 1] == b'%' {
            return Some(i);
        }
        i += 1;
    }
    None
}

/// Brackets a search found no end for. Later searches of the same paragraph need not look again.
#[derive(Default)]
struct OpenBrackets {
    until: usize,
    places: HashSet<usize>,
}

/// Scans an Obsidian inline footnote body starting just after `^[`.
/// Returns `Some((body, end_index_after_closing_bracket))`.
fn scan_inline_footnote(
    input: &str,
    start: usize,
    open: &mut OpenBrackets,
) -> Option<(String, usize)> {
    if start <= open.until && open.places.contains(&(start - 1)) {
        return None;
    }
    let bytes = input.as_bytes();
    let len = bytes.len();
    let mut i = start;
    let mut places = vec![start - 1];

    while i < len {
        let b = bytes[i];
        if b == b'\\' && i + 1 < len {
            i += 2;
            continue;
        }
        if b == b'\n' && i + 1 < len && bytes[i + 1] == b'\n' {
            break;
        }
        if b == b'`' {
            let run = count_consecutive(bytes, i, b'`');
            if let Some(close_end) = find_inline_code_end(bytes, i + run, run) {
                i = close_end;
                continue;
            }
            i += run;
            continue;
        }
        if b == b'[' {
            places.push(i);
            i += 1;
            continue;
        }
        if b == b']' {
            places.pop();
            if places.is_empty() {
                let body = input[start..i].trim().to_owned();
                if body.is_empty() {
                    return None;
                }
                return Some((body, i + 1));
            }
            i += 1;
            continue;
        }
        i += 1;
    }
    *open = OpenBrackets {
        until: i,
        places: places.into_iter().collect(),
    };
    None
}

/// The end of a wikilink, or the place up to which there is none.
fn find_wikilink_end(input: &str, start: usize) -> Result<usize, usize> {
    let bytes = input.as_bytes();
    let mut i = start;
    while i + 1 < bytes.len() {
        if bytes[i] == b'\n' {
            return Err(i);
        }
        if bytes[i] == b'\\' && i + 1 < bytes.len() {
            i += 2;
            continue;
        }
        if bytes[i] == b']' && bytes[i + 1] == b']' {
            return Ok(i + 2);
        }
        i += 1;
    }
    Err(i)
}

#[cfg(test)]
mod tests {
    use super::run_prepass;

    #[test]
    fn brackets_that_never_close_are_looked_through_once() {
        let started = std::time::Instant::now();
        for opener in ["^[a ", "[[a ", "^[a [b] "] {
            let text = opener.repeat(100_000);
            assert_eq!(run_prepass(&text).inline_footnote_count, 0);
        }
        assert!(started.elapsed().as_secs() < 10);
        // One without an end does not hide the next that has one.
        let mixed = run_prepass("^[open ^[whole] tail\n\n[[no [[link]]").markdown;
        assert!(mixed.contains("[^__inline_1]: whole"), "{mixed}");
        assert!(mixed.contains("[[no [[link]]"), "{mixed}");
    }

    #[test]
    fn footnotes_inside_footnotes_stay_text_however_deep() {
        let nested = run_prepass("a^[one ^[two] three]").markdown;
        assert!(
            nested.contains("[^__inline_1]: one ^[two] three"),
            "{nested}"
        );
        let deep = format!("{}x{}", "^[".repeat(40_000), "]".repeat(40_000));
        assert_eq!(run_prepass(&deep).inline_footnote_count, 1);
    }
}
