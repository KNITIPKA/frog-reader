//! HTML and URL sanitization for Obsidian Flavored Markdown.
//!
//! Strips `<script>`, `<style>`, HTML comments, `on*` event handlers, dangerous
//! URI schemes (`javascript:`, `vbscript:`, `data:text/html`), and unsafe CSS
//! constructs while preserving safe inline/block HTML from §§12–13.

/// Escapes `&`, `<`, `>` for HTML text content.
pub(crate) fn escape_html_text(out: &mut String, input: &str) {
    let bytes = input.as_bytes();
    let mut last = 0usize;
    for (idx, &b) in bytes.iter().enumerate() {
        let repl = match b {
            b'&' => "&amp;",
            b'<' => "&lt;",
            b'>' => "&gt;",
            _ => continue,
        };
        out.push_str(&input[last..idx]);
        out.push_str(repl);
        last = idx + 1;
    }
    out.push_str(&input[last..]);
}

/// Escapes `&`, `<`, `>`, `"` for double-quoted HTML attribute values.
pub(crate) fn escape_html_attr(out: &mut String, input: &str) {
    let bytes = input.as_bytes();
    let mut last = 0usize;
    for (idx, &b) in bytes.iter().enumerate() {
        let repl = match b {
            b'&' => "&amp;",
            b'<' => "&lt;",
            b'>' => "&gt;",
            b'"' => "&quot;",
            _ => continue,
        };
        out.push_str(&input[last..idx]);
        out.push_str(repl);
        last = idx + 1;
    }
    out.push_str(&input[last..]);
}

/// Sanitizes a link or media URL.
///
/// Allows relative URLs, fragment links (`#...`), `http:`, `https:`, `mailto:`,
/// `tel:`, `obsidian:`, and safe `data:image/` raster URIs. Rejects
/// `javascript:`, `vbscript:`, `data:text/html`, and unknown schemes by
/// returning an empty string.
pub(crate) fn sanitize_url(raw: &str) -> String {
    let trimmed = raw.trim_matches(|c: char| c.is_ascii_control() || c.is_whitespace());
    if trimmed.is_empty() {
        return String::new();
    }

    // Build a control-and-whitespace-stripped probe for scheme inspection so
    // obfuscations like "java\tscript:" or "&#x6a;avascript:" cannot slip by.
    let decoded = decode_basic_entities_for_scheme(trimmed);
    let probe: String = decoded
        .chars()
        .filter(|c| !c.is_ascii_control() && !c.is_whitespace())
        .collect();

    for (idx, b) in probe.bytes().enumerate() {
        match b {
            b'/' | b'#' | b'?' => return trimmed.to_owned(),
            b':' => {
                let scheme = &probe[..idx];
                if scheme.eq_ignore_ascii_case("http")
                    || scheme.eq_ignore_ascii_case("https")
                    || scheme.eq_ignore_ascii_case("mailto")
                    || scheme.eq_ignore_ascii_case("tel")
                    || scheme.eq_ignore_ascii_case("obsidian")
                {
                    return trimmed.to_owned();
                }
                if scheme.eq_ignore_ascii_case("data") {
                    let rest = &probe[idx + 1..];
                    if is_safe_data_uri_rest(rest) {
                        return trimmed.to_owned();
                    }
                    return String::new();
                }
                return String::new();
            }
            _ => {}
        }
    }
    trimmed.to_owned()
}

fn is_safe_data_uri_rest(rest: &str) -> bool {
    let lower = rest.to_ascii_lowercase();
    lower.starts_with("image/png")
        || lower.starts_with("image/jpeg")
        || lower.starts_with("image/jpg")
        || lower.starts_with("image/gif")
        || lower.starts_with("image/webp")
        || lower.starts_with("image/avif")
        || lower.starts_with("image/bmp")
}

