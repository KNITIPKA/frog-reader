//! Converts OFM dollar math to bounded Presentation MathML.
use std::fmt::Write as _;
use std::panic::{catch_unwind, AssertUnwindSafe};

use pulldown_latex::config::{DisplayMode, RenderConfig};
use pulldown_latex::event::{Content, Event};
use pulldown_latex::{push_mathml, Parser, Storage};
use quick_xml::events::{BytesStart, Event as XmlEvent};
use quick_xml::Reader;

use crate::markdown::sanitize::{escape_html_attr, escape_html_text};

const MAX_SOURCE_BYTES: usize = 16 * 1024;
const MAX_EVENTS: usize = 2048;
const MAX_GROUP_DEPTH: usize = 64;
const BOX_MARKER: &str = "FrogReaderBox\u{e000}";
const BOX_MARKER_XML: &str = "<mtext>FrogReaderBox\u{e000}</mtext>";

pub(crate) fn to_mathml(latex: &str, display: bool, block_id: Option<&str>) -> Option<String> {
    if latex.trim().is_empty() || latex.len() > MAX_SOURCE_BYTES || latex.contains(BOX_MARKER) {
        return None;
    }
    let (source, tag) = normalize(latex)?;
    let mut annotation = String::new();
    escape_html_text(&mut annotation, latex.trim());

    // Keep a bad formula local to its own fallback, including upstream parser failures.
    let rendered = catch_unwind(AssertUnwindSafe(|| {
        let storage = Storage::new();
        let events = Parser::new(&source, &storage)
            .take(MAX_EVENTS + 1)
            .collect::<Result<Vec<_>, _>>()
            .ok()?;
        if events.is_empty() || events.len() > MAX_EVENTS {
            return None;
        }
        let events = events.into_iter().map(|event| {
            // The crate passes function identifiers through its MathML writer verbatim.
            let safe = match event {
                Event::Content(Content::Function(name)) if name.contains(['&', '<', '>']) => {
                    Event::Content(Content::Text(name))
                }
                Event::Content(Content::Ordinary { content: '&', .. }) => {
                    Event::Content(Content::Text("&"))
                }
                _ => event,
            };
            Ok::<_, std::convert::Infallible>(safe)
        });
        let mut mathml = String::new();
        push_mathml(
            &mut mathml,
            events,
            RenderConfig {
                display_mode: if display {
                    DisplayMode::Block
                } else {
                    DisplayMode::Inline
                },
                annotation: Some(&annotation),
                ..RenderConfig::default()
            },
        )
        .ok()?;
        Some(mathml)
    }))
    .ok()??;
    // The writer emits the less-than relation as a raw character inside its tag.
    let rendered = rendered
        .replace("><</mo>", ">&lt;</mo>")
        .replace("><\u{0338}</mo>", ">&lt;\u{0338}</mo>");
    finish_mathml(&rendered, tag.as_deref(), block_id)
}

/// Adapt the MathJax forms whose semantics differ from the upstream parser.
fn normalize(mut input: &str) -> Option<(String, Option<String>)> {
    let mut output = String::with_capacity(input.len());
    let mut tag = None;
    let mut depth = 0usize;
    while let Some(ch) = input.chars().next() {
        input = &input[ch.len_utf8()..];
        match ch {
            '\\' => {
                let (command, rest) = control_sequence(input)?;
                input = rest;
                match command {
                    "boxed" => {
                        input = input.trim_start().strip_prefix('{')?;
                        depth += 1;
                        output.push_str(r"{\text{");
                        output.push_str(BOX_MARKER);
                        output.push('}');
                    }
                    "tag" if depth == 0 => {
                        if tag.is_some() {
                            return None;
                        }
                        let (value, rest) = take_group(input)?;
                        let value = value.split_whitespace().collect::<Vec<_>>().join(" ");
                        if value.is_empty() {
                            return None;
                        }
                        tag = Some(value);
                        input = rest;
                    }
                    "color" => {
                        let (value, rest) = take_group(input)?;
                        // MathJax accepts a braced body. Scope the color to that body.
                        output.push_str(if rest.trim_start().starts_with('{') {
                            r"\textcolor{"
                        } else {
                            r"\color{"
                        });
                        output.push_str(value);
                        output.push('}');
                        input = rest;
                    }
                    _ => {
                        output.push('\\');
                        output.push_str(command);
                    }
                }
            }
            '%' => {
                // Commands and braces inside TeX comments do not affect normalization.
                let (comment, rest) = input.split_at(input.find('\n').unwrap_or(input.len()));
                output.push('%');
                output.push_str(comment);
                input = rest;
            }
            '{' => {
                depth += 1;
                output.push(ch);
            }
            '}' => {
                depth = depth.checked_sub(1)?;
                output.push(ch);
            }
            _ => output.push(ch),
        }
        if depth > MAX_GROUP_DEPTH {
            return None;
        }
    }
    (depth == 0).then_some((output, tag))
}

