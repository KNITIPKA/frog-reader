//! YAML frontmatter parser and Properties HTML serializer for Obsidian Markdown.

use crate::frb_model::FrbMarkdownPropertyEntry;
use crate::markdown::sanitize::{escape_html_attr, escape_html_text};

/// Extracts the YAML frontmatter `title` property if the document begins with a
/// valid `--- ... ---` frontmatter block containing a non-blank `title:` entry.
pub(crate) fn extract_frontmatter_title(markdown: &str) -> Option<String> {
    let raw_block = extract_leading_frontmatter_block(markdown)?;
    let entries = parse_yaml_frontmatter(raw_block);
    entries
        .into_iter()
        .find(|e| e.key.eq_ignore_ascii_case("title"))
        .map(|e| e.value.trim().to_owned())
        .filter(|v| !v.is_empty())
}

/// Extracts the leading YAML frontmatter body (between opening `---` and closing
/// `---` or `...` lines) when present at the very start of the document.
fn extract_leading_frontmatter_block(markdown: &str) -> Option<&str> {
    let mut lines = markdown.split('\n');
    let first = lines.next()?;
    if first.trim_end_matches('\r') != "---" {
        return None;
    }
    let body_start = first.len() + 1;
    if body_start > markdown.len() {
        return None;
    }
    let rest = &markdown[body_start..];
    let mut offset = 0usize;
    for line in rest.split('\n') {
        let trimmed = line.trim_end_matches('\r');
        if trimmed == "---" || trimmed == "..." {
            return Some(&rest[..offset]);
        }
        offset += line.len() + 1;
    }
    None
}

/// Parses a YAML frontmatter blob (with or without surrounding `---` delimiter
/// lines) into structured `FrbMarkdownPropertyEntry` records.
pub(crate) fn parse_yaml_frontmatter(raw: &str) -> Vec<FrbMarkdownPropertyEntry> {
    let lines: Vec<&str> = raw.lines().collect();
    if lines.is_empty() {
        return Vec::new();
    }

    // Strip optional leading and trailing `---` / `...` delimiter lines.
    let mut start = 0usize;
    let mut end = lines.len();
    if start < end && lines[start].trim() == "---" {
        start += 1;
    }
    while end > start && lines[end - 1].trim().is_empty() {
        end -= 1;
    }
    if end > start && matches!(lines[end - 1].trim(), "---" | "...") {
        end -= 1;
    }

    let mut entries = Vec::new();
    let mut idx = start;

    while idx < end {
        let line = lines[idx];
        let trimmed = line.trim();
        if trimmed.is_empty() || trimmed.starts_with('#') {
            idx += 1;
            continue;
        }
        // Top-level mapping entries must start at column 0 (no leading indentation).
        if line.starts_with(' ') || line.starts_with('\t') {
            idx += 1;
            continue;
        }

        let Some(colon_pos) = find_key_colon(line) else {
            idx += 1;
            continue;
        };
        let key = unquote_scalar(line[..colon_pos].trim());
        if key.is_empty() {
            idx += 1;
            continue;
        }

        let raw_rest = strip_yaml_inline_comment(line[colon_pos + 1..].trim());
        idx += 1;

        let is_tags_key = key.eq_ignore_ascii_case("tags") || key.eq_ignore_ascii_case("tag");

        // Block scalar (`|` or `>`).
        if matches!(raw_rest, "|" | "|-" | "|+" | ">" | ">-" | ">+") {
            let folded = raw_rest.starts_with('>');
            let mut block_lines = Vec::new();
            let mut base_indent: Option<usize> = None;
            while idx < end {
                let next_line = lines[idx];
                if next_line.trim().is_empty() {
                    block_lines.push("");
                    idx += 1;
                    continue;
                }
                let indent = next_line.bytes().take_while(|&b| b == b' ').count();
                if indent == 0 {
                    break;
                }
                let min_indent = *base_indent.get_or_insert(indent);
                let cut = indent.min(min_indent);
                block_lines.push(&next_line[cut..]);
                idx += 1;
            }
            while block_lines.last() == Some(&"") {
                block_lines.pop();
            }
            let val = if folded {
                block_lines.join(" ")
            } else {
                block_lines.join("\n")
            };
            entries.push(FrbMarkdownPropertyEntry {
                key,
                value: val,
                value_type: "text".to_owned(),
            });
            continue;
        }

        // Inline YAML sequence `[a, b, c]`.
        if raw_rest.starts_with('[') && raw_rest.ends_with(']') {
            let inner = &raw_rest[1..raw_rest.len() - 1];
            let items = parse_inline_sequence(inner, is_tags_key);
            let value_type = if is_tags_key { "tags" } else { "list" };
            entries.push(FrbMarkdownPropertyEntry {
                key,
                value: items.join(", "),
                value_type: value_type.to_owned(),
            });
            continue;
        }

        // Empty scalar on this line: check for indented YAML list items (`- item`).
        if raw_rest.is_empty() {
            let mut list_items = Vec::new();
            while idx < end {
                let next_line = lines[idx];
                let next_trimmed = next_line.trim();
                if next_trimmed.is_empty() || next_trimmed.starts_with('#') {
                    idx += 1;
                    continue;
                }
                if !next_line.starts_with(' ') && !next_line.starts_with('\t') {
                    break;
                }
                if let Some(after_dash) = next_trimmed.strip_prefix("- ") {
                    let cleaned = clean_list_item(after_dash, is_tags_key);
                    if !cleaned.is_empty() {
                        list_items.push(cleaned);
                    }
                    idx += 1;
                } else if next_trimmed == "-" {
                    idx += 1;
                } else {
                    // Nested map or continuation line — stop list capture or consume indented line.
                    idx += 1;
                }
            }

            if !list_items.is_empty() {
                let value_type = if is_tags_key { "tags" } else { "list" };
                entries.push(FrbMarkdownPropertyEntry {
                    key,
                    value: list_items.join(", "),
                    value_type: value_type.to_owned(),
                });
            } else {
                entries.push(FrbMarkdownPropertyEntry {
                    key,
                    value: String::new(),
                    value_type: "text".to_owned(),
                });
            }
            continue;
        }

        // Single-line scalar value.
        let (value, value_type) = classify_scalar(raw_rest, is_tags_key);
        entries.push(FrbMarkdownPropertyEntry {
            key,
            value,
            value_type,
        });
    }

    entries
}