fn decode_basic_entities_for_scheme(input: &str) -> String {
    if !input.contains('&') {
        return input.to_owned();
    }
    let bytes = input.as_bytes();
    let mut out = String::with_capacity(input.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'&' && i + 2 < bytes.len() && bytes[i + 1] == b'#' {
            let mut j = i + 2;
            let is_hex = j < bytes.len() && matches!(bytes[j], b'x' | b'X');
            if is_hex {
                j += 1;
            }
            let num_start = j;
            while j < bytes.len()
                && ((is_hex && bytes[j].is_ascii_hexdigit())
                    || (!is_hex && bytes[j].is_ascii_digit()))
                && j - num_start < 8
            {
                j += 1;
            }
            if j > num_start {
                let digits = &input[num_start..j];
                let radix = if is_hex { 16 } else { 10 };
                if let Ok(cp) = u32::from_str_radix(digits, radix) {
                    if let Some(ch) = char::from_u32(cp) {
                        out.push(ch);
                        if j < bytes.len() && bytes[j] == b';' {
                            j += 1;
                        }
                        i = j;
                        continue;
                    }
                }
            }
        }
        let ch = input[i..].chars().next().unwrap();
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

/// Sanitizes an author-provided raw HTML block or inline fragment.
///
/// Strips `<script>...</script>`, `<style>...</style>`, HTML comments,
/// dangerous elements, `on*` event handler attributes, unsafe URI schemes, and
/// dangerous CSS expressions while preserving safe HTML5 inline/block elements.
pub(crate) fn sanitize_html_fragment(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let bytes = raw.as_bytes();
    let len = bytes.len();
    let mut i = 0;

    while i < len {
        if bytes[i] != b'<' {
            let next_lt = bytes[i..]
                .iter()
                .position(|&b| b == b'<')
                .map_or(len, |p| i + p);
            out.push_str(&raw[i..next_lt]);
            i = next_lt;
            continue;
        }

        // HTML comment: strip completely so hidden comments never leak.
        if raw[i..].starts_with("<!--") {
            if let Some(end_rel) = raw[i + 4..].find("-->") {
                i = i + 4 + end_rel + 3;
            } else {
                break;
            }
            continue;
        }

        // Processing instruction / doctype / CDATA: strip.
        if i + 1 < len && matches!(bytes[i + 1], b'!' | b'?') {
            if let Some(end_rel) = raw[i + 2..].find('>') {
                i = i + 2 + end_rel + 1;
            } else {
                break;
            }
            continue;
        }

        // Parse tag end respecting quoted attribute values.
        let Some(tag_end) = find_tag_end(raw, i) else {
            // Unclosed `<` — escape as literal text.
            out.push_str("&lt;");
            i += 1;
            continue;
        };

        let inner = &raw[i + 1..tag_end];
        let trimmed_inner = inner.trim();
        if trimmed_inner.is_empty() {
            out.push_str("&lt;&gt;");
            i = tag_end + 1;
            continue;
        }

        // Closing tag: `</name ...>`
        if let Some(after_slash) = trimmed_inner.strip_prefix('/') {
            let name_end = after_slash
                .bytes()
                .position(|b| !is_tag_name_byte(b))
                .unwrap_or(after_slash.len());
            let tag_name = &after_slash[..name_end];
            if !tag_name.is_empty() && !is_stripped_tag(tag_name) {
                out.push_str("</");
                out.push_str(&tag_name.to_ascii_lowercase());
                out.push('>');
            }
            i = tag_end + 1;
            continue;
        }

        // Opening or self-closing tag: `<name attrs...>`
        let name_end = trimmed_inner
            .bytes()
            .position(|b| !is_tag_name_byte(b))
            .unwrap_or(trimmed_inner.len());
        let tag_name = &trimmed_inner[..name_end];
        if tag_name.is_empty() || !tag_name.as_bytes()[0].is_ascii_alphabetic() {
            // Not a real HTML tag (e.g. `a < b`).
            out.push_str("&lt;");
            i += 1;
            continue;
        }

        let lower_name = tag_name.to_ascii_lowercase();
        let self_closing = trimmed_inner.ends_with('/');

        // Strip `<script>`, `<style>`, `<noscript>`, `<object>`, `<embed>`, `<applet>` along with body.
        if is_body_stripped_tag(&lower_name) {
            i = tag_end + 1;
            if !self_closing {
                i = skip_until_closing_tag(raw, i, &lower_name);
            }
            continue;
        }

        // Strip standalone unsafe tags (e.g. `<base>`, `<meta>`, `<link>`, `<iframe>`).
        if is_stripped_tag(&lower_name) {
            i = tag_end + 1;
            continue;
        }

        let attr_slice = &trimmed_inner[name_end..];
        let attr_slice = if self_closing {
            attr_slice.strip_suffix('/').unwrap_or(attr_slice)
        } else {
            attr_slice
        };

        out.push('<');
        out.push_str(&lower_name);
        sanitize_attributes(attr_slice, &mut out);
        if self_closing {
            out.push_str(" />");
        } else {
            out.push('>');
        }

        i = tag_end + 1;
    }

    out
}

fn is_tag_name_byte(b: u8) -> bool {
    b.is_ascii_alphanumeric() || matches!(b, b'-' | b':' | b'_')
}

fn is_body_stripped_tag(lower_name: &str) -> bool {
    matches!(
        lower_name,
        "script" | "style" | "noscript" | "object" | "applet" | "iframe"
    )
}

fn is_stripped_tag(tag_name: &str) -> bool {
    let lower = tag_name.to_ascii_lowercase();
    matches!(
        lower.as_str(),
        "script"
            | "style"
            | "noscript"
            | "object"
            | "embed"
            | "applet"
            | "iframe"
            | "base"
            | "meta"
            | "link"
            | "form"
    )
}

fn find_tag_end(raw: &str, lt_pos: usize) -> Option<usize> {
    let bytes = raw.as_bytes();
    let mut i = lt_pos + 1;
    let mut quote: Option<u8> = None;
    while i < bytes.len() {
        let b = bytes[i];
        if let Some(q) = quote {
            if b == q {
                quote = None;
            }
        } else {
            match b {
                b'"' | b'\'' => quote = Some(b),
                b'>' => return Some(i),
                _ => {}
            }
        }
        i += 1;
    }
    None
}

fn skip_until_closing_tag(raw: &str, start: usize, lower_tag: &str) -> usize {
    let bytes = raw.as_bytes();
    let len = bytes.len();
    let mut i = start;
    while i < len {
        let Some(rel) = raw[i..].find("</") else {
            return len;
        };
        let pos = i + rel;
        let after = &raw[pos + 2..];
        let trimmed = after.trim_start();
        let name_end = trimmed
            .bytes()
            .position(|b| !is_tag_name_byte(b))
            .unwrap_or(trimmed.len());
        if trimmed[..name_end].eq_ignore_ascii_case(lower_tag) {
            if let Some(gt) = raw[pos + 2..].find('>') {
                return pos + 2 + gt + 1;
            }
            return len;
        }
        i = pos + 2;
    }
    len
}

fn sanitize_attributes(input: &str, out: &mut String) {
    let bytes = input.as_bytes();
    let len = bytes.len();
    let mut i = 0;

    while i < len {
        // Skip whitespace
        while i < len && bytes[i].is_ascii_whitespace() {
            i += 1;
        }
        if i >= len {
            break;
        }

        // Attribute name
        let name_start = i;
        while i < len && !bytes[i].is_ascii_whitespace() && !matches!(bytes[i], b'=' | b'/' | b'>')
        {
            i += 1;
        }
        if i == name_start {
            i += 1;
            continue;
        }
        let name = &input[name_start..i];
        let lower_name = name.to_ascii_lowercase();

        // Skip whitespace before optional `=`
        while i < len && bytes[i].is_ascii_whitespace() {
            i += 1;
        }

        let value: Option<String> = if i < len && bytes[i] == b'=' {
            i += 1;
            while i < len && bytes[i].is_ascii_whitespace() {
                i += 1;
            }
            if i < len && matches!(bytes[i], b'"' | b'\'') {
                let q = bytes[i];
                i += 1;
                let val_start = i;
                while i < len && bytes[i] != q {
                    i += 1;
                }
                let val = &input[val_start..i];
                if i < len {
                    i += 1;
                }
                Some(val.to_owned())
            } else {
                let val_start = i;
                while i < len && !bytes[i].is_ascii_whitespace() && !matches!(bytes[i], b'>') {
                    i += 1;
                }
                Some(input[val_start..i].to_owned())
            }
        } else {
            None
        };

        // Diagram rendering markers are generated only from fenced code.
        if lower_name.starts_with("on")
            || matches!(lower_name.as_str(), "srcdoc" | "data-frog-mermaid")
        {
            continue;
        }

        // URL-bearing attributes
        if matches!(
            lower_name.as_str(),
            "href" | "src" | "xlink:href" | "action" | "formaction" | "poster"
        ) {
            if let Some(raw_url) = value {
                let safe = sanitize_url(&raw_url);
                out.push(' ');
                out.push_str(&lower_name);
                out.push_str("=\"");
                escape_html_attr(out, &safe);
                out.push('"');
            }
            continue;
        }

        // Inline style sanitization
        if lower_name == "style" {
            if let Some(raw_style) = value {
                let clean = sanitize_inline_style(&raw_style);
                if !clean.is_empty() {
                    out.push_str(" style=\"");
                    escape_html_attr(out, &clean);
                    out.push('"');
                }
            }
            continue;
        }

        // Safe attribute passthrough
        out.push(' ');
        out.push_str(&lower_name);
        if let Some(val) = value {
            out.push_str("=\"");
            escape_html_attr(out, &val);
            out.push('"');
        }
    }
}

/// Strips dangerous CSS declarations (`expression(...)`, `javascript:`,
/// `vbscript:`, `behavior:`, `-moz-binding`, `@import`) from inline `style="..."`
/// while preserving all standard styling properties.
fn sanitize_inline_style(raw: &str) -> String {
    let mut kept = Vec::new();
    for decl in raw.split(';') {
        let trimmed = decl.trim();
        if trimmed.is_empty() {
            continue;
        }
        let lower = trimmed.to_ascii_lowercase();
        let compact: String = lower
            .chars()
            .filter(|c| !c.is_whitespace() && !c.is_ascii_control())
            .collect();
        if compact.contains("expression(")
            || compact.contains("javascript:")
            || compact.contains("vbscript:")
            || compact.contains("behavior:")
            || compact.contains("-moz-binding")
            || compact.contains("@import")
            || compact.contains("url(")
        {
            continue;
        }
        kept.push(trimmed);
    }
    kept.join(";")
}

/// Extracts an attribute value (case-insensitive) from an HTML opening tag string.
pub(crate) fn extract_html_attr(tag_html: &str, target_attr: &str) -> Option<String> {
    let start = tag_html.find('<')?;
    let end = find_tag_end(tag_html, start)?;
    let inner = tag_html[start + 1..end].trim();
    if inner.starts_with('/') {
        return None;
    }
    let name_end = inner
        .bytes()
        .position(|b| !is_tag_name_byte(b))
        .unwrap_or(inner.len());
    let attrs = inner[name_end..].trim_end_matches('/');
    let bytes = attrs.as_bytes();
    let len = bytes.len();
    let mut i = 0;

    while i < len {
        while i < len && bytes[i].is_ascii_whitespace() {
            i += 1;
        }
        if i >= len {
            break;
        }
        let name_start = i;
        while i < len && !bytes[i].is_ascii_whitespace() && !matches!(bytes[i], b'=' | b'/' | b'>')
        {
            i += 1;
        }
        if i == name_start {
            i += 1;
            continue;
        }
        let name = &attrs[name_start..i];
        while i < len && bytes[i].is_ascii_whitespace() {
            i += 1;
        }
        let val = if i < len && bytes[i] == b'=' {
            i += 1;
            while i < len && bytes[i].is_ascii_whitespace() {
                i += 1;
            }
            if i < len && matches!(bytes[i], b'"' | b'\'') {
                let q = bytes[i];
                i += 1;
                let vs = i;
                while i < len && bytes[i] != q {
                    i += 1;
                }
                let v = &attrs[vs..i];
                if i < len {
                    i += 1;
                }
                Some(v)
            } else {
                let vs = i;
                while i < len && !bytes[i].is_ascii_whitespace() && bytes[i] != b'>' {
                    i += 1;
                }
                Some(&attrs[vs..i])
            }
        } else {
            None
        };
        if name.eq_ignore_ascii_case(target_attr) {
            return val.map(str::to_owned);
        }
    }
    None
}