fn control_sequence(input: &str) -> Option<(&str, &str)> {
    let first = input.chars().next()?;
    let length = if first.is_ascii_alphabetic() {
        input.bytes().take_while(u8::is_ascii_alphabetic).count()
    } else {
        first.len_utf8()
    };
    Some(input.split_at(length))
}

fn take_group(input: &str) -> Option<(&str, &str)> {
    let content = input.trim_start().strip_prefix('{')?;
    let mut rest = content;
    let mut depth = 1usize;
    while let Some(ch) = rest.chars().next() {
        rest = &rest[ch.len_utf8()..];
        match ch {
            '\\' => rest = control_sequence(rest)?.1,
            '{' => depth += 1,
            '}' => {
                depth -= 1;
                if depth == 0 {
                    return Some((&content[..content.len() - rest.len() - 1], rest));
                }
            }
            '%' => rest = &rest[rest.find('\n').unwrap_or(rest.len())..],
            _ => {}
        }
        if depth > MAX_GROUP_DEPTH {
            return None;
        }
    }
    None
}

/// Validate the upstream output before placing it in the HTML document. Convert
/// the boxed-argument marker into a standard enclosure during the same pass.
fn finish_mathml(rendered: &str, tag: Option<&str>, block_id: Option<&str>) -> Option<String> {
    let mut reader = Reader::from_str(rendered);
    let mut out = String::with_capacity(rendered.len());
    let mut boxes = Vec::new();
    loop {
        let start_offset = reader.buffer_position() as usize;
        let event = reader.read_event().ok()?;
        let end_offset = reader.buffer_position() as usize;
        let markup = &rendered[start_offset..end_offset];
        match event {
            XmlEvent::Start(start) => {
                if !safe_mathml_tag(&start) || boxes.len() >= MAX_GROUP_DEPTH {
                    return None;
                }
                let boxed = start.name().as_ref() == "mrow"
                    && rendered[end_offset..].starts_with(BOX_MARKER_XML);
                if boxed {
                    out.push_str(r#"<menclose notation="box">"#);
                }
                if boxes.is_empty() {
                    if start.name().as_ref() != "math" || !out.is_empty() {
                        return None;
                    }
                    out.push_str(markup.strip_suffix('>')?);
                    if let Some(id) = block_id {
                        out.push_str(r#" id="^"#);
                        escape_html_attr(&mut out, id);
                        out.push('"');
                    }
                    if let Some(tag) = tag {
                        out.push_str(r#" data-frogreader-math-tag=""#);
                        escape_html_attr(&mut out, tag);
                        out.push('"');
                    }
                    out.push('>');
                } else if let Some(color) = generated_text_color(&start) {
                    out.push_str(markup.strip_suffix('>')?);
                    write!(out, " mathcolor=\"#{color:06x}\">").ok()?;
                } else {
                    out.push_str(markup);
                }
                boxes.push(boxed);
                if boxed {
                    // The prefix check above ensures these three events are the marker alone.
                    for _ in 0..3 {
                        reader.read_event().ok()?;
                    }
                }
            }
            XmlEvent::End(_) => {
                out.push_str(markup);
                if boxes.pop()? {
                    out.push_str("</menclose>");
                }
            }
            XmlEvent::Empty(start) if !boxes.is_empty() && safe_mathml_tag(&start) => {
                out.push_str(markup);
            }
            XmlEvent::Text(_) | XmlEvent::GeneralRef(_) if !boxes.is_empty() => {
                out.push_str(markup)
            }
            XmlEvent::Eof => return (boxes.is_empty() && !out.is_empty()).then_some(out),
            _ => return None,
        }
    }
}

fn generated_text_color(tag: &BytesStart<'_>) -> Option<u32> {
    let style = tag.try_get_attribute("style").ok()??;
    let color = style.value.strip_prefix("color: ")?.split(';').next()?;
    crate::css_color::parse_color(color).map(|argb| argb & 0x00FF_FFFF)
}

fn safe_mathml_tag(tag: &BytesStart<'_>) -> bool {
    matches!(
        tag.name().as_ref(),
        "math"
            | "semantics"
            | "annotation"
            | "mi"
            | "mn"
            | "mo"
            | "mtext"
            | "mrow"
            | "mstyle"
            | "mfrac"
            | "msqrt"
            | "mroot"
            | "msup"
            | "msu"
            | "msubsup"
            | "munder"
            | "mover"
            | "munderover"
            | "mtable"
            | "mtr"
            | "mtd"
            | "mspace"
            | "mpadded"
            | "mphantom"
    ) && tag.attributes().all(|attr| {
        attr.is_ok_and(|attr| {
            matches!(
                attr.key.as_ref(),
                "display"
                    | "encoding"
                    | "class"
                    | "style"
                    | "displaystyle"
                    | "scriptlevel"
                    | "mathvariant"
                    | "stretchy"
                    | "symmetric"
                    | "form"
                    | "minsize"
                    | "maxsize"
                    | "largeop"
                    | "movablelimits"
                    | "accent"
                    | "accentunder"
                    | "lspace"
                    | "rspace"
                    | "width"
                    | "height"
                    | "depth"
                    | "linethickness"
            )
        })
    })
}

#[cfg(test)]
mod tests {
    use super::to_mathml;
    use crate::frb_model::{FrbContentElement, FrbTextAnnotation};
    use crate::text_book::{parse_markdown_book_content, MarkdownParseOutcome};

    #[test]
    fn converts_and_scopes_obsidian_math_commands() {
        let result = to_mathml(
            r"\underbrace{a+a+\dots+a}_{n\text{ terms}},\qquad\boxed{42},\quad\color{blue}{x^2}+z\tag{1}",
            true,
            Some("equation"),
        )
        .unwrap();
        assert!(result
            .contains(r#"<math display="block" id="^equation" data-frogreader-math-tag="1">"#));
        assert!(result.contains("<munder>") && result.contains('⏟'));
        assert!(result.contains(r#"<menclose notation="box"><mrow><mn>42</mn></mrow></menclose>"#));
        assert!(result.contains("color: rgb(0 0 255)"));
        assert!(result.contains(r##"mathcolor="#0000ff""##));
        assert!(result.contains("<mi>z</mi>"));
    }

    #[test]
    fn rejects_invalid_math_and_keeps_untrusted_operator_text_in_mathml() {
        assert!(to_mathml(r"\frac{a}", false, None).is_none());
        assert!(to_mathml(r"\boxed{2", false, None).is_none());
        let result = to_mathml(r"\operatorname{<img src=x>}", false, None).unwrap();
        assert!(result.contains("&lt;img src=x&gt;"));
        assert!(!result.contains("<img"));
    }

    #[test]
    fn obsidian_math_section_maps_all_formulas_into_native_annotations() {
        let fixture =
            include_str!("../../../app/src/test/resources/markdown/Obsidian-Parity-Test.md");
        let section = fixture
            .split_once("## 16 — MathJax / LaTeX [CORE]")
            .unwrap()
            .1
            .split_once("## 17")
            .unwrap()
            .0;
        let MarkdownParseOutcome::Ok(book) = parse_markdown_book_content(section.as_bytes()) else {
            panic!("could not parse the OFM math section");
        };
        let mut payloads = Vec::new();
        for element in &book.chapters[0].elements {
            let FrbContentElement::Paragraph { text, .. } = element else {
                continue;
            };
            for range in &text.ranges {
                if range.tag == "frogreader:math" {
                    if let FrbTextAnnotation::String(payload) = &range.annotation {
                        payloads.push(payload);
                    }
                }
            }
        }
        assert_eq!(
            payloads.len(),
            12,
            "{}",
            crate::text_book::render_markdown_html(section).unwrap()
        );
        for (index, properties) in [
            (6, &["\"display\":true", "\"kind\":\"subsup\""][..]),
            (7, &["\"kind\":\"table\"", "\"stretchy\":true"][..]),
            (8, &["\"align\":\"right\"", "\"kind\":\"underover\""][..]),
            (9, &["\"align\":\"left\"", "\"stretchy\":true"][..]),
            (
                10,
                &[
                    "\"kind\":\"under\"",
                    "\"notation\":\"box\"",
                    "\"colorArgb\":-16776961",
                ][..],
            ),
            (11, &["\"tag\":\"1\""][..]),
        ] {
            for property in properties {
                assert!(
                    payloads[index].contains(property),
                    "missing {property} in {}",
                    payloads[index]
                );
            }
        }
    }
}