/// Renders parsed frontmatter properties as a semantic HTML `<section>` for `html_mapper`.
pub(crate) fn render_properties_html(entries: &[FrbMarkdownPropertyEntry], out: &mut String) {
    if entries.is_empty() {
        return;
    }
    if !out.is_empty() && !out.ends_with('\n') {
        out.push('\n');
    }
    out.push_str("<section data-frog-properties=\"1\">\n");
    for entry in entries {
        out.push_str("<div data-frog-prop-key=\"");
        escape_html_attr(out, &entry.key);
        out.push_str("\" data-frog-prop-type=\"");
        escape_html_attr(out, &entry.value_type);
        out.push_str("\">");
        escape_html_text(out, &entry.value);
        out.push_str("</div>\n");
    }
    out.push_str("</section>\n");
}

fn find_key_colon(line: &str) -> Option<usize> {
    let bytes = line.as_bytes();
    let mut quote: Option<u8> = None;
    for (i, &b) in bytes.iter().enumerate() {
        if let Some(q) = quote {
            if b == q {
                quote = None;
            }
            continue;
        }
        match b {
            b'"' | b'\'' if i == 0 => quote = Some(b),
            b':' => {
                if i + 1 == bytes.len() || bytes[i + 1].is_ascii_whitespace() {
                    return Some(i);
                }
            }
            _ => {}
        }
    }
    None
}

fn strip_yaml_inline_comment(s: &str) -> &str {
    let bytes = s.as_bytes();
    let mut quote: Option<u8> = None;
    let mut i = 0;
    while i < bytes.len() {
        let b = bytes[i];
        if let Some(q) = quote {
            if b == b'\\' && q == b'"' && i + 1 < bytes.len() {
                i += 2;
                continue;
            }
            if b == q {
                quote = None;
            }
        } else {
            match b {
                b'"' | b'\'' => quote = Some(b),
                b'#' if i == 0 || bytes[i - 1].is_ascii_whitespace() => {
                    return s[..i].trim_end();
                }
                _ => {}
            }
        }
        i += 1;
    }
    s
}

fn unquote_scalar(s: &str) -> String {
    let trimmed = s.trim();
    if trimmed.len() >= 2 && trimmed.starts_with('"') && trimmed.ends_with('"') {
        let inner = &trimmed[1..trimmed.len() - 1];
        let mut out = String::with_capacity(inner.len());
        let mut chars = inner.chars();
        while let Some(ch) = chars.next() {
            if ch == '\\' {
                match chars.next() {
                    Some('n') => out.push('\n'),
                    Some('t') => out.push('\t'),
                    Some('r') => out.push('\r'),
                    Some('"') => out.push('"'),
                    Some('\\') => out.push('\\'),
                    Some(other) => {
                        out.push('\\');
                        out.push(other);
                    }
                    None => out.push('\\'),
                }
            } else {
                out.push(ch);
            }
        }
        return out;
    }
    if trimmed.len() >= 2 && trimmed.starts_with('\'') && trimmed.ends_with('\'') {
        let inner = &trimmed[1..trimmed.len() - 1];
        return inner.replace("''", "'");
    }
    trimmed.to_owned()
}

fn parse_inline_sequence(inner: &str, is_tags: bool) -> Vec<String> {
    let mut items = Vec::new();
    let mut current = String::new();
    let mut quote: Option<char> = None;
    let mut chars = inner.chars().peekable();
    while let Some(ch) = chars.next() {
        if let Some(q) = quote {
            current.push(ch);
            if ch == '\\' && q == '"' {
                if let Some(next) = chars.next() {
                    current.push(next);
                }
            } else if ch == q {
                quote = None;
            }
        } else {
            match ch {
                '"' | '\'' => {
                    quote = Some(ch);
                    current.push(ch);
                }
                ',' => {
                    let cleaned = clean_list_item(&current, is_tags);
                    if !cleaned.is_empty() {
                        items.push(cleaned);
                    }
                    current.clear();
                }
                _ => current.push(ch),
            }
        }
    }
    let cleaned = clean_list_item(&current, is_tags);
    if !cleaned.is_empty() {
        items.push(cleaned);
    }
    items
}

fn clean_list_item(raw: &str, is_tags: bool) -> String {
    let stripped = strip_yaml_inline_comment(raw.trim());
    let unquoted = unquote_scalar(stripped);
    if is_tags {
        unquoted.trim_start_matches('#').to_owned()
    } else if let Some(display) = extract_wikilink_display(&unquoted) {
        display
    } else {
        unquoted
    }
}

fn extract_wikilink_display(s: &str) -> Option<String> {
    let trimmed = s.trim();
    let inner = trimmed.strip_prefix("[[")?.strip_suffix("]]")?;
    if inner.contains("[[") || inner.contains("]]") || inner.is_empty() {
        return None;
    }
    if let Some((_, alias)) = inner.split_once('|') {
        let a = alias.trim();
        if !a.is_empty() {
            return Some(a.to_owned());
        }
    }
    Some(inner.trim().to_owned())
}

fn classify_scalar(raw: &str, is_tags_key: bool) -> (String, String) {
    let was_quoted = (raw.starts_with('"') && raw.ends_with('"') && raw.len() >= 2)
        || (raw.starts_with('\'') && raw.ends_with('\'') && raw.len() >= 2);
    let val = unquote_scalar(raw);

    if !was_quoted && (val.eq_ignore_ascii_case("null") || val == "~") {
        return (String::new(), "text".to_owned());
    }
    if is_tags_key {
        let tags: Vec<String> = val
            .split(|c: char| c == ',' || c.is_whitespace())
            .map(|t| t.trim().trim_start_matches('#'))
            .filter(|t| !t.is_empty())
            .map(str::to_owned)
            .collect();
        return (tags.join(", "), "tags".to_owned());
    }
    if let Some(display) = extract_wikilink_display(&val) {
        return (display, "link".to_owned());
    }
    if !was_quoted {
        if val.eq_ignore_ascii_case("true") || val.eq_ignore_ascii_case("false") {
            return (val.to_ascii_lowercase(), "boolean".to_owned());
        }
        if is_yaml_number(&val) {
            return (val, "number".to_owned());
        }
        if is_iso_date_or_datetime(&val) {
            return (val, "date".to_owned());
        }
    }
    (val, "text".to_owned())
}

fn is_yaml_number(s: &str) -> bool {
    if s.is_empty() {
        return false;
    }
    let body = s
        .strip_prefix('-')
        .or_else(|| s.strip_prefix('+'))
        .unwrap_or(s);
    if body.is_empty() {
        return false;
    }
    let mut has_digit = false;
    let mut dot_count = 0usize;
    for b in body.bytes() {
        if b.is_ascii_digit() {
            has_digit = true;
        } else if b == b'.' {
            dot_count += 1;
            if dot_count > 1 {
                return false;
            }
        } else {
            return false;
        }
    }
    has_digit
}

fn is_iso_date_or_datetime(s: &str) -> bool {
    let b = s.as_bytes();
    if b.len() < 10 {
        return false;
    }
    let valid_date = b[0..4].iter().all(u8::is_ascii_digit)
        && b[4] == b'-'
        && b[5..7].iter().all(u8::is_ascii_digit)
        && b[7] == b'-'
        && b[8..10].iter().all(u8::is_ascii_digit);
    if !valid_date {
        return false;
    }
    if b.len() == 10 {
        return true;
    }
    if !matches!(b[10], b'T' | b't' | b' ') {
        return false;
    }
    let time = &b[11..];
    time.len() >= 5
        && time[0..2].iter().all(u8::is_ascii_digit)
        && time[2] == b':'
        && time[3..5].iter().all(u8::is_ascii_digit)
}
